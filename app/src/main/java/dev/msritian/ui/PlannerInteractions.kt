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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class PlanSwipe { RESET, COMPLETE, EDIT }

internal fun planSwipe(distance: Float, threshold: Float): PlanSwipe = when {
    threshold <= 0 || abs(distance) < threshold -> PlanSwipe.RESET
    distance < 0 -> PlanSwipe.EDIT
    else -> PlanSwipe.COMPLETE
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
    val animated = ValueAnimator.areAnimatorsEnabled()
    var width by remember { mutableIntStateOf(0) }
    var drag by remember { mutableFloatStateOf(0f) }
    val slide = remember { Animatable(0f) }
    val height = remember { Animatable(1f) }
    val fill = remember { Animatable(0f) }
    val pop = remember { Animatable(1f) }
    var settling by remember { mutableStateOf(false) }
    val threshold = minOf(width * .32f, with(LocalDensity.current) { 112.dp.toPx() })
    fun action() = planSwipe(if (restoring) -drag else drag, threshold)
    fun settle(commit: Boolean, button: Boolean = false) {
        if (settling) return
        settling = true
        if (button) haptics.trigger(ActionHapticKind.SECONDARY_CTA)
        val result = if (button) PlanSwipe.COMPLETE else if (commit) action() else PlanSwipe.RESET
        if (result == PlanSwipe.EDIT) open()
        if (result == PlanSwipe.COMPLETE) completion.begin()
        scope.launch {
            if (result == PlanSwipe.COMPLETE) {
                if (animated) coroutineScope {
                    if (button) {
                        launch { fill.animateTo(1f, spring(.55f, 300f)) }
                        launch { pop.animateTo(.86f, spring(.55f, 300f)) }
                        delay(100)
                        launch { pop.animateTo(1f, spring(.55f, 300f)) }
                        delay(80)
                    }
                    launch { slide.animateTo(1f, spring(.85f, 200f)) }
                    delay(120)
                    height.animateTo(0f, spring(.85f, 200f))
                }
                completion.flush(toggle)
                if (animated) delay(450)
                fill.snapTo(0f)
                pop.snapTo(1f)
                if (animated) coroutineScope {
                    drag = 0f
                    launch { slide.animateTo(0f, spring(.85f, 200f)) }
                    height.animateTo(1f, spring(.85f, 200f))
                }
            } else if (animated) {
                animate(drag, 0f, animationSpec = spring(.85f, 200f)) { t, _ -> drag = t }
            }
            drag = 0f
            completion.reset()
            settling = false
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
            .pointerInput(enabled, threshold, settling, swipeEnabled, restoring) {
                if (!swipeEnabled || settling || !enabled || threshold <= 0) return@pointerInput
                detectHorizontalDragGestures(
                    onDragCancel = { settle(false) },
                    onDragEnd = { settle(true) },
                ) { change, delta ->
                    change.consume()
                    val previous = action()
                    val resistance = if (abs(drag) > threshold && drag * delta > 0) .32f else 1f
                    drag = (drag + delta * resistance).coerceIn(-width.toFloat(), if (restoring) 0f else width.toFloat())
                    if (previous == PlanSwipe.RESET && action() != PlanSwipe.RESET) {
                        haptics.trigger(ActionHapticKind.SECONDARY_CTA)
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
            content(PlanTransition(enabled && !settling, fill.asState(), pop.asState()) { if (enabled) settle(true, button = true) })
        }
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

internal class PlanTransition(
    val enabled: Boolean,
    private val progress: State<Float>,
    private val pop: State<Float>,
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
