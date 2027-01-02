# Cefrium (Chromium) JNI & SDK keep rules.
# Cefrium AAR ships its own consumer proguard.txt for @UsedByReflection, @DoNotInline,
# Parcelables, and com.cefrium.**; keep only the exact org.chromium.** classes we call directly
# so R8 can shrink unused Chromium Java code and avoid warnings on dead classes.
-keep class com.cefrium.** { *; }
-keep class org.chromium.base.CommandLine { *; }
-keep class org.chromium.cc.mojom.RootScrollOffsetUpdateFrequency { *; }
-keep class org.chromium.chrome.browser.WarmupManager { *; }
-keep class org.chromium.chrome.browser.prefetch.settings.PreloadPagesSettingsBridge { *; }
-keep class org.chromium.chrome.browser.profiles.Profile { *; }
-keep class org.chromium.chrome.browser.profiles.ProfileManager { *; }
-keep class org.chromium.chrome.browser.safe_browsing.SafeBrowsingBridge { *; }
-keep class org.chromium.components.prefs.PrefService { *; }
-keep class org.chromium.components.user_prefs.UserPrefs { *; }
-keep class org.chromium.content_public.browser.BrowserContextHandle { *; }
-keep class org.chromium.content_public.browser.GestureListenerManager { *; }
-keep class org.chromium.content_public.browser.GestureStateListener { *; }
-keep class org.chromium.content_public.browser.NavigationController { *; }
-keep class org.chromium.content_public.browser.RenderCoordinates { *; }
-keep class org.chromium.content_public.browser.WebContents { *; }

# Keep AndroidX Credential Manager & Chromium WebAuthn / AutofillProvider bridges
# so passkeys (navigator.credentials) and third-party password managers work in release builds.
-keep class androidx.credentials.** { *; }
-keep class org.chromium.components.webauthn.** { *; }
-keep class org.chromium.components.autofill.AutofillProvider { *; }
-keep class org.chromium.components.autofill.AutofillManagerWrapper { *; }
-keep class org.chromium.components.embedder_support.view.ContentViewRenderView { *; }
-keep class org.chromium.ui.OverscrollAction { *; }
-keep class org.chromium.ui.OverscrollRefreshHandler { *; }
-dontwarn com.cefrium.**
-dontwarn org.chromium.**

# Keep native adblock-rust JNI bridge exact class and native method names
-keep class com.cohra.browser.engine.RustAdBlockNative { *; }

# Strip debug & verbose logging in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
