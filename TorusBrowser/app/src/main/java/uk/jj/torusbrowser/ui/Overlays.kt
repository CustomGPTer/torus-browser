// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.data.SearchEngines
import uk.jj.torusbrowser.engine.AddOns
import uk.jj.torusbrowser.engine.Prompts
import uk.jj.torusbrowser.engine.TabKind
import uk.jj.torusbrowser.engine.Engine
import kotlinx.coroutines.launch
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.ui.theme.Amber
import uk.jj.torusbrowser.ui.theme.Coral
import uk.jj.torusbrowser.ui.theme.Cyan
import uk.jj.torusbrowser.ui.theme.Mint
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.Violet
import kotlin.math.sin
import kotlin.random.Random

/** Burn: a wall of fire sweeps up the screen while every tab, the history, cookies, cache and site data are wiped. */
@Composable
fun BurnOverlay() {
    val t = remember { Animatable(0f) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val sparks = remember { val r = Random(3); List(140) { Quad(r.nextFloat(), r.nextFloat(), 0.35f + r.nextFloat() * 0.65f, r.nextFloat()) } }
    LaunchedEffect(Unit) {
        Sounds.burn(ctx)
        if (TorusApp.instance.settings.haptics) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        t.animateTo(0.6f, tween(950, easing = LinearEasing))
        // Finishes only once every part of the wipe has really completed.
        val r = Tabs.burn()
        Tabs.create(TabKind.NORMAL)
        UiState.home()
        t.animateTo(1f, tween(900, easing = LinearEasing))
        UiState.burning = false
        if (r.failed.isEmpty()) Prompts.toast("Wiped: tabs, history, cookies, site data, cache, downloads list and Privacy Report. Bookmarks, passwords and Playlist kept.", long = true)
        else Prompts.toast("Burn didn't finish: " + r.failed.joinToString(" and ") + ". It will finish next time the browser opens.", long = true)
    }
    val v = t.value
    val dark = Color(0xFF0B0716)
    Box(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) {},
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val h = size.height; val w = size.width
            // A wall of fire sweeps up the screen; behind it everything is gone
            val rise = easeInOutCubic((v / 0.6f).coerceAtMost(1f))
            val fade = if (v > 0.6f) 1f - ((v - 0.6f) / 0.4f).let { it * it } else 1f
            val bh = h * 0.30f
            val front = h * 1.05f - (h * 1.05f + bh * 1.2f) * rise
            drawRect(dark.copy(alpha = 0.30f * (rise * 2f).coerceAtMost(1f) * fade))
            val clearedTop = (front + bh * 0.55f).coerceAtLeast(0f)
            if (clearedTop < h) drawRect(dark.copy(alpha = 0.97f * fade), topLeft = Offset(0f, clearedTop), size = androidx.compose.ui.geometry.Size(w, h - clearedTop))
            val layers = listOf(
                Flame(Coral, 0f, 1f, 0f, 0.85f),
                Flame(Amber, 1.7f, 0.8f, 0.12f, 0.95f),
                Flame(Color(0xFFFFEDB3), 3.1f, 0.6f, 0.26f, 0.95f),
            )
            val base = front + bh * 1.2f
            if (front < h) for (l in layers) {
                val top = front + bh * l.off
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, base)
                    val steps = 48
                    for (i in 0..steps) {
                        val x = w * i / steps
                        val u = x / w
                        val wave = sin(u * 11f + v * 30f + l.ph) * 0.45f + sin(u * 27f - v * 47f + l.ph * 2f) * 0.3f + sin(u * 5f + v * 13f) * 0.25f
                        val tongue = sin(u * 17f + l.ph * 3f + v * 21f).coerceAtLeast(0f).let { it * it * it }
                        lineTo(x, top + (wave * 0.09f - tongue * 0.18f) * bh * l.amp)
                    }
                    lineTo(w, base); close()
                }
                drawPath(path, Brush.verticalGradient(
                    0f to l.col.copy(alpha = 0f), 0.18f to l.col.copy(alpha = l.alpha * fade), 0.45f to l.col.copy(alpha = l.alpha * fade), 0.85f to dark.copy(alpha = 0f),
                    startY = top - bh * 0.2f, endY = base,
                ))
            }
            // Embers lifting off the flames
            for (sp in sparks) {
                val (x, y, z, k) = sp
                val life = (v * (1.1f + k) + y) % 1f
                val py = front + bh * 0.5f - h * 0.54f * life * z
                val px = x * w + 22f * sin(v * 18f + x * 30f + k * 6f)
                val a = fade * z * (1f - life).coerceIn(0f, 1f) * 0.95f * (rise * 3f).coerceAtMost(1f)
                if (a <= 0.01f) continue
                val r = 3f + 7f * z
                // A soft halo and a hot core (plain circles: no new shader every frame)
                drawCircle(Color(0xFFFF9A5A).copy(alpha = a * 0.28f), r, Offset(px, py))
                drawCircle(Color(0xFFFFF3C4).copy(alpha = a), r * 0.42f, Offset(px, py))
            }
        }
        if (v > 0.5f) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.alpha(((v - 0.5f) * 5f).coerceAtMost(1f) * (if (v > 0.86f) (1f - v) / 0.14f else 1f))
            .graphicsLayer { val sc = 0.9f + 0.1f * ((v - 0.5f) * 5f).coerceAtMost(1f); scaleX = sc; scaleY = sc }) {
            TorusMark(90.dp, shield = 1f)
            Spacer(Modifier.height(14.dp))
            Text("All clear", color = Color.White, style = MaterialTheme.typography.headlineMedium)
        }
    }
}

