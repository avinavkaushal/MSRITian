package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.msritian.R
import dev.msritian.data.AttendanceBenchmarkBand
import dev.msritian.data.AttendanceEligibilityReason
import dev.msritian.data.Course
import dev.msritian.data.CourseAttendancePartition
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.attendanceBenchmarkBand
import dev.msritian.data.attendanceEligibilityReason
import dev.msritian.data.computeAttendanceTargetStats
import dev.msritian.data.hasConsistentPositiveCounts
import dev.msritian.data.isBelowTarget
import dev.msritian.data.partitionAttendance
import dev.msritian.portal.PortalSyncEnvironment
import java.time.LocalDate

internal enum class AcademicsSection(val label: String) {
    COURSES("Attendance"),
    MARKS("Marks"),
    RESOURCES("Resources"),
}

// Fit all labels to the narrowest slot, keeping their type size identical.
internal fun sharedSectionSize(
    preferred: Float, minimum: Float, width: Int, measure: (AcademicsSection, Float) -> Int,
): Float {
    var size = preferred
    while (size > minimum && AcademicsSection.entries.any { measure(it, size) > width }) {
        size = maxOf(minimum, size - .5f)
    }
    return size
}

internal enum class CoursesFilter(val label: String) {
    ALL("All"),
    BELOW_TARGET("Below target"),
    BELOW_75("Below 75%"),
    THEORY("Theory"),
    LAB("Lab"),
}

internal fun availableCoursesFilters(courses: List<CourseSnapshot>, target: Int = 85): List<CoursesFilter> = buildList {
    add(CoursesFilter.ALL)
    add(CoursesFilter.BELOW_TARGET)
    if (target != 75) add(CoursesFilter.BELOW_75)
    if (courses.any { it.course.type == CourseType.THEORY }) {
        add(CoursesFilter.THEORY)
    }
    if (courses.any { it.course.type == CourseType.LAB }) {
        add(CoursesFilter.LAB)
    }
}

internal fun Course.isBelowHomeTarget(target: Int): Boolean =
    shownPercent?.let { it.isFinite() && it < target } == true

internal fun filterCourses(
    courses: List<CourseSnapshot>,
    filter: CoursesFilter,
): List<CourseSnapshot> = when (filter) {
    CoursesFilter.ALL -> courses
    CoursesFilter.BELOW_TARGET -> courses.filter { it.course.isBelowTarget() }
    CoursesFilter.BELOW_75 -> courses.filter {
        attendanceBenchmarkBand(it.course.shownPercent) == AttendanceBenchmarkBand.BELOW_75
    }
    CoursesFilter.THEORY -> courses.filter { it.course.type == CourseType.THEORY }
    CoursesFilter.LAB -> courses.filter { it.course.type == CourseType.LAB }
}

internal fun courseCountsSummary(course: Course): String {
    val p = course.present
    val a = course.absent
    val c = course.conducted
    return when {
        c == 0 -> "0 conducted"
        p != null && c != null -> if (a != null) "$p/$c attended · $a absent" else "$p/$c attended"
        else -> "Counts unavailable"
    }
}

internal fun courseRowInsightText(course: Course): String = formatCourseInsightText(
    course = course,
    eligibility = course.attendanceEligibilityReason(),
    advanceCount = 0,
)

internal fun courseCountsSummary(partition: CourseAttendancePartition): String {
    val base = courseCountsSummary(partition.throughTodayCourse)
    if (!partition.hasAdvanceEntries) return base
    return if (base == "0 conducted") {
        "0 conducted through today · ${partition.advanceCount} in advance"
    } else {
        "$base · ${partition.advanceCount} in advance"
    }
}

internal fun courseRowInsightText(partition: CourseAttendancePartition): String = formatCourseInsightText(
    course = partition.throughTodayCourse,
    eligibility = partition.throughTodayEligibility,
    advanceCount = partition.advanceCount,
)

