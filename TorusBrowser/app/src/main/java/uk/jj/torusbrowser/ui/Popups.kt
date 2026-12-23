// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.torusbrowser.engine.BlockedPopup
import uk.jj.torusbrowser.engine.BrowserTab
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.ui.theme.Mint
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.Violet

/**
 * The quiet pop-up count: a small window icon and number beside the shield, shown only while
 * the page in this tab has stopped a pop-up. Nothing else happens when one is stopped: no
 * message, sound, vibration, new tab or change of focus.
 */
@Composable
fun PopupCount(tab: BrowserTab?) {
    val n = tab?.blockedPopups?.size ?: 0
    if (tab == null || n == 0) return
    val label = "$n blocked pop-up" + (if (n == 1) "" else "s") + ". Review requests."
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).clickable { UiState.popups = true }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(Mint.copy(alpha = 0.22f)).padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.FilterNone, null, tint = T.tone.ink, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (n > 9) "9+" else "$n", color = T.tone.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

fun popupReason(p: BlockedPopup): String = when (p.reason) {
    "no-tap" -> "Opened without a tap"
    "blank" -> "New window with no address yet"
    "unchecked" -> "Couldn't be checked in time"
    "malware" -> "Dangerous site rule"
    "trackers" -> "Tracking rule"
    "annoyances" -> "Annoyance rule"
    else -> "Advertising rule"
}

/** The pop-ups stopped on this page, each with Allow once or Dismiss. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PopupSheet(tab: BrowserTab) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val list = tab.blockedPopups.toList()
    LaunchedEffect(list.isEmpty()) { if (list.isEmpty()) UiState.popups = false }
    ModalBottomSheet(onDismissRequest = { UiState.popups = false }, sheetState = sheet, containerColor = T.tone.surface) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(
                "Pop-ups from " + tab.host.removePrefix("www.").ifEmpty { "this page" },
                color = T.tone.ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            Text(
                "Stopped quietly. Nothing opens unless you allow it, and only this once.",
                color = T.tone.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.size(8.dp))
            PopupRows(list)
        }
    }
}

@Composable
fun PopupRows(list: List<BlockedPopup>) {
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        for (p in list) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(p.host.ifEmpty { "No address yet" }, color = T.tone.ink, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(popupReason(p), color = T.tone.muted, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(Violet).clickable { UiState.popups = false; Tabs.allowPopup(p) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) { Text("Allow once", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelLarge) }
                    Box(
                        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(T.tone.surface2).clickable { Tabs.dismissPopup(p) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) { Text("Dismiss", color = T.tone.ink, style = MaterialTheme.typography.labelLarge) }
                }
            }
        }
    }
}
