package com.borroldan.movefm.ui.history

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.borroldan.movefm.R
import com.borroldan.movefm.data.genre.GenreResult
import com.borroldan.movefm.data.history.Play
import com.borroldan.movefm.data.history.releaseLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The album's release date as Spotify gives it, and the song's original year (0 if unknown). */
data class Release(val albumDate: String?, val originalYear: Int?)

/** Slides up from the bottom with everything known about one listen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayDetailsSheet(
    play: Play,
    zone: ZoneId,
    loadGenres: suspend (Play) -> GenreResult,
    loadRelease: suspend (Play) -> Release,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val cover = Modifier.fillMaxWidth(0.75f).aspectRatio(1f).clip(RoundedCornerShape(8.dp))
            val image = play.coverUrl ?: play.imageUrl
            if (image != null) {
                AsyncImage(model = image, contentDescription = stringResource(R.string.album_cover), contentScale = ContentScale.Crop, modifier = cover)
            } else {
                Box(cover.background(MaterialTheme.colorScheme.surfaceVariant))
            }
            Text(play.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            play.album?.let {
                // Sized between the title and the artists.
                Text(it, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), textAlign = TextAlign.Center)
            }
            Text(
                play.artists.joinToString { it.name },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            HorizontalDivider()
            // Live listens are stored with their start time, the others with their end time.
            val time = Instant.ofEpochMilli(play.playedAt).atZone(zone)
            Detail(R.string.detail_played, time.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)))
            play.durationMs?.let { Detail(R.string.detail_length, formatDuration(it)) }
            // Listens saved before these existed fetch them the first time they are opened.
            val release by produceState(Release(play.releaseDate, play.originalYear), play.key) {
                if (value.originalYear == null || (value.albumDate == null && play.trackId != null)) value = loadRelease(play)
            }
            val locale = LocalConfiguration.current.locales[0]
            releaseLabel(release.albumDate, release.originalYear, locale)?.let { label ->
                val text = label.albumYear?.let { stringResource(R.string.released_with_album, label.date, it) } ?: label.date
                Detail(R.string.detail_released, text)
            }

            HorizontalDivider()
            Text(stringResource(R.string.detail_genres), style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth())
            Genres(play, loadGenres)

            play.trackId?.let { id -> OpenInSpotifyButton(id) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Genres(play: Play, loadGenres: suspend (Play) -> GenreResult) {
    val result by produceState<GenreResult?>(null, play.key) { value = loadGenres(play) }
    val note = Modifier.fillMaxWidth()
    when (val r = result) {
        null -> Row(note, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.genres_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is GenreResult.Found -> FlowRow(note, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            r.genres.forEach { genre ->
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(genre, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
        GenreResult.Unknown -> Text(stringResource(R.string.genres_unknown), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = note)
        GenreResult.Failed -> Text(stringResource(R.string.genres_failed), color = MaterialTheme.colorScheme.error, modifier = note)
    }
}

@Composable
private fun Detail(@StringRes label: Int, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.4f))
        Text(value, modifier = Modifier.weight(0.6f), textAlign = TextAlign.End)
    }
}

@Composable
private fun OpenInSpotifyButton(trackId: String) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            // Opens the Spotify app if it is installed, otherwise the browser.
            val intent = Intent(Intent.ACTION_VIEW, "https://open.spotify.com/track/$trackId".toUri())
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                // Nothing can open it; the button simply does nothing.
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.open_in_spotify)) }
}

internal fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
