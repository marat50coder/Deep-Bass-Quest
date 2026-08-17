# ── Attribute preservation (crash reports remain readable) ─────────────
-keepattributes *Annotation*,Signature,EnclosingMethod,InnerClasses
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ── WebView JS bridge ──────────────────────────────────────────────────
# @JavascriptInterface methods are called by name from injected JS; R8
# must not rename nor strip them.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# ── BuildConfig (compile-time constants referenced across the app) ─────
-keep class com.deepbassquest.deepbassquestgame.BuildConfig { *; }

# ── ViewModel constructor (androidx.lifecycle ships consumer rules, but
#    an explicit keep guards against future R8 aggressiveness). ─────────
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}

# ── Firebase ───────────────────────────────────────────────────────────
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.firebase.**

# ── AppsFlyer + install referrer ───────────────────────────────────────
-keep class com.appsflyer.** { *; }
-keep class com.android.installreferrer.** { *; }
-dontwarn com.appsflyer.**

# ── OkHttp / Okio ──────────────────────────────────────────────────────
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-keep class okhttp3.** { *; }

# ── security-crypto (uses reflection for the master-key adapter) ───────
-keep class androidx.security.crypto.** { *; }

# ── Strip debug/verbose platform logs in release. Beacon itself is
#    guarded by BuildConfig.DEBUG (const → R8 folds the branch out),
#    so this is only a last-ditch net for third-party code paths. ───────
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
}

# NOTE — we deliberately do NOT keep the whole
# `com.deepbassquest.deepbassquestgame.**` tree. All manifest-declared
# activities/services (HarborGate, DeckView, ConsentDeck, AdriftDeck,
# MainActivity, SonarService, TideApplication) are auto-kept by AGP from
# the manifest and their names get rewritten in both the DEX and the
# manifest. Everything else — helpers, data classes, wrappers — is free
# to be renamed to `a`, `b`, `c`. That is the whole point of shipping R8
# on: what a static scanner sees is not our class hierarchy but a graph
# with no readable identifiers.
