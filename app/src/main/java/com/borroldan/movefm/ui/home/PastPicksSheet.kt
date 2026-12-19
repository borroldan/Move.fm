package com.borroldan.movefm.ui.home

import com.borroldan.movefm.ui.theme.ShimmerLines
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.borroldan.movefm.R
import com.borroldan.movefm.data.home.DailyPick
import com.borroldan.movefm.data.home.Feedback
import com.borroldan.movefm.data.home.Suggestion
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Older picks are loaded when the list is this close to its end. */
private const val LOAD_AHEAD = 3

/**
 * The past picks, newest first, two lines each: the genre with the artist, then the three albums.
 * Slides up from the bottom like the details of a listen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PastPicksSheet(state: PastPicksState, onMore: () -> Unit, onRetry: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val list = rememberLazyListState()
        val nearEnd by remember { derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - LOAD_AHEAD } }
        LaunchedEffect(nearEnd, state.picks.size) { if (nearEnd) onMore() }
        LazyColumn(state = list, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            item {
                Text(stringResource(R.string.past_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.past_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
            }
            items(state.picks, key = { it.day.toString() }) { pick ->
                HorizontalDivider()
                PastPick(pick)
            }
            item {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 32.dp), contentAlignment = Alignment.Center) {
                    when {
                        state.loading -> ShimmerLines(3, Modifier.padding(horizontal = 24.dp).fillMaxWidth())
                        state.failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.past_failed), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = onRetry) { Text(stringResource(R.string.home_try_again)) }
                        }
                        state.picks.isEmpty() -> Text(stringResource(R.string.past_empty), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun PastPick(pick: DailyPick) {
    val open = openLink()
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        DateBadge(pick.day)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        pick.genre.orEmpty().replaceFirstChar { it.titlecase(Locale.getDefault()) },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    pick.artist?.let { artist ->
                        Text(" · ", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            Modifier.weight(1f, fill = false).clip(RoundedCornerShape(12.dp)).clickable(enabled = artist.url != null) { open(artist.url) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Cover(artist.image, Modifier.size(24.dp), round = true)
                            Spacer(Modifier.width(6.dp))
                            Text(artist.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                // The user's rating of the day, on a tinted circle so it is seen at a glance.
                pick.feedback?.let {
                    Box(
                        Modifier.padding(start = 8.dp).size(30.dp).clip(CircleShape).background(feedbackColor(it).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) { FeedbackIcon(it, Modifier.size(18.dp)) }
                }
            }
            if (pick.albums.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pick.albums.forEach { AlbumChip(it, Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** The day as on a calendar page: month above, day below, and the year if it is not this one. */
@Composable
private fun DateBadge(day: LocalDate) {
    Column(Modifier.width(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            day.format(DateTimeFormatter.ofPattern("MMM", Locale.getDefault())).uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
        Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium)
        if (day.year != LocalDate.now().year) {
            Text(day.year.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AlbumChip(album: Suggestion, modifier: Modifier) {
    val open = openLink()
    Column(modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = album.url != null) { open(album.url) }) {
        Cover(album.image, Modifier.size(48.dp), round = false)
        Spacer(Modifier.height(4.dp))
        Text(album.name, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The rating's icon in its colour, as on the rating buttons. */
@Composable
internal fun FeedbackIcon(feedback: Feedback, modifier: Modifier = Modifier) {
    val color = feedbackColor(feedback)
    val label = stringResource(
        when (feedback) {
            Feedback.LIKE -> R.string.home_feedback_like
            Feedback.NEUTRAL -> R.string.home_feedback_neutral
            Feedback.DISLIKE -> R.string.home_feedback_dislike
        },
    )
    when (feedback) {
        Feedback.LIKE -> Icon(Icons.Filled.ThumbUp, label, tint = color, modifier = modifier)
        Feedback.NEUTRAL -> Icon(NeutralFace, label, tint = color, modifier = modifier)
        Feedback.DISLIKE -> Icon(Icons.Filled.ThumbUp, label, tint = color, modifier = modifier.rotate(180f))
    }
}
