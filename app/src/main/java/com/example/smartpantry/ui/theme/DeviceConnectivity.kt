package com.example.smartpantry.ui.theme

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext

internal data class DeviceConnectivity(val offline: Boolean, val validated: Boolean)

@Composable
internal fun rememberDeviceConnectivity(): DeviceConnectivity {
    val context = LocalContext.current
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    fun current(): DeviceConnectivity = try {
        val network = manager?.activeNetwork
        DeviceConnectivity(
            offline = manager != null && network == null,
            validated = network != null && manager?.getNetworkCapabilities(network)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        )
    } catch (_: SecurityException) {
        DeviceConnectivity(offline = false, validated = false)
    }

    return produceState(current(), manager) {
        if (manager == null) return@produceState
        val handler = Handler(Looper.getMainLooper())
        val refresh = Runnable { value = current() }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { handler.post(refresh) }
            override fun onLost(network: Network) { handler.post(refresh) }
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                handler.post(refresh)
            }
        }
        try {
            manager.registerDefaultNetworkCallback(callback)
        } catch (_: SecurityException) {
            return@produceState
        }
        awaitDispose {
            manager.unregisterNetworkCallback(callback)
            handler.removeCallbacks(refresh)
        }
    }.value
}
