#include <android/log.h>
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

std::mutex g_sdk_mtx;
XRDeviceProviderHandle g_handle = nullptr;
std::atomic<float> g_latest_pitch_deg{0.0f};
std::atomic<bool> g_has_pitch_sample{false};

void imu_pose_cb(float* data, uint64_t /*timestamp*/) {
    if (!data) return;
    // Gen1/Gen2 NWU pose layout: [roll, pitch, yaw, qw, qx, qy, qz]
    g_latest_pitch_deg.store(data[1], std::memory_order_relaxed);
    g_has_pitch_sample.store(true, std::memory_order_release);
}

void destroy_handle_locked() {
    if (!g_handle) return;
    xr_device_provider_close_imu(g_handle, VITURE_IMU_MODE_POSE);
    xr_device_provider_stop(g_handle);
    xr_device_provider_shutdown(g_handle);
    xr_device_provider_destroy(g_handle);
    g_handle = nullptr;
    g_has_pitch_sample.store(false, std::memory_order_relaxed);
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
    xr_device_provider_register_imu_pose_callback(g_handle, imu_pose_cb);
    int imu_rc = xr_device_provider_open_imu(g_handle, VITURE_IMU_MODE_POSE, VITURE_IMU_FREQUENCY_LOW);
    LOGI("Opened VITURE Beast pid=0x%04x fd=%d imu_rc=%d", productId, fd, imu_rc);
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
