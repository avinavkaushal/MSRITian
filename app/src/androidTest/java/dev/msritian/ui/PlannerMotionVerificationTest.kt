package dev.msritian.ui

import android.animation.ValueAnimator
import android.app.Application
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.portal.PortalSyncEnvironment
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@RunWith(AndroidJUnit4::class)
class PlannerMotionVerificationTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application
    private val dbName = "test-planner-motion.db"
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 15)
    private val clock = Clock.fixed(ZonedDateTime.of(2026, 12, 15, 9, 0, 0, 0, zone).toInstant(), zone)

    private fun launchHost(): MainActivity {
        PortalSyncEnvironment.configureTestEnvironment(dbName, clock) { error("Offline motion fixture") }
        return runner.startActivitySync(
            Intent(app, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        ) as MainActivity
    }

    private fun cleanup(activity: MainActivity) {
        runner.runOnMainSync { if (!activity.isFinishing) activity.finish() }
        runner.waitForIdleSync()
        DashboardModel.closeSharedDatabase()
        app.deleteDatabase(dbName)
        runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        PortalSyncEnvironment.clearTestEnvironment()
    }

    private fun findNodes(predicate: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
        val root = runner.uiAutomation.rootInActiveWindow ?: return emptyList()
        val result = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
            if (node.packageName == app.packageName && predicate(node)) result += node
        }
        return result
    }

    private fun awaitNode(
        description: String,
        timeoutMs: Long = 10_000L,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
            findNodes { it.isVisibleToUser && predicate(it) }.firstOrNull()?.let { return it }
            SystemClock.sleep(50)
        }
        fail("Timed out waiting for synthetic UI: $description")
        error("Unreachable")
    }

    private fun awaitBounds(label: String): Rect {
        val node = awaitNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
        return Rect().also(node::getBoundsInScreen)
    }

    private fun injectHorizontalDrag(
        startX: Float,
        endX: Float,
        y: Float,
        steps: Int,
        stepDelayMs: Long,
        holdBeforeUpMs: Long = 0L,
        release: Boolean = true,
    ): Long {
        val downTime = SystemClock.uptimeMillis()
        fun send(type: Int, x: Float) {
            val ev = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), type, x, y, 0)
            ev.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                check(runner.uiAutomation.injectInputEvent(ev, true))
            } finally {
                ev.recycle()
            }
        }
        send(MotionEvent.ACTION_DOWN, startX)
        for (i in 1..steps) {
            SystemClock.sleep(stepDelayMs)
            val x = startX + (endX - startX) * (i.toFloat() / steps)
            send(MotionEvent.ACTION_MOVE, x)
        }
        if (holdBeforeUpMs > 0) SystemClock.sleep(holdBeforeUpMs)
        val releaseTime = SystemClock.uptimeMillis()
        if (release) send(MotionEvent.ACTION_UP, endX)
        return releaseTime
    }

    private fun reportMetric(key: String, value: Long) {
        runner.sendStatus(0, Bundle().apply { putLong(key, value) })
    }

    @Test fun swipeablePlanResetAndEditStayInteractiveAndCatchable() {
        val activity = launchHost()
        val openCount = AtomicInteger(0)
        val toggleCount = AtomicInteger(0)
        val rowTitle = "Review synthetic notes"
        try {
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(dark = false) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            SwipeablePlan(
                                enabled = true,
                                onToggle = { toggleCount.incrementAndGet() },
                                onOpen = { openCount.incrementAndGet() },
                            ) { transition ->
                                GroupedCard(
                                    onClick = { openCount.incrementAndGet() },
                                    enabled = transition.enabled,
                                ) {
                                    AgendaCardRow(checkbox = {
                                        Box(
                                            Modifier.fillMaxSize().clip(CircleShape)
                                                .semantics { contentDescription = "Complete $rowTitle" }
                                                .toggleable(transition.checked, enabled = transition.enabled, role = Role.Checkbox) {
                                                    transition.complete()
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) { PlanRing(transition) }
                                    }) {
                                        Text(rowTitle, Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val bounds = awaitBounds(rowTitle)
            val density = app.resources.displayMetrics.density
            val y = bounds.centerY().toFloat()
            val startX = bounds.centerX().toFloat()

            // Partial right swipe held before release so velocity is zero -> RESET spring.
            injectHorizontalDrag(startX, startX + 52f * density, y, steps = 6, stepDelayMs = 12L, holdBeforeUpMs = 80L)
            val checkNode = awaitNode("checkbox during reset") {
                it.contentDescription?.toString() == "Complete $rowTitle"
            }
            val clickableCheck = generateSequence(checkNode) { it.parent }.first { it.isCheckable }
            assertTrue("Checkbox must stay enabled during RESET spring", clickableCheck.isEnabled)
            assertEquals(0, toggleCount.get())

            // Full left swipe triggers EDIT immediately, and row stays enabled + catchable mid-return.
            val widthPx = app.resources.displayMetrics.widthPixels.toFloat()
            injectHorizontalDrag(widthPx * 0.78f, widthPx * 0.22f, y, steps = 8, stepDelayMs = 10L)
            val deadline = SystemClock.uptimeMillis() + 500L
            while (openCount.get() == 0 && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(10)
            assertEquals("EDIT swipe must invoke onOpen once", 1, openCount.get())

            // Immediately catch mid-return spring and reverse right to COMPLETE.
            injectHorizontalDrag(widthPx * 0.22f, widthPx * 0.85f, y, steps = 8, stepDelayMs = 10L)
            val commitDeadline = SystemClock.uptimeMillis() + 2000L
            while (toggleCount.get() == 0 && SystemClock.uptimeMillis() < commitDeadline) SystemClock.sleep(16)
            assertEquals("Catch-and-reverse swipe must commit exactly once", 1, toggleCount.get())
            assertEquals("onOpen must not fire again on reverse swipe", 1, openCount.get())
        } finally {
            cleanup(activity)
        }
    }

    @Test fun swipeablePlanFastFlickCommitsWhileTinyFlickResets() {
        val activity = launchHost()
        val toggleCount = AtomicInteger(0)
        val commitAt = AtomicLong(0L)
        val rowTitle = "Synthetic flick task"
        try {
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(dark = false) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            SwipeablePlan(
                                enabled = true,
                                onToggle = {
                                    commitAt.compareAndSet(0L, SystemClock.uptimeMillis())
                                    toggleCount.incrementAndGet()
                                },
                                onOpen = {},
                            ) { _ ->
                                GroupedCard {
                                    Text(rowTitle, Modifier.fillMaxWidth().padding(16.dp))
                                }
                            }
                        }
                    }
                }
            }
            val bounds = awaitBounds(rowTitle)
            val density = app.resources.displayMetrics.density
            val y = bounds.centerY().toFloat()
            val startX = bounds.left + 32f * density

            // Use fixed event times so synchronous emulator IPC cannot slow the gesture.
            fun flick(distanceDp: Int): Long {
                var released = 0L
                runner.runOnMainSync {
                    released = SystemClock.uptimeMillis()
                    val down = released - 33L
                    val origin = IntArray(2)
                    activity.window.decorView.getLocationOnScreen(origin)
                    fun dispatch(action: Int, time: Long, fraction: Float) {
                        val event = MotionEvent.obtain(down, time, action,
                            startX - origin[0] + distanceDp * density * fraction, y - origin[1], 0)
                        event.source = InputDevice.SOURCE_TOUCHSCREEN
                        try {
                            check(activity.dispatchTouchEvent(event))
                        } finally {
                            event.recycle()
                        }
                    }
                    dispatch(MotionEvent.ACTION_DOWN, down, 0f)
                    for (step in 1..4) dispatch(MotionEvent.ACTION_MOVE, down + step * 8L, step / 4f)
                    dispatch(MotionEvent.ACTION_UP, released, 1f)
                }
                return released
            }
            flick(20)
            SystemClock.sleep(650)
            assertEquals("Tiny flick must not commit", 0, toggleCount.get())
            val release = flick(56)
            val deadline = SystemClock.uptimeMillis() + 2000L
            while (toggleCount.get() == 0 && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(10)
            assertEquals("Intentional fast flick must commit once", 1, toggleCount.get())
            reportMetric("flick_release_to_commit_ms", commitAt.get() - release)
            reportMetric("animators_enabled", if (ValueAnimator.areAnimatorsEnabled()) 1L else 0L)
        } finally {
            cleanup(activity)
        }
    }

    @Test fun swipeablePlanCheckboxCommitsOnceAcrossStopDisposalAndRollback() {
        val activity = launchHost()
        val lifecycleOwner = object : LifecycleOwner {
            val registry = LifecycleRegistry(this)
            override val lifecycle: Lifecycle = registry
        }
        val showRow = mutableStateOf(true)
        val disposed = CountDownLatch(1)
        val toggleCount = AtomicInteger(0)
        val commitAt = AtomicLong(0L)
        val rowTitle = "Synthetic check task"
        try {
            runner.runOnMainSync {
                lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
                activity.setContent {
                    CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                        DashboardTheme(dark = false) {
                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                if (showRow.value) {
                                    DisposableEffect(Unit) { onDispose { disposed.countDown() } }
                                    SwipeablePlan(
                                        enabled = true,
                                        onToggle = {
                                            commitAt.compareAndSet(0L, SystemClock.uptimeMillis())
                                            toggleCount.incrementAndGet()
                                        },
                                        onOpen = {},
                                    ) { transition ->
                                        GroupedCard(onClick = {}, enabled = transition.enabled) {
                                            AgendaCardRow(checkbox = {
                                                Box(
                                                    Modifier.fillMaxSize().clip(CircleShape)
                                                        .semantics { contentDescription = "Complete $rowTitle" }
                                                        .toggleable(transition.checked, enabled = transition.enabled, role = Role.Checkbox) {
                                                            transition.complete()
                                                        },
                                                    contentAlignment = Alignment.Center,
                                                ) { PlanRing(transition) }
                                            }) {
                                                Text(rowTitle, Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // 1. Button tap sets checked immediately while committing, blocks double tap, commits once, and rolls back if row stays.
            val check = awaitNode("checkbox") { it.contentDescription?.toString() == "Complete $rowTitle" }
            val clickable = generateSequence(check) { it.parent }.first { it.isCheckable }
            val tapAt = SystemClock.uptimeMillis()
            assertTrue(clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            val checkedDeadline = SystemClock.uptimeMillis() + 300L
            var sawChecked = false
            while (!sawChecked && SystemClock.uptimeMillis() < checkedDeadline) {
                if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                val current = findNodes { it.contentDescription?.toString() == "Complete $rowTitle" }
                    .firstOrNull()?.let { n -> generateSequence(n) { it.parent }.firstOrNull { it.isCheckable } }
                sawChecked = current?.isChecked == true
                if (!sawChecked) SystemClock.sleep(16)
            }
            val commitDeadline = SystemClock.uptimeMillis() + 2000L
            while (toggleCount.get() == 0 && SystemClock.uptimeMillis() < commitDeadline) SystemClock.sleep(16)
            assertEquals("Double-tap must commit once", 1, toggleCount.get())
            reportMetric("button_tap_to_commit_ms", commitAt.get() - tapAt)
            if (ValueAnimator.areAnimatorsEnabled()) {
                assertTrue("Checkbox should expose checked state while exiting", sawChecked)
            }

            // Wait for rollback when row remains mounted (simulating failed DB write).
            val rollbackDeadline = SystemClock.uptimeMillis() + 2500L
            var restored = false
            while (!restored && SystemClock.uptimeMillis() < rollbackDeadline) {
                if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
                val current = findNodes { it.isVisibleToUser && it.contentDescription?.toString() == "Complete $rowTitle" }
                    .firstOrNull()?.let { n -> generateSequence(n) { it.parent }.firstOrNull { it.isCheckable } }
                restored = current != null && current.isEnabled && !current.isChecked
                if (!restored) SystemClock.sleep(40)
            }
            assertTrue("Row must roll back to enabled & unchecked when not removed", restored)

            // 2. Retry after rollback, then dispose mid-exit animation -> commits exactly once more.
            val retryCheck = awaitNode("retry checkbox") { it.contentDescription?.toString() == "Complete $rowTitle" }
            val retryClickable = generateSequence(retryCheck) { it.parent }.first { it.isCheckable }
            assertTrue(retryClickable.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            SystemClock.sleep(50)
            runner.runOnMainSync { showRow.value = false }
            assertTrue("Row never disposed", disposed.await(2, TimeUnit.SECONDS))
            runner.waitForIdleSync()
            assertEquals("Disposing mid-exit must commit retry exactly once", 2, toggleCount.get())

            // 3. Remount, tap, then trigger ON_STOP immediately -> commits once and does not double-commit on ON_START.
            // Dispatch through LifecycleRegistry because Instrumentation.callActivityOnStop bypasses
            // ReportFragment.LifecycleCallbacks.onActivityPreStopped() on API 29+.
            runner.runOnMainSync { showRow.value = true }
            val stopCheck = awaitNode("stop checkbox") { it.contentDescription?.toString() == "Complete $rowTitle" }
            val stopClickable = generateSequence(stopCheck) { it.parent }.first { it.isCheckable }
            assertTrue(stopClickable.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            runner.runOnMainSync {
                lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            }
            runner.waitForIdleSync()
            assertEquals("ON_STOP must flush commit immediately", 3, toggleCount.get())
            runner.runOnMainSync {
                lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
                lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            }
            SystemClock.sleep(600)
            assertEquals("ON_START after ON_STOP must not double-commit", 3, toggleCount.get())
        } finally {
            cleanup(activity)
        }
    }

    @Test fun archiveRowBulkExitDoesNotRecomposePerFrame() {
        val activity = launchHost()
        val recompositions = AtomicInteger(0)
        val item = PlanItem("synth", "arch-1", PlanKind.STUDY, "Archived task", today.toString(), completed = true)
        val selection = ArchiveSelection(listOf(item.id)) {}
        try {
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(dark = false) {
                        Box(Modifier.fillMaxSize().padding(24.dp)) {
                            ArchiveRow(item, selection, busy = false, restore = {}) {
                                SideEffect { recompositions.incrementAndGet() }
                                Text(item.title, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            awaitBounds(item.title)
            SystemClock.sleep(250)
            runner.waitForIdleSync()
            val before = recompositions.get()
            for (step in 1..10) {
                runner.runOnMainSync { selection.exitTime = step * 18f }
                runner.waitForIdleSync()
            }
            val delta = recompositions.get() - before
            reportMetric("archive_row_recompositions_during_exit", delta.toLong())
            assertEquals("ArchiveRow must not recompose while selection.exitTime animates", 0, delta)
        } finally {
            cleanup(activity)
        }
    }

    @Test fun archivePulseSurvivesUnrelatedPlanEmission() {
        val activity = launchHost()
        val controls = PageControls()
        val profile = Profile("synth-4", "Sample Student", 4)
        val taskA = PlanItem(profile.id, "a", PlanKind.STUDY, "Task Alpha", today.toString())
        val taskB = PlanItem(profile.id, "b", PlanKind.STUDY, "Task Beta", today.toString())
        val taskC = PlanItem(profile.id, "c", PlanKind.STUDY, "Task Gamma", today.toString())
        var plansState by mutableStateOf(listOf(taskA, taskB))
        try {
            runner.runOnMainSync {
                activity.setContent {
                    CompositionLocalProvider(LocalPageControls provides controls) {
                        DashboardTheme(dark = false) {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                                val selection = remember { ArchiveSelection(emptyList()) {} }
                                PlannerScreen(
                                    view = PlannerView.AGENDA,
                                    onViewChange = {},
                                    onArchiveBack = {},
                                    addingPlan = false,
                                    onAddHandled = {},
                                    selection = selection,
                                    planSaving = false,
                                    state = DashboardState(profile = profile, plans = plansState, loaded = true),
                                    today = today,
                                    busy = false,
                                    error = null,
                                    onChange = { _, _, _ -> },
                                    clearError = {},
                                    editClass = {},
                                )
                            }
                        }
                    }
                }
            }
            awaitBounds("Task Alpha")
            assertFalse("Announcement must be idle initially", controls.archivedAnnouncement)

            // Transition Task Alpha from open -> archived.
            runner.runOnMainSync { plansState = listOf(taskA.copy(completed = true), taskB) }
            val startDeadline = SystemClock.uptimeMillis() + 1000L
            while (!controls.archivedAnnouncement && SystemClock.uptimeMillis() < startDeadline) SystemClock.sleep(16)
            assertTrue("Archive announcement must activate on completion", controls.archivedAnnouncement)

            // Emit an unrelated edit + new task mid-window.
            SystemClock.sleep(150)
            runner.runOnMainSync {
                plansState = listOf(taskA.copy(completed = true), taskB.copy(title = "Task Beta Updated"), taskC)
            }
            awaitBounds("Task Beta Updated")
            assertTrue("Unrelated state.plans emission must not clear active Archive announcement", controls.archivedAnnouncement)
        } finally {
            cleanup(activity)
        }
    }
}
