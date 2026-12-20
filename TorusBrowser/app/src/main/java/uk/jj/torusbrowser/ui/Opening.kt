// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.torusbrowser.ui.theme.Cyan
import uk.jj.torusbrowser.ui.theme.Violet
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private class Comet(val r0: Float, val a0: Float, val spin: Float, val delay: Float, val col: Color)

private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun easeOut(x: Float) = 1f - (1f - x).pow(3)
private fun easeInOut(x: Float) = if (x < 0.5f) 4 * x * x * x else 1 - (-2 * x + 2).pow(3) / 2
private fun back(x: Float): Float { val c1 = 1.70158f; val c3 = c1 + 1; return 1 + c3 * (x - 1).pow(3) + c1 * (x - 1).pow(2) }

/**
 * The 2.5-second opening: light trails spiral in and become the torus ring,
 * the shield settles inside it, then the name appears. Tap to skip.
 */
@Composable
fun OpeningScreen(onDone: () -> Unit) {
    val time = remember { Animatable(0f) }
    val comets = remember {
        val r = Random(5)
        List(9) { i -> Comet(0.95f + 0.5f * r.nextFloat(), i * 40f + r.nextFloat() * 30f - 15f, 280f + r.nextFloat() * 140f, i * 45f + r.nextFloat() * 40f, if (i % 2 == 0) Violet else Cyan) }
    }
    val stars = remember {
        val r = Random(7)
        List(90) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) }
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        Sounds.opening(ctx)
        time.animateTo(2500f, tween(2500, easing = LinearEasing))
        onDone()
    }
    val t = time.value
    val out = 1f - seg(t, 2150f, 2500f)
    Box(
        Modifier.fillMaxSize().alpha(out)
            .background(Brush.radialGradient(listOf(Color(0xFF1A1446), Color(0xFF0B0C1E), Color(0xFF05060F))))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { Sounds.fadeOut(); onDone() }
            .semantics { contentDescription = "Torus Browser" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val c = Offset(w / 2, h * 0.44f)
            val s = min(w, h) * 0.42f
            val ringR = s * 0.38f

            // Starfield that twinkles and drifts toward the centre
            for ((x, y, z) in stars) {
                val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(t / 260f + z * 20f))
                val pull = easeInOut(seg(t, 0f, 1400f)) * 0.08f
                val px = x * w + (c.x - x * w) * pull
                val py = y * h + (c.y - y * h) * pull
                drawCircle(Color.White.copy(alpha = 0.55f * tw * z * seg(t, 0f, 400f)), radius = 0.6f + 1.6f * z, center = Offset(px, py))
            }

            // Glow building behind the ring
            val glowA = easeOut(seg(t, 300f, 1300f)) * (0.85f + 0.15f * sin(t / 180f))
            drawCircle(Brush.radialGradient(listOf(Violet.copy(alpha = 0.45f * glowA), Cyan.copy(alpha = 0.10f * glowA), Color.Transparent), c, s * 1.25f), s * 1.25f, c)

            // Comets of light spiral in from all round and settle into the ring
            val trailFade = 1f - seg(t, 1150f, 1450f)
            if (trailFade > 0f) for (k in comets) {
                val p = seg(t, k.delay, k.delay + 1150f - k.delay * 0.5f)
                if (p <= 0f) continue
                val intro = seg(p, 0f, 0.12f)
                val headGrow = 0.6f + 0.4f * easeOut(p)
                fun pos(q: Float): Offset {
                    val e = easeInOut(q.coerceIn(0f, 1f))
                    val r = ringR + (s * k.r0 - ringR) * (1f - e)
                    val a = (k.a0 + k.spin * e) * PI.toFloat() / 180f
                    return Offset(c.x + r * cos(a), c.y + r * sin(a))
                }
                val n = 26
                val lag = 0.22f
                var prev = pos(p - lag)
                for (j in 1..n) {
                    val f = j / n.toFloat()
                    val cur = pos(p - lag * (1f - f))
                    val hot = f * f * f
                    val col = androidx.compose.ui.graphics.lerp(k.col, Color.White, hot)
                    drawLine(col.copy(alpha = f.pow(1.6f) * 0.95f * trailFade * intro), prev, cur,
                        strokeWidth = (s * 0.004f + s * 0.022f * f) * headGrow, cap = StrokeCap.Round)
                    prev = cur
                }
                val head = prev
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f * trailFade * intro), k.col.copy(alpha = 0.45f * trailFade * intro), Color.Transparent), head, s * 0.06f), s * 0.06f, head)
            }

            // The ring and the shield
            val ring = easeOut(seg(t, 950f, 1500f))
            val shield = back(seg(t, 1300f, 1780f)).coerceAtLeast(0f)
            val rot = 360f * (1f - easeOut(seg(t, 950f, 1700f)))
            val markSize = s
            translateTo(c, markSize) {
                rotate(rot * 0.25f, pivot = Offset(markSize / 2, markSize / 2)) {
                    drawTorusMark(shield = min(1f, shield), ringSweep = ring, glow = glowA, rotation = rot)
                }
            }
            // A sweep of light across the finished mark
            val shine = seg(t, 1650f, 2050f)
            if (shine in 0.01f..0.99f) {
                val x = c.x - s * 0.6f + s * 1.2f * shine
                val disc = Path().apply { addOval(Rect(c, ringR + s * 0.08f)) }
                clipPath(disc) {
                    drawRect(
                        Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.28f), Color.Transparent), Offset(x - s * 0.15f, c.y - s), Offset(x + s * 0.15f, c.y + s)),
                        topLeft = Offset(c.x - s * 0.5f, c.y - s * 0.5f), size = Size(s, s),
                    )
                }
            }
            // A ripple as the shield lands
            val rip = seg(t, 1450f, 2100f)
            if (rip in 0.001f..0.999f) {
                val rr = ringR * (1.05f + 0.55f * easeOut(rip))
                drawCircle(
                    Brush.sweepGradient(listOf(Violet, Cyan, Violet), c), radius = rr, center = c,
                    alpha = 0.45f * (1f - rip), style = Stroke(width = s * 0.012f * (1f - rip) + 1f),
                )
            }
        }
        // Name and tagline
        val name = easeOut(seg(t, 1500f, 2000f))
        val tag = easeOut(seg(t, 1700f, 2150f))
        Column(Modifier.fillMaxSize().padding(bottom = 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(0.655f))
            Text(
                "Torus Browser",
                modifier = Modifier.alpha(name).offset(y = (14 * (1 - name)).dp),
                style = TextStyle(color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (6f * (1 - name) - 0.5f).sp, textAlign = TextAlign.Center),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "PRIVATE BY DESIGN",
                modifier = Modifier.alpha(tag * 0.85f),
                style = TextStyle(
                    brush = Brush.horizontalGradient(listOf(Color(0xFFC4B5FD), Color(0xFF67E8F9))),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (3.5f + 2f * (1 - tag)).sp,
                ),
            )
            Spacer(Modifier.weight(0.345f))
            Text("torusapps.com", Modifier.alpha(tag * 0.45f).padding(bottom = 36.dp), color = Color.White, fontSize = 12.sp, letterSpacing = 1.sp)
        }
    }
}

private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.translateTo(
    center: Offset, box: Float, block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit,
) {
    val left = center.x - box / 2
    val top = center.y - box / 2
    drawContext.transform.translate(left, top)
    val old = drawContext.size
    drawContext.size = Size(box, box)
    try { block() } finally {
        drawContext.size = old
        drawContext.transform.translate(-left, -top)
    }
}

@Suppress("unused") private fun unused() = max(0, 1)
