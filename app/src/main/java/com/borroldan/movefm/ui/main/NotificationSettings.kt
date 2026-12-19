package com.borroldan.movefm.ui.main

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.borroldan.movefm.R
import com.borroldan.movefm.ui.common.ExpandableCard
import com.borroldan.movefm.ui.theme.entrance
import com.borroldan.movefm.ui.common.TitleWithInfo
import com.borroldan.movefm.data.SettingsRepository
import com.borroldan.movefm.work.DailyReminder
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class NotificationSettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val reminder: DailyReminder,
) : ViewModel() {
    val enabled: StateFlow<Boolean> = settings.dailyReminder.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val minutes: StateFlow<Int> = settings.reminderMinutes.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsRepository.DEFAULT_REMINDER_MINUTES)

    fun allowed() = reminder.allowed()

    fun setEnabled(on: Boolean) {
        viewModelScope.launch {
            settings.setDailyReminder(on)
            reminder.schedule(replace = true)
        }
    }

    fun setMinutes(value: Int) {
        viewModelScope.launch {
            settings.setReminderMinutes(value)
            reminder.schedule(replace = true)
        }
    }
}

/**
 * The daily reminder: on or off, and at what time. On Android 13 and later, turning it on asks for
 * permission to notify; if notifications are blocked (or the user refused), a note says so and leads
 * to the phone's settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettings(viewModel: NotificationSettingsViewModel = hiltViewModel()) {
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val minutes by viewModel.minutes.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(viewModel.allowed()) }
    var choosingTime by rememberSaveable { mutableStateOf(false) }
    // Refused at the prompt. After two refusals Android no longer shows it and refuses at once, so
    // without the note below the switch would seem to do nothing.
    var refused by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // The user may change the permission in the phone's settings and come back.
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { allowed = viewModel.allowed() } }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = viewModel.allowed()
        refused = !granted
        if (granted) viewModel.setEnabled(true)
    }

    // As the phone shows times (12 or 24 hours), like the time picker.
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    val time = LocalTime.of(minutes / 60, minutes % 60).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    ExpandableCard(
        "settings_notifications",
        stringResource(R.string.notifications_title),
        if (enabled) stringResource(R.string.reminder_summary_on, time) else stringResource(R.string.reminder_summary_off),
        Modifier.entrance(2),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TitleWithInfo(
                stringResource(R.string.reminder_setting),
                stringResource(R.string.reminder_setting_help),
                stringResource(R.string.reminder_time_note),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = enabled,
                onCheckedChange = { on ->
                    when {
                        !on -> viewModel.setEnabled(false)
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !allowed -> askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> viewModel.setEnabled(true)
                    }
                },
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        if (enabled) {
            Row(
                Modifier.fillMaxWidth().clickable { choosingTime = true }.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.reminder_time))
                Text(time, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (!allowed && (enabled || refused || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)) {
            Text(stringResource(R.string.notifications_blocked), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                runCatching { context.startActivity(intent) }
            }) { Text(stringResource(R.string.notifications_open_settings)) }
        }
    }

    if (choosingTime) {
        val picker = rememberTimePickerState(minutes / 60, minutes % 60, DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { choosingTime = false },
            title = { Text(stringResource(R.string.reminder_time)) },
            text = { TimePicker(picker) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setMinutes(picker.hour * 60 + picker.minute)
                    choosingTime = false
                }) { Text(stringResource(R.string.home_goals_save)) }
            },
            dismissButton = { TextButton(onClick = { choosingTime = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}
