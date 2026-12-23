// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HistoryItem(val url: String, val title: String, val visits: Int, val last: Long)
data class Bookmark(val id: Long, val url: String, val title: String, val folder: String, val created: Long)
data class DownloadItem(
    val id: Long, val url: String, val name: String, val mime: String, val size: Long,
    val done: Long, val uri: String, val status: Int, val created: Long,
)
data class PlaylistItem(
    val id: Long, val src: String, val title: String, val page: String, val file: String,
    val size: Long, val kind: String, val created: Long,
)
data class DayStat(val day: String, val kind: String, val n: Long)
data class SiteStat(val site: String, val n: Long)

/** The browser's own on-phone database: history, bookmarks, downloads, Playlist and the Privacy Report counts. */
class Db(context: Context) : SQLiteOpenHelper(context, "torus.db", null, 2) {

    /** Goes up whenever history changes, so screens that show it (like Top sites) read it again. */
    var historyEpoch by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    private fun historyChanged() { android.os.Handler(android.os.Looper.getMainLooper()).post { historyEpoch++ } }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE history(url TEXT PRIMARY KEY, title TEXT, visits INTEGER, last INTEGER)")
        db.execSQL("CREATE INDEX history_last ON history(last)")
        createVisits(db)
        db.execSQL("CREATE TABLE bookmarks(id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT, title TEXT, folder TEXT, created INTEGER)")
        db.execSQL("CREATE TABLE stats(day TEXT, kind TEXT, site TEXT, n INTEGER, PRIMARY KEY(day, kind, site))")
        db.execSQL("CREATE TABLE downloads(id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT, name TEXT, mime TEXT, size INTEGER, done INTEGER, uri TEXT, status INTEGER, created INTEGER)")
        db.execSQL("CREATE TABLE playlist(id INTEGER PRIMARY KEY AUTOINCREMENT, src TEXT, title TEXT, page TEXT, file TEXT, size INTEGER, kind TEXT, created INTEGER)")
    }

    // One row per visit, so deleting a time range removes only the visits in it.
    private fun createVisits(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS visits(url TEXT, at INTEGER)")
        db.execSQL("CREATE INDEX IF NOT EXISTS visits_at ON visits(at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS visits_url ON visits(url)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createVisits(db)
            // Older history knows only each page's latest visit.
            db.execSQL("INSERT INTO visits(url, at) SELECT url, last FROM history")
        }
    }

    // ---- History ---------------------------------------------------------------
    fun visit(url: String, title: String) {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        // Android 10's SQLite has no UPSERT, so update first and insert if nothing was there.
        val st = db.compileStatement("UPDATE history SET visits = visits + 1, last = ?, title = CASE WHEN ? = '' THEN title ELSE ? END WHERE url = ?")
        st.bindLong(1, now); st.bindString(2, title); st.bindString(3, title); st.bindString(4, url)
        if (st.executeUpdateDelete() == 0) {
            db.execSQL("INSERT OR IGNORE INTO history(url, title, visits, last) VALUES(?, ?, 1, ?)", arrayOf<Any>(url, title, now))
        }
        db.execSQL("INSERT INTO visits(url, at) VALUES(?, ?)", arrayOf<Any>(url, now))
        historyChanged()
    }

    fun setTitle(url: String, title: String) {
        if (title.isBlank()) return
        writableDatabase.execSQL("UPDATE history SET title = ? WHERE url = ?", arrayOf(title, url))
    }

    fun history(query: String = "", limit: Int = 300): List<HistoryItem> {
        val q = "%${query.trim()}%"
        return readableDatabase.rawQuery(
            "SELECT url, title, visits, last FROM history WHERE url LIKE ? OR title LIKE ? ORDER BY last DESC LIMIT $limit",
            arrayOf(q, q),
        ).use { c -> buildList { while (c.moveToNext()) add(HistoryItem(c.getString(0), c.getString(1) ?: "", c.getInt(2), c.getLong(3))) } }
    }

    fun topSites(limit: Int = 8): List<HistoryItem> =
        readableDatabase.rawQuery(
            "SELECT url, title, visits, last FROM history WHERE url LIKE 'http%' ORDER BY visits DESC, last DESC LIMIT 200", null,
        ).use { c ->
            val seen = HashSet<String>()
            buildList {
                while (c.moveToNext() && size < limit) {
                    val url = c.getString(0)
                    val host = runCatching { android.net.Uri.parse(url).host?.removePrefix("www.") }.getOrNull() ?: continue
                    if (seen.add(host)) add(HistoryItem(url, c.getString(1) ?: "", c.getInt(2), c.getLong(3)))
                }
            }
        }

    fun deleteHistory(url: String) {
        val db = writableDatabase
        db.delete("history", "url = ?", arrayOf(url))
        db.delete("visits", "url = ?", arrayOf(url))
        historyChanged()
    }

    /**
     * Deletes the visits from [since] on. A page also visited earlier keeps its earlier visits
     * (its count and last-visit time are worked out again); a page with none left goes.
     */
    fun clearHistory(since: Long = 0) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (since <= 0) { db.delete("history", null, null); db.delete("visits", null, null) }
            else {
                db.delete("visits", "at >= ?", arrayOf(since.toString()))
                db.execSQL("DELETE FROM history WHERE last >= ? AND url NOT IN (SELECT url FROM visits)", arrayOf<Any>(since))
                db.execSQL(
                    "UPDATE history SET last = (SELECT MAX(at) FROM visits WHERE visits.url = history.url), " +
                        "visits = (SELECT COUNT(*) FROM visits WHERE visits.url = history.url) WHERE last >= ?",
                    arrayOf<Any>(since),
                )
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        historyChanged()
    }

    // ---- Bookmarks -------------------------------------------------------------
    fun bookmarks(folder: String? = null): List<Bookmark> {
        val sel = if (folder == null) null else "folder = ?"
        val args = if (folder == null) null else arrayOf(folder)
        return readableDatabase.query("bookmarks", null, sel, args, null, null, "created DESC").use { c ->
            buildList { while (c.moveToNext()) add(Bookmark(c.getLong(0), c.getString(1), c.getString(2) ?: "", c.getString(3) ?: "", c.getLong(4))) }
        }
    }

    fun folders(): List<String> = readableDatabase.rawQuery("SELECT DISTINCT folder FROM bookmarks WHERE folder != '' ORDER BY folder", null).use { c ->
        buildList { while (c.moveToNext()) add(c.getString(0)) }
    }

    fun isBookmarked(url: String): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM bookmarks WHERE url = ? LIMIT 1", arrayOf(url)).use { it.moveToFirst() }

    fun addBookmark(url: String, title: String, folder: String = "") {
        if (isBookmarked(url)) return
        writableDatabase.insert("bookmarks", null, ContentValues().apply {
            put("url", url); put("title", title); put("folder", folder); put("created", System.currentTimeMillis())
        })
    }

    fun updateBookmark(id: Long, title: String, url: String, folder: String) {
        writableDatabase.update("bookmarks", ContentValues().apply { put("title", title); put("url", url); put("folder", folder) }, "id = ?", arrayOf(id.toString()))
    }

    fun removeBookmark(url: String) { writableDatabase.delete("bookmarks", "url = ?", arrayOf(url)) }
    fun removeBookmarkId(id: Long) { writableDatabase.delete("bookmarks", "id = ?", arrayOf(id.toString())) }

    // ---- Privacy Report --------------------------------------------------------
    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.UK)
    fun today(): String = dayFmt.format(Date())

    fun addStats(counts: Map<Pair<String, String>, Int>) {
        if (counts.isEmpty()) return
        val db = writableDatabase
        val day = today()
        db.beginTransaction()
        try {
            val up = db.compileStatement("UPDATE stats SET n = n + ? WHERE day = ? AND kind = ? AND site = ?")
            for ((k, n) in counts) {
                up.clearBindings()
                up.bindLong(1, n.toLong()); up.bindString(2, day); up.bindString(3, k.first); up.bindString(4, k.second)
                if (up.executeUpdateDelete() == 0) {
                    db.execSQL("INSERT INTO stats(day, kind, site, n) VALUES(?, ?, ?, ?)", arrayOf<Any>(day, k.first, k.second, n))
                }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun totals(): Map<String, Long> = readableDatabase.rawQuery("SELECT kind, SUM(n) FROM stats GROUP BY kind", null).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), c.getLong(1)) }
    }

    fun days(n: Int = 7): List<DayStat> = readableDatabase.rawQuery(
        "SELECT day, kind, SUM(n) FROM stats WHERE day >= ? GROUP BY day, kind ORDER BY day",
        arrayOf(dayFmt.format(Date(System.currentTimeMillis() - (n - 1) * 86_400_000L))),
    ).use { c -> buildList { while (c.moveToNext()) add(DayStat(c.getString(0), c.getString(1), c.getLong(2))) } }

    fun topSitesProtected(limit: Int = 8): List<SiteStat> = readableDatabase.rawQuery(
        "SELECT site, SUM(n) AS t FROM stats WHERE site != '' AND kind != 'links' GROUP BY site ORDER BY t DESC LIMIT $limit", null,
    ).use { c -> buildList { while (c.moveToNext()) add(SiteStat(c.getString(0), c.getLong(1))) } }

    fun clearStats() { writableDatabase.delete("stats", null, null) }

    // ---- Downloads -------------------------------------------------------------
    fun addDownload(url: String, name: String, mime: String, size: Long): Long =
        writableDatabase.insert("downloads", null, ContentValues().apply {
            put("url", url); put("name", name); put("mime", mime); put("size", size); put("done", 0); put("uri", "")
            put("status", 0); put("created", System.currentTimeMillis())
        })

    fun updateDownload(id: Long, done: Long, status: Int, uri: String? = null, size: Long? = null) {
        writableDatabase.update("downloads", ContentValues().apply {
            put("done", done); put("status", status); uri?.let { put("uri", it) }; size?.let { put("size", it) }
        }, "id = ?", arrayOf(id.toString()))
    }

    fun downloads(): List<DownloadItem> = readableDatabase.query("downloads", null, null, null, null, null, "created DESC").use { c ->
        buildList {
            while (c.moveToNext()) add(DownloadItem(c.getLong(0), c.getString(1), c.getString(2), c.getString(3) ?: "", c.getLong(4), c.getLong(5), c.getString(6) ?: "", c.getInt(7), c.getLong(8)))
        }
    }

    fun removeDownload(id: Long) { writableDatabase.delete("downloads", "id = ?", arrayOf(id.toString())) }
    fun clearDownloads() { writableDatabase.delete("downloads", null, null) }

    // ---- Playlist --------------------------------------------------------------
    fun addPlaylist(src: String, title: String, page: String, kind: String): Long =
        writableDatabase.insert("playlist", null, ContentValues().apply {
            put("src", src); put("title", title); put("page", page); put("file", ""); put("size", 0); put("kind", kind); put("created", System.currentTimeMillis())
        })

    fun setPlaylistFile(id: Long, file: String, size: Long) {
        writableDatabase.update("playlist", ContentValues().apply { put("file", file); put("size", size) }, "id = ?", arrayOf(id.toString()))
    }

    fun playlist(): List<PlaylistItem> = readableDatabase.query("playlist", null, null, null, null, null, "created DESC").use { c ->
        buildList { while (c.moveToNext()) add(PlaylistItem(c.getLong(0), c.getString(1), c.getString(2) ?: "", c.getString(3) ?: "", c.getString(4) ?: "", c.getLong(5), c.getString(6) ?: "video", c.getLong(7))) }
    }

    fun removePlaylist(id: Long) { writableDatabase.delete("playlist", "id = ?", arrayOf(id.toString())) }

    fun wipeAll() {
        val db = writableDatabase
        for (t in listOf("history", "visits", "bookmarks", "stats", "downloads", "playlist")) db.delete(t, null, null)
        historyChanged()
    }

    /** Downloads left "in progress" by an app that was closed: marked failed, with their part-written files. */
    fun interruptedDownloads(): List<DownloadItem> = readableDatabase.query("downloads", null, "status = 0", null, null, null, null).use { c ->
        buildList { while (c.moveToNext()) add(DownloadItem(c.getLong(0), c.getString(1), c.getString(2), c.getString(3) ?: "", c.getLong(4), c.getLong(5), c.getString(6) ?: "", c.getInt(7), c.getLong(8))) }
    }
}
