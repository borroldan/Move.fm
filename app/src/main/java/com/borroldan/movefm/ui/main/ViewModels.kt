package com.borroldan.movefm.ui.main

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.borroldan.movefm.R
import com.borroldan.movefm.data.AuthRepository
import com.borroldan.movefm.data.SettingsRepository
import com.borroldan.movefm.data.SpotifyAuthRepository
import com.borroldan.movefm.data.UserProfile
import com.borroldan.movefm.ui.MainTab
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val auth: AuthRepository,
    private val spotify: SpotifyAuthRepository,
) : ViewModel() {
    val darkMode = settings.darkMode.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val isLoggedIn: Boolean get() = auth.isLoggedIn

    /** Null until read: whether the introduction of the first start was already gone through. */
    val introSeen: StateFlow<Boolean?> = settings.introSeen.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun markIntroSeen() {
        viewModelScope.launch { settings.setIntroSeen(true) }
    }

    /** Null until read, so that the app does not open on one page and then jump to another. */
    val startPage: StateFlow<MainTab?> = settings.startPage.map { MainTab.of(it) }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val swipePages: StateFlow<Boolean> = settings.swipePages.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setStartPage(tab: MainTab) {
        viewModelScope.launch { settings.setStartPage(tab.route) }
    }

    fun setSwipePages(enabled: Boolean) {
        viewModelScope.launch { settings.setSwipePages(enabled) }
    }

    val movingBackground: StateFlow<Boolean> = settings.movingBackground.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val splashAnimation: StateFlow<Boolean> = settings.splashAnimation.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val cardEntrance: StateFlow<Boolean> = settings.cardEntrance.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val lightBackground: StateFlow<Boolean> = settings.lightBackground.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setLightBackground(enabled: Boolean) {
        viewModelScope.launch { settings.setLightBackground(enabled) }
    }

    fun setMovingBackground(enabled: Boolean) {
        viewModelScope.launch { settings.setMovingBackground(enabled) }
    }

    fun setSplashAnimation(enabled: Boolean) {
        viewModelScope.launch { settings.setSplashAnimation(enabled) }
    }

    fun setCardEntrance(enabled: Boolean) {
        viewModelScope.launch { settings.setCardEntrance(enabled) }
    }

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { settings.setDarkMode(enabled) }
    }

    /**
     * Forgets the Spotify tokens on this device, so the next Move.fm user here cannot use them.
     * The account stays paired with Spotify and reconnects on the next login.
     */
    fun logOut() {
        auth.logOut()
        viewModelScope.launch { spotify.clearLocal() }
    }

    /**
     * For testing the first start (developer tools): logs out and shows the introduction again, as on a
     * new install. Nothing else is deleted: the account, its data and the other settings stay.
     */
    fun replayIntro() {
        logOut()
        viewModelScope.launch { settings.setIntroSeen(false) }
    }
}

data class ProfileUiState(val loading: Boolean = true, val profile: UserProfile? = null)

data class SpotifyDisconnectState(val disconnecting: Boolean = false, @StringRes val error: Int? = null)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val spotify: SpotifyAuthRepository,
) : ViewModel() {
    val state = flow { emit(ProfileUiState(loading = false, profile = auth.profile())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    val spotifyConnected = spotify.isConnected.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _disconnectState = MutableStateFlow(SpotifyDisconnectState())
    val disconnectState = _disconnectState.asStateFlow()

    fun disconnectSpotify() {
        if (_disconnectState.value.disconnecting) return
        _disconnectState.value = SpotifyDisconnectState(disconnecting = true)
        viewModelScope.launch {
            _disconnectState.value = runCatching { spotify.disconnect() }.fold(
                onSuccess = { SpotifyDisconnectState() },
                onFailure = {
                    Log.w("MoveFmSpotify", "Disconnecting failed", it)
                    SpotifyDisconnectState(error = R.string.spotify_disconnect_failed)
                },
            )
        }
    }
}
