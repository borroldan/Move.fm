package com.borroldan.movefm.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.borroldan.movefm.data.AuthRepository
import com.borroldan.movefm.data.UserProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AuthUiState(val loading: Boolean = false, val error: String? = null, val success: Boolean = false)

@HiltViewModel
class AuthViewModel @Inject constructor(private val repository: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(AuthUiState())
    val state = _state.asStateFlow()

    fun logIn(email: String, password: String) = submit { repository.logIn(email.trim(), password) }

    fun register(name: String, username: String, email: String, password: String) = submit {
        repository.register(UserProfile(name.trim(), username.trim(), email.trim()), password)
    }

    private fun submit(action: suspend () -> Unit) {
        if (_state.value.loading) return
        _state.value = AuthUiState(loading = true)
        viewModelScope.launch {
            _state.value = runCatching { action() }.fold(
                onSuccess = { AuthUiState(success = true) },
                onFailure = { AuthUiState(error = it.localizedMessage) },
            )
        }
    }
}
