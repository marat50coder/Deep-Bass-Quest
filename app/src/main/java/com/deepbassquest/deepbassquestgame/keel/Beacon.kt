package com.deepbassquest.deepbassquestgame.keel

import android.util.Log
import com.deepbassquest.deepbassquestgame.BuildConfig

/*
 * One funnel for every diagnostic line the gray flow writes. Debug builds
 * hand them straight to logcat; release builds fold the [BuildConfig.DEBUG]
 * check to a compile-time `false`, and R8 discards the whole branch — so a
 * shipped title never leaks anything into logcat. Concentrating the calls
 * here also gives us one place to add a tag prefix or hush a chatty area
 * during bring-up.
 */
internal object Beacon {

    fun info(tag: String, msg: String) {
        if (BuildConfig.DEBUG) Log.i(tag, msg)
    }

    fun warn(tag: String, msg: String) {
        if (BuildConfig.DEBUG) Log.w(tag, msg)
    }

    fun warn(tag: String, msg: String, cause: Throwable) {
        if (BuildConfig.DEBUG) Log.w(tag, msg, cause)
    }

    fun error(tag: String, msg: String, cause: Throwable) {
        if (BuildConfig.DEBUG) Log.e(tag, msg, cause)
    }
}
