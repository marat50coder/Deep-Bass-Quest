package com.deepbassquest.deepbassquestgame.boot

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.deepbassquest.deepbassquestgame.BuildConfig
import com.deepbassquest.deepbassquestgame.MainActivity
import com.deepbassquest.deepbassquestgame.atlas.Atlas
import com.deepbassquest.deepbassquestgame.atlas.RouteMode
import com.deepbassquest.deepbassquestgame.atlas.RouteReply
import com.deepbassquest.deepbassquestgame.helm.AdriftDeck
import com.deepbassquest.deepbassquestgame.helm.ConsentDeck
import com.deepbassquest.deepbassquestgame.helm.DeckView
import com.deepbassquest.deepbassquestgame.hold.StowStore
import com.deepbassquest.deepbassquestgame.keel.Beacon
import com.deepbassquest.deepbassquestgame.keel.Immersion
import com.deepbassquest.deepbassquestgame.keel.SplashBoard
import com.deepbassquest.deepbassquestgame.keel.UrlSieve
import com.deepbassquest.deepbassquestgame.mooring.LinkScout
import com.deepbassquest.deepbassquestgame.sonar.SonarBus
import com.deepbassquest.deepbassquestgame.tide.ConfigCourier
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/*
 * Cold-boot router. The splash renders while this activity resolves off the
 * main thread whether the run should surface as a streaming deck or as the
 * dive-native experience. Each branch below is anchored to the launch-flow
 * contract.
 *
 *  UNSET (no verdict has ever landed):
 *     offline first tap ─ AdriftDeck is drawn as the very first frame; nothing
 *                         is fired or persisted, and once the radio returns the
 *                         AdriftDeck relaunches this router (a link install
 *                         owes the WebView the first frame, never the dive).
 *     online  first tap ─ ignite AppsFlyer → attribution → config POST →
 *                         either the deck or the dive. NATIVE is only written
 *                         when the endpoint genuinely replied AND the
 *                         attribution map was non-empty.
 *  STREAM (previous run was the deck): cold push takes precedence; otherwise
 *                         attribution → config → new URL, or the persisted
 *                         one, or AdriftDeck.
 *  NATIVE (previous run was the dive): the dive, no exception — a push cannot
 *                         convert a NATIVE install back to streaming.
 */
class HarborGate : AppCompatActivity() {

