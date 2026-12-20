// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uk.jj.torusbrowser.engine.BrowserTab
import uk.jj.torusbrowser.engine.Prompts
import uk.jj.torusbrowser.engine.TabKind
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.ui.theme.AccentH
import uk.jj.torusbrowser.ui.theme.Coral
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.TorBrush
import uk.jj.torusbrowser.ui.theme.Violet
import kotlin.math.abs
import kotlinx.coroutines.launch

val GroupColours = listOf(Color(0xFF8B5CF6), Color(0xFF22D3EE), Color(0xFF34D399), Color(0xFFFDB022), Color(0xFFF97066), Color(0xFFEC4899))

fun groupColour(name: String): Color = GroupColours[abs(name.hashCode()) % GroupColours.size]

/** All tabs as a grid, split into normal, private and Tor, with colour-coded groups. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TabsScreen(activity: MainActivity) {
    val kind = UiState.tabsKind
    var group by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var grouping by remember { mutableStateOf<BrowserTab?>(null) }
    val list = Tabs.tabs.filter { it.kind == kind && (group == null || it.group == group) }
    val groups = Tabs.tabs.filter { it.kind == kind }.map { it.group }.filter { it.isNotBlank() }.distinct()
    val cols = if (LocalConfiguration.current.screenWidthDp >= 600) 4 else 2

    Box(Modifier.fillMaxSize().background(T.tone.bg)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { UiState.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = T.tone.ink) }
                // Normal / Private / Tor switch
                Row(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(50)).background(T.tone.surface2).padding(4.dp),
                ) {
                    for (k in TabKind.entries) {
                        val sel = k == kind
                        Box(
                            Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(50))
                                .background(if (sel) (if (k == TabKind.TOR) TorBrush else AccentH) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                                .clickable { UiState.tabsKind = k; group = null },
                            contentAlignment = Alignment.Center,
                        ) {
                            val n = Tabs.count(k)
                            Text(
                                when (k) { TabKind.NORMAL -> "Tabs"; TabKind.PRIVATE -> "Private"; TabKind.TOR -> "Tor" } + if (n > 0) " $n" else "",
                                color = if (sel) Color.White else T.tone.muted, style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.DeleteSweep, "Close tabs", tint = T.tone.ink) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Close all ${label(kind)} tabs") }, onClick = {
                            menu = false
                            val n = Tabs.count(kind)
                            Tabs.closeAll(kind)
                            Prompts.toast(if (n == 1) "Closed 1 tab" else "Closed $n tabs")
                            if (Tabs.tabs.none { it.kind == kind } && kind == TabKind.NORMAL) Tabs.create(TabKind.NORMAL)
                            if (Tabs.tabs.isEmpty()) Tabs.create(TabKind.NORMAL)
                            UiState.home()
                        })
                        DropdownMenuItem({ Text("Close tabs older than a day") }, onClick = {
                            menu = false
                            val old = Tabs.tabs.filter { it.kind == kind && System.currentTimeMillis() - it.lastUsed > 86_400_000L && it !== Tabs.current }
                            old.forEach { Tabs.close(it, remember = false) }
                            Prompts.toast(when (old.size) { 0 -> "No tabs older than a day"; 1 -> "Closed 1 tab"; else -> "Closed ${old.size} tabs" })
                        })
                    }
                }
            }
            if (groups.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("All", group == null) { group = null }
                    for (g in groups) Chip(g, group == g, groupColour(g)) { group = if (group == g) null else g }
                }
            }
            if (list.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                        TorusMark(72.dp, shield = 0.5f, glow = 0.3f)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            when (kind) { TabKind.PRIVATE -> "No private tabs"; TabKind.TOR -> "No Tor tabs"; else -> "No tabs" },
                            color = T.tone.ink, style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            when (kind) {
                                TabKind.PRIVATE -> "Private tabs leave nothing on this phone when you close them."
                                TabKind.TOR -> "Tor tabs hide your address from the sites you visit."
                                else -> "Open a tab to start browsing."
                            },
                            color = T.tone.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    GridCells.Fixed(cols), Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 110.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(list, key = { it.id }) { t ->
                        TabCard(t, t === Tabs.current, Modifier.animateItem(), onOpen = { Tabs.select(t); UiState.home() }, onClose = {
                            Tabs.close(t)
                            if (Tabs.tabs.isEmpty()) Tabs.create(TabKind.NORMAL, select = true)
                            if (t.kind == TabKind.NORMAL && t.url.startsWith("http")) Prompts.toast("Tab closed", "Undo") { Tabs.reopenClosed() }
                        }, onLong = { grouping = t })
                    }
                }
            }
        }
        // New tab button
        Box(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 22.dp)) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (kind == TabKind.TOR) TorBrush else AccentH)
                    .clickable { Tabs.create(kind); UiState.home(); if (kind != TabKind.TOR) UiState.command = true }
                    .padding(horizontal = 26.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Add, null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("New ${label(kind)} tab".replace("  ", " "), color = Color.White, style = MaterialTheme.typography.titleMedium)
            }
        }
        grouping?.let { t -> GroupDialog(t, groups) { grouping = null } }
    }
}

private fun label(k: TabKind) = when (k) { TabKind.NORMAL -> ""; TabKind.PRIVATE -> "private"; TabKind.TOR -> "Tor" }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabCard(t: BrowserTab, current: Boolean, modifier: Modifier, onOpen: () -> Unit, onClose: () -> Unit, onLong: () -> Unit) {
    // Swipe a card away to close it; let go early and it springs back.
    val dxAnim = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Column(
        modifier
            .graphicsLayer { translationX = dxAnim.value; alpha = 1f - (abs(dxAnim.value) / 600f).coerceAtMost(0.8f); rotationZ = dxAnim.value / 60f }
            .pointerInput(t.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            val v = dxAnim.value
                            if (abs(v) > 220f) { dxAnim.animateTo(if (v > 0) 1400f else -1400f, androidx.compose.animation.core.tween(180)); onClose() }
                            else dxAnim.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 600f))
                        }
                    },
                    onDragCancel = { scope.launch { dxAnim.animateTo(0f) } },
                ) { c, d -> c.consume(); scope.launch { dxAnim.snapTo(dxAnim.value + d) } }
            }
            .clip(RoundedCornerShape(20.dp))
            .background(T.tone.surface)
            .border(if (current) 2.dp else 1.dp, if (current) Violet else T.tone.outline.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
            .combinedClickable(onClick = onOpen, onLongClick = onLong)
            .animateContentSize(),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (t.group.isNotBlank()) { Box(Modifier.size(8.dp).clip(CircleShape).background(groupColour(t.group))); Spacer(Modifier.width(6.dp)) }
            if (t.mediaPlaying) { Icon(Icons.Rounded.MusicNote, "Playing", tint = Violet, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
            Text(
                t.title.ifBlank { if (t.isHome) "New tab" else t.host }, color = T.tone.ink, style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, "Close tab", tint = T.tone.muted, modifier = Modifier.size(18.dp)) }
        }
        Box(Modifier.fillMaxWidth().aspectRatio(0.78f).padding(6.dp).clip(RoundedCornerShape(14.dp)).background(T.tone.surface2), contentAlignment = Alignment.Center) {
            val thumb = t.thumb
            if (thumb != null && !t.isHome) Image(thumb, null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
            else if (t.isHome) TorusMark(54.dp, glow = 0f, shield = 0.8f)
            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SiteTile(t.host, 52.dp)
                Spacer(Modifier.height(8.dp))
                Text(t.host.removePrefix("www."), color = T.tone.muted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
            if (t.blocked > 0) Row(
                Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { Text("${t.blocked} blocked", color = Color.White, style = MaterialTheme.typography.labelSmall) }
        }
    }
}

@Composable
private fun GroupDialog(t: BrowserTab, groups: List<String>, close: () -> Unit) {
    var name by remember { mutableStateOf(t.group) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = close,
        containerColor = T.tone.surface,
        title = { Text("Group this tab", color = T.tone.ink) },
        text = {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (g in (groups + listOf("Work", "Shopping", "Reading", "Travel")).distinct()) Chip(g, name == g, groupColour(g)) { name = g }
                }
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.OutlinedTextField(name, { name = it.take(24) }, label = { Text("Group name") }, singleLine = true)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton({ t.group = name.trim(); Tabs.saveSoon(); close() }) { Text("Save") } },
        dismissButton = {
            androidx.compose.material3.TextButton({ t.group = ""; Tabs.saveSoon(); close() }) { Text(if (t.group.isBlank()) "Cancel" else "Remove from group", color = if (t.group.isBlank()) T.tone.muted else Coral) }
        },
    )
}

@Suppress("unused") private val keepIcon = Icons.Rounded.Language
