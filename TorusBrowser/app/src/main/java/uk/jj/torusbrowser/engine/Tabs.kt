// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.ContentDelegate
import org.mozilla.geckoview.GeckoSession.NavigationDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.ProgressDelegate
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.TranslationsController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.data.SearchEngines
import java.io.File
import java.util.concurrent.atomic.AtomicLong

enum class TabKind { NORMAL, PRIVATE, TOR }

/**
 * A window a page tried to open that was stopped. Kept in memory only, for the page that asked,
 * until the page changes, the tab closes or Burn. [child] is a window the engine already made that
 * has no safe address yet (shown only if the user allows it).
 */
class BlockedPopup(
    val id: Long, val url: String?, val host: String, val reason: String,
    val opener: BrowserTab, val child: BrowserTab? = null,
)

class BrowserTab(val id: Long, val kind: TabKind, val session: GeckoSession) {
    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var loading by mutableStateOf(false)
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    /** null until the committed page reports its connection (never a lock before that). */
    var secure by mutableStateOf<Boolean?>(null)
    var certIssuer by mutableStateOf("")
    var blocked by mutableIntStateOf(0)
    var kinds by mutableStateOf<Map<String, Int>>(emptyMap())
    var thumb by mutableStateOf<ImageBitmap?>(null)
    var group by mutableStateOf("")
    var fullscreen by mutableStateOf(false)
    var mediaPlaying by mutableStateOf(false)
    var mediaTitle by mutableStateOf("")
    var media: MediaSession? = null
    var crashed by mutableStateOf(false)
    var desktop by mutableStateOf(false)
    var translateFrom by mutableStateOf<String?>(null)
    var translateTo by mutableStateOf<String?>(null)
    var translated by mutableStateOf(false)
    var lastUsed by mutableStateOf(System.currentTimeMillis())
    var opener: BrowserTab? = null
    /** A page's new window is checked against the pop-up rules until this time (ms). */
    var popupWatchUntil = 0L
    /** True while this is a window a page opened that hasn't been approved: not shown anywhere. */
    var provisional = false
    /** Goes up each time a new page starts loading in this tab (late answers check it). */
    var docSerial = 0
    /** Pop-ups stopped on the page in this tab (in memory only). */
    val blockedPopups = mutableStateListOf<BlockedPopup>()
    /** Sites this normal tab has shown (for Forget by default when it closes). */
    val sites = HashSet<String>()
    /** True once a web page has actually arrived in this tab. */
    var committedPage = false
    /** When this tab was made (ms). */
    val createdAt = System.currentTimeMillis()
    /** The article a Reader view was made from (saved instead of the Reader page). */
    var readerSource: String? = null

    /** An address we asked the engine to open that hasn't arrived yet. */
    var pendingUrl: String? = null
    var extTabId = -1
    var torClaimed = false
    var savedState: String? = null
    var pendingRestore: GeckoSession.SessionState? = null

    val isPrivate get() = kind != TabKind.NORMAL
    val isTor get() = kind == TabKind.TOR
    val host: String get() = runCatching { Uri.parse(url).host ?: "" }.getOrDefault("")

    /** True while the tab shows the new tab page (or a Tor tab's start page). */
    val isHome: Boolean
        get() = pendingUrl == null && (url.isEmpty() || url == "about:blank") ||
            (Engine.shieldsBase.isNotEmpty() && url.startsWith(Engine.shieldsBase + "tor.html") && !url.contains("u=http"))

    val isReader get() = Engine.shieldsBase.isNotEmpty() && url.startsWith(Engine.shieldsBase + "reader.html")
    val isInternal get() = Engine.shieldsBase.isNotEmpty() && url.startsWith(Engine.shieldsBase)
}

/** All open tabs. Normal tabs come back after a restart; private and Tor tabs never touch the disk. */
object Tabs {
    private const val TAG = "TorusTabs"
    val tabs = mutableStateListOf<BrowserTab>()
    var current by mutableStateOf<BrowserTab?>(null)
        private set
    var lastClosed: Triple<String, TabKind, String>? = null
    private val ids = AtomicLong(System.currentTimeMillis())
    private val app get() = TorusApp.instance
    private val settings get() = app.settings

    /** Goes up whenever stored data is wiped, so screens that show it read it again. */
    var dataEpoch by mutableIntStateOf(0)

    /** "tabId|host": a site the user allowed to open without HTTPS, in that tab only (until it closes). */
    val httpAllowed = HashSet<String>()

    /** Windows pages opened that are waiting for a decision. Never shown, counted or saved. */
    private val provisional = ArrayList<BrowserTab>()
    private val popupIds = AtomicLong(1)

    /** True while Burn is wiping: nothing is saved and no late answer opens anything. */
    var wiping = false
        private set

    // Site switches changed in private and Tor tabs last only for the session (never saved).
    var sessionSiteOff by mutableStateOf<Set<String>>(emptySet())
    var sessionJsOff by mutableStateOf<Set<String>>(emptySet())
    var sessionDesktop by mutableStateOf<Set<String>>(emptySet())
    var sessionAutoplay by mutableStateOf<Set<String>>(emptySet())
    fun clearSessionSites() {
        val hadOff = sessionSiteOff.isNotEmpty()
        sessionSiteOff = emptySet(); sessionJsOff = emptySet(); sessionDesktop = emptySet(); sessionAutoplay = emptySet()
        if (hadOff) Engine.sendConfig()
    }
    fun siteOff(site: String) = site in settings.siteOff || site in sessionSiteOff
    fun jsOff(host: String) = host in settings.jsOff || host in sessionJsOff
    fun desktopSite(host: String) = host in settings.desktopSites || host in sessionDesktop
    fun autoplayAllowed(site: String) = site in settings.autoplayAllowed || site in sessionAutoplay

