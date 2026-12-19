package com.borroldan.movefm.ui.explore

import com.borroldan.movefm.ui.theme.ShimmerLines
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TopAppBarDefaults
import android.net.Uri
import com.borroldan.movefm.ui.common.InfoButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.borroldan.movefm.R
import com.borroldan.movefm.data.home.EXPLORE_REACH
import com.borroldan.movefm.data.home.ExploreGenre
import com.borroldan.movefm.data.home.GenreMap
import com.borroldan.movefm.data.home.Ring
import com.borroldan.movefm.data.home.ring
import com.borroldan.movefm.ui.home.LinkRow
import com.borroldan.movefm.ui.home.SectionTitle
import com.borroldan.movefm.ui.home.openLink
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.launch

private val WHEEL_ROW = 36.dp
private const val CC_BY_SA = "https://creativecommons.org/licenses/by-sa/4.0/"
private const val WHEEL_ROWS = 3

/**
 * The genres around the user's zone: a small wheel chooses how far to look (the zone of the daily
 * pick in the middle), a gauge shows where that lies, and the list shows the genres there. A tap
 * opens a genre's details. Nothing here changes the stretch level: only the daily picks do.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(onBack: () -> Unit, viewModel: ExploreViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ring by viewModel.ring.collectAsStateWithLifecycle()
    val open by viewModel.open.collectAsStateWithLifecycle()
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { Text(stringResource(R.string.explore_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.explore_back)) }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (val s = state) {
                ExploreState.Loading -> Message {
                    Text(stringResource(R.string.explore_loading), textAlign = TextAlign.Center)
                    ShimmerLines(4, Modifier.widthIn(max = 360.dp))
                }
                ExploreState.Failed -> Message {
                    Text(stringResource(R.string.explore_failed), textAlign = TextAlign.Center)
                    TextButton(onClick = viewModel::load) { Text(stringResource(R.string.home_try_again)) }
                }
                is ExploreState.Ready -> if (s.map.genres.isEmpty()) {
                    Message { Text(stringResource(R.string.explore_no_genres), textAlign = TextAlign.Center) }
                } else {
                    ExploreContent(s.map, ring, viewModel::selectRing, viewModel::openGenre)
                }
            }
        }
    }
    open?.let { GenreSheet(it, onRetry = viewModel::retryGenre, onDismiss = viewModel::closeGenre) }
}

@Composable
private fun Message(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun ExploreContent(map: GenreMap, selected: Ring, onSelect: (Ring) -> Unit, onOpen: (ExploreGenre) -> Unit) {
    val byRing = remember(map) { map.genres.groupBy { ring(it.distance, map.level) } }
    val shown = byRing[selected].orEmpty()
    Column(Modifier.fillMaxSize()) {
        // The wheel on the right, away from the back button, with room around it.
        Column(Modifier.padding(horizontal = 20.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(ringHelp(selected)), style = MaterialTheme.typography.bodyMedium)
                    val familiar = shown.count { it.playedLately != null }
                    val unheard = shown.size - familiar
                    Text(
                        pluralStringResource(R.plurals.explore_count, unheard, unheard) +
                            if (familiar > 0) ", " + pluralStringResource(R.plurals.explore_familiar_count, familiar, familiar) else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(20.dp))
                RingWheel(selected, onSelect, Modifier.width(140.dp))
            }
            DistanceGauge(map, selected, Modifier.fillMaxWidth().height(80.dp))
        }
        HorizontalDivider()
        // A new list for each band, so it starts from the top.
        key(selected) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(shown, key = { it.name }) { genre ->
                    GenreRow(genre, onOpen)
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                }
                if (shown.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.explore_band_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun ringLabel(ring: Ring) = when (ring) {
    Ring.CLOSEST -> R.string.explore_ring_closest
    Ring.CLOSER -> R.string.explore_ring_closer
    Ring.ZONE -> R.string.explore_ring_zone
    Ring.FURTHER -> R.string.explore_ring_further
    Ring.FAR -> R.string.explore_ring_far
}

private fun ringHelp(ring: Ring) = when (ring) {
    Ring.CLOSEST -> R.string.explore_help_closest
    Ring.CLOSER -> R.string.explore_help_closer
    Ring.ZONE -> R.string.explore_help_zone
    Ring.FURTHER -> R.string.explore_help_further
    Ring.FAR -> R.string.explore_help_far
}

/**
 * A small scroll wheel of the bands: the one in the middle row is chosen once the wheel stops. A
 * tap on a band turns the wheel to it.
 */
