# Keep Kotlinx Serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.odindeck.launcher.**$$serializer { *; }
-keepclassmembers class dev.odindeck.launcher.** {
    *** Companion;
}
-keepclasseswithmembers class dev.odindeck.launcher.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Retrofit service interfaces
-keepattributes Signature, Exceptions
-keep class dev.odindeck.launcher.data.** { *; }
