package com.deepbassquest.deepbassquestgame.hold

import com.deepbassquest.deepbassquestgame.BuildConfig

/*
 * Reversal of the build-time string masking. Never given a hand-written array —
 * every input comes back from a BuildConfig field the build produced — so this
 * object holds no independent knowledge of what it decodes.
 *
 * Three interchangeable shapes coexist here; which one this build actually uses
 * is fixed by [BuildConfig.MASK_MODE], driven by tide.codecMode. Each byte is
 * recovered by XOR-ing the encoded value against the rolling key byte plus a
 * per-index mix, calculated identically by the encoder in build.gradle.kts.
 */
internal object Unmask {

    fun text(masked: IntArray): String {
        val n = masked.size
        if (n == 0) return ""

        val key = BuildConfig.MASK_KEY
        val mul = BuildConfig.MASK_MUL
        val off = BuildConfig.MASK_OFF
        val keyLen = key.size
        val shape = BuildConfig.MASK_MODE
        val out = ByteArray(n)

        var i = 0
        while (i < n) {
            val mix = when (shape) {
                1    -> (i * mul + off + (i shr 2)) and 0xFF
                2    -> ((i + 1) * mul + (off xor i)) and 0xFF
                else -> (i * i * mul + off) and 0xFF
            }
            val k = key[i % keyLen] and 0xFF
            out[i] = ((masked[i] and 0xFF) xor k xor mix).toByte()
            i++
        }
        return String(out, Charsets.UTF_8)
    }
}
