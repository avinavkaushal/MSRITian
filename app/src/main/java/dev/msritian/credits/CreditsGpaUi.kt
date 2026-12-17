package dev.msritian.credits

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.BackHandler
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.msritian.ui.BackChevronGlyph
import dev.msritian.ui.GroupedCard
import dev.msritian.ui.Title
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.msritian.R
import dev.msritian.data.CourseSnapshot
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.ui.AppTextField
import dev.msritian.ui.GroupedListCard
import dev.msritian.ui.GroupedRow
import dev.msritian.ui.HairlineDivider
import dev.msritian.ui.MsritianTheme
import dev.msritian.ui.TertiaryButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.round

@Composable
private fun rememberAccountCreditsState(profileId: String): AccountCreditsState {
    if (LocalInspectionMode.current) {
        return AccountCreditsState(accountKey = resolveCreditAccountKey(profileId))
    }
    val context = LocalContext.current.applicationContext
    val dbName = PortalSyncEnvironment.databaseName()
    val initial = remember(context, profileId, dbName) {
        CreditsGpaStore.getAccountState(context, profileId)
    }
    val flow = remember(context, profileId, dbName) {
        CreditsGpaStore.observeAccountState(context, profileId)
    }
    val state by flow.collectAsStateWithLifecycle(initialValue = initial)
    return state
}

@Composable
internal fun ProfileGpa(profileId: String?, hasCourses: Boolean, onPredict: () -> Unit) {
    val colors = MsritianTheme.colors
    if (profileId != null) {
        val account = rememberAccountCreditsState(profileId)
        val history = account.examHistory?.terms.orEmpty()
        val semesters = account.publishedSemesters.values.sortedBy { it.semester }
        val overall = account.examHistory?.overall ?: account.publishedSemesters[profileId]?.cgpa
        var revealed by remember(profileId) { mutableStateOf(false) }
        LifecycleResumeEffect(profileId) { onPauseOrDispose { revealed = false } }
        GroupedCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Published records", Modifier.weight(1f), style = MsritianTheme.typography.headline)
                IconButton(onClick = { revealed = !revealed }) {
                    Icon(
                        painterResource(if (revealed) R.drawable.ic_hide_gpa else R.drawable.ic_show_gpa),
                        contentDescription = if (revealed) "Hide GPA records" else "Show GPA records",
                        tint = colors.accent,
                    )
                }
            }
            // Keep private values out of rendered text and accessibility while hidden.
            val mask = if (revealed) Modifier else Modifier.blur(5.dp).clearAndSetSemantics {
                contentDescription = "GPA records hidden"
            }
            Column(mask.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (revealed) {
                    Metric("Overall CGPA", overall)
                    if (history.isEmpty() && semesters.isEmpty()) {
                        Text("No semester results published yet.", color = colors.muted)
                    } else {
                        HistoryRow("Exam period", "SGPA", "CGPA")
                        if (history.isNotEmpty()) {
                            history.forEach { HistoryRow(it.period, formatGpaValue(it.sgpa), formatGpaValue(it.cgpa)) }
                        } else {
                            semesters.forEach {
                                HistoryRow("Semester ${it.semester ?: "—"}", formatGpaValue(it.sgpa), formatGpaValue(it.cgpa))
                            }
                        }
                    }
                } else {
                    HistoryRow("Overall CGPA", "", "••••")
                    HistoryRow("Semester", "••••", "••••")
                }
            }
        }
    }
    GroupedListCard {
        GroupedRow(
            title = stringResource(R.string.phase11_card_title),
            subtitle = if (hasCourses) "Predict grades, SGPA and CGPA" else "Sync courses to get started",
            onClick = onPredict,
            enabled = hasCourses,
            trailing = { BackChevronGlyph(colors.muted, Modifier.size(14.dp).rotate(180f)) },
        )
    }
}

