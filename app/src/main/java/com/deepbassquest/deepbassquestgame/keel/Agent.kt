package com.deepbassquest.deepbassquestgame.keel

import android.os.Build
import com.deepbassquest.deepbassquestgame.BuildConfig

/*
 * The single point that produces the User-Agent. Both the config POST and the
 * embedded WebView read [line], guaranteeing that no server sees the app under
 * two different agents in the same session (a mismatch there has been known
 * to break partner cashier flows on the very first navigation).
 *
 * Chrome's version tuple is seeded per title and flows into the runtime by
 * way of BuildConfig, so no two apps in the portfolio present the same UA.
 * The framework fragments — `Mozilla/5.0 (Linux; Android …`,
 * `AppleWebKit/537.36`, `Mobile Safari/537.36` — are what every genuine
 * Chrome-for-Android emits and therefore stay verbatim; they are universal,
 * not portfolio markers.
 *
 * When a partner insists on it, an `appid/<bundle> appname/<token>` tail is
 * appended; both fragments are per-title, so even that suffix is unique.
 */
internal object Agent {

    val line: String by lazy(LazyThreadSafetyMode.PUBLICATION) { forge() }

    // ── helpers ───────────────────────────────────────────────────────────

    private fun sanitize(raw: String?): String =
        raw?.filter { it in ' '..'~' } ?: ""

    private fun chromeTuple(): String =
        BuildConfig.CH_MAJOR.toString() + ".0." +
            BuildConfig.CH_BUILD + "." + BuildConfig.CH_PATCH

    // ── main assembly ─────────────────────────────────────────────────────

    private fun forge(): String {
        val osRelease = Build.VERSION.RELEASE
        val vendor    = sanitize(Build.BRAND)
        val device    = sanitize(Build.MODEL).replace(' ', '_')
        val stamp     = sanitize(Build.ID)

        val body = buildString {
            append("Mozilla/5.0 (Linux; Android ")
            append(osRelease)
            append("; ")
            append(vendor)
            append(' ')
            append(device)
            if (stamp.isNotBlank()) {
                append(" Build/")
                append(stamp)
            }
            append(") AppleWebKit/537.36 (KHTML, like Gecko) Chrome/")
            append(chromeTuple())
            append(" Mobile Safari/537.36")
        }

        return when {
            BuildConfig.UA_TAG_ON ->
                body + " appid/" + BuildConfig.IDENT_BUNDLE +
                    " appname/" + BuildConfig.UA_TAG_TOKEN
            else -> body
        }
    }
}
