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
import kotlinx.coroutines.CompletableDeferred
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

    fun DrawScope.overlay(shortcut: Rect?) {
        if (size.width.toInt() != image.width || size.height.toInt() != image.height) return
        val fraction = if (toDark) progress.value else 1f - progress.value
        if (!toDark && fraction <= 0f) return
        // Punch a soft hole in the old light surface, or shrink the old dark disc.
        drawContext.canvas.withSaveLayer(Rect(Offset.Zero, size), mask) {
            drawImage(image)
            val brush = Brush.radialGradient(
                0f to Color.Black, .965f to Color.Black, 1f to Color.Transparent,
                center = origin, radius = (radius * fraction / .965f).coerceAtLeast(1f),
            )
            drawRect(brush, blendMode = if (toDark) BlendMode.DstOut else BlendMode.DstIn)
            // Keep the live glass shortcut visible even when the old dark disc
            // shrinks towards it, or the reveal starts at an appearance segment.
            if (shortcut != null) {
                drawCircle(Color.Black, shortcut.size.minDimension / 2f, shortcut.center, blendMode = BlendMode.Clear)
            }
        }
    }
}

/** Only the Settings scaffold participates. Never capture a window or persist a frame. */
@Composable
internal fun rememberThemeWipe(
    active: Boolean,
    dark: Boolean,
    shortcutBounds: () -> Rect? = { null },
    save: (Appearance) -> Unit,
): ThemeWipe {
    if (!active) return ThemeWipe(Modifier) { mode, _ -> save(mode) }
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val systemDark = isSystemInDarkTheme()
    val currentDark by rememberUpdatedState(dark)
    var origin by remember { mutableStateOf(Offset.Zero) }
    var frozen by remember { mutableStateOf<FrozenTheme?>(null) }
    var animation by remember { mutableStateOf<Job?>(null) }
    var capture by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }
    val modifier = Modifier.onGloballyPositioned { origin = it.positionInRoot() }.drawWithContent {
        val request = capture
        if (request == null || request.isCompleted) drawContent() else {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
            request.complete(Unit)
        }
        frozen?.run { overlay(shortcutBounds()?.translate(-origin)) }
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
                        withTimeoutOrNull(150) {
                            val request = CompletableDeferred<Unit>()
                            capture = request
                            try {
                                request.await()
                                layer.toImageBitmap()
                            } finally {
                                if (capture === request) capture = null
                            }
                        }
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
        ThemeGlyph(dark, tint)
    }
}

@Composable
internal fun ThemeGlyph(dark: Boolean, tint: Color) {
    val sun by animateFloatAsState(
        if (dark) 1f else 0f,
        spring(dampingRatio = .88f, stiffness = 310f, visibilityThreshold = .001f),
        label = "Sun and moon",
    )
    val outline = remember { Path() }
    val sparkle = remember { Path() }
    Canvas(Modifier.size(26.dp)) {
        val t = sun.coerceIn(0f, 1f)
        // Close the crescent before the rays reach full length. Smoothstep
        // keeps the outline continuous when the direction changes mid-flight.
        val u = (t / .78f).coerceAtMost(1f)
        val disk = u * u * (3f - 2f * u)
        fun morph(from: Float, to: Float) = from + (to - from) * disk
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            // The inner crescent curve bows out to complete the circle. Thickening
            // its stroke beyond the final radius closes the hole in the sun.
            outline.apply {
                reset()
                moveTo(morph(17f, 13.24f), morph(3f, 9.852f))
                cubicTo(morph(24.8f, 14.893f), morph(7.8f, 10.807f),
                    morph(23.2f, 14.893f), morph(18.8f, 13.193f),
                    morph(14.8f, 13.24f), morph(21.1f, 14.148f))
                cubicTo(morph(10.2f, 11.587f), morph(22.4f, 15.102f),
                    morph(5.1f, 9.52f), morph(20.3f, 13.909f),
                    morph(3f, 9.52f), morph(15.8f, 12f))
                cubicTo(morph(11.1f, 9.52f), morph(18.1f, 10.091f),
                    morph(18.4f, 11.587f), morph(12.4f, 8.898f),
                    morph(17f, 13.24f), morph(3f, 9.852f))
                close()
            }
            drawPath(outline, tint, style = Stroke(1.9f + 3.22f * (1f - (1f - disk) * (1f - disk)), join = StrokeJoin.Round))

            // Each star rounds into a capsule matching one of the eight rays.
            fun starToRay(x: Float, y: Float, radius: Float, target: Offset, angle: Float) {
                fun mix(from: Float, to: Float) = from + (to - from) * t
                val origin = Offset(mix(x, target.x), mix(y, target.y))
                val r = mix(radius, .923f)
                val h = 1.154f * t
                val bend = r * morph(.13333f, .552285f)
                val shoulder = r * morph(.46667f, 1f)
                sparkle.apply {
                    reset()
                    moveTo(0f, -h - r)
                    cubicTo(bend, -h - shoulder, shoulder, -h - bend, r, -h)
                    lineTo(r, h)
                    cubicTo(shoulder, h + bend, bend, h + shoulder, 0f, h + r)
                    cubicTo(-bend, h + shoulder, -shoulder, h + bend, -r, h)
                    lineTo(-r, -h)
                    cubicTo(-shoulder, -h - bend, -bend, -h - shoulder, 0f, -h - r)
                    close()
                }
                translate(origin.x, origin.y) {
                    rotate(angle * t, Offset.Zero) { drawPath(sparkle, tint) }
                }
            }
            starToRay(5f, 5f, 2.5f, Offset(5.636f, 5.636f), -45f)
            starToRay(10.2f, 8.4f, 1.8f, Offset(12f, 3f), 0f)

            val growth = ((t - .18f) / .82f).coerceIn(0f, 1f)
            if (growth > 0f) {
                repeat(6) { i ->
                    rotate(45f * (i + 1) - 18f * (1f - growth), Offset(12f, 12f)) {
                        drawLine(tint, Offset(12f, 3f + 1.154f * growth),
                            Offset(12f, 3f - 1.154f * growth), 1.846f * growth, StrokeCap.Round)
                    }
                }
            }
        }
    }
}
