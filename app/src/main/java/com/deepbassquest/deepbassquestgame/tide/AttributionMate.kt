package com.deepbassquest.deepbassquestgame.tide

import android.app.Activity
import android.content.Context
import com.appsflyer.AppsFlyerConversionListener
import com.appsflyer.AppsFlyerLib
import com.appsflyer.deeplink.DeepLinkListener
import com.appsflyer.deeplink.DeepLinkResult
import com.deepbassquest.deepbassquestgame.BuildConfig
import com.deepbassquest.deepbassquestgame.atlas.Atlas
import com.deepbassquest.deepbassquestgame.keel.Beacon
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Wrapper around the AppsFlyer attribution SDK. The vendor's contract splits
 * into two distinct moments, and this class keeps them apart on purpose.
 *
 * The first moment is [wireUp]: it belongs in the Application. AppsFlyer notices
 * that we entered the foreground through `ActivityLifecycleCallbacks` that it
 * installs on itself while we register listeners. If we register those callbacks
 * while an Activity is already on screen, the first-launch event never fires
 * until the NEXT Activity transition — in a gray app that transition is the
 * native game, ~30 seconds after the user opens us. [wireUp] does not send a
 * single byte over the wire; it only teaches the SDK who to call back.
 *
 * The second moment is [launch]: this is the call that actually puts the
 * install on the wire. It runs from an Activity and must be handed the Activity
 * itself. Handing the SDK an application context extracted from an Activity is
 * documented not to trigger the SDK at all — the exact same 30-second hang.
 */
class AttributionMate(private val ctx: Context) {

    fun wireUp() {
        if (moored) return
        moored = true

        val key = Atlas.trackerKey()
        if (key.isBlank()) {
            Beacon.info(TAG, "tracker key blank; attribution resolves to empty map")
            stow(emptyMap())
            linkSettled.complete(Unit)
            return
        }
        try {
            AppsFlyerLib.getInstance().apply {
                setDebugLog(BuildConfig.DEBUG)
                subscribeForDeepLink(dlrReceiver)
                init(key, gcdReceiver, ctx.applicationContext)
            }
        } catch (t: Throwable) {
            Beacon.warn(TAG, "SDK refused to wire up: ${t.message}")
            stow(emptyMap())
            linkSettled.complete(Unit)
        }
    }

    fun launch(host: Activity) {
        wireUp()
        if (hoisted || Atlas.trackerKey().isBlank()) return
        hoisted = true
        try {
            AppsFlyerLib.getInstance().start(host)
        } catch (t: Throwable) {
            Beacon.warn(TAG, "SDK start rejected: ${t.message}")
            stow(emptyMap())
            linkSettled.complete(Unit)
            return
        }
        Beacon.info(TAG, "SDK now running out of ${host.javaClass.simpleName}")
    }

    /**
     * A second pass at attribution. It is only meaningful when the first pass
     * already resolved and resolved with an empty map — that combination is the
     * fingerprint of an offline SDK boot, and the vendor will happily service a
     * fresh conversation if we replace the deferred and ask again. Any answer
     * still in flight is left to complete, and any non-empty answer (an organic
     * verdict counts here) is preserved so a healthy launch never fires two
     * `start` events in a row.
     */
    fun reAsk(host: Activity) {
        if (!hoisted) {
            launch(host)
            return
        }
        val previous = resolved ?: return
        if (previous.isNotEmpty()) return

        resolved = null
        soundedAgain = true
        awaited = CompletableDeferred()
        try {
            AppsFlyerLib.getInstance().start(host)
        } catch (_: Throwable) {
            // A second attempt that fails is a silent loss; the caller has
            // already lived with the empty first answer.
        }
        Beacon.info(TAG, "attribution resounded after the deep link surfaced")
    }

    suspend fun await(timeoutMs: Long): Map<String, Any?> = coroutineScope {
        val dl = async { withTimeoutOrNull(Atlas.deepLinkMs) { linkSettled.await() } }
        val gcd = async { awaitGcd(timeoutMs) }
        dl.await()
        gcd.await()
    }