private class Flame(val col: Color, val ph: Float, val amp: Float, val off: Float, val alpha: Float)
private data class Quad(val a: Float, val b: Float, val c: Float, val d: Float)
private fun easeInOutCubic(x: Float) = if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).let { it * it * it } / 2f

@Composable
fun LockScreen(activity: MainActivity) {
    Box(
        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF1A1446), Color(0xFF07081A))))
            .clickable(remember { MutableInteractionSource() }, null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TorusMark(110.dp)
            Spacer(Modifier.height(18.dp))
            val onlyPrivate = UiState.lockedPrivate || !UiState.locked
            Text(if (onlyPrivate) "Private tabs are locked" else "Torus Browser is locked", color = Color.White, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(24.dp))
            GradientButton("Unlock", icon = Icons.Rounded.Lock) { activity.unlock() }
            if (onlyPrivate) {
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.TextButton({ activity.toNormalTabs() }) { Text("Back to normal tabs", color = Color(0xFFC4B5FD)) }
            }
            // If the phone can't confirm it's you (no screen lock any more), the lock never just opens.
            // You can set a screen lock, or wipe everything first and carry on without the lock.
            val problem = activity.lockProblem()
            if (problem != null) {
                Spacer(Modifier.height(16.dp))
                Text(problem, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.TextButton({
                    runCatching { activity.startActivity(android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) }
                }) { Text("Open Android security settings", color = Color(0xFFC4B5FD)) }
                androidx.compose.material3.TextButton({
                    val sc = TorusApp.instance.settings
                    Engine.scope.launch {
                        Tabs.burn()
                        Tabs.create(TabKind.NORMAL)
                        UiState.home()
                        sc.lockApp = false; sc.lockPrivate = false
                        UiState.opened()
                        Prompts.toast("Everything was wiped and the app lock is off", long = true)
                    }
                }) { Text("Burn everything and turn the lock off", color = Color(0xFFFDA29B)) }
            }
        }
    }
}

/** First run: what Torus does, the search engine, and the default-browser offer. */
@Composable
fun Onboarding(activity: MainActivity) {
    androidx.compose.runtime.CompositionLocalProvider(uk.jj.torusbrowser.ui.theme.LocalTone provides uk.jj.torusbrowser.ui.theme.DarkTone) { OnboardingBody(activity) }
}

