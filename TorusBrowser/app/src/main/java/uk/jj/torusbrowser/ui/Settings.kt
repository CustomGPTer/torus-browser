// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AdsClick
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Https
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanToolAlt
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uk.jj.torusbrowser.BuildConfig
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.data.SearchEngines
import uk.jj.torusbrowser.engine.Engine
import uk.jj.torusbrowser.engine.NetWatch
import uk.jj.torusbrowser.engine.Prompts
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.engine.Tor
import uk.jj.torusbrowser.news.News
import uk.jj.torusbrowser.ui.theme.Amber
import uk.jj.torusbrowser.ui.theme.Coral
import uk.jj.torusbrowser.ui.theme.Cyan
import uk.jj.torusbrowser.ui.theme.Mint
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.TorGreen
import uk.jj.torusbrowser.ui.theme.Violet

/** Common page frame: back arrow, title, scrolling content. */
@Composable
fun Page(title: String, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(T.tone.bg).windowInsetsPadding(WindowInsets.statusBars)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { UiState.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = T.tone.ink) }
            Text(title, color = T.tone.ink, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            action?.invoke()
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 24.dp), content = content)
    }
}

@Composable
fun Note(text: String) {
    Text(text, color = T.tone.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
}

@Composable
fun SettingsHome(activity: MainActivity) {
    val s = TorusApp.instance.settings
    Page("Settings") {
        // Default browser card
        if (!activity.isDefaultBrowser()) {
            Row(
                Modifier.padding(14.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(uk.jj.torusbrowser.ui.theme.AccentH)
                    .clickable { activity.makeDefaultBrowser() }.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TorusMark(44.dp, glow = 0f)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Make Torus your default browser", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Text("Links from other apps open with Shields+ on", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        SectionTitle("Protection")
        Group {
            SettingLink(Icons.Rounded.Shield, "Shields+", "Ads, trackers, malware, cookie banners", levelName(s.shieldsLevel)) { UiState.go(Screen.SettingsShields) }
            Divider()
            SettingLink(Icons.Rounded.Lock, "Privacy and data", "Cookies, history, fingerprinting, DNS", tint = Cyan) { UiState.go(Screen.SettingsPrivacy) }
            Divider()
            SettingLink(Icons.Rounded.VpnLock, "Security and VPN", "App lock, VPN rule, passwords", tint = Amber) { UiState.go(Screen.SettingsSecurity) }
            Divider()
            SettingLink(TorOnion, "Tor", "Tor tabs, new identity", when (Tor.state) { Tor.State.READY -> "On"; Tor.State.STARTING -> "Connecting"; Tor.State.ERROR -> "Problem"; else -> "Off" }, tint = TorGreen) { UiState.go(Screen.SettingsTor) }
            Divider()
            SettingLink(Icons.Rounded.Language, "Site settings", "Shields, JavaScript and cookies per site", tint = Mint) { UiState.go(Screen.SettingsSites) }
        }
        SectionTitle("Browsing")
        Group {
            SettingLink(Icons.Rounded.Search, "Search", null, if (s.searchEngine == "custom") "Custom" else SearchEngines.byId(s.searchEngine).name) { UiState.go(Screen.SettingsSearch) }
            Divider()
            SettingLink(Icons.Rounded.Palette, "Look and layout", "Theme, address bar, wallpaper, news", tint = Cyan) { UiState.go(Screen.SettingsLook) }
            Divider()
            SettingLink(Icons.Rounded.Extension, "Add-ons", tint = Amber) { UiState.go(Screen.AddOns) }
            Divider()
            SettingLink(Icons.Rounded.AutoAwesome, "Assistant", "On-phone AI: off unless you set it up", tint = Mint) { UiState.go(Screen.Assistant) }
        }
        SectionTitle("Torus")
        Group {
            SettingSwitch(Icons.Rounded.Update, "Check for updates", "Once a day reads torusapps.com's signed app list. Nothing about you is sent.", s.updateCheck) { s.updateCheck = it }
            Divider()
            SettingLink(Icons.Rounded.Info, "About", "Torus Browser " + BuildConfig.VERSION_NAME, tint = Cyan) { UiState.go(Screen.About) }
        }
    }
}

fun levelName(l: String) = when (l) { "aggressive" -> "Aggressive"; "off" -> "Off"; else -> "Standard" }

@Composable
fun ShieldsSettings() {
    val s = TorusApp.instance.settings
    Page("Shields+") {
        SectionTitle("Blocking strength")
        Group {
            ChoiceRow("Standard", "EasyList, EasyPrivacy, the Cookie List and malware lists: ads, trackers, pop-up ads, dangerous sites and cookie notices. Sites rarely break. Recommended.", s.shieldsLevel == "standard", { s.shieldsLevel = "standard" })
            Divider()
            ChoiceRow("Aggressive", "Adds Fanboy's Annoyance List: social widgets, newsletter boxes, in-page overlays and other annoyances. Pop-up ad blocking is the same as Standard. Some sites may need Shields turned off.", s.shieldsLevel == "aggressive", { s.shieldsLevel = "aggressive" })
            Divider()
            ChoiceRow("Off", "No blocking on any site. Not recommended.", s.shieldsLevel == "off", { s.shieldsLevel = "off" })
        }
        SectionTitle("What Shields+ does")
        Group {
            SettingSwitch(Icons.Rounded.Cookie, "Reject cookie banners", "Clicks \"Reject all\" on cookie notices for you. Notices the Cookie List knows are hidden either way (turn off \"Hide ad spaces\" to see them).", s.cookieReject, tint = Amber) { s.cookieReject = it }
            Divider()
            SettingSwitch(Icons.Rounded.Link, "Clean links", "Removes tracking codes like utm_ and fbclid, and skips redirect trackers (not AMP pages: that's the next switch)", s.cleanLinks, tint = Mint) { s.cleanLinks = it }
            Divider()
            SettingSwitch(Icons.Rounded.Web, "Skip AMP pages", "Opens the publisher's own page instead of Google's copy", s.skipAmp, tint = Cyan) { s.skipAmp = it }
            Divider()
            SettingSwitch(Icons.Rounded.AdsClick, "Hide ad spaces", "Removes the empty boxes left by blocked adverts", s.cosmetic) { s.cosmetic = it }
            Divider()
            SettingSwitch(Icons.Rounded.SwapVert, "Bounce tracking protection", "Clears data from sites that only exist to track you between pages", s.bounceProtection, tint = Coral) { s.bounceProtection = it }
            Divider()
            SettingSwitch(Icons.Rounded.VolumeOff, "Block autoplay with sound", null, s.autoplayBlock, tint = Violet) { s.autoplayBlock = it }
        }
        SectionTitle("Block lists")
        Group {
            SettingLink(Icons.AutoMirrored.Rounded.ViewList, "Lists and updates",
                if (Engine.degraded) "Partial protection: " + (Engine.missingLists.ifEmpty { listOf("lists") }.joinToString(", ")) + " didn't load"
                else "${formatCount(Engine.rules.toLong())} rules active", tint = if (Engine.degraded) Coral else Cyan) { UiState.go(Screen.SettingsLists) }
        }
        Note("Shields+ runs on the phone. Lists download straight from their makers once a day, and nothing about the pages you visit is sent anywhere.")
    }
}

@Composable
fun ListsScreen() {
    val s = TorusApp.instance.settings
    var info by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(Unit) { info = Engine.ask("listInfo")?.optJSONObject("info") }
    Page("Lists and updates") {
        SectionTitle("Lists")
        Group {
            val lists = info?.optJSONArray("lists")
            if (lists == null) Text("Loading…", color = T.tone.muted, modifier = Modifier.padding(16.dp))
            else for (i in 0 until lists.length()) {
                val l = lists.getJSONObject(i)
                val active = s.shieldsLevel == "aggressive" || (s.shieldsLevel == "standard" && l.optString("level") == "standard")
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (active) (KindColours[l.optString("kind")] ?: Violet) else T.tone.outline))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.optString("name"), color = if (active) T.tone.ink else T.tone.faint, style = MaterialTheme.typography.bodyLarge)
                        val upd = l.optString("updated").take(10)
                        val have = l.optBoolean("have", true)
                        Text(
                            (if (!have) (if (l.optBoolean("bundled")) "Couldn't be read" else "Not downloaded yet") else "${formatCount(l.optLong("rules"))} rules") +
                                (if (have && upd.isNotBlank() && upd != "null") " · updated $upd" else if (have) " · built in" else "") + if (!active) " · Aggressive only" else "",
                            color = if (!have && active) Coral else T.tone.muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        SectionTitle("Updates")
        Group {
            SettingSwitch(Icons.Rounded.SystemUpdate, "Update lists daily", "Downloads straight from each list's makers", s.listUpdates) { s.listUpdates = it }
            Divider()
            val fmt = java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.UK)
            val checked = info?.optLong("checked")?.takeIf { it > 0 }
            val succeeded = info?.optLong("succeeded")?.takeIf { it > 0 }
            SettingLink(Icons.Rounded.Update, if (busy) "Updating…" else "Update now",
                listOfNotNull(succeeded?.let { "Last updated " + fmt.format(java.util.Date(it)) }, checked?.takeIf { it != succeeded }?.let { "last tried " + fmt.format(java.util.Date(it)) })
                    .joinToString(" · ").ifBlank { null }) {
                if (busy) return@SettingLink
                busy = true
                scope.launch {
                    // Waits for Shields' own answer and says what really happened.
                    val r = Engine.ask("updateLists", timeoutMs = 180_000)?.optJSONObject("result")
                    info = Engine.ask("listInfo")?.optJSONObject("info")
                    busy = false
                    val up = r?.optInt("updated") ?: 0
                    val failed = r?.optInt("failed") ?: 0
                    Prompts.toast(
                        when {
                            r == null -> "No answer from Shields+. Nothing was changed."
                            r.optBoolean("vpn") -> "Not updated: waiting for a VPN"
                            failed < 0 -> "The update couldn't run. Nothing was changed."
                            up > 0 && failed == 0 -> "All $up lists updated"
                            up > 0 -> "$up lists updated, $failed couldn't be (kept the copies you had)"
                            failed > 0 -> "No lists updated: couldn't download them. Kept the copies you had."
                            else -> "Nothing to update"
                        }, long = failed != 0,
                    )
                }
            }
        }
        Note("EasyList, EasyPrivacy and the Fanboy lists are by the EasyList authors (easylist.to). Malware and phishing lists are by malware-filter (curbengh), from URLhaus and PhishTank data.")
    }
}

@Composable
fun PrivacySettings() {
    val s = TorusApp.instance.settings
    var confirmClear by remember { mutableStateOf(false) }
    Page("Privacy and data") {
        SectionTitle("Cookies")
        Group {
            SettingSwitch(Icons.Rounded.Cookie, "Forget by default", "A site's cookies are deleted when you close its last tab. Sites you choose to keep stay logged in.", s.forgetByDefault, tint = Amber) {
                s.forgetByDefault = it
                // The list of sites to clean up is only kept while this is on.
                if (!it) s.visitedSites = emptySet()
            }
            Divider()
            SettingLink(Icons.Rounded.Key, "Sites you keep", "${s.keepSites.size} sites", tint = Mint) { UiState.go(Screen.SettingsSites) }
        }
        Note("Every site always gets its own cookie jar, so no site can read another's cookies (total cookie isolation).")
        SectionTitle("Fingerprinting")
        Group {
            SettingSwitch(Icons.Rounded.Fingerprint, "Fingerprint protection", "Gives each site slightly different answers about your screen, fonts, canvas and audio, so they can't recognise your phone.", s.fingerprint, tint = Cyan) { s.fingerprint = it }
            Divider()
            SettingSwitch(Icons.Rounded.PanToolAlt, "Global Privacy Control", "Tells sites you don't want your data sold or shared", s.gpc, tint = Violet) { s.gpc = it }
        }
        SectionTitle("Connections")
        Group {
            SettingSwitch(Icons.Rounded.Https, "HTTPS-only", "Opens every site encrypted, and asks before opening one that isn't", s.httpsOnly, tint = Mint) { s.httpsOnly = it }
        }
        SectionTitle("Encrypted DNS")
        Group {
            for ((id, name, sub) in listOf(
                Triple("quad9", "Quad9", "Swiss non-profit. Blocks known malware sites. Recommended."),
                Triple("mullvad", "Mullvad", "Swedish, no logs."),
                Triple("cloudflare", "Cloudflare", "Fast, audited no-logs policy."),
                Triple("adguard", "AdGuard", "Also blocks ad domains."),
                Triple("nextdns", "NextDNS", "Configurable at nextdns.io."),
                Triple("custom", "Custom", s.dnsCustom.ifBlank { "Your own DNS-over-HTTPS address" }),
                Triple("off", "Off", "Use your network's normal DNS (anyone on the network can see the sites you look up)"),
            )) { ChoiceRow(name, sub, s.dns == id, { s.dns = id }); if (id != "off") Divider() }
        }
        if (s.dns == "custom") OutlinedTextField(s.dnsCustom, { s.dnsCustom = it.trim() }, label = { Text("https://…/dns-query") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
        if (s.dns != "off") Group(Modifier.padding(top = 10.dp)) {
            SettingSwitch(Icons.Rounded.Dns, "Strict mode", "Never fall back to your network's DNS (some Wi-Fi sign-in pages may not open)", s.dnsStrict, tint = Coral) { s.dnsStrict = it }
        }
        SectionTitle("History and tabs")
        Group {
            SettingSwitch(Icons.Rounded.History, "Keep history", "Saved only on this phone. Private and Tor tabs never keep any.", s.history) { s.history = it }
            Divider()
            SettingSwitch(Icons.Rounded.Tab, "Reopen tabs on start", null, s.restoreTabs, tint = Cyan) { s.restoreTabs = it }
            Divider()
            SettingSwitch(Icons.Rounded.DataSaverOn, "Data saver", when (s.dataSaver) { "mobile" -> "No pictures on mobile data"; "always" -> "No pictures, ever"; else -> "Off" }, s.dataSaver != "off", tint = Mint) {
                s.dataSaver = if (it) "mobile" else "off"
            }
            if (s.dataSaver != "off") {
                Divider()
                ChoiceRow("Only on mobile data", null, s.dataSaver == "mobile", { s.dataSaver = "mobile" })
                ChoiceRow("Always", null, s.dataSaver == "always", { s.dataSaver = "always" })
            }
            Divider()
            SettingLink(Icons.Rounded.Delete, "Clear browsing data", "History, cookies, site data and cache", tint = Coral) { confirmClear = true }
        }
    }
    if (confirmClear) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmClear = false }, containerColor = T.tone.surface,
        title = { Text("Clear browsing data?", color = T.tone.ink) },
        text = { Text("Deletes history, cookies, site data and cache. Your bookmarks, passwords, Playlist and open tabs stay.", color = T.tone.muted) },
        confirmButton = {
            androidx.compose.material3.TextButton({
                confirmClear = false
                Prompts.toast("Clearing…")
                // Says it's done only once the engine and the history have both finished.
                Engine.scope.launch {
                    val ok = Tabs.awaitGecko(Engine.runtime.storageController.clearData(org.mozilla.geckoview.StorageController.ClearFlags.ALL))
                    val hist = withContext(Dispatchers.IO) { runCatching { TorusApp.instance.db.clearHistory() }.isSuccess }
                    s.visitedSites = emptySet()
                    Tabs.dataEpoch++
                    Prompts.toast(if (ok && hist) "Browsing data cleared" else "Some browsing data couldn't be cleared. Try again.")
                }
            }) { Text("Clear", color = Coral) }
        },
        dismissButton = { androidx.compose.material3.TextButton({ confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
fun SecuritySettings(activity: MainActivity) {
    val s = TorusApp.instance.settings
    Page("Security and VPN") {
        SectionTitle("VPN")
        Group {
            ChoiceRow("No rule", "Browse whether or not a VPN is on", s.vpnMode == "off", { s.vpnMode = "off" })
            Divider()
            ChoiceRow("Warn me when my VPN is off", "Shows a banner while no VPN is connected", s.vpnMode == "warn", { s.vpnMode = "warn" })
            Divider()
            ChoiceRow("Only browse with a VPN", "Pages won't load at all until a VPN is connected", s.vpnMode == "block", { s.vpnMode = "block" })
        }
        Note(if (NetWatch.vpn) "A VPN is connected right now." else "No VPN is connected right now. Torus Browser doesn't include a VPN; this works with any VPN app.")
        SectionTitle("App lock")
        Group {
            SettingSwitch(Icons.Rounded.Lock, "Lock Torus Browser", "Ask for your fingerprint, face or PIN each time you open it", s.lockApp, tint = Amber) {
                // Only turned on when the phone can actually ask.
                val problem = if (it) activity.lockProblem() else null
                if (problem != null) Prompts.toast(problem, long = true) else s.lockApp = it
            }
            Divider()
            SettingSwitch(Icons.Rounded.VisibilityOff, "Lock private tabs", "Ask before showing private tabs again", s.lockPrivate, tint = Violet, enabled = !s.lockApp) {
                val problem = if (it) activity.lockProblem() else null
                if (problem != null) Prompts.toast(problem, long = true) else s.lockPrivate = it
            }
            Divider()
            SettingSwitch(Icons.Rounded.Screenshot, "Allow screenshots in private tabs", "Off: private tabs can't be captured and look blank in recent apps", s.screenshotsInPrivate, tint = Cyan) { s.screenshotsInPrivate = it }
            Divider()
            SettingSwitch(Icons.Rounded.Lock, "Ask before Burn", "Off makes Burn instant from the menu, the command bar and the shortcut", s.burnConfirm, tint = Coral) { s.burnConfirm = it }
        }
        SectionTitle("Passwords")
        Group {
            SettingSwitch(Icons.Rounded.Key, "Offer to save passwords", "Kept only on this phone, encrypted", s.savePasswords, tint = Mint) { s.savePasswords = it }
            Divider()
            SettingLink(Icons.Rounded.Key, "Saved passwords", "${TorusApp.instance.passwords.logins.size} saved", tint = Mint) { UiState.go(Screen.Passwords) }
        }
    }
}

@Composable
fun SearchSettings() {
    val s = TorusApp.instance.settings
    Page("Search") {
        SectionTitle("Search engine")
        Group {
            for (e in SearchEngines.all) {
                ChoiceRow(e.name, e.blurb, s.searchEngine == e.id, { s.searchEngine = e.id }) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(e.color), contentAlignment = Alignment.Center) { Text(e.name.first().toString(), color = Color.White, fontSize = 15.sp) }
                }
                Divider()
            }
            ChoiceRow("Custom", "Any search address with %s where the words go", s.searchEngine == "custom", { s.searchEngine = "custom" })
        }
        if (s.searchEngine == "custom") {
            OutlinedTextField(s.customSearch, { s.customSearch = it.trim() }, label = { Text("https://example.com/search?q=%s") }, singleLine = true,
                isError = s.customSearch.isNotBlank() && !SearchEngines.validCustom(s.customSearch), modifier = Modifier.fillMaxWidth().padding(16.dp))
            Note(
                if (SearchEngines.validCustom(s.customSearch)) "Searches go to ${SearchEngines.customHost(s)}. Suggestions are never sent for a custom engine."
                else "Enter an address that starts with https:// and has %s where the words go. Until then nothing is searched.",
            )
        }
        SectionTitle("Suggestions")
        Group {
            val sugTo = SearchEngines.find(s.searchEngine)?.takeIf { it.suggest != null }
            SettingSwitch(Icons.Rounded.Search, "Search suggestions",
                if (sugTo == null) "Your search engine doesn't offer suggestions here, so nothing is sent."
                else "Shows suggestions as you type. Each letter you type is sent to ${sugTo.name}, so it's off by default. Never used in private or Tor tabs.",
                s.searchSuggestions, enabled = sugTo != null) { s.searchSuggestions = it }
        }
    }
}

@Composable
fun LookSettings() {
    val s = TorusApp.instance.settings
    Page("Look and layout") {
        SectionTitle("Theme")
        Group {
            ChoiceRow("Match the phone", null, s.theme == "system", { s.theme = "system" })
            Divider()
            ChoiceRow("Dark", null, s.theme == "dark", { s.theme = "dark" })
            Divider()
            ChoiceRow("Light", null, s.theme == "light", { s.theme = "light" })
        }
        SectionTitle("Address bar")
        Group {
            ChoiceRow("Bottom", "Easy to reach with one hand", s.barBottom, { s.barBottom = true })
            Divider()
            ChoiceRow("Top", null, !s.barBottom, { s.barBottom = false })
            Divider()
            SettingSwitch(null, "Hide the bar while scrolling", "Scroll up a little to bring it back", s.hideBarOnScroll) { s.hideBarOnScroll = it }
        }
        SectionTitle("New tab page")
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WallpaperNames.forEachIndexed { i, n ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { s.wallpaper = i }) {
                    val plain = T.tone.bg
                    Box(Modifier.size(84.dp, 140.dp).clip(RoundedCornerShape(16.dp)).border(if (s.wallpaper == i) 3.dp else 1.dp, if (s.wallpaper == i) Violet else T.tone.outline, RoundedCornerShape(16.dp))) {
                        Canvas(Modifier.fillMaxSize()) { drawWallpaper(i, 0.5f, plain) }
                    }
                    Text(n, color = if (s.wallpaper == i) T.tone.ink else T.tone.muted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Group {
            SettingSwitch(Icons.Rounded.Shield, "Show Shields+ stats", null, s.showStatsOnNewTab) { s.showStatsOnNewTab = it }
            Divider()
            SettingSwitch(Icons.Rounded.Newspaper, "News headlines", "Off by default. When on, headlines are fetched straight from each publisher you pick.", s.newsOn, tint = Cyan) { s.newsOn = it }
        }
        if (s.newsOn) {
            SectionTitle("News sources")
            Group {
                for (src in News.sources) {
                    SettingSwitch(null, src.name, null, src.id in s.newsSources) { on ->
                        s.newsSources = if (on) s.newsSources + src.id else s.newsSources - src.id
                        Engine.scope.launch { News.refresh() }
                    }
                }
            }
        }
        SectionTitle("Sound and touch")
        Group {
            SettingSwitch(Icons.Rounded.MusicNote, "Sounds", "A soft chime when the browser opens and a whoosh for Burn. Quiet when your phone is on silent or vibrate.", s.sounds, tint = Cyan) { s.sounds = it }
            Divider()
            SettingSwitch(Icons.Rounded.Vibration, "Vibration on touch", "A light tap when you flip a switch or burn", s.haptics) { s.haptics = it }
        }
        SectionTitle("Text size")
        Group {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.FormatSize, null, tint = Violet)
                Spacer(Modifier.width(12.dp))
                Slider(
                    s.textScale, { s.textScale = (Math.round(it * 10) / 10f) }, valueRange = 0.8f..1.6f, steps = 7, modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = Violet, activeTrackColor = Violet),
                )
                Spacer(Modifier.width(10.dp))
                Text("${(s.textScale * 100).toInt()}%", color = T.tone.ink)
            }
        }
    }
}

@Composable
fun SiteSettingsList() {
    val s = TorusApp.instance.settings
    Page("Site settings") {
        val sites = (s.keepSites + s.siteOff + s.jsOff + s.desktopSites + s.autoplayAllowed).toSortedSet()
        if (sites.isEmpty()) Note("Nothing here yet. Tap the shield in the address bar on any site to change its settings.")
        else Group {
            for (site in sites) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SiteTile(site, 34.dp, 10.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(site, color = T.tone.ink, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            s.keepSites -= site; s.siteOff -= site; s.jsOff -= site; s.desktopSites -= site; s.autoplayAllowed -= site
                        }) { Icon(Icons.Rounded.Delete, "Reset", tint = T.tone.muted) }
                    }
                    val tags = buildList {
                        if (site in s.keepSites) add("Keeps login")
                        if (site in s.siteOff) add("Shields off")
                        if (site in s.jsOff) add("JavaScript off")
                        if (site in s.desktopSites) add("Desktop site")
                        if (site in s.autoplayAllowed) add("Autoplay allowed")
                    }
                    Text(tags.joinToString(" · "), color = T.tone.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 46.dp))
                }
                Divider()
            }
        }
    }
}

@Composable
fun TorScreen() {
    Page("Tor") {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TorusMark(80.dp, glow = 0.3f)
            Spacer(Modifier.height(12.dp))
            Text(
                when (Tor.state) { Tor.State.READY -> "Tor is connected"; Tor.State.STARTING -> "Connecting… ${Tor.progress}%"; Tor.State.ERROR -> "Tor couldn't start"; else -> "Tor is off" },
                color = T.tone.ink, style = MaterialTheme.typography.titleLarge,
            )
            Text("Tor runs inside Torus Browser only while a Tor tab is open, and stops a minute after the last one closes.", color = T.tone.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
        }
        Group {
            SettingLink(TorOnion, "Open a Tor tab", tint = TorGreen) { Tabs.create(uk.jj.torusbrowser.engine.TabKind.TOR); UiState.home() }
            Divider()
            SettingLink(Icons.Rounded.Public, "Request new Tor circuits", "A new route for every site. Cookies and sign-ins stay until Tor tabs close.", tint = Violet) { Tor.requestNewCircuits() }
            Divider()
            SettingLink(Icons.Rounded.Delete, "Fresh Tor session", "Closes every Tor tab, with its cookies and sign-ins, so the next starts new", tint = Coral) {
                Prompts.show(uk.jj.torusbrowser.engine.Ask.Confirm(null, "Start a fresh Tor session?", "Every Tor tab closes, and its cookies and sign-ins are gone.", "Close Tor tabs", "Cancel") { b -> if (b == 0) Tor.freshSession() })
            }
        }
        SectionTitle("How Tor tabs protect you")
        Note("• Every request goes through Tor. If Tor isn't ready, the page waits rather than going round it.\n• Each site gets its own Tor route.\n• WebRTC, location, camera and microphone are off while any Tor tab is open.\n• Nothing is kept after the tab closes.\n• It's slower, and some sites block Tor.\n\nFor the strongest anonymity, use the official Tor Browser, which hides even more about your phone.")
    }
}