    /** Hook for the browser screen (attach the view, scroll the bar, PiP). */
    var ui: Ui? = null

    interface Ui {
        fun onScroll(tab: BrowserTab, y: Int)
        fun onFullscreen(tab: BrowserTab, on: Boolean)
        fun openExternal(intent: Intent): Boolean
        fun requestAndroidPermissions(perms: Array<String>, done: (Boolean) -> Unit)
        fun pickFile(prompt: GeckoSession.PromptDelegate.FilePrompt, result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>)
        fun captureThumb(tab: BrowserTab)
        /** Takes the tab's page off the screen before the tab is closed. */
        fun release(tab: BrowserTab)
    }

    fun count(kind: TabKind) = tabs.count { it.kind == kind }

    // ---- Create, select, close ---------------------------------------------------
    fun create(kind: TabKind, url: String? = null, select: Boolean = true, opener: BrowserTab? = null, restore: JSONObject? = null, openNow: Boolean = true, visible: Boolean = true): BrowserTab {
        val s = GeckoSessionSettings.Builder()
            .usePrivateMode(kind != TabKind.NORMAL)
            .contextId(if (kind == TabKind.TOR) "torus-tor" else null)
            .suspendMediaWhenInactive(false)
            .useTrackingProtection(false)
            .build()
        val session = GeckoSession(s)
        val tab = BrowserTab(ids.incrementAndGet(), kind, session)
        tab.opener = opener
        attach(tab)
        // A tab a page opens (new window, link to a new tab) is opened by the engine itself.
        if (openNow) session.open(Engine.runtime)
        if (!visible) {
            // A page's new window: kept out of the tab list, the tab count, thumbnails and saving
            // until it is approved (promote) or dropped (discard).
            tab.provisional = true
            provisional += tab
            return tab
        }
        insert(tab, opener)
        if (kind == TabKind.TOR) {
            Tor.start(app)
            Engine.applyLivePrefs(torOpen = true)
        }
        if (restore != null) {
            tab.url = restore.optString("url")
            tab.title = restore.optString("title")
            tab.group = restore.optString("group")
            tab.desktop = restore.optBoolean("desktop")
            tab.lastUsed = restore.optLong("used", System.currentTimeMillis())
            val st = restore.optString("state")
            if (st.isNotEmpty()) runCatching { tab.pendingRestore = GeckoSession.SessionState.fromString(st) }
            tab.savedState = st.ifEmpty { null }
        }
        if (select) select(tab)
        if (!url.isNullOrBlank()) load(tab, url)
        else if (kind == TabKind.TOR) bootTor(tab, null)
        return tab
    }

    private fun insert(tab: BrowserTab, opener: BrowserTab?) {
        val index = if (opener != null && opener in tabs) (tabs.indexOf(opener) + 1).coerceAtMost(tabs.size).let { i ->
            var j = i
            while (j < tabs.size && tabs[j].opener === opener) j++
            j
        } else tabs.size
        tabs.add(index, tab)
    }

    /** Shows a page's new window as a tab. Selected only if the user is still on the page that opened it. */
    fun promote(tab: BrowserTab, forceSelect: Boolean = false) {
        if (!tab.provisional) return
        provisional.remove(tab)
        tab.provisional = false
        val opener = tab.opener
        insert(tab, opener)
        if (forceSelect || (opener != null && opener === current)) select(tab)
        saveSoon()
    }

    /** Drops a page's new window that was never shown. */
    fun discard(tab: BrowserTab) {
        if (!provisional.remove(tab)) return
        tab.provisional = false
        Prompts.dropFor(tab)
        if (tab.extTabId >= 0) Engine.torTabIds.remove(tab.extTabId)
        runCatching { if (tab.session.isOpen) tab.session.close() }
    }

    fun select(tab: BrowserTab) {
        if (tab.provisional) return
        val prev = current
        if (prev === tab) return
        if (prev != null) {
            ui?.captureThumb(prev)
            if (!prev.mediaPlaying) prev.session.setActive(false)
            prev.session.setFocused(false)
        }
        current = tab
        tab.lastUsed = System.currentTimeMillis()
        tab.pendingRestore?.let { st ->
            tab.pendingRestore = null
            Engine.afterShields { tab.session.restoreState(st) }
        } ?: run {
            // A restored tab with no saved history yet: just open its address.
            if (tab.extTabId < 0 && tab.savedState == null && tab.url.startsWith("http") && !tab.loading && tab.progress == 0) load(tab, tab.url)
        }
        tab.session.setActive(true)
        tab.session.setFocused(true)
        // The HTTPS rule follows the tab you're looking at (an HTTP exception is for its own tab).
        if (tab.url.startsWith("http")) applyHttpPolicy(tab, tab.url)
        saveSoon()
    }

    fun close(tab: BrowserTab, remember: Boolean = true) {
        if (tab.provisional) { discard(tab); return }
        val i = tabs.indexOf(tab)
        if (i < 0) return
        if (remember && tab.kind == TabKind.NORMAL && !tab.isHome) lastClosed = Triple(tab.url, tab.kind, tab.title)
        tabs.removeAt(i)
        Prompts.dropFor(tab)
        dropPopups(tab)
        if (tab.extTabId >= 0) {
            Engine.torTabIds.remove(tab.extTabId)
            Engine.bypassHosts.removeAll { it.startsWith("${tab.extTabId}|") }
        }
        httpAllowed.removeAll { it.startsWith("${tab.id}|") }
        if (tab.isPrivate) {
            uk.jj.torusbrowser.ai.Assistant.forgetTab(tab)
            Reader.forgetTab(tab)
        }
        Media.stop(tab)
        // Take the page off the screen first, then close it.
        runCatching { ui?.release(tab) }
        runCatching { if (tab.session.isOpen) tab.session.close() }
        if (current === tab) {
            current = null
            val next = tab.opener?.takeIf { it in tabs }
                ?: tabs.filter { it.kind == tab.kind }.maxByOrNull { it.lastUsed }
                ?: tabs.maxByOrNull { it.lastUsed }
            if (next != null) select(next)
        }
        if (tab.kind == TabKind.NORMAL) forgetSite(tab)
        if (tabs.none { it.isPrivate }) clearSessionSites()
        afterTorChange()
        saveSoon()
    }

