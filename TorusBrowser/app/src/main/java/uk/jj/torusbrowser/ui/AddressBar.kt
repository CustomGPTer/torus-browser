// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.data.SearchEngines
import uk.jj.torusbrowser.engine.BrowserTab
import uk.jj.torusbrowser.engine.TabKind
import uk.jj.torusbrowser.engine.Engine
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.engine.Tor
import uk.jj.torusbrowser.ui.theme.AccentH
import uk.jj.torusbrowser.ui.theme.Coral
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.TorBrush
import uk.jj.torusbrowser.ui.theme.TorGreen
import uk.jj.torusbrowser.ui.theme.Violet
import kotlin.math.abs
import kotlinx.coroutines.launch

/** What the address pill shows: the site name, the search words, or a prompt. */
fun displayText(tab: BrowserTab?): String {
    val s = TorusApp.instance.settings
    if (tab == null || tab.isHome) return if (tab?.isTor == true) "Search or type address in Tor" else "Search or type address"
    if (tab.isReader) return "Reader · " + tab.title
    SearchEngines.wordsFrom(s, tab.url)?.let { return it }
    if (tab.url.startsWith("data:")) return tab.title.ifBlank { "Page couldn't open" }
    return tab.host.removePrefix("www.").ifBlank { tab.url }
}

/**
 * The docked address bar. Swipe it sideways to change tab, swipe it up for all
 * tabs, tap the shield for this site's protection.
 */
@Composable
fun AddressBar(activity: MainActivity, tab: BrowserTab?, bottom: Boolean) {
    val haptic = LocalHapticFeedback.current
    var drag by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    // The pill follows your finger; after a swipe the next tab's address glides in from the other side.
    val slideAnim = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val slide = slideAnim.value
    val kindTint = when (tab?.kind) { TabKind.PRIVATE -> uk.jj.torusbrowser.ui.theme.PrivatePurple; TabKind.TOR -> TorGreen; else -> null }
    Column(
        Modifier.fillMaxWidth()
            .background(T.tone.surface)
            .windowInsetsPadding(if (bottom) WindowInsets.navigationBars else WindowInsets.statusBars),
    ) {
        if (bottom) Progress(tab)
        Row(
            Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShieldButton(tab) { UiState.shield = true }
            PopupCount(tab)
            Spacer(Modifier.width(6.dp))
            // The pill
            Box(
                Modifier.weight(1f).height(46.dp)
                    .graphicsLayer { translationX = slide * 0.35f; alpha = 1f - (abs(slide) / 900f).coerceAtMost(0.5f) }
                    .clip(RoundedCornerShape(16.dp))
                    .background(T.tone.surface2)
                    .then(if (kindTint != null) Modifier.border(1.dp, kindTint.copy(alpha = 0.55f), RoundedCornerShape(16.dp)) else Modifier)
                    .pointerInput(tab) {
                        detectDragGestures(
                            onDragEnd = {
                                val t = tab
                                var switched = false
                                val dir = if (drag < 0) -1f else 1f
                                if (t != null && abs(drag) > 160f) {
                                    val same = Tabs.tabs.filter { it.kind == t.kind }
                                    val i = same.indexOf(t)
                                    val next = if (drag < 0) same.getOrNull(i + 1) else same.getOrNull(i - 1)
                                    if (next != null) {
                                        Tabs.select(next); switched = true
                                        if (TorusApp.instance.settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                } else if ((if (bottom) -dragY else dragY) > 140f) {
                                    UiState.tabsKind = t?.kind ?: TabKind.NORMAL
                                    UiState.go(Screen.Tabs)
                                }
                                drag = 0f; dragY = 0f
                                scope.launch {
                                    if (switched) slideAnim.snapTo(-dir * 420f)
                                    slideAnim.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = 520f))
                                }
                            },
                            onDragCancel = { drag = 0f; dragY = 0f; scope.launch { slideAnim.animateTo(0f) } },
                        ) { change, amount -> change.consume(); drag += amount.x; dragY += amount.y; scope.launch { slideAnim.snapTo(drag) } }
                    }
                    .clickable { UiState.commandText = ""; UiState.command = true },
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    LeadIcon(tab)
                    Spacer(Modifier.width(8.dp))
                    AnimatedContent(displayText(tab), transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) }, label = "addr") { text ->
                        Text(
                            text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (tab == null || tab.isHome) T.tone.muted else T.tone.ink,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (tab?.isHome == false) FontWeight.Medium else FontWeight.Normal),
                        )
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            TabsButton(tab) { UiState.tabsKind = tab?.kind ?: TabKind.NORMAL; UiState.go(Screen.Tabs) }
            IconButton(onClick = { UiState.menu = true }) { Icon(Icons.Rounded.MoreVert, "Menu", tint = T.tone.ink) }
        }
        if (!bottom) Progress(tab)
    }
}

