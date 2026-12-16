package dev.ultragit.uploader.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

object NetworkMonitor {
    fun isOnline(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isUnmetered(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}

/** Suspends until an unmetered, internet-capable network is available. */
suspend fun awaitUnmetered(context: Context): Unit = awaitNetwork(context, requireUnmetered = true)

/** Suspends until any internet-capable network is available. */
suspend fun awaitOnline(context: Context): Unit = awaitNetwork(context, requireUnmetered = false)

/**
 * Waits for an internet-capable network for at most [timeoutMillis]. Returns false when the budget
 * ran out, so a caller can decide to fail instead of waiting forever.
 */
suspend fun awaitOnline(context: Context, timeoutMillis: Long): Boolean {
    if (NetworkMonitor.isOnline(context)) return true
    return kotlinx.coroutines.withTimeoutOrNull(timeoutMillis) {
        awaitOnline(context)
        true
    } ?: NetworkMonitor.isOnline(context)
}

private suspend fun awaitNetwork(context: Context, requireUnmetered: Boolean) {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
    val usable = { caps: NetworkCapabilities? ->
        caps != null &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (!requireUnmetered || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
    }
    while (true) {
        if (usable(manager.getNetworkCapabilities(manager.activeNetwork))) return
        val changed = kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { cont ->
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: android.net.Network, caps: NetworkCapabilities) {
                    if (usable(caps) && cont.isActive) {
                        runCatching { manager.unregisterNetworkCallback(this) }
                        cont.resumeWith(Result.success(true))
                    }
                }
            }
            cont.invokeOnCancellation { runCatching { manager.unregisterNetworkCallback(callback) } }
            val registered = runCatching { manager.registerDefaultNetworkCallback(callback) }.isSuccess
            if (!registered && cont.isActive) cont.resumeWith(Result.success(false))
        }
        if (changed) return
        // Registration failed (rare, usually a vendor restriction): poll instead of spinning.
        kotlinx.coroutines.delay(30_000)
    }
}
