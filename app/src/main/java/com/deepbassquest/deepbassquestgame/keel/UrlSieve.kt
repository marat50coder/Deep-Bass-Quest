package com.deepbassquest.deepbassquestgame.keel

import android.net.Uri

/*
 * Shape check for URLs that enter from outside the WebView — either the answer
 * from the config endpoint or a push payload. It is intentionally NOT a host
 * allowlist: the backend is the authority on the destination, and an affiliate
 * chain crosses hosts that cannot be enumerated ahead of time; a hand-kept list
 * would only ever refuse a working URL and strand the user in the game.
 *
 * What it does refuse is anything that is not remote web content — a
 * `file:///…` or `javascript:…` payload that would otherwise be executed inside
 * a WebView whose JavaScript and file access are on.
 */
internal object UrlSieve {

    private const val HTTP = "http"
    private const val HTTPS = "https"

    fun admits(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return false

        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase() ?: return false
        val schemeOk = scheme == HTTP || scheme == HTTPS
        if (!schemeOk) return false

        return !parsed.host.isNullOrBlank()
    }
}
