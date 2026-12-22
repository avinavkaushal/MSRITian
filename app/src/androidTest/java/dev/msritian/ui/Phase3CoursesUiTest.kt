package dev.msritian.ui

import dev.msritian.portal.configure
import android.app.Application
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.msritian.data.demoBatch
import dev.msritian.data.partitionAttendance
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.datastore.preferences.core.edit
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Assessment
import dev.msritian.data.AttendanceSlot
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.courseKey
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class Phase3CoursesUiTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application

    private fun findNodes(predicate: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
        val root = runner.uiAutomation.rootInActiveWindow ?: return emptyList()
        val result = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
            if (node.packageName == app.packageName && predicate(node)) {
                result += node
            }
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

    private fun setEditableField(index: Int, value: String) {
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
    fun coursesFiltersCalendarBenchmarksGoalsSimulationsAndOfflinePreservation() {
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
            awaitLabel("Welcome back")
            click("Academics")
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
            click(AcademicsSection.MARKS.label)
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
            assertNoLabel("Recover absences")
            awaitLabel("16 / 20 classes")

            // Back returns to Courses list
            click(app.getString(R.string.course_detail_back))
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
            click(app.getString(R.string.course_detail_back))
            awaitLabel("Synthetic Systems Lab")

            // Open differing-percent lab (CSL303: 8/10 = 80%, portal 82.5%): count estimate simulator works
            click("Synthetic Systems Lab")
            assertNoLabel("Targets & simulations unavailable")
            assertNoLabel("75% & 85% benchmarks")
            awaitLabel("82.5%")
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
            click(app.getString(R.string.course_detail_back))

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
            click(app.getString(R.string.course_detail_back))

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
            click(app.getString(R.string.course_detail_back))

            // Verify zero data mutation in Room
            assertEquals(initialSaved, runBlocking { repo.courses(profileId).first() })

            // Verify offline reopening and account isolation
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            activity = launch()
            awaitLabel("Welcome back")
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
            awaitLabel("Welcome back")
            click("Academics")
            awaitLabel("Motion Sample")
            checkSlide(true) { click("Motion Sample") }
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
            awaitLabel("Welcome back")
            click("Academics")
            awaitLabel("Attendance by subject")
            assertNoLabel("Back to courses")

            val label = app.getString(R.string.phase11_card_title)
            click("Marks")
            awaitLabel("Final CIE by subject")
            click("Motion Sample")
            awaitLabel("Published final")
            click("Profile")
            awaitLabel("Published records")
            click("Academics")
            awaitLabel("Final CIE by subject")
            assertNoLabel("Published final")

            awaitLabel(label)
            checkSlide(true) { click(label) }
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
    fun profileSettingsCalendarAndSectionGestures() {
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
            awaitLabel("Welcome back")
            fun swipe(left: Boolean) {
                runner.uiAutomation.waitForIdle(300, 5000)
                val display = app.resources.displayMetrics
                val from = (display.widthPixels * .75f).toInt()
                val to = display.widthPixels - from
                val y = (display.heightPixels * .19f).toInt()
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
            click("Month")
            awaitLabel("Next month")
            click("Week")
            click("Profile")
            awaitLabel("EI · Semester 4")
            click("Attendance target")
            click("75%")
            click("Academics")
            awaitLabel("Below target 75%")
            assertNoLabel("Below 75%")
            click("General Subject 2")
            awaitLabel("Meets 75% target")
            runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            click("Home")
            awaitLabel("Below target 75%")
            click("Profile")
            click("Attendance target")
            click("85%")
            assertNoLabel("Date of birth")
            assertNoLabel("Edit login")
            click("Settings")
            awaitLabel("Academic alerts")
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
            click("About Include USN on PDF")
            awaitLabel("DOB and login details are never included.")
            runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            click(app.getString(R.string.portal_entry_close))
            awaitLabel("Edit login")
            val editTop = visibleTop("Edit login")
            click("Edit login")
            awaitLabel(app.getString(R.string.onboarding_edit_title))
            setEditableField(0, "1MS24ZZ099")
            cancelBack(dispatcher)
            awaitNode("unchanged synthetic edit") { it.isEditable && it.text?.toString() == "1MS24ZZ099" }
            runner.runOnMainSync {
                check(activity.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0)
            }
            click(app.getString(R.string.onboarding_back))
            assertEquals(editTop, visibleTop("Edit login"))
            runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            awaitLabel("EI · Semester 4")
            click("Academics")
            awaitLabel("Attendance by subject")
            swipe(true)
            awaitLabel("Final CIE by subject")
            click("Synthetic Lab")
            awaitLabel("Target calculator")
            awaitLabel("40/50")
            assertNoLabel("Avg 2 tests")
            assertNoLabel("Sum")
            assertNoLabel("T 2")
            assertNoLabel("A/Q 2")
            click(AcademicsSection.MARKS.label)
            awaitLabel("Final CIE by subject")
            swipe(false)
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
            swipe(true)
            awaitLabel("No weekly classes yet.")
            swipe(false)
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
            setEditableField(0, "Revision")
            click("Exam")
            click("Choose course (optional)")
            click("GEN101 · General Subject")
            click("Save item")
            awaitLabel("Revision")
            awaitLabelContaining("Exam · GEN101 · Today")
            click("Home")
            awaitLabelContaining("Welcome back")
            assertNoLabel("Revision")
            click("Planner")
            awaitLabel("To-do")
            click("Revision")
            awaitLabel("Edit item")
            setEditableField(0, "Final revision")
            click("Save item")
            awaitLabel("Final revision")
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            activity = launch()
            click("Planner")
            awaitLabel("Final revision")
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
                click("Save item")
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
            awaitLabel("Back")
            val unselected = awaitNode("still in Archive") { it.text?.contains(tasks.first()) == true }
            check(generateSequence(unselected) { it.parent }.first { it.isLongClickable }
                .performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
            awaitLabel("1 selected")
            clickNode("another task") { it.text?.contains(tasks[1]) == true }
            awaitLabel("2 selected")
            click("Select all")
            awaitLabel("3 selected")
            click("Delete all")
            awaitLabel("Delete 3 completed to-dos?")
            click("Cancel")
            awaitLabel("3 selected")
            tasks.forEach { awaitLabelContaining(it) }
            click("Delete all")
            click("Delete")
            awaitLabel("No archived items")
            click("Back")
            click("Week")
            awaitLabel("No weekly classes yet.")
            click("Add class")
            awaitLabelContaining("General Subject")
            checkSheetBack { awaitLabelContaining("General Subject") }
            awaitLabel("No weekly classes yet.")
            click("Add class")
            awaitLabelContaining("General Subject")
            click("Save class")
            awaitLabel("09:00 – 09:55")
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
            awaitLabel("No weekly classes yet.")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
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
            awaitLabel("Welcome back")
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
