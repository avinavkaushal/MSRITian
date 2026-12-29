package dev.msritian.portal

import dev.msritian.ui.MsritianTheme
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.material3.Icon
import dev.msritian.ui.PrimaryButton
import dev.msritian.ui.SecondaryButton
import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.msritian.R

internal enum class SyncStage {
    BROWSER,
    SIGNING_IN,
    VERIFYING_ACCOUNT,
    READING,
    SAVING,
    CANCELLED,
    FAILED,
}

internal val syncSteps = listOf(SyncStage.SIGNING_IN, SyncStage.VERIFYING_ACCOUNT, SyncStage.READING, SyncStage.SAVING)

internal fun syncFraction(stage: SyncStage, current: Int, total: Int): Float? =
    if (stage == SyncStage.READING && total > 0) (current.toFloat() / total).coerceIn(0f, 1f) else null

@Composable
internal fun PortalStageScreen(
    stage: SyncStage,
    courseCount: Int,
    currentCourseIndex: Int,
    currentCourseCode: String,
    currentCourseName: String,
    currentFetchKind: String,
    progressCurrent: Int,
    progressTotal: Int,
    onCancel: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val type = MsritianTheme.typography
    val resources = LocalResources.current
    val active = syncSteps.indexOf(stage)
    if (active < 0) return
    val fraction = syncFraction(stage, progressCurrent, progressTotal)
    val rotation = if (fraction == null && ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "Sync").animateFloat(
            0f, 360f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "Arc",
        )
    } else null

    val stageHeadline = when {
        stage == SyncStage.SIGNING_IN ->
            stringResource(R.string.portal_sync_stage_signing_in)
        stage == SyncStage.VERIFYING_ACCOUNT ->
            stringResource(R.string.portal_sync_stage_verifying_account)
        stage == SyncStage.SAVING ->
            stringResource(R.string.portal_sync_stage_saving)
        stage == SyncStage.READING && currentFetchKind == "Attendance" ->
            stringResource(R.string.portal_sync_stage_fetching_attendance)
        stage == SyncStage.READING && currentFetchKind == "CIE" ->
            stringResource(R.string.portal_sync_stage_fetching_cie)
        stage == SyncStage.READING && currentFetchKind == "Timetable" ->
            stringResource(R.string.portal_sync_stage_fetching_timetable)
        stage == SyncStage.READING && currentFetchKind == "Events" ->
            stringResource(R.string.portal_sync_stage_fetching_events)
        else ->
            stringResource(R.string.portal_sync_stage_starting_read)
    }

    val stageSubline = when {
        stage == SyncStage.SIGNING_IN ->
            stringResource(R.string.portal_sync_stage_signing_in_detail)
        stage == SyncStage.VERIFYING_ACCOUNT ->
            resources.getQuantityString(R.plurals.portal_sync_reading_semester_starting, courseCount, courseCount)
        stage == SyncStage.SAVING ->
            stringResource(R.string.portal_sync_stage_saving_detail)
        stage == SyncStage.READING && currentFetchKind in setOf("Timetable", "Events") ->
            stringResource(R.string.portal_sync_stage_schedule_detail)
        stage == SyncStage.READING && currentCourseIndex > 0 && currentCourseCode.isNotEmpty() ->
            stringResource(
                R.string.portal_sync_stage_course_progress,
                currentCourseIndex,
                courseCount.coerceAtLeast(currentCourseIndex),
                currentCourseCode,
            )
        else ->
            resources.getQuantityString(R.plurals.portal_sync_reading_semester_starting, courseCount, courseCount)
    }

    val steps = listOf(R.string.portal_sync_stage_step_signin, R.string.portal_sync_stage_step_dashboard,
        R.string.portal_sync_stage_step_courses, R.string.portal_sync_stage_step_save)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 20.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.size(160.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(160.dp).padding(3.dp).semantics {
                    progressBarRangeInfo = fraction?.let { ProgressBarRangeInfo(it, 0f..1f) }
                        ?: ProgressBarRangeInfo.Indeterminate
                }) {
                    val stroke = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(colors.divider, style = stroke)
                    drawArc(colors.accent, (rotation?.value ?: 0f) - 90f, (fraction ?: .25f) * 360f,
                        useCenter = false, style = stroke)
                }
                Text(stringResource(R.string.sync_step_number, active + 1), Modifier.padding(20.dp), style = type.largeTitle,
                    color = colors.textPrimary, maxLines = 1,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(maxFontSize = type.largeTitle.fontSize))
            }
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stageHeadline, style = type.title1, color = colors.textPrimary, textAlign = TextAlign.Center)
                val course = currentCourseName.takeIf { stage == SyncStage.READING && currentCourseIndex > 0 &&
                    currentFetchKind !in listOf("Timetable", "Events") && it.isNotBlank() }
                Text(listOfNotNull(stageSubline, course).joinToString(" · "), style = type.bodySecondary,
                    color = colors.textSecondary, textAlign = TextAlign.Center)
            }
            Surface(shape = RoundedCornerShape(20.dp), color = colors.surface, border = colors.cardStroke) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    steps.forEachIndexed { index, label ->
                        if (index > 0) HorizontalDivider(color = colors.divider)
                        Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val tint = when {
                                index == active -> colors.accent
                                index < active -> colors.textPrimary
                                else -> colors.textSecondary
                            }
                            Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                                if (index < active) Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_sheet_check), null, tint = tint)
                                else Box(Modifier.size(10.dp).background(
                                    if (index == active) tint else colors.divider, CircleShape))
                            }
                            Text(stringResource(label), Modifier.weight(1f), style = type.body, color = tint)
                            if (index == active) Text(stringResource(R.string.sync_now), style = type.caption, color = tint)
                        }
                    }
                }
            }
        }
        SecondaryButton(onClick = onCancel, hapticEnabled = false, enabled = stage != SyncStage.SAVING,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 50.dp)) {
            Text(stringResource(R.string.portal_sync_cancel_read))
        }
    }
}

@Composable
internal fun PortalCancelledScreen(
    onRestart: () -> Unit,
    onClose: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = c.surfaceVariant,
            contentColor = c.onSurfaceVariant,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.portal_sync_cancelled),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.onSurface,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Text(
                    text = stringResource(R.string.portal_sync_cancelled_detail),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        PrimaryButton(
            onClick = onRestart,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        ) {
            Text(stringResource(R.string.portal_sync_action_restart))
        }
        SecondaryButton(
            hapticEnabled = false,
            onClick = onClose,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        ) {
            Text(stringResource(R.string.portal_sync_return_dashboard))
        }
    }
}
