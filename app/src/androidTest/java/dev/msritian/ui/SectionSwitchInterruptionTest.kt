package dev.msritian.ui

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.activity.compose.setContent
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SectionSwitchInterruptionTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val context = runner.targetContext

    private fun launchHost(): MainActivity = runner.startActivitySync(
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    ) as MainActivity

    private fun allNodes(): List<AccessibilityNodeInfo> {
        if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        val roots = buildList {
            runner.uiAutomation.rootInActiveWindow?.let(::add)
            runner.uiAutomation.windows.mapNotNullTo(this) { it.root }
        }.distinctBy { it.windowId }
        val pending = ArrayDeque(roots)
        return buildList {
            while (pending.isNotEmpty()) {
                val node = pending.removeFirst()
                repeat(node.childCount) { node.getChild(it)?.let(pending::addLast) }
                if (node.packageName == context.packageName) add(node)
            }
        }
    }

    private fun awaitNode(label: String, timeoutMs: Long = 10_000): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val match = allNodes().firstOrNull {
                it.text?.toString() == label || it.contentDescription?.toString() == label
            }
            if (match?.isVisibleToUser == true) return match
            SystemClock.sleep(50)
        }
        error("Missing visible accessible node: $label")
    }

    private fun click(label: String) {
        val node = awaitNode(label)
        val target = generateSequence(node) { it.parent }.first { it.isClickable }
        check(target.performAction(AccessibilityAction.ACTION_CLICK.id)) { "Failed to click $label" }
    }

    private fun isLabelSelected(label: String): Boolean {
        val node = awaitNode(label)
        return generateSequence(node) { it.parent }.any { it.isSelected }
    }

    private fun awaitCondition(description: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(25)
        }
        error("Timed out waiting for: $description")
    }

    private fun readOnMain(block: () -> Int): Int {
        var value = 0
        runner.runOnMainSync { value = block() }
        return value
    }

    @Test
    fun plannerSharedScrollUserInputDoesNotDropSwitchAndResetsWhenIdle() {
        val host = launchHost()
        val plannerViews = PlannerView.entries.filterNot { it == PlannerView.ARCHIVE }
        val activeView = AtomicReference(PlannerView.AGENDA)
        lateinit var scroll: ScrollState
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        try {
            runner.runOnMainSync {
                host.setContent {
                    DashboardTheme(false) {
                        var view by remember { mutableStateOf(PlannerView.AGENDA) }
                        activeView.set(view)
                        val plannerScroll = rememberScrollState()
                        scroll = plannerScroll
                        val navScope = rememberCoroutineScope()
                        scope = navScope
                        val reset = remember(navScope, plannerScroll) { SectionScrollReset(navScope) }
                        DisposableEffect(reset) { onDispose { reset.cancel() } }

                        Column(
                            Modifier.fillMaxSize().padding(top = 64.dp, start = 20.dp, end = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SegmentedControl(
                                items = plannerViews,
                                selected = view,
                                onSelect = { next ->
                                    switchSection(
                                        current = view,
                                        next = next,
                                        update = {
                                            view = it
                                            activeView.set(it)
                                        },
                                        resetScroll = reset,
                                        shouldReset = { from, to ->
                                            from != PlannerView.ARCHIVE && to != PlannerView.ARCHIVE
                                        },
                                        scrollToTop = { plannerScroll.scrollTo(0) },
                                    )
                                },
                                label = { it.label },
                            )
                            Column(
                                Modifier.weight(1f).fillMaxWidth().verticalScroll(plannerScroll),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                repeat(40) { index ->
                                    Text("${view.label} synthetic item $index")
                                }
                            }
                        }
                    }
                }
            }

            awaitNode(PlannerView.AGENDA.label)
            awaitCondition("planner scroll maxValue > 0") { readOnMain { scroll.maxValue } > 0 }
            runner.runOnMainSync {
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    scroll.scrollTo(300)
                }
            }
            awaitCondition("planner scroll offset > 0") { readOnMain { scroll.value } > 0 }

            val userInputHeld = CompletableDeferred<Unit>()
            val lockAcquired = CompletableDeferred<Unit>()
            runner.runOnMainSync {
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    scroll.scroll(MutatePriority.UserInput) {
                        lockAcquired.complete(Unit)
                        userInputHeld.await()
                    }
                }
            }
            runBlocking { withTimeout(3_000) { lockAcquired.await() } }

            // Under UserInput lock, scrollTo(0) throws CancellationException but view switch must succeed.
            click(PlannerView.WEEK.label)
            awaitCondition("Week selected under UserInput") {
                activeView.get() == PlannerView.WEEK && isLabelSelected(PlannerView.WEEK.label)
            }

            // Rapid back-to-original while UserInput is still held must also succeed.
            click(PlannerView.AGENDA.label)
            awaitCondition("Agenda re-selected under UserInput") {
                activeView.get() == PlannerView.AGENDA && isLabelSelected(PlannerView.AGENDA.label)
            }

            userInputHeld.complete(Unit)
            runner.waitForIdleSync()

            // Once idle, switching again must preserve reset-to-top policy.
            runner.runOnMainSync {
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    scroll.scrollTo(250)
                }
            }
            awaitCondition("planner scroll offset re-seeded") { readOnMain { scroll.value } > 0 }
            click(PlannerView.WEEK.label)
            awaitCondition("Week selected and scrolled to top") {
                activeView.get() == PlannerView.WEEK && readOnMain { scroll.value } == 0
            }
        } finally {
            runner.runOnMainSync { host.finish() }
            runner.waitForIdleSync()
        }
    }

    @Test
    fun academicsRapidBackToOriginalPreservesLatestSectionAndResetsTop() {
        val host = launchHost()
        val activeSection = AtomicReference(AcademicsSection.COURSES)
        lateinit var scrolls: Map<AcademicsSection, ScrollState>
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        try {
            runner.runOnMainSync {
                host.setContent {
                    DashboardTheme(false) {
                        var section by remember { mutableStateOf(AcademicsSection.COURSES) }
                        activeSection.set(section)
                        val sectionScrolls = AcademicsSection.entries.associateWith { item ->
                            key(item) { rememberScrollState() }
                        }
                        scrolls = sectionScrolls
                        val navScope = rememberCoroutineScope()
                        scope = navScope
                        val reset = remember(navScope, sectionScrolls) { SectionScrollReset(navScope) }
                        DisposableEffect(reset) { onDispose { reset.cancel() } }

                        Column(
                            Modifier.fillMaxSize().padding(top = 64.dp, start = 20.dp, end = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SegmentedControl(
                                items = AcademicsSection.entries,
                                selected = section,
                                onSelect = { next ->
                                    switchSection(
                                        current = section,
                                        next = next,
                                        update = {
                                            section = it
                                            activeSection.set(it)
                                        },
                                        resetScroll = reset,
                                        scrollToTop = { sectionScrolls.getValue(next).scrollTo(0) },
                                    )
                                },
                                label = { it.label },
                            )
                            Column(
                                Modifier.weight(1f).fillMaxWidth()
                                    .verticalScroll(sectionScrolls.getValue(section)),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                repeat(40) { index ->
                                    Text("${section.label} synthetic row $index")
                                }
                            }
                        }
                    }
                }
            }

            awaitNode(AcademicsSection.COURSES.label)
            awaitCondition("Courses scroll maxValue > 0") {
                readOnMain { scrolls.getValue(AcademicsSection.COURSES).maxValue } > 0
            }
            runner.runOnMainSync {
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    scrolls.getValue(AcademicsSection.COURSES).scrollTo(300)
                }
            }
            awaitCondition("Courses scroll offset > 0") {
                readOnMain { scrolls.getValue(AcademicsSection.COURSES).value } > 0
            }

            // Hold Marks' ScrollState mutex during cancellation cleanup to reproduce suspended scrollTo(0).
            val holdMarks = CompletableDeferred<Unit>()
            val marksStarted = CompletableDeferred<Unit>()
            val releaseMarksCleanup = CompletableDeferred<Unit>()
            runner.runOnMainSync {
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    scrolls.getValue(AcademicsSection.MARKS).scroll(MutatePriority.Default) {
                        marksStarted.complete(Unit)
                        try {
                            holdMarks.await()
                        } finally {
                            withContext(NonCancellable) {
                                releaseMarksCleanup.await()
                            }
                        }
                    }
                }
            }
            runBlocking { withTimeout(3_000) { marksStarted.await() } }

            click(AcademicsSection.MARKS.label)
            awaitCondition("Marks selected while scroll mutex unwinds") {
                activeSection.get() == AcademicsSection.MARKS && isLabelSelected(AcademicsSection.MARKS.label)
            }

            // Rapidly return to Attendance before Marks' cleanup releases.
            click(AcademicsSection.COURSES.label)
            awaitCondition("Attendance selected back while Marks cleanup held") {
                activeSection.get() == AcademicsSection.COURSES && isLabelSelected(AcademicsSection.COURSES.label)
            }

            releaseMarksCleanup.complete(Unit)
            holdMarks.complete(Unit)
            runner.waitForIdleSync()

            assertEquals(AcademicsSection.COURSES, activeSection.get())
            assertTrue(isLabelSelected(AcademicsSection.COURSES.label))
            awaitCondition("Courses reset to top") {
                readOnMain { scrolls.getValue(AcademicsSection.COURSES).value } == 0
            }
        } finally {
            runner.runOnMainSync { host.finish() }
            runner.waitForIdleSync()
        }
    }

    @Test
    fun settingsOpenSurvivesUserInputContentionAndResetsWhenIdle() {
        val host = launchHost()
        val isOpen = AtomicBoolean(false)
        lateinit var settingsScroll: ScrollState
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        try {
            runner.runOnMainSync {
                host.setContent {
                    DashboardTheme(false) {
                        var settingsOpen by remember { mutableStateOf(false) }
                        isOpen.set(settingsOpen)
                        val scroll = rememberScrollState()
                        settingsScroll = scroll
                        val navScope = rememberCoroutineScope()
                        scope = navScope
                        val reset = remember(navScope, scroll) { SectionScrollReset(navScope) }
                        DisposableEffect(reset) { onDispose { reset.cancel() } }

                        Column(
                            Modifier.fillMaxSize().padding(top = 64.dp, start = 20.dp, end = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (!settingsOpen) {
                                PrimaryButton(onClick = {
                                    switchSection(
                                        current = settingsOpen,
                                        next = true,
                                        update = {
                                            settingsOpen = it
                                            isOpen.set(it)
                                        },
                                        resetScroll = reset,
                                        scrollToTop = { scroll.scrollTo(0) },
                                    )
                                }) {
                                    Text("Open Settings")
                                }
                            } else {
                                SecondaryButton(onClick = {
                                    settingsOpen = false
                                    isOpen.set(false)
                                }) {
                                    Text("Back to Profile")
                                }
                                Column(
                                    Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    repeat(40) { index ->
                                        Text("Settings synthetic row $index")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            click("Open Settings")
            awaitNode("Back to Profile")
            awaitCondition("settings scroll maxValue > 0") { readOnMain { settingsScroll.maxValue } > 0 }
            runner.runOnMainSync {
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    settingsScroll.scrollTo(280)
                }
            }
            awaitCondition("settings scroll offset > 0") { readOnMain { settingsScroll.value } > 0 }
            click("Back to Profile")
            awaitNode("Open Settings")

            val userInputHeld = CompletableDeferred<Unit>()
            val lockAcquired = CompletableDeferred<Unit>()
            runner.runOnMainSync {
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    settingsScroll.scroll(MutatePriority.UserInput) {
                        lockAcquired.complete(Unit)
                        userInputHeld.await()
                    }
                }
            }
            runBlocking { withTimeout(3_000) { lockAcquired.await() } }

            click("Open Settings")
            awaitCondition("Settings opened under UserInput contention") { isOpen.get() }
            awaitNode("Back to Profile")

            click("Back to Profile")
            awaitNode("Open Settings")
            userInputHeld.complete(Unit)
            runner.waitForIdleSync()

            click("Open Settings")
            awaitCondition("Settings reopened and reset to top") {
                isOpen.get() && readOnMain { settingsScroll.value } == 0
            }
        } finally {
            runner.runOnMainSync { host.finish() }
            runner.waitForIdleSync()
        }
    }
}
