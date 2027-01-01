package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class PlanSwipe { RESET, COMPLETE, EDIT }

internal fun planSwipe(distance: Float, threshold: Float): PlanSwipe = when {
    threshold <= 0 || abs(distance) < threshold -> PlanSwipe.RESET
    distance < 0 -> PlanSwipe.EDIT
    else -> PlanSwipe.COMPLETE
}

internal fun planSwipeWithVelocity(
    distance: Float,
    threshold: Float,
    velocityPxPerSec: Float,
    minVelocityDistance: Float,
    velocityThresholdPxPerSec: Float,
): PlanSwipe {
    val byDistance = planSwipe(distance, threshold)
    if (byDistance != PlanSwipe.RESET || threshold <= 0f) return byDistance
    if (abs(distance) < minVelocityDistance) return PlanSwipe.RESET
    if (abs(velocityPxPerSec) < velocityThresholdPxPerSec) return PlanSwipe.RESET
    if (distance * velocityPxPerSec <= 0f) return PlanSwipe.RESET
    return if (velocityPxPerSec < 0f) PlanSwipe.EDIT else PlanSwipe.COMPLETE
}

// Owned by a single keyed row. All calls run on the UI thread.
internal class PlanCommit {
    private var pendingCommit = false
    private var committed = false

    fun begin() { pendingCommit = true }

    fun flush(toggle: () -> Unit) {
        if (!pendingCommit || committed) return
        committed = true
        toggle()
    }

    fun reset() {
        pendingCommit = false
        committed = false
    }
}

