# R8 / ProGuard rules for Der Fuchs Gewaltmarsch (:app)

# Preserve generic signatures and annotations required by Gson, Room, and kotlinx.serialization
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Keep all shared :core domain models & export envelopes serialized via Gson and kotlinx.serialization
-keep class com.example.derfuchsgewaltmarsch.core.models.** { *; }
-keep class com.example.derfuchsgewaltmarsch.core.export.** { *; }
-keep class com.example.derfuchsgewaltmarsch.core.sync.** { *; }
-keep class com.example.derfuchsgewaltmarsch.db.** { *; }

# Keep Gson TypeToken subclasses
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Keep kotlinx.serialization generated serializers & companions
-keepclassmembers class **$Companion {
    *** serializer(...);
}
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}

# Keep MapLibre native callbacks if needed
-dontwarn org.maplibre.**
-keep class org.maplibre.** { *; }

# Strip verbose/debug Log calls in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
