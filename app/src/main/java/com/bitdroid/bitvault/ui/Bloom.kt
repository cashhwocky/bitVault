package com.bitdroid.bitvault.ui

import android.content.res.Configuration
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// ------------------------------------------------------------------------------------ colors

/** Material You tones from the wallpaper, same family as bitHome's Bloom. */
data class Tones(
    val dark: Boolean,
    val bg: Color, val card: Color, val card2: Color,
    val text: Color, val sub: Color,
    val bar: Color, val barInk: Color,
    val pill: Color, val onPill: Color,
    val tonal: Color, val onTonal: Color,
    val danger: Color,
)

@Composable
fun tones(): Tones {
    val ctx = LocalContext.current
    val conf = LocalConfiguration.current
    return remember(conf) {
        val dark = (conf.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        fun g(id: Int, fb: Long) = runCatching { Color(ctx.getColor(id)) }.getOrElse { Color(fb) }
        if (dark) Tones(
            true,
            bg = g(android.R.color.system_neutral1_900, 0xFF1C1B1F), card = g(android.R.color.system_accent2_800, 0xFF332D41), card2 = g(android.R.color.system_accent2_700, 0xFF4A4458),
            text = g(android.R.color.system_neutral1_50, 0xFFF4EFF4), sub = g(android.R.color.system_neutral2_300, 0xFFCAC4D0),
            bar = g(android.R.color.system_accent2_700, 0xFF4A4458), barInk = g(android.R.color.system_accent2_100, 0xFFE8DEF8),
            pill = g(android.R.color.system_accent1_200, 0xFFD0BCFF), onPill = g(android.R.color.system_accent1_800, 0xFF381E72),
            tonal = g(android.R.color.system_accent3_700, 0xFF633B48), onTonal = g(android.R.color.system_accent3_100, 0xFFFFD8E4),
            danger = Color(0xFFFFB4AB),
        ) else Tones(
            false,
            bg = g(android.R.color.system_accent2_50, 0xFFF6EDFF), card = g(android.R.color.system_accent2_100, 0xFFE8DEF8), card2 = g(android.R.color.system_accent2_200, 0xFFCCC2DC),
            text = g(android.R.color.system_neutral1_900, 0xFF1C1B1F), sub = g(android.R.color.system_neutral2_600, 0xFF625B71),
            bar = g(android.R.color.system_accent2_200, 0xFFCCC2DC), barInk = g(android.R.color.system_accent2_800, 0xFF332D41),
            pill = g(android.R.color.system_accent1_600, 0xFF6750A4), onPill = g(android.R.color.system_accent1_0, 0xFFFFFFFF),
            tonal = g(android.R.color.system_accent3_100, 0xFFFFD8E4), onTonal = g(android.R.color.system_accent3_800, 0xFF492532),
            danger = Color(0xFFBA1A1A),
        )
    }
}

// ------------------------------------------------------------------------------------ shapes

/** The Material 3 Expressive scalloped "cookie". */
class CookieShape(private val lobes: Int = 9, private val depth: Float = 0.07f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = Path()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r0 = minOf(cx, cy)
        val steps = 180
        for (i in 0..steps) {
            val th = 2.0 * PI * i / steps
            val r = r0 * (1f - depth + depth * cos(lobes * th).toFloat())
            val x = cx + r * cos(th).toFloat()
            val y = cy + r * sin(th).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return Outline.Generic(p)
    }
}

/** Rounded pill whose edge ripples like a cookie while [wave] > 0 (the bitMessages slider). */
private class WavyPill(private val wave: Float, private val phase: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = Path()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val steps = 160
        for (i in 0..steps) {
            val t = 2 * PI * i / steps
            val c = cos(t)
            val s = sin(t)
            val r = (abs(c).pow(4.0) + abs(s).pow(4.0)).pow(-0.25)
            val w = 1.0 + wave * cos(9 * t + phase)
            val x = cx + (size.width / 2f) * (c * r * w).toFloat()
            val y = cy + (size.height / 2f) * (s * r * w).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return Outline.Generic(p)
    }
}

/** Squish on press, spring back. */
fun Modifier.squish(enabled: Boolean = true, onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = this.composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.9f else 1f, spring(0.45f, 600f), label = "sq")
    val base = this.graphicsLayer { scaleX = s; scaleY = s }
    if (onLongClick != null) {
        base.combinedClickable(interactionSource = src, indication = null, enabled = enabled, onLongClick = onLongClick, onClick = onClick)
    } else base.clickable(src, indication = null, enabled = enabled, onClick = onClick)
}

// ------------------------------------------------------------------------------------ tab bar

class Tab(val glyph: G, val label: String)

/**
 * The bitHome / bitMessages slider: a floating tonal bar with a pill on the selected tab. Drag
 * along it and the pill follows your finger with a rippling cookie edge, then snaps to the
 * nearest tab. Only the selected tab shows its label. The cookie on the right is [action].
 * [progress] is the live pager position, so swiping pages slides the pill along with you.
 */
