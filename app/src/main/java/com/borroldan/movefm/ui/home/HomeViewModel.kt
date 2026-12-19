package com.borroldan.movefm.ui.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.borroldan.movefm.data.home.DailyPick
import com.borroldan.movefm.data.home.DiscoveryClock
import com.borroldan.movefm.data.home.Feedback
import com.borroldan.movefm.data.home.GenreMap
import com.borroldan.movefm.data.home.GoalOption
import com.borroldan.movefm.data.home.GoalProgress
import com.borroldan.movefm.data.home.HomeRepository
import com.borroldan.movefm.data.home.PickStatus
import com.borroldan.movefm.data.home.SwapResult
import com.borroldan.movefm.data.home.WeekGoals
import com.borroldan.movefm.data.home.WeekValues
import com.borroldan.movefm.data.home.goalOptions
import com.borroldan.movefm.data.home.picksTriedPerWeek
import com.borroldan.movefm.data.home.progress
import com.borroldan.movefm.data.home.result
import com.borroldan.movefm.data.stats.PeriodKind
import com.borroldan.movefm.data.stats.StatsData
import com.borroldan.movefm.data.stats.StatsPeriod
import com.borroldan.movefm.data.stats.StatsRepository
import com.borroldan.movefm.data.stats.buildReport
import com.borroldan.movefm.data.stats.metrics
import com.borroldan.movefm.work.DailyPickScheduler
import com.borroldan.movefm.work.DailyReminder
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "MoveFmHome"

/** The week's numbers are loaded again when the page is shown after this long. */
private const val STALE_MS = 5 * 60 * 1000L

/** Days of picks loaded for the goals and the liked share. */
private const val PICK_DAYS = 42L

/** Past picks are loaded this many days at a time. */
private const val PAST_PAGE = 30

/** The liked share is shown over this many rated picks. */
private const val RATED_SHOWN = 10

/** What was listened to of the recent picks is counted again at most this often while the page is shown. */
private const val LISTENED_EVERY_MS = 60 * 1000L

sealed interface PickState {
    data object Loading : PickState
    data object Preparing : PickState
    data class Shown(val pick: DailyPick) : PickState
    data object Failed : PickState
}

/** Asking for another genre: [running] while it is being found; [problem] if it could not be swapped. */
data class SwapState(val running: Boolean = false, val problem: SwapProblem? = null)

enum class SwapProblem { NOTHING_ELSE, UNREACHABLE }

/** The explorer's preview on the home page. */
sealed interface NearbyState {
    data object Loading : NearbyState
    data object Failed : NearbyState
    data class Ready(val map: GenreMap) : NearbyState
}

/** The past picks sheet: [days] is how many days were asked for, [more] if older ones may exist. */
data class PastPicksState(
    val picks: List<DailyPick> = emptyList(),
    val days: Int = 0,
    val more: Boolean = true,
    val loading: Boolean = true,
    val failed: Boolean = false,
)

/** How the recent picks went: [liked] of the last [rated] picks with a result were liked. */
data class PickRecord(val liked: Int, val rated: Int)

data class WeekState(
    val week: StatsPeriod,
    val values: WeekValues,
    val minutes: Double,
    /** Null until the user chose goals or skipped them this week. */
    val goals: WeekGoals?,
    val progress: List<GoalProgress>,
    val options: List<GoalOption>,
    /** Goals reached and set last week; null if none were set. */
    val lastWeek: Pair<Int, Int>?,
)