@Composable
internal fun CreditsGpaPage(courses: List<CourseSnapshot>, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val profileId = courses.firstOrNull()?.course?.profileId ?: return
    val account = rememberAccountCreditsState(profileId)
    val colors = MsritianTheme.colors
    val type = MsritianTheme.typography
    val published = account.examHistory?.overall ?: account.publishedSemesters[profileId]?.cgpa
    // What-if inputs live only for the lifetime of this page. Credits persist per course.
    val roster = courses.map { it.course.id }
    var manual by rememberSaveable(roster) { mutableStateOf(IntArray(roster.size) { -1 }) }
    val scores = rememberSaveable(roster) { mutableStateOf(FloatArray(courses.size) { 35f }) }
    val rows = resolveSemesterCourses(courses, account, profileId)
    var priorOverride by rememberSaveable { mutableStateOf<String?>(null) }
    val previous = priorOverride ?: published?.let(::formatGpaValue).orEmpty()
    var carried by rememberSaveable { mutableStateOf(if (extractSemesterFromProfileId(profileId) == 1) "0" else "") }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val codes = remember(courses) { courses.map { it.course.code }.toSet() }
    val blocks = rows.map { it.course.predictionBlock(it.examEligibility) }
    val predictions = rows.mapIndexed { i, row ->
        val grade = when {
            blocks[i] == null -> predictGrade(requireNotNull(row.course.finalCie), scores.value[i].toDouble())
            blocks[i]?.manual == true -> AbsoluteGrade.entries.getOrNull(manual[i])
            else -> null
        }
        ForecastCourse(row.effectiveCredits, grade)
    }
    val result = forecast(predictions, parseFiniteInputNumber(carried), parseFiniteInputNumber(previous))
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = "Back to Profile" }) {
            BackChevronGlyph(colors.accent, Modifier.size(20.dp))
        }
        Title("Credits & GPA")
    }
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
    GroupedListCard {
        rows.forEachIndexed { i, row ->
            val course = row.course
            val open = expanded == course.id
            val see = scores.value[i].toDouble()
            val cie = course.finalCie?.let(::formatCreditValue) ?: "—"
            val label = predictions[i].grade?.let {
                if (blocks[i] != null) "Manual · ${it.letter}" else "SEE ${formatCreditValue(see)} · ${it.letter}"
            }
            if (i > 0) HairlineDivider()
            GroupedRow(
                title = course.name,
                subtitle = "${course.code} · CIE $cie" + (label?.let { " · $it" } ?: ""),
                onClick = { expanded = if (open) null else course.id },
                trailing = { key(course.id) { CreditPicker(row, codes) } },
            )
            if (open || blocks[i] != null) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                    val block = blocks[i]
                    if (block != null) {
                        Text(block.message, color = colors.muted, style = type.caption)
                        if (block.manual && row.effectiveCredits != 0.0) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AbsoluteGrade.entries.forEach { option ->
                                    val selected = manual[i] == option.ordinal
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            manual = manual.copyOf().also { it[i] = if (selected) -1 else option.ordinal }
                                        },
                                        label = { Text(option.letter) },
                                    )
                                }
                            }
                        }
                    } else ExamSlider(requireNotNull(course.finalCie), see) { new ->
                        scores.value = scores.value.copyOf().also { it[i] = new }
                    }
                }
            }
        }
    }
    Text("Before this semester", style = type.headline)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NumberField("Prior CGPA", previous, { priorOverride = it }, 10.0, Modifier.weight(1f))
        NumberField("Passed credits", carried, { carried = it }, 2000.0, Modifier.weight(1f))
    }
    Text("Check that prior CGPA excludes this semester. Failed credits affect SGPA only. SEE starts at 35/50. Predictions reset when you leave.",
        style = type.caption, color = colors.muted)
}

@Composable
private fun HistoryRow(term: String, sgpa: String, cgpa: String) {
    HairlineDivider()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Text(term, Modifier.weight(2f), style = MsritianTheme.typography.bodySecondary)
        Text(sgpa, Modifier.weight(1f), style = MsritianTheme.typography.numericBody)
        Text(cgpa, Modifier.weight(1f), style = MsritianTheme.typography.numericBody)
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
private fun ExamSlider(cie: Double, see: Double, onChange: (Float) -> Unit) {
    val type = MsritianTheme.typography
    val colors = MsritianTheme.colors
    val grade = requireNotNull(predictGrade(cie, see))
    val summary = "${formatCreditValue(see)} / 50 · Total ${formatCreditValue(cie + see)} · ${grade.letter}"
    Text("SEE $summary", style = type.headline, color = colors.accent)
    Slider(
        value = see.toFloat(),
        onValueChange = { onChange(round(it * 2f) / 2f) },
        valueRange = 0f..50f,
        colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
        modifier = Modifier.semantics { contentDescription = "Semester end marks"; stateDescription = summary },
    )
    Text("Minimum SEE for each grade · pass mark 17.5", style = type.caption, color = colors.muted)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AbsoluteGrade.entries.filter { it != AbsoluteGrade.F }.forEach { target ->
            val need = target.requiredSee(cie)
            FilterChip(
                selected = grade == target,
                enabled = need != null,
                onClick = { need?.let { onChange(it.toFloat()) } },
                label = { Text("${target.letter}  ${need?.let(::formatCreditValue) ?: "—"}") },
            )
        }
    }
}

@Composable
private fun NumberField(label: String, raw: String, change: (String) -> Unit, max: Double, modifier: Modifier = Modifier) {
    AppTextField(
        value = raw,
        onValueChange = change,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = raw.isNotBlank() && parseFiniteInputNumber(raw)?.let { it in 0.0..max } != true,
        modifier = modifier,
    )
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
            BackChevronGlyph(MsritianTheme.colors.accent, Modifier.size(14.dp).rotate(-90f))
        }
        val colors = MsritianTheme.colors
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = MsritianTheme.shapes.small,
            containerColor = if (colors.isDark) androidx.compose.ui.graphics.Color(0xFF303036) else colors.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.text.copy(alpha = .22f)),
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
                                withContext(Dispatchers.IO) {
                                    CreditsGpaStore.saveCourseScenario(context, course.profileId, course.code,
                                        credit.toDouble(), row.studentScenario?.gradePoint, codes)
                                }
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
