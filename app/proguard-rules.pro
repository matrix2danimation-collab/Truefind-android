# R8 rules for the Play Store build (bundleRelease -PtfStore=true; launch, 15 Dec 2026).
# R8 leaves out unused code and pictures, and takes the debug logs out. Our own code keeps its names on purpose:
# App Health (the admin panel) gets crash reports straight from phones and must be able to read them. Money,
# coins and checks all run on the server, so hiding our names would protect nothing.
-keepnames class app.truefind.android.** { *; }
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod

# the website's JavaScript calls these by name
-keepclassmembers class app.truefind.android.WebBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Agora (calls, Live Dance, game voice) and WebRTC (video lounges) call into Java from native code by name
-keep class io.agora.** { *; }
-dontwarn io.agora.**
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# AndroidSVG (icons)
-keep class com.caverock.androidsvg.** { *; }
-dontwarn com.caverock.androidsvg.**

# no debug logs in the Play build (warnings and errors stay)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
