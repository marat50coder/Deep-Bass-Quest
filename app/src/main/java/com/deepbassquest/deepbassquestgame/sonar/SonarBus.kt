package com.deepbassquest.deepbassquestgame.sonar

/**
 * A tiny in-process courier for single-use push URLs. Nothing here ever hits
 * disk — that is the whole point of the "one-shot" contract with the sender.
 *
 * Two flight paths, and they diverge on where the tap lands:
 *  * A push received (or opened) while the deck is drawn is fired at
 *    [warmSink] directly and forgotten.
 *  * A push tap fielded while the app was backgrounded resumes at the
 *    launcher, and by that moment the deck's sink has already been cleared
 *    in `onStop`. So the URL is stowed on hold, the launcher does nothing
 *    visual, and the deck reclaims it on its next `onStart`. Painting a
 *    splash for this hop would just replace the page the user paused on.
 */
object SonarBus {

    /** True from the deck's `onCreate` through `onDestroy`, screen state ignored. */
    @Volatile
    var shellAlive: Boolean = false

    /** Sink installed by the live deck; null whenever the deck is not attached. */
    @Volatile
    var warmSink: ((String) -> Unit)? = null

    // Held for at most one hand-off, cleared as soon as it is claimed.
    @Volatile
    private var pending: String? = null

    /**
     * Hand a URL to whichever end of the pipeline is currently available.
     *
     * @return `true` when the deck (live or briefly detached) will take the
     *         URL — the caller must then step aside and route nothing.
     */
    fun deliver(url: String): Boolean {
        val sink = warmSink
        if (sink != null) {
            sink(url)
            return true
        }
        if (!shellAlive) return false
        pending = url
        return true
    }

    /** Pop whatever [deliver] parked while no sink was attached. */
    fun drain(): String? {
        val held = pending
        pending = null
        return held
    }
}