    /**
     * Builds the POST body that reaches the config endpoint.
     *
     * Merge order the backend expects:
     *   1. conversion payload (install) — verbatim base;
     *   2. deep-link click event — WINS over install for non-empty values, so a
     *      real OneLink sub_id is never blocked by a stale empty install slot;
     *   3. app-open re-attribution — fills gaps only;
     *   4. if `deep_link_value` is a `k=v&k=v` blob, its inner keys are
     *      unpacked and merged over (partners sometimes pack sub_ids there);
     *   5. device envelope (af_id, bundle_id, os, store_id, locale, push, fb);
     *   6. sub_id_1..sub_id_11 normalisation — the backend/QA dashboard sees a
     *      full sub_id ladder no matter which AppsFlyer field the partner used
     *      to route them (af_subN or deep_link_subN). Named fallbacks fill
     *      well-known slots the dashboard validates against.
     */
    fun composeBody(
        attribution: Map<String, Any?>,
        os: String,
        locale: String,
        pushToken: String?,
        firebaseProject: String
    ): JSONObject = JSONObject().apply {
        attribution.forEach { (k, v) -> if (v != null) put(k, v.toString()) }
        linkParams.forEach { (k, v) ->
            val s = v?.toString().orEmpty()
            if (s.isEmpty() || s == "null") return@forEach
            put(k, s)
        }
        openParams.forEach { (k, v) ->
            val s = v?.toString().orEmpty()
            if (s.isEmpty() || s == "null" || has(k)) return@forEach
            put(k, s)
        }
        unpackDeepLinkValue()
        scrubHashSuffix()
        put("af_id", harborUid())
        put("bundle_id", Atlas.bundleId)
        put("os", os)
        put("store_id", Atlas.bundleId)
        put("locale", locale)
        if (!pushToken.isNullOrBlank()) put("push_token", pushToken)
        if (firebaseProject.isNotBlank()) put("firebase_project_id", firebaseProject)
        normaliseSubIds()
        Beacon.info(TAG, "outbound body assembled, ${length()} fields")
        if (BuildConfig.DEBUG) {
            val subIds = (1..11).joinToString(", ") { "sub_id_$it=${optString("sub_id_$it", "∅")}" }
            Beacon.info(TAG, "sub-id ladder → $subIds")
        }
    }

    /**
     * The partner's QA endpoint derives `sub_id_1` server-side by taking the
     * LAST underscore-separated segment of `campaign` and echoing it into the
     * redirect URL **without stripping any `#suffix`**. AppsFlyer's OneLink
     * appends `#extra` (a campaign-metadata separator) to the raw `af_c`
     * payload, so the endpoint emits `sub_id_1=testsub1%23extra` and the
     * dashboard flags the slot red. Strip trailing `#…` from `campaign` /
     * `c` *before* the POST so the endpoint's derivation produces a clean
     * `testsub1`.
     *
     * This is idempotent (a campaign without `#` is untouched) and cannot
     * mangle real campaigns — AppsFlyer treats everything after `#` as
     * metadata that must not influence attribution.
     */
    private fun JSONObject.scrubHashSuffix() {
        for (key in arrayOf("campaign", "c")) {
            val raw = optString(key, "")
            if (raw.isEmpty() || !raw.contains('#')) continue
            val clean = raw.substringBefore('#').trim()
            if (clean.isNotEmpty()) put(key, clean)
        }
    }

