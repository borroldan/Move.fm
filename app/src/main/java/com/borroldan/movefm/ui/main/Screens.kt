package com.borroldan.movefm.ui.main

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.borroldan.movefm.R

/** Placeholder for screens whose data source is not built yet. */
@Composable
fun EmptyScreen(message: Int) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(message), textAlign = TextAlign.Center)
    }
}

@Composable
fun ProfileScreen(viewModel: ProfileViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val profile = state.profile
    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        profile == null -> EmptyScreen(R.string.profile_unavailable)
        else -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(profile.name, style = MaterialTheme.typography.headlineMedium)
            Text(profile.username)
            Text(profile.email)
            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            SpotifySection(viewModel)
        }
    }
}

@Composable
private fun SpotifySection(viewModel: ProfileViewModel) {
    val connected by viewModel.spotifyConnected.collectAsStateWithLifecycle()
    val state by viewModel.disconnectState.collectAsStateWithLifecycle()
    var confirming by rememberSaveable { mutableStateOf(false) }

    Text(stringResource(R.string.spotify_section_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(if (connected) R.string.spotify_status_connected else R.string.spotify_status_not_connected))
    if (connected) {
        OutlinedButton(onClick = { confirming = true }, enabled = !state.disconnecting) {
            Text(stringResource(R.string.spotify_disconnect))
        }
    }
    state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.spotify_disconnect_title)) },
            text = { Text(stringResource(R.string.spotify_disconnect_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    viewModel.disconnectSpotify()
                }) { Text(stringResource(R.string.spotify_disconnect)) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
fun SettingsScreen(
    darkTheme: Boolean,
    onDarkModeChange: (Boolean) -> Unit,
    onReconnectSpotify: () -> Unit,
    onLogOut: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(stringResource(R.string.dark_mode))
            Switch(checked = darkTheme, onCheckedChange = onDarkModeChange)
        }
        HistorySettings(onReconnectSpotify)
        Button(onClick = onLogOut, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.log_out)) }
    }
}
