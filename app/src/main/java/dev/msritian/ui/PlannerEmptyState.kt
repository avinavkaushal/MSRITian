package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.msritian.R
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private const val DrawDuration = 700
private val Handwriting = FontFamily(Font(R.font.caveat))
private val InkEaseOut = CubicBezierEasing(.21f, .71f, .24f, 1f)
internal val LocalPlannerPageCoordinates = staticCompositionLocalOf<(() -> LayoutCoordinates?)?> { null }

internal class PlannerEmptyMotion {
    private val shown = mutableSetOf<PlannerView>()
    var agendaTop by mutableStateOf<Pair<Dp, Dp>?>(null)

    fun hasPlayed(view: PlannerView) = view in shown
    fun markPlayed(view: PlannerView) { shown.add(view) }
}

private val emptyTitles = mapOf(
    PlannerView.AGENDA to "Your agenda is clear",
    PlannerView.WEEK to "Nothing scheduled this week",
    PlannerView.ARCHIVE to "No archived items",
)
private val emptySubtitles = mapOf(
    PlannerView.WEEK to "Free week. Chai?",
    PlannerView.ARCHIVE to "Completed tasks appear here",
)

@Composable
internal fun PlannerEmptyState(view: PlannerView, bottomClearance: Dp, motion: PlannerEmptyMotion) {
    val colors = MsritianTheme.colors
    val typography = MsritianTheme.typography
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val pageCoordinates = LocalPlannerPageCoordinates.current
    val textMeasurer = rememberTextMeasurer()
    var top by remember(view, window, density) { mutableStateOf<Float?>(null) }
    val animate = remember(view, motion) { ValueAnimator.areAnimatorsEnabled() && !motion.hasPlayed(view) }
    val ink = remember(view, motion) { Animatable(if (animate) 0f else 1f) }
    val copy = remember(view, motion) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(view, motion) {
        motion.markPlayed(view)
        if (animate) {
            ink.animateTo(1f, tween(DrawDuration, easing = InkEaseOut))
            copy.animateTo(1f, tween(170, easing = InkEaseOut))
        }
    }

    val viewport = with(density) { window.height.toDp() }
    BoxWithConstraints(
        Modifier.fillMaxWidth().onGloballyPositioned {
            if (top == null) {
                // Measure within the page so Archive's opening scale does not change the anchor.
                val y = if (pageCoordinates == null) it.positionInRoot().y else {
                    val page = pageCoordinates()?.takeIf { coordinates -> coordinates.isAttached }
                        ?: return@onGloballyPositioned
                    page.localPositionOf(it, Offset.Zero).y
                }
                top = y
                if (view == PlannerView.AGENDA) motion.agendaTop = viewport to with(density) { y.toDp() }
            }
        },
        contentAlignment = Alignment.TopCenter,
    ) {
        val space = with(density) { Constraints(maxWidth = maxWidth.roundToPx()) }
        val titleHeight = emptyTitles.values.maxOf {
            textMeasurer.measure(it, typography.headline, constraints = space).size.height
        }
        val supportHeight = emptySubtitles.values.maxOf {
            textMeasurer.measure(it, typography.bodySecondary, constraints = space).size.height
        }
        val copyHeight = with(density) { (titleHeight + supportHeight).toDp() } + 13.dp
        val viewportEnd = viewport - bottomClearance
        // Use the same window-relative centre and copy budget for all three views.
        val center = (viewportEnd + (268.dp + 48.dp * (density.fontScale - 1f).coerceAtLeast(0f))) / 2f
        val agendaTop = motion.agendaTop?.takeIf { it.first == viewport }?.second ?: 0.dp
        val artSize = minOf((viewportEnd - center) * 2f - copyHeight - 24.dp, viewportEnd - agendaTop - copyHeight)
            .coerceIn(32.dp, 96.dp)
        val groupTop = maxOf(agendaTop, center - (artSize + copyHeight) / 2f)
        val contentTop = top?.let { with(density) { it.toDp() } } ?: groupTop
        val leading = (groupTop - contentTop).coerceAtLeast(0.dp)
        Column(
            Modifier.fillMaxWidth().padding(top = leading).testTag("planner_empty_${view.name.lowercase()}"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PlannerEmptyArt(view, artSize) { ink.value }
            Column(
                Modifier.fillMaxWidth().padding(top = 8.dp).graphicsLayer { alpha = copy.value },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(emptyTitles.getValue(view), Modifier.semantics { heading() }, color = colors.textPrimary,
                    style = typography.headline, textAlign = TextAlign.Center)
                emptySubtitles[view]?.let { subtitle ->
                    Text(subtitle, color = colors.textSecondary, style = typography.bodySecondary, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun PlannerEmptyArt(view: PlannerView, size: Dp, progress: () -> Float) {
    val resource = when (view) {
        PlannerView.AGENDA -> R.drawable.empty_todo
        PlannerView.WEEK -> R.drawable.empty_week
        PlannerView.ARCHIVE -> R.drawable.empty_archive
    }
    val colors = MsritianTheme.colors
    val artwork = ImageVector.vectorResource(resource)
    val paths = remember(artwork) { emptyArtStrokes(artwork.root) }
    val length = remember(paths) { paths.sumOf { it.length.toDouble() }.toFloat() }

    if (colors.isDark && progress() >= 1f) {
        Image(painterResource(resource), contentDescription = null, Modifier.size(size).testTag("planner_empty_art"))
        return
    }
    Canvas(Modifier.size(size).testTag("planner_empty_art")) {
        var distance = length * progress()
        scale(this.size.width / artwork.viewportWidth, this.size.height / artwork.viewportHeight, pivot = Offset.Zero) {
            for (stroke in paths) {
                if (distance <= 0f) break
                val visible = stroke.reveal(distance)
                val color = when {
                    colors.isDark -> stroke.color
                    stroke.color == Color(0xFF4A74E0) -> colors.action
                    else -> colors.textSecondary
                }
                rotate(stroke.rotation, stroke.pivot) {
                    drawPath(visible, color, style = Stroke(stroke.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                distance -= stroke.length
            }
        }
    }
}

private class EmptyArtStroke(
    vectorPath: VectorPath,
    val rotation: Float,
    val pivot: Offset,
) {
    private val path = PathParser().addPathNodes(vectorPath.pathData).toPath()
    private val measure = android.graphics.PathMeasure(path.asAndroidPath(), false)
    val color = (vectorPath.stroke as SolidColor).value
    val width = vectorPath.strokeLineWidth
    val length = run {
        var total = 0f
        do { total += measure.length } while (measure.nextContour())
        total
    }

    fun reveal(distance: Float): Path {
        if (distance >= length) return path
        var remaining = distance
        val result = Path()
        measure.setPath(path.asAndroidPath(), false)
        do {
            val contour = measure.length
            measure.getSegment(0f, minOf(remaining, contour), result.asAndroidPath(), true)
            remaining -= contour
        } while (remaining > 0 && measure.nextContour())
        return result
    }
}

private fun emptyArtStrokes(group: VectorGroup): List<EmptyArtStroke> = buildList {
    for (node in group) {
        when (node) {
            is VectorGroup -> addAll(emptyArtStrokes(node))
            is VectorPath -> add(EmptyArtStroke(node, group.rotation, Offset(group.pivotX, group.pivotY)))
        }
    }
}

@Composable
internal fun AgendaCardRow(
    checkbox: @Composable BoxScope.() -> Unit,
    summary: @Composable RowScope.() -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center, content = checkbox)
        summary()
    }
}

@Composable
internal fun PlannerExampleCard() {
    val colors = MsritianTheme.colors
    val shape = MsritianTheme.shapes.card
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GroupedCard(
            Modifier.testTag("planner_example").drawWithCache {
                val rim = 1.dp.toPx()
                val outline = shape.createOutline(Size(size.width - rim, size.height - rim), layoutDirection, this)
                val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
                onDrawWithContent {
                    drawContent()
                    translate(rim / 2f, rim / 2f) {
                        drawOutline(outline, colors.textSecondary.copy(alpha = .65f), style = Stroke(rim, pathEffect = dash))
                    }
                }
            },
            containerColor = Color.Transparent,
            border = null,
        ) {
            AgendaCardRow(checkbox = {
                Canvas(Modifier.size(23.dp)) {
                    drawCircle(colors.textSecondary, radius = size.minDimension / 2f - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                }
            }) {
                val typography = MsritianTheme.typography
                val textMeasurer = rememberTextMeasurer()
                val textHeight = with(LocalDensity.current) {
                    (textMeasurer.measure("Your first to-do", typography.headline).size.height +
                        textMeasurer.measure("To-do", typography.captionMedium).size.height).toDp() + 3.dp
                }
                Box(Modifier.weight(1f).heightIn(min = textHeight), contentAlignment = Alignment.CenterStart) {
                    Text("Your first to-do", color = colors.textSecondary, style = typography.headline)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SwipeHint("swipe left to edit", right = false, Modifier.weight(1f))
            SwipeHint("swipe right to finish", right = true, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SwipeHint(text: String, right: Boolean, modifier: Modifier) {
    val color = MsritianTheme.colors.action
    Row(modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, if (right) Alignment.End else Alignment.Start)) {
        if (right) HandwrittenHint(text, Modifier.weight(1f, fill = false), TextAlign.End)
        Canvas(Modifier.size(28.dp, 20.dp)) {
            val start = Offset(if (right) 3.dp.toPx() else size.width - 3.dp.toPx(), size.height * .68f)
            val end = Offset(if (right) size.width - 3.dp.toPx() else 3.dp.toPx(), size.height * .48f)
            curvedArrow(color, start, end, 4.dp.toPx())
        }
        if (!right) HandwrittenHint(text, Modifier.weight(1f, fill = false))
    }
}

@Composable
private fun HandwrittenHint(text: String, modifier: Modifier = Modifier, alignment: TextAlign = TextAlign.Start) {
    Text(text, modifier, color = MsritianTheme.colors.action, fontFamily = Handwriting,
        fontSize = 18.sp, lineHeight = 20.sp, textAlign = alignment)
}

@Composable
internal fun PlannerAddWithHint(content: @Composable (Modifier) -> Unit) {
    val color = MsritianTheme.colors.action
    var target by remember { mutableStateOf<Rect?>(null) }
    var arrowOrigin by remember { mutableStateOf<Offset?>(null) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        HandwrittenHint("start here", Modifier.weight(1f, fill = false).widthIn(max = 76.dp))
        Canvas(Modifier.size(35.dp, 32.dp).onGloballyPositioned { arrowOrigin = it.positionInRoot() }) {
            val rect = target ?: return@Canvas
            val origin = arrowOrigin ?: return@Canvas
            val inset = 3.dp.toPx()
            val edge = if (rtl) rect.right else rect.left
            val end = Offset((edge - origin.x + if (rtl) inset else -inset).coerceIn(inset, size.width - inset),
                (rect.center.y - origin.y).coerceIn(inset + 3.dp.toPx(), size.height - inset))
            curvedArrow(color, Offset(if (rtl) size.width - inset else inset, size.height * .74f), end, 6.dp.toPx())
        }
        content(Modifier.onGloballyPositioned { target = it.boundsInRoot() })
    }
}

private fun DrawScope.curvedArrow(color: Color, from: Offset, to: Offset, bend: Float) {
    val dx = to.x - from.x
    val middle = Offset(from.x + dx * .72f, to.y + bend)
    val length = 4.dp.toPx()
    val angle = atan2(to.y - middle.y, to.x - middle.x)
    val shape = Path().apply {
        moveTo(from.x, from.y)
        cubicTo(from.x + dx * .35f, from.y + bend, middle.x, middle.y, to.x, to.y)
        for (side in listOf(-.6f, .6f)) {
            moveTo(to.x, to.y)
            lineTo(to.x - cos(angle + side) * length, to.y - sin(angle + side) * length)
        }
    }
    drawPath(shape, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}
