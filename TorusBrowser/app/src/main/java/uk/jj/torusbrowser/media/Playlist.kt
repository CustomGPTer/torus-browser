// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.media

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.data.PlaylistItem
import uk.jj.torusbrowser.engine.Ask
import uk.jj.torusbrowser.engine.BrowserTab
import uk.jj.torusbrowser.engine.Engine
import uk.jj.torusbrowser.engine.Prompts
import java.io.File

/**
 * Playlist: save a page's audio or video to the phone and play it offline,
 * in the background, with lock-screen controls. Files stay inside the app.
 */
object Playlist {
    val items = mutableStateListOf<PlaylistItem>()
    val progress = mutableStateMapOf<Long, Int>()
    var controller by mutableStateOf<MediaController?>(null)
        private set

    fun dir(): File = File(TorusApp.instance.filesDir, "playlist").apply { mkdirs() }

    suspend fun load() {
        val list = withContext(Dispatchers.IO) { TorusApp.instance.db.playlist() }
        items.clear(); items.addAll(list)
    }

    fun saveFrom(tab: BrowserTab) {
        if (tab.isTor) { Prompts.toast("Saving media isn't available in Tor tabs"); return }
        Engine.scope.launch {
            val r = Engine.ask("media") { put("tabId", tab.extTabId) }
            val arr = r?.optJSONArray("items") ?: JSONArray()
            val found = (0 until arr.length()).map { arr.getJSONObject(it) }
            if (found.isEmpty()) { Prompts.toast("No saveable audio or video on this page (streams can't be saved)"); return@launch }
            val pick: (JSONObject) -> Unit = { o -> download(o, tab.isPrivate) }
            // Playlist is kept on the phone (it stays after Burn): from a private tab, say so first.
            val keep = if (tab.isPrivate) "\n\nPlaylist keeps this after the private tab closes, and Burn doesn't remove it. Only the file and a short title are kept." else ""
            if (found.size == 1) {
                val o = found[0]
                Prompts.show(Ask.Confirm(tab, "Save to Playlist?", (o.optString("title").ifBlank { tab.title }) + "\n\nOnly save media you have the right to keep." + keep, "Save", "Cancel") { b -> if (b == 0) pick(o) })
            } else {
                val names = found.mapIndexed { i, o -> "${i + 1}. " + (o.optString("kind").replaceFirstChar { it.uppercase() }) + " · " + Uri.parse(o.optString("src")).lastPathSegment.orEmpty().take(40) }
                Prompts.show(Ask.PickLogin(tab, "Choose what to save", names) { i -> if (i != null) pick(found[i]) })
            }
        }
    }

    /** An address without its query or fragment (where private details usually are). */
    private fun bare(u: String): String = runCatching { Uri.parse(u).buildUpon().clearQuery().fragment(null).build().toString() }.getOrDefault("")
    private fun origin(u: String): String = runCatching { Uri.parse(u).let { it.scheme + "://" + it.encodedAuthority } }.getOrDefault("")

    private fun download(o: JSONObject, private: Boolean) {
        val app = TorusApp.instance
        val src = o.optString("src")
        val page = o.optString("page")
        val kind = o.optString("kind", "video")
        val title = (o.optString("title").ifBlank { Uri.parse(src).lastPathSegment ?: "Saved media" }).take(120)
        // From a private tab only the bare media address and the site are kept, never the full page address.
        val keptSrc = if (private) bare(src) else src
        val keptPage = if (private) origin(page) else page
        // The page address is sent to the media's own site only; another site gets just the page's
        // site, and a private tab sends nothing.
        val referrer = when {
            private || page.isBlank() -> null
            origin(page) == origin(src) -> page
            else -> origin(page) + "/"
        }
        Engine.scope.launch {
            val id = withContext(Dispatchers.IO) { app.db.addPlaylist(keptSrc, title, keptPage, kind) }
            load()
            progress[id] = 0
            Prompts.toast("Saving to Playlist…")
            val flags = if (private) GeckoWebExecutor.FETCH_FLAGS_PRIVATE else GeckoWebExecutor.FETCH_FLAGS_NONE
            val req = WebRequest.Builder(src).apply { if (referrer != null) header("Referer", referrer) }.build()
            GeckoWebExecutor(Engine.runtime).fetch(req, flags).accept({ resp ->
                val body = resp?.body ?: run { fail(id); return@accept }
                val total = resp.headers["Content-Length"]?.toLongOrNull() ?: -1
                val ext = Uri.parse(src).lastPathSegment?.substringAfterLast('.', "")?.take(5)?.ifBlank { null } ?: if (kind == "audio") "mp3" else "mp4"
                val f = File(dir(), "$id.$ext")
                Engine.scope.launch(Dispatchers.IO) {
                    runCatching {
                        var n = 0L
                        f.outputStream().use { out ->
                            body.use { inp ->
                                val buf = ByteArray(128 * 1024)
                                while (true) {
                                    val k = inp.read(buf); if (k < 0) break
                                    out.write(buf, 0, k); n += k
                                    if (total > 0) progress[id] = ((n * 100) / total).toInt()
                                }
                            }
                        }
                        app.db.setPlaylistFile(id, f.absolutePath, n)
                    }.onSuccess {
                        withContext(Dispatchers.Main) { progress.remove(id); load(); Prompts.toast("Saved to Playlist") }
                    }.onFailure { f.delete(); withContext(Dispatchers.Main) { fail(id) } }
                }
            }, { fail(id) })
        }
    }

    private fun fail(id: Long) {
        progress.remove(id)
        Engine.scope.launch {
            withContext(Dispatchers.IO) { TorusApp.instance.db.removePlaylist(id) }
            load()
            Prompts.toast("Couldn't save that media")
        }
    }

    fun remove(item: PlaylistItem) {
        Engine.scope.launch {
            withContext(Dispatchers.IO) { if (item.file.isNotBlank()) File(item.file).delete(); TorusApp.instance.db.removePlaylist(item.id) }
            load()
        }
    }

    fun connect(done: (MediaController) -> Unit) {
        controller?.let { done(it); return }
        val ctx = TorusApp.instance
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val f = MediaController.Builder(ctx, token).buildAsync()
        f.addListener({ runCatching { f.get() }.getOrNull()?.let { controller = it; done(it) } }, MoreExecutors.directExecutor())
    }

    fun play(from: PlaylistItem) {
        val ready = items.filter { it.file.isNotBlank() }
        val start = ready.indexOfFirst { it.id == from.id }.coerceAtLeast(0)
        connect { c ->
            c.setMediaItems(ready.map {
                MediaItem.Builder().setMediaId(it.id.toString()).setUri(Uri.fromFile(File(it.file)))
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(it.title).setArtist(Uri.parse(it.page).host ?: "Playlist").build()).build()
            }, start, 0)
            c.prepare(); c.play()
        }
    }
}

/** Background playback for Playlist, with the media notification Media3 makes. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).setHandleAudioBecomingNoisy(true).build()
        player.repeatMode = Player.REPEAT_MODE_OFF
        session = MediaSession.Builder(this, player).build()
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }
    override fun onDestroy() {
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
