package dev.msritian.ui

import android.animation.ValueAnimator
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import dev.msritian.R
import dev.msritian.data.*
import dev.msritian.portal.PortalAccount
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.ui.unit.toSize
import kotlin.math.roundToInt

internal enum class QuickTourStep(val title: String, val cue: String, val automatic: Boolean = false) {
    HOME("Home calendar", "Pick a date to see classes and events."),
    ATTENDANCE("Attendance target", "Try a goal to see how many classes you need."),
    MARKS("CIE calculator", "Adjust your CIE target to see the marks needed."),
    GPA("Credits & GPA", "Try an exam score to forecast your grade."),
    RESOURCES("Resources", "Find your syllabus, past papers and your favourites here."),
    ADD("Add a to-do", "Tap + to plan a task."),
    SWIPE("Manage a to-do", "Swipe right to archive or left to edit."),
    ARCHIVE("Archive", "Find completed tasks here."),
    BELL("Planner notifications", "Choose whether to get deadline reminders."),
    PROFILE("Preferences", "Choose your lab batch and attendance target."),
    SYNC("Automatic sync", "Keep your academic data up to date automatically when you open the app."),
    WIDGET("Widgets", "Preview a timetable or to-do widget."),
    CACHE("Downloaded PDF cache", "Manage downloaded PDFs and free up storage whenever you need to."),
}

private val tourAccountId = "0".repeat(32)
private val tourProfile = Profile("portal-$tourAccountId-4", "Example Student", 4)
internal val tourCourse = CourseSnapshot(
    Course("sample", tourProfile.id, "EX101", "Example · Mathematics", CourseType.THEORY,
        present = 17, absent = 3, conducted = 20, reportedPercent = 85.0, equalWeight = true,
        finalCie = 36.0, maxCie = 50.0),
    listOf(
        Assessment("sample", "a", "Project", "Other", Publication.PUBLISHED, 18.0, 25.0),
        Assessment("sample", "b", "Presentation", "Other", Publication.PENDING, maximum = 25.0),
    ),
)

// No profile, course or task from the signed-in student is needed to preview the screens.
internal fun tourDashboard(appearance: Appearance, accent: AccentColor, today: LocalDate): DashboardState {
    val account = PortalAccount(tourAccountId, "EXAMPLE", LocalDate.of(2000, 1, 1))
    val lesson = TimetableEntry("sample-class", tourProfile.id, tourCourse.course.id,
        today.dayOfWeek.value, 540, 595, room = "Room 101")
    return DashboardState(
        profile = tourProfile, profiles = listOf(tourProfile), account = AccountSummary(account.id, account),
        courses = listOf(tourCourse), timetable = listOf(lesson),
        loaded = true, accountLoaded = true, appearance = appearance, accent = accent,
    )
}

internal class TourStage(val step: QuickTourStep) {
    val tool = step == QuickTourStep.WIDGET
    var entering by mutableStateOf(tool || step == QuickTourStep.SYNC || step in QuickTourStep.ATTENDANCE..QuickTourStep.GPA)
    var entry by mutableStateOf<Rect?>(null)
    val tap = Animatable(0f)
    var hideSheet: (suspend () -> Unit)? = null
    var bounds by mutableStateOf<Rect?>(null)
    var viewport by mutableStateOf<Rect?>(null)
    var settled by mutableStateOf(false)
    val motion = Animatable(0f)
    val fade = Animatable(0f)
    var leaving by mutableStateOf(false)
}

internal val LocalSheetGuide = compositionLocalOf<@Composable () -> Unit> { {} }
internal val LocalTour = compositionLocalOf<TourStage?> { null }

internal fun LayoutCoordinates.screenRect() = Rect(positionOnScreen(), size.toSize())

@Composable
internal fun Modifier.tourEntry(step: QuickTourStep): Modifier {
    val stage = LocalTour.current
    if (stage?.step != step || !stage.entering) return this
    return onGloballyPositioned { stage.entry = it.screenRect() }
        .graphicsLayer {
            val press = kotlin.math.sin(stage.tap.value * Math.PI).toFloat()
            val depth = if (step == QuickTourStep.SYNC) .16f else .035f
            scaleX = 1f - depth * press
            scaleY = scaleX
        }
}

@Composable
internal fun Modifier.tourAnchor(step: QuickTourStep): Modifier {
    val stage = LocalTour.current
    if (stage?.step != step) return this
    return onGloballyPositioned { stage.bounds = it.screenRect() }
}

