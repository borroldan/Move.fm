package com.borroldan.movefm.ui.home

import android.net.Uri
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.borroldan.movefm.R
import com.borroldan.movefm.data.home.DailyPick
import com.borroldan.movefm.data.home.Feedback
import com.borroldan.movefm.data.home.Forgotten
import com.borroldan.movefm.data.home.GENRE_LISTENS
import com.borroldan.movefm.data.home.GoalType
import com.borroldan.movefm.data.home.PickListened
import com.borroldan.movefm.data.home.PickStatus
import com.borroldan.movefm.data.home.Suggestion
import com.borroldan.movefm.data.home.WeekGoals
import com.borroldan.movefm.ui.common.ArtistPlaceholder
import com.borroldan.movefm.ui.common.Expandable
import com.borroldan.movefm.ui.common.InfoButton
import com.borroldan.movefm.ui.common.TitleWithInfo
import com.borroldan.movefm.ui.theme.GlassCard
import com.borroldan.movefm.ui.theme.ReadableWidth
import com.borroldan.movefm.ui.theme.ShimmerLines
import com.borroldan.movefm.ui.theme.TwoColumnWidth
import com.borroldan.movefm.ui.theme.burst
import com.borroldan.movefm.ui.theme.entrance
import com.borroldan.movefm.ui.theme.readableWidth
import com.borroldan.movefm.ui.theme.rememberReveal
import com.borroldan.movefm.ui.theme.settleIn
import java.text.NumberFormat
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(onExplore: (String?) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val pick by viewModel.pick.collectAsStateWithLifecycle()
    val week by viewModel.week.collectAsStateWithLifecycle()
    val weekFailed by viewModel.weekFailed.collectAsStateWithLifecycle()
    val record by viewModel.record.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.onShown() } }
    var editingGoals by rememberSaveable { mutableStateOf(false) }
    val testDate by viewModel.testDate.collectAsStateWithLifecycle()
    val swap by viewModel.swap.collectAsStateWithLifecycle()
    val pastPicks by viewModel.pastPicks.collectAsStateWithLifecycle()
    val nearby by viewModel.nearby.collectAsStateWithLifecycle()

    val pickCard = @Composable {
        PickCard(
            pick,
            record,
            swap,
            PickActions(viewModel::setFeedback, viewModel::retryPick, viewModel::swapPick, viewModel::revertPick, viewModel::showPastPicks),
            Modifier.entrance(0),
        )
    }
    val otherCards = @Composable {
        if (pick is PickState.Shown) NearbyCard(nearby, (pick as PickState.Shown).pick.genre, onExplore, Modifier.entrance(1))
        WeekCard(
            week,
            weekFailed,
            onEditGoals = { editingGoals = true },
            onSkip = { viewModel.setGoals(WeekGoals(emptyMap(), skipped = true)) },
            onRetry = viewModel::loadWeek,
            modifier = Modifier.entrance(2),
        )
        (pick as? PickState.Shown)?.pick?.rediscover?.let { RediscoverCard(it.artist, it.genre, Modifier.entrance(3)) }
        Text(
            stringResource(R.string.home_sources),
            Modifier.entrance(4),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Sideways or on a tablet the pick takes the left column and the rest the right one.
        val twoColumns = maxWidth >= TwoColumnWidth
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).readableWidth(if (twoColumns) WIDE_WIDTH else ReadableWidth).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            testDate?.let { TestDateBanner(it.toString()) }
            if (twoColumns) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { pickCard() }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { otherCards() }
                }
            } else {
                pickCard()
                otherCards()
            }
        }
    }
    pastPicks?.let { state ->
        PastPicksSheet(state, onMore = viewModel::morePastPicks, onRetry = viewModel::retryPastPicks, onDismiss = viewModel::hidePastPicks)
    }
    val current = week
    if (editingGoals && current != null) {
        GoalsDialog(
            options = current.options,
            current = current.goals?.takeIf { !it.skipped },
            onDismiss = { editingGoals = false },
            onSave = {
                viewModel.setGoals(it)
                editingGoals = false
            },
        )
    }
}

/** Shown while the developer tools of a test build have moved the date, so the page is not taken for today's. */
@Composable
private fun TestDateBanner(date: String) {
    GlassCard(Modifier.fillMaxWidth(), MaterialTheme.colorScheme.tertiaryContainer) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Build, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.home_test_date, date), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/** What the pick card's buttons do. */
