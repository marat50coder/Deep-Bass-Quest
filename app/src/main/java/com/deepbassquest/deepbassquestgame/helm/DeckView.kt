package com.deepbassquest.deepbassquestgame.helm

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.deepbassquest.deepbassquestgame.BuildConfig
import com.deepbassquest.deepbassquestgame.atlas.Atlas
import com.deepbassquest.deepbassquestgame.hold.StowStore
import com.deepbassquest.deepbassquestgame.keel.Agent
import com.deepbassquest.deepbassquestgame.keel.Beacon
import com.deepbassquest.deepbassquestgame.keel.Immersion
import com.deepbassquest.deepbassquestgame.keel.UrlSieve
import com.deepbassquest.deepbassquestgame.mooring.LinkScout
import com.deepbassquest.deepbassquestgame.sonar.SonarBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The full-bleed WebView activity that carries every online page.
 *
 * Design notes worth keeping in mind before touching this file:
 *
 *  - Everything stays painted black: the theme's window background, the root
 *    frame, and the WebView itself. That way no light frame flashes as the
 *    engine tears down one page and stitches the next together.
 *  - Cutout padding is orientation-aware — top only in portrait, left/right
 *    only in landscape — so the WebView never sits under a punch-hole camera.
 *  - Two independent connectivity probes: the OS callback (fast, but silent on
 *    a VPN/captive-portal situation), and a periodic reachability handshake
 *    that closes the gap.
 *  - Keyboard offset is [FieldLift]'s job (a translate, not a resize) paired
 *    with the safe-area CSS neutraliser injected into every page.
 *  - A loading shroud covers only the initial redirect chain, so the operator
 *    is handed a settled destination rather than one of its hops or the
 *    engine's own error page.
 *  - Cold and warm push URLs are routed via Intent extras and onNewIntent.
 */
class DeckView : AppCompatActivity() {

    // ── Volatiles first so they get looked at once and forgotten. ───────
    @Volatile private var submerged = false
    @Volatile private var onDeck = false
    @Volatile private var deferredSubmerge = false

    // ── Injected / bound services ───────────────────────────────────────
    private lateinit var pane: WebView
    private lateinit var deck: FrameLayout
    private lateinit var hold: StowStore
    private lateinit var pilot: LinkScout
    private lateinit var rig: FieldLift
    private val scope = CoroutineScope(Dispatchers.Main)

    // ── Navigation trail ────────────────────────────────────────────────
    /** Most recent main-frame URL that stuck — reused when the renderer dies. */
    private var restingUrl: String? = null
    /** Furthest main-frame URL the engine committed to, settled or not. */
    private var farthestHop: String? = null

    private var hopsSpent = 0
    private var retriedEntry = false
    private var rebirths = 0

    private var mainFrameBroken = false
    private var chainAtRest = false
    private var retryPending = false

