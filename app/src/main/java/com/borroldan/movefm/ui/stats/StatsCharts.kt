package com.borroldan.movefm.ui.stats

import com.borroldan.movefm.ui.theme.rememberReveal
import com.borroldan.movefm.ui.theme.revealFromLeft
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borroldan.movefm.data.stats.Bar
import com.borroldan.movefm.data.stats.GenreSeries
import com.borroldan.movefm.data.stats.RadarAxis
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.marker.rememberDefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberShapeComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import com.patrykandpatrick.vico.compose.common.fill
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import com.patrykandpatrick.vico.core.cartesian.Zoom
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.core.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.core.cartesian.data.columnSeries
import com.patrykandpatrick.vico.core.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.core.common.Insets
import com.patrykandpatrick.vico.core.common.shape.CorneredShape
import java.text.DecimalFormat
import com.patrykandpatrick.vico.compose.cartesian.layer.continuous
import com.patrykandpatrick.vico.compose.cartesian.layer.point
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import com.patrykandpatrick.vico.core.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.core.cartesian.marker.DefaultCartesianMarker
import com.patrykandpatrick.vico.core.cartesian.marker.LineCartesianLayerMarkerTarget
import kotlin.math.roundToInt
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Chart colors. The genre slots are a validated categorical palette, assigned in fixed order and
 * stepped separately for the dark and light surfaces; text never takes a series color.
 */
object StatsColors {
    private val dark = listOf(0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B, 0xFF0AAC23, 0xFF9887EF, 0xFFEB6263).map(::Color)
    private val light = listOf(0xFF257DE0, 0xFFF47230, 0xFF00B894, 0xFFF2A600, 0xFFEE7FAC, 0xFF008A17, 0xFF6A4CE2, 0xFFEC4647).map(::Color)

    /** Familiar to unfamiliar: one purple ramp (the app's hue), darkest for the core genres; validated on both surfaces. */
    private val familiarDark = listOf(0xFF6243A4, 0xFF8763D7, 0xFFA085E6, 0xFFB9A8EE).map(::Color)
    private val familiarLight = listOf(0xFF502E8E, 0xFF734DBE, 0xFF8E71D6, 0xFFA792E4).map(::Color)

    val good = Color(0xFF0AAC23)
    val bad = Color(0xFFDC3C3D)

    @Composable
    fun isDark() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    @Composable
    fun genre(slot: Int?): Color = if (slot == null) other() else (if (isDark()) dark else light)[slot % dark.size]

    /** The period being looked at, in the app's purple, against the gray of the usual; validated on both surfaces. */
    @Composable
    fun thisPeriod(): Color = if (isDark()) Color(0xFF8F5CF0) else Color(0xFF6A4CE2)

    @Composable
    fun usual(): Color = if (isDark()) Color(0xFF8E8A96) else Color(0xFF8A8691)

    @Composable
    fun other(): Color = if (isDark()) Color(0xFF6E6A75) else Color(0xFFB4B0BA)

    @Composable
    fun noGenre(): Color = if (isDark()) Color(0xFF45414B) else Color(0xFFDAD6DF)

    @Composable
    fun familiarity(index: Int): Color = (if (isDark()) familiarDark else familiarLight)[index]
}

