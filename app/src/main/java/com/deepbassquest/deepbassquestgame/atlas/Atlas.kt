package com.deepbassquest.deepbassquestgame.atlas

import com.deepbassquest.deepbassquestgame.BuildConfig
import com.deepbassquest.deepbassquestgame.hold.Unmask

/*
 * Read-only façade over the per-title identity the build wrote into
 * BuildConfig. Carries no logic of its own — every member is a thin bridge to
 * a BuildConfig field or to [Unmask]. To change any of these, edit
 * tide.properties (or rotate the seed) and rebuild; never edit here.
 */
object Atlas {

    // ── identity ────────────────────────────────────────────────────────
    val bundleId: String = BuildConfig.IDENT_BUNDLE
    val label: String    = BuildConfig.IDENT_LABEL
    val uaToken: String  = BuildConfig.UA_TAG_TOKEN

    // ── seed-driven timings ────────────────────────────────────────────
    val attrFirstMs: Long = BuildConfig.T_ATTR_FIRST_MS
    val attrBackMs: Long  = BuildConfig.T_ATTR_BACK_MS
    val deepLinkMs: Long  = BuildConfig.T_DEEPLINK_MS
    val configMs: Long    = BuildConfig.T_CONFIG_MS
    val graceMs: Long     = BuildConfig.T_GRACE_MS
    val insetMs: Long     = BuildConfig.T_INSET_MS
    val pulseMs: Long     = BuildConfig.T_PULSE_MS
    val snoozeSec: Long   = BuildConfig.TTL_SNOOZE_S
    val hopBudget: Int    = BuildConfig.HOP_BUDGET

    // ── masked secrets ─────────────────────────────────────────────────
    fun endpoint(): String        = Unmask.text(BuildConfig.CRYPT_ENDPOINT)
    fun trackerKey(): String      = Unmask.text(BuildConfig.CRYPT_TRACKER)
    fun firebaseProject(): String = Unmask.text(BuildConfig.CRYPT_FBPROJ)

    // ── debug override (release forces this empty) ─────────────────────
    val forcedUrl: String get() = BuildConfig.FORCE_URL
}