    // ── File chooser plumbing ───────────────────────────────────────────
    private var filePickerCb: ValueCallback<Array<Uri>>? = null

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = filePickerCb ?: return@registerForActivityResult
        filePickerCb = null
        cb.onReceiveValue(
            WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data) ?: arrayOf()
        )
    }

    // ── Loading shroud ──────────────────────────────────────────────────
    private var shroud: View? = null
    private var shroudTimer: Job? = null

    // ────────────────────────────────────────────────────────────────────
    //  Lifecycle
    // ────────────────────────────────────────────────────────────────────

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hold = StowStore(applicationContext)
        pilot = LinkScout(applicationContext)
        SonarBus.shellAlive = true

        deck = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            fitsSystemWindows = false
        }
        setContentView(deck)
        honourCutout()

        rig = FieldLift(window.decorView, hold)
        rig.install()
        assembleReef()

        Immersion.engage(this)
        optIntoCutout()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (pane.canGoBack()) pane.goBack() }
        })

        val warm = intent.takeIf { it.getBooleanExtra(EXTRA_PUSH_WARM, false) }
            ?.getStringExtra(EXTRA_PUSH_URL)
        val cold = hold.takeColdPush()
        val opener = warm ?: cold ?: intent.getStringExtra(EXTRA_STREAM_URL) ?: hold.destination

        if (opener.isNullOrBlank()) {
            Beacon.warn(TAG, "opener URL missing — closing shell")
            finish(); return
        }
        Beacon.info(TAG, "opener chosen (warm=${warm != null}, cold=${cold != null})")
        hoistShroud()
        pane.loadUrl(opener)

        scope.launch {
            pilot.stateFlow.collect { alive ->
                if (!alive) submerge("default network dropped")
            }
        }
        scope.launch { pingLoop() }
        scope.launch {
            delay(Atlas.insetMs)
            hushCssInsets()
        }
    }

    override fun onStart() {
        super.onStart()
        submerged = false
        SonarBus.warmSink = { url ->
            runOnUiThread {
                Beacon.info(TAG, "warm URL arrived via SonarBus")
                runCatching { pane.loadUrl(url) }
            }
        }
        SonarBus.drain()?.let { runCatching { pane.loadUrl(it) } }
    }

    override fun onResume() {
        super.onResume()
        onDeck = true
        val deferred = deferredSubmerge
        deferredSubmerge = false
        scope.launch {
            val alive = pilot.linkUp() && pilot.reachable()
            if (!alive) {
                submerge("no link at resume time")
            } else if (deferred) {
                revivePage()
            }
        }
    }

    override fun onPause() {
        onDeck = false
        super.onPause()
    }

    override fun onStop() {
        if (SonarBus.warmSink != null) SonarBus.warmSink = null
        super.onStop()
    }

    override fun onDestroy() {
        if (SonarBus.warmSink != null) SonarBus.warmSink = null
        SonarBus.shellAlive = false
        scope.cancel()
        runCatching { pane.destroy() }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        submerged = false

        val warmIsSet = intent.getBooleanExtra(EXTRA_PUSH_WARM, false)
        if (warmIsSet) {
            val warmUrl = intent.getStringExtra(EXTRA_PUSH_URL)
            if (!warmUrl.isNullOrBlank() && UrlSieve.admits(warmUrl)) {
                Beacon.info(TAG, "warm push handed to live shell")
                pane.loadUrl(warmUrl)
                return
            }
        }

        val streamUrl = intent.getStringExtra(EXTRA_STREAM_URL)
        val hereNow = pane.url
        val nextStop = streamUrl ?: hold.destination
        if (nextStop.isNullOrBlank()) return
        val needsReload = hereNow.isNullOrBlank() || hereNow == BLANK || hereNow != nextStop
        if (needsReload) {
            Beacon.info(TAG, "onNewIntent → jumping to target")
            pane.loadUrl(nextStop)
        }
    }

    // ────────────────────────────────────────────────────────────────────
    //  WebView setup
    // ────────────────────────────────────────────────────────────────────

    @SuppressLint("SetJavaScriptEnabled")
    private fun assembleReef() {
        pane = WebView(this).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                // Never load `file://` pages — UrlSieve already rejects them
                // at the router, and disabling here removes a Play Protect
                // scan flag and closes a defence-in-depth hole.
                allowFileAccess = false
                allowFileAccessFromFileURLs = false
                allowUniversalAccessFromFileURLs = false
                // content:// is legitimate — the file-picker flow returns
                // content URIs that the WebView must be able to preview.
                allowContentAccess = true
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                mediaPlaybackRequiresUserGesture = false
                userAgentString = Agent.line
                cacheMode = WebSettings.LOAD_DEFAULT
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                loadsImagesAutomatically = true
                blockNetworkImage = false
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = true
                // Save passwords / form data disabled — the shell hosts
                // untrusted third-party sites; storing credentials in the
                // shared WebView profile is a footgun.
                saveFormData = false
            }
            setBackgroundColor(Color.BLACK)
            isHorizontalScrollBarEnabled = false
            isVerticalScrollBarEnabled = false
        }
        deck.addView(
            pane,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(pane, true)
        }
        pane.webViewClient = pageClient()
        pane.webChromeClient = mediaClient()
        rig.bind(pane)
    }

    private fun reseatReef() {
        val resumeAt = restingUrl ?: hold.destination ?: return
        val dying = pane
        deck.removeView(dying)
        runCatching { dying.destroy() }
        assembleReef()
        pane.loadUrl(resumeAt)
    }

    // ────────────────────────────────────────────────────────────────────
    //  Loading shroud
    // ────────────────────────────────────────────────────────────────────

    private fun hoistShroud() {
        shroudTimer?.cancel()
        shroudTimer = null
        shroud?.let {
            it.animate().cancel()
            it.alpha = 1f
            return
        }
        val fresh = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            isClickable = true
            addView(
                ProgressBar(this@DeckView).apply {
                    isIndeterminate = true
                    indeterminateTintList = ColorStateList.valueOf(SPINNER_TINT)
                },
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                ).apply { bottomMargin = (56f * resources.displayMetrics.density).toInt() }
            )
        }
        shroud = fresh
        stageHost().addView(
            fresh,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        scope.launch {
            delay(SHROUD_CEILING_MS)
            if (shroud === fresh) {
                Beacon.warn(TAG, "shroud held past ceiling — striking")
                strikeShroud(0L)
            }
        }
    }

    private fun stageHost(): FrameLayout = findViewById(android.R.id.content)

    private fun strikeShroud(after: Long = SETTLE_GRACE_MS) {
        val here = shroud ?: return
        shroudTimer?.cancel()
        shroudTimer = scope.launch {
            delay(after)
            if (shroud !== here) return@launch
            chainAtRest = true
            shroud = null
            here.animate().alpha(0f).setDuration(150L).withEndAction {
                stageHost().removeView(here)
            }.start()
        }
    }

    // ────────────────────────────────────────────────────────────────────
    //  Web clients
    // ────────────────────────────────────────────────────────────────────

    private fun pageClient() = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
            val url = req.url.toString()
            val scheme = url.substringBefore(':').lowercase()
            if (req.isForMainFrame && req.hasGesture()) chainAtRest = true
            if (scheme in REEF_SCHEMES) {
                if (req.isForMainFrame) farthestHop = url
                return false
            }
            if (scheme == "intent") {
                handIntent(url)
                return true
            }
            handExternal(url)
            return true
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            mainFrameBroken = false
            retryPending = false
            rig.clear()
            if (url != BLANK) farthestHop = url
            if (url != BLANK && !chainAtRest) hoistShroud()
            if (BuildConfig.DEBUG && url != BLANK) {
                Beacon.info(TAG, "onPageStarted url=$url")
            } else {
                Beacon.info(TAG, "onPageStarted")
            }
        }

        override fun onReceivedError(view: WebView, req: WebResourceRequest, err: WebResourceError) {
            if (!req.isForMainFrame) return
            mainFrameBroken = true
            val hasM = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
            val code = if (hasM) err.errorCode else -1
            val text = if (hasM) err.description.toString() else ""
            Beacon.warn(TAG, "main-frame failure code=$code host=${req.url.host}")

            if (code == ERROR_UNSUPPORTED_SCHEME) {
                // Already handed to the system; the page underneath is still fine.
                return
            }

            // ANY visible main-frame error → raise the cover so Chromium's built-in
            // error page never reaches the user during the retry window.
            chainAtRest = false
            retryPending = true
            hoistShroud()

            val loopish = code == -9 || code == -1007 || text.contains("too_many", ignoreCase = true)
            if (loopish) {
                handleLoopBreak(view, req.url.toString())
                return
            }

            val netErr = code in setOf(-2, -6, -7, -8, -11)
            if (netErr || !pilot.linkUp()) {
                view.stopLoading()
                view.loadUrl(BLANK)
                submerge("main-frame net error $code")
                return
            }
            // Non-loop, non-network error — leave the cover on until the WebView
            // commits a real page (onPageFinished after onPageStarted resets it).
        }

        override fun onPageFinished(view: WebView, url: String) {
            Beacon.info(TAG, "onPageFinished")
            if (mainFrameBroken || url == BLANK) return
            hopsSpent = 0
            retriedEntry = false
            retryPending = false
            restingUrl = url
            farthestHop = url
            hushCssInsets()
            view.evaluateJavascript(rig.script, null)
            strikeShroud()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            Beacon.warn(TAG, "renderer perished crashed=${detail.didCrash()}")
            if (isFinishing || view !== pane) {
                runCatching { view.destroy() }
                return true
            }
            if (rebirths >= REBIRTH_CAP) {
                submerge("renderer rebirths exhausted")
                return true
            }
            rebirths++
            reseatReef()
            return true
        }
    }

    private fun mediaClient() = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (newProgress < 100 || view.url == BLANK) return
            // A retry in flight, or an error page that just committed, must not
            // pull the shroud down — the next real page has not started yet.
            if (mainFrameBroken || retryPending) return
            strikeShroud()
        }

        override fun onShowFileChooser(
            view: WebView,
            callback: ValueCallback<Array<Uri>>,
            params: FileChooserParams
        ): Boolean {
            filePickerCb?.onReceiveValue(arrayOf())
            filePickerCb = callback
            return runCatching { filePickerLauncher.launch(params.createIntent()); true }
                .getOrElse {
                    filePickerCb = null
                    false
                }
        }
    }

    // ────────────────────────────────────────────────────────────────────
    //  Redirect-loop recovery
    // ────────────────────────────────────────────────────────────────────

    private fun handleLoopBreak(view: WebView, failedUrl: String) {
        // Redirect-loop retries navigate away from and back to the entry
        // in quick succession — without a cover the built-in Chromium error
        // page (or a partially-committed page) flashes for the reload window.
        // Raise the shroud eagerly and let onPageFinished strike it.
        chainAtRest = false
        hoistShroud()
        if (hopsSpent < Atlas.hopBudget) {
            hopsSpent++
            retryPending = true
            val resumeAt = farthestHop ?: failedUrl
            Beacon.info(TAG, "loop suspected, resume attempt #$hopsSpent")
            postReload(view, resumeAt)
            return
        }
        val entry = hold.destination
        if (!retriedEntry && !entry.isNullOrBlank() && entry != farthestHop) {
            retriedEntry = true
            retryPending = true
            Beacon.warn(TAG, "hop budget out → falling back to configured entry")
            postReload(view, entry)
            return
        }
        Beacon.warn(TAG, "loop unresolvable — surrendering page as-is")
        retryPending = false
        strikeShroud(0L)
    }

    private fun postReload(view: WebView, url: String) {
        view.postDelayed({
            if (!isFinishing && !isDestroyed) view.loadUrl(url)
        }, RELOAD_GRACE_MS)
    }

    // ────────────────────────────────────────────────────────────────────
    //  External / app-scheme links
    // ────────────────────────────────────────────────────────────────────

    private fun handExternal(url: String) {
        val outbound = runCatching {
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }.getOrNull() ?: return
        tryLaunch(outbound)
    }

    private fun handIntent(url: String) {
        val parsed = runCatching { Intent.parseUri(url, Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return
        val fallback = parsed.getStringExtra("browser_fallback_url")
        parsed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        parsed.addCategory(Intent.CATEGORY_BROWSABLE)
        parsed.component = null
        parsed.selector = null
        if (tryLaunch(parsed)) return
        parsed.`package` = null
        if (tryLaunch(parsed)) return
        if (!fallback.isNullOrBlank()) pane.loadUrl(fallback)
    }

    private fun tryLaunch(intent: Intent): Boolean =
        runCatching { startActivity(intent) }.isSuccess

    // ────────────────────────────────────────────────────────────────────
    //  Offline routing
    // ────────────────────────────────────────────────────────────────────

    private fun submerge(reason: String) {
        if (submerged) return
        if (!onDeck) {
            deferredSubmerge = true
            Beacon.info(TAG, "backgrounded submerge deferred ($reason)")
            return
        }
        submerged = true
        Beacon.info(TAG, "submerging ($reason) → AdriftDeck")
        val here = restingUrl ?: pane.url
        runCatching { pane.stopLoading(); pane.loadUrl(BLANK) }
        startActivity(Intent(this, AdriftDeck::class.java).apply {
            if (!here.isNullOrBlank()) putExtra(AdriftDeck.EXTRA_RETURN_URL, here)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        })
    }

    private fun revivePage() {
        val here = pane.url
        if (!here.isNullOrBlank() && here != BLANK) return
        val resumeAt = restingUrl ?: farthestHop ?: hold.destination ?: return
        Beacon.info(TAG, "link back after background loss → replaying page")
        pane.loadUrl(resumeAt)
    }

    private suspend fun pingLoop() {
        while (true) {
            delay(Atlas.pulseMs)
            if (!onDeck || submerged) continue
            if (!pilot.linkUp()) {
                submerge("no link (heartbeat)")
                continue
            }
            if (!pilot.reachable()) submerge("link present but unreachable")
        }
    }

    // ────────────────────────────────────────────────────────────────────
    //  Cutout / safe area
    // ────────────────────────────────────────────────────────────────────

    private fun honourCutout() {
        deck.setOnApplyWindowInsetsListener { v, insets ->
            val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val cutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) insets.displayCutout else null
            val pTop = if (!landscape) (cutout?.safeInsetTop ?: 0).coerceAtLeast(barTop(insets)) else 0
            val pLeft = if (landscape) (cutout?.safeInsetLeft ?: 0).coerceAtLeast(barLeft(insets)) else 0
            val pRight = if (landscape) (cutout?.safeInsetRight ?: 0).coerceAtLeast(barRight(insets)) else 0
            v.setPadding(pLeft, pTop, pRight, 0)
            insets
        }
        deck.requestApplyInsets()
    }

    private fun barTop(i: WindowInsets): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            i.getInsets(WindowInsets.Type.systemBars()).top
        else 0

    private fun barLeft(i: WindowInsets): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            i.getInsets(WindowInsets.Type.systemBars()).left
        else 0

    private fun barRight(i: WindowInsets): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            i.getInsets(WindowInsets.Type.systemBars()).right
        else 0

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        deck.requestApplyInsets()
        rig.rotated()
        Immersion.engage(this)
    }

    private fun optIntoCutout() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    // ────────────────────────────────────────────────────────────────────
    //  Injected CSS defusing the page's own env(safe-area-inset-*)
    // ────────────────────────────────────────────────────────────────────

    /**
     * Zeros the page's `env(safe-area-inset-*)` custom properties so its own
     * gutter logic does not stack a second inset on top of the native cutout
     * padding. Nothing else is touched — never `padding-left/right/margin`
     * (rule §10 in `kotlin_gray_pitfalls.mdc`).
     */
    private fun hushCssInsets() {
        val mark = BuildConfig.JS_INSET_MARK
        val running = mark + "R"
        pane.evaluateJavascript("""
            (function(){
              if(window.$running) return; window.$running = true;
              var CSS_ID = '$mark';
              var CSS_TEXT =
                ':root{' +
                  '--safe-area-inset-top:0px!important;' +
                  '--safe-area-inset-right:0px!important;' +
                  '--safe-area-inset-bottom:0px!important;' +
                  '--safe-area-inset-left:0px!important;' +
                  '--sat:0px!important;--sar:0px!important;' +
                  '--sab:0px!important;--sal:0px!important;' +
                  '--safe-top:0px!important;--safe-right:0px!important;' +
                  '--safe-bottom:0px!important;--safe-left:0px!important;' +
                '}' +
                '.gameview-mobile-header,.app-header{padding-top:0!important;}';
              function apply(){
                var head = document.head || document.documentElement;
                if (!head) return;
                var m = document.querySelector('meta[name="viewport"]');
                if (m && !/viewport-fit\s*=\s*contain/i.test(m.getAttribute('content') || '')) {
                  var c = (m.getAttribute('content') || '')
                    .replace(/,?\s*viewport-fit\s*=\s*\w+/ig, '').trim();
                  m.setAttribute('content', c + (c ? ', ' : '') + 'viewport-fit=contain');
                }
                var s = document.getElementById(CSS_ID);
                if (!s) { s = document.createElement('style'); s.id = CSS_ID; head.appendChild(s); }
                if (s.textContent !== CSS_TEXT) s.textContent = CSS_TEXT;
                if (head.lastElementChild !== s) head.appendChild(s);
              }
              apply();
              ['pushState','replaceState'].forEach(function(fn){
                var orig = history[fn];
                history[fn] = function(){
                  var r = orig.apply(this, arguments);
                  setTimeout(apply, 80); setTimeout(apply, 400);
                  return r;
                };
              });
              window.addEventListener('popstate', function(){ setTimeout(apply, 80); });
              setInterval(apply, 2500);
            })();
        """.trimIndent(), null)
    }

    // ────────────────────────────────────────────────────────────────────
    //  Constants
    // ────────────────────────────────────────────────────────────────────

    companion object {
        const val EXTRA_STREAM_URL = "stream_url"
        const val EXTRA_PUSH_URL = "push_url"
        const val EXTRA_PUSH_WARM = "push_warm"

        private const val TAG = "DeckView"

        private val REEF_SCHEMES = setOf("http", "https", "about", "data", "blob", "file", "javascript")
        private const val BLANK = "about:blank"
        private const val SETTLE_GRACE_MS = 600L
        private const val SHROUD_CEILING_MS = 20_000L
        private const val REBIRTH_CAP = 3
        private const val SPINNER_TINT = 0xFF35D6DC.toInt()
        private const val RELOAD_GRACE_MS = 60L
    }
}
