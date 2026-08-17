package com.deepbassquest.deepbassquestgame.keel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import com.deepbassquest.deepbassquestgame.R

/*
 * The launch splash: the title's loading artwork with an animated progress
 * bar sitting on top of it. One instance per launch is enough.
 *
 * Two flavours:
 *   • [determinate] — fills over [spanMs], then calls back.
 *   • indeterminate — eases toward ~92% with a travelling highlight and
 *     never lands on a clock. The router uses this while the gray/white
 *     decision runs for an unknown duration; the caption keeps its dots
 *     animating so the screen never looks stuck. When the decision has
 *     landed, [settle] carries the bar to 100% and only then hands over.
 *
 * The bar is dimensioned in dp from its own width, never from the view
 * height — landscape collapses the height, and sizing against it turned the
 * bar into a hairline (pitfalls #36).
 */
class SplashBoard(
    context: Context,
    private val determinate: Boolean = false,
    private val spanMs: Long = 2400L,
    private val onSettled: () -> Unit,
) : View(context) {

    // ── palette + geometry constants ──────────────────────────────────

    private val goldAccent = 0xFFFFC43D.toInt()
    private val cyanGlow   = 0xFF35D6DC.toInt()
    private val dp         = context.resources.displayMetrics.density

    // ── paint objects ─────────────────────────────────────────────────

    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    // ── mutable animation state ───────────────────────────────────────

    private var attachedAt = 0L
    private var handedOff = false
    private var progressShown = 0f

    private var closeStartedAt = 0L
    private var closeAnchor = 0f
    private var closeCallback: (() -> Unit)? = null

    private val artworkCache = HashMap<Int, Bitmap?>()

    // ── lifecycle ─────────────────────────────────────────────────────

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attachedAt = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    /** The verdict has arrived: drive the bar to 100%, wait a beat, then hand over. */
    fun settle(then: () -> Unit) {
        if (closeStartedAt != 0L) return
        closeCallback = then
        closeAnchor = progressShown
        closeStartedAt = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    // ── frame renderer ────────────────────────────────────────────────

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()

        renderArtwork(canvas, w, h)
        renderFooterScrim(canvas, w, h)

        val age = SystemClock.uptimeMillis() - attachedAt
        renderCaption(canvas, w, h, age)

        val progress = advanceProgress(age)
        progressShown = progress
        renderBar(canvas, w, h, progress, moving = !determinate, phase = age)

        if (progress >= 1f && !handedOff) {
            handedOff = true
            val cb = when {
                determinate -> onSettled
                else -> closeCallback ?: {}
            }
            closeCallback = null
            postDelayed({ cb() }, HOLD_MS)
            return
        }
        postInvalidateOnAnimation()
    }

    private fun advanceProgress(age: Long): Float = when {
        determinate -> (age.toFloat() / spanMs).coerceIn(0f, 1f)
        closeStartedAt != 0L -> {
            val run = ((SystemClock.uptimeMillis() - closeStartedAt).toFloat() / CLOSE_MS)
                .coerceIn(0f, 1f)
            closeAnchor + (1f - closeAnchor) * run
        }
        else -> {
            val t = age / 1000f
            val eased = 0.92f * (1f - Math.exp((-t / 1.1f).toDouble()).toFloat())
            eased.coerceIn(0f, 0.95f)
        }
    }

    private fun renderCaption(canvas: Canvas, w: Float, h: Float, age: Long) {
        val dots = ".".repeat(((age / 400L) % 4L).toInt())
        letters.textSize = 15f * dp
        letters.color = goldAccent
        letters.setShadowLayer(3f * dp, 0f, 1.5f * dp, Color.BLACK)
        canvas.drawText("Loading$dots", w / 2f, captionBaseline(w, h), letters)
        letters.clearShadowLayer()
    }

    // ── artwork layer ─────────────────────────────────────────────────

    private fun renderArtwork(canvas: Canvas, w: Float, h: Float) {
        val landscape = w > h
        val res = if (landscape) R.drawable.dbq_loading_landscape else R.drawable.dbq_loading_portrait
        val bmp = artFor(res)

        if (bmp == null) {
            brush.shader = LinearGradient(
                0f, 0f, 0f, h,
                0xFF021C30.toInt(), 0xFF010A14.toInt(),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, brush)
            brush.shader = null
            return
        }

        val scale = maxOf(w / bmp.width, h / bmp.height)
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        val target = RectF(
            (w - dw) / 2f, (h - dh) / 2f,
            (w + dw) / 2f, (h + dh) / 2f
        )
        canvas.drawBitmap(bmp, null, target, null)
    }

    private fun artFor(res: Int): Bitmap? = artworkCache.getOrPut(res) {
        runCatching { BitmapFactory.decodeResource(resources, res) }.getOrNull()
    }

    private fun renderFooterScrim(canvas: Canvas, w: Float, h: Float) {
        val top = h - maxOf(h * 0.20f, 120f * dp)
        brush.style = Paint.Style.FILL
        brush.shader = LinearGradient(
            0f, top, 0f, h,
            0x00000000, 0xAA000000.toInt(),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, top, w, h, brush)
        brush.shader = null
    }

    // ── bar geometry + rendering ──────────────────────────────────────

    private fun barLength(w: Float): Float = minOf(w * 0.62f, 420f * dp)

    private fun barGirth(w: Float): Float =
        (barLength(w) / 19f).coerceIn(15f * dp, 26f * dp)

    private fun captionBaseline(w: Float, h: Float): Float =
        h - BOTTOM_DP * dp - barGirth(w) - 12f * dp

    private fun renderBar(
        canvas: Canvas,
        w: Float,
        h: Float,
        progress: Float,
        moving: Boolean,
        phase: Long,
    ) {
        val len = barLength(w)
        val thk = barGirth(w)
        val x0 = (w - len) / 2f
        val y0 = h - BOTTOM_DP * dp - thk
        val r = thk / 2f

        brush.style = Paint.Style.FILL
        brush.color = 0xCC001018.toInt()
        canvas.drawRoundRect(x0, y0, x0 + len, y0 + thk, r, r, brush)

        if (progress > 0f) {
            val filled = len * progress
            brush.shader = LinearGradient(
                x0, y0, x0 + len, y0,
                cyanGlow, goldAccent,
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(x0, y0, x0 + filled, y0 + thk, r, r, brush)
            brush.shader = null

            if (moving && filled > thk) {
                paintShimmer(canvas, x0, y0, len, thk, r, filled, phase)
            }
        }

        brush.style = Paint.Style.STROKE
        brush.strokeWidth = 2f * dp
        brush.color = goldAccent
        canvas.drawRoundRect(x0, y0, x0 + len, y0 + thk, r, r, brush)
        brush.style = Paint.Style.FILL
    }

    private fun paintShimmer(
        canvas: Canvas,
        x0: Float,
        y0: Float,
        len: Float,
        thk: Float,
        r: Float,
        filled: Float,
        phase: Long,
    ) {
        val sw = len * 0.18f
        val cycle = 1400f
        val position = (phase % cycle.toLong()) / cycle
        val cx = x0 + (filled + sw) * position - sw
        val left = cx.coerceIn(x0, x0 + filled)
        val right = (cx + sw).coerceIn(x0, x0 + filled)
        if (right <= left) return
        brush.shader = LinearGradient(
            left, y0, right, y0,
            0x00FFFFFF, 0x66FFFFFF,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(left, y0, right, y0 + thk, r, r, brush)
        brush.shader = null
    }

    private companion object {
        const val BOTTOM_DP = 44f
        const val CLOSE_MS = 280f
        const val HOLD_MS = 420L
    }
}
