// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.mozilla.geckoview.GeckoSession.ContentDelegate.ContextElement
import uk.jj.torusbrowser.engine.Ask
import uk.jj.torusbrowser.engine.Cleaner
import uk.jj.torusbrowser.engine.Downloads
import uk.jj.torusbrowser.engine.Prompts
import uk.jj.torusbrowser.engine.TabKind
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.ui.theme.Amber
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.TorGreen
import uk.jj.torusbrowser.ui.theme.Violet

@Composable
fun Dialogs(activity: MainActivity) {
    if (UiState.crashNote) { CrashNoteDialog(activity); return }
    if (UiState.covered) return
    // Only a request from the tab on screen (or from the app itself) is shown; others wait their turn.
    val cur = Tabs.current
    val a = Prompts.queue.firstOrNull { it.tab == null || it.tab === cur } ?: return
    // Each request gets fresh fields: nothing typed or ticked for one site carries into the next.
    androidx.compose.runtime.key(a) { AskView(activity, a) }
}

@Composable
private fun AskView(activity: MainActivity, a: Ask) {
    fun done() = Prompts.done(a)
    when (a) {
        is Ask.Alert -> Simple(a.title, a.message, "OK", null, { a.done(); done() }, { a.done(); done() })
        is Ask.Confirm -> Simple(a.title, a.message, a.yes, a.no, { a.done(0); done() }, { a.done(1); done() })
        is Ask.Text -> TextAsk(a) { done() }
        is Ask.Auth -> AuthAsk(a) { done() }
        is Ask.Choice -> ChoiceAsk(a) { done() }
        is Ask.Permission -> PermissionAsk(a) { done() }
        is Ask.SaveLogin -> Simple(
            if (a.update) "Update password for ${a.host}?" else "Save password for ${a.host}?",
            (if (a.user.isNotBlank()) "${a.user}\n\n" else "") + "Saved only on this phone, encrypted with a key Android keeps locked away.",
            if (a.update) "Update" else "Save", "Not now", { a.done(true); done() }, { a.done(false); done() }, Icons.Rounded.Key,
        )
        is Ask.PickLogin -> PickAsk(a) { done() }
        is Ask.AddOn -> AddOnAsk(a) { done() }
        is Ask.Download -> Simple(
            "Download ${a.name}?",
            (if (a.size >= 0) formatBytes(a.size) + " · " else "") + a.mime + "\n" +
                if (a.tab?.isPrivate == true) "Saved to your phone's shared Downloads folder, where other apps and the files app can see it. It stays after this ${if (a.tab.isTor) "Tor" else "private"} tab closes and isn't added to the downloads list."
                else "Saved to your Downloads folder.",
            "Download", "Cancel",
            { a.done(true); done() }, { a.done(false); done() }, Icons.Rounded.Download,
        )
        is Ask.Menu -> ContextMenu(activity, a) { done() }
    }
}

@Composable
private fun Simple(title: String, msg: String, yes: String, no: String?, onYes: () -> Unit, onNo: () -> Unit, icon: ImageVector? = null) {
    AlertDialog(
        onDismissRequest = onNo, containerColor = T.tone.surface, shape = RoundedCornerShape(26.dp),
        icon = icon?.let { { Icon(it, null, tint = Violet) } },
        title = { Text(title, color = T.tone.ink, style = MaterialTheme.typography.titleLarge) },
        text = { Text(msg, color = T.tone.muted, modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onYes) { Text(yes, color = Violet) } },
        dismissButton = no?.let { { TextButton(onNo) { Text(it, color = T.tone.muted) } } },
    )
}

@Composable
private fun TextAsk(a: Ask.Text, done: () -> Unit) {
    var v by remember { mutableStateOf(a.value) }
    AlertDialog(
        onDismissRequest = { a.done(null); done() }, containerColor = T.tone.surface, shape = RoundedCornerShape(26.dp),
        title = { Text(a.title, color = T.tone.ink) },
        text = { Column { if (a.message.isNotBlank()) Text(a.message, color = T.tone.muted); Spacer(Modifier.size(8.dp)); OutlinedTextField(v, { v = it }, singleLine = true) } },
        confirmButton = { TextButton({ a.done(v); done() }) { Text("OK", color = Violet) } },
        dismissButton = { TextButton({ a.done(null); done() }) { Text("Cancel", color = T.tone.muted) } },
    )
}

