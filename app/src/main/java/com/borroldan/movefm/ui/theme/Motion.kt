package com.borroldan.movefm.ui.theme

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.MotionDurationScale
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.delay

/*
 * Small, cheap animations shared by the pages. Each runs once (or only while something loads), and
 * Compose stops them when the phone's "Remove animations" setting is on.
 */

private const val ENTRANCE_MS = 220
private const val ENTRANCE_STEP_MS = 45L
private const val ENTRANCE_MAX_INDEX = 6

/** The most time one frame of the entrance moves it on: two frames at 60 a second. */
private const val MAX_STEP_NS = 33_000_000L

/** Cards that appear this soon after the logo leaves (their data was quick) still make an entrance. */
private const val ENTRANCE_GRACE_MS = 700L

/**
 * The card's entrance when the app opens: it fades in and rises 16 dp, [index] steps after the
 * first. Cards that appear later, or after a rotation, are shown at once.
 */
fun Modifier.entrance(index: Int): Modifier = composed {
    val appearance = LocalAppearance.current
    val play = remember {
        val opened = appearance.entranceOpenedAt.value
        appearance.cardEntrance && appearance.entranceThisStart && (opened == 0L || SystemClock.uptimeMillis() - opened < ENTRANCE_GRACE_MS)
    }
    if (!play) return@composed this
    val progress = remember { Animatable(0f) }
    val opened by appearance.entranceOpenedAt
    LaunchedEffect(opened) {
        if (opened == 0L) return@LaunchedEffect
        delay(ENTRANCE_STEP_MS * index.coerceAtMost(ENTRANCE_MAX_INDEX))
        // The phone's animation speed setting; 0 is "Remove animations".
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (scale <= 0f) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        // Played frame by frame, at most two frames' time per frame: right after the app opens a frame
        // can take a few hundred milliseconds while the page is built, and a timed animation would skip
        // to its end in one. This one slows down for such a frame instead.
        val duration = ENTRANCE_MS * 1_000_000L * scale
        var done = 0f
        var last = withFrameNanos { it }
        while (done < 1f) {
            withFrameNanos { now ->
                done = (done + min(now - last, MAX_STEP_NS) / duration).coerceAtMost(1f)
                last = now
            }
            progress.snapTo(FastOutSlowInEasing.transform(done))
        }
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 16.dp.toPx()
    }
}

/** Goes from 0 to 1 once for each [key] (for example a period), to grow charts and bars into place. */
@Composable
fun rememberReveal(key: Any?, durationMs: Int = 700): State<Float> {
    val done = rememberSaveable(key) { booleanArrayOf(false) }
    val progress = remember(key) { Animatable(if (done[0]) 1f else 0f) }
    LaunchedEffect(key) {
        progress.animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing))
        done[0] = true
    }
    return progress.asState()
}

/** [value] with its leading whole number counting up to it once per [key]; other text as it is. */
@Composable
fun CountUpText(value: String, key: Any?, style: TextStyle, fontWeight: FontWeight? = null) {
    val match = remember(value) { LEADING_NUMBER.find(value) }
    val target = match?.groupValues?.get(2)?.toIntOrNull()
    if (match == null || target == null || target <= 1) {
        Text(value, style = style, fontWeight = fontWeight)
        return
    }
    val reveal by rememberReveal(key to value, durationMs = 800)
    val shown = (target * reveal).toInt()
    Text(match.groupValues[1] + shown + value.substring(match.range.last + 1), style = style, fontWeight = fontWeight)
}

private val LEADING_NUMBER = Regex("^([^0-9]*)([0-9]{1,6})(?![0-9.,])")

/** A soft purple light that sweeps over a placeholder while its content loads. */
fun Modifier.shimmer(): Modifier = composed {
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val light = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(-1f, 2f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart), label = "shimmerX")
    background(base).drawWithContent {
        drawContent()
        val w = size.width
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, light, Color.Transparent),
                start = Offset(w * x - w * 0.4f, 0f),
                end = Offset(w * x + w * 0.4f, size.height),
            ),
        )
    }
}

/** Grey-purple lines in the shape of text, shimmering while the real content loads. */
@Composable
fun ShimmerLines(lines: Int = 3, modifier: Modifier = Modifier, height: Dp = 14.dp, first: Dp = 22.dp) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(lines) { i ->
            val fraction = when {
                i == 0 -> 0.55f
                i == lines - 1 -> 0.7f
                else -> 0.92f
            }
            Box(Modifier.fillMaxWidth(fraction).height(if (i == 0) first else height).clip(RoundedCornerShape(6.dp)).shimmer())
        }
    }
}

/** The text fades in and settles to its size once for each [key], for example a new genre. */
fun Modifier.settleIn(key: Any?): Modifier = composed {
    val reveal by rememberReveal(key, durationMs = 520)
    graphicsLayer {
        alpha = reveal
        val scale = 0.94f + 0.06f * reveal
        scaleX = scale
        scaleY = scale
        translationY = (1f - reveal) * 6.dp.toPx()
    }
}

private const val BURST_DOTS = 8

/** A small burst of [color] dots from the middle each time [trigger] grows (a celebration). */
fun Modifier.burst(trigger: Int, color: Color): Modifier = composed {
    val progress = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(560, easing = FastOutSlowInEasing))
    }
    drawWithContent {
        drawContent()
        val p = progress.value
        if (p >= 1f) return@drawWithContent
        val reach = size.minDimension * 0.62f
        for (i in 0 until BURST_DOTS) {
            val angle = 2 * PI * i / BURST_DOTS + PI / BURST_DOTS
            val distance = reach * (0.35f + 0.65f * p)
            drawCircle(
                color,
                radius = 3.5.dp.toPx() * (1f - 0.5f * p),
                center = Offset(center.x + (distance * cos(angle)).toFloat(), center.y + (distance * sin(angle)).toFloat()),
                alpha = 1f - p,
            )
        }
    }
}

/** Uncovers the content from left to right once for each [key], for charts drawn along time. */
fun Modifier.revealFromLeft(key: Any?): Modifier = composed {
    val reveal by rememberReveal(key, durationMs = 900)
    drawWithContent {
        clipRect(right = size.width * reveal) { this@drawWithContent.drawContent() }
    }
}
