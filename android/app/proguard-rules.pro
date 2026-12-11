# Keep Kotlinx Serialization generated serializers
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class dev.odindeck.launcher.**$$serializer { *; }

# Compile-only annotations referenced by Google Tink (androidx.security:security-crypto)
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi

# Keep Shizuku UserService instantiated via reflection in uid=2000 remote process
-keep class dev.odindeck.launcher.core.storage.ShizukuFileUserService { *; }
-keep interface dev.odindeck.launcher.core.storage.IShizukuFileService { *; }
-keep class dev.odindeck.launcher.core.storage.IShizukuFileService$** { *; }
