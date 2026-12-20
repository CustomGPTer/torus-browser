// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.torusbrowser.ui.theme.AccentH
import uk.jj.torusbrowser.ui.theme.Cyan
import uk.jj.torusbrowser.ui.theme.T
import uk.jj.torusbrowser.ui.theme.Violet
import java.util.Locale
import kotlin.math.abs

/** The Torus Browser mark: a glowing torus ring holding a shield. */
@Composable
fun TorusMark(size: Dp, modifier: Modifier = Modifier, shield: Float = 1f, ringSweep: Float = 1f, glow: Float = 0.6f) {
    Canvas(modifier.size(size)) { drawTorusMark(shield, ringSweep, glow) }
}

fun DrawScope.drawTorusMark(shield: Float, ringSweep: Float, glow: Float, rotation: Float = 0f) {
    val s = this.size.minDimension
    val c = Offset(this.size.width / 2, this.size.height / 2)
    val r = s * 0.38f
    val w = s * 0.15f
    val sweep = Brush.sweepGradient(listOf(Violet, Cyan, Color(0xFF7DD3FC), Violet), c)
    if (glow > 0f) {
        drawCircle(Brush.radialGradient(listOf(Violet.copy(alpha = 0.35f * glow), Color.Transparent), c, r * 1.6f), r * 1.6f, c)
    }
    // A deep disc inside the ring, as on the app icon, so the white shield reads on light screens too
    if (shield > 0f) drawCircle(Brush.radialGradient(listOf(Color(0xFF2A2163), Color(0xFF15123A)), c, r), (r - w / 2f) * (0.6f + 0.4f * shield.coerceAtMost(1f)), c, alpha = shield.coerceAtMost(1f))
    drawArc(
        brush = sweep, startAngle = -90f + rotation, sweepAngle = 360f * ringSweep, useCenter = false,
        topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(width = w, cap = androidx.compose.ui.graphics.StrokeCap.Round),
    )
    // soft inner highlight gives the ring its "torus" depth
    drawArc(
        color = Color.White.copy(alpha = 0.18f * ringSweep), startAngle = 200f + rotation, sweepAngle = 110f * ringSweep, useCenter = false,
        topLeft = Offset(c.x - r + w * 0.22f, c.y - r + w * 0.22f), size = Size((r - w * 0.22f) * 2, (r - w * 0.22f) * 2),
        style = Stroke(width = w * 0.28f, cap = androidx.compose.ui.graphics.StrokeCap.Round),
    )
    if (shield > 0f) {
        val sh = s * 0.34f * (0.7f + 0.3f * shield)
        val top = c.y - sh * 0.52f
        val p = Path().apply {
            moveTo(c.x, top)
            cubicTo(c.x + sh * 0.28f, top + sh * 0.10f, c.x + sh * 0.42f, top + sh * 0.12f, c.x + sh * 0.42f, top + sh * 0.12f)
            lineTo(c.x + sh * 0.42f, top + sh * 0.48f)
            cubicTo(c.x + sh * 0.42f, top + sh * 0.80f, c.x + sh * 0.18f, top + sh * 0.95f, c.x, top + sh * 1.05f)
            cubicTo(c.x - sh * 0.18f, top + sh * 0.95f, c.x - sh * 0.42f, top + sh * 0.80f, c.x - sh * 0.42f, top + sh * 0.48f)
            lineTo(c.x - sh * 0.42f, top + sh * 0.12f)
            cubicTo(c.x - sh * 0.42f, top + sh * 0.12f, c.x - sh * 0.28f, top + sh * 0.10f, c.x, top)
            close()
        }
        drawPath(p, Brush.verticalGradient(listOf(Color.White.copy(alpha = shield), Color(0xFFCFC2FF).copy(alpha = shield)), top, top + sh))
    }
}

@Composable
fun GradientButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (enabled) AccentH else Brush.horizontalGradient(listOf(T.tone.surface3, T.tone.surface3)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(50)).border(1.dp, T.tone.outline, RoundedCornerShape(50)).clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = T.tone.ink, style = MaterialTheme.typography.titleMedium) }
}

@Composable
fun Card(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), content: @Composable () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(22.dp)).background(T.tone.surface).padding(padding)) { content() }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(Locale.UK), modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelSmall, color = T.tone.muted, letterSpacing = 1.2.sp,
    )
}

@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(T.tone.surface)) { content() }
}

@Composable
fun IconBubble(icon: ImageVector, tint: Color = Violet, size: Dp = 36.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(11.dp)).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.56f))
    }
}

@Composable
fun SettingSwitch(icon: ImageVector?, title: String, sub: String? = null, checked: Boolean, tint: Color = Violet, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val change: (Boolean) -> Unit = { on ->
        if (uk.jj.torusbrowser.TorusApp.instance.settings.haptics)
            haptic.performHapticFeedback(if (on) androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOn else androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOff)
        onChange(on)
    }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { change(!checked) }.padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { IconBubble(icon, tint); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) T.tone.ink else T.tone.faint)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = T.tone.muted)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked, onCheckedChange = change, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = Violet, checkedThumbColor = Color.White, uncheckedTrackColor = T.tone.surface3, uncheckedBorderColor = T.tone.outline),
        )
    }
}

