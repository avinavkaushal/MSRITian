package dev.msritian.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.data.*
import java.time.LocalDate
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch

@Composable
internal fun HomeEvents(events: List<PlanItem>, today: LocalDate) {
    if (events.isEmpty()) return
    val colors = MsritianTheme.colors
    var expanded by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().background(colors.accentContainer)) {
        (if (expanded) events else events.take(1)).forEach { event ->
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { selected = event.id }
                .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center) {
                Text(event.title, style = MsritianTheme.typography.subheadline, color = colors.onAccentContainer)
                if (event.kind == PlanKind.EXAM) {
                    Text(listOfNotNull(stringResource(R.string.agenda_exam), event.minute?.let(::formatTimeMinute),
                        event.location?.takeIf(String::isNotBlank)).joinToString(" · "),
                        style = MsritianTheme.typography.captionMedium, color = colors.onAccentContainer)
                }
            }
        }
        if (events.size > 1) TertiaryButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) stringResource(R.string.agenda_collapse)
                else stringResource(R.string.agenda_more_events, events.size - 1), color = colors.onAccentContainer)
        }
    }
    events.find { it.id == selected }?.let { PortalPlanDetailSheet(it, today) { selected = null } }
}

@Composable
internal fun HomeTimeline(
    day: SmartDaySchedule,
    today: LocalDate,
    focus: Int,
    canAdd: Boolean,
    onDefaultChanged: (Boolean) -> Unit,
    onAdjust: (SmartOverrideSheetRequest) -> Unit,
    onRestore: (SmartTimetableOverride) -> Unit,
) {
    val rows = day.activeClasses
    val breaks = remember(rows) { homeBreaks(rows) }
    val longDay = rows.size > 3
    var full by rememberSaveable(longDay) { mutableStateOf(false) }
    val list = rememberLazyListState(focus)
    val scope = rememberCoroutineScope()
    val requester = remember { BringIntoViewRequester() }
    var previousFocus by rememberSaveable { mutableIntStateOf(focus) }
    var collapsing by remember { mutableStateOf(false) }
    val displaced by remember(focus) { derivedStateOf {
        list.firstVisibleItemIndex != focus || list.firstVisibleItemScrollOffset != 0
    } }
    val atDefault = !full && (!longDay || !displaced)
    SideEffect { onDefaultChanged(atDefault) }
    LaunchedEffect(focus, full, longDay) {
        // A tick may move the window only if the reader left it at the old anchor.
        val following = !list.isScrollInProgress && list.firstVisibleItemIndex == previousFocus &&
            list.firstVisibleItemScrollOffset == 0
        if (longDay && !full && (collapsing || following && previousFocus != focus)) {
            list.scrollToItem(focus)
            if (collapsing) requester.bringIntoView()
        }
        collapsing = false
        previousFocus = focus
    }
    @Composable fun session(index: Int, item: SmartScheduledClass) {
        val gap = breaks[index]
        SmartTimelineEntryRow(item, today, index == 0, index == rows.lastIndex, gap) {
            onAdjust(SmartOverrideSheetRequest.AdjustClass(item))
        }
    }
    Column(Modifier.fillMaxWidth().testTag("home_timetable_card")) {
        HairlineDivider(Modifier.padding(horizontal = 16.dp))
        if (rows.isEmpty()) {
            Text(stringResource(R.string.agenda_empty), style = MsritianTheme.typography.bodySecondary,
                color = MsritianTheme.colors.muted, modifier = Modifier.padding(16.dp).testTag("home_schedule_empty_label"))
        } else if (longDay && !full) {
            val density = LocalDensity.current
            val heights = remember(density, rows) { mutableStateMapOf<Int, Int>() }
            val viewport = with(density) {
                val minimum = (68.dp * maxOf(1f, fontScale)).roundToPx()
                (focus until focus + 3).sumOf { heights[it] ?: minimum }.toDp()
            }
            LazyColumn(Modifier.fillMaxWidth().height(viewport).bringIntoViewRequester(requester).testTag("homeTimeline"),
                state = list, flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Start)) {
                itemsIndexed(rows, key = { _, item -> item.homeSessionKey }) { i, item ->
                    Box(Modifier.onSizeChanged { heights[i] = it.height }) { session(i, item) }
                }
            }
        } else {
            rows.forEachIndexed { i, item -> key(item.homeSessionKey) { session(i, item) } }
        }
        if (longDay) {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.End) {
                if (!full && day.date == today && displaced) {
                    TertiaryButton(onClick = { scope.launch { list.scrollToItem(focus) } }) {
                        Text(stringResource(R.string.agenda_back))
                    }
                }
                TertiaryButton(onClick = { collapsing = full; full = !full }) {
                    Text(stringResource(if (full) R.string.agenda_collapse else R.string.agenda_expand))
                }
            }
        }
        SmartDayOverridesSection(day, today, onRestore) {
            onAdjust(SmartOverrideSheetRequest.AdjustClass(it, isPausedForHoliday = true))
        }
        if (canAdd) {
            HairlineDivider(Modifier.padding(horizontal = 16.dp))
            TertiaryButton(onClick = { onAdjust(SmartOverrideSheetRequest.AddExtra(day.date)) },
                modifier = Modifier.padding(horizontal = 8.dp).testTag("home_add_date_class_button")) {
                Text(stringResource(R.string.smart_add_for_date_action), color = MsritianTheme.colors.accentText)
            }
        }
    }
}
