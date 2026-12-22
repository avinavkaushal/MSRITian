package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.portal.PillStage
import kotlinx.coroutines.delay
import kotlin.math.*

// Extra dark-mode tint over navigation glass. 0f leaves the glass clear, 1f is opaque.
private const val SyncPillTintAlpha = 0.2f

@Composable
internal fun SyncPill(
    stage: PillStage?,
    backdrop: GraphicsLayer?,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    val motion = ValueAnimator.areAnimatorsEnabled()
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(stage) {
        if (stage == PillStage.UPDATED) {
            delay(900)
            done()
        }
    }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 12.dp, vertical = 76.dp),
        contentAlignment = Alignment.TopCenter) {
        val visible = remember { MutableTransitionState(false) }
        visible.targetState = stage != null
        val last = remember { mutableStateOf<PillStage?>(null) }
        SideEffect { if (stage != null) last.value = stage }
        AnimatedVisibility(
            visibleState = visible,
            enter = if (motion) scaleIn(spring(.76f, 420f), .85f) + fadeIn() +
                slideInVertically(spring(.76f, 420f)) { -it / 3 } else EnterTransition.None,
            exit = if (motion) scaleOut(tween(180), .85f) + fadeOut(tween(180)) +
                slideOutVertically(tween(180)) { -it / 3 } else ExitTransition.None,
        ) {
            val shown = stage ?: last.value ?: return@AnimatedVisibility
            PillSurface(shown, backdrop, motion, onCancel)
        }
    }
}

