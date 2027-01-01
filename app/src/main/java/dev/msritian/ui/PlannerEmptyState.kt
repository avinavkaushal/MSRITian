package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
private val EmptyFadeEase = CubicBezierEasing(.32f, .72f, 0f, 1f)
internal val LocalPlannerPageCoordinates = staticCompositionLocalOf<(() -> LayoutCoordinates?)?> { null }

internal class PlannerEmptyMotion {
    private val shown = mutableSetOf<String>()
    var agendaTop by mutableStateOf<Pair<Dp, Dp>?>(null)

    fun hasPlayed(key: String) = key in shown
    fun markPlayed(key: String) { shown.add(key) }
    fun hasPlayed(view: PlannerView) = hasPlayed(view.name)
    fun markPlayed(view: PlannerView) = markPlayed(view.name)
}

internal class VectorDrawIn(private val inkState: State<Float>, private val copyState: State<Float>) {
    val ink get() = inkState.value
    val copy get() = copyState.value
}

@Composable
internal fun rememberVectorDrawIn(
    key: String,
    motion: PlannerEmptyMotion,
    animateCopy: Boolean = true,
    ready: Boolean = true,
): VectorDrawIn {
    val animate = remember(key, motion) { ValueAnimator.areAnimatorsEnabled() && !motion.hasPlayed(key) }
    val ink = remember(key, motion) { Animatable(if (animate) 0f else 1f) }
    val copy = remember(key, motion) { Animatable(if (animate && animateCopy) 0f else 1f) }
    LaunchedEffect(key, motion, ready) {
        if (!ready) return@LaunchedEffect
        motion.markPlayed(key)
        if (animate) {
            ink.animateTo(1f, tween(DrawDuration, easing = InkEaseOut))
            if (animateCopy) copy.animateTo(1f, tween(170, easing = InkEaseOut))
        }
    }
    return remember(ink, copy) { VectorDrawIn(ink.asState(), copy.asState()) }
}

private val EmptyArtAccentSource = Color(0xFF4A74E0)
private val EmptyArtStrokeSource = Color(0xFFD6D6DB)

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
    val resource = when (view) {
        PlannerView.AGENDA -> R.drawable.empty_todo
        PlannerView.WEEK -> R.drawable.empty_week
        PlannerView.ARCHIVE -> R.drawable.empty_archive
    }
    EmptyStateGroup(
        resource = resource,
        title = emptyTitles.getValue(view),
        subtitle = emptySubtitles[view],
        motionKey = view.name,
        bottomClearance = bottomClearance,
        motion = motion,
        testTag = "planner_empty_${view.name.lowercase()}",
        artTestTag = "planner_empty_art",
        budgetTitles = emptyTitles.values,
        budgetSubtitles = emptySubtitles.values,
        recordAgendaTop = view == PlannerView.AGENDA,
    )
}

@Composable
internal fun EmptyStateGroup(
    resource: Int,
    title: String,
    subtitle: String?,
    motionKey: String,
    bottomClearance: Dp,
    motion: PlannerEmptyMotion,
    testTag: String,
    artTestTag: String = "planner_empty_art",
    budgetTitles: Collection<String> = listOf(title),
    budgetSubtitles: Collection<String> = listOfNotNull(subtitle),
    recordAgendaTop: Boolean = false,
    centeredSpace: Dp? = null,
    centerBelow: Dp? = null,
    artAspectRatio: Float = 1f,
    animateCopy: Boolean = true,
    actions: @Composable (() -> Unit)? = null,
) {
    val colors = MsritianTheme.colors
    val typography = MsritianTheme.typography
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val pageCoordinates = LocalPlannerPageCoordinates.current
    val textMeasurer = rememberTextMeasurer()
    var top by remember(motionKey, window, density) { mutableStateOf<Float?>(null) }
    val ready = centeredSpace != null || top != null
    val drawIn = rememberVectorDrawIn(motionKey, motion, animateCopy = animateCopy, ready = ready)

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
                if (recordAgendaTop) motion.agendaTop = viewport to with(density) { y.toDp() }
            }
        },
        contentAlignment = Alignment.TopCenter,
    ) {
        val space = with(density) { Constraints(maxWidth = maxWidth.roundToPx()) }
        val titleHeight = budgetTitles.maxOf {
            textMeasurer.measure(it, typography.headline, constraints = space).size.height
        }
        val supportHeight = budgetSubtitles.maxOfOrNull {
            textMeasurer.measure(it, typography.bodySecondary, constraints = space).size.height
        } ?: 0
        val copyHeight = with(density) { (titleHeight + supportHeight).toDp() } + 13.dp
        val viewportEnd = viewport - bottomClearance
        // Use the same window-relative centre and copy budget for all empty states.
        val start = centerBelow ?: (268.dp + 48.dp * (density.fontScale - 1f).coerceAtLeast(0f))
        val center = (viewportEnd + start) / 2f
        val agendaTop = motion.agendaTop?.takeIf { it.first == viewport }?.second ?: 0.dp
        val artSize = if (centeredSpace != null) {
            (centeredSpace - copyHeight - 5.dp).coerceIn(32.dp, 96.dp)
        } else {
            minOf((viewportEnd - center) * 2f - copyHeight - 24.dp, viewportEnd - agendaTop - copyHeight)
                .coerceIn(32.dp, 96.dp)
        }
        val groupTop = maxOf(agendaTop, center - (artSize + copyHeight) / 2f)
        val contentTop = top?.let { with(density) { it.toDp() } } ?: groupTop
        val leading = if (centeredSpace != null) 0.dp else (groupTop - contentTop).coerceAtLeast(0.dp)
        Column(
            // Keep the first unmeasured pass invisible so it never flashes at leading = 0.dp.
            Modifier.fillMaxWidth().padding(top = leading).graphicsLayer { alpha = if (ready) 1f else 0f }.testTag(testTag),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VectorStrokeArt(
                resource = resource,
                width = artSize * artAspectRatio,
                height = artSize,
                progress = { drawIn.ink },
                modifier = Modifier.testTag(artTestTag),
            )
            Column(
                Modifier.fillMaxWidth().padding(top = 8.dp).graphicsLayer { alpha = drawIn.copy },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(title, Modifier.semantics { heading() }, color = colors.textPrimary,
                    style = typography.headline, textAlign = TextAlign.Center)
                subtitle?.let { text ->
                    Text(text, color = colors.textSecondary, style = typography.bodySecondary, textAlign = TextAlign.Center)
                }
                actions?.invoke()
            }
        }
    }
}

