package dev.msritian.portal

import dev.msritian.ui.PrimaryButton
import dev.msritian.ui.SecondaryButton
import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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

private enum class StepState {
    PENDING,
    ACTIVE,
    DONE,
}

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
    val c = MaterialTheme.colorScheme
    val resources = LocalResources.current
    val animatorsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }

    val targetFraction = when {
        stage == SyncStage.SAVING -> 1f
        stage == SyncStage.READING && progressTotal > 0 && progressCurrent > 0 ->
            (progressCurrent.toFloat() / progressTotal).coerceIn(0.04f, 0.96f)
        stage == SyncStage.SIGNING_IN -> 0.03f
        else -> 0.06f
    }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (animatorsEnabled) tween(320, easing = FastOutSlowInEasing) else tween(0),
        label = "stageFraction",
    )

    val sweepAngleOffset = if (animatorsEnabled && stage != SyncStage.SAVING) {
        val transition = rememberInfiniteTransition(label = "stageOrbit")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "orbitAngle",
        )
        angle
    } else {
        0f
    }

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

    val courseCountLabel = remember(courseCount) {
        if (courseCount > 0) {
            resources.getQuantityString(R.plurals.portal_sync_stage_course_count, courseCount, courseCount)
        } else {
            ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = c.surface,
            border = dev.msritian.ui.MsritianTheme.colors.cardStroke,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (courseCountLabel.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = c.primaryContainer,
                        contentColor = c.onPrimaryContainer,
                    ) {
                        Text(
                            text = courseCountLabel,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }

                Box(
                    modifier = Modifier.size(116.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val trackColor = dev.msritian.ui.MsritianTheme.colors.control
                    val activeColor = c.primary
                    val shimmerColor = c.primary.copy(alpha = 0.25f)
                    Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                        val strokePx = 6.dp.toPx()
                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = strokePx),
                        )
                        if (stage != SyncStage.SAVING && animatorsEnabled) {
                            drawArc(
                                color = shimmerColor,
                                startAngle = -90f + sweepAngleOffset,
                                sweepAngle = 82f,
                                useCenter = false,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round),
                            )
                        }
                        drawArc(
                            color = activeColor,
                            startAngle = -90f,
                            sweepAngle = 360f * animatedFraction,
                            useCenter = false,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }

                    val ringCenter = when {
                        stage == SyncStage.SAVING -> "100%"
                        stage == SyncStage.READING && currentCourseIndex > 0 ->
                            "$currentCourseIndex/$courseCount"
                        courseCount > 0 -> "$courseCount"
                        else -> "…"
                    }
                    Text(
                        text = ringCenter,
                        style = MaterialTheme.typography.titleLarge,
                        color = c.onSurface,
                    )
                }

                Text(
                    text = stringResource(R.string.portal_sync_stage_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.onSurface,
                    textAlign = TextAlign.Center,
                )

                AnimatedContent(
                    targetState = stageHeadline to stageSubline,
                    transitionSpec = {
                        if (animatorsEnabled) {
                            fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                        } else {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        }
                    },
                    label = "stageStatus",
                ) { (headline, subline) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.titleMedium,
                            color = c.primary,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = subline,
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (stage == SyncStage.READING &&
                            currentCourseIndex > 0 &&
                            currentCourseName.isNotEmpty()
                        ) {
                            Text(
                                text = currentCourseName,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (stage == SyncStage.SAVING ||
                    (stage == SyncStage.READING && progressTotal > 0 && progressCurrent > 0)
                ) {
                    LinearProgressIndicator(
                        progress = { animatedFraction },
                        drawStopIndicator = {},
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = c.surface,
            border = dev.msritian.ui.MsritianTheme.colors.cardStroke,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StageStepRow(
                    title = stringResource(R.string.portal_sync_stage_step_signin),
                    detail = if (stage == SyncStage.SIGNING_IN) stageHeadline else "",
                    state = if (stage == SyncStage.SIGNING_IN) StepState.ACTIVE else StepState.DONE,
                    animatorsEnabled = animatorsEnabled,
                )
                HorizontalDivider(color = c.outlineVariant)
                StageStepRow(
                    title = stringResource(R.string.portal_sync_stage_step_dashboard),
                    detail = courseCountLabel,
                    state = if (stage == SyncStage.SIGNING_IN) StepState.PENDING else StepState.DONE,
                    animatorsEnabled = animatorsEnabled,
                )
                HorizontalDivider(color = c.outlineVariant)
                StageStepRow(
                    title = stringResource(R.string.portal_sync_stage_step_courses),
                    detail = if (stage == SyncStage.VERIFYING_ACCOUNT || stage == SyncStage.READING) {
                        stageHeadline
                    } else {
                        ""
                    },
                    state = when (stage) {
                        SyncStage.SIGNING_IN -> StepState.PENDING
                        SyncStage.SAVING -> StepState.DONE
                        else -> StepState.ACTIVE
                    },
                    animatorsEnabled = animatorsEnabled,
                )
                HorizontalDivider(color = c.outlineVariant)
                StageStepRow(
                    title = stringResource(R.string.portal_sync_stage_step_save),
                    detail = if (stage == SyncStage.SAVING) stageHeadline else "",
                    state = if (stage == SyncStage.SAVING) StepState.ACTIVE else StepState.PENDING,
                    animatorsEnabled = animatorsEnabled,
                )
            }
        }

        Spacer(Modifier.height(2.dp))
        SecondaryButton(
            hapticEnabled = false,
            onClick = onCancel,
            enabled = stage != SyncStage.SAVING,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        ) {
            Text(stringResource(R.string.portal_sync_cancel_read))
        }
    }
}

@Composable
private fun StageStepRow(
    title: String,
    detail: String,
    state: StepState,
    animatorsEnabled: Boolean,
) {
    val c = MaterialTheme.colorScheme
    val targetDotColor = when (state) {
        StepState.DONE, StepState.ACTIVE -> c.primary
        StepState.PENDING -> c.outlineVariant
    }
    val dotColor by animateColorAsState(
        targetValue = targetDotColor,
        animationSpec = if (animatorsEnabled) tween(200) else tween(0),
        label = "stepDotColor",
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (state == StepState.PENDING) c.onSurfaceVariant else c.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (detail.isNotEmpty()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelMedium,
                color = if (state == StepState.ACTIVE) c.primary else c.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