@Composable
internal fun SettleTour(stage: TourStage, scroll: ScrollState) {
    val margin = with(LocalDensity.current) { 92.dp.toPx() }
    val manual = touchExploration() || !ValueAnimator.areAnimatorsEnabled()
    LaunchedEffect(stage, scroll, stage.entering, manual) {
        if (stage.entering) {
            snapshotFlow { stage.entry != null && stage.viewport != null }.first { it }
            val rect = requireNotNull(stage.entry)
            val view = requireNotNull(stage.viewport)
            // Keep the Settings list in place between adjacent tools.
            val delta = when {
                stage.step == QuickTourStep.SYNC -> 0f
                stage.step == QuickTourStep.WIDGET && rect.top >= view.top && rect.bottom <= view.bottom - margin -> 0f
                else -> rect.center.y - view.top - view.height * .38f
            }
            val end = (scroll.value + delta.roundToInt()).coerceIn(0, scroll.maxValue)
            if (manual) scroll.scrollTo(end) else {
                if (scroll.value != end) scroll.animateScrollTo(end, tween(380))
                delay(260)
                stage.tap.animateTo(1f, tween(460))
            }
            stage.entering = false
            return@LaunchedEffect
        }
        if (stage.tool) return@LaunchedEffect
        snapshotFlow { stage.bounds != null && stage.viewport != null }.first { it }
        if (stage.step !in listOf(QuickTourStep.ADD, QuickTourStep.ARCHIVE, QuickTourStep.BELL)) {
            val view = requireNotNull(stage.viewport)
            val rect = requireNotNull(stage.bounds)
            val delta = if (stage.step == QuickTourStep.HOME) {
                (rect.bottom - view.bottom + margin).coerceAtLeast(0f)
            } else rect.center.y - view.top - view.height * .34f
            val end = (scroll.value + delta.roundToInt()).coerceIn(0, scroll.maxValue)
            if (ValueAnimator.areAnimatorsEnabled()) scroll.animateScrollTo(end, tween(420))
            else scroll.scrollTo(end)
        }
        withFrameNanos { }
        withFrameNanos { }
        stage.settled = true
    }
}

