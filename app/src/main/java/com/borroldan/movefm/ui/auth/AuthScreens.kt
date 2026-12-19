package com.borroldan.movefm.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import com.borroldan.movefm.ui.theme.entrance
import com.borroldan.movefm.ui.theme.GlassCard
import com.borroldan.movefm.ui.theme.readableWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.borroldan.movefm.R

@Composable
fun LoginScreen(onLoggedIn: () -> Unit, onRegisterClick: () -> Unit, viewModel: AuthViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    // Passwords are deliberately not saved into the instance state.
    var password by androidx.compose.runtime.remember { mutableStateOf("") }
    LaunchedEffect(state.success) { if (state.success) onLoggedIn() }

    AuthForm(
        state = state,
        submitText = stringResource(R.string.log_in),
        canSubmit = email.isNotBlank() && password.isNotEmpty(),
        onSubmit = { viewModel.logIn(email, password) },
        switchText = stringResource(R.string.go_to_register),
        onSwitch = onRegisterClick,
    ) {
        Field(email, { email = it }, R.string.email, KeyboardType.Email)
        Field(password, { password = it }, R.string.password, KeyboardType.Password)
    }
}

@Composable
fun RegisterScreen(onRegistered: () -> Unit, onLoginClick: () -> Unit, viewModel: AuthViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by androidx.compose.runtime.remember { mutableStateOf("") }
    LaunchedEffect(state.success) { if (state.success) onRegistered() }

    AuthForm(
        state = state,
        submitText = stringResource(R.string.register),
        canSubmit = listOf(username, email, password).none { it.isBlank() },
        onSubmit = { viewModel.register(username, email, password) },
        switchText = stringResource(R.string.go_to_login),
        onSwitch = onLoginClick,
    ) {
        Field(username, { username = it }, R.string.username)
        Field(email, { email = it }, R.string.email, KeyboardType.Email)
        Field(password, { password = it }, R.string.password, KeyboardType.Password)
    }
}

@Composable
private fun AuthForm(
    state: AuthUiState,
    submitText: String,
    canSubmit: Boolean,
    onSubmit: () -> Unit,
    switchText: String,
    onSwitch: () -> Unit,
    fields: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppLogo(Modifier.entrance(0))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.entrance(1))
            GlassCard(Modifier.readableWidth(AUTH_WIDTH).entrance(2)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    fields()
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (!canSubmit) Text(stringResource(R.string.fill_all_fields), style = MaterialTheme.typography.bodySmall)
                    Button(onClick = onSubmit, enabled = canSubmit && !state.loading, modifier = Modifier.fillMaxWidth()) {
                        Text(submitText)
                    }
                    TextButton(onClick = onSwitch) { Text(switchText) }
                }
            }
        }
    }
}

private val AUTH_WIDTH = 440.dp

/** The launcher icon: the growing wave on its purple tile. */
@Composable
internal fun AppLogo(modifier: Modifier = Modifier) {
    Box(modifier.size(88.dp).clip(RoundedCornerShape(26.dp))) {
        // The icon layers are 108 units with the visible part in the middle 72, as on the home screen.
        Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize(132.dp))
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(132.dp))
    }
}

@Composable
private fun Field(value: String, onValueChange: (String) -> Unit, label: Int, type: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = Modifier.fillMaxWidth(),
    )
}