@Composable
private fun Progress(tab: BrowserTab?) {
    val loading = tab?.loading == true && tab.progress in 1..99
    val p by animateFloatAsState(if (loading) (tab?.progress ?: 0) / 100f else 1f, tween(250), label = "progress")
    val a by animateFloatAsState(if (loading) 1f else 0f, tween(400), label = "alpha")
    Box(Modifier.fillMaxWidth().height(2.dp)) {
        Box(Modifier.fillMaxWidth(p).fillMaxHeight().graphicsLayer { alpha = a }.background(if (tab?.isTor == true) TorBrush else AccentH))
    }
}

@Composable
private fun LeadIcon(tab: BrowserTab?) {
    when {
        tab == null || tab.isHome -> Icon(Icons.Rounded.Search, null, tint = T.tone.muted, modifier = Modifier.size(19.dp))
        // An insecure connection is always shown, whatever kind of tab (the tab kind shows in the bar's outline).
        tab.secure == false -> Icon(Icons.Rounded.WarningAmber, "Not secure", tint = Coral, modifier = Modifier.size(18.dp))
        tab.isTor -> Box(Modifier.size(20.dp).clip(CircleShape).background(TorBrush), contentAlignment = Alignment.Center) {
            Text("T", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        tab.kind == TabKind.PRIVATE -> Icon(Icons.Rounded.VisibilityOff, "Private tab", tint = Color(0xFFC4B5FD), modifier = Modifier.size(18.dp))
        tab.secure == true -> Icon(Icons.Rounded.Lock, "Secure", tint = T.tone.muted, modifier = Modifier.size(16.dp))
        // Still finding out (no padlock until the page has said it is secure).
        else -> Icon(Icons.Rounded.Language, "Checking connection", tint = T.tone.faint, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun ShieldButton(tab: BrowserTab?, onClick: () -> Unit) {
    val s = TorusApp.instance.settings
    val off = s.shieldsLevel == "off" || (tab != null && Tabs.siteOff(Tabs.baseDomain(tab.host)))
    val n = tab?.blocked ?: 0
    Box(Modifier.size(46.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        if (Engine.degraded && !off) Box(Modifier.align(Alignment.BottomStart).size(9.dp).clip(CircleShape).background(uk.jj.torusbrowser.ui.theme.Amber))
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
                .background(if (off) Brush.linearGradient(listOf(T.tone.surface3, T.tone.surface3)) else AccentH),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Shield, "Shields", tint = if (off) T.tone.muted else Color.White, modifier = Modifier.size(20.dp)) }
        if (n > 0 && !off) {
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = (-1).dp, y = 3.dp).clip(RoundedCornerShape(50)).background(T.tone.ink)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) { Text(if (n > 99) "99+" else "$n", color = T.tone.bg, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
        }
        if (tab?.isTor == true && Tor.state != Tor.State.READY) {
            Box(Modifier.align(Alignment.BottomEnd).size(10.dp).clip(CircleShape).background(uk.jj.torusbrowser.ui.theme.Amber))
        }
    }
}

@Composable
private fun TabsButton(tab: BrowserTab?, onClick: () -> Unit) {
    val n = Tabs.count(tab?.kind ?: TabKind.NORMAL)
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).border(2.dp, T.tone.ink, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(if (n > 99) "∞" else "$n", color = T.tone.ink, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
    }
}

/** Find in page. */
@Composable
fun FindBar(tab: BrowserTab) {
    var q by remember { mutableStateOf("") }
    var res by remember { mutableStateOf("") }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { fr.requestFocus() }
    // Closing the bar (its X or Back) takes the highlights off the page
    androidx.compose.runtime.DisposableEffect(tab) { onDispose { runCatching { tab.session.finder.clear() } } }
    var last by remember { mutableStateOf("") }
    fun find(back: Boolean = false) {
        if (q.isEmpty()) { tab.session.finder.clear(); res = ""; last = ""; return }
        // Same words again means "next match"; new words start a new search.
        val words = if (q == last) null else q
        last = q
        tab.session.finder.find(words, if (back) org.mozilla.geckoview.GeckoSession.FINDER_FIND_BACKWARDS else 0).accept({ r ->
            res = if (r == null || !r.found) "No matches" else "${r.current} of ${r.total}"
        }, {})
    }
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(T.tone.surface2)
            .padding(start = 14.dp, end = 4.dp).height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = T.tone.muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            q, { q = it; find() }, singleLine = true, modifier = Modifier.weight(1f).focusRequester(fr),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = T.tone.ink), cursorBrush = SolidColor(Violet),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { find() }),
            decorationBox = { inner -> Box { if (q.isEmpty()) Text("Find in page", color = T.tone.faint); inner() } },
        )
        Text(res, color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
        IconButton(onClick = { find(back = true) }) { Icon(Icons.Rounded.KeyboardArrowUp, "Previous", tint = T.tone.ink) }
        IconButton(onClick = { find() }) { Icon(Icons.Rounded.KeyboardArrowDown, "Next", tint = T.tone.ink) }
        IconButton(onClick = { tab.session.finder.clear(); UiState.find = false }) { Icon(Icons.Rounded.Close, "Close", tint = T.tone.muted) }
    }
}

@Suppress("unused") private fun BoxScope.unusedScope() = Unit