private class WeekData(val data: StatsData, val picks: List<DailyPick>, val lastGoals: WeekGoals?, val loadedAt: Long)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val home: HomeRepository,
    private val stats: StatsRepository,
    private val scheduler: DailyPickScheduler,
    private val clock: DiscoveryClock,
    private val reminder: DailyReminder,
) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    private val today = MutableStateFlow(clock.today(zone))

    /** The simulated day while the developer tools of a debug build have moved the date, else null. */
    val testDate: StateFlow<LocalDate?> = clock.offsetDays.map { if (it == 0) null else clock.today(zone) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private var listenedAt = 0L
    private val weekData = MutableStateFlow<WeekData?>(null)
    private val _weekFailed = MutableStateFlow(false)
    val weekFailed: StateFlow<Boolean> = _weekFailed
    private val _swap = MutableStateFlow(SwapState())
    val swap: StateFlow<SwapState> = _swap
    private val _pastPicks = MutableStateFlow<PastPicksState?>(null)

    /** Null while the past picks sheet is closed. */
    val pastPicks: StateFlow<PastPicksState?> = _pastPicks

    val pick: StateFlow<PickState> = today.flatMapLatest { day ->
        home.pick(day).onEach { if (it == null) scheduler.request() }
            .map { if (it == null) PickState.Preparing else PickState.Shown(it) }
            .catch {
                Log.w(TAG, "Pick could not be read", it)
                emit(PickState.Failed)
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PickState.Loading)

    /** The genres around the level of the day's pick, loaded again when the level changes. */
    val nearby: StateFlow<NearbyState> = pick.map { (it as? PickState.Shown)?.pick?.level }.distinctUntilChanged().mapLatest {
        try {
            NearbyState.Ready(home.explore(zone))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Nearby genres not loaded", e)
            NearbyState.Failed
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NearbyState.Loading)

    val record: StateFlow<PickRecord?> = weekData.map { week ->
        val rated = week?.picks.orEmpty().filter { it.day < today.value }.mapNotNull { it.outcome().result() }.takeLast(RATED_SHOWN)
        if (rated.isEmpty()) null else PickRecord(rated.count { it == Feedback.LIKE }, rated.size)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val week: StateFlow<WeekState?> = today.flatMapLatest { day ->
        val period = StatsPeriod.containing(PeriodKind.WEEK, day)
        combine(weekData, home.goals(period).catch { emit(null) }) { data, goals -> data?.let { weekState(it, period, goals) } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // The developer tools of debug builds move the date; the page follows at once.
        viewModelScope.launch { clock.offsetDays.drop(1).collect { onShown() } }
    }

    /**
     * Called whenever the page is shown: a new day gets a new pick, what was listened to of the
     * recent picks is counted, and the week's numbers are refreshed now and then.
     */
    fun onShown() {
        reminder.homeShown()
        val now = clock.today(zone)
        if (now != today.value) {
            today.value = now
            weekData.value = null
            listenedAt = 0L
            _swap.value = SwapState()
        }
        val loaded = weekData.value
        if (loaded == null || System.currentTimeMillis() - loaded.loadedAt > STALE_MS) loadWeek()
        if (System.currentTimeMillis() - listenedAt > LISTENED_EVERY_MS) {
            listenedAt = System.currentTimeMillis()
            viewModelScope.launch {
                runCatching { home.updateListened(zone, weekData.value?.data) }.onFailure { if (it is CancellationException) throw it; Log.w(TAG, "Listens of the picks not counted", it) }
            }
        }
    }

    fun loadWeek() {
        viewModelScope.launch {
            _weekFailed.value = false
            try {
                val day = today.value
                val period = StatsPeriod.containing(PeriodKind.WEEK, day)
                // Listening is real: with the developer tools' later date, the statistics are this week's.
                val data = stats.load(StatsPeriod.containing(PeriodKind.WEEK, minOf(day, LocalDate.now(zone))), zone)
                val picks = home.recentPicks(PICK_DAYS, zone)
                weekData.value = WeekData(data, picks, home.goalsOf(period.previous()), System.currentTimeMillis())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Week could not be loaded", e)
                _weekFailed.value = true
            }
        }
    }

    fun setFeedback(feedback: Feedback?) {
        viewModelScope.launch {
            runCatching { home.setFeedback(today.value, feedback) }.onFailure { Log.w(TAG, "Feedback not saved", it) }
        }
    }

    fun setGoals(goals: WeekGoals) {
        viewModelScope.launch {
            runCatching { home.setGoals(StatsPeriod.containing(PeriodKind.WEEK, today.value), goals) }
                .onFailure { Log.w(TAG, "Goals not saved", it) }
        }
    }

    /** Tries today's pick again after nothing was found. */
    fun retryPick() = scheduler.request(again = true)

    /** Replaces today's pick with another genre, once a day and before it is rated. */
    fun swapPick() {
        if (_swap.value.running) return
        viewModelScope.launch {
            _swap.value = SwapState(running = true)
            _swap.value = try {
                when (home.swap(zone)) {
                    SwapResult.NOTHING_ELSE -> SwapState(problem = SwapProblem.NOTHING_ELSE)
                    else -> SwapState()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Pick not swapped", e)
                SwapState(problem = SwapProblem.UNREACHABLE)
            }
        }
    }

    /** Goes back to the day's first pick after a swap. */
    fun revertPick() {
        if (_swap.value.running) return
        viewModelScope.launch {
            _swap.value = SwapState(running = true)
            _swap.value = try {
                home.revert(zone)
                SwapState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Pick not reverted", e)
                SwapState(problem = SwapProblem.UNREACHABLE)
            }
        }
    }

    fun showPastPicks() {
        _pastPicks.value = PastPicksState()
        loadPastPicks(PAST_PAGE)
    }

    /** Loads older picks when the list is scrolled to its end. */
    fun morePastPicks() {
        val state = _pastPicks.value ?: return
        if (state.loading || !state.more || state.failed) return
        loadPastPicks(state.days + PAST_PAGE)
    }

    fun retryPastPicks() {
        val state = _pastPicks.value ?: return
        loadPastPicks(state.days.coerceAtLeast(PAST_PAGE))
    }

    fun hidePastPicks() {
        _pastPicks.value = null
    }

    private fun loadPastPicks(days: Int) {
        _pastPicks.value = _pastPicks.value?.copy(loading = true, failed = false) ?: return
        viewModelScope.launch {
            val result = runCatching { home.pastPicks(days, zone) }
                .onFailure { if (it is CancellationException) throw it; Log.w(TAG, "Past picks not loaded", it) }
            val current = _pastPicks.value ?: return@launch
            _pastPicks.value = result.fold(
                onSuccess = { PastPicksState(it.picks, days, it.more, loading = false) },
                onFailure = { current.copy(loading = false, failed = true) },
            )
        }
    }

    private fun weekState(week: WeekData, period: StatsPeriod, goals: WeekGoals?): WeekState {
        val data = week.data
        val report = buildReport(data, includeNoGenre = false)
        val thisWeek = week.picks.filter { it.day in period && it.status == PickStatus.READY }
        val weekArtists = data.current.artists.keys
        val values = WeekValues.of(report.current, report.comfort?.outsideCore, thisWeek.count { it.tried(weekArtists) })
        val usual = report.usual?.let { WeekValues.of(it, report.usualOutsideCore, 0) }
        val options = goalOptions(usual, picksTriedPerWeek(week.picks, period.start))

        val previous = period.previous()
        val last = week.lastGoals?.takeIf { !it.skipped && it.targets.isNotEmpty() }?.let { goals ->
            val summary = data.usual.firstOrNull { it.first == previous }?.second
            val lastPicks = week.picks.filter { it.day in previous && it.status == PickStatus.READY }
            val lastValues = summary?.let {
                WeekValues.of(
                    metrics(it, previous.startMillis(data.zone), data.firstArtists, data.firstGenres),
                    data.comfortHistory.firstOrNull { (p, _) -> p == previous }?.second,
                    lastPicks.count { p -> p.tried(it.artists.keys) },
                )
            } ?: WeekValues(0.0, 0.0, 0.0, null, lastPicks.count { it.feedback != null || it.listens > 0 }.toDouble())
            val reached = progress(goals, lastValues).count { it.done }
            reached to goals.targets.size
        }
        return WeekState(
            week = period,
            values = values,
            minutes = report.current.minutes,
            goals = goals,
            progress = goals?.takeIf { !it.skipped }?.let { progress(it, values) }.orEmpty(),
            options = options,
            lastWeek = last,
        )
    }
}
