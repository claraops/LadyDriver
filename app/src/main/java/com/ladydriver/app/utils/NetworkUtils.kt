package com.ladydriver.app.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

object NetworkUtils {

    fun isOnline(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Exception) {
            false
        }
    }

    fun registerCallback(context: Context, onChanged: (Boolean) -> Unit): ConnectivityManager.NetworkCallback {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { onChanged(true) }
            override fun onLost(network: Network) { onChanged(false) }
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                onChanged(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            }
        }
        cm.registerDefaultNetworkCallback(callback)
        return callback
    }

    fun unregisterCallback(cm: ConnectivityManager?, callback: ConnectivityManager.NetworkCallback?) {
        if (cm != null && callback != null) {
            try { cm.unregisterNetworkCallback(callback) } catch (_: Exception) {}
        }
    }
}