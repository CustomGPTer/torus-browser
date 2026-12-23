// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.MediaSession
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.media.MediaService

/** Web audio and video that keeps playing in the background, with lock-screen controls. */
object Media {
    var tab by mutableStateOf<BrowserTab?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var title by mutableStateOf("")
        private set
    var subtitle by mutableStateOf("")
        private set
    /**
     * Whether the media playing (or last played) is from a private or Tor tab. Kept until the
     * playback service has finished, so the final notification is private too.
     */
    var privateTab = false
        private set
    var pipAspect: Pair<Int, Int>? = null

    fun delegate(t: BrowserTab) = object : MediaSession.Delegate {
        override fun onActivated(session: GeckoSession, mediaSession: MediaSession) { t.media = mediaSession }
        override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
            t.media = null; t.mediaPlaying = false
            if (tab === t) stop(t)
        }
        override fun onMetadata(session: GeckoSession, mediaSession: MediaSession, meta: MediaSession.Metadata) {
            t.mediaTitle = meta.title ?: ""
            if (tab === t) { label(t, meta.title ?: t.title, meta.artist ?: t.host); refresh() }
        }
        override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
            t.media = mediaSession; t.mediaPlaying = true
            tab = t; playing = true
            label(t, t.mediaTitle.ifBlank { t.title }, t.host)
            refresh()
        }
        override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
            t.mediaPlaying = false
            if (tab === t) { playing = false; refresh() }
        }
        override fun onStop(session: GeckoSession, mediaSession: MediaSession) {
            t.mediaPlaying = false
            if (tab === t) stop(t)
        }
        override fun onFullscreen(session: GeckoSession, mediaSession: MediaSession, enabled: Boolean, meta: MediaSession.ElementMetadata?) {
            pipAspect = if (enabled && meta != null && meta.width > 0 && meta.height > 0) meta.width.toInt() to meta.height.toInt() else null
        }
    }

    // Private and Tor media never put the page's title or site on the lock screen, in the
    // notification or on Bluetooth devices.
    private fun label(t: BrowserTab, realTitle: String, realSub: String) {
        privateTab = t.isPrivate
        if (t.isPrivate) { title = if (t.isTor) "Tor tab" else "Private tab"; subtitle = "Playing in Torus Browser" }
        else { title = realTitle; subtitle = realSub }
    }

    fun control(cmd: String) {
        val m = tab?.media ?: return
        when (cmd) {
            "play" -> m.play()
            "pause" -> m.pause()
            "next" -> m.nextTrack()
            "prev" -> m.previousTrack()
        }
    }

    /** True once the playback service has been asked to start (and until it's told to stop). */
    private var serviceOn = false

    private fun refresh() {
        val ctx = TorusApp.instance
        if (tab == null) return
        // Only start the service for media that is actually playing; once it's running, keep it updated.
        if (!serviceOn && !playing) return
        runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, MediaService::class.java)) }
            .onSuccess { serviceOn = true }
    }

    fun stop(t: BrowserTab) {
        if (tab !== t) return
        tab = null; playing = false
        if (!serviceOn) return
        serviceOn = false
        // Never stopService() here: if the service hasn't reached startForeground() yet, Android
        // closes the whole app. The service shows its notice first, then removes it and stops itself.
        val ctx = TorusApp.instance
        runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, MediaService::class.java).setAction(MediaService.ACTION_STOP)) }
    }

    /** Called by the service when it stops itself (for example from its Close button). */
    fun serviceStopped() {
        serviceOn = false
        if (tab == null) { privateTab = false; title = ""; subtitle = "" }
    }
}
