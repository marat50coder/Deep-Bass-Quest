plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    // Firebase Cloud Messaging plugin. Applied by :app only when a
    // google-services.json is present, so the project still builds before the
    // Firebase credentials arrive.
    id("com.google.gms.google-services") version "4.4.2" apply false
}
