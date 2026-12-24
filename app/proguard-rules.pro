# Syncora Release R8 / ProGuard Rules

# Preserve stack trace line numbers & obfuscated source file label for Firebase Crashlytics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve @Keep classes, constructors, methods, and annotations (models + JS bridges)
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,JavascriptInterface
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
    @android.webkit.JavascriptInterface <methods>;
}

# Preserve Firestore POJO serialization (constructors, fields, getters/setters)
-keep class com.syncora.app.data.** { *; }
-keepclassmembers class com.syncora.app.data.** { *; }

# WebRTC native callbacks & signaling types
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# Media3 / ExoPlayer reflection targets
-keep class androidx.media3.** { *; }

# Credential Manager & Google Identity reflection
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# OkHttp optional platform helpers
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
