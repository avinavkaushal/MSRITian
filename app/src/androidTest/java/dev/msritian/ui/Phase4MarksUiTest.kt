package dev.msritian.ui

import dev.msritian.portal.configure
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Assessment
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

class Phase4MarksUiTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application

    @Test fun twentyPlusThirtyCalculatorUsesOnlyTwoComponentsInBothThemes() {
        val db = "test-twenty-thirty-calculator.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline calculator fixture") }
        val profile = "fixture-marks"
        val course = Course(courseKey(profile, "ZZ501"), profile, "ZZ501", "Synthetic Design", CourseType.OTHER,
            finalCie = 45.0, maxCie = 50.0)
        val snapshot = CourseSnapshot(course, listOf(
            Assessment(course.id, "t1", "T1", "CIE", Publication.PUBLISHED, 16.0, 20.0),
            Assessment(course.id, "aq1", "A/Q1", "CIE", Publication.PUBLISHED, 29.0, 30.0),
            Assessment(course.id, "t2", "T2", "CIE", Publication.UNAVAILABLE),
            Assessment(course.id, "aq2", "A/Q2", "CIE", Publication.UNAVAILABLE),
        ))
        val screen = launch() as MainActivity
        try {
            for (dark in listOf(false, true)) {
                runner.runOnMainSync {
                    screen.setContent {
                        key(dark) {
                            DashboardTheme(dark) {
                                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                                    MarksCourseDetailScreen(null, null, {}, snapshot, onBack = {})
                                }
                            }
                        }
                    }
                }
                awaitLabel("Target calculator")
                assertNoLabel("Estimate")
                awaitLabel("T1")
                awaitLabel("A/Q1")
                click("Target calculator")
                awaitLabelContaining("Target met at 45/50")
                click("50")
                awaitLabelContaining("Max 45/50")
                click("Decrease CIE target")
                awaitLabel("49")
                runner.uiAutomation.waitForIdle(400, 5000)
                val middle = awaitNode("40 preset") { it.text?.toString() == "40" }
                val rect = android.graphics.Rect().also(middle::getBoundsInScreen)
                val image = checkNotNull(runner.uiAutomation.takeScreenshot())
                try {
                    val dy = (14 * screen.resources.displayMetrics.density).toInt()
                    val palette = if (dark) msritianDarkColors() else msritianLightColors()
                    val expected = palette.control.toArgb()
                    val pixel = image.getPixel(rect.centerX(), rect.centerY() + dy)
                    check(kotlin.math.abs(android.graphics.Color.red(pixel) - android.graphics.Color.red(expected)) <= 3) {
                        "Custom target track lost its contrast in dark=$dark: ${pixel.toUInt().toString(16)}"
                    }
                } finally {
                    image.recycle()
                }
                assertNoLabel("Avg 2 tests")
                assertNoLabel("Best 2 of 3")
            }
        } finally {
            runner.runOnMainSync { screen.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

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

    private fun assertNoLabelContaining(substring: String) {
        runner.uiAutomation.waitForIdle(300, 5000)
        if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        val matches = findNodes {
            it.isVisibleToUser && (
                it.text?.toString()?.contains(substring, ignoreCase = true) == true ||
                    it.contentDescription?.toString()?.contains(substring, ignoreCase = true) == true
                )
        }
        assertEquals("Unexpected UI label containing '$substring'", 0, matches.size)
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
        fail("Timed out waiting for synthetic Phase 4 UI: $description")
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
        fail("Timed out clicking synthetic Phase 4 UI: $description")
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

    private fun launch() = runner.startActivitySync(
        Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    )

    @Test
    fun compactMarksCardsDetailPageScenariosTargetCalculatorAndOfflinePreservation() {
        val dbName = "test-phase4-marks-ui.db"
        PortalSyncEnvironment.configureTestEnvironment(dbName) {
            error("Offline Phase 4 verification must not launch browser sync")
        }
        fun reset() {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        }
        reset()

        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ010", LocalDate.of(2000, 3, 15))
        val profileId = "portal-${account.id}-4"
        val profile = Profile(profileId, "Mira Example", 4)
        val repo = DashboardModel.sharedRepository(app)

        val cs401Id = courseKey(profileId, "CS401")
        val cs402Id = courseKey(profileId, "CS402")
        val csl403Id = courseKey(profileId, "CSL403")
        val hs404Id = courseKey(profileId, "HS404")

        val zeroId = courseKey(profileId, "CS405")
        val batch = AcademicBatch(
            profile = profile,
            courses = listOf(
                CourseSnapshot(
                    course = Course(
                        id = cs401Id,
                        profileId = profileId,
                        code = "CS401",
                        name = "Synthetic Operating Systems",
                        type = CourseType.THEORY,
                        reportedPercent = 88.0,
                        finalCie = null,
                        maxCie = 50.0,
                        sourceDate = "2026-10-12",
                    ),
                    assessments = listOf(
                        Assessment(cs401Id, "t1", "CIE 1", "CIE", Publication.PUBLISHED, 22.0, 30.0, average = 21.0),
                        Assessment(cs401Id, "t2", "CIE 2", "CIE", Publication.PENDING, maximum = 30.0),
                        Assessment(cs401Id, "t3", "CIE 3", "CIE", Publication.PENDING, maximum = null),
                        Assessment(cs401Id, "t4", "CIE 4", "CIE", Publication.PENDING, maximum = 30.0),
                        Assessment(cs401Id, "a1", "Assignment 1", "CIE", Publication.PUBLISHED, 8.0, 10.0),
                        Assessment(cs401Id, "a2", "Assignment 2", "CIE", Publication.PENDING, maximum = 10.0),
                        Assessment(cs401Id, "a3", "Assignment 3", "CIE", Publication.PUBLISHED, 9.0, 10.0),
                        Assessment(cs401Id, "a4", "Assignment 4", "CIE", Publication.UNAVAILABLE),
                        Assessment(cs401Id, "extra", "Extra", "CIE", Publication.INAPPLICABLE),
                    ),
                ),
                CourseSnapshot(
                    course = Course(
                        id = cs402Id,
                        profileId = profileId,
                        code = "CS402",
                        name = "Synthetic Compilers",
                        type = CourseType.THEORY,
                        reportedPercent = 91.0,
                        finalCie = 47.0,
                        maxCie = 50.0,
                    ),
                    assessments = listOf(
                        Assessment(cs402Id, "t1", "T1", "Test", Publication.PUBLISHED, 24.0, 30.0),
                        Assessment(cs402Id, "t2", "T2", "Test", Publication.PUBLISHED, 26.0, 30.0),
                        Assessment(cs402Id, "t3", "T3", "Test", Publication.PUBLISHED, 0.0, 30.0),
                        Assessment(cs402Id, "a1", "A/Q1", "Quiz", Publication.PUBLISHED, 9.0, 10.0),
                        Assessment(cs402Id, "a2", "A/Q2", "Quiz", Publication.PUBLISHED, 10.0, 10.0),
                    ),
                ),
                CourseSnapshot(
                    course = Course(
                        id = csl403Id,
                        profileId = profileId,
                        code = "CSL403",
                        name = "Synthetic Networks Lab",
                        type = CourseType.LAB,
                        reportedPercent = 85.0,
                        finalCie = 31.0,
                        maxCie = 40.0,
                    ),
                    assessments = listOf(
                        Assessment(csl403Id, "rec", "Record", "Lab", Publication.PUBLISHED, 10.0, 10.0),
                        Assessment(csl403Id, "lt", "Lab Test", "Lab", Publication.PUBLISHED, 21.0, 30.0),
                        Assessment(csl403Id, "viva", "Viva", "Lab", Publication.UNAVAILABLE),
                    ),
                ),
                CourseSnapshot(
                    course = Course(
                        id = hs404Id,
                        profileId = profileId,
                        code = "HS404",
                        name = "Synthetic Humanities",
                        type = CourseType.OTHER,
                        reportedPercent = 95.0,
                        finalCie = 0.0,
                        maxCie = 20.0,
                    ),
                    assessments = listOf(
                        Assessment(hs404Id, "rep", "Report", "CIE", Publication.PUBLISHED, 0.0, 20.0),
                    ),
                ),
                CourseSnapshot(
                    course = Course(
                        id = zeroId, profileId = profileId, code = "CS405", name = "Synthetic Algorithms",
                        type = CourseType.THEORY, finalCie = 31.0, maxCie = 40.0,
                    ),
                    assessments = listOf(
                        Assessment(zeroId, "t1", "T1", "Test", Publication.PUBLISHED, 22.0, 30.0),
                        Assessment(zeroId, "t2", "T2", "Test", Publication.PUBLISHED, 24.0, 30.0),
                        Assessment(zeroId, "a1", "A1", "Assignment", Publication.PUBLISHED, 8.0, 10.0),
                        Assessment(zeroId, "a2", "A2", "Assignment", Publication.PUBLISHED, 0.0, 10.0),
                    ),
                ),
            ),
        )

        runBlocking {
            repo.savePortalBatch(batch, System.currentTimeMillis())
        }
        val initialSaved = runBlocking { repo.courses(profileId).first() }

        val display = app.getSharedPreferences("home_display", android.content.Context.MODE_PRIVATE)
        val keys = listOf("marks_method", "marks_method_$cs401Id", "marks_method_$cs402Id")
        val previous = keys.associateWith { display.getString(it, null) }
        display.edit().apply { keys.forEach { remove(it) } }.commit()
        var activity = launch()
        try {
            awaitLabel(app.expectedHomeGreeting())
            click("Academics")
            click(app.getString(R.string.academics_segment_marks))
            awaitLabel("Final CIE by subject")
            assertNoLabel("Swipe across subjects · Tap a bar for details")
            assertNoLabel("Tap a bar for details")

            // Compact course cards keep component details in their own page.
            awaitLabel("Synthetic Operating Systems")
            awaitLabel("Synthetic Compilers")
            awaitLabel("Synthetic Networks Lab")
            awaitLabel("Synthetic Humanities")
            awaitLabel("47 / 50")
            awaitLabel("31 / 40")
            awaitLabel("0 / 20")
            awaitLabel("Pending / 50")
            assertNoLabel("CIE 1")
            assertNoLabel("Assignment 1")
            assertNoLabel("Class avg 21")
            awaitLabel(app.getString(R.string.phase11_card_title))
            awaitLabel(app.getString(R.string.credits_gpa_entry_subtitle))

            click("Synthetic Algorithms")
            awaitLabel("0 / 10")
            click("Target calculator")
            awaitLabel("Max 31/50 counting zero.")
            click("Treat as pending for this estimate")
            awaitLabel("Portal shows 0/10")
            awaitLabel("Need 9 / 10")
            awaitLabel("Need 9/10 if pending.")
            assertNoLabel("31 earned + 9 needed = 40 target")
            click("Show math")
            awaitLabel("31 earned + 9 needed = 40 target")
            awaitLabel("Maximum 41/50")
            awaitLabel("Tests = (T1 + T2) ÷ 2")
            click("Hide math")
            awaitLabel("Show math")
            assertNoLabel("31 earned + 9 needed = 40 target")
            click("Increase CIE target")
            click("Increase CIE target")
            awaitLabel("Max 41/50 if pending.")
            click("Show math")
            awaitLabel("41/50 maximum < 42 target")
            click("Hide math")
            awaitLabel("Show math")
            click("Treat as pending for this estimate")
            awaitLabel("Max 31/50 counting zero.")
            click("Treat as pending for this estimate")
            click("Reset")
            awaitLabel("Max 31/50 counting zero.")
            assertEquals(initialSaved, runBlocking { repo.courses(profileId).first() })
            click("Back to marks")

            // Open CS401 detail page: default 2 tests, hides CIE3/CIE4/A3/A4/Extra
            click("Synthetic Operating Systems")
            awaitLabel("Published final")
            awaitLabel("Components")
            awaitLabel("CIE 1")
            awaitLabel("CIE 2")
            awaitLabel("Assignment 1")
            awaitLabel("Assignment 2")
            awaitLabel("Class avg 21")
            awaitLabel("22 / 30")
            awaitLabel("8 / 10")
            assertNoLabel("CIE 3")
            assertNoLabel("CIE 4")
            assertNoLabel("Assignment 3")
            assertNoLabel("Assignment 4")
            assertNoLabel("Extra")
            assertNoLabelContaining("CGPA")

            // Calculator defaults to Avg 2 tests and 40/50 target; both CIE 2 & Assignment 2 open -> 21 combined points
            awaitLabel("Target calculator")
            awaitLabel("Avg 2 tests")
            assertNoLabel("Sum")
            awaitLabel("Need 21 points combined.")

            // Enter hypothetical 9/10 in Assignment 2.
            setEditableField(1, "9")
            awaitLabel("Need 24/30 in CIE 2 with estimates.")

            // Enter impossible target 45/50 (max possible is 43/50 with Assignment 2 = 9)
            click("45")
            awaitLabel("Max 43/50 with estimates.")

            // Switch to Avg 3 tests: CIE 3 now becomes visible and recalculates
            click("Avg 3 tests")
            awaitLabel("CIE 3")
            awaitLabel("Max 44.33/50 with estimates.")

            // Reset restores defaults and closes cleanly
            click("Reset")
            awaitLabel("Need 21 points combined.")
            // Deliberately pin the current default before changing Profile.
            click("Avg 2 tests")
            awaitLabel("Reset")
            click("Back to marks")
            awaitLabel("Final CIE by subject")

            // Open CS402: CIE3 has published score 0/30 -> visible by default and preserved as 0 / 30
            click("Synthetic Compilers")
            awaitLabel("47 / 50")
            awaitLabel("T3")
            awaitLabel("0 / 30")
            assertNoLabel("Avg 3 tests")
            click("Target calculator")
            awaitLabel("Avg 3 tests")
            // Preserves source final 47 / 50 even though Avg 3 scenario evaluates to (24+26+0)/3 + 19 = 35.67
            awaitLabel("Max 35.67/50 counting zero.")
            click("Best 2 of 3")
            awaitLabel("Target met at 44/50 counting zero.")
            click("Avg 3 tests")
            awaitLabel("Max 35.67/50 counting zero.")
            click("Back to marks")
            awaitLabel("Final CIE by subject")

            // Open CSL403 Lab: preserves / 40 max and Direct sum scenario
            click("Synthetic Networks Lab")
            awaitLabel("31 / 40")
            awaitLabel("Record")
            awaitLabel("Lab Test")
            awaitLabel("Viva")
            awaitLabel("Unavailable")
            awaitLabel("Target calculator")
            assertNoLabelContaining("Direct sum")
            assertNoLabel("Sum")
            click("Back to marks")
            awaitLabel("Final CIE by subject")

            click("Profile")
            click("Marks calculator")
            awaitLabel("Marks target calculator")
            assertNoLabel("Sum")
            click("Best 2 of 3")
            awaitLabel("Best 2 of 3")

            // Verify zero mutation to Room and offline reopen
            assertEquals(initialSaved, runBlocking { repo.courses(profileId).first() })

            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            activity = launch()
            awaitLabel(app.expectedHomeGreeting())
            click("Academics")
            click(app.getString(R.string.academics_segment_marks))
            awaitLabel("47 / 50")
            awaitLabel("31 / 40")
            awaitLabel("0 / 20")
            click("Synthetic Compilers")
            click("Target calculator")
            awaitLabel("Max 35.67/50 counting zero.")
            click("Reset")
            awaitLabel("Target met at 44/50 counting zero.")
            assertEquals(null, display.getString("marks_method_$cs402Id", null))
            assertNoLabel("Sum")
            click("Back to marks")
            click("Synthetic Operating Systems")
            awaitLabel("Need 21 points combined.")
            awaitLabel("Reset")
            assertEquals("AVG_2_TESTS", display.getString("marks_method_$cs401Id", null))
            click("Back to marks")
            click("Synthetic Compilers")
            click("Target calculator")
            awaitLabel("Target met at 44/50 counting zero.")
        } finally {
            display.edit().apply { previous.forEach { (key, value) -> putString(key, value) } }.commit()
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
