package com.borroldan.movefm.ui.theme

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(primary = Color(0xFF673AB7))
private val DarkColors = darkColorScheme(primary = Color(0xFFBB86FC))

/** How opaque the cards are, so the moving background shows through a little. */
const val CARD_ALPHA = 0.8f

/** The cards' corner radius (Material's medium shape) and how far their edge fades out into the background. */
private val CARD_CORNER = 12.dp
private val CARD_FEATHER = 2.dp

/** The user's choices for the app's motion (Settings → Appearance and pages). */
@Immutable
data class Appearance(
    val dark: Boolean,
    val movingBackground: Boolean = true,
    val cardEntrance: Boolean = true,
    /** The lighter background for slower phones: fewer frames and a lower resolution. */
    val lightBackground: Boolean = false,
    /** When the cards may make their entrance (the start-up logo leaving), as uptime; 0 until then. */
    val entranceOpenedAt: State<Long> = mutableLongStateOf(1L),
    /** Whether this start of the app shows the entrance (not after a rotation). */
    val entranceThisStart: Boolean = false,
)

val LocalAppearance = staticCompositionLocalOf { Appearance(dark = false) }

@Composable
fun MoveFmTheme(darkTheme: Boolean, appearance: Appearance = Appearance(darkTheme), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors) {
        CompositionLocalProvider(LocalAppearance provides appearance, content = content)
    }
}

/**
 * A card over the moving background: the usual card colour [container], slightly see-through, with an
 * edge that fades out over a couple of dp so the card melts a little into the background.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = contentColorFor(container))
    val soft = modifier.softBackground(container.copy(alpha = CARD_ALPHA), CARD_CORNER, CARD_FEATHER)
    if (onClick != null) Card(onClick, soft, colors = colors, content = content) else Card(soft, colors = colors, content = content)
}

/**
 * A rounded rectangle of [color] whose edge is blurred by [feather]: drawn inset by [feather], so the
 * fade ends about at the card's bounds. The blur is drawn by the graphics hardware from Android 9 on;
 * older versions draw a sharp edge.
 */
private fun Modifier.softBackground(color: Color, corner: Dp, feather: Dp) = drawWithCache {
    val f = feather.toPx()
    val r = (corner.toPx() - f).coerceAtLeast(0f)
    val paint = Paint().asFrameworkPaint().apply {
        isAntiAlias = true
        this.color = color.toArgb()
        maskFilter = BlurMaskFilter(f, BlurMaskFilter.Blur.NORMAL)
    }
    onDrawBehind {
        drawIntoCanvas { it.nativeCanvas.drawRoundRect(f, f, size.width - f, size.height - f, r, r, paint) }
    }
}
