package dev.msritian.ui

import dev.msritian.portal.configure
import android.app.Application
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.ViewTreeObserver
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import android.view.MotionEvent
import android.view.inspector.WindowInspector
import androidx.activity.ComponentDialog
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.widget.HomeWidgetManager
import dev.msritian.widget.TodoWidgetSnapshot
import dev.msritian.R
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.courseKey
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.reminders.PlannerReminderIntents
import dev.msritian.reminders.PlannerReminderManager
import dev.msritian.reminders.SystemNotificationStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class Phase6PlannerUiTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application
    private val dbName = "test-phase6-planner-ui.db"
    private val zone = ZoneId.of("Asia/Kolkata")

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
        fail("Timed out waiting for synthetic Phase 6 UI: $description")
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
                if (action?.isEnabled == true && action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    runner.waitForIdleSync()
                    return
                }
            } else {
                scrollIntoView(findNodes(predicate).firstOrNull())
            }
            SystemClock.sleep(150)
        }
        fail("Timed out clicking synthetic Phase 6 UI: $description")
    }

    private fun awaitLabel(label: String) {
        awaitNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
    }

    private fun actionBounds(label: String): Rect {
        var action = awaitNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
        while (!action.isClickable) action = checkNotNull(action.parent) { "$label has no click action" }
        assertTrue("$label must be enabled", action.isEnabled)
        return Rect().also(action::getBoundsInScreen)
    }

    private fun awaitLabelContaining(substring: String) {
        awaitNode(substring) {
            it.text?.toString()?.contains(substring) == true ||
                it.contentDescription?.toString()?.contains(substring) == true ||
                it.stateDescription?.toString()?.contains(substring) == true
        }
    }

    private fun assertNoLabel(label: String) {
        runner.uiAutomation.waitForIdle(250, 5000)
        if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        val count = findNodes {
            it.isVisibleToUser &&
                (it.text?.toString() == label || it.contentDescription?.toString() == label)
        }.size
        assertEquals("Unexpected UI label found: $label", 0, count)
    }

    private fun assertNoLabelContaining(substring: String) {
        runner.uiAutomation.waitForIdle(250, 5000)
        if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        val count = findNodes {
            it.isVisibleToUser && (
                it.text?.toString()?.contains(substring) == true ||
                    it.contentDescription?.toString()?.contains(substring) == true ||
                    it.stateDescription?.toString()?.contains(substring) == true
                )
        }.size
        assertEquals("Unexpected UI label containing: $substring", 0, count)
    }

    private fun awaitReminderSwitch(
        description: String,
        predicate: (AccessibilityNodeInfo) -> Boolean = { true },
    ): AccessibilityNodeInfo {
        val title = app.getString(R.string.planner_reminders_title)
        val deadline = SystemClock.elapsedRealtime() + 25_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
            val match = findNodes {
                it.isVisibleToUser && (
                    it.text?.toString()?.contains(title) == true ||
                        it.contentDescription?.toString()?.contains(title) == true
                    )
            }.firstOrNull()
            if (match != null) {
                val switch = generateSequence(match) { it.parent }.firstOrNull { it.isCheckable }
                if (switch != null && predicate(switch)) return switch
            } else {
                scrollIntoView(findNodes {
                    it.text?.toString()?.contains(title) == true ||
                        it.contentDescription?.toString()?.contains(title) == true
                }.firstOrNull())
            }
            SystemClock.sleep(150)
        }
        fail("Timed out waiting for reminder switch: $description")
        error("Unreachable")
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
                    runner.uiAutomation.waitForIdle(250, 5000)
                    if (runner.uiAutomation.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) {
                        runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                        runner.uiAutomation.waitForIdle(250, 5000)
                    }
                    return
                }
            }
            SystemClock.sleep(150)
        }
        fail("Timed out setting editable field index $index")
    }

    private fun resetEnv() {
        PlannerReminderManager.clearTestOverrides()
        runBlocking { PlannerReminderManager.onSignedOut(app) }
        DashboardModel.closeSharedDatabase()
        app.deleteDatabase(dbName)
        runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        PortalAccountStore(app).forget()
    }

    private fun launchMain(intent: Intent? = null): MainActivity = runner.startActivitySync(
        (intent ?: Intent(app, MainActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    ) as MainActivity

    private fun swipeRow(title: String, left: Boolean) {
        val y = actionBounds(title).centerY().toFloat()
        val width = app.resources.displayMetrics.widthPixels
        val down = SystemClock.uptimeMillis()
        for (i in 0..15) {
            val type = when (i) {
                0 -> MotionEvent.ACTION_DOWN
                15 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val fraction = .22f + .56f * i / 15f
            val x = width * if (left) 1f - fraction else fraction
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), type, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { check(runner.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
            if (i != 15) SystemClock.sleep(16)
        }
    }

    private fun checkImmediateEdit(title: String) {
        swipeRow(title, left = true)
        val release = SystemClock.uptimeMillis()
        var sheetVisible = false
        while (!sheetVisible && SystemClock.uptimeMillis() - release < 3000) {
            runner.runOnMainSync {
                sheetVisible = WindowInspector.getGlobalWindowViews().any {
                    (it.findViewTreeOnBackPressedDispatcherOwner() as? ComponentDialog)?.isShowing == true
                }
            }
            if (!sheetVisible) SystemClock.sleep(16)
        }
        val elapsed = SystemClock.uptimeMillis() - release
        runner.sendStatus(0, Bundle().apply { putLong("edit_sheet_ms", elapsed) })
        assertTrue("Expected the editor before the return spring settles, took $elapsed ms", sheetVisible && elapsed < 700)
        awaitLabel("Edit item")
        click("Cancel")
        awaitLabel("Complete $title")
    }

    @Test
    fun archiveSelectionKeepsItsHeaderPositionAndConfirmsCountedDeletion() {
        PortalSyncEnvironment.configureTestEnvironment(dbName) { error("Offline Archive fixture") }
        resetEnv()
        val account = PortalAccountStore(app).configure("1MS24ZZ201", LocalDate.of(2003, 7, 15))
        val profile = Profile("portal-${account.id}-4", "Sample Student", 4)
        val course = Course(courseKey(profile.id, "GEN101"), profile.id, "GEN101", "Sample", CourseType.OTHER)
        val repo = DashboardModel.sharedRepository(app)
        val titles = listOf("Read notes", "Review quiz", "Check timetable")
        runBlocking {
            repo.savePortalBatch(AcademicBatch(profile, listOf(CourseSnapshot(course))), System.currentTimeMillis())
            titles.forEachIndexed { index, title ->
                repo.savePlan(profile.id, PlanItem(profile.id, "archive-$index", PlanKind.STUDY,
                    title, "2026-12-15", completed = true))
            }
        }
        var activity = launchMain()
        fun selectFirst() {
            val item = awaitNode(titles.first()) { it.text?.contains(titles.first()) == true }
            val row = generateSequence(item) { it.parent }.first { it.isLongClickable }
            assertTrue(row.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
            awaitLabel("1 selected")
        }
        try {
            awaitLabel(app.expectedHomeGreeting())
            click("Planner")
            click("Archive")
            awaitLabel("Back to Planner")
            runner.uiAutomation.waitForIdle(400, 5000)
            val back = actionBounds("Back to Planner")
            fun checkGap(button: Rect) {
                val firstTop = titles.minOf { title ->
                    val text = awaitNode(title) { it.text?.contains(title) == true }
                    val row = generateSequence(text) { it.parent }.first { it.isLongClickable }
                    Rect().also(row::getBoundsInScreen).top
                }
                val gap = (firstTop - button.bottom) / app.resources.displayMetrics.density
                assertTrue("Archive gap was $gap dp", gap in 15f..17f)
            }
            checkGap(back)
            selectFirst()
            activity = recreateDashboard(activity)
            awaitLabel("1 selected")
            val done = actionBounds("Done")
            assertEquals(back.left, done.left)
            assertEquals(back.top, done.top)
            assertTrue(done.width() >= back.width())
            checkGap(done)
            click("Done")
            awaitLabel("Back to Planner")
            titles.forEach { awaitLabelContaining(it) }

            selectFirst()
            runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            awaitLabel("Back to Planner")
            selectFirst()
            click("Delete (1)")
            awaitLabel("Delete 1 completed to-do?")
            click("Cancel")
            awaitLabel("1 selected")
            click("Select all")
            awaitLabel("3 selected")
            assertNoLabel("Clear")
            click("Delete (3)")
            awaitLabel("Delete 3 completed to-dos?")
            click("Cancel")
            awaitLabel("3 selected")
            click("Delete (3)")
            click("Delete")
            awaitLabel("No archived items")
            awaitLabel("Back to Planner")
            assertTrue(runBlocking { repo.plans(profile.id).first().isEmpty() })
            runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            awaitLabel("Your agenda is clear")
        } finally {
            lateinit var modelJob: Job
            runner.runOnMainSync {
                modelJob = ViewModelProvider(activity)[DashboardModel::class.java].viewModelScope.coroutineContext.job
                activity.finish()
            }
            runBlocking { withTimeout(15_000) { modelJob.cancelAndJoin() } }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    // Observe transformed bounds on the visible header. The live announcement alone
    // would also pass if the animation still ran on the old inline button.
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun assertArchiveFeedback(activity: MainActivity, complete: () -> Unit) {
        val decor = activity.window.decorView
        fun root(view: android.view.View): ViewRootForTest? {
            if (view is ViewRootForTest) return view
            if (view is android.view.ViewGroup) for (index in 0 until view.childCount) {
                root(view.getChildAt(index))?.let { return it }
            }
            return null
        }
        fun glow(node: SemanticsNode): SemanticsNode? {
            if (node.config.getOrNull(SemanticsProperties.TestTag) == "header_archive_glow") return node
            return node.children.firstNotNullOfOrNull(::glow)
        }
        var peak = 0f
        val listener = ViewTreeObserver.OnPreDrawListener {
            val tree = root(decor)?.semanticsOwner?.unmergedRootSemanticsNode
            val width = tree?.let(::glow)?.boundsInRoot?.width ?: 0f
            peak = maxOf(peak, width / app.resources.displayMetrics.density)
            true
        }
        runner.runOnMainSync { decor.viewTreeObserver.addOnPreDrawListener(listener) }
        try {
            complete()
            awaitLabel("Archive, item archived")
            SystemClock.sleep(500)
        } finally {
            runner.runOnMainSync { decor.viewTreeObserver.removeOnPreDrawListener(listener) }
        }
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            check(peak > 44f) { "42 dp Archive glow did not expand. Peak was $peak dp" }
        } else check(peak == 0f)
    }

    @Test
    fun emptyPlannerGuideYieldsToFirstTaskAndReturnsAfterCompletionOrDeletion() {
        val clock = Clock.fixed(ZonedDateTime.of(2026, 12, 15, 9, 0, 0, 0, zone).toInstant(), zone)
        PortalSyncEnvironment.configureTestEnvironment(dbName, clock) { error("Offline Planner fixture") }
        resetEnv()
        val account = PortalAccountStore(app).configure("1MS24ZZ201", LocalDate.of(2003, 7, 15))
        val profile = Profile("portal-${account.id}-4", "Sample Student", 4)
        val course = Course(courseKey(profile.id, "GEN101"), profile.id, "GEN101", "Sample", CourseType.THEORY)
        val repo = DashboardModel.sharedRepository(app)
        runBlocking { repo.savePortalBatch(AcademicBatch(profile, listOf(CourseSnapshot(course))), clock.millis()) }

        fun bounds(label: String): Rect {
            val node = awaitNode(label) { it.text?.toString() == label }
            return Rect().also(node::getBoundsInScreen)
        }
        fun addTask(title: String) {
            click("Add To-do")
            awaitLabel("New item")
            setEditableField(0, title)
            click("Save")
            awaitLabel("Complete $title")
            assertNoLabel("Your first to-do")
            assertNoLabel("Your agenda is clear")
        }
        val activity = launchMain()
        try {
            awaitLabel(app.expectedHomeGreeting())
            click("Planner")
            val agendaTitle = bounds("Your agenda is clear")
            val guide = awaitNode("example card") { it.text?.toString() == "Your first to-do" }
            assertTrue(generateSequence(guide) { it.parent }.none { it.isClickable || it.isCheckable })
            val left = bounds("swipe left to edit")
            val right = bounds("swipe right to finish")
            assertTrue("Swipe hints overlap", left.right <= right.left)
            assertFalse("Add hint overlaps its button", Rect.intersects(bounds("start here"), actionBounds("Add To-do")))

            click("Week")
            assertEquals(agendaTitle.top, bounds("Nothing scheduled this week").top)
            click("To-do")
            click("Archive")
            runner.uiAutomation.waitForIdle(350, 5000)
            assertEquals(agendaTitle.top, bounds("No archived items").top)
            click("Back to Planner")
            assertEquals(0, (runBlocking { HomeWidgetManager.resolveTodoSnapshot(app) } as TodoWidgetSnapshot.Todo).openCount)

            addTask("First task")
            assertArchiveFeedback(activity) { click("Complete First task") }
            awaitLabel("Your first to-do")
            click("Archive")
            awaitLabel("Unarchive First task")
            click("Back to Planner")

            addTask("Swipe task")
            runner.uiAutomation.waitForIdle(350, 5000)
            assertArchiveFeedback(activity) { swipeRow("Swipe task", left = false) }
            awaitLabel("Your first to-do")

            addTask("Delete this task")
            click("Delete this task")
            click("Delete item")
            awaitLabel("Delete to-do?")
            click("Delete")
            awaitLabel("Your first to-do")
            awaitLabel("Your agenda is clear")
            assertEquals(0, (runBlocking { HomeWidgetManager.resolveTodoSnapshot(app) } as TodoWidgetSnapshot.Todo).openCount)
            assertEquals(setOf("First task", "Swipe task"), runBlocking { repo.plans(profile.id).first().map { it.title }.toSet() })

            val more = List(24) { PlanItem(profile.id, "extra-$it", PlanKind.STUDY, "Read chapter $it", "2026-12-15") }
            runBlocking { DashboardModel.sharedDatabase(app).academicDao().upsertPlans(more) }
            awaitLabel("Complete Read chapter 18")
            runner.uiAutomation.waitForIdle(500, 5000)
            assertArchiveFeedback(activity) { click("Complete Read chapter 18") }
            awaitLabel("Archive")
            val visible = findNodes { it.isVisibleToUser && it.text?.toString()?.startsWith("Read chapter ") == true }
                .first { Rect().also(it::getBoundsInScreen).centerY() in
                    app.resources.displayMetrics.heightPixels / 3..app.resources.displayMetrics.heightPixels * 2 / 3 }
            assertArchiveFeedback(activity) { swipeRow(visible.text.toString(), left = false) }
        } finally {
            runner.runOnMainSync { if (!activity.isFinishing) activity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun pendingRowsCommitWhenLeavingPlannerAndStoppingActivity() {
        val clock = Clock.fixed(ZonedDateTime.of(2026, 12, 15, 9, 0, 0, 0, zone).toInstant(), zone)
        PortalSyncEnvironment.configureTestEnvironment(dbName, clock) { error("Offline fixture") }
        resetEnv()
        val account = PortalAccountStore(app).configure("1MS24ZZ201", LocalDate.of(2003, 7, 15))
        val profile = Profile("portal-${account.id}-4", "Sample Student", 4)
        val course = Course(courseKey(profile.id, "GEN101"), profile.id, "GEN101", "Sample", CourseType.THEORY)
        val repo = DashboardModel.sharedRepository(app)
        val titles = listOf("Read notes", "Study graphs", "Review quiz")
        runBlocking {
            repo.savePortalBatch(AcademicBatch(profile, listOf(CourseSnapshot(course))), clock.millis())
            titles.forEachIndexed { i, title ->
                repo.savePlan(profile.id, PlanItem(profile.id, "sample-$i", PlanKind.STUDY, title, "2026-12-15"))
            }
        }
        fun awaitCompletion(expected: Boolean) = runBlocking {
            withTimeout(8000) {
                repo.plans(profile.id).first { rows -> rows.size == titles.size && rows.all { it.completed == expected } }
            }
        }
        // Resolve all actions before the first tap so polling cannot wait out the row spring.
        fun action(label: String): AccessibilityNodeInfo {
            val node = awaitNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
            return generateSequence(node) { it.parent }.first { it.isClickable }
        }
        fun tap(node: AccessibilityNodeInfo) {
            assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        val activity = launchMain()
        try {
            awaitLabel(app.expectedHomeGreeting())
            click("Planner")
            val checks = titles.map { action("Complete $it") }
            val home = action("Home")
            tap(checks.first())
            checks.first().performAction(AccessibilityNodeInfo.ACTION_CLICK)
            checks.drop(1).forEach(::tap)
            tap(home)
            awaitLabel(app.expectedHomeGreeting())
            click("Planner")
            click("Archive")
            awaitCompletion(true)
            assertEquals(0, (runBlocking { HomeWidgetManager.resolveTodoSnapshot(app) } as TodoWidgetSnapshot.Todo).openCount)
            titles.forEach { awaitLabel("Unarchive $it") }

            val restore = titles.map { action("Unarchive $it") }
            val leave = action("Home")
            restore.forEach(::tap)
            tap(leave)
            awaitLabel(app.expectedHomeGreeting())
            click("Planner")
            awaitCompletion(false)
            assertEquals(titles.size, (runBlocking { HomeWidgetManager.resolveTodoSnapshot(app) } as TodoWidgetSnapshot.Todo).openCount)
            assertNoLabel("Moved back to To-do")
            titles.forEach { awaitLabel("Complete $it") }

            runner.uiAutomation.waitForIdle(500, 5000)
            repeat(5) {
                checkImmediateEdit(titles.first())
                val startReenable = SystemClock.uptimeMillis()
                val deadline = startReenable + 1500
                val label = "Complete ${titles.first()}"
                while (!action(label).isEnabled && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50)
                val reenableMs = SystemClock.uptimeMillis() - startReenable
                runner.sendStatus(0, Bundle().apply { putLong("edit_reenable_ms", reenableMs) })
                assertTrue("Task still disabled after cancelling the editor", action(label).isEnabled)
            }
            runner.uiAutomation.waitForIdle(500, 5000)
            // Finish during a swipe animation, then check Room after the Activity is gone.
            val swipeStart = SystemClock.uptimeMillis()
            swipeRow(titles.first(), left = false)
            runner.runOnMainSync { activity.finish() }
            runBlocking {
                withTimeout(8000) {
                    repo.plans(profile.id).first { rows -> rows.filter { it.completed }.map { it.id } == listOf("sample-0") }
                }
            }
            val swipeCommitMs = SystemClock.uptimeMillis() - swipeStart
            runner.sendStatus(0, Bundle().apply { putLong("final_swipe_commit_ms", swipeCommitMs) })
        } finally {
            runner.runOnMainSync { if (!activity.isFinishing) activity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun reminderOptInDenialSettingsRecoveryHierarchyAndLargeFontAccessibilityInLightAndDark() {
        val clock = Clock.fixed(ZonedDateTime.of(2026, 12, 15, 9, 0, 0, 0, zone).toInstant(), zone)
        PortalSyncEnvironment.configureTestEnvironment(dbName, clock) {
            error("Offline Phase 6 UI test must not launch portal sync")
        }
        resetEnv()
        PlannerReminderManager.statusOverride = SystemNotificationStatus(
            permissionGranted = true,
            appNotificationsEnabled = true,
            channelEnabled = true,
        )

        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ201", LocalDate.of(2003, 7, 15))
        val profileId = "portal-${account.id}-4"
        val profile = Profile(profileId, "Mira Example", 4)
        val course = Course(courseKey(profileId, "CS301"), profileId, "CS301", "Operating Systems", CourseType.THEORY)
        val repo = DashboardModel.sharedRepository(app)
        runBlocking {
            repo.savePortalBatch(AcademicBatch(profile, listOf(CourseSnapshot(course))), clock.millis())
        }

        val activity = launchMain()
        lateinit var model: DashboardModel
        try {
            runner.runOnMainSync {
                activity.setContent {
                    val baseDensity = LocalDensity.current
                    model = viewModel()
                    CompositionLocalProvider(
                        LocalDensity provides Density(baseDensity.density, fontScale = 1.6f),
                    ) {
                        Dashboard(model = model, systemBars = {})
                    }
                }
            }

            awaitLabel(app.expectedHomeGreeting())
            click("Planner")
            awaitLabel(app.getString(R.string.planner_title))

            // Add an untimed item and verify concise all-day in-app guidance + accessible touch targets at 1.6x font.
            click("Add To-do")
            awaitLabel("New item")
            awaitLabel(app.getString(R.string.planner_editor_untimed_note))
            setEditableField(0, "Read notes")
            click("Save")
            awaitLabel("To-do")
            runner.uiAutomation.waitForIdle(350, 5000)

            // Compact hierarchy: the reminder bell sits beside Archive at the top,
            // not as a settings card below the agenda.
            assertEquals("To-do notifications", app.getString(R.string.planner_reminders_title))
            val itemNode = awaitNode("agenda item") { !it.isEditable && it.text?.toString() == "Read notes" }
            val archiveNode = awaitNode("archive") { it.contentDescription?.toString() == "Archive" }
            val archiveBounds = Rect().also(archiveNode::getBoundsInScreen)
            val switchNode = awaitReminderSwitch("planner reminder bell")
            assertFalse(switchNode.isChecked)
            assertEquals(
                app.getString(R.string.planner_reminders_state_off),
                switchNode.stateDescription?.toString(),
            )
            val itemBounds = Rect().also(itemNode::getBoundsInScreen)
            val addBounds = actionBounds("Add To-do")
            val switchBounds = Rect().also(switchNode::getBoundsInScreen)
            val density = app.resources.displayMetrics.density
            assertTrue("Agenda items must follow the top bell toggle", itemBounds.top > switchBounds.top)
            assertTrue(
                "Reminder bell must align with Archive",
                abs(switchBounds.centerY() - archiveBounds.centerY()) <= (16f * density).toInt(),
            )
            assertTrue("Add item must float below the header", addBounds.top > switchBounds.bottom)
            val minTouchPx = (48f * density).toInt() - 2
            assertTrue("Agenda add target too small", minOf(addBounds.width(), addBounds.height()) >= minTouchPx)
            assertTrue("Bell touch target width < 48dp: ${switchBounds.width()} < $minTouchPx", switchBounds.width() >= minTouchPx)
            assertTrue("Bell touch target height < 48dp: ${switchBounds.height()} < $minTouchPx", switchBounds.height() >= minTouchPx)
            assertNoLabelContaining("Untimed stay in-app")
            assertNoLabelContaining("Lock screen shows a private summary only.")

            // Opt in from the bell -> checked switch semantics and on state description.
            assertTrue(
                "Bell must expose an enabled switch action",
                awaitReminderSwitch("toggle bell") { it.isEnabled && it.isClickable }
                    .performAction(AccessibilityNodeInfo.ACTION_CLICK),
            )
            val enabledBell = awaitReminderSwitch("planner reminder bell on") { it.isChecked }
            assertEquals(
                app.getString(R.string.planner_reminders_state_on),
                enabledBell.stateDescription?.toString(),
            )

            // Saving a timed item schedules the next reminder and updates the bell's accessible state.
            runner.runOnMainSync {
                model.changePlan(
                    PlanItem(profileId, "timed-ui-1", PlanKind.EXAM, "Timed Quiz", "2026-12-15", 660),
                    delete = false,
                    done = {},
                )
            }
            awaitLabel("Timed Quiz")
            awaitReminderSwitch("scheduled reminder in bell state") {
                it.isChecked && it.stateDescription?.toString()?.contains("Today 11:00") == true
            }

            // Dark mode at 1.6x font + planner settings recovery stays compact and actionable.
            runner.runOnMainSync { model.chooseAppearance(Appearance.DARK) }
            PlannerReminderManager.statusOverride = SystemNotificationStatus(
                permissionGranted = true,
                appNotificationsEnabled = false,
                channelEnabled = true,
            )
            runner.runOnMainSync { model.refreshReminderState() }
            awaitLabelContaining(app.getString(R.string.planner_reminders_settings_guidance))
            awaitLabel(app.getString(R.string.planner_reminders_open_settings))
            val pausedBell = awaitReminderSwitch("paused reminder bell") { it.isChecked }
            assertEquals(
                app.getString(R.string.planner_reminders_state_paused),
                pausedBell.stateDescription?.toString(),
            )

            // Turning off from the planner recovery clears guidance and shows the off glyph state.
            click(app.getString(R.string.planner_reminders_turn_off))
            val offBell = awaitReminderSwitch("planner reminder bell off") { !it.isChecked }
            assertEquals(
                app.getString(R.string.planner_reminders_state_off),
                offBell.stateDescription?.toString(),
            )
            assertNoLabel(app.getString(R.string.planner_reminders_open_settings))
            assertNoLabelContaining(app.getString(R.string.planner_reminders_settings_guidance))

            // Restore system notifications and re-enable from the bell before checking Profile sync.
            PlannerReminderManager.statusOverride = SystemNotificationStatus(
                permissionGranted = true,
                appNotificationsEnabled = true,
                channelEnabled = true,
            )
            runner.runOnMainSync { model.refreshReminderState() }
            awaitReminderSwitch("planner reminder bell off before re-enable") { !it.isChecked }
            assertTrue(
                "Bell must expose an enabled switch action",
                awaitReminderSwitch("toggle bell") { it.isEnabled && it.isClickable }
                    .performAction(AccessibilityNodeInfo.ACTION_CLICK),
            )
            awaitReminderSwitch("planner reminder bell rescheduled") {
                it.isChecked && it.stateDescription?.toString()?.contains("Today 11:00") == true
            }

            fun selectorTop(): Int {
                val node = awaitNode("Week selector") { it.text?.toString() == "Week" }
                return Rect().also(node::getBoundsInScreen).top
            }
            val agendaTop = selectorTop()
            click("Week")
            val addClass = actionBounds("Add class")
            assertEquals("Switching views must keep the selector in place", agendaTop, selectorTop())
            assertTrue("Add class must float below the header", addClass.top > switchBounds.bottom)
            assertTrue("Week add target too small", minOf(addClass.width(), addClass.height()) >= minTouchPx)
            assertNoLabel("Add To-do")

            // Verify synced toggle state inside Profile -> Settings with title-only subtext-free row.
            click("Profile")
            click(app.getString(R.string.profile_settings_title))
            val profileSwitch = awaitReminderSwitch("profile reminder switch")
            assertTrue(profileSwitch.isChecked)
            assertNoLabelContaining("On for timed items")
            assertNoLabelContaining("Untimed stay in-app")
            assertNoLabelContaining("Lock screen shows a private summary only.")
            assertNoLabelContaining("Today 11:00")

            // Simulate system notifications disabled in Android Settings -> shows recovery actions cleanly.
            PlannerReminderManager.statusOverride = SystemNotificationStatus(
                permissionGranted = true,
                appNotificationsEnabled = false,
                channelEnabled = true,
            )
            runner.runOnMainSync { model.refreshReminderState() }
            awaitLabelContaining(app.getString(R.string.planner_reminders_settings_guidance))
            awaitLabel(app.getString(R.string.planner_reminders_open_settings))
            assertNoLabelContaining("Paused · Notifications blocked")

            // Turning off clears paused guidance cleanly.
            click(app.getString(R.string.planner_reminders_turn_off))
            awaitReminderSwitch("profile reminder switch off") { !it.isChecked }
            assertNoLabel(app.getString(R.string.planner_reminders_open_settings))
            assertNoLabelContaining(app.getString(R.string.planner_reminders_settings_guidance))

            // Simulate denied runtime permission -> shows denied hint and Dismiss clears it.
            PlannerReminderManager.statusOverride = SystemNotificationStatus(
                permissionGranted = false,
                appNotificationsEnabled = false,
                channelEnabled = true,
            )
            runner.runOnMainSync { model.onNotificationPermissionResult(false) }
            awaitLabelContaining(app.getString(R.string.planner_reminders_denied_guidance))
            awaitLabel(app.getString(R.string.planner_reminders_open_settings))
            assertNoLabelContaining("Permission denied · Allow notifications")
            click(app.getString(R.string.planner_reminders_dismiss))
            awaitReminderSwitch("profile reminder switch after dismiss") { !it.isChecked }
            assertNoLabelContaining(app.getString(R.string.planner_reminders_denied_guidance))
            assertNoLabel(app.getString(R.string.planner_reminders_open_settings))
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun notificationTapRoutesSafelyAcrossOpenCompletedDeletedForeignAndSignedOutStates() {
        val clock = Clock.fixed(ZonedDateTime.of(2026, 12, 15, 9, 0, 0, 0, zone).toInstant(), zone)
        PortalSyncEnvironment.configureTestEnvironment(dbName, clock) {
            error("Notification tap test must not launch portal sync")
        }
        resetEnv()

        val store = PortalAccountStore(app)
        val accountA = store.configure("1MS24ZZ301", LocalDate.of(2003, 5, 5))
        val profileA = Profile("portal-${accountA.id}-4", "Mira Example", 4)
        val accountB = store.configure("1MS24ZZ302", LocalDate.of(2003, 6, 6))
        val profileB = Profile("portal-${accountB.id}-4", "Foreign Student", 4)
        // Leave Account A signed in.
        store.configure("1MS24ZZ301", LocalDate.of(2003, 5, 5))

        val repo = DashboardModel.sharedRepository(app)
        runBlocking {
            repo.savePortalBatch(
                AcademicBatch(
                    profileA,
                    listOf(CourseSnapshot(Course(courseKey(profileA.id, "CS301"), profileA.id, "CS301", "OS", CourseType.THEORY))),
                ),
                clock.millis(),
            )
            repo.savePortalBatch(
                AcademicBatch(
                    profileB,
                    listOf(CourseSnapshot(Course(courseKey(profileB.id, "CS401"), profileB.id, "CS401", "AI", CourseType.THEORY))),
                ),
                clock.millis(),
            )
            repo.savePlan(
                profileA.id,
                PlanItem(profileA.id, "open-1", PlanKind.EXAM, "OS Viva", "2026-12-15", 600),
            )
            repo.savePlan(
                profileA.id,
                PlanItem(profileA.id, "done-1", PlanKind.DEADLINE, "Submitted Report", "2026-12-15", 540, completed = true),
            )
            repo.savePlan(
                profileB.id,
                PlanItem(profileB.id, "foreign-1", PlanKind.EXAM, "Foreign Secret Exam", "2026-12-15", 600),
            )
        }

        // 1. Cold launch from notification tap for matching open item opens Planner Agenda.
        var activity = launchMain(
            Intent(app, MainActivity::class.java).apply {
                action = PlannerReminderIntents.ACTION_OPEN_PLANNER_REMINDER
                putExtra(PlannerReminderIntents.EXTRA_PLANNER_PROFILE_ID, profileA.id)
                putExtra(PlannerReminderIntents.EXTRA_PLANNER_ITEM_ID, "open-1")
            },
        )
        try {
            awaitLabel(app.getString(R.string.planner_title))
            awaitLabel("OS Viva")

            // 2. Warm onNewIntent tap from Home for completed item opens Planner Done tab.
            click("Home")
            awaitLabel(app.expectedHomeGreeting())
            runner.runOnMainSync {
                runner.callActivityOnNewIntent(activity,
                    Intent(app, MainActivity::class.java).apply {
                        action = PlannerReminderIntents.ACTION_OPEN_PLANNER_REMINDER
                        putExtra(PlannerReminderIntents.EXTRA_PLANNER_PROFILE_ID, profileA.id)
                        putExtra(PlannerReminderIntents.EXTRA_PLANNER_ITEM_ID, "done-1")
                    },
                )
            }
            awaitLabel("Submitted Report")

            // 3. Deleted item notification tap settles cleanly on Planner without errors.
            click("Home")
            awaitLabel(app.expectedHomeGreeting())
            runner.runOnMainSync {
                runner.callActivityOnNewIntent(activity,
                    Intent(app, MainActivity::class.java).apply {
                        action = PlannerReminderIntents.ACTION_OPEN_PLANNER_REMINDER
                        putExtra(PlannerReminderIntents.EXTRA_PLANNER_PROFILE_ID, profileA.id)
                        putExtra(PlannerReminderIntents.EXTRA_PLANNER_ITEM_ID, "deleted-999")
                    },
                )
            }
            awaitLabel(app.getString(R.string.planner_title))
            awaitLabel("OS Viva")

            // 4. Foreign account notification tap is ignored and never exposes Foreign Secret Exam.
            click("Home")
            awaitLabel(app.expectedHomeGreeting())
            runner.runOnMainSync {
                runner.callActivityOnNewIntent(activity,
                    Intent(app, MainActivity::class.java).apply {
                        action = PlannerReminderIntents.ACTION_OPEN_PLANNER_REMINDER
                        putExtra(PlannerReminderIntents.EXTRA_PLANNER_PROFILE_ID, profileB.id)
                        putExtra(PlannerReminderIntents.EXTRA_PLANNER_ITEM_ID, "foreign-1")
                    },
                )
            }
            awaitLabel(app.expectedHomeGreeting())
            assertNoLabel("Foreign Secret Exam")

            // 5. Signed-out cold launch from leftover notification stays on onboarding.
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            DashboardModel.closeSharedDatabase()
            activity = launchMain(
                Intent(app, MainActivity::class.java).apply {
                    action = PlannerReminderIntents.ACTION_OPEN_PLANNER_REMINDER
                    putExtra(PlannerReminderIntents.EXTRA_PLANNER_PROFILE_ID, profileA.id)
                    putExtra(PlannerReminderIntents.EXTRA_PLANNER_ITEM_ID, "open-1")
                },
            )
            awaitLabel(app.getString(R.string.onboarding_fresh_title))
            assertNoLabel("OS Viva")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun largeAgendaOpensWithAllTasksIntact() {
        val clock = Clock.fixed(ZonedDateTime.of(2026, 12, 15, 9, 0, 0, 0, zone).toInstant(), zone)
        PortalSyncEnvironment.configureTestEnvironment(dbName, clock) { error("Offline only") }
        resetEnv()
        val account = PortalAccountStore(app).configure("1MS24ZZ201", LocalDate.of(2003, 7, 15))
        val profile = Profile("portal-${account.id}-4", "Sample Student", 4)
        val course = Course(courseKey(profile.id, "GEN101"), profile.id, "GEN101", "Sample", CourseType.THEORY)
        val repo = DashboardModel.sharedRepository(app)
        val n = 501
        val plans = List(n) { i -> PlanItem(profile.id, "sample-$i", PlanKind.STUDY, "Review %04d ".format(i) + "long title ".repeat(6).trim(), "2026-12-15") }
        runBlocking {
            repo.savePortalBatch(AcademicBatch(profile, listOf(CourseSnapshot(course))), clock.millis())
            DashboardModel.sharedDatabase(app).academicDao().upsertPlans(plans)
        }
        val activity = launchMain()
        try {
            awaitLabel(app.expectedHomeGreeting())
            val node = awaitNode("planner tab") { it.text?.toString() == "Planner" }
            val action = generateSequence(node) { it.parent }.first { it.isClickable }
            val metrics = java.util.concurrent.CopyOnWriteArrayList<Long>()
            val handler = android.os.HandlerThread("audit").apply { start() }
            val listener = android.view.Window.OnFrameMetricsAvailableListener { _, m, _ ->
                metrics.add(m.getMetric(android.view.FrameMetrics.TOTAL_DURATION) / 1000000)
            }
            activity.window.addOnFrameMetricsAvailableListener(listener, android.os.Handler(handler.looper))
            val start = SystemClock.uptimeMillis()
            try {
                check(action.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                // Observe the first viewport without issuing accessibility scroll commands
                // while Home is still handing off to Planner.
                val label = "Complete " + plans.first().title
                var visible = false
                while (!visible && SystemClock.uptimeMillis() - start < 6000) {
                    if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                    visible = findNodes { it.isVisibleToUser && it.contentDescription?.toString() == label }.isNotEmpty()
                    if (!visible) SystemClock.sleep(50)
                }
                assertTrue("First task missing from initial Planner viewport", visible)
                runner.sendStatus(0, Bundle().apply { putLong("planner_visible_ms", SystemClock.uptimeMillis() - start) })
                SystemClock.sleep(850)
            } finally {
                activity.window.removeOnFrameMetricsAvailableListener(listener)
                handler.quitSafely()
            }
            runner.sendStatus(0, Bundle().apply {
                putLong("planner_max_ms", metrics.maxOrNull() ?: -1)
            })
            assertTrue("Planner blocked for at least a second: ${metrics.maxOrNull()} ms", metrics.isNotEmpty() && metrics.all { it < 1000 })
            assertEquals(n, runBlocking { repo.plans(profile.id).first().size })
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
