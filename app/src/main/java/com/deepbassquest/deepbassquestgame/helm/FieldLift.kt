package com.deepbassquest.deepbassquestgame.helm

import android.content.res.Configuration
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import com.deepbassquest.deepbassquestgame.BuildConfig
import com.deepbassquest.deepbassquestgame.hold.StowStore

/*
 * Slides the WebView clear of the on-screen keyboard rather than resizing it.
 *
 * A resize hands both the page's own scroll code and the engine's fit-to-view
 * clamp a chance to correct for the same event, and the two rarely agree —
 * their disagreement is the visible flick every naive fix ends up with. A
 * translate is a single compositor pass and the layout never sees the change.
 *
 * To keep the engine out of it, the IME insets that reach the WebView are
 * scrubbed to zero, so no built-in "make the focused field visible" logic
 * fires. The field position we react to comes from the page itself in device
 * pixels — asking a viewport whose height is exactly what we're trying to
 * measure would be circular.
 */
class FieldLift(private val deck: View, private val hold: StowStore) {

    private companion object {
        const val MARGIN_CSS = 10
        const val HEAD_DP = 96f
        const val SETTLE_MS = 140L
        const val PAN_MS = 160L
    }

    private var pane: WebView? = null

    private var caretTop = -1f
    private var caretBottom = -1f
    private var viaFrame = false

    private var imeH = 0
    private var animating = false

    private var imeDeclared = 0
    private var imeSettled = 0

    private val nudge = Runnable {
        val fn = BuildConfig.JS_KB_MARK + "Report"
        pane?.evaluateJavascript("window.$fn && window.$fn();", null)
    }

    fun install() {
        ViewCompat.setOnApplyWindowInsetsListener(deck) { _, insets ->
            if (!animating) {
                anchor(insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
                glide(animated = imeH > 0)
                if (imeH > 0) queueProbe(SETTLE_MS)
            }
            withoutIme(insets)
        }
        ViewCompat.setWindowInsetsAnimationCallback(
            deck,
            object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_STOP) {
                override fun onPrepare(a: WindowInsetsAnimationCompat) {
                    if (isIme(a)) animating = true
                }

                override fun onStart(
                    a: WindowInsetsAnimationCompat,
                    bounds: WindowInsetsAnimationCompat.BoundsCompat
                ): WindowInsetsAnimationCompat.BoundsCompat {
                    if (isIme(a)) imeDeclared = bounds.upperBound.bottom
                    return bounds
                }

                override fun onProgress(
                    insets: WindowInsetsCompat,
                    running: MutableList<WindowInsetsAnimationCompat>
                ): WindowInsetsCompat {
                    if (animating) {
                        surf(insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
                        glide(animated = false)
                    }
                    return insets
                }

                override fun onEnd(a: WindowInsetsAnimationCompat) {
                    if (!isIme(a)) return
                    animating = false
                    imeDeclared = 0
                    ViewCompat.requestApplyInsets(deck)
                    if (imeH > 0) queueProbe(SETTLE_MS) else glide(animated = false)
                }

                private fun isIme(a: WindowInsetsAnimationCompat) =
                    a.typeMask and WindowInsetsCompat.Type.ime() != 0
            }
        )
        ViewCompat.requestApplyInsets(deck)
    }

    fun bind(view: WebView) {
        pane = view
        clear()
        view.translationY = 0f
        view.addJavascriptInterface(Bridge(), BuildConfig.JS_BRIDGE)
    }

    fun clear() {
        deck.removeCallbacks(nudge)
        caretTop = -1f
        caretBottom = -1f
        viaFrame = false
        glide(animated = false)
    }

    fun rotated() {
        clear()
        imeSettled = 0
        if (imeH > 0) queueProbe(SETTLE_MS)
    }

    private fun queueProbe(delay: Long) {
        deck.removeCallbacks(nudge)
        deck.postDelayed(nudge, delay)
    }

    private fun anchor(height: Int) {
        imeH = height
        if (height <= 0 || height == imeSettled) return
        imeSettled = height
        hold.rememberKeyboardRest(isUpright(), height)
    }

    private fun surf(height: Int) {
        val rest = settledHeight()
        imeH = if (rest > 0) if (height < rest) height else rest else height
    }

    private fun settledHeight(): Int {
        if (imeSettled <= 0) {
            val kept = hold.keyboardRest(isUpright())
            if (kept in 1 until deck.height) imeSettled = kept
        }
        return if (imeSettled > 0) imeSettled else imeDeclared
    }

    private fun isUpright(): Boolean =
        deck.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE

    private fun withoutIme(insets: WindowInsetsCompat): WindowInsetsCompat =
        runCatching {
            WindowInsetsCompat.Builder(insets)
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE)
                .setVisible(WindowInsetsCompat.Type.ime(), false)
                .build()
        }.getOrDefault(insets)