    fun closeAll(kind: TabKind? = null) {
        for (t in tabs.filter { kind == null || it.kind == kind }) close(t, remember = false)
    }

    fun reopenClosed() {
        val (u, k, _) = lastClosed ?: return
        lastClosed = null
        create(k, u)
    }

    private fun afterTorChange() {
        if (tabs.none { it.isTor }) {
            Engine.applyLivePrefs(torOpen = false)
            Tor.stopSoon()
            Engine.torTabIds.clear()
            Engine.sendConfig()
        }
    }

    // ---- Loading -----------------------------------------------------------------
    fun load(tab: BrowserTab, input: String) {
        val url = SearchEngines.toUrl(settings, input)
        if (url.isEmpty()) return
        if (tab.isTor && !tab.torClaimed) { bootTor(tab, url); return }
        applySiteSettings(tab, url)
        tab.pendingUrl = url
        tab.url = url
        tab.loading = true
        Engine.afterShields { tab.session.loadUri(url) }
    }

    /** A Tor tab's first page registers it with Shields before any web request can be made. */
    private fun bootTor(tab: BrowserTab, url: String?) {
        val base = Engine.shieldsBase
        if (base.isEmpty()) {
            Engine.scope.launch {
                while (Engine.shieldsBase.isEmpty()) kotlinx.coroutines.delay(100)
                bootTor(tab, url)
            }
            return
        }
        val u = base + "tor.html?k=" + tab.id + (if (url != null) "&u=" + Uri.encode(url) else "")
        tab.session.loadUri(u)
        tab.url = u
    }

    /** Per-site JavaScript and desktop mode, set before the page loads. */
    fun applySiteSettings(tab: BrowserTab, url: String) {
        val host = runCatching { Uri.parse(url).host ?: "" }.getOrDefault("").removePrefix("www.")
        val js = !jsOff(host)
        if (tab.session.settings.allowJavascript != js) tab.session.settings.allowJavascript = js
        val desktop = tab.desktop || desktopSite(host)
        val mode = if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        if (tab.session.settings.userAgentMode != mode) {
            tab.session.settings.userAgentMode = mode
            tab.session.settings.viewportMode = if (desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        }
        applyHttpPolicy(tab, url)
    }

    /**
     * The engine has one HTTPS-only switch for every tab. An exception the user allowed is for
     * one site in one tab, so it is only switched off while that tab is loading that site.
     */
    private fun applyHttpPolicy(tab: BrowserTab, url: String) {
        if (!settings.httpsOnly) return
        val host = runCatching { Uri.parse(url).host ?: "" }.getOrDefault("").removePrefix("www.")
        val allow = url.startsWith("http://") && httpAllowed.contains("${tab.id}|$host") && (tab === current || current == null)
        Engine.runtime.settings.setAllowInsecureConnections(
            if (allow) org.mozilla.geckoview.GeckoRuntimeSettings.ALLOW_ALL else org.mozilla.geckoview.GeckoRuntimeSettings.HTTPS_ONLY,
        )
    }

    fun setDesktop(tab: BrowserTab, on: Boolean) {
        tab.desktop = on
        applySiteSettings(tab, tab.url)
        tab.session.reload()
    }

    // ---- Forget by default ---------------------------------------------------------
    /** Clears a site's cookies and storage when its last tab closes, unless the user chose to keep it. */
    private fun forgetSite(tab: BrowserTab) {
        if (!settings.forgetByDefault) return
        // Every site the tab showed, not only the last one.
        val domains = tab.sites + baseDomain(tab.host)
        for (domain in domains) {
            if (domain.isEmpty() || isKept(domain)) continue
            if (tabs.any { it.kind == TabKind.NORMAL && (baseDomain(it.host) == domain || domain in it.sites) }) continue
            clearSite(domain)
        }
    }

    fun isKept(domainOrHost: String): Boolean {
        val d = baseDomain(domainOrHost)
        return settings.keepSites.any { it == d || it == domainOrHost }
    }

    /** Clears one site's cookies and storage. The result completes once the engine has finished. */
    fun clearSite(domain: String): GeckoResult<Void> {
        val r = Engine.runtime.storageController.clearDataFromBaseDomain(
            domain,
            StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.DOM_STORAGES or StorageController.ClearFlags.AUTH_SESSIONS or StorageController.ClearFlags.SITE_DATA,
        )
        // Kept only until the site is cleared.
        r.accept({ if (domain in settings.visitedSites) settings.visitedSites = settings.visitedSites - domain }, { })
        return r
    }

    /** At start-up: forget every site visited last time that isn't kept or open. */
    fun forgetLeftovers() {
        if (!settings.forgetByDefault) return
        val open = tabs.filter { it.kind == TabKind.NORMAL }.map { baseDomain(it.host) }.toSet()
        for (d in settings.visitedSites) if (d !in open && !isKept(d)) clearSite(d)
    }

    /** The registrable domain, from the same public suffix list Shields uses ("bbc.co.uk", "one.pages.dev"). */
    fun baseDomain(host: String): String = PublicSuffix.domain(host.lowercase().removePrefix("www."))

    // ---- Burn --------------------------------------------------------------------
    /** What a finished Burn did: the parts that failed, if any. */
    data class BurnResult(val failed: List<String>)

    private val burnMarker get() = File(app.filesDir, "burn.pending")

    /**
     * Closes every tab and wipes history, cookies, site data, cache, the downloads list and the
     * Privacy Report, and waits until every part has really finished. Pending saves and late
     * pop-up answers are stopped first, so nothing is written back afterwards. If the app is
     * closed half way, the wipe is finished the next time it starts ([finishInterruptedBurn]).
     */
    suspend fun burn(keepBookmarks: Boolean = true): BurnResult {
        wiping = true
        val failed = ArrayList<String>()
        try {
            withContext(Dispatchers.IO) { runCatching { burnMarker.writeText(if (keepBookmarks) "keep" else "all") } }
            saveJob?.cancel(); saveJob = null
            for (t in provisional.toList()) discard(t)
            for (t in tabs.toList()) close(t, remember = false)
            lastClosed = null
            httpAllowed.clear()
            Engine.bypassHosts.clear()
            clearSessionSites()
            Reader.stop(); Reader.forgetAll()
            uk.jj.torusbrowser.ai.Assistant.forgetAll()
            uk.jj.torusbrowser.data.CrashNote.clear(app)
            Engine.sendConfig()
            // Shields drops what it keeps in memory (report counts not yet saved, articles).
            Engine.ask("reset", 3000) ?: Engine.post(JSONObject().put("type", "reset"))
            Tor.stopNow()
            if (!awaitGecko(Engine.runtime.storageController.clearData(StorageController.ClearFlags.ALL))) failed += "site data"
            withContext(Dispatchers.IO) { if (!wipeFiles(keepBookmarks)) failed += "browsing history" }
            settings.visitedSites = emptySet()
            if (failed.isEmpty()) withContext(Dispatchers.IO) { burnMarker.delete() }
        } finally {
            wiping = false
            dataEpoch++
        }
        return BurnResult(failed)
    }

    private suspend fun wipeFiles(keepBookmarks: Boolean): Boolean = runCatching {
        app.db.clearHistory()
        app.db.clearDownloads()
        app.db.clearStats()
        if (!keepBookmarks) app.db.wipeAll()
        // Waits for a save that is already writing, so it can't put the tabs back afterwards.
        saveLock.withLock {
            File(app.filesDir, "tabs.json").delete()
            File(app.filesDir, "tabs.tmp").delete()
        }
        app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        !File(app.filesDir, "tabs.json").exists()
    }.getOrDefault(false)

    /** At start-up, before tabs come back: a Burn the app didn't get to finish is finished now. */
    suspend fun finishInterruptedBurn(): Boolean {
        val mark = withContext(Dispatchers.IO) { burnMarker.takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrDefault("keep") } } ?: return false
        awaitGecko(Engine.runtime.storageController.clearData(StorageController.ClearFlags.ALL))
        withContext(Dispatchers.IO) { wipeFiles(mark != "all"); burnMarker.delete() }
        settings.visitedSites = emptySet()
        dataEpoch++
        return true
    }

