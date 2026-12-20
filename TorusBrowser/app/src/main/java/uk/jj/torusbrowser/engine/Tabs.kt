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

class BrowserTab(val id: Long, val kind: TabKind, val session: GeckoSession) {
    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var loading by mutableStateOf(false)
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    var secure by mutableStateOf(true)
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

    /** Hosts the user allowed to open without HTTPS (until the app closes). */
    val httpAllowed = HashSet<String>()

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
    fun create(kind: TabKind, url: String? = null, select: Boolean = true, opener: BrowserTab? = null, restore: JSONObject? = null, openNow: Boolean = true): BrowserTab {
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
        val index = if (opener != null) (tabs.indexOf(opener) + 1).coerceAtMost(tabs.size).let { i ->
            var j = i
            while (j < tabs.size && tabs[j].opener === opener) j++
            j
        } else tabs.size
        tabs.add(index, tab)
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

    fun select(tab: BrowserTab) {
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
        saveSoon()
    }

    fun close(tab: BrowserTab, remember: Boolean = true) {
        val i = tabs.indexOf(tab)
        if (i < 0) return
        if (remember && tab.kind == TabKind.NORMAL && !tab.isHome) lastClosed = Triple(tab.url, tab.kind, tab.title)
        tabs.removeAt(i)
        Prompts.dropFor(tab)
        if (tab.extTabId >= 0) Engine.torTabIds.remove(tab.extTabId)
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
        val js = host !in settings.jsOff
        if (tab.session.settings.allowJavascript != js) tab.session.settings.allowJavascript = js
        val desktop = tab.desktop || host in settings.desktopSites
        val mode = if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        if (tab.session.settings.userAgentMode != mode) {
            tab.session.settings.userAgentMode = mode
            tab.session.settings.viewportMode = if (desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        }
        if (url.startsWith("http://")) {
            val allow = httpAllowed.contains(host)
            Engine.runtime.settings.setAllowInsecureConnections(
                if (allow || !settings.httpsOnly) org.mozilla.geckoview.GeckoRuntimeSettings.ALLOW_ALL else org.mozilla.geckoview.GeckoRuntimeSettings.HTTPS_ONLY,
            )
        } else if (settings.httpsOnly) {
            Engine.runtime.settings.setAllowInsecureConnections(org.mozilla.geckoview.GeckoRuntimeSettings.HTTPS_ONLY)
        }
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
        val domain = baseDomain(tab.host)
        if (domain.isEmpty() || isKept(domain)) return
        if (tabs.any { it.kind == TabKind.NORMAL && baseDomain(it.host) == domain }) return
        clearSite(domain)
    }

    fun isKept(domainOrHost: String): Boolean {
        val d = baseDomain(domainOrHost)
        return settings.keepSites.any { it == d || it == domainOrHost }
    }

    fun clearSite(domain: String) {
        Engine.runtime.storageController.clearDataFromBaseDomain(
            domain,
            StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.DOM_STORAGES or StorageController.ClearFlags.AUTH_SESSIONS or StorageController.ClearFlags.SITE_DATA,
        )
        settings.visitedSites = settings.visitedSites - domain
    }

    /** At start-up: forget every site visited last time that isn't kept or open. */
    fun forgetLeftovers() {
        if (!settings.forgetByDefault) return
        val open = tabs.filter { it.kind == TabKind.NORMAL }.map { baseDomain(it.host) }.toSet()
        for (d in settings.visitedSites) if (d !in open && !isKept(d)) clearSite(d)
    }

    fun baseDomain(host: String): String {
        val h = host.lowercase().removePrefix("www.")
        if (h.isEmpty() || h.all { it.isDigit() || it == '.' }) return h
        val parts = h.split('.')
        if (parts.size <= 2) return h
        val two = parts.takeLast(2).joinToString(".")
        val secondLevel = setOf("co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk", "ltd.uk", "plc.uk", "net.uk", "sch.uk", "nhs.uk",
            "com.au", "net.au", "org.au", "co.nz", "co.jp", "co.in", "com.br", "co.za", "com.mx", "com.cn", "com.tr", "github.io", "co.kr")
        return if (two in secondLevel) parts.takeLast(3).joinToString(".") else two
    }

    // ---- Burn --------------------------------------------------------------------
    /** Closes every tab and wipes history, cookies, site data, cache and the Privacy Report. */
    fun burn(keepBookmarks: Boolean = true) {
        for (t in tabs.toList()) close(t, remember = false)
        lastClosed = null
        Engine.runtime.storageController.clearData(StorageController.ClearFlags.ALL)
        httpAllowed.clear()
        Engine.bypassHosts.clear()
        Engine.sendConfig()
        Tor.stopNow()
        Engine.scope.launch(Dispatchers.IO) {
            app.db.clearHistory()
            app.db.clearDownloads()
            app.db.clearStats()
            if (!keepBookmarks) app.db.wipeAll()
            File(app.filesDir, "tabs.json").delete()
            app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            withContext(Dispatchers.Main) { dataEpoch++ }
        }
        settings.visitedSites = emptySet()
    }

    // ---- Persistence ---------------------------------------------------------------
    private var saveJob: kotlinx.coroutines.Job? = null
    fun saveSoon() {
        saveJob?.cancel()
        saveJob = Engine.scope.launch {
            kotlinx.coroutines.delay(1500)
            save()
        }
    }

    fun save() {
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
        Engine.scope.launch(Dispatchers.IO) {
            val f = File(app.filesDir, "tabs.json")
            val tmp = File(app.filesDir, "tabs.tmp")
            tmp.writeText(body)
            tmp.renameTo(f)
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
                // Shields stopped a new window going to a pop-up ad: close that window.
                val url = o.optString("url")
                val now = System.currentTimeMillis()
                // The newest window a page opened in the last 30 s that hasn't shown a page yet.
                val ad = tabs.filter { it.opener != null && now - it.createdAt < 30_000 && (it.url.isEmpty() || it.url == "about:blank" || it.url == url) }
                    .maxByOrNull { it.createdAt }
                Log.i(TAG, "pop-up ad blocked in Shields; closing window: ${ad != null}")
                val opener = ad?.opener?.takeIf { it in tabs }
                if (ad != null) close(ad, remember = false)
                Prompts.toast("Pop-up ad blocked", "Allow once") {
                    if (url.startsWith("http")) create(opener?.kind ?: ad?.kind ?: TabKind.NORMAL, url, opener = opener)
                }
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
                val c = o.optJSONObject("counts") ?: return
                val map = HashMap<Pair<String, String>, Int>()
                for (key in c.keys()) {
                    val (kind, site) = key.split('|', limit = 2).let { it[0] to (it.getOrNull(1) ?: "") }
                    val t = tabs.firstOrNull { baseDomain(it.host) == baseDomain(site) }
                    if (t?.isPrivate == true) continue // private browsing leaves no trace, not even in the report
                    map[kind to baseDomain(site)] = c.optInt(key)
                }
                Engine.scope.launch(Dispatchers.IO) { app.db.addStats(map) }
            }
            "bypass" -> Engine.bypassHosts += o.optString("host")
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
            tab.pendingUrl = null
            tab.url = u
            if (u.startsWith("http")) tab.readerSource = null
            if (u.startsWith("http://")) tab.secure = false
            tab.crashed = false
            tab.translateFrom = null
            tab.translated = false
            if (!tab.isPrivate && u.startsWith("http")) {
                val d = baseDomain(Uri.parse(u).host ?: "")
                if (d.isNotEmpty() && d !in TorusApp.instance.settings.visitedSites) TorusApp.instance.settings.visitedSites += d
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
                // A new window that opened blank and is now going somewhere: check it as a pop-up.
                val opener = tab.opener
                if ((scheme == "http" || scheme == "https") && opener != null && System.currentTimeMillis() < tab.popupWatchUntil) {
                    val r = GeckoResult<AllowOrDeny>()
                    Engine.scope.launch {
                        if (popupBlocked(opener, uri, ad = tab)) { r.complete(AllowOrDeny.DENY); close(tab, remember = false) }
                        else r.complete(AllowOrDeny.ALLOW)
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
            // Tor tabs must register before loading, so they open their own way.
            if (tab.isTor) {
                Engine.scope.launch { create(TabKind.TOR, uri, opener = tab) }
                return null
            }
            // Pop-up ads: Shields checks the new window's address first. Answered quickly; on no
            // answer the window opens.
            val result = GeckoResult<GeckoSession>()
            Engine.scope.launch {
                if (popupBlocked(tab, uri)) { result.complete(null); return@launch }
                // The engine needs an unopened session here and opens it itself, linked to the page
                // that asked for it. Handing back an open one makes the engine close the whole app
                // (this is what happened when an advert opened a new window).
                val t = create(tab.kind, null, select = false, opener = tab, openNow = false)
                if (uri.startsWith("http")) { t.url = uri; t.pendingUrl = uri; t.loading = true }
                // Many pop-up ads open blank and then go to the advert, so keep checking for a while.
                t.popupWatchUntil = System.currentTimeMillis() + POPUP_WATCH_MS
                result.complete(t.session)
                var waited = 0
                while (!t.session.isOpen && waited < 3000) { kotlinx.coroutines.delay(25); waited += 25 }
                if (t !in tabs) return@launch
                if (t.session.isOpen) select(t) else close(t, remember = false)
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

    /**
     * Asks Shields whether a window [opener] is opening at [uri] is a pop-up ad. If it is, shows
     * "Pop-up ad blocked" with "Allow once" and returns true. [ad] is the window already open, if any.
     */
    private suspend fun popupBlocked(opener: BrowserTab, uri: String, ad: BrowserTab? = null): Boolean {
        if (!uri.startsWith("http")) return false
        val answer = Engine.ask("popupCheck", timeoutMs = 1500) {
            put("url", uri); put("opener", opener.url); put("tabId", opener.extTabId)
        } ?: return false
        if (answer.optString("block").isEmpty()) return false
        Log.i("TorusTabs", "pop-up ad blocked")
        Prompts.toast("Pop-up ad blocked", "Allow once") {
            if (opener in tabs) create(opener.kind, uri, opener = opener) else create(ad?.kind ?: opener.kind, uri)
        }
        return true
    }

    private fun handleTorusLink(tab: BrowserTab, uri: String) {
        val u = Uri.parse(uri)
        when (u.host) {
            "http-ok" -> {
                val target = u.getQueryParameter("u") ?: return
                httpAllowed += (Uri.parse(target).host ?: "").removePrefix("www.")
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
        override fun onPageStart(session: GeckoSession, url: String) { tab.loading = true; tab.progress = 5 }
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
            tab.certIssuer = runCatching { info.certificate?.issuerX500Principal?.name?.let { Regex("O=([^,]+)").find(it)?.groupValues?.get(1) } }.getOrNull() ?: ""
        }
        override fun onSessionStateChange(session: GeckoSession, sessionState: GeckoSession.SessionState) {
            if (tab.kind == TabKind.NORMAL) { tab.savedState = sessionState.toString(); saveSoon() }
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
                        if (!s.autoplayBlock || baseDomain(host) in s.autoplayAllowed) PermissionDelegate.ContentPermission.VALUE_ALLOW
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
                r.completeOnce(if (allow) PermissionDelegate.ContentPermission.VALUE_ALLOW else PermissionDelegate.ContentPermission.VALUE_DENY)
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
