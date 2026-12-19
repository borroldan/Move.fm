package com.borroldan.movefm.ui.intro

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.borroldan.movefm.R
import com.borroldan.movefm.ui.auth.AppLogo
import com.borroldan.movefm.ui.home.CompassIcon
import com.borroldan.movefm.ui.theme.GlassCard
import com.borroldan.movefm.ui.theme.entrance
import com.borroldan.movefm.ui.theme.readableWidth
import kotlinx.coroutines.launch

/** One page of the introduction: a picture (the app's logo or an icon), a title and a short text. */
private class IntroPage(val icon: ImageVector?, val title: Int, val text: Int, val note: Int? = null)

private val PAGES = listOf(
    IntroPage(null, R.string.intro_welcome_title, R.string.intro_welcome_text),
    IntroPage(Icons.AutoMirrored.Filled.List, R.string.intro_listening_title, R.string.intro_listening_text, R.string.intro_listening_note),
    IntroPage(CompassIcon, R.string.intro_stretch_title, R.string.intro_stretch_text),
)

/**
 * The short introduction shown when the app is opened for the first time: three pages about what
 * Move.fm does, then a choice between creating an account and logging in.
 */
@Composable
fun IntroScreen(onRegister: () -> Unit, onLogIn: () -> Unit) {
    val last = PAGES.size
    val pager = rememberPagerState { PAGES.size + 1 }
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterEnd) {
            if (pager.currentPage < last) TextButton(onClick = { scope.launch { pager.animateScrollToPage(last) } }) { Text(stringResource(R.string.intro_skip)) }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                if (page < last) Page(PAGES[page], first = page == 0) else StartPage(onRegister, onLogIn)
            }
        }
        Dots(pager.currentPage, PAGES.size + 1, Modifier.padding(vertical = 16.dp))
        // The last page has its own buttons; "Next" would lead nowhere there.
        Box(Modifier.readableWidth(INTRO_WIDTH).height(48.dp)) {
            if (pager.currentPage < last) {
                Button(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.intro_next))
                }
            }
        }
    }
}

@Composable
private fun Page(page: IntroPage, first: Boolean) {
    Column(Modifier.readableWidth(INTRO_WIDTH).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // Only the first page makes an entrance; the others slide in with the pager.
        val step = { i: Int -> if (first) Modifier.entrance(i) else Modifier }
        if (page.icon == null) {
            AppLogo(step(0))
        } else {
            Box(step(0).size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(page.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(44.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
        GlassCard(step(1).fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(page.title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(stringResource(page.text), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                page.note?.let {
                    Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun StartPage(onRegister: () -> Unit, onLogIn: () -> Unit) {
    Column(Modifier.readableWidth(INTRO_WIDTH).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AppLogo()
        Spacer(Modifier.height(24.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.intro_start_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(stringResource(R.string.intro_start_text), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                Button(onClick = onRegister, Modifier.fillMaxWidth()) { Text(stringResource(R.string.intro_register)) }
                OutlinedButton(onClick = onLogIn, Modifier.fillMaxWidth()) { Text(stringResource(R.string.intro_log_in)) }
            }
        }
    }
}

/** Which page of [count] is shown: a wider dot for the current one. */
@Composable
private fun Dots(current: Int, count: Int, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.intro_page_of, current + 1, count)
    Row(modifier.semantics { contentDescription = description }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(count) { i ->
            val color = if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(Modifier.size(width = if (i == current) 20.dp else 8.dp, height = 8.dp).clip(CircleShape).background(color))
        }
    }
}

private val INTRO_WIDTH = 440.dp