    private lateinit var hold: StowStore
    private lateinit var pilot: LinkScout
    private var stage: SplashBoard? = null
    private val bay = CoroutineScope(Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hold = StowStore(applicationContext)
        pilot = LinkScout(applicationContext)

        val pushUrl = harvestPushLink(intent)

        // Streaming shell already resident? Hand the tap right in and skip
        // painting anything of our own.
        if (pushUrl != null && hold.mode == RouteMode.STREAM && SonarBus.deliver(pushUrl)) {
            Beacon.info(TAG, "live shell absorbed the warm push")
            finish(); return
        }

        // A NATIVE install never converts back, regardless of a push payload.
        if (hold.mode == RouteMode.NATIVE) {
            Beacon.info(TAG, "NATIVE run reopens — diving in")
            setContentView(SplashBoard(this, determinate = false) {})
            Immersion.engage(this)
            bay.launch { enterDive() }
            return
        }

        // Link install with the radio off ⇒ AdriftDeck as the opening frame.
        if (pushUrl == null && hold.mode == RouteMode.UNSET && !pilot.linkUp()) {
            Beacon.info(TAG, "maiden launch offline — surfacing the adrift screen")
            startActivity(Intent(this, AdriftDeck::class.java))
            finish(); return
        }

        val board = SplashBoard(this, determinate = false) { /* routing decides when */ }
        stage = board
        setContentView(board)
        Immersion.engage(this)

        if (pushUrl != null) {
            Beacon.info(TAG, "stashing the cold push address")
            hold.coldPush = pushUrl
        }

        bay.launch { steerCourse() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val pushUrl = harvestPushLink(intent) ?: return
        if (hold.mode == RouteMode.NATIVE) {
            Beacon.info(TAG, "push arrived; NATIVE keeps the dive intact")
            return
        }
        if (hold.mode == RouteMode.STREAM) {
            if (SonarBus.deliver(pushUrl)) { finish(); return }
            val cached = hold.destination?.takeIf { hold.destinationLive() }
            startActivity(
                Intent(this, DeckView::class.java)
                    .putExtra(DeckView.EXTRA_STREAM_URL, cached ?: pushUrl)
                    .putExtra(DeckView.EXTRA_PUSH_URL, pushUrl)
                    .putExtra(DeckView.EXTRA_PUSH_WARM, true)
                    .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
            finish()
            return
        }
        hold.coldPush = pushUrl
    }

    override fun onDestroy() { bay.cancel(); super.onDestroy() }

    /* Pulls a URL out of a notification tap in either of its two shapes. */
    private fun harvestPushLink(intent: Intent): String? {
        val self = if (intent.getBooleanExtra(EXTRA_FROM_PUSH, false))
            intent.getStringExtra(EXTRA_PUSH_URL) else null
        val plain = intent.getStringExtra(FCM_URL) ?: intent.getStringExtra(FCM_LINK)
        return (self ?: plain)?.trim()?.takeIf { it.isNotBlank() && UrlSieve.admits(it) }
    }

    // ── decision graph ────────────────────────────────────────────────────
    private suspend fun steerCourse() {
        val debugOverride = Atlas.forcedUrl
        if (BuildConfig.DEBUG && debugOverride.isNotBlank()) {
            Beacon.warn(TAG, "debug channel override active")
            enterDeck(debugOverride); return
        }

        val pending = hold.coldPush
        if (!pending.isNullOrBlank() && UrlSieve.admits(pending)) {
            Beacon.info(TAG, "cold push routes through the deck")
            hold.coldPush = null
            if (hold.mode == RouteMode.UNSET) hold.mode = RouteMode.STREAM
            enterDeck(pending); return
        }

        val currentMode = hold.mode
        if (currentMode == RouteMode.NATIVE) {
            enterDive()
        } else if (currentMode == RouteMode.STREAM) {
            resumeVoyage()
        } else {
            maidenVoyage()
        }
    }

    private suspend fun maidenVoyage() {
        if (!awaitTideRising(first = true)) return

        val crew = (application as TideApplication).crew
        crew.launch(this)
        crew.reAsk(this)
        val attribution = crew.await(Atlas.attrFirstMs)

        val reply = askEndpoint(attribution)
        if (reply.streaming && !reply.target.isNullOrBlank()) {
            hold.mode = RouteMode.STREAM
            hold.destination = reply.target
            hold.expiresAt = reply.ttl
            enterDeck(reply.target)
            return
        }

        if (!reply.replied) {
            Beacon.info(TAG, "backend silent; taking the dive without a verdict")
        } else if (attribution.isEmpty()) {
            Beacon.info(TAG, "empty attribution on the reply; dive, verdict deferred")
        } else {
            hold.mode = RouteMode.NATIVE
            Beacon.info(TAG, "backend accepts NATIVE")
        }
        enterDive()
    }

    private suspend fun resumeVoyage() {
        if (!awaitTideRising(first = false)) return

        val pending = hold.takeColdPush()
        if (!pending.isNullOrBlank() && UrlSieve.admits(pending)) {
            enterDeck(pending); return
        }

        val cached = if (hold.destinationLive()) hold.destination else null

        val crew = (application as TideApplication).crew
        crew.launch(this)
        crew.reAsk(this)
        val attribution = crew.await(Atlas.attrBackMs)

        val reply = askEndpoint(attribution)
        when {
            reply.streaming && !reply.target.isNullOrBlank() -> {
                hold.destination = reply.target
                hold.expiresAt = reply.ttl
                enterDeck(reply.target)
            }
            !cached.isNullOrBlank() -> enterDeck(cached)
            else -> dispatchNext {
                startActivity(Intent(this, AdriftDeck::class.java))
                finish()
            }
        }
    }

    private suspend fun awaitTideRising(first: Boolean): Boolean {
        if (pilot.linkUp()) return true

        // Give a link that is still climbing a short grace period. The
        // collector Job stays owned here so it is cancelled deterministically
        // on completion — a prior revision leaked it.
        val gate = Channel<Boolean>(Channel.CONFLATED)
        val watcher: Job = bay.launch { pilot.stateFlow.collect { gate.trySend(it) } }
        val online = try {
            withTimeoutOrNull(Atlas.graceMs) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    val reader = bay.launch {
                        for (v in gate) if (v) { cont.resume(true); break }
                    }
                    cont.invokeOnCancellation { reader.cancel() }
                }
            } == true
        } finally {
            watcher.cancel(); gate.close()
        }
        if (online) return true

        val cached = if (!first && hold.destinationLive()) hold.destination else null
        startActivity(Intent(this, AdriftDeck::class.java).apply {
            if (!cached.isNullOrBlank()) putExtra(AdriftDeck.EXTRA_RETURN_URL, cached)
        })
        finish()
        return false
    }

    private suspend fun askEndpoint(attribution: Map<String, Any?>): RouteReply {
        val crew = (application as TideApplication).crew
        val token = hold.fcmToken ?: pollFcmToken()?.also { hold.fcmToken = it }
        val body = crew.composeBody(
            attribution = attribution,
            os = "Android",
            locale = Locale.getDefault().toLanguageTag().replace('-', '_'),
            pushToken = token,
            firebaseProject = Atlas.firebaseProject()
        )
        return ConfigCourier().resolve(body)
    }

    // ── screen hand-offs ──────────────────────────────────────────────────
    private fun dispatchNext(go: () -> Unit) {
        val board = stage
        if (board == null) go() else board.settle { if (!isFinishing) go() }
    }

    private fun enterDeck(url: String) = dispatchNext {
        val toConsent = hold.consentDue(this)
        val destinationClass = if (toConsent) ConsentDeck::class.java else DeckView::class.java
        val extraKey = if (toConsent) ConsentDeck.EXTRA_TARGET_URL else DeckView.EXTRA_STREAM_URL
        startActivity(
            Intent(this, destinationClass).putExtra(extraKey, url).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        finish()
    }

    private fun enterDive() = dispatchNext {
        startActivity(
            Intent(this, MainActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    private suspend fun pollFcmToken(): String? =
        withTimeoutOrNull(5_000L) {
            suspendCancellableCoroutine { cont ->
                FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                    if (cont.isActive) cont.resume(if (task.isSuccessful) task.result else null)
                }
            }
        }

    companion object {
        private const val TAG = "HarborGate"
        const val EXTRA_FROM_PUSH = "from_push"
        const val EXTRA_PUSH_URL = "push_url"
        private const val FCM_URL = "url"
        private const val FCM_LINK = "link"
    }
}
