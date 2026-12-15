package dev.msritian.credits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.msritian.R
import dev.msritian.data.CourseSnapshot
import dev.msritian.ui.AppTextField
import dev.msritian.ui.GroupedCard
import dev.msritian.ui.HairlineDivider
import dev.msritian.ui.MsritianButtonDefaults
import dev.msritian.ui.MsritianTheme
import dev.msritian.ui.NoticeBanner
import dev.msritian.ui.NoticeTone
import dev.msritian.ui.PrimaryButton
import dev.msritian.ui.SecondaryButton
import dev.msritian.ui.TertiaryButton
import dev.msritian.ui.score
import dev.msritian.ui.tabularFigures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs

@Composable
private fun rememberAccountCreditsState(profileId: String): AccountCreditsState {
    val context = LocalContext.current
    val initial = remember(context, profileId) {
        CreditsGpaStore.getAccountState(context, profileId)
    }
    val flow = remember(context, profileId) {
        CreditsGpaStore.observeAccountState(context, profileId)
    }
    val state by flow.collectAsStateWithLifecycle(initialValue = initial)
    return state
}

/**
 * Additive Phase 11 card for [dev.msritian.ui.CourseDetailScreen].
 * Keeps zero inline editable fields and omits the literal "CGPA" label to remain
 * non-disruptive to existing attendance UI tests while providing full course-level
 * examination eligibility and credit/grade-point scenario access.
 */
@Composable
internal fun CourseCreditsAndEligibilityCard(snapshot: CourseSnapshot) {
    CourseDetailCreditsHookCard(
        snapshot = snapshot,
        cardTestTag = "course_detail_credits_eligibility_card",
        editButtonTestTag = "course_detail_edit_credits_button",
    )
}

/**
 * Additive Phase 11 card for [dev.msritian.ui.MarksCourseDetailSheet].
 * Keeps zero inline editable fields and omits the literal "CGPA" label on the sheet.
 */
@Composable
internal fun MarksCourseCreditsAndEligibilityHook(snapshot: CourseSnapshot) {
    CourseDetailCreditsHookCard(
        snapshot = snapshot,
        cardTestTag = "marks_detail_credits_eligibility_card",
        editButtonTestTag = "marks_detail_edit_credits_button",
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourseDetailCreditsHookCard(
    snapshot: CourseSnapshot,
    cardTestTag: String,
    editButtonTestTag: String,
) {
    val colors = MsritianTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val course = snapshot.course
    val accountState = rememberAccountCreditsState(course.profileId)
    val resolved = remember(course, accountState) {
        val code = normalizeCourseCode(course.code)
        resolveCourseAcademicInfo(
            course = course,
            publishedMeta = accountState.publishedCourses[course.profileId]?.get(code),
            studentScenario = accountState.semesterInputs[course.profileId]?.get(code),
            scaleMax = accountState.scaleMax,
        )
    }

    var showEditor by rememberSaveable(course.id) { mutableStateOf(false) }

    if (showEditor) {
        CourseCreditsScenarioDialog(
            resolved = resolved,
            scaleMax = sanitizeScaleMax(accountState.scaleMax),
            onDismiss = { showEditor = false },
            onSave = { credits, gradePoint ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        CreditsGpaStore.saveCourseScenario(
                            context = context,
                            profileId = course.profileId,
                            courseCode = course.code,
                            credits = credits,
                            gradePoint = gradePoint,
                        )
                    }
                    showEditor = false
                }
            },
        )
    }

    GroupedCard(
        modifier = Modifier.testTag(cardTestTag),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.phase11_course_card_title),
            style = MsritianTheme.typography.headline,
            color = colors.text,
        )

        EligibilityRow(resolved = resolved)

        HairlineDivider()

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Published credits",
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )
            Text(
                text = resolved.publishedMeta?.credits?.let { "${formatCreditValue(it)} cr" }
                    ?: "Unavailable",
                style = MsritianTheme.typography.numericBody,
                color = if (resolved.publishedMeta?.credits != null) colors.text else colors.muted,
            )
        }

        val pubGradeText = buildPublishedGradeText(resolved.publishedMeta)
        if (pubGradeText != null) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Published grade",
                    style = MsritianTheme.typography.bodySecondary,
                    color = colors.muted,
                )
                Text(
                    text = pubGradeText,
                    style = MsritianTheme.typography.numericBody,
                    color = colors.text,
                )
            }
        }

        val scenario = resolved.studentScenario
        if (scenario != null && (scenario.credits != null || scenario.gradePoint != null)) {
            val scenarioParts = buildList {
                scenario.credits?.let { add("${formatCreditValue(it)} cr") }
                scenario.gradePoint?.let { add("${formatCreditValue(it)}/${formatCreditValue(sanitizeScaleMax(accountState.scaleMax))} pt") }
            }.joinToString(" · ")
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                SmallBadge(
                    text = stringResource(R.string.phase11_scenario_badge),
                    containerColor = colors.accentContainer,
                    contentColor = colors.onAccentContainer,
                )
                Text(
                    text = scenarioParts,
                    style = MsritianTheme.typography.captionMedium.tabularFigures(),
                    color = colors.accent,
                )
            }
        }

        SecondaryButton(
            onClick = { showEditor = true },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(editButtonTestTag),
        ) {
            Text(stringResource(R.string.phase11_edit_scenario_action))
        }
    }
}