@Composable
private fun OnboardingBody(activity: MainActivity) {
    val s = TorusApp.instance.settings
    var page by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF120E35), Color(0xFF070816)))).clickable(remember { MutableInteractionSource() }, null) {}) {
        AnimatedContent(page, transitionSpec = { (slideInHorizontally { it / 2 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 2 } + fadeOut()) }, label = "ob") { p ->
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (p) {
                    0 -> {
                        Spacer(Modifier.height(40.dp))
                        TorusMark(150.dp)
                        Spacer(Modifier.height(26.dp))
                        Text("Private by design", color = Color.White, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Text("Torus Browser blocks ads, trackers and dangerous sites before they load. No account, no adverts of its own, no data sent to us.",
                            color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(28.dp))
                        Feature(Icons.Rounded.Shield, "Shields+", "Blocks ads, trackers, malware and cookie banners on every site.", Violet)
                        Feature(Icons.Rounded.Cookie, "Forget by default", "Sites lose their cookies when you close them, unless you keep them.", Amber)
                        Feature(Icons.Rounded.VisibilityOff, "Private and Tor tabs", "Leave no trace, or hide your address from sites completely.", Cyan)
                        Feature(Icons.Rounded.Fingerprint, "Fingerprint protection", "Sites can't recognise your phone by its quirks.", Mint)
                        Spacer(Modifier.height(30.dp))
                        GradientButton("Get started", Modifier.widthIn(max = 420.dp).fillMaxWidth()) { page = 1 }
                    }
                    1 -> {
                        Spacer(Modifier.height(30.dp))
                        Text("Choose your search engine", color = Color.White, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                        Text("You can change it any time in Settings.", color = Color.White.copy(alpha = 0.65f), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(20.dp))
                        Column(Modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.06f))) {
                            for (e in SearchEngines.all.filter { it.private }) {
                                ChoiceRow(e.name, e.blurb, s.searchEngine == e.id, { s.searchEngine = e.id }) {
                                    Box(Modifier.size(36.dp).clip(CircleShape).background(e.color), contentAlignment = Alignment.Center) {
                                        Text(e.name.first().toString(), color = Color.White, fontSize = 16.sp)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("More choices, including Google and Bing, are in Settings › Search.", color = Color.White.copy(alpha = 0.5f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(26.dp))
                        GradientButton("Continue", Modifier.widthIn(max = 420.dp).fillMaxWidth()) { page = 2 }
                    }
                    else -> {
                        Spacer(Modifier.height(60.dp))
                        TorusMark(120.dp)
                        Spacer(Modifier.height(24.dp))
                        Text("Make Torus your default browser?", color = Color.White, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Text("Links you tap in other apps will open here, with Shields+ on.", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(30.dp))
                        GradientButton("Set as default", Modifier.widthIn(max = 420.dp).fillMaxWidth()) { activity.makeDefaultBrowser(); s.onboarded = true; UiState.command = true }
                        Spacer(Modifier.height(10.dp))
                        GhostButton("Not now", Modifier.widthIn(max = 420.dp).fillMaxWidth()) { s.onboarded = true }
                    }
                }
            }
        }
        // page dots
        Row(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { i -> Box(Modifier.size(if (i == page) 22.dp else 7.dp, 7.dp).clip(RoundedCornerShape(50)).background(if (i == page) Violet else Color.White.copy(alpha = 0.25f))) }
        }
    }
}

@Composable
private fun Feature(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, tint: Color) {
    Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint)
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium)
            Text(sub, color = Color.White.copy(alpha = 0.65f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** An add-on's toolbar pop-up. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddOnPopup(session: GeckoSession) {
    ModalBottomSheet(onDismissRequest = { AddOns.closePopup() }, containerColor = T.tone.surface) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(AddOns.popupTitle, color = T.tone.ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { AddOns.closePopup() }) { Icon(Icons.Rounded.Close, "Close", tint = T.tone.muted) }
        }
        AndroidView(
            factory = { ctx -> GeckoView(ctx).apply { setSession(session) } },
            modifier = Modifier.fillMaxWidth().height(480.dp),
            onRelease = { it.releaseSession() },
        )
    }
}