private fun formatCourseInsightText(
    course: Course,
    eligibility: AttendanceEligibilityReason,
    advanceCount: Int,
): String {
    if (course.attendanceIssue != null) return if (course.conducted == null) "History unavailable" else "Previous history"
    val insight = when (eligibility) {
        AttendanceEligibilityReason.COMPATIBLE -> countTargetInsight(course, estimate = false)
        AttendanceEligibilityReason.REPORTED_COUNT_MISMATCH,
        AttendanceEligibilityReason.UNKNOWN_WEIGHTS,
        -> countTargetInsight(course, estimate = true)
        AttendanceEligibilityReason.ZERO_CONDUCTED -> zeroConductedInsight(advanceCount)
        AttendanceEligibilityReason.MISSING_COUNTS,
        AttendanceEligibilityReason.CONTRADICTORY_COUNTS,
        -> null
    }
    return insight ?: fallbackInsight(course, advanceCount)
}

private fun countTargetInsight(course: Course, estimate: Boolean): String? {
    if (!course.hasConsistentPositiveCounts()) return null
    val present = course.present ?: return null
    val conducted = course.conducted ?: return null
    val suffix = if (estimate) " (est.)" else ""
    val target = course.threshold
    val stats = computeAttendanceTargetStats(present, conducted, target) ?: return null
    val label = number(target)
    return when {
        !stats.meetsTarget -> stats.consecutiveAttendNeeded?.let { "Attend $it to reach $label%$suffix" }
            ?: "Cannot reach $label% with existing absences$suffix"
        estimate && (course.reportedPercent ?: target) < target -> "Check attendance counts"
        else -> "Can miss ${stats.consecutiveCanMiss} for $label%$suffix"
    }
}

private fun zeroConductedInsight(advanceCount: Int): String =
    if (advanceCount > 0) {
        "No classes conducted through today ($advanceCount in advance)"
    } else {
        "No classes conducted yet"
    }

private fun fallbackInsight(course: Course, advanceCount: Int): String {
    val thresholdLabel = number(course.threshold)
    return when (course.attendanceEligibilityReason()) {
        AttendanceEligibilityReason.ZERO_CONDUCTED -> zeroConductedInsight(advanceCount)
        AttendanceEligibilityReason.CONTRADICTORY_COUNTS -> "Counts do not match · open for details"
        AttendanceEligibilityReason.MISSING_COUNTS ->
            if (course.shownPercent != null) "Counts unavailable · target $thresholdLabel%" else "Attendance unavailable"
        else -> "Attendance unavailable"
    }
}