@Composable
internal fun touchExploration(): Boolean {
    val manager = LocalContext.current.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    var active by remember { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { active = it }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return active
}

@Composable
internal fun QuickTourCard(
    step: QuickTourStep?,
    onDismiss: () -> Unit,
    onContinue: () -> Unit,
    stage: TourStage? = null,
    backdrop: GraphicsLayer? = null,
) {
    val manual = touchExploration() || !ValueAnimator.areAnimatorsEnabled()
    val advance by rememberUpdatedState(onContinue)
    val ready = stage == null || stage.settled
    LaunchedEffect(stage, ready, manual, stage?.leaving) {
        if (stage == null) return@LaunchedEffect
        if (stage.leaving) {
            if (!manual) stage.fade.animateTo(0f, tween(145))
            stage.hideSheet?.invoke()
            advance()
        } else if (stage.entering) {
            return@LaunchedEffect
        } else if (!ready) {
            // Skip unavailable controls instead of presenting an unanchored cue.
            delay(2500)
            if (!manual && stage.bounds == null) advance()
        } else if (!manual) {
            stage.fade.animateTo(1f, tween(210))
            delay(360)
            when (stage.step) {
                QuickTourStep.ATTENDANCE, QuickTourStep.MARKS, QuickTourStep.GPA -> {
                    stage.motion.animateTo(-1f, tween(820))
                    delay(850)
                    stage.motion.animateTo(1f, tween(1150))
                }
                QuickTourStep.SWIPE -> {
                    for (side in listOf(1f, -1f)) {
                        stage.motion.animateTo(side, tween(600))
                        delay(520)
                        stage.motion.animateTo(0f, androidx.compose.animation.core.spring(.96f, 220f))
                    }
                }
                else -> Unit
            }
            if (stage.step.automatic) {
                delay(2200)
                stage.leaving = true
            }
        }
    }
    val dark = MsritianTheme.colors.isDark
    val ink = MsritianTheme.colors.textPrimary
    val density = LocalDensity.current
    val title = step?.title ?: stringResource(R.string.quick_tour_title)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        CompositionLocalProvider(LocalDensity provides density) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            SideEffect { window?.setDimAmount(0f) }
            var origin by remember { mutableStateOf<Offset?>(null) }
            val entering = stage?.entering == true
            val hole = origin?.let { (if (entering) stage.entry else stage?.bounds)?.translate(-it) }
            val alpha = if (stage == null || manual) 1f else stage.fade.value
            val insets = WindowInsets.safeDrawing
            Layout(
                modifier = Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionOnScreen() }
                    .drawBehind {
                        val path = Path()
                        if ((ready || entering) && hole != null) {
                            val box = hole.inflate(5.dp.toPx())
                            if (box.width <= box.height * 1.15f) path.addOval(box)
                            else path.addRoundRect(RoundRect(box, CornerRadius(16.dp.toPx())))
                        }
                        clipPath(path, ClipOp.Difference) { drawRect(GlassBlack.copy(alpha = .58f)) }
                        if (entering && hole != null) {
                            val t = stage.tap.value
                            val center = if (step == QuickTourStep.SYNC) hole.center else Offset(hole.left + hole.width * .76f, hole.center.y)
                            val opacity = kotlin.math.sin(t * Math.PI).toFloat().coerceIn(0f, 1f)
                            drawCircle(ink.copy(alpha = .26f * opacity), (12 + 26 * t).dp.toPx(), center)
                            drawCircle(ink.copy(alpha = .85f * opacity), 9.dp.toPx(), center)
                        }
                        if (ready && alpha < 1f) clipPath(path) {
                            drawRect(GlassBlack.copy(alpha = .58f * (1f - alpha)))
                        }
                    },
                content = {
                    if (ready) Surface(
                        modifier = Modifier.graphicsLayer { this.alpha = alpha }.testTag("quick_tour_dialog").semantics { paneTitle = title },
                        color = Color.Transparent, contentColor = ink,
                        border = glassActionBorder(),
                        shape = RoundedCornerShape(30.dp), shadowElevation = 5.dp,
                    ) {
                        Box {
                            val liveGlass = backdrop != null && android.os.Build.VERSION.SDK_INT >= 33 &&
                                LocalView.current.isHardwareAccelerated
                            if (liveGlass) NavigationGlass(backdrop, dark, blurRadiusDp = 8f)
                            // Separate sheet windows have no backdrop to blur. Shield their labels.
                            val tint = if (dark) GlassBlack else GlassWhite
                            val opacity = if (liveGlass) .16f else .94f
                            Box(Modifier.matchParentSize().background(tint.copy(alpha = opacity)))
                            Column(Modifier.padding(horizontal = 21.dp, vertical = 10.dp)) {
                                key(step) {
                                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                                        val progress = step?.let { stringResource(R.string.quick_tour_progress, it.ordinal + 1, QuickTourStep.entries.size) }
                                        Text(title, style = MsritianTheme.typography.headline, color = ink,
                                            modifier = Modifier.semantics {
                                                heading()
                                                liveRegion = LiveRegionMode.Polite
                                                progress?.let { stateDescription = it }
                                            })
                                        Text(step?.cue ?: stringResource(R.string.quick_tour_invitation),
                                            style = MsritianTheme.typography.bodySecondary, color = ink)
                                    }
                                }
                                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = tactileClick(onDismiss)) {
                                        Text(stringResource(if (step == null) R.string.quick_tour_not_now else R.string.quick_tour_skip), color = ink)
                                    }
                                    if (manual || step?.automatic != true) TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = tactileClick {
                                        if (stage == null || manual) advance() else stage.leaving = true
                                    }) {
                                        Text(stringResource(when (step) {
                                            null -> R.string.quick_tour_start
                                            QuickTourStep.CACHE -> R.string.quick_tour_done
                                            else -> R.string.quick_tour_next
                                        }), color = ink)
                                    }
                                }
                            }
                        }
                    }
                },
            ) { children, constraints ->
                if (children.isEmpty()) return@Layout layout(constraints.maxWidth, constraints.maxHeight) {}
                val gap = 14.dp.roundToPx()
                val top = insets.getTop(this) + gap
                val bottom = constraints.maxHeight - insets.getBottom(this) - gap
                val width = minOf(360.dp.roundToPx(), constraints.maxWidth - 2 * gap)
                val above = (hole?.top?.roundToInt() ?: top) - gap - top
                val below = bottom - (hole?.bottom?.roundToInt() ?: bottom) - gap
                val space = if (hole == null || !ready) bottom - top else maxOf(above, below)
                val card = children.single().measure(androidx.compose.ui.unit.Constraints(
                    minWidth = width, maxWidth = width, maxHeight = space.coerceAtLeast(1)))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    card.place((constraints.maxWidth - width) / 2, tourCardTop(top, bottom, card.height, hole, gap))
                }
            }
        }
    }
}

internal fun tourCardTop(top: Int, bottom: Int, height: Int, target: Rect?, gap: Int): Int {
    val y = when {
        target == null -> (top + bottom - height) / 2
        target.top - top > bottom - target.bottom -> target.top.roundToInt() - gap - height
        else -> target.bottom.roundToInt() + gap
    }
    return y.coerceIn(top, maxOf(top, bottom - height))
}
