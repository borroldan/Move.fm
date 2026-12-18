package com.borroldan.movefm.ui.history

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.borroldan.movefm.R
import com.borroldan.movefm.data.genre.GenreResult
import com.borroldan.movefm.data.genre.GenreTagger
import com.borroldan.movefm.data.history.HistoryRepository
import com.borroldan.movefm.data.history.Play
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val PAGE_SIZE = 50

sealed interface HistoryUiState {
    data object Loading : HistoryUiState
    data object Error : HistoryUiState
    data class Loaded(val plays: List<Play>, val canLoadMore: Boolean) : HistoryUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val history: HistoryRepository,
    private val genres: GenreTagger,
) : ViewModel() {
    suspend fun genresFor(play: Play): GenreResult = genres.genresOf(play)

    /** The album's date and the song's original year, fetched and stored if the listen lacks them. */
    suspend fun releaseFor(play: Play): Release {
        val date = history.releaseDateOf(play)
        return Release(date, genres.originalYearOf(play.copy(releaseDate = date)))
    }

    private val limit = MutableStateFlow(PAGE_SIZE)

    val state = limit
        .flatMapLatest { n ->
            history.recentPlays(n)
                .map<List<Play>, HistoryUiState> { HistoryUiState.Loaded(it, canLoadMore = it.size >= n) }
                .catch {
                    Log.w("MoveFmHistory", "Reading the history failed", it)
                    emit(HistoryUiState.Error)
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState.Loading)

    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()

    private val _syncError = MutableStateFlow<Int?>(null)
    val syncError = _syncError.asStateFlow()

    init {
        // Opening the page fetches the newest plays without waiting for the background job.
        refresh()
    }

    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            _syncError.value = runCatching { history.sync() }.fold(
                onSuccess = { null },
                onFailure = {
                    Log.w("MoveFmHistory", "Sync failed", it)
                    R.string.history_sync_failed
                },
            )
            _refreshing.value = false
        }
    }

    fun loadMore() {
        limit.value += PAGE_SIZE
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(viewModel: HistoryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val syncError by viewModel.syncError.collectAsStateWithLifecycle()

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize()) {
        when (val current = state) {
            HistoryUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            HistoryUiState.Error -> CenteredMessage(R.string.history_load_failed)
            is HistoryUiState.Loaded ->
                if (current.plays.isEmpty()) {
                    CenteredMessage(syncError ?: R.string.history_none_yet)
                } else {
                    PlayList(current, syncError, viewModel::loadMore, viewModel::genresFor, viewModel::releaseFor)
                }
        }
    }
}

@Composable
private fun PlayList(
    state: HistoryUiState.Loaded,
    @StringRes syncError: Int?,
    onLoadMore: () -> Unit,
    loadGenres: suspend (Play) -> GenreResult,
    loadRelease: suspend (Play) -> Release,
) {
    val listState = rememberLazyListState()
    val zone = remember { ZoneId.systemDefault() }
    var selected by remember { mutableStateOf<Play?>(null) }
    val days = remember(state.plays) { state.plays.groupBy { Instant.ofEpochMilli(it.playedAt).atZone(zone).toLocalDate() } }
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, state.plays.size) {
        if (nearEnd && state.canLoadMore) onLoadMore()
    }

    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        if (syncError != null) {
            item {
                Text(
                    stringResource(syncError),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(12.dp),
                )
            }
        }
        days.forEach { (day, plays) ->
            item(key = "day-$day") { DayHeader(day) }
            items(plays, key = { it.key }) { play -> PlayRow(play, zone) { selected = play } }
        }
    }
    selected?.let { PlayDetailsSheet(it, zone, loadGenres, loadRelease) { selected = null } }
}

@Composable
private fun DayHeader(day: LocalDate) {
    Text(
        day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun PlayRow(play: Play, zone: ZoneId, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val cover = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp))
        if (play.imageUrl != null) {
            AsyncImage(model = play.imageUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = cover)
        } else {
            // Imported plays have no cover.
            Box(cover.background(MaterialTheme.colorScheme.surfaceVariant))
        }
        Column(Modifier.weight(1f)) {
            Text(play.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                play.artists.joinToString { it.name },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            Instant.ofEpochMilli(play.playedAt).atZone(zone).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Scrollable, so pull-to-refresh also works on an empty page. */
@Composable
private fun CenteredMessage(@StringRes text: Int) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillParentMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(text), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