@Composable
fun SettingLink(icon: ImageVector?, title: String, sub: String? = null, value: String? = null, tint: Color = Violet, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { IconBubble(icon, tint); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = T.tone.ink)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = T.tone.muted)
        }
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = T.tone.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp).width(120.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = T.tone.faint)
    }
}

@Composable
fun ChoiceRow(title: String, sub: String? = null, selected: Boolean, onClick: () -> Unit, leading: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) { leading(); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = T.tone.ink)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = T.tone.muted)
        }
        val a by animateFloatAsState(if (selected) 1f else 0f, label = "sel")
        Box(Modifier.size(24.dp).clip(CircleShape).background(if (selected) AccentH else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
            .border(if (selected) 0.dp else 2.dp, T.tone.outline, CircleShape), contentAlignment = Alignment.Center) {
            if (a > 0f) Icon(Icons.Rounded.Check, null, tint = Color.White.copy(alpha = a), modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
fun Divider() { Box(Modifier.padding(start = 66.dp).fillMaxWidth().height(1.dp).background(T.tone.outline.copy(alpha = 0.5f))) }

/** A coloured letter tile for a site. Used instead of fetching icons, so nothing is downloaded behind your back. */
@Composable
fun SiteTile(host: String, size: Dp = 44.dp, corner: Dp = 14.dp) {
    val h = host.removePrefix("www.")
    val letter = h.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "•"
    val hue = (abs(h.hashCode()) % 360).toFloat()
    val a = Color.hsl(hue, 0.62f, 0.56f)
    val b = Color.hsl((hue + 40f) % 360f, 0.70f, 0.46f)
    Box(Modifier.size(size).clip(RoundedCornerShape(corner)).background(Brush.linearGradient(listOf(a, b))), contentAlignment = Alignment.Center) {
        // An address made of numbers (a router, a home server) gets a globe rather than a stray digit.
        if (h.isEmpty() || h.all { it.isDigit() || it == '.' || it == ':' || it == '[' || it == ']' })
            Icon(Icons.Rounded.Public, null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
        else Text(letter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
    }
}

@Composable
fun RowScope.Chip(text: String, selected: Boolean, color: Color = Violet, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (selected) color.copy(alpha = 0.22f) else T.tone.surface2)
            .border(1.dp, if (selected) color else Color.Transparent, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(text, color = if (selected) T.tone.ink else T.tone.muted, style = MaterialTheme.typography.labelLarge) }
}

fun formatCount(n: Long): String = when {
    n >= 1_000_000 -> String.format(Locale.UK, "%.1fM", n / 1_000_000.0)
    n >= 10_000 -> String.format(Locale.UK, "%.0fk", n / 1000.0)
    n >= 1000 -> String.format(Locale.UK, "%,d", n)
    else -> n.toString()
}

fun formatBytes(b: Long): String = when {
    b < 0 -> "Unknown size"
    b >= 1L shl 30 -> String.format(Locale.UK, "%.1f GB", b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> String.format(Locale.UK, "%.1f MB", b / (1L shl 20).toDouble())
    b >= 1024 -> String.format(Locale.UK, "%.0f KB", b / 1024.0)
    else -> "$b bytes"
}

/** Blocked items to time saved: about 0.05 s of loading each (estimate). */
fun timeSaved(blocked: Long): String {
    val secs = blocked * 50 / 1000
    return when {
        secs >= 3600 -> "${secs / 3600}h ${(secs % 3600) / 60}m"
        secs >= 60 -> "${secs / 60}m"
        else -> "${secs}s"
    }
}

/** Blocked items to data saved: about 25 KB each (estimate). */
fun dataSaved(blocked: Long): String = if (blocked == 0L) "0 MB" else formatBytes(blocked * 25 * 1024)

/** The Tor onion, drawn for Torus (layers within layers, like Tor's three relays). */
val TorOnion: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder("TorOnion", 24.dp, 24.dp, 24f, 24f).apply {
        val ink = androidx.compose.ui.graphics.SolidColor(Color.Black)
        // outer bulb
        addPath(
            androidx.compose.ui.graphics.vector.PathParser().parsePathString(
                "M12,2.6 C12.7,4.4 14.3,5.6 16.1,6.8 C18.6,8.5 20,10.8 20,13.6 C20,18 16.4,21.4 12,21.4 C7.6,21.4 4,18 4,13.6 C4,10.8 5.4,8.5 7.9,6.8 C9.7,5.6 11.3,4.4 12,2.6 Z",
            ).toNodes(),
            stroke = ink, strokeLineWidth = 1.8f, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        // middle layer
        addPath(
            androidx.compose.ui.graphics.vector.PathParser().parsePathString(
                "M12,8.1 C14.7,9.1 16.5,11.1 16.5,13.8 C16.5,16.5 14.5,18.4 12,18.4 C9.5,18.4 7.5,16.5 7.5,13.8 C7.5,11.1 9.3,9.1 12,8.1 Z",
            ).toNodes(),
            stroke = ink, strokeLineWidth = 1.6f, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        // core
        addPath(
            androidx.compose.ui.graphics.vector.PathParser().parsePathString(
                "M12,11.3 C13.3,11.9 13.9,12.8 13.9,14 C13.9,15.1 13,15.9 12,15.9 C11,15.9 10.1,15.1 10.1,14 C10.1,12.8 10.7,11.9 12,11.3 Z",
            ).toNodes(),
            fill = ink,
        )
    }.build()
}