    private fun glide(animated: Boolean) {
        val view = pane ?: return
        val target = -pitch(view)
        view.animate().cancel()
        if (animated && view.translationY != target) {
            view.animate().translationY(target).setDuration(PAN_MS).start()
        } else {
            view.translationY = target
        }
    }

    private fun pitch(view: View): Float {
        val height = imeH
        val span = view.height
        if (height <= 0 || span <= 0 || caretBottom < 0f) return 0f
        val density = view.resources.displayMetrics.density
        val (aim, ceiling) = if (viaFrame) {
            val cap = if (height.toFloat() < maxOf(0f, caretTop)) height.toFloat() else maxOf(0f, caretTop)
            caretBottom to cap
        } else {
            val head = caretTop + HEAD_DP * density
            val target = if (caretBottom < head) caretBottom else head
            target to height.toFloat()
        }
        return (aim - (span - height)).coerceIn(0f, ceiling)
    }

    private inner class Bridge {
        @JavascriptInterface
        fun focus(frame: Boolean, top: Double, bottom: Double) {
            val view = pane ?: return
            view.post {
                viaFrame = frame
                caretTop = top.toFloat()
                caretBottom = bottom.toFloat()
                if (imeH > 0) glide(animated = !animating)
            }
        }
    }

    /** Injected into every page so the DOM can announce where the caret sits. */
    val script: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val mark = BuildConfig.JS_KB_MARK
        val docFlag = mark + "D"
        val bridge = BuildConfig.JS_BRIDGE
        """
        (function(){
          if (window.$mark) return;
          window.$mark = true;

          function editable(el){
            if (!el) return false;
            var tag = el.tagName;
            if (tag === 'INPUT') {
              var type = (el.type || 'text').toLowerCase();
              return type !== 'checkbox' && type !== 'radio' && type !== 'button' &&
                     type !== 'submit' && type !== 'reset' && type !== 'file' &&
                     type !== 'range' && type !== 'image' && type !== 'color';
            }
            return tag === 'TEXTAREA' || el.isContentEditable === true;
          }

          function box(el, win){
            if (el.isContentEditable) {
              try {
                var sel = win.getSelection();
                if (sel && sel.rangeCount) {
                  var r = sel.getRangeAt(0).getBoundingClientRect();
                  if (r && r.height > 0) return r;
                }
              } catch(e) {}
            }
            return el.getBoundingClientRect();
          }

          function locate(){
            var el = document.activeElement;
            var win = window;
            var off = 0;
            var depth = 0;
            while (el && (el.tagName === 'IFRAME' || el.tagName === 'FRAME') && depth++ < 4) {
              var outline = el.getBoundingClientRect();
              var doc = null;
              try { doc = el.contentDocument; } catch(e) { doc = null; }
              var inner = doc ? doc.activeElement : null;
              if (!inner || inner === doc.body) {
                return { frame: true, top: off + outline.top, bottom: off + outline.bottom };
              }
              watch(doc);
              win = el.contentWindow || win;
              off += outline.top;
              el = inner;
            }
            if (!editable(el)) return null;
            var r = box(el, win);
            return { frame: false, top: off + r.top, bottom: off + r.bottom };
          }

          function report(){
            var at = locate();
            if (!at) return;
            var vv = window.visualViewport;
            var lift = vv ? vv.offsetTop : 0;
            var zoom = (vv && vv.scale) ? vv.scale : 1;
            var px = (window.devicePixelRatio || 1) * zoom;
            try {
              $bridge.focus(at.frame, (at.top - lift) * px, (at.bottom - lift + $MARGIN_CSS) * px);
            } catch(e) {}
          }

          function kick(){ report(); setTimeout(report, 200); }

          var queued = false;
          function soon(){
            if (queued) return;
            queued = true;
            var run = function(){ queued = false; report(); };
            if (window.requestAnimationFrame) requestAnimationFrame(run); else setTimeout(run, 16);
          }
          if (window.visualViewport) {
            window.visualViewport.addEventListener('resize', soon);
            window.visualViewport.addEventListener('scroll', soon);
          }

          function watch(doc){
            try {
              if (!doc || doc.$docFlag) return;
              doc.$docFlag = true;
              doc.addEventListener('focusin', kick, true);
            } catch(e) {}
          }

          window.${mark}Report = report;
          watch(document);
        })();
        """.trimIndent()
    }
}
