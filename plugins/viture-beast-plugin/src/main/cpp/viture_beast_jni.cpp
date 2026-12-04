#include <android/log.h>
#include <cmath>
#include <jni.h>
#include <atomic>
#include <mutex>

#include "viture_device.h"
#include "viture_glasses_provider.h"
#include "viture_protocol_public.h"
#include "viture_version.h"

#define LOG_TAG "VitureBeastJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

constexpr float kRadToDeg = 180.0f / 3.14159265358979323846f;
constexpr float kPitchEmaAlpha = 0.25f;

std::mutex g_sdk_mtx;
XRDeviceProviderHandle g_handle = nullptr;
int g_active_imu_mode = -1;
int g_active_product_id = 0;
std::atomic<float> g_latest_pitch_deg{0.0f};
std::atomic<bool> g_has_pitch_sample{false};
std::atomic<bool> g_logged_first_imu{false};

void record_pitch_sample(float raw_pitch, const char* source) {
    if (!std::isfinite(raw_pitch)) return;
    const bool had_sample = g_has_pitch_sample.load(std::memory_order_relaxed);
    const float filtered =
        had_sample
            ? (g_latest_pitch_deg.load(std::memory_order_relaxed) * (1.0f - kPitchEmaAlpha) + raw_pitch * kPitchEmaAlpha)
            : raw_pitch;
    g_latest_pitch_deg.store(filtered, std::memory_order_relaxed);
    g_has_pitch_sample.store(true, std::memory_order_release);
    if (!g_logged_first_imu.exchange(true, std::memory_order_relaxed)) {
        LOGI("First Beast IMU sample (%s): pitch=%.1f deg", source, filtered);
    }
}

void imu_pose_cb(float* data, uint64_t /*timestamp*/) {
    if (!data) return;
    const float qw = data[3];
    const float qx = data[4];
    const float qy = data[5];
    const float qz = data[6];
    const float qnorm = qw * qw + qx * qx + qy * qy + qz * qz;
    float pitch_deg;
    if (std::isfinite(qnorm) && qnorm > 0.5f) {
        const float inv = 1.0f / std::sqrt(qnorm);
        const float nw = qw * inv;
        const float nx = qx * inv;
        const float ny = qy * inv;
        const float nz = qz * inv;
        float fwd_z = 2.0f * (nx * nz - nw * ny);
        if (fwd_z > 1.0f) fwd_z = 1.0f;
        if (fwd_z < -1.0f) fwd_z = -1.0f;
        pitch_deg = std::asin(fwd_z) * kRadToDeg;
    } else {
        pitch_deg = -data[1];
    }
    record_pitch_sample(pitch_deg, "pose");
}

void imu_raw_cb(float* data, uint64_t /*timestamp*/, uint64_t /*vsync*/) {
    if (!data) return;
    const float ax = data[3];
    const float ay = data[4];
    const float az = data[5];
    const float horiz = std::sqrt(ay * ay + az * az);
    const float norm = std::sqrt(ax * ax + horiz * horiz);
    if (!std::isfinite(norm) || norm < 0.01f) return;
    const float raw_pitch = std::atan2(ax, horiz) * kRadToDeg;
    record_pitch_sample(raw_pitch, "raw");
}

int try_open_imu_mode(XRDeviceProviderHandle handle, int product_id, int imu_mode) {
    const uint8_t freqs[] = {
        VITURE_IMU_FREQUENCY_LOW,
        VITURE_IMU_FREQUENCY_MEDIUM_LOW,
        VITURE_IMU_FREQUENCY_MEDIUM,
        VITURE_IMU_FREQUENCY_MEDIUM_HIGH,
        VITURE_IMU_FREQUENCY_HIGH,
    };
    for (uint8_t freq : freqs) {
        if (xr_device_provider_is_product_support_imu_frequency(product_id, imu_mode, freq) == 1) {
            int rc = xr_device_provider_open_imu(handle, static_cast<uint8_t>(imu_mode), freq);
            if (rc == VITURE_GLASSES_SUCCESS) {
                LOGI("Opened Beast IMU mode=%d freq=%u", imu_mode, static_cast<unsigned>(freq));
                return VITURE_GLASSES_SUCCESS;
            }
            LOGE("open_imu failed mode=%d freq=%u rc=%d", imu_mode, static_cast<unsigned>(freq), rc);
        }
    }
    int fallback_rc = xr_device_provider_open_imu(handle, static_cast<uint8_t>(imu_mode), VITURE_IMU_FREQUENCY_LOW);
    if (fallback_rc == VITURE_GLASSES_SUCCESS) {
        LOGI("Opened Beast IMU mode=%d with default LOW freq", imu_mode);
    }
    return fallback_rc;
}

void destroy_handle_locked() {
    if (!g_handle) return;
    if (g_active_imu_mode >= 0) {
        xr_device_provider_close_imu(g_handle, static_cast<uint8_t>(g_active_imu_mode));
        g_active_imu_mode = -1;
    }
    xr_device_provider_stop(g_handle);
    xr_device_provider_shutdown(g_handle);
    xr_device_provider_destroy(g_handle);
    g_handle = nullptr;
    g_active_product_id = 0;
    g_has_pitch_sample.store(false, std::memory_order_relaxed);
    g_logged_first_imu.store(false, std::memory_order_relaxed);
}

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeGetVersion(JNIEnv* env, jobject) {
    const char* version = GetVersionString();
    return env->NewStringUTF(version ? version : "");
}