@Composable
internal fun SwipeablePlan(
    enabled: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    restoring: Boolean = false,
    swipeEnabled: Boolean = true,
    preview: TourStage? = null,
    content: @Composable (PlanTransition) -> Unit,
) {
    val colors = MsritianTheme.colors
    val haptics = rememberActionHaptics()
    val scope = rememberCoroutineScope()
    val toggle by rememberUpdatedState(onToggle)
    val open by rememberUpdatedState(onOpen)
    val completion = remember { PlanCommit() }
    DisposableEffect(Unit) {
        onDispose { completion.flush(toggle) }
    }
    // A stopped Activity can keep its composition while its frame clock is paused.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { completion.flush(toggle) }
    var width by remember { mutableIntStateOf(0) }
    var drag by remember { mutableFloatStateOf(0f) }
    val slide = remember { Animatable(0f) }
    val height = remember { Animatable(1f) }
    val fill = remember { Animatable(0f) }
    val pop = remember { Animatable(1f) }
    var committing by remember { mutableStateOf(false) }
    var resetJob by remember { mutableStateOf<Job?>(null) }
    val density = LocalDensity.current
    val threshold = minOf(width * .32f, with(density) { 112.dp.toPx() })
    val minVelocityDistance = with(density) { 28.dp.toPx() }
    val velocityThreshold = with(density) { 650.dp.toPx() }
    val currentWidth by rememberUpdatedState(width)
    val currentThreshold by rememberUpdatedState(threshold)
    val currentMinVelocityDistance by rememberUpdatedState(minVelocityDistance)
    val currentVelocityThreshold by rememberUpdatedState(velocityThreshold)
    val currentRestoring by rememberUpdatedState(restoring)
    val velocityTracker = remember { VelocityTracker() }
    fun action(velocityX: Float = 0f): PlanSwipe {
        val sign = if (currentRestoring) -1f else 1f
        return planSwipeWithVelocity(
            distance = sign * drag,
            threshold = currentThreshold,
            velocityPxPerSec = sign * velocityX,
            minVelocityDistance = currentMinVelocityDistance,
            velocityThresholdPxPerSec = currentVelocityThreshold,
        )
    }
    fun applyDrag(delta: Float) {
        val t = currentThreshold
        val w = currentWidth.toFloat()
        if (t <= 0f || w <= 0f || delta == 0f) return
        val previous = action()
        val resistance = if (abs(drag) > t && drag * delta > 0) .32f else 1f
        drag = (drag + delta * resistance).coerceIn(-w, if (currentRestoring) 0f else w)
        if (previous == PlanSwipe.RESET && action() != PlanSwipe.RESET) {
            haptics.trigger(ActionHapticKind.SECONDARY_CTA)
        }
    }
    fun settle(commit: Boolean, button: Boolean = false, velocityX: Float = 0f) {
        if (committing) return
        val animateNow = ValueAnimator.areAnimatorsEnabled()
        val result = if (button) PlanSwipe.COMPLETE else if (commit) action(velocityX) else PlanSwipe.RESET
        if (result == PlanSwipe.EDIT) open()
        if (result != PlanSwipe.COMPLETE) {
            if (drag == 0f) return
            resetJob?.cancel()
            resetJob = scope.launch {
                val self = coroutineContext[Job]
                try {
                    if (animateNow) {
                        animate(drag, 0f, animationSpec = spring(.85f, 200f)) { t, _ -> drag = t }
                    }
                    drag = 0f
                } finally {
                    if (resetJob === self) resetJob = null
                }
            }
            return
        }
        resetJob?.cancel()
        resetJob = null
        committing = true
        if (button) haptics.trigger(ActionHapticKind.SECONDARY_CTA)
        completion.begin()
        scope.launch {
            try {
                if (animateNow) coroutineScope {
                    val buttonJobs = if (button) {
                        val fillJob = launch { fill.animateTo(1f, spring(.55f, 300f)) }
                        val pressJob = launch { pop.animateTo(.86f, spring(.55f, 300f)) }
                        delay(100)
                        pressJob.cancel()
                        val bounceJob = launch { pop.animateTo(1f, spring(.55f, 300f)) }
                        delay(80)
                        listOf(fillJob, bounceJob)
                    } else emptyList()
                    val exitEase = CubicBezierEasing(.32f, .72f, 0f, 1f)
                    val slideJob = launch { slide.animateTo(1f, tween(220, easing = exitEase)) }
                    delay(80)
                    height.animateTo(0f, tween(180, easing = exitEase))
                    slideJob.join()
                    // Once collapsed and invisible, don't hold the DB flush for residual spring tails.
                    buttonJobs.forEach(Job::cancel)
                }
                completion.flush(toggle)
                if (animateNow) delay(450)
                fill.snapTo(0f)
                pop.snapTo(1f)
                if (animateNow) coroutineScope {
                    drag = 0f
                    launch { slide.animateTo(0f, spring(.85f, 200f)) }
                    height.animateTo(1f, spring(.85f, 200f))
                }
            } finally {
                // Disposing a row can cancel its scope before the exit spring finishes.
                // Flush before reset so disposal and ON_STOP still commit exactly once.
                completion.flush(toggle)
                drag = 0f
                completion.reset()
                committing = false
            }
        }
    }
    val direction = if (restoring) -1 else 1
    fun translation() = preview?.let { it.motion.value * width * .39f } ?: (drag + (direction * width - drag) * slide.value.coerceIn(0f, 1f))
    val reveal by remember(restoring) { derivedStateOf {
        when {
            preview != null -> translation().compareTo(0f)
            drag == 0f && slide.value <= 0f -> 0
            restoring || drag < 0f -> -1
            else -> 1
        }
    } }
    Box(
        Modifier.fillMaxWidth().onSizeChanged { width = it.width }
            .graphicsLayer { clip = true }
            .layout { measurable, constraints ->
                val row = measurable.measure(constraints)
                // Include list spacing in the shrinking footprint, outside the revealed background.
                val gap = if (row.height == 0) 0 else 16.dp.roundToPx()
                val fraction = height.value.coerceIn(0f, 1f)
                layout(row.width, ((row.height + gap) * fraction).roundToInt()) {
                    row.place(0, 0)
                }
            }
            .clip(MsritianTheme.shapes.card)
            .pointerInput(enabled, swipeEnabled, restoring, committing) {
                if (!swipeEnabled || committing || !enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (currentThreshold <= 0f) return@awaitEachGesture
                    velocityTracker.resetTracking()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    var lastMoveUptimeMs = down.uptimeMillis
                    var overSlop = 0f
                    val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        change.historical.forEach { sample ->
                            velocityTracker.addPosition(sample.uptimeMillis, sample.position)
                        }
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        lastMoveUptimeMs = change.uptimeMillis
                        overSlop = over
                    } ?: return@awaitEachGesture

                    // Catch a resetting row immediately from its live offset instead of waiting for spring settle.
                    resetJob?.cancel()
                    resetJob = null
                    applyDrag(overSlop)

                    var lastUpUptimeMs = lastMoveUptimeMs
                    var finishedByUp = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == dragStart.id } ?: break
                        if (change.isConsumed) break
                        if (!change.pressed) {
                            lastUpUptimeMs = change.uptimeMillis
                            // A stationary UP can flatten or reverse the fitted release velocity.
                            val finalDelta = change.positionChange().x
                            if (abs(finalDelta) > 0.1f) {
                                applyDrag(finalDelta)
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                lastMoveUptimeMs = change.uptimeMillis
                            }
                            change.consume()
                            finishedByUp = true
                            break
                        }
                        val delta = change.positionChange().x
                        change.consume()
                        change.historical.forEach { sample ->
                            velocityTracker.addPosition(sample.uptimeMillis, sample.position)
                        }
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        if (abs(delta) > 0.1f) {
                            lastMoveUptimeMs = change.uptimeMillis
                        }
                        applyDrag(delta)
                    }
                    if (finishedByUp) {
                        val stationaryHold = (lastUpUptimeMs - lastMoveUptimeMs) > 45L
                        val velocityX = if (stationaryHold) 0f else velocityTracker.calculateVelocity().x
                        settle(commit = true, velocityX = velocityX)
                    } else {
                        settle(commit = false)
                    }
                }
            },
    ) {
        if (reveal != 0) {
            val right = reveal > 0
            val label = if (right && preview != null) "Archive" else if (right) "Complete" else if (restoring) "To-do" else "Edit"
            Box(
                Modifier.matchParentSize().graphicsLayer { alpha = (1f - slide.value).coerceIn(0f, 1f) }.background(if (right) colors.successContainer else colors.accentContainer)
                    .padding(horizontal = 16.dp),
                contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Text(label, color = if (right) colors.onSuccessContainer else colors.onAccentContainer,
                    style = MsritianTheme.typography.action,
                    modifier = Modifier.graphicsLayer {
                        val progress = (abs(translation()) / threshold.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        alpha = progress
                        scaleX = .8f + progress * .2f
                        scaleY = scaleX
                    })
            }
        }
        Box(Modifier.graphicsLayer {
            translationX = translation()
            alpha = ((1f - slide.value) / .4f).coerceIn(0f, 1f)
        }) {
            content(
                PlanTransition(
                    enabled = enabled && !committing,
                    progress = fill.asState(),
                    pop = pop.asState(),
                    checked = committing,
                ) { if (enabled && !committing) settle(true, button = true) },
            )
        }
    }
}

