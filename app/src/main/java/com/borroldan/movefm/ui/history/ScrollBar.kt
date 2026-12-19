package com.borroldan.movefm.ui.history

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val THUMB_HEIGHT = 48.dp
private val TOUCH_WIDTH = 28.dp

/**
 * A scroll bar on the right edge of [state]'s list, for the listens loaded so far: the thumb can
 * be dragged, and while dragging a bubble shows the [label] of the item there (its day). Hidden
 * while everything fits on the screen.
 */
@Composable
fun ScrollBar(state: LazyListState, label: (Int) -> String?, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val fraction by remember {
        derivedStateOf {
            val info = state.layoutInfo
            val visible = info.visibleItemsInfo.size
            val scrollable = info.totalItemsCount - visible
            if (info.totalItemsCount == 0 || scrollable <= 0) null
            else (state.firstVisibleItemIndex.toFloat() / scrollable).coerceIn(0f, 1f)
        }
    }
    val position = if (dragging) dragFraction else fraction ?: return
    val thumbWidth by animateDpAsState(if (dragging) 8.dp else 4.dp, label = "thumb")

    BoxWithConstraints(modifier.fillMaxHeight().padding(vertical = 8.dp)) {
        val travel = constraints.maxHeight - with(LocalDensity.current) { THUMB_HEIGHT.toPx() }
        if (travel <= 0f) return@BoxWithConstraints
        val y = (travel * position).roundToInt()
        Row(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, y) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dragging) {
                label(currentIndex(state, dragFraction))?.let { text ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        tonalElevation = 2.dp,
                    ) {
                        Text(
                            text,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            // A wider invisible touch area around the thin visible thumb.
            Box(
                Modifier.width(TOUCH_WIDTH).height(THUMB_HEIGHT).pointerInput(travel) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragFraction = fraction ?: 0f
                            dragging = true
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, dy ->
                        change.consume()
                        dragFraction = (dragFraction + dy / travel).coerceIn(0f, 1f)
                        scope.launch { state.scrollToItem(currentIndex(state, dragFraction)) }
                    }
                },
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    Modifier.padding(end = 3.dp).width(thumbWidth).height(THUMB_HEIGHT)
                        .background(
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (dragging) 0.9f else 0.5f),
                            RoundedCornerShape(50),
                        ),
                )
            }
        }
    }
}

private fun currentIndex(state: LazyListState, fraction: Float): Int {
    val info = state.layoutInfo
    val scrollable = (info.totalItemsCount - info.visibleItemsInfo.size).coerceAtLeast(0)
    return (scrollable * fraction).roundToInt()
}
