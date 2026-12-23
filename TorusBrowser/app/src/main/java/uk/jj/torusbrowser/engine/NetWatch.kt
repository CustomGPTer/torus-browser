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

/**
 * Watches for a VPN (for "Only browse with a VPN") and mobile data (for Data saver). Looks at nothing else.
 * Only this app's own default route counts: a VPN that exists on the phone but doesn't carry this
 * app's traffic (split tunnelling, or a second network) is not a VPN for Torus Browser.
 */
object NetWatch {
    var vpn by mutableStateOf(false)
        private set
    var metered by mutableStateOf(false)
        private set
    var online by mutableStateOf(true)
        private set
    /** False until the network has been looked at once. */
    var known by mutableStateOf(false)
        private set
    private val onLost = ArrayList<() -> Unit>()

    /** Runs [f] whenever "Only browse with a VPN" starts holding traffic back (to stop transfers in flight). */
    fun whenVpnLost(f: () -> Unit) { synchronized(onLost) { onLost += f } }

    /** True when "Only browse with a VPN" is on and this app's traffic isn't going through one. */
    fun mustHold(): Boolean {
        val s = runCatching { uk.jj.torusbrowser.TorusApp.instance.settings }.getOrNull() ?: return false
        return s.vpnMode == "block" && (!known || !vpn)
    }

    fun start(ctx: Context) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return
        fun update(caps: NetworkCapabilities?) {
            val was = mustHold()
            vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false
            online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            known = true
            if (Engine.vpnUp != vpn || Engine.metered != metered) {
                Engine.vpnUp = vpn
                Engine.metered = metered
                Engine.sendConfig()
            }
            if (!was && mustHold()) synchronized(onLost) { onLost.toList() }.forEach { runCatching { it() } }
        }
        // The app's own default network (what its connections actually use).
        update(cm.getNetworkCapabilities(cm.activeNetwork))
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { Engine.scope.launch { update(caps) } }
            override fun onLost(network: Network) { Engine.scope.launch { update(cm.getNetworkCapabilities(cm.activeNetwork)) } }
        })
    }
}
