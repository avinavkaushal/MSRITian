package dev.msritian.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.msritian.data.Course
import dev.msritian.data.AttendanceBenchmarkBand
import dev.msritian.data.attendanceBenchmarkBand
import dev.msritian.data.defaultMarksTarget
import dev.msritian.data.isBelowTarget

private const val MIN_CHART_SLOT_DP = 36f
private const val CODE_HORIZONTAL_PADDING_DP = 2f
private const val BAR_COLUMN_GAP_DP = 2f

internal fun tightChartSlotWidthDp(measuredCodeWidthDp: Float, fontScale: Float): Float {
    val scale = fontScale.coerceAtLeast(1f)
    val minSlot = MIN_CHART_SLOT_DP * scale
    val paddedCode = measuredCodeWidthDp.coerceAtLeast(0f) + CODE_HORIZONTAL_PADDING_DP * 2f
    return maxOf(minSlot, paddedCode)
}

internal fun Course.chartValue(marks: Boolean): Double? {
    if (!marks) return shownPercent?.takeIf { it in 0.0..100.0 }
    val max = maxCie?.takeIf { it.isFinite() && it > 0 } ?: return null
    return finalCie?.takeIf { it in 0.0..max }?.let { it / max * 50.0 }
}

internal fun attendanceBand(percent: Double): String = when (attendanceBenchmarkBand(percent)) {
    AttendanceBenchmarkBand.BELOW_75 -> "Below 75%"
    AttendanceBenchmarkBand.BETWEEN_75_85 -> "75% to under 85%"
    AttendanceBenchmarkBand.AT_OR_ABOVE_85 -> "85% or higher"
    null -> "Attendance unavailable"
}

