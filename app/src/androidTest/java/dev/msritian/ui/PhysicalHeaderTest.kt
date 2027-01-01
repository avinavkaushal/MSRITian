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
import android.view.InputDevice
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.BackEventCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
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
import dev.msritian.data.TimetableEntry
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.courseKey
import dev.msritian.portal.ExamHistory
import dev.msritian.portal.ExamPeriod
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PillStage
import dev.msritian.portal.RefreshHandle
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
                        val layer = rememberGraphicsLayer()
                        val range = with(androidx.compose.ui.platform.LocalDensity.current) { 36.dp.toPx() }
                        Box(Modifier.fillMaxSize().background(background)) {
                            Column(Modifier.fillMaxSize().drawWithContent {
                                layer.record { this@drawWithContent.drawContent() }
                                drawLayer(layer)
                            }.verticalScroll(scroll).padding(top = inset + headerHeight()).padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text(greeting, Modifier.greetingFade(scroll) { 2f * range }.semantics { heading() }, color = MsritianTheme.colors.textPrimary,
                                    style = MaterialTheme.typography.headlineLarge)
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
                            val sync = HeaderAction(HeaderIcon.SYNC, syncLabel, "home_sync_semester_button") {
                                syncClicks.incrementAndGet()
                            }
                            GlassHeader(HeaderPage("Home", null, sync), null, null, layer, inset,
                                fraction = { 0f }, progress = { (scroll.value / range).coerceIn(0f, 1f) },
                                reveal = { (scroll.value / range - 2f).coerceIn(0f, 1f) },
                                cancel = {}, toTop = {})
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
                eventually("expanded sync dispatched once") { syncClicks.get() == index * 2 + 1 }

                val theme = if (useDark) "dark" else "light"
                captureFrame(activity, "home-$theme-expanded")
                scrollTo(activity, pixels(43))
                captureFrame(activity, "home-$theme-partial")

                scrollTo(activity, pixels(150))
                awaitVisible(Tab.HOME.label) { it.isHeading }
                assertTrue(visibleNodes(greeting).isEmpty())
                captureFrame(activity, "home-$theme-collapsed")
                clickAction(syncLabel)
                eventually("pinned sync dispatched once") { syncClicks.get() == index * 2 + 2 }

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
                repository.savePortalBatch(AcademicBatch(Profile(profileId, "Sample Learner", 4, branch = "EIE"), courses), savedAt)
                DashboardModel.selectActiveProfile(app, profileId)
                // Guarantee a scrollable Home even on a tall display. Use the fixture clock's local day.
                courses.forEachIndexed { index, snapshot ->
                    val start = 480 + 60 * index
                    repository.saveTimetableEntry(profileId, TimetableEntry(
                        "header-class-$index", profileId, snapshot.course.id,
                        LocalDate.now(clock).dayOfWeek.value, start, start + 50,
                    ))
                }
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

                if (InstrumentationRegistry.getArguments().getString("frameRuns") == "true") {
                    if (appearance == Appearance.LIGHT) continue
                    fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(
                        runner.uiAutomation.executeShellCommand(command)
                    ).bufferedReader().use { it.readText() }
                    fun measure(name: String, action: () -> Unit) {
                        SystemClock.sleep(900)
                        repeat(6) { i ->
                            shell("dumpsys gfxinfo ${app.packageName} reset")
                            action()
                            SystemClock.sleep(500)
                            val stats = shell("dumpsys gfxinfo ${app.packageName} framestats")
                            java.io.File(app.filesDir, "frames-$name-$i").writeText(stats)
                        }
                        java.io.File(app.filesDir, "frames-$name-mem").writeText(shell("dumpsys meminfo ${app.packageName}"))
                    }
                    fun scroll() {
                        shell("input swipe 540 1740 540 620 700")
                        SystemClock.sleep(450)
                        shell("input swipe 540 620 540 1740 700")
                    }
                    measure("home", ::scroll)
                    val handle = RefreshHandle()
                    runner.runOnMainSync {
                        handle.stage = PillStage.FETCHING
                        model.refresh.value = handle
                    }
                    measure("sync") { SystemClock.sleep(2500) }
                    selectTab(Tab.ACADEMICS)
                    measure("active", ::scroll)
                    runner.runOnMainSync { model.refresh.value = null }
                    measure("academics", ::scroll)
                    clickAction("Resources")
                    awaitVisible("Change branch and semester")
                    clickAction("Syllabus")
                    awaitVisible("Back to Resources")
                    val dispatcher = screen.onBackPressedDispatcher
                    measure("back") {
                        fun event(p: Float) = BackEventCompat(400f * p, 400f, p, BackEventCompat.EDGE_LEFT)
                        runner.runOnMainSync { dispatcher.dispatchOnBackStarted(event(0f)) }
                        for (step in 1..24) {
                            runner.runOnMainSync { dispatcher.dispatchOnBackProgressed(event(step / 30f)) }
                            SystemClock.sleep(30)
                        }
                        runner.runOnMainSync { dispatcher.dispatchOnBackCancelled() }
                    }
                    continue
                }
                if (InstrumentationRegistry.getArguments().getString("headerPreview") == "true") {
                    previewHeader(screen, model)
                    continue
                }
                runner.uiAutomation.waitForIdle(400, 5000)
                captureFrame(screen, "dashboard-home-$theme")
                val nameBounds = bounds(awaitVisible("Sample") { it.isHeading })
                val syncBounds = bounds(awaitVisible(syncLabel))
                assertTrue("Greeting should share the sync row", nameBounds.top < syncBounds.bottom)
                assertTrue("Name must clear Sync", !Rect.intersects(nameBounds, syncBounds))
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
                    val back = generateSequence(awaitVisible("Back to Planner")) { it.parent }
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
                assertTrue("Hidden Home heading", visibleNodes("Sample").none { it.isHeading })
                selectTab(Tab.HOME)
                awaitVisible("Sample") { it.isHeading }
                clickAction("Month")
                awaitVisible("Week")
                selectTab(Tab.PROFILE)
                awaitVisible(Tab.PROFILE.label) { it.isHeading }
                selectTab(Tab.HOME)
                awaitVisible("Sample") { it.isHeading }
                awaitVisible("Month")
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
                val title = app.getString(R.string.phase11_card_title)
                awaitVisible(title)
                val (entry, _) = settledCardBounds(screen, "credits_gpa_entry", title)
                val cardArea = Rect(entry).apply { inset(-pixels(12), -pixels(12)) }
                val theme = appearance.name.lowercase()
                captureFrame(screen, "credits-card-$theme", cardArea)
                tapCenter(entry)
                awaitVisible("Back to marks")
                clickAction("Back to marks")
                awaitVisible(app.getString(R.string.credits_gpa_entry_subtitle))

                val homeTab = generateSequence(awaitVisible(Tab.HOME.label)) { it.parent }.first { it.isClickable }
                val slot = bounds(homeTab)
                // Sample behind the moving subject names, inside the inactive Home slot.
                val area = Rect(slot.left + pixels(12), slot.top + pixels(6),
                    slot.right - pixels(12), slot.bottom - pixels(6))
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
                val tag = "marks_card_${courses.last().course.code}"
                // Exercise both the title and the original card centre. Neither tap
                // may fall back to a semantics action or depend on a cached icon rect.
                for (target in listOf("title", "centre")) {
                    awaitVisible("Open $lastTitle")
                    val lastRow = generateSequence(awaitVisible(lastTitle)) { it.parent }
                        .first { it.isVisibleToUser && it.isEnabled && it.isClickable }
                    val row = bounds(lastRow)
                    // Wait for the real scroll and return transition to settle before one physical tap.
                    val (card, titleArea) = settledCardBounds(screen, tag, lastTitle)
                    val hit = if (target == "title") titleArea else card
                    assertTrue("The final course should clear the dock", maxOf(card.bottom, row.bottom) <= slot.top)
                    assertTrue("Tap $hit outside card $card", card.contains(hit.centerX(), hit.centerY()))
                    tapCenter(hit)
                    try {
                        awaitVisible("Back to marks")
                    } catch (failure: AssertionError) {
                        throw AssertionError("Missed $target in $theme, hit=$hit card=$card accessibility=$row dock=$slot", failure)
                    }
                    awaitVisible(lastTitle) { it.isHeading }
                    clickAction("Back to marks")
                    eventually("Marks detail dismissed") { visibleNodes("Back to marks").isEmpty() }
                    awaitVisible(lastTitle) { !it.isHeading }
                }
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

    // Opt-in recording sequence. Exercise real dashboard navigation with a synthetic handle.
    private fun previewHeader(screen: MainActivity, model: DashboardModel) {
        val sync = app.getString(R.string.portal_sync_action)
        val cancel = app.getString(R.string.cancel_floating_sync)
        fun swipe() {
            val display = app.resources.displayMetrics
            val x = display.widthPixels / 2
            val h = display.heightPixels
            runner.uiAutomation.executeShellCommand("input swipe $x ${h * 3 / 4} $x ${h / 4} 850")
                .let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() } }
            SystemClock.sleep(450)
        }
        fun start(): RefreshHandle {
            val handle = RefreshHandle()
            runner.runOnMainSync {
                handle.cancel = { model.refresh.value = null }
                handle.stage = PillStage.SIGNING_IN
                model.refresh.value = handle
            }
            awaitVisible(cancel) { it.isEnabled && it.isClickable }
            SystemClock.sleep(650)
            return handle
        }
        awaitVisible(sync)
        swipe()
        awaitVisible(Tab.HOME.label) { it.isHeading && it.isClickable }
        clickAction(Tab.HOME.label) { it.isHeading }
        awaitVisible("Sample") { it.isHeading }
        eventually("Home pill hidden at rest") { visibleNodes(Tab.HOME.label).none { it.isHeading } }
        val first = start()
        runner.runOnMainSync { first.stage = PillStage.FETCHING }
        selectTab(Tab.ACADEMICS)
        awaitVisible(app.getString(R.string.sync_pill_fetching)) { it.isHeading && it.isClickable && it.liveRegion == View.ACCESSIBILITY_LIVE_REGION_POLITE }
        swipe()
        clickAction(cancel)
        awaitVisible(sync)
        clickAction(Tab.ACADEMICS.label) { it.isHeading }
        awaitVisible("Resources")
        SystemClock.sleep(500)
        clickAction("Resources")
        awaitVisible("Change branch and semester")
        val second = start()
        clickAction("Syllabus")
        awaitVisible("Back to Resources")
        runner.runOnMainSync { second.stage = PillStage.CIE }
        awaitVisible(app.getString(R.string.sync_pill_cie))
        swipe()
        runner.runOnMainSync { second.stage = PillStage.SAVING }
        awaitVisible(cancel) { !it.isEnabled }
        SystemClock.sleep(750)
        runner.runOnMainSync { second.stage = PillStage.UPDATED }
        awaitVisible(app.getString(R.string.sync_pill_updated))
        awaitVisible("Syllabus") { it.isHeading }
        SystemClock.sleep(500)
        clickAction("Syllabus") { it.isHeading }
        SystemClock.sleep(700)
        fun swipeBack(commit: Boolean) {
            val dispatcher = screen.onBackPressedDispatcher
            runner.runOnMainSync {
                dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT))
                dispatcher.dispatchOnBackProgressed(BackEventCompat(140f, 400f, .55f, BackEventCompat.EDGE_LEFT))
            }
            SystemClock.sleep(250)
            runner.runOnMainSync {
                if (commit) dispatcher.onBackPressed() else dispatcher.dispatchOnBackCancelled()
            }
            runner.uiAutomation.waitForIdle(400, 5000)
        }
        fun checkResources() {
            awaitVisible("Change branch and semester")
            awaitVisible(Tab.ACADEMICS.label) { it.isHeading }
            awaitVisible(sync) { it.isEnabled }
            eventually("Syllabus Back removed") { visibleNodes("Back to Resources").isEmpty() }
        }
        if (Build.VERSION.SDK_INT >= 34) {
            swipeBack(commit = false)
            awaitVisible("Syllabus") { it.isHeading }
            awaitVisible("Back to Resources")
            assertTrue(visibleNodes(sync).isEmpty())
        }
        clickAction("Back to Resources")
        checkResources()
        if (Build.VERSION.SDK_INT >= 34) {
            clickAction("Syllabus")
            awaitVisible("Back to Resources")
            runner.uiAutomation.waitForIdle(400, 5000)
            swipeBack(commit = true)
            checkResources()
        }
        clickAction("Favourites")
        awaitVisible("Import PDF")
        val third = start()
        runner.runOnMainSync { third.stage = PillStage.FETCHING }
        clickAction("Back to Resources")
        awaitVisible("Change branch and semester")
        clickAction("Attendance")
        awaitVisible("Attendance by subject")
        selectTab(Tab.PLANNER)
        clickAction("Week")
        awaitVisible(cancel)
        clickAction(cancel)
        awaitVisible(Tab.PLANNER.label) { it.isHeading }
        assertTrue(visibleNodes(app.getString(R.string.planner_reminders_title)).isEmpty())
        clickAction("To-do")
        clickAction("Archive")
        awaitVisible("Back to Planner")
        start()
        clickAction("Back to Planner")
        awaitVisible("Archive")
        selectTab(Tab.PROFILE)
        awaitVisible(cancel)
        clickAction(cancel)
        val settings = app.getString(R.string.profile_settings_title)
        clickAction(settings)
        awaitVisible("Back to Profile")
        start()
        clickAction("Back to Profile")
        awaitVisible(cancel)
        clickAction(cancel)
        awaitVisible(settings)
        selectTab(Tab.HOME)
        awaitVisible("Sample")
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
        // The heading label changes before AnimatedContent finishes resizing the pill.
        fun settledTitle(): Rect {
            var last: Rect? = null
            var since = SystemClock.uptimeMillis()
            eventually("stable $tab heading") {
                val current = visibleNodes(tab.label).singleOrNull { it.isHeading }?.let(::bounds)
                if (current != last) {
                    last = current
                    since = SystemClock.uptimeMillis()
                }
                current != null && SystemClock.uptimeMillis() - since >= 300
            }
            return checkNotNull(last)
        }
        val expandedTitle = settledTitle()
        val expandedActions = actions.map { bounds(awaitVisible(it)) }
        if (tab != Tab.PROFILE) captureFrame(activity, "$name-expanded")
        verifyActions()

        scrollTo(activity, pixels(41))
        actions.forEach { awaitVisible(it) }
        if (tab != Tab.PROFILE) captureFrame(activity, "$name-partial")
        scrollTo(activity, pixels(160))
        val collapsed = bounds(awaitVisible(tab.label) { it.isHeading })
        assertTrue(abs(expandedTitle.centerX() - collapsed.centerX()) <= 1)
        assertTrue(abs(expandedTitle.centerY() - collapsed.centerY()) <= 1)
        actions.zip(expandedActions).forEach { (label, expanded) ->
            assertEquals(expanded, bounds(awaitVisible(label)))
        }
        if (tab != Tab.PROFILE) captureFrame(activity, "$name-collapsed")
        verifyActions()
        clickAction(tab.label) { it.isHeading }
        if (tab == Tab.ACADEMICS) eventually("top of Academics") { visibleNodes("Resources").isNotEmpty() }
        if (tab == Tab.PLANNER) awaitVisible("Week")
        runner.uiAutomation.waitForIdle(400, 5000)
        assertEquals(expandedTitle, settledTitle())
    }

    private fun selectTab(tab: Tab) {
        clickAction(tab.label) { !it.isHeading }
    }

    private fun clickAction(label: String, predicate: (AccessibilityNodeInfo) -> Boolean = { true }) {
        // Compose can expose the icon description below its clickable button.
        awaitVisible(label, predicate)
        // Reacquire after page movement and movable-content reparenting. The old
        // bounds can still be present in the accessibility cache during a slide.
        if (label == "Back to marks") {
            runner.uiAutomation.waitForIdle(400, 5000)
        } else runner.uiAutomation.waitForIdle(180, 1500)
        val hit = bounds(generateSequence(awaitVisible(label, predicate)) { it.parent }
            .first { it.isVisibleToUser && it.isEnabled && it.isClickable })
        tapCenter(hit)
    }

    private fun tapCenter(hit: Rect) {
        val start = SystemClock.uptimeMillis()
        MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, hit.exactCenterX(), hit.exactCenterY(), 0).also {
            it.source = InputDevice.SOURCE_TOUCHSCREEN
            try { runner.sendPointerSync(it) } finally { it.recycle() }
        }
        SystemClock.sleep(60)
        MotionEvent.obtain(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, hit.exactCenterX(), hit.exactCenterY(), 0).also {
            it.source = InputDevice.SOURCE_TOUCHSCREEN
            try { runner.sendPointerSync(it) } finally { it.recycle() }
        }
    }

    private fun bounds(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)

    @OptIn(ExperimentalComposeUiApi::class)
    private fun composeRoot(view: View): ViewRootForTest? {
        if (view is ViewRootForTest) return view
        if (view is ViewGroup) repeat(view.childCount) { index ->
            composeRoot(view.getChildAt(index))?.let { return it }
        }
        return null
    }

    // A title becomes accessible before a slide or a theme change finishes.
    // Require stationary screen coordinates, then send exactly one physical tap.
    private fun settledCardBounds(activity: MainActivity, tag: String, title: String): Pair<Rect, Rect> {
        var geometry = courseBounds(activity, tag, title)
        var since = SystemClock.uptimeMillis()
        eventually("stationary card $tag") {
            val next = courseBounds(activity, tag, title)
            if (next != geometry) {
                geometry = next
                since = SystemClock.uptimeMillis()
            }
            activity.hasWindowFocus() && SystemClock.uptimeMillis() - since >= 250
        }
        return geometry
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun courseBounds(activity: MainActivity, tag: String, title: String): Pair<Rect, Rect> {
        fun SemanticsNode.findNode(matches: (SemanticsNode) -> Boolean): SemanticsNode? =
            if (matches(this)) this else children.firstNotNullOfOrNull { it.findNode(matches) }

        lateinit var result: Pair<Rect, Rect>
        runner.runOnMainSync {
            val root = checkNotNull(composeRoot(activity.window.decorView))
            val card = checkNotNull(root.semanticsOwner.unmergedRootSemanticsNode.findNode {
                it.config.getOrNull(SemanticsProperties.TestTag) == tag
            })
            val text = checkNotNull(card.findNode {
                it.config.getOrNull(SemanticsProperties.Text)?.any { label -> label.text == title } == true
            })
            val origin = IntArray(2)
            root.view.getLocationOnScreen(origin)
            fun SemanticsNode.screenBounds() = with(boundsInRoot) {
                Rect(left.roundToInt(), top.roundToInt(), right.roundToInt(), bottom.roundToInt()).apply {
                    offset(origin[0], origin[1])
                    check(!isEmpty) { "Course target has no visible bounds" }
                }
            }
            result = card.screenBounds() to text.screenBounds()
        }
        return result
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun scrollTo(activity: MainActivity, pixels: Int) {
        fun SemanticsNode.scrollables(): Sequence<SemanticsNode> = sequence {
            // Unmerged semantics also contains the retained, unplaced academic overview.
            if (!layoutInfo.isPlaced) return@sequence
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

        var requested: Float? = null
        var settledSince = 0L
        eventually("dashboard scroll to $pixels px") {
            val (actual, target) = positionBy(move = false) ?: return@eventually false
            // A page of additional rows can extend the range while moving to the end.
            if (requested != target) {
                requested = target
                settledSince = 0L
                positionBy(move = true)
            }
            if (abs(actual - target) > 1f) {
                settledSince = 0L
                return@eventually false
            }
            if (pixels != Int.MAX_VALUE) return@eventually true
            if (settledSince == 0L) settledSince = SystemClock.uptimeMillis()
            SystemClock.uptimeMillis() - settledSince >= 250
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
