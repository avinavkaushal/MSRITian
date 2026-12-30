package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot

internal fun oppositeAppearance(dark: Boolean) = if (dark) Appearance.LIGHT else Appearance.DARK

internal fun revealRadius(width: Float, height: Float, x: Float, y: Float) =
    hypot(maxOf(x, width - x), maxOf(y, height - y))

internal class ThemeWipe(
    val modifier: Modifier,
    val choose: (Appearance, Offset) -> Unit,
)

private class FrozenTheme(val image: ImageBitmap, val origin: Offset, val toDark: Boolean) {
    val progress = Animatable(0f)
    val radius = revealRadius(image.width.toFloat(), image.height.toFloat(), origin.x, origin.y)
    val mask = Paint()

    fun DrawScope.overlay() {
        if (size.width.toInt() != image.width || size.height.toInt() != image.height) return
        val fraction = if (toDark) progress.value else 1f - progress.value
        if (fraction <= 0f) {
            if (toDark) drawImage(image)
            return
        }
        // Punch a soft hole in the old light surface, or shrink the old dark disc.
        drawContext.canvas.withSaveLayer(Rect(Offset.Zero, size), mask) {
            drawImage(image)
            val brush = Brush.radialGradient(
                0f to Color.Black, .965f to Color.Black, 1f to Color.Transparent,
                center = origin, radius = (radius * fraction / .965f).coerceAtLeast(1f),
            )
            drawRect(brush, blendMode = if (toDark) BlendMode.DstOut else BlendMode.DstIn)
        }
    }
}

/** Only the Settings scaffold participates. Never capture a window or persist a frame. */
@Composable
internal fun rememberThemeWipe(active: Boolean, dark: Boolean, save: (Appearance) -> Unit): ThemeWipe {
    if (!active) return ThemeWipe(Modifier) { mode, _ -> save(mode) }
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val systemDark = isSystemInDarkTheme()
    val currentDark by rememberUpdatedState(dark)
    var origin by remember { mutableStateOf(Offset.Zero) }
    var frozen by remember { mutableStateOf<FrozenTheme?>(null) }
    var animation by remember { mutableStateOf<Job?>(null) }
    val modifier = Modifier.onGloballyPositioned { origin = it.positionInRoot() }.drawWithContent {
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
        frozen?.run { overlay() }
    }
    return ThemeWipe(modifier) { mode, center ->
        val target = resolveDarkTheme(mode, systemDark)
        // A second choice supersedes the first without capturing a partially revealed frame.
        val interrupted = animation?.isActive == true
        animation?.cancel()
        frozen = null
        if (interrupted || target == dark || !ValueAnimator.areAnimatorsEnabled() || !center.isSpecified) {
            save(mode)
        } else {
            animation = scope.launch {
                try {
                    val frame = try {
                        withTimeoutOrNull(150) { layer.toImageBitmap() }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    val old = frame?.let { FrozenTheme(it, center - origin, target) }
                    frozen = old
                    save(mode)
                    if (old != null && withTimeoutOrNull(600) {
                            snapshotFlow { currentDark }.first { it == target }
                        } != null) {
                        old.progress.animateTo(1f, tween(450, easing = EaseInOutQuad))
                    }
                } finally {
                    frozen = null
                }
            }
        }
    }
}

@Composable
internal fun ThemeShortcut(dark: Boolean, enabled: Boolean, choose: (Appearance, Offset) -> Unit) {
    var rootCenter by remember { mutableStateOf(Offset.Unspecified) }
    val haptics = rememberActionHaptics()
    val sun by animateFloatAsState(if (dark) 1f else 0f, tween(360), label = "Sun and moon")
    val tint = if (enabled) MsritianTheme.colors.accentText else MsritianTheme.colors.muted
    IconButton(
        enabled = enabled,
        onClick = {
            haptics.trigger(ActionHapticKind.SECONDARY_CTA)
            choose(oppositeAppearance(dark), rootCenter)
        },
        modifier = Modifier.size(48.dp).testTag("theme_shortcut")
            .onGloballyPositioned { rootCenter = it.boundsInRoot().center }
            .semantics { contentDescription = if (dark) "Switch to light mode" else "Switch to dark mode" },
    ) {
        Canvas(Modifier.size(26.dp)) {
            rotate(45f * (1f - sun)) {
                val r = size.minDimension * (.37f - .16f * sun)
                val cut = Path().apply {
                    addOval(Rect(center + Offset(r * (.72f + sun), -r * (.55f + sun)), r * .91f))
                }
                clipPath(cut, ClipOp.Difference) { drawCircle(tint, r) }
                repeat(8) { index ->
                    rotate(45f * index) {
                        drawLine(tint, center - Offset(0f, 8.5.dp.toPx()), center - Offset(0f, 11.dp.toPx()),
                            2.dp.toPx(), StrokeCap.Round, alpha = sun)
                    }
                }
            }
        }
    }
}