@Composable
internal fun SubjectComparisonChart(courses: List<Course>, marks: Boolean) {
    if (courses.isEmpty()) return
    val colors = MsritianTheme.colors
    val type = MsritianTheme.typography
    val ceiling = if (marks) 50 else 100
    val ticks = if (marks) listOf(50, 40, 30, 20, 10, 0) else listOf(100, 85, 75, 50, 25, 0)
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceAtLeast(1f)
    val height = 180.dp * fontScale
    val axis = 40.dp * fontScale
    val codeStyle = type.micro.tabularFigures()
    val textMeasurer = rememberTextMeasurer()
    val slotWidths = remember(courses, codeStyle, density) {
        courses.associate { course ->
            val textWidthPx = textMeasurer.measure(
                text = course.code,
                style = codeStyle,
                maxLines = 1,
                softWrap = false,
            ).size.width
            val textWidthDp = with(density) { textWidthPx.toDp().value }
            course.id to tightChartSlotWidthDp(textWidthDp, fontScale).dp
        }
    }
    val scroll = rememberScrollState()
    var selected by remember(courses.first().profileId, marks) { mutableStateOf<String?>(null) }
    val current = courses.firstOrNull { it.id == selected }
    fun label(course: Course): String {
        val value = course.chartValue(marks)
        if (!marks) return value?.let { "${number(it)}%" } ?: "Attendance unavailable"
        val raw = course.finalCie ?: return "Final CIE pending"
        val max = course.maxCie ?: return "${number(raw)} · Maximum unavailable"
        val original = "${number(raw)}/${number(max)}"
        return if (max == 50.0 || value == null) original else "$original · ${number(value)}/50 scaled"
    }
    GroupedCard(modifier = Modifier.testTag(if (marks) "marks_chart" else "attendance_chart")) {
        Text(
            if (marks) "Final CIE by subject" else "Attendance by subject",
            style = type.headline,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            if (marks) "Out of 50 · Other maxima are scaled for comparison"
            else "Dashed lines show 75% and 85%",
            style = type.caption, color = colors.muted,
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val plot = constraints.maxWidth - with(density) { axis.roundToPx() }
            val required = with(density) {
                slotWidths.values.sumOf { it.roundToPx() } + (courses.size - 1) * BAR_COLUMN_GAP_DP.dp.roundToPx()
            }
            val hasOverflow = required > plot
            val hasMoreSubjects = hasOverflow && scroll.value < required - plot
            Column {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp * fontScale)) {
                    Box(Modifier.width(axis).height(height).clearAndSetSemantics {}) {
                        ticks.forEach { tick ->
                            Text(
                                if (marks) "$tick" else "$tick%",
                                style = type.micro,
                                color = when (tick) {
                                    85 -> colors.success
                                    75 -> colors.warning
                                    else -> colors.muted
                                },
                                modifier = Modifier.align(Alignment.TopEnd).padding(end = 6.dp)
                                    .offset(y = height * (1f - tick.toFloat() / ceiling) - 7.dp * fontScale),
                            )
                        }
                    }
                    BoxWithConstraints(Modifier.weight(1f)) {
                        val minPlotWidth = maxWidth
                        Row(
                            modifier = Modifier
                                .horizontalScroll(scroll)
                                .widthIn(min = minPlotWidth)
                                .drawWithContent {
                                    drawContent()
                                    for (tick in ticks) {
                                        val y = height.toPx() * (1f - tick.toFloat() / ceiling)
                                        val benchmark = tick == 75 || tick == 85
                                        drawLine(
                                            color = when (tick) {
                                                85 -> colors.success
                                                75 -> colors.warning
                                                else -> colors.border
                                            },
                                            start = Offset(0f, y), end = Offset(size.width, y),
                                            strokeWidth = if (benchmark) 1.5.dp.toPx() else 1.dp.toPx(),
                                            pathEffect = if (benchmark) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())) else null,
                                        )
                                    }
                                },
                            horizontalArrangement = Arrangement.spacedBy(BAR_COLUMN_GAP_DP.dp),
                        ) {
                            courses.forEach { course ->
                                val width = slotWidths[course.id] ?: (MIN_CHART_SLOT_DP * fontScale).dp
                                val value = course.chartValue(marks)
                                val description = "${course.code} · ${course.name} · ${label(course)}" +
                                    if (!marks && value != null) " · ${attendanceBand(value)}" else ""
                                val chosen = current?.id == course.id
                                val tint = when {
                                    marks || value == null -> colors.accent
                                    value < 75 -> colors.error
                                    value < 85 -> colors.warning
                                    else -> colors.success
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(width)
                                        .clickable { selected = if (chosen) null else course.id }
                                        .clearAndSetSemantics {
                                            contentDescription = description
                                            role = Role.Button
                                            this.selected = chosen
                                            onClick { selected = if (chosen) null else course.id; true }
                                        },
                                ) {
                                    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.BottomCenter) {
                                        if (value == null || value == 0.0) {
                                            Text(if (value == null) "—" else "0", style = type.captionMedium,
                                                color = colors.text, modifier = Modifier.padding(bottom = 4.dp))
                                        } else {
                                            Box(Modifier.width(22.dp).height(height * (value / ceiling).toFloat())
                                                .background(tint.copy(alpha = if (chosen) 1f else 0.68f),
                                                    RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)))
                                        }
                                    }
                                    Text(
                                        text = course.code,
                                        style = codeStyle,
                                        maxLines = 1,
                                        softWrap = false,
                                        color = if (chosen) colors.accentText else colors.text,
                                        modifier = Modifier.padding(horizontal = CODE_HORIZONTAL_PADDING_DP.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                        if (hasMoreSubjects) {
                            val leftToRight = LocalLayoutDirection.current == LayoutDirection.Ltr
                            Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                                val fade = if (leftToRight) listOf(colors.surface.copy(alpha = 0f), colors.surface)
                                else listOf(colors.surface, colors.surface.copy(alpha = 0f))
                                Box(
                                    Modifier.fillMaxHeight().width(36.dp).background(Brush.horizontalGradient(fade))
                                        .clearAndSetSemantics { },
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    BackChevronGlyph(colors.accentText, Modifier.size(16.dp).rotate(if (leftToRight) 180f else 0f))
                                }
                            }
                        }
                    }
                }
                if (hasOverflow) {
                    Canvas(Modifier.fillMaxWidth().padding(start = axis, top = 3.dp).height(3.dp)) {
                        val viewport = plot.toFloat()
                        val contentWidth = required.toFloat()
                        val thumbLength = size.width * viewport / contentWidth
                        val position = size.width * scroll.value / contentWidth
                        val start = if (layoutDirection == LayoutDirection.Ltr) position
                        else size.width - position - thumbLength
                        val y = size.height / 2f
                        drawLine(colors.track, Offset(0f, y), Offset(size.width, y), size.height, StrokeCap.Round)
                        drawLine(colors.accentText, Offset(start, y), Offset(start + thumbLength, y), size.height, StrokeCap.Round)
                    }
                    run {
                        val belowTarget = courses.count { course ->
                            if (marks) course.chartValue(true)?.let { it < defaultMarksTarget(50.0) } == true
                            else course.isBelowTarget()
                        }
                        Text(
                            "All subjects shown · $belowTarget below target",
                            style = type.caption,
                            color = colors.muted,
                            modifier = if (hasMoreSubjects) Modifier.clearAndSetSemantics { }.drawWithContent { }
                            else Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }
        }
        current?.let { course ->
            Text(
                text = "${course.name} · ${label(course)}",
                style = type.caption,
                color = colors.text,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