internal fun benchmarkRingColor(
    band: AttendanceBenchmarkBand,
    belowOfficialThreshold: Boolean,
    colors: MsritianColors,
): Color = when (band) {
    AttendanceBenchmarkBand.BELOW_75 -> colors.error
    AttendanceBenchmarkBand.BETWEEN_75_85 -> colors.warning
    AttendanceBenchmarkBand.AT_OR_ABOVE_85 -> if (belowOfficialThreshold) colors.warning else colors.success
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AcademicsOverviewScreen(
    state: DashboardState,
    busy: Boolean,
    error: String?,
    section: AcademicsSection,
    filter: CoursesFilter,
    homeAttendanceTarget: Int = 85,
    today: LocalDate = PortalSyncEnvironment.currentDate(),
    onSectionChange: (AcademicsSection) -> Unit,
    onFilterChange: (CoursesFilter) -> Unit,
    onPredict: () -> Unit,
    onSelectCourse: (String) -> Unit,
    onSyncClick: () -> Unit,
    sectionAnchor: Modifier = Modifier,
    gpaAnchor: Modifier = Modifier,
    sharedHeader: Boolean = false,
    resources: @Composable (Boolean) -> Unit,
) {
    if (!sharedHeader) FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Box(Modifier.largeHeaderTitle()) { Title(stringResource(R.string.academics_title)) }
        HeaderActions {
            if (section == AcademicsSection.RESOURCES) {
                Spacer(Modifier.size(MsritianButtonDefaults.MinTouchHeight))
            } else SyncSemesterButton(
                busy = busy,
                onClick = onSyncClick,
                modifier = Modifier.testTag("academics_sync_button"),
            )
        }
    }

    if (error != null) {
        NoticeBanner(tone = NoticeTone.ERROR) {
            Text(error)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val sections = AcademicsSection.entries
        val measurer = rememberTextMeasurer()
        val style = MsritianTheme.typography.action
        val density = LocalDensity.current
        val width = with(density) { segmentLabelWidth(constraints.maxWidth, sections.size) }
        val labelSize = remember(measurer, style, width, density) {
            val minimum = with(density) { minOf(11f, 15.dp.toSp().value) }
            sharedSectionSize(style.fontSize.value, minimum, width) { section, size ->
                measurer.measure(section.label, style.copy(fontSize = size.sp), maxLines = 1).size.width
            }.sp
        }
        SegmentedControl(
            sections, section, onSectionChange, { it.label },
            modifier = sectionAnchor.testTag("academics_section_control"),
            sharedLabelSize = labelSize,
        )
    }

    SlidingSections(section, "Academics section") { page ->
        if (page == AcademicsSection.RESOURCES) resources(page == section)
        else AcademicRecords(state, page, filter, homeAttendanceTarget, today, onFilterChange, onPredict, onSelectCourse, gpaAnchor)
    }
}

@Composable
internal fun <T : Enum<T>> SlidingSections(target: T, label: String, content: @Composable (T) -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    AnimatedContent(
        targetState = target,
        modifier = Modifier.fillMaxWidth().clipToBounds(),
        transitionSpec = {
            if (ValueAnimator.areAnimatorsEnabled()) {
                val direction = if ((targetState.ordinal > initialState.ordinal) != rtl) 1 else -1
                (slideInHorizontally(tween(SegmentedSelectionMillis)) { it * direction } togetherWith
                    slideOutHorizontally(tween(SegmentedSelectionMillis)) { -it * direction }).using(null)
            } else {
                (EnterTransition.None togetherWith ExitTransition.None).using(null)
            }
        },
        label = label,
    ) { page ->
        Column(
            modifier = Modifier.fillMaxWidth()
                .then(if (page == target) Modifier else Modifier.clearAndSetSemantics { }),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            content(page)
        }
    }
}

@Composable
private fun AcademicRecords(
    state: DashboardState,
    section: AcademicsSection,
    filter: CoursesFilter,
    homeAttendanceTarget: Int,
    today: LocalDate,
    onFilterChange: (CoursesFilter) -> Unit,
    onPredict: () -> Unit,
    onSelectCourse: (String) -> Unit,
    gpaAnchor: Modifier,
) {
    val colors = MsritianTheme.colors
    val active = state.profile
    if (active == null) {
        GroupedCard {
            Text(
                text = stringResource(R.string.academics_sync_hint),
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )
        }
        return
    }

    if (state.courses.isEmpty()) {
        GroupedCard {
            Text(
                text = stringResource(R.string.courses_empty_semester),
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )
        }
        return
    }

    val partitions = remember(state.courses, today) {
        state.courses.map { it.partitionAttendance(today) }
    }
    SubjectComparisonChart(
        courses = partitions.map { it.throughTodayCourse },
        marks = section == AcademicsSection.MARKS,
    )

    when (section) {
        AcademicsSection.RESOURCES -> Unit
        AcademicsSection.COURSES -> CoursesSection(
            courses = state.courses,
            partitions = partitions,
            filter = filter,
            homeAttendanceTarget = homeAttendanceTarget,
            onFilterChange = onFilterChange,
            onSelectCourse = onSelectCourse,
        )
        AcademicsSection.MARKS -> {
            CreditsGpaEntryCard(onClick = onPredict, modifier = gpaAnchor)
            MarksSection(
                onSelectCourse = onSelectCourse,
                courses = state.courses,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CoursesSection(
    courses: List<CourseSnapshot>,
    partitions: List<CourseAttendancePartition>,
    filter: CoursesFilter,
    homeAttendanceTarget: Int,
    onFilterChange: (CoursesFilter) -> Unit,
    onSelectCourse: (String) -> Unit,
) {
    val colors = MsritianTheme.colors
    val availableFilters = remember(courses, homeAttendanceTarget) { availableCoursesFilters(courses, homeAttendanceTarget) }
    val effectiveFilter = when {
        filter in availableFilters -> filter
        filter == CoursesFilter.BELOW_75 -> CoursesFilter.BELOW_TARGET
        else -> CoursesFilter.ALL
    }
    val filteredCourses = remember(courses, partitions, effectiveFilter, homeAttendanceTarget) {
        if (effectiveFilter == CoursesFilter.BELOW_TARGET) {
            val matchingIds = partitions.map { it.throughTodayCourse }
                .filter { it.isBelowHomeTarget(homeAttendanceTarget) }.map { it.id }.toSet()
            courses.filter { it.course.id in matchingIds }
        } else {
            filterCourses(courses, effectiveFilter)
        }
    }
    val partitionsByCourseId = remember(partitions) { partitions.associateBy { it.throughTodayCourse.id } }
    val totalAdvanceEntries = remember(partitions) { partitions.sumOf { it.advanceCount } }

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("courses_filter_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        availableFilters.forEach { item ->
            val selected = item == effectiveFilter
            val label = when (item) {
                CoursesFilter.ALL -> stringResource(R.string.courses_filter_all)
                CoursesFilter.BELOW_TARGET -> stringResource(R.string.home_below_target_filter, homeAttendanceTarget)
                CoursesFilter.BELOW_75 -> stringResource(R.string.courses_filter_below_75)
                CoursesFilter.THEORY -> stringResource(R.string.courses_filter_theory)
                CoursesFilter.LAB -> stringResource(R.string.courses_filter_lab)
            }
            FilterChip(
                selected = selected,
                onClick = { onFilterChange(item) },
                modifier = Modifier
                    .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                    .testTag("courses_filter_${item.name.lowercase()}"),
                shape = MsritianTheme.shapes.small,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = colors.control,
                    labelColor = colors.text,
                    selectedContainerColor = colors.accentContainer,
                    selectedLabelColor = colors.onAccentContainer,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = colors.input,
                    selectedBorderColor = colors.accent,
                ),
                label = {
                    Text(
                        text = label,
                        style = MsritianTheme.typography.captionMedium,
                    )
                },
            )
        }
    }

    if (effectiveFilter != CoursesFilter.ALL || totalAdvanceEntries > 0) {
        val summary = buildList {
            if (effectiveFilter != CoursesFilter.ALL) add("${filteredCourses.size} of ${courses.size} courses")
            if (totalAdvanceEntries > 0) add("$totalAdvanceEntries recorded in advance")
        }
        Text(
            text = summary.joinToString(" · "),
            style = MsritianTheme.typography.caption.tabularFigures(),
            color = colors.muted,
            modifier = Modifier.testTag("courses_filter_summary"),
        )
    }

    if (filteredCourses.isEmpty()) {
        GroupedCard(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.testTag("courses_empty_filter_card"),
        ) {
            Text(
                text = when (effectiveFilter) {
                    CoursesFilter.BELOW_TARGET -> stringResource(R.string.courses_empty_below_target_title)
                    CoursesFilter.BELOW_75 -> "No courses below 75%"
                    else -> stringResource(R.string.courses_empty_filter_title)
                },
                style = MsritianTheme.typography.headline,
                color = colors.text,
            )
            Text(
                text = when (effectiveFilter) {
                    CoursesFilter.BELOW_TARGET -> stringResource(R.string.courses_empty_below_target_body)
                    CoursesFilter.BELOW_75 -> "All courses with recorded attendance are at or above 75%."
                    else -> "No courses match this filter in the current semester."
                },
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )
            TertiaryButton(
                onClick = { onFilterChange(CoursesFilter.ALL) },
                modifier = Modifier.testTag("courses_show_all_button"),
            ) {
                Text(stringResource(R.string.courses_show_all_action))
            }
        }
    } else {
        PageRows(filteredCourses, { it.course.id }, gap = 10.dp) { snapshot ->
            val partition = partitionsByCourseId[snapshot.course.id] ?: CourseAttendancePartition(
                throughTodayCourse = snapshot.course,
                elapsedSlots = snapshot.slots,
                advanceSlots = emptyList(),
            )
            CourseListRow(
                partition = partition.copy(throughTodayCourse = partition.throughTodayCourse.copy(threshold = homeAttendanceTarget.toDouble())),
                onClick = { onSelectCourse(snapshot.course.id) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CourseListRow(
    partition: CourseAttendancePartition,
    onClick: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val course = partition.throughTodayCourse
    val percent = course.shownPercent
    val band = remember(percent) { attendanceBenchmarkBand(percent) }
    val belowTarget = course.isBelowTarget()
    val countsLine = remember(partition) { courseCountsSummary(partition) }
    val insightLine = remember(partition) { courseRowInsightText(partition) }

    GroupedCard(
        onClick = onClick,
        modifier = Modifier
            .tourEntry(QuickTourStep.ATTENDANCE).testTag("course_row_${course.code}")
            .semantics { role = Role.Button },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        AcademicCardLayout(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = course.code,
                        softWrap = false,
                        style = MsritianTheme.typography.captionMedium,
                        color = colors.muted,
                    )
                    if (course.type != CourseType.OTHER) {
                        Surface(
                            shape = MsritianTheme.shapes.badge,
                            color = colors.highlight,
                            contentColor = colors.text,
                        ) {
                            Text(
                                text = course.type.label,
                                style = MsritianTheme.typography.micro,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                Text(
                    text = course.name,
                    style = MsritianTheme.typography.headline,
                    color = colors.text,
                )

                Text(
                    text = countsLine,
                    style = MsritianTheme.typography.caption.tabularFigures(),
                    color = colors.muted,
                )

                Text(
                    text = insightLine,
                    style = MsritianTheme.typography.captionMedium.tabularFigures(),
                    color = if (band == AttendanceBenchmarkBand.BELOW_75 || belowTarget) colors.error else colors.muted,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (percent != null && band != null) {
                    AttendanceRing(
                        percent = percent,
                        threshold = course.threshold,
                        size = 34.dp,
                        strokeWidth = 3.5.dp,
                        strokeColor = benchmarkRingColor(band, belowTarget, colors),
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = percent?.let { "${number(it)}%" } ?: "—",
                        style = MsritianTheme.typography.numericBody,
                        color = when {
                            band == AttendanceBenchmarkBand.BELOW_75 -> colors.error
                            belowTarget -> colors.error
                            else -> colors.text
                        },
                        textAlign = TextAlign.End,
                    )
                    if (percent == null) {
                        Text(
                            text = "Unavailable",
                            style = MsritianTheme.typography.micro,
                            color = colors.muted,
                        )
                    }
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron),
                    contentDescription = "Open ${course.name}",
                    modifier = Modifier.size(14.dp),
                    tint = colors.muted,
                )
            }
        }
    }
}

// The first child holds the course details, the second holds the gauge and score.
// Measure the score first, but keep the details first in accessibility order.
@Composable
internal fun AcademicCardLayout(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { (details, indicator), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val score = indicator.measure(loose)
        val gap = 12.dp.roundToPx()
        val remaining = constraints.maxWidth - score.width - gap
        val stacked = remaining < maxOf(112.dp.roundToPx(), details.minIntrinsicWidth(constraints.maxHeight))
        val labels = details.measure(loose.copy(maxWidth = if (stacked) constraints.maxWidth else remaining))
        val height = if (stacked) labels.height + gap + score.height else maxOf(labels.height, score.height)
        layout(constraints.maxWidth, maxOf(height, constraints.minHeight)) {
            labels.placeRelative(0, if (stacked) 0 else (height - labels.height) / 2)
            score.placeRelative(
                constraints.maxWidth - score.width,
                if (stacked) labels.height + gap else (height - score.height) / 2,
            )
        }
    }
}
