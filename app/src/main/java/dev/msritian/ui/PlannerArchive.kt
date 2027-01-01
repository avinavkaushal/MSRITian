package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.data.PlanItem
import kotlin.math.roundToInt

internal fun archiveExitRemaining(selected: Boolean, index: Int, exitTimeMs: Float): Float =
    if (!selected) 1f else 1f - ((exitTimeMs - index.coerceAtMost(5) * 40) / 180f).coerceIn(0f, 1f)

internal class ArchiveSelection(val ids: List<String>, val update: (List<String>) -> Unit) {
    var exitTime by mutableFloatStateOf(0f)
    var deleting by mutableStateOf(false)
    fun toggle(id: String) = update(if (id in ids) ids - id else ids + id)
}

@Composable
internal fun ArchiveRow(
    item: PlanItem,
    selection: ArchiveSelection,
    busy: Boolean,
    restore: () -> Unit,
    summary: @Composable RowScope.() -> Unit,
) {
    val colors = MsritianTheme.colors
    val selecting = selection.ids.isNotEmpty()
    val index = selection.ids.indexOf(item.id)
    val selected = index >= 0
    val haptics = rememberActionHaptics()
    val tint by animateFloatAsState(if (selected) 1f else 0f,
        if (ValueAnimator.areAnimatorsEnabled()) tween(150, easing = CubicBezierEasing(.32f, .72f, 0f, 1f)) else snap(), label = "selection")
    // Defer exitTime reads to layout and draw phases so bulk delete does not recompose rows per frame.
    val remaining: () -> Float = { archiveExitRemaining(selected, index, selection.exitTime) }
    SwipeablePlan(!busy && !selection.deleting, restore, {}, restoring = true, swipeEnabled = !selecting) { transition ->
        fun select(): Boolean {
            if (!transition.enabled) return false
            haptics.trigger(ActionHapticKind.SECONDARY_CTA)
            selection.toggle(item.id)
            return true
        }
        GroupedCard(
            modifier = Modifier.testTag("planner_archive_item_${item.id}")
                .layout { measurable, constraints ->
                    val card = measurable.measure(constraints)
                    layout(card.width, (card.height * remaining()).roundToInt()) { card.place(0, 0) }
                }
                .graphicsLayer { alpha = remaining() }
                .clip(MsritianTheme.shapes.card)
                .semantics {
                    if (selecting) stateDescription = if (selected) "Selected" else "Not selected"
                    else customActions = listOf(CustomAccessibilityAction("Select", ::select))
                }
                .combinedClickable(
                    enabled = transition.enabled,
                    role = if (selecting) Role.Checkbox else Role.Button,
                    onLongClick = { select() },
                    hapticFeedbackEnabled = false,
                    onClick = { if (selecting) selection.toggle(item.id) },
                ),
            border = BorderStroke((1f + tint).dp, lerp(colors.cardBorder, colors.accent, tint)),
            containerColor = lerp(colors.surface, colors.accentContainer, tint * .45f),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PlanRing(transition, archived = true, selection = if (selecting) tint else null)
                summary()
                if (!selecting) IconButton(
                    enabled = transition.enabled,
                    onClick = transition.complete,
                    modifier = Modifier.size(48.dp).testTag("planner_archive_unarchive_${item.id}"),
                ) {
                    Icon(painterResource(R.drawable.ic_plan_unarchive), "Unarchive ${item.title}", tint = colors.accentText)
                }
            }
        }
    }
}

@Composable
internal fun ArchiveBar(
    backdrop: GraphicsLayer,
    selection: ArchiveSelection,
    all: List<String>,
    busy: Boolean,
    tagPrefix: String = "planner_archive",
    countedDelete: Boolean = false,
    confirm: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val full = selection.ids.size == all.size
    val entrance = remember { Animatable(if (ValueAnimator.areAnimatorsEnabled()) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (ValueAnimator.areAnimatorsEnabled()) entrance.animateTo(1f, tween(220, easing = CubicBezierEasing(.32f, .72f, 0f, 1f)))
    }
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).graphicsLayer {
        alpha = entrance.value
        translationY = size.height * (1 - entrance.value)
    }, horizontalArrangement = Arrangement.SpaceBetween) {
        @Composable
        fun Pill(tag: String, label: String, tint: Color, ink: Color, enabled: Boolean, click: () -> Unit) {
            Surface(onClick = click, enabled = enabled, shape = CircleShape, color = Color.Transparent,
                border = glassActionBorder(), shadowElevation = 5.dp, modifier = Modifier.testTag(tag)) {
                Box(contentAlignment = Alignment.Center) {
                    GlassActionFill(backdrop, tint)
                    Text(label, Modifier.defaultMinSize(minHeight = 48.dp).padding(horizontal = 20.dp)
                        .wrapContentHeight(), color = ink, style = MsritianTheme.typography.action)
                }
            }
        }
        Pill("${tagPrefix}_select_all", if (full && !countedDelete) "Clear" else "Select all",
            colors.accentContainer, colors.onAccentContainer, !busy && (!full || !countedDelete)) {
            selection.update(if (full) emptyList() else all)
        }
        val deleteLabel = when {
            countedDelete -> "Delete (${selection.ids.size})"
            full -> "Delete all"
            else -> "Delete ${selection.ids.size}"
        }
        Pill("${tagPrefix}_delete", deleteLabel, colors.errorContainer, colors.onErrorContainer,
            !busy && selection.ids.isNotEmpty(), confirm)
    }
}

@Composable
internal fun ArchiveConfirmation(count: Int, cancel: () -> Unit, confirm: () -> Unit) {
    AppAlertDialog(
        onDismissRequest = cancel,
        title = { Text(androidx.compose.ui.res.pluralStringResource(R.plurals.delete_archived_tasks, count, count)) },
        text = { Text("This action is permanent and can't be undone.") },
        confirmButton = {
            DialogAction(destructive = true, onClick = confirm, hapticEnabled = true) { Text("Delete") }
        },
        dismissButton = { DialogAction(onClick = cancel) { Text("Cancel") } },
    )
}

@Composable
internal fun RestoredNotice(backdrop: GraphicsLayer, view: () -> Unit) =
    GlassActionNotice(backdrop, "Moved back to To-do", "View", view)

@Composable
internal fun GlassActionNotice(backdrop: GraphicsLayer, message: String, action: String, onAction: () -> Unit) {
    Surface(shape = CircleShape, border = glassActionBorder(), color = Color.Transparent, shadowElevation = 5.dp) {
        Box {
            GlassActionFill(backdrop)
            Row(Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically) {
                Text(message, color = MsritianTheme.colors.onAccentContainer)
                TertiaryButton(onClick = onAction) { Text(action) }
            }
        }
    }
}