JNIEXPORT jboolean JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeOpen(JNIEnv*, jobject, jint productId, jint fd) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    destroy_handle_locked();

    XRDeviceProviderHandle handle = xr_device_provider_create(productId, fd);
    if (!handle) {
        LOGE("xr_device_provider_create failed pid=0x%04x fd=%d", productId, fd);
        return JNI_FALSE;
    }
    xr_device_provider_register_imu_pose_callback(handle, imu_pose_cb);
    xr_device_provider_register_imu_raw_callback(handle, imu_raw_cb);

    int rc = xr_device_provider_initialize(handle, nullptr, nullptr);
    if (rc != VITURE_GLASSES_SUCCESS) {
        LOGE("xr_device_provider_initialize failed rc=%d", rc);
        xr_device_provider_destroy(handle);
        return JNI_FALSE;
    }
    rc = xr_device_provider_start(handle);
    if (rc != VITURE_GLASSES_SUCCESS) {
        LOGE("xr_device_provider_start failed rc=%d", rc);
        xr_device_provider_shutdown(handle);
        xr_device_provider_destroy(handle);
        return JNI_FALSE;
    }

    g_handle = handle;
    g_active_product_id = productId;
    g_has_pitch_sample.store(false, std::memory_order_relaxed);
    g_logged_first_imu.store(false, std::memory_order_relaxed);
    int mode_rc = xr_device_provider_native_set_mode(g_handle, 1);

    int imu_rc = try_open_imu_mode(g_handle, productId, VITURE_IMU_MODE_POSE);
    if (imu_rc == VITURE_GLASSES_SUCCESS) {
        g_active_imu_mode = VITURE_IMU_MODE_POSE;
    } else {
        imu_rc = try_open_imu_mode(g_handle, productId, VITURE_IMU_MODE_RAW);
        if (imu_rc == VITURE_GLASSES_SUCCESS) {
            g_active_imu_mode = VITURE_IMU_MODE_RAW;
        }
    }
    LOGI("Opened VITURE Beast pid=0x%04x fd=%d native_rc=%d imu_mode=%d imu_rc=%d",
         productId, fd, mode_rc, g_active_imu_mode, imu_rc);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeClose(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    destroy_handle_locked();
}

JNIEXPORT jboolean JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeHasPitchSample(JNIEnv*, jobject) {
    return g_has_pitch_sample.load(std::memory_order_acquire) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jfloat JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeGetLatestPitchDegrees(JNIEnv*, jobject) {
    return g_latest_pitch_deg.load(std::memory_order_relaxed);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetOperatingMode(JNIEnv*, jobject, jint mode) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    return xr_device_provider_native_set_mode(g_handle, mode);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetDof(JNIEnv*, jobject, jint dof) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    return xr_device_provider_native_set_dof(g_handle, dof);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetSideMode(JNIEnv*, jobject, jint sideMode) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    return xr_device_provider_native_set_side_mode(g_handle, sideMode);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetDisplayMode(JNIEnv*, jobject, jint nativeMode) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    return xr_device_provider_native_set_display_mode(g_handle, nativeMode);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetBypassDisplayMode(JNIEnv*, jobject, jint bypassMode) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    return xr_device_provider_set_display_mode(g_handle, bypassMode);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetDisplaySize(JNIEnv*, jobject, jint sizePreset) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    return xr_device_provider_native_set_display_size(g_handle, sizePreset);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetDisplayDistance(JNIEnv*, jobject, jint distance) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    return xr_device_provider_native_set_display_distance(g_handle, distance);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetFilmVoltage(JNIEnv*, jobject, jfloat voltage) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    return xr_device_provider_set_film_mode(g_handle, voltage);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeRecenterDof(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    return xr_device_provider_native_recenter_dof(g_handle);
}

JNIEXPORT jboolean JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeFallbackToRawImu(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle || g_has_pitch_sample.load(std::memory_order_acquire) || g_active_imu_mode != VITURE_IMU_MODE_POSE) {
        return JNI_FALSE;
    }
    xr_device_provider_close_imu(g_handle, VITURE_IMU_MODE_POSE);
    g_active_imu_mode = -1;
    int rc = try_open_imu_mode(g_handle, g_active_product_id, VITURE_IMU_MODE_RAW);
    if (rc == VITURE_GLASSES_SUCCESS) {
        g_active_imu_mode = VITURE_IMU_MODE_RAW;
        LOGI("Switched Beast IMU from silent POSE to RAW fallback");
        return JNI_TRUE;
    }
    LOGE("Beast RAW IMU fallback failed rc=%d", rc);
    return JNI_FALSE;
}

JNIEXPORT jfloat JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeGetFilmVoltage(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return -1.0f;
    float voltage = -1.0f;
    int rc = xr_device_provider_get_film_mode(g_handle, &voltage);
    return (rc == VITURE_GLASSES_SUCCESS && std::isfinite(voltage)) ? voltage : -1.0f;
}

}  // extern "C"
