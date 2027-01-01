package dev.msritian.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.msritian.R
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val DefaultPlannerTime = 9 * 60

internal data class ClockTime(val hour: Int, val minute: Int, val pm: Boolean) {
    fun minutes() = (hour % 12 + if (pm) 12 else 0) * 60 + minute

    companion object {
        fun from(minutes: Int) = ClockTime((minutes / 60 + 11) % 12 + 1, minutes % 60, minutes % 1440 >= 720)
    }
}

@Composable
internal fun plannerClock(minutes: Int): String {
    val time = ClockTime.from(minutes)
    return stringResource(R.string.picker_clock, time.hour, time.minute,
        stringResource(if (time.pm) R.string.picker_pm else R.string.picker_am))
}

internal enum class ClockWheel(val label: Int, val range: IntRange) {
    Hour(R.string.picker_hours, 1..12),
    Minute(R.string.picker_minutes, 0..59),
    Period(R.string.picker_period, 0..1);

    val count get() = range.last - range.first + 1
    val looping get() = this != Period
    fun index(value: Int) = (if (looping) 600_000 else 0) + value - range.first
    fun value(index: Int) = index % count + range.first
    fun parse(text: String, previous: Int): Int? = when {
        text.isEmpty() -> previous
        text.length > 2 || text.any { it !in '0'..'9' } -> null
        else -> text.toInt().takeIf { it in range }
    }
}

private fun LazyListState.center(rowPx: Int) =
    firstVisibleItemIndex + if (firstVisibleItemScrollOffset * 2 >= rowPx) 1 else 0

/** Coalesce multi-row jumps and throttle rapid wheel crossings, matching SliderTicks spacing. */
internal class WheelTicks(initialIndex: Int, private val minIntervalMs: Long = 35L) {
    private var lastIndex: Int = initialIndex
    private var lastTickMs: Long? = null

    fun onIndex(index: Int, nowMs: Long, alwaysTick: Boolean = false): Boolean {
        val previous = lastIndex
        lastIndex = index
        if (previous == index) return false
        if (!alwaysTick && lastTickMs?.let { nowMs - it < minIntervalMs } == true) return false
        lastTickMs = nowMs
        return true
    }
}

