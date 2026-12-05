package dev.odindeck.plugin;

oneway interface IOdinDeckPluginCallback {
    void onPluginStateChanged(String pluginId, String stateJson);
    void onImuPitchUpdated(String pluginId, float pitchDegrees, long timestampMs);
    void onPluginError(String pluginId, String errorMessage);
    void onImuAxesUpdated(String pluginId, float pitchDegrees, float accelX, float accelY, float accelZ, long timestampMs);
}