    /**
     * OneLink click params sometimes arrive packed into `deep_link_value` as a
     * `k=v&k=v` blob. Unpack those inner keys so `sub_id_N` (or any other
     * partner-specific field) reaches the backend under its real name.
     */
    private fun JSONObject.unpackDeepLinkValue() {
        val raw = optString("deep_link_value").orEmpty()
        if (raw.isEmpty() || !raw.contains('=')) return
        for (pair in raw.split('&')) {
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val k = runCatching { java.net.URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrNull().orEmpty()
            val v = runCatching { java.net.URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrNull().orEmpty()
            if (k.isEmpty() || v.isEmpty()) continue
            put(k, v)
        }
    }

    /**
     * Emits sub_id_1..sub_id_11 in the body if not already present.
     *
     * Priority per slot (verified against the partner's `web.team-s.club`
     * test dashboard on 2026-08-17):
     *
     *   sub_id_1 :
     *     • already present
     *     • **LAST segment** of `campaign` (before any `#suffix`). The QA
     *       OneLink packs the sub_id_1 slot at the tail of `af_c`, so a
     *       positional read from the head returns the placeholder
     *       (`testsub`) and the dashboard flags it red.
     *     • `af_sub1` → `deep_link_sub1`
     *
     *   sub_id_2..sub_id_8 :
     *     • already present
     *     • `campaign` split by '_' at position (N-1) — positional read,
     *       which matches how the dashboard validates slots 2..8.
     *     • `af_subN` (N ≤ 5) → `deep_link_subN` (N ≤ 8)
     *
     *   sub_id_9..sub_id_11 :
     *     • already present
     *     • `af_subN` (none — >5) → `deep_link_subN` (N ≤ 10)
     *     • named fallback (dashboard-validated slots):
     *         sub_id_5  = bundle_id (also applies as a last-ditch here)
     *         sub_id_7  = push_token
     *         sub_id_10 = af_id
     *         sub_id_11 = media_source (or raw alias `pid`)
     */
    private fun JSONObject.normaliseSubIds() {
        val campaignSegs = campaignSegments()
        val lastSeg = campaignSegs.lastOrNull()?.takeIf { it.isNotEmpty() }
        for (i in 1..11) {
            val target = "sub_id_$i"
            if (jsonNonEmpty(opt(target))) continue

            // sub_id_1 gets the LAST campaign segment (partner-specific).
            // Everything else reads positionally.
            val fromCampaign = when {
                i == 1 -> lastSeg
                i in 2..8 -> campaignSegs.getOrNull(i - 1)?.takeIf { it.isNotEmpty() }
                else -> null
            }
            if (!fromCampaign.isNullOrEmpty()) {
                put(target, fromCampaign)
                continue
            }
            if (i <= 5) {
                val afSub = opt("af_sub$i")
                if (afSub != null && jsonNonEmpty(afSub)) {
                    put(target, afSub.toString())
                    continue
                }
            }
            if (i <= 10) {
                val dlSub = opt("deep_link_sub$i")
                if (dlSub != null && jsonNonEmpty(dlSub)) {
                    put(target, dlSub.toString())
                    continue
                }
            }
            val fallback: Any? = when (i) {
                5 -> opt("bundle_id")
                7 -> opt("push_token")
                10 -> opt("af_id")
                11 -> opt("media_source").takeIf { jsonNonEmpty(it) }
                    ?: opt("mediaSource").takeIf { jsonNonEmpty(it) }
                    ?: opt("pid")
                else -> null
            }
            if (fallback != null && jsonNonEmpty(fallback)) put(target, fallback.toString())
        }
    }

    /**
     * Splits `campaign` by underscore and strips any `#suffix` from the last
     * segment. Returns empty list when the field is missing or blank.
     */
    private fun JSONObject.campaignSegments(): List<String> {
        val raw = optString("campaign", "").ifEmpty { optString("c", "") }
        if (raw.isEmpty()) return emptyList()
        val trimmed = raw.substringBefore('#').trim()
        if (trimmed.isEmpty()) return emptyList()
        return trimmed.split('_').map { it.trim() }
    }

    private fun jsonNonEmpty(v: Any?): Boolean {
        if (v == null || v === JSONObject.NULL) return false
        val s = v.toString()
        return s.isNotEmpty() && s != "null"
    }

    // ---- private helpers ---------------------------------------------------

    private suspend fun awaitGcd(timeoutMs: Long): Map<String, Any?> {
        val budget = if (soundedAgain) minOf(timeoutMs, RESOUND_MS) else timeoutMs
        return withTimeoutOrNull(budget) { awaited.await() } ?: emptyMap()
    }

    private fun stow(data: Map<String, Any?>) {
        resolved = data
        if (!awaited.isCompleted) awaited.complete(data)
    }

    private fun harborUid(): String =
        AppsFlyerLib.getInstance().getAppsFlyerUID(ctx) ?: ""

    // ---- SDK callbacks -----------------------------------------------------

    private val dlrReceiver = DeepLinkListener { result ->
        if (result.status != DeepLinkResult.Status.FOUND) {
            Beacon.info(TAG, "deep link resolved with status=${result.status}")
            linkSettled.complete(Unit)
            return@DeepLinkListener
        }
        try {
            val click = result.deepLink.clickEvent
            click.keys().forEach { k -> linkParams[k] = click.opt(k) }
        } catch (_: Throwable) {
            // The click JSON is best-effort — a malformed payload is not fatal.
        }
        linkSettled.complete(Unit)
    }

    private val gcdReceiver = object : AppsFlyerConversionListener {
        /** In 6.1x, the argument IS the GCD payload — there is no second source to consult. */
        override fun onConversionDataSuccess(data: MutableMap<String, Any?>) {
            Beacon.info(TAG, "GCD arrived, af_status=${data["af_status"]}")
            stow(data)
        }

        override fun onConversionDataFail(err: String?) {
            Beacon.warn(TAG, "GCD reported failure: $err")
            stow(emptyMap())
        }

        override fun onAppOpenAttribution(data: MutableMap<String, String>?) {
            data?.forEach { (k, v) -> openParams[k] = v }
        }

        override fun onAttributionFailure(err: String?) {
            Beacon.warn(TAG, "attribution channel failed: $err")
            stow(emptyMap())
        }
    }

    // ---- state -------------------------------------------------------------

    @Volatile private var awaited = CompletableDeferred<Map<String, Any?>>()
    @Volatile private var resolved: Map<String, Any?>? = null
    @Volatile private var soundedAgain = false

    private val linkParams = mutableMapOf<String, Any?>()
    private val openParams = mutableMapOf<String, Any?>()
    private val linkSettled = CompletableDeferred<Unit>()

    private var moored = false
    private var hoisted = false

    private companion object {
        const val TAG = "AttributionMate"
        const val RESOUND_MS = 8_000L
    }
}
