#include <android/log.h>
#include <atomic>
#include <cmath>
#include <dlfcn.h>
#include <jni.h>
#include <mutex>

#include "viture_device.h"
#include "viture_glasses_provider.h"
#include "viture_protocol_public.h"
#include "viture_version.h"

#ifndef VITURE_CALLBACK_ID_WEAR_STATUS
#define VITURE_CALLBACK_ID_WEAR_STATUS 5
#endif

#define LOG_TAG "VitureBeastJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

constexpr float kRadToDeg = 180.0f / 3.14159265358979323846f;
constexpr float kAccelEmaAlpha = 0.25f;
constexpr float kMinSagittalRatio = 0.15f;

std::mutex g_sdk_mtx;
XRDeviceProviderHandle g_handle = nullptr;
int g_active_imu_mode = -1;
int g_active_product_id = 0;

std::atomic<float> g_latest_pitch_deg{0.0f};
std::atomic<float> g_filtered_ax{0.0f};
std::atomic<float> g_filtered_ay{0.0f};
std::atomic<float> g_filtered_az{0.0f};
std::atomic<bool> g_has_accel_sample{false};
std::atomic<bool> g_has_pitch_sample{false};
std::atomic<bool> g_logged_first_imu{false};
std::atomic<int> g_hw_dof_event{-1};
std::atomic<int> g_hw_film_event{-1};
using GetWearStatusFn = int (*)(XRDeviceProviderHandle, uint8_t*);
std::atomic<int> g_wear_status{-1};  // -1 = unsupported/unknown, 0 = off-head, 1 = worn

void query_initial_wear_status_locked() {
    g_wear_status.store(-1, std::memory_order_release);
    if (!g_handle) return;
    auto* fn = reinterpret_cast<GetWearStatusFn>(dlsym(RTLD_DEFAULT, "xr_device_provider_get_wear_status"));
    if (!fn) return;
    uint8_t worn = 0;
    const int rc = fn(g_handle, &worn);
    if (rc == VITURE_GLASSES_SUCCESS) {
        g_wear_status.store(worn != 0 ? 1 : 0, std::memory_order_release);
        LOGI("Initial Beast wear status=%u", static_cast<unsigned>(worn));
    }
}

void log_rc_if_failed(const char* op, int rc) {
    if (rc != VITURE_GLASSES_SUCCESS) {
        LOGE("%s failed rc=%d", op, rc);
    }
}

