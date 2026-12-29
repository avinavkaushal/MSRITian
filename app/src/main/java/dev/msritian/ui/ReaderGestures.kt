package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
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

internal data class ZoomAnchor(val page: Int, val position: Offset)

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

internal fun ZoomAnchor.panAt(center: Offset, zoom: Float, width: Int) =
    (position.x * zoom - center.x).roundToInt().coerceIn(0, (width * zoom).roundToInt() - width)

internal fun ZoomAnchor.scrollAt(center: Offset, zoom: Float, start: Int) =
    (position.y * zoom - center.y - start).roundToInt()

internal val readerZoomSpec = tween<Float>(275, easing = LinearOutSlowInEasing)

internal fun Modifier.pdfGestures(
    list: LazyListState,
    horizontal: ScrollState,
    viewportWidth: Int,
    navigationEpoch: Int,
    scale: () -> Float,
    pendingPan: () -> Int?,
    onTap: () -> Unit,
    onAnimating: (Boolean) -> Unit,
    transform: (Float, Int) -> Unit,
) = pointerInput(list, horizontal, viewportWidth, navigationEpoch) {
    val config = viewConfiguration
    fun anchor(center: Offset, zoom: Float) =
        list.zoomAnchor(center, zoom, pendingPan() ?: horizontal.value)
    fun zoomAt(anchor: ZoomAnchor, center: Offset, zoom: Float) {
        val viewportStart = list.layoutInfo.viewportStartOffset
        list.requestScrollToItem(anchor.page, anchor.scrollAt(center, zoom, viewportStart))
        transform(zoom, anchor.panAt(center, zoom, viewportWidth))
    }

    coroutineScope {
        var zoomJob: Job? = null
        var pendingTap: Job? = null
        var firstTap = Offset.Zero
        var firstTapTime = 0L
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            zoomJob?.cancel()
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
                        val center = change.position
                        anchor(center, oldZoom)?.let { point ->
                            val target = if (oldZoom > 1f) 1f else 2f
                            if (!ValueAnimator.areAnimatorsEnabled()) zoomAt(point, center, target)
                            else zoomJob = launch {
                                onAnimating(true)
                                try {
                                    animate(oldZoom, target, animationSpec = readerZoomSpec) { value, _ ->
                                        zoomAt(point, center, value)
                                    }
                                } finally {
                                    onAnimating(false)
                                }
                            }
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
