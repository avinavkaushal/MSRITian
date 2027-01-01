package dev.msritian.credits

import dev.msritian.ui.stageDetail
import dev.msritian.ui.LocalTour
import dev.msritian.ui.QuickTourStep
import dev.msritian.ui.tourAnchor
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.alpha
import dev.msritian.ui.AppFilterChip
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.msritian.ui.BackChevronGlyph
import dev.msritian.ui.GroupedCard
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.msritian.R
import dev.msritian.data.CourseSnapshot
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.ui.GroupedListCard
import androidx.compose.ui.text.font.FontWeight
import dev.msritian.ui.HairlineDivider
import dev.msritian.ui.MsritianTheme
import dev.msritian.ui.TertiaryButton
import kotlinx.coroutines.launch
import kotlin.math.round

@Composable
internal fun rememberCreditsView(profileId: String): State<CreditsView?> {
    val context = LocalContext.current.applicationContext
    return key(profileId, PortalSyncEnvironment.databaseName()) {
        val flow = remember(context) { CreditsGpaStore.observe(context, profileId) }
        flow.collectAsStateWithLifecycle(initialValue = null)
    }
}

@Composable
private fun rememberAccountCreditsState(
    profileId: String,
    statusModifier: Modifier = Modifier,
    credits: State<CreditsView?>? = null,
): AccountCreditsState? {
    if (LocalInspectionMode.current) {
        return AccountCreditsState(accountKey = resolveCreditAccountKey(profileId))
    }
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val view = (credits ?: rememberCreditsView(profileId)).value
    if (view == null) {
        Text("Loading GPA records…", statusModifier, color = MsritianTheme.colors.muted)
        return null
    }
    if (view.status.failed) {
        GroupedCard(modifier = statusModifier) {
            Text(when (view.status) {
                CreditsStatus.UNSUPPORTED -> "These GPA records need a newer app version."
                CreditsStatus.CORRUPT -> "GPA records couldn’t be verified. The file has been kept."
                CreditsStatus.WRITE_FAILED -> "GPA changes couldn’t be confirmed. Reload and check your entries."
                else -> "GPA records are unavailable. Reload before editing."
            })
            var retrying by remember { mutableStateOf(false) }
            TertiaryButton(enabled = !retrying, onClick = {
                retrying = true
                scope.launch {
                    try { CreditsGpaStore.retry(context) } finally { retrying = false }
                }
            }) { Text("Retry loading GPA") }
        }
        return null
    }
    return view.account
}

@Composable
internal fun ProfileGpa(profileId: String?, credits: State<CreditsView?>? = null) {
    val colors = MsritianTheme.colors
    if (profileId != null) {
        val sample = LocalTour.current != null || LocalInspectionMode.current
        val records = if (sample) null else credits ?: rememberCreditsView(profileId)
        val loading = !sample && (records?.value == null || records.value?.status == CreditsStatus.LOADING)
        // The masked rows have identical geometry before and after the first store emission.
        val account = when {
            sample -> AccountCreditsState("sample")
            loading -> null
            else -> rememberAccountCreditsState(profileId, credits = records) ?: return
        }
        var revealed by remember(profileId, loading) { mutableStateOf(false) }
        LifecycleResumeEffect(profileId) { onPauseOrDispose { revealed = false } }
        GroupedCard(
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Published records", Modifier.weight(1f), style = MsritianTheme.typography.headline)
                TextButton(
                    enabled = !loading,
                    onClick = { revealed = !revealed },
                    modifier = Modifier.semantics {
                        contentDescription = when {
                            loading -> "Loading GPA records"
                            revealed -> "Hide GPA records"
                            else -> "Show GPA records"
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.accentText),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Icon(painterResource(if (revealed) R.drawable.ic_hide_gpa else R.drawable.ic_show_gpa),
                        contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (revealed) "Hide" else "Show")
                }
            }
            // Keep private values out of rendered text and accessibility while hidden.
            val mask = if (revealed) Modifier else Modifier.clearAndSetSemantics {
                contentDescription = "GPA records hidden"
            }
            Column(mask.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column {
                    Text("Overall CGPA", style = MsritianTheme.typography.caption, color = colors.textSecondary)
                    Text(
                        if (revealed) formatGpaValue(account?.examHistory?.overall ?: account?.publishedSemesters?.get(profileId)?.cgpa) else "••••",
                        style = MsritianTheme.typography.numericTitle.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                    )
                }
                if (revealed && account != null) {
                    val history = account.examHistory?.terms.orEmpty()
                    val semesters = account.publishedSemesters.values.sortedBy { it.semester }
                    if (history.isEmpty() && semesters.isEmpty()) {
                        Text("No semester results published yet.", color = colors.muted)
                    } else {
                        HistoryRow("Exam period", "SGPA", "CGPA", header = true)
                        if (history.isNotEmpty()) {
                            history.forEach { HistoryRow(it.period, formatGpaValue(it.sgpa), formatGpaValue(it.cgpa)) }
                        } else {
                            semesters.forEach {
                                HistoryRow("Semester ${it.semester ?: "—"}", formatGpaValue(it.sgpa), formatGpaValue(it.cgpa))
                            }
                        }
                    }
                } else {
                    HistoryRow("Exam period", "SGPA", "CGPA", header = true)
                    HistoryRow("Semester", "••••", "••••")
                }
            }
        }
    }
}

