// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Javascript
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.engine.BrowserTab
import uk.jj.torusbrowser.engine.Engine
import uk.jj.torusbrowser.engine.Prompts
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.ui.theme.Amber
import uk.jj.torusbrowser.ui.theme.Coral
import uk.jj.torusbrowser.ui.theme.Cyan
import uk.jj.torusbrowser.ui.theme.Mint
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.Violet

val KindNames = mapOf(
    "ads" to "Adverts", "trackers" to "Trackers", "cookies" to "Cookie banners", "annoyances" to "Annoyances",
    "malware" to "Dangerous sites", "links" to "Tracking links cleaned",
)
val KindColours = mapOf(
    "ads" to Violet, "trackers" to Cyan, "cookies" to Amber, "annoyances" to Color(0xFFEC4899), "malware" to Coral, "links" to Mint,
)

/** Shields+ for the site you're on: what was stopped, and switches just for this site. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShieldPanel(activity: MainActivity, tab: BrowserTab) {
    val s = TorusApp.instance.settings
    val host = tab.host.removePrefix("www.")
    val site = Tabs.baseDomain(host)
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var hosts by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    LaunchedEffect(tab.blocked) {
        val r: JSONObject? = Engine.ask("stats", 3000) { put("tabId", tab.extTabId) }
        val arr = r?.optJSONObject("stats")?.optJSONArray("hosts")
        hosts = if (arr == null) emptyList() else (0 until arr.length()).map { val a = arr.getJSONArray(it); a.getString(0) to a.getInt(1) }
    }
    val off = s.shieldsLevel == "off" || Tabs.siteOff(site)
    // In private and Tor tabs, switches last only for the session: nothing about the site is saved.
    val temp = tab.isPrivate
    val web = !tab.isHome && tab.url.startsWith("http")
    ModalBottomSheet(onDismissRequest = { UiState.shield = false }, sheetState = sheet, containerColor = T.tone.surface, dragHandle = {
        Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(40.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(T.tone.outline))
    }) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Ring(tab.blocked, off)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (web) host else "Shields+", color = T.tone.ink, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            Engine.degraded && !off -> "Partial protection: " + (if (Engine.missingLists.isEmpty()) "the block lists didn't load" else Engine.missingLists.joinToString(", ") + " didn't load")
                            !web -> "Ads, trackers and dangerous sites are blocked on every page."
                            off -> "Shields are off for this site"
                            tab.blocked == 0 -> "Nothing to block on this page so far"
                            else -> "${tab.blocked} stopped on this page"
                        },
                        color = T.tone.muted, style = MaterialTheme.typography.bodyMedium,
                    )
                    if (web) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        val sec = tab.secure
                        Icon(if (sec == true) Icons.Rounded.Lock else Icons.Rounded.LockOpen, null, tint = when (sec) { true -> Mint; false -> Coral; else -> T.tone.faint }, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            when (sec) {
                                true -> "Secure connection" + (if (tab.certIssuer.isNotBlank()) " · ${tab.certIssuer}" else "")
                                false -> "Not secure: others on your network can see this page"
                                null -> "Checking the connection…"
                            },
                            color = if (sec == false) Coral else T.tone.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (tab.kinds.isNotEmpty() && !off) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((k, n) in tab.kinds.entries.sortedByDescending { it.value }.take(4)) {
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(T.tone.surface2).padding(vertical = 10.dp, horizontal = 8.dp)) {
                            Text("$n", color = KindColours[k] ?: Violet, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(KindNames[k] ?: k, color = T.tone.muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (tab.blockedPopups.isNotEmpty()) {
                SectionTitle("Pop-ups stopped on this page")
                Group { PopupRows(tab.blockedPopups.toList()) }
            }
            if (web) {
                SectionTitle(if (temp) "This site, for this session" else "This site")
                if (temp) Note("Changes here last until you close your ${if (tab.isTor) "Tor" else "private"} tabs and are never saved.")
                Group {
                    SettingSwitch(Icons.Rounded.Shield, "Shields+ on this site", if (off && s.shieldsLevel != "off") "Turn on to block ads and trackers here" else "Turn off if the site doesn't work properly", !off, enabled = s.shieldsLevel != "off") { on ->
                        if (temp) {
                            Tabs.sessionSiteOff = if (on) Tabs.sessionSiteOff - site else Tabs.sessionSiteOff + site
                            Engine.sendConfig()
                        } else s.siteOff = if (on) s.siteOff - site else s.siteOff + site
                        tab.session.reload()
                    }
                    Divider()
                    SettingSwitch(Icons.Rounded.Cookie, "Keep my login", if (s.forgetByDefault) "Otherwise cookies are deleted when you close this site's last tab" else "Forget by default is off", Tabs.isKept(site), tint = Amber, enabled = s.forgetByDefault && !tab.isPrivate) { on ->
                        s.keepSites = if (on) s.keepSites + site else s.keepSites - site
                    }
                    Divider()
                    SettingSwitch(Icons.Rounded.Javascript, "JavaScript", "Turning it off stops most tracking but breaks many sites", !Tabs.jsOff(host), tint = Cyan) { on ->
                        if (temp) Tabs.sessionJsOff = if (on) Tabs.sessionJsOff - host else Tabs.sessionJsOff + host
                        else s.jsOff = if (on) s.jsOff - host else s.jsOff + host
                        Tabs.applySiteSettings(tab, tab.url); tab.session.reload()
                    }
                    Divider()
                    SettingSwitch(Icons.Rounded.VolumeUp, "Autoplay with sound", null, !s.autoplayBlock || Tabs.autoplayAllowed(site), tint = Mint, enabled = s.autoplayBlock) { on ->
                        if (temp) Tabs.sessionAutoplay = if (on) Tabs.sessionAutoplay + site else Tabs.sessionAutoplay - site
                        else s.autoplayAllowed = if (on) s.autoplayAllowed + site else s.autoplayAllowed - site
                    }
                    Divider()
                    SettingSwitch(Icons.Rounded.DesktopWindows, "Always open the desktop site", null, Tabs.desktopSite(host), tint = Violet) { on ->
                        if (temp) Tabs.sessionDesktop = if (on) Tabs.sessionDesktop + host else Tabs.sessionDesktop - host
                        else s.desktopSites = if (on) s.desktopSites + host else s.desktopSites - host
                        Tabs.setDesktop(tab, on)
                    }
                    Divider()
                    SettingLink(Icons.Rounded.DeleteOutline, "Clear this site's cookies and data", tint = Coral) {
                        // The page reloads only once the engine has finished clearing.
                        Prompts.toast("Clearing $site…")
                        Tabs.clearSite(site).accept({ Prompts.toast("Cleared $site"); tab.session.reload() }, { Prompts.toast("Couldn't clear $site") })
                    }
                }
            }
            if (hosts.isNotEmpty() && !off) {
                SectionTitle("Stopped on this page")
                Group {
                    for ((h, n) in hosts.take(12)) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        SiteTile(h, 30.dp, 9.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(h, color = T.tone.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("×$n", color = T.tone.muted, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.padding(horizontal = 16.dp)) {
                GhostButton("Shields+ settings", Modifier.weight(1f)) { UiState.shield = false; UiState.go(Screen.SettingsShields) }
                Spacer(Modifier.width(10.dp))
                GhostButton("Privacy Report", Modifier.weight(1f)) { UiState.shield = false; UiState.go(Screen.Report) }
            }
        }
    }
}

@Composable
private fun Ring(n: Int, off: Boolean) {
    // The ring fills and the number counts up as the panel opens
    val shown = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(n, off) { shown.animateTo(if (off) 0f else n.toFloat(), androidx.compose.animation.core.tween(700, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    val sweep = if (off) 0f else 0.25f * (shown.value / n.coerceAtLeast(1)).coerceAtMost(1f) + (shown.value.coerceAtMost(60f) / 60f) * 0.75f
    val track = T.tone.surface3
    Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(78.dp)) {
            val sw = 4.dp.toPx()
            val tl = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2)
            val sz = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
            drawArc(track, 0f, 360f, false, topLeft = tl, size = sz, style = Stroke(sw))
            drawArc(Brush.sweepGradient(listOf(Violet, Cyan, Violet)), -90f, 360f * sweep, false, topLeft = tl, size = sz, style = Stroke(sw, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (off) "Off" else formatCount(shown.value.toLong()), color = T.tone.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (!off) Text("blocked", color = T.tone.muted, fontSize = 10.sp)
        }
    }
}


@Suppress("unused") private val keepTune = Icons.Rounded.Tune
