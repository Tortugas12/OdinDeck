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
constexpr float kPitchEmaAlpha = 0.2f;

std::mutex g_sdk_mtx;
XRDeviceProviderHandle g_handle = nullptr;
std::atomic<float> g_latest_pitch_deg{0.0f};
std::atomic<bool> g_has_pitch_sample{false};
std::atomic<bool> g_logged_first_raw{false};

void imu_raw_cb(float* data, uint64_t /*timestamp*/, uint64_t /*vsync*/) {
    if (!data) return;
    // Beast raw IMU layout: [gx, gy, gz, ax, ay, az, mx, my, mz, temp] in NWU frame.
    const float ax = data[3];
    const float ay = data[4];
    const float az = data[5];
    const float horiz = std::sqrt(ay * ay + az * az);
    const float norm = std::sqrt(ax * ax + horiz * horiz);
    if (!std::isfinite(norm) || norm < 0.01f) return;

    // In NWU (X forward, Y left, Z up), tilting nose down yields negative ax -> negative pitch_deg.
    const float raw_pitch = std::atan2(ax, horiz) * kRadToDeg;
    const bool had_sample = g_has_pitch_sample.load(std::memory_order_relaxed);
    const float filtered =
        had_sample
            ? (g_latest_pitch_deg.load(std::memory_order_relaxed) * (1.0f - kPitchEmaAlpha) + raw_pitch * kPitchEmaAlpha)
            : raw_pitch;
    g_latest_pitch_deg.store(filtered, std::memory_order_relaxed);
    g_has_pitch_sample.store(true, std::memory_order_release);
    if (!g_logged_first_raw.exchange(true, std::memory_order_relaxed)) {
        LOGI("First Beast raw IMU sample: accel=(%.3f, %.3f, %.3f) pitch=%.1f deg", ax, ay, az, filtered);
    }
}

void destroy_handle_locked() {
    if (!g_handle) return;
    xr_device_provider_close_imu(g_handle, VITURE_IMU_MODE_RAW);
    xr_device_provider_stop(g_handle);
    xr_device_provider_shutdown(g_handle);
    xr_device_provider_destroy(g_handle);
    g_handle = nullptr;
    g_has_pitch_sample.store(false, std::memory_order_relaxed);
    g_logged_first_raw.store(false, std::memory_order_relaxed);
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
    g_has_pitch_sample.store(false, std::memory_order_relaxed);
    g_logged_first_raw.store(false, std::memory_order_relaxed);
    // Keep Beast in native mode (1) so 0DoF/3DoF/Follow, Display Size, Distance, 3D SBS & UltraWide all work.
    int mode_rc = xr_device_provider_native_set_mode(g_handle, 1);
    xr_device_provider_register_imu_raw_callback(g_handle, imu_raw_cb);
    int imu_rc = xr_device_provider_open_imu(g_handle, VITURE_IMU_MODE_RAW, VITURE_IMU_FREQUENCY_LOW);
    LOGI("Opened VITURE Beast pid=0x%04x fd=%d native_rc=%d raw_imu_rc=%d", productId, fd, mode_rc, imu_rc);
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

}  // extern "C"
