package com.borroldan.movefm.ui.history

import com.borroldan.movefm.ui.theme.ShimmerLines
import com.borroldan.movefm.ui.theme.readableWidth
import com.borroldan.movefm.ui.theme.shimmer
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import java.time.YearMonth
import java.time.format.TextStyle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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

    /**
     * [plays] newest first. Around a jumped-to month, [olderCount] of them are older than [anchor]
     * and the rest newer; without a jump [anchor] is null and all of them count as older.
     */
    data class Loaded(
        val plays: List<Play>,
        val anchor: Long?,
        val olderCount: Int,
        val canLoadOlder: Boolean,
        val canLoadNewer: Boolean,
    ) : HistoryUiState
}

/** A jump to a month: [id] tells jumps apart, so jumping to the same month again scrolls again. */
data class Jump(val id: Int, val month: YearMonth?, val anchor: Long?)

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

    private val zone = ZoneId.systemDefault()
    private val _jump = MutableStateFlow(Jump(0, null, null))
    val jump: StateFlow<Jump> = _jump.asStateFlow()
    private val olderLimit = MutableStateFlow(PAGE_SIZE)
    private val newerLimit = MutableStateFlow(PAGE_SIZE)

    /** The month of the oldest listen, kept current (for example after an import): the picker offers nothing earlier. */
    val firstMonth: StateFlow<YearMonth?> = history.firstPlayedAt()
        .map { first -> first?.let { YearMonth.from(Instant.ofEpochMilli(it).atZone(zone)) } }
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val state = combine(_jump, olderLimit, newerLimit) { jump, older, newer -> Triple(jump.anchor, older, newer) }
        .flatMapLatest { (anchor, older, newer) ->
            // Around a jump: the newest listens before the month ends, and the oldest ones from then on.
            val olderPlays = history.recentPlays(older, before = anchor)
            val loaded = if (anchor == null) {
                olderPlays.map { HistoryUiState.Loaded(it, null, it.size, canLoadOlder = it.size >= older, canLoadNewer = false) }
            } else {
                combine(olderPlays, history.playsFrom(anchor, newer)) { o, n ->
                    HistoryUiState.Loaded(n + o, anchor, o.size, canLoadOlder = o.size >= older, canLoadNewer = n.size >= newer)
                }
            }
            loaded.map<HistoryUiState.Loaded, HistoryUiState> { it }.catch {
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

    /** Shows [month] in the middle of its newer and older listens, or the latest ones for null. */
    fun jumpTo(month: YearMonth?) {
        olderLimit.value = PAGE_SIZE
        newerLimit.value = PAGE_SIZE
        val anchor = month?.plusMonths(1)?.atDay(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
        _jump.value = Jump(_jump.value.id + 1, month, anchor)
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

    // A page is asked for only once the previous one has arrived, however often the list asks.
    fun loadOlder() {
        val s = state.value as? HistoryUiState.Loaded ?: return
        if (s.canLoadOlder && s.olderCount >= olderLimit.value) olderLimit.value += PAGE_SIZE
    }

    fun loadNewer() {
        val s = state.value as? HistoryUiState.Loaded ?: return
        if (s.canLoadNewer && s.plays.size - s.olderCount >= newerLimit.value) newerLimit.value += PAGE_SIZE
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(viewModel: HistoryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val syncError by viewModel.syncError.collectAsStateWithLifecycle()
    val jump by viewModel.jump.collectAsStateWithLifecycle()
    val firstMonth by viewModel.firstMonth.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val loaded = state as? HistoryUiState.Loaded
    val days = remember(loaded?.plays) {
        loaded?.plays.orEmpty().groupBy { Instant.ofEpochMilli(it.playedAt).atZone(zone).toLocalDate() }
    }
    // The day of each list item, for the title and the scroll bar; the error banner belongs to the first day.
    val itemDays = remember(days, syncError) {
        buildList {
            if (syncError != null) days.keys.firstOrNull()?.let(::add)
            days.forEach { (day, plays) -> repeat(plays.size + 1) { add(day) } }
        }
    }
    val shownMonth by remember(itemDays) { derivedStateOf { itemDays.getOrNull(listState.firstVisibleItemIndex)?.let(YearMonth::from) } }
    val atNewest by remember(jump) { derivedStateOf { jump.anchor == null && listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 } }

    Column(Modifier.fillMaxSize().readableWidth(HISTORY_WIDTH)) {
        JumpBar(
            month = if (atNewest) null else shownMonth,
            canJump = firstMonth != null,
            onPick = { picking = true },
            onLatest = {
                if (jump.anchor != null) viewModel.jumpTo(null) else scope.launch { listState.animateScrollToItem(0) }
            },
        )
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize()) {
            when (val current = state) {
                HistoryUiState.Loading -> HistorySkeleton()
                HistoryUiState.Error -> CenteredMessage(R.string.history_load_failed)
                is HistoryUiState.Loaded ->
                    if (current.plays.isEmpty()) {
                        CenteredMessage(syncError ?: R.string.history_none_yet)
                    } else {
                        PlayList(
                            current, days, itemDays, listState, zone, jump, syncError,
                            viewModel::loadOlder, viewModel::loadNewer, viewModel::genresFor, viewModel::releaseFor,
                        )
                    }
            }
        }
    }
    val first = firstMonth
    if (picking && first != null) {
        MonthPicker(
            first = first,
            initial = shownMonth ?: YearMonth.now(),
            onPick = { picking = false; viewModel.jumpTo(it) },
            onDismiss = { picking = false },
        )
    }
}

/** The month at the top of the list, a way back to the newest listens, and the button that opens the month picker. */
@Composable
private fun JumpBar(month: YearMonth?, canJump: Boolean, onPick: () -> Unit, onLatest: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (month == null) stringResource(R.string.history_latest_title) else monthLabel(month),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        if (month != null) {
            TextButton(onClick = onLatest) { Text(stringResource(R.string.history_back_to_latest)) }
        }
        TextButton(onClick = onPick, enabled = canJump) {
            Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.history_jump))
        }
    }
}

@Composable
private fun monthLabel(month: YearMonth): String {
    val locale = LocalConfiguration.current.locales[0]
    return "${month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }} ${month.year}"
}

/** A year with arrows and its twelve months; months without any listening yet cannot be picked. */
@Composable
private fun MonthPicker(first: YearMonth, initial: YearMonth, onPick: (YearMonth) -> Unit, onDismiss: () -> Unit) {
    val last = YearMonth.now()
    var year by rememberSaveable { mutableIntStateOf(initial.year.coerceIn(first.year, last.year)) }
    val locale = LocalConfiguration.current.locales[0]
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.history_jump_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { year-- }, enabled = year > first.year) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.history_previous_year))
                    }
                    Text("$year", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    IconButton(onClick = { year++ }, enabled = year < last.year) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.history_next_year))
                    }
                }
                (1..12).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { m ->
                            val month = YearMonth.of(year, m)
                            val enabled = month in first..last
                            val current = month == initial
                            val label = month.month.getDisplayName(TextStyle.SHORT_STANDALONE, locale)
                            val modifier = Modifier.weight(1f)
                            if (current) {
                                Button(onClick = { onPick(month) }, enabled = enabled, modifier = modifier) { Text(label, maxLines = 1) }
                            } else {
                                OutlinedButton(onClick = { onPick(month) }, enabled = enabled, modifier = modifier) { Text(label, maxLines = 1) }
                            }
                        }
                    }
                }
                // The whole year: its December and everything older.
                TextButton(onClick = { onPick(YearMonth.of(year, 12).coerceAtMost(last)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.history_whole_year, year))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_cancel)) } },
    )
}

