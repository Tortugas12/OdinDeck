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

# Compile-only annotations referenced by Google Tink (androidx.security:security-crypto)
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi

# Keep Shizuku UserService instantiated via reflection in uid=2000 remote process
-keep class dev.odindeck.launcher.core.storage.ShizukuFileUserService { *; }
-keep interface dev.odindeck.launcher.core.storage.IShizukuFileService { *; }
-keep class dev.odindeck.launcher.core.storage.IShizukuFileService$** { *; }