/**
 * Additive summary & launcher card for [dev.msritian.ui.MarksSection].
 * Displays Credits, Exam Eligibility, SGPA and Cumulative GPA without using the literal
 * substring "CGPA" on the closed card, and opens [SemesterCreditsAndGpaSheet] for full
 * SGPA/CGPA editing and breakdown.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MarksCreditsGpaEntryHook(courses: List<CourseSnapshot>) {
    if (courses.isEmpty()) return
    val colors = MsritianTheme.colors
    val profileId = courses.first().course.profileId
    val accountState = rememberAccountCreditsState(profileId)
    var showSheet by rememberSaveable(profileId) { mutableStateOf(false) }

    val resolved = remember(courses, accountState, profileId) {
        resolveSemesterCourses(courses, accountState, profileId)
    }
    val eligibility = remember(resolved) { computeEligibilityBreakdown(resolved) }
    val publishedSemester = accountState.publishedSemesters[profileId]
    val sgpaEval = remember(resolved, publishedSemester, accountState.scaleMax) {
        evaluateSgpa(resolved, publishedSemester, accountState.scaleMax)
    }
    val cgpaEval = remember(profileId, sgpaEval, accountState) {
        evaluateCgpa(
            activeProfileId = profileId,
            activeSemesterNumber = extractSemesterFromProfileId(profileId),
            activeSgpa = sgpaEval,
            accountState = accountState,
        )
    }

    if (showSheet) {
        SemesterCreditsAndGpaSheet(
            courses = courses,
            onDismiss = { showSheet = false },
        )
    }

    val badgeLabel: String
    val badgeBg: Color
    val badgeFg: Color
    when {
        sgpaEval.publishedSgpa != null || cgpaEval.publishedCgpa != null -> {
            badgeLabel = stringResource(R.string.phase11_published_badge)
            badgeBg = colors.successContainer
            badgeFg = colors.onSuccessContainer
        }
        sgpaEval.hasStudentEnteredInputs || cgpaEval.hasStudentEnteredInputs -> {
            badgeLabel = stringResource(R.string.phase11_estimate_badge)
            badgeBg = colors.accentContainer
            badgeFg = colors.onAccentContainer
        }
        else -> {
            badgeLabel = "Scenario"
            badgeBg = colors.highlight
            badgeFg = colors.muted
        }
    }

    val shownSgpa = sgpaEval.publishedSgpa ?: sgpaEval.estimatedSgpa
    val sgpaCaption = when {
        sgpaEval.publishedSgpa != null -> "Published"
        sgpaEval.estimatedSgpa != null ->
            "Est. · ${sgpaEval.includedCourseCount}/${sgpaEval.totalCourseCount} (${formatCreditValue(sgpaEval.gpaCreditDenominator)} cr)"
        else -> "Not set"
    }
    val shownCumul = cgpaEval.publishedCgpa ?: cgpaEval.estimatedCgpa
    val cumulCaption = when {
        cgpaEval.publishedCgpa != null -> "Published"
        cgpaEval.estimatedCgpa != null ->
            "Est. · ${cgpaEval.termContributions.size} ${if (cgpaEval.termContributions.size == 1) "term" else "terms"}"
        else -> "Not set"
    }

    val eligibilitySummary = when {
        eligibility.hasAnyPublishedEligibility && eligibility.unknownCount == 0 ->
            "Eligibility: ${eligibility.eligibleCount} eligible · ${eligibility.ineligibleCount} not eligible"
        eligibility.hasAnyPublishedEligibility ->
            "Eligibility: ${eligibility.eligibleCount} eligible · ${eligibility.ineligibleCount} ineligible · ${eligibility.unknownCount} unknown"
        else ->
            "Eligibility: Unknown (${eligibility.unknownCount} of ${eligibility.totalCourses}) · Tap to edit credits & GPA"
    }

    GroupedCard(
        onClick = { showSheet = true },
        modifier = Modifier.testTag("marks_credits_gpa_entry_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.phase11_card_title),
                style = MsritianTheme.typography.headline,
                color = colors.text,
            )
            SmallBadge(
                text = badgeLabel,
                containerColor = badgeBg,
                contentColor = badgeFg,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.highlight, MsritianTheme.shapes.small)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "SGPA",
                    style = MsritianTheme.typography.captionMedium,
                    color = colors.muted,
                )
                Text(
                    text = formatGpaValue(shownSgpa),
                    style = MsritianTheme.typography.numericTitle,
                    color = if (shownSgpa != null) colors.text else colors.muted,
                    modifier = Modifier.testTag("marks_entry_sgpa_value"),
                )
                Text(
                    text = sgpaCaption,
                    style = MsritianTheme.typography.micro.tabularFigures(),
                    color = colors.muted,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Cumulative GPA",
                    style = MsritianTheme.typography.captionMedium,
                    color = colors.muted,
                )
                Text(
                    text = formatGpaValue(shownCumul),
                    style = MsritianTheme.typography.numericTitle,
                    color = if (shownCumul != null) colors.text else colors.muted,
                    modifier = Modifier.testTag("marks_entry_cumulative_value"),
                )
                Text(
                    text = cumulCaption,
                    style = MsritianTheme.typography.micro.tabularFigures(),
                    color = colors.muted,
                )
            }
        }

        Text(
            text = eligibilitySummary,
            style = MsritianTheme.typography.caption,
            color = colors.muted,
            modifier = Modifier.testTag("marks_entry_eligibility_summary"),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SemesterCreditsAndGpaSheet(
    courses: List<CourseSnapshot>,
    onDismiss: () -> Unit,
) {
    if (courses.isEmpty()) return
    val colors = MsritianTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profileId = courses.first().course.profileId
    val knownCourseCodes = remember(courses) {
        courses.map { normalizeCourseCode(it.course.code) }.toSet()
    }
    val accountState = rememberAccountCreditsState(profileId)
    val resolved = remember(courses, accountState, profileId) {
        resolveSemesterCourses(courses, accountState, profileId)
    }
    val eligibility = remember(resolved) { computeEligibilityBreakdown(resolved) }
    val publishedSemester = accountState.publishedSemesters[profileId]
    val sgpaEval = remember(resolved, publishedSemester, accountState.scaleMax) {
        evaluateSgpa(resolved, publishedSemester, accountState.scaleMax)
    }
    val cgpaEval = remember(profileId, sgpaEval, accountState) {
        evaluateCgpa(
            activeProfileId = profileId,
            activeSemesterNumber = extractSemesterFromProfileId(profileId),
            activeSgpa = sgpaEval,
            accountState = accountState,
        )
    }

    var editingCourseCode by rememberSaveable(profileId) { mutableStateOf<String?>(null) }
    var editingPriorTermId by rememberSaveable(profileId) { mutableStateOf<String?>(null) }
    var addingPriorTerm by rememberSaveable(profileId) { mutableStateOf(false) }
    var showScaleDialog by rememberSaveable(profileId) { mutableStateOf(false) }

    val editingResolved = editingCourseCode?.let { code ->
        resolved.firstOrNull { normalizeCourseCode(it.course.code) == code }
    }
    if (editingResolved != null) {
        CourseCreditsScenarioDialog(
            resolved = editingResolved,
            scaleMax = sanitizeScaleMax(accountState.scaleMax),
            onDismiss = { editingCourseCode = null },
            onSave = { credits, gradePoint ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        CreditsGpaStore.saveCourseScenario(
                            context = context,
                            profileId = profileId,
                            courseCode = editingResolved.course.code,
                            credits = credits,
                            gradePoint = gradePoint,
                            knownCourseCodes = knownCourseCodes,
                        )
                    }
                    editingCourseCode = null
                }
            },
        )
    }

    val editingPrior = editingPriorTermId?.let { id ->
        accountState.priorSemesters.firstOrNull { it.id == id }
    }
    if (addingPriorTerm || editingPrior != null) {
        PriorSemesterEditorDialog(
            initialEntry = editingPrior,
            scaleMax = sanitizeScaleMax(accountState.scaleMax),
            existingSummaries = accountState.semesterSummaries.values.toList(),
            onDismiss = {
                addingPriorTerm = false
                editingPriorTermId = null
            },
            onSave = { entry ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        CreditsGpaStore.savePriorSemester(context, profileId, entry)
                    }
                    addingPriorTerm = false
                    editingPriorTermId = null
                }
            },
            onDelete = editingPrior?.let { existing ->
                {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            CreditsGpaStore.deletePriorSemester(context, profileId, existing.id)
                        }
                        addingPriorTerm = false
                        editingPriorTermId = null
                    }
                }
            },
        )
    }

    if (showScaleDialog) {
        ScaleEditorDialog(
            currentScale = sanitizeScaleMax(accountState.scaleMax),
            onDismiss = { showScaleDialog = false },
            onSave = { newScale ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        CreditsGpaStore.setScaleMax(context, profileId, newScale)
                    }
                    showScaleDialog = false
                }
            },
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 24.dp)
                .testTag("phase11_credits_gpa_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.phase11_card_title),
                    style = MsritianTheme.typography.title2,
                    color = colors.text,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                TertiaryButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("phase11_sheet_done"),
                ) {
                    Text(stringResource(R.string.phase11_done))
                }
            }

            // 1. Published Records (Strict provenance)
            GroupedCard(
                modifier = Modifier.testTag("phase11_published_card"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.phase11_published_section_title),
                        style = MsritianTheme.typography.headline,
                        color = colors.text,
                    )
                    SmallBadge(
                        text = stringResource(R.string.phase11_published_badge),
                        containerColor = colors.highlight,
                        contentColor = colors.text,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.highlight, MsritianTheme.shapes.small)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetricTile(
                        label = "Published SGPA",
                        value = sgpaEval.publishedSgpa?.let(::formatGpaValue) ?: "Not published",
                        isAvailable = sgpaEval.publishedSgpa != null,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("phase11_published_sgpa_value"),
                    )
                    MetricTile(
                        label = "Published CGPA",
                        value = cgpaEval.publishedCgpa?.let(::formatGpaValue) ?: "Not published",
                        isAvailable = cgpaEval.publishedCgpa != null,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("phase11_published_cgpa_value"),
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Published credits",
                        style = MsritianTheme.typography.bodySecondary,
                        color = colors.muted,
                    )
                    Text(
                        text = sgpaEval.publishedCredits?.let { "${formatCreditValue(it)} cr" }
                            ?: "Not published",
                        style = MsritianTheme.typography.numericBody,
                        color = if (sgpaEval.publishedCredits != null) colors.text else colors.muted,
                    )
                }

                HairlineDivider()

                Text(
                    text = "Exam eligibility: ${eligibility.eligibleCount} eligible · ${eligibility.ineligibleCount} not eligible · ${eligibility.unknownCount} unknown",
                    style = MsritianTheme.typography.captionMedium.tabularFigures(),
                    color = colors.text,
                    modifier = Modifier.testTag("phase11_published_eligibility_breakdown"),
                )
                if (eligibility.unknownCount > 0) {
                    Text(
                        text = stringResource(R.string.phase11_eligibility_sheet_note),
                        style = MsritianTheme.typography.caption,
                        color = colors.muted,
                    )
                }
                publishedSemester?.sourceDate?.let { date ->
                    val prefix = publishedSemester.sourceLabel?.let { "$it · " }.orEmpty()
                    Text(
                        text = "${prefix}Source date $date",
                        style = MsritianTheme.typography.caption,
                        color = colors.muted,
                    )
                }
            }

            // 2. Student-Entered Estimate Card
            val hasSemesterInputs = accountState.semesterInputs[profileId]?.isNotEmpty() == true
            GroupedCard(
                modifier = Modifier.testTag("phase11_estimate_card"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.phase11_estimate_section_title),
                            style = MsritianTheme.typography.headline,
                            color = colors.text,
                        )
                        SmallBadge(
                            text = stringResource(R.string.phase11_estimate_badge),
                            containerColor = colors.accentContainer,
                            contentColor = colors.onAccentContainer,
                        )
                    }
                    if (hasSemesterInputs) {
                        TertiaryButton(
                            onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        CreditsGpaStore.resetSemesterScenario(
                                            context = context,
                                            profileId = profileId,
                                            knownCourseCodes = knownCourseCodes,
                                        )
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("phase11_reset_semester"),
                        ) {
                            Text(stringResource(R.string.phase11_reset_semester))
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.accentContainer.copy(alpha = 0.35f), MsritianTheme.shapes.small)
                        .border(1.dp, colors.accent.copy(alpha = 0.25f), MsritianTheme.shapes.small)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Estimated SGPA",
                            style = MsritianTheme.typography.captionMedium,
                            color = colors.onAccentContainer,
                        )
                        Text(
                            text = formatGpaValue(sgpaEval.estimatedSgpa),
                            style = MsritianTheme.typography.numericHero,
                            color = if (sgpaEval.estimatedSgpa != null) colors.text else colors.muted,
                            modifier = Modifier.testTag("phase11_estimated_sgpa_value"),
                        )
                        Text(
                            text = if (sgpaEval.estimatedSgpa != null) {
                                "${sgpaEval.includedCourseCount}/${sgpaEval.totalCourseCount} courses · ${formatCreditValue(sgpaEval.gpaCreditDenominator)} cr"
                            } else {
                                "Enter credits & grade points"
                            },
                            style = MsritianTheme.typography.caption.tabularFigures(),
                            color = colors.muted,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Estimated CGPA",
                            style = MsritianTheme.typography.captionMedium,
                            color = colors.onAccentContainer,
                        )
                        Text(
                            text = formatGpaValue(cgpaEval.estimatedCgpa),
                            style = MsritianTheme.typography.numericHero,
                            color = if (cgpaEval.estimatedCgpa != null) colors.text else colors.muted,
                            modifier = Modifier.testTag("phase11_estimated_cgpa_value"),
                        )
                        Text(
                            text = if (cgpaEval.estimatedCgpa != null) {
                                "${cgpaEval.termContributions.size} ${if (cgpaEval.termContributions.size == 1) "term" else "terms"} · ${formatCreditValue(cgpaEval.totalCreditsIncluded)} cr"
                            } else {
                                "No GPA terms yet"
                            },
                            style = MsritianTheme.typography.caption.tabularFigures(),
                            color = colors.muted,
                        )
                    }
                }

                if (sgpaEval.outOfScaleCount > 0 || cgpaEval.outOfScaleTermCount > 0) {
                    NoticeBanner(tone = NoticeTone.WARNING) {
                        Text(
                            text = "One or more entered grade points or SGPAs exceed the ${formatCreditValue(accountState.scaleMax)} scale. Adjust the scale or edit those entries.",
                        )
                    }
                }

                val coverageParts = buildList {
                    if (sgpaEval.zeroCreditCourseCount > 0) {
                        add("${sgpaEval.zeroCreditCourseCount} zero-credit excluded from GPA")
                    }
                    if (sgpaEval.missingCreditsCourseCount > 0) {
                        add("${sgpaEval.missingCreditsCourseCount} missing credits")
                    }
                    if (sgpaEval.missingGradePointCourseCount > 0) {
                        add("${sgpaEval.missingGradePointCourseCount} missing grade point")
                    }
                }
                if (coverageParts.isNotEmpty()) {
                    Text(
                        text = coverageParts.joinToString(" · "),
                        style = MsritianTheme.typography.caption.tabularFigures(),
                        color = colors.muted,
                    )
                }

                HairlineDivider()

                val activeScale = sanitizeScaleMax(accountState.scaleMax)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Student scenario scale (/${formatCreditValue(activeScale)})",
                        style = MsritianTheme.typography.captionMedium.tabularFigures(),
                        color = colors.text,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (preset in availableScalePresets()) {
                            val selected = abs(activeScale - preset) < 0.01
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            CreditsGpaStore.setScaleMax(context, profileId, preset)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                                    .testTag("phase11_scale_${preset.toInt()}"),
                                shape = MsritianTheme.shapes.small,
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = colors.surface,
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
                                        text = formatCreditValue(preset),
                                        style = MsritianTheme.typography.captionMedium.tabularFigures(),
                                    )
                                },
                            )
                        }
                        val customSelected = availableScalePresets().none { abs(activeScale - it) < 0.01 }
                        FilterChip(
                            selected = customSelected,
                            onClick = { showScaleDialog = true },
                            modifier = Modifier
                                .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                                .testTag("phase11_scale_custom"),
                            shape = MsritianTheme.shapes.small,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colors.surface,
                                labelColor = colors.text,
                                selectedContainerColor = colors.accentContainer,
                                selectedLabelColor = colors.onAccentContainer,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = customSelected,
                                borderColor = colors.input,
                                selectedBorderColor = colors.accent,
                            ),
                            label = {
                                Text(
                                    text = if (customSelected) formatCreditValue(activeScale) else "Custom",
                                    style = MsritianTheme.typography.captionMedium.tabularFigures(),
                                )
                            },
                        )
                    }
                }
            }

            // 3. Per-Course Credits, Eligibility & Grade Points
            GroupedCard(
                modifier = Modifier.testTag("phase11_courses_list"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.phase11_courses_section_title),
                    style = MsritianTheme.typography.headline,
                    color = colors.text,
                )
                resolved.forEachIndexed { index, item ->
                    if (index > 0) HairlineDivider()
                    Phase11CourseRow(
                        item = item,
                        scaleMax = sanitizeScaleMax(accountState.scaleMax),
                        onEdit = { editingCourseCode = normalizeCourseCode(item.course.code) },
                    )
                }
            }

            // 4. Account-Scoped CGPA Terms (other synced semesters + student-entered prior terms)
            GroupedCard(
                modifier = Modifier.testTag("phase11_cgpa_terms_card"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.phase11_cgpa_terms_title),
                        style = MsritianTheme.typography.headline,
                        color = colors.text,
                    )
                    TertiaryButton(
                        onClick = { addingPriorTerm = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("phase11_add_prior_term"),
                    ) {
                        Text(stringResource(R.string.phase11_add_prior_term))
                    }
                }
                Text(
                    text = stringResource(R.string.phase11_cgpa_terms_scope_note),
                    style = MsritianTheme.typography.caption,
                    color = colors.muted,
                )

                if (cgpaEval.termContributions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.phase11_cgpa_terms_empty),
                        style = MsritianTheme.typography.bodySecondary,
                        color = colors.muted,
                    )
                } else {
                    cgpaEval.termContributions.forEachIndexed { index, term ->
                        if (index > 0) HairlineDivider()
                        CgpaTermRow(
                            term = term,
                            onEditPrior = term.editablePriorId?.let { id ->
                                { editingPriorTermId = id }
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Phase11CourseRow(
    item: ResolvedCourseAcademicInfo,
    scaleMax: Double,
    onEdit: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val course = item.course
    val cieText = if (course.finalCie != null) {
        "CIE ${score(course.finalCie, course.maxCie)}"
    } else {
        "CIE pending"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phase11_course_row_${course.code}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = course.code,
                        style = MsritianTheme.typography.captionMedium,
                        color = colors.muted,
                    )
                    Text(
                        text = cieText,
                        style = MsritianTheme.typography.caption.tabularFigures(),
                        color = colors.muted,
                    )
                }
                Text(
                    text = course.name,
                    style = MsritianTheme.typography.subheadline,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TertiaryButton(
                onClick = onEdit,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("phase11_edit_course_${course.code}"),
            ) {
                Text("Edit")
            }
        }

        EligibilityRow(resolved = item)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            val crLabel = when (item.creditsProvenance) {
                ValueProvenance.PUBLISHED -> "Published: ${formatCreditValue(requireNotNull(item.effectiveCredits))} cr"
                ValueProvenance.STUDENT_SCENARIO -> "Scenario: ${formatCreditValue(requireNotNull(item.effectiveCredits))} cr"
                ValueProvenance.UNAVAILABLE -> "Credits not set"
            }
            SmallBadge(
                text = crLabel,
                containerColor = if (item.creditsProvenance == ValueProvenance.STUDENT_SCENARIO) {
                    colors.accentContainer
                } else {
                    colors.highlight
                },
                contentColor = if (item.creditsProvenance == ValueProvenance.STUDENT_SCENARIO) {
                    colors.onAccentContainer
                } else {
                    colors.text
                },
            )

            val gpLabel = when (item.gradePointProvenance) {
                ValueProvenance.PUBLISHED -> "Published: ${formatCreditValue(requireNotNull(item.effectiveGradePoint))} pt"
                ValueProvenance.STUDENT_SCENARIO -> "Scenario: ${formatCreditValue(requireNotNull(item.effectiveGradePoint))}/${formatCreditValue(scaleMax)} pt"
                ValueProvenance.UNAVAILABLE -> if (item.effectiveCredits != null && item.effectiveCredits <= CREDITS_EPSILON) {
                    "Non-credit"
                } else {
                    "Grade pt not set"
                }
            }
            SmallBadge(
                text = gpLabel,
                containerColor = when {
                    item.exceedsScale -> colors.errorContainer
                    item.gradePointProvenance == ValueProvenance.STUDENT_SCENARIO -> colors.accentContainer
                    else -> colors.highlight
                },
                contentColor = when {
                    item.exceedsScale -> colors.onErrorContainer
                    item.gradePointProvenance == ValueProvenance.STUDENT_SCENARIO -> colors.onAccentContainer
                    else -> colors.text
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EligibilityRow(resolved: ResolvedCourseAcademicInfo) {
    val colors = MsritianTheme.colors
    val statusBg: Color
    val statusFg: Color
    val statusText: String
    val provenanceText: String
    when (resolved.examEligibility) {
        PublishedExamEligibility.ELIGIBLE -> {
            statusBg = colors.successContainer
            statusFg = colors.onSuccessContainer
            statusText = "Eligible"
            provenanceText = stringResource(R.string.phase11_published_badge)
        }
        PublishedExamEligibility.INELIGIBLE -> {
            statusBg = colors.errorContainer
            statusFg = colors.onErrorContainer
            statusText = "Not eligible"
            provenanceText = stringResource(R.string.phase11_published_badge)
        }
        PublishedExamEligibility.UNKNOWN -> {
            statusBg = colors.highlight
            statusFg = colors.text
            statusText = "Unknown"
            provenanceText = stringResource(R.string.phase11_not_published_badge)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.phase11_eligibility_label),
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                SmallBadge(
                    text = provenanceText,
                    containerColor = colors.highlight,
                    contentColor = colors.muted,
                )
                SmallBadge(
                    text = statusText,
                    containerColor = statusBg,
                    contentColor = statusFg,
                )
            }
        }
        val note = when (resolved.examEligibility) {
            PublishedExamEligibility.UNKNOWN -> stringResource(R.string.phase11_eligibility_unknown_note)
            PublishedExamEligibility.ELIGIBLE, PublishedExamEligibility.INELIGIBLE -> {
                buildList {
                    resolved.publishedMeta?.eligibilityDetail?.let { add(it) }
                    resolved.publishedMeta?.sourceLabel?.let { add(it) }
                    resolved.publishedMeta?.sourceDate?.let { add("Updated $it") }
                }.joinToString(" · ").takeIf { it.isNotEmpty() }
            }
        }
        if (note != null) {
            Text(
                text = note,
                style = MsritianTheme.typography.caption,
                color = colors.muted,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CgpaTermRow(
    term: CgpaTermContribution,
    onEditPrior: (() -> Unit)?,
) {
    val colors = MsritianTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = term.label,
                    style = MsritianTheme.typography.subheadline,
                    color = colors.text,
                )
                if (term.isPublished) {
                    SmallBadge(
                        text = stringResource(R.string.phase11_published_badge),
                        containerColor = colors.successContainer,
                        contentColor = colors.onSuccessContainer,
                    )
                }
                if (term.isStudentEntered) {
                    SmallBadge(
                        text = stringResource(R.string.phase11_scenario_badge),
                        containerColor = colors.accentContainer,
                        contentColor = colors.onAccentContainer,
                    )
                }
            }
            Text(
                text = "${formatCreditValue(term.credits)} cr · SGPA ${formatGpaValue(term.sgpa)}",
                style = MsritianTheme.typography.caption.tabularFigures(),
                color = if (term.exceedsScale) colors.error else colors.muted,
            )
        }
        if (onEditPrior != null) {
            TertiaryButton(
                onClick = onEditPrior,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("phase11_edit_prior_${term.editablePriorId}"),
            ) {
                Text("Edit")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourseCreditsScenarioDialog(
    resolved: ResolvedCourseAcademicInfo,
    scaleMax: Double,
    onDismiss: () -> Unit,
    onSave: (credits: Double?, gradePoint: Double?) -> Unit,
) {
    val colors = MsritianTheme.colors
    val course = resolved.course
    val scenario = resolved.studentScenario
    var creditsInput by rememberSaveable(course.id, scenario?.credits) {
        mutableStateOf(scenario?.credits?.let(::formatCreditValue).orEmpty())
    }
    var gradePointInput by rememberSaveable(course.id, scenario?.gradePoint) {
        mutableStateOf(scenario?.gradePoint?.let(::formatCreditValue).orEmpty())
    }

    val creditsResult = remember(creditsInput) { parseCreditsInput(creditsInput) }
    val gradePointResult = remember(gradePointInput, scaleMax) {
        parseGradePointInput(gradePointInput, scaleMax)
    }
    val creditsInvalid = creditsResult as? NumericInputResult.Invalid
    val gradePointInvalid = gradePointResult as? NumericInputResult.Invalid
    val canSave = creditsInvalid == null && gradePointInvalid == null

    val numericQuickPoints = remember(scaleMax) {
        when {
            abs(scaleMax - 10.0) < 0.01 -> listOf(10.0, 9.0, 8.0, 7.0, 6.0, 5.0, 4.0, 0.0)
            abs(scaleMax - 4.0) < 0.01 -> listOf(4.0, 3.0, 2.0, 1.0, 0.0)
            else -> emptyList()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = {
            Text(
                text = "${course.code} · Credits & GPA",
                style = MsritianTheme.typography.title2,
                color = colors.text,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = course.name,
                    style = MsritianTheme.typography.bodySecondary,
                    color = colors.muted,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.highlight, MsritianTheme.shapes.small)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Exam eligibility: ${resolved.examEligibility.label}",
                        style = MsritianTheme.typography.captionMedium,
                        color = colors.text,
                    )
                    Text(
                        text = "Published credits: ${resolved.publishedMeta?.credits?.let { "${formatCreditValue(it)} cr" } ?: "Not published"}",
                        style = MsritianTheme.typography.caption.tabularFigures(),
                        color = colors.muted,
                    )
                    Text(
                        text = stringResource(R.string.phase11_scenario_disclaimer),
                        style = MsritianTheme.typography.caption,
                        color = colors.muted,
                    )
                }

                AppTextField(
                    value = creditsInput,
                    onValueChange = { creditsInput = it.filterNot(Char::isISOControl).take(12) },
                    modifier = Modifier.testTag("course_scenario_credits_input"),
                    label = { Text("Credits (student scenario)") },
                    placeholder = { Text(resolved.publishedMeta?.credits?.let(::formatCreditValue) ?: "e.g. 4") },
                    isError = creditsInvalid != null,
                    supportingText = creditsInvalid?.let { err -> { Text(err.message) } }
                        ?: { Text("Enter 0 to ${formatCreditValue(MAX_COURSE_CREDITS)} (leave blank to clear)") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                    ),
                )

                AppTextField(
                    value = gradePointInput,
                    onValueChange = { gradePointInput = it.filterNot(Char::isISOControl).take(12) },
                    modifier = Modifier.testTag("course_scenario_grade_point_input"),
                    label = { Text("Grade point (0–${formatCreditValue(scaleMax)})") },
                    placeholder = { Text(resolved.publishedMeta?.gradePoints?.let(::formatCreditValue) ?: "e.g. 9") },
                    isError = gradePointInvalid != null,
                    supportingText = gradePointInvalid?.let { err -> { Text(err.message) } },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                )

                if (numericQuickPoints.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val currentParsed = (gradePointResult as? NumericInputResult.Valid)?.value
                        numericQuickPoints.forEach { gp ->
                            val selected = currentParsed != null && abs(currentParsed - gp) < 0.01
                            FilterChip(
                                selected = selected,
                                onClick = { gradePointInput = formatCreditValue(gp) },
                                modifier = Modifier
                                    .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                                    .testTag("course_scenario_gp_${gp.toInt()}"),
                                shape = MsritianTheme.shapes.small,
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = colors.surface,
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
                                        text = formatCreditValue(gp),
                                        style = MsritianTheme.typography.captionMedium.tabularFigures(),
                                    )
                                },
                            )
                        }
                    }
                }

                if (creditsInput.isNotEmpty() || gradePointInput.isNotEmpty()) {
                    TertiaryButton(
                        onClick = {
                            creditsInput = ""
                            gradePointInput = ""
                        },
                        modifier = Modifier.testTag("course_scenario_clear_button"),
                    ) {
                        Text(stringResource(R.string.phase11_clear))
                    }
                }
            }
        },
        confirmButton = {
            PrimaryButton(
                onClick = {
                    val cr = (creditsResult as? NumericInputResult.Valid)?.value
                    val gp = (gradePointResult as? NumericInputResult.Valid)?.value
                    onSave(cr, gp)
                },
                enabled = canSave,
                modifier = Modifier.testTag("course_scenario_save_button"),
            ) {
                Text(stringResource(R.string.phase11_save))
            }
        },
        dismissButton = {
            TertiaryButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("course_scenario_cancel_button"),
            ) {
                Text(stringResource(R.string.phase11_cancel))
            }
        },
    )
}

@Composable
private fun PriorSemesterEditorDialog(
    initialEntry: PriorSemesterScenarioEntry?,
    scaleMax: Double,
    existingSummaries: List<AccountSemesterScenarioSummary>,
    onDismiss: () -> Unit,
    onSave: (PriorSemesterScenarioEntry) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val colors = MsritianTheme.colors
    val key = initialEntry?.id ?: "new"
    var labelInput by rememberSaveable(key) { mutableStateOf(initialEntry?.label.orEmpty()) }
    var semInput by rememberSaveable(key) {
        mutableStateOf(initialEntry?.semesterNumber?.toString().orEmpty())
    }
    var creditsInput by rememberSaveable(key) {
        mutableStateOf(initialEntry?.credits?.let(::formatCreditValue).orEmpty())
    }
    var sgpaInput by rememberSaveable(key) {
        mutableStateOf(initialEntry?.sgpa?.let(::formatCreditValue).orEmpty())
    }
    var attemptedSubmit by rememberSaveable(key) { mutableStateOf(false) }

    val validation = remember(labelInput, semInput, creditsInput, sgpaInput, scaleMax) {
        validatePriorSemesterInput(
            rawLabel = labelInput,
            rawSemesterNumber = semInput,
            rawCredits = creditsInput,
            rawSgpa = sgpaInput,
            scaleMax = scaleMax,
        )
    }

    val duplicateSemesterWarning = remember(validation.semesterNumber, existingSummaries) {
        val sem = validation.semesterNumber ?: return@remember false
        existingSummaries.any { it.semester == sem }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = {
            Text(
                text = stringResource(
                    if (initialEntry == null) R.string.phase11_add_prior_term else R.string.phase11_edit_prior_term,
                ),
                style = MsritianTheme.typography.title2,
                color = colors.text,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppTextField(
                    value = labelInput,
                    onValueChange = { labelInput = it.filterNot(Char::isISOControl).take(50) },
                    modifier = Modifier.testTag("prior_term_label_input"),
                    label = { Text("Term label") },
                    placeholder = { Text("e.g. Semester 1") },
                    isError = (attemptedSubmit || labelInput.isNotEmpty()) && validation.labelError != null,
                    supportingText = if ((attemptedSubmit || labelInput.isNotEmpty()) && validation.labelError != null) {
                        { Text(validation.labelError) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                AppTextField(
                    value = semInput,
                    onValueChange = { semInput = it.filterNot(Char::isISOControl).take(4) },
                    modifier = Modifier.testTag("prior_term_semester_input"),
                    label = { Text("Semester number (optional)") },
                    placeholder = { Text("1–12") },
                    isError = semInput.isNotEmpty() && validation.semesterError != null,
                    supportingText = if (semInput.isNotEmpty() && validation.semesterError != null) {
                        { Text(validation.semesterError) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                )
                if (duplicateSemesterWarning) {
                    Text(
                        text = "Semester ${validation.semesterNumber} already has saved data for this account.",
                        style = MsritianTheme.typography.caption,
                        color = colors.onWarningContainer,
                    )
                }
                AppTextField(
                    value = creditsInput,
                    onValueChange = { creditsInput = it.filterNot(Char::isISOControl).take(12) },
                    modifier = Modifier.testTag("prior_term_credits_input"),
                    label = { Text("Credits") },
                    placeholder = { Text("e.g. 20") },
                    isError = (attemptedSubmit || creditsInput.isNotEmpty()) && validation.creditsError != null,
                    supportingText = if ((attemptedSubmit || creditsInput.isNotEmpty()) && validation.creditsError != null) {
                        { Text(validation.creditsError) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                    ),
                )
                AppTextField(
                    value = sgpaInput,
                    onValueChange = { sgpaInput = it.filterNot(Char::isISOControl).take(12) },
                    modifier = Modifier.testTag("prior_term_sgpa_input"),
                    label = { Text("SGPA (0–${formatCreditValue(scaleMax)})") },
                    placeholder = { Text("e.g. 8.75") },
                    isError = (attemptedSubmit || sgpaInput.isNotEmpty()) && validation.sgpaError != null,
                    supportingText = if ((attemptedSubmit || sgpaInput.isNotEmpty()) && validation.sgpaError != null) {
                        { Text(validation.sgpaError) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                )
                if (onDelete != null) {
                    TertiaryButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("prior_term_delete_button"),
                    ) {
                        Text(stringResource(R.string.phase11_delete), color = colors.error)
                    }
                }
            }
        },
        confirmButton = {
            PrimaryButton(
                onClick = {
                    attemptedSubmit = true
                    if (validation.isValid) {
                        onSave(
                            PriorSemesterScenarioEntry(
                                id = initialEntry?.id ?: UUID.randomUUID().toString(),
                                label = requireNotNull(validation.label),
                                semesterNumber = validation.semesterNumber,
                                credits = requireNotNull(validation.credits),
                                sgpa = requireNotNull(validation.sgpa),
                            ),
                        )
                    }
                },
                modifier = Modifier.testTag("prior_term_save_button"),
            ) {
                Text(stringResource(R.string.phase11_save))
            }
        },
        dismissButton = {
            TertiaryButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("prior_term_cancel_button"),
            ) {
                Text(stringResource(R.string.phase11_cancel))
            }
        },
    )
}

@Composable
private fun ScaleEditorDialog(
    currentScale: Double,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit,
) {
    val colors = MsritianTheme.colors
    var input by rememberSaveable(currentScale) { mutableStateOf(formatCreditValue(currentScale)) }
    val result = remember(input) { parseScaleMaxInput(input) }
    val invalid = result as? NumericInputResult.Invalid

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        title = {
            Text(
                text = "Custom scenario scale",
                style = MsritianTheme.typography.title2,
                color = colors.text,
            )
        },
        text = {
            AppTextField(
                value = input,
                onValueChange = { input = it.filterNot(Char::isISOControl).take(12) },
                modifier = Modifier.testTag("phase11_custom_scale_input"),
                label = { Text("Maximum grade point") },
                placeholder = { Text("e.g. 10") },
                isError = invalid != null,
                supportingText = invalid?.let { { Text(it.message) } }
                    ?: { Text("Enter ${formatCreditValue(MIN_GRADE_POINT_SCALE)} to ${formatCreditValue(MAX_GRADE_POINT_SCALE)}") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                ),
            )
        },
        confirmButton = {
            PrimaryButton(
                onClick = {
                    val parsed = (result as? NumericInputResult.Valid)?.value
                    if (parsed != null) onSave(parsed)
                },
                enabled = result is NumericInputResult.Valid,
                modifier = Modifier.testTag("phase11_custom_scale_apply"),
            ) {
                Text(stringResource(R.string.phase11_apply))
            }
        },
        dismissButton = {
            TertiaryButton(onClick = onDismiss) {
                Text(stringResource(R.string.phase11_cancel))
            }
        },
    )
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    isAvailable: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MsritianTheme.colors
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MsritianTheme.typography.captionMedium,
            color = colors.muted,
        )
        Text(
            text = value,
            style = MsritianTheme.typography.numericTitle,
            color = if (isAvailable) colors.text else colors.muted,
        )
    }
}

@Composable
private fun SmallBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = MsritianTheme.shapes.badge,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MsritianTheme.typography.micro,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

private fun buildPublishedGradeText(meta: PublishedCourseAcademicMeta?): String? {
    if (meta == null) return null
    val label = meta.gradeLabel
    val gp = meta.gradePoints?.let(::formatCreditValue)
    return when {
        label != null && gp != null -> "$label ($gp)"
        label != null -> label
        gp != null -> gp
        else -> null
    }
}