@Composable
private fun AuthAsk(a: Ask.Auth, done: () -> Unit) {
    var u by remember { mutableStateOf("") }
    var p by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { a.done(null, null); done() }, containerColor = T.tone.surface, shape = RoundedCornerShape(26.dp),
        icon = { Icon(Icons.Rounded.Key, null, tint = Violet) },
        title = { Text("Sign in to ${a.host}", color = T.tone.ink) },
        text = {
            Column {
                if (a.message.isNotBlank()) Text(a.message, color = T.tone.muted)
                if (!a.onlyPassword) OutlinedTextField(u, { u = it }, label = { Text("Username") }, singleLine = true)
                OutlinedTextField(p, { p = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, autoCorrectEnabled = false))
            }
        },
        confirmButton = { TextButton({ a.done(u, p); done() }) { Text("Sign in", color = Violet) } },
        dismissButton = { TextButton({ a.done(null, null); done() }) { Text("Cancel", color = T.tone.muted) } },
    )
}

@Composable
private fun ChoiceAsk(a: Ask.Choice, done: () -> Unit) {
    val picked = remember { mutableStateListOf<String>().apply { addAll(a.items.filter { it.selected && it.items == null }.map { it.id }) } }
    AlertDialog(
        onDismissRequest = { a.done(null); done() }, containerColor = T.tone.surface, shape = RoundedCornerShape(26.dp),
        title = if (a.title.isNotBlank()) { { Text(a.title, color = T.tone.ink) } } else null,
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                for (c in a.items) {
                    if (c.separator) { Divider(); continue }
                    if (c.items != null) { Text(c.label, color = T.tone.muted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)); continue }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = !c.disabled) {
                            if (a.multiple) { if (c.id in picked) picked.remove(c.id) else picked.add(c.id) }
                            else { a.done(listOf(c)); done() }
                        }.padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(c.label, color = if (c.disabled) T.tone.faint else T.tone.ink, modifier = Modifier.weight(1f))
                        if (c.id in picked) Icon(Icons.Rounded.Check, null, tint = Violet)
                    }
                }
            }
        },
        confirmButton = { if (a.multiple) TextButton({ a.done(a.items.filter { it.id in picked }); done() }) { Text("Done", color = Violet) } },
        dismissButton = { TextButton({ a.done(null); done() }) { Text("Cancel", color = T.tone.muted) } },
    )
}

@Composable
private fun PermissionAsk(a: Ask.Permission, done: () -> Unit) {
    var remember by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { a.done(false, false); done() }, containerColor = T.tone.surface, shape = RoundedCornerShape(26.dp),
        icon = { Icon(Icons.Rounded.LocationOn, null, tint = Amber) },
        title = { Text("Allow ${a.host.removePrefix("www.")} to ${a.what}?", color = T.tone.ink) },
        text = {
            Row(Modifier.clickable { remember = !remember }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(remember, { remember = it }, enabled = a.tab?.isPrivate != true, colors = CheckboxDefaults.colors(checkedColor = Violet))
                Text(if (a.tab?.isPrivate == true) "Private tabs never remember this" else "Remember for this site", color = T.tone.muted)
            }
        },
        confirmButton = { TextButton({ a.done(true, remember); done() }) { Text("Allow", color = Violet) } },
        dismissButton = { TextButton({ a.done(false, remember); done() }) { Text("Block", color = T.tone.muted) } },
    )
}

