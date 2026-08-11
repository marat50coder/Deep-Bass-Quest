package com.deepbassquest.deepbassquestgame

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.runtime.staticCompositionLocalOf

class GameSound(context: Context) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val sounds = mapOf(
        "click" to pool.load(context, R.raw.button_click_sound_asset, 1),
        "cast" to pool.load(context, R.raw.fishing_cast_sound_asset, 1),
        "catch" to pool.load(context, R.raw.fish_catch_sound_asset, 1),
        "bite" to pool.load(context, R.raw.fish_bite_sound_asset, 1),
        "chest" to pool.load(context, R.raw.treasure_chest_open_sound_asset, 1),
        "rare" to pool.load(context, R.raw.rare_item_discovery_sound_asset, 1),
        "upgrade" to pool.load(context, R.raw.fishing_rod_upgrade_sound_asset, 1)
    )

    var enabled: Boolean = true

    fun play(name: String) {
        if (enabled) sounds[name]?.let { pool.play(it, 0.8f, 0.8f, 1, 0, 1f) }
    }

    fun release() = pool.release()
}

val LocalGameSound = staticCompositionLocalOf<GameSound?> { null }
