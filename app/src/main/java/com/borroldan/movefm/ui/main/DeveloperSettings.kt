package com.borroldan.movefm.ui.main

import android.app.Activity
import android.content.pm.ActivityInfo
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.borroldan.movefm.R
import com.borroldan.movefm.ui.common.ExpandableCard
import com.borroldan.movefm.ui.theme.entrance
import com.borroldan.movefm.data.home.DiscoveryClock
import com.borroldan.movefm.data.home.HomeRepository
import com.borroldan.movefm.work.DailyReminder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

private const val TAG = "MoveFmHome"

/** Days the developer tools move the home page's date by: a day, a week, and a gap longer than the grace period. */
private val ORIENTATIONS = listOf(
    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE to R.string.dev_landscape,
    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT to R.string.dev_portrait,
    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED to R.string.dev_follow_phone,
)

/** A test build's screen orientation, kept while the app runs so that it survives the activity being recreated. */
object DevOrientation {
    private var requested = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

    fun apply(activity: Activity) {
        activity.requestedOrientation = requested
    }

    fun set(activity: Activity, orientation: Int) {
        requested = orientation
        apply(activity)
    }
}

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
fun DeveloperSettings(onReplayIntro: () -> Unit, viewModel: DeveloperViewModel = hiltViewModel()) {
    val offset by viewModel.offsetDays.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }
    var replaying by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val deleted = stringResource(R.string.dev_deleted)
    ExpandableCard(
        "settings_dev",
        stringResource(R.string.dev_title),
        if (offset != 0) stringResource(R.string.dev_date_active, viewModel.today().toString(), offset) else null,
        Modifier.entrance(5),
        container = MaterialTheme.colorScheme.tertiaryContainer,
        info = listOf(stringResource(R.string.dev_intro), stringResource(R.string.dev_note)),
    ) {
        // Read again whenever the offset changes.
        Text(stringResource(R.string.dev_date, viewModel.today().toString(), offset), color = MaterialTheme.colorScheme.onTertiaryContainer)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SHIFTS.forEach { (days, label) -> OutlinedButton(onClick = { viewModel.shift(days) }) { Text(stringResource(label)) } }
            OutlinedButton(onClick = viewModel::realDate, enabled = offset != 0) { Text(stringResource(R.string.dev_real_date)) }
        }
        OutlinedButton(onClick = viewModel::sendReminder) { Text(stringResource(R.string.dev_send_reminder)) }
        // To try the layouts in landscape without changing the phone's rotation setting.
        Text(stringResource(R.string.dev_orientation), color = MaterialTheme.colorScheme.onTertiaryContainer)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ORIENTATIONS.forEach { (value, label) ->
                OutlinedButton(onClick = { (context as? Activity)?.let { DevOrientation.set(it, value) } }) { Text(stringResource(label)) }
            }
        }
        OutlinedButton(onClick = { confirming = true }) { Text(stringResource(R.string.dev_delete)) }
        // Logs out and opens the first-start introduction; the account and its data stay.
        OutlinedButton(onClick = { replaying = true }) { Text(stringResource(R.string.dev_replay_intro)) }
    }
    if (replaying) {
        AlertDialog(
            onDismissRequest = { replaying = false },
            title = { Text(stringResource(R.string.dev_replay_intro)) },
            text = { Text(stringResource(R.string.dev_replay_intro_message)) },
            confirmButton = {
                TextButton(onClick = {
                    replaying = false
                    onReplayIntro()
                }) { Text(stringResource(R.string.dev_replay_intro_confirm)) }
            },
            dismissButton = { TextButton(onClick = { replaying = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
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
