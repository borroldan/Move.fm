package com.borroldan.movefm.ui.main

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.borroldan.movefm.R
import com.borroldan.movefm.ui.common.ExpandableCard
import com.borroldan.movefm.ui.theme.entrance
import com.borroldan.movefm.ui.common.TitleWithInfo
import com.borroldan.movefm.data.SettingsRepository
import com.borroldan.movefm.data.history.HistoryRepository
import com.borroldan.movefm.live.LiveTrackingController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ImportState {
    data object Idle : ImportState
    data class Running(val imported: Int) : ImportState
    data class Done(val imported: Int, val skipped: Int, val files: Int) : ImportState
    data object Failed : ImportState
    data object Removing : ImportState
    data class Removed(val count: Int) : ImportState
}

@HiltViewModel
class HistorySettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val history: HistoryRepository,
    liveController: LiveTrackingController,
) : ViewModel() {
    val liveTracking = settings.liveTracking.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    val liveNeedsReconnect = liveController.missingPermission

    fun setLiveTracking(enabled: Boolean) {
        viewModelScope.launch { settings.setLiveTracking(enabled) }
    }

    val syncInterval = settings.syncIntervalMinutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsRepository.DEFAULT_SYNC_INTERVAL)

    private val _import = MutableStateFlow<ImportState>(ImportState.Idle)
    val import = _import.asStateFlow()

    fun setSyncInterval(minutes: Int) {
        viewModelScope.launch { settings.setSyncIntervalMinutes(minutes) }
    }

    fun removeImported() {
        if (_import.value is ImportState.Running || _import.value is ImportState.Removing) return
        _import.value = ImportState.Removing
        viewModelScope.launch {
            _import.value = runCatching { history.removeImported() }.fold(
                onSuccess = { ImportState.Removed(it) },
                onFailure = {
                    Log.w("MoveFmHistory", "Removing imported plays failed", it)
                    ImportState.Failed
                },
            )
        }
    }

    fun import(resolver: ContentResolver, uris: List<Uri>) {
        if (uris.isEmpty() || _import.value is ImportState.Running || _import.value is ImportState.Removing) return
        _import.value = ImportState.Running(0)
        viewModelScope.launch {
            _import.value = runCatching {
                history.import(resolver, uris) { _import.value = ImportState.Running(it) }
            }.fold(
                onSuccess = { ImportState.Done(it.imported, it.skipped, it.files) },
                onFailure = {
                    Log.w("MoveFmHistory", "Import failed", it)
                    ImportState.Failed
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistorySettings(onReconnectSpotify: () -> Unit, viewModel: HistorySettingsViewModel = hiltViewModel()) {
    val interval by viewModel.syncInterval.collectAsStateWithLifecycle()
    val live by viewModel.liveTracking.collectAsStateWithLifecycle()
    val needsReconnect by viewModel.liveNeedsReconnect.collectAsStateWithLifecycle()
    val import by viewModel.import.collectAsStateWithLifecycle()
    val resolver = LocalContext.current.contentResolver
    var confirmRemove by remember { mutableStateOf(false) }
    val busy = import is ImportState.Running || import is ImportState.Removing
    // Spotify sends the data as a ZIP of JSON files; both the ZIP and the extracted files are accepted.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.import(resolver, uris)
    }

    ExpandableCard(
        "settings_history",
        stringResource(R.string.history_settings_title),
        if (live) {
            stringResource(R.string.history_summary_live, stringResource(R.string.minutes_short, interval))
        } else {
            stringResource(R.string.history_summary, stringResource(R.string.settings_off), stringResource(R.string.minutes_short, interval))
        },
        Modifier.entrance(3),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TitleWithInfo(
                stringResource(R.string.live_tracking),
                stringResource(R.string.live_tracking_explanation),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = live, onCheckedChange = viewModel::setLiveTracking)
        }
        if (live && needsReconnect) {
            Text(stringResource(R.string.live_tracking_reconnect), color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = onReconnectSpotify, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.reconnect_spotify))
            }
        }
        // With live tracking on, the regular check only fills gaps; the wording says so.
        TitleWithInfo(
            stringResource(if (live) R.string.sync_interval_backup else R.string.sync_interval),
            stringResource(if (live) R.string.sync_interval_backup_note else R.string.sync_interval_note),
            style = MaterialTheme.typography.bodyLarge,
        )
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsRepository.SYNC_INTERVALS.forEach { minutes ->
                FilterChip(
                    selected = minutes == interval,
                    onClick = { viewModel.setSyncInterval(minutes) },
                    label = { Text(stringResource(R.string.minutes_short, minutes)) },
                )
            }
        }
        TitleWithInfo(stringResource(R.string.import_title), stringResource(R.string.import_history_explanation), style = MaterialTheme.typography.bodyLarge)
        OutlinedButton(
            onClick = { picker.launch(arrayOf("application/json", "application/zip", "application/x-zip-compressed")) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.import_history)) }
        OutlinedButton(onClick = { confirmRemove = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.remove_imported))
        }
        when (val state = import) {
            ImportState.Idle -> Unit
            is ImportState.Running -> Text(pluralStringResource(R.plurals.import_running, state.imported, state.imported))
            is ImportState.Done -> Text(
                if (state.files == 0) {
                    stringResource(R.string.import_no_files)
                } else {
                    pluralStringResource(R.plurals.import_done, state.imported, state.imported, state.skipped)
                },
            )
            ImportState.Failed -> Text(stringResource(R.string.import_failed), color = MaterialTheme.colorScheme.error)
            ImportState.Removing -> Text(stringResource(R.string.removing_imported))
            is ImportState.Removed -> Text(pluralStringResource(R.plurals.removed_imported, state.count, state.count))
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.remove_imported_title)) },
            text = { Text(stringResource(R.string.remove_imported_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    viewModel.removeImported()
                }) { Text(stringResource(R.string.remove_imported_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}