void state_cb(int glass_state_id, int glass_value) {
    if (glass_state_id == VITURE_CALLBACK_ID_NATIVE_DOF) {
        g_hw_dof_event.store(glass_value, std::memory_order_release);
        LOGI("Hardware state callback: NATIVE_DOF=%d", glass_value);
    } else if (glass_state_id == VITURE_CALLBACK_ID_ELECTROCHROMIC_FILM) {
        g_hw_film_event.store(glass_value, std::memory_order_release);
        LOGI("Hardware state callback: FILM=%d", glass_value);
    } else if (glass_state_id == VITURE_CALLBACK_ID_WEAR_STATUS) {
        g_wear_status.store(glass_value != 0 ? 1 : 0, std::memory_order_release);
        LOGI("Hardware state callback: WEAR_STATUS=%d", glass_value);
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
    if (!std::isfinite(pitch_deg)) return;
    g_latest_pitch_deg.store(pitch_deg, std::memory_order_relaxed);
    g_has_pitch_sample.store(true, std::memory_order_release);
    if (!g_logged_first_imu.exchange(true, std::memory_order_relaxed)) {
        LOGI("First IMU sample (pose): pitch=%.1f deg", pitch_deg);
    }
}

void imu_raw_cb(float* data, uint64_t /*timestamp*/, uint64_t /*vsync*/) {
    if (!data) return;
    const float ax = data[3];
    const float ay = data[4];
    const float az = data[5];
    if (!std::isfinite(ax) || !std::isfinite(ay) || !std::isfinite(az)) return;

    const bool had_accel = g_has_accel_sample.load(std::memory_order_relaxed);
    const float fx = had_accel ? (g_filtered_ax.load(std::memory_order_relaxed) * (1.0f - kAccelEmaAlpha) + ax * kAccelEmaAlpha) : ax;
    const float fy = had_accel ? (g_filtered_ay.load(std::memory_order_relaxed) * (1.0f - kAccelEmaAlpha) + ay * kAccelEmaAlpha) : ay;
    const float fz = had_accel ? (g_filtered_az.load(std::memory_order_relaxed) * (1.0f - kAccelEmaAlpha) + az * kAccelEmaAlpha) : az;
    g_filtered_ax.store(fx, std::memory_order_relaxed);
    g_filtered_ay.store(fy, std::memory_order_relaxed);
    g_filtered_az.store(fz, std::memory_order_relaxed);
    g_has_accel_sample.store(true, std::memory_order_release);

    const float norm = std::sqrt(fx * fx + fy * fy + fz * fz);
    if (!std::isfinite(norm) || norm < 0.01f) return;

    // On VITURE Beast raw IMU, X is lateral (roll); pitch lies in the (Y, Z) sagittal plane.
    // -atan2(fz, fy) yields downward-negative delta in both (Y=Up, Z=Back) and (Y=Fwd, Z=Up) frames.
    const float sagittal = std::sqrt(fy * fy + fz * fz);
    if (sagittal >= kMinSagittalRatio * norm) {
        const float pitch_deg = -std::atan2(fz, fy) * kRadToDeg;
        if (std::isfinite(pitch_deg)) {
            g_latest_pitch_deg.store(pitch_deg, std::memory_order_relaxed);
            g_has_pitch_sample.store(true, std::memory_order_release);
            if (!g_logged_first_imu.exchange(true, std::memory_order_relaxed)) {
                LOGI("First Beast IMU sample (raw): pitch=%.1f deg accel=(%.2f, %.2f, %.2f)", pitch_deg, fx, fy, fz);
            }
        }
    }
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
    xr_device_provider_register_state_callback(g_handle, nullptr);
    if (g_active_imu_mode >= 0) {
        xr_device_provider_close_imu(g_handle, static_cast<uint8_t>(g_active_imu_mode));
        g_active_imu_mode = -1;
    }
    xr_device_provider_stop(g_handle);
    xr_device_provider_shutdown(g_handle);
    xr_device_provider_destroy(g_handle);
    g_handle = nullptr;
    g_active_product_id = 0;
    g_has_accel_sample.store(false, std::memory_order_relaxed);
    g_has_pitch_sample.store(false, std::memory_order_relaxed);
    g_logged_first_imu.store(false, std::memory_order_relaxed);
    g_hw_dof_event.store(-1, std::memory_order_relaxed);
    g_hw_film_event.store(-1, std::memory_order_relaxed);
    g_wear_status.store(-1, std::memory_order_relaxed);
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
    xr_device_provider_register_imu_raw_callback(handle, imu_raw_cb);
    xr_device_provider_register_imu_pose_callback(handle, imu_pose_cb);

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
    g_has_accel_sample.store(false, std::memory_order_relaxed);
    g_has_pitch_sample.store(false, std::memory_order_relaxed);
    g_logged_first_imu.store(false, std::memory_order_relaxed);
    g_hw_dof_event.store(-1, std::memory_order_relaxed);
    g_hw_film_event.store(-1, std::memory_order_relaxed);
    g_wear_status.store(-1, std::memory_order_relaxed);

    xr_device_provider_register_state_callback(g_handle, state_cb);
    query_initial_wear_status_locked();
    const int supports_native_dof = xr_device_provider_is_product_support_native_dof(productId);
    const int mode_rc = supports_native_dof == 1 ? xr_device_provider_native_set_mode(g_handle, 1) : VITURE_GLASSES_SUCCESS;
    log_rc_if_failed("native_set_mode(1)", mode_rc);

    // Beast / Phantom Beast firmware emits raw IMU only; open RAW directly to avoid silent POSE mode.
    const int primary_mode = (supports_native_dof == 1) ? VITURE_IMU_MODE_RAW : VITURE_IMU_MODE_POSE;
    const int secondary_mode = (supports_native_dof == 1) ? VITURE_IMU_MODE_POSE : VITURE_IMU_MODE_RAW;
    int imu_rc = try_open_imu_mode(g_handle, productId, primary_mode);
    if (imu_rc == VITURE_GLASSES_SUCCESS) {
        g_active_imu_mode = primary_mode;
    } else {
        imu_rc = try_open_imu_mode(g_handle, productId, secondary_mode);
        if (imu_rc == VITURE_GLASSES_SUCCESS) {
            g_active_imu_mode = secondary_mode;
        }
    }
    LOGI("Opened VITURE pid=0x%04x fd=%d native_dof=%d mode_rc=%d imu_mode=%d imu_rc=%d",
         productId, fd, supports_native_dof, mode_rc, g_active_imu_mode, imu_rc);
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

JNIEXPORT jfloatArray JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeGetLatestImuAxes(JNIEnv* env, jobject) {
    jfloatArray out = env->NewFloatArray(4);
    if (!out) return nullptr;
    const float vals[4] = {
        g_latest_pitch_deg.load(std::memory_order_relaxed),
        g_filtered_ax.load(std::memory_order_relaxed),
        g_filtered_ay.load(std::memory_order_relaxed),
        g_filtered_az.load(std::memory_order_relaxed),
    };
    env->SetFloatArrayRegion(out, 0, 4, vals);
    return out;
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeGetDof(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    return xr_device_provider_native_get_dof(g_handle);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeConsumeHardwareDof(JNIEnv*, jobject) {
    return g_hw_dof_event.exchange(-1, std::memory_order_acq_rel);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeConsumeHardwareFilm(JNIEnv*, jobject) {
    return g_hw_film_event.exchange(-1, std::memory_order_acq_rel);
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetOperatingMode(JNIEnv*, jobject, jint mode) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    const int rc = xr_device_provider_native_set_mode(g_handle, mode);
    log_rc_if_failed("native_set_mode", rc);
    return rc;
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetDof(JNIEnv*, jobject, jint dof) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    const int rc = xr_device_provider_native_set_dof(g_handle, dof);
    log_rc_if_failed("native_set_dof", rc);
    return rc;
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetSideMode(JNIEnv*, jobject, jint sideMode) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    const int rc = xr_device_provider_native_set_side_mode(g_handle, sideMode);
    log_rc_if_failed("native_set_side_mode", rc);
    return rc;
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetDisplayMode(JNIEnv*, jobject, jint nativeMode) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    const int rc = xr_device_provider_native_set_display_mode(g_handle, nativeMode);
    log_rc_if_failed("native_set_display_mode", rc);
    return rc;
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetBypassDisplayMode(JNIEnv*, jobject, jint bypassMode) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    const int rc = xr_device_provider_set_display_mode(g_handle, bypassMode);
    log_rc_if_failed("set_display_mode", rc);
    return rc;
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetDisplaySize(JNIEnv*, jobject, jint sizePreset) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    const int rc = xr_device_provider_native_set_display_size(g_handle, sizePreset);
    log_rc_if_failed("native_set_display_size", rc);
    return rc;
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetDisplayDistance(JNIEnv*, jobject, jint distance) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    const int rc = xr_device_provider_native_set_display_distance(g_handle, distance);
    log_rc_if_failed("native_set_display_distance", rc);
    return rc;
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeSetFilmVoltage(JNIEnv*, jobject, jfloat voltage) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    const int rc = xr_device_provider_set_film_mode(g_handle, voltage);
    log_rc_if_failed("set_film_mode", rc);
    return rc;
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeRecenterDof(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return VITURE_GLASSES_ERROR_USB_UNAVAILABLE;
    const int rc = xr_device_provider_native_recenter_dof(g_handle);
    log_rc_if_failed("native_recenter_dof", rc);
    return rc;
}

JNIEXPORT jfloat JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeBridge_nativeGetFilmVoltage(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_sdk_mtx);
    if (!g_handle) return -1.0f;
    float voltage = -1.0f;
    int rc = xr_device_provider_get_film_mode(g_handle, &voltage);
    return (rc == VITURE_GLASSES_SUCCESS && std::isfinite(voltage)) ? voltage : -1.0f;
}

JNIEXPORT jint JNICALL
Java_dev_odindeck_plugin_viturebeast_VitureNativeWearBridge_nativeGetWearStatus(JNIEnv*, jobject) {
    return g_wear_status.load(std::memory_order_acquire);
}

}  // extern "C"
