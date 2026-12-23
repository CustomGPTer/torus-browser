// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.data.SearchEngines
import uk.jj.torusbrowser.engine.TabKind
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.Violet
import java.net.HttpURLConnection
import java.net.URL

private data class Sugg(val icon: ImageVector, val title: String, val sub: String, val action: () -> Unit, val fill: String? = null)

/** Commands you can type in the bar. */
private data class Cmd(val words: List<String>, val title: String, val run: () -> Unit)

private fun commands(activity: MainActivity): List<Cmd> {
    val tab = { Tabs.current }
    return listOf(
        Cmd(listOf("private", "incognito"), "New private tab") { Tabs.create(TabKind.PRIVATE) },
        Cmd(listOf("tor", "onion"), "New Tor tab") { Tabs.create(TabKind.TOR) },
        Cmd(listOf("new tab"), "New tab") { Tabs.create(TabKind.NORMAL) },
        Cmd(listOf("burn", "wipe", "clear everything", "panic"), "Burn: close all tabs and wipe everything") { UiState.askBurn() },
        Cmd(listOf("settings", "options", "preferences"), "Settings") { UiState.go(Screen.Settings) },
        Cmd(listOf("shields", "ad block", "adblock", "trackers"), "Shields+ settings") { UiState.go(Screen.SettingsShields) },
        Cmd(listOf("bookmarks", "favourites", "favorites"), "Bookmarks") { UiState.go(Screen.Bookmarks) },
        Cmd(listOf("history"), "History") { UiState.go(Screen.History) },
        Cmd(listOf("downloads"), "Downloads") { UiState.go(Screen.Downloads) },
        Cmd(listOf("passwords", "logins"), "Passwords") { UiState.go(Screen.Passwords) },
        Cmd(listOf("playlist", "offline", "videos"), "Playlist") { UiState.go(Screen.Playlist) },
        Cmd(listOf("add-ons", "addons", "extensions"), "Add-ons") { UiState.go(Screen.AddOns) },
        Cmd(listOf("report", "privacy report", "stats"), "Privacy Report") { UiState.go(Screen.Report) },
        Cmd(listOf("reader", "read"), "Reader view") { tab()?.let { t -> uk.jj.torusbrowser.engine.Reader.open(t) { ok -> if (!ok) uk.jj.torusbrowser.engine.Prompts.toast("No article on this page") } } },
        Cmd(listOf("read aloud", "listen", "speak"), "Read this page aloud") { tab()?.let { uk.jj.torusbrowser.engine.Reader.speak(it, null) } },
        Cmd(listOf("find", "search page"), "Find in page") { UiState.find = true },
        Cmd(listOf("desktop"), "Desktop site") { tab()?.let { Tabs.setDesktop(it, !it.desktop) } },
        Cmd(listOf("new identity", "new tor", "new circuits"), "Request new Tor circuits") { uk.jj.torusbrowser.engine.Tor.requestNewCircuits() },
        Cmd(listOf("assistant", "ai", "summarise", "summarize"), "Assistant") { UiState.assistantSheet = true },
        Cmd(listOf("default browser"), "Make Torus Browser your default browser") { activity.makeDefaultBrowser() },
    )
}

