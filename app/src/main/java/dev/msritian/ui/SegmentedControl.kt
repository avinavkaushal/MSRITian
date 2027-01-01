package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val SegmentInset = 3.dp
private val LabelPadding = 5.dp

internal fun Density.segmentLabelWidth(width: Int, count: Int): Int =
    ((width - 2 * SegmentInset.roundToPx()) / count - 2 * LabelPadding.roundToPx()).coerceAtLeast(1)

// Tab coordinates are logical (0 = first item), pointer coordinates are physical pixels.
internal class SegmentSlots(val count: Int, width: Int, val inset: Float, val rtl: Boolean) {
    val slot = (width - 2 * inset).coerceAtLeast(1f) / count
    private fun mirror(value: Float) = if (rtl) count - 1 - value else value
    fun center(position: Float) = inset + (mirror(position) + .5f) * slot
    fun position(x: Float) = mirror((x - inset) / slot - .5f).coerceIn(0f, count - 1f)
}

@Composable
fun <T> SegmentedControl(
    items: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: Role = Role.Tab,
    trackColor: Color = MsritianTheme.colors.segmentTrack,
    fitLabels: Boolean = false,
    sharedLabelSize: TextUnit? = null,
    itemModifier: (T) -> Modifier = { Modifier },
) {
    if (items.isEmpty()) return
    // Discard an unfinished drag if the sheet changes options or becomes disabled.
    key(items, enabled, LocalLayoutDirection.current) {
        SegmentRow(items, selected, onSelect, label, modifier, enabled, role, trackColor,
            fitLabels, sharedLabelSize, itemModifier)
    }
}

