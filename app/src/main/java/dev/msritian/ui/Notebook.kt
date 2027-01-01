package dev.msritian.ui

import android.animation.ValueAnimator
import android.content.Context
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.msritian.R
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class Tab(val label: String, val icon: Int?) {
    HOME("Home", R.drawable.ic_home),
    ACADEMICS("Academics", null),
    PLANNER("Planner", R.drawable.ic_planner),
    PROFILE("Profile", R.drawable.ic_profile),
}

private const val PRESS_ACTIVATION_MS = 200L
private const val MAX_TAP_STRETCH_DELTA = 0.10f
private const val MAX_DRAG_STRETCH_DELTA = 0.06f
private const val COLOR_TRANSITION_MS = 175
private const val BOUNDARY_HYSTERESIS_FRACTION = 0.07f
private const val PICKUP_TO_HAPTIC_MIN_GAP_MS = 30L
private const val BOUNDARY_TO_RELEASE_HAPTIC_GAP_MS = 80L

internal val TAP_POSITION_SPRING: SpringSpec<Float> = spring(dampingRatio = 0.82f, stiffness = 430f)
internal val SNAP_POSITION_SPRING: SpringSpec<Float> = spring(dampingRatio = 0.84f, stiffness = 480f)
internal val LIFT_SPRING: SpringSpec<Float> = spring(dampingRatio = 0.80f, stiffness = 500f)
internal val SETTLE_SPRING: SpringSpec<Float> = spring(dampingRatio = 0.82f, stiffness = 460f)

internal fun dockSlotWeights(
    availableWidthPx: Float,
    labelWidthsPx: List<Float>,
    labelPaddingPx: Float,
    minSlotPx: Float,
): List<Float> {
    val count = labelWidthsPx.size
    if (count == 0) return emptyList()
    if (availableWidthPx <= 0f) return List(count) { 1f }
    val equalSlot = availableWidthPx / count
    val required = labelWidthsPx.map { (it + labelPaddingPx).coerceAtLeast(minSlotPx) }
    if (required.all { it <= equalSlot }) return List(count) { 1f }
    val totalRequired = required.sum()
    if (totalRequired <= availableWidthPx) {
        val spare = (availableWidthPx - totalRequired) / count
        return required.map { it + spare }
    }
    val floor = minOf(minSlotPx, equalSlot)
    val surplusBudget = (availableWidthPx - floor * count).coerceAtLeast(0f)
    val demands = required.map { (it - floor).coerceAtLeast(0f) }
    val totalDemand = demands.sum()
    if (totalDemand <= 0f) return List(count) { 1f }
    return demands.map { floor + surplusBudget * (it / totalDemand) }
}

internal fun interpolateSlotWidth(centers: FloatArray, widths: FloatArray, centerX: Float): Float {
    if (centers.isEmpty() || widths.size != centers.size) return 0f
    var leftIdx = -1
    var rightIdx = -1
    for (i in centers.indices) {
        val c = centers[i]
        if (c <= centerX && (leftIdx < 0 || c > centers[leftIdx])) leftIdx = i
        if (c >= centerX && (rightIdx < 0 || c < centers[rightIdx])) rightIdx = i
    }
    if (leftIdx < 0) return widths[rightIdx]
    if (rightIdx < 0 || leftIdx == rightIdx) return widths[leftIdx]
    val span = centers[rightIdx] - centers[leftIdx]
    if (span <= 0.5f) return widths[leftIdx]
    val t = ((centerX - centers[leftIdx]) / span).coerceIn(0f, 1f)
    return widths[leftIdx] + (widths[rightIdx] - widths[leftIdx]) * t
}

private class TabSlotLayout {
    val centers = FloatArray(Tab.entries.size)
    val widths = FloatArray(Tab.entries.size)
    private val heights = FloatArray(Tab.entries.size)
    private val placed = BooleanArray(Tab.entries.size)
    var height: Float = 0f
        private set
    var measured: Boolean = false
        private set

    fun update(index: Int, center: Float, width: Float, height: Float): Boolean {
        val changed = !placed[index] ||
            abs(centers[index] - center) > 0.5f ||
            abs(widths[index] - width) > 0.5f ||
            abs(heights[index] - height) > 0.5f
        if (!changed) return false
        centers[index] = center
        widths[index] = width
        heights[index] = height
        this.height = heights.maxOrNull() ?: 0f
        placed[index] = true
        measured = placed.all { it }
        return measured
    }

    fun averageWidth(): Float = if (measured) widths.average().toFloat() else 0f

    fun widthAtPosition(centerX: Float): Float =
        if (!measured) 0f else interpolateSlotWidth(centers, widths, centerX)

