package com.deepbassquest.deepbassquestgame

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember

class MainActivity : ComponentActivity() {
    private val game: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            window.insetsController?.apply {
                hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = 5894
        }

        setContent {
            DeepBassTheme {
                val sound = remember { GameSound(this@MainActivity) }
                sound.enabled = game.player.sound
                DisposableEffect(Unit) {
                    onDispose { sound.release() }
                }
                LaunchedEffect(Unit) { game.initialize(this@MainActivity) }
                LaunchedEffect(game.initialized) {
                    if (game.initialized) {
                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                }
                CompositionLocalProvider(LocalGameSound provides sound) {
                    BackHandler(game.screen != GameScreen.HOME && game.initialized) { game.back() }
                    DeepBassQuestApp(game)
                }
            }
        }
    }
}