private fun YearMonth.coerceAtMost(max: YearMonth) = if (this > max) max else this

@Composable
private fun PlayList(
    state: HistoryUiState.Loaded,
    days: Map<LocalDate, List<Play>>,
    itemDays: List<LocalDate>,
    listState: LazyListState,
    zone: ZoneId,
    jump: Jump,
    @StringRes syncError: Int?,
    onLoadOlder: () -> Unit,
    onLoadNewer: () -> Unit,
    loadGenres: suspend (Play) -> GenreResult,
    loadRelease: suspend (Play) -> Release,
) {
    var selected by remember { mutableStateOf<Play?>(null) }
    // Checked again with every new page, so a page that fills the screen is followed by the next one.
    LaunchedEffect(listState, state) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            (last >= info.totalItemsCount - 5) to (listState.firstVisibleItemIndex <= 3)
        }.collect { (nearEnd, nearTop) ->
            if (nearEnd) onLoadOlder()
            if (nearTop) onLoadNewer()
        }
    }
    // After a jump the chosen month starts at the top; newer listens wait above it. Newer pages
    // added later keep the visible rows in place, because the list follows the items' keys.
    var scrolledFor by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(jump.id, state) {
        if (scrolledFor == jump.id || state.anchor != jump.anchor) return@LaunchedEffect
        val firstOlder = state.plays.getOrNull(state.plays.size - state.olderCount)
        val day = firstOlder?.let { Instant.ofEpochMilli(it.playedAt).atZone(zone).toLocalDate() }
        listState.scrollToItem(day?.let { itemDays.indexOf(it) }?.takeIf { it >= 0 } ?: 0)
        scrolledFor = jump.id
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            if (syncError != null) {
                item(key = "sync-error") {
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
        ScrollBar(
            listState,
            label = { index -> itemDays.getOrNull(index)?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) },
            modifier = Modifier.align(Alignment.CenterEnd),
        )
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

private val HISTORY_WIDTH = 720.dp

/** Rows in the shape of plays, shimmering while the history loads. */
@Composable
private fun HistorySkeleton() {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(8) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)).shimmer())
                Spacer(Modifier.width(12.dp))
                ShimmerLines(2, Modifier.weight(1f), height = 12.dp, first = 14.dp)
            }
        }
    }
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
