package com.borroldan.movefm.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.borroldan.movefm.R
import com.borroldan.movefm.data.stats.FIRST_DECADE
import com.borroldan.movefm.data.stats.Familiarity
import com.borroldan.movefm.data.stats.PeriodKind
import com.borroldan.movefm.data.stats.RadarAxis
import com.borroldan.movefm.data.stats.StatsPeriod
import com.borroldan.movefm.data.stats.StatsReport
import com.borroldan.movefm.data.stats.TopItem
import com.borroldan.movefm.ui.common.ArtistPlaceholder
import com.borroldan.movefm.ui.common.InfoButton
import com.borroldan.movefm.ui.theme.CARD_ALPHA
import com.borroldan.movefm.ui.theme.CountUpText
import com.borroldan.movefm.ui.theme.GlassCard
import com.borroldan.movefm.ui.theme.ShimmerLines
import com.borroldan.movefm.ui.theme.entrance
import com.borroldan.movefm.ui.theme.readableWidth
import java.text.NumberFormat
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun StatsScreen(viewModel: StatsViewModel = hiltViewModel()) {
    val period by viewModel.period.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val includeNoGenre by viewModel.includeNoGenre.collectAsStateWithLifecycle()
    val artistImages by viewModel.artistImages.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        PeriodHeader(
            period = period,
            canGoNext = viewModel.canGoNext(period),
            onKind = viewModel::selectKind,
            onPrevious = viewModel::previous,
            onNext = viewModel::next,
        )
        when (val s = state) {
            StatsUiState.Loading -> StatsSkeleton()
            StatsUiState.Failed -> Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.stats_failed), textAlign = TextAlign.Center)
                Spacer(Modifier.size(16.dp))
                Button(onClick = viewModel::reload) { Text(stringResource(R.string.stats_retry)) }
            }
            is StatsUiState.Loaded -> {
                LaunchedEffect(s.report) { viewModel.loadArtistImages(s.report.topArtists.mapNotNull { it.artistId }) }
                StatsContent(s.report, includeNoGenre, viewModel::setIncludeNoGenre, artistImages, viewModel::reload)
            }
        }
    }
}

@Composable
private fun PeriodHeader(
    period: StatsPeriod,
    canGoNext: Boolean,
    onKind: (PeriodKind) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Column(Modifier.readableWidth().padding(horizontal = 16.dp).padding(top = 12.dp)) {
        val kinds = listOf(PeriodKind.WEEK to R.string.stats_week, PeriodKind.MONTH to R.string.stats_month, PeriodKind.YEAR to R.string.stats_year)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            kinds.forEachIndexed { i, (kind, label) ->
                SegmentedButton(
                    selected = period.kind == kind,
                    onClick = { onKind(kind) },
                    shape = SegmentedButtonDefaults.itemShape(i, kinds.size),
                    // On the moving background the unselected parts are glass like the cards, not solid.
                    colors = SegmentedButtonDefaults.colors(inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = CARD_ALPHA)),
                ) { Text(stringResource(label)) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrevious) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.stats_previous))
            }
            Text(
                periodLabel(period),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onNext, enabled = canGoNext) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.stats_next))
            }
        }
    }
}

@Composable
private fun locale(): Locale = LocalConfiguration.current.locales[0]

@Composable
private fun periodLabel(period: StatsPeriod): String {
    val locale = locale()
    return when (period.kind) {
        PeriodKind.WEEK -> {
            val last = period.end.minusDays(1)
            val day = DateTimeFormatter.ofPattern("MMM d", locale)
            "${period.start.format(day)} – ${last.format(DateTimeFormatter.ofPattern("MMM d, yyyy", locale))}"
        }
        PeriodKind.MONTH -> period.start.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
            .replaceFirstChar { it.titlecase(locale) }
        PeriodKind.YEAR -> period.start.year.toString()
    }
}

/** "usual", or the previous year for a year. */
@Composable
private fun usualName(report: StatsReport): String =
    if (report.period.kind == PeriodKind.YEAR) report.period.previous().start.year.toString() else stringResource(R.string.stats_usual)

@Composable
private fun thisPeriodName(kind: PeriodKind): String = stringResource(
    when (kind) {
        PeriodKind.WEEK -> R.string.stats_this_week
        PeriodKind.MONTH -> R.string.stats_this_month
        PeriodKind.YEAR -> R.string.stats_this_year
    },
)

