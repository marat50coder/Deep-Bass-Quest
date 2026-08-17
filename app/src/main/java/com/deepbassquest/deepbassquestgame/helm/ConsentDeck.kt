package com.deepbassquest.deepbassquestgame.helm

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.deepbassquest.deepbassquestgame.R
import com.deepbassquest.deepbassquestgame.hold.StowStore
import com.deepbassquest.deepbassquestgame.keel.Immersion

/*
 * Optional prompt raised ahead of the WebView, offered whenever notification
 * status is still open — neither granted nor written off by the operating
 * system. The row at the bottom carries two pills: ACCEPT (invites the real
 * dialog) and SKIP (snoozes this screen).
 */
class ConsentDeck : AppCompatActivity() {

    private lateinit var hold: StowStore
    private var queuedUrl: String? = null

    // Route the OS answer straight through. A single decline in the platform
    // dialog is treated as a proper "no": the OS would still open the dialog a
    // second time, but returning to this screen after a refusal there reads as
    // nagging (this screen has no dismiss control, unlike the dialog).
    private val osProbe = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { yes ->
        if (yes) hold.notifGranted = true else hold.notifOsDenied = true
        handOff()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hold = StowStore(applicationContext)
        queuedUrl = intent.getStringExtra(EXTRA_TARGET_URL)

        // Same edge-to-edge treatment as AdriftDeck — backdrop covers the
        // whole panel, no black bands around it.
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

        val portrait = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val backdrop = if (portrait) R.drawable.dbq_notif_portrait else R.drawable.dbq_notif_landscape

        val deck = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.BLACK)
            fitsSystemWindows = false
        }
        deck.addView(ImageView(this).apply {
            setImageResource(backdrop)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        })

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = dp(40) }
        }
        bar.addView(pill("ACCEPT", primary = true).apply { setOnClickListener { onYes() } })
        bar.addView(spacer(16))
        bar.addView(pill("SKIP", primary = false).apply { setOnClickListener { onNo() } })
        deck.addView(bar)

        setContentView(deck)
        Immersion.engage(this)
    }

    private fun onYes() {
        val tiramisu = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (!tiramisu) {
            hold.notifGranted = true
            handOff()
            return
        }
        val already = ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (already) {
            hold.notifGranted = true
            handOff()
        } else {
            hold.notifOsAsked = true
            osProbe.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun onNo() {
        hold.snoozeConsent()
        handOff()
    }

    // Hop into the shell directly rather than back through the launcher; the
    // launcher would rebuild the splash on top of everything.
    private fun handOff() {
        val nextStop = Intent(this, DeckView::class.java).apply {
            queuedUrl?.let { putExtra(DeckView.EXTRA_STREAM_URL, it) }
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(nextStop)
        finish()
    }

    private fun pill(label: String, primary: Boolean): TextView = TextView(this).apply {
        text = label
        textSize = if (primary) 17f else 16f
        gravity = Gravity.CENTER
        setPadding(dp(28), dp(14), dp(28), dp(14))
        setTypeface(null, Typeface.BOLD)
        letterSpacing = 0.08f
        if (primary) {
            setBackgroundResource(R.drawable.dbq_btn_accept)
            setTextColor(Color.parseColor("#00252B"))
            setShadowLayer(2f, 0f, 1f, Color.parseColor("#4DFFFFFF"))
        } else {
            setBackgroundResource(R.drawable.dbq_btn_skip)
            setTextColor(Color.parseColor("#35D6DC"))
            setShadowLayer(4f, 0f, 0f, Color.BLACK)
        }
        layoutParams = LinearLayout.LayoutParams(dp(150), dp(54))
    }

    private fun spacer(width: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(width), 1)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        recreate()
    }

    companion object {
        const val EXTRA_TARGET_URL = "consent_target_url"
    }
}
