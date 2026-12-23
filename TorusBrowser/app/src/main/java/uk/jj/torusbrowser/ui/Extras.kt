// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.torusbrowser.BuildConfig
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.ai.Assistant
import uk.jj.torusbrowser.data.DayStat
import uk.jj.torusbrowser.data.SiteStat
import uk.jj.torusbrowser.engine.AddOns
import uk.jj.torusbrowser.engine.BrowserTab
import uk.jj.torusbrowser.engine.Engine
import uk.jj.torusbrowser.engine.Prompts
import uk.jj.torusbrowser.media.Playlist
import uk.jj.torusbrowser.torus.TorusLinks
import uk.jj.torusbrowser.ui.theme.AccentH
import uk.jj.torusbrowser.ui.theme.Coral
import uk.jj.torusbrowser.ui.theme.Cyan
import uk.jj.torusbrowser.ui.theme.Mint
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.Violet
import java.text.SimpleDateFormat
import java.util.Locale

// ---- Playlist --------------------------------------------------------------------
@Composable
fun PlaylistScreen() {
    LaunchedEffect(Unit) { Playlist.load() }
    val c = Playlist.controller
    Page("Playlist") {
        if (Playlist.items.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                TorusMark(70.dp, glow = 0.2f)
                Spacer(Modifier.height(14.dp))
                Text("Your Playlist is empty", color = T.tone.ink, style = MaterialTheme.typography.titleMedium)
                Text("On a page with audio or video, open the menu and tap Save media. It plays offline, in the background, with the screen off.",
                    color = T.tone.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            }
        } else {
            if (c != null && c.mediaItemCount > 0) {
                Row(Modifier.padding(14.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(AccentH).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.MusicNote, null, tint = Color.White)
                    Spacer(Modifier.width(10.dp))
                    Text(c.mediaMetadata.title?.toString() ?: "Playing", color = Color.White, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (c.isPlaying) "Pause" else "Play", color = Color.White, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f)).clickable { if (c.isPlaying) c.pause() else c.play() }.padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
            Group(Modifier.padding(top = 6.dp)) {
                for (it in Playlist.items) {
                    val pct = Playlist.progress[it.id]
                    Row(Modifier.fillMaxWidth().clickable(enabled = it.file.isNotBlank()) { Playlist.play(it) }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(if (it.kind == "audio") Icons.Rounded.MusicNote else Icons.Rounded.Videocam, if (it.kind == "audio") Cyan else Violet)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(it.title, color = T.tone.ink, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(if (pct != null) "Saving… $pct%" else formatBytes(it.size) + " · " + (Uri.parse(it.page).host ?: ""), color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
                            if (pct != null) LinearProgressIndicator(progress = { pct / 100f }, color = Violet, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                        IconButton(onClick = { Playlist.remove(it) }) { Icon(Icons.Rounded.Delete, "Delete", tint = T.tone.faint) }
                    }
                }
            }
        }
        Note("Saved media stays inside Torus Browser. Only save things you have the right to keep.")
    }
}

// ---- Add-ons ------------------------------------------------------------------------
@Composable
fun AddOnsScreen(activity: MainActivity) {
    LaunchedEffect(Unit) { AddOns.refresh() }
    Page("Add-ons") {
        if (AddOns.installed.isNotEmpty()) {
            SectionTitle("Installed")
            Group {
                for (e in AddOns.installed) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBubble(Icons.Rounded.Extension, Violet)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.metaData.name ?: e.id, color = T.tone.ink, style = MaterialTheme.typography.bodyLarge)
                                Text("Version ${e.metaData.version}", color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(e.metaData.enabled, { AddOns.setEnabled(e, it) }, colors = SwitchDefaults.colors(checkedTrackColor = Violet))
                        }
                        Row(Modifier.padding(start = 48.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            e.metaData.optionsPageUrl?.let { u -> SmallButton("Options") { activity.openInApp(u) } }
                            SmallButton(if (e.metaData.allowedInPrivateBrowsing) "Private tabs: on" else "Private tabs: off") { AddOns.setPrivate(e, !e.metaData.allowedInPrivateBrowsing) }
                            SmallButton("Remove", Coral) { AddOns.remove(e) }
                        }
                    }
                    Divider()
                }
            }
        }
        SectionTitle("Recommended")
        Group {
            for (r in AddOns.recommended) {
                val has = AddOns.installed.any { (it.metaData.name ?: "").equals(r.name, true) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.Rounded.Extension, Cyan)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.name, color = T.tone.ink, style = MaterialTheme.typography.bodyLarge)
                        Text(r.blurb, color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.width(8.dp))
                    when {
                        has -> Text("Added", color = Mint, style = MaterialTheme.typography.labelLarge)
                        AddOns.busy == r.slug -> CircularProgressIndicator(Modifier.size(22.dp), color = Violet, strokeWidth = 2.dp)
                        else -> SmallButton("Add") { AddOns.install(r.slug) }
                    }
                }
                Divider()
            }
        }
        Spacer(Modifier.height(10.dp))
        Group { SettingLink(Icons.Rounded.Storefront, "Find more add-ons", "addons.mozilla.org") { activity.openInApp("https://addons.mozilla.org/android/") } }
        Note("Add-ons come from Mozilla's add-on site and aren't checked by Torus. Each one asks for its permissions before it's added. Shields+ already blocks ads and trackers, so you don't need another blocker.")
    }
}