internal class PlanTransition(
    val enabled: Boolean,
    private val progress: State<Float>,
    private val pop: State<Float>,
    val checked: Boolean = false,
    val complete: () -> Unit,
) {
    val fill get() = progress.value.coerceIn(0f, 1f)
    val strike get() = ((fill - .35f) / .65f).coerceIn(0f, 1f)
    val scale get() = pop.value
}

@Composable
internal fun PlanRing(transition: PlanTransition, archived: Boolean = false, selection: Float? = null) {
    val colors = MsritianTheme.colors
    val selecting = selection != null
    val ink = if (selecting) colors.accent else colors.success
    Spacer(Modifier.size(23.dp).graphicsLayer { scaleX = transition.scale; scaleY = scaleX }.drawWithCache {
        val w = size.width
        val path = Path().apply {
            moveTo(.24f*w, .51f*w)
            lineTo(.43f*w, .7f*w)
            lineTo(.77f*w, .32f*w)
        }
        val measure = PathMeasure().apply { setPath(path, false) }
        val trimmed = Path()
        val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind {
            val fill = selection ?: if (archived) 1f - transition.fill else transition.fill
            val check = ((fill - .4f) / .6f).coerceIn(0f, 1f)
            drawCircle(lerp(colors.muted, ink, fill), w / 2 - stroke.width / 2, style = stroke)
            if (fill > 0) drawCircle(ink, w / 2 * fill)
            if (check > 0) {
                trimmed.reset()
                measure.getSegment(0f, measure.length * check, trimmed)
                drawPath(trimmed, if (selecting) colors.onAccent else colors.onSuccess, style = stroke)
            }
        }
    })
}

internal fun Modifier.planStrike(amount: () -> Float, color: Color, layout: () -> TextLayoutResult?) = drawWithContent {
    drawContent()
    val progress = amount()
    if (progress > 0) layout()?.let { text ->
        repeat(text.lineCount) { line ->
            val y = (text.getLineTop(line) + text.getLineBottom(line)) / 2
            val x = text.getLineLeft(line)
            drawLine(color, Offset(x, y), Offset(x + progress * (text.getLineRight(line) - x), y), 1.5.dp.toPx())
        }
    }
}
