package dev.msritian.ui

import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.msritian.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Jakarta = FontFamily(listOf(400, 500, 600, 700).map { weight ->
    Font(R.font.plus_jakarta_sans, FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
})

internal val LocalPortalGlass = staticCompositionLocalOf { false }

@Composable
internal fun PortalFormCanvas(fresh: Boolean, busy: Boolean, content: @Composable () -> Unit) {
    if (!fresh) {
        content()
        return
    }
    val type = MsritianTheme.typography
    val portalType = remember(type) {
        type.copy(
            title1 = type.title1.copy(fontFamily = Jakarta),
            body = type.body.copy(fontFamily = Jakarta),
            bodySecondary = type.bodySecondary.copy(fontFamily = Jakarta),
            caption = type.caption.copy(fontFamily = Jakarta),
            captionMedium = type.captionMedium.copy(fontFamily = Jakarta),
            action = type.action.copy(fontFamily = Jakarta),
        )
    }
    Box(Modifier.fillMaxSize().background(MsritianTheme.colors.background)) {
        PortalGradient(busy)
        CompositionLocalProvider(LocalMsritianTypography provides portalType, LocalPortalGlass provides true) {
            content()
        }
    }
}

@Composable
private fun PortalGradient(busy: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val syncing by rememberUpdatedState(busy)
    var p by remember { mutableFloatStateOf(.18f) }
    var q by remember { mutableFloatStateOf(.64f) }
    LaunchedEffect(lifecycle) {
        val duration = coroutineContext[MotionDurationScale]
        var a = 0.88
        var b = 0.28
        var speed = 0.0
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { duration?.scaleFactor ?: 1f }.collectLatest { scale ->
                if (scale <= 0f) return@collectLatest
                var last = withFrameNanos { it }
                while (true) {
                    // Leave an idle interval between draws. At 60 Hz this targets 30 fps
                    // for the slow wash, independent of input and spring animations.
                    delay(24)
                    val now = withFrameNanos { it }
                    val dt = (now - last).coerceAtMost(64_000_000L) / 1e9 / scale
                    last = now
                    // Integrate speed so a busy-state change never resets the gradient.
                    speed += ((if (syncing) 1.0 else 0.0) - speed) * (1 - kotlin.math.exp(-3 * dt))
                    a += PI * dt * (1 + 2.5 * speed) / 7
                    b += PI * dt * (1 + 8.0 / 3 * speed) / 11
                    p = (.5 - .5 * cos(a)).toFloat()
                    q = (.5 + .5 * sin(b)).toFloat()
                }
            }
        }
    }
    val colors = MsritianTheme.colors
    // The only content under the glass is a smooth wash. Soften it once at
    // quarter resolution, then composite both cards without recapturing the form.
    val hardware = LocalView.current.isHardwareAccelerated
    val reduction = if (hardware) 4 else 1
    val soft = if (hardware && Build.VERSION.SDK_INT >= 31) Modifier.blur(2.dp) else Modifier
    Box(Modifier.fillMaxSize().layout { measurable, constraints ->
        val w = (constraints.maxWidth + reduction - 1) / reduction
        val h = (constraints.maxHeight + reduction - 1) / reduction
        val wash = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
        layout(constraints.maxWidth, constraints.maxHeight) {
            wash.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = reduction.toFloat()
                scaleY = reduction.toFloat()
                compositingStrategy = CompositingStrategy.Offscreen
            }
        }
    }.then(soft).drawWithCache {
        val span = size.width.coerceAtMost(480.dp.toPx() / reduction)
        val left = (size.width - span) / 2
        val dark = colors.isDark
        fun glow(color: Color, radius: Float) = Brush.radialGradient(
            listOf(color, color.copy(alpha = 0f)), Offset.Zero, span * radius,
        )
        val blue = glow(if (dark) Color(0xFF1854CE) else Color(0xFFA3BBEB), .98f)
        val violet = glow(if (dark) Color(0xFF5241D9) else Color(0xFFBAB3F0), .77f)
        val cyan = glow(if (dark) Color(0xFF0B96BC) else Color(0xFF91D0E1), .68f)
        val fade = Brush.verticalGradient(
            listOf(colors.background.copy(alpha = if (dark) .21f else 0f), colors.background),
            startY = span * .09f, endY = span * 1.47f,
        )
        onDrawBehind {
            drawRect(if (dark) Color(0xFF061637) else Color(0xFFEAF1FC))
            fun spot(brush: Brush, x: Float, y: Float) {
                val center = Offset(left + span * x, span * y)
                translate(center.x, center.y) { drawRect(brush, topLeft = -center) }
            }
            spot(blue, .35f + q * .3f, .34f)
            spot(violet, 1f - q * .28f, p * .39f)
            spot(cyan, .01f + p * .38f, .18f + q * .26f)
            drawRect(fade)
        }
    })
}

@Composable
internal fun PortalCard(content: @Composable () -> Unit) {
    val colors = MsritianTheme.colors
    val shape = RoundedCornerShape(20.dp)
    if (!LocalPortalGlass.current) {
        Surface(shape = shape, color = colors.surface) { Column(Modifier.fillMaxWidth()) { content() } }
        return
    }
    val tint = if (colors.isDark) Color(0x3826344C) else Color(0x78FFFFFF)
    val rim = if (colors.isDark) Color(0x52FFFFFF) else Color.White
    val edge = Brush.verticalGradient(listOf(rim, rim.copy(alpha = .06f), rim.copy(alpha = .12f)))
    Column(
        Modifier.fillMaxWidth()
            .animateContentSize(spring(.86f, 480f))
            .clip(shape)
            .background(tint)
            .border(1.dp, edge, shape),
    ) { content() }
}

internal fun portalSecondary(dark: Boolean) = if (dark) Color(0xFFF1F5FF) else Color(0xFF384968)

// Match the resting tint even when the keyboard moves the button over cyan.
internal fun portalDisabledFill(dark: Boolean) = if (dark) Color(0xFF111316) else Color(0xFFE3E5EC)
internal fun portalDisabledInk(dark: Boolean) = if (dark) Color(0xFFB1B5C3) else Color(0xFF4D5569)