@Composable
internal fun DashboardTimeSheet(
    initial: Int, title: String, dismiss: () -> Unit, allowEndOfDay: Boolean = false, onSelect: (Int) -> Unit,
) {
    val time = ClockTime.from(initial)
    val hours = rememberLazyListState(ClockWheel.Hour.index(time.hour))
    val minutes = rememberLazyListState(ClockWheel.Minute.index(time.minute))
    val period = rememberLazyListState(if (time.pm) 1 else 0)
    var editing by rememberSaveable { mutableStateOf<ClockWheel?>(null) }
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val colors = MsritianTheme.colors
    val type = MsritianTheme.typography
    val row = with(LocalDensity.current) { maxOf(48.dp, type.title2.lineHeight.toDp() + 12.dp) }
    val rowPx = with(LocalDensity.current) { row.roundToPx() }
    fun state(wheel: ClockWheel) = when (wheel) {
        ClockWheel.Hour -> hours
        ClockWheel.Minute -> minutes
        ClockWheel.Period -> period
    }
    fun selected(wheel: ClockWheel) = wheel.value(state(wheel).center(rowPx))
    fun resolved(wheel: ClockWheel): Int? = if (editing == wheel) wheel.parse(draft.text, selected(wheel)) else selected(wheel)
    fun finishInput() {
        editing?.let { wheel -> resolved(wheel)?.let { state(wheel).requestScrollToItem(wheel.index(it)) } }
        editing = null
    }
    fun edit(wheel: ClockWheel) {
        finishInput()
        val text = selected(wheel).toString().padStart(if (wheel == ClockWheel.Minute) 2 else 1, '0')
        draft = TextFieldValue(text, TextRange(0, text.length))
        editing = wheel
    }
    val hour = resolved(ClockWheel.Hour)
    val minute = resolved(ClockWheel.Minute)
    Dialog(dismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize()) {
            Spacer(Modifier.matchParentSize().pointerInput(dismiss) { detectTapGestures { dismiss() } })
            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding().imePadding()
                .padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                val compact = maxHeight < row * 3 + 136.dp
                val sideRows = if (compact) 0 else if (maxHeight < row * 5 + 176.dp) 1 else 2
                Surface(Modifier.widthIn(max = 360.dp).fillMaxWidth(), shape = RoundedCornerShape(24.dp),
                    color = colors.surfaceElevated) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp,
                        vertical = if (compact) 4.dp else 16.dp)) {
                        if (!compact || editing == null) Text(title, style = type.title2, color = colors.textPrimary,
                            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
                        Box(contentAlignment = Alignment.Center) {
                            Spacer(Modifier.fillMaxWidth().height(row).background(colors.control, RoundedCornerShape(12.dp)))
                            Row {
                                ClockWheel.entries.forEach { wheel ->
                                    TimeWheel(wheel, state(wheel), row, sideRows, Modifier.weight(1f),
                                        input = draft.takeIf { editing == wheel },
                                        update = { draft = it }, edit = { edit(wheel) }, done = ::finishInput)
                                }
                            }
                        }
                        if (allowEndOfDay) TertiaryButton(onClick = { onSelect(1440) }) {
                            Text(stringResource(R.string.picker_time_end))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TertiaryButton(onClick = dismiss) { Text(stringResource(R.string.picker_time_cancel)) }
                            TertiaryButton(hapticEnabled = true, enabled = hour != null && minute != null, onClick = {
                                if (hour != null && minute != null) {
                                    onSelect(ClockTime(hour, minute, selected(ClockWheel.Period) == 1).minutes())
                                }
                            }) { Text(stringResource(R.string.picker_time_set), color =
                                if (hour != null && minute != null) pickerAccent else colors.textSecondary) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeWheel(
    wheel: ClockWheel, state: LazyListState, row: Dp, sideRows: Int, modifier: Modifier,
    input: TextFieldValue?, update: (TextFieldValue) -> Unit, edit: () -> Unit, done: () -> Unit,
) {
    val label = stringResource(wheel.label)
    val am = stringResource(R.string.picker_am)
    val pm = stringResource(R.string.picker_pm)
    val colors = MsritianTheme.colors
    val style = MsritianTheme.typography.title2
    val rowPx = with(LocalDensity.current) { row.roundToPx() }
    val center by remember(state, rowPx) { derivedStateOf { state.center(rowPx) } }
    val scope = rememberCoroutineScope()
    val tick = rememberWheelTick()
    fun display(value: Int) = when (wheel) {
        ClockWheel.Hour -> value.toString()
        ClockWheel.Minute -> value.toString().padStart(2, '0')
        ClockWheel.Period -> if (value == 0) am else pm
    }
    fun move(index: Int): Boolean {
        if (index == center || !wheel.looping && index !in wheel.range) return false
        scope.launch { state.scrollToItem(index) }
        return true
    }
    if (input == null) LaunchedEffect(state, rowPx) {
        val ticks = WheelTicks(center)
        snapshotFlow { center }.collect { next ->
            // This observer is absent while typing and restarts at the typed index.
            if (ticks.onIndex(next, SystemClock.uptimeMillis(), alwaysTick = !wheel.looping)) tick()
        }
    }
    Box(modifier.height(row * (2 * sideRows + 1)), contentAlignment = Alignment.Center) {
        if (input != null) {
            val focus = remember { FocusRequester() }
            val valid = wheel.parse(input.text, wheel.value(center)) != null
            BasicTextField(input, onValueChange = {
                if (it.text.length <= 2 && it.text.all { digit -> digit in '0'..'9' }) update(it)
            }, modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label },
                singleLine = true, cursorBrush = SolidColor(pickerAccent),
                textStyle = style.copy(textAlign = TextAlign.Center, color = if (valid) pickerAccent else colors.error),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { done() }))
            LaunchedEffect(focus) { focus.requestFocus() }
        } else {
            val value = wheel.value(center)
            LazyColumn(
                modifier = Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) false else when (event.key) {
                        Key.DirectionUp -> move(center - 1)
                        Key.DirectionDown -> move(center + 1)
                        Key.Enter, Key.DirectionCenter -> { if (wheel.looping) edit() else move(1 - center); true }
                        else -> false
                    }
                }.focusable().clearAndSetSemantics {
                    contentDescription = label
                    stateDescription = display(value)
                    progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(),
                        wheel.range.first.toFloat()..wheel.range.last.toFloat(), wheel.count - 2)
                    setProgress { move(center + it.roundToInt().coerceIn(wheel.range) - value) }
                    onClick { if (wheel.looping) edit() else move(1 - center); true }
                },
                state = state, contentPadding = PaddingValues(vertical = row * sideRows),
                flingBehavior = rememberSnapFlingBehavior(state),
            ) {
                items(if (wheel.looping) 1_200_000 else 2) { index ->
                    Box(Modifier.fillMaxWidth().height(row).clickable {
                        if (index != center) move(index) else if (wheel.looping) edit() else move(1 - center)
                    }, contentAlignment = Alignment.Center) {
                        Text(display(wheel.value(index)), style = style, maxLines = 1,
                            autoSize = TextAutoSize.StepBased(maxFontSize = style.fontSize),
                            color = colors.textPrimary.copy(alpha = when (abs(index - center)) {
                                0 -> 1f
                                1 -> .5f
                                else -> .22f
                            }))
                    }
                }
            }
        }
    }
}
