-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class dev.odindeck.plugin.**$$serializer { *; }
-keepclassmembers class dev.odindeck.plugin.** {
    *** Companion;
}
-keepclasseswithmembers class dev.odindeck.plugin.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep interface dev.odindeck.plugin.IOdinDeckPlugin { *; }
-keep interface dev.odindeck.plugin.IOdinDeckPluginCallback { *; }