@Composable
fun SliderTabBar(
    tabs: List<Tab>,
    selected: Int,
    progress: Float,
    onSelect: (Int) -> Unit,
    actionGlyph: G,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = tones()
    val view = LocalView.current
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val barShape = RoundedCornerShape(30.dp)
    Row(
        modifier.fillMaxWidth().navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BoxWithConstraints(
            Modifier.weight(1f).height(66.dp)
                .shadow(14.dp, barShape, ambientColor = Color(0x66000000), spotColor = Color(0x80000000))
                .clip(barShape).background(t.bar.copy(alpha = 0.97f)).padding(7.dp),
        ) {
            val density = LocalDensity.current
            val tabW = with(density) { maxWidth.toPx() } / tabs.size
            val x = remember { Animatable(selected * tabW) }
            var dragging by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            LaunchedEffect(progress, tabW) {
                if (!dragging) x.snapTo(progress.coerceIn(0f, tabs.lastIndex.toFloat()) * tabW)
            }
            val wave by animateFloatAsState(if (dragging) 0.07f else 0f, spring(dampingRatio = 0.5f, stiffness = 300f), label = "wave")
            val phase by rememberInfiniteTransition(label = "ripple")
                .animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(900, easing = LinearEasing)), label = "phase")
            val hover = (x.value / tabW).roundToInt().coerceIn(0, tabs.lastIndex)
            Box(
                Modifier.offset { IntOffset(x.value.roundToInt(), 0) }
                    .width(with(density) { tabW.toDp() }).fillMaxHeight()
                    .graphicsLayer { val s2 = 1f + wave * 0.8f; scaleX = s2; scaleY = s2 }
                    .clip(WavyPill(wave, phase))
                    .background(t.pill),
            )
            Row(
                Modifier.fillMaxSize().pointerInput(tabs.size, tabW) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            val target = (x.value / tabW).roundToInt().coerceIn(0, tabs.lastIndex)
                            dragging = false
                            scope.launch { x.animateTo(target * tabW, spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow)) }
                            if (target != currentSelected) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            currentOnSelect(target)
                        },
                        onDragCancel = {
                            dragging = false
                            scope.launch { x.animateTo(currentSelected * tabW) }
                        },
                    ) { change, dx ->
                        change.consume()
                        scope.launch { x.snapTo((x.value + dx).coerceIn(0f, tabW * tabs.lastIndex)) }
                    }
                },
            ) {
                tabs.forEachIndexed { i, tab ->
                    val on = i == hover
                    Row(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).squish {
                            if (i != selected) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onSelect(i)
                        },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Glyph(tab.glyph, if (on) t.onPill else t.barInk, 21.dp)
                        AnimatedVisibility(on, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                            Row {
                                Spacer(Modifier.width(7.dp))
                                Text(tab.label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = t.onPill, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier.size(66.dp).squish(onClick = onAction)
                .shadow(14.dp, CookieShape(4, 0.2f), ambientColor = Color(0x66000000), spotColor = Color(0x80000000))
                .clip(CookieShape(4, 0.2f)).background(t.pill),
            contentAlignment = Alignment.Center,
        ) { Glyph(actionGlyph, t.onPill, 26.dp) }
    }
}

// ------------------------------------------------------------------------------------ glyphs

enum class G { LOCK, UNLOCK, FINGER, PLUS, PHOTO, VIDEO, FILE, GEAR, BACK, TRASH, RESTORE, CHECK, PLAY, PAUSE, BACKSPACE, SHIELD, OPEN, CLOSE }

/** Line icons drawn in code, crisp at any size (same style as bitHome's glyphs). */
@Composable
fun Glyph(kind: G, color: Color, size: Dp = 20.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val sw = w * 0.09f
        val st = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun o(x: Float, y: Float) = Offset(x * w, y * w)
        fun p(vararg pts: Float): Path = Path().apply {
            moveTo(pts[0] * w, pts[1] * w)
            var i = 2
            while (i < pts.size) { lineTo(pts[i] * w, pts[i + 1] * w); i += 2 }
        }
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, o(x1, y1), o(x2, y2), sw, StrokeCap.Round)
        when (kind) {
            G.LOCK, G.UNLOCK -> {
                drawRoundRect(color, o(0.2f, 0.44f), Size(0.6f * w, 0.42f * w), CornerRadius(0.1f * w), style = st)
                val shackle = Path().apply {
                    moveTo(0.32f * w, 0.44f * w)
                    lineTo(0.32f * w, 0.32f * w)
                    cubicTo(0.32f * w, 0.1f * w, 0.68f * w, 0.1f * w, 0.68f * w, 0.32f * w)
                    if (kind == G.LOCK) lineTo(0.68f * w, 0.44f * w)
                }
                drawPath(shackle, color, style = st)
                drawCircle(color, sw * 0.8f, o(0.5f, 0.63f))
            }
            G.FINGER -> {
                for (k in 0..3) {
                    val r = (0.12f + k * 0.1f) * w
                    drawArc(color, 200f, 140f + k * 8f, false, Offset(0.5f * w - r, 0.56f * w - r), Size(r * 2, r * 2), style = st)
                }
                line(0.5f, 0.5f, 0.5f, 0.74f)
            }
            G.PLUS -> { line(0.5f, 0.24f, 0.5f, 0.76f); line(0.24f, 0.5f, 0.76f, 0.5f) }
            G.PHOTO -> {
                drawRoundRect(color, o(0.14f, 0.2f), Size(0.72f * w, 0.6f * w), CornerRadius(0.12f * w), style = st)
                drawPath(p(0.2f, 0.72f, 0.42f, 0.5f, 0.56f, 0.62f, 0.66f, 0.54f, 0.8f, 0.7f), color, style = st)
                drawCircle(color, 0.06f * w, o(0.65f, 0.36f))
            }
            G.VIDEO -> {
                drawRoundRect(color, o(0.12f, 0.26f), Size(0.52f * w, 0.48f * w), CornerRadius(0.1f * w), style = st)
                drawPath(p(0.64f, 0.44f, 0.86f, 0.32f, 0.86f, 0.68f, 0.64f, 0.56f), color, style = st)
            }
            G.FILE -> {
                drawPath(p(0.26f, 0.14f, 0.58f, 0.14f, 0.76f, 0.32f, 0.76f, 0.86f, 0.26f, 0.86f, 0.26f, 0.14f), color, style = st)
                drawPath(p(0.56f, 0.15f, 0.56f, 0.34f, 0.75f, 0.34f), color, style = st)
            }
            G.GEAR -> {
                drawCircle(color, 0.13f * w, o(0.5f, 0.5f), style = st)
                for (k in 0 until 8) {
                    val a = k * PI.toFloat() / 4f
                    line(0.5f + 0.25f * cos(a), 0.5f + 0.25f * sin(a), 0.5f + 0.36f * cos(a), 0.5f + 0.36f * sin(a))
                }
                drawCircle(color, 0.26f * w, o(0.5f, 0.5f), style = Stroke(sw * 0.8f))
            }
            G.BACK -> drawPath(p(0.6f, 0.22f, 0.32f, 0.5f, 0.6f, 0.78f), color, style = st)
            G.CLOSE -> { line(0.27f, 0.27f, 0.73f, 0.73f); line(0.73f, 0.27f, 0.27f, 0.73f) }
            G.TRASH -> {
                drawPath(p(0.28f, 0.32f, 0.33f, 0.82f, 0.67f, 0.82f, 0.72f, 0.32f), color, style = st)
                line(0.2f, 0.3f, 0.8f, 0.3f)
                drawPath(p(0.4f, 0.3f, 0.43f, 0.18f, 0.57f, 0.18f, 0.6f, 0.3f), color, style = st)
            }
            G.RESTORE -> {
                drawPath(p(0.22f, 0.56f, 0.22f, 0.8f, 0.78f, 0.8f, 0.78f, 0.56f), color, style = st)
                line(0.5f, 0.64f, 0.5f, 0.18f)
                drawPath(p(0.32f, 0.36f, 0.5f, 0.18f, 0.68f, 0.36f), color, style = st)
            }
            G.OPEN -> {
                drawPath(p(0.5f, 0.2f, 0.2f, 0.2f, 0.2f, 0.8f, 0.8f, 0.8f, 0.8f, 0.5f), color, style = st)
                line(0.46f, 0.54f, 0.82f, 0.18f)
                drawPath(p(0.58f, 0.18f, 0.82f, 0.18f, 0.82f, 0.42f), color, style = st)
            }
            G.CHECK -> drawPath(p(0.22f, 0.52f, 0.42f, 0.72f, 0.8f, 0.3f), color, style = st)
            G.PLAY -> drawPath(p(0.32f, 0.2f, 0.32f, 0.8f, 0.8f, 0.5f, 0.32f, 0.2f), color)
            G.PAUSE -> {
                drawRoundRect(color, o(0.28f, 0.22f), Size(0.14f * w, 0.56f * w), CornerRadius(0.04f * w))
                drawRoundRect(color, o(0.58f, 0.22f), Size(0.14f * w, 0.56f * w), CornerRadius(0.04f * w))
            }
            G.BACKSPACE -> {
                drawPath(p(0.34f, 0.24f, 0.86f, 0.24f, 0.86f, 0.76f, 0.34f, 0.76f, 0.12f, 0.5f, 0.34f, 0.24f), color, style = st)
                line(0.48f, 0.38f, 0.7f, 0.62f); line(0.7f, 0.38f, 0.48f, 0.62f)
            }
            G.SHIELD -> {
                drawPath(Path().apply {
                    moveTo(0.5f * w, 0.12f * w)
                    lineTo(0.8f * w, 0.24f * w)
                    cubicTo(0.8f * w, 0.56f * w, 0.68f * w, 0.76f * w, 0.5f * w, 0.88f * w)
                    cubicTo(0.32f * w, 0.76f * w, 0.2f * w, 0.56f * w, 0.2f * w, 0.24f * w)
                    close()
                }, color, style = st)
                drawPath(p(0.36f, 0.5f, 0.47f, 0.61f, 0.65f, 0.4f), color, style = st)
            }
        }
    }
}