    fun widthAtCenter(centerX: Float): Float {
        if (!measured) return 0f
        var nearest = 0
        var bestDist = abs(centerX - centers[0])
        for (i in 1 until centers.size) {
            val d = abs(centerX - centers[i])
            if (d < bestDist) {
                bestDist = d
                nearest = i
            }
        }
        return widths[nearest]
    }

    fun minCenter(): Float = centers.min()
    fun maxCenter(): Float = centers.max()

    fun nearestTab(centerX: Float): Tab {
        var best = 0
        var bestDist = abs(centerX - centers[0])
        for (i in 1 until centers.size) {
            val d = abs(centerX - centers[i])
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return Tab.entries[best]
    }

    fun nextPreviewTab(centerX: Float, current: Tab): Tab {
        val currentIdx = current.ordinal
        val currentDist = abs(centerX - centers[currentIdx])
        val step = ((maxCenter() - minCenter()) / (centers.size - 1).coerceAtLeast(1)).coerceAtLeast(1f)
        // The distance difference grows twice as fast as travel past the midpoint.
        val hysteresis = 2f * step * BOUNDARY_HYSTERESIS_FRACTION
        var bestIdx = currentIdx
        var bestDist = currentDist
        for (i in centers.indices) {
            if (i == currentIdx) continue
            val d = abs(centerX - centers[i])
            // Require crossing the midpoint plus hysteresis margin to avoid jitter near boundaries.
            if (d + hysteresis < currentDist && d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return Tab.entries[bestIdx]
    }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float = start + (stop - start) * fraction

private fun rubberBandCenter(raw: Float, minCenter: Float, maxCenter: Float, maxOverscroll: Float): Float =
    when {
        raw < minCenter -> {
            val over = minCenter - raw
            minCenter - maxOverscroll * (over / (over + maxOverscroll * 3f))
        }
        raw > maxCenter -> {
            val over = raw - maxCenter
            maxCenter + maxOverscroll * (over / (over + maxOverscroll * 3f))
        }
        else -> raw
    }

private suspend fun AwaitPointerEventScope.drainPointer(pointerId: PointerId) {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
        change.consume()
        if (!change.pressed) break
    }
}

private enum class TabHapticEvent {
    TAP_SWITCH,
    PICKUP,
    SEGMENT_CHANGE,
    RELEASE_CONFIRM,
}

/**
 * Checks whether the default vibrator reports primitive or predefined effect support.
 * Devices such as coin/ERM motors report neither and receive lighter classic fallbacks.
 */
internal fun supportsRichHaptics(context: Context): Boolean {
    if (android.os.Build.VERSION.SDK_INT < 34) return false
    val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        ?: context.getSystemService(Vibrator::class.java)
        ?: return false
    if (!vibrator.hasVibrator()) return false
    if (vibrator.areAllPrimitivesSupported(
            VibrationEffect.Composition.PRIMITIVE_CLICK,
            VibrationEffect.Composition.PRIMITIVE_TICK,
        )
    ) {
        return true
    }
    return vibrator.areEffectsSupported(
        VibrationEffect.EFFECT_CLICK,
        VibrationEffect.EFFECT_TICK,
    ).all { it == Vibrator.VIBRATION_EFFECT_SUPPORT_YES }
}

@Composable
internal fun rememberWheelTick(): () -> Unit {
    val view = LocalView.current
    val feedback = LocalHapticFeedback.current
    val context = LocalContext.current
    return remember(view, feedback, context) {
        val haptics = TabHaptics(view, feedback, supportsRichHaptics(context))
        val tick: () -> Unit = { haptics.trigger(TabHapticEvent.SEGMENT_CHANGE) }
        tick
    }
}

/** Dispatches native view haptic constants with hardware-aware fallbacks and zero settings bypass. */
private class TabHaptics(
    private val view: View,
    private val haptic: HapticFeedback,
    private val supportsRichHaptics: Boolean,
) {
    fun trigger(event: TabHapticEvent) {
        val (composeFallback, constants) = when (event) {
            TabHapticEvent.TAP_SWITCH -> HapticFeedbackType.VirtualKey to intArrayOf(
                HapticFeedbackConstants.VIRTUAL_KEY,
                HapticFeedbackConstants.KEYBOARD_TAP,
            )
            TabHapticEvent.PICKUP -> if (supportsRichHaptics) {
                HapticFeedbackType.GestureThresholdActivate to intArrayOf(
                    HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE,
                    HapticFeedbackConstants.CONTEXT_CLICK,
                    HapticFeedbackConstants.LONG_PRESS,
                )
            } else {
                HapticFeedbackType.LongPress to intArrayOf(
                    HapticFeedbackConstants.LONG_PRESS,
                    HapticFeedbackConstants.VIRTUAL_KEY,
                )
            }
            TabHapticEvent.SEGMENT_CHANGE -> if (supportsRichHaptics) {
                HapticFeedbackType.SegmentTick to intArrayOf(
                    HapticFeedbackConstants.SEGMENT_TICK,
                    HapticFeedbackConstants.CLOCK_TICK,
                    HapticFeedbackConstants.CONTEXT_CLICK,
                    HapticFeedbackConstants.KEYBOARD_TAP,
                )
            } else {
                HapticFeedbackType.KeyboardTap to intArrayOf(
                    HapticFeedbackConstants.CLOCK_TICK,
                    HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.VIRTUAL_KEY,
                )
            }
            TabHapticEvent.RELEASE_CONFIRM -> if (supportsRichHaptics) {
                HapticFeedbackType.Confirm to intArrayOf(
                    HapticFeedbackConstants.CONFIRM,
                    HapticFeedbackConstants.GESTURE_END,
                    HapticFeedbackConstants.CONTEXT_CLICK,
                    HapticFeedbackConstants.VIRTUAL_KEY,
                )
            } else {
                HapticFeedbackType.KeyboardTap to intArrayOf(
                    HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.VIRTUAL_KEY,
                )
            }
        }
        if (!view.isAttachedToWindow) {
            haptic.performHapticFeedback(composeFallback)
            return
        }
        performNativeChain(*constants)
    }

    private fun performNativeChain(vararg constants: Int): Boolean {
        if (!view.isHapticFeedbackEnabled) return false
        for (constant in constants) {
            if (view.performHapticFeedback(constant)) return true
        }
        return false
    }
}

@Composable
private fun AcademicsTabIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.75.dp.toPx()
        val book = Path().apply {
            moveTo(w * 0.50f, h * 0.27f)
            cubicTo(w * 0.40f, h * 0.20f, w * 0.24f, h * 0.18f, w * 0.14f, h * 0.23f)
            lineTo(w * 0.14f, h * 0.78f)
            cubicTo(w * 0.24f, h * 0.73f, w * 0.40f, h * 0.75f, w * 0.50f, h * 0.82f)
            cubicTo(w * 0.60f, h * 0.75f, w * 0.76f, h * 0.73f, w * 0.86f, h * 0.78f)
            lineTo(w * 0.86f, h * 0.23f)
            cubicTo(w * 0.76f, h * 0.18f, w * 0.60f, h * 0.20f, w * 0.50f, h * 0.27f)
            close()
        }
        drawPath(
            path = book,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.50f, h * 0.27f),
            end = Offset(w * 0.50f, h * 0.82f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
internal fun BrandHeader(demo: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.weight(1f))
        if (demo) Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(50)) {
            Text("Demo data", Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelMedium)
        }
    }
}

// Both hosts use the same physical slot coordinates, including during Settings reveal.
internal class DockMotion {
    val stretch = mutableFloatStateOf(1f)
    private var center: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>? = null
    val isMoving: Boolean get() = center?.isRunning == true
    fun position(initial: Float) = center ?: Animatable(initial).also { center = it }
}

@Composable
internal fun TabBar(
    tab: Tab,
    backdrop: GraphicsLayer,
    modifier: Modifier = Modifier,
    motion: DockMotion = remember { DockMotion() },
    onSelect: (Tab) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val dark = c.background.luminance() < 0.5f
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val context = LocalContext.current
    val supportsRichHaptics = remember(context) { supportsRichHaptics(context) }
    val tabHaptics = remember(view, haptic, supportsRichHaptics) {
        TabHaptics(view, haptic, supportsRichHaptics)
    }
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()

    DockFrame(modifier) {
        val pillShape = RoundedCornerShape(50)
        DockGlass(backdrop, Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().padding(5.dp)) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val estimatedInnerWidthPx = with(density) { maxWidth.toPx() }
                    val textMeasurer = rememberTextMeasurer()
                    val labelMeasureStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)
                    val labelPaddingPx = with(density) { 4.dp.toPx() }
                    val minSlotPx = with(density) { 48.dp.toPx() }
                    val labelWidthsPx = remember(textMeasurer, labelMeasureStyle, density.fontScale, density.density) {
                        Tab.entries.map { item ->
                            textMeasurer.measure(item.label, style = labelMeasureStyle, maxLines = 1, softWrap = false)
                                .size.width.toFloat()
                        }
                    }
                    val slotWeights = remember(estimatedInnerWidthPx, labelWidthsPx, labelPaddingPx, minSlotPx) {
                        dockSlotWeights(estimatedInnerWidthPx, labelWidthsPx, labelPaddingPx, minSlotPx)
                    }
                    val totalWeight = slotWeights.sum().coerceAtLeast(1f)
                    val orderedIndices = if (isRtl) Tab.entries.indices.reversed() else Tab.entries.indices
                    var prefixWeight = 0f
                    for (i in orderedIndices) {
                        val w = slotWeights[i]
                        if (i == tab.ordinal) {
                            prefixWeight += w * 0.5f
                            break
                        }
                        prefixWeight += w
                    }
                    val estimatedCenterX = (prefixWeight / totalWeight) * estimatedInnerWidthPx

                    val slotLayout = remember { TabSlotLayout() }
                    var layoutVersion by remember { mutableIntStateOf(0) }
                    val pillCenterX = remember(motion) { motion.position(estimatedCenterX) }
                    val dragCenterX = remember { mutableFloatStateOf(estimatedCenterX) }
                    val pressProgress = remember { Animatable(0f) }
                    val stretchDisplay = motion.stretch
                    var isDragging by remember { mutableStateOf(false) }
                    var pendingPress by remember { mutableStateOf(false) }
                    var gestureEpoch by remember { mutableIntStateOf(0) }
                    var previewTab by remember { mutableStateOf<Tab?>(null) }
                    var motionJob by remember { mutableStateOf<Job?>(null) }
                    var motionTarget by remember { mutableStateOf<Tab?>(null) }
                    var liftJob by remember { mutableStateOf<Job?>(null) }

                    var dragMoveSeq by remember { mutableIntStateOf(0) }
                    var latestDragVelPx by remember { mutableFloatStateOf(0f) }

                    val currentTab by rememberUpdatedState(tab)
                    val currentOnSelect by rememberUpdatedState(onSelect)

                    suspend fun animatePillTo(
                        targetX: Float,
                        initialVelocity: Float,
                        springSpec: SpringSpec<Float>,
                    ) {
                        if (!ValueAnimator.areAnimatorsEnabled()) {
                            stretchDisplay.floatValue = 1f
                            pillCenterX.snapTo(targetX)
                            return
                        }
                        val tabWidth = slotLayout.averageWidth().coerceAtLeast(1f)
                        val velocityScale = tabWidth * 10f
                        pillCenterX.animateTo(
                            targetValue = targetX,
                            animationSpec = springSpec,
                            initialVelocity = initialVelocity,
                        ) {
                            val speedNorm = abs(velocity) / velocityScale
                            val desired = 1f + MAX_TAP_STRETCH_DELTA * (speedNorm / (1f + speedNorm))
                            stretchDisplay.floatValue = lerpFloat(stretchDisplay.floatValue, desired, 0.35f)
                                .coerceIn(1f, 1f + MAX_TAP_STRETCH_DELTA)
                        }
                        if (abs(stretchDisplay.floatValue - 1f) > 0.001f) {
                            AnimationState(stretchDisplay.floatValue).animateTo(1f, SETTLE_SPRING) {
                                stretchDisplay.floatValue = value
                            }
                        } else {
                            stretchDisplay.floatValue = 1f
                        }
                    }

                    fun glideTo(
                        target: Tab,
                        initialVelocity: Float = pillCenterX.velocity,
                        springSpec: SpringSpec<Float> = TAP_POSITION_SPRING,
                    ) {
                        if (!slotLayout.measured) return
                        val targetX = slotLayout.centers[target.ordinal]
                        motionTarget = target
                        motionJob?.cancel()
                        motionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            animatePillTo(targetX, initialVelocity, springSpec)
                        }
                    }