@Composable
private fun SmallButton(text: String, color: Color = Violet, onClick: () -> Unit) {
    Text(text, color = color, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp))
}

// ---- Privacy Report -----------------------------------------------------------------
@Composable
fun PrivacyReport(activity: MainActivity) {
    val db = TorusApp.instance.db
    var totals by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var days by remember { mutableStateOf<List<DayStat>>(emptyList()) }
    var sites by remember { mutableStateOf<List<SiteStat>>(emptyList()) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(tick) {
        withContext(Dispatchers.IO) { totals = db.totals(); days = db.days(7); sites = db.topSitesProtected(8) }
    }
    val blocked = totals.filterKeys { it != "links" }.values.sum()
    val since = TorusApp.instance.settings.firstRun
    Page("Privacy Report", action = { IconButton(onClick = { db.clearStats(); tick++; Prompts.toast("Report reset") }) { Icon(Icons.Rounded.Delete, "Reset", tint = T.tone.ink) } }) {
        Column(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Color(0xFF2A1B6B), Color(0xFF0E3A52)))).padding(22.dp)) {
            Text("Since " + SimpleDateFormat("d MMMM yyyy", Locale.UK).format(java.util.Date(since)), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Text(formatCount(blocked), color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Bold)
            Text("ads, trackers and threats stopped", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
            Row {
                Column(Modifier.weight(1f)) { Text(dataSaved(blocked), color = Color.White, style = MaterialTheme.typography.titleLarge); Text("data saved", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall) }
                Column(Modifier.weight(1f)) { Text(timeSaved(blocked), color = Color.White, style = MaterialTheme.typography.titleLarge); Text("time saved", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall) }
                Column(Modifier.weight(1f)) { Text(formatCount(totals["links"] ?: 0), color = Color.White, style = MaterialTheme.typography.titleLarge); Text("links cleaned", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall) }
            }
        }
        SectionTitle("Last 7 days")
        Card(Modifier.padding(horizontal = 14.dp).fillMaxWidth()) { WeekChart(days) }
        SectionTitle("What was stopped")
        Group {
            for (k in listOf("ads", "trackers", "cookies", "annoyances", "malware")) {
                val n = totals[k] ?: 0
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(KindColours[k] ?: Violet))
                    Spacer(Modifier.width(12.dp))
                    Text(KindNames[k] ?: k, color = T.tone.ink, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(formatCount(n), color = T.tone.ink, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        if (sites.isNotEmpty()) {
            SectionTitle("Sites with the most trackers")
            Group {
                val max = sites.maxOf { it.n }.coerceAtLeast(1)
                for (st in sites) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SiteTile(st.site, 32.dp, 10.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(st.site, color = T.tone.ink, style = MaterialTheme.typography.bodyMedium)
                        Box(Modifier.padding(top = 4.dp).fillMaxWidth(st.n.toFloat() / max).height(5.dp).clip(RoundedCornerShape(3.dp)).background(AccentH))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(formatCount(st.n), color = T.tone.muted, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Note("This report is worked out and kept only on this phone. Private and Tor tabs aren't counted. Data and time saved are estimates (about 25 KB and 50 ms per blocked item).")
    }
}

@Composable
private fun WeekChart(days: List<DayStat>) {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.UK)
    val label = SimpleDateFormat("EEE", Locale.UK)
    val keys = (6 downTo 0).map { fmt.format(java.util.Date(System.currentTimeMillis() - it * 86_400_000L)) }
    val per = keys.map { d -> days.filter { it.day == d && it.kind != "links" }.sumOf { it.n } }
    val max = (per.maxOrNull() ?: 0).coerceAtLeast(1)
    val track = T.tone.surface2
    Column {
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val bw = size.width / 7f
            per.forEachIndexed { i, n ->
                val h = (size.height - 8f) * n / max
                drawRoundRect(track, Offset(i * bw + bw * 0.22f, 0f), Size(bw * 0.56f, size.height), CornerRadius(14f))
                if (n > 0) drawRoundRect(Brush.verticalGradient(listOf(Cyan, Violet)), Offset(i * bw + bw * 0.22f, size.height - h), Size(bw * 0.56f, h), CornerRadius(14f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            keys.forEachIndexed { i, d ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label.format(fmt.parse(d)!!), color = T.tone.muted, style = MaterialTheme.typography.labelSmall)
                    Text(formatCount(per[i]), color = T.tone.ink, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

// ---- About and licences ----------------------------------------------------------------
@Composable
fun AboutScreen(activity: MainActivity) {
    val s = TorusApp.instance.settings
    val ctx = LocalContext.current
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Page("About") {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TorusMark(110.dp)
            Spacer(Modifier.height(12.dp))
            Text("Torus Browser", color = T.tone.ink, style = MaterialTheme.typography.headlineMedium)
            Text("Version ${BuildConfig.VERSION_NAME}", color = T.tone.muted, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Text(TorusLinks.DEVELOPER, color = T.tone.muted, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Text("Private by design. No account, no adverts, no tracking, no data sent to us.", color = T.tone.muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(TorusLinks.CREDIT, color = T.tone.muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        Group {
            val latest = s.latestVersion
            val newer = latest.isNotBlank() && newerThan(latest, BuildConfig.VERSION_NAME)
            SettingLink(Icons.Rounded.SystemUpdate, if (newer) "Update available: $latest" else if (checking) "Checking…" else "Check for updates", if (newer) "Opens the Torus Browser page" else "Reads torusapps.com's signed app list") {
                if (newer) { activity.openInApp(TorusLinks.PAGE); return@SettingLink }
                checking = true
                scope.launch {
                    val v = TorusLinks.latestVersion()
                    checking = false
                    if (v == null) Prompts.toast("Couldn't reach torusapps.com")
                    else { s.latestVersion = v; if (newerThan(v, BuildConfig.VERSION_NAME)) Prompts.toast("Version $v is available", "Get it") { activity.openInApp(TorusLinks.PAGE) } else Prompts.toast("You have the latest version") }
                }
            }
            Divider()
            SettingLink(Icons.Rounded.Language, "Torus Browser website", "torusapps.com/torus-browser") { activity.openInApp(TorusLinks.PAGE) }
            Divider()
            SettingLink(Icons.Rounded.Storefront, "More apps", "torusapps.com", tint = Cyan) { activity.openInApp(TorusLinks.HOME) }
            Divider()
            SettingLink(Icons.Rounded.Policy, "Privacy policy", tint = Mint) { activity.openInApp(TorusLinks.PRIVACY) }
            Divider()
            SettingLink(Icons.Rounded.Email, "Contact", TorusLinks.EMAIL, tint = Violet) {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${TorusLinks.EMAIL}")).putExtra(Intent.EXTRA_SUBJECT, "Torus Browser ${BuildConfig.VERSION_NAME}")) }
            }
            Divider()
            SettingLink(Icons.Rounded.Code, "Open source (GPL-3.0)", "View source and licence", tint = Cyan) { activity.openInApp(TorusLinks.SOURCE) }
            if (uk.jj.torusbrowser.data.CrashNote.peek(LocalContext.current) != null) {
                Divider()
                SettingLink(Icons.Rounded.Code, "Last unexpected close", "A short note kept on this phone. See, copy or delete it", tint = Coral) { UiState.crashNote = true }
            }
            Divider()
            SettingLink(Icons.Rounded.Gavel, "Open-source licences", tint = Coral) { UiState.go(Screen.Licences) }
        }
        Note("Web engine: GeckoView ${org.mozilla.geckoview.BuildConfig.MOZ_APP_VERSION} by Mozilla. Shields+ rules: ${formatCount(Engine.rules.toLong())}.")
    }
}

@Composable
fun LicencesScreen() {
    Page("Open-source licences") {
        val items = listOf(
            "GeckoView (Mozilla)" to "Mozilla Public License 2.0. Source: hg.mozilla.org/mozilla-central",
            "Tor and tor-android (The Tor Project, Guardian Project)" to "3-clause BSD licence",
            "Readability.js (Mozilla, Arc90)" to "Apache License 2.0",
            "EasyList, EasyPrivacy, EasyList Cookie List, Fanboy's Annoyance List" to "GPL v3 / Creative Commons BY-SA 3.0, the EasyList authors (easylist.to)",
            "URLhaus and phishing domain lists (malware-filter by curbengh)" to "CC0 / MIT",
            "Peter Lowe's ad and tracking server list" to "pgl.yoyo.org (downloaded by the browser, not bundled)",
            "Public Suffix List (Mozilla)" to "Mozilla Public License 2.0",
            "MediaPipe LLM Inference (Google)" to "Apache License 2.0",
            "Qwen 2.5 models (Alibaba), downloaded only if you choose" to "Apache License 2.0",
            "AndroidX, Jetpack Compose, Media3 (Google)" to "Apache License 2.0",
            "Kotlin and kotlinx.coroutines (JetBrains)" to "Apache License 2.0",
        )
        Group {
            for ((n, l) in items) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(n, color = T.tone.ink, style = MaterialTheme.typography.bodyLarge)
                    Text(l, color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
                }
                Divider()
            }
        }
    }
}

// ---- Assistant ---------------------------------------------------------------------------
@Composable
fun AssistantScreen(activity: MainActivity) {
    val installed = Assistant.installed()
    Page("Assistant") {
        Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(AccentH), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text("An AI that never leaves your phone", color = T.tone.ink, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text("Summarise pages and ask questions about them. The model runs on the phone itself, so nothing you ask, and no page you ask about, is sent anywhere.",
                color = T.tone.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        }
        SectionTitle("Model")
        Group {
            for (m in Assistant.models) {
                val dl = Assistant.downloading == m.id
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.name, color = T.tone.ink, style = MaterialTheme.typography.titleMedium)
                            Text(m.blurb, color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
                        }
                        when {
                            installed?.id == m.id -> Text("Ready", color = Mint, style = MaterialTheme.typography.labelLarge)
                            dl -> SmallButton("Cancel", Coral) { Assistant.cancelDownload() }
                            Assistant.downloading == null -> SmallButton("Download") {
                                Assistant.download(m) { ok -> Prompts.toast(if (ok) "Assistant ready" else "Download didn't finish. Try again on Wi-Fi.") }
                            }
                        }
                    }
                    if (dl) {
                        LinearProgressIndicator(progress = { Assistant.progress }, color = Violet, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                        Text("${(Assistant.progress * 100).toInt()}% of ${formatBytes(m.size)}", color = T.tone.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                Divider()
            }
            if (installed != null) SettingLink(Icons.Rounded.Delete, "Delete the model", "Frees ${formatBytes(installed.size)}", tint = Coral) { Assistant.delete(); Prompts.toast("Assistant model deleted") }
        }
        Note("The model is downloaded once, straight from Hugging Face, and checked against its published fingerprint. Use Wi-Fi: it's large. Answers can be wrong; check anything important.")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantSheet(activity: MainActivity, tab: BrowserTab) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var q by remember { mutableStateOf("") }
    var pageText by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val ready = Assistant.installed() != null
    LaunchedEffect(tab.url) {
        if (ready && !tab.isHome && tab.extTabId >= 0) {
            val r = Engine.ask("reader", 8000) { put("tabId", tab.extTabId) }
            pageText = if (r != null && r.optBoolean("ok")) r.optString("text") else
                Engine.ask("text") { put("tabId", tab.extTabId) }?.optJSONObject("text")?.optString("text").orEmpty()
        }
    }
    // The conversation belongs to this tab: another tab (or kind of tab) starts a new one.
    LaunchedEffect(tab.id) { Assistant.useTab(tab) }
    fun send(text: String) { if (text.isBlank() || Assistant.busy) return; Assistant.useTab(tab); Assistant.ask(text, tab.title, pageText); q = "" }
    ModalBottomSheet(onDismissRequest = { UiState.assistantSheet = false }, sheetState = sheet, containerColor = T.tone.surface) {
        Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(AccentH), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Assistant", color = T.tone.ink, style = MaterialTheme.typography.titleMedium)
                    Text("Runs on this phone · nothing is sent", color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { UiState.assistantSheet = false; UiState.go(Screen.Assistant) }) { Icon(Icons.Rounded.Settings, "Assistant settings", tint = T.tone.muted) }
            }
            if (!ready) {
                Text("Download a model first. It's free and runs entirely on the phone.", color = T.tone.muted, modifier = Modifier.padding(vertical = 16.dp))
                GradientButton("Set up the Assistant", Modifier.fillMaxWidth()) { UiState.assistantSheet = false; UiState.go(Screen.Assistant) }
                Spacer(Modifier.height(16.dp))
                return@Column
            }
            Column(Modifier.heightIn(min = 120.dp, max = 420.dp).verticalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
                if (Assistant.chat.isEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!tab.isHome) SmallButton("Summarise this page") { send("Summarise this page in 5 short bullet points.") }
                    if (!tab.isHome) SmallButton("Key facts") { send("What are the key facts on this page?") }
                }
                for (t in Assistant.chat) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = if (t.user) Alignment.CenterEnd else Alignment.CenterStart) {
                        Text(
                            t.text.ifBlank { "…" }, color = if (t.user) Color.White else T.tone.ink, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(18.dp))
                                .background(if (t.user) AccentH else Brush.linearGradient(listOf(T.tone.surface2, T.tone.surface2))).padding(12.dp),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(24.dp)).background(T.tone.surface2).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    q, { q = it }, modifier = Modifier.weight(1f).padding(vertical = 14.dp), textStyle = MaterialTheme.typography.bodyLarge.copy(color = T.tone.ink),
                    cursorBrush = SolidColor(Violet), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send(q) }),
                    decorationBox = { inner -> Box { if (q.isEmpty()) Text(if (tab.isHome) "Ask anything" else "Ask about this page", color = T.tone.faint); inner() } },
                )
                IconButton(onClick = { send(q) }, enabled = !Assistant.busy) {
                    if (Assistant.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Violet)
                    else Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = Violet)
                }
            }
        }
    }
    @Suppress("UNUSED_VARIABLE") val unused = scope to Icons.Rounded.Summarize
}
