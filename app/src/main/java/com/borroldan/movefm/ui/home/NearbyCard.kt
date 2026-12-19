package com.borroldan.movefm.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.borroldan.movefm.R
import com.borroldan.movefm.data.home.Ring
import com.borroldan.movefm.data.home.ring
import com.borroldan.movefm.ui.explore.DistanceGauge
import java.time.LocalDate
import java.util.Locale
import kotlin.random.Random

/** Genres offered on the card, chosen anew each day. */
private const val NEARBY_SHOWN = 3

/**
 * The explorer's place on the home page, under the daily pick: the gauge of the genres around the
 * user's level and a few genres of their zone. The card opens the explorer, a genre opens its details.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NearbyCard(state: NearbyState, pickGenre: String?, onExplore: (String?) -> Unit) {
    Card(
        onClick = { onExplore(null) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val zone = (state as? NearbyState.Ready)?.map?.let { map -> map.genres.filter { ring(it.distance, map.level) == Ring.ZONE } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(CompassIcon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.nearby_title), style = MaterialTheme.typography.titleMedium)
                    zone?.let {
                        Text(
                            pluralStringResource(R.plurals.nearby_subtitle, it.count { g -> g.playedLately == null }, it.count { g -> g.playedLately == null }),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        )
                    }
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
            when (state) {
                NearbyState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.nearby_loading), style = MaterialTheme.typography.bodySmall)
                }
                NearbyState.Failed -> Text(stringResource(R.string.nearby_failed), style = MaterialTheme.typography.bodySmall)
                is NearbyState.Ready -> if (state.map.genres.isNotEmpty()) {
                    DistanceGauge(state.map, Ring.ZONE, Modifier.fillMaxWidth().height(72.dp))
                    val day = LocalDate.now().toEpochDay()
                    val offered = remember(zone, pickGenre, day) {
                        // Unheard genres first; known ones only once the zone runs short of them.
                        zone.orEmpty().filter { it.name != pickGenre }.shuffled(Random(day)).sortedBy { it.playedLately != null }.take(NEARBY_SHOWN)
                    }
                    if (offered.isNotEmpty()) {
                        Text(stringResource(R.string.nearby_try), style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            offered.forEach { genre ->
                                SuggestionChip(
                                    onClick = { onExplore(genre.name) },
                                    label = {
                                        Text(
                                            genre.name.replaceFirstChar { it.titlecase(Locale.getDefault()) },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
