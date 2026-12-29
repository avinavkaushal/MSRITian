package dev.msritian.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.data.Assessment
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.MARKS_EPSILON
import dev.msritian.data.MarksCalculatorSlot
import dev.msritian.data.MarksScenario
import dev.msritian.data.MarksTargetEvaluation
import dev.msritian.data.MarksTargetStatus
import dev.msritian.data.Publication
import dev.msritian.data.applicableMarksComponents
import dev.msritian.data.availableMarksScenarios
import dev.msritian.data.buildMarksCalculatorSlots
import dev.msritian.data.defaultMarksScenario
import dev.msritian.data.defaultMarksTarget
import dev.msritian.data.evaluateMarksTarget
import dev.msritian.data.marksTargetPresets
import dev.msritian.data.parseMarksNumber
import dev.msritian.data.scenarioMaxScore
import dev.msritian.data.usesThreeTests
import kotlin.math.abs

private val StringMapSaver = Saver<MutableState<Map<String, String>>, List<String>>(
    save = { state -> state.value.entries.flatMap { listOf(it.key, it.value) } },
    restore = { list -> mutableStateOf(list.chunked(2).associate { (k, v) -> k to v }) },
)

@Composable
internal fun MarksSection(
    courses: List<CourseSnapshot>,
    onSelectCourse: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        courses.forEach { snapshot ->
            MarksCompactCard(
                snapshot = snapshot,
                onClick = { onSelectCourse(snapshot.course.id) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MarksCompactCard(
    snapshot: CourseSnapshot,
    onClick: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val course = snapshot.course

    GroupedCard(
        onClick = onClick,
        modifier = Modifier
            .tourEntry(QuickTourStep.MARKS).testTag("marks_card_${course.code}")
            .semantics { role = Role.Button },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        AcademicCardLayout(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (course.marksStale) {
                    Text(if (snapshot.assessments.isEmpty()) "Marks unavailable" else "Previous marks · refresh incomplete",
                        style = MsritianTheme.typography.caption, color = colors.muted)
                }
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
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FinalCieCircularGauge(
                    finalCie = course.finalCie,
                    maxCie = course.maxCie,
                    size = 38.dp,
                    strokeWidth = 3.5.dp,
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (course.finalCie != null) {
                            score(course.finalCie, course.maxCie)
                        } else {
                            "—"
                        },
                        style = MsritianTheme.typography.numericBody,
                        color = if (course.finalCie != null) colors.text else colors.muted,
                        textAlign = TextAlign.End,
                        modifier = Modifier.testTag("marks_card_score_${course.code}"),
                    )
                    if (course.finalCie == null) {
                        Text(
                            text = course.maxCie?.let { "Pending / ${number(it)}" } ?: "Pending",
                            style = MsritianTheme.typography.micro.tabularFigures(),
                            color = colors.muted,
                            textAlign = TextAlign.End,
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

@Composable
private fun FinalCieCircularGauge(
    finalCie: Double?,
    maxCie: Double?,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    strokeWidth: Dp = 3.5.dp,
) {
    val colors = MsritianTheme.colors
    val fraction = when {
        finalCie == null -> null
        finalCie == 0.0 -> 0f
        maxCie != null && maxCie > 0.0 -> (finalCie / maxCie).toFloat().coerceIn(0f, 1f)
        else -> null
    }

    Canvas(modifier.size(size).padding(strokeWidth)) {
        val strokePx = strokeWidth.toPx()
        if (finalCie == null) {
            drawArc(
                color = colors.control,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(
                    width = strokePx,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
                ),
            )
        } else {
            drawArc(
                color = colors.control,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = strokePx),
            )
            if (fraction != null && fraction > 0f) {
                drawArc(
                    color = colors.accent,
                    startAngle = -90f,
                    sweepAngle = fraction * 360f,
                    useCenter = false,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            } else if (fraction == null) {
                drawArc(
                    color = colors.accent.copy(alpha = 0.45f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokePx),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MarksCourseDetailScreen(
    preferredMethod: MarksScenario?,
    courseMethod: MarksScenario?,
    onCourseMethod: (MarksScenario?) -> Unit,
    snapshot: CourseSnapshot,
    syllabusSemester: Int? = null,
    onBack: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val course = snapshot.course

    val scenarios = remember(snapshot.assessments, course.maxCie) {
        availableMarksScenarios(snapshot.assessments, course.maxCie)
    }
    val initialScenario = remember(snapshot.assessments, preferredMethod, course.maxCie) {
        defaultMarksScenario(snapshot.assessments, preferredMethod, course.maxCie)
    }

    val effectiveScenario = courseMethod?.takeIf { it in scenarios } ?: initialScenario
    val includeCie3 = effectiveScenario.usesThreeTests()
    val visibleComponents = remember(snapshot.assessments, includeCie3) {
        applicableMarksComponents(snapshot.assessments, includeCie3 = includeCie3)
    }
    var pendingZeroIds by rememberSaveable(course.id, snapshot.assessments) {
        mutableStateOf<List<String>>(emptyList())
    }
    val calculatorSlots = remember(snapshot, effectiveScenario, pendingZeroIds) {
        buildMarksCalculatorSlots(snapshot, effectiveScenario, pendingZeroIds)
    }
    val scenarioMax = remember(calculatorSlots, effectiveScenario) {
        scenarioMaxScore(calculatorSlots, effectiveScenario)
    }
    val defaultTarget = remember(scenarioMax) { defaultMarksTarget(scenarioMax) }
    val defaultTargetText = remember(defaultTarget, scenarioMax) {
        if (scenarioMax > 0.0) number(defaultTarget) else ""
    }

    var targetInput by rememberSaveable(course.id) { mutableStateOf(defaultTargetText) }
    var targetCustomized by rememberSaveable(course.id) { mutableStateOf(false) }
    var lastScenarioMax by rememberSaveable(course.id) { mutableStateOf(scenarioMax) }
    val estimateInputsState = rememberSaveable(course.id, saver = StringMapSaver) {
        mutableStateOf(emptyMap())
    }
    var estimateInputs by estimateInputsState

    LaunchedEffect(scenarioMax) {
        if (!targetCustomized || abs(lastScenarioMax - scenarioMax) > 0.01) {
            targetInput = if (scenarioMax > 0.0) number(defaultMarksTarget(scenarioMax)) else ""
            targetCustomized = false
        }
        lastScenarioMax = scenarioMax
    }

    val displayedTarget = LocalTour.current?.let { number(35.0 + kotlin.math.round(it.motion.value * 6.0)) } ?: targetInput
    val parsedTarget = parseMarksNumber(displayedTarget)
    val parsedEstimates = remember(calculatorSlots, estimateInputs) {
        buildMap {
            for (slot in calculatorSlots) {
                if (slot.isLocked || slot.effectiveMax == null) continue
                val raw = estimateInputs[slot.id].orEmpty()
                val parsed = parseMarksNumber(raw)
                if (parsed != null) {
                    put(slot.id, parsed)
                } else if (raw.isNotBlank()) {
                    put(slot.id, Double.NaN)
                }
            }
        }
    }

    val evaluation = remember(calculatorSlots, effectiveScenario, parsedTarget, parsedEstimates) {
        evaluateMarksTarget(
            slots = calculatorSlots,
            scenario = effectiveScenario,
            target = parsedTarget,
            userEstimates = parsedEstimates,
        )
    }

    val hasActiveEstimateInput = estimateInputs.any { (id, value) ->
        value.isNotBlank() && calculatorSlots.any { it.id == id && !it.isLocked && it.effectiveMax != null }
    }
    val isModified = courseMethod != null ||
        targetCustomized ||
        hasActiveEstimateInput || pendingZeroIds.isNotEmpty()

    Row(verticalAlignment = Alignment.CenterVertically) {
        DetailBackButton(
            parent = AcademicsSection.MARKS.label,
            backDescription = "Back to marks",
            modifier = Modifier.testTag("marks_detail_back_button"),
            onBack = onBack,
        )
        syllabusSemester?.let { CourseSyllabusAction(course.code, it) }
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = course.code,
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
                    style = MsritianTheme.typography.captionMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        course.sourceDate?.let { date ->
            Text(
                text = "Updated $date",
                style = MsritianTheme.typography.caption,
                color = colors.muted,
            )
        }
    }

    Text(
        text = course.name,
        style = MsritianTheme.typography.title2,
        color = colors.text,
        modifier = Modifier.semantics { heading() },
    )

    if (course.marksStale) {
        Text(if (snapshot.assessments.isEmpty()) "Marks unavailable" else "Showing marks from a previous sync",
            style = MsritianTheme.typography.caption, color = colors.muted)
    }

    // Published Final CIE Card
    GroupedCard(
        modifier = Modifier.testTag("marks_detail_final_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FinalCieCircularGauge(
                finalCie = course.finalCie,
                maxCie = course.maxCie,
                size = 58.dp,
                strokeWidth = 5.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Published final",
                    style = MsritianTheme.typography.captionMedium,
                    color = colors.muted,
                )
                Text(
                    text = when {
                        course.finalCie != null -> score(course.finalCie, course.maxCie)
                        course.maxCie != null -> "Pending / ${number(course.maxCie)}"
                        else -> "Pending"
                    },
                    style = MsritianTheme.typography.numericHero,
                    color = if (course.finalCie != null) colors.text else colors.muted,
                    modifier = Modifier.testTag("marks_detail_final_value"),
                )
            }
        }
    }

    var calculatorExpanded by rememberSaveable(course.id) { mutableStateOf(false) }
    val canCollapse = course.finalCie != null && LocalTour.current == null
    MarksTargetCalculatorCard(
        components = visibleComponents.map { it.assessment },
        expanded = !canCollapse || calculatorExpanded,
        onToggleExpanded = if (canCollapse) { { calculatorExpanded = !calculatorExpanded } } else null,
        courseMaxCie = course.maxCie,
        scenarios = scenarios,
        selectedScenario = effectiveScenario,
        slots = calculatorSlots,
        scenarioMax = scenarioMax,
        targetInput = displayedTarget,
        estimateInputs = estimateInputs,
        evaluation = evaluation,
        isModified = isModified,
        onScenarioSelect = onCourseMethod,
        onTargetChange = { value, customized ->
            targetInput = value
            targetCustomized = customized
        },
        onToggleZero = { id ->
            pendingZeroIds = if (id in pendingZeroIds) pendingZeroIds - id else pendingZeroIds + id
            estimateInputs = estimateInputs - id
        },
        onEstimateChange = { slotId, value ->
            estimateInputs = if (value.isEmpty()) {
                estimateInputs - slotId
            } else {
                estimateInputs + (slotId to value)
            }
        },
        onReset = {
            onCourseMethod(null)
            val resetMax = scenarioMaxScore(
                buildMarksCalculatorSlots(snapshot, initialScenario),
                initialScenario,
            )
            targetInput = if (resetMax > 0.0) number(defaultMarksTarget(resetMax)) else ""
            targetCustomized = false
            pendingZeroIds = emptyList()
            estimateInputs = emptyMap()
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MarksCalculatorHeader(
    isModified: Boolean,
    onReset: () -> Unit,
    onCollapse: (() -> Unit)? = null,
) {
    val colors = MsritianTheme.colors
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (onCollapse == null) {
                Text("Target calculator", style = MsritianTheme.typography.headline, color = colors.text)
            } else {
                MarksCalculatorDisclosure(expanded = true, onClick = onCollapse)
            }
            Surface(
                shape = MsritianTheme.shapes.badge,
                color = colors.accentContainer,
                contentColor = colors.onAccentContainer,
            ) {
                Text(
                    text = "Estimate",
                    style = MsritianTheme.typography.micro,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        SliderResetAction(
            isModified, "Reset", Modifier.testTag("marks_calc_reset"),
            onClick = onReset,
        )
    }
}

@Composable
private fun MarksCalculatorDisclosure(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MsritianTheme.colors
    Row(
        modifier.heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Target calculator", style = MsritianTheme.typography.headline, color = colors.text)
        Spacer(Modifier.width(6.dp))
        BackChevronGlyph(colors.accentText, Modifier.size(16.dp).rotate(if (expanded) 270f else 180f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarksTargetCalculatorCard(
    components: List<Assessment>,
    expanded: Boolean,
    onToggleExpanded: (() -> Unit)?,
    courseMaxCie: Double?,
    scenarios: List<MarksScenario>,
    selectedScenario: MarksScenario,
    slots: List<MarksCalculatorSlot>,
    scenarioMax: Double,
    targetInput: String,
    estimateInputs: Map<String, String>,
    evaluation: MarksTargetEvaluation,
    isModified: Boolean,
    onScenarioSelect: (MarksScenario) -> Unit,
    onTargetChange: (value: String, customized: Boolean) -> Unit,
    onToggleZero: (String) -> Unit,
    onEstimateChange: (slotId: String, value: String) -> Unit,
    onReset: () -> Unit,
) {
    val colors = MsritianTheme.colors
    GroupedCard(
        modifier = Modifier.testTag("marks_target_calculator"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!expanded) {
            MarksCalculatorDisclosure(
                expanded = false,
                modifier = Modifier.fillMaxWidth(),
                onClick = requireNotNull(onToggleExpanded),
            )
            HairlineDivider()
            MarksComponentList(components, emptyList(), estimateInputs, evaluation, onToggleZero, onEstimateChange)
            return@GroupedCard
        }

        MarksCalculatorHeader(isModified, onReset, onCollapse = onToggleExpanded)

        if (scenarios.singleOrNull() != MarksScenario.DIRECT_SUM) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("marks_scenario_row"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                scenarios.forEach { scenario ->
                    val selected = scenario == selectedScenario
                    FilterChip(
                        selected = selected,
                        onClick = { onScenarioSelect(scenario) },
                        modifier = Modifier
                            .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                            .testTag("marks_scenario_${scenario.name.lowercase()}"),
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
                                text = scenario.label,
                                style = MsritianTheme.typography.captionMedium,
                            )
                        },
                    )
                }
            }
        }

        if (scenarioMax > 0.0) {
            MarksTargetControl(scenarioMax, targetInput, evaluation, onTargetChange)
        }

        HairlineDivider()
        MarksComponentList(components, slots, estimateInputs, evaluation, onToggleZero, onEstimateChange)

        MarksCalculationResultBox(
            evaluation = evaluation,
            slots = slots,
            scenario = selectedScenario,
        )

        val footnote = buildList {
            if (courseMaxCie != null && scenarioMax > 0.0 && abs(courseMaxCie - scenarioMax) > 0.01) {
                add("Estimate out of ${number(scenarioMax)} · Portal out of ${number(courseMaxCie)}")
            }
            if (evaluation.unknownMaxSlotCount > 0) {
                val n = evaluation.unknownMaxSlotCount
                add("$n ${if (n == 1) "component" else "components"} without max excluded")
            }
        }.joinToString(" · ")

        if (footnote.isNotEmpty()) {
            Text(
                text = footnote,
                style = MsritianTheme.typography.caption,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun MarksTargetControl(
    scenarioMax: Double,
    targetInput: String,
    evaluation: MarksTargetEvaluation,
    onTargetChange: (String, Boolean) -> Unit,
) {
    val target = (parseMarksNumber(targetInput) ?: 0.0).coerceIn(0.0, scenarioMax)
    val presets = remember(scenarioMax) { marksTargetPresets(scenarioMax) }
    val colors = MsritianTheme.colors
    val type = MsritianTheme.typography
    Column(Modifier.fillMaxWidth().tourAnchor(QuickTourStep.MARKS)) {
        if (LocalTour.current != null) {
            val needed = evaluation.singleOpenSlotRequired?.let { number(it) } ?: "—"
            Text("Example · Target $targetInput · Need $needed", style = type.headline)
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val decrease = (target - 1).coerceAtLeast(0.0)
            val increase = (target + 1).coerceAtMost(scenarioMax)
            SecondaryButton(
                onClick = { onTargetChange(number(decrease), true) },
                enabled = decrease < target,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(48.dp).semantics { contentDescription = "Decrease CIE target" },
            ) { Text("−", style = type.title2) }
            Column(
                Modifier.weight(1f, fill = false).padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Target out of ${number(scenarioMax)}", style = type.caption, color = colors.muted,
                    textAlign = TextAlign.Center)
                Text(number(target), style = type.numericHero, color = colors.text, textAlign = TextAlign.Center)
            }
            SecondaryButton(
                onClick = { onTargetChange(number(increase), true) },
                enabled = increase > target,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(48.dp).semantics { contentDescription = "Increase CIE target" },
            ) { Text("+", style = type.title2) }
        }
        GlassSlider(
            value = LocalTour.current?.let { 35f + it.motion.value * 6f } ?: target.toFloat(),
            valueRange = 0f..scenarioMax.toFloat(),
            onValueChange = { onTargetChange(number(kotlin.math.round(it * 2.0) / 2), true) },
            modifier = Modifier.semantics { contentDescription = "CIE target" },
        )
        if (presets.isNotEmpty()) {
            SegmentedControl(
                items = presets,
                selected = presets.firstOrNull { abs(it - target) < 0.01 },
                onSelect = { onTargetChange(number(it), abs(it - defaultMarksTarget(scenarioMax)) >= 0.01) },
                label = ::number,
                role = Role.RadioButton,
                fitLabels = true,
                modifier = Modifier.testTag("marks_target_presets"),
            )
        }
    }
}

@Composable
private fun MarksComponentList(
    components: List<Assessment>,
    slots: List<MarksCalculatorSlot>,
    estimateInputs: Map<String, String>,
    evaluation: MarksTargetEvaluation,
    onToggleZero: (String) -> Unit,
    onEstimateChange: (String, String) -> Unit,
) {
    val colors = MsritianTheme.colors
    val assessments = components.associateBy { it.key }
    val slotsById = slots.associateBy { it.id }
    val ids = (assessments.keys + slotsById.keys).toList()
    val lastOpenSlotId = ids.lastOrNull { id ->
        slotsById[id]?.let { !it.isLocked && it.effectiveMax != null } == true
    }
    Column(Modifier.testTag("marks_detail_components_card"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Components", style = MsritianTheme.typography.headline, color = colors.text)
        if (ids.isEmpty()) {
            Text("No applicable components recorded.", style = MsritianTheme.typography.bodySecondary,
                color = colors.muted)
        }
        ids.forEachIndexed { index, id ->
            if (index > 0) HairlineDivider()
            MarksComponentItem(
                assessment = assessments[id],
                slot = slotsById[id],
                rawEstimate = estimateInputs[id].orEmpty(),
                evaluation = evaluation,
                isLastOpenSlot = id == lastOpenSlotId,
                onToggleZero = { onToggleZero(id) },
                onEstimateChange = { value -> onEstimateChange(id, value) },
            )
        }
    }
}

@Composable
private fun MarksComponentItem(
    assessment: Assessment?,
    slot: MarksCalculatorSlot?,
    rawEstimate: String,
    evaluation: MarksTargetEvaluation,
    isLastOpenSlot: Boolean,
    onToggleZero: () -> Unit,
    onEstimateChange: (String) -> Unit,
) {
    val colors = MsritianTheme.colors
    val id = assessment?.key ?: requireNotNull(slot).id
    val label = assessment?.label ?: requireNotNull(slot).label
    val effectiveMax = slot?.effectiveMax
    val editable = slot?.isLocked == false && effectiveMax != null
    val zeroCanOpen = slot?.publishedMarks == 0.0 && effectiveMax != null
    val published = assessment?.publication == Publication.PUBLISHED || slot?.isLocked == true
    val parsed = parseMarksNumber(rawEstimate)
    val invalid = editable && rawEstimate.isNotBlank() &&
        (parsed == null || parsed < 0.0 || parsed > requireNotNull(effectiveMax) + MARKS_EPSILON)
    val required = evaluation.singleOpenSlotRequired?.takeIf { evaluation.singleOpenSlotId == id && editable }
    val subtitle = buildList {
        assessment?.category?.takeIf {
            it.isNotBlank() && !it.equals("CIE", ignoreCase = true) && !it.equals(label, ignoreCase = true)
        }?.let { add(it) }
        (assessment?.average ?: slot?.average)?.let { add("Class avg ${number(it)}") }
    }.joinToString(" · ")

    Column(Modifier.fillMaxWidth().testTag("marks_component_$id"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(label, style = MsritianTheme.typography.subheadline, color = colors.text)
                if (subtitle.isNotEmpty()) {
                    Text(subtitle, style = MsritianTheme.typography.caption.tabularFigures(), color = colors.muted)
                }
                when {
                    slot?.isSimulatedSlot == true -> SlotBadge("Simulated")
                    slot?.maxInferred == true && effectiveMax != null -> SlotBadge("Assumed /${number(effectiveMax)}")
                }
                if (editable) {
                    val hint = if (required != null) "Need ${number(required)} / ${number(requireNotNull(effectiveMax))}"
                    else "Max ${number(requireNotNull(effectiveMax))}"
                    Text(hint, style = MsritianTheme.typography.captionMedium.tabularFigures(),
                        color = if (required != null) colors.accentText else colors.muted)
                }
            }

            if (editable) {
                AppTextField(
                    value = rawEstimate,
                    onValueChange = onEstimateChange,
                    modifier = Modifier.weight(1f)
                        .testTag("marks_slot_input_$id")
                        .semantics { contentDescription = "$label estimate" },
                    textStyle = MsritianTheme.typography.numericBody,
                    placeholder = { Text("Estimate", style = MsritianTheme.typography.caption) },
                    isError = invalid,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = if (isLastOpenSlot) ImeAction.Done else ImeAction.Next,
                    ),
                )
            } else {
                Column(horizontalAlignment = Alignment.End) {
                    val mark = if (published) {
                        score(assessment?.marks ?: slot?.publishedMarks, assessment?.maximum ?: slot?.rawMaximum)
                    } else assessment?.publication?.label
                    if (mark != null) {
                        Text(mark, style = MsritianTheme.typography.numericBody,
                            color = if (published) colors.text else colors.muted, textAlign = TextAlign.End)
                    }
                    val note = when {
                        slot != null && effectiveMax == null -> "Max unknown"
                        !published && assessment?.maximum != null -> "Max ${number(assessment.maximum)}"
                        else -> null
                    }
                    if (note != null) {
                        Text(note, style = MsritianTheme.typography.caption.tabularFigures(),
                            color = colors.muted, textAlign = TextAlign.End)
                    }
                }
            }
        }
        if (invalid) {
            Text("Enter 0 to ${number(requireNotNull(effectiveMax))}.",
                style = MsritianTheme.typography.caption, color = colors.error)
        }
        if (zeroCanOpen) ZeroAssumption(requireNotNull(slot), onToggleZero)
    }
}

@Composable
private fun SlotBadge(text: String) {
    val colors = MsritianTheme.colors
    Surface(
        shape = MsritianTheme.shapes.badge,
        color = colors.highlight,
        contentColor = colors.muted,
    ) {
        Text(
            text = text,
            style = MsritianTheme.typography.micro,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun ZeroAssumption(slot: MarksCalculatorSlot, onToggle: () -> Unit) {
    val pending = !slot.isLocked
    if (pending) {
        val maximum = slot.rawMaximum?.let { "/${number(it)}" }.orEmpty()
        Text("Portal shows 0$maximum", style = MsritianTheme.typography.caption, color = MsritianTheme.colors.muted)
    }
    Text(
        if (pending) "This estimate leaves the zero open. Your saved mark stays unchanged."
        else "This estimate counts the zero. It could be a score or a mark awaiting upload.",
        style = MsritianTheme.typography.caption,
        color = MsritianTheme.colors.muted,
    )
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
            .testTag("marks_zero_${slot.id}")
            .toggleable(value = pending, role = Role.Checkbox, onValueChange = { onToggle() }),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Checkbox(checked = pending, onCheckedChange = null)
        Text("Treat as pending for this estimate", style = MsritianTheme.typography.bodySecondary)
    }
}

@Composable
private fun MarksCalculationResultBox(
    evaluation: MarksTargetEvaluation,
    slots: List<MarksCalculatorSlot>,
    scenario: MarksScenario,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    when (evaluation.status) {
        MarksTargetStatus.UNAVAILABLE -> {
            NoticeBanner(
                tone = NoticeTone.INFO,
                modifier = Modifier.testTag("marks_calc_result"),
            ) {
                Text("Component maxima unavailable.")
            }
        }
        MarksTargetStatus.INVALID_TARGET -> {
            NoticeBanner(
                tone = NoticeTone.INFO,
                modifier = Modifier.testTag("marks_calc_result"),
            ) {
                Text("Enter a target of 0 or higher.")
            }
        }
        MarksTargetStatus.INVALID_ESTIMATE -> {
            NoticeBanner(
                tone = NoticeTone.WARNING,
                modifier = Modifier.testTag("marks_calc_result"),
            ) {
                Text("Check estimates against their maxima.")
            }
        }
        MarksTargetStatus.ACHIEVED,
        MarksTargetStatus.IMPOSSIBLE,
        MarksTargetStatus.ACHIEVABLE -> {
            val goal = number(requireNotNull(evaluation.target))
            val scale = number(evaluation.scenarioMax)
            val base = number(evaluation.minPossible)
            val maximum = "${number(evaluation.maxPossible)}/$scale"
            val single = slots.firstOrNull { it.id == evaluation.singleOpenSlotId }
            val zeroes = slots.filter { it.publishedMarks == 0.0 && it.effectiveMax != null }
            val assumed = evaluation.userEstimateCount > 0
            val basis = when {
                assumed -> "with estimates"
                zeroes.any { !it.isLocked } -> "if pending"
                zeroes.size == 1 -> "counting zero"
                zeroes.isNotEmpty() -> "counting zeroes"
                else -> ""
            }
            val summary = when (evaluation.status) {
                MarksTargetStatus.ACHIEVED -> "Target met at $base/$scale"
                MarksTargetStatus.IMPOSSIBLE -> "Max $maximum"
                else -> if (single != null) {
                    val required = number(requireNotNull(evaluation.singleOpenSlotRequired))
                    val rawMax = number(requireNotNull(single.effectiveMax))
                    val component = if (single.publishedMarks == 0.0 && !assumed) "" else " in ${single.label}"
                    "Need $required/$rawMax$component"
                } else {
                    "Need ${number(requireNotNull(evaluation.combinedRequired))} points combined"
                }
            }
            val tone = when (evaluation.status) {
                MarksTargetStatus.ACHIEVED -> NoticeTone.SUCCESS
                MarksTargetStatus.IMPOSSIBLE -> NoticeTone.WARNING
                else -> NoticeTone.ACCENT
            }
            NoticeBanner(tone = tone, modifier = Modifier.testTag("marks_calc_result")) {
                Text(
                    text = "${listOf(summary, basis).filter { it.isNotEmpty() }.joinToString(" ")}.",
                    style = MsritianTheme.typography.subheadline,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                TertiaryButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.semantics {
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    },
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(if (expanded) "Hide math" else "Show math", style = MsritianTheme.typography.captionMedium)
                }
                if (expanded) {
                    val breakdown = when (evaluation.status) {
                        MarksTargetStatus.IMPOSSIBLE -> "$maximum maximum < $goal target"
                        MarksTargetStatus.ACHIEVED -> "$base/$scale ≥ $goal target"
                        else -> {
                            val needed = number(requireNotNull(evaluation.target) - evaluation.minPossible)
                            val source = when {
                                assumed -> "estimated"
                                slots.any { it.isTest && !it.isLocked } -> "base"
                                else -> "earned"
                            }
                            "$base $source + $needed needed = $goal target"
                        }
                    }
                    Text(breakdown, style = MsritianTheme.typography.bodySecondary.tabularFigures())
                    if (evaluation.status == MarksTargetStatus.ACHIEVABLE) {
                        Text("Maximum $maximum", style = MsritianTheme.typography.caption)
                    }
                    val tests = slots.filter { it.isTest && it.effectiveMax != null }
                    if (tests.size > 1) {
                        val labels = tests.joinToString(" + ") { it.label }
                        val rule = when (scenario) {
                            MarksScenario.AVG_2_TESTS -> "Tests = ($labels) ÷ 2"
                            MarksScenario.AVG_3_TESTS -> "Tests = ($labels) ÷ 3"
                            MarksScenario.BEST_2_OF_3 ->
                                "Average the best two of ${tests.joinToString { it.label }}"
                            MarksScenario.DIRECT_SUM -> "Tests = $labels"
                        }
                        Text(rule, style = MsritianTheme.typography.caption)
                    }
                }
            }
        }
    }
}
