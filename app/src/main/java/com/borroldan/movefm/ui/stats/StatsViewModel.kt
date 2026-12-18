package com.borroldan.movefm.ui.stats

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.borroldan.movefm.data.stats.PeriodKind
import com.borroldan.movefm.data.stats.StatsData
import com.borroldan.movefm.data.stats.StatsPeriod
import com.borroldan.movefm.data.stats.StatsReport
import com.borroldan.movefm.data.stats.StatsRepository
import com.borroldan.movefm.data.stats.buildReport
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface StatsUiState {
    data object Loading : StatsUiState
    data class Loaded(val report: StatsReport) : StatsUiState
    data object Failed : StatsUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatsViewModel @Inject constructor(private val stats: StatsRepository) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    private val _period = MutableStateFlow(StatsPeriod.containing(PeriodKind.WEEK, today()))
    val period: StateFlow<StatsPeriod> = _period.asStateFlow()
    private val _includeNoGenre = MutableStateFlow(false)
    val includeNoGenre: StateFlow<Boolean> = _includeNoGenre.asStateFlow()
    private val reloads = MutableStateFlow(0)

    /** Null while loading. */
    private val data = combine(_period, reloads) { period, _ -> period }.flatMapLatest { period ->
        flow<Result<StatsData>?> {
            emit(null)
            emit(
                try {
                    Result.success(stats.load(period, zone))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("MoveFmStats", "Statistics could not be loaded", e)
                    Result.failure(e)
                },
            )
        }
    }

    val state: StateFlow<StatsUiState> = combine(data, _includeNoGenre) { result, includeNoGenre ->
        when {
            result == null -> StatsUiState.Loading
            result.isFailure -> StatsUiState.Failed
            else -> StatsUiState.Loaded(buildReport(result.getOrThrow(), includeNoGenre))
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState.Loading)

    private val _artistImages = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Artist pictures by Spotify artist ID, as far as loaded. */
    val artistImages: StateFlow<Map<String, String>> = _artistImages.asStateFlow()
    private val askedArtists = HashSet<String>()

    /** Loads the pictures of these artists, each at most once while the page lives. */
    fun loadArtistImages(ids: List<String>) {
        val new = ids.filter { askedArtists.add(it) }
        if (new.isEmpty()) return
        viewModelScope.launch {
            try {
                val found = stats.artistImages(new)
                _artistImages.update { it + found }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The album covers stay.
                Log.w("MoveFmStats", "Artist pictures could not be loaded", e)
            }
        }
    }

    /** Switches between week, month and year, staying around the same date. */
    fun selectKind(kind: PeriodKind) = _period.update { current ->
        if (current.kind == kind) current
        else StatsPeriod.containing(kind, if (today() in current) today() else current.start)
    }

    fun previous() = _period.update { it.previous() }

    fun next() = _period.update { if (it.next().start.isAfter(today())) it else it.next() }

    fun setIncludeNoGenre(include: Boolean) {
        _includeNoGenre.value = include
    }

    fun reload() = reloads.update { it + 1 }

    fun canGoNext(period: StatsPeriod) = !period.next().start.isAfter(today())

    private fun today() = LocalDate.now(zone)
}