@Composable
private fun <T> SegmentRow(
    items: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier,
    enabled: Boolean,
    role: Role,
    trackColor: Color,
    fitLabels: Boolean,
    sharedLabelSize: TextUnit?,
    itemModifier: (T) -> Modifier,
) {
    val colors = MsritianTheme.colors
    val feedback = rememberActionHaptics()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val motion = ValueAnimator.areAnimatorsEnabled()
    val inset = with(LocalDensity.current) { SegmentInset.roundToPx().toFloat() }
    val index = items.indexOfFirst { it == selected }
    val position = remember { Animatable(index.toFloat()) }
    val lift = remember { Animatable(0f) }
    var pressed by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Float?>(null) }
    var releaseId by remember { mutableIntStateOf(0) }
    var released by remember { mutableStateOf<Float?>(null) }
    var width by remember { mutableIntStateOf(0) }
    var tapId by remember { mutableIntStateOf(0) }
    val commit by rememberUpdatedState { next: Int ->
        if (enabled && next != index) {
            feedback.trigger(ActionHapticKind.SELECTION)
            onSelect(items[next])
        }
    }
    // A release can land on the original tab, in which case the index doesn't change.
    LaunchedEffect(index, releaseId, motion) {
        val from = released
        released = null
        // Custom marks and timetable values can have no matching preset.
        // Never animate a thumb from or towards the off-track sentinel.
        if (index < 0 || (from == null && position.value < 0f)) {
            position.snapTo(index.toFloat())
            return@LaunchedEffect
        }
        if (from != null) position.snapTo(from)
        position.animateTo(index.toFloat(), when {
            !motion -> snap()
            from != null -> SNAP_POSITION_SPRING
            else -> TAP_POSITION_SPRING
        })
    }
    val raised = pressed || drag != null
    var lastTap by remember { mutableIntStateOf(0) }
    LaunchedEffect(raised, motion, tapId) {
        val tapped = lastTap != tapId
        lastTap = tapId
        if (!motion) lift.snapTo(0f)
        else if (raised) lift.animateTo(1f, LIFT_SPRING)
        else {
            // A quick tap may start and finish between display frames.
            if (tapped && lift.value < .65f) lift.animateTo(.65f, LIFT_SPRING)
            lift.animateTo(0f, SETTLE_SPRING)
        }
    }
    val slots by rememberUpdatedState(remember(items.size, width, inset, rtl) {
        SegmentSlots(items.size, width, inset, rtl)
    })
    val secondaryInk = remember(colors, trackColor) { colors.readableInk(colors.muted, trackColor) }
    fun visible() = drag != null || index >= 0
    fun center() = slots.center(drag ?: released ?: position.value.coerceAtLeast(0f))
    fun progress() = if (visible()) lift.value.coerceIn(0f, 1f) else 0f
    fun lensWidth() = slots.slot + 2 * inset * progress()
    fun lensScale() = (34f + 8f * progress()) / 48f

    val gestures = if (!enabled || items.size < 2) Modifier else Modifier
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                pressed = true
                try { waitForUpOrCancellation() } finally { pressed = false }
            }
        }
        .pointerInput(Unit) {
            fun follow(x: Float) {
                drag = slots.position(x)
            }
            fun finish(cancel: Boolean) {
                val x = drag ?: return
                releaseId++
                released = x
                drag = null
                if (!cancel) commit(x.roundToInt())
            }
            detectHorizontalDragGestures(
                onDragStart = { follow(it.x) },
                onHorizontalDrag = { change, _ -> change.consume(); follow(change.position.x) },
                onDragEnd = { finish(false) },
                onDragCancel = { finish(true) },
            )
        }
    Box(modifier.fillMaxWidth().onSizeChanged { width = it.width }.then(gestures)) {
        Box(Modifier.matchParentSize().padding(vertical = 4.dp).background(trackColor, CircleShape)
            .drawWithCache {
                val sheen = Brush.verticalGradient(listOf(Color.White.copy(.32f), Color.Transparent, Color.White.copy(.16f)))
                val rim = Brush.linearGradient(listOf(Color.White, colors.text.copy(.2f), Color.White.copy(.8f)))
                val stroke = Stroke(1.dp.toPx())
                onDrawBehind {
                    if (!visible()) return@onDrawBehind
                    val p = progress()
                    val w = lensWidth()
                    val h = size.height - 2 * inset + 8.dp.toPx() * p
                    val origin = Offset(center() - w / 2, (size.height - h) / 2)
                    val bounds = Size(w, h)
                    val radius = CornerRadius(h / 2)
                    drawRoundRect(lerp(colors.selection, colors.selection.copy(.38f), p), origin, bounds, radius)
                    if (p > 0f) {
                        drawRoundRect(sheen, origin, bounds, radius, alpha = p)
                        drawRoundRect(rim, origin, bounds, radius, alpha = .8f * p, style = stroke)
                    }
                }
            })
        Row(Modifier.fillMaxWidth().selectableGroup()
            .tabLens(::center, ::lensWidth, ::lensScale, ::progress, onlyWhenLifted = true)
            .padding(horizontal = SegmentInset)) {
            items.forEachIndexed { i, item ->
                val active = i == index
                val ink by animateColorAsState(
                    if (active && enabled) colors.text else secondaryInk, label = "Segment label",
                )
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier.weight(1f).heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                        .pressFeedbackAndFocus(interaction, enabled, CircleShape, colors.focusRing,
                            pressedScaleTarget = 1f, insetFocusRing = true)
                        .clip(CircleShape)
                        .then(itemModifier(item))
                        .selectable(
                            selected = active,
                            enabled = enabled,
                            interactionSource = interaction,
                            indication = null,
                            role = role,
                        ) {
                            tapId++
                            commit(i)
                        }
                        .padding(horizontal = LabelPadding, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val style = MsritianTheme.typography.action.copy(color = ink, textAlign = TextAlign.Center)
                    when {
                        sharedLabelSize != null -> BasicText(label(item), style = style.copy(fontSize = sharedLabelSize), maxLines = 1)
                        fitLabels -> BasicText(label(item), style = style, maxLines = 1,
                            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = style.fontSize, stepSize = .5.sp))
                        else -> BasicText(label(item), style = style)
                    }
                }
            }
        }
    }
}