                    fun animateLift(targetLift: Float) {
                        liftJob?.cancel()
                        liftJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            if (!ValueAnimator.areAnimatorsEnabled()) {
                                pressProgress.snapTo(targetLift)
                            } else {
                                pressProgress.animateTo(targetLift, if (targetLift > 0.5f) LIFT_SPRING else SETTLE_SPRING)
                            }
                        }
                    }

                    fun finishDrag(target: Tab, releaseVelocity: Float) {
                        val fromX = dragCenterX.floatValue
                        val targetX = slotLayout.centers[target.ordinal]
                        // Carry momentum only toward the chosen slot. A fast flick near its
                        // center should settle there without shooting past the dock edge.
                        val distance = targetX - fromX
                        val limit = minOf(abs(distance) * 14f, slotLayout.averageWidth() * 6f)
                        val velocity = if (releaseVelocity * distance > 0f) {
                            releaseVelocity.coerceIn(-limit, limit)
                        } else 0f
                        previewTab = null
                        animateLift(0f)
                        motionTarget = target
                        motionJob?.cancel()
                        motionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            pillCenterX.snapTo(fromX)
                            isDragging = false
                            animatePillTo(targetX, velocity, SNAP_POSITION_SPRING)
                        }
                    }

                    // Keep pill synchronized with committed tab (tap, Back, or programmatic navigation).
                    LaunchedEffect(tab) {
                        if (!slotLayout.measured) return@LaunchedEffect
                        if (isDragging || pendingPress) {
                            gestureEpoch++
                            pendingPress = false
                            if (isDragging) {
                                finishDrag(tab, 0f)
                            }
                            return@LaunchedEffect
                        }
                        // Let the heavier tabs finish their first layout before starting the spring clock.
                        if ((tab == Tab.HOME || tab == Tab.ACADEMICS) && motionTarget != tab &&
                            ValueAnimator.areAnimatorsEnabled()) {
                            androidx.compose.runtime.withFrameNanos { }
                            if (isDragging || pendingPress) return@LaunchedEffect
                        }
                        if (motionTarget != tab) {
                            glideTo(tab, pillCenterX.velocity, TAP_POSITION_SPRING)
                        }
                    }

                    // Re-align on initial measurement, orientation change, or density/font-scale change.
                    LaunchedEffect(layoutVersion) {
                        if (layoutVersion == 0 || !slotLayout.measured) return@LaunchedEffect
                        if (isDragging || pendingPress) {
                            gestureEpoch++
                            pendingPress = false
                            if (isDragging) {
                                previewTab = null
                                animateLift(0f)
                                stretchDisplay.floatValue = 1f
                                motionTarget = tab
                                motionJob?.cancel()
                                motionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    isDragging = false
                                    pillCenterX.snapTo(slotLayout.centers[tab.ordinal])
                                }
                            }
                            return@LaunchedEffect
                        }
                        val target = if (motionJob?.isActive == true && motionTarget != null) {
                            requireNotNull(motionTarget)
                        } else {
                            tab
                        }
                        val targetX = slotLayout.centers[target.ordinal]
                        // A newly mounted host may be midway through a cross-tab glide.
                        if (motionJob?.isActive == true || (layoutVersion == 1 && motionTarget == null)) {
                            glideTo(target, pillCenterX.velocity, TAP_POSITION_SPRING)
                        } else {
                            pillCenterX.snapTo(targetX)
                        }
                    }

                    // Smoothly compute velocity-based elastic deformation while dragging and relax on pause.
                    LaunchedEffect(isDragging) {
                        if (!isDragging) return@LaunchedEffect
                        var prevFrameNanos = withFrameNanos { it }
                        var seenSeq = dragMoveSeq
                        var idleSec = 0f
                        var smoothedVel = 0f
                        while (isDragging) {
                            val frameNanos = withFrameNanos { it }
                            val dtSec = ((frameNanos - prevFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                            prevFrameNanos = frameNanos
                            if (dragMoveSeq != seenSeq) {
                                seenSeq = dragMoveSeq
                                idleSec = 0f
                            } else {
                                idleSec += dtSec
                            }
                            val targetVel = if (idleSec > 0.032f) 0f else latestDragVelPx
                            val alpha = 1f - exp(-dtSec / 0.045f)
                            smoothedVel += (targetVel - smoothedVel) * alpha
                            val tabWidth = slotLayout.averageWidth().coerceAtLeast(1f)
                            stretchDisplay.floatValue = if (ValueAnimator.areAnimatorsEnabled()) {
                                val speedNorm = abs(smoothedVel) / (tabWidth * 7f)
                                1f + MAX_DRAG_STRETCH_DELTA * (speedNorm / (1f + speedNorm))
                            } else {
                                1f
                            }
                        }
                    }

                    val maxOverscrollPx = with(density) { 1.5.dp.toPx() }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                val touchSlop = viewConfiguration.touchSlop
                                val velocityTracker = VelocityTracker()
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    if (!slotLayout.measured || down.isConsumed) return@awaitEachGesture

                                    val activeCenter = if (isDragging) dragCenterX.floatValue else pillCenterX.value
                                    val activeWidth = slotLayout.widthAtCenter(activeCenter)
                                    if (abs(down.position.x - activeCenter) > activeWidth * 0.52f) {
                                        return@awaitEachGesture
                                    }

                                    val myEpoch = gestureEpoch
                                    val startTab = currentTab
                                    val startVersion = layoutVersion
                                    pendingPress = true
                                    var activatedByMove = false
                                    var aborted = false
                                    var pointerX = down.position.x
                                    try {
                                        withTimeoutOrNull(PRESS_ACTIVATION_MS) {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                if (gestureEpoch != myEpoch || currentTab != startTab ||
                                                    layoutVersion != startVersion || event.changes.size > 1
                                                ) {
                                                    aborted = true
                                                    event.changes.forEach { it.consume() }
                                                    if (event.changes.any { it.id == down.id && it.pressed }) {
                                                        drainPointer(down.id)
                                                    }
                                                    break
                                                }
                                                val change = event.changes.firstOrNull { it.id == down.id }
                                                if (change == null || !change.pressed || change.isConsumed) {
                                                    aborted = true
                                                    break
                                                }
                                                val dx = change.position.x - down.position.x
                                                val dy = change.position.y - down.position.y
                                                if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                                                    change.consume()
                                                    drainPointer(down.id)
                                                    aborted = true
                                                    break
                                                }
                                                if (abs(dx) > touchSlop && abs(dx) >= abs(dy)) {
                                                    activatedByMove = true
                                                    pointerX = change.position.x
                                                    change.consume()
                                                    break
                                                }
                                            }
                                        }
                                    } finally {
                                        pendingPress = false
                                    }
                                    if (aborted) return@awaitEachGesture
                                    if (gestureEpoch != myEpoch || currentTab != startTab || layoutVersion != startVersion) {
                                        val stillPressed = currentEvent.changes.firstOrNull { it.id == down.id }?.pressed == true
                                        if (stillPressed) drainPointer(down.id)
                                        return@awaitEachGesture
                                    }
                                    // A child selectable can consume DOWN on the Main pass while
                                    // the finger stays still. That is still a valid long press.
                                    val stillDown = currentEvent.changes.any { it.id == down.id && it.pressed }
                                    if (!stillDown) return@awaitEachGesture
                                    if (!activatedByMove) {
                                        pointerX = currentEvent.changes.firstOrNull { it.id == down.id }?.position?.x ?: down.position.x
                                    }

                                    // Activate drag mode anchored to down.x on move-activation so touchSlop isn't lost.
                                    motionJob?.cancel()
                                    motionTarget = null
                                    val startCenter = pillCenterX.value
                                    val anchorX = if (activatedByMove) down.position.x else pointerX
                                    val grabOffset = startCenter - anchorX
                                    val minC = slotLayout.minCenter()
                                    val maxC = slotLayout.maxCenter()
                                    val overscroll = maxOverscrollPx.coerceAtMost(slotLayout.averageWidth() * 0.025f)
                                    val initialDragCenter = if (activatedByMove) {
                                        rubberBandCenter(pointerX + grabOffset, minC, maxC, overscroll)
                                    } else {
                                        startCenter
                                    }
                                    dragCenterX.floatValue = initialDragCenter
                                    var activePreview = slotLayout.nearestTab(startCenter)
                                    previewTab = activePreview
                                    latestDragVelPx = 0f
                                    var lastMoveUptimeMs = down.uptimeMillis
                                    dragMoveSeq++
                                    isDragging = true
                                    animateLift(1f)
                                    val pickupUptimeMs = if (activatedByMove) {
                                        currentEvent.changes.firstOrNull { it.id == down.id }?.uptimeMillis
                                            ?: SystemClock.uptimeMillis()
                                    } else {
                                        SystemClock.uptimeMillis()
                                    }
                                    var lastBoundaryTickUptimeMs = -1L
                                    tabHaptics.trigger(TabHapticEvent.PICKUP)

                                    velocityTracker.resetTracking()
                                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                                    if (activatedByMove) {
                                        val currentChange = currentEvent.changes.firstOrNull { it.id == down.id }
                                        if (currentChange != null) {
                                            currentChange.historical.forEach { sample ->
                                                velocityTracker.addPosition(sample.uptimeMillis, sample.position)
                                            }
                                            velocityTracker.addPosition(currentChange.uptimeMillis, currentChange.position)
                                            lastMoveUptimeMs = currentChange.uptimeMillis
                                            latestDragVelPx = velocityTracker.calculateVelocity().x
                                            dragMoveSeq++
                                            val next = slotLayout.nextPreviewTab(initialDragCenter, activePreview)
                                            if (next != activePreview) {
                                                // Update visual preview without stacking a tick at 0 ms after pickup.
                                                activePreview = next
                                                previewTab = next
                                            }
                                        }
                                    }

                                    var completed = false
                                    var invalidated = false
                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            if (gestureEpoch != myEpoch) {
                                                invalidated = true
                                                val activeChange = event.changes.firstOrNull { it.id == down.id }
                                                if (activeChange != null) {
                                                    activeChange.consume()
                                                    if (activeChange.pressed) drainPointer(down.id)
                                                }
                                                break
                                            }
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (change.isConsumed || event.changes.size > 1 ||
                                                currentTab != startTab || layoutVersion != startVersion
                                            ) {
                                                event.changes.forEach { it.consume() }
                                                break
                                            }
                                            if (!change.pressed) {
                                                if (change.changedToUpIgnoreConsumed() && !change.isConsumed) {
                                                    change.consume()
                                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                                    val releaseX = rubberBandCenter(change.position.x + grabOffset, minC, maxC, overscroll)
                                                    dragCenterX.floatValue = releaseX
                                                    // Determine final destination independently of preview hysteresis.
                                                    val destination = slotLayout.nearestTab(releaseX)
                                                    val stationaryHold = (change.uptimeMillis - lastMoveUptimeMs) > 45L
                                                    val releaseVelocity = if (stationaryHold) 0f else velocityTracker.calculateVelocity().x
                                                    completed = true
                                                    gestureEpoch++
                                                    finishDrag(destination, releaseVelocity)
                                                    if (destination != currentTab) {
                                                        val enoughGapFromBoundary = lastBoundaryTickUptimeMs < 0L ||
                                                            (change.uptimeMillis - lastBoundaryTickUptimeMs) >= BOUNDARY_TO_RELEASE_HAPTIC_GAP_MS
                                                        val enoughGapFromPickup =
                                                            (change.uptimeMillis - pickupUptimeMs) >= PICKUP_TO_HAPTIC_MIN_GAP_MS
                                                        if (enoughGapFromBoundary && enoughGapFromPickup) {
                                                            tabHaptics.trigger(TabHapticEvent.RELEASE_CONFIRM)
                                                        }
                                                        currentOnSelect(destination)
                                                    }
                                                }
                                                break
                                            }
                                            // Read raw delta before consuming; positionChange() returns zero once consumed.
                                            val delta = change.positionChangeIgnoreConsumed()
                                            change.consume()
                                            change.historical.forEach { sample ->
                                                velocityTracker.addPosition(sample.uptimeMillis, sample.position)
                                            }
                                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                                            if (abs(delta.x) > 0.1f) {
                                                lastMoveUptimeMs = change.uptimeMillis
                                                latestDragVelPx = velocityTracker.calculateVelocity().x
                                                dragMoveSeq++
                                            }
                                            val clamped = rubberBandCenter(change.position.x + grabOffset, minC, maxC, overscroll)
                                            dragCenterX.floatValue = clamped

                                            val next = slotLayout.nextPreviewTab(clamped, activePreview)
                                            if (next != activePreview) {
                                                activePreview = next
                                                previewTab = next
                                                if ((change.uptimeMillis - pickupUptimeMs) >= PICKUP_TO_HAPTIC_MIN_GAP_MS) {
                                                    tabHaptics.trigger(TabHapticEvent.SEGMENT_CHANGE)
                                                    lastBoundaryTickUptimeMs = change.uptimeMillis
                                                }
                                            }
                                        }
                                    } finally {
                                        if (!completed && !invalidated && gestureEpoch == myEpoch) {
                                            gestureEpoch++
                                            finishDrag(currentTab, 0f)
                                        }
                                    }
                                }
                            },
                    ) {
                        // The label shader and the glass outline share physical coordinates.
                        fun lift() = pressProgress.value.coerceIn(0f, 1f)
                        fun lensCenter(): Float {
                            val x = if (isDragging) dragCenterX.floatValue else pillCenterX.value
                            return if (slotLayout.measured) x.coerceIn(
                                slotLayout.minCenter() - maxOverscrollPx,
                                slotLayout.maxCenter() + maxOverscrollPx,
                            ) else x
                        }
                        val expansion = with(density) { 10.dp.toPx() }
                        fun lensWidth(): Float {
                            val base = if (slotLayout.measured) {
                                slotLayout.widthAtPosition(lensCenter()).coerceAtLeast(1f)
                            } else {
                                estimatedInnerWidthPx / Tab.entries.size
                            }
                            return base * stretchDisplay.floatValue + 2f * expansion * lift()
                        }

                        fun lensHeightScale() = 1f + 2f * expansion * lift() /
                            slotLayout.height.coerceAtLeast(1f) - (stretchDisplay.floatValue - 1f) * 0.35f

                        Box(
                            Modifier.matchParentSize()
                                .layout { measurable, constraints ->
                                    val width = (if (slotLayout.measured) slotLayout.averageWidth().roundToInt() else constraints.maxWidth / Tab.entries.size).coerceAtLeast(1)
                                    val child = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
                                    layout(constraints.maxWidth, constraints.maxHeight) { child.place(0, 0) }
                                }
                                .graphicsLayer {
                                    val press = lift()
                                    translationX = lensCenter() - size.width / 2f
                                    scaleX = lensWidth() / size.width
                                    scaleY = lensHeightScale()
                                    shape = pillShape
                                    shadowElevation = (8.dp * press).toPx()
                                }
                                .drawWithCache {
                                    val radius = size.minDimension / 2f
                                    val stroke = 1.dp.toPx()
                                    val sheen = Brush.verticalGradient(
                                        0f to GlassWhite.copy(alpha = if (dark) 0.20f else 0.54f),
                                        0.42f to Color.Transparent,
                                        0.82f to c.primary.copy(alpha = 0.05f),
                                        1f to GlassWhite.copy(alpha = 0.22f),
                                    )
                                    val edge = Brush.linearGradient(
                                        0f to GlassWhite, 0.32f to GlassWhite.copy(alpha = 0.65f),
                                        0.54f to c.onSurface.copy(alpha = 0.24f),
                                        0.78f to GlassWhite, 1f to c.primary.copy(alpha = 0.45f),
                                    )
                                    onDrawBehind {
                                        val press = lift()
                                        drawRoundRect(c.primaryContainer.copy(alpha = lerpFloat(0.56f, 0.29f, press)),
                                            cornerRadius = CornerRadius(radius))
                                        drawRoundRect(sheen, alpha = 0.55f + 0.45f * press,
                                            cornerRadius = CornerRadius(radius))
                                        drawRoundRect(edge, topLeft = Offset(stroke / 2f, stroke / 2f),
                                            size = Size(size.width - stroke, size.height - stroke),
                                            cornerRadius = CornerRadius(radius - stroke / 2f),
                                            style = Stroke(stroke), alpha = 0.42f + 0.58f * press)
                                    }
                                },
                        )

                        Row(
                            Modifier.fillMaxWidth().selectableGroup().tabLens(::lensCenter, ::lensWidth, ::lensHeightScale, ::lift),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Tab.entries.forEachIndexed { index, item ->
                                val selected = item == tab
                                val visuallyActive = item == (previewTab ?: tab)
                                val tint by animateColorAsState(
                                    targetValue = if (visuallyActive) c.onPrimaryContainer else c.onSurface,
                                    animationSpec = tween(durationMillis = COLOR_TRANSITION_MS),
                                    label = "Tab tint",
                                )
                                val interactionSource = remember { MutableInteractionSource() }
                                val tag = "tab_${item.name.lowercase()}"
                                Column(
                                    Modifier
                                        .weight(slotWeights[index])
                                        .onPlaced { coords ->
                                            val left = coords.positionInParent().x
                                            val width = coords.size.width.toFloat()
                                            val height = coords.size.height.toFloat()
                                            if (slotLayout.update(index, left + width / 2f, width, height)) {
                                                layoutVersion++
                                            }
                                        }
                                        .clip(pillShape)
                                        .testTag(tag)
                                        .selectable(
                                            selected = selected,
                                            interactionSource = interactionSource,
                                            indication = null,
                                            role = Role.Tab,
                                        ) {
                                            if (!isDragging) {
                                                if (item != currentTab) {
                                                    tabHaptics.trigger(TabHapticEvent.TAP_SWITCH)
                                                }
                                                currentOnSelect(item)
                                            }
                                        }
                                        .heightIn(min = 54.dp)
                                        .padding(vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    if (item == Tab.ACADEMICS) {
                                        AcademicsTabIcon(tint, Modifier.size(21.dp))
                                    } else {
                                        Icon(painterResource(requireNotNull(item.icon)), null, Modifier.size(21.dp), tint = tint)
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    BasicText(
                                        text = item.label,
                                        modifier = Modifier.padding(horizontal = 2.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(color = tint, textAlign = TextAlign.Center),
                                        autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 11.sp, stepSize = 0.5.sp),
                                        maxLines = 2,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DockFrame(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 480.dp).fillMaxWidth()) { content() }
    }
}

@Composable
internal fun DockGlass(backdrop: GraphicsLayer, modifier: Modifier, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    val dark = c.background.luminance() < 0.5f
    Box(modifier) {
        val capsule = RoundedCornerShape(30.dp)
        val rim = Brush.linearGradient(
            listOf(
                GlassWhite.copy(alpha = if (dark) 0.42f else 0.98f),
                c.onSurface.copy(alpha = if (dark) 0.1f else 0.14f),
                GlassWhite.copy(alpha = if (dark) 0.24f else 0.88f),
            ),
        )
        Surface(Modifier.matchParentSize(), shape = capsule, color = Color.Transparent,
            shadowElevation = 5.dp, border = BorderStroke(1.dp, rim)) {
            Box { NavigationGlass(backdrop, dark) }
        }
        content()
    }
}