@Composable
private fun usualLegend(report: StatsReport): String =
    if (report.period.kind == PeriodKind.YEAR) report.period.previous().start.year.toString() else stringResource(R.string.stats_your_usual)

@Composable
private fun StatsContent(
    report: StatsReport,
    includeNoGenre: Boolean,
    onIncludeNoGenre: (Boolean) -> Unit,
    artistImages: Map<String, String>,
    onRefresh: () -> Unit,
) {
    // One column on a phone held upright, two side by side when there is room (a phone on its side, a tablet).
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(STATS_COLUMN),
        modifier = Modifier.fillMaxSize().readableWidth(WIDE_STATS),
        contentPadding = PaddingValues(16.dp),
        verticalItemSpacing = 16.dp,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = StaggeredGridItemSpan.FullLine) { ComparisonNote(report) }
        if (report.current.listens <= 0.0) {
            item(span = StaggeredGridItemSpan.FullLine) {
                StatsCard(stringResource(R.string.stats_listening)) { Text(stringResource(R.string.stats_no_listens)) }
            }
            return@LazyVerticalStaggeredGrid
        }
        item { ExplorationCard(report, Modifier.entrance(0)) }
        item { ListeningCard(report, Modifier.entrance(1)) }
        item { GenresCard(report, includeNoGenre, onIncludeNoGenre, onRefresh, Modifier.entrance(2)) }
        item { ComfortCard(report, Modifier.entrance(3)) }
        item { TopCard(report, artistImages, Modifier.entrance(4)) }
        item { ProfileCard(report, Modifier.entrance(5)) }
        if (report.decades.isNotEmpty()) item { DecadesCard(report, Modifier.entrance(6)) }
    }
}

private val STATS_COLUMN = 340.dp
private val WIDE_STATS = 1100.dp