@Composable
fun CommandBar(activity: MainActivity) {
    val s = TorusApp.instance.settings
    val db = TorusApp.instance.db
    val tab = Tabs.current
    val ctx = LocalContext.current
    val start = if (tab == null || tab.isHome) "" else if (tab.isInternal) "" else tab.url
    var field by remember { mutableStateOf(TextFieldValue(UiState.commandText.ifEmpty { start }, TextRange(0, UiState.commandText.ifEmpty { start }.length))) }
    var suggestions by remember { mutableStateOf<List<Sugg>>(emptyList()) }
    var remote by remember { mutableStateOf<List<String>>(emptyList()) }
    val fr = remember { FocusRequester() }
    val bottom = s.barBottom
    LaunchedEffect(Unit) { delay(60); runCatching { fr.requestFocus() } }

    fun go(input: String, kind: TabKind? = null) {
        UiState.command = false
        val k = kind ?: tab?.kind ?: TabKind.NORMAL
        val t = tab
        if (t != null && t.kind == k) Tabs.load(t, input) else Tabs.create(k, SearchEngines.toUrl(s, input))
    }

    val q = field.text.trim()
    LaunchedEffect(q) {
        delay(80)
        val out = ArrayList<Sugg>()
        val unchanged = start.isNotEmpty() && q == start.trim()
        if (unchanged && tab != null) {
            // The bar still holds this page's own address: offer the page itself, not a search for its address.
            out += Sugg(Icons.Rounded.ContentCopy, tab.title.ifBlank { tab.host }, "This page · tap to copy its link", {
                UiState.command = false
                val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Link", uk.jj.torusbrowser.engine.Cleaner.clean(tab.url)))
                uk.jj.torusbrowser.engine.Prompts.toast("Link copied, with tracking codes removed")
            })
        } else if (q.isNotEmpty()) {
            val url = SearchEngines.toUrl(s, q)
            val isUrl = !url.startsWith(SearchEngines.searchUrl(s, "").substringBefore("?"))
            if (isUrl) out += Sugg(Icons.Rounded.Language, q, "Go to this address", { go(q) })
            out += Sugg(Icons.Rounded.Search, q, "Search with ${if (s.searchEngine == "custom") "your engine" else SearchEngines.byId(s.searchEngine).name}", { go(SearchEngines.searchUrl(s, q)) })
            val lq = q.lowercase()
            for (c in commands(activity)) if (c.words.any { it.startsWith(lq) || lq.startsWith(it) && lq.length <= it.length + 2 } && lq.length >= 3) {
                out += Sugg(Icons.Rounded.Terminal, c.title, "Command", { UiState.command = false; c.run() })
            }
            for (t in Tabs.tabs) if (t !== tab && (t.title.contains(q, true) || t.url.contains(q, true)) && t.kind == (tab?.kind ?: TabKind.NORMAL)) {
                out += Sugg(Icons.Rounded.Tab, t.title.ifBlank { t.host }, "Switch to this tab", { UiState.command = false; Tabs.select(t) })
            }
            if (tab?.isPrivate != true) {
                val bm = withContext(Dispatchers.IO) { db.bookmarks().filter { it.title.contains(q, true) || it.url.contains(q, true) }.take(4) }
                for (b in bm) out += Sugg(Icons.Rounded.Bookmark, b.title.ifBlank { b.url }, b.url, { go(b.url) }, b.url)
                if (s.history) {
                    val hs = withContext(Dispatchers.IO) { db.history(q, 8) }
                    for (h in hs) if (out.none { it.sub == h.url }) out += Sugg(Icons.Rounded.History, h.title.ifBlank { h.url }, h.url, { go(h.url) }, h.url)
                }
            }
        }
        suggestions = out
        // Search suggestions are off by default: when on, each letter you type goes to your search engine.
        // Never for a custom engine (it has no suggestion address) or while "Only browse with a VPN" is holding traffic.
        remote = if (q.length >= 2 && s.searchSuggestions && tab?.isPrivate != true && !q.contains("://") && s.searchEngine != "custom" && !uk.jj.torusbrowser.engine.NetWatch.mustHold())
            withContext(Dispatchers.IO) { fetchSuggestions(s.searchEngine, q) } else emptyList()
    }

    Box(Modifier.fillMaxSize().background(T.tone.bg.copy(alpha = 0.97f))) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars).imePadding()) {
            if (!bottom) InputRow(field, { field = it }, fr, tab?.kind, { go(field.text) }) { UiState.command = false }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = bottom) {
                item {
                    // Search once with another engine
                    if (q.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (e in SearchEngines.all.filter { it.id != s.searchEngine }) {
                            Row(
                                Modifier.clip(RoundedCornerShape(50)).background(T.tone.surface2).clickable { go(e.search.replace("%s", android.net.Uri.encode(q))) }.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(e.color))
                                Spacer(Modifier.width(6.dp))
                                Text(e.name, color = T.tone.ink, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                items(remote) { r -> SuggRow(Sugg(Icons.Rounded.Search, r, "Suggested by your search engine", { go(SearchEngines.searchUrl(s, r)) }, r)) { field = TextFieldValue(it, TextRange(it.length)) } }
                items(suggestions) { sg -> SuggRow(sg) { field = TextFieldValue(it, TextRange(it.length)) } }
                if (q.isEmpty()) item {
                    Column(Modifier.padding(16.dp)) {
                        Text("Quick actions", color = T.tone.muted, style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            QuickChip("Paste") {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val text = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                                if (text.isNotBlank()) field = TextFieldValue(text, TextRange(text.length))
                            }
                            QuickChip("Private tab") { UiState.command = false; Tabs.create(TabKind.PRIVATE) }
                            QuickChip("Tor tab") { UiState.command = false; Tabs.create(TabKind.TOR) }
                            QuickChip("Bookmarks") { UiState.command = false; UiState.go(Screen.Bookmarks) }
                            QuickChip("History") { UiState.command = false; UiState.go(Screen.History) }
                            QuickChip("Burn") { UiState.command = false; UiState.askBurn() }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Tip: type a command such as \"private\", \"reader\", \"desktop\" or \"burn\".", color = T.tone.faint, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (bottom) InputRow(field, { field = it }, fr, tab?.kind, { go(field.text) }) { UiState.command = false }
        }
    }
}

@Composable
private fun QuickChip(text: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(T.tone.surface2).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (text == "Paste") { Icon(Icons.Rounded.ContentPaste, null, tint = T.tone.muted, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = T.tone.ink, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SuggRow(sg: Sugg, fill: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = sg.action).padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(T.tone.surface2), contentAlignment = Alignment.Center) {
            Icon(sg.icon, null, tint = T.tone.muted, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(sg.title, color = T.tone.ink, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sg.sub, color = T.tone.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (sg.fill != null) IconButton(onClick = { fill(sg.fill) }) { Icon(Icons.AutoMirrored.Rounded.CallMade, "Use", tint = T.tone.faint, modifier = Modifier.size(18.dp)) }
    }
}

@Composable
private fun InputRow(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, fr: FocusRequester, kind: TabKind?, onGo: () -> Unit, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(T.tone.surface).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close", tint = T.tone.ink) }
        Row(
            Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(16.dp)).background(T.tone.surface2).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IncognitoKeyboard(kind == TabKind.PRIVATE || kind == TabKind.TOR) { BasicTextField(
                value, onChange, singleLine = true, modifier = Modifier.weight(1f).focusRequester(fr),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = T.tone.ink), cursorBrush = SolidColor(Violet),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { onGo() }),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.text.isEmpty()) Text(
                            when (kind) { TabKind.TOR -> "Search or type address (Tor)"; TabKind.PRIVATE -> "Search or type address (private)"; else -> "Search or type address" },
                            color = T.tone.faint, style = MaterialTheme.typography.bodyLarge,
                        )
                        inner()
                    }
                },
            ) }
            if (value.text.isNotEmpty()) Icon(
                Icons.Rounded.Close, "Clear", tint = T.tone.muted,
                modifier = Modifier.size(20.dp).clip(CircleShape).clickable { onChange(TextFieldValue("")) },
            )
        }
    }
}

private fun fetchSuggestions(engine: String, q: String): List<String> = runCatching {
    val e = SearchEngines.find(engine) ?: return@runCatching emptyList<String>()
    val tmpl = e.suggest ?: return@runCatching emptyList<String>()
    val c = URL(tmpl.replace("%s", android.net.Uri.encode(q))).openConnection() as HttpURLConnection
    c.connectTimeout = 3000; c.readTimeout = 3000
    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
    val body = c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
    c.disconnect()
    val arr = JSONArray(body)
    val list = if (arr.length() > 1 && arr.opt(1) is JSONArray) arr.getJSONArray(1) else arr
    (0 until minOf(list.length(), 5)).mapNotNull { i ->
        val o = list.opt(i)
        when (o) { is String -> o; is org.json.JSONObject -> o.optString("phrase").ifEmpty { null }; else -> null }
    }
}.getOrDefault(emptyList())

@Suppress("unused") private val keepColor = Color.Unspecified


/** Asks the keyboard not to learn or remember what is typed (private and Tor tabs). */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun IncognitoKeyboard(on: Boolean, content: @Composable () -> Unit) {
    if (!on) { content(); return }
    androidx.compose.ui.platform.InterceptPlatformTextInput(
        interceptor = { request, next ->
            next.startInputMethod(object : androidx.compose.ui.platform.PlatformTextInputMethodRequest {
                override fun createInputConnection(outAttributes: android.view.inputmethod.EditorInfo): android.view.inputmethod.InputConnection {
                    val ic = request.createInputConnection(outAttributes)
                    outAttributes.imeOptions = outAttributes.imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    return ic
                }
            })
        },
    ) { content() }
}
