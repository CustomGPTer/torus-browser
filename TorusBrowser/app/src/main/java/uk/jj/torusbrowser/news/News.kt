// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.news

import android.text.Html
import android.util.Xml
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import uk.jj.torusbrowser.TorusApp
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale

data class NewsSource(val id: String, val name: String, val url: String)
data class NewsItem(val source: String, val title: String, val link: String, val summary: String, val time: Long) {
    fun age(): String {
        if (time <= 0) return ""
        val m = (System.currentTimeMillis() - time) / 60000
        return when { m < 1 -> "Just now"; m < 60 -> "${m}m ago"; m < 1440 -> "${m / 60}h ago"; else -> "${m / 1440}d ago" }
    }
}

/**
 * Optional headlines on the new tab page (off until switched on). Each feed is
 * fetched straight from the publisher; nothing goes through Torus or anyone else,
 * and no pictures or trackers are loaded.
 */
object News {
    val sources = listOf(
        NewsSource("bbc", "BBC News", "https://feeds.bbci.co.uk/news/rss.xml"),
        NewsSource("guardian", "The Guardian", "https://www.theguardian.com/uk/rss"),
        NewsSource("sky", "Sky News", "https://feeds.skynews.com/feeds/rss/home.xml"),
        NewsSource("independent", "The Independent", "https://www.independent.co.uk/news/uk/rss"),
        NewsSource("bbcsport", "BBC Sport", "https://feeds.bbci.co.uk/sport/rss.xml"),
        NewsSource("bbctech", "BBC Technology", "https://feeds.bbci.co.uk/news/technology/rss.xml"),
        NewsSource("verge", "The Verge", "https://www.theverge.com/rss/index.xml"),
        NewsSource("ars", "Ars Technica", "https://feeds.arstechnica.com/arstechnica/index"),
        NewsSource("register", "The Register", "https://www.theregister.com/headlines.atom"),
    )
    val items = mutableStateListOf<NewsItem>()
    var loading by mutableStateOf(false)
        private set
    private var fetched = 0L

    suspend fun refreshIfOld() { if (System.currentTimeMillis() - fetched > 30 * 60_000L) refresh() }

    suspend fun refresh() {
        val chosen = TorusApp.instance.settings.newsSources
        val list = sources.filter { it.id in chosen }
        if (list.isEmpty()) { items.clear(); return }
        loading = true
        val all = withContext(Dispatchers.IO) {
            coroutineScope { list.map { s -> async { runCatching { fetch(s) }.getOrDefault(emptyList()) } }.awaitAll().flatten() }
        }
        items.clear()
        items.addAll(all.sortedByDescending { it.time }.distinctBy { it.link })
        fetched = System.currentTimeMillis()
        loading = false
    }

    private fun fetch(s: NewsSource): List<NewsItem> {
        // "Only browse with a VPN" covers the news feed too.
        if (uk.jj.torusbrowser.engine.NetWatch.mustHold()) return emptyList()
        val c = URL(s.url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) TorusBrowser")
        c.instanceFollowRedirects = true
        return try {
            if (c.responseCode != 200) emptyList() else c.inputStream.use { parse(s.name, it) }
        } finally { c.disconnect() }
    }

    private val formats = listOf("EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss.SSSXXX")
    private fun date(s: String): Long {
        for (f in formats) runCatching { return SimpleDateFormat(f, Locale.UK).parse(s.trim())!!.time }
        return 0L
    }

    private fun parse(source: String, input: java.io.InputStream): List<NewsItem> {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null)
        val out = ArrayList<NewsItem>()
        var inItem = false
        var title = ""; var link = ""; var desc = ""; var time = 0L
        var tag = ""
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> {
                    tag = p.name
                    if (tag == "item" || tag == "entry") { inItem = true; title = ""; link = ""; desc = ""; time = 0L }
                    if (inItem && tag == "link" && p.getAttributeValue(null, "href") != null) {
                        val rel = p.getAttributeValue(null, "rel")
                        if (rel == null || rel == "alternate") link = p.getAttributeValue(null, "href")
                    }
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (inItem) {
                    val t = p.text ?: ""
                    when (tag) {
                        "title" -> title += t
                        "link" -> if (t.isNotBlank()) link = t.trim()
                        "description", "summary" -> desc += t
                        "pubDate", "updated", "published", "dc:date" -> if (time == 0L) time = date(t)
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (p.name == "item" || p.name == "entry") {
                        inItem = false
                        if (title.isNotBlank() && link.startsWith("http")) {
                            val clean = Html.fromHtml(desc, Html.FROM_HTML_MODE_COMPACT).toString().replace(Regex("\\s+"), " ").trim().take(220)
                            out += NewsItem(source, Html.fromHtml(title, Html.FROM_HTML_MODE_COMPACT).toString().trim(), link, clean, time)
                        }
                        if (out.size >= 15) break
                    }
                    tag = ""
                }
            }
        }
        return out
    }
}
