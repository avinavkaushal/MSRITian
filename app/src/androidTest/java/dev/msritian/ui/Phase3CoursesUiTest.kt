package dev.msritian.ui

import dev.msritian.portal.configure
import dev.msritian.portal.dashboardBounds
import dev.msritian.portal.tapBounds
import android.app.Application
import android.accessibilityservice.AccessibilityServiceInfo
import android.animation.ValueAnimator
import android.view.inspector.WindowInspector
import androidx.activity.BackEventCompat
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.setContent
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.msritian.data.demoBatch
import dev.msritian.data.monthGridWeeks
import dev.msritian.data.partitionAttendance
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import dev.msritian.data.EntrySource
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import android.view.View
import android.view.MotionEvent
import android.view.InputDevice
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import dev.msritian.BuildConfig
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.credits.CreditsGpaStore
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Assessment
import dev.msritian.data.AttendanceSlot
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.courseKey
import dev.msritian.portal.ExamHistory
import dev.msritian.portal.ExamPeriod
import dev.msritian.portal.FailedSync
import dev.msritian.portal.PillStage
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.portal.RefreshHandle
import dev.msritian.resources.ArchiveEnrollment
import dev.msritian.resources.ResourceContext
import dev.msritian.resources.ResourceContextStore
import dev.msritian.resources.findResourceBranch
import dev.msritian.resources.ArchiveCache
import dev.msritian.resources.ArchivePaper
import dev.msritian.resources.Department
import dev.msritian.resources.PaperDetails
import dev.msritian.resources.PaperImport
import dev.msritian.resources.PaperType
import dev.msritian.resources.PapersStore
import dev.msritian.resources.ResourceLibrary
import dev.msritian.resources.Syllabus
import dev.msritian.resources.remove
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal fun recreateDashboard(original: MainActivity): MainActivity {
    val runner = InstrumentationRegistry.getInstrumentation()
    val monitor = runner.addMonitor(MainActivity::class.java.name, null, false)
    return try {
        runner.runOnMainSync { original.recreate() }
        val next = checkNotNull(runner.waitForMonitorWithTimeout(monitor, 10000) as? MainActivity)
        check(next !== original)
        runner.waitForIdleSync()
        next
    } finally {
        runner.removeMonitor(monitor)
    }
}

