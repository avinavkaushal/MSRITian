package dev.msritian.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val dayLabel = DateTimeFormatter.ofPattern("EEEE, d MMMM uuuu", dashboardPickerLocale)
private val monthLabel = DateTimeFormatter.ofPattern("MMMM uuuu", dashboardPickerLocale)
private val compactMonth = DateTimeFormatter.ofPattern("MMM uuuu", dashboardPickerLocale)

internal fun monthCells(month: YearMonth): List<LocalDate?> {
    val offset = month.atDay(1).dayOfWeek.value - 1
    return List(42) { cell ->
        val day = cell - offset + 1
        if (month.isValidDay(day)) month.atDay(day) else null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickerCalendar(state: DatePickerState, modifier: Modifier) {
    val first = state.yearRange.first
    val start = state.displayedMonthMillis.utcDate()
    val pager = rememberPagerState(initialPage = (start.year - first) * 12 + start.monthValue - 1) {
        state.yearRange.count() * 12
    }
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val colors = MsritianTheme.colors
    var years by remember { mutableStateOf(false) }
    fun month(index: Int) = YearMonth.of(first + index / 12, index % 12 + 1)
    val current = month(pager.currentPage)
    LaunchedEffect(pager.settledPage) {
        state.displayedMonthMillis = month(pager.settledPage).atDay(1).utcMillis()
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val compact = maxWidth < 330.dp || LocalDensity.current.fontScale > 1.3f
        val rowHeight = 48.dp
        val weekdayHeight = 36.dp
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { years = !years }
                        .semantics {
                            contentDescription = current.format(monthLabel)
                            stateDescription = if (years) "Choose month" else "Choose year"
                        }.padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(current.format(if (compact) compactMonth else monthLabel),
                        style = MsritianTheme.typography.headline, color = colors.text, maxLines = 1)
                    BackChevronGlyph(pickerAccent, Modifier.padding(start = 6.dp).size(14.dp)
                        .rotate(if (years) 90f else -90f))
                }
                if (!years) {
                    for (step in listOf(-1, 1)) {
                        val target = pager.currentPage + step
                        val enabled = target in 0 until pager.pageCount
                        IconButton(
                            enabled = enabled,
                            onClick = tactileClick { scope.launch { pager.animateScrollToPage(target) } },
                            modifier = Modifier.semantics {
                                contentDescription = if (step < 0) "Previous month" else "Next month"
                            },
                        ) {
                            BackChevronGlyph(if (enabled) colors.text else colors.muted.copy(alpha = 0.4f),
                                Modifier.size(18.dp).rotate(if (step < 0) 0f else 180f))
                        }
                    }
                }
            }
            if (years) {
                val columns = if (compact) 2 else 3
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = rememberLazyGridState((current.year - first - columns * 2).coerceAtLeast(0)),
                    modifier = Modifier.height(rowHeight * 6 + weekdayHeight),
                ) {
                    items(state.yearRange.count()) { index ->
                        val year = first + index
                        PickerCell(
                            year.toString(), year.toString(), year == current.year, year == today.year,
                            state.selectableDates.isSelectableYear(year), Modifier.heightIn(min = rowHeight),
                        ) {
                            pager.requestScrollToPage(index * 12 + current.monthValue - 1)
                            years = false
                        }
                    }
                }
            } else {
                // Only the six weeks scroll vertically. Keep weekday labels above the viewport.
                Row(Modifier.height(weekdayHeight), verticalAlignment = Alignment.CenterVertically) {
                    for (label in "MTWTFSS") {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text(label.toString(), style = MsritianTheme.typography.bodySecondary, color = colors.muted)
                        }
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    HorizontalPager(pager, Modifier.fillMaxWidth().height(rowHeight * 6)) { page ->
                        val days = remember(page, first) { monthCells(month(page)) }
                        Column(Modifier.fillMaxSize()) {
                            repeat(6) { week ->
                                Row(Modifier.weight(1f).fillMaxWidth()) {
                                    repeat(7) { column ->
                                        val date = days[week * 7 + column]
                                        val cell = Modifier.weight(1f).fillMaxHeight()
                                        if (date == null) Spacer(cell) else {
                                            val millis = date.utcMillis()
                                            PickerCell(
                                                date.dayOfMonth.toString(), date.format(dayLabel),
                                                millis == state.selectedDateMillis, date == today,
                                                state.selectableDates.isSelectableYear(date.year) &&
                                                    state.selectableDates.isSelectableDate(millis), cell,
                                            ) { state.selectedDateMillis = millis }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerCell(
    label: String, description: String, active: Boolean, current: Boolean, enabled: Boolean,
    modifier: Modifier, select: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val accent = pickerAccent
    Box(
        modifier.selectable(selected = active, enabled = enabled, onClick = if (active) select else tactileClick(select))
            .semantics {
                contentDescription = description
                if (active) stateDescription = "Selected"
            },
        contentAlignment = Alignment.Center,
    ) {
        val mark = when {
            active -> Modifier.background(colors.accent, CircleShape)
            current -> Modifier.border(1.dp, accent, CircleShape)
            else -> Modifier
        }
        Box(
            Modifier.defaultMinSize(minWidth = 40.dp, minHeight = 40.dp).then(mark)
                .padding(horizontal = if (label.length == 4) 16.dp else 1.dp),
            contentAlignment = Alignment.Center,
        ) {
            // The cell already announces the full date or year.
            Text(
                label,
                modifier = Modifier.clearAndSetSemantics {},
                style = MsritianTheme.typography.body,
                maxLines = 1,
                color = when {
                    active -> colors.onAccent
                    !enabled -> colors.muted.copy(alpha = 0.55f)
                    current -> accent
                    else -> colors.text
                },
            )
        }
    }
}
