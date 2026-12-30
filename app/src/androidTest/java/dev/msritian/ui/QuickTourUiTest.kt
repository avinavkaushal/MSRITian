package dev.msritian.ui

import dev.msritian.portal.configure
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.credits.CreditsGpaStore
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.Profile
import dev.msritian.data.courseKey
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class QuickTourUiTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application

    private fun nodes(): List<AccessibilityNodeInfo> {
        val root = runner.uiAutomation.rootInActiveWindow ?: return emptyList()
        val pending = ArrayDeque(listOf(root))
        return buildList {
            while (pending.isNotEmpty()) {
                val node = pending.removeFirst()
                repeat(node.childCount) { node.getChild(it)?.let(pending::addLast) }
                if (node.packageName == app.packageName) add(node)
            }
        }
    }

    private fun await(
        label: String,
        scroll: Boolean = false,
        accepts: (AccessibilityNodeInfo) -> Boolean = { true },
    ): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
            val current = nodes()
            val match = current.firstOrNull {
                (it.text?.toString() == label || it.contentDescription?.toString() == label) && accepts(it)
            }
            if (match?.isVisibleToUser == true) return match
            if (scroll) {
                val shown = match?.performAction(AccessibilityAction.ACTION_SHOW_ON_SCREEN.id) == true
                if (!shown) current.firstOrNull { it.isVisibleToUser && it.isScrollable }
                    ?.performAction(AccessibilityAction.ACTION_SCROLL_DOWN.id)
            }
            SystemClock.sleep(100)
        }
        error("Missing visible accessible label: $label")
    }

    private fun click(label: String, scroll: Boolean = false) {
        val node = await(label, scroll)
        val button = generateSequence(node) { it.parent }.first { it.isClickable }
        check(button.performAction(AccessibilityAction.ACTION_CLICK.id)) { "Could not activate $label" }
    }

    private fun launch() = runner.startActivitySync(
        Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    ) as MainActivity

    private fun close(activity: Activity) {
        runner.runOnMainSync { activity.finish() }
        runner.waitForIdleSync()
    }

    @Test
    fun invitationDismissalReplayAndPracticeUseOnlyLocalSyntheticData() {
        val dbName = "test-phase4-tour.db"
        PortalSyncEnvironment.configureTestEnvironment(dbName) { error("Tour tests must stay offline") }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            // Seed the presentation state after a synthetic first import. No portal activity is launched.
            val account = store.configure("1MS24ZZ018", LocalDate.of(2000, 1, 1))
            val profile = Profile("portal-${account.id}-1", "Example Student", 1)
            val course = Course(
                id = courseKey(profile.id, "ZZ101"),
                profileId = profile.id,
                code = "ZZ101",
                name = "Synthetic Course",
                type = CourseType.THEORY,
                present = 18,
                absent = 2,
                conducted = 20,
                reportedPercent = 90.0,
                finalCie = 36.0,
                maxCie = 50.0,
            )
            val repo = DashboardModel.sharedRepository(app)
            runBlocking {
                repo.savePortalBatch(AcademicBatch(profile, listOf(CourseSnapshot(course))), System.currentTimeMillis())
            }
            val before = CreditsGpaStore.getAccountState(app, profile.id)
            activity = launch()
            val invitation = mutableStateOf(true)
            val host = activity
            runner.runOnMainSync {
                host.setContent {
                    DashboardTheme(false) {
                        if (invitation.value) QuickTourCard(null, { invitation.value = false }, {})
                    }
                }
            }
            check(await("Quick tour").isHeading)
            await("Show me around")
            click("Not now")
            runner.waitForIdleSync()
            check(!invitation.value)
            close(activity)
            activity = launch()
            val dashboardWindow = await("Today", scroll = true).windowId
            val prefs = app.getSharedPreferences("home_display", 0)
            val originalPreferences = prefs.all.toMap()
            val courses = runBlocking { repo.courses(profile.id).first() }
            val tasks = runBlocking { repo.plans(profile.id).first() }

            click("Profile")
            click("Settings")
            click("Replay quick tour", scroll = true)
            val home = await("Home calendar")
            SystemClock.sleep(1200)
            check(home.isHeading)
            assertEquals("Step 1 of ${QuickTourStep.entries.size}", home.stateDescription?.toString())
            check(home.windowId != dashboardWindow)
            check(nodes().none { it.text?.toString() == "Today" })
            click("Skip tour")
            await("Today", scroll = true)
            val today = PortalSyncEnvironment.currentDate()
            val otherDay = today.plusDays(if (today.dayOfWeek.value == 7) -1 else 1)
            val dateLabel = otherDay.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))
            click(dateLabel)
            await(dateLabel) { date -> generateSequence(date) { it.parent }.any { it.isSelected } }
            click("Today")
            click("Month")
            click("Previous month", scroll = true)
            val priorMonth = today.minusMonths(1).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
            check(await(priorMonth).isHeading)

            click("Profile")
            click("Settings")
            click("Replay quick tour", scroll = true)
            await("Home calendar")
            click("Next")
            var resourceStops = 0
            for (step in QuickTourStep.entries.drop(1)) {
                check(await(step.title) { it.isHeading }.isHeading)
                await(step.cue)
                if (step == QuickTourStep.RESOURCES) {
                    await("Find your syllabus, past papers and your favourites here.")
                    resourceStops++
                }
                if (step == QuickTourStep.WIDGET) check(!step.automatic)
                if (step.automatic && android.animation.ValueAnimator.areAnimatorsEnabled() &&
                    !app.getSystemService(android.view.accessibility.AccessibilityManager::class.java).isTouchExplorationEnabled
                ) {
                    check(nodes().none { it.text?.toString() == "Next" && it.isVisibleToUser })
                    continue
                }
                if (step != QuickTourStep.CACHE) {
                    await("Next")
                    SystemClock.sleep(when (step) {
                        QuickTourStep.SWIPE -> 4800
                        QuickTourStep.PROFILE -> 500
                        else -> 3500
                    })
                    await(step.cue)
                    click("Next")
                }
            }
            assertEquals(1, resourceStops)
            click("Done")
            await("Today", scroll = true)
            assertEquals(originalPreferences, prefs.all)
            assertEquals(courses, runBlocking { repo.courses(profile.id).first() })
            assertEquals(tasks, runBlocking { repo.plans(profile.id).first() })
            assertEquals(before, CreditsGpaStore.getAccountState(app, profile.id))
        } finally {
            activity?.let(::close)
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun practiceAndSkipRemainReachableAtDoubleFontScaleInLightAndDark() {
        val activity = launch()
        val dark = mutableStateOf(false)
        val step = mutableStateOf<QuickTourStep?>(QuickTourStep.GPA)
        try {
            runner.runOnMainSync {
                activity.setContent {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                        DashboardTheme(dark.value) {
                            step.value?.let {
                                QuickTourCard(it, onDismiss = { step.value = null }, onContinue = {})
                            }
                        }
                    }
                }
            }
            for (night in listOf(false, true)) {
                runner.runOnMainSync {
                    dark.value = night
                    step.value = QuickTourStep.GPA
                }
                check(await("Credits & GPA").isHeading)
                await(QuickTourStep.GPA.cue, scroll = true)
                SystemClock.sleep(1300)
                click("Skip tour")
                runner.waitForIdleSync()
                check(step.value == null)
            }
        } finally {
            close(activity)
        }
    }
}
