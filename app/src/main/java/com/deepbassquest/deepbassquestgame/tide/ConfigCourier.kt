package com.deepbassquest.deepbassquestgame.tide

import com.deepbassquest.deepbassquestgame.atlas.Atlas
import com.deepbassquest.deepbassquestgame.atlas.RouteReply
import com.deepbassquest.deepbassquestgame.keel.Agent
import com.deepbassquest.deepbassquestgame.keel.Beacon
import com.deepbassquest.deepbassquestgame.keel.UrlSieve
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Talks to the config endpoint. One POST goes out, one parsed verdict comes
 * back — everything else about the launch is somebody else's problem.
 *
 * A URL that the server sends back has to pass [UrlSieve] before this class
 * hands it any further up the stack. When it doesn't pass, the response is
 * collapsed into the same shape as `ok:false`: the app opens the game, the
 * mode is deliberately NOT persisted, and the same question is asked again on
 * the next launch (the endpoint did rule, but we rejected its ruling on our
 * side, so the "did anyone decide about this install" question is open).
 */
class ConfigCourier {

    suspend fun resolve(body: JSONObject): RouteReply = withContext(Dispatchers.IO) {
        val target = Atlas.endpoint()
        if (target.isBlank()) {
            Beacon.warn(TAG, "no endpoint configured; POST skipped entirely")
            return@withContext RouteReply.silence()
        }
        Beacon.info(TAG, "issuing POST to config endpoint")

        val request = buildRequest(target, body)
        try {
            wireman.newCall(request).execute().use { reply ->
                val status = reply.code
                val text = reply.body?.string().orEmpty()
                Beacon.info(TAG, "endpoint answered HTTP $status (payload ${text.length} chars)")
                if (status !in 200..299) return@withContext RouteReply.toGame()
                interpret(text)
            }
        } catch (t: Exception) {
            Beacon.warn(TAG, "POST call never came back: ${t.message}")
            RouteReply.silence()
        }
    }

    // ---- request assembly / response parsing -------------------------------

    private fun buildRequest(endpoint: String, body: JSONObject): Request =
        Request.Builder()
            .url(endpoint)
            .header("Content-Type", "application/json")
            .header("User-Agent", Agent.line)
            .post(body.toString().toRequestBody(mimeJson))
            .build()

    private fun interpret(text: String): RouteReply {
        if (text.isBlank()) return RouteReply.toGame()
        val doc = runCatching { JSONObject(text) }.getOrElse { err ->
            Beacon.warn(TAG, "reply JSON did not parse: ${err.message}")
            return RouteReply.toGame()
        }
        val ok = doc.optBoolean("ok", false)
        val url = doc.optString("url", "")
        val ttl = doc.optLong("expires", 0L)
        return when {
            !ok || url.isBlank() -> RouteReply.toGame()
            !UrlSieve.admits(url) -> {
                Beacon.warn(TAG, "URL in reply is not http(s) content — dropped")
                RouteReply.toGame()
            }
            else -> {
                if (com.deepbassquest.deepbassquestgame.BuildConfig.DEBUG) {
                    Beacon.info(TAG, "endpoint URL → $url")
                }
                RouteReply.toStream(url, ttl)
            }
        }
    }

    // ---- collaborators -----------------------------------------------------

    private val mimeJson = "application/json; charset=utf-8".toMediaType()

    private val wireman: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(Atlas.configMs, TimeUnit.MILLISECONDS)
            .readTimeout(Atlas.configMs, TimeUnit.MILLISECONDS)
            .build()
    }

    private companion object {
        const val TAG = "ConfigCourier"
    }
}
