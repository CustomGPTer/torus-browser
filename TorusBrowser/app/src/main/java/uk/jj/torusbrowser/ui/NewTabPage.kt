// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.data.HistoryItem
import uk.jj.torusbrowser.data.SearchEngines
import uk.jj.torusbrowser.engine.BrowserTab
import uk.jj.torusbrowser.engine.TabKind
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.engine.Tor
import uk.jj.torusbrowser.news.News
import uk.jj.torusbrowser.ui.theme.Amber
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.TorBrush
import uk.jj.torusbrowser.ui.theme.TorGreen
import uk.jj.torusbrowser.ui.theme.TorPurple

val WallpaperNames = listOf("Aurora", "Nebula", "Dusk", "Deep sea", "Rings", "Plain")

/** Wallpapers are drawn on the phone (no images downloaded). */
fun DrawScope.drawWallpaper(i: Int, t: Float, plain: Color) {
    val w = size.width; val h = size.height
    when (i) {
        0 -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF070A1C), Color(0xFF0C1030), Color(0xFF060814))))
            drawCircle(Brush.radialGradient(listOf(Color(0xFF7C3AED).copy(alpha = 0.55f), Color.Transparent), Offset(w * (0.2f + 0.05f * t), h * 0.25f), w * 0.8f), w * 0.8f, Offset(w * (0.2f + 0.05f * t), h * 0.25f))
            drawCircle(Brush.radialGradient(listOf(Color(0xFF06B6D4).copy(alpha = 0.40f), Color.Transparent), Offset(w * (0.85f - 0.05f * t), h * 0.55f), w * 0.75f), w * 0.75f, Offset(w * (0.85f - 0.05f * t), h * 0.55f))
            drawCircle(Brush.radialGradient(listOf(Color(0xFF4F46E5).copy(alpha = 0.35f), Color.Transparent), Offset(w * 0.4f, h * (0.85f - 0.03f * t)), w * 0.7f), w * 0.7f, Offset(w * 0.4f, h * (0.85f - 0.03f * t)))
        }
        1 -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF12051F), Color(0xFF1B0A35), Color(0xFF0A0614))))
            drawCircle(Brush.radialGradient(listOf(Color(0xFFDB2777).copy(alpha = 0.35f), Color.Transparent), Offset(w * 0.75f, h * 0.2f), w * 0.7f), w * 0.7f, Offset(w * 0.75f, h * 0.2f))
            drawCircle(Brush.radialGradient(listOf(Color(0xFF8B5CF6).copy(alpha = 0.45f), Color.Transparent), Offset(w * 0.25f, h * 0.5f), w * 0.8f), w * 0.8f, Offset(w * 0.25f, h * 0.5f))
            drawCircle(Brush.radialGradient(listOf(Color(0xFF22D3EE).copy(alpha = 0.25f), Color.Transparent), Offset(w * 0.7f, h * 0.85f), w * 0.6f), w * 0.6f, Offset(w * 0.7f, h * 0.85f))
            val r = java.util.Random(11)
            repeat(70) { drawCircle(Color.White.copy(alpha = 0.25f + 0.5f * r.nextFloat() * (0.6f + 0.4f * t)), 0.6f + r.nextFloat() * 1.6f, Offset(r.nextFloat() * w, r.nextFloat() * h)) }
        }
        2 -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF1E1B4B), Color(0xFF6D28D9), Color(0xFFDB2777), Color(0xFFF59E0B))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF0B0A1E).copy(alpha = 0.85f)), startY = h * 0.55f))
            drawCircle(Color(0xFFFDE68A).copy(alpha = 0.55f), w * 0.16f, Offset(w * 0.5f, h * (0.66f + 0.01f * t)))
        }
        3 -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF02101F), Color(0xFF053049), Color(0xFF020A14))))
            drawCircle(Brush.radialGradient(listOf(Color(0xFF0EA5E9).copy(alpha = 0.35f), Color.Transparent), Offset(w * 0.5f, h * 0.15f), w), w, Offset(w * 0.5f, h * 0.15f))
            for (k in 0 until 6) {
                val y = h * (0.45f + k * 0.09f) + 8f * t
                drawLine(Color(0xFF38BDF8).copy(alpha = 0.06f + k * 0.015f), Offset(0f, y), Offset(w, y + 30f), strokeWidth = 2f)
            }
        }
        4 -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF080A18), Color(0xFF0E1230))))
            val c = Offset(w * 0.5f, h * 0.38f)
            for (k in 1..9) drawCircle(Brush.sweepGradient(listOf(Color(0xFF8B5CF6), Color(0xFF22D3EE), Color(0xFF8B5CF6)), c).let { it }, radius = w * 0.09f * k + 4f * t, center = c, alpha = 0.10f + 0.02f * (9 - k), style = Stroke(width = 2.5f))
        }
        else -> drawRect(plain)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NewTabPage(activity: MainActivity, tab: BrowserTab, modifier: Modifier) {
    val s = TorusApp.instance.settings
    val db = TorusApp.instance.db
    // The wallpaper drifts gently into place each time the page opens, then rests (no redrawing while idle).
    val drift = remember(tab.id) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(tab.id) { drift.animateTo(1f, tween(6000, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    val t = drift.value
    var top by remember { mutableStateOf<List<HistoryItem>>(emptyList()) }
    var totals by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    // Read again whenever history changes or is switched off, so deleted pages never linger here.
    LaunchedEffect(tab.id, tab.isHome, Tabs.dataEpoch, db.historyEpoch, s.history) {
        withContext(Dispatchers.IO) {
            top = if (s.history) db.topSites(8) else emptyList()
            totals = db.totals()
        }
    }
    val plain = T.tone.bg
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            when (tab.kind) {
                TabKind.PRIVATE -> {
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF1A0B3D), Color(0xFF0D0820))))
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF7C3AED).copy(alpha = 0.45f), Color.Transparent), Offset(size.width * 0.5f, size.height * 0.3f), size.width), size.width, Offset(size.width * 0.5f, size.height * 0.3f))
                }
                TabKind.TOR -> {
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF130F2E), Color(0xFF0A0A1A))))
                    drawCircle(Brush.radialGradient(listOf(TorPurple.copy(alpha = 0.40f), Color.Transparent), Offset(size.width * 0.3f, size.height * 0.3f), size.width), size.width, Offset(size.width * 0.3f, size.height * 0.3f))
                    drawCircle(Brush.radialGradient(listOf(TorGreen.copy(alpha = 0.18f), Color.Transparent), Offset(size.width * 0.8f, size.height * 0.7f), size.width * 0.8f), size.width * 0.8f, Offset(size.width * 0.8f, size.height * 0.7f))
                }
                else -> drawWallpaper(s.wallpaper, t, plain)
            }
        }
        val ink = if (tab.kind == TabKind.NORMAL && s.wallpaper == 5 && !T.tone.dark) T.tone.ink else Color.White
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                TorusMark(30.dp, glow = 0f)
                Spacer(Modifier.width(8.dp))
                Text(
                    when (tab.kind) { TabKind.PRIVATE -> "Private"; TabKind.TOR -> "Tor"; else -> "Torus" },
                    color = ink, style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.weight(1f))
                if (tab.kind == TabKind.NORMAL) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.12f)).clickable { UiState.go(Screen.Report) }.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Shield, null, tint = ink, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Privacy Report", color = ink, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Spacer(Modifier.height(if (tab.kind == TabKind.NORMAL) 46.dp else 30.dp))
            when (tab.kind) {
                TabKind.PRIVATE -> PrivateIntro()
                TabKind.TOR -> TorIntro()
                else -> {}
            }
            // Search pill
            val eng = SearchEngines.byId(s.searchEngine)
            Row(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp))
                    .background(Color.White.copy(alpha = if (T.tone.dark || tab.kind != TabKind.NORMAL || s.wallpaper != 5) 0.12f else 0.9f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(28.dp))
                    .clickable { UiState.commandText = ""; UiState.command = true }.padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = ink.copy(alpha = 0.8f))
                Spacer(Modifier.width(12.dp))
                Text(
                    if (tab.isTor) "Search through Tor" else "Search privately with ${if (s.searchEngine == "custom") "your engine" else eng.name}",
                    color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (tab.kind == TabKind.NORMAL) {
                if (s.showStatsOnNewTab) {
                    Spacer(Modifier.height(22.dp))
                    val blocked = totals.filterKeys { it != "links" }.values.sum()
                    StatsGlass(ink, blocked, totals["links"] ?: 0)
                }
                if (top.isNotEmpty()) {
                    Spacer(Modifier.height(26.dp))
                    TopSites(top, ink, activity)
                }
                if (s.newsOn) {
                    Spacer(Modifier.height(26.dp))
                    NewsFeed(ink)
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun StatsGlass(ink: Color, blocked: Long, cleaned: Long) {
    Row(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.22f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(24.dp)).clickable { UiState.go(Screen.Report) }.padding(vertical = 18.dp),
    ) {
        Stat(formatCount(blocked), "Ads & trackers\nblocked", ink, Modifier.weight(1f))
        Stat(dataSaved(blocked), "Data\nsaved", ink, Modifier.weight(1f))
        Stat(timeSaved(blocked), "Time\nsaved", ink, Modifier.weight(1f))
    }
}

@Composable
private fun Stat(big: String, small: String, ink: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(big, color = ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(small, color = ink.copy(alpha = 0.65f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopSites(items: List<HistoryItem>, ink: Color, activity: MainActivity) {
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
        for (row in items.chunked(4)) {
            Row(Modifier.fillMaxWidth()) {
                for (it in row) {
                    val host = runCatching { android.net.Uri.parse(it.url).host ?: "" }.getOrDefault("").removePrefix("www.")
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).combinedClickable(
                            onClick = { Tabs.current?.let { t -> Tabs.load(t, it.url) } },
                            onLongClick = { Tabs.create(TabKind.NORMAL, it.url, select = false); uk.jj.torusbrowser.engine.Prompts.toast("Opened in a new tab") },
                        ).padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        SiteTile(host, 52.dp, 16.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(if (host.firstOrNull()?.isDigit() == true) host else host.substringBefore('.').replaceFirstChar { c -> c.uppercase() }, color = ink.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun PrivateIntro() {
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.VisibilityOff, null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("Private tab", color = Color.White, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Nothing you do here is saved on this phone: no history, cookies or site data once you close your private tabs. Shields+ still blocks ads and trackers.\n\nYour internet provider and the sites you visit can still see your address. For that, use a Tor tab.",
            color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(TorBrush).clickable { Tabs.create(TabKind.TOR) }.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { Text("Open a Tor tab", color = Color.White, style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
private fun TorIntro() {
    val st = Tor.state
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val spin = if (st != Tor.State.READY) {
            val anim = rememberInfiniteTransition(label = "tor")
            anim.animateFloat(0f, 360f, infiniteRepeatable(tween(1600, easing = androidx.compose.animation.core.LinearEasing)), label = "spin").value
        } else 0f
        val ready = st == Tor.State.READY
        val sweep by androidx.compose.animation.core.animateFloatAsState(if (ready) 360f else 110f + 2.3f * Tor.progress, tween(700), label = "sweep")
        val start by androidx.compose.animation.core.animateFloatAsState(if (ready) -90f else 0f, tween(700), label = "start")
        Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val inset = 6.dp.toPx()
                drawArc(Color.White.copy(alpha = 0.08f), 0f, 360f, false, topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2), style = Stroke(width = 4.dp.toPx()))
                drawArc(
                    Brush.sweepGradient(listOf(TorPurple, TorGreen, TorPurple)), if (ready) start else spin, sweep,
                    false, topLeft = androidx.compose.ui.geometry.Offset(inset, inset), size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(width = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
            }
            val phase = when { ready -> 2; Tor.progress > 0 -> 1; else -> 0 }
            androidx.compose.animation.Crossfade(phase, label = "torLabel") { ph ->
                when (ph) {
                    2 -> Icon(Icons.Rounded.Check, "Connected", tint = TorGreen, modifier = Modifier.size(34.dp))
                    1 -> Text("${Tor.progress}%", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    else -> Icon(TorOnion, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(30.dp))
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            when (st) { Tor.State.READY -> "Connected through Tor"; Tor.State.ERROR -> "Tor couldn't start"; else -> "Connecting to Tor…" },
            color = Color.White, style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Pages in this tab go through three Tor relays, so sites see a Tor address, not yours, and your provider can't see which sites you visit. It's slower than normal. For the strongest anonymity, use the official Tor Browser.",
            color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        )
        if (st == Tor.State.READY) {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).clickable {
                    Tor.requestNewCircuits()
                }.padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(TorOnion, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Request new circuits", color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        } else if (st == Tor.State.ERROR) {
            Text("Check your connection and open a new Tor tab.", color = Amber, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun NewsFeed(ink: Color) {
    val items = News.items
    LaunchedEffect(Unit) { News.refreshIfOld() }
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = ink.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("NEWS", color = ink.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.4.sp)
            Spacer(Modifier.weight(1f))
            Text("Fetched straight from each publisher", color = ink.copy(alpha = 0.45f), style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(10.dp))
        if (items.isEmpty()) Text(if (News.loading) "Getting headlines…" else "No headlines yet", color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyMedium)
        for (n in items.take(30)) {
            Column(
                Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.24f))
                    .clickable { Tabs.current?.let { Tabs.load(it, n.link) } }.padding(14.dp),
            ) {
                Text(n.source.uppercase(), color = ink.copy(alpha = 0.55f), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
                Spacer(Modifier.height(4.dp))
                Text(n.title, color = ink, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (n.summary.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(n.summary, color = ink.copy(alpha = 0.65f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(6.dp))
                Text(n.age(), color = ink.copy(alpha = 0.45f), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Suppress("unused") private val keep = Arrangement.Center
