package com.borroldan.movefm.ui.spotify

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.borroldan.movefm.R
import com.borroldan.movefm.data.SpotifyAuthRepository
import com.spotify.sdk.android.auth.AuthorizationRequest
import com.spotify.sdk.android.auth.AuthorizationResponse
import com.spotify.sdk.android.auth.PKCEInformationFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SpotifyConnectState(val connecting: Boolean = false, @StringRes val error: Int? = null)

private const val VERIFIER = "spotify_code_verifier"
private const val STATE = "spotify_state"

@HiltViewModel
class SpotifyViewModel @Inject constructor(
    private val repository: SpotifyAuthRepository,
    // The verifier must survive if Android kills the app while the user is in Spotify or the browser.
    private val savedState: SavedStateHandle,
) : ViewModel() {
    /** Null until the stored state has been read. */
    val connected = repository.isConnected.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _state = MutableStateFlow(SpotifyConnectState())
    val state = _state.asStateFlow()

    /** Returns the request to launch, or null if the login cannot start. */
    fun startAuthorization(): AuthorizationRequest? {
        if (_state.value.connecting) return null
        if (!repository.isConfigured) {
            _state.value = SpotifyConnectState(error = R.string.spotify_not_configured)
            return null
        }
        val pkce = PKCEInformationFactory.create()
        val state = UUID.randomUUID().toString()
        savedState[VERIFIER] = pkce.verifier
        savedState[STATE] = state
        _state.value = SpotifyConnectState(connecting = true)
        return repository.authorizationRequest(pkce, state)
    }

    fun onAuthorizationResult(response: AuthorizationResponse) {
        val verifier = savedState.remove<String>(VERIFIER)
        val expectedState = savedState.remove<String>(STATE)
        when (response.type) {
            AuthorizationResponse.Type.CODE -> {
                val code = response.code
                // The state check rejects responses that do not belong to this login attempt.
                if (code == null || verifier == null || response.state != expectedState) {
                    fail(R.string.spotify_connect_failed)
                    return
                }
                viewModelScope.launch {
                    _state.value = runCatching { repository.completeAuthorization(code, verifier) }.fold(
                        onSuccess = { SpotifyConnectState() },
                        onFailure = { SpotifyConnectState(error = R.string.spotify_connect_failed) },
                    )
                }
            }
            AuthorizationResponse.Type.CANCELLED -> _state.value = SpotifyConnectState()
            AuthorizationResponse.Type.ERROR ->
                fail(if (response.error == "access_denied") R.string.spotify_access_denied else R.string.spotify_connect_failed)
            else -> fail(R.string.spotify_connect_failed)
        }
    }

    private fun fail(@StringRes message: Int) {
        _state.value = SpotifyConnectState(error = message)
    }
}