/** Card shapes shimmering while the statistics are counted. */
@Composable
private fun StatsSkeleton() {
    Column(Modifier.fillMaxSize().readableWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(3) { i ->
            GlassCard(Modifier.fillMaxWidth(), MaterialTheme.colorScheme.surfaceContainerLow) {
                ShimmerLines(if (i == 0) 4 else 3, Modifier.padding(16.dp).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ComparisonNote(report: StatsReport) {
    val text = when (report.period.kind) {
        PeriodKind.WEEK -> stringResource(R.string.stats_vs_usual_week)
        PeriodKind.MONTH -> stringResource(R.string.stats_vs_usual_month)
        PeriodKind.YEAR -> stringResource(R.string.stats_vs_year, report.period.previous().start.year)
    }
    Column {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (report.isCurrent && report.usual != null) {
            Text(stringResource(R.string.stats_so_far), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (report.usual == null) {
            Text(stringResource(R.string.stats_no_usual), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StatsCard(
    title: String,
    modifier: Modifier = Modifier,
    info: String? = null,
    action: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    GlassCard(modifier.fillMaxWidth(), MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                info?.let { InfoButton(title, it) }
                Spacer(Modifier.weight(1f))
                action?.invoke()
            }
            content()
        }
    }
}

// ---- Deltas ----

private enum class Tone { GOOD, BAD, NEUTRAL }

/** How a number changed against the usual one; [higherIsBetter] null means neither direction is better. */
private data class Delta(val text: String, val up: Boolean?, val tone: Tone)

private fun delta(current: Double, usual: Double?, kind: DeltaKind, higherIsBetter: Boolean?, locale: Locale): Delta? {
    usual ?: return null
    val diff = current - usual
    val text = when (kind) {
        DeltaKind.RELATIVE -> {
            if (usual <= 0.0) return null
            "${(abs(diff) / usual * 100).roundToInt()}%"
        }
        DeltaKind.POINTS -> "${(abs(diff) * 100).roundToInt()} pts"
        DeltaKind.ABSOLUTE -> String.format(locale, "%.1f", abs(diff))
    }
    val same = when (kind) {
        DeltaKind.RELATIVE -> abs(diff) / usual < 0.005
        DeltaKind.POINTS -> abs(diff) < 0.005
        DeltaKind.ABSOLUTE -> abs(diff) < 0.05
    }
    if (same) return Delta("±0", null, Tone.NEUTRAL)
    val up = diff > 0
    val tone = when (higherIsBetter) {
        null -> Tone.NEUTRAL
        else -> if (up == higherIsBetter) Tone.GOOD else Tone.BAD
    }
    return Delta(text, up, tone)
}

private enum class DeltaKind { RELATIVE, POINTS, ABSOLUTE }

@Composable
private fun DeltaLabel(delta: Delta, versus: String) {
    val color = when (delta.tone) {
        Tone.GOOD -> StatsColors.good
        Tone.BAD -> StatsColors.bad
        Tone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        delta.up?.let {
            Icon(
                if (it) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(16.dp),
            )
        }
        // The text stays in text colors; the arrow carries the tone.
        Text(
            stringResource(R.string.stats_delta, delta.text, versus),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MetricTile(label: String, value: String, caption: String?, delta: Delta?, versus: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CountUpText(value, key = label, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        caption?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        delta?.let { DeltaLabel(it, versus) }
    }
}

@Composable
private fun TileGrid(tiles: List<@Composable (Modifier) -> Unit>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { it(Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun percent(share: Double) = "${(share * 100).roundToInt()}%"

// ---- A: exploration ----

@Composable
private fun ExplorationCard(report: StatsReport, modifier: Modifier = Modifier) {
    val c = report.current
    val u = report.usual
    val locale = locale()
    val versus = usualName(report)
    val number = NumberFormat.getIntegerInstance(locale)
    StatsCard(stringResource(R.string.stats_exploration), modifier, info = stringResource(R.string.stats_variety_help)) {
        TileGrid(
            listOf(
                { m ->
                    MetricTile(
                        stringResource(R.string.stats_variety), String.format(locale, "%.1f", c.variety),
                        stringResource(R.string.stats_variety_caption),
                        delta(c.variety, u?.variety, DeltaKind.ABSOLUTE, true, locale), versus, m,
                    )
                },
                { m ->
                    MetricTile(
                        stringResource(R.string.stats_new_artists), number.format(c.newArtists.roundToInt()),
                        stringResource(R.string.stats_new_artists_caption, percent(c.newArtistShare)),
                        delta(c.newArtists, u?.newArtists, DeltaKind.RELATIVE, true, locale), versus, m,
                    )
                },
                { m ->
                    MetricTile(
                        stringResource(R.string.stats_new_genres), number.format(c.newGenres.roundToInt()),
                        stringResource(R.string.stats_new_genres_caption),
                        delta(c.newGenres, u?.newGenres, DeltaKind.RELATIVE, true, locale), versus, m,
                    )
                },
                { m ->
                    MetricTile(
                        stringResource(R.string.stats_loop_share), percent(c.loopShare),
                        stringResource(R.string.stats_loop_share_caption),
                        delta(c.loopShare, u?.loopShare, DeltaKind.POINTS, false, locale), versus, m,
                    )
                },
            ),
        )
    }
}

// ---- B: listening ----

@Composable
private fun ListeningCard(report: StatsReport, modifier: Modifier = Modifier) {
    val c = report.current
    val u = report.usual
    val locale = locale()
    val versus = usualName(report)
    val number = NumberFormat.getIntegerInstance(locale)
    StatsCard(stringResource(R.string.stats_listening), modifier) {
        TileGrid(
            listOf(
                { m -> MetricTile(stringResource(R.string.stats_listens), number.format(c.listens.roundToInt()), null, delta(c.listens, u?.listens, DeltaKind.RELATIVE, null, locale), versus, m) },
                { m -> MetricTile(stringResource(R.string.stats_time), duration(c.minutes), null, delta(c.minutes, u?.minutes, DeltaKind.RELATIVE, null, locale), versus, m) },
                { m -> MetricTile(stringResource(R.string.stats_artists), number.format(c.artists.roundToInt()), null, delta(c.artists, u?.artists, DeltaKind.RELATIVE, true, locale), versus, m) },
                { m -> MetricTile(stringResource(R.string.stats_albums), number.format(c.albums.roundToInt()), null, delta(c.albums, u?.albums, DeltaKind.RELATIVE, true, locale), versus, m) },
                { m -> MetricTile(stringResource(R.string.stats_songs), number.format(c.songs.roundToInt()), null, delta(c.songs, u?.songs, DeltaKind.RELATIVE, true, locale), versus, m) },
            ),
        )
        HorizontalDivider()
        Text(
            stringResource(
                when (report.period.kind) {
                    PeriodKind.WEEK -> R.string.stats_listens_per_day
                    PeriodKind.MONTH -> R.string.stats_listens_per_week
                    PeriodKind.YEAR -> R.string.stats_listens_per_month
                },
            ),
            style = MaterialTheme.typography.titleSmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendItem(StatsColors.thisPeriod(), thisPeriodName(report.period.kind))
            if (report.bars.any { it.usual != null }) LegendItem(StatsColors.usual(), usualLegend(report))
        }
        ListeningChart(report.bars, barLabels(report))
    }
}

@Composable
private fun duration(minutes: Double): String {
    val total = minutes.roundToInt()
    return if (total >= 60) stringResource(R.string.stats_hours_minutes, total / 60, total % 60) else stringResource(R.string.stats_minutes, total)
}

@Composable
private fun barLabels(report: StatsReport): List<String> {
    val locale = locale()
    return when (report.period.kind) {
        PeriodKind.WEEK -> (0 until 7).map { report.period.start.plusDays(it.toLong()).dayOfWeek.getDisplayName(DateTextStyle.SHORT, locale) }
        PeriodKind.MONTH -> report.bars.indices.map { i ->
            val first = i * 7 + 1
            val last = minOf(first + 6, report.period.days)
            if (first == last) "$first" else "$first–$last"
        }
        PeriodKind.YEAR -> Month.entries.map { it.getDisplayName(DateTextStyle.NARROW_STANDALONE, locale) }
    }
}

// ---- C: genres ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenresCard(
    report: StatsReport,
    includeNoGenre: Boolean,
    onIncludeNoGenre: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StatsCard(stringResource(R.string.stats_genres), modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.stats_include_no_genre), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = includeNoGenre, onCheckedChange = onIncludeNoGenre)
        }
        val noGenreName = stringResource(R.string.stats_no_genre_data)
        val otherName = stringResource(R.string.stats_other_genres)
        if (report.topGenres.isEmpty()) {
            Text(stringResource(R.string.stats_no_genres), style = MaterialTheme.typography.bodyMedium)
        } else {
            val max = report.topGenres.maxOf { it.share }.takeIf { it > 0 } ?: 1.0
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                report.topGenres.forEach { g ->
                    val color = if (g.name == null) StatsColors.noGenre() else StatsColors.genre(g.colorSlot)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            g.name ?: noGenreName,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(0.42f),
                        )
                        ShareBar(g.share / max, color, Modifier.weight(0.4f))
                        Text(
                            percent(g.share),
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(0.18f),
                        )
                    }
                }
            }
        }
        if (report.genreTrend.isNotEmpty() && report.trendPeriods.size > 1) {
            HorizontalDivider()
            Text(stringResource(R.string.stats_genres_over_time), style = MaterialTheme.typography.titleSmall)
            val names = report.genreTrend.map { s -> s.name ?: if (s.other) otherName else noGenreName }
            val colors = report.genreTrend.map { s ->
                when {
                    s.name != null -> StatsColors.genre(s.colorSlot)
                    s.other -> StatsColors.other()
                    else -> StatsColors.noGenre()
                }
            }
            val labels = trendLabels(report.trendPeriods)
            // Kept when the switch is flipped: the same periods are shown either way.
            var selected by rememberSelection(report.period)
            GenreTrendChart(report.genreTrend, colors, names, labels, selected, onSelect = { selected = it })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                names.forEachIndexed { i, name -> LegendItem(colors[i], name) }
            }
            val pick = selected
            if (pick == null) {
                Text(stringResource(R.string.stats_genres_tap), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                TrendDetails(labels[pick], report.genreTrend.mapIndexed { i, s -> Triple(names[i], colors[i], s.shares[pick]) })
            }
        }
        if (report.noGenreShare > 0) {
            Text(
                stringResource(R.string.stats_no_genre_share, percent(report.noGenreShare)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (report.pendingGenres > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.stats_pending_genres, report.pendingGenres, report.pendingGenres),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRefresh) { Text(stringResource(R.string.stats_refresh)) }
            }
        }
    }
}

/** The values of the tapped period of the genre chart, largest first. */
@Composable
private fun TrendDetails(label: String, values: List<Triple<String, Color, Double>>) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(8.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (values.none { it.third > 0 }) Text(stringResource(R.string.stats_no_listens), style = MaterialTheme.typography.bodySmall)
            values.filter { it.third > 0 }.sortedByDescending { it.third }.forEach { (name, color, share) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(color))
                    Spacer(Modifier.width(8.dp))
                    Text(name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text(percent(share), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun trendLabels(periods: List<StatsPeriod>): List<String> {
    val locale = locale()
    val week = DateTimeFormatter.ofPattern("MMM d", locale)
    return periods.map { p ->
        when (p.kind) {
            PeriodKind.WEEK -> p.start.format(week)
            PeriodKind.MONTH -> p.start.month.getDisplayName(DateTextStyle.SHORT_STANDALONE, locale)
            PeriodKind.YEAR -> p.start.year.toString()
        }
    }
}

// ---- D: comfort zone ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComfortCard(report: StatsReport, modifier: Modifier = Modifier) {
    StatsCard(stringResource(R.string.stats_comfort), modifier) {
        val comfort = report.comfort
        if (comfort == null || comfort.total <= 0) {
            Text(stringResource(R.string.stats_comfort_unavailable), style = MaterialTheme.typography.bodyMedium)
            return@StatsCard
        }
        Text(
            stringResource(R.string.stats_outside_core, percent(comfort.outsideCore)),
            style = MaterialTheme.typography.titleSmall,
        )
        report.usualOutsideCore?.let {
            Text(stringResource(R.string.stats_outside_core_usual, percent(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val groups = listOf(
            Triple(Familiarity.CORE, R.string.stats_core, R.string.stats_core_help),
            Triple(Familiarity.OCCASIONAL, R.string.stats_occasional, R.string.stats_occasional_help),
            Triple(Familiarity.RETURNING, R.string.stats_returning, R.string.stats_returning_help),
            Triple(Familiarity.NEW, R.string.stats_new, R.string.stats_new_help),
        )
        val shares = groups.map { (f, _, _) -> comfort.groups[f].orEmpty().sumOf { it.second } / comfort.total }
        SegmentedBar(groups.mapIndexed { i, _ -> shares[i] to StatsColors.familiarity(i) })
        groups.forEachIndexed { i, (f, name, help) ->
            val genres = comfort.groups[f].orEmpty()
            if (genres.isEmpty()) return@forEachIndexed
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LegendItem(StatsColors.familiarity(i), "${stringResource(name)} · ${percent(shares[i])}")
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(help), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    genres.take(MAX_CHIPS).forEach { (genre, _) -> GenreChip(genre) }
                }
            }
        }
        ComfortHistory(report)
    }
}

/** How the share outside the comfort zone went from the first period on, and where it started. */
@Composable
private fun ComfortHistory(report: StatsReport) {
    val history = report.comfortHistory
    if (history.size < 2) return
    HorizontalDivider()
    Text(stringResource(R.string.stats_comfort_history), style = MaterialTheme.typography.titleSmall)
    report.startOutsideCore?.let { start ->
        // "Lately" is the usual window, the same length as the start's.
        val lately = report.usualOutsideCore ?: history.last().second
        Text(
            stringResource(R.string.stats_comfort_since_start, percent(start), percent(lately)),
            style = MaterialTheme.typography.bodyMedium,
        )
        delta(lately, start, DeltaKind.POINTS, higherIsBetter = true, locale())?.let {
            DeltaLabel(it, stringResource(R.string.stats_versus_start))
        }
    }
    ComfortHistoryChart(history.map { it.second }, historyLabels(history.map { it.first }))
}

@Composable
private fun historyLabels(periods: List<StatsPeriod>): List<String> {
    val locale = locale()
    val oneYear = periods.map { it.start.year }.distinct().size <= 1
    val pattern = when (periods.firstOrNull()?.kind) {
        PeriodKind.YEAR -> "yyyy"
        PeriodKind.MONTH -> if (oneYear) "MMM" else "MMM ''yy"
        else -> if (oneYear) "MMM d" else "MMM d ''yy"
    }
    val format = DateTimeFormatter.ofPattern(pattern, locale)
    return periods.map { it.start.format(format) }
}

private const val MAX_CHIPS = 8

@Composable
private fun GenreChip(name: String) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

// ---- F: top lists ----

@Composable
private fun TopCard(report: StatsReport, artistImages: Map<String, String>, modifier: Modifier = Modifier) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    StatsCard(stringResource(R.string.stats_top), modifier) {
        val tabs = listOf(R.string.stats_artists, R.string.stats_albums, R.string.stats_songs)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            tabs.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = tab == i,
                    onClick = { tab = i },
                    shape = SegmentedButtonDefaults.itemShape(i, tabs.size),
                    colors = SegmentedButtonDefaults.colors(inactiveContainerColor = Color.Transparent),
                ) {
                    Text(stringResource(label))
                }
            }
        }
        val items = when (tab) {
            0 -> report.topArtists
            1 -> report.topAlbums
            else -> report.topSongs
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.take(if (expanded) items.size else 5).forEachIndexed { i, item ->
                // Artists get their own picture where Spotify has one, otherwise an album cover.
                val picture = if (tab == 0) item.artistId?.let(artistImages::get) else null
                TopRow(i + 1, item, artist = tab == 0, picture = picture)
            }
        }
        if (items.size > 5) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.stats_show_less else R.string.stats_show_more))
            }
        }
    }
}

@Composable
private fun TopRow(rank: Int, item: TopItem, artist: Boolean, picture: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$rank", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        val cover = Modifier.size(44.dp).clip(if (picture != null) CircleShape else RoundedCornerShape(6.dp))
        val image = picture ?: item.image
        when {
            image != null -> AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = cover)
            // An artist with no picture and no album cover, for example one known only from imported listens.
            artist -> ArtistPlaceholder(Modifier.size(44.dp))
            else -> Box(cover.background(MaterialTheme.colorScheme.surfaceVariant))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.label,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.isNew) {
                    Spacer(Modifier.width(6.dp))
                    Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text(
                            stringResource(R.string.stats_new_badge),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            if (!artist) {
                item.detail?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            pluralStringResource(R.plurals.stats_listens_count, item.count, item.count),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---- G: listening profile ----

@Composable
private fun ProfileCard(report: StatsReport, modifier: Modifier = Modifier) {
    val labels = mapOf(
        RadarAxis.VARIETY to stringResource(R.string.stats_axis_variety),
        RadarAxis.DISCOVERY to stringResource(R.string.stats_axis_discovery),
        RadarAxis.BREADTH to stringResource(R.string.stats_axis_breadth),
        RadarAxis.REPETITION to stringResource(R.string.stats_axis_repetition),
        RadarAxis.CONSISTENCY to stringResource(R.string.stats_axis_consistency),
    )
    StatsCard(stringResource(R.string.stats_profile), modifier, info = stringResource(R.string.stats_profile_help)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendItem(StatsColors.thisPeriod(), thisPeriodName(report.period.kind))
            if (report.usualRadar != null) LegendItem(StatsColors.usual(), usualLegend(report))
        }
        RadarChart(report.radar, report.usualRadar, labels)
        // The values behind the chart, so it is never read from shapes alone.
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val column = Modifier.width(96.dp)
            if (report.usualRadar != null) {
                Row {
                    Spacer(Modifier.weight(1f))
                    Text(thisPeriodName(report.period.kind), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = column, textAlign = TextAlign.End)
                    Text(usualLegend(report), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = column, textAlign = TextAlign.End)
                }
            }
            RadarAxis.entries.forEach { axis ->
                Row {
                    Text(labels.getValue(axis), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text(percent(report.radar.getValue(axis)), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = column, textAlign = TextAlign.End)
                    report.usualRadar?.let {
                        Text(percent(it.getValue(axis)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = column, textAlign = TextAlign.End)
                    }
                }
            }
        }
    }
}

// ---- Decades ----

@Composable
private fun DecadesCard(report: StatsReport, modifier: Modifier = Modifier) {
    StatsCard(stringResource(R.string.stats_decades), modifier) {
        val max = report.decades.maxOf { maxOf(it.share, it.usualShare ?: 0.0) }.takeIf { it > 0 } ?: 1.0
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            report.decades.forEach { d ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (d.decade < FIRST_DECADE) stringResource(R.string.stats_before_decade, FIRST_DECADE) else stringResource(R.string.stats_decade, d.decade),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(0.28f),
                    )
                    ShareBar(d.share / max, StatsColors.thisPeriod(), Modifier.weight(0.54f), marker = d.usualShare?.let { it / max })
                    Text(percent(d.share), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End, modifier = Modifier.weight(0.18f))
                }
            }
        }
        if (report.decades.any { it.usualShare != null }) {
            Text(stringResource(R.string.stats_usual_marker), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (report.unknownYearShare > 0) {
            Text(
                stringResource(R.string.stats_unknown_year, percent(report.unknownYearShare)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
