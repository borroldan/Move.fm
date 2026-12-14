package com.borroldan.movefm.ui.spotify

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.borroldan.movefm.R
import com.spotify.sdk.android.auth.AuthorizationClient

/**
 * Starts the Spotify login. Must be called outside the NavHost so the ViewModel and the
 * pending login survive switching tabs.
 */
@Composable
fun rememberSpotifyConnect(viewModel: SpotifyViewModel): () -> Unit {
    val activity = LocalContext.current.findActivity()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        viewModel.onAuthorizationResult(AuthorizationClient.getResponse(result.resultCode, result.data))
    }
    return {
        viewModel.startAuthorization()?.let { request ->
            launcher.launch(AuthorizationClient.createLoginActivityIntent(activity, request))
        }
    }
}

/** Shows [content] once Spotify is connected, otherwise a prompt to connect it. */
@Composable
fun SpotifyGate(viewModel: SpotifyViewModel, onConnect: () -> Unit, content: @Composable () -> Unit) {
    val connected by viewModel.connected.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (connected) {
        true -> content()
        false -> ConnectSpotifyPrompt(state, onConnect)
        null -> Unit // Not loaded yet: show nothing rather than flashing the prompt.
    }
}

@Composable
private fun ConnectSpotifyPrompt(state: SpotifyConnectState, onConnect: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.spotify_connect_explanation), textAlign = TextAlign.Center)
        if (state.connecting) {
            CircularProgressIndicator()
        } else {
            Button(onClick = onConnect) { Text(stringResource(R.string.spotify_connect)) }
        }
        state.error?.let {
            Text(stringResource(it), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
    }
}

private tailrec fun Context.findActivity(): Activity = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> error("No activity found")
}
