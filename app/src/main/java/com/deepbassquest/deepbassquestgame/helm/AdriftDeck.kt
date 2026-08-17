package com.deepbassquest.deepbassquestgame.helm

import android.content.Intent
import android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
import android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
import android.content.Intent.FLAG_ACTIVITY_NEW_TASK
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.deepbassquest.deepbassquestgame.R
import com.deepbassquest.deepbassquestgame.boot.HarborGate
import com.deepbassquest.deepbassquestgame.keel.Immersion
import com.deepbassquest.deepbassquestgame.mooring.LinkScout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/*
 * Surfaced when the tide has gone out on the connection.
 *
 * The framing image fills the screen and a single dive button waits at the
 * foot. A tap does a real reachability handshake — never a bare capability
 * poll — and either walks the user back into the shell (with the page they
 * were on, if any) or resets the router. Falling back to the router matters
 * on the very first install: on an offline first launch nothing has spoken
 * to AppsFlyer yet, and pretending otherwise would file the paid install as
 * organic.
 */
class AdriftDeck : AppCompatActivity() {

    companion object {
        const val EXTRA_RETURN_URL = "adrift_return_url"
    }

    private val scope = CoroutineScope(Dispatchers.Main)
    private lateinit var pilot: LinkScout
    private var diveButton: TextView? = null
    private var lastPage: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pilot = LinkScout(applicationContext)
        lastPage = intent.getStringExtra(EXTRA_RETURN_URL)

        // No safe-area strips. The window has to draw right into where the
        // system bars and cutout would sit, or the branded backdrop is boxed
        // in by black bands the operator wanted gone.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val backdrop = if (landscape) R.drawable.dbq_nowifi_landscape else R.drawable.dbq_nowifi_portrait

        val deck = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.BLACK)
            fitsSystemWindows = false
        }

        val poster = ImageView(this).apply {
            setImageResource(backdrop)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        deck.addView(poster)

        val dive = TextView(this).apply {
            text = "RETRY"
            textSize = 17f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            letterSpacing = 0.06f
            setBackgroundResource(R.drawable.dbq_btn_accept)
            setTextColor(Color.parseColor("#00252B"))
            setOnClickListener { probeAndSail() }
        }
        diveButton = dive
        val holder = FrameLayout.LayoutParams(
            dp(200), dp(54),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = dp(48) }
        deck.addView(dive, holder)

        setContentView(deck)
        Immersion.engage(this)

        // The default network callback is faster than the button — if the link
        // pops back on its own, ride it back in without waiting for a tap.
        scope.launch { pilot.stateFlow.collect { alive -> if (alive) probeAndSail() } }
    }

    private fun probeAndSail() {
        diveButton?.text = "Connecting…"
        diveButton?.isEnabled = false
        scope.launch {
            if (!pilot.reachable()) {
                diveButton?.text = "RETRY"
                diveButton?.isEnabled = true
                return@launch
            }
            val ticket = buildOnwardTicket()
            startActivity(ticket)
            finish()
        }
    }

    private fun buildOnwardTicket(): Intent {
        val where = lastPage
        return if (!where.isNullOrBlank()) {
            Intent(this, DeckView::class.java)
                .putExtra(DeckView.EXTRA_STREAM_URL, where)
                .setFlags(FLAG_ACTIVITY_CLEAR_TOP)
        } else {
            Intent(this, HarborGate::class.java)
                .setFlags(FLAG_ACTIVITY_CLEAR_TASK or FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        recreate()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
