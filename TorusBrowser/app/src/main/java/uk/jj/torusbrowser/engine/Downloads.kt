// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.compose.runtime.mutableStateMapOf
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse
import uk.jj.torusbrowser.R
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.ui.MainActivity
import java.io.InputStream

/**
 * Files saved from the web go to the phone's Downloads folder. A download from a
 * Tor tab keeps going through Tor, because the tab's own connection fetches it.
 */
object Downloads {
    const val CHANNEL = "downloads"
    /** id -> progress 0..100 (-1 unknown) while running */
    val running = mutableStateMapOf<Long, Int>()
    private val streams = java.util.concurrent.ConcurrentHashMap<Long, InputStream>()
    private val stopped = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<Long, Boolean>())
    /** Goes up when the list in the database changes outside a running download. */
    var epoch by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    init { NetWatch.whenVpnLost { for (id in streams.keys.toList()) cancel(id) } }

    private fun header(r: WebResponse, k: String) = r.headers[k] ?: r.headers[k.lowercase()]

    fun offer(tab: BrowserTab, response: WebResponse) {
        if (response.statusCode >= 400) { runCatching { response.body?.close() }; Prompts.toast("The site didn't send the file (error ${response.statusCode})"); return }
        val name = fileName(response)
        val mime = mime(response, name)
        val size = header(response, "Content-Length")?.toLongOrNull() ?: -1L
        Prompts.show(Ask.Download(tab, name, size, mime) { yes ->
            if (yes) { askForNotificationsOnce(); save(response.uri, name, mime, size, response.body, tab.isPrivate, header(response, "Content-Encoding")) }
            else runCatching { response.body?.close() }
        })
    }

    /** "Download link" from the long-press menu (normal and private tabs only). Asks first, like any download. */
    fun fetch(url: String, private: Boolean, tab: BrowserTab? = null) {
        if (NetWatch.mustHold()) { Prompts.toast("Waiting for a VPN: nothing was downloaded"); return }
        val flags = if (private) GeckoWebExecutor.FETCH_FLAGS_PRIVATE else GeckoWebExecutor.FETCH_FLAGS_NONE
        GeckoWebExecutor(Engine.runtime).fetch(WebRequest.Builder(url).build(), flags).accept({ resp ->
            if (resp == null) return@accept
            if (resp.statusCode >= 400) { runCatching { resp.body?.close() }; Prompts.toast("The site didn't send the file (error ${resp.statusCode})"); return@accept }
            val name = fileName(resp)
            val mime = mime(resp, name)
            val size = header(resp, "Content-Length")?.toLongOrNull() ?: -1L
            val go = { save(url, name, mime, size, resp.body, private, header(resp, "Content-Encoding")) }
            // A private tab's file goes to the shared Downloads folder: say so before saving.
            if (private) Prompts.show(Ask.Download(tab, name, size, mime) { yes -> if (yes) go() else runCatching { resp.body?.close() } })
            else go()
        }, { Prompts.toast("Download failed") })
    }

    /** Stops a running download and removes what was written so far. */
    fun cancel(id: Long) {
        stopped += id
        Thread { runCatching { streams[id]?.close() } }.start()
    }

    /** Tries a failed download again, the same way (only normal-tab downloads are in the list). */
    fun retry(d: uk.jj.torusbrowser.data.DownloadItem) {
        val app = TorusApp.instance
        Engine.scope.launch(Dispatchers.IO) { app.db.removeDownload(d.id); withContext(Dispatchers.Main) { epoch++; fetch(d.url, private = false) } }
    }

    /**
     * At start-up: downloads left "in progress" when the app was closed are marked as not
     * finished, and their part-written files are removed from Downloads.
     */
    fun reconcile() {
        val app = TorusApp.instance
        Engine.scope.launch(Dispatchers.IO) {
            for (d in app.db.interruptedDownloads()) {
                if (d.uri.isNotBlank()) runCatching { app.contentResolver.delete(Uri.parse(d.uri), null, null) }
                app.db.updateDownload(d.id, 0, 2, "")
            }
            withContext(Dispatchers.Main) { epoch++ }
        }
    }

    /** Android 13+ needs permission to show download progress; ask once, the first time something downloads. */
    private fun askForNotificationsOnce() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val s = TorusApp.instance.settings
        if (s.askedNotifications) return
        s.askedNotifications = true
        MainActivity.current?.requestAndroidPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS)) { }
    }

    private fun fileName(r: WebResponse): String {
        val cd = r.headers["Content-Disposition"] ?: r.headers["content-disposition"]
        val ct = r.headers["Content-Type"] ?: r.headers["content-type"]
        var n = URLUtil.guessFileName(r.uri, cd, ct?.substringBefore(';'))
        n = n.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").take(120)
        return n.ifBlank { "download" }
    }

    private fun mime(r: WebResponse, name: String): String {
        val ct = (r.headers["Content-Type"] ?: r.headers["content-type"])?.substringBefore(';')?.trim()
        if (!ct.isNullOrBlank() && ct != "application/octet-stream") return ct
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
    }

    private fun save(url: String, name: String, mime: String, size: Long, body: InputStream?, private: Boolean, encoding: String? = null) {
        val app = TorusApp.instance
        if (body == null) { Prompts.toast("Nothing to download"); return }
        // A private download never shows its file name in notifications.
        val label = if (private) "Private download" else name
        Engine.scope.launch {
            val id = withContext(Dispatchers.IO) { if (private) -System.nanoTime() else app.db.addDownload(url, name, mime, size) }
            streams[id] = body
            running[id] = -1
            notify(app, id, label, -1, false)
            var made: Uri? = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, mime)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val cr = app.contentResolver
                    val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("no uri")
                    made = uri
                    // Remembered straight away, so a file left half-written by a closed app can be cleaned up.
                    if (id > 0) app.db.updateDownload(id, 0, 0, uri.toString())
                    var total = 0L
                    var lastPct = -2
                    cr.openOutputStream(uri)!!.use { out ->
                        body.use { inp ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                if (id in stopped) error("stopped")
                                val n = inp.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                total += n
                                val pct = if (size > 0) ((total * 100) / size).toInt() else -1
                                if (pct != lastPct && (pct - lastPct >= 2 || pct == 100)) {
                                    lastPct = pct
                                    // The progress list is read by the screen, so it's changed on the main thread.
                                    Engine.scope.launch { running[id] = pct }
                                    notify(app, id, label, pct, false)
                                }
                            }
                        }
                    }
                    // The connection ending early is not a finished file: with a known, uncompressed
                    // length the whole of it must have arrived.
                    if (size > 0 && (encoding.isNullOrBlank() || encoding.equals("identity", true)) && total != size) error("incomplete")
                    cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
                    if (id > 0) app.db.updateDownload(id, total, 1, uri.toString(), total)
                    uri
                }
            }
            running.remove(id)
            streams.remove(id)
            val wasStopped = stopped.remove(id)
            result.onSuccess { uri ->
                notify(app, id, label, 100, true, uri, mime)
                Prompts.toast("Downloaded $label", "Open") { open(app, uri, mime) }
            }.onFailure { e ->
                // Don't leave a half-written file behind in Downloads
                withContext(Dispatchers.IO) {
                    made?.let { u -> runCatching { app.contentResolver.delete(u, null, null) } }
                    if (id > 0) app.db.updateDownload(id, 0, 2, "")
                }
                cancelNote(app, id)
                Prompts.toast(if (wasStopped) "Download of $label stopped" else "Download of $label didn't finish")
                android.util.Log.i("TorusDownloads", "download failed: ${e.javaClass.simpleName}")
            }
            epoch++
        }
    }

    fun open(ctx: Context, uri: Uri, mime: String) {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }.onFailure { Prompts.toast("No app on this phone opens this kind of file") }
    }

    private fun notify(ctx: Context, id: Long, name: String, pct: Int, done: Boolean, uri: Uri? = null, mime: String? = null) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
        if (!nm.areNotificationsEnabled()) return
        val tap = if (done && uri != null) PendingIntent.getActivity(ctx, id.toInt(),
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), PendingIntent.FLAG_IMMUTABLE)
        else PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(if (done) R.drawable.ic_stat_done else R.drawable.ic_stat_download)
            .setContentTitle(name)
            .setContentText(if (done) "Download complete" else if (pct >= 0) "$pct%" else "Downloading…")
            .setOnlyAlertOnce(true)
            .setOngoing(!done)
            .setAutoCancel(done)
            .setContentIntent(tap)
        if (!done) b.setProgress(100, pct.coerceAtLeast(0), pct < 0)
        runCatching { nm.notify(("dl$id").hashCode(), b.build()) }
    }

    private fun cancelNote(ctx: Context, id: Long) {
        ctx.getSystemService(NotificationManager::class.java).cancel(("dl$id").hashCode())
    }
}
