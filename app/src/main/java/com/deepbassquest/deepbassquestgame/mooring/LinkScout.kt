package com.deepbassquest.deepbassquestgame.mooring

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * A two-tier connectivity probe.
 *
 * The cheap tier is [linkUp]: does the OS think there is an active network
 * advertising internet capability. The honest tier is [reachable]: can a raw
 * TCP handshake actually complete on public infrastructure.
 *
 * Why the honest tier has to exist: `NET_CAPABILITY_INTERNET` describes
 * intent, not delivery. Behind an active VPN the per-uid `activeNetwork` is
 * the tunnel, so dropping Wi-Fi never triggers `onLost` on the callback and
 * the caps stay CONNECTED/VALIDATED over nothing at all. Captive portals do
 * exactly the same trick. A real handshake is the only way to tell.
 */
class LinkScout(ctx: Context) {

    private val connectivity: ConnectivityManager =
        ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE)
                as ConnectivityManager

    /**
     * The cheap capability check — instant, no I/O.
     */
    fun linkUp(): Boolean {
        val active = connectivity.activeNetwork ?: return false
        val caps = connectivity.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * A real TCP handshake against two IP literals on two ports.
     *
     * Two anchors so a blocked outbound port at one hop is not interpreted
     * as "the internet is gone"; literal addresses because a hostname would
     * need DNS, and DNS is precisely the resolver that stalls forever down
     * a broken tunnel.
     */
    suspend fun reachable(): Boolean = withContext(Dispatchers.IO) {
        for ((host, port) in PROBE_ANCHORS) {
            val ok = try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(host, port), HANDSHAKE_MS)
                    true
                }
            } catch (_: Throwable) {
                false
            }
            if (ok) return@withContext true
        }
        false
    }

    /**
     * A stream of the DEFAULT network's up/down state.
     *
     * Registering the default-network callback (rather than a request with a
     * capability filter) means `onLost` arrives the instant the underlying
     * transport is switched off, so a loaded deck can react even when no
     * request is currently in flight.
     */
    val stateFlow: Flow<Boolean> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(false)
            }

            override fun onUnavailable() {
                trySend(false)
            }

            override fun onCapabilitiesChanged(
                network: Network,
                caps: NetworkCapabilities
            ) {
                trySend(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            }
        }
        connectivity.registerDefaultNetworkCallback(callback)
        trySend(linkUp())
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    private companion object {
        private val PROBE_ANCHORS = listOf(
            "1.1.1.1" to 443,
            "8.8.8.8" to 53,
        )
        private const val HANDSHAKE_MS = 2_000
    }
}