@Composable
internal fun PillSurface(stage: PillStage, backdrop: GraphicsLayer?, motion: Boolean, onCancel: () -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val foreground = if (dark) Color.White else Color.Black
    val tint = if (dark) Color(0xFF09090C).copy(alpha = SyncPillTintAlpha) else Color.Transparent
    val success = stage == PillStage.UPDATED
    val label = stringResource(stage.label)
    val cancel = stringResource(R.string.cancel_floating_sync)
    val phase = if (motion && !success) {
        rememberInfiniteTransition(label = "sync").animateFloat(
            0f, (2 * PI).toFloat(), infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "orbit",
        )
    } else remember { mutableFloatStateOf(0f) }
    val cluster = remember { Animatable(0f) }
    var previous by remember { mutableStateOf(stage) }
    LaunchedEffect(stage, motion) {
        val changed = stage != previous
        previous = stage
        if (changed && motion && !success) {
            cluster.animateTo(1f, tween(150))
            cluster.animateTo(0f, tween(350, easing = LinearOutSlowInEasing))
        } else cluster.snapTo(0f)
    }
    val check = animateFloatAsState(if (success) 1f else 0f, if (motion) tween(400, easing = LinearEasing) else snap(), label = "check")
    val rim = remember { Brush.verticalGradient(listOf(Color.White.copy(.33f), Color.White.copy(.08f))) }
    val glass = Modifier.shadow(if (dark) 9.dp else 5.dp, CircleShape).border(1.dp, rim, CircleShape)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f, fill = false).then(glass).clearAndSetSemantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = label
        }) {
            NavigationGlass(backdrop, dark = dark)
            // Match the dock's 54 dp tab plus its two 5 dp insets.
            Row(Modifier.background(tint).heightIn(min = 64.dp)
                .padding(horizontal = 21.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SyncDots(phase, cluster.asState(), check, foreground)
                if (motion) {
                    val density = LocalDensity.current.density
                    val effects = remember(density) {
                        List(9) { i -> if (i == 0) null else BlurEffect(i * density * .5f, i * density * .5f) }
                    }
                    AnimatedContent(label, transitionSpec = {
                        (fadeIn(tween(180, 70)) togetherWith fadeOut(tween(150)))
                            .using(SizeTransform { _, _ -> spring(.88f, 370f) })
                    }, label = "status") { message ->
                        val blur = transition.animateFloat({ tween(200) }, label = "blur") {
                            if (it == EnterExitState.Visible) 0f else 8f
                        }
                        StatusText(message, foreground, Modifier.graphicsLayer {
                            renderEffect = effects[blur.value.roundToInt().coerceIn(0, 8)]
                            alpha = if (success) 1f else .84f + .16f * cos(phase.value)
                        })
                    }
                } else StatusText(label, foreground, Modifier)
            }
        }
        if (!success && stage != PillStage.SAVING) {
            Box(Modifier.size(64.dp).then(glass)
                .clickable(role = Role.Button, onClick = onCancel)
                .semantics { contentDescription = cancel },
                contentAlignment = Alignment.Center) {
                NavigationGlass(backdrop, dark = dark)
                val glow = remember(foreground) { dotGlow(foreground) }
                Canvas(Modifier.fillMaxSize().background(tint)) {
                    val r = 5.dp.toPx()
                    val stroke = 2.2.dp.toPx()
                    drawCircle(foreground, 13.5.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                    val halo = (if (dark) .44f else .25f) * (.88f + .12f * cos(phase.value))
                    for (sign in -1..1 step 2) {
                        val y = r * sign
                        val delta = Offset(r, y)
                        for (step in -2..2) {
                            val point = center + delta * (step * .5f)
                            translate(point.x, point.y) {
                                scale(if (dark) 9.25.dp.toPx() else 6.dp.toPx(), pivot = Offset.Zero) {
                                    drawCircle(glow, 1f, Offset.Zero, alpha = halo)
                                }
                            }
                        }
                        drawLine(foreground, center - delta, center + delta, stroke, StrokeCap.Round)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusText(message: String, foreground: Color, modifier: Modifier) {
    Text(message, modifier, color = foreground, style = MaterialTheme.typography.titleMedium,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

private fun dotGlow(color: Color) = Brush.radialGradient(
    0f to color.copy(.88f),
    .25f to color.copy(.46f),
    .55f to color.copy(.13f),
    1f to color.copy(0f),
    center = Offset.Zero, radius = 1f,
)

@Composable
private fun SyncDots(phase: State<Float>, cluster: State<Float>, check: State<Float>, foreground: Color) {
    val checkGlow = remember { dotGlow(Color.White) }
    val glow = remember(foreground) { if (foreground == Color.White) checkGlow else dotGlow(foreground) }
    val glowScale = if (foreground == Color.Black) 2.2f else 4f
    val glowAlpha = if (foreground == Color.Black) .62f else 1f
    Canvas(Modifier.size(30.dp)) {
        val t = phase.value
        val progress = check.value
        val collapse = (progress / .42f).coerceAtMost(1f)
        // Leave one of the six positions empty. Each dot grows into the
        // clockwise leading edge, then fades along the longer trailing arc.
        val compact = cluster.value
        val orbit = size.minDimension * .31f * (1f - .62f * compact) * (1f - collapse)
        if (collapse < 1f) for (i in 0 until 6) {
            val spacing = (PI / 3).toFloat()
            val angle = i * spacing - t
            val age = (4f * t / spacing + 6f - i) % 6f
            if (age >= 5f) continue
            val strength = if (age < 1f) sin(age * PI.toFloat() / 2f) else (5f - age) / 4f
            val opacity = (strength * 1.6f).coerceAtMost(1f)
            val point = center + Offset(cos(angle), sin(angle)) * orbit
            val radius = (1.35f + 1.45f * strength + .6f * compact) * density * (1f - collapse)
            translate(point.x, point.y) {
                scale(radius * glowScale, pivot = Offset.Zero) {
                    drawCircle(glow, 1f, Offset.Zero, alpha = glowAlpha * strength * strength)
                }
            }
            drawCircle(foreground, radius, point, alpha = opacity)
        }
        if (progress > .2f) {
            val pop = ((progress - .2f) / .52f).coerceIn(0f, 1f)
            val overshoot = pop - 1f
            val radius = 12.5.dp.toPx() * (1f + overshoot * overshoot * (2.4f * overshoot + 1.4f))
            translate(center.x, center.y) {
                scale(20.dp.toPx(), pivot = Offset.Zero) {
                    drawCircle(checkGlow, 1f, Offset.Zero, alpha = .24f + .4f * (1f - pop))
                }
            }
            drawCircle(foreground, radius, center)
            // Trace the two legs at the same speed, with a rounded join.
            val trace = ((progress - .47f) / .53f).coerceIn(0f, 1f)
            if (trace > 0f) {
                val start = center + Offset(-.47f, -.01f) * radius
                val bend = center + Offset(-.13f, .33f) * radius
                val end = center + Offset(.49f, -.34f) * radius
                val ink = if (foreground == Color.Black) Color.White else Color(0xFF131416)
                val stroke = 2.65.dp.toPx()
                drawLine(ink, start, start + (bend - start) * (trace / .35f).coerceAtMost(1f),
                    stroke, StrokeCap.Round)
                if (trace > .35f) {
                    drawLine(ink, bend, bend + (end - bend) * ((trace - .35f) / .65f),
                        stroke, StrokeCap.Round)
                }
            }
        }
    }
}
