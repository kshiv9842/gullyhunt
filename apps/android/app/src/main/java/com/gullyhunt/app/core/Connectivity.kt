package com.gullyhunt.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Internet reachability (validated network). Villages often drop to no signal mid-hunt. */
object Connectivity {
    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * Online state of the default network.
     * - Uses the capabilities handed to the callback (querying ConnectivityManager inside a
     *   callback can be stale).
     * - `onLost` of an old network (Wi-Fi ↔ mobile switch) no longer means "offline".
     * - While offline, checks again every 10 s, so a missed callback can't leave the app stuck
     *   on "no internet" when the phone is online.
     */
    fun onlineFlow(context: Context): Flow<Boolean> = callbackFlow {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        var current: Network? = null
        var online = isOnline(context)
        fun emit(v: Boolean) { online = v; trySend(v) }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { current = network }
            override fun onLost(network: Network) {
                if (current == null || network == current) { current = null; emit(false) }
            }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                current = network
                emit(
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                )
            }
        }
        emit(online)
        cm?.registerDefaultNetworkCallback(callback)
        val recheck = launch {
            while (true) {
                delay(10_000)
                if (!online && isOnline(context)) emit(true)
            }
        }
        awaitClose {
            recheck.cancel()
            cm?.unregisterNetworkCallback(callback)
        }
    }.distinctUntilChanged()
}