@Composable
fun LegendItem(color: Color, label: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Listens per bucket next to the usual value at the same place (Vico grouped columns; tap for values). */
@Composable
fun ListeningChart(bars: List<Bar>, labels: List<String>, modifier: Modifier = Modifier) {
    val hasUsual = bars.any { it.usual != null }
    val producer = remember { CartesianChartModelProducer() }
    LaunchedEffect(bars) {
        producer.runTransaction {
            columnSeries {
                series(bars.map { it.value })
                if (hasUsual) series(bars.map { it.usual ?: 0.0 })
            }
        }
    }
    // The value axis ends on a whole step above the tallest bar, so every bar sits under a labeled line.
    val (axisStep, axisMax) = remember(bars) { niceAxis(bars.maxOfOrNull { maxOf(it.value.toDouble(), it.usual ?: 0.0) } ?: 0.0) }
    val columnShape = CorneredShape.rounded(topLeftDp = 4f, topRightDp = 4f)
    val thisColumn = rememberLineComponent(fill(StatsColors.thisPeriod()), 10.dp, columnShape)
    val usualColumn = rememberLineComponent(fill(StatsColors.usual()), 10.dp, columnShape)
    val bottomFormatter = remember(labels) { CartesianValueFormatter { _, x, _ -> labels.getOrElse(x.toInt()) { "" } } }
    val markerLabel = rememberTextComponent(
        color = MaterialTheme.colorScheme.onSurface,
        background = rememberShapeComponent(fill(MaterialTheme.colorScheme.surfaceContainerHighest), CorneredShape.rounded(allDp = 6f)),
        padding = Insets(8f, 4f, 8f, 4f),
    )
    ProvideVicoTheme(rememberM3VicoTheme()) {
        CartesianChartHost(
            rememberCartesianChart(
                rememberColumnCartesianLayer(
                    ColumnCartesianLayer.ColumnProvider.series(if (hasUsual) listOf(thisColumn, usualColumn) else listOf(thisColumn)),
                    columnCollectionSpacing = if (bars.size > 8) 8.dp else 16.dp,
                    mergeMode = { ColumnCartesianLayer.MergeMode.Grouped(columnSpacingDp = 2f) },
                    rangeProvider = remember(axisMax) { CartesianLayerRangeProvider.fixed(minY = 0.0, maxY = axisMax) },
                ),
                startAxis = VerticalAxis.rememberStart(
                    valueFormatter = remember { CartesianValueFormatter.decimal(DecimalFormat("#")) },
                    itemPlacer = remember(axisStep) { VerticalAxis.ItemPlacer.step({ axisStep }) },
                    line = null,
                    tick = null,
                ),
                bottomAxis = HorizontalAxis.rememberBottom(valueFormatter = bottomFormatter, guideline = null, tick = null),
                marker = rememberDefaultCartesianMarker(label = markerLabel),
            ),
            producer,
            modifier = modifier.fillMaxWidth().height(200.dp),
            scrollState = rememberVicoScrollState(scrollEnabled = false),
            zoomState = rememberVicoZoomState(zoomEnabled = false, initialZoom = Zoom.Content),
        )
    }
}

/**
 * The share outside the comfort zone of every period so far, in percent, oldest first: one line,
 * so no legend. Points are drawn while there are few enough to tell apart; tapping shows a value.
 */
@Composable
fun ComfortHistoryChart(values: List<Double>, labels: List<String>, modifier: Modifier = Modifier) {
    val producer = remember { CartesianChartModelProducer() }
    LaunchedEffect(values) {
        producer.runTransaction { lineSeries { series(values.map { it * 100 }) } }
    }
    val color = StatsColors.thisPeriod()
    val point = LineCartesianLayer.point(rememberShapeComponent(fill(color), CorneredShape.Pill), 8.dp)
    val line = LineCartesianLayer.rememberLine(
        fill = remember(color) { LineCartesianLayer.LineFill.single(fill(color)) },
        stroke = LineCartesianLayer.LineStroke.continuous(thickness = 2.dp),
        areaFill = remember(color) { LineCartesianLayer.AreaFill.single(fill(color.copy(alpha = 0.12f))) },
        pointProvider = if (values.size <= MAX_POINTS) LineCartesianLayer.PointProvider.single(point) else null,
    )
    // About five labels along the bottom, the newest always among them.
    val every = (values.size + 4) / 5
    val bottomFormatter = remember(labels) { CartesianValueFormatter { _, x, _ -> labels.getOrElse(x.toInt()) { "" } } }
    val markerLabel = rememberTextComponent(
        color = MaterialTheme.colorScheme.onSurface,
        background = rememberShapeComponent(fill(MaterialTheme.colorScheme.surfaceContainerHighest), CorneredShape.rounded(allDp = 6f)),
        padding = Insets(8f, 4f, 8f, 4f),
    )
    val markerFormatter = remember(labels) {
        DefaultCartesianMarker.ValueFormatter { _, targets ->
            val target = targets.firstOrNull()
            val y = (target as? LineCartesianLayerMarkerTarget)?.points?.firstOrNull()?.entry?.y ?: 0.0
            "${labels.getOrElse(target?.x?.toInt() ?: -1) { "" }} · ${y.roundToInt()}%"
        }
    }
    ProvideVicoTheme(rememberM3VicoTheme()) {
        CartesianChartHost(
            rememberCartesianChart(
                rememberLineCartesianLayer(
                    LineCartesianLayer.LineProvider.series(line),
                    rangeProvider = remember { CartesianLayerRangeProvider.fixed(minY = 0.0, maxY = 100.0) },
                ),
                startAxis = VerticalAxis.rememberStart(
                    valueFormatter = remember { CartesianValueFormatter.decimal(DecimalFormat("#'%'")) },
                    itemPlacer = remember { VerticalAxis.ItemPlacer.step({ 25.0 }) },
                    line = null,
                    tick = null,
                ),
                bottomAxis = HorizontalAxis.rememberBottom(
                    valueFormatter = bottomFormatter,
                    guideline = null,
                    tick = null,
                    itemPlacer = remember(every, values.size) {
                        HorizontalAxis.ItemPlacer.aligned(spacing = { every }, offset = { (values.size - 1) % every })
                    },
                ),
                marker = rememberDefaultCartesianMarker(label = markerLabel, valueFormatter = markerFormatter),
            ),
            producer,
            modifier = modifier.fillMaxWidth().height(160.dp),
            scrollState = rememberVicoScrollState(scrollEnabled = false),
            zoomState = rememberVicoZoomState(zoomEnabled = false, initialZoom = Zoom.Content),
        )
    }
}

/** Above this many periods the line has no points, which would only crowd it. */
private const val MAX_POINTS = 26

/** A step of 1, 2 or 5 times a power of ten giving at most 5 steps up to [max], and the axis top. */
internal fun niceAxis(max: Double): Pair<Double, Double> {
    var magnitude = 1.0
    while (true) {
        for (step in listOf(1.0, 2.0, 5.0).map { it * magnitude }) {
            val steps = kotlin.math.ceil(max / step).coerceAtLeast(1.0)
            if (steps <= 5) return step to steps * step
        }
        magnitude *= 10
    }
}

/**
 * Genre shares over time as smooth stacked bands, the largest at the bottom. Bands are separated
 * by a thin surface-colored gap, "No genre data" is hatched, the widest bands are labeled
 * directly where they fit, and tapping selects a period. Periods without listens leave a gap.
 */
@Composable
fun GenreTrendChart(
    series: List<GenreSeries>,
    colors: List<Color>,
    names: List<String>,
    labels: List<String>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val guide = MaterialTheme.colorScheme.onSurface
    val axisText = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val count = series.firstOrNull()?.shares?.size ?: 0
    val hatch = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    // The tap handler lives as long as the period count; it must still reach the newest onSelect.
    val select by rememberUpdatedState(onSelect)
    Canvas(
        modifier.fillMaxWidth().height(220.dp).revealFromLeft(series.map { it.name }).pointerInput(count) {
            detectTapGestures { offset ->
                if (count > 0) {
                    val left = EDGE.toPx()
                    val step = if (count > 1) (size.width - 2 * left) / (count - 1) else 1f
                    select(kotlin.math.round((offset.x - left) / step).toInt().coerceIn(0, count - 1))
                }
            }
        },
    ) {
        if (count == 0) return@Canvas
        val left = EDGE.toPx()
        val width = size.width - 2 * left
        val labelHeight = 20.dp.toPx()
        val height = size.height - labelHeight
        val step = if (count > 1) width / (count - 1) else width
        fun x(i: Int) = if (count == 1) left + width / 2 else left + step * i
        fun y(v: Double) = (height - v.coerceIn(0.0, 1.0) * height).toFloat()
        val columnWidth = min(step * 0.6f, 2 * EDGE.toPx())
        var lower = DoubleArray(count)
        val bands = series.map { s ->
            val upper = DoubleArray(count) { lower[it] + s.shares[it] }
            (lower to upper).also { lower = upper }
        }
        // Periods without listens leave a gap; a period alone between gaps is drawn as a column.
        val present = (0 until count).map { i -> series.any { it.shares[i] > 0 } }
        val runs = buildList {
            var start = -1
            for (i in 0..count) {
                val on = i < count && present[i]
                if (on && start < 0) start = i
                if (!on && start >= 0) { add(start until i); start = -1 }
            }
        }
        fun bandPath(run: IntRange, bottom: DoubleArray, top: DoubleArray): Path = Path().apply {
            if (run.first == run.last) {
                val cx = x(run.first)
                addRect(androidx.compose.ui.geometry.Rect(cx - columnWidth / 2, y(top[run.first]), cx + columnWidth / 2, y(bottom[run.first])))
                return@apply
            }
            moveTo(x(run.first), y(top[run.first]))
            for (i in run.first + 1..run.last) smoothTo(this, x(i - 1), y(top[i - 1]), x(i), y(top[i]))
            lineTo(x(run.last), y(bottom[run.last]))
            for (i in run.last - 1 downTo run.first) smoothTo(this, x(i + 1), y(bottom[i + 1]), x(i), y(bottom[i]))
            close()
        }
        for (run in runs) {
            bands.forEachIndexed { index, (bottom, top) ->
                val path = bandPath(run, bottom, top)
                drawPath(path, colors[index])
                if (series[index].name == null && !series[index].other) {
                    clipPath(path) {
                        var start = -height
                        while (start < size.width) {
                            drawLine(hatch, Offset(start, height), Offset(start + height, 0f), strokeWidth = 1.5.dp.toPx())
                            start += 7.dp.toPx()
                        }
                    }
                }
                // The 2 dp gap above each band.
                if (run.first == run.last) {
                    val cx = x(run.first)
                    val ty = y(top[run.first])
                    drawLine(surface, Offset(cx - columnWidth / 2, ty), Offset(cx + columnWidth / 2, ty), strokeWidth = 2.dp.toPx())
                } else {
                    val edge = Path().apply {
                        moveTo(x(run.first), y(top[run.first]))
                        for (i in run.first + 1..run.last) smoothTo(this, x(i - 1), y(top[i - 1]), x(i), y(top[i]))
                    }
                    drawPath(edge, surface, style = Stroke(width = 2.dp.toPx()))
                }
            }
        }
        // Direct labels, only where the whole label fits inside its band.
        fun thickness(bottom: DoubleArray, top: DoubleArray, at: Float, run: IntRange): Float {
            val pos = ((at - x(run.first)) / step).coerceIn(0f, (run.last - run.first).toFloat())
            val i = run.first + pos.toInt().coerceAtMost(run.last - run.first - 1)
            val f = pos - (i - run.first)
            val t = (top[i] - bottom[i]) * (1 - f) + (top[i + 1] - bottom[i + 1]) * f
            return (t * height).toFloat()
        }
        bands.forEachIndexed { index, (bottom, top) ->
            val best = (0 until count).filter { present[it] }.maxByOrNull { top[it] - bottom[it] } ?: return@forEachIndexed
            val run = runs.first { best in it }
            val fill = colors[index]
            val style = TextStyle(
                color = if (fill.luminance() > 0.3f) Color(0xFF141218) else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
            val layout = measurer.measure(names[index], style)
            val w = layout.size.width.toFloat()
            val need = layout.size.height + 4.dp.toPx()
            val cx: Float
            if (run.first == run.last) {
                if (w + 4.dp.toPx() > columnWidth || (top[best] - bottom[best]) * height < need) return@forEachIndexed
                cx = x(best)
            } else {
                // Checked first: a label wider than the run has no place to go.
                if (x(run.last) - x(run.first) < w) return@forEachIndexed
                cx = x(best).coerceIn(x(run.first) + w / 2, x(run.last) - w / 2)
                val thinnest = minOf(thickness(bottom, top, cx - w / 2, run), thickness(bottom, top, cx, run), thickness(bottom, top, cx + w / 2, run))
                if (thinnest < need) return@forEachIndexed
            }
            val cy = (y(top[best]) + y(bottom[best])) / 2
            drawText(layout, topLeft = Offset(cx - w / 2, cy - layout.size.height / 2f))
        }
        selected?.takeIf { it in 0 until count }?.let { i ->
            drawLine(guide, Offset(x(i), 0f), Offset(x(i), height), strokeWidth = 2.dp.toPx())
        }
        // Period labels, thinned out when there are many; the newest is always shown.
        val every = if (count > 6) 2 else 1
        labels.forEachIndexed { i, label ->
            if ((count - 1 - i) % every != 0) return@forEachIndexed
            val layout = measurer.measure(label, axisText)
            val lx = (x(i) - layout.size.width / 2f).coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
            drawText(layout, topLeft = Offset(lx, height + 4.dp.toPx()))
        }
    }
}

/** Space at both ends of the genre chart, so that a column at the edge fits. */
private val EDGE = 14.dp

/** An S-shaped curve between two points that never overshoots them. */
private fun smoothTo(path: Path, x0: Float, y0: Float, x1: Float, y1: Float) {
    val mid = (x0 + x1) / 2
    path.cubicTo(mid, y0, mid, y1, x1, y1)
}

/** The listening profile against the usual one: a five-axis radar with a 0–1 scale on each axis. */
@Composable
fun RadarChart(
    values: Map<RadarAxis, Double>,
    usual: Map<RadarAxis, Double>?,
    labels: Map<RadarAxis, String>,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val thisColor = StatsColors.thisPeriod()
    val usualColor = StatsColors.usual()
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val axes = RadarAxis.entries
    val grow by rememberReveal(values)
    Canvas(modifier.fillMaxWidth().height(280.dp)) {
        val center = Offset(size.width / 2, size.height / 2)
        val radius = min(size.width, size.height) / 2 - 36.dp.toPx()
        fun point(axis: Int, value: Double): Offset {
            val angle = -PI / 2 + 2 * PI * axis / axes.size
            return Offset(center.x + (radius * value * cos(angle)).toFloat(), center.y + (radius * value * sin(angle)).toFloat())
        }
        for (ring in 1..4) {
            val path = Path().apply {
                axes.indices.forEach { i -> point(i, ring / 4.0).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
                close()
            }
            drawPath(path, grid, style = Stroke(width = 1.dp.toPx()))
        }
        axes.indices.forEach { i -> drawLine(grid, center, point(i, 1.0), strokeWidth = 1.dp.toPx()) }
        fun polygon(data: Map<RadarAxis, Double>, color: Color, alpha: Float) {
            val path = Path().apply {
                axes.forEachIndexed { i, axis -> point(i, (data[axis] ?: 0.0) * grow).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
                close()
            }
            drawPath(path, color.copy(alpha = alpha))
            drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
            axes.forEachIndexed { i, axis ->
                val p = point(i, (data[axis] ?: 0.0) * grow)
                drawCircle(surface, radius = 5.dp.toPx(), center = p)
                drawCircle(color, radius = 4.dp.toPx(), center = p)
            }
        }
        usual?.let { polygon(it, usualColor, 0.16f) }
        polygon(values, thisColor, 0.28f)
        axes.forEachIndexed { i, axis ->
            val layout = measurer.measure(labels[axis].orEmpty(), labelStyle)
            val anchor = point(i, 1.0)
            val dx = anchor.x - center.x
            val dy = anchor.y - center.y
            val gap = 8.dp.toPx()
            val lx = when {
                dx > 1f -> anchor.x + gap
                dx < -1f -> anchor.x - gap - layout.size.width
                else -> anchor.x - layout.size.width / 2f
            }
            val ly = when {
                dy < -1f && kotlin.math.abs(dx) < 1f -> anchor.y - gap - layout.size.height
                dy > 1f -> anchor.y + gap / 2
                else -> anchor.y - layout.size.height / 2f
            }
            drawText(layout, topLeft = Offset(lx.coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f)), ly.coerceIn(0f, (size.height - layout.size.height).coerceAtLeast(0f))))
        }
    }
}

/** A horizontal stacked bar of shares with 2 dp gaps and rounded outer ends. */
@Composable
fun SegmentedBar(parts: List<Pair<Double, Color>>, modifier: Modifier = Modifier, height: Dp = 14.dp) {
    val visible = parts.filter { it.first > 0 }
    val grow by rememberReveal(parts.map { it.first })
    Row(modifier.fillMaxWidth(grow.coerceAtLeast(0.01f)).height(height).clip(RoundedCornerShape(4.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        visible.forEach { (share, color) -> Box(Modifier.weight(share.toFloat()).fillMaxHeight().background(color)) }
    }
}

/** A single share bar on a track, with an optional thin mark at [marker] (both 0–1 of the track). */
@Composable
fun ShareBar(share: Double, color: Color, modifier: Modifier = Modifier, marker: Double? = null) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val markColor = MaterialTheme.colorScheme.onSurface
    val grow by rememberReveal(share)
    Canvas(modifier.fillMaxWidth().height(10.dp)) {
        val radius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
        drawRoundRect(track, cornerRadius = radius)
        val w = (size.width * share.coerceIn(0.0, 1.0)).toFloat() * grow
        if (w > 0f) drawRoundRect(color, size = Size(maxOf(w, 4.dp.toPx()), size.height), cornerRadius = radius)
        marker?.let {
            val mx = (size.width * it.coerceIn(0.0, 1.0)).toFloat()
            drawLine(markColor, Offset(mx, -2.dp.toPx()), Offset(mx, size.height + 2.dp.toPx()), strokeWidth = 2.dp.toPx())
        }
    }
}

/** Keeps the tapped period of the genre chart. */
@Composable
fun rememberSelection(key: Any?) = remember(key) { mutableStateOf<Int?>(null) }