@Composable
internal fun CreditsGpaPage(
    courses: List<CourseSnapshot>,
    onBack: () -> Unit,
    list: LazyListState? = null,
    padding: PaddingValues = PaddingValues(0.dp),
    credits: State<CreditsView?>? = null,
    offscreen: () -> Boolean = { false },
) {
    val profileId = courses.firstOrNull()?.course?.profileId ?: return
    val preview = LocalTour.current
    if (dev.msritian.ui.LocalPageControls.current == null) dev.msritian.ui.DetailPageHeader(
        stringResource(R.string.academics_segment_marks), stringResource(R.string.phase11_card_title),
        stringResource(R.string.gpa_back_marks), onBack,
    )
    val account = if (preview == null) rememberAccountCreditsState(profileId, Modifier.padding(padding), credits) ?: return else AccountCreditsState("sample")
    val colors = MsritianTheme.colors
    val type = MsritianTheme.typography
    val context = LocalContext.current.applicationContext
    val rows = remember(courses, account, profileId) { resolveSemesterCourses(courses, account, profileId) }
    val semester = extractSemesterFromProfileId(profileId)
    val history = account.examHistory
    val previous = history?.overall
    val carried = when {
        semester == 1 -> 0.0
        semester != null && history != null && history.terms.size == semester - 1 &&
            history.terms.all { it.earnedCredits != null } -> history.terms.sumOf { requireNotNull(it.earnedCredits) }
        else -> null
    }
    val roster = remember(rows) { rows.map { it.course.id } }
    val manual = remember(rows) {
        rows.map { row -> AbsoluteGrade.entries.find { it.name == row.studentScenario?.manualGrade } }
    }
    // Only an active drag is speculative. After release render the committed flow,
    // including when a failed write and a later successful edit are conflated.
    val drafts = remember(profileId, roster) { rows.map { mutableStateOf<Float?>(null) } }
    fun exam(i: Int) = preview?.let { 35.0 + round(it.motion.value * 16.0) / 2 }
        ?: drafts[i].value?.toDouble() ?: rows[i].studentScenario?.seeTarget ?: 35.0
    val codes = remember(courses) { courses.map { it.course.code }.toSet() }
    val blocks = remember(rows) { rows.map { it.course.predictionBlock(it.examEligibility) } }
    val predictions = rows.mapIndexed { i, row ->
        val grade = when {
            blocks[i] == null -> predictGrade(requireNotNull(row.course.finalCie), exam(i))
            blocks[i]?.manual == true -> manual[i]
            else -> null
        }
        ForecastCourse(if (preview == null) row.effectiveCredits else 4.0, grade)
    }
    val result = forecast(predictions, carried, previous)
    @Composable
    fun Summary() {
        Surface(shape = MsritianTheme.shapes.card, color = colors.accentContainer, contentColor = colors.onAccentContainer) {
            Row(Modifier.fillMaxWidth().padding(16.dp)) {
                Metric("Est. SGPA", result.sgpa, Modifier.weight(1f))
                Metric("Est. CGPA", result.cgpa, Modifier.weight(1f))
            }
        }
        Text("Absolute grading · CIE minimum 20/50. Attendance rules still apply. Relative grades can vary.",
            style = type.bodySecondary, color = colors.muted)
        if (result.incomplete > 0) Text("Complete ${result.incomplete} of ${rows.size} courses for a forecast. Enter 0 for non-credit courses.",
            style = type.caption, color = colors.muted)
        if (carried == null || (carried > 0 && previous == null)) {
            Text("CGPA needs prior results and earned credits from sync.", style = type.caption, color = colors.muted)
        }
    }

    @Composable
    fun CourseRow(i: Int, row: ResolvedCourseAcademicInfo) {
        key(row.course.id) {
            val course = row.course
            fun save() {
                val score = drafts[i].value ?: return
                drafts[i].value = null
                if (preview == null) CreditsGpaStore.saveTarget(
                    context, profileId, course.code, score.toDouble(), null, TargetEdit.SEE,
                )
            }
            DisposableEffect(profileId, roster) { onDispose { save() } }
            val see = exam(i)
            val cie = course.finalCie?.let(::formatCreditValue) ?: "—"
            val maximum = course.maxCie?.let(::formatCreditValue) ?: "—"
            GroupedListCard {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(course.code, style = type.caption, color = colors.muted)
                        Text(course.name, style = type.headline)
                        Text("CIE $cie / $maximum", style = type.body, fontWeight = FontWeight.SemiBold)
                    }
                    if (preview == null) key(course.id) { CreditPicker(row, codes) } else Text("4 cr")
                }
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    val block = blocks[i]
                    if (block != null) {
                        Text(block.message, color = colors.muted, style = type.caption)
                        if (block.manual && row.effectiveCredits != 0.0) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                AbsoluteGrade.entries.forEach { option ->
                                    val selected = manual[i] == option
                                    AppFilterChip(
                                        selected = selected,
                                        onClick = {
                                            if (preview == null) CreditsGpaStore.saveTarget(
                                                context, profileId, course.code, null,
                                                option.name, TargetEdit.TOGGLE_GRADE,
                                            )
                                        },
                                        label = { Text(option.letter) },
                                    )
                                }
                            }
                        }
                    } else ExamSlider(
                        requireNotNull(course.finalCie), see, preview != null || row.effectiveCredits != null, { save() },
                    ) { new ->
                        drafts[i].value = new
                    }
                }
            }
        }
    }
    if (list == null) {
        // Quick Tour provides its own scrolling column and anchor measurement.
        Summary()
        rows.forEachIndexed { i, row -> CourseRow(i, row) }
    } else {
        // The dashboard already reserves a frame before the slide. Lay out the summary
        // and first course in that frame. Never truncate a restored or visible page.
        val count = if (stageDetail(list, offscreen)) minOf(1, rows.size) else rows.size
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = list,
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { Summary() } }
            items(count, key = { rows[it].course.id }) { i -> CourseRow(i, rows[i]) }
        }
    }
}

