// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.data

import android.content.Context
import android.os.Build
import android.util.Log
import uk.jj.torusbrowser.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * If the app ever closes because of an error, a short note about it is kept on this phone
 * (never sent anywhere). Next time the browser opens it offers to copy the note, so it can
 * be passed on to get the problem fixed.
 */
object CrashNote {
    private const val FILE = "last-crash.txt"
    private var dir: File? = null

    fun install(ctx: Context) {
        dir = ctx.filesDir
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { write(e, "closed the app", t.name) }
            previous?.uncaughtException(t, e)
        }
    }

    /** Errors in background jobs are logged instead of closing the app. */
    fun background(e: Throwable) {
        Log.e("TorusCrash", "background job failed", e)
    }

    private fun write(e: Throwable, what: String, thread: String) {
        val d = dir ?: return
        val sw = StringWriter()
        e.printStackTrace(PrintWriter(sw))
        val text = buildString {
            append("Torus Browser ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
            append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append("), ")
            append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
            append("Error ").append(what).append(" on thread ").append(thread).append('\n')
            append(sw.toString().take(12_000))
        }
        File(d, FILE).writeText(text)
    }

    /** The note from the last unexpected close, removed once read. */
    fun takeLast(ctx: Context): String? {
        val f = File(ctx.filesDir, FILE)
        if (!f.exists()) return null
        val t = runCatching { f.readText() }.getOrNull()
        f.delete()
        return t?.takeIf { it.isNotBlank() }
    }
}
