// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch

/** Watches for a VPN (for "Only browse with a VPN") and mobile data (for Data saver). Looks at nothing else. */
object NetWatch {
    var vpn by mutableStateOf(false)
        private set
    var metered by mutableStateOf(false)
        private set
    var online by mutableStateOf(true)
        private set

    fun start(ctx: Context) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return
        fun update(caps: NetworkCapabilities?) {
            vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true || anyVpn(cm)
            metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false
            online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            if (Engine.vpnUp != vpn || Engine.metered != metered) {
                Engine.vpnUp = vpn
                Engine.metered = metered
                Engine.sendConfig()
            }
        }
        update(cm.getNetworkCapabilities(cm.activeNetwork))
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { Engine.scope.launch { update(caps) } }
            override fun onLost(network: Network) { Engine.scope.launch { update(cm.getNetworkCapabilities(cm.activeNetwork)) } }
        })
    }

    @Suppress("DEPRECATION")
    private fun anyVpn(cm: ConnectivityManager): Boolean =
        runCatching { cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true } }.getOrDefault(false)
}