@Composable
private fun RingWheel(selected: Ring, onSelect: (Ring) -> Unit, modifier: Modifier) {
    val rings = Ring.entries
    val list = rememberLazyListState(initialFirstVisibleItemIndex = selected.ordinal)
    val fling = rememberSnapFlingBehavior(list, SnapPosition.Center)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    // The band nearest the middle of the wheel.
    val centered by remember {
        derivedStateOf {
            val info = list.layoutInfo
            val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - middle) }?.index ?: selected.ordinal
        }
    }
    LaunchedEffect(centered) { if (centered != selected.ordinal) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    LaunchedEffect(list.isScrollInProgress, centered) { if (!list.isScrollInProgress) onSelect(rings[centered]) }
    Box(modifier.height(WHEEL_ROW * WHEEL_ROWS)) {
        Box(
            Modifier.align(Alignment.Center).fillMaxWidth().height(WHEEL_ROW)
                .clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
        )
        LazyColumn(
            state = list,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = WHEEL_ROW * (WHEEL_ROWS / 2)),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(rings) { i, ring ->
                val isCentered = i == centered
                Box(
                    Modifier.fillMaxWidth().height(WHEEL_ROW).clickable { scope.launch { list.animateScrollToItem(i) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(ringLabel(ring)),
                        style = if (isCentered) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isCentered) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isCentered) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * The distance from the user's usual music, left to right: a tick for each genre, the chosen
 * band shaded, its genres in the accent colour, and a marker at the stretch level.
 */
@Composable
internal fun DistanceGauge(map: GenreMap, selected: Ring, modifier: Modifier) {
    val level = map.level
    val end = level + EXPLORE_REACH
    val from by animateFloatAsState((level + selected.from).coerceAtLeast(0.0).toFloat(), label = "bandFrom")
    val to by animateFloatAsState((level + selected.to).coerceAtMost(end).toFloat(), label = "bandTo")
    // The level marker springs into place from the start of the scale, like a needle.
    val needle = remember { Animatable(0f) }
    LaunchedEffect(level) { needle.animateTo(level.toFloat(), spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessVeryLow)) }
    val track = MaterialTheme.colorScheme.surfaceVariant
    val tick = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
    val accent = MaterialTheme.colorScheme.primary
    val band = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    val marker = MaterialTheme.colorScheme.onSurface
    val label = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val levelText = stringResource(R.string.explore_level, level)
    val nearText = stringResource(R.string.explore_near)
    val farText = stringResource(R.string.explore_far)
    Canvas(modifier) {
        // From the top: the level's label, its marker, the track with the band, the end labels.
        val trackY = 40.dp.toPx()
        fun x(distance: Double) = (distance / end * size.width).toFloat().coerceIn(0f, size.width)
        val bar = 8.dp.toPx()
        drawRoundRect(track, Offset(0f, trackY - bar / 2), Size(size.width, bar), CornerRadius(bar / 2))
        drawRoundRect(band, Offset(x(from.toDouble()), trackY - 3 * bar / 2), Size(x(to.toDouble()) - x(from.toDouble()), 3 * bar), CornerRadius(bar / 2))
        val tickHalf = 6.dp.toPx()
        for (genre in map.genres) {
            val inBand = ring(genre.distance, level) == selected
            val gx = x(genre.distance)
            drawLine(if (inBand) accent else tick, Offset(gx, trackY - tickHalf), Offset(gx, trackY + tickHalf), 1.5.dp.toPx(), StrokeCap.Round)
        }
        // The level: a small triangle above the track and a line through it.
        val lx = x(needle.value.toDouble())
        val tip = trackY - 2 * bar
        val triangle = Path().apply {
            moveTo(lx, tip)
            lineTo(lx - 5.dp.toPx(), tip - 7.dp.toPx())
            lineTo(lx + 5.dp.toPx(), tip - 7.dp.toPx())
            close()
        }
        drawPath(triangle, marker)
        drawLine(marker, Offset(lx, tip), Offset(lx, trackY + 2 * bar), 2.dp.toPx(), StrokeCap.Round)
        val levelLayout = measurer.measure(levelText, label.copy(color = marker))
        val labelX = (lx - levelLayout.size.width / 2).coerceIn(0f, size.width - levelLayout.size.width)
        drawText(levelLayout, topLeft = Offset(labelX, (tip - 8.dp.toPx() - levelLayout.size.height).coerceAtLeast(0f)))
        val small = TextStyle(fontSize = label.fontSize, color = tick.copy(alpha = 0.9f))
        val near = measurer.measure(nearText, small)
        val far = measurer.measure(farText, small)
        val below = size.height - near.size.height
        drawText(near, topLeft = Offset(0f, below))
        drawText(far, topLeft = Offset(size.width - far.size.width, below))
    }
}

@Composable
private fun GenreRow(genre: ExploreGenre, onOpen: (ExploreGenre) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(genre) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(genre.name.replaceFirstChar { it.titlecase(Locale.getDefault()) }, style = MaterialTheme.typography.titleMedium)
            if (genre.path.size > 1) {
                Text(
                    genre.path.joinToString(" → "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            genre.playedLately?.let {
                Text(
                    pluralStringResource(R.plurals.explore_played_lately, it, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(stringResource(R.string.explore_distance, genre.distance), style = MaterialTheme.typography.labelLarge)
            Text(
                pluralStringResource(R.plurals.explore_artists, genre.artists, genre.artists),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A genre's details, sliding up from the bottom like the details of a listen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GenreSheet(open: OpenGenre, onRetry: () -> Unit, onDismiss: () -> Unit) {
    val genre = open.genre
    val link = openLink()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(genre.name.replaceFirstChar { it.titlecase(Locale.getDefault()) }, style = MaterialTheme.typography.headlineSmall)
            if (genre.path.size > 1) {
                Text(
                    stringResource(R.string.home_pick_path, genre.path.joinToString(" → ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when (val details = open.details) {
                DetailsState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.explore_details_loading))
                }
                DetailsState.Failed -> {
                    Text(stringResource(R.string.explore_details_failed))
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.home_try_again)) }
                }
                is DetailsState.Ready -> {
                    details.details.about?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    // Wikipedia's text may be reused with a link to the article and to its licence.
                    details.details.wikipedia?.let { page ->
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            SmallLink(stringResource(R.string.explore_wikipedia)) { link(page) }
                            SmallLink(stringResource(R.string.explore_licence)) { link(CC_BY_SA) }
                        }
                    }
                    SectionTitle(stringResource(R.string.explore_artists_title))
                    if (details.details.artists.isEmpty()) {
                        Text(stringResource(R.string.explore_no_artists), style = MaterialTheme.typography.bodyMedium)
                    }
                    details.details.artists.forEach { artist ->
                        val listeners = artist.listeners?.let { stringResource(R.string.home_listeners, NumberFormat.getIntegerInstance().format(it)) }
                        LinkRow(artist, listeners, round = true)
                    }
                    details.details.playlist?.let { playlist ->
                        SectionTitle(stringResource(R.string.home_pick_playlist))
                        LinkRow(playlist, playlist.detail?.let { stringResource(R.string.home_playlist_by, it) }, round = false)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { link("https://open.spotify.com/search/${Uri.encode(genre.name)}") }) {
                    Text(stringResource(R.string.explore_search_spotify))
                }
                Spacer(Modifier.weight(1f))
                InfoButton(stringResource(R.string.explore_level_info_title), stringResource(R.string.explore_level_note))
            }
        }
    }
}

@Composable
private fun SmallLink(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
    )
}
