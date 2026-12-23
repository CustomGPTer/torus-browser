// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.data.Bookmark
import uk.jj.torusbrowser.data.DownloadItem
import uk.jj.torusbrowser.data.HistoryItem
import uk.jj.torusbrowser.engine.Downloads
import uk.jj.torusbrowser.engine.Prompts
import uk.jj.torusbrowser.ui.theme.Coral
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.Violet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun host(url: String) = runCatching { Uri.parse(url).host ?: "" }.getOrDefault("").removePrefix("www.")

@Composable
private fun SearchField(q: String, hint: String, onChange: (String) -> Unit) {
    Row(
        Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp)).background(T.tone.surface2).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = T.tone.muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        androidx.compose.foundation.text.BasicTextField(
            q, onChange, singleLine = true, modifier = Modifier.weight(1f),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = T.tone.ink), cursorBrush = androidx.compose.ui.graphics.SolidColor(Violet),
            decorationBox = { inner -> Box { if (q.isEmpty()) Text(hint, color = T.tone.faint); inner() } },
        )
        if (q.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Clear", tint = T.tone.muted) }
    }
}

@Composable
private fun Empty(title: String, sub: String) {
    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TorusMark(70.dp, glow = 0.2f, shield = 0.6f)
        Spacer(Modifier.height(14.dp))
        Text(title, color = T.tone.ink, style = MaterialTheme.typography.titleMedium)
        Text(sub, color = T.tone.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

// ---- Bookmarks --------------------------------------------------------------------
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookmarksScreen(activity: MainActivity) {
    val db = TorusApp.instance.db
    var q by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf<String?>(null) }
    var list by remember { mutableStateOf<List<Bookmark>>(emptyList()) }
    var folders by remember { mutableStateOf<List<String>>(emptyList()) }
    var edit by remember { mutableStateOf<Bookmark?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick, folder) {
        withContext(Dispatchers.IO) { list = db.bookmarks(folder); folders = db.folders() }
        UiState.bookmarkEdit?.let { u -> list.firstOrNull { it.url == u }?.let { edit = it }; UiState.bookmarkEdit = null }
    }
    Page("Bookmarks") {
        SearchField(q, "Search bookmarks") { q = it }
        if (folders.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("All", folder == null) { folder = null }
            for (f in folders) Chip(f, folder == f) { folder = if (folder == f) null else f }
        }
        val shown = list.filter { q.isBlank() || it.title.contains(q, true) || it.url.contains(q, true) }
        if (shown.isEmpty()) Empty("No bookmarks yet", "Tap Bookmark in the menu to save a page here. Bookmarks stay on this phone.")
        else Group(Modifier.padding(top = 8.dp)) {
            for (b in shown) {
                Row(
                    Modifier.fillMaxWidth().combinedClickable(onClick = { activity.openFromLibrary(b.url) }, onLongClick = { edit = b }).padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SiteTile(host(b.url), 38.dp, 12.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(b.title.ifBlank { host(b.url) }, color = T.tone.ink, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text((if (b.folder.isNotBlank()) b.folder + " · " else "") + host(b.url), color = T.tone.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    IconButton(onClick = { edit = b }) { Icon(Icons.Rounded.Edit, "Edit", tint = T.tone.faint, modifier = Modifier.size(20.dp)) }
                }
            }
        }
    }
    edit?.let { b ->
        var title by remember(b.id) { mutableStateOf(b.title) }
        var url by remember(b.id) { mutableStateOf(b.url) }
        var fold by remember(b.id) { mutableStateOf(b.folder) }
        AlertDialog(
            onDismissRequest = { edit = null }, containerColor = T.tone.surface,
            title = { Text("Edit bookmark", color = T.tone.ink) },
            text = {
                Column {
                    OutlinedTextField(title, { title = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(url, { url = it }, label = { Text("Address") }, singleLine = true)
                    OutlinedTextField(fold, { fold = it }, label = { Text("Folder (optional)") }, singleLine = true)
                }
            },
            confirmButton = { TextButton({ db.updateBookmark(b.id, title, url, fold.trim()); edit = null; tick++ }) { Text("Save", color = Violet) } },
            dismissButton = { TextButton({ db.removeBookmarkId(b.id); edit = null; tick++; Prompts.toast("Bookmark deleted") }) { Text("Delete", color = Coral) } },
        )
    }
}

// ---- History ------------------------------------------------------------------------
@Composable
fun HistoryScreen(activity: MainActivity) {
    val db = TorusApp.instance.db
    var q by remember { mutableStateOf("") }
    var list by remember { mutableStateOf<List<HistoryItem>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(q, tick) { list = withContext(Dispatchers.IO) { db.history(q, 500) } }
    val day = SimpleDateFormat("EEEE d MMMM", Locale.UK)
    val time = SimpleDateFormat("HH:mm", Locale.UK)
    Page("History", action = { IconButton(onClick = { confirm = true }) { Icon(Icons.Rounded.DeleteSweep, "Clear history", tint = T.tone.ink) } }) {
        SearchField(q, "Search history") { q = it }
        if (!TorusApp.instance.settings.history) Note("History is switched off in Settings › Privacy and data.")
        if (list.isEmpty()) Empty("No history", "Pages you visit in normal tabs appear here. Private and Tor tabs never do.")
        for ((d, items) in list.groupBy { day.format(Date(it.last)) }) {
            SectionTitle(d)
            Group {
                for (h in items) Row(Modifier.fillMaxWidth().clickable { activity.openFromLibrary(h.url) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SiteTile(host(h.url), 34.dp, 10.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(h.title.ifBlank { host(h.url) }, color = T.tone.ink, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(time.format(Date(h.last)) + " · " + host(h.url), color = T.tone.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    IconButton(onClick = { db.deleteHistory(h.url); tick++ }) { Icon(Icons.Rounded.Close, "Remove", tint = T.tone.faint, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false }, containerColor = T.tone.surface,
            title = { Text("Clear history", color = T.tone.ink) },
            text = {
                Column {
                    // "Today" starts at midnight here; "Last 24 hours" is a rolling day.
                    val midnight = java.util.Calendar.getInstance().apply {
                        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    val now = System.currentTimeMillis()
                    for ((label, since) in listOf("Last hour" to now - 3600_000L, "Today" to midnight, "Last 24 hours" to now - 86_400_000L, "Last 7 days" to now - 7 * 86_400_000L, "Everything" to 0L)) {
                        Text(label, color = T.tone.ink, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                            db.clearHistory(since); confirm = false; tick++; Prompts.toast("History cleared")
                        }.padding(14.dp))
                    }
                }
            },
            confirmButton = {}, dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
        )
    }
}

// ---- Downloads ----------------------------------------------------------------------
@Composable
fun DownloadsScreen(activity: MainActivity) {
    val db = TorusApp.instance.db
    val ctx = LocalContext.current
    var list by remember { mutableStateOf<List<DownloadItem>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick, Downloads.running.size, Downloads.epoch) { list = withContext(Dispatchers.IO) { db.downloads() } }
    Page("Downloads", action = { IconButton(onClick = { db.clearDownloads(); tick++ }) { Icon(Icons.Rounded.DeleteSweep, "Clear list", tint = T.tone.ink) } }) {
        if (list.isEmpty()) Empty("No downloads", "Files you download go to your phone's Downloads folder and are listed here.")
        else Group(Modifier.padding(top = 8.dp)) {
            for (d in list) {
                val pct = Downloads.running[d.id]
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = d.status == 1) { Downloads.open(ctx, Uri.parse(d.uri), d.mime) }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBubble(Icons.Rounded.InsertDriveFile, if (d.status == 2) Coral else Violet)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.name, color = T.tone.ink, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when {
                                pct != null -> if (pct >= 0) "$pct%" else "Downloading…"
                                d.status == 2 -> "Didn't finish" + (if (d.url.startsWith("http")) " · tap Retry" else "")
                                d.status == 0 -> "Interrupted"
                                else -> formatBytes(d.size) + " · " + host(d.url)
                            },
                            color = if (d.status == 2 && pct == null) Coral else T.tone.muted, style = MaterialTheme.typography.bodySmall,
                        )
                        if (pct != null) LinearProgressIndicator(progress = { (pct.coerceAtLeast(0)) / 100f }, color = Violet, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    when {
                        pct != null -> TextButton({ Downloads.cancel(d.id) }) { Text("Cancel", color = Coral) }
                        d.status == 2 && d.url.startsWith("http") -> TextButton({ Downloads.retry(d); tick++ }) { Text("Retry", color = Violet) }
                    }
                    IconButton(onClick = { db.removeDownload(d.id); tick++ }, enabled = pct == null) { Icon(Icons.Rounded.Close, "Remove from list", tint = T.tone.faint) }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Group { SettingLink(Icons.Rounded.FolderOpen, "Open Downloads folder") {
            runCatching { ctx.startActivity(android.content.Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } }
    }
}

// ---- Passwords ----------------------------------------------------------------------
@Composable
fun PasswordsScreen(activity: MainActivity) {
    val pw = TorusApp.instance.passwords
    val ctx = LocalContext.current
    var unlocked by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    // Leaving the app hides the passwords again and asks once more on return.
    LaunchedEffect(UiState.hideSecrets) { if (unlocked) { unlocked = false; shown = null } }
    fun auth() {
        val a = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        // Shown only after Android confirms it's you; never because the check couldn't run.
        problem = activity.lockProblem()
        if (problem != null) return
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked = true }
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Show saved passwords").setAllowedAuthenticators(a).build())
    }
    LaunchedEffect(Unit) { auth() }
    Page("Passwords") {
        if (pw.unreadable) Note("Your saved passwords couldn't be read just now, so nothing new is saved over them. Try again after unlocking the phone; they haven't been changed.")
        if (!unlocked) {
            Empty("Passwords are locked", problem ?: "Unlock with your fingerprint, face or PIN to see them.")
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { GradientButton("Unlock") { auth() } }
            return@Page
        }
        SearchField(q, "Search passwords") { q = it }
        val list = pw.logins.filter { q.isBlank() || it.origin.contains(q, true) || it.username.contains(q, true) }.sortedBy { host(it.origin) }
        if (list.isEmpty()) Empty("No saved passwords", "When you sign in to a site, Torus Browser offers to keep the password here, encrypted on this phone.")
        else Group(Modifier.padding(top = 8.dp)) {
            for (l in list) {
                val open = shown == l.guid
                Column(Modifier.fillMaxWidth().clickable { shown = if (open) null else l.guid }.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SiteTile(host(l.origin), 36.dp, 11.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(host(l.origin), color = T.tone.ink, style = MaterialTheme.typography.bodyLarge)
                            Text(l.username.ifBlank { "(no username)" }, color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(if (open) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null, tint = T.tone.faint)
                    }
                    if (open) Row(Modifier.padding(start = 48.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(l.password, color = T.tone.ink, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = ClipData.newPlainText("password", l.password)
                            clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                            cm.setPrimaryClip(clip)
                            Prompts.toast("Password copied")
                        }) { Icon(Icons.Rounded.ContentCopy, "Copy", tint = Violet) }
                        IconButton(onClick = { pw.remove(l.guid); Prompts.toast("Password deleted") }) { Icon(Icons.Rounded.Delete, "Delete", tint = Coral) }
                    }
                }
            }
        }
        Note("Passwords never leave this phone. They're encrypted with a key held in Android's secure keystore.")
    }
}
