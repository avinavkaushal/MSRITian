package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true,
    tickStep: Float = .5f,
) {
    val colors = MsritianTheme.colors
    val interactions = remember { MutableInteractionSource() }
    val dragging by interactions.collectIsDraggedAsState()
    val pressed by interactions.collectIsPressedAsState()
    val scale = animateFloatAsState(if (dragging || pressed) 1.12f else 1f,
        if (ValueAnimator.areAnimatorsEnabled()) spring(.85f, 200f) else snap(), label = "glass thumb")
    val ticks = remember(valueRange, enabled, tickStep) { SliderTicks() }
    val feedback = rememberActionHaptics()
    val tactile = enabled && LocalTour.current == null
    Slider(
        enabled = enabled,
        value = value, valueRange = valueRange,
        onValueChange = { next ->
            if (tactile) ticks.move(value, next, valueRange, tickStep, android.os.SystemClock.uptimeMillis())
                ?.let(feedback::trigger)
            onValueChange(next)
        },
        onValueChangeFinished = { ticks.finish(); onValueChangeFinished?.invoke() }, interactionSource = interactions,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        thumb = {
            Box(Modifier.size(48.dp, 30.dp).graphicsLayer { scaleX = scale.value; scaleY = scaleX }
                .border(2.dp, colors.text.copy(alpha = .18f), CircleShape)
                .border(glassActionBorder(), CircleShape))
        },
        track = {
            val fraction = (value - valueRange.start) / (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
            Box(Modifier.fillMaxWidth().height(9.dp).background(colors.control, CircleShape)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(colors.accent, CircleShape))
            }
        },
    )
}
