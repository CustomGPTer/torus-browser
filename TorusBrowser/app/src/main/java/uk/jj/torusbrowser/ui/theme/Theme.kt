// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Violet = Color(0xFF8B5CF6)
val Cyan = Color(0xFF22D3EE)
val Indigo = Color(0xFF6366F1)
val Coral = Color(0xFFF97066)
val Mint = Color(0xFF34D399)
val Amber = Color(0xFFFDB022)
val TorPurple = Color(0xFFA06BFF)
val TorGreen = Color(0xFF4ADE80)
val PrivatePurple = Color(0xFF7C3AED)

val Accent = Brush.linearGradient(listOf(Violet, Cyan))
val AccentH = Brush.horizontalGradient(listOf(Violet, Cyan))
val TorBrush = Brush.horizontalGradient(listOf(TorPurple, TorGreen))

@Immutable
data class Tone(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    val outline: Color,
    val ink: Color,
    val muted: Color,
    val faint: Color,
    val dark: Boolean,
)

val DarkTone = Tone(
    bg = Color(0xFF090B17), surface = Color(0xFF11142A), surface2 = Color(0xFF181C38), surface3 = Color(0xFF222748),
    outline = Color(0xFF2A2F58), ink = Color(0xFFEEF0FF), muted = Color(0xFF9AA0C8), faint = Color(0xFF5C6290), dark = true,
)
val LightTone = Tone(
    bg = Color(0xFFF4F5FC), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFEEF0FA), surface3 = Color(0xFFE3E6F6),
    outline = Color(0xFFD9DCF0), ink = Color(0xFF101330), muted = Color(0xFF5B6185), faint = Color(0xFF9EA3C4), dark = false,
)
/** Private tabs: deep purple, so you always know where you are. */
val PrivateTone = Tone(
    bg = Color(0xFF0D0820), surface = Color(0xFF171033), surface2 = Color(0xFF22174A), surface3 = Color(0xFF2D2060),
    outline = Color(0xFF3B2B78), ink = Color(0xFFF1EDFF), muted = Color(0xFFB4A8E0), faint = Color(0xFF6E62A0), dark = true,
)
/** Tor tabs: purple with a green edge. */
val TorTone = Tone(
    bg = Color(0xFF0A0A1A), surface = Color(0xFF14122C), surface2 = Color(0xFF1E1A40), surface3 = Color(0xFF29224F),
    outline = Color(0xFF3A2F70), ink = Color(0xFFF0EEFF), muted = Color(0xFFB0A8D8), faint = Color(0xFF6A629C), dark = true,
)

val LocalTone = staticCompositionLocalOf { DarkTone }

object T {
    val tone: Tone @Composable get() = LocalTone.current
}

private fun scheme(t: Tone): ColorScheme = if (t.dark) darkColorScheme(
    primary = Violet, onPrimary = Color.White, secondary = Cyan, onSecondary = Color(0xFF00222A),
    background = t.bg, onBackground = t.ink, surface = t.surface, onSurface = t.ink,
    surfaceVariant = t.surface2, onSurfaceVariant = t.muted, outline = t.outline, error = Coral,
    surfaceContainer = t.surface, surfaceContainerHigh = t.surface2, surfaceContainerHighest = t.surface3,
    surfaceContainerLow = t.surface, surfaceContainerLowest = t.bg,
) else lightColorScheme(
    primary = Color(0xFF6D3FE0), onPrimary = Color.White, secondary = Color(0xFF0891B2), onSecondary = Color.White,
    background = t.bg, onBackground = t.ink, surface = t.surface, onSurface = t.ink,
    surfaceVariant = t.surface2, onSurfaceVariant = t.muted, outline = t.outline, error = Color(0xFFD92D20),
    surfaceContainer = t.surface, surfaceContainerHigh = t.surface2, surfaceContainerHighest = t.surface3,
    surfaceContainerLow = t.surface, surfaceContainerLowest = t.bg,
)

private val Type = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
)

@Composable
fun TorusTheme(theme: String, override: Tone? = null, content: @Composable () -> Unit) {
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val tone = override ?: if (dark) DarkTone else LightTone
    CompositionLocalProvider(LocalTone provides tone) {
        MaterialTheme(colorScheme = scheme(tone), typography = Type, content = content)
    }
}
