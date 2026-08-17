package com.deepbassquest.deepbassquestgame.keel

import android.app.Activity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/*
 * Edge-to-edge immersive helper used by the gray screens. It has to run
 * strictly AFTER `setContentView`: touching the insets controller before the
 * decor view is around throws (pitfalls #2). Reading `window.decorView` here
 * also forces its instantiation before the controller is asked for.
 */
object Immersion {

    fun engage(activity: Activity) {
        val win = activity.window
        WindowCompat.setDecorFitsSystemWindows(win, false)
        val controller = WindowCompat.getInsetsController(win, win.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }
}
