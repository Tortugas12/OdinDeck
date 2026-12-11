# Keep JNI native bridge methods intact in release builds
-keep class dev.odindeck.plugin.viturebeast.VitureNativeBridge {
    *;
}
-keep class dev.odindeck.plugin.viturebeast.VitureNativeWearBridge {
    *;
}
