package com.borroldan.movefm.ui.main

import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.borroldan.movefm.R
import com.borroldan.movefm.data.home.DiscoveryClock
import com.borroldan.movefm.data.home.HomeRepository
import com.borroldan.movefm.work.DailyReminder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

private const val TAG = "MoveFmHome"

/** Days the developer tools move the home page's date by: a day, a week, and a gap longer than the grace period. */
private val SHIFTS = listOf(1 to R.string.dev_plus_one, 7 to R.string.dev_plus_week, 15 to R.string.dev_plus_gap)

@HiltViewModel
class DeveloperViewModel @Inject constructor(
    private val clock: DiscoveryClock,
    private val home: HomeRepository,
    private val reminder: DailyReminder,
) : ViewModel() {
    val offsetDays = clock.offsetDays

    fun today() = clock.today()

    fun shift(days: Int) = clock.shift(days)

    fun realDate() = clock.reset()

    /** Shows the daily reminder now, even if the Home page was seen today. */
    fun sendReminder() = reminder.sendNow()

    fun deleteHomeData(onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { home.deleteSimulated() }
                .onSuccess {
                    clock.reset()
                    onDone()
                }
                .onFailure { Log.w(TAG, "Home page data not deleted", it) }
        }
    }
}

/**
 * Tools for trying the home page quickly; shown only in debug builds, in a card of its own that is
 * marked as being for developers and folded away by default, so that someone who got a test build
 * does not take it for part of the app. Moving the date makes a new pick for each simulated day, so
 * ratings, the stretch level, a long gap and the weekly goals can be tried in minutes instead of
 * weeks. Simulated days are kept apart from the real picks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeveloperSettings(viewModel: DeveloperViewModel = hiltViewModel()) {
    val offset by viewModel.offsetDays.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val deleted = stringResource(R.string.dev_deleted)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Build, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(R.string.dev_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            Text(stringResource(R.string.dev_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
            if (offset != 0) {
                Text(
                    stringResource(R.string.dev_date_active, viewModel.today().toString(), offset),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            TextButton(onClick = { open = !open }) {
                Text(stringResource(if (open) R.string.dev_hide else R.string.dev_show))
                Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
            }
            if (open) {
                Text(stringResource(R.string.dev_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                // Read again whenever the offset changes.
                Text(stringResource(R.string.dev_date, viewModel.today().toString(), offset), color = MaterialTheme.colorScheme.onTertiaryContainer)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SHIFTS.forEach { (days, label) -> OutlinedButton(onClick = { viewModel.shift(days) }) { Text(stringResource(label)) } }
                    OutlinedButton(onClick = viewModel::realDate, enabled = offset != 0) { Text(stringResource(R.string.dev_real_date)) }
                }
                OutlinedButton(onClick = viewModel::sendReminder) { Text(stringResource(R.string.dev_send_reminder)) }
                OutlinedButton(onClick = { confirming = true }) { Text(stringResource(R.string.dev_delete)) }
            }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            text = { Text(stringResource(R.string.dev_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    viewModel.deleteHomeData { Toast.makeText(context, deleted, Toast.LENGTH_SHORT).show() }
                }) { Text(stringResource(R.string.dev_delete_yes)) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}
