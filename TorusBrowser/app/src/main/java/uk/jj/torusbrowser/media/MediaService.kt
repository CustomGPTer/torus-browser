// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import uk.jj.torusbrowser.R
import uk.jj.torusbrowser.engine.Media
import uk.jj.torusbrowser.ui.MainActivity

/** Keeps a page's audio or video playing with the screen off, with controls on the lock screen. */
class MediaService : Service() {
    private var session: MediaSessionCompat? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        session = MediaSessionCompat(this, "TorusMedia").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() { Media.control("play") }
                override fun onPause() { Media.control("pause") }
                override fun onSkipToNext() { Media.control("next") }
                override fun onSkipToPrevious() { Media.control("prev") }
                override fun onStop() { Media.control("pause") }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_PLAY -> Media.control("play")
            ACTION_PAUSE -> Media.control("pause")
            ACTION_NEXT -> Media.control("next")
            ACTION_PREV -> Media.control("prev")
        }
        // Every start must reach startForeground(), even one that only stops the service,
        // or Android closes the app.
        if (!goForeground()) return START_NOT_STICKY
        if (action == ACTION_CLOSE || action == ACTION_STOP) {
            if (action == ACTION_CLOSE) Media.control("pause")
            Media.serviceStopped()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            // Only stops if no newer start (new media playing) has arrived since.
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun goForeground(): Boolean {
        val playing = Media.playing
        val title = Media.title.ifBlank { "Playing in Torus Browser" }
        val sub = Media.subtitle
        session?.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_PLAY_PAUSE or
                    PlaybackStateCompat.ACTION_SKIP_TO_NEXT or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or PlaybackStateCompat.ACTION_STOP)
                .setState(if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build(),
        )
        session?.setMetadata(android.support.v4.media.MediaMetadataCompat.Builder()
            .putString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ARTIST, sub)
            .build())
        val n = build(this, title, sub, playing)
        return try {
            ServiceCompat.startForeground(this, NOTE_ID, n, if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
            true
        } catch (e: Exception) {
            // Android refused (for example the app was in the background): stop quietly instead of closing.
            Media.serviceStopped()
            stopSelf()
            false
        }
    }

    private fun build(ctx: Context, title: String, sub: String, playing: Boolean): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Media playing", NotificationManager.IMPORTANCE_LOW))
        fun pi(action: String, code: Int) = PendingIntent.getService(ctx, code, Intent(ctx, MediaService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_play)
            .setContentTitle(title)
            .setContentText(sub)
            .setContentIntent(open)
            .setOngoing(playing)
            .setSilent(true)
            .setVisibility(if (Media.privateTab) NotificationCompat.VISIBILITY_SECRET else NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(R.drawable.ic_stat_prev, "Previous", pi(ACTION_PREV, 1))
            .addAction(if (playing) R.drawable.ic_stat_pause else R.drawable.ic_stat_play, if (playing) "Pause" else "Play", pi(if (playing) ACTION_PAUSE else ACTION_PLAY, 2))
            .addAction(R.drawable.ic_stat_next, "Next", pi(ACTION_NEXT, 3))
            .addAction(R.drawable.ic_stat_close, "Close", pi(ACTION_CLOSE, 4))
            .setStyle(androidx.media.app.NotificationCompat.MediaStyle().setMediaSession(session?.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "media"
        const val NOTE_ID = 42
        const val ACTION_PLAY = "play"
        const val ACTION_PAUSE = "pause"
        const val ACTION_NEXT = "next"
        const val ACTION_PREV = "prev"
        const val ACTION_CLOSE = "close"
        const val ACTION_STOP = "stop"
    }
}