class Phase3CoursesUiTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application

    @Test fun profileKeepsPreferencesInPlaceWhenPublishedRecordsLoad() {
        val db = "test-profile-records.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline profile fixture") }
        val activity = launch() as MainActivity
        val records = mutableStateOf<dev.msritian.credits.CreditsView?>(null)
        try {
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(false) {
                        Column(Modifier.padding(24.dp)) {
                            dev.msritian.credits.ProfileGpa("sample", records)
                            androidx.compose.material3.Text("Preferences")
                        }
                    }
                }
            }
            dashboardBounds(activity, "Loading GPA records")
            val before = dashboardBounds(activity, "Preferences")
            runner.runOnMainSync {
                records.value = dev.msritian.credits.CreditsView(
                    dev.msritian.credits.AccountCreditsState("sample"), dev.msritian.credits.CreditsStatus.READY,
                )
            }
            val show = dashboardBounds(activity, "Show GPA records")
            check(before == dashboardBounds(activity, "Preferences"))
            dashboardBounds(activity, "GPA records hidden")
            tapBounds(show)
            dashboardBounds(activity, "No semester results published yet.")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun filterChipsWrapKeepTouchSizeAndExposeSelection() {
        PortalSyncEnvironment.configureTestEnvironment("test-filter-chips.db") { error("Offline chip fixture") }
        val activity = launch() as MainActivity
        val selected = mutableStateOf(false)
        val night = mutableStateOf(false)
        var clicks = 0
        try {
            runner.runOnMainSync {
                activity.setContent {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                        DashboardTheme(night.value) {
                            androidx.compose.foundation.layout.FlowRow(Modifier.width(170.dp).padding(top = 64.dp)) {
                                AppFilterChip(selected.value, { selected.value = !selected.value; clicks++ }, { Text("Sem 12") })
                                AppFilterChip(false, { error("Disabled action") }, { Text("Sem 10") }, enabled = false)
                            }
                        }
                    }
                }
            }
            for (dark in listOf(false, true)) {
                runner.runOnMainSync { night.value = dark }
                val chip = awaitNode("Semester option") { it.isCheckable && it.childrenContain("Sem 12") }
                val other = awaitNode("Disabled option") { it.isCheckable && !it.isEnabled && it.childrenContain("Sem 10") }
                check(bounds(chip).height() >= 48 * app.resources.displayMetrics.density - 1)
                check(bounds(chip).bottom <= bounds(other).top)
                clickFilter("Sem 12")
                awaitNode("Selected semester") { it.isCheckable && it.childrenContain("Sem 12") && it.isChecked == !dark }
                assertEquals(if (dark) 2 else 1, clicks)
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase("test-filter-chips.db")
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun calendarsSwipeAcrossYearAndLeapDayWithoutLosingSelection() {
        val db = "test-calendar-swipes.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline calendar fixture") }
        val activity = launch() as MainActivity
        val profile = Profile("fixture-calendar", "Calendar Example", 4)
        val today = LocalDate.of(2023, 12, 31)
        val course = mutableStateOf(true)
        val calendars = listOf(true, false).associateWith { androidx.compose.foundation.ScrollState(0) }
        val extend = mutableStateOf(false)
        fun cell(date: LocalDate, selected: Boolean = false): AccessibilityNodeInfo {
            val prefix = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()).format(date)
            return awaitNode("Calendar day $date, selected=$selected, course=${course.value}") { day ->
                day.contentDescription?.toString()?.startsWith(prefix) == true &&
                    (!selected || generateSequence(day) { it.parent }.any { it.isSelected })
            }
        }
        fun checkDragTracksFinger(date: LocalDate) {
            val before = bounds(cell(date, true))
            val width = app.resources.displayMetrics.widthPixels
            val start = SystemClock.uptimeMillis()
            fun send(action: Int, step: Int) {
                val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action,
                    width * (.7f - .02f * step), before.exactCenterY(), 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                try { check(runner.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
            }
            send(MotionEvent.ACTION_DOWN, 0)
            try {
                for (step in 1..10) {
                    SystemClock.sleep(16)
                    send(MotionEvent.ACTION_MOVE, step)
                }
                SystemClock.sleep(150)
                check(bounds(cell(date, true)).centerX() < before.centerX() - width / 10)
                for (step in 9 downTo 0) {
                    SystemClock.sleep(16)
                    send(MotionEvent.ACTION_MOVE, step)
                }
                SystemClock.sleep(150)
            } finally {
                send(MotionEvent.ACTION_UP, 0)
            }
            runner.uiAutomation.waitForIdle(400, 5000)
            cell(date, true)
        }
        fun swipe(date: LocalDate, left: Boolean) {
            runner.uiAutomation.waitForIdle(400, 5000)
            val y = bounds(cell(date)).centerY()
            val width = app.resources.displayMetrics.widthPixels
            val from = if (left) width * 3 / 4 else width / 4
            runner.uiAutomation.executeShellCommand("input swipe $from $y ${width - from} $y 300").use {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
            }
        }
        try {
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(course.value) {
                        Column(Modifier.fillMaxSize().verticalScroll(calendars.getValue(course.value)).padding(20.dp, 56.dp)) {
                            if (course.value) CourseCalendarCard(tourCourse.course, emptyList(), today)
                            else HomeScreen(DashboardState(profile = profile), busy = false, error = null, today = today,
                                onSyncClick = {}, onEditClass = {}, attendanceTarget = 85, labBatch = null,
                                onOpenBelowTargetCourses = {})
                            if (extend.value) Box(Modifier.padding(vertical = 400.dp))
                        }
                    }
                }
            }
            for (attendance in listOf(true, false)) {
                runner.runOnMainSync { course.value = attendance }
                awaitLabel(if (attendance) "Next week" else "Today")
                cell(today, true)
                // Test the resting grid before any pager transitions. Give the outer page
                // enough overflow for the swipe, then remove it before date discovery.
                runner.runOnMainSync { extend.value = true }
                val page = calendars.getValue(attendance)
                val deadline = SystemClock.uptimeMillis() + 5000
                while (page.maxValue !in 1 until Int.MAX_VALUE && SystemClock.uptimeMillis() < deadline) {
                    SystemClock.sleep(50)
                }
                runner.uiAutomation.waitForIdle(400, 5000)
                val y = bounds(cell(today, true)).centerY()
                val x = app.resources.displayMetrics.widthPixels / 2
                val start = page.value
                check(page.maxValue > start)
                runner.uiAutomation.executeShellCommand("input swipe $x $y $x ${y / 2} 350").use {
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
                }
                runner.uiAutomation.waitForIdle(400, 5000)
                check(page.value > start) { "Vertical swipe at $y failed for attendance=$attendance, scroll=$start to ${page.value}" }
                runner.runOnMainSync { extend.value = false }
                runner.uiAutomation.waitForIdle(400, 5000)
                captureResourceFrame("calendar-week-$attendance")
                if (attendance) checkDragTracksFinger(today)
                swipe(today, true)
                cell(today.plusWeeks(1), true)
                swipe(today.plusWeeks(1), false)
                cell(today, true)
                click("Month")
                awaitLabel("Next month")
                // Wait for the 300 ms expansion before targeting a row that moves with the grid.
                SystemClock.sleep(550)
                captureResourceFrame("calendar-month-$attendance")
                if (attendance) checkDragTracksFinger(today)
                swipe(today.minusWeeks(2), true)
                awaitLabelContaining("January 2024")
                swipe(LocalDate.of(2024, 1, 15), true)
                awaitLabelContaining("February 2024")
                swipe(LocalDate.of(2024, 2, 15), false)
                awaitLabelContaining("January 2024")
                click("Next month")
                awaitLabelContaining("February 2024")
                val leap = LocalDate.of(2024, 2, 29)
                SystemClock.sleep(550)
                runner.uiAutomation.waitForIdle(400, 5000)
                val target = bounds(cell(leap))
                pressAt(target.exactCenterX(), target.exactCenterY())
                cell(leap, true)
                click("Week")
                cell(leap, true)
                if (attendance) {
                    val next = awaitNode("Next week") { it.contentDescription?.toString() == "Next week" }
                    val previous = awaitNode("Previous week") { it.contentDescription?.toString() == "Previous week" }
                    for (button in listOf(next, previous)) {
                        val action = generateSequence(button) { it.parent }.first { it.isClickable }
                        check(action.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    }
                    runner.waitForIdleSync()
                    cell(leap, true)
                    click("Next week")
                    cell(leap.plusWeeks(1), true)
                    click("Previous week")
                    cell(leap, true)
                } else {
                    click("Today")
                    cell(today, true)
                }
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun pdfSelectionPanelKeepsFallbackAndNativeActionsReachable() {
        val db = "test-pdf-selection.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline PDF fixture") }
        val activity = launch() as MainActivity
        val mode = mutableStateOf(0)
        val actions = listOf("Open with", "Copy", null)
        val messages = listOf("Text selection is unavailable on this Android version.", "Text selected", "No selectable text on this page.")
        var handled = 0
        try {
            runner.runOnMainSync {
                activity.setContent {
                    val index = mode.value
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, if (index == 0) 2f else 1f)) {
                        DashboardTheme(index != 0) {
                            Column(Modifier.width(296.dp).padding(top = 64.dp)) {
                                SelectionPanel(messages[index], actions[index], { handled++ }, { handled++ })
                            }
                        }
                    }
                }
            }
            for (index in actions.indices) {
                runner.runOnMainSync { mode.value = index }
                val message = bounds(awaitNode("Selection status") { it.text?.toString() == messages[index] })
                fun button(label: String) = bounds(awaitNode(label) { it.isClickable && it.childrenContain(label) })
                val dismiss = button("Dismiss")
                check(dismiss.top >= message.bottom && dismiss.height() >= 48 * app.resources.displayMetrics.density - 1)
                actions[index]?.let { label ->
                    val action = button(label)
                    check(kotlin.math.abs(dismiss.width() - action.width()) <= 1 && !android.graphics.Rect.intersects(dismiss, action))
                    click(label)
                } ?: click("Dismiss")
                assertEquals(index + 1, handled)
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun homeCalendarCollapseMovesTimetableToExactWeekHeight() {
        val db = "test-calendar-collapse.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline calendar animation fixture") }
        val activity = launch() as MainActivity
        val slot = mutableStateOf(LocalDate.of(2027, 2, 1))
        val night = mutableStateOf(false)
        val profile = Profile("fixture-calendar", "Calendar Example", 4)
        val decor = activity.window.decorView
        fun taggedNode(tag: String): SemanticsNode? {
            fun find(node: SemanticsNode): SemanticsNode? {
                if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
                return node.children.firstNotNullOfOrNull(::find)
            }
            return composeRoot(decor)?.semanticsOwner?.unmergedRootSemanticsNode?.let(::find)
        }
        fun timetableTop(): Float? {
            return taggedNode("home_timetable_card")?.positionInRoot?.y
        }
        fun currentTop(): Float {
            var top: Float? = null
            runner.runOnMainSync { top = timetableTop() }
            return checkNotNull(top)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33 && InstrumentationRegistry.getArguments().getString("calendarSlow") == "true") {
                assertEquals(5f, ValueAnimator.getDurationScale(), 0f)
            }
            runner.runOnMainSync {
                activity.setContent {
                    key(slot.value, night.value) {
                        DashboardTheme(night.value) {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                                HomeScreen(DashboardState(profile = profile), busy = false, error = null, today = slot.value,
                                    onSyncClick = {}, onEditClass = {}, attendanceTarget = 85, labBatch = null,
                                    onOpenBelowTargetCourses = {})
                            }
                        }
                    }
                }
            }
            val months = listOf(YearMonth.of(2027, 2), YearMonth.of(2027, 3), YearMonth.of(2027, 5))
            val lateJumps = mutableListOf<String>()
            for (dark in listOf(false, true)) for ((index, month) in months.withIndex()) {
                assertEquals(index + 4, monthGridWeeks(month).size)
                for (date in listOf(month.atDay(1), month.atEndOfMonth())) {
                    runner.runOnMainSync { night.value = dark; slot.value = date }
                    awaitLabel("Month")
                    val deadline = SystemClock.elapsedRealtime() + 5000
                    var daySelected = false
                    while (!daySelected && SystemClock.elapsedRealtime() < deadline) {
                        runner.runOnMainSync {
                            daySelected = taggedNode("week_day_$date")?.config?.getOrNull(SemanticsProperties.Selected) == true
                        }
                        if (!daySelected) SystemClock.sleep(50)
                    }
                    check(daySelected) { "The fixture week did not select $date" }
                    runner.runOnMainSync { check(taggedNode("home_month_pager") == null) }
                    val weekTop = currentTop()
                    click("Month")
                    val previous = bounds(awaitNode("Previous month arrow") { it.contentDescription?.toString() == "Previous month" })
                    val next = bounds(awaitNode("Next month arrow") { it.contentDescription?.toString() == "Next month" })
                    check(previous.right <= next.left && previous.centerY() == next.centerY())
                    runner.uiAutomation.waitForIdle(350, 5000)
                    SystemClock.sleep(1650)
                    runner.runOnMainSync {
                        check(taggedNode("month_day_$date")?.config?.getOrNull(SemanticsProperties.Selected) == true)
                    }
                    val monthTop = currentTop()
                    check(monthTop > weekTop) { "Month view did not expand for $date" }
                    val positions = mutableListOf(0L to monthTop)
                    val startMs = SystemClock.uptimeMillis()
                    val listener = ViewTreeObserver.OnPreDrawListener {
                        timetableTop()?.let { positions.add((SystemClock.uptimeMillis() - startMs) to it) }
                        true
                    }
                    runner.runOnMainSync { decor.viewTreeObserver.addOnPreDrawListener(listener) }
                    try {
                        click("Week")
                        SystemClock.sleep(1800)
                    } finally {
                        runner.runOnMainSync { decor.viewTreeObserver.removeOnPreDrawListener(listener) }
                    }
                    val samples = positions.map { it.second }
                    if (InstrumentationRegistry.getArguments().getString("frames") == "true") {
                        val directory = File(app.cacheDir, "resource-ui-frames").apply { mkdirs() }
                        File(directory, "calendar-${if (dark) "dark" else "light"}-$date.csv")
                            .writeText("frame,uptime_ms,timetable_top_px\n" + positions.mapIndexed { n, (ms, top) -> "$n,$ms,$top" }.joinToString("\n"))
                    }
                    runner.runOnMainSync { check(taggedNode("home_month_pager") == null) }
                    assertEquals("Timetable final top for $dark $date", weekTop, currentTop(), 1f)
                    check(samples.distinct().size >= 5 && samples.zipWithNext().none { (a, b) -> b > a + 1f }) {
                        "Uneven or reversed calendar collapse for $dark $date: $samples"
                    }
                    val latePairs = positions.dropWhile { it.second > weekTop + (monthTop - weekTop) * .13f }
                    val scale = android.provider.Settings.Global.getFloat(
                        app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
                    )
                    val frameInterval = 1000f / (decor.display?.refreshRate ?: 60f)
                    val easing = androidx.compose.animation.core.FastOutSlowInEasing
                    val distance = monthTop - weekTop
                    val tailHasJump = latePairs.zipWithNext().any { (a, b) ->
                        val elapsed = (b.first - a.first).toFloat().coerceAtLeast(frameInterval)
                        // The 5 dp bound is for the documented 5x slow-motion check. At normal
                        // speed compare against the actual 300 ms tween, allowing one vsync of
                        // pre-draw jitter and rounding to integer pixels at both ends.
                        val bound = if (scale >= 5f) {
                            5f * app.resources.displayMetrics.density * elapsed / frameInterval + 1f
                        } else {
                            val progress = (monthTop - a.second) / distance
                            var lo = 0f
                            var hi = 1f
                            repeat(14) {
                                val mid = (lo + hi) / 2f
                                if (easing.transform(mid) < progress) lo = mid else hi = mid
                            }
                            val end = (hi + (elapsed + frameInterval) / (300f * scale)).coerceAtMost(1f)
                            (easing.transform(end) - progress) * distance + 2f
                        }
                        a.second - b.second > bound
                    }
                    if (latePairs.isEmpty() || tailHasJump) {
                        lateJumps += "Late calendar height jump for $dark $date: $latePairs"
                    }
                }
            }
            check(lateJumps.isEmpty()) { lateJumps.joinToString("\n") }
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun detailHeaderKeepsTitleAndBackAlignedWithLargeTextAndRtl() {
        val db = "test-detail-header.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline header fixture") }
        val activity = launch() as MainActivity
        try {
            for (rtl in listOf(false, true)) {
                val direction = if (rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
                val positions = (0..2).map { mode ->
                    val title = "Header $mode"
                    val back = "Back $mode"
                    runner.runOnMainSync {
                        activity.setContent {
                            CompositionLocalProvider(
                                androidx.compose.ui.platform.LocalLayoutDirection provides direction,
                                LocalDensity provides Density(LocalDensity.current.density, 1.5f),
                            ) {
                                DashboardTheme(mode == 1, AccentColor.entries[mode]) {
                                    Box(Modifier.fillMaxSize().padding(20.dp)) {
                                        DetailPageHeader("Home", title, back, {},
                                            subtitle = if (mode == 0) null else "Subtitle") {
                                            if (mode == 2) Box(Modifier.size(48.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val heading = bounds(awaitNode(title) { it.text?.toString() == title })
                    val button = bounds(awaitNode(back) { it.contentDescription?.toString() == back })
                    listOf(if (rtl) heading.right else heading.left, heading.top,
                        if (rtl) button.right else button.left, button.top)
                }
                assertEquals(1, positions.distinct().size)
            }
        } finally {
            lateinit var modelJob: kotlinx.coroutines.Job
            runner.runOnMainSync {
                modelJob = ViewModelProvider(activity)[DashboardModel::class.java].viewModelScope.coroutineContext.job
                activity.finish()
            }
            runBlocking { withTimeout(5_000) { modelJob.join() } }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun subjectChartShowsEndSummaryOnlyAfterScrollingOverflow() {
        val db = "test-subject-chart-scroll.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline chart fixture") }
        val activity = launch() as MainActivity
        val courses = (1..14).map { index ->
            Course("chart-$index", "fixture", "CHART$index", "Synthetic subject $index", CourseType.THEORY,
                reportedPercent = if (index <= 2) 70.0 else 90.0,
                finalCie = if (index <= 3) 30.0 else 45.0, maxCie = 50.0)
        }
        val heights = List(2) { java.util.concurrent.ConcurrentSkipListSet<Float>() }
        val amount = mutableStateOf(2)
        val marks = mutableStateOf(false)
        try {
            runner.runOnMainSync {
                activity.setContent {
                    key(amount.value, marks.value) {
                        DashboardTheme(dark = marks.value) {
                            Column(Modifier.fillMaxSize().padding(16.dp)) {
                                val samples = heights[if (marks.value) 1 else 0]
                                val overflowing = amount.value == courses.size
                                Column(Modifier.drawWithContent {
                                    if (overflowing) samples.add(size.height)
                                    drawContent()
                                }) {
                                    SubjectComparisonChart(courses.take(amount.value), marks.value)
                                }
                            }
                        }
                    }
                }
            }
            awaitLabel("Attendance by subject")
            assertNoLabel("All subjects shown · 0 below target")
            assertNoLabel("All subjects shown · 2 below target")
            runner.runOnMainSync { amount.value = courses.size }
            for (marksMode in listOf(false, true)) {
                runner.runOnMainSync { marks.value = marksMode }
                awaitLabel(if (marksMode) "Final CIE by subject" else "Attendance by subject")
                assertNoLabel("All subjects shown · ${if (marksMode) 3 else 2} below target")
                val plot = bounds(awaitNode("Scrollable subject plot") { it.isScrollable })
                val inset = plot.width() / 10
                val from = plot.right - inset
                val to = plot.left + inset
                val y = plot.centerY()
                repeat(4) {
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(
                        runner.uiAutomation.executeShellCommand("input swipe $from $y $to $y 220")
                    ).use { it.readBytes() }
                    runner.uiAutomation.waitForIdle(350, 5000)
                }
                awaitLabel("All subjects shown · ${if (marksMode) 3 else 2} below target")
                assertEquals(1, heights[if (marksMode) 1 else 0].size)
            }
        } finally {
            lateinit var modelJob: kotlinx.coroutines.Job
            runner.runOnMainSync {
                modelJob = ViewModelProvider(activity)[DashboardModel::class.java].viewModelScope.coroutineContext.job
                activity.finish()
            }
            runBlocking { withTimeout(5_000) { modelJob.join() } }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    private fun findNodes(predicate: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> =
        runner.uiAutomation.rootInActiveWindow?.let { root ->
            findNodes(root) { it.packageName == app.packageName && predicate(it) }
        }.orEmpty()

    private fun findNodes(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
            if (predicate(node)) result += node
        }
        return result
    }

    private fun countVisibleLabels(label: String): Int =
        findNodes {
            it.isVisibleToUser &&
                (it.text?.toString() == label || it.contentDescription?.toString() == label)
        }.size

    private fun assertNoLabel(label: String) {
        runner.uiAutomation.waitForIdle(300, 5000)
        if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        assertEquals("Unexpected UI label found: $label", 0, countVisibleLabels(label))
    }

    private var scrollForwardNext = true

    private fun scrollIntoView(target: AccessibilityNodeInfo?) {
        if (target != null && target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)) {
            return
        }
        val action = if (scrollForwardNext) {
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
        } else {
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
        }
        var moved = false
        findNodes { it.isScrollable && it.isVisibleToUser }.forEach { container ->
            if (container.performAction(action)) moved = true
        }
        if (!moved) scrollForwardNext = !scrollForwardNext
    }

    private fun awaitNode(
        description: String,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 25_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
            val match = findNodes { it.isVisibleToUser && predicate(it) }.firstOrNull()
            if (match != null) return match
            scrollIntoView(findNodes(predicate).firstOrNull())
            SystemClock.sleep(150)
        }
        fail("Timed out waiting for synthetic Phase 3 UI: $description")
        error("Unreachable")
    }

    private fun clickNode(
        description: String,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ) {
        val deadline = SystemClock.elapsedRealtime() + 25_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
            val match = findNodes { it.isVisibleToUser && predicate(it) }.firstOrNull()
            if (match != null) {
                var action: AccessibilityNodeInfo? = match
                while (action != null && !action.isClickable) action = action.parent
                if (action?.isEnabled == true && action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            } else {
                scrollIntoView(findNodes(predicate).firstOrNull())
            }
            SystemClock.sleep(150)
        }
        fail("Timed out clicking synthetic Phase 3 UI: $description")
    }

    private fun awaitLabel(label: String) {
        awaitNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
    }

    private fun awaitLabelContaining(substring: String) {
        awaitNode(substring) {
            it.text?.toString()?.contains(substring) == true ||
                it.contentDescription?.toString()?.contains(substring) == true
        }
    }

    private fun click(label: String) =
        clickNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }

    // A course badge can have the same text as a filter chip.
    private fun clickFilter(label: String) = clickNode("filter $label") { node ->
        node.text?.toString() == label &&
            generateSequence(node) { it.parent }.any { it.isCheckable }
    }

    private fun clickByContentDescriptionPrefix(prefix: String) {
        clickNode("desc:$prefix") { it.contentDescription?.toString()?.startsWith(prefix) == true }
    }

    private fun setEditableField(index: Int, value: String, keepKeyboard: Boolean = false) {
        val deadline = SystemClock.elapsedRealtime() + 25_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
            val editables = findNodes { it.isEditable }
            if (index >= editables.size) scrollIntoView(null)
            val target = editables.getOrNull(index)
            if (target != null) {
                if (!target.isVisibleToUser) {
                    scrollIntoView(target)
                    SystemClock.sleep(120)
                }
                target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                runner.waitForIdleSync()
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                }
                if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                    if (keepKeyboard) {
                        awaitNode("typed time") { it.isEditable && it.text?.toString() == value }
                        return
                    }
                    runner.uiAutomation.waitForIdle(300, 5000)
                    if (runner.uiAutomation.windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }) {
                        runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                        runner.uiAutomation.waitForIdle(300, 5000)
                    }
                    return
                }
            }
            SystemClock.sleep(150)
        }
        fail("Timed out setting editable field index $index")
    }

    private fun setSliderProgress(targetValue: Float) {
        val setProgressId = AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id
        val slider = awaitNode("goal slider") {
            it.actionList.any { action -> action.id == setProgressId } &&
                (it.contentDescription?.toString()?.startsWith("Personal attendance goal") == true || it.rangeInfo != null)
        }
        val args = Bundle().apply {
            putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, targetValue)
        }
        if (!slider.performAction(setProgressId, args)) {
            fail("Could not set slider progress to $targetValue")
        }
        runner.waitForIdleSync()
    }

    private fun launch() = runner.startActivitySync(
        Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    )

    @Test fun teacherCorrectionClearsRecoveryWithoutDoubleCounting() {
        val db = "test-recovery.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline fixture") }
        DashboardModel.closeSharedDatabase()
        app.deleteDatabase(db)
        val profile = Profile("portal-" + "a".repeat(32) + "-4", "Sample", 4)
        val id = courseKey(profile.id, "CS302")
        val repo = DashboardModel.sharedRepository(app)
        fun importCounts(present: Int) = runBlocking {
            val course = Course(
                id, profile.id, "CS302", "Synthetic Algorithms", CourseType.THEORY,
                present = present, absent = 15 - present, conducted = 15, equalWeight = true,
                reportedPercent = 100.0 * present / 15,
            )
            val slots = (1..15).map { day ->
                AttendanceSlot(id, LocalDate.of(2026, 5, day).toString(), 540, 595, day <= present)
            }
            repo.savePortalBatch(AcademicBatch(profile, listOf(CourseSnapshot(course, slots = slots))), System.currentTimeMillis())
        }
        importCounts(10)
        val activity = launch() as MainActivity
        try {
            val courses = repo.courses(profile.id)
            runner.runOnMainSync {
                activity.setContent {
                    val snapshot = courses.collectAsState(emptyList()).value.singleOrNull()
                    DashboardTheme(false) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            if (snapshot != null) CourseDetailScreen(snapshot, LocalDate.of(2026, 5, 20)) {}
                        }
                    }
                }
            }
            awaitLabel("Attendance target")
            awaitLabel("What-if simulator")
            val toggle = "Can you recover missed attendance?"
            awaitLabel("10 / 15 classes")
            click(toggle)
            repeat(2) { index ->
                clickNode("recover absence") { it.contentDescription?.toString() == "Increase Recover absences" }
                awaitLabelContaining("${index + 1} of 5 recovered")
            }
            awaitLabel("12 / 15 classes")
            awaitLabelContaining("2 of 5 recovered")
            assertEquals(10, runBlocking { courses.first().single().course.present })
            importCounts(11)
            awaitLabel("11 / 15 classes")
            click(toggle)
            awaitLabelContaining("0 of 4 recovered")
            importCounts(11)
            awaitLabel("11 / 15 classes")
            clickNode("recover one") { it.contentDescription?.toString() == "Increase Recover absences" }
            awaitLabel("12 / 15 classes")
            awaitLabelContaining("Attend the next 5 classes to reach 85%")
            clickNode("miss one") { it.contentDescription?.toString() == "Increase Future missed" }
            awaitLabel("12 / 16 classes")
            click(toggle)
            awaitLabel("11 / 16 classes")
            click(app.getString(R.string.course_detail_reset))
            awaitLabel("11 / 15 classes")
            assertEquals(11, runBlocking { courses.first().single().slots.count { it.present } })
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun coursesFiltersCalendarBenchmarksGoalsSimulationsAndOfflinePreservation() = exerciseCourses(false)

    @Test fun academicSelectorDragAndTap() = exerciseCourses(true)

    private fun exerciseCourses(selectorOnly: Boolean) {
        val dbName = "test-phase3-ui.db"
        PortalSyncEnvironment.configureTestEnvironment(dbName) {
            error("Offline Phase 3 verification must not launch browser sync")
        }
        fun reset() {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        }
        reset()

        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
        val profileId = "portal-${account.id}-4"
        val profile = Profile(profileId, "Mira Example", 4)
        val repo = DashboardModel.sharedRepository(app)

        val cs301Id = courseKey(profileId, "CS301")
        val cs302Id = courseKey(profileId, "CS302")
        val csl303Id = courseKey(profileId, "CSL303")
        val cs304Id = courseKey(profileId, "CS304")
        val hs305Id = courseKey(profileId, "HS305")
        val me306Id = courseKey(profileId, "ME306")

        val batch = AcademicBatch(
            profile = profile,
            courses = listOf(
                CourseSnapshot(
                    course = Course(
                        id = cs301Id,
                        profileId = profileId,
                        code = "CS301",
                        name = "Synthetic Data Structures",
                        type = CourseType.THEORY,
                        present = 33,
                        absent = 4,
                        conducted = 37,
                        reportedPercent = 89.19,
                        threshold = 85.0,
                        equalWeight = true,
                        finalCie = 47.0,
                        maxCie = 50.0,
                        sourceDate = "2026-05-10",
                    ),
                    assessments = listOf(
                        Assessment(cs301Id, "quiz", "Quiz 1", "Quiz", Publication.PUBLISHED, 0.0, 10.0),
                        Assessment(cs301Id, "t2", "Test 2", "Test", Publication.PENDING, maximum = 30.0),
                    ),
                    slots = listOf(
                        AttendanceSlot(cs301Id, "2026-05-05", 540, 595, true),
                        AttendanceSlot(cs301Id, "2026-05-05", 840, 895, false),
                        AttendanceSlot(cs301Id, "2026-05-06", 600, 710, true),
                    ),
                ),
                CourseSnapshot(
                    course = Course(
                        id = cs302Id,
                        profileId = profileId,
                        code = "CS302",
                        name = "Synthetic Algorithms",
                        type = CourseType.THEORY,
                        present = 16,
                        absent = 4,
                        conducted = 20,
                        reportedPercent = 80.0,
                        threshold = 85.0,
                        equalWeight = true,
                    ),
                ),
                CourseSnapshot(
                    course = Course(
                        id = csl303Id,
                        profileId = profileId,
                        code = "CSL303",
                        name = "Synthetic Systems Lab",
                        type = CourseType.LAB,
                        present = 8,
                        absent = 2,
                        conducted = 10,
                        reportedPercent = 82.5,
                        threshold = 85.0,
                        equalWeight = false,
                    ),
                ),
                CourseSnapshot(
                    course = Course(
                        id = cs304Id,
                        profileId = profileId,
                        code = "CS304",
                        name = "Synthetic Networks",
                        type = CourseType.THEORY,
                        present = 14,
                        absent = 6,
                        conducted = 20,
                        reportedPercent = 70.0,
                        threshold = 85.0,
                        equalWeight = true,
                    ),
                ),
                CourseSnapshot(
                    course = Course(
                        id = hs305Id,
                        profileId = profileId,
                        code = "HS305",
                        name = "Synthetic Seminar",
                        type = CourseType.OTHER,
                        conducted = 0,
                        threshold = 85.0,
                    ),
                ),
                CourseSnapshot(
                    course = Course(
                        id = me306Id,
                        profileId = profileId,
                        code = "ME306",
                        name = "Synthetic Elective",
                        type = CourseType.OTHER,
                        present = null,
                        absent = null,
                        conducted = null,
                        reportedPercent = null,
                        threshold = 85.0,
                    ),
                ),
            ),
        )

        runBlocking {
            repo.savePortalBatch(batch, System.currentTimeMillis())
        }
        val initialSaved = runBlocking { repo.courses(profileId).first() }

        var activity = launch()
        try {
            awaitLabel(app.expectedHomeGreeting())
            click("Academics")
            if (selectorOnly) {
                // The selector and chart are both in the initial viewport. Never issue a
                // scroll while the inbound section is still translating into that viewport.
                fun center(label: String): android.graphics.Rect {
                    val deadline = SystemClock.uptimeMillis() + 5000
                    while (SystemClock.uptimeMillis() < deadline) {
                        if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                        findNodes { it.isVisibleToUser && it.text?.toString() == label }
                            .firstOrNull()?.let { return bounds(it) }
                        SystemClock.sleep(50)
                    }
                    error("Missing visible selector or chart: $label")
                }
                center("Attendance by subject")
                runner.uiAutomation.waitForIdle(500, 5000)
                val attendance = center("Attendance")
                val marks = center("Marks")
                val y = attendance.centerY()
                runner.uiAutomation.executeShellCommand(
                    "input swipe ${attendance.centerX()} $y ${marks.centerX()} $y 680"
                ).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
                center("Final CIE by subject")
                runner.uiAutomation.waitForIdle(350, 5000)
                val target = center("Attendance")
                pressAt(target.exactCenterX(), target.exactCenterY())
                center("Attendance by subject")
                // Optional interactive window for emulator recordings of this synthetic fixture.
                val preview = InstrumentationRegistry.getArguments().getString("selectorPreviewSeconds")
                    ?.toLongOrNull()?.coerceIn(0, 180) ?: 0L
                if (preview > 0) SystemClock.sleep(preview * 1000)
                return
            }
            awaitLabel("Attendance by subject")
            assertNoLabel("Swipe across subjects · Tap a bar for details")
            assertNoLabel("Tap a bar for details")
            clickByContentDescriptionPrefix("CS301 · Synthetic Data Structures · 89.19% · 85% or higher")
            awaitLabel("Synthetic Data Structures · 89.19%")

            // Keep the filters and one actionable attendance line per course.
            awaitLabel("Synthetic Data Structures")
            awaitLabel("Synthetic Algorithms")
            awaitLabel("Synthetic Systems Lab")
            awaitLabel("Synthetic Networks")
            awaitLabel("Synthetic Seminar")
            awaitLabel("Below 75%")
            assertNoLabel("75–<85%")
            assertNoLabel("≥85%")
            assertNoLabel("Count estimate · weights unknown")
            awaitLabelContaining("Attend 20 to reach 85%")
            awaitLabelContaining("Attend 7 to reach 85%")
            awaitLabelContaining("Can miss 1 for 85%")

            clickFilter(app.getString(R.string.courses_filter_theory))
            awaitLabel("Synthetic Algorithms")
            assertNoLabel("Synthetic Systems Lab")
            assertNoLabel("Synthetic Seminar")

            clickFilter(app.getString(R.string.courses_filter_lab))
            awaitLabel("Synthetic Systems Lab")
            assertNoLabel("Synthetic Data Structures")

            clickFilter(app.getString(R.string.courses_filter_below_75))
            awaitLabel("Synthetic Networks")
            assertNoLabel("Synthetic Algorithms")

            clickFilter(app.getString(R.string.home_below_target_filter, 85))
            awaitLabel("Synthetic Algorithms")
            awaitLabel("Synthetic Systems Lab")
            awaitLabel("Synthetic Networks")
            assertNoLabel("Synthetic Data Structures")

            clickFilter(app.getString(R.string.courses_filter_all))
            awaitLabel("Synthetic Data Structures")

            // Component scores appear only inside the marks detail sheet.
            click(app.getString(R.string.academics_segment_marks))
            awaitLabel("Final CIE by subject")
            clickByContentDescriptionPrefix("CS301 · Synthetic Data Structures · 47/50")
            awaitLabel("Synthetic Data Structures · 47/50")
            awaitLabel("47 / 50")
            assertNoLabel("0 / 10")
            click("Synthetic Data Structures")
            awaitLabel("Components")
            awaitLabel("0 / 10")
            awaitLabel("Pending")
            click("Back to marks")
            awaitLabel("Final CIE by subject")
            click(app.getString(R.string.academics_segment_courses))
            awaitLabel("Attendance by subject")

            // Open CS302 (16/20 = 80%) to test streamlined hierarchy, 75/85/90 + slider, next absence, what-if
            click("Synthetic Algorithms")
            assertNoLabel("75% & 85% benchmarks")
            assertNoLabel("Remaining classes (optional)")
            awaitLabel("Below 85% target")
            assertNoLabel("75 to <85%")
            awaitLabelContaining("Attend the next 7 classes to reach 85%")
            awaitLabelContaining("76.19%")

            click("75%")
            awaitLabelContaining("Can miss 1 class at 75%")

            click("90%")
            awaitLabelContaining("Attend the next 20 classes to reach 90%")

            setSliderProgress(100f)
            awaitLabelContaining("100% is unreachable")

            click("Use default 85%")
            awaitLabelContaining("Attend the next 7 classes to reach 85%")

            click("Can you recover missed attendance?")
            repeat(2) { index ->
                clickNode("recover absence") {
                    it.contentDescription?.toString() == "Increase Recover absences"
                }
                awaitLabelContaining("${index + 1} of 4 recovered")
            }
            awaitLabelContaining("80% → 90%")
            awaitLabel("18 / 20 classes")
            awaitLabelContaining("2 of 4 recovered")
            click("Can you recover missed attendance?")
            awaitLabel("16 / 20 classes")
            assertNoLabel("Recover absences")

            // Back returns to Courses list
            click("Back to courses")
            awaitLabel("Synthetic Data Structures")

            // Open CS301 and inspect multiple sessions on 2026-05-05
            click("Synthetic Data Structures")
            val may2026Label = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
                .format(LocalDate.of(2026, 5, 1))
            val may5Prefix = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())
                .format(LocalDate.of(2026, 5, 5))
            click(app.getString(R.string.course_detail_calendar_latest))
            awaitLabelContaining(may2026Label)
            clickByContentDescriptionPrefix(may5Prefix)
            awaitLabel("09:00 – 09:55")
            awaitLabel("14:00 – 14:55")
            awaitLabel("Present")
            awaitLabel("Absent")
            click("Back to courses")
            awaitLabel("Synthetic Systems Lab")

            // Open differing-percent lab (CSL303: 8/10 = 80%, portal 82.5%): count estimate simulator works
            click("Synthetic Systems Lab")
            assertNoLabel("Targets & simulations unavailable")
            assertNoLabel("75% & 85% benchmarks")
            awaitLabel("82.5%")
            awaitLabel("Portal shows 82.5%, your class count gives 80%")
            assertNoLabel("Count estimate · 8/10 (80%) vs 82.5% portal")
            awaitLabelContaining("Attend the next 4 classes to reach 85% (est.)")
            click("Can you recover missed attendance?")
            repeat(1) {
                clickNode("recover absence") {
                    it.contentDescription?.toString() == "Increase Recover absences"
                }
                awaitLabelContaining("1 of 2 recovered")
            }
            awaitLabel("90%")
            awaitLabel("9 / 10 classes (est.)")
            click("Back to courses")

            // Open zero-conducted seminar (HS305): 0/0 baseline simulates future classes without fabricated %
            click("Synthetic Seminar")
            assertNoLabel("Targets & simulations unavailable")
            awaitLabelContaining("0 conducted so far")
            awaitLabel("0 / 0 classes")
            clickNode("increase future missed") {
                it.contentDescription?.toString() == "Increase Future missed"
            }
            runner.waitForIdleSync()
            awaitLabel("0 / 1 classes")
            click(app.getString(R.string.course_detail_reset))
            awaitLabel("0 / 0 classes")
            click("Back to courses")

            // Open genuinely missing counts (ME306): manual what-if counts validated with zero fabricated defaults
            click("Synthetic Elective")
            awaitLabelContaining("Counts unavailable")
            awaitLabel("Attended")
            assertNoLabel("Enter valid attended and conducted counts above to simulate.")
            setEditableField(0, "25")
            setEditableField(1, "20")
            awaitLabel("Cannot exceed conducted")
            setEditableField(0, "16")
            awaitLabel("80%")
            awaitLabel("16 / 20 classes (manual)")
            awaitLabelContaining("Attend the next 7 classes to reach 85%")
            click("Can you recover missed attendance?")
            repeat(2) { index ->
                clickNode("recover absence") {
                    it.contentDescription?.toString() == "Increase Recover absences"
                }
                awaitLabelContaining("${index + 1} of 4 recovered")
            }
            awaitLabelContaining("80% → 90%")
            awaitLabel("18 / 20 classes (manual)")
            click(app.getString(R.string.course_detail_reset))
            awaitLabel("Attended")
            assertNoLabel("Enter valid attended and conducted counts above to simulate.")
            click("Back to courses")

            // Verify zero data mutation in Room
            assertEquals(initialSaved, runBlocking { repo.courses(profileId).first() })

            // Verify offline reopening and account isolation
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            activity = launch()
            awaitLabel(app.expectedHomeGreeting())
            click("Academics")
            awaitLabel("Synthetic Data Structures")

            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            store.configure("1MS24ZZ001", LocalDate.of(2001, 2, 2))
            activity = launch()
            awaitLabel(app.getString(R.string.home_no_synced_semester))
            click("Academics")
            assertNoLabel("Synthetic Data Structures")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    // Opt in only on a device configured for edge navigation.
    private fun edgeSwipe(commit: Boolean, held: () -> Unit) {
        val display = app.resources.displayMetrics
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, fraction: Float) {
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action,
                2f + fraction * display.widthPixels, display.heightPixels * .44f, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { check(runner.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, 0f)
        try {
            for (i in 1..12) {
                SystemClock.sleep(16)
                send(MotionEvent.ACTION_MOVE, i * .025f)
            }
            SystemClock.sleep(120)
            held()
            if (!commit) for (i in 11 downTo 0) {
                SystemClock.sleep(16)
                send(MotionEvent.ACTION_MOVE, i * .025f)
            }
        } finally {
            send(MotionEvent.ACTION_UP, if (commit) .3f else 0f)
        }
        SystemClock.sleep(650)
    }

    // Drive the owning window's dispatcher, including the separate Material sheet dialog.
    private fun previewBack(dispatcher: OnBackPressedDispatcher, edge: Int = BackEventCompat.EDGE_LEFT) {
        runner.runOnMainSync {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, edge))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(140f, 400f, .42f, edge))
        }
        runner.waitForIdleSync()
    }

    private fun cancelBack(dispatcher: OnBackPressedDispatcher) {
        previewBack(dispatcher)
        runner.runOnMainSync { dispatcher.dispatchOnBackCancelled() }
        runner.uiAutomation.waitForIdle(400, 5000)
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun composeRoot(v: View): ViewRootForTest? {
        if (v is ViewRootForTest) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) {
            composeRoot(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun checkSheetBack(afterCancel: () -> Unit = {}) {
        runner.uiAutomation.waitForIdle(450, 5000)
        lateinit var dialog: ComponentDialog
        runner.runOnMainSync {
            dialog = WindowInspector.getGlobalWindowViews()
                .mapNotNull { it.findViewTreeOnBackPressedDispatcherOwner() as? ComponentDialog }
                .single { it.isShowing }
        }
        fun labelPositions(): Map<Int, Float> {
            val positions = mutableMapOf<Int, Float>()
            fun visit(node: SemanticsNode) {
                if (node.config.getOrNull(SemanticsProperties.Text) != null) {
                    positions[node.id] = node.positionInRoot.x
                }
                node.children.forEach(::visit)
            }
            runner.runOnMainSync {
                val root = checkNotNull(composeRoot(checkNotNull(dialog.window).decorView))
                visit(root.semanticsOwner.unmergedRootSemanticsNode)
            }
            return positions
        }
        val dispatcher = dialog.onBackPressedDispatcher
        SystemClock.sleep(450)
        val before = labelPositions()
        previewBack(dispatcher)
        SystemClock.sleep(150)
        val held = labelPositions()
        runner.runOnMainSync { dispatcher.dispatchOnBackCancelled() }
        SystemClock.sleep(650)
        runner.runOnMainSync { check(dialog.isShowing) }
        if (ValueAnimator.areAnimatorsEnabled()) {
            val moved = before.keys.intersect(held.keys).filter { id ->
                kotlin.math.abs(before.getValue(id) - held.getValue(id)) > 1f
            }
            check(moved.isNotEmpty()) { "No sheet scale during held Back" }
            val after = labelPositions()
            check(moved.any { id -> after[id]?.let { kotlin.math.abs(it - before.getValue(id)) <= 1f } == true })
        }
        afterCancel()
        previewBack(dispatcher)
        runner.runOnMainSync { dispatcher.onBackPressed() }
        val deadline = SystemClock.elapsedRealtime() + 5000
        var showing = true
        while (showing && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(50)
            runner.runOnMainSync { showing = dialog.isShowing }
        }
        check(!showing) { "Sheet still showing after committed Back" }
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun publicSyllabusNavigationAndSearch() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("publicSyllabus") == "true")
        val db = "test-syllabus-navigation.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("No portal") }
        val activity = launch() as MainActivity
        val file = java.io.File(app.filesDir, "syllabus/EIE-2-2025.pdf")
        val existed = file.exists()
        try {
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(false) {
                        Row(Modifier.padding(top = 48.dp)) { CourseSyllabusAction("25EI31", 3) }
                    }
                }
            }
            click("View syllabus")
            awaitLabel("Page 16 / 98")
            awaitLabel("Page 16")
            click("Search PDF")
            setEditableField(0, "amplifier")
            awaitLabel("Page 20 / 98")
            awaitLabel("Page 20")
            click("Close search")
            click("PDF actions")
            click("Go to page")
            setEditableField(0, "58")
            click("Go")
            awaitLabel("Page 58 / 98")
            click("Page navigation")
            click("Contents")
            setEditableField(0, "25EI32")
            click("ANALOG ELECTRONIC CIRCUITS")
            awaitLabel("Page 20 / 98")
            for (label in listOf("Save to phone", "Share PDF")) {
                click(label)
                val deadline = SystemClock.elapsedRealtime() + 12000
                while (true) {
                    val owner = runner.uiAutomation.rootInActiveWindow?.packageName?.toString()
                    if (owner != null && owner != app.packageName && owner != "com.android.systemui") break
                    check(SystemClock.elapsedRealtime() < deadline) { "No system dialog for $label" }
                    SystemClock.sleep(150)
                }
                runner.uiAutomation.waitForIdle(500, 5000)
                if (label == "Save to phone" &&
                    InstrumentationRegistry.getArguments().getString("saveOnDisposableEmulator") == "true") {
                    val root = checkNotNull(runner.uiAutomation.rootInActiveWindow)
                    check(root.packageName.toString().endsWith("documentsui"))
                    val save = root.findAccessibilityNodeInfosByText("Save").first {
                        it.isClickable && it.text?.toString().equals("Save", ignoreCase = true)
                    }
                    check(save.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                } else {
                    runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                    if (label == "Save to phone") {
                        runner.uiAutomation.waitForIdle(750, 5000)
                        if (runner.uiAutomation.rootInActiveWindow?.packageName.toString().endsWith("documentsui")) {
                            runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                        }
                    }
                }
                awaitLabel("Page 20 / 98")
            }
            click("Back")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            if (!existed) file.delete()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun cachedSearchSurvivesActivityRecreation() {
        val db = "test-paper-rotation.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline fixture") }
        val store = PortalAccountStore(app)
        val cacheDir = File(app.filesDir, "resource-archive")
        var activity: MainActivity? = null
        try {
            val account = store.configure("ROTATIONFIXTURE", LocalDate.of(2000, 1, 1))
            val profile = Profile("portal-${account.id}-3", "Synthetic Learner", 3, branch = "EIE")
            runBlocking {
                DashboardModel.sharedDatabase(app).academicDao().upsertProfile(profile)
                DashboardModel.selectActiveProfile(app, profile.id)
                ArchiveCache(cacheDir).write("eie", 2, listOf(ArchivePaper(
                    "synthetic2026x", "Synthetic Circuits", "TEST301", listOf(3),
                    "Jan–Mar 2026", "SEE", "circuits.pdf", programmes = setOf("B.E."))))
            }
            activity = launch() as MainActivity
            click("Academics")
            click("Resources")
            click("Question papers")
            awaitLabel("Synthetic Circuits")
            click("Refresh question papers")
            awaitLabel("Retry")
            setEditableField(0, "unmatched")
            awaitLabel("No matching papers")
            runner.uiAutomation.waitForIdle(500, 5000)
            // Sample both bounds from the same accessibility tree after the IME settles.
            val deadline = SystemClock.uptimeMillis() + 2500
            var stable = 0
            var previous: Pair<android.graphics.Rect, android.graphics.Rect>? = null
            while (SystemClock.uptimeMillis() < deadline && stable < 3) {
                if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                val nodes = findNodes { it.isVisibleToUser && (it.isEditable || it.text?.toString() == "Retry") }
                val retry = nodes.firstOrNull { it.text?.toString() == "Retry" }?.let { bounds(it) }
                val field = nodes.firstOrNull { it.isEditable }?.let { bounds(it) }
                val current = if (retry != null && field != null) retry to field else null
                stable = if (current != null && current == previous && current.first.bottom <= current.second.top) stable + 1 else 0
                previous = current
                SystemClock.sleep(50)
            }
            check(stable == 3) { "Retry did not settle above search: $previous" }
            activity = recreateDashboard(activity)
            awaitLabel("No matching papers")
            awaitLabel("Retry")
            awaitNode("restored query") { it.isEditable && it.text?.toString() == "unmatched" }
            click("Clear search")
            awaitLabel("Synthetic Circuits")
            click("Synthetic Circuits")
            awaitLabel("Jan–Mar 2026 · SEE")
            activity = recreateDashboard(activity)
            awaitLabel("Jan–Mar 2026 · SEE")
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            File(cacheDir, "eie-2.json").delete()
            store.forget()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun favouriteRemovalRetriesAfterTemporaryFileFailure() = runBlocking {
        val removals = dev.msritian.resources.SavedRemovals.get(app)
        val key = "pyq-${java.util.UUID.randomUUID()}"
        // A non-empty directory at the synthetic file path makes deleteIfExists fail once.
        val directory = File(app.filesDir, "syllabus/$key.pdf")
        check(directory.mkdirs())
        val blocker = File(directory, "fixture")
        try {
            check(blocker.createNewFile())
            removals.stage(setOf(key), 100)
            withTimeout(5000) { removals.state.first { it.retrying && key in it.pending } }
            check(blocker.delete())
            withTimeout(12000) { removals.state.first { !it.retrying && key in it.deletedImports } }
            check(!directory.exists() && key !in removals.state.value.pending)
        } finally {
            blocker.delete()
            directory.delete()
        }
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun resourceSetupIllustratesMissingChoicesAndOpensPickerInPlace() {
        val db = "test-resource-setup.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline resource setup fixture") }
        val activity = launch() as MainActivity
        val store = ResourceContextStore(app, "fixture-resource-setup")
        store.reset()
        val blank = ResourceContext(null, null)
        val selection = ResourceSelection(blank, store)
        var destination by mutableStateOf(ResourceDestination.SYLLABUS)
        var large by mutableStateOf(false)
        var query by mutableStateOf("")
        fun checkSetup(title: String, frame: String) {
            dashboardBounds(activity, title)
            dashboardBounds(activity, if (selection.value.ready) "Change branch or semester" else "Set up resources")
            runner.runOnMainSync {
                fun hasArt(node: SemanticsNode): Boolean =
                    (node.config.getOrNull(SemanticsProperties.TestTag) == "setup_${destination.name}_art" &&
                        !node.boundsInWindow.isEmpty) || node.children.any(::hasArt)
                check(hasArt(checkNotNull(composeRoot(activity.window.decorView)).semanticsOwner.unmergedRootSemanticsNode))
            }
            if (InstrumentationRegistry.getArguments().getString("frames") == "true") {
                SystemClock.sleep(950)
                captureResourceFrame("setup-$frame")
            }
        }
        try {
            runner.runOnMainSync {
                activity.setContent {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, if (large) 2f else 1f)) {
                        DashboardTheme(large, if (large) AccentColor.TEAL else AccentColor.PURPLE) {
                            androidx.compose.material3.Surface(color = MsritianTheme.colors.background) {
                                Box(Modifier.fillMaxSize().padding(top = 30.dp, bottom = 48.dp)) {
                                    ResourceDestinationScreen(destination, androidx.compose.foundation.lazy.rememberLazyListState(),
                                        selection, rememberLibrarySession(), false, { false }, 0.dp, 0.dp, query,
                                        rememberSavedResourcesUi(), {}, ArchiveEnrollment(blank, emptyMap()))
                                    val back = HeaderAction(HeaderIcon.BACK, "Back to Resources", "header_back") {}
                                    GlassHeader(HeaderPage("Academics", null, null),
                                        HeaderPage(destination.title, back, null, subtitle = selection.value.headerSubtitle),
                                        null, androidx.compose.ui.graphics.rememberGraphicsLayer(), 0.dp,
                                        { 1f }, { 0f }, { 1f }, {}, {})
                                }
                            }
                        }
                    }
                }
            }
            check(blank.canBrowse(ResourceDestination.SAVED))
            checkSetup("Choose your branch and semester", "both")
            runner.runOnMainSync {
                destination = ResourceDestination.PAPERS
                selection.update(ResourceContext(findResourceBranch("EIE"), null))
                large = true
            }
            checkSetup("Choose your semester", "semester")
            runner.runOnMainSync {
                destination = ResourceDestination.SYLLABUS
                selection.update(ResourceContext(findResourceBranch("CHEM"), 3))
                large = false
            }
            checkSetup("No verified syllabus", "unavailable")
            runner.runOnMainSync { selection.update(ResourceContext(null, 3)) }
            checkSetup("Choose your branch", "branch")
            tapBounds(dashboardBounds(activity, "Set up resources"))
            awaitLabel("Branch & semester")
            click("Branch")
            click("Computer Science & Engineering")
            click("Done")
            dashboardBounds(activity, "Core")
            check(selection.value == ResourceContext(findResourceBranch("CSE"), 3))
            runner.runOnMainSync { query = "unmatched-course-xyz" }
            val emptyTitle = dashboardBounds(activity, "No matching courses")
            val link = dashboardBounds(activity, "Department website ↗")
            check(link.top > emptyTitle.bottom && kotlin.math.abs(link.centerX() - emptyTitle.centerX()) <= 2)
            if (InstrumentationRegistry.getArguments().getString("frames") == "true") {
                SystemClock.sleep(950)
                captureResourceFrame("setup-syllabus-no-match")
            }
            runner.runOnMainSync { query = "" }
            dashboardBounds(activity, "Core")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.reset()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun resourcesOpenOfflineWithoutPortalCourses() {
        val db = "test-resources.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline fixture") }
        val store = PortalAccountStore(app)
        val file = File(app.filesDir, "syllabus/EIE-2-2025.pdf")
        val archive = ArchivePaper("synthetic2026x", "Synthetic Circuits", "TEST301", listOf(3),
            "Jan–Mar 2026", "SEE", "circuits.pdf", programmes = setOf("B.E."))
        val paper = File(app.filesDir, "syllabus/${archive.key}.pdf")
        val outsideCopy = File.createTempFile("resource-original-", ".pdf", app.cacheDir)
        val imports = PapersStore(app.filesDir)
        var imported: dev.msritian.resources.SavedPaper? = null
        val cacheDir = File(app.filesDir, "resource-archive")
        val cache = ArchiveCache(cacheDir)
        var activity: MainActivity? = null
        try {
            val account = store.configure("RESOURCEFIXTURE", LocalDate.of(2000, 1, 1))
            val profile = Profile("portal-${account.id}-3", "Synthetic Learner", 3, branch = "EIE")
            runBlocking {
                DashboardModel.sharedDatabase(app).academicDao().upsertProfile(profile)
                DashboardModel.selectActiveProfile(app, profile.id)
                cache.write("eie", 2, listOf(archive))
            }
            writeSyntheticResource(file)
            writeSyntheticResource(paper)
            writeSyntheticResource(outsideCopy, textSize = 24f)
            val savedImport = runBlocking {
                (imports.add(PaperDetails.imported("Synthetic reference"), open = outsideCopy::inputStream)
                    as PaperImport.Added).paper
            }
            imported = savedImport
            val library = ResourceLibrary(app)
            library.open(savedImport.key, "Synthetic reference", "", 2, 2)
            library.setBookmark(savedImport.key, 1, true)
            val beforeRemoval = checkNotNull(library.snapshot().documents[savedImport.key])
            val screen = launch() as MainActivity
            activity = screen
            val model = ViewModelProvider(screen)[DashboardModel::class.java]
            for (appearance in listOf(Appearance.LIGHT, Appearance.DARK)) {
                runner.runOnMainSync { model.chooseAppearance(appearance) }
                runBlocking { withTimeout(5000) { model.state.first { it.appearance == appearance } } }
                if (appearance == Appearance.LIGHT) {
                    click("Academics")
                    click("Marks")
                    click("Resources")
                }
                awaitLabel("EIE · Sem 3")
                val theme = appearance.name.lowercase(Locale.ROOT)
                captureResourceFrame("$theme-home")
                click("Change branch and semester")
                click("Branch")
                awaitLabel("My branch")
                val ownBranch = awaitNode("own branch in full list") {
                    it.text?.toString() == "Electronics & Instrumentation Engineering" &&
                        it.parent?.childrenContain("EIE") == true
                }
                check(bounds(ownBranch).top > bounds(awaitNode("pinned branch shortcut") {
                    it.text?.toString() == "My branch"
                }).top)
                captureResourceFrame("$theme-branches")
                setEditableField(0, "Computer Science")
                click("Computer Science & Engineering")
                awaitLabel("CSE")
                click("Reset to my profile")
                click("Done")
                click("Syllabus")
                awaitLabel("Semesters 3 & 4")
                awaitNode("Syllabus header with branch and semester") {
                    it.isHeading && it.text?.toString() == "Syllabus" && it.stateDescription?.toString() == "EIE · Sem 3"
                }
                captureResourceFrame("$theme-syllabus")
                verifyResourceKeyboard(screen, "Search courses", "25EI32", "Analog Electronic Circuits", theme)
                click("Scheme & syllabus")
                awaitLabel("Page 1 / 2")
                click("Back")
                awaitLabel("Semesters 3 & 4")
                click("Back to Resources")
                awaitLabel("Change branch and semester")
                SystemClock.sleep(800)
                assertNoLabel("Exam type")
                assertNoLabel("Refresh question papers")
                click("Question papers")
                awaitLabel("Synthetic Circuits")
                awaitNode("Question papers header with branch and semester") {
                    it.isHeading && it.text?.toString() == "Question papers" && it.stateDescription?.toString() == "EIE · Sem 3"
                }
                captureResourceFrame("$theme-papers")
                verifyResourceKeyboard(screen, "Search question papers", "circuits", "Synthetic Circuits", theme)
                val type = bounds(awaitNode("Exam type chip") { it.text?.toString() == "Exam type" }.parent)
                click("Exam type")
                val menu = bounds(awaitNode("All exam types") { it.text?.toString() == "All exam types" })
                check(menu.left >= type.left - 24 && menu.top >= type.bottom - 4) { "Exam menu $menu, chip $type" }
                captureResourceFrame("$theme-exam-menu")
                pressAt(menu.exactCenterX(), menu.exactCenterY())
                val subject = awaitNode("paper subject") { it.text?.toString() == "Synthetic Circuits" }
                val subjectRow = bounds(generateSequence(subject) { it.parent }.first { it.isClickable })
                // Clearing the query restores collapsed rows. Exercise the chevron in both directions.
                fun tapChevron() = pressAt(subjectRow.right - 18f, subjectRow.exactCenterY())
                assertNoLabel("Jan–Mar 2026 · SEE")
                tapChevron()
                awaitLabel("Jan–Mar 2026 · SEE")
                tapChevron()
                assertNoLabel("Jan–Mar 2026 · SEE")
                tapChevron()
                awaitLabel("Jan–Mar 2026 · SEE")
                click("Add Synthetic Circuits Jan–Mar 2026 · SEE to Favourites")
                val entry = bounds(awaitNode("question paper date") { it.text?.toString()?.startsWith("Jan–Mar 2026") == true })
                pressAt(entry.exactCenterX(), entry.exactCenterY())
                awaitLabel("Page 1 / 2")
                click("Back")
                awaitLabel("Refresh question papers")
                if (Build.VERSION.SDK_INT >= 34) previewBack(screen.onBackPressedDispatcher)
                runner.runOnMainSync { screen.onBackPressedDispatcher.onBackPressed() }
                awaitLabel("Recent files")
                click("Favourites")
                awaitLabel("Import PDF")
                captureResourceFrame("$theme-saved")
                awaitLabel("Synthetic reference")
                if (appearance == Appearance.DARK) {
                    val reference = awaitNode("Synthetic reference import") { node ->
                        node.actionList.any { it.label?.toString() == "Remove from Favourites" } &&
                            node.childrenContain("Synthetic reference")
                    }
                    val row = bounds(reference)
                    pressAt(row.exactCenterX(), row.exactCenterY(), 720L)
                    awaitLabel("1 selected")
                    activity = recreateDashboard(screen)
                    awaitLabel("1 selected")
                    awaitLabel("Synthetic reference")
                    click("Select all")
                    awaitLabel("2 selected")
                    click("Delete all")
                    awaitLabel("Remove 2 from Favourites?")
                    click("Delete")
                    awaitLabel("Undo")
                    assertNoLabel("Synthetic reference")
                    check(imports.file(savedImport).readBytes().contentEquals(outsideCopy.readBytes()))
                    click("Undo")
                    awaitLabel("Synthetic reference")
                    check(library.snapshot().documents[savedImport.key] == beforeRemoval)
                    check(imports.file(savedImport).readBytes().contentEquals(outsideCopy.readBytes()))
                    val action = awaitNode("imported row remove") { node ->
                        node.actionList.any { it.label?.toString() == "Remove from Favourites" } &&
                            node.childrenContain("Synthetic reference")
                    }
                    check(action.performAction(action.actionList.first { it.label?.toString() == "Remove from Favourites" }.id))
                    awaitLabel("Remove imported PDF?")
                    click("Remove")
                    awaitLabel("Undo")
                    click("Back to Resources")
                    runBlocking {
                        withTimeout(15_000L) {
                            dev.msritian.resources.SavedRemovals.get(app).state.first { savedImport.key in it.deletedImports }
                        }
                    }
                    check(runBlocking { imports.list() }.none { it.key == savedImport.key })
                    check(library.snapshot().documents[savedImport.key] == null)
                    check(!imports.file(savedImport).exists() && outsideCopy.isFile)
                    assertNoLabel("Synthetic reference")
                    click("Favourites")
                    assertNoLabel("Synthetic reference")
                }
                val removeId = awaitNode("Remove from Favourites action") { node ->
                    node.actionList.any { it.label?.toString() == "Remove from Favourites" }
                }.let { node ->
                    node to node.actionList.single { it.label?.toString() == "Remove from Favourites" }.id
                }
                check(removeId.first.performAction(removeId.second))
                click("Undo")
                awaitLabel("Synthetic Circuits")
                if (appearance == Appearance.DARK) {
                    val last = awaitNode("Last favourite") { row ->
                        row.actionList.any { it.label?.toString() == "Remove from Favourites" }
                    }
                    check(last.performAction(last.actionList.first { it.label?.toString() == "Remove from Favourites" }.id))
                    awaitLabel("Undo")
                    fun emptyBounds() = bounds(awaitNode("Empty favourites") { it.text?.toString() == "No favourites yet" })
                    val before = emptyBounds()
                    runBlocking { withTimeout(15_000L) {
                        dev.msritian.resources.SavedRemovals.get(app).state.first { it.pending.isEmpty() }
                    } }
                    // The state emission precedes the frame that removes the notice.
                    val undoDeadline = SystemClock.elapsedRealtime() + 2_000L
                    while (SystemClock.elapsedRealtime() < undoDeadline) {
                        if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                        if (countVisibleLabels("Undo") == 0) break
                        SystemClock.sleep(32)
                    }
                    assertNoLabel("Undo")
                    assertEquals(before, emptyBounds())
                }
                click("Back to Resources")
                awaitLabel("Recent files")
                ResourceLibrary(app).setFavourite(archive.key, false)
            }
            fun selectedSection(label: String) {
                awaitNode("$label selected") { node ->
                    node.text?.toString() == label && generateSequence(node) { it.parent }.any { it.isSelected }
                }
            }
            fun swipeSection(left: Boolean) {
                val display = app.resources.displayMetrics
                val near = display.widthPixels / 5
                val far = display.widthPixels - near
                val y = display.heightPixels * 3 / 5
                val (from, to) = if (left) far to near else near to far
                runner.uiAutomation.executeShellCommand("input swipe $from $y $to $y 230").use {
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
                }
            }
            selectedSection("Resources")
            swipeSection(false)
            selectedSection("Marks")
            swipeSection(false)
            selectedSection("Attendance")
            swipeSection(true)
            selectedSection("Marks")
            swipeSection(true)
            selectedSection("Resources")
            click("Attendance")
            selectedSection("Attendance")
            click("Resources")
            selectedSection("Resources")

        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            imported?.let { runBlocking { imports.remove(app, it) } }
            outsideCopy.delete()
            file.delete()
            paper.delete()
            File(cacheDir, "eie-2.json").delete()
            ResourceLibrary(app).forget("EIE-2-2025")
            ResourceLibrary(app).forget(archive.key)
            store.forget()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun profileSheetsPlaceDoneOnTrailingEdgeAndReplayTour() {
        val db = "test-profile-sheet-polish.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline Profile fixture") }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            val account = store.configure("PROFILEFIXTURE", LocalDate.of(2000, 1, 1))
            val profile = Profile("portal-${account.id}-3", "Synthetic Learner", 3, branch = "EIE")
            runBlocking {
                DashboardModel.sharedDatabase(app).academicDao().upsertProfile(profile)
                DashboardModel.selectActiveProfile(app, profile.id)
            }
            val screen = launch() as MainActivity
            activity = screen
            val model = ViewModelProvider(screen)[DashboardModel::class.java]
            for (theme in listOf(Appearance.LIGHT, Appearance.DARK)) {
                runner.runOnMainSync { model.chooseAppearance(theme) }
                runBlocking { withTimeout(5000) { model.state.first { it.appearance == theme } } }
                click("Profile")
                fun assertTrailingDone(title: String) {
                    val heading = awaitNode(title) { it.text?.toString() == title && it.isHeading }
                    val done = awaitNode("Done") { it.text?.toString() == "Done" }
                    check(bounds(done).centerX() > bounds(heading).centerX())
                    click("Done")
                }
                click("Marks calculator")
                assertTrailingDone("Marks target calculator")
                val prefs = app.getSharedPreferences("home_display", android.content.Context.MODE_PRIVATE)
                val batchKey = "lab_batch_${profile.id}"
                for (batch in listOf("1", "2", "3")) {
                    click("Lab batch")
                    awaitLabel("All batches")
                    for (option in 1..3) awaitLabel("Batch $option")
                    click("Batch $batch")
                    runner.waitForIdleSync()
                    check(prefs.getString(batchKey, null) == batch)
                }
                click("Lab batch")
                click("All batches")
                runner.waitForIdleSync()
                check(!prefs.contains(batchKey))
                click("Lab batch")
                assertTrailingDone("Lab batch")
                click("Settings")
                click("Local backup & restore")
                assertTrailingDone("Local backup & restore")
                click("Replay quick tour")
                awaitLabel("Skip tour")
                captureResourceFrame("tour-${theme.name.lowercase(Locale.ROOT)}")
                if (theme == Appearance.LIGHT) {
                    click("Skip tour")
                } else {
                    for (step in QuickTourStep.entries) {
                        awaitNode("Tour target ${step.name}") { it.isHeading && it.text?.toString() == step.title }
                        awaitLabel(step.cue)
                        if (InstrumentationRegistry.getArguments().getString("frames") == "true") {
                            SystemClock.sleep(600)
                            captureResourceFrame("tour-step-${step.ordinal}")
                        }
                        click(if (step == QuickTourStep.CACHE) "Done" else "Next")
                    }
                    awaitLabel(app.expectedHomeGreeting())
                }
            }
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            store.forget()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    private fun AccessibilityNodeInfo.childrenContain(label: String): Boolean =
        text?.toString() == label || (0 until childCount).any { getChild(it)?.childrenContain(label) == true }

    private fun bounds(node: AccessibilityNodeInfo): android.graphics.Rect =
        android.graphics.Rect().also(node::getBoundsInScreen)

    private fun pressAt(x: Float, y: Float, hold: Long = 35L) {
        val start = SystemClock.uptimeMillis()
        fun send(action: Int) {
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { check(runner.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN)
        SystemClock.sleep(hold)
        send(MotionEvent.ACTION_UP)
    }

    private fun verifyResourceKeyboard(
        screen: MainActivity, label: String, query: String, result: String?, theme: String,
    ) {
        val editable = awaitNode(label) { it.isEditable }
        val before = bounds(editable)
        pressAt(before.exactCenterX(), before.exactCenterY())
        val start = SystemClock.elapsedRealtime()
        val ime = android.view.WindowInsets.Type.ime()
        // Accessibility idle can precede the last Compose IME layout. Require two
        // consecutive matching frames with the full field above a visible keyboard.
        var previous: android.graphics.Rect? = null
        var previousTop = 0
        var settled: AccessibilityNodeInfo? = null
        while (SystemClock.elapsedRealtime() - start < 6000L) {
            var top = 0
            runner.runOnMainSync {
                val decor = screen.window.decorView
                val insets = decor.rootWindowInsets
                if (insets?.isVisible(ime) == true) top = decor.height - insets.getInsets(ime).bottom
            }
            if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
            val field = findNodes { it.isVisibleToUser && it.isEditable && it.isFocused }.firstOrNull()
            val rect = field?.let { bounds(it) }
            if (top > 0 && top == previousTop && rect != null && rect == previous &&
                rect.height() >= before.height() && rect.bottom < top) {
                settled = field
                break
            }
            previous = rect
            previousTop = top
            SystemClock.sleep(100)
        }
        val focused = checkNotNull(settled) {
            "$label failed to settle above IME. Before $before, after $previous, keyboard starts at $previousTop"
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
        }
        check(focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
        result?.let(::awaitLabel)
        assertNoLabel("Home")
        captureResourceFrame("$theme-${label.replace(' ', '-')}-ime")
        runner.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        awaitNode("unfocused search with retained query") {
            it.isEditable && !it.isFocused && it.text?.toString() == query
        }
        click("Close search")
        awaitNode("empty search") { it.isEditable && !it.isFocused && it.text?.toString() != query }
        assertNoLabel("Home")
    }

    @Test fun resourcePdfPinchAndSelectEmbeddedText() {
        val db = "test-resource-pdf-gestures.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline PDF fixture") }
        val file = File(app.filesDir, "syllabus/synthetic-reader.pdf")
        var activity: MainActivity? = null
        try {
            writeSyntheticResource(file, textSize = 24f, scannedSecondPage = true)
            val screen = launch() as MainActivity
            activity = screen
            val dark = InstrumentationRegistry.getArguments().getString("previewDark") == "true"
            val theme = if (dark) "dark" else "light"
            runner.runOnMainSync {
                screen.setContent {
                    DashboardTheme(dark) {
                        ResourceReader(file, "synthetic-reader", "Synthetic reader", "Offline PDF", 1) {}
                    }
                }
            }
            val page = bounds(awaitNode("first PDF page") { it.contentDescription?.toString() == "Page 1" })
            val unit = page.width() / 400f
            if (dev.msritian.resources.supportsPdfTextSelection()) {
                pressAt(page.left + 76f * unit, page.top + 73f * unit, 720L)
                awaitLabel("Text selected")
                captureResourceFrame("preview-$theme-selection")
                click("Copy")
                val clip = app.getSystemService(android.content.ClipboardManager::class.java)
                var value: String? = null
                runner.runOnMainSync { value = clip.primaryClip?.getItemAt(0)?.text?.toString() }
                check(value?.contains("Synthetic", ignoreCase = true) == true) { "Unexpected copied value $value" }
            }
            pinchAt(page.exactCenterX(), page.top + page.height() * .36f, page.width() * .12f, page.width() * .30f)
            awaitNode("zoom after a real pinch") {
                val label = it.stateDescription?.toString().orEmpty()
                label.startsWith("Zoom ") && (label.removePrefix("Zoom ").trimEnd('%').toIntOrNull() ?: 0) in 190..400
            }
            captureResourceFrame("preview-$theme-pinched")
            click("PDF actions")
            click("Fit page")
            awaitNode("Zoom 100%") { it.stateDescription?.toString() == "Zoom 100%" }
            runner.uiAutomation.waitForIdle(500, 5000)
            val fittedPage = bounds(awaitNode("fitted PDF page") { it.contentDescription?.toString() == "Page 1" })
            val tapX = fittedPage.exactCenterX()
            val tapY = fittedPage.top + fittedPage.height() * .36f
            pressAt(tapX, tapY)
            // Single taps wait for double-tap disambiguation before the hide spring starts.
            val hideDeadline = SystemClock.elapsedRealtime() + 3000
            while (SystemClock.elapsedRealtime() < hideDeadline) {
                if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                if (countVisibleLabels("PDF actions") == 0) break
                SystemClock.sleep(50)
            }
            assertNoLabel("PDF actions")
            captureResourceFrame("preview-$theme-chrome-hidden")
            pressAt(tapX, tapY)
            awaitLabel("PDF actions")
            pressAt(tapX, tapY)
            SystemClock.sleep(55)
            pressAt(tapX, tapY)
            awaitNode("Double-tap zoom") { it.stateDescription?.toString() == "Zoom 200%" }
            pressAt(tapX, tapY)
            SystemClock.sleep(55)
            pressAt(tapX, tapY)
            awaitNode("Double-tap fit") { it.stateDescription?.toString() == "Zoom 100%" }
            if (Build.VERSION.SDK_INT >= 35) {
                click("Search PDF")
                setEditableField(0, "Synthetic")
                awaitLabel("1 of 1 matching pages")
                captureResourceFrame("preview-$theme-search")
                click("Close search")
                awaitLabel("Page 1 / 2")
            }
            click("Add to Favourites")
            awaitLabel("Remove from Favourites")
            check(ResourceLibrary(app).snapshot().documents["synthetic-reader"]?.favourite == true)
            click("Remove from Favourites")
            awaitLabel("Add to Favourites")
            click("PDF actions")
            awaitLabel("Dim pages")
            captureResourceFrame("preview-$theme-menu")
            click("Dim pages")
            click("PDF actions")
            awaitNode("remembered Dim pages state") { it.text?.toString() == "Dim pages" &&
                generateSequence(it) { node -> node.parent }.any { node -> node.stateDescription?.toString() == "On" } }
            click("Dim pages")
            click("PDF actions")
            click("Go to page")
            setEditableField(0, "2")
            runner.uiAutomation.waitForIdle(600, 5000)
            val go = bounds(awaitNode("Go button") { it.text?.toString() == "Go" && it.isEnabled })
            pressAt(go.exactCenterX(), go.exactCenterY())
            try {
                awaitLabel("Page 2 / 2")
            } catch (failure: AssertionError) {
                captureResourceFrame("preview-$theme-page-jump-failure")
                throw failure
            }
            captureResourceFrame("preview-$theme-page-jump")
            val scan = bounds(awaitNode("scanned PDF page") { it.contentDescription?.toString() == "Page 2" })
            pressAt(scan.exactCenterX(), scan.top + 120f, 720L)
            if (dev.msritian.resources.supportsPdfTextSelection()) awaitLabel("No selectable text on this page.")
            else awaitLabel("Open with")
            assertNoLabel("Copy")
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            file.delete()
            app.getSharedPreferences("syllabus", 0).edit().remove("synthetic-reader").commit()
            ResourceLibrary(app).forget("synthetic-reader")
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun indexedPdfNavigationAndReadingPosition() {
        val db = "test-indexed-preview.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline indexed PDF fixture") }
        val assets = runner.context.assets
        val item = Syllabus(Department.EIE, 2, "synthetic", "")
        val file = File(app.filesDir, "syllabus/${item.key}.pdf")
        val prefs = app.getSharedPreferences("syllabus", 0)
        val library = ResourceLibrary(app)
        var activity: MainActivity? = null
        try {
            check(file.parentFile?.isDirectory == true || file.parentFile?.mkdirs() == true)
            assets.open("syllabus/synthetic-preview.pdf").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            val screen = launch() as MainActivity
            activity = screen
            val fixtureContext = object : ContextWrapper(screen) {
                override fun getAssets() = assets
            }
            for (dark in listOf(false, true)) {
                prefs.edit().remove(item.key).commit()
                library.forget(item.key)
                val theme = if (dark) "dark" else "light"
                runner.runOnMainSync {
                    screen.setContent {
                        key(dark) {
                            DashboardTheme(dark) {
                                CompositionLocalProvider(LocalContext provides fixtureContext) {
                                    var reading by remember { mutableStateOf(true) }
                                    if (reading) SyllabusReader(file, item, start = null) { reading = false }
                                    else TextButton(onClick = { reading = true }) { Text("Reopen synthetic PDF") }
                                }
                            }
                        }
                    }
                }
                awaitLabel("Page 1 / 3")
                val page = bounds(awaitNode("fixture page 1") { it.contentDescription?.toString() == "Page 1" })
                val toolbar = bounds(awaitNode("PDF toolbar") { it.contentDescription?.toString() == "PDF actions" })
                runner.uiAutomation.executeShellCommand(
                    "input swipe ${page.centerX()} ${page.top + page.height() / 2} " +
                        "${page.centerX()} ${page.top + page.height() / 4} 550",
                ).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
                awaitNode("Page 1 under toolbar after scrolling") {
                    it.contentDescription?.toString() == "Page 1" && bounds(it).top < toolbar.bottom &&
                        bounds(it).bottom > toolbar.bottom
                }
                captureResourceFrame("preview-$theme-floating")
                click("Page navigation")
                awaitLabel("Contents")
                captureResourceFrame("preview-$theme-thumbnails")
                if (findNodes { it.isVisibleToUser && it.contentDescription?.toString() == "Expand navigation" }.isNotEmpty()) {
                    click("Expand navigation")
                    awaitLabel("Half-height navigation")
                    captureResourceFrame("preview-$theme-thumbnails-full")
                }
                runner.uiAutomation.waitForIdle(500, 5000)
                click("Bookmarks")
                awaitLabel("No bookmarks yet")
                captureResourceFrame("preview-$theme-empty-bookmarks")
                click("Contents")
                awaitLabel("SYN303 · Page 3")
                captureResourceFrame("preview-$theme-contents")
                setEditableField(0, "SYN303")
                assertNoLabel("Synthetic circuits")
                val match = bounds(awaitNode("filtered course") { it.text?.toString() == "Synthetic sensors" })
                pressAt(match.exactCenterX(), match.exactCenterY())
                captureResourceFrame("preview-$theme-contents-jump")
                awaitLabel("Page 3 / 3")
                click("Bookmark page 3")
                awaitLabel("Remove bookmark on page 3")
                click("Page navigation")
                click("Page 2")
                awaitLabel("Page 2 / 3")
                click("Page navigation")
                click("Bookmarks")
                captureResourceFrame("preview-$theme-bookmarks")
                click("Page 3")
                awaitLabel("Page 3 / 3")
                click("Back")
                click("Reopen synthetic PDF")
                awaitLabel("Page 3 / 3")
                click("PDF actions")
                click("Document info")
                awaitLabelContaining("3 pages")
                click("Done")
                click("Back")
                awaitLabel("Reopen synthetic PDF")
            }
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            prefs.edit().remove(item.key).commit()
            library.forget(item.key)
            file.delete()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun accentPickerSelectsEveryColourAndKeepsAppearanceIndependent() {
        val db = "test-accent-picker.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline settings fixture") }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            val account = store.configure("UIFIXTURE", LocalDate.of(2000, 1, 1))
            val profile = Profile("portal-${account.id}-5", "MIRA EXAMPLE", 5, branch = "EI")
            val course = Course(courseKey(profile.id, "SYN501"), profile.id, "SYN501",
                "Synthetic Systems", CourseType.THEORY, present = 8, absent = 2, conducted = 10)
            runBlocking {
                DashboardModel.sharedRepository(app).savePortalBatch(
                    AcademicBatch(profile, listOf(CourseSnapshot(course, emptyList()))), System.currentTimeMillis(),
                )
            }
            val screen = launch() as MainActivity
            activity = screen
            val model = ViewModelProvider(screen)[DashboardModel::class.java]
            click("Profile")
            click("Settings")
            runner.uiAutomation.waitForIdle(400, 5000)
            awaitLabel("Accent Colour")
            captureResourceFrame("accent-initial")
            if (InstrumentationRegistry.getArguments().getString("themePreview") == "true") {
                click("Light")
                awaitLabel("Switch to dark mode")
                SystemClock.sleep(1500)
                repeat(3) {
                    click("Switch to dark mode")
                    awaitLabel("Switch to light mode")
                    SystemClock.sleep(1350)
                    click("Switch to light mode")
                    awaitLabel("Switch to dark mode")
                    SystemClock.sleep(1350)
                }
                return
            }
            val target = (48 * screen.resources.displayMetrics.density).toInt()
            @Suppress("DEPRECATION") // isChecked also covers Android 11–15.
            fun selected(colour: AccentColor) {
                runBlocking {
                    withTimeout(5000) {
                        model.state.first { it.accent == colour }
                        while (true) {
                            if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                            val label = findNodes { it.contentDescription?.toString() == colour.label }.firstOrNull()
                            val radio = generateSequence(label) { it.parent }.firstOrNull { it.isCheckable || it.isSelected }
                            if (radio != null && (radio.isChecked || radio.isSelected)) {
                                // A newly opened sheet clips the last row during its entrance.
                                val rect = bounds(radio)
                                if (rect.width() >= target && rect.height() >= target) break
                            }
                            kotlinx.coroutines.delay(50)
                        }
                    }
                }
                awaitNode("visible colour name") { it.text?.toString() == colour.label }
                assertEquals(colour, model.accent.value)
            }
            // Optional paired screenshots using identical fixture data on successive builds.
            if (InstrumentationRegistry.getArguments().getString("accentTour") == "true") {
                click("Dark")
                runBlocking { withTimeout(5000) { model.state.first { it.appearance == Appearance.DARK } } }
                click("Accent Colour")
                clickNode("Pink") { it.contentDescription?.toString() == "Pink" }
                selected(AccentColor.PINK)
                captureResourceFrame("tour-settings")
                runner.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                click("Back to Profile")
                awaitLabel("Mira Example")
                captureResourceFrame("tour-profile")
                click("Home")
                awaitLabelContaining(app.expectedHomeGreeting())
                captureResourceFrame("tour-home")
                click("Academics")
                awaitLabel("Attendance by subject")
                captureResourceFrame("tour-attendance")
                click("Synthetic Systems")
                awaitLabel("Back to courses")
                captureResourceFrame("tour-course")
                click("Back to courses")
                click("Marks")
                awaitLabel("Credits & GPA")
                captureResourceFrame("tour-marks")
                click("Resources")
                awaitLabel("Question papers")
                captureResourceFrame("tour-resources")
                click("Planner")
                awaitLabel("To-do")
                captureResourceFrame("tour-planner")
                return
            }
            for (mode in listOf(Appearance.LIGHT, Appearance.DARK)) {
                click(mode.label)
                runBlocking { withTimeout(5000) { model.state.first { it.appearance == mode } } }
                runner.uiAutomation.waitForIdle(400, 5000)
                click("Accent Colour")
                for (colour in AccentColor.entries.drop(1) + AccentColor.BLUE) {
                    if (model.accent.value != colour) {
                        clickNode(colour.label) { it.contentDescription?.toString() == colour.label }
                        runBlocking { withTimeout(5000) { model.accent.first { it == colour } } }
                    }
                    selected(colour)
                    assertEquals(mode, model.appearance.value)
                    if (colour in listOf(AccentColor.BLUE, AccentColor.PINK, AccentColor.YELLOW, AccentColor.MONOCHROME)) {
                        captureResourceFrame("accent-${mode.name}-${colour.storageKey}")
                    }
                }
                if (mode == Appearance.LIGHT) runner.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            }
            clickNode("Monochrome") { it.contentDescription?.toString() == "Monochrome" }
            selected(AccentColor.MONOCHROME)
            runner.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            click("System")
            runBlocking { withTimeout(5000) { model.appearance.first { it == Appearance.SYSTEM } } }
            click("Back to Profile")
            // The outgoing Settings title also handles taps (scroll to top).
            awaitLabel("Mira Example")
            clickNode("Profile Settings action") {
                it.contentDescription?.toString() == "Settings" && !it.isHeading
            }
            awaitLabel("Back to Profile")
            click("Accent Colour")
            selected(AccentColor.MONOCHROME)
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            store.forget()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun profileSettingsAndResourcesHomeInBothThemes() {
        val db = "test-profile-preview.db"
        val now = Instant.parse("2026-12-28T10:00:00Z")
        val zone = ZoneId.of("Asia/Kolkata")
        val lastSync = now.minusSeconds(86400)
        PortalSyncEnvironment.configureTestEnvironment(db, Clock.fixed(lastSync, zone)) {
            error("Offline dashboard fixture")
        }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            val account = store.configure("UIFIXTURE", LocalDate.of(2000, 1, 1))
            val profile = Profile("portal-${account.id}-5", "MIRA EXAMPLE", 5, section = "A", branch = "EI")
            val course = Course(courseKey(profile.id, "SYN501"), profile.id, "SYN501",
                "Synthetic Systems", CourseType.THEORY, present = 8, absent = 2, conducted = 10)
            runBlocking {
                DashboardModel.sharedRepository(app).savePortalBatch(
                    AcademicBatch(profile, listOf(CourseSnapshot(course, emptyList()))), lastSync.toEpochMilli(),
                )
            }
            CreditsGpaStore.saveExamHistory(app, profile.id,
                ExamHistory(8.67, listOf(ExamPeriod("Odd Dec 2026", 8.25, 8.67)), lastSync.toEpochMilli()))
            val viewingClock = Clock.fixed(now, zone)
            PortalSyncEnvironment.setTestClock(viewingClock)
            // Keep the yesterday fixture offline when Dashboard sees a new foreground window.
            runBlocking {
                ForegroundSyncWindow.claim(PortalSyncEnvironment.preferences(app), account.id,
                    ForegroundSyncWindow.current(viewingClock), viewingClock, lastSync.toEpochMilli())
            }
            val screen = launch() as MainActivity
            activity = screen
            val model = ViewModelProvider(screen)[DashboardModel::class.java]
            val font = if (screen.resources.configuration.fontScale >= 1.5f) "-large" else ""
            for (appearance in listOf(Appearance.LIGHT, Appearance.DARK)) {
                runner.runOnMainSync { model.chooseAppearance(appearance) }
                runBlocking { withTimeout(5000) { model.state.first { it.appearance == appearance } } }
                val theme = appearance.name.lowercase(Locale.ROOT) + font
                click("Profile")
                awaitLabel("Mira Example")
                awaitLabel("UIFIXTURE")
                awaitLabel("EI · Semester 5 · Section A")
                awaitLabelContaining("Synced yesterday,")
                awaitLabel("GPA records hidden")
                assertNoLabel("8.67")
                assertNoLabel("Odd Dec 2026")
                captureResourceFrame("polish-$theme-profile")
                click("Show GPA records")
                awaitLabel("8.67")
                awaitLabel("Odd Dec 2026")
                click("Hide GPA records")
                awaitLabel("GPA records hidden")
                assertNoLabel("8.67")
                assertNoLabel("Check for updates")
                awaitNode("enabled Sync again") {
                    it.text?.toString() == "Sync again" && generateSequence(it) { node -> node.parent }
                        .any { node -> node.isClickable && node.isEnabled }
                }

                click("Settings")
                awaitNode("Settings heading") { it.text?.toString() == "Settings" && it.isHeading }
                for (label in listOf("Appearance", "Notifications", "Academic alerts", "To-do notifications")) {
                    awaitLabel(label)
                }
                assertNoLabel("Academics")
                captureResourceFrame("polish-$theme-settings")
                for (label in listOf("Data", "Home widget", "Local backup & restore", "Export PDF report",
                    "About", "Replay quick tour", "Check for updates", "Send feedback",
                    "Sign out")) {
                    awaitLabel(label)
                }
                awaitLabelContaining("Build ")
                captureResourceFrame("polish-$theme-settings-footer")
                click("Sign out")
                awaitLabel("Sign out?")
                click("Cancel")
                check(store.current()?.id == account.id)
                click("Back to Profile")
                awaitLabel("Mira Example")
                captureResourceFrame("polish-$theme-dock-restored")
                click("Settings")
                val entryDeadline = SystemClock.elapsedRealtime() + 5000
                var atTop = false
                while (!atTop && SystemClock.elapsedRealtime() < entryDeadline) {
                    if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                    atTop = findNodes { it.isVisibleToUser && it.isHeading && it.text?.toString() == "Settings" }.isNotEmpty()
                    if (!atTop) SystemClock.sleep(100)
                }
                check(atTop) {
                    "Fresh Settings entry retained the footer scroll position"
                }
                val dispatcher = screen.onBackPressedDispatcher
                cancelBack(dispatcher)
                awaitLabel("Academic alerts")
                assertNoLabel("Sync again")
                assertNoLabel("Academics")
                previewBack(dispatcher)
                runner.runOnMainSync { dispatcher.onBackPressed() }
                awaitLabel("Sync again")
                click("Settings")
                val back = bounds(awaitNode("Back to Profile") { it.contentDescription?.toString() == "Back to Profile" })
                runner.uiAutomation.waitForIdle(450, 5000)
                pressAt(back.exactCenterX(), back.exactCenterY())
                pressAt(back.exactCenterX(), back.exactCenterY())
                val academics = bounds(awaitNode("Academics dock tab") { it.text?.toString() == "Academics" })
                pressAt(academics.exactCenterX(), academics.exactCenterY())
                awaitLabel("Attendance")
                if (findNodes { it.isVisibleToUser && it.text?.toString() == "EIE · Sem 5" }.isEmpty()) {
                    click("Resources")
                }
                awaitLabel("EIE · Sem 5")
                awaitLabel("Syllabus")
                awaitLabel("Question papers")
                awaitLabel("Favourites")
                captureResourceFrame("polish-$theme-resources")
                click("Change branch and semester")
                awaitLabel("Branch & semester")
                captureResourceFrame("polish-$theme-context")
                click("Done")
                awaitLabel("EIE · Sem 5")
            }
            FailedSync.record(app, account.id)
            click("Profile")
            awaitNode("disabled Sync again during cooldown") {
                it.text?.toString() == "Sync again" && generateSequence(it) { node -> node.parent }
                    .any { node -> !node.isEnabled }
            }
            runner.runOnMainSync {
                model.refresh.value = RefreshHandle().apply { stage = PillStage.FETCHING }
            }
            awaitNode("disabled Syncing indication") {
                it.text?.toString() == "Syncing…" && generateSequence(it) { node -> node.parent }
                    .any { node -> !node.isEnabled }
            }
            awaitLabel(app.getString(PillStage.FETCHING.label))
            captureResourceFrame("polish-dark-sync-progress")
            runner.runOnMainSync { model.refresh.value = null }
            app.getSharedPreferences("failed_sync", 0).edit().remove(account.id).commit()
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            store.forget()
            CreditsGpaStore.clearForTests(app)
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    private fun pinchAt(x: Float, y: Float, from: Float, to: Float) {
        val start = SystemClock.uptimeMillis()
        val ids = Array(2) { index -> MotionEvent.PointerProperties().apply {
            id = index
            toolType = MotionEvent.TOOL_TYPE_FINGER
        } }
        fun send(action: Int, count: Int, radius: Float) {
            val coords = Array(count) { index -> MotionEvent.PointerCoords().apply {
                this.x = x + if (index == 0) -radius else radius
                this.y = y
                pressure = 1f
                size = .1f
            } }
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, count,
                ids.copyOfRange(0, count), coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            try { check(runner.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, 1, from)
        send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, from)
        repeat(10) { step ->
            SystemClock.sleep(24L)
            send(MotionEvent.ACTION_MOVE, 2, from + (to - from) * (step + 1) / 10)
        }
        send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, to)
        send(MotionEvent.ACTION_UP, 1, to)
    }

    private fun captureResourceFrame(name: String) {
        if (InstrumentationRegistry.getArguments().getString("frames") != "true") return
        runner.uiAutomation.waitForIdle(400, 5000)
        val bitmap = checkNotNull(runner.uiAutomation.takeScreenshot())
        try {
            val directory = File(app.cacheDir, "resource-ui-frames")
            check(directory.isDirectory || directory.mkdirs())
            File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun writeSyntheticResource(file: File, textSize: Float = 12f, scannedSecondPage: Boolean = false) {
        file.parentFile?.mkdirs()
        val pdf = PdfDocument()
        try {
            for (number in 1..2) {
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(400, 600, number).create())
                if (number == 2 && scannedSecondPage) {
                    val scan = android.graphics.Bitmap.createBitmap(80, 50, android.graphics.Bitmap.Config.ARGB_8888)
                    scan.eraseColor(android.graphics.Color.DKGRAY)
                    page.canvas.drawBitmap(scan, 52f, 72f, Paint())
                } else page.canvas.drawText("Synthetic page $number", 40f, 80f, Paint().apply { this.textSize = textSize })
                pdf.finishPage(page)
            }
            file.outputStream().use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
    }

    @Test fun physicalPdfExportToDownloads() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("physicalPdfExport") == "true")
        check(BuildConfig.DEBUG && app.packageName.endsWith(".debug"))
        check(Build.VERSION.SDK_INT == 34 && Build.MANUFACTURER.equals("samsung", ignoreCase = true))

        val id = UUID.randomUUID().toString()
        val title = "MSRITian synthetic PDF export $id"
        val fileName = "$title.pdf"
        val source = File.createTempFile("pdf-export-", ".pdf", app.cacheDir)
        val readerKey = "test-pdf-export-$id"
        val db = "test-pdf-export.db"
        var activity: MainActivity? = null
        var platformLauncher: ActivityResultLauncher<*>? = null
        val resultReady = CountDownLatch(1)
        var exported: Uri? = null
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline export fixture") }
        try {
            val pdf = PdfDocument()
            try {
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(400, 600, 1).create())
                page.canvas.drawText("Synthetic export fixture $id", 20f, 80f, Paint())
                pdf.finishPage(page)
                source.outputStream().use { pdf.writeTo(it) }
            } finally {
                pdf.close()
            }
            val original = source.readBytes()
            val host = launch() as MainActivity
            activity = host
            // The real activity launches DocumentsUI. Observe its result and pass it to the reader.
            val observer = object : ActivityResultRegistryOwner {
                override val activityResultRegistry = object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int,
                        contract: ActivityResultContract<I, O>,
                        input: I,
                        options: ActivityOptionsCompat?,
                    ) {
                        check(input == fileName && platformLauncher == null)
                        val launcher = host.activityResultRegistry.register(readerKey, contract) { result ->
                            dispatchResult(requestCode, result)
                            exported = result as? Uri
                            resultReady.countDown()
                        }
                        platformLauncher = launcher
                        launcher.launch(input, options)
                    }
                }
            }
            runner.runOnMainSync {
                host.setContent {
                    CompositionLocalProvider(LocalActivityResultRegistryOwner provides observer) {
                        DashboardTheme(false) {
                            ResourceReader(source, readerKey, title, "Synthetic test fixture", start = 1) {}
                        }
                    }
                }
            }
            awaitLabel("Page 1 / 1")
            awaitLabel("Page 1")
            click("Save to phone")
            confirmSaveInDownloads(fileName)

            check(resultReady.await(12, TimeUnit.SECONDS)) { "DocumentsUI returned no result" }
            val uri = checkNotNull(exported) { "DocumentsUI cancelled the export" }
            check(uri.authority == "com.android.providers.downloads.documents") {
                "DocumentsUI returned a destination outside the Downloads provider"
            }
            val resolver = app.contentResolver
            val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
            check(displayName == fileName) { "Unexpected name for the exported synthetic PDF" }
            val deadline = SystemClock.elapsedRealtime() + 12_000
            while (true) {
                val saved = resolver.openInputStream(uri)?.use { it.readBytes() }
                if (saved?.contentEquals(original) == true) break
                check(SystemClock.elapsedRealtime() < deadline) { "The exported PDF did not match the source bytes" }
                SystemClock.sleep(100)
            }
            awaitLabel("Page 1 / 1")
            runner.addResults(Bundle().apply { putString("physicalPdfExportFile", fileName) })
        } finally {
            repeat(2) {
                if (runner.uiAutomation.rootInActiveWindow?.packageName?.toString() in documentsUiPackages) {
                    runner.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                    SystemClock.sleep(250)
                }
            }
            runner.runOnMainSync {
                platformLauncher?.unregister()
                activity?.finish()
            }
            runner.waitForIdleSync()
            source.delete()
            app.getSharedPreferences("syllabus", 0).edit().remove(readerKey).apply()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    private val documentsUiPackages = setOf("com.android.documentsui", "com.google.android.documentsui")

    private fun confirmSaveInDownloads(fileName: String) {
        fun awaitPickerNode(
            description: String,
            diagnostics: () -> String = { "" },
            find: (List<AccessibilityNodeInfo>) -> AccessibilityNodeInfo?,
        ): AccessibilityNodeInfo {
            val deadline = SystemClock.elapsedRealtime() + 12_000
            while (SystemClock.elapsedRealtime() < deadline) {
                if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                val root = runner.uiAutomation.rootInActiveWindow
                val owner = root?.packageName?.toString()
                if (root != null && owner in documentsUiPackages) {
                    find(findNodes(root) { it.packageName?.toString() == owner })?.let { return it }
                }
                SystemClock.sleep(150)
            }
            error("Could not verify $description in DocumentsUI${diagnostics()}")
        }

        fun AccessibilityNodeInfo.inContainer(id: String) =
            generateSequence(parent) { it.parent }.any { it.viewIdResourceName?.endsWith(":id/$id") == true }

        fun AccessibilityNodeInfo.isDownloadsRoot() = isVisibleToUser && text?.toString() == "Downloads" &&
            (inContainer("container_roots") || inContainer("nav_rail_container_roots"))

        fun clickPickerNode(node: AccessibilityNodeInfo) {
            val button = generateSequence(node) { it.parent }.firstOrNull {
                it.isClickable && it.isEnabled && it.packageName?.toString() in documentsUiPackages
            }
            check(button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
                "DocumentsUI did not accept the selected control"
            }
        }

        val navigation = awaitPickerNode("the storage drawer") { nodes ->
            nodes.firstOrNull { it.isDownloadsRoot() } ?: nodes.firstOrNull {
                it.isVisibleToUser && it.contentDescription?.toString() == "Show roots"
            }
        }
        if (!navigation.isDownloadsRoot()) clickPickerNode(navigation)
        clickPickerNode(awaitPickerNode("the Downloads storage root") { nodes ->
            nodes.singleOrNull { it.isDownloadsRoot() }
        })
        var saveChecks = " (picker state unavailable)"
        val baseName = fileName.removeSuffix(".pdf")
        val save = awaitPickerNode("the Downloads root and unique PDF name", { saveChecks }) { nodes ->
            val visible = nodes.filter { it.isVisibleToUser }
            val breadcrumbs = visible.filter { it.viewIdResourceName?.endsWith(":id/breadcrumb_text") == true }
            val toolbarDownloads = visible.any {
                it.inContainer("toolbar") && it.text?.toString() == "Downloads"
            }
            val downloads = when {
                breadcrumbs.isNotEmpty() -> breadcrumbs.singleOrNull()?.text?.toString() == "Downloads"
                else -> toolbarDownloads
            }
            val fileNameField = visible.singleOrNull {
                it.inContainer("container_save") && (it.isEditable || it.viewIdResourceName == "android:id/title")
            }
            val fieldText = fileNameField?.text?.toString()
            val exactName = fieldText == fileName || fieldText == baseName
            val existingFile = visible.any {
                !it.isEditable && !it.inContainer("container_save") &&
                    (it.text?.toString() == fileName || it.text?.toString() == baseName)
            }
            val saveButton = visible.singleOrNull {
                it.inContainer("container_save") &&
                    (it.viewIdResourceName == "android:id/button1" || it.text?.toString().equals("Save", true))
            }
            val canSave = saveButton?.isEnabled == true && saveButton.isClickable
            saveChecks = " (breadcrumbsVisible=${breadcrumbs.isNotEmpty()}, toolbarDownloads=$toolbarDownloads, " +
                "downloads=$downloads, filenameField=${fileNameField != null}, nameMatches=$exactName, " +
                "nameConflictVisible=$existingFile, saveButton=${saveButton != null}, saveEnabled=$canSave)"
            saveButton?.takeIf { downloads && exactName && !existingFile && canSave }
        }
        // A replacement dialog, if shown, is never confirmed.
        clickPickerNode(save)
    }

    @Test fun savedPaperCanBeBookmarkedAndReopenedFromLibrary() {
        val db = "test-paper-library.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline fixture") }
        val title = "Synthetic question paper"
        val details = requireNotNull(PaperDetails.create("TEST301", title, 3, 2025, PaperType.SEE))
        val store = PapersStore(app.filesDir)
        val library = ResourceLibrary(app)
        val accountStore = PortalAccountStore(app)
        val fixture = File(app.cacheDir, "synthetic-paper-library.pdf")
        writeSyntheticResource(fixture)
        val added = runBlocking { store.add(details, open = fixture::inputStream) } as PaperImport.Added
        val metadata = File(app.filesDir, "question-papers/${added.paper.key}.meta")
        val legacyBytes = metadata.readBytes()
        java.nio.ByteBuffer.wrap(legacyBytes).putInt(1)
        metadata.writeBytes(legacyBytes)
        library.open(added.paper.key, title, details.sessionLabel, 2, 2)
        library.setFavourite(added.paper.key, true)
        library.setBookmark(added.paper.key, 2, true)

        var activity: MainActivity? = null
        try {
            val account = accountStore.configure("PAPERFIXTURE", LocalDate.of(2000, 1, 1))
            val profile = Profile("portal-${account.id}-3", "Synthetic Learner", 3, branch = "EIE")
            runBlocking {
                DashboardModel.sharedDatabase(app).academicDao().upsertProfile(profile)
                DashboardModel.selectActiveProfile(app, profile.id)
            }
            activity = launch() as MainActivity
            click("Academics")
            click("Resources")
            awaitLabel("Recent files")
            click(title)
            awaitLabel("Page 2 / 2")
            awaitLabel("Remove bookmark on page 2")
            click("Page 2 / 2")
            awaitLabel("Pages")
            assertNoLabel("Contents")
            awaitNode("Selected page 2 thumbnail") { it.text?.toString() == "Page 2" &&
                generateSequence(it) { node -> node.parent }.any { node ->
                    node.isSelected || node.stateDescription?.toString() == "Current page"
                } }
            click("Page 1")
            awaitLabel("Page 1 / 2")
            click("Page navigation")
            click("Bookmarks")
            click("Page 2")
            awaitLabel("Page 2 / 2")
            click("Back")
            library.savePage(added.paper.key, 1)
            click("Favourites")
            awaitLabel("Bookmarks")
            clickNode("bookmark on page 2") { node ->
                node.text?.toString()?.contains("Page 2") == true &&
                    generateSequence(node) { it.parent }.any { it.childrenContain(title) }
            }
            awaitLabel("Page 2 / 2")
            click("Back")

            val entry = requireNotNull(library.snapshot().documents[added.paper.key])
            check(entry.favourite)
            assertEquals(setOf(2), entry.bookmarks)
            assertEquals(details, runBlocking { store.list() }.single { it.key == added.paper.key }.details)
            check(fixture.readBytes().contentEquals(store.file(added.paper).readBytes()))
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            runBlocking { store.remove(app, added.paper) }
            fixture.delete()
            accountStore.forget()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun narrowCardsAndDatesFitAtDoubleFontScale() {
        val db = "test-large-type.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline fixture") }
        val activity = launch() as MainActivity
        try {
            val lab = demoBatch().courses.single { it.course.code == "CSL302" }
            val days = listOf(9, 10, 19, 20, 31)
            val fixturePlaced = CountDownLatch(1)
            runner.runOnMainSync {
                activity.setContent {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                        DashboardTheme(false) {
                            // A 320 dp viewport leaves 280 dp after screen margins.
                            Column(
                                Modifier.width(280.dp)
                                    .verticalScroll(rememberScrollState())
                                    .onGloballyPositioned { fixturePlaced.countDown() },
                            ) {
                                Row(Modifier.padding(horizontal = 16.dp)) {
                                    days.forEach { day ->
                                        CalendarDayCell(
                                            date = LocalDate.of(2026, 12, day),
                                            isSelected = day == 19, isToday = day == 19,
                                            hasClasses = false, hasPlans = false,
                                            modifier = Modifier.width(32.dp), onClick = {},
                                        )
                                    }
                                }
                                CourseListRow(lab.partitionAttendance(LocalDate.of(2026, 12, 19))) {}
                                MarksCompactCard(lab) {}
                                Box(Modifier.padding(horizontal = 16.dp)) {
                                    MarksCalculatorHeader(isModified = true, onReset = {})
                                }
                            }
                        }
                    }
                }
            }
            // Accessibility can already be idle while setContent still shows the launch screen.
            check(fixturePlaced.await(5, TimeUnit.SECONDS)) { "Large-text fixture was not laid out" }
            val layouts = mutableListOf<TextLayoutResult>()
            runner.runOnMainSync {
                fun visit(node: SemanticsNode) {
                    node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                    node.children.forEach(::visit)
                }
                visit(checkNotNull(composeRoot(activity.window.decorView)).semanticsOwner.unmergedRootSemanticsNode)
            }
            val byText = layouts.groupBy { it.layoutInput.text.text }
            for (label in days.map { it.toString() } + listOf("CSL302", "Estimate", "31 / 40", "82.5%")) {
                val results = byText.getValue(label)
                assertEquals(if (label == "CSL302") 2 else 1, results.size)
                for (result in results) {
                    // Non-wrapping Compose text can report overflow with all glyphs in bounds.
                    check(result.lineCount == 1 && result.getLineEnd(0) == label.length &&
                        !result.isLineEllipsized(0) && result.getLineBottom(0) <= result.size.height &&
                        result.getLineRight(0) - result.getLineLeft(0) <= result.size.width + 1
                    ) {
                        "$label: ${result.lineCount} lines, ${result.size}, " +
                            "bounds ${result.getLineLeft(0)}..${result.getLineRight(0)}, bottom ${result.getLineBottom(0)}"
                    }
                }
            }
            val names = byText.getValue("Digital Systems Lab")
            assertEquals(2, names.size)
            for (name in names) {
                check(!name.hasVisualOverflow)
                for (line in 1 until name.lineCount) {
                    check(name.layoutInput.text.text[name.getLineStart(line) - 1] == ' ')
                }
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun portalEventSheetOwnsBack() {
        val db = "test-event-back.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline fixture") }
        val activity = launch() as MainActivity
        try {
            val today = LocalDate.of(2026, 1, 5)
            val event = PlanItem("fixture", "event", PlanKind.EXAM, "Sample event",
                today.toString(), source = EntrySource.PORTAL)
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(false) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CollegeEvents(listOf(event), today)
                        }
                    }
                }
            }
            click("Sample event")
            val note = app.getString(R.string.portal_entry_readonly_event)
            awaitLabel(note)
            checkSheetBack { awaitLabel(note) }
            assertNoLabel(note)
            awaitLabel("Sample event")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun courseAndGpaSlideInAndBack() {
        val dbName = "test-page-motion.db"
        PortalSyncEnvironment.configureTestEnvironment(dbName) { error("Offline motion test") }
        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ002", LocalDate.of(2000, 1, 1))
        val id = "portal-${account.id}-4"
        val sample = Course(id = courseKey(id, "GEN101"), profileId = id, code = "GEN101",
            name = "Motion Sample", type = CourseType.THEORY, present = 18, absent = 2,
            conducted = 20, reportedPercent = 90.0, finalCie = 40.0, maxCie = 50.0)
        runBlocking {
            DashboardModel.sharedRepository(app).savePortalBatch(
                AcademicBatch(Profile(id, "Sample Student", 4), listOf(CourseSnapshot(sample))),
                System.currentTimeMillis(),
            )
        }
        val activity = launch()
        fun detailX(node: SemanticsNode): Float? {
            val tag = node.config.getOrNull(SemanticsProperties.TestTag)
            if (tag == "dashboard_detail") return node.positionInRoot.x.takeIf { node.size.width > 0 }
            if (tag == "dashboard_parent") return null
            return node.children.firstNotNullOfOrNull { detailX(it) }
        }
        fun checkSlide(push: Boolean, action: () -> Unit) {
            val positions = mutableListOf<Float>()
            val decor = activity.window.decorView
            val listener = ViewTreeObserver.OnPreDrawListener {
                // Compose can place a newly composed page during dispatchDraw.
                // Read its position after this frame has actually been drawn.
                decor.post {
                    composeRoot(decor)?.semanticsOwner?.unmergedRootSemanticsNode?.let {
                        detailX(it)?.let(positions::add)
                    }
                }
                true
            }
            runner.runOnMainSync {
                if (!push) composeRoot(decor)?.semanticsOwner?.unmergedRootSemanticsNode?.let {
                    detailX(it)?.let(positions::add)
                }
                decor.viewTreeObserver.addOnPreDrawListener(listener)
            }
            try {
                action()
                SystemClock.sleep(1250)
            } finally {
                runner.runOnMainSync { decor.viewTreeObserver.removeOnPreDrawListener(listener) }
            }
            if (!ValueAnimator.areAnimatorsEnabled()) return
            val xs = positions.toList()
            check(xs.distinct().size >= 3 && xs.max() - xs.min() > decor.width * .25f) { "Insufficient motion: $xs" }
            check(xs.zipWithNext().all { (a, b) -> if (push) b <= a + 1 else b >= a - 1 }) {
                "Slide reversed: $xs"
            }
            check((if (push) xs.last() else xs.first()) <= 1f) { "Wrong resting position: $xs" }
        }
        try {
            awaitLabel(app.expectedHomeGreeting())
            click("Academics")
            awaitLabel("Motion Sample")
            fun checkCourseHeader(back: String, frame: String) {
                runner.uiAutomation.waitForIdle(500, 5000)
                val button = bounds(awaitNode(back) { it.contentDescription?.toString() == back })
                val type = bounds(awaitNode("course type") { it.text?.toString() == "Theory" })
                assertEquals(1, countVisibleLabels("Motion Sample"))
                awaitNode("course heading with code") {
                    it.isHeading && it.text?.toString() == "Motion Sample" && it.stateDescription?.toString() == "GEN101"
                }
                assertNoLabel("GEN101")
                val gap = (type.top - button.bottom) / app.resources.displayMetrics.density
                // The badge has 3 dp of padding above the text.
                org.junit.Assert.assertTrue("Course badge gap including text padding was $gap dp", gap in 18f..20f)
                captureResourceFrame(frame)
            }
            val durations = java.util.concurrent.CopyOnWriteArrayList<Long>()
            val thread = android.os.HandlerThread("CourseEntry").apply { start() }
            val metrics = android.view.Window.OnFrameMetricsAvailableListener { _, frame, _ ->
                durations.add(frame.getMetric(android.view.FrameMetrics.TOTAL_DURATION) / 1_000_000L)
            }
            activity.window.addOnFrameMetricsAvailableListener(metrics, android.os.Handler(thread.looper))
            try {
                checkSlide(true) { click("Motion Sample") }
            } finally {
                activity.window.removeOnFrameMetricsAvailableListener(metrics)
                thread.quitSafely()
            }
            runner.sendStatus(0, Bundle().apply {
                putLong("course_entry_max_ms", durations.maxOrNull() ?: -1)
                putInt("course_entry_frames", durations.size)
            })
            checkCourseHeader("Back to courses", "attendance-detail")
            val dispatcher = (activity as MainActivity).onBackPressedDispatcher
            fun offset(): Float {
                var result: Float? = null
                runner.runOnMainSync {
                    result = composeRoot(activity.window.decorView)?.semanticsOwner?.unmergedRootSemanticsNode?.let(::detailX)
                }
                return checkNotNull(result)
            }
            if (InstrumentationRegistry.getArguments().getString("edge") == "true") {
                edgeSwipe(false) { check(offset() > 1f) { "No progress during held edge gesture" } }
                check(kotlin.math.abs(offset()) <= 1f)
                edgeSwipe(true) { check(offset() > 1f) }
                awaitLabel("Attendance by subject")
                click("Motion Sample")
                awaitLabel("Back to courses")
                SystemClock.sleep(500)
            }
            repeat(4) {
                previewBack(dispatcher)
                runner.runOnMainSync { dispatcher.dispatchOnBackCancelled() }
            }
            SystemClock.sleep(700)
            check(kotlin.math.abs(offset()) <= 1f)
            for (edge in listOf(BackEventCompat.EDGE_LEFT, BackEventCompat.EDGE_RIGHT)) {
                previewBack(dispatcher, edge)
                SystemClock.sleep(120)
                val x = offset()
                if (ValueAnimator.areAnimatorsEnabled()) {
                    check(x > 1f)
                } else check(kotlin.math.abs(x) <= 1f)
                runner.runOnMainSync { dispatcher.dispatchOnBackCancelled() }
                SystemClock.sleep(700)
                check(kotlin.math.abs(offset()) <= 1f)
            }
            checkSlide(false) { click("Back to courses") }
            awaitLabel("Motion Sample")
            click("Motion Sample")
            awaitLabel("Back to courses")
            click("Home")
            awaitLabel(app.expectedHomeGreeting())
            click("Academics")
            awaitLabel("Attendance by subject")
            assertNoLabel("Back to courses")

            val label = app.getString(R.string.phase11_card_title)
            click("Marks")
            awaitLabel("Final CIE by subject")
            click("Motion Sample")
            awaitLabel("Published final")
            checkCourseHeader("Back to marks", "marks-detail")
            click("Profile")
            awaitLabel("Published records")
            click("Academics")
            awaitLabel("Final CIE by subject")
            assertNoLabel("Published final")

            awaitLabel(label)
            // Cover entry after idle preparation as well as the immediate reopen below.
            SystemClock.sleep(800)
            assertNoLabel("Est. SGPA")
            assertNoLabel("Back to marks")
            checkSlide(true) { click(label) }
            awaitLabel("Est. SGPA")
            checkSlide(false) { click("Back to marks") }
            awaitLabel("Final CIE by subject")
            click(label)
            awaitLabel("Back to marks")
            // Commit during entry and send another Back while the exit is in flight.
            previewBack(dispatcher)
            runner.runOnMainSync {
                dispatcher.onBackPressed()
                if (ValueAnimator.areAnimatorsEnabled()) dispatcher.onBackPressed()
            }
            awaitLabel("Final CIE by subject")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            store.forget()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun profileSettingsCalendarAndSectionGestures() = exerciseSections(labOnly = false)

    @Test
    fun publishedLabDefaultsToFortyOutOfFifty() = exerciseSections(labOnly = true)

    private fun exerciseSections(labOnly: Boolean) {
        val dbName = "test-sections.db"
        PortalSyncEnvironment.configureTestEnvironment(dbName) {
            error("Offline test must not launch browser sync")
        }
        fun reset() {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        }
        reset()

        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ002", LocalDate.of(2000, 5, 5))
        val profileId = "portal-${account.id}-4"
        val profile = Profile(profileId, "Mira Example", 4, branch = "EI")
        val repo = DashboardModel.sharedRepository(app)

        runBlocking {
            repo.savePortalBatch(
                AcademicBatch(
                    profile = profile,
                    courses = (1..10).map { index ->
                        val code = "GEN${100 + index}"
                        val id = courseKey(profileId, code)
                        val lab = index == 1
                        CourseSnapshot(
                            Course(
                                id = id, profileId = profileId, code = code,
                                name = if (lab) "Synthetic Lab" else "General Subject $index",
                                type = if (lab) CourseType.LAB else CourseType.THEORY,
                                present = 18, absent = 2, conducted = 20, reportedPercent = 90.0,
                            ),
                            assessments = if (lab) listOf(
                                Assessment(id, "t1", "T 1", "Test", Publication.PUBLISHED, 24.0, 30.0),
                                Assessment(id, "aq1", "A/Q 1", "Quiz", Publication.PUBLISHED, 17.0, 20.0),
                                Assessment(id, "t2", "T 2", "Test", Publication.UNAVAILABLE),
                                Assessment(id, "aq2", "A/Q 2", "Quiz", Publication.UNAVAILABLE),
                            ) else emptyList(),
                        )
                    },
                ),
                System.currentTimeMillis(),
            )
        }

        val activity = launch()
        try {
            awaitLabel(app.expectedHomeGreeting())
            fun swipe(left: Boolean, heading: String) {
                runner.uiAutomation.waitForIdle(300, 5000)
                val display = app.resources.displayMetrics
                val from = (display.widthPixels * .75f).toInt()
                val to = display.widthPixels - from
                // Both the segment row and chart plot own horizontal drags. Exercise
                // the page gesture on non-interactive text, independent of screen size.
                val y = bounds(awaitNode(heading) { it.text?.toString() == heading }).centerY()
                val path = if (left) "$from $y $to $y" else "$to $y $from $y"
                runner.uiAutomation.executeShellCommand("input swipe $path 240").use {
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
                }
            }
            fun visibleTop(label: String): Int {
                // Poll without ACTION_SHOW_ON_SCREEN, which would hide lost scroll positions.
                runner.waitForIdleSync()
                runner.uiAutomation.waitForIdle(400, 5000)
                val deadline = SystemClock.elapsedRealtime() + 5000
                while (SystemClock.elapsedRealtime() < deadline) {
                    if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                    val node = findNodes { it.isVisibleToUser && it.text?.toString() == label }.firstOrNull()
                    if (node != null) {
                        return android.graphics.Rect().also { node.getBoundsInScreen(it) }.top
                    }
                    SystemClock.sleep(100)
                }
                error("Expected $label in the same viewport")
            }
            fun verifyLab() {
                click("Synthetic Lab")
                awaitLabel("Target calculator")
                awaitLabel("Target out of 50")
                awaitLabel("40")
                assertNoLabel("Avg 2 tests")
                assertNoLabel("Sum")
                assertNoLabel("T 2")
                assertNoLabel("A/Q 2")
            }
            if (labOnly) {
                click("Academics")
                click("Marks")
                awaitLabel("Final CIE by subject")
                verifyLab()
                return
            }
            click("Month")
            awaitLabel("Next month")
            click("Week")
            click("Profile")
            awaitLabel("EI · Semester 4")
            awaitLabelContaining("Synced today,")
            click("Attendance target")
            click("75%")
            click("Academics")
            awaitLabel("Below target 75%")
            assertNoLabel("Below 75%")
            click("General Subject 2")
            awaitLabel("Meets 75% target")
            runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            click("Home")
            awaitLabel("90%")
            assertNoLabel("Below target 75%")
            assertNoLabel(app.getString(R.string.agenda_below, 75))
            click("Profile")
            click("Attendance target")
            click("85%")
            assertNoLabel("Date of birth")
            assertNoLabel("Edit login")
            assertNoLabel("Check for updates")
            click("Settings")
            awaitLabel("Appearance")
            awaitLabel("Notifications")
            awaitLabel("Academic alerts")
            assertNoLabel("Academics")
            val dispatcher = (activity as MainActivity).onBackPressedDispatcher
            cancelBack(dispatcher)
            awaitLabel("Academic alerts")
            assertNoLabel("Semester history")
            click("About Academic alerts")
            val explanation = "Get notified when a refresh finds new or corrected marks or attendance for this account."
            awaitLabel(explanation)
            SystemClock.sleep(5200)
            assertNoLabel(explanation)
            click("Export PDF report")
            awaitLabelContaining("DOB and login details are never included.")
            click("Done")
            assertNoLabel("Edit login")
            awaitLabel("Check for updates")
            runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            awaitLabel("EI · Semester 4")
            click("Academics")
            awaitLabel("Attendance by subject")
            swipe(true, "Attendance by subject")
            awaitLabel("Final CIE by subject")
            verifyLab()
            click("Back to marks")
            awaitLabel("Final CIE by subject")
            swipe(false, "Final CIE by subject")
            awaitLabel("Attendance by subject")
            val last = "General Subject 10"
            awaitLabel(last)
            val courseTop = visibleTop(last)
            repeat(2) { turn ->
                click(last)
                awaitLabel("Back to courses")
                runner.uiAutomation.waitForIdle(400, 5000)
                if (turn == 0) click("Back to courses")
                else runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                // During the slide the outgoing title carries the same text as the course row.
                val deadline = SystemClock.elapsedRealtime() + 5000
                while (SystemClock.elapsedRealtime() < deadline) {
                    if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                    if (findNodes { it.contentDescription?.toString() == "Back to courses" }.isEmpty()) break
                    SystemClock.sleep(100)
                }
                assertEquals("Back path $turn", courseTop, visibleTop(last))
            }
            click("Planner")
            awaitLabel("Your agenda is clear")
            swipe(true, "Your agenda is clear")
            awaitLabel("Nothing scheduled this week")
            swipe(false, "Nothing scheduled this week")
            awaitLabel("Your agenda is clear")
            click("Archive")
            awaitLabel("No archived items")
            cancelBack(dispatcher)
            awaitLabel("No archived items")
            previewBack(dispatcher)
            runner.runOnMainSync { dispatcher.onBackPressed() }
            awaitLabel("Your agenda is clear")
            click("Add To-do")
            awaitLabel("New item")
            setEditableField(0, "Unsaved sample")
            checkSheetBack { awaitNode("unchanged draft") { it.isEditable && it.text?.toString() == "Unsaved sample" } }
            awaitLabel("Your agenda is clear")
            click("Add To-do")
            awaitLabel("New item")
            click("Today")
            awaitLabel("Set date")
            click("Set date")
            awaitLabel("New item")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun plannerAgendaHomeAndWeekPersistOffline() {
        val dbName = "test-planner.db"
        PortalSyncEnvironment.configureTestEnvironment(dbName) {
            error("Offline test must not launch browser sync")
        }
        fun reset() {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        }
        reset()

        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ002", LocalDate.of(2000, 5, 5))
        val profileId = "portal-${account.id}-4"
        val profile = Profile(profileId, "Mira Example", 4)
        val repo = DashboardModel.sharedRepository(app)

        runBlocking {
            repo.savePortalBatch(
                AcademicBatch(
                    profile = profile,
                    courses = listOf(
                        CourseSnapshot(
                            Course(
                                id = courseKey(profileId, "GEN101"),
                                profileId = profileId,
                                code = "GEN101",
                                name = "General Subject",
                                type = CourseType.OTHER,
                                present = 18,
                                absent = 2,
                                conducted = 20,
                                reportedPercent = 90.0,
                                equalWeight = false,
                            ),
                        ),
                    ),
                ),
                System.currentTimeMillis(),
            )
        }

        var activity = launch()
        try {
            click("Planner")
            click("Add To-do")
            awaitLabel("New item")
            selectPlannerTypeWithKeyboard()
            click("Time")
            awaitNode("initial hour") { it.contentDescription?.toString() == "Hours" && it.stateDescription?.toString() == "9" }
            click("Hours")
            setEditableField(0, "12", keepKeyboard = true)
            click("AM or PM")
            awaitNode("PM selected") { it.contentDescription?.toString() == "AM or PM" && it.stateDescription?.toString() == "PM" }
            click("Minutes")
            setEditableField(0, "59", keepKeyboard = true)
            click("Set time")
            awaitLabel("12:59 PM")
            click("Course")
            awaitLabel("GEN101")
            click("General Subject")
            click("Save")
            awaitLabel("Revision")
            awaitLabelContaining("Exam · GEN101 · Today")
            click("Home")
            awaitLabelContaining(app.expectedHomeGreeting())
            assertNoLabel("Revision")
            click("Planner")
            awaitLabel("To-do")
            click("Revision")
            awaitLabel("Edit item")
            awaitLabel("12:59 PM")
            click("Time")
            awaitNode("saved minute") { it.contentDescription?.toString() == "Minutes" && it.stateDescription?.toString() == "59" }
            click("Minutes")
            setEditableField(0, "03", keepKeyboard = true)
            click("Cancel")
            awaitLabel("12:59 PM")
            setEditableField(0, "Final revision")
            click("Save")
            awaitLabel("Final revision")
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            activity = launch()
            click("Planner")
            awaitLabel("Final revision")
            awaitLabelContaining("12:59 PM")
            clickByContentDescriptionPrefix("Complete Final revision")
            awaitLabel("Your agenda is clear")
            clickByContentDescriptionPrefix("Archive")
            awaitLabelContaining("Final revision")
            click("Unarchive Final revision")
            awaitLabel("No archived items")
            click("View")
            awaitLabel("Final revision")
            click("Final revision")
            click("Delete item")
            click("Delete")
            awaitLabel("Your agenda is clear")
            val tasks = listOf("Read notes", "Review quiz", "Check timetable")
            tasks.forEach { title ->
                click("Add To-do")
                awaitLabel("New item")
                setEditableField(0, title)
                click("Save")
                clickByContentDescriptionPrefix("Complete $title")
                awaitLabel("Your agenda is clear")
            }
            clickByContentDescriptionPrefix("Archive")
            val first = awaitNode("archived task") { it.text?.contains(tasks.first()) == true }
            val row = generateSequence(first) { it.parent }.first { it.isLongClickable }
            check(row.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
            awaitLabel("1 selected")
            val dispatcher = (activity as MainActivity).onBackPressedDispatcher
            cancelBack(dispatcher)
            awaitLabel("1 selected")
            runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            awaitLabel("Back to Planner")
            val unselected = awaitNode("still in Archive") { it.text?.contains(tasks.first()) == true }
            check(generateSequence(unselected) { it.parent }.first { it.isLongClickable }
                .performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
            awaitLabel("1 selected")
            click("Done")
            awaitLabel("Back to Planner")
            val stillArchived = awaitNode("task after Done") { it.text?.contains(tasks.first()) == true }
            check(generateSequence(stillArchived) { it.parent }.first { it.isLongClickable }
                .performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
            awaitLabel("1 selected")
            clickNode("another task") { it.text?.contains(tasks[1]) == true }
            awaitLabel("2 selected")
            click("Select all")
            awaitLabel("3 selected")
            assertNoLabel("Clear")
            click("Delete (3)")
            awaitLabel("Delete 3 completed to-dos?")
            click("Cancel")
            awaitLabel("3 selected")
            tasks.forEach { awaitLabelContaining(it) }
            assertNoLabel("Clear")
            click("Delete (3)")
            click("Delete")
            awaitLabel("No archived items")
            click("Back to Planner")
            click("Week")
            awaitLabel("Nothing scheduled this week")
            click("Add class")
            awaitLabelContaining("General Subject")
            checkSheetBack { awaitLabelContaining("General Subject") }
            awaitLabel("Nothing scheduled this week")
            click("Add class")
            awaitLabelContaining("General Subject")
            click("Save class")
            awaitLabel("09:00 – 09:55")
            awaitLabel("Previous week")
            awaitLabel("Next week")
            click("General Subject")
            awaitLabel(app.getString(R.string.smart_override_sheet_title))
            checkSheetBack { awaitLabel(app.getString(R.string.smart_override_sheet_title)) }
            awaitLabel("09:00 – 09:55")
            click("General Subject")
            click(app.getString(R.string.smart_override_edit_weekly))
            awaitLabel("Edit class")
            click("Delete class")
            awaitLabel("Delete class?")
            click("Delete")
            awaitLabel("Nothing scheduled this week")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    private fun selectPlannerTypeWithKeyboard() {
        val automation = runner.uiAutomation
        val originalFlags = automation.serviceInfo.flags
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = originalFlags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        fun keyboardVisible() = automation.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        fun waitForKeyboard(visible: Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 5000
            while (keyboardVisible() != visible && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(80)
            check(keyboardVisible() == visible) { "Expected software keyboard visibility $visible" }
        }
        fun titleField() = awaitNode("To-do title field") { it.isEditable }
        try {
            val field = bounds(titleField())
            pressAt(field.exactCenterX(), field.exactCenterY())
            waitForKeyboard(true)
            val title = titleField()
            check(title.isFocused)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Revision")
            }
            check(title.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
            automation.waitForIdle(350, 5000)
            val type = bounds(awaitNode("Type row with active keyboard") { it.text?.toString() == "Type" })
            pressAt(type.exactCenterX(), type.exactCenterY())
            val deadline = SystemClock.elapsedRealtime() + 5000L
            var exam: AccessibilityNodeInfo? = null
            while (exam == null && SystemClock.elapsedRealtime() < deadline) {
                if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
                exam = automation.windows.asSequence().mapNotNull { it.root }.flatMap { root ->
                    findNodes(root) { it.packageName == app.packageName && it.isVisibleToUser && it.text?.toString() == "Exam" }.asSequence()
                }.firstOrNull()
                if (exam == null) SystemClock.sleep(80)
            }
            val option = bounds(checkNotNull(exam) { "Missing Exam menu option with keyboard open" })
            check(keyboardVisible()) { "Type popup dismissed the keyboard" }
            check(titleField().isFocused) { "Type popup took focus from title" }
            captureResourceFrame("planner-type-with-keyboard")
            pressAt(option.exactCenterX(), option.exactCenterY())
            awaitLabel("Exam")
            check(keyboardVisible() && titleField().isFocused) { "Type selection changed keyboard or focus" }
            automation.waitForIdle(350, 5000)
            val selectedType = bounds(awaitNode("Type row after selection") { it.text?.toString() == "Type" })
            assertEquals("Type row position with keyboard", type.top, selectedType.top)
            runner.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            waitForKeyboard(false)
        } finally {
            automation.serviceInfo = automation.serviceInfo.apply { flags = originalFlags }
        }
    }

    @Test
    fun hidesTheoryAndLabFiltersWhenAllCoursesHaveOtherType() {
        val dbName = "test-phase3-other-only.db"
        PortalSyncEnvironment.configureTestEnvironment(dbName) {
            error("Offline test must not launch browser sync")
        }
        fun reset() {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        }
        reset()

        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ002", LocalDate.of(2000, 5, 5))
        val profileId = "portal-${account.id}-4"
        val profile = Profile(profileId, "Mira Example", 4)
        val repo = DashboardModel.sharedRepository(app)

        runBlocking {
            repo.savePortalBatch(
                AcademicBatch(
                    profile = profile,
                    courses = listOf(
                        CourseSnapshot(
                            Course(
                                id = courseKey(profileId, "GEN101"),
                                profileId = profileId,
                                code = "GEN101",
                                name = "General Subject",
                                type = CourseType.OTHER,
                                present = 18,
                                absent = 2,
                                conducted = 20,
                                reportedPercent = 90.0,
                                equalWeight = false,
                            ),
                        ),
                    ),
                ),
                System.currentTimeMillis(),
            )
        }

        val activity = launch()
        try {
            awaitLabel(app.expectedHomeGreeting())
            click("Academics")
            awaitLabel("General Subject")
            awaitLabel(app.getString(R.string.courses_filter_all))
            awaitLabel(app.getString(R.string.home_below_target_filter, 85))
            awaitLabel(app.getString(R.string.courses_filter_below_75))
            assertNoLabel(app.getString(R.string.courses_filter_theory))
            assertNoLabel(app.getString(R.string.courses_filter_lab))
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
