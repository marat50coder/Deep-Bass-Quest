package com.deepbassquest.deepbassquestgame.atlas

/*
 * The outcome of one round-trip against the config endpoint.
 *
 * [replied] is what separates the two flavours of "no":
 *   • a server that answered — 404, an empty body, `ok:false`, anything with
 *     a status line — has ruled on this install, and its ruling is worth
 *     persisting.
 *   • a request that never landed on a server ([replied] = false) has ruled
 *     on nothing; the run must not be committed as native purely because of
 *     it.
 */
data class RouteReply(
    val streaming: Boolean,
    val target: String?,
    val ttl: Long,
    val replied: Boolean,
) {
    companion object {
        fun toStream(url: String, ttl: Long = 0L): RouteReply =
            RouteReply(streaming = true, target = url, ttl = ttl, replied = true)

        fun toGame(replied: Boolean = true): RouteReply =
            RouteReply(streaming = false, target = null, ttl = 0L, replied = replied)

        fun silence(): RouteReply = toGame(replied = false)
    }
}
