package com.borroldan.movefm.ui.common

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.borroldan.movefm.R
import com.borroldan.movefm.ui.theme.GlassCard

/*
 * The app's two ways of keeping pages short: explanations behind an ⓘ button, read in a sheet that
 * slides up like the other detail sheets, and secondary blocks folded into a header with a summary.
 */

/** A small ⓘ button that opens [paragraphs] under [title] in a sheet. */
@Composable
fun InfoButton(title: String, vararg paragraphs: String, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier.size(36.dp)) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = stringResource(R.string.info_about, title),
            tint = LocalContentColor.current.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp),
        )
    }
    if (open) InfoSheet(title, paragraphs.toList()) { open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InfoSheet(title: String, paragraphs: List<String>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.info_close)) }
        }
    }
}

/** A title with an ⓘ button beside it; the sheet's title is [title] too. */
@Composable
fun TitleWithInfo(title: String, vararg info: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.titleMedium) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = style, modifier = Modifier.weight(1f, fill = false))
        InfoButton(title, *info)
    }
}

/**
 * Whether the block [key] is open: kept on the device, so a block stays as the user left it, and
 * [default] until they first open or close it.
 */
@Composable
fun rememberExpanded(key: String, default: Boolean): Pair<Boolean, (Boolean) -> Unit> {
    val prefs = LocalContext.current.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    var open by remember(key) { mutableStateOf(prefs.getBoolean(key, default)) }
    return open to { value: Boolean ->
        open = value
        prefs.edit { putBoolean(key, value) }
    }
}

private const val PREFS = "expanded"

/**
 * A block that folds into its header: [title], with [summary] beside it while closed, and a
 * chevron. [info] adds an ⓘ button to the header.
 */
@Composable
fun Expandable(
    key: String,
    title: String,
    summary: String?,
    modifier: Modifier = Modifier,
    defaultOpen: Boolean = false,
    titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
    info: List<String> = emptyList(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val (open, setOpen) = rememberExpanded(key, defaultOpen)
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().clickable { setOpen(!open) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = titleStyle)
                    if (info.isNotEmpty()) InfoButton(title, *info.toTypedArray())
                }
                if (!open && summary != null) {
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = 0.75f))
                }
            }
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(if (open) R.string.collapse else R.string.expand),
                modifier = Modifier.rotate(turn),
            )
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

/** [Expandable] on a card, for the sections of a page. */
@Composable
fun ExpandableCard(
    key: String,
    title: String,
    summary: String?,
    modifier: Modifier = Modifier,
    defaultOpen: Boolean = false,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    info: List<String> = emptyList(),
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassCard(modifier.fillMaxWidth(), container) {
        Expandable(key, title, summary, Modifier.padding(16.dp), defaultOpen, info = info, content = content)
    }
}