private class PickActions(
    val onFeedback: (Feedback?) -> Unit,
    val onRetry: () -> Unit,
    val onSwap: () -> Unit,
    val onRevert: () -> Unit,
    val onPastPicks: () -> Unit,
)

@Composable
private fun PickCard(state: PickState, record: PickRecord?, swap: SwapState, actions: PickActions, modifier: Modifier = Modifier) {
    GlassCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.home_pick_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            // A swap slides the old genre out and the new one in; loading and errors cross-fade.
            AnimatedContent(
                targetState = state to swap.running,
                contentKey = { (s, swapping) -> pickKey(s, swapping) },
                transitionSpec = {
                    val from = pickKey(initialState.first, initialState.second)
                    val to = pickKey(targetState.first, targetState.second)
                    if (from.isSliding() && to.isSliding()) {
                        (slideInHorizontally { it / 3 } + fadeIn(tween(260))) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut(tween(160)))
                    } else {
                        fadeIn(tween(260, delayMillis = 60)) togetherWith fadeOut(tween(140))
                    } using SizeTransform(clip = false)
                },
                label = "pick",
            ) { (state, swapping) ->
              Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                state is PickState.Shown && swapping -> Working(stringResource(R.string.home_swap_running))
                state == PickState.Loading -> ShimmerLines(4)
                state == PickState.Preparing -> Working(stringResource(R.string.home_pick_preparing))
                state == PickState.Failed -> Text(stringResource(R.string.home_pick_failed))
                state is PickState.Shown -> when (state.pick.status) {
                    PickStatus.READY -> ReadyPick(state.pick, record, swap.problem, actions)
                    PickStatus.NO_GENRES, PickStatus.NOTHING_FOUND, PickStatus.UNREACHABLE -> {
                        Text(
                            stringResource(
                                when (state.pick.status) {
                                    PickStatus.NO_GENRES -> R.string.home_pick_no_genres
                                    PickStatus.UNREACHABLE -> R.string.home_pick_unreachable
                                    else -> R.string.home_pick_nothing
                                },
                            ),
                        )
                        TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.home_try_again)) }
                    }
                }
            }
              }
            }
            if (state is PickState.Shown && !swap.running) {
                HorizontalDivider()
                FilledTonalButton(
                    onClick = actions.onPastPicks,
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Icon(ClockIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.home_past_picks), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Working(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ShimmerLines(3)
    }
}

/** What the pick card shows, for its animation: the genre itself, a swap in progress, or another state. */
private fun pickKey(state: PickState, swapping: Boolean): String = when {
    state is PickState.Shown && swapping -> "swap"
    state is PickState.Shown -> "pick:${state.pick.genre}:${state.pick.status}"
    else -> state::class.java.simpleName
}

private fun String.isSliding() = this == "swap" || startsWith("pick:")

private val WIDE_WIDTH = 1100.dp

@Composable
private fun ReadyPick(pick: DailyPick, record: PickRecord?, swapProblem: SwapProblem?, actions: PickActions) {
    Text(
        pick.genre.orEmpty().replaceFirstChar { it.titlecase(Locale.getDefault()) },
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.settleIn(pick.genre),
    )
    if (pick.path.size > 1) {
        Text(
            stringResource(R.string.home_pick_path, pick.path.joinToString(" → ")),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    pick.playedLately?.let {
        Text(pluralStringResource(R.plurals.home_pick_played_lately, it, it), style = MaterialTheme.typography.bodySmall)
    }
    pick.artist?.let { artist ->
        SectionTitle(stringResource(R.string.home_pick_artist))
        val listeners = artist.listeners?.let { stringResource(R.string.home_listeners, NumberFormat.getIntegerInstance().format(it)) }
        LinkRow(artist, listeners, round = true)
    }
    if (pick.albums.isNotEmpty()) {
        SectionTitle(stringResource(R.string.home_pick_albums))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pick.albums.forEach { AlbumTile(it, Modifier.weight(1f)) }
        }
    }
    pick.playlist?.let { playlist ->
        SectionTitle(stringResource(R.string.home_pick_playlist))
        LinkRow(playlist, playlist.detail?.let { stringResource(R.string.home_playlist_by, it) }, round = false)
    }
    ListenedSection(pick.listened, pick.albums.size)
    HorizontalDivider()
    TitleWithInfo(stringResource(R.string.home_feedback_question), stringResource(R.string.home_feedback_explain), style = MaterialTheme.typography.titleSmall)
    FeedbackButtons(pick.feedback, actions.onFeedback)
    if (pick.canSwap()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = actions.onSwap, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.home_swap))
            }
            InfoButton(stringResource(R.string.home_swap), stringResource(R.string.home_swap_note))
        }
    }
    swapProblem?.let {
        Text(
            stringResource(if (it == SwapProblem.NOTHING_ELSE) R.string.home_swap_nothing else R.string.home_swap_unreachable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    pick.swappedFrom?.let {
        Text(stringResource(R.string.home_swapped_from, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (pick.canRevert()) {
        // In case "Show me another" was pressed by accident.
        TextButton(onClick = actions.onRevert, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.home_revert, pick.swappedFrom.orEmpty()))
        }
    }
    pick.revertedFrom?.let {
        Text(stringResource(R.string.home_reverted_from), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    pick.feedback?.let {
        Text(
            stringResource(
                when (it) {
                    Feedback.LIKE -> R.string.home_feedback_like_note
                    Feedback.NEUTRAL -> R.string.home_feedback_neutral_note
                    Feedback.DISLIKE -> R.string.home_feedback_dislike_note
                },
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    pick.level?.let { level ->
        val text = if (record != null) {
            stringResource(R.string.home_level_record, level, record.liked, record.rated)
        } else {
            stringResource(R.string.home_level, level)
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What of the pick the user has listened to since it was made. */
@Composable
private fun ListenedSection(listened: PickListened, albums: Int) {
    val heard = listened.albums.count { it > 0 }
    val genre = if (listened.genreDone) "✓" else "${listened.genre}/$GENRE_LISTENS"
    val artist = if (listened.artist > 0) "✓" else "–"
    Expandable(
        "home_listened",
        stringResource(R.string.home_listened_title),
        if (albums > 0) {
            stringResource(R.string.home_listened_summary, genre, artist, "$heard/$albums")
        } else {
            stringResource(R.string.home_listened_summary_no_albums, genre, artist)
        },
        titleStyle = MaterialTheme.typography.titleSmall.copy(color = MaterialTheme.colorScheme.primary),
        info = listOf(stringResource(R.string.home_listened_note)),
    ) {
        ListenedRow(
            listened.genreDone,
            when {
                listened.genreDone -> pluralStringResource(R.plurals.home_listened_genre, listened.genre, listened.genre)
                listened.genre > 0 -> stringResource(R.string.home_listened_genre_partial, listened.genre, GENRE_LISTENS)
                else -> stringResource(R.string.home_listened_genre_none)
            },
        )
        ListenedRow(
            listened.artist > 0,
            if (listened.artist > 0) pluralStringResource(R.plurals.home_listened_artist, listened.artist, listened.artist) else stringResource(R.string.home_listened_artist_none),
        )
        if (albums > 0) ListenedRow(heard > 0, stringResource(R.string.home_listened_albums, heard, albums))
    }
}

@Composable
private fun ListenedRow(done: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = if (done) feedbackColor(Feedback.LIKE) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Opens a web link. Some links come from other services' answers (Wikipedia's page address), so
 * only http(s) links are opened: another scheme could start some other app on the phone.
 */
@Composable
internal fun openLink(): (String?) -> Unit {
    val handler = LocalUriHandler.current
    return { url -> if (url != null && isWebLink(url)) runCatching { handler.openUri(url) } }
}

internal fun isWebLink(url: String): Boolean = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

@Composable
internal fun LinkRow(item: Suggestion, subtitle: String?, round: Boolean) {
    val open = openLink()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = item.url != null) { open(item.url) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(item.image, Modifier.size(56.dp), round)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (item.url != null) {
                Text(stringResource(R.string.home_open_spotify), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun AlbumTile(album: Suggestion, modifier: Modifier) {
    val open = openLink()
    Column(modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = album.url != null) { open(album.url) }) {
        Cover(album.image, Modifier.fillMaxWidth().aspectRatio(1f), round = false)
        Spacer(Modifier.height(4.dp))
        Text(album.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        album.detail?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun Cover(image: String?, modifier: Modifier, round: Boolean) {
    val shaped = modifier.clip(if (round) CircleShape else RoundedCornerShape(6.dp))
    when {
        image != null -> AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = shaped)
        // Round covers are always artists.
        round -> ArtistPlaceholder(modifier)
        else -> Box(shaped.background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

/** Liked, neutral and disliked in green, amber and red, each with an icon and a label, so color is not the only cue. */
@Composable
internal fun feedbackColor(feedback: Feedback): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (feedback) {
        Feedback.LIKE -> if (dark) Color(0xFF81C995) else Color(0xFF1E8E3E)
        Feedback.NEUTRAL -> if (dark) Color(0xFFFDD663) else Color(0xFFB06000)
        Feedback.DISLIKE -> if (dark) Color(0xFFF28B82) else Color(0xFFD93025)
    }
}

@Composable
private fun FeedbackButtons(selected: Feedback?, onFeedback: (Feedback?) -> Unit) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val burstColor = MaterialTheme.colorScheme.primary
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Feedback.entries.forEach { option ->
            val color = feedbackColor(option)
            val chosen = option == selected
            val bounce = remember { Animatable(1f) }
            var bursts by remember { mutableIntStateOf(0) }
            Surface(
                // Tapping the chosen answer again takes it back.
                onClick = {
                    onFeedback(if (chosen) null else option)
                    view.performHapticFeedback(if (chosen) HapticFeedbackConstants.CLOCK_TICK else CONFIRM)
                    if (!chosen && option == Feedback.LIKE) bursts++
                    scope.launch {
                        bounce.snapTo(0.88f)
                        bounce.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium))
                    }
                },
                modifier = Modifier.weight(1f).burst(bursts, burstColor).graphicsLayer {
                    scaleX = bounce.value
                    scaleY = bounce.value
                },
                shape = RoundedCornerShape(12.dp),
                color = if (chosen) color.copy(alpha = 0.18f) else Color.Transparent,
                border = BorderStroke(if (chosen) 2.dp else 1.dp, if (chosen) color else MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    when (option) {
                        Feedback.LIKE -> Icon(Icons.Filled.ThumbUp, null, tint = color)
                        Feedback.NEUTRAL -> Icon(NeutralFace, null, tint = color)
                        Feedback.DISLIKE -> Icon(Icons.Filled.ThumbUp, null, tint = color, modifier = Modifier.rotate(180f))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(
                            when (option) {
                                Feedback.LIKE -> R.string.home_feedback_like
                                Feedback.NEUTRAL -> R.string.home_feedback_neutral
                                Feedback.DISLIKE -> R.string.home_feedback_dislike
                            },
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** A face with a straight mouth; the core icon set has no neutral face. */
internal val NeutralFace: ImageVector by lazy {
    ImageVector.Builder("NeutralFace", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f) {
            moveTo(12f, 3f)
            arcToRelative(9f, 9f, 0f, true, true, 0f, 18f)
            arcToRelative(9f, 9f, 0f, true, true, 0f, -18f)
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(9f, 8.5f)
            arcToRelative(1.5f, 1.5f, 0f, true, true, 0f, 3f)
            arcToRelative(1.5f, 1.5f, 0f, true, true, 0f, -3f)
            moveTo(15f, 8.5f)
            arcToRelative(1.5f, 1.5f, 0f, true, true, 0f, 3f)
            arcToRelative(1.5f, 1.5f, 0f, true, true, 0f, -3f)
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
            moveTo(8.5f, 15.5f)
            lineTo(15.5f, 15.5f)
        }
    }.build()
}

@Composable
private fun WeekCard(
    week: WeekState?,
    failed: Boolean,
    onEditGoals: () -> Unit,
    onSkip: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.home_week_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            when {
                week == null && failed -> {
                    Text(stringResource(R.string.home_week_failed))
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.home_try_again)) }
                }
                week == null -> ShimmerLines(3)
                else -> WeekContent(week, onEditGoals, onSkip)
            }
        }
    }
}

@Composable
private fun WeekContent(week: WeekState, onEditGoals: () -> Unit, onSkip: () -> Unit) {
    Text(
        stringResource(
            R.string.home_week_summary,
            pluralStringResource(R.plurals.home_new_artists, week.values.newArtists.toInt(), week.values.newArtists.toInt()),
            pluralStringResource(R.plurals.home_new_genres, week.values.newGenres.toInt(), week.values.newGenres.toInt()),
            duration(week.minutes),
        ),
    )
    week.lastWeek?.let { (reached, set) ->
        Text(
            stringResource(R.string.home_last_week_goals, reached, set),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val goals = week.goals
    val grow by rememberReveal(week.progress.map { it.type })
    when {
        goals == null -> {
            Text(stringResource(R.string.home_goals_prompt))
            Row {
                TextButton(onClick = onEditGoals) { Text(stringResource(R.string.home_goals_choose)) }
                TextButton(onClick = onSkip) { Text(stringResource(R.string.home_goals_skip)) }
            }
        }
        goals.skipped || week.progress.isEmpty() -> {
            Text(stringResource(R.string.home_goals_none), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onEditGoals) { Text(stringResource(R.string.home_goals_choose)) }
        }
        else -> {
            week.progress.forEach { goal ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(goalLabel(goal.type)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        if (goal.done) {
                            Icon(Icons.Filled.CheckCircle, stringResource(R.string.home_goal_done), Modifier.size(18.dp), tint = feedbackColor(Feedback.LIKE))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            stringResource(R.string.home_goal_value, formatGoal(goal.type, goal.value), formatGoal(goal.type, goal.target)),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    LinearProgressIndicator(progress = { goal.fraction * grow }, modifier = Modifier.fillMaxWidth())
                }
            }
            TextButton(onClick = onEditGoals) { Text(stringResource(R.string.home_goals_change)) }
        }
    }
}

fun goalLabel(type: GoalType): Int = when (type) {
    GoalType.NEW_GENRES -> R.string.goal_new_genres
    GoalType.NEW_ARTISTS -> R.string.goal_new_artists
    GoalType.VARIETY -> R.string.goal_variety
    GoalType.OUTSIDE_COMFORT -> R.string.goal_outside_comfort
    GoalType.DAILY_PICKS -> R.string.goal_daily_picks
}

/** Counts as whole numbers, variety with one decimal, the comfort zone share as a percent. */
fun formatGoal(type: GoalType, value: Double): String = when (type) {
    GoalType.VARIETY -> String.format(Locale.getDefault(), "%.1f", value)
    GoalType.OUTSIDE_COMFORT -> String.format(Locale.getDefault(), "%.0f%%", value)
    else -> String.format(Locale.getDefault(), "%.0f", kotlin.math.floor(value + 1e-9))
}

@Composable
private fun duration(minutes: Double): String {
    val total = minutes.toInt()
    return if (total >= 60) stringResource(R.string.home_hours_minutes, total / 60, total % 60) else stringResource(R.string.home_minutes, total)
}

/** "March 2026" in the phone's language; read each time, as the language can change while the app runs. */
private fun monthName(id: String): String =
    runCatching { YearMonth.parse(id).format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault())) }.getOrDefault(id)

@Composable
private fun RediscoverCard(artist: Forgotten?, genre: Forgotten?, modifier: Modifier = Modifier) {
    if (artist == null && genre == null) return
    val open = openLink()
    GlassCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.home_rediscover_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            artist?.let { a ->
                val url = a.artistId?.let { "https://open.spotify.com/artist/$it" } ?: searchUrl(a.name)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { open(url) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(a.image, Modifier.size(56.dp), round = true)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            pluralStringResource(R.plurals.home_rediscover_listens, a.listens, a.listens, monthName(a.lastMonth)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        a.album?.let { Text(stringResource(R.string.home_rediscover_album, it), style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            genre?.let { g ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { open(searchUrl(g.name)) }) {
                    Text(stringResource(R.string.home_rediscover_genre, g.name), style = MaterialTheme.typography.titleSmall)
                    Text(
                        pluralStringResource(R.plurals.home_rediscover_listens, g.listens, g.listens, monthName(g.lastMonth)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun searchUrl(query: String) = "https://open.spotify.com/search/" + Uri.encode(query)

/** The haptic for a chosen answer: a confirmation where Android has one (11+), otherwise a key tap. */
private val CONFIRM = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
