package com.deepbassquest.deepbassquestgame.hold

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.deepbassquest.deepbassquestgame.BuildConfig
import com.deepbassquest.deepbassquestgame.atlas.RouteMode
import com.deepbassquest.deepbassquestgame.keel.Beacon

/*
 * Persistent state carrier for the gray flow, split over a pair of stores:
 *   • an ordinary [SharedPreferences] for boolean flags and long timestamps,
 *   • an [EncryptedSharedPreferences] for URLs (destination + cold push).
 *
 * Every file and key name arrives from BuildConfig, which the build produces
 * from the per-title seed — no two shipped titles collide on so much as a
 * preference filename. Should the encrypted store fail to open, URLs are
 * cached in-process only; a URL from a prior launch is never fallen back onto
 * plaintext prefs on this device.
 */
class StowStore(ctx: Context) {

    // ─────────── stores ───────────

    private val plainBox: SharedPreferences =
        ctx.getSharedPreferences(BuildConfig.STORE_OPEN, Context.MODE_PRIVATE)

    private val vault: SharedPreferences? = runCatching {
        val mk = MasterKey.Builder(ctx)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            ctx,
            BuildConfig.STORE_LOCK,
            mk,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.onFailure {
        Beacon.warn(TAG, "vault init failed — URLs will stay in RAM this run", it)
    }.getOrNull()

    /** RAM-only fallback when the vault refuses to open. */
    private val ramCache = HashMap<String, String?>()

    private fun readVault(key: String): String? = when (val v = vault) {
        null -> ramCache[key]
        else -> v.getString(key, null)
    }

    private fun writeVault(key: String, value: String?) {
        val v = vault
        if (v == null) {
            ramCache[key] = value
            return
        }
        v.edit().apply {
            when (value) {
                null -> remove(key)
                else -> putString(key, value)
            }
        }.apply()
    }

    // ─────────── FCM token ───────────

    var fcmToken: String?
        get() = readVault(BuildConfig.F_TOKEN)
        set(v) = writeVault(BuildConfig.F_TOKEN, v)

    // ─────────── keyboard rest heights, per orientation ───────────

    fun keyboardRest(portrait: Boolean): Int =
        plainBox.getInt(kbdKeyFor(portrait), 0)

    fun rememberKeyboardRest(portrait: Boolean, height: Int) {
        plainBox.edit().putInt(kbdKeyFor(portrait), height).apply()
    }

    private fun kbdKeyFor(portrait: Boolean): String =
        if (portrait) BuildConfig.F_KBP else BuildConfig.F_KBL

    // ─────────── notification bookkeeping ───────────

    var snoozeUntil: Long
        get() = plainBox.getLong(BuildConfig.F_SNOOZE, 0L)
        set(v) = plainBox.edit().putLong(BuildConfig.F_SNOOZE, v).apply()

    var notifGranted: Boolean
        get() = plainBox.getBoolean(BuildConfig.F_GRANT, false)
        set(v) = plainBox.edit().putBoolean(BuildConfig.F_GRANT, v).apply()

    var notifOsDenied: Boolean
        get() = plainBox.getBoolean(BuildConfig.F_OSDENY, false)
        set(v) = plainBox.edit().putBoolean(BuildConfig.F_OSDENY, v).apply()

    /** Written only where the OS dialog is really launched — a Skip must never flip it. */
    var notifOsAsked: Boolean
        get() = plainBox.getBoolean(BuildConfig.F_OSASK, false)
        set(v) = plainBox.edit().putBoolean(BuildConfig.F_OSASK, v).apply()

    fun snoozeConsent() {
        snoozeUntil = System.currentTimeMillis() / 1000 + BuildConfig.TTL_SNOOZE_S
    }

    /**
     * Whether the consent card is worth putting on screen. The card is only a
     * door to the OS dialog, so it earns its slot only while the dialog can
     * still lead somewhere. The OS itself — not just the flags kept here — is
     * consulted so a player who muted notifications in system settings, away
     * from the app, is caught. Requires an Activity because that is what
     * [Activity.shouldShowRequestPermissionRationale] wants.
     */
    fun consentDue(activity: Activity): Boolean {
        if (notifGranted || notifOsDenied) return false
        if (systemAlreadyGrants(activity)) {
            notifGranted = true
            return false
        }
        if (systemHardRefuse(activity)) {
            notifOsDenied = true
            Beacon.info(TAG, "system-level mute detected — suppressing consent card")
            return false
        }
        return System.currentTimeMillis() / 1000 >= snoozeUntil
    }

    private fun systemAlreadyGrants(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /*
     * On API 33+, "refused for good" reads identically to "never asked" unless
     * [notifOsAsked] separates them — and that flag must be set from the OS
     * ask itself; setting it where the screen is drawn would let a Skip masquerade
     * as a hard refusal on the following launch. Below API 33 there is no
     * permission and notifications ship on, so seeing them off is the player's
     * own doing.
     */
    private fun systemHardRefuse(activity: Activity): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
            notifOsAsked && !activity.shouldShowRequestPermissionRationale(
                Manifest.permission.POST_NOTIFICATIONS
            )
        else -> !NotificationManagerCompat.from(activity).areNotificationsEnabled()
    }

    // ─────────── one-shot cold push URL ───────────

    var coldPush: String?
        get() = readVault(BuildConfig.F_COLD)
        set(v) = writeVault(BuildConfig.F_COLD, v)

    fun takeColdPush(): String? {
        val held = coldPush
        coldPush = null
        return held
    }

    // ─────────── destination URL + freshness window ───────────

    var destination: String?
        get() = readVault(BuildConfig.F_DEST)
        set(v) = writeVault(BuildConfig.F_DEST, v)

    var expiresAt: Long
        get() = plainBox.getLong(BuildConfig.F_TTL, 0L)
        set(v) = plainBox.edit().putLong(BuildConfig.F_TTL, v).apply()

    fun destinationLive(): Boolean {
        val url = destination
        if (url.isNullOrBlank()) return false
        val cutoff = expiresAt
        return cutoff == 0L || System.currentTimeMillis() / 1000 < cutoff
    }

    // ─────────── route mode (state machine) ───────────

    var mode: RouteMode
        get() {
            val raw = plainBox.getString(BuildConfig.F_MODE, null) ?: return RouteMode.UNSET
            return runCatching { RouteMode.valueOf(raw) }.getOrDefault(RouteMode.UNSET)
        }
        set(v) = plainBox.edit().putString(BuildConfig.F_MODE, v.name).apply()

    private companion object { const val TAG = "StowStore" }
}
