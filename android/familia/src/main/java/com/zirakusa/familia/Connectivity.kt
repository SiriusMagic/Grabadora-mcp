package com.zirakusa.familia

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Whether the phone has internet, for «Sin conexión». Only the apps that use the internet ask; they declare
 * ACCESS_NETWORK_STATE (a normal permission, no prompt). Without it the answer is always «online», so the banner never
 * shows by mistake and nothing crashes.
 */
object Connectivity {
    /** Online = a network that reaches the internet. Validation is not required: a captive portal still counts as connected. */
    fun online(hasInternet: Boolean, blocked: Boolean = false) = hasInternet && !blocked

    fun canWatch(context: Context) =
        context.checkSelfPermission(Manifest.permission.ACCESS_NETWORK_STATE) == PackageManager.PERMISSION_GRANTED

    // canWatch checks ACCESS_NETWORK_STATE at run time first: lint cannot see that across functions.
    @SuppressLint("MissingPermission")
    fun isOnline(context: Context): Boolean {
        if (!canWatch(context)) return true
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.activeNetwork?.let(cm::getNetworkCapabilities) ?: return false
        return online(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
    }
}

/** The connection as Compose state, updated while the screen is shown. Watches only after canWatch (see isOnline). */
@SuppressLint("MissingPermission")
@Composable fun rememberOnline(): State<Boolean> {
    val context = LocalContext.current.applicationContext
    val state = remember { mutableStateOf(Connectivity.isOnline(context)) }
    DisposableEffect(context) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        if (cm == null || !Connectivity.canWatch(context)) return@DisposableEffect onDispose { }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                state.value = Connectivity.online(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            }
            override fun onLost(network: Network) { state.value = false }
            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                state.value = Connectivity.online(Connectivity.isOnline(context), blocked)
            }
        }
        val registered = runCatching { cm.registerDefaultNetworkCallback(callback) }.isSuccess
        state.value = Connectivity.isOnline(context)
        onDispose { if (registered) runCatching { cm.unregisterNetworkCallback(callback) } }
    }
    return state
}
