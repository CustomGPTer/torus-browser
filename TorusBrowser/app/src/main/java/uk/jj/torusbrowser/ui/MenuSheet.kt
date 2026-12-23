// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ChromeReaderMode
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.jj.torusbrowser.BuildConfig
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.engine.BrowserTab
import uk.jj.torusbrowser.engine.Prompts
import uk.jj.torusbrowser.engine.Reader
import uk.jj.torusbrowser.engine.TabKind
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.engine.Tor
import uk.jj.torusbrowser.media.Playlist
import uk.jj.torusbrowser.torus.TorusLinks
import uk.jj.torusbrowser.ui.theme.AccentH
import uk.jj.torusbrowser.ui.theme.Amber
import uk.jj.torusbrowser.ui.theme.Coral
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.TorGreen
import uk.jj.torusbrowser.ui.theme.Violet

fun newerThan(a: String, b: String): Boolean {
    val x = a.split('.').map { it.toIntOrNull() ?: 0 }
    val y = b.split('.').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(x.size, y.size)) {
        val d = (x.getOrElse(i) { 0 }) - (y.getOrElse(i) { 0 })
        if (d != 0) return d > 0
    }
    return false
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuSheet(activity: MainActivity) {
    val tab = Tabs.current
    val s = TorusApp.instance.settings
    val ctx = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var bookmarked by remember { mutableStateOf(false) }
    LaunchedEffect(tab?.url) { bookmarked = tab != null && withContext(Dispatchers.IO) { TorusApp.instance.db.isBookmarked(tab.url) } }
    fun close() { UiState.menu = false }
    val web = tab != null && !tab.isHome && tab.url.startsWith("http")

    ModalBottomSheet(onDismissRequest = ::close, sheetState = sheet, containerColor = T.tone.surface, dragHandle = {
        Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(40.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(T.tone.outline))
    }) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            // Page controls
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                // The same rule as the phone's Back (history, then the tab that opened this one).
                RoundAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tab?.canBack == true || (tab?.opener != null && tab.opener in Tabs.tabs)) { close(); activity.goBack() }
                RoundAction(Icons.AutoMirrored.Rounded.ArrowForward, "Forward", tab?.canForward == true) { tab?.session?.goForward(); close() }
                RoundAction(if (tab?.loading == true && !tab.isHome) Icons.Rounded.Close else Icons.Rounded.Refresh, if (tab?.loading == true && !tab.isHome) "Stop" else "Reload", tab != null && !tab.isHome) {
                    if (tab?.loading == true) tab.session.stop() else tab?.session?.reload(); close()
                }
                RoundAction(if (bookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, if (bookmarked) "Saved" else "Bookmark", web && tab?.isPrivate != true, active = bookmarked) {
                    val t = tab ?: return@RoundAction
                    if (bookmarked) { TorusApp.instance.db.removeBookmark(t.url); Prompts.toast("Bookmark removed") }
                    else { TorusApp.instance.db.addBookmark(t.url, t.title); Prompts.toast("Bookmarked", "Edit") { UiState.bookmarkEdit = t.url; UiState.go(Screen.Bookmarks) } }
                    bookmarked = !bookmarked
                }
                RoundAction(Icons.Rounded.Share, "Share", web) {
                    val t = tab ?: return@RoundAction
                    activity.share(uk.jj.torusbrowser.engine.Cleaner.clean(t.url)); close()
                }
            }
            val latest = s.latestVersion
            if (latest.isNotBlank() && newerThan(latest, BuildConfig.VERSION_NAME)) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AccentH)
                        .clickable { close(); activity.openInApp(TorusLinks.PAGE) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.SystemUpdate, null, tint = Color.White)
                    Spacer(Modifier.width(10.dp))
                    Text("Update available: Torus Browser $latest", color = Color.White, style = MaterialTheme.typography.titleSmall)
                }
            }
            if (tab?.isTor == true) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(T.tone.surface2)
                        .clickable { close(); Tor.requestNewCircuits { tab.session.reload() } }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(TorOnion, null, tint = TorGreen)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Request new Tor circuits", color = T.tone.ink, style = MaterialTheme.typography.titleSmall)
                        Text(if (Tor.state == Tor.State.READY) "Connected through Tor" else "Connecting… ${Tor.progress}%", color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val tiles = buildList {
                add(Tile(Icons.Rounded.Add, "New tab") { Tabs.create(TabKind.NORMAL); UiState.command = true })
                add(Tile(Icons.Rounded.VisibilityOff, "Private tab") { Tabs.create(TabKind.PRIVATE); UiState.command = true })
                add(Tile(TorOnion, "Tor tab", TorGreen) { Tabs.create(TabKind.TOR) })
                add(Tile(Icons.Rounded.Search, "Find in page", enabled = web) { UiState.find = true })
                add(Tile(Icons.AutoMirrored.Rounded.ChromeReaderMode, "Reader", enabled = web) {
                    tab?.let { Reader.open(it) { ok -> if (!ok) Prompts.toast("This page has no article to show in Reader") } }
                })
                add(Tile(Icons.AutoMirrored.Rounded.VolumeUp, "Read aloud", enabled = web || tab?.isReader == true) { tab?.let { Reader.speak(it, null) } })
                add(Tile(Icons.Rounded.Translate, "Translate", enabled = web) { tab?.let { translateNow(it) } })
                add(Tile(Icons.Rounded.DesktopWindows, if (tab?.desktop == true) "Mobile site" else "Desktop site", enabled = web) { tab?.let { Tabs.setDesktop(it, !it.desktop) } })
                add(Tile(Icons.Rounded.ContentCopy, "Copy clean link", enabled = web) {
                    val t = tab ?: return@Tile
                    val clean = uk.jj.torusbrowser.engine.Cleaner.clean(t.url)
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("link", clean))
                    Prompts.toast(if (clean != t.url) "Copied without tracking codes" else "Link copied")
                })
                add(Tile(Icons.Rounded.PlaylistAdd, "Save media", enabled = web) { tab?.let { Playlist.saveFrom(it) } })
                add(Tile(Icons.Rounded.AddToHomeScreen, "Add to home screen", enabled = web && tab?.isPrivate != true) { tab?.let { pin(ctx, it) } })
                add(Tile(Icons.Rounded.AutoAwesome, "Assistant", enabled = tab != null) { UiState.assistantSheet = true })
                add(Tile(Icons.Rounded.Bookmarks, "Bookmarks") { UiState.go(Screen.Bookmarks) })
                add(Tile(Icons.Rounded.History, "History") { UiState.go(Screen.History) })
                add(Tile(Icons.Rounded.Download, "Downloads") { UiState.go(Screen.Downloads) })
                add(Tile(Icons.Rounded.PlaylistPlay, "Playlist") { UiState.go(Screen.Playlist) })
                add(Tile(Icons.Rounded.Key, "Passwords") { UiState.go(Screen.Passwords) })
                add(Tile(Icons.Rounded.Extension, "Add-ons") { UiState.go(Screen.AddOns) })
                add(Tile(Icons.Rounded.Insights, "Privacy Report") { UiState.go(Screen.Report) })
                add(Tile(Icons.Rounded.Settings, "Settings") { UiState.go(Screen.Settings) })
            }
            for (row in tiles.chunked(4)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    for (t in row) TileView(t, Modifier.weight(1f)) { close(); t.run() }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (uk.jj.torusbrowser.engine.AddOns.actions.isNotEmpty() && tab != null) {
                SectionTitle("Add-ons")
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((ext, action) in uk.jj.torusbrowser.engine.AddOns.actions) {
                        Box(Modifier.clip(RoundedCornerShape(50)).background(T.tone.surface2).clickable { close(); action.click() }.padding(horizontal = 14.dp, vertical = 9.dp)) {
                            Text(action.title ?: ext.metaData.name ?: "Add-on", color = T.tone.ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(52.dp).clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(Coral, Amber))).clickable { close(); UiState.askBurn() },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.LocalFireDepartment, null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("Burn: close everything and wipe", color = Color.White, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

private class Tile(val icon: ImageVector, val label: String, val tint: Color = Violet, val enabled: Boolean = true, val run: () -> Unit)

@Composable
private fun TileView(t: Tile, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).clickable(enabled = t.enabled, onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(T.tone.surface2), contentAlignment = Alignment.Center) {
            Icon(t.icon, null, tint = if (t.enabled) t.tint else T.tone.faint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(t.label, color = if (t.enabled) T.tone.ink else T.tone.faint, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, enabled: Boolean, active: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(50)).background(if (active) AccentH else Brush.linearGradient(listOf(T.tone.surface2, T.tone.surface2))),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = if (active) Color.White else if (enabled) T.tone.ink else T.tone.faint) }
        Spacer(Modifier.height(4.dp))
        Text(label, color = if (enabled) T.tone.muted else T.tone.faint, style = MaterialTheme.typography.labelSmall)
    }
}

private fun translateNow(tab: BrowserTab) {
    val tr = tab.session.sessionTranslation ?: return
    val from = tab.translateFrom
    val to = java.util.Locale.getDefault().language.ifBlank { "en" }
    if (from == null) {
        Prompts.toast("Translating to ${java.util.Locale.getDefault().displayLanguage} on this phone…")
        tr.translate(org.mozilla.geckoview.TranslationsController.SessionTranslation.TranslationPair("", to),
            org.mozilla.geckoview.TranslationsController.SessionTranslation.TranslationOptions.Builder().downloadModel(true).build())
            .accept({}, { Prompts.toast("This page can't be translated on the phone yet") })
    } else tr.translate(from, to, org.mozilla.geckoview.TranslationsController.SessionTranslation.TranslationOptions.Builder().downloadModel(true).build())
}

private fun pin(ctx: Context, tab: BrowserTab) {
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(ctx)) { Prompts.toast("Your home screen doesn't allow shortcuts"); return }
    val host = tab.host.removePrefix("www.")
    val bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val hue = (kotlin.math.abs(host.hashCode()) % 360).toFloat()
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.6f, 0.75f))
    c.drawCircle(96f, 96f, 96f, p)
    p.color = android.graphics.Color.WHITE; p.textSize = 96f; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
    c.drawText((host.firstOrNull()?.uppercaseChar() ?: '•').toString(), 96f, 130f, p)
    val info = ShortcutInfoCompat.Builder(ctx, "site_" + host.hashCode())
        .setShortLabel(tab.title.ifBlank { host }.take(24))
        .setIcon(IconCompat.createWithBitmap(bmp))
        .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse(tab.url)).setPackage(ctx.packageName))
        .build()
    ShortcutManagerCompat.requestPinShortcut(ctx, info, null)
}
