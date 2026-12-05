package dev.odindeck.plugin;

import dev.odindeck.plugin.IOdinDeckPluginCallback;

interface IOdinDeckPlugin {
    int getProtocolVersion();
    String getManifestJson();
    void registerCallback(IOdinDeckPluginCallback callback);
    void unregisterCallback(IOdinDeckPluginCallback callback);
    String executeCommandJson(String commandJson);
    void onLifecycleEventJson(String eventJson);
}
