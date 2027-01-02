package io.beebeeb.twofa.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import kotlinx.coroutines.awaitCancellation

/** Calls [onBack] when the phone gets a connection it may use, until it is cancelled. The first answer of Android is about now, not about coming back. */
internal suspend fun networkBack(context: Context, onBack: () -> Unit) {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
    val callback = object : ConnectivityManager.NetworkCallback() {
        // Null without a network, and also while Android still blocks it for this app.
        private var known = manager.activeNetwork

        override fun onAvailable(network: Network) {
            // From Android 10 on onBlockedStatusChanged always follows at once, and says whether the app may use it.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) free(network)
        }

        /** On Android 15 and later an app that has just come to the front has a blocked network first, and a free one a moment later. */
        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
            if (blocked) known = null else free(network)
        }

        override fun onLost(network: Network) {
            known = null
        }

        private fun free(network: Network) {
            if (network != known) onBack()
            known = network
        }
    }
    try {
        manager.registerDefaultNetworkCallback(callback)
    } catch (_: RuntimeException) {
        return
    }
    try {
        awaitCancellation()
    } finally {
        manager.unregisterNetworkCallback(callback)
    }
}
