package dev.msritian.ui

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.credits.CreditsGpaStore
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.courseKey
import dev.msritian.portal.ExamHistory
import dev.msritian.portal.ExamPeriod
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalRefreshActivity
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.portal.configure
import dev.msritian.reminders.PlannerReminderPrefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt

class PhysicalHeaderTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application

    @Test fun homeHeaderPinsAccessibleSyncAndExpandsInBothThemes() {
        val database = "test-physical-header.db"
        PortalSyncEnvironment.configureTestEnvironment(database) { error("Offline header fixture") }
        val activity = runner.startActivitySync(
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as MainActivity
        try {
            val scroll = ScrollState(0)
            val dark = mutableStateOf(false)
            val renderedColors = AtomicReference<Pair<Color, Color>>()
            val syncClicks = AtomicInteger()
            val greeting = "Hello, Sample"
            val syncLabel = app.getString(R.string.portal_sync_action)
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(dark.value) {
                        val background = MsritianTheme.colors.background
                        val materialSurface = MaterialTheme.colorScheme.surface
                        SideEffect { renderedColors.set(background to materialSurface) }
                        val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                        CollapsingPage(
                            tab = Tab.HOME,
                            scroll = scroll,
                            inset = inset,
                            enabled = true,
                            modifier = Modifier.fillMaxSize().background(background)
                                .padding(top = inset).verticalScroll(scroll)
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    greeting,
                                    Modifier.weight(1f).largeHeaderTitle().semantics { heading() },
                                    color = MsritianTheme.colors.textPrimary,
                                    style = MaterialTheme.typography.headlineLarge,
                                )
                                HeaderActions {
                                    SyncSemesterButton(busy = false, onClick = { syncClicks.incrementAndGet() })
                                }
                            }
                            Canvas(Modifier.fillMaxWidth().height(1800.dp)) {
                                val stripeHeight = 28.dp.toPx()
                                repeat((size.height / stripeHeight).toInt()) { row ->
                                    repeat(3) { column ->
                                        val width = size.width / 3
                                        val colors = listOf(Color(0xFFF25C54), Color(0xFF047CBB), Color(0xFFF6BF35))
                                        drawRect(colors[(row + column) % colors.size],
                                            Offset(column * width, row * stripeHeight), Size(width, stripeHeight))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            listOf(false, true).forEachIndexed { index, useDark ->
                val expectedColors = if (useDark) {
                    Color.Black to Color(0xFF1C1C1E)
                } else {
                    Color(0xFFF2F2F7) to Color.White
                }
                runner.runOnMainSync { dark.value = useDark }
                awaitVisible(greeting) { renderedColors.get() == expectedColors }
                awaitVisible(syncLabel)
                assertTrue(visibleNodes(Tab.HOME.label).isEmpty())
                clickAction(syncLabel)
                runner.waitForIdleSync()
                assertEquals(index * 2 + 1, syncClicks.get())

                val theme = if (useDark) "dark" else "light"
                captureFrame(activity, "home-$theme-expanded")
                scrollTo(activity, pixels(43))
                captureFrame(activity, "home-$theme-partial")

                scrollTo(activity, pixels(150))
                awaitVisible(Tab.HOME.label) { it.isHeading }
                assertTrue(visibleNodes(greeting).isEmpty())
                captureFrame(activity, "home-$theme-collapsed")
                clickAction(syncLabel)
                runner.waitForIdleSync()
                assertEquals(index * 2 + 2, syncClicks.get())

                scrollTo(activity, 0)
                awaitVisible(greeting) { it.isHeading }
                awaitVisible(syncLabel)
                assertTrue(visibleNodes(Tab.HOME.label).isEmpty())
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(database)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun dashboardHeadersPinWorkingActionsInBothThemes() {
        val database = "test-physical-dashboard-header.db"
        val clock = Clock.fixed(Instant.parse("2026-06-14T21:30:00Z"), ZoneId.of("Asia/Kolkata"))
        PortalSyncEnvironment.configureTestEnvironment(database, clock) { error("Offline header fixture") }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            val account = store.configure("HEADERFIXTURE", LocalDate.of(2000, 1, 1))
            val profileId = "portal-${account.id}-4"
            val savedAt = clock.millis() - TimeUnit.MINUTES.toMillis(10)
            val courses = List(8) { index ->
                val code = "SYN${101 + index}"
                CourseSnapshot(Course(
                    id = courseKey(profileId, code), profileId = profileId, code = code,
                    name = "Sample subject ${index + 1}", type = CourseType.THEORY,
                    present = 12 + index, absent = 8 - index, conducted = 20,
                    reportedPercent = 60.0 + 5 * index, finalCie = 36.0 + index, maxCie = 50.0,
                    savedAt = savedAt,
                ))
            }
            runBlocking {
                val repository = DashboardModel.sharedRepository(app)
                repository.savePortalBatch(AcademicBatch(Profile(profileId, "Sample Learner", 4), courses), savedAt)
                DashboardModel.selectActiveProfile(app, profileId)
                List(16) { index ->
                    PlanItem(
                        profileId, "sample-task-$index", PlanKind.entries[index % 4], "Sample plan ${index + 1}",
                        LocalDate.now(clock).plusDays(index.toLong() / 2).toString(),
                    )
                }.forEach { repository.savePlan(profileId, it) }
            }
            // Reveal enough synthetic history to give Profile a scroll range on tall displays.
            CreditsGpaStore.saveExamHistory(app, profileId, ExamHistory(8.0, List(16) { index ->
                ExamPeriod(if (index % 2 == 0) "Odd Dec ${2014 + index / 2}" else "Even Jun ${2015 + index / 2}", 8.0, 8.0)
            }, savedAt))
            val screen = runner.startActivitySync(Intent(app, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
            activity = screen
            val model = ViewModelProvider(screen)[DashboardModel::class.java]
            awaitVisible("Sample") { it.isHeading }
            val reminderLabel = app.getString(R.string.planner_reminders_title)
            val settingsLabel = app.getString(R.string.profile_settings_title)
            val syncLabel = app.getString(R.string.portal_sync_action)
            val reminderKey = PlannerReminderPrefs.enabledForAccount(account.id)

            for (appearance in listOf(Appearance.LIGHT, Appearance.DARK)) {
                runner.runOnMainSync { model.chooseAppearance(appearance) }
                runBlocking { withTimeout(5000) { model.state.first { it.appearance == appearance } } }
                val theme = appearance.name.lowercase()

                selectTab(Tab.ACADEMICS)
                checkDashboardHeader(screen, Tab.ACADEMICS, theme, listOf(syncLabel)) {
                    val monitor = runner.addMonitor(PortalRefreshActivity::class.java.name,
                        Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
                    try {
                        clickAction(syncLabel)
                        eventually("Academics Sync dispatch") { monitor.hits == 1 }
                        eventually("Academics refresh cancellation") { model.refresh.value == null }
                    } finally {
                        runner.removeMonitor(monitor)
                    }
                }

                selectTab(Tab.PLANNER)
                checkDashboardHeader(screen, Tab.PLANNER, theme, listOf("Archive", reminderLabel)) {
                    runBlocking { PortalSyncEnvironment.preferences(app).edit { it[reminderKey] = true } }
                    eventually("reminders enabled") { model.state.value.plannerReminders.optedIn }
                    runner.uiAutomation.waitForIdle(350, 3000)
                    clickAction(reminderLabel)
                    eventually("reminders disabled") { !model.state.value.plannerReminders.optedIn }
                    clickAction("Archive")
                    awaitVisible("Archive") { it.isHeading }
                    // The incoming page exposes its heading before the Back hit target settles.
                    runner.uiAutomation.waitForIdle(400, 3000)
                    // Back is fixture navigation. Exercise the actual header controls by touch.
                    val back = generateSequence(awaitVisible("Back")) { it.parent }
                        .first { it.isEnabled && it.isClickable }
                    check(back.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    awaitVisible(Tab.PLANNER.label) { it.isHeading }
                }

                selectTab(Tab.PROFILE)
                runner.runOnMainSync {
                    assertTrue(screen.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
                }
                clickAction("Show GPA records")
                awaitVisible("Overall CGPA")
                checkDashboardHeader(screen, Tab.PROFILE, theme, listOf(settingsLabel)) {
                    clickAction(settingsLabel)
                    awaitVisible(settingsLabel) { it.isHeading }
                    runner.uiAutomation.waitForIdle(400, 3000)
                    runner.runOnMainSync {
                        assertTrue(screen.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
                    }
                    clickAction("Back to Profile")
                    awaitVisible(Tab.PROFILE.label) { it.isHeading }
                }
                selectTab(Tab.HOME)
                awaitVisible("Sample") { it.isHeading }
            }
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            CreditsGpaStore.clearForTests(app)
            store.forget()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(database)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun dashboardDockSamplesScrollingContentInBothThemes() {
        assumeTrue(Build.VERSION.SDK_INT >= 33)
        val database = "test-dashboard-dock.db"
        PortalSyncEnvironment.configureTestEnvironment(database) { error("Offline dock fixture") }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            val account = store.configure("DOCKFIXTURE", LocalDate.of(2000, 1, 1))
            val profileId = "portal-${account.id}-4"
            val courses = List(20) { index ->
                val code = "SYN${201 + index}"
                CourseSnapshot(Course(
                    courseKey(profileId, code), profileId, code, "Synthetic subject ${index + 1}", CourseType.THEORY,
                    present = 12, absent = 8, conducted = 20, finalCie = (20 + index).toDouble(), maxCie = 50.0,
                ))
            }
            runBlocking {
                DashboardModel.sharedRepository(app).savePortalBatch(
                    AcademicBatch(Profile(profileId, "Sample Learner", 4, branch = "EIE"), courses),
                    System.currentTimeMillis(),
                )
                DashboardModel.selectActiveProfile(app, profileId)
            }
            val screen = runner.startActivitySync(Intent(app, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
            activity = screen
            val model = ViewModelProvider(screen)[DashboardModel::class.java]
            selectTab(Tab.ACADEMICS)
            clickAction("Marks")

            for (appearance in listOf(Appearance.LIGHT, Appearance.DARK)) {
                runner.runOnMainSync { model.chooseAppearance(appearance) }
                runBlocking { withTimeout(5000) { model.state.first { it.appearance == appearance } } }
                scrollTo(screen, 0)
                val title = awaitVisible(app.getString(R.string.phase11_card_title))
                val card = generateSequence(title) { it.parent }.first { it.isClickable }
                val cardArea = bounds(card).apply { inset(-pixels(12), -pixels(12)) }
                val theme = appearance.name.lowercase()
                captureFrame(screen, "credits-card-$theme", cardArea)
                clickAction(app.getString(R.string.phase11_card_title))
                awaitVisible("Back to marks")
                clickAction("Back to marks")
                awaitVisible(app.getString(R.string.credits_gpa_entry_subtitle))

                val profileTab = generateSequence(awaitVisible(Tab.PROFILE.label)) { it.parent }.first { it.isClickable }
                val slot = bounds(profileTab)
                // Sample the inactive tab interior above its icon, away from the dock rim.
                val area = Rect(slot.left + pixels(12), slot.top + pixels(1),
                    slot.right - pixels(12), slot.top + pixels(6))
                val initial = dockPixels(area)
                val sawContent = listOf(61, 117, 181, 237).any { offset ->
                    scrollTo(screen, pixels(offset))
                    val current = dockPixels(area)
                    initial.indices.count { pixel ->
                        listOf(0, 8, 16).any { channel ->
                            abs((initial[pixel] shr channel and 255) - (current[pixel] shr channel and 255)) > 8
                        }
                    } > initial.size / 12
                }
                assertTrue("The dock should sample changing page content in $theme", sawContent)
                captureFrame(screen, "dashboard-dock-$theme", Rect(cardArea.left, slot.top - pixels(4),
                    cardArea.right, slot.bottom + pixels(4)))

                scrollTo(screen, Int.MAX_VALUE)
                runner.uiAutomation.waitForIdle(400, 5000)
                val lastTitle = courses.last().course.name
                val lastRow = generateSequence(awaitVisible(lastTitle)) { it.parent }.first { it.isClickable }
                assertTrue("The final course should clear the dock", bounds(lastRow).bottom <= slot.top)
                clickAction(lastTitle)
                awaitVisible(lastTitle) { it.isHeading }
                clickAction(AcademicsSection.MARKS.label)
                awaitVisible(lastTitle) { !it.isHeading }
            }
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            store.forget()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(database)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    private fun dockPixels(area: Rect): IntArray {
        runner.uiAutomation.waitForIdle(250, 4000)
        val frame = checkNotNull(runner.uiAutomation.takeScreenshot())
        return try {
            IntArray(area.width() * area.height()).also {
                frame.getPixels(it, 0, area.width(), area.left, area.top, area.width(), area.height())
            }
        } finally {
            frame.recycle()
        }
    }

    private fun checkDashboardHeader(
        activity: MainActivity,
        tab: Tab,
        theme: String,
        actions: List<String>,
        verifyActions: () -> Unit,
    ) {
        val name = "${tab.name.lowercase()}-$theme"
        val heading = awaitVisible(tab.label) { it.isHeading }
        val expandedTitle = bounds(heading)
        val expandedActions = actions.map { bounds(awaitVisible(it)) }
        if (tab != Tab.PROFILE) captureFrame(activity, "$name-expanded")
        verifyActions()

        scrollTo(activity, pixels(41))
        actions.forEach { awaitVisible(it) }
        if (tab != Tab.PROFILE) captureFrame(activity, "$name-partial")
        scrollTo(activity, pixels(160))
        val collapsed = bounds(awaitVisible(tab.label) { it.isHeading })
        assertTrue("${tab.label} title did not become compact", collapsed.height() < expandedTitle.height())
        assertTrue("${tab.label} compact title did not move toward the center", collapsed.centerX() > expandedTitle.centerX())
        actions.zip(expandedActions).forEach { (label, expanded) ->
            assertTrue("$label did not pin above its expanded position", bounds(awaitVisible(label)).top < expanded.top)
        }
        if (tab != Tab.PROFILE) captureFrame(activity, "$name-collapsed")
        verifyActions()

        scrollTo(activity, 0)
        assertEquals(expandedTitle, bounds(awaitVisible(tab.label) { it.isHeading }))
    }

    private fun selectTab(tab: Tab) {
        clickAction(tab.label) { !it.isHeading }
    }

    private fun clickAction(label: String, predicate: (AccessibilityNodeInfo) -> Boolean = { true }) {
        // Compose can expose the icon description below its clickable button.
        val action = generateSequence(awaitVisible(label, predicate)) { it.parent }
            .first { it.isVisibleToUser && it.isEnabled && it.isClickable }
        val hit = bounds(action)
        val start = SystemClock.uptimeMillis()
        MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, hit.exactCenterX(), hit.exactCenterY(), 0).also {
            try { runner.sendPointerSync(it) } finally { it.recycle() }
        }
        MotionEvent.obtain(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, hit.exactCenterX(), hit.exactCenterY(), 0).also {
            try { runner.sendPointerSync(it) } finally { it.recycle() }
        }
    }

    private fun bounds(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)

    @OptIn(ExperimentalComposeUiApi::class)
    private fun scrollTo(activity: MainActivity, pixels: Int) {
        fun composeRoot(view: View): ViewRootForTest? {
            if (view is ViewRootForTest) return view
            if (view is ViewGroup) repeat(view.childCount) { index ->
                composeRoot(view.getChildAt(index))?.let { return it }
            }
            return null
        }

        fun SemanticsNode.scrollables(): Sequence<SemanticsNode> = sequence {
            if (config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null) yield(this@scrollables)
            children.forEach { yieldAll(it.scrollables()) }
        }

        fun positionBy(move: Boolean): Pair<Float, Float>? {
            var position: Pair<Float, Float>? = null
            runner.runOnMainSync {
                val root = composeRoot(activity.window.decorView)?.semanticsOwner?.unmergedRootSemanticsNode
                val page = root?.scrollables()?.maxByOrNull {
                    it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
                } ?: return@runOnMainSync
                val range = page.config[SemanticsProperties.VerticalScrollAxisRange]
                val current = range.value()
                val target = pixels.toFloat().coerceAtMost(range.maxValue())
                if (pixels != Int.MAX_VALUE && pixels > 0 && target < pixels / 2f) return@runOnMainSync
                position = current to target
                if (move && abs(current - target) > 1f) {
                    check(page.config[SemanticsActions.ScrollBy].action!!.invoke(0f, target - current))
                }
            }
            return position
        }

        eventually("scrollable dashboard viewport") { positionBy(move = true) != null }
        eventually("dashboard scroll to $pixels px") {
            positionBy(move = false)?.let { (actual, target) -> abs(actual - target) <= 1f } == true
        }
    }

    private fun captureFrame(activity: MainActivity, name: String, crop: Rect? = null) {
        if (InstrumentationRegistry.getArguments().getString("frames") != "true") return
        runner.waitForIdleSync()
        val bitmap = AtomicReference<Bitmap>()
        val status = AtomicInteger(-1)
        val ready = CountDownLatch(1)
        runner.runOnMainSync {
            val window = activity.window
            check(window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
            val decor = window.decorView
            val insets = decor.rootWindowInsets.getInsetsIgnoringVisibility(
                android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout(),
            )
            val area = crop ?: Rect(insets.left, insets.top, decor.width - insets.right,
                minOf(insets.top + pixels(260), decor.height - insets.bottom))
            val output = Bitmap.createBitmap(area.width(), area.height(), Bitmap.Config.ARGB_8888)
            bitmap.set(output)
            PixelCopy.request(window, area, output, { result ->
                status.set(result)
                ready.countDown()
            }, Handler(Looper.getMainLooper()))
        }
        val output = bitmap.get()
        try {
            assertTrue("PixelCopy timed out for $name", ready.await(5, TimeUnit.SECONDS))
            assertEquals("PixelCopy result for $name", PixelCopy.SUCCESS, status.get())
            val directory = app.cacheDir.resolve("physical-header-frames")
            check(directory.isDirectory || directory.mkdirs())
            directory.resolve("$name.png").outputStream().use {
                check(output.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            output.recycle()
        }
    }

    private fun pixels(dp: Int) = (dp * app.resources.displayMetrics.density).roundToInt()

    private fun eventually(description: String, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 5_000L
        do {
            if (predicate()) return
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Timed out waiting for $description")
    }

    private fun awaitVisible(
        label: String,
        predicate: (AccessibilityNodeInfo) -> Boolean = { true },
    ): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 5_000L
        do {
            visibleNodes(label).filter(predicate).singleOrNull()?.let { return it }
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        val matches = visibleNodes(label).count(predicate)
        val archive = visibleNodes("Archive").count { it.isHeading }
        throw AssertionError("Expected one visible header node with label $label, found $matches, archive headings $archive")
    }

    private fun visibleNodes(label: String): List<AccessibilityNodeInfo> {
        val automation = runner.uiAutomation
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        val root = automation.rootInActiveWindow ?: return emptyList()
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        val result = mutableListOf<AccessibilityNodeInfo>()
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            repeat(node.childCount) { node.getChild(it)?.let(queue::add) }
            if (node.packageName == app.packageName && node.isVisibleToUser &&
                (node.text?.toString() == label || node.contentDescription?.toString() == label)
            ) {
                result += node
            }
        }
        return result
    }
}
