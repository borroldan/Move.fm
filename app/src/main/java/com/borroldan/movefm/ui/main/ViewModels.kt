package com.borroldan.movefm.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.borroldan.movefm.data.AuthRepository
import com.borroldan.movefm.data.SettingsRepository
import com.borroldan.movefm.data.SpotifyAuthRepository
import com.borroldan.movefm.data.UserProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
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

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { settings.setDarkMode(enabled) }
    }

    /** Also forgets the Spotify tokens, so the next Move.fm user on this device cannot use them. */
    fun logOut() {
        auth.logOut()
        viewModelScope.launch { spotify.disconnect() }
    }
}

data class ProfileUiState(val loading: Boolean = true, val profile: UserProfile? = null)

@HiltViewModel
class ProfileViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    val state = flow { emit(ProfileUiState(loading = false, profile = auth.profile())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())
}
