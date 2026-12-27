package dev.msritian.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private data class ZoomAnchor(val page: Int, val position: Offset)

private fun LazyListState.zoomAnchor(center: Offset, zoom: Float, pan: Int): ZoomAnchor? {
    val layout = layoutInfo
    val y = center.y + layout.viewportStartOffset
    val item = layout.visibleItemsInfo.minByOrNull {
        abs(y - y.coerceIn(it.offset.toFloat(), (it.offset + it.size).toFloat()))
    } ?: return null
    return ZoomAnchor(
        item.index,
        Offset((pan + center.x) / zoom, (y - item.offset).coerceIn(0f, item.size.toFloat()) / zoom),
    )
}

internal fun Modifier.pdfGestures(
    list: LazyListState,
    horizontal: ScrollState,
    viewportWidth: Int,
    scale: () -> Float,
    pendingPan: () -> Int?,
    onTap: () -> Unit,
    transform: (Float, Int) -> Unit,
) = pointerInput(list, horizontal, viewportWidth) {
    val config = viewConfiguration
    fun anchor(center: Offset, zoom: Float) =
        list.zoomAnchor(center, zoom, pendingPan() ?: horizontal.value)
    fun zoomAt(anchor: ZoomAnchor, center: Offset, zoom: Float) {
        val viewportStart = list.layoutInfo.viewportStartOffset
        list.requestScrollToItem(anchor.page, (anchor.position.y * zoom - center.y - viewportStart).roundToInt())
        val maxPan = (viewportWidth * zoom).roundToInt() - viewportWidth
        val pan = (anchor.position.x * zoom - center.x).roundToInt().coerceIn(0, maxPan)
        transform(zoom, pan)
    }

    coroutineScope {
        var pendingTap: Job? = null
        var firstTap = Offset.Zero
        var firstTapTime = 0L
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var tap = !awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }
            val secondTap = tap && pendingTap?.isActive == true &&
                down.uptimeMillis - firstTapTime in config.doubleTapMinTimeMillis..config.doubleTapTimeoutMillis &&
                (down.position - firstTap).getDistance() <= config.touchSlop * 4f
            if (secondTap) pendingTap?.cancel()
            var pinch: ZoomAnchor? = null
            var zoom = scale()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed && it.previousPressed } >= 2) {
                    val center = event.calculateCentroid()
                    if (pinch == null) pinch = anchor(event.calculateCentroid(useCurrent = false), zoom)
                    pinch?.let {
                        zoom = (zoom * event.calculateZoom()).coerceIn(1f, 4f)
                        zoomAt(it, center, zoom)
                    }
                }
                // Once pinching has started, the remaining one-finger events belong to the pinch.
                if (pinch != null) event.changes.forEach { it.consume() }

                // Observe taps after children had the opportunity to handle links, selection or scroll.
                val final = awaitPointerEvent(PointerEventPass.Final)
                val change = final.changes.firstOrNull { it.id == down.id }
                if (final.changes.size != 1 || change == null || change.isConsumed ||
                    (change.position - down.position).getDistance() > config.touchSlop ||
                    change.uptimeMillis - down.uptimeMillis >= config.longPressTimeoutMillis
                ) tap = false
                if (tap && change != null && !change.pressed) {
                    if (secondTap) {
                        pendingTap = null
                        val oldZoom = scale()
                        anchor(change.position, oldZoom)?.let {
                            zoomAt(it, change.position, if (oldZoom > 1f) 1f else 2f)
                        }
                    } else {
                        if (pendingTap?.isActive == true) {
                            pendingTap?.cancel()
                            onTap()
                        }
                        firstTap = change.position
                        firstTapTime = change.uptimeMillis
                        pendingTap = launch {
                            delay(config.doubleTapTimeoutMillis)
                            onTap()
                        }
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}
