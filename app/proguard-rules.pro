# Scrcpy Client ProGuard Rules

# Keep Hilt generated code
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.lifecycle.HiltViewModelFactory { *; }

# Keep data classes for serialization
-keep class app.p3dr0.scrcpyclient.data.model.** { *; }
-keep class app.p3dr0.scrcpyclient.network.protocol.** { *; }

# Keep Kotlin metadata for reflection
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes InnerClasses

# Keep coroutines
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}

# Conscrypt
-dontwarn org.conscrypt.**
-dontwarn org.apache.harmony.xnet.provider.jsse.**
-dontwarn com.android.org.conscrypt.**
-keep class org.conscrypt.** { *; }

# Libadb
-keep class com.github.MuntashirAkon.adb.** { *; }