@Composable
private fun PickAsk(a: Ask.PickLogin, done: () -> Unit) {
    AlertDialog(
        onDismissRequest = { a.done(null); done() }, containerColor = T.tone.surface, shape = RoundedCornerShape(26.dp),
        title = { Text(a.host, color = T.tone.ink) },
        text = {
            Column {
                a.users.forEachIndexed { i, u ->
                    Text(u, color = T.tone.ink, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { a.done(i); done() }.padding(12.dp))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton({ a.done(null); done() }) { Text("Cancel", color = T.tone.muted) } },
    )
}

@Composable
private fun AddOnAsk(a: Ask.AddOn, done: () -> Unit) {
    AlertDialog(
        onDismissRequest = { a.done(false); done() }, containerColor = T.tone.surface, shape = RoundedCornerShape(26.dp),
        icon = { Icon(Icons.Rounded.Extension, null, tint = Violet) },
        title = { Text(a.title ?: "Add ${a.name}?", color = T.tone.ink) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                Text(if (a.title != null) "It is asking to also be able to:" else "It will be able to:", color = T.tone.muted)
                for (p in a.permissions) Text("•  $p", color = T.tone.ink, modifier = Modifier.padding(top = 6.dp))
                Text("\nAdd-ons aren't checked by Torus. Only add ones you trust.", color = Amber, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton({ a.done(true); done() }) { Text(if (a.title != null) "Allow" else "Add", color = Violet) } },
        dismissButton = { TextButton({ a.done(false); done() }) { Text("Cancel", color = T.tone.muted) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContextMenu(activity: MainActivity, a: Ask.Menu, done: () -> Unit) {
    val e = a.element
    val tab = a.tab
    val ctx = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val link = e.linkUri
    val src = e.srcUri
    fun copy(text: String, what: String) {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(what, text))
        Prompts.toast("$what copied")
    }
    ModalBottomSheet(onDismissRequest = done, sheetState = sheet, containerColor = T.tone.surface) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 10.dp)) {
            Text(
                link ?: src ?: e.title ?: "", color = T.tone.muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            if (link != null) {
                MenuRow(Icons.AutoMirrored.Rounded.OpenInNew, "Open in new tab") {
                    val made = Tabs.create(tab?.kind ?: TabKind.NORMAL, link, select = false, opener = tab)
                    // Switch goes to exactly the tab just opened, if it's still open.
                    Prompts.toast("Opened in a new tab", "Switch") { if (made in Tabs.tabs) Tabs.select(made) else Prompts.toast("That tab was closed") }
                    done()
                }
                if (tab?.kind != TabKind.PRIVATE) MenuRow(Icons.Rounded.VisibilityOff, "Open in private tab") { Tabs.create(TabKind.PRIVATE, link, opener = tab); done() }
                if (tab?.kind != TabKind.TOR) MenuRow(TorOnion, "Open in Tor tab", TorGreen) { Tabs.create(TabKind.TOR, link, opener = tab); done() }
                MenuRow(Icons.Rounded.ContentCopy, "Copy clean link") { copy(Cleaner.clean(link), "Link"); done() }
                MenuRow(Icons.Rounded.Share, "Share link") { activity.share(Cleaner.clean(link)); done() }
                if (tab?.isTor != true) MenuRow(Icons.Rounded.Download, "Download link") { Downloads.fetch(link, tab?.isPrivate == true, tab); done() }
            }
            if (src != null && e.type == ContextElement.TYPE_IMAGE) {
                MenuRow(Icons.Rounded.Image, "Open image in new tab") { Tabs.create(tab?.kind ?: TabKind.NORMAL, src, opener = tab); done() }
                if (tab?.isTor != true) MenuRow(Icons.Rounded.Download, "Save image") { Downloads.fetch(src, tab?.isPrivate == true, tab); done() }
                MenuRow(Icons.Rounded.ContentCopy, "Copy image address") { copy(src, "Image address"); done() }
            }
            if (src != null && (e.type == ContextElement.TYPE_VIDEO || e.type == ContextElement.TYPE_AUDIO)) {
                if (tab != null && !tab.isTor) MenuRow(Icons.Rounded.PlaylistAdd, "Save to Playlist") { uk.jj.torusbrowser.media.Playlist.saveFrom(tab); done() }
                MenuRow(Icons.Rounded.ContentCopy, "Copy media address") { copy(src, "Address"); done() }
            }
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, text: String, tint: Color = T.tone.ink, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(text, color = T.tone.ink, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun ToastHost() {
    val t = Prompts.toast
    LaunchedEffect(t) { if (t != null) { delay(if (t.long) 12000 else if (t.action != null) 4500 else 2800); if (Prompts.toast === t) Prompts.toast = null } }
    val bottom = uk.jj.torusbrowser.TorusApp.instance.settings.barBottom
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = if (bottom) 76.dp else 18.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(t != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            val cur = t ?: Prompts.Toast("")
            Row(
                Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF23264A)).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(cur.text, color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false).padding(vertical = 8.dp))
                if (cur.action != null) {
                    Spacer(Modifier.width(8.dp))
                    TextButton({ cur.onAction?.invoke(); Prompts.toast = null }) { Text(cur.action, color = Color(0xFFC4B5FD)) }
                } else Spacer(Modifier.width(10.dp))
            }
        }
    }
}

/** The note from the last unexpected close: shown first, copied only if you choose, deleted when you like. */
@Composable
private fun CrashNoteDialog(activity: MainActivity) {
    val ctx = LocalContext.current
    val note = remember { uk.jj.torusbrowser.data.CrashNote.peek(ctx) }
    if (note == null) { LaunchedEffect(Unit) { UiState.crashNote = false }; return }
    AlertDialog(
        onDismissRequest = { UiState.crashNote = false }, containerColor = T.tone.surface, shape = RoundedCornerShape(26.dp),
        title = { Text("Last unexpected close", color = T.tone.ink) },
        text = {
            Column {
                Text("Kept only on this phone, with web addresses and other personal details taken out. Copy it to pass it on, or delete it.", color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.size(8.dp))
                Text(note, color = T.tone.ink, style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()))
            }
        },
        confirmButton = { TextButton({
            val clip = ClipData.newPlainText("Torus Browser crash details", note)
            clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
            Prompts.toast("Copied")
            UiState.crashNote = false
        }) { Text("Copy", color = Violet) } },
        dismissButton = { TextButton({ uk.jj.torusbrowser.data.CrashNote.clear(ctx); UiState.crashNote = false; Prompts.toast("Deleted") }) { Text("Delete", color = T.tone.muted) } },
    )
}