    suspend fun <T> awaitGecko(r: GeckoResult<T>, timeoutMs: Long = 20_000): Boolean {
        val d = kotlinx.coroutines.CompletableDeferred<Boolean>()
        r.accept({ d.complete(true) }, { d.complete(false) })
        return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) { d.await() } ?: false
    }

    // ---- Persistence ---------------------------------------------------------------
    private var saveJob: kotlinx.coroutines.Job? = null
    private val saveLock = Mutex()
    fun saveSoon() {
        if (wiping) return
        saveJob?.cancel()
        saveJob = Engine.scope.launch {
            kotlinx.coroutines.delay(1500)
            save()
        }
    }

    fun save() {
        if (wiping) return
        if (!settings.restoreTabs) { File(app.filesDir, "tabs.json").delete(); return }
        val arr = JSONArray()
        for (t in tabs) {
            if (t.kind != TabKind.NORMAL || t.isInternal && !t.isReader) continue
            // A Reader view can't be rebuilt after a restart, so its article comes back instead.
            val reader = t.isReader
            val url = if (reader) t.readerSource ?: continue else t.url
            arr.put(JSONObject().put("url", url).put("title", t.title).put("group", t.group).put("desktop", t.desktop)
                .put("used", t.lastUsed).put("state", if (reader) "" else t.savedState ?: "").put("current", t === current))
        }
        val body = arr.toString()
        // One save at a time, so two saves never share the temporary file.
        Engine.scope.launch(Dispatchers.IO) {
            saveLock.withLock {
                if (wiping) return@withLock
                val f = File(app.filesDir, "tabs.json")
                val tmp = File(app.filesDir, "tabs.tmp")
                tmp.writeText(body)
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            }
        }
    }

    suspend fun restore(): Boolean {
        if (!settings.restoreTabs) return false
        val body = withContext(Dispatchers.IO) { runCatching { File(app.filesDir, "tabs.json").readText() }.getOrNull() } ?: return false
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return false
        var cur: BrowserTab? = null
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val t = create(TabKind.NORMAL, select = false, restore = o)
            if (o.optBoolean("current")) cur = t
        }
        (cur ?: tabs.lastOrNull())?.let { select(it) }
        return tabs.isNotEmpty()
    }

    // ---- Shields events ---------------------------------------------------------
    fun onShieldsEvent(o: JSONObject) {
        when (o.optString("type")) {
            "popupBlocked" -> {
                // Shields stopped a new window going to a pop-up ad. It names the exact window
                // (and the tab that opened it), so nothing is guessed and no other tab is touched.
                val url = o.optString("url")
                val childId = o.optInt("tabId", -1)
                val openerId = o.optInt("openerTabId", -1)
                val child = if (childId >= 0) (provisional + tabs).firstOrNull { it.extTabId == childId } else null
                val opener = (if (openerId >= 0) tabs.firstOrNull { it.extTabId == openerId } else null) ?: child?.opener?.takeIf { it in tabs }
                Log.i(TAG, "pop-up ad blocked in Shields (window known: ${child != null})")
                if (child != null) {
                    if (child.provisional) discard(child)
                    else if (child.isHome || child.url == url) close(child, remember = false)
                }
                if (opener != null) recordPopup(opener, url, o.optString("kind").ifEmpty { "ads" })
            }
            "blocked" -> {
                val id = o.optInt("tabId", -1)
                val t = tabs.firstOrNull { it.extTabId == id } ?: return
                t.blocked = o.optInt("count")
                val k = o.optJSONObject("kinds")
                t.kinds = buildMap { k?.keys()?.forEach { put(it, k.optInt(it)) } }
            }
            "claimed" -> {
                val key = o.optString("key").toLongOrNull()
                val t = tabs.firstOrNull { it.id == key } ?: return
                t.torClaimed = true
                t.extTabId = o.optInt("tabId", -1)
                if (t.extTabId >= 0) Engine.torTabIds += t.extTabId
                Engine.sendConfig()
            }
            "tally" -> {
                // Shields sends only blocks from tabs it knows are normal (private, Tor and tabs it
                // can't place are never counted), so nothing is guessed here.
                if (wiping) return
                val c = o.optJSONObject("counts") ?: return
                val map = HashMap<Pair<String, String>, Int>()
                for (key in c.keys()) {
                    val (kind, site) = key.split('|', limit = 2).let { it[0] to (it.getOrNull(1) ?: "") }
                    val k = kind to baseDomain(site)
                    map[k] = (map[k] ?: 0) + c.optInt(key)
                }
                Engine.scope.launch(Dispatchers.IO) { app.db.addStats(map) }
            }
            "bypass" -> {
                val tid = o.optInt("tabId", -1)
                if (tid >= 0) Engine.bypassHosts += "$tid|" + o.optString("host")
            }
            "tab" -> { /* handled per session */ }
        }
    }

    // ---- Delegates ------------------------------------------------------------------
    private fun attach(tab: BrowserTab) {
        val s = tab.session
        s.navigationDelegate = Nav(tab)
        s.progressDelegate = Progress(tab)
        s.contentDelegate = Content(tab)
        s.permissionDelegate = Perms(tab)
        s.promptDelegate = WebPrompts(tab)
        s.mediaSessionDelegate = Media.delegate(tab)
        s.scrollDelegate = object : GeckoSession.ScrollDelegate {
            override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) { ui?.onScroll(tab, scrollY) }
        }
        s.historyDelegate = History(tab)
        s.translationsSessionDelegate = object : TranslationsController.SessionTranslation.Delegate {
            override fun onTranslationStateChange(session: GeckoSession, st: TranslationsController.SessionTranslation.TranslationState?) {
                val d = st?.detectedLanguages ?: return
                val doc = d.docLangTag ?: return
                val user = d.userLangTag ?: "en"
                if (d.isDocLangTagSupported == true && !doc.startsWith(user.take(2)) && baseDomain(tab.host) !in settings.neverTranslate) {
                    tab.translateFrom = doc; tab.translateTo = user
                } else { tab.translateFrom = null }
                tab.translated = st.requestedTranslationPair != null && st.hasVisibleChange == true
            }
        }
        attachShields(tab)
    }

    /** Lets Shields' page script tell us which extension tab this is (for the live count). */
    fun attachShields(tab: BrowserTab) {
        val ext = Engine.shields ?: return
        tab.session.webExtensionController.setMessageDelegate(ext, object : WebExtension.MessageDelegate {
            override fun onMessage(nativeApp: String, message: Any, sender: WebExtension.MessageSender): GeckoResult<Any>? {
                val o = message as? JSONObject ?: return null
                when (o.optString("type")) {
                    "tab" -> {
                        val id = o.optInt("tabId", -1)
                        if (id >= 0 && tab.extTabId != id) {
                            tab.extTabId = id
                            if (tab.isTor) { Engine.torTabIds += id; Engine.sendConfig() }
                        }
                    }
                    "readAloud" -> Reader.speak(tab, o.optString("key"))
                }
                return GeckoResult.fromValue(true)
            }
        }, "browser")
    }

    /** Reloads a tab whose page process stopped. */
    fun recover(tab: BrowserTab) {
        tab.crashed = false
        if (!tab.session.isOpen) tab.session.open(Engine.runtime)
        if (tab.isTor) { tab.torClaimed = false; bootTor(tab, tab.url.takeIf { it.startsWith("http") }) }
        else if (tab.url.isNotEmpty()) Engine.afterShields { tab.session.loadUri(tab.url) }
    }

    private class Nav(val tab: BrowserTab) : NavigationDelegate {
        override fun onLocationChange(session: GeckoSession, url: String?, perms: MutableList<PermissionDelegate.ContentPermission>, hasUserGesture: Boolean) {
            val u = url ?: return
            // The engine reports its empty start page first; don't show the new tab page for it while a page is on its way.
            if (u == "about:blank" && tab.pendingUrl != null) return
            if (u == "about:blank") tab.loading = false
            val sameDoc = tab.url.substringBefore('#') == u.substringBefore('#') && tab.url.isNotEmpty()
            tab.pendingUrl = null
            tab.url = u
            if (u.startsWith("http")) { tab.readerSource = null; tab.committedPage = true }
            // A new page's connection is unknown until the engine reports it: no lock before then.
            if (!sameDoc) { tab.secure = if (u.startsWith("http://")) false else if (u.startsWith("https://")) null else true; tab.certIssuer = "" }
            tab.crashed = false
            tab.translateFrom = null
            tab.translated = false
            val st = TorusApp.instance.settings
            if (!tab.isPrivate && u.startsWith("http")) {
                val d = baseDomain(Uri.parse(u).host ?: "")
                if (d.isNotEmpty()) {
                    tab.sites += d
                    // Kept only for Forget by default, and removed once the site is cleared.
                    if (st.forgetByDefault && d !in st.visitedSites && !isKept(d)) st.visitedSites += d
                }
            }
            saveSoon()
        }

        override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) { tab.canBack = canGoBack }
        override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) { tab.canForward = canGoForward }

        override fun onLoadRequest(session: GeckoSession, request: NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny> {
            val uri = request.uri
            val scheme = uri.substringBefore(':').lowercase()
            if (scheme == "torus") {
                handleTorusLink(tab, uri)
                return GeckoResult.fromValue(AllowOrDeny.DENY)
            }
            if (scheme in setOf("http", "https", "about", "data", "blob", "moz-extension", "resource", "javascript", "view-source", "file")) {
                if ((scheme == "http" || scheme == "https") && !request.isRedirect) applySiteSettings(tab, uri)
                // A page's new window: every load (and redirect) in its first moments is checked as a
                // pop-up, and a window that hasn't been shown yet is only shown once one is allowed.
                val opener = tab.opener
                val web = scheme == "http" || scheme == "https"
                if (web && opener != null && (tab.provisional || System.currentTimeMillis() < tab.popupWatchUntil)) {
                    val r = GeckoResult<AllowOrDeny>()
                    val serial = opener.docSerial
                    Engine.scope.launch {
                        val v = popupVerdict(opener, uri, tab.isPrivate)
                        val openerGone = opener !in tabs || opener.docSerial != serial || wiping
                        when {
                            v.block != null -> {
                                r.complete(AllowOrDeny.DENY)
                                // A window that never showed a page goes; one already showing a page stays put.
                                if (tab.provisional) discard(tab) else if (!tab.committedPage) close(tab, remember = false)
                                if (!openerGone) recordPopup(opener, uri, v.block)
                            }
                            !tab.provisional -> r.complete(AllowOrDeny.ALLOW)
                            openerGone -> { r.complete(AllowOrDeny.DENY); discard(tab) }
                            v.unknown -> {
                                // No answer in time: nothing opens, and it waits in the pop-up list.
                                r.complete(AllowOrDeny.DENY); discard(tab)
                                recordPopup(opener, uri, "unchecked")
                            }
                            else -> { r.complete(AllowOrDeny.ALLOW); promote(tab) }
                        }
                    }
                    return r
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }
            // Other apps (mail, phone, maps, app links). Never from a Tor tab without asking.
            Engine.scope.launch { openOutside(tab, uri) }
            return GeckoResult.fromValue(AllowOrDeny.DENY)
        }

        override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
            // A page wants a new window. Nothing is shown until its address is known and allowed:
            // the same check runs for every kind of tab, a late answer never opens anything after
            // the page has gone, and a blocked window is listed quietly (no message, no new tab).
            val result = GeckoResult<GeckoSession>()
            val serial = tab.docSerial
            Engine.scope.launch {
                val v = popupVerdict(tab, uri, tab.isPrivate)
                if (tab !in tabs || tab.docSerial != serial || wiping) { result.complete(null); return@launch }
                if (v.block != null) { recordPopup(tab, uri, v.block); result.complete(null); return@launch }
                if (tab.isTor) {
                    // Tor tabs register with Shields before loading anything, so they open their own way.
                    result.complete(null)
                    if (uri.startsWith("http") && !v.unknown) create(TabKind.TOR, uri, opener = tab, select = tab === current)
                    else recordPopup(tab, uri.takeIf { it.startsWith("http") }, if (v.unknown) "unchecked" else "blank")
                    return@launch
                }
                if (v.unknown && uri.startsWith("http")) {
                    // Shields didn't answer in time: wait quietly in the list instead of opening.
                    recordPopup(tab, uri, "unchecked"); result.complete(null); return@launch
                }
                if (provisional.count { it.opener === tab } >= MAX_PENDING_WINDOWS) { result.complete(null); return@launch }
                // The engine needs an unopened session here and opens it itself, linked to the page
                // that asked for it. Handing back an open one makes the engine close the whole app.
                val t = create(tab.kind, null, select = false, opener = tab, openNow = false, visible = false)
                if (uri.startsWith("http")) { t.url = uri; t.pendingUrl = uri; t.loading = true }
                // Many pop-up ads open blank and then go to the advert, so keep checking for a while.
                t.popupWatchUntil = System.currentTimeMillis() + POPUP_WATCH_MS
                result.complete(t.session)
                var waited = 0
                while (!t.session.isOpen && waited < 3000) { kotlinx.coroutines.delay(25); waited += 25 }
                if (!t.provisional) return@launch
                if (!t.session.isOpen) { discard(t); return@launch }
                // A window that opened straight at an allowed address is shown now (its first load is
                // checked again in onLoadRequest, which also shows it). A blank one waits.
                if (uri.startsWith("http") && tab in tabs && tab.docSerial == serial) promote(t)
                kotlinx.coroutines.delay(POPUP_WATCH_MS)
                if (!t.provisional) return@launch
                // Still blank after the watch: offer it in the pop-up list (Allow once shows it).
                if (tab in tabs && tab.docSerial == serial && !wiping) recordPopup(tab, null, "blank", child = t) else discard(t)
            }
            return result
        }

        override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String>? {
            tab.loading = false
            tab.pendingUrl = null
            return GeckoResult.fromValue(ErrorPages.page(uri, error, tab.isTor))
        }
    }

    private const val POPUP_WATCH_MS = 8000L
    private const val MAX_PENDING_WINDOWS = 4
    private const val MAX_LISTED_POPUPS = 20

    /** Shields' answer about a new window: [block] is the list kind that stops it; [unknown] means no answer in time. */
    class PopupVerdict(val block: String?, val unknown: Boolean)

    /** Asks Shields whether a window [opener] is opening at [uri] is a pop-up ad. Never shows anything. */
    private suspend fun popupVerdict(opener: BrowserTab, uri: String, private: Boolean): PopupVerdict {
        if (!uri.startsWith("http")) return PopupVerdict(null, false)
        if (Engine.ready && settings.shieldsLevel == "off") return PopupVerdict(null, false)
        // A quick first answer; if Shields is slow (cold start), wait a little longer rather than open.
        val answer = Engine.ask("popupCheck", timeoutMs = 1500) {
            put("url", uri); put("opener", opener.url); put("tabId", opener.extTabId); put("private", private)
        } ?: Engine.ask("popupCheck", timeoutMs = 4000) {
            put("url", uri); put("opener", opener.url); put("tabId", -1); put("private", private)
        } ?: return PopupVerdict(null, true)
        val k = answer.optString("block")
        return PopupVerdict(k.ifEmpty { null }, false)
    }

    /** Lists a stopped window for its page (no message, no sound, no new tab). Duplicates count once. */
    fun recordPopup(opener: BrowserTab, url: String?, reason: String, child: BrowserTab? = null) {
        if (wiping || opener !in tabs) { child?.let { discard(it) }; return }
        val list = opener.blockedPopups
        if (url != null && list.any { it.url == url }) { child?.let { discard(it) }; return }
        if (url == null && child != null && list.any { it.child === child }) return
        while (list.size >= MAX_LISTED_POPUPS) { list.removeAt(0).child?.let { discard(it) } }
        val host = url?.let { runCatching { Uri.parse(it).host ?: "" }.getOrDefault("") }.orEmpty().removePrefix("www.")
        list += BlockedPopup(popupIds.getAndIncrement(), url, host, reason, opener, child)
    }

    /** Opens one stopped window, by the user's choice, in the same kind of tab as the page that asked. */
    fun allowPopup(p: BlockedPopup) {
        val opener = p.opener
        opener.blockedPopups.remove(p)
        val child = p.child
        if (child != null) {
            if (child.provisional && child.session.isOpen && opener in tabs) { child.popupWatchUntil = 0; promote(child, forceSelect = true) }
            else { child.let { discard(it) }; Prompts.toast("That window isn't available any more") }
            return
        }
        val url = p.url
        if (url == null || !url.startsWith("http") || opener !in tabs) { Prompts.toast("That window isn't available any more"); return }
        create(opener.kind, url, opener = opener)
    }

    fun dismissPopup(p: BlockedPopup) {
        p.opener.blockedPopups.remove(p)
        p.child?.let { discard(it) }
    }

    /** A new page in [tab]: its pop-up list, and any windows it opened that were never shown, go. */
    private fun dropPopups(tab: BrowserTab) {
        for (p in tab.blockedPopups.toList()) p.child?.let { discard(it) }
        tab.blockedPopups.clear()
        for (t in provisional.filter { it.opener === tab }) discard(t)
    }

    private fun handleTorusLink(tab: BrowserTab, uri: String) {
        val u = Uri.parse(uri)
        when (u.host) {
            "http-ok" -> {
                val target = u.getQueryParameter("u") ?: return
                // "Open anyway" for an HTTP page holds for this site in this tab only.
                httpAllowed += "${tab.id}|" + (Uri.parse(target).host ?: "").removePrefix("www.")
                Engine.scope.launch { load(tab, target) }
            }
        }
    }

    private fun openOutside(tab: BrowserTab, uri: String) {
        val intent = runCatching {
            if (uri.startsWith("intent:")) Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, Uri.parse(uri))
        }.getOrNull() ?: return
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.component = null
        intent.selector = null
        val fallback = intent.getStringExtra("browser_fallback_url")
        val go = {
            val ok = try { ui?.openExternal(intent) ?: false } catch (e: ActivityNotFoundException) { false }
            if (!ok && fallback != null && fallback.startsWith("http")) load(tab, fallback)
            else if (!ok) Prompts.toast("No app on this phone can open that link")
        }
        if (tab.isPrivate) {
            Prompts.show(Ask.Confirm(tab, "Open in another app?", "This link opens outside your ${if (tab.isTor) "Tor" else "private"} tab, and the other app will see it.", "Open", "Stay here") { r ->
                if (r == 0) go()
            })
        } else go()
    }

    private class Progress(val tab: BrowserTab) : ProgressDelegate {
        override fun onPageStart(session: GeckoSession, url: String) {
            tab.loading = true; tab.progress = 5
            // A new document: late pop-up answers for the old page are ignored, and its list goes.
            tab.docSerial++
            dropPopups(tab)
        }
        override fun onPageStop(session: GeckoSession, success: Boolean) {
            tab.loading = false
            tab.progress = 100
            if (success && !tab.isPrivate && tab.url.startsWith("http") && TorusApp.instance.settings.history) {
                val u = tab.url; val t = tab.title
                Engine.scope.launch(Dispatchers.IO) { TorusApp.instance.db.visit(u, t) }
            }
            if (tab === current) ui?.captureThumb(tab)
        }
        override fun onProgressChange(session: GeckoSession, progress: Int) { tab.progress = progress }
        override fun onSecurityChange(session: GeckoSession, info: ProgressDelegate.SecurityInformation) {
            tab.secure = info.isSecure || tab.url.startsWith("moz-extension") || tab.url.startsWith("about:") || tab.url.startsWith("data:")
            tab.certIssuer = if (info.isSecure) runCatching { info.certificate?.issuerX500Principal?.name?.let { Regex("O=([^,]+)").find(it)?.groupValues?.get(1) } }.getOrNull() ?: "" else ""
        }
        override fun onSessionStateChange(session: GeckoSession, sessionState: GeckoSession.SessionState) {
            if (tab.kind == TabKind.NORMAL && !tab.provisional) { tab.savedState = sessionState.toString(); saveSoon() }
        }
    }

    private class Content(val tab: BrowserTab) : ContentDelegate {
        override fun onTitleChange(session: GeckoSession, title: String?) {
            tab.title = title ?: ""
            if (!tab.isPrivate && tab.url.startsWith("http") && !title.isNullOrBlank()) {
                val u = tab.url
                Engine.scope.launch(Dispatchers.IO) { TorusApp.instance.db.setTitle(u, title) }
            }
        }
        override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) { tab.fullscreen = fullScreen; ui?.onFullscreen(tab, fullScreen) }
        // A page closing itself (window.close()): close the tab after the engine's call has finished.
        override fun onCloseRequest(session: GeckoSession) { Engine.scope.launch { close(tab) } }
        override fun onContextMenu(session: GeckoSession, screenX: Int, screenY: Int, element: ContentDelegate.ContextElement) {
            Prompts.show(Ask.Menu(tab, element))
        }
        override fun onExternalResponse(session: GeckoSession, response: WebResponse) { Downloads.offer(tab, response) }
        override fun onCrash(session: GeckoSession) {
            tab.crashed = true
            runCatching { session.close() }
            session.open(Engine.runtime)
            if (tab === current) session.setActive(true)
        }
        override fun onKill(session: GeckoSession) {
            tab.crashed = true
            if (!session.isOpen) session.open(Engine.runtime)
        }
        override fun onFirstContentfulPaint(session: GeckoSession) { if (tab === current) ui?.captureThumb(tab) }
    }

    private class History(val tab: BrowserTab) : GeckoSession.HistoryDelegate {
        override fun onVisited(session: GeckoSession, url: String, lastVisitedURL: String?, flags: Int): GeckoResult<Boolean>? {
            if (tab.isPrivate || !TorusApp.instance.settings.history) return GeckoResult.fromValue(false)
            if (flags and GeckoSession.HistoryDelegate.VISIT_TOP_LEVEL == 0) return GeckoResult.fromValue(false)
            return GeckoResult.fromValue(true)
        }
    }

    private class Perms(val tab: BrowserTab) : PermissionDelegate {
        override fun onContentPermissionRequest(session: GeckoSession, perm: PermissionDelegate.ContentPermission): GeckoResult<Int> {
            val host = Uri.parse(perm.uri).host ?: ""
            val s = TorusApp.instance.settings
            when (perm.permission) {
                PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> return GeckoResult.fromValue(PermissionDelegate.ContentPermission.VALUE_ALLOW)
                PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ->
                    return GeckoResult.fromValue(
                        if (!s.autoplayBlock || autoplayAllowed(baseDomain(host))) PermissionDelegate.ContentPermission.VALUE_ALLOW
                        else PermissionDelegate.ContentPermission.VALUE_DENY,
                    )
                PermissionDelegate.PERMISSION_TRACKING, PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS ->
                    return GeckoResult.fromValue(PermissionDelegate.ContentPermission.VALUE_DENY)
            }
            if (tab.isTor && perm.permission == PermissionDelegate.PERMISSION_GEOLOCATION) {
                Prompts.toast("Location is never shared in Tor tabs")
                return GeckoResult.fromValue(PermissionDelegate.ContentPermission.VALUE_DENY)
            }
            val what = when (perm.permission) {
                PermissionDelegate.PERMISSION_GEOLOCATION -> "know your location"
                PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> "send you notifications"
                PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> "store data on this phone"
                PermissionDelegate.PERMISSION_STORAGE_ACCESS -> "use its cookies on ${host.ifEmpty { "this site" }}"
                PermissionDelegate.PERMISSION_XR -> "use virtual reality"
                PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS, PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS -> "reach devices on your home network"
                else -> "use a phone feature"
            }
            val r = GeckoResult<Int>()
            Prompts.show(Ask.Permission(tab, host, what, "perm") { allow, remember ->
                r.completeOnce { if (allow) PermissionDelegate.ContentPermission.VALUE_ALLOW else PermissionDelegate.ContentPermission.VALUE_DENY }
                if (remember && !tab.isPrivate) runCatching {
                    Engine.runtime.storageController.setPermission(perm, if (allow) PermissionDelegate.ContentPermission.VALUE_ALLOW else PermissionDelegate.ContentPermission.VALUE_DENY)
                }
            })
            return r
        }

        override fun onAndroidPermissionsRequest(session: GeckoSession, permissions: Array<out String>?, callback: PermissionDelegate.Callback) {
            val p = permissions ?: run { callback.grant(); return }
            ui?.requestAndroidPermissions(p.map { it }.toTypedArray()) { ok -> runCatching { if (ok) callback.grant() else callback.reject() } }
                ?: callback.reject()
        }

        override fun onMediaPermissionRequest(
            session: GeckoSession, uri: String,
            video: Array<out PermissionDelegate.MediaSource>?, audio: Array<out PermissionDelegate.MediaSource>?,
            callback: PermissionDelegate.MediaCallback,
        ) {
            if (tab.isTor) { callback.reject(); Prompts.toast("Camera and microphone are off in Tor tabs"); return }
            val host = Uri.parse(uri).host ?: ""
            val what = when {
                video != null && audio != null -> "use your camera and microphone"
                video != null -> "use your camera"
                else -> "use your microphone"
            }
            var answered = false
            Prompts.show(Ask.Permission(tab, host, what, "media") { allow, _ ->
                if (answered) return@Permission
                answered = true
                runCatching {
                    if (!allow) { callback.reject(); return@runCatching }
                    val v = video?.firstOrNull { it.source == PermissionDelegate.MediaSource.SOURCE_CAMERA } ?: video?.firstOrNull()
                    val a = audio?.firstOrNull()
                    callback.grant(v, a)
                }
            })
        }
    }

    fun log(msg: String) = Log.d(TAG, msg)
}
