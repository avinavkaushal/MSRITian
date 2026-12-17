package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class PlanSwipe { RESET, COMPLETE, EDIT }

internal fun planSwipe(distance: Float, threshold: Float): PlanSwipe = when {
    threshold <= 0 || abs(distance) < threshold -> PlanSwipe.RESET
    distance < 0 -> PlanSwipe.EDIT
    else -> PlanSwipe.COMPLETE
}

@Composable
internal fun SwipeablePlan(
    enabled: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = MsritianTheme.colors
    val haptics = rememberActionHaptics()
    val scope = rememberCoroutineScope()
    val toggle by rememberUpdatedState(onToggle)
    val open by rememberUpdatedState(onOpen)
    val animated = ValueAnimator.areAnimatorsEnabled()
    var width by remember { mutableIntStateOf(0) }
    var offset by remember { mutableFloatStateOf(0f) }
    var heightFraction by remember { mutableFloatStateOf(1f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    val threshold = minOf(width * .32f, with(LocalDensity.current) { 112.dp.toPx() })
    fun action() = planSwipe(offset, threshold)
    fun settle(commit: Boolean) {
        val result = if (commit) action() else PlanSwipe.RESET
        settling?.cancel()
        settling = scope.launch {
            if (result == PlanSwipe.COMPLETE) {
                if (animated) {
                    val start = offset
                    animate(0f, 1f, animationSpec = tween(235, easing = FastOutSlowInEasing)) { t, _ ->
                        offset = start + (width - start) * (t / .8f).coerceAtMost(1f)
                        heightFraction = 1f - ((t - .55f) / .45f).coerceIn(0f, 1f)
                    }
                }
                toggle()
                // Return the row if the write failed and it remains in this list.
                delay(450)
            }
            if (animated) {
                val start = offset
                val initialHeight = heightFraction
                animate(0f, 1f, animationSpec = spring(.9f, 550f)) { t, _ ->
                    offset = start * (1f - t)
                    heightFraction = initialHeight + (1f - initialHeight) * t.coerceIn(0f, 1f)
                }
            }
            heightFraction = 1f
            offset = 0f
            if (result == PlanSwipe.EDIT) open()
        }
    }
    Box(
        Modifier.fillMaxWidth().onSizeChanged { width = it.width }
            .clip(MsritianTheme.shapes.card)
            .layout { measurable, constraints ->
                val row = measurable.measure(constraints)
                layout(row.width, (row.height * heightFraction).roundToInt()) { row.place(0, 0) }
            }
            .pointerInput(enabled, threshold) {
                if (!enabled || threshold <= 0) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { settling?.cancel(); heightFraction = 1f },
                    onDragCancel = { settle(false) },
                    onDragEnd = { settle(true) },
                ) { change, delta ->
                    change.consume()
                    val previous = action()
                    val resistance = if (abs(offset) > threshold && offset * delta > 0) .32f else 1f
                    offset = (offset + delta * resistance).coerceIn(-width.toFloat(), width.toFloat())
                    if (previous == PlanSwipe.RESET && action() != PlanSwipe.RESET) {
                        haptics.trigger(ActionHapticKind.SECONDARY_CTA)
                    }
                }
            },
    ) {
        if (offset != 0f) {
            val right = offset > 0
            val progress = (abs(offset) / threshold.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val label = if (right) "Complete" else "Edit"
            Box(
                Modifier.matchParentSize().background(if (right) colors.successContainer else colors.accentContainer)
                    .padding(horizontal = 16.dp),
                contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Text(label, color = if (right) colors.onSuccessContainer else colors.onAccentContainer,
                    style = MsritianTheme.typography.action,
                    modifier = Modifier.graphicsLayer {
                        alpha = progress
                        scaleX = .8f + progress * .2f
                        scaleY = scaleX
                    })
            }
        }
        Box(Modifier.graphicsLayer { translationX = offset }) { content() }
    }
}

@Composable
internal fun PlannerEmptyState(view: PlannerView, selectedWeekEmpty: Boolean = false) {
    val colors = MsritianTheme.colors
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val title = when (view) {
        PlannerView.AGENDA -> "Your agenda is clear"
        PlannerView.ARCHIVE -> "No archived items"
        PlannerView.WEEK -> if (selectedWeekEmpty) "Nothing scheduled this week." else "No weekly classes yet."
    }
    val hint = when (view) {
        PlannerView.AGENDA -> "Enjoy the quiet, or add something to plan."
        PlannerView.ARCHIVE -> "Completed tasks appear here."
        PlannerView.WEEK -> if (selectedWeekEmpty) "A little breathing room." else "Add a class to start your week."
    }
    val float = if (ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "ghost").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "hover",
        )
    } else remember { mutableFloatStateOf(.5f) }
    Column(
        Modifier.fillMaxWidth().heightIn(min = (height * .51f).coerceIn(220.dp, 480.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Canvas(Modifier.size(144.dp, 128.dp)) {
            val u = size.width / 144f
            val lift = float.value
            drawOval(colors.accent.copy(alpha = .14f - lift * .05f),
                Offset((41 + lift * 5) * u, 113 * u), Size((62 - lift * 10) * u, 8 * u))
            translate(top = -6 * lift * u) {
                val body = Path().apply {
                    moveTo(33*u, 93*u)
                    cubicTo(30*u, 48*u, 35*u, 19*u, 72*u, 19*u)
                    cubicTo(107*u, 19*u, 111*u, 49*u, 111*u, 93*u)
                    for (i in 0..2) {
                        val x = (111 - 26*i)*u
                        cubicTo(x-8*u, 111*u, x-18*u, 79*u, x-26*u, 93*u)
                    }
                    close()
                }
                drawPath(body, Brush.verticalGradient(listOf(Color.White, Color(0xFFD8D9FF))))
                drawPath(body, Color(0xFF8985D9), style = Stroke(2*u))
                val ink = Color(0xFF423C77)
                val pen = Stroke(3*u, cap = StrokeCap.Round)
                for (x in listOf(58f, 86f)) {
                    drawOval(Color(0xFFFFB2C8), Offset((x + if (x < 72) -13 else 1)*u, 64*u), Size(12*u, 6*u))
                    if (view == PlannerView.ARCHIVE) {
                        drawArc(ink, 20f, 140f, false, Offset((x-5)*u, 51*u), Size(10*u, 9*u), style = pen)
                    } else if (view == PlannerView.WEEK) {
                        drawArc(ink, 195f, 150f, false, Offset((x-5)*u, 53*u), Size(10*u, 10*u), style = pen)
                    } else drawOval(ink, Offset((x-3)*u, 52*u), Size(6*u, 10*u))
                }
                if (view == PlannerView.ARCHIVE) {
                    drawOval(ink, Offset(69*u, 65*u), Size(6*u, 8*u))
                } else drawArc(ink, 25f, 130f, false,
                    Offset(66*u, 61*u), Size(12*u, 10*u), style = pen)
                for ((x,y) in listOf(19f to 49f, 120f to 28f, 127f to 77f)) {
                    val r = if (y == 28f) 7*u else 4*u
                    drawLine(colors.accent, Offset(x*u-r,y*u), Offset(x*u+r,y*u), 2*u, StrokeCap.Round)
                    drawLine(colors.accent, Offset(x*u,y*u-r), Offset(x*u,y*u+r), 2*u, StrokeCap.Round)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MsritianTheme.typography.headline, color = colors.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(hint, style = MsritianTheme.typography.bodySecondary, color = colors.muted, textAlign = TextAlign.Center)
    }
}