@Composable
internal fun VectorStrokeArt(
    resource: Int,
    width: Dp,
    height: Dp,
    progress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colors = MsritianTheme.colors
    val artwork = ImageVector.vectorResource(resource)
    val paths = remember(artwork) { emptyArtStrokes(artwork.root) }
    val length = remember(paths) { paths.sumOf { it.length.toDouble() }.toFloat() }

    Canvas(modifier.size(width, height)) {
        var distance = length * progress()
        scale(this.size.width / artwork.viewportWidth, this.size.height / artwork.viewportHeight, pivot = Offset.Zero) {
            for (stroke in paths) {
                if (distance <= 0f) break
                val visible = stroke.reveal(distance)
                val color = when (stroke.color) {
                    EmptyArtStrokeSource -> colors.emptyArtStroke
                    EmptyArtAccentSource -> colors.accentText
                    Color(0xFF3A3A3C) -> colors.divider
                    Color(0xFF48484A) -> colors.textSecondary
                    Color(0xFF636366) -> colors.muted
                    else -> stroke.color
                }
                rotate(stroke.rotation, stroke.pivot) {
                    stroke.fill?.let { source ->
                        val fill = when (source) {
                            Color(0xFF1C1C1E) -> colors.surface
                            Color(0xFF2C2C2E) -> colors.surfaceElevated
                            else -> colors.background
                        }
                        drawPath(stroke.path, fill, alpha = (distance / stroke.length).coerceIn(0f, 1f))
                    }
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
    val fill = (vectorPath.fill as? SolidColor)?.value
    val path = PathParser().addPathNodes(vectorPath.pathData).toPath()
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
    val color = MsritianTheme.colors.accentText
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
    Text(text, modifier, color = MsritianTheme.colors.accentText, fontFamily = Handwriting,
        fontSize = 18.sp, lineHeight = 20.sp, textAlign = alignment)
}

@Composable
internal fun PlannerAddWithHint(content: @Composable (Modifier) -> Unit) {
    val color = MsritianTheme.colors.accentText
    var target by remember { mutableStateOf<Rect?>(null) }
    var arrowOrigin by remember { mutableStateOf<Offset?>(null) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ready = target != null && arrowOrigin != null
    val hintAlpha by animateFloatAsState(
        targetValue = if (ready) 1f else 0f,
        animationSpec = if (ValueAnimator.areAnimatorsEnabled()) tween(180, easing = EmptyFadeEase) else snap(),
        label = "addHintAlpha",
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        HandwrittenHint("start here", Modifier.weight(1f, fill = false).widthIn(max = 76.dp)
            .graphicsLayer { alpha = hintAlpha })
        Canvas(Modifier.size(35.dp, 32.dp).onGloballyPositioned { arrowOrigin = it.positionInRoot() }
            .graphicsLayer { alpha = hintAlpha }) {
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

@Composable
internal fun BelowAddHint(label: String, target: Rect?, modifier: Modifier = Modifier) {
    val color = MsritianTheme.colors.accentText
    var arrowOrigin by remember { mutableStateOf<Offset?>(null) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ready = target != null && arrowOrigin != null
    val hintAlpha by animateFloatAsState(
        targetValue = if (ready) 1f else 0f,
        animationSpec = if (ValueAnimator.areAnimatorsEnabled()) tween(180, easing = EmptyFadeEase) else snap(),
        label = "belowAddHintAlpha",
    )
    Row(
        modifier.fillMaxWidth().padding(horizontal = 10.dp).graphicsLayer { alpha = hintAlpha },
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.Bottom,
    ) {
        HandwrittenHint(label, Modifier.padding(bottom = 2.dp, end = 2.dp), TextAlign.End)
        Canvas(Modifier.size(44.dp, 30.dp).onGloballyPositioned { arrowOrigin = it.positionInRoot() }) {
            val rect = target ?: return@Canvas
            val origin = arrowOrigin ?: return@Canvas
            val inset = 3.dp.toPx()
            val end = Offset(
                (rect.center.x - origin.x).coerceIn(inset, size.width - inset),
                inset,
            )
            val start = Offset(if (rtl) size.width - inset else inset, size.height - 8.dp.toPx())
            curvedArrow(color, start, end, 6.dp.toPx())
        }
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
