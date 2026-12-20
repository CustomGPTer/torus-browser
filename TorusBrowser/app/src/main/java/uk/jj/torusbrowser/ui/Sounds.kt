// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import uk.jj.torusbrowser.R
import uk.jj.torusbrowser.TorusApp

/**
 * The app's two short sounds: the opening chime and Burn. They play only when Sounds is on in
 * Settings and the phone isn't on silent or vibrate, at the phone's system-sound volume.
 */
object Sounds {
    private var pool: SoundPool? = null
    private val ids = HashMap<Int, Int>()
    private val loaded = HashSet<Int>()
    private val pending = HashMap<Int, Long>()   // sample -> when it was asked for

    fun init(ctx: Context) {
        if (pool != null) return
        val p = SoundPool.Builder()
            .setMaxStreams(2)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            ).build()
        p.setOnLoadCompleteListener { sp, sampleId, status ->
            if (status != 0) return@setOnLoadCompleteListener
            loaded += sampleId
            val asked = pending.remove(sampleId)
            // Too late to match the animation: stay quiet rather than play out of step.
            if (asked != null && android.os.SystemClock.uptimeMillis() - asked < 400) stream = sp.play(sampleId, VOLUME, VOLUME, 1, 0, 1f)
        }
        for (res in listOf(R.raw.sfx_opening, R.raw.sfx_burn)) ids[res] = p.load(ctx, res, 1)
        pool = p
    }

    fun opening(ctx: Context) = play(ctx, R.raw.sfx_opening)
    fun burn(ctx: Context) = play(ctx, R.raw.sfx_burn)

    private fun play(ctx: Context, res: Int) {
        if (!TorusApp.instance.settings.sounds) return
        val am = ctx.getSystemService(AudioManager::class.java)
        if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        init(ctx.applicationContext)
        val id = ids[res] ?: return
        if (id in loaded) stream = pool?.play(id, VOLUME, VOLUME, 1, 0, 1f) ?: 0 else pending[id] = android.os.SystemClock.uptimeMillis()
    }

    private var stream = 0

    /** Fades out whatever is playing (when the opening is skipped), without a click. */
    fun fadeOut() {
        pending.clear()
        val p = pool ?: return
        val st = stream.takeIf { it != 0 } ?: return
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        for (i in 1..8) h.postDelayed({ val v = VOLUME * (1f - i / 8f); p.setVolume(st, v, v); if (i == 8) p.stop(st) }, i * 20L)
        stream = 0
    }

    private const val VOLUME = 0.8f
}
