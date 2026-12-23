// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.torproject.jni.TorService

/**
 * Tor, run inside the app only while a Tor tab is open. Tor tabs reach sites
 * through three Tor relays, so sites see a Tor address instead of yours.
 */
object Tor {
    enum class State { OFF, STARTING, READY, ERROR }

    var state by mutableStateOf(State.OFF)
        private set
    var progress by mutableIntStateOf(0)
        private set
    private var service: TorService? = null
    private var bound = false
    private var app: Context? = null
    private var poll: Job? = null
    private var stopJob: Job? = null
    /** Tor's own "ON" signal: only then is its control connection signed in and safe to ask. */
    private var torOn = false

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = (binder as? TorService.LocalBinder)?.service
            if (torOn) watch()
        }
        override fun onServiceDisconnected(name: ComponentName?) { service = null; setReady(false); state = State.OFF }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.getStringExtra(TorService.EXTRA_STATUS)) {
                TorService.STATUS_STARTING -> if (state != State.READY) state = State.STARTING
                TorService.STATUS_OFF -> { torOn = false; poll?.cancel(); setReady(false); if (bound) state = State.STARTING }
                TorService.STATUS_ON -> { torOn = true; watch() }
            }
        }
    }

    fun start(context: Context) {
        stopJob?.cancel()
        if (bound) return
        val c = context.applicationContext
        app = c
        state = State.STARTING
        progress = 0
        torOn = false
        LocalBroadcastManager.getInstance(c).registerReceiver(receiver, IntentFilter(TorService.ACTION_STATUS))
        bound = c.bindService(Intent(c, TorService::class.java), conn, Context.BIND_AUTO_CREATE)
        if (!bound) state = State.ERROR
    }

    /** Waits for the circuit, then tells Shields to open Tor tabs. */
    private fun watch() {
        if (poll?.isActive == true) return
        poll = Engine.scope.launch {
            while (isActive && bound) {
                val s = service
                if (s != null && torOn) {
                    val info = withContext(Dispatchers.IO) {
                        runCatching { s.getInfo("status/bootstrap-phase") }.getOrNull() to
                            runCatching { s.getInfo("status/circuit-established") }.getOrNull()
                    }
                    Regex("PROGRESS=(\\d+)").find(info.first ?: "")?.groupValues?.get(1)?.toIntOrNull()?.let { progress = it }
                    if (info.second?.trim() == "1") {
                        val port = runCatching { s.socksPort }.getOrDefault(0)
                        if (port > 0) {
                            Engine.torPort = port
                            setReady(true)
                            progress = 100
                            state = State.READY
                        }
                    } else if (state == State.READY) setReady(false)
                }
                delay(if (state == State.READY) 5000 else 500)
            }
        }
    }

    private fun setReady(r: Boolean) {
        if (Engine.torReady == r) return
        Engine.torReady = r
        if (!r) state = if (bound) State.STARTING else State.OFF
        Engine.sendConfig()
    }

    /**
     * Asks Tor for new circuits for every site in Tor tabs, and says whether Tor did it. This
     * changes the route only: cookies, sign-ins and open pages stay (see [freshSession]).
     */
    suspend fun newCircuits(): Boolean {
        if (state != State.READY) return false
        val ok = withContext(Dispatchers.IO) {
            runCatching { val c = service?.torControlConnection ?: return@runCatching false; c.signal("NEWNYM"); true }.getOrDefault(false)
        }
        if (ok) { Engine.torNonce = java.lang.Long.toString(System.nanoTime(), 36); Engine.sendConfig() }
        return ok
    }

    /** Requests new circuits and tells the user what actually happened. */
    fun requestNewCircuits(after: (() -> Unit)? = null) {
        Engine.scope.launch {
            val ok = newCircuits()
            Prompts.toast(
                when {
                    ok -> "New Tor circuits. Cookies and sign-ins in Tor tabs stay until you close them."
                    state != State.READY -> "Tor isn't connected yet, so no new circuits were made"
                    else -> "Tor didn't make new circuits. Try again."
                }, long = !ok,
            )
            if (ok) after?.invoke()
        }
    }

    /** A fresh Tor session: closes every Tor tab (their cookies and sign-ins go with them) and new circuits for the next. */
    fun freshSession() {
        for (t in Tabs.tabs.filter { it.isTor }) Tabs.close(t, remember = false)
        Engine.torNonce = java.lang.Long.toString(System.nanoTime(), 36)
        Engine.sendConfig()
        Engine.scope.launch(Dispatchers.IO) { runCatching { service?.torControlConnection?.signal("NEWNYM") } }
        Prompts.toast("Tor tabs closed. The next Tor tab starts fresh.")
    }

    /** Stops Tor a minute after the last Tor tab closes (so a quick re-open is instant). */
    fun stopSoon() {
        stopJob?.cancel()
        stopJob = Engine.scope.launch { delay(60_000); stopNow() }
    }

    fun stopNow() {
        val c = app ?: return
        poll?.cancel()
        if (bound) runCatching { c.unbindService(conn) }
        runCatching { LocalBroadcastManager.getInstance(c).unregisterReceiver(receiver) }
        bound = false
        torOn = false
        service = null
        setReady(false)
        state = State.OFF
        progress = 0
    }
}
