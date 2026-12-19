package com.borroldan.movefm.ui.main

import com.borroldan.movefm.ui.theme.ShimmerLines
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.borroldan.movefm.BuildConfig
import com.borroldan.movefm.R
import com.borroldan.movefm.ui.MainTab
import com.borroldan.movefm.ui.common.ExpandableCard
import com.borroldan.movefm.ui.theme.entrance
import com.borroldan.movefm.ui.theme.readableWidth
import com.borroldan.movefm.ui.common.TitleWithInfo

/** The user's account at the top of the settings: their profile and the Spotify connection. */
@Composable
private fun AccountSection(viewModel: ProfileViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val profile = state.profile
    ExpandableCard("settings_account", stringResource(R.string.account_title), profile?.username, Modifier.entrance(0), defaultOpen = true) {
        when {
            state.loading -> ShimmerLines(3)
            profile == null -> Text(stringResource(R.string.profile_unavailable), color = MaterialTheme.colorScheme.error)
            else -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(profile.username, style = MaterialTheme.typography.headlineSmall)
                Text(profile.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        SpotifySection(viewModel)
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
    startPage: MainTab,
    onStartPageChange: (MainTab) -> Unit,
    swipePages: Boolean,
    onSwipePagesChange: (Boolean) -> Unit,
    onReconnectSpotify: () -> Unit,
    onLogOut: () -> Unit,
    onReplayIntro: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).readableWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AccountSection()
        val on = stringResource(R.string.settings_on)
        val off = stringResource(R.string.settings_off)
        ExpandableCard(
            "settings_look",
            stringResource(R.string.settings_look_title),
            stringResource(R.string.settings_look_summary, if (darkTheme) on else off, stringResource(startPage.label)),
            Modifier.entrance(1),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(R.string.dark_mode))
                Switch(checked = darkTheme, onCheckedChange = onDarkModeChange)
            }
            MotionSettings()
            PageSettings(startPage, onStartPageChange, swipePages, onSwipePagesChange)
        }
        NotificationSettings()
        HistorySettings(onReconnectSpotify)
        Button(onClick = onLogOut, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(stringResource(R.string.log_out)) }
        // Only in test builds, last and set apart, so it is not taken for part of the app.
        if (BuildConfig.DEBUG) DeveloperSettings(onReplayIntro)
    }
}

/** The switches for the app's motion: the moving background (and its lighter version), the opening animation and the cards' entrance. */
@Composable
private fun MotionSettings(viewModel: SettingsViewModel = hiltViewModel()) {
    val background by viewModel.movingBackground.collectAsStateWithLifecycle()
    val splash by viewModel.splashAnimation.collectAsStateWithLifecycle()
    val entrance by viewModel.cardEntrance.collectAsStateWithLifecycle()
    val light by viewModel.lightBackground.collectAsStateWithLifecycle()
    SwitchRow(R.string.moving_background, R.string.moving_background_help, background, viewModel::setMovingBackground)
    SwitchRow(R.string.light_background, R.string.light_background_help, light, viewModel::setLightBackground, enabled = background)
    SwitchRow(R.string.splash_animation, R.string.splash_animation_help, splash, viewModel::setSplashAnimation)
    SwitchRow(R.string.card_entrance, R.string.card_entrance_help, entrance, viewModel::setCardEntrance)
}

@Composable
private fun SwitchRow(label: Int, help: Int, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        TitleWithInfo(stringResource(label), stringResource(help), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageSettings(startPage: MainTab, onStartPageChange: (MainTab) -> Unit, swipe: Boolean, onSwipeChange: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.start_page))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MainTab.entries.forEach { tab ->
                FilterChip(selected = tab == startPage, onClick = { onStartPageChange(tab) }, label = { Text(stringResource(tab.label)) })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.swipe_pages), modifier = Modifier.weight(1f))
            Switch(checked = swipe, onCheckedChange = onSwipeChange)
        }
    }
}

