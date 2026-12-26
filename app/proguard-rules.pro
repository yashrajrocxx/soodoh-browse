# Cefrium (Chromium) JNI & SDK keep rules
-keep class com.cefrium.** { *; }
-keep class org.chromium.** { *; }
-dontwarn com.cefrium.**
-dontwarn org.chromium.**

# Keep native adblock-rust JNI bridge exact class and native method names
-keep class com.soodoh.browse.engine.RustAdBlockNative { *; }

# Keep Soodoh engine public API surface readable
-keep,allowshrinking,allowoptimization class com.soodoh.browse.engine.** { *; }

# Strip debug & verbose logging in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
