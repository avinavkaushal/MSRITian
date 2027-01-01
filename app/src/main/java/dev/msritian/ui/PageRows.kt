package dev.msritian.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal fun canStageDetail(offscreen: Boolean, index: Int, offset: Int): Boolean =
    offscreen && index == 0 && offset == 0

// Academic slides already reserve one frame for the new layout. Only split the
// first measurement while the page is fully outside the viewport.
@Composable
internal fun stageDetail(list: LazyListState, offscreen: () -> Boolean): Boolean {
    var first by remember(list) { mutableStateOf(true) }
    if (!first) return false
    val stage = canStageDetail(offscreen(), list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
    LaunchedEffect(list) { withFrameNanos { first = false } }
    return stage
}

internal val LocalPageScroll = compositionLocalOf<ScrollState?> { null }

// Append rows ahead of the viewport. The parent owns the single scroll gesture, including
// the selector and the animated section. Never discard a measured row during a swipe.
@Composable
internal fun <T> PageRows(
    rows: List<T>,
    id: (T) -> String,
    gap: Dp = 0.dp,
    focusedId: String? = null,
    content: @Composable (T) -> Unit,
) {
    val scroll = LocalPageScroll.current
    val minStep = with(LocalDensity.current) { 64.dp.roundToPx().coerceAtLeast(1) }
    val batch = if (gap > 0.dp) 3 else 10
    var limit by remember(scroll) {
        mutableIntStateOf(batch + (scroll?.value ?: 0) / minStep)
    }
    val focused = if (focusedId == null) 0 else rows.indexOfFirst { id(it) == focusedId } + 1
    LaunchedEffect(focused) { if (focused > limit) limit = focused }
    val count = if (scroll == null) rows.size else maxOf(limit, focused).coerceAtMost(rows.size)
    if (scroll != null && count < rows.size) {
        LaunchedEffect(scroll, count, rows.size) {
            // Wait for layout to publish the new extent before requesting the next batch.
            androidx.compose.runtime.withFrameNanos { }
            snapshotFlow { scroll.viewportSize > 0 && scroll.maxValue - scroll.value < scroll.viewportSize / 3 }
                .collect { nearEnd -> if (nearEnd) limit = count + batch }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        repeat(count) { index ->
            val row = rows[index]
            key(id(row)) { content(row) }
        }
    }
}
