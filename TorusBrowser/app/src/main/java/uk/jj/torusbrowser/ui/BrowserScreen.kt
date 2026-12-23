// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.TranslationsController
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.engine.AddOns
import uk.jj.torusbrowser.engine.NetWatch
import uk.jj.torusbrowser.engine.Reader
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.ui.theme.AccentH
import uk.jj.torusbrowser.ui.theme.Amber
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.Violet

@Composable
fun BrowserScreen(activity: MainActivity) {
    val s = TorusApp.instance.settings
    val tab = Tabs.current
    val density = LocalDensity.current
    var barHeightPx by remember { mutableIntStateOf(0) }
    var hidden by remember { mutableFloatStateOf(0f) }
    var lastY by remember { mutableIntStateOf(0) }
    val bottom = s.barBottom
    val fullscreen = tab?.fullscreen == true || PipState.on

    // Hide the bar as you scroll down, bring it back as you scroll up.
    DisposableEffect(Unit) {
        activity.barScroll = { t, y ->
            if (s.hideBarOnScroll && !t.isHome) {
                val dy = y - lastY
                hidden = if (y <= 0) 0f else (hidden + dy).coerceIn(0f, barHeightPx.toFloat())
            }
            lastY = y
        }
        onDispose { activity.barScroll = null }
    }
    LaunchedEffect(tab, tab?.loading, tab?.isHome) { if (tab?.loading == true || tab?.isHome == true) hidden = 0f; lastY = 0 }
    // The bar can get shorter (rotation, split screen, bar moved): the hidden part never exceeds it.
    LaunchedEffect(barHeightPx, bottom) { hidden = hidden.coerceIn(0f, barHeightPx.coerceAtLeast(0).toFloat()) }
    val shownPx = if (fullscreen) 0f else (barHeightPx - hidden.coerceAtMost(barHeightPx.toFloat())).coerceAtLeast(0f)

    // Tell the engine about the bar. The engine lays pages out as if the bar is fully shown
    // (the bottom `barHeightPx` of the view kept clear), so the clipping is how far the bar has
    // slid away, as a negative number: 0 when the bar is fully shown, -barHeight when hidden.
    // Bottom-pinned page parts (like YouTube's own bar) then sit just above our bar.
    LaunchedEffect(barHeightPx, shownPx, bottom, fullscreen) {
        val gv = activity.geckoView
        val max = if (fullscreen) 0 else barHeightPx
        val clip = if (fullscreen) 0 else (shownPx.toInt() - barHeightPx).coerceIn(-barHeightPx, 0)
        gv.setDynamicToolbarMaxHeight(max)
        gv.translationY = if (bottom || fullscreen) 0f else shownPx
        gv.setVerticalClipping(clip)
    }
    LaunchedEffect(tab) {
        val gv = activity.geckoView
        val t = tab ?: return@LaunchedEffect
        if (gv.session !== t.session) {
            gv.releaseSession()
            gv.setSession(t.session)
        }
    }

    Box(Modifier.fillMaxSize().background(T.tone.bg)) {
        AndroidView(
            factory = { activity.geckoView.also { (it.parent as? ViewGroup)?.removeView(it) } },
            modifier = Modifier.fillMaxSize().windowInsetsPadding(if (fullscreen) WindowInsets(0) else WindowInsets.statusBars),
        )
        if (tab != null && tab.isHome && !fullscreen) {
            NewTabPage(activity, tab, Modifier.fillMaxSize().padding(bottom = if (bottom) with(density) { barHeightPx.toDp() } else 0.dp, top = if (!bottom) with(density) { barHeightPx.toDp() } else 0.dp))
        }
        if (tab != null && tab.crashed && !tab.isHome) CrashView(tab)

        // Banners above the bar
        // Banners sit just above the bar, or above the keyboard when it's open (find in page)
        val imeBottom = WindowInsets.ime.getBottom(density).toFloat()
        Column(
            Modifier.align(if (bottom || imeBottom > 0f) Alignment.BottomCenter else Alignment.TopCenter)
                .padding(
                    bottom = with(density) { (if (imeBottom > 0f) imeBottom else if (bottom) shownPx else 0f).toDp() },
                    top = if (!bottom && imeBottom == 0f) with(density) { shownPx.toDp() } else 0.dp,
                )
                .windowInsetsPadding(if (!bottom) WindowInsets.statusBars else WindowInsets(0)),
        ) {
            if (!fullscreen) {
                if (s.vpnMode == "warn" && !NetWatch.vpn) Banner(Icons.Rounded.VpnLock, "Your VPN is off", Amber, "Settings") { UiState.go(Screen.SettingsSecurity) }
                tab?.let { TranslateOffer(it) }
                if (Reader.speaking) ReadAloudBar()
                if (UiState.find && tab != null) FindBar(tab)
            }
        }

        AnimatedVisibility(
            visible = !fullscreen,
            modifier = Modifier.align(if (bottom) Alignment.BottomCenter else Alignment.TopCenter),
            enter = fadeIn(), exit = fadeOut(),
        ) {
            Box(
                Modifier.graphicsLayer { translationY = if (bottom) hidden else -hidden }
                    .onSizeChanged { barHeightPx = it.height },
            ) { AddressBar(activity, tab, bottom) }
        }

        if (UiState.command) CommandBar(activity)
        if (UiState.menu) MenuSheet(activity)
        if (UiState.shield && tab != null) ShieldPanel(activity, tab)
        if (UiState.popups && tab != null) PopupSheet(tab)
        if (UiState.assistantSheet && tab != null) AssistantSheet(activity, tab)
        AddOns.popup?.let { AddOnPopup(it) }
    }
}