@Composable
private fun HistoryRow(term: String, sgpa: String, cgpa: String, header: Boolean = false) {
    val type = MsritianTheme.typography
    val colors = MsritianTheme.colors
    val termStyle = if (header) type.captionMedium else type.bodySecondary
    val valueStyle = if (header) type.captionMedium else type.numericBody
    val ink = if (header) colors.textSecondary else colors.textPrimary
    HairlineDivider()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Text(term, Modifier.weight(2f), style = termStyle, color = ink)
        Text(sgpa, Modifier.weight(1f), style = valueStyle, color = ink)
        Text(cgpa, Modifier.weight(1f), style = valueStyle, color = ink)
    }
}

@Composable
private fun Metric(label: String, value: Double?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MsritianTheme.typography.captionMedium)
        Text(formatGpaValue(value), style = MsritianTheme.typography.numericTitle)
    }
}

@Composable
private fun ExamSlider(cie: Double, see: Double, hasCredits: Boolean, finish: () -> Unit, onChange: (Float) -> Unit) {
    val type = MsritianTheme.typography
    val colors = MsritianTheme.colors
    val grade = requireNotNull(predictGrade(cie, see))
    val score = "${formatCreditValue(see)}/50"
    val gradeArticle = if (grade in listOf(AbsoluteGrade.O, AbsoluteGrade.A_PLUS, AbsoluteGrade.A)) "an" else "a"
    val summary = if (grade == AbsoluteGrade.F) "At $score in SEE, you would fail"
    else "Score $score in SEE for $gradeArticle ${grade.letter}"
    val context = LocalContext.current.applicationContext
    val hint = stringResource(R.string.gpa_set_credits_hint)
    val toast = remember(context, hint) {
        lazy { android.widget.Toast.makeText(context, hint, android.widget.Toast.LENGTH_SHORT) }
    }
    DisposableEffect(hasCredits, toast) { onDispose { if (toast.isInitialized()) toast.value.cancel() } }
    Column(Modifier.tourAnchor(QuickTourStep.GPA)) {
        Text(summary, style = type.headline, color = colors.accentText)
        Box {
            dev.msritian.ui.GlassSlider(
                value = LocalTour.current?.let { 35f + it.motion.value * 8f } ?: see.toFloat(),
                onValueChange = { if (hasCredits) onChange(round(it * 2f) / 2f) },
                valueRange = 0f..50f,
                enabled = hasCredits,
                onValueChangeFinished = finish,
                modifier = if (hasCredits) Modifier.semantics {
                    contentDescription = "Semester end marks"
                    stateDescription = summary
                } else Modifier.alpha(.5f).clearAndSetSemantics { },
            )
            if (!hasCredits) {
                Box(Modifier.matchParentSize()
                    .semantics { contentDescription = hint }
                    .clickable { toast.value.show() }
                    .pointerInput(toast) {
                        detectHorizontalDragGestures(onDragStart = { toast.value.show() }) { _, _ -> }
                    })
            }
        }
    }
    Text("SEE marks needed (out of 50)", style = type.captionMedium, color = colors.textSecondary)
    val targets = remember(cie) {
        gradeTargets(cie).map { (target, need) ->
            val value = need?.let(::formatCreditValue) ?: "—"
            Triple(target, need, "${target.letter} · $value" + if (need == PASS_MINIMUM_SEE) " (pass)" else "")
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        targets.forEach { (target, need, label) ->
            AppFilterChip(
                selected = grade == target,
                enabled = need != null,
                onClick = {
                    if (!hasCredits) toast.value.show()
                    else need?.let { onChange(it.toFloat()); finish() }
                },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun CreditPicker(row: ResolvedCourseAcademicInfo, codes: Set<String>) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val course = row.course
    Box {
        TertiaryButton(enabled = !saving, onClick = { open = true }) {
            Text(row.effectiveCredits?.let { "${formatCreditValue(it)} cr" } ?: "Set credits")
            BackChevronGlyph(MsritianTheme.colors.accentText, Modifier.size(14.dp).rotate(-90f))
        }
        val colors = MsritianTheme.colors
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = MsritianTheme.shapes.small,
            containerColor = colors.surfaceElevated,
            border = colors.cardStroke,
        ) {
            for (credit in 0..4) {
                DropdownMenuItem(
                    text = { Text(if (credit == 1) "1 credit" else "$credit credits") },
                    trailingIcon = { if (row.effectiveCredits == credit.toDouble()) Text("✓") },
                    onClick = {
                        open = false
                        saving = true
                        scope.launch {
                            try {
                                CreditsGpaStore.setCredits(context, course.profileId, course.code, credit.toDouble(), codes)
                            } catch (_: java.io.IOException) {
                                android.widget.Toast.makeText(context, "Couldn’t save credits", android.widget.Toast.LENGTH_SHORT).show()
                            } finally {
                                saving = false
                            }
                        }
                    },
                )
            }
        }
    }
}
