package com.borroldan.movefm.ui.explore

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.borroldan.movefm.data.home.ExploreGenre
import com.borroldan.movefm.data.home.GenreDetails
import com.borroldan.movefm.data.home.GenreMap
import com.borroldan.movefm.data.home.HomeRepository
import com.borroldan.movefm.data.home.Ring
import com.borroldan.movefm.data.home.ring
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val TAG = "MoveFmExplore"

/** The navigation argument naming a genre to open at once. */
const val GENRE_ARG = "genre"

sealed interface ExploreState {
    data object Loading : ExploreState
    data object Failed : ExploreState
    data class Ready(val map: GenreMap) : ExploreState
}

sealed interface DetailsState {
    data object Loading : DetailsState
    data object Failed : DetailsState
    data class Ready(val details: GenreDetails) : DetailsState
}

/** The genre whose sheet is open, and what is known of it so far. */
data class OpenGenre(val genre: ExploreGenre, val details: DetailsState)

@HiltViewModel
class ExploreViewModel @Inject constructor(
    private val home: HomeRepository,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val _state = MutableStateFlow<ExploreState>(ExploreState.Loading)
    val state: StateFlow<ExploreState> = _state
    private val _ring = MutableStateFlow(Ring.ZONE)
    val ring: StateFlow<Ring> = _ring
    private val _open = MutableStateFlow<OpenGenre?>(null)
    val open: StateFlow<OpenGenre?> = _open
    private var loading: Job? = null

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = ExploreState.Loading
            _state.value = try {
                ExploreState.Ready(home.explore()).also { openFirst(it.map) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Genres around the zone not loaded", e)
                ExploreState.Failed
            }
        }
    }

    /** Opens the genre the explorer was opened for from the home page, once. */
    private fun openFirst(map: GenreMap) {
        val name = saved.get<String>(GENRE_ARG) ?: return
        saved[GENRE_ARG] = null
        map.genres.firstOrNull { it.name == name }?.let { genre ->
            ring(genre.distance, map.level)?.let { _ring.value = it }
            _state.value = ExploreState.Ready(map)
            openGenre(genre)
        }
    }

    fun selectRing(ring: Ring) {
        _ring.value = ring
    }

    fun openGenre(genre: ExploreGenre) {
        val map = (_state.value as? ExploreState.Ready)?.map ?: return
        loading?.cancel()
        _open.value = OpenGenre(genre, DetailsState.Loading)
        loading = viewModelScope.launch {
            val details = try {
                DetailsState.Ready(home.genreDetails(genre, map.heardArtists))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Details of ${genre.name} not loaded", e)
                DetailsState.Failed
            }
            if (_open.value?.genre == genre) _open.value = OpenGenre(genre, details)
        }
    }

    fun retryGenre() {
        _open.value?.genre?.let(::openGenre)
    }

    fun closeGenre() {
        loading?.cancel()
        _open.value = null
    }
}
