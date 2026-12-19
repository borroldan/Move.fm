package com.borroldan.movefm.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.borroldan.movefm.R
import com.borroldan.movefm.data.home.GoalOption
import com.borroldan.movefm.data.home.GoalType
import com.borroldan.movefm.data.home.WeekGoals
import com.borroldan.movefm.data.home.step

/**
 * The user picks this week's goals from the list and sets each target; the suggestion (a little
 * above their own weekly average) is filled in.
 */
@Composable
fun GoalsDialog(options: List<GoalOption>, current: WeekGoals?, onDismiss: () -> Unit, onSave: (WeekGoals) -> Unit) {
    val chosen = remember { mutableStateMapOf<GoalType, Boolean>().apply { current?.targets?.keys?.forEach { put(it, true) } } }
    val targets = remember {
        mutableStateMapOf<GoalType, Double>().apply { options.forEach { put(it.type, current?.targets?.get(it.type) ?: it.suggested) } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_goals_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.home_goals_help), style = MaterialTheme.typography.bodySmall)
                options.forEach { option ->
                    val type = option.type
                    val on = chosen[type] == true
                    Row(verticalAlignment = Alignment.Top) {
                        Checkbox(checked = on, onCheckedChange = { chosen[type] = it })
                        Column(Modifier.weight(1f).padding(top = 12.dp)) {
                            Text(stringResource(goalLabel(type)), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                option.average?.let { stringResource(R.string.home_goal_average, formatAverage(type, it)) }
                                    ?: stringResource(R.string.home_goal_no_average),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (on) {
                                val value = targets.getValue(type)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(stringResource(R.string.home_goal_target), style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = { targets[type] = (value - type.step()).coerceAtLeast(type.step()) }) { Text("−") }
                                    Text(formatGoal(type, value), Modifier.widthIn(min = 36.dp), textAlign = TextAlign.Center)
                                    TextButton(
                                        onClick = { targets[type] = value + type.step() },
                                        enabled = type != GoalType.OUTSIDE_COMFORT || value < 100.0,
                                    ) { Text("+") }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val picked = options.map { it.type }.filter { chosen[it] == true }.associateWith { targets.getValue(it) }
                onSave(WeekGoals(picked, skipped = picked.isEmpty()))
            }) { Text(stringResource(R.string.home_goals_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_cancel)) } },
    )
}

/** Averages keep one decimal for counts too ("2.3 a week"), as they are rarely whole. */
private fun formatAverage(type: GoalType, value: Double): String = when (type) {
    GoalType.OUTSIDE_COMFORT -> formatGoal(type, value)
    else -> String.format(java.util.Locale.getDefault(), "%.1f", value)
}
