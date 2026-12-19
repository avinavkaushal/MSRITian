package dev.msritian.ui

import androidx.compose.foundation.Canvas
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
import dev.msritian.data.ApplicableMarksComponent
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
import dev.msritian.data.singleTestLab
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
                color = colors.border,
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
                color = colors.border,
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
    snapshot: CourseSnapshot,
    onBack: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val course = snapshot.course

    val scenarios = remember(snapshot.assessments) { availableMarksScenarios(snapshot.assessments) }
    val isSingleTestLab = remember(snapshot.assessments) { singleTestLab(snapshot.assessments) != null }
    val initialScenario = remember(snapshot.assessments) { defaultMarksScenario(snapshot.assessments) }

    var selectedScenario by rememberSaveable(course.id) { mutableStateOf(initialScenario) }
    val effectiveScenario = if (selectedScenario in scenarios) selectedScenario else initialScenario
    LaunchedEffect(effectiveScenario) {
        if (selectedScenario != effectiveScenario) {
            selectedScenario = effectiveScenario
        }
    }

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
    val isModified = effectiveScenario != initialScenario ||
        targetCustomized ||
        hasActiveEstimateInput || pendingZeroIds.isNotEmpty()

    Row(verticalAlignment = Alignment.CenterVertically) {
        TertiaryButton(
            onClick = onBack,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            modifier = Modifier.testTag("marks_detail_back_button"),
        ) {
            BackChevronGlyph(tint = colors.accent, modifier = Modifier.size(16.dp))
            Text(AcademicsSection.MARKS.label, color = colors.accent, modifier = Modifier.padding(start = 6.dp))
        }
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

    // Applicable Components List
    MarksComponentsCard(
        components = visibleComponents,
    )

    // Interactive Target Calculator
    MarksTargetCalculatorCard(
        courseMaxCie = course.maxCie,
        scenarios = scenarios,
        isSingleTestLab = isSingleTestLab,
        selectedScenario = effectiveScenario,
        slots = calculatorSlots,
        scenarioMax = scenarioMax,
        targetInput = displayedTarget,
        estimateInputs = estimateInputs,
        evaluation = evaluation,
        isModified = isModified,
        onScenarioSelect = { scenario ->
            selectedScenario = scenario
        },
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
            selectedScenario = initialScenario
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

@Composable
private fun MarksComponentsCard(
    components: List<ApplicableMarksComponent>,
) {
    val colors = MsritianTheme.colors

    GroupedCard(
        modifier = Modifier.testTag("marks_detail_components_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Components",
            style = MsritianTheme.typography.headline,
            color = colors.text,
        )

        if (components.isEmpty()) {
            Text(
                text = "No applicable components recorded.",
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )
        } else {
            components.forEachIndexed { index, item ->
                if (index > 0) HairlineDivider()
                val assessment = item.assessment
                val subtitle = buildList {
                    if (assessment.category.isNotBlank() &&
                        !assessment.category.equals("CIE", ignoreCase = true) &&
                        !assessment.category.equals(assessment.label, ignoreCase = true)
                    ) {
                        add(assessment.category)
                    }
                    assessment.average?.let { avg -> add("Class avg ${number(avg)}") }
                }.joinToString(" · ")

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("marks_component_${assessment.key}")
                        .semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = assessment.label,
                            style = MsritianTheme.typography.subheadline,
                            color = colors.text,
                        )
                        if (subtitle.isNotEmpty()) {
                            Text(
                                text = subtitle,
                                style = MsritianTheme.typography.caption.tabularFigures(),
                                color = colors.muted,
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        val isPublished = assessment.publication == Publication.PUBLISHED
                        Text(
                            text = if (isPublished) {
                                score(assessment.marks, assessment.maximum)
                            } else {
                                assessment.publication.label
                            },
                            style = MsritianTheme.typography.numericBody,
                            color = if (isPublished) colors.text else colors.muted,
                            textAlign = TextAlign.End,
                        )
                        if (!isPublished && assessment.maximum != null) {
                            Text(
                                text = "Max ${number(assessment.maximum)}",
                                style = MsritianTheme.typography.caption.tabularFigures(),
                                color = colors.muted,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MarksCalculatorHeader(isModified: Boolean, onReset: () -> Unit) {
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
            Text(
                text = "Target calculator",
                style = MsritianTheme.typography.headline,
                color = colors.text,
            )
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
        if (isModified) {
            TertiaryButton(
                onClick = onReset,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("marks_calc_reset"),
            ) {
                Text("Reset")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarksTargetCalculatorCard(
    courseMaxCie: Double?,
    scenarios: List<MarksScenario>,
    isSingleTestLab: Boolean,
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
    val parsedTarget = parseMarksNumber(targetInput)
    val targetInvalid = targetInput.isNotBlank() && (parsedTarget == null || parsedTarget < 0.0)
    val presets = remember(scenarioMax) { marksTargetPresets(scenarioMax) }

    GroupedCard(
        modifier = Modifier.testTag("marks_target_calculator"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MarksCalculatorHeader(isModified, onReset)

        if (!isSingleTestLab && scenarios.size == 1 && slots.isNotEmpty()) {
            Text("Direct sum", style = MsritianTheme.typography.caption, color = colors.muted)
        }
        if (scenarios.size > 1) {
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
                                text = scenario.label,
                                style = MsritianTheme.typography.captionMedium,
                            )
                        },
                    )
                }
            }
        }

        if (scenarioMax > 0.0) {
            if (presets.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    presets.forEach { preset ->
                        val selected = parsedTarget != null && abs(parsedTarget - preset) < 0.01
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onTargetChange(
                                    number(preset),
                                    abs(preset - defaultMarksTarget(scenarioMax)) >= 0.01,
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                                .testTag("marks_target_preset_${number(preset)}"),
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
                                    text = "${number(preset)}/${number(scenarioMax)}",
                                    style = MsritianTheme.typography.captionMedium.tabularFigures(),
                                )
                            },
                        )
                    }
                }
            }

            Column(Modifier.tourAnchor(QuickTourStep.MARKS)) {
                if (LocalTour.current != null) {
                    val needed = evaluation.singleOpenSlotRequired?.let { number(it) } ?: "—"
                    Text("Example · Target $targetInput · Need $needed", style = MsritianTheme.typography.headline)
                }
                GlassSlider(
                    value = LocalTour.current?.let { 35f + it.motion.value * 6f } ?: (parsedTarget ?: 0.0).coerceIn(0.0, scenarioMax).toFloat(),
                    valueRange = 0f..scenarioMax.toFloat(),
                    onValueChange = { onTargetChange(number(kotlin.math.round(it * 2.0) / 2), true) },
                    modifier = Modifier.semantics { contentDescription = "CIE target" },
                )
            }
            AppTextField(
                value = targetInput,
                onValueChange = { onTargetChange(it, true) },
                modifier = Modifier.testTag("marks_target_input"),
                label = { Text("Target (out of ${number(scenarioMax)})") },
                placeholder = { Text(number(defaultMarksTarget(scenarioMax))) },
                isError = targetInvalid,
                supportingText = if (targetInvalid) {
                    { Text("Enter a number of 0 or higher.") }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                ),
            )
        }

        if (slots.isNotEmpty()) {
            val lastOpenSlotId = remember(slots) {
                slots.lastOrNull { !it.isLocked && it.effectiveMax != null }?.id
            }
            HairlineDivider()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                slots.forEach { slot ->
                    if (slot.publishedMarks == 0.0 && slot.effectiveMax != null) {
                        ZeroAssumption(slot, onToggleZero)
                        if (slot.isLocked) return@forEach
                    }
                    CalculatorSlotItem(
                        slot = slot,
                        rawEstimate = estimateInputs[slot.id].orEmpty(),
                        evaluation = evaluation,
                        isLastOpenSlot = slot.id == lastOpenSlotId,
                        onEstimateChange = { value -> onEstimateChange(slot.id, value) },
                    )
                }
            }
        }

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
private fun ZeroAssumption(slot: MarksCalculatorSlot, onToggle: (String) -> Unit) {
    val pending = !slot.isLocked
    val maximum = slot.rawMaximum?.let { "/${number(it)}" }.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(slot.label, style = MsritianTheme.typography.subheadline)
        Text("Portal shows 0$maximum", style = MsritianTheme.typography.bodySecondary)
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
                .toggleable(value = pending, role = Role.Checkbox, onValueChange = { onToggle(slot.id) }),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Checkbox(checked = pending, onCheckedChange = null)
            Text("Treat as pending for this estimate", style = MsritianTheme.typography.bodySecondary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalculatorSlotItem(
    slot: MarksCalculatorSlot,
    rawEstimate: String,
    evaluation: MarksTargetEvaluation,
    isLastOpenSlot: Boolean,
    onEstimateChange: (String) -> Unit,
) {
    val colors = MsritianTheme.colors

    if (slot.isLocked) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("marks_slot_locked_${slot.id}"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = slot.label,
                    style = MsritianTheme.typography.bodySecondary,
                    color = colors.text,
                )
                SlotBadge("Imported")
                if (slot.effectiveMax == null) {
                    SlotBadge("Max unknown")
                } else if (slot.maxInferred) {
                    SlotBadge("Assumed /${number(slot.effectiveMax)}")
                }
            }
            Text(
                text = score(slot.publishedMarks, slot.rawMaximum),
                style = MsritianTheme.typography.numericBody,
                color = colors.text,
                textAlign = TextAlign.End,
            )
        }
        return
    }

    val effectiveMax = slot.effectiveMax
    if (effectiveMax == null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("marks_slot_unknown_${slot.id}"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = slot.label,
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )
            Text(
                text = "Max unknown",
                style = MsritianTheme.typography.caption,
                color = colors.muted,
            )
        }
        return
    }

    val parsed = parseMarksNumber(rawEstimate)
    val invalid = rawEstimate.isNotBlank() &&
        (parsed == null || parsed < 0.0 || parsed > effectiveMax + MARKS_EPSILON)
    val hintText = when {
        parsed != null && !invalid -> "Est. ${number(parsed)} / ${number(effectiveMax)}"
        evaluation.singleOpenSlotId == slot.id && evaluation.singleOpenSlotRequired != null ->
            "Need ${number(evaluation.singleOpenSlotRequired)} / ${number(effectiveMax)}"
        else -> "Max ${number(effectiveMax)}"
    }
    val hintIsAccent = (parsed != null && !invalid) ||
        (evaluation.singleOpenSlotId == slot.id && evaluation.singleOpenSlotRequired != null)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("marks_slot_open_${slot.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = slot.label,
                    style = MsritianTheme.typography.bodySecondary,
                    color = colors.text,
                )
                if (slot.isSimulatedSlot || slot.maxInferred) {
                    SlotBadge(
                        text = if (slot.isSimulatedSlot) "Simulated" else "Assumed /${number(effectiveMax)}",
                    )
                }
            }
            Text(
                text = hintText,
                style = MsritianTheme.typography.captionMedium.tabularFigures(),
                color = if (hintIsAccent) colors.accent else colors.muted,
            )
        }

        AppTextField(
            value = rawEstimate,
            onValueChange = onEstimateChange,
            modifier = Modifier.testTag("marks_slot_input_${slot.id}"),
            label = { Text("${slot.label} estimate (0–${number(effectiveMax)})") },
            isError = invalid,
            supportingText = if (invalid) {
                { Text("Enter 0 to ${number(effectiveMax)}.") }
            } else {
                null
            },
            trailingIcon = if (rawEstimate.isNotEmpty()) {
                {
                    TertiaryButton(
                        onClick = { onEstimateChange("") },
                        modifier = Modifier.semantics { contentDescription = "Clear ${slot.label} estimate" },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("Clear")
                    }
                }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = if (isLastOpenSlot) ImeAction.Done else ImeAction.Next,
            ),
        )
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