@Composable
private fun Banner(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: Color, action: String?, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(T.tone.surface2)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = T.tone.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (action != null) Text(action, color = Violet, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun TranslateOffer(tab: uk.jj.torusbrowser.engine.BrowserTab) {
    val from = tab.translateFrom ?: return
    val to = tab.translateTo ?: "en"
    val name = remember(from) { java.util.Locale.forLanguageTag(from).getDisplayLanguage(java.util.Locale.UK).ifBlank { from } }
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(T.tone.surface2)
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Translate, null, tint = Violet, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(if (tab.translated) "Translated from $name" else "This page is in $name", color = T.tone.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (tab.translated) "Show original" else "Translate on this phone",
            color = Violet, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                val tr = tab.session.sessionTranslation ?: return@clickable
                if (tab.translated) tr.restoreOriginalPage()
                else tr.translate(from, to, TranslationsController.SessionTranslation.TranslationOptions.Builder().downloadModel(true).build())
            }.padding(10.dp),
        )
        IconButton(onClick = { tab.translateFrom = null }) { Icon(Icons.Rounded.Close, "Dismiss", tint = T.tone.muted) }
    }
}

@Composable
private fun ReadAloudBar() {
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(T.tone.surface2).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(AccentH), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(Reader.speakingTitle.ifBlank { "Reading aloud" }, color = T.tone.ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Part ${Reader.chunk + 1} of ${Reader.chunks} · on this phone", color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
        }
        IconButton(onClick = { Reader.skip(-1) }) { Icon(Icons.Rounded.SkipPrevious, "Back", tint = T.tone.ink) }
        IconButton(onClick = { if (Reader.paused) Reader.resume() else Reader.pause() }) {
            Icon(if (Reader.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, "Play or pause", tint = T.tone.ink)
        }
        IconButton(onClick = { Reader.skip(1) }) { Icon(Icons.Rounded.SkipNext, "Next", tint = T.tone.ink) }
        IconButton(onClick = { Reader.stop() }) { Icon(Icons.Rounded.Close, "Stop", tint = T.tone.muted) }
    }
}

@Composable
private fun CrashView(tab: uk.jj.torusbrowser.engine.BrowserTab) {
    Box(Modifier.fillMaxSize().background(T.tone.bg), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            TorusMark(88.dp, shield = 0.6f)
            Spacer(Modifier.height(16.dp))
            Text("This tab stopped", style = MaterialTheme.typography.titleLarge, color = T.tone.ink)
            Text("The page ran out of memory or hit a problem. Nothing was sent anywhere.", color = T.tone.muted, style = MaterialTheme.typography.bodyMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))
            GradientButton("Reload the page", icon = Icons.Rounded.Refresh) { Tabs.recover(tab) }
        }
    }
}

