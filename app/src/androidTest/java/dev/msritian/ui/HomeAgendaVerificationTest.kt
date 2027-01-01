package dev.msritian.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.Profile
import dev.msritian.data.TimetableEntry
import dev.msritian.data.courseKey
import dev.msritian.portal.PillStage
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.portal.RefreshHandle
import dev.msritian.portal.configure
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Focused instrumentation coverage for the latest Home agenda requirements:
 * 1. No "Home" title in header, pane, or outgoing animation across tab/sync transitions (dock label only).
 * 2. Consistent week/month calendar rendering across small (320dp), normal, wide (600dp), and 2x RTL.
 * 3. Attendance warnings follow Profile target changes (lowest 3 ascending, overflow filter matches target).
 * 4. Visual "In progress" label removed while accessible stateDescription is retained.
 */
@OptIn(ExperimentalComposeUiApi::class)
class HomeAgendaVerificationTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application
    private val zone = ZoneId.of("Asia/Kolkata")
    private val baseDate = LocalDate.of(2027, 1, 4) // Monday
    private val focusTime = LocalDateTime.of(2027, 1, 4, 10, 24)

    private fun fixedClock(dateTime: LocalDateTime): Clock =
        Clock.fixed(ZonedDateTime.of(dateTime, zone).toInstant(), zone)

    private fun sevenCourses(profileId: String, savedAt: Long = 1_700_000_000_000L): List<CourseSnapshot> = listOf(
        CourseSnapshot(Course(courseKey(profileId, "CH101"), profileId, "CH101", "Chemistry", CourseType.THEORY,
            present = 45, absent = 5, conducted = 50, reportedPercent = 90.0, equalWeight = true, savedAt = savedAt)),
        CourseSnapshot(Course(courseKey(profileId, "MA102"), profileId, "MA102", "Mathematics", CourseType.THEORY,
            present = 45, absent = 5, conducted = 50, reportedPercent = 90.0, equalWeight = true, savedAt = savedAt)),
        CourseSnapshot(Course(courseKey(profileId, "CS103"), profileId, "CS103", "Data Structures", CourseType.THEORY,
            present = 29, absent = 11, conducted = 40, reportedPercent = 72.5, equalWeight = true, savedAt = savedAt)),
        CourseSnapshot(Course(courseKey(profileId, "CSL104"), profileId, "CSL104", "Networks Lab", CourseType.LAB,
            present = 92, absent = 8, conducted = 100, reportedPercent = 92.0, equalWeight = true, savedAt = savedAt)),
        CourseSnapshot(Course(courseKey(profileId, "CS105"), profileId, "CS105", "Database Systems", CourseType.THEORY,
            present = 88, absent = 12, conducted = 100, reportedPercent = 88.0, equalWeight = true, savedAt = savedAt)),
        CourseSnapshot(Course(courseKey(profileId, "CS106"), profileId, "CS106", "Operating Systems", CourseType.THEORY,
            present = 70, absent = 10, conducted = 80, reportedPercent = 87.5, equalWeight = true, savedAt = savedAt)),
        CourseSnapshot(Course(courseKey(profileId, "CS107"), profileId, "CS107", "Compiler Design", CourseType.THEORY,
            present = 68, absent = 12, conducted = 80, reportedPercent = 85.0, equalWeight = true, savedAt = savedAt)),
    )

    private fun sevenDayTimetable(profileId: String, courses: List<CourseSnapshot>): List<TimetableEntry> {
        val slots = listOf(
            Triple(480, 530, "LHC 101"),
            Triple(540, 590, "LHC 102"),
            Triple(600, 650, "DES 204"), // ongoing at 10:24
            Triple(660, 760, "LAB 301"),
            Triple(810, 860, "ESB 105"),
            Triple(870, 920, "ESB 106"),
            Triple(930, 980, "ESB 107"),
        )
        return courses.zip(slots).mapIndexed { idx, (snapshot, slot) ->
            TimetableEntry(
                id = "tt-v-${idx + 1}",
                profileId = profileId,
                courseId = snapshot.course.id,
                dayOfWeek = baseDate.dayOfWeek.value,
                startMinute = slot.first,
                endMinute = slot.second,
                room = slot.third,
            )
        }
    }

    @Test
    fun homeTitleNeverAppearsInHeaderPaneOrTabTransitions() {
        val db = "test-home-verify-transitions.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(focusTime)) {
            error("Offline transition fixture")
        }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            resetStore(db)
            val account = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
            val profileId = "portal-${account.id}-4"
            val profile = Profile(profileId, "Sample Learner", 4)
            val savedAt = fixedClock(focusTime).millis()
            val courses = sevenCourses(profileId, savedAt)
            val timetable = sevenDayTimetable(profileId, courses)
            val repo = DashboardModel.sharedRepository(app)
            runBlocking {
                repo.savePortalBatch(AcademicBatch(profile, courses), savedAt)
                DashboardModel.selectActiveProfile(app, profileId)
                timetable.forEach { repo.saveTimetableEntry(profileId, it) }
            }
            val screen = launch()
            activity = screen
            val model = ViewModelProvider(screen)[DashboardModel::class.java]
            val syncLabel = app.getString(R.string.portal_sync_action)

            awaitVisible("Sample") { it.isHeading }
            awaitVisible(syncLabel)
            val violations = CopyOnWriteArrayList<String>()
            val phase = AtomicReference("idle")
            val decor = screen.window.decorView

            fun scanNode(node: SemanticsNode, samples: MutableList<String>) {
                if (!node.layoutInfo.isPlaced) return
                // Exclude only the bottom dock tab label for Home.
                if (node.config.getOrNull(SemanticsProperties.TestTag) == "tab_home") return
                val tag = node.config.getOrNull(SemanticsProperties.TestTag)
                val pane = node.config.getOrNull(SemanticsProperties.PaneTitle)
                val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
                val desc = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
                val state = node.config.getOrNull(SemanticsProperties.StateDescription)
                if (pane == "Home" || text == "Home" || desc == "Home" || state == "Home") {
                    samples += "[${phase.get()}] tag=$tag pane=$pane text=$text desc=$desc state=$state bounds=${node.boundsInRoot}"
                }
                node.children.forEach { scanNode(it, samples) }
            }

            var frameCount = 0
            val listener = ViewTreeObserver.OnPreDrawListener {
                decor.post {
                    frameCount++
                    val root = composeRoot(decor)?.semanticsOwner?.unmergedRootSemanticsNode ?: return@post
                    val found = mutableListOf<String>()
                    scanNode(root, found)
                    violations.addAll(found)
                }
                true
            }
            runner.runOnMainSync { decor.viewTreeObserver.addOnPreDrawListener(listener) }
            try {
                // Scroll the outer page past the greeting and confirm idle Home has no pill, but sync stays visible.
                phase.set("home-scrolled-idle")
                scrollDashboardOuter(screen, pixels(220))
                runner.uiAutomation.waitForIdle(350, 5000)
                awaitVisible(syncLabel)
                assertNull("Scrolled idle Home must not render glass_header_pill", findTagBounds(screen, "glass_header_pill"))
                captureFrame(screen, "verify-transition-home-scrolled")

                // Scrolled Home -> each other tab -> back to Home.
                for (tab in listOf(Tab.ACADEMICS, Tab.PLANNER, Tab.PROFILE)) {
                    phase.set("home-to-${tab.name.lowercase()}")
                    clickTab(tab.label)
                    SystemClock.sleep(500)
                    awaitVisible(tab.label) { it.isHeading }
                    if (tab == Tab.ACADEMICS) captureFrame(screen, "verify-transition-academics")
                    if (tab == Tab.PLANNER) captureFrame(screen, "verify-transition-planner")
                    if (tab == Tab.PROFILE) captureFrame(screen, "verify-transition-profile")
                    phase.set("${tab.name.lowercase()}-to-home")
                    clickTab(Tab.HOME.label)
                    SystemClock.sleep(500)
                    awaitVisible(syncLabel)
                }

                // Active sync pill on scrolled Home -> clear to null (verify no outgoing "Home" label).
                phase.set("home-sync-to-idle")
                val handle1 = RefreshHandle()
                runner.runOnMainSync {
                    handle1.cancel = { model.refresh.value = null }
                    handle1.stage = PillStage.FETCHING
                    model.refresh.value = handle1
                }
                awaitLabel(app.getString(R.string.sync_pill_fetching))
                runner.runOnMainSync { model.refresh.value = null }
                SystemClock.sleep(500)
                eventually("sync pill exited cleanly") { findTagBounds(screen, "glass_header_pill") == null }
                awaitVisible(syncLabel)

                // Active sync pill on Home -> switch to Academics -> cancel sync -> return to Home.
                phase.set("home-sync-to-academics")
                val handle2 = RefreshHandle()
                runner.runOnMainSync {
                    handle2.cancel = { model.refresh.value = null }
                    handle2.stage = PillStage.FETCHING
                    model.refresh.value = handle2
                }
                awaitLabel(app.getString(R.string.sync_pill_fetching))
                clickTab(Tab.ACADEMICS.label)
                SystemClock.sleep(500)
                awaitLabel(app.getString(R.string.sync_pill_fetching))
                runner.runOnMainSync { model.refresh.value = null }
                awaitVisible(Tab.ACADEMICS.label) { it.isHeading }
                phase.set("academics-after-sync-to-home")
                clickTab(Tab.HOME.label)
                SystemClock.sleep(500)
                awaitVisible(syncLabel)
            } finally {
                runner.runOnMainSync { decor.viewTreeObserver.removeOnPreDrawListener(listener) }
            }
            assertTrue("Expected frames sampled during transitions", frameCount > 10)
            assertTrue("Unexpected 'Home' outside dock:\n${violations.joinToString("\n")}", violations.isEmpty())
            // Verify dock Home tab itself IS still present.
            assertNotNull("Dock tab_home must remain present", findTagBounds(screen, "tab_home"))
        } finally {
            activity?.let(::close)
            store.forget()
            resetStore(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun calendarWeekAndMonthRenderAllDatesWithoutClippingAcrossSizesAndRtl() {
        val db = "test-home-verify-calendars.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(focusTime)) {
            error("Offline calendar layout fixture")
        }
        val profile = Profile("fixture-cal-layout", "Sample Learner", 4)
        val courses = sevenCourses(profile.id).take(3)
        val timetable = sevenDayTimetable(profile.id, courses)
        data class Variant(
            val name: String,
            val widthDp: Int?,
            val fontScale: Float,
            val rtl: Boolean,
            val dark: Boolean,
            val courseCalendar: Boolean = false,
        )
        val widthDpScreen = app.resources.displayMetrics.widthPixels / app.resources.displayMetrics.density
        val variants = listOf(
            Variant("small-320", 320, 1.0f, false, false),
            Variant("normal", null, 1.0f, false, false),
            Variant("wide-600", 600, 1.0f, false, false),
            Variant("rtl-2x-320", 320, 2.0f, true, false),
            Variant("rtl-2x-normal-dark", null, 2.0f, true, true),
            Variant("course-rtl-2x-320", 320, 2.0f, true, false, courseCalendar = true),
        )
        val activeVariant = mutableStateOf(variants.first())
        val activity = launch()
        try {
            runner.runOnMainSync {
                activity.setContent {
                    val v = activeVariant.value
                    val baseDensity = LocalDensity.current.density
                    val effectiveDensity = if (v.widthDp == 600) {
                        // Scale density so 600dp renders completely uncropped inside the phone viewport.
                        baseDensity * (widthDpScreen / 600f)
                    } else baseDensity
                    val direction = if (v.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                    CompositionLocalProvider(
                        LocalDensity provides Density(effectiveDensity, v.fontScale),
                        LocalLayoutDirection provides direction,
                    ) {
                        DashboardTheme(v.dark) {
                            val boxMod = when (v.widthDp) {
                                320 -> Modifier.width(320.dp)
                                else -> Modifier.fillMaxWidth()
                            }
                            Box(Modifier.fillMaxSize().background(MsritianTheme.colors.background).padding(top = 48.dp)) {
                                Column(
                                    boxMod
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = if (v.widthDp == 320) 12.dp else 20.dp, vertical = 12.dp),
                                ) {
                                    if (v.courseCalendar) {
                                        CourseCalendarCard(courses.first().course, emptyList(), baseDate)
                                    } else {
                                        HomeScreen(
                                            state = DashboardState(
                                                profile = profile,
                                                profiles = listOf(profile),
                                                courses = courses,
                                                timetable = timetable,
                                                loaded = true,
                                                accountLoaded = true,
                                            ),
                                            busy = false,
                                            error = null,
                                            today = baseDate,
                                            localTime = focusTime,
                                            onSyncClick = {},
                                            onEditClass = {},
                                            attendanceTarget = 75,
                                            labBatch = null,
                                            onOpenBelowTargetCourses = {},
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            for (v in variants) {
                runner.runOnMainSync { activeVariant.value = v }
                runner.uiAutomation.waitForIdle(450, 5000)
                awaitLabel("Month")
                SystemClock.sleep(350)
                // Week check & capture
                if (!v.courseCalendar) {
                    val card = awaitTagBounds(activity, "home_calendar_schedule_card")
                    assertCalendarDaysInCard(activity, card, "week_day", (4..10).map { LocalDate.of(2027, 1, it) }, "${v.name}-week")
                } else {
                    assertCourseCalendarDaysVisible(activity, (4..10).map { LocalDate.of(2027, 1, it) }, "${v.name}-week")
                }
                captureFrame(activity, "verify-cal-${v.name}-week")

                // Expand to Month & wait for 300ms transition to settle
                clickLabel("Month")
                awaitLabel("Week")
                SystemClock.sleep(600)
                runner.uiAutomation.waitForIdle(400, 5000)
                if (!v.courseCalendar) {
                    val card = awaitTagBounds(activity, "home_calendar_schedule_card")
                    assertCalendarDaysInCard(activity, card, "month_day", (1..31).map { LocalDate.of(2027, 1, it) }, "${v.name}-month")
                } else {
                    assertCourseCalendarDaysVisible(activity, (1..31).map { LocalDate.of(2027, 1, it) }, "${v.name}-month")
                }
                captureFrame(activity, "verify-cal-${v.name}-month")

                // Collapse back to Week before next variant
                clickLabel("Week")
                awaitLabel("Month")
                SystemClock.sleep(450)
            }
        } finally {
            close(activity)
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun attendanceFollowsProfileTargetLowestThreeAndOverflowFilter() {
        val db = "test-home-verify-target.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(focusTime)) {
            error("Offline target fixture")
        }
        val store = PortalAccountStore(app)
        val prefs = app.getSharedPreferences("home_display", Context.MODE_PRIVATE)
        val prevTarget = if (prefs.contains("attendance_target")) prefs.getInt("attendance_target", 85) else null
        val themePrefs = app.getSharedPreferences(THEME_CACHE_PREFS, Context.MODE_PRIVATE)
        val prevTheme = themePrefs.getString(APPEARANCE_CACHE_KEY, null)
        val prevThemeWriteId = themePrefs.getString(APPEARANCE_WRITE_ID_CACHE_KEY, null)
        val prevThemePending = themePrefs.getBoolean(APPEARANCE_PENDING_CACHE_KEY, false)
        var activity: MainActivity? = null
        try {
            resetStore(db)
            val account = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
            val profileId = "portal-${account.id}-4"
            val profile = Profile(profileId, "Sample Learner", 4)
            val savedAt = fixedClock(focusTime).millis()
            val courses = listOf(
                CourseSnapshot(Course(courseKey(profileId, "LG101"), profileId, "LG101", "Logic", CourseType.THEORY,
                    present = 50, absent = 50, conducted = 100, reportedPercent = 50.0, equalWeight = true, savedAt = savedAt)),
                CourseSnapshot(Course(courseKey(profileId, "DS102"), profileId, "DS102", "Design", CourseType.THEORY,
                    present = 60, absent = 40, conducted = 100, reportedPercent = 60.0, equalWeight = true, savedAt = savedAt)),
                CourseSnapshot(Course(courseKey(profileId, "AL103"), profileId, "AL103", "Algorithms", CourseType.THEORY,
                    present = 70, absent = 30, conducted = 100, reportedPercent = 70.0, equalWeight = true, savedAt = savedAt)),
                CourseSnapshot(Course(courseKey(profileId, "ST104"), profileId, "ST104", "Data Structures", CourseType.THEORY,
                    present = 29, absent = 11, conducted = 40, reportedPercent = 72.5, equalWeight = true, savedAt = savedAt)),
                CourseSnapshot(Course(courseKey(profileId, "NW105"), profileId, "NW105", "Networks", CourseType.THEORY,
                    present = 80, absent = 20, conducted = 100, reportedPercent = 80.0, equalWeight = true, savedAt = savedAt)),
                CourseSnapshot(Course(courseKey(profileId, "SC106"), profileId, "SC106", "Security", CourseType.THEORY,
                    present = 82, absent = 18, conducted = 100, reportedPercent = 82.0, equalWeight = true, savedAt = savedAt)),
                CourseSnapshot(Course(courseKey(profileId, "CH107"), profileId, "CH107", "Chemistry", CourseType.THEORY,
                    present = 90, absent = 10, conducted = 100, reportedPercent = 90.0, equalWeight = true, savedAt = savedAt)),
            )
            val repo = DashboardModel.sharedRepository(app)
            runBlocking {
                repo.savePortalBatch(AcademicBatch(profile, courses), savedAt)
                DashboardModel.selectActiveProfile(app, profileId)
            }
            val screen = launch()
            activity = screen

            // 1. Set target = 75% via Profile.
            awaitVisible("Sample") { it.isHeading }
            clickTab("Profile")
            clickLabel("Attendance target")
            clickLabel("75%")
            clickTab("Home")
            scrollDashboardOuter(screen, 100000)
            val tops75 = listOf("Logic", "Design", "Algorithms").map { bounds(awaitVisible(it)).top }
            assertTrue("Lowest 3 must be ascending at 75%: $tops75", tops75.zipWithNext().all { (a, b) -> a < b })
            assertNoLabel("Data Structures")
            awaitLabel("View all below target (1 more)")
            clickLabel("View all below target (1 more)")
            awaitLabel("Attendance by subject")
            awaitLabel(app.getString(R.string.home_below_target_filter, 75))
            assertTrue("Algorithms must appear below 75% target", scrollToText(screen, "Algorithms"))
            assertTrue("Data Structures must appear below 75% target", scrollToText(screen, "Data Structures"))
            scrollDashboardOuter(screen, 100000)
            assertNoLabel("Networks")
            assertNoLabel("Security")
            assertNoLabel("Chemistry")

            // 2. Change target = 85% via Profile -> overflow grows to 3 more and opens Below target 85%.
            clickTab("Profile")
            clickLabel("Attendance target")
            clickLabel("85%")
            clickTab("Home")
            scrollDashboardOuter(screen, 100000)
            val tops85 = listOf("Logic", "Design", "Algorithms").map { bounds(awaitVisible(it)).top }
            assertTrue("Lowest 3 must be ascending at 85%: $tops85", tops85.zipWithNext().all { (a, b) -> a < b })
            awaitLabelContaining("Below 85% target")
            awaitLabel("View all below target (3 more)")
            val model = ViewModelProvider(screen)[DashboardModel::class.java]
            setAppearanceAndSettle(screen, model, Appearance.LIGHT, expectDark = false)
            scrollDashboardOuter(screen, 100000)
            awaitVisible("Logic")
            awaitLabel("View all below target (3 more)")
            captureFrame(screen, "option-a-light")
            setAppearanceAndSettle(screen, model, Appearance.DARK, expectDark = true)
            scrollDashboardOuter(screen, 100000)
            awaitVisible("Logic")
            awaitLabel("View all below target (3 more)")
            captureFrame(screen, "option-a-dark")
            clickLabel("View all below target (3 more)")
            awaitLabel("Attendance by subject")
            awaitLabel(app.getString(R.string.home_below_target_filter, 85))
            assertTrue("Networks must appear below 85% target", scrollToText(screen, "Networks"))
            assertTrue("Security must appear below 85% target", scrollToText(screen, "Security"))
            scrollDashboardOuter(screen, 100000)
            assertNoLabel("Chemistry")
        } finally {
            activity?.let(::close)
            if (prevTarget == null) prefs.edit().remove("attendance_target").apply()
            else prefs.edit().putInt("attendance_target", prevTarget).apply()
            themePrefs.edit().apply {
                if (prevTheme == null) remove(APPEARANCE_CACHE_KEY) else putString(APPEARANCE_CACHE_KEY, prevTheme)
                if (prevThemeWriteId == null) remove(APPEARANCE_WRITE_ID_CACHE_KEY) else putString(APPEARANCE_WRITE_ID_CACHE_KEY, prevThemeWriteId)
                putBoolean(APPEARANCE_PENDING_CACHE_KEY, prevThemePending)
            }.apply()
            store.forget()
            resetStore(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun inProgressHidesVisualTextAndRetainsAccessibleState() {
        val db = "test-home-verify-inprogress.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(focusTime)) {
            error("Offline in-progress fixture")
        }
        val profile = Profile("fixture-inprog", "Sample Learner", 4)
        val courses = sevenCourses(profile.id).take(4)
        val timetable = sevenDayTimetable(profile.id, courses)
        val activity = launch()
        try {
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(false) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                        ) {
                            HomeScreen(
                                state = DashboardState(
                                    profile = profile,
                                    profiles = listOf(profile),
                                    courses = courses,
                                    timetable = timetable,
                                    loaded = true,
                                    accountLoaded = true,
                                ),
                                busy = false,
                                error = null,
                                today = baseDate,
                                localTime = focusTime,
                                onSyncClick = {},
                                onEditClass = {},
                                attendanceTarget = 75,
                                labBatch = null,
                                onOpenBelowTargetCourses = {},
                            )
                        }
                    }
                }
            }
            runner.uiAutomation.waitForIdle(400, 5000)
            awaitLabel("Data Structures")

            // Visually absent: neither Compose Text nor AccessibilityNodeInfo text/description says "In progress".
            assertNoLabel("In progress")
            val composeTexts = mutableListOf<String>()
            var liveState: String? = null
            var pastState: String? = null
            var nextState: String? = null
            runner.runOnMainSync {
                val root = checkNotNull(composeRoot(activity.window.decorView)).semanticsOwner.unmergedRootSemanticsNode
                fun collectTexts(node: SemanticsNode) {
                    if (!node.layoutInfo.isPlaced) return
                    node.config.getOrNull(SemanticsProperties.Text)?.forEach { composeTexts += it.text }
                    when (node.config.getOrNull(SemanticsProperties.TestTag)) {
                        "timeline_item_CS103_600" -> liveState = node.config.getOrNull(SemanticsProperties.StateDescription)
                        "timeline_item_MA102_540" -> pastState = node.config.getOrNull(SemanticsProperties.StateDescription)
                        "timeline_item_CSL104_660" -> nextState = node.config.getOrNull(SemanticsProperties.StateDescription)
                    }
                    node.children.forEach(::collectTexts)
                }
                collectTexts(root)
            }
            assertTrue("Visual text must not contain 'In progress'", composeTexts.none { it.contains("In progress", ignoreCase = true) })
            assertEquals("In progress", liveState)
            assertNull(pastState)
            assertNull(nextState)

            // Also confirm AccessibilityNodeInfo exposes stateDescription on the live row.
            if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
            val rootA11y = checkNotNull(runner.uiAutomation.rootInActiveWindow)
            val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(rootA11y) }
            var foundA11yInProgress = false
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                repeat(node.childCount) { node.getChild(it)?.let(queue::add) }
                if (node.packageName == app.packageName && node.stateDescription?.toString() == "In progress") {
                    foundA11yInProgress = true
                }
            }
            assertTrue("Accessibility tree must expose stateDescription='In progress' on live row", foundA11yInProgress)
        } finally {
            close(activity)
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    private fun assertCalendarDaysInCard(
        activity: MainActivity,
        card: Rect,
        prefix: String,
        dates: List<LocalDate>,
        label: String,
    ) {
        val rects = dates.map { date ->
            val rect = awaitTagBounds(activity, "${prefix}_$date")
            assertTrue("$label $date clipped left: $rect vs $card", rect.left >= card.left - 2)
            assertTrue("$label $date clipped right: $rect vs $card", rect.right <= card.right + 2)
            assertTrue("$label $date clipped top: $rect vs $card", rect.top >= card.top - 2)
            assertTrue("$label $date clipped bottom: $rect vs $card", rect.bottom <= card.bottom + 2)
            date to rect
        }
        // Check no pairwise overlap between distinct date cells.
        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                val (d1, r1) = rects[i]
                val (d2, r2) = rects[j]
                val shrunk1 = Rect(r1).apply { inset(1, 1) }
                val shrunk2 = Rect(r2).apply { inset(1, 1) }
                assertTrue("$label overlap between $d1 ($r1) and $d2 ($r2)", !Rect.intersects(shrunk1, shrunk2))
            }
        }
    }

    private fun assertCourseCalendarDaysVisible(
        activity: MainActivity,
        dates: List<LocalDate>,
        label: String,
    ) {
        val rects = dates.map { date ->
            date to awaitTagBounds(activity, "course_calendar_day_$date")
        }
        val screenWidth = app.resources.displayMetrics.widthPixels
        rects.forEach { (date, rect) ->
            assertTrue("$label $date empty or offscreen: $rect", !rect.isEmpty && rect.left >= -1 && rect.right <= screenWidth + 1)
        }
        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                val (d1, r1) = rects[i]
                val (d2, r2) = rects[j]
                val shrunk1 = Rect(r1).apply { inset(1, 1) }
                val shrunk2 = Rect(r2).apply { inset(1, 1) }
                assertTrue("$label overlap between $d1 ($r1) and $d2 ($r2)", !Rect.intersects(shrunk1, shrunk2))
            }
        }
    }

    private fun resetStore(db: String) {
        DashboardModel.closeSharedDatabase()
        app.deleteDatabase(db)
        runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
    }

    private fun launch(): MainActivity = runner.startActivitySync(
        Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    ) as MainActivity

    private fun close(activity: MainActivity) {
        runner.runOnMainSync { if (!activity.isFinishing) activity.finish() }
        runner.waitForIdleSync()
    }

    private fun pixels(dp: Int) = (dp * app.resources.displayMetrics.density).roundToInt()

    private fun composeRoot(view: View): ViewRootForTest? {
        if (view is ViewRootForTest) return view
        if (view is ViewGroup) repeat(view.childCount) { i ->
            composeRoot(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun findTagBounds(activity: MainActivity, tag: String): Rect? {
        fun SemanticsNode.search(): SemanticsNode? =
            if (layoutInfo.isPlaced && config.getOrNull(SemanticsProperties.TestTag) == tag) this
            else children.firstNotNullOfOrNull { it.search() }

        var found: Rect? = null
        runner.runOnMainSync {
            val root = composeRoot(activity.window.decorView) ?: return@runOnMainSync
            val node = root.semanticsOwner.unmergedRootSemanticsNode.search() ?: return@runOnMainSync
            val origin = IntArray(2)
            root.view.getLocationOnScreen(origin)
            val b = node.boundsInRoot
            found = Rect(
                (b.left + origin[0]).roundToInt(),
                (b.top + origin[1]).roundToInt(),
                (b.right + origin[0]).roundToInt(),
                (b.bottom + origin[1]).roundToInt(),
            )
        }
        return found
    }

    private fun awaitTagBounds(activity: MainActivity, tag: String): Rect {
        var result: Rect? = null
        eventually("tag $tag") {
            result = findTagBounds(activity, tag)?.takeIf { !it.isEmpty }
            result != null
        }
        return checkNotNull(result)
    }

    private fun scrollToText(activity: MainActivity, label: String): Boolean {
        if (visibleNodesContaining(label).isNotEmpty()) return true
        scrollDashboardOuter(activity, 0)
        if (visibleNodesContaining(label).isNotEmpty()) return true
        repeat(8) {
            var moved = false
            runner.runOnMainSync {
                val root = composeRoot(activity.window.decorView)?.semanticsOwner?.unmergedRootSemanticsNode
                    ?: return@runOnMainSync
                fun SemanticsNode.outerScrollable(insideTimeline: Boolean): SemanticsNode? {
                    if (!layoutInfo.isPlaced) return null
                    val isTimeline = insideTimeline || config.getOrNull(SemanticsProperties.TestTag) == "homeTimeline"
                    if (!isTimeline && config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null) return this
                    return children.firstNotNullOfOrNull { it.outerScrollable(isTimeline) }
                }
                val page = root.outerScrollable(false) ?: return@runOnMainSync
                val range = page.config[SemanticsProperties.VerticalScrollAxisRange]
                val remaining = range.maxValue() - range.value()
                if (remaining > 1f) {
                    moved = page.config[SemanticsActions.ScrollBy].action?.invoke(0f, minOf(remaining, pixels(380).toFloat())) == true
                }
            }
            runner.uiAutomation.waitForIdle(250, 3000)
            if (visibleNodesContaining(label).isNotEmpty()) return true
            if (!moved) return false
        }
        return false
    }

    private fun scrollDashboardOuter(activity: MainActivity, targetPx: Int) {
        // Explicitly pick the outer scroll container (never the nested homeTimeline LazyColumn).
        fun SemanticsNode.outerScrollable(insideTimeline: Boolean): SemanticsNode? {
            if (!layoutInfo.isPlaced) return null
            val isTimeline = insideTimeline || config.getOrNull(SemanticsProperties.TestTag) == "homeTimeline"
            if (!isTimeline && config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null) return this
            return children.firstNotNullOfOrNull { it.outerScrollable(isTimeline) }
        }
        eventually("outer dashboard scroll to $targetPx") {
            var settled = false
            runner.runOnMainSync {
                val root = composeRoot(activity.window.decorView)?.semanticsOwner?.unmergedRootSemanticsNode
                    ?: return@runOnMainSync
                val page = root.outerScrollable(false) ?: return@runOnMainSync
                val range = page.config[SemanticsProperties.VerticalScrollAxisRange]
                val clamped = targetPx.toFloat().coerceIn(0f, range.maxValue())
                val delta = clamped - range.value()
                if (abs(delta) <= 2f) settled = true
                else page.config[SemanticsActions.ScrollBy].action?.invoke(0f, delta)
            }
            settled
        }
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
            ) result += node
        }
        return result
    }

    private fun visibleNodesContaining(fragment: String): List<AccessibilityNodeInfo> {
        val automation = runner.uiAutomation
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        val root = automation.rootInActiveWindow ?: return emptyList()
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        val result = mutableListOf<AccessibilityNodeInfo>()
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            repeat(node.childCount) { node.getChild(it)?.let(queue::add) }
            if (node.packageName == app.packageName && node.isVisibleToUser &&
                (node.text?.toString()?.contains(fragment) == true ||
                    node.contentDescription?.toString()?.contains(fragment) == true)
            ) result += node
        }
        return result
    }

    private fun awaitVisible(label: String, predicate: (AccessibilityNodeInfo) -> Boolean = { true }): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 5_000L
        do {
            visibleNodes(label).firstOrNull(predicate)?.let { return it }
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Expected visible node '$label'")
    }

    private fun awaitLabel(label: String) = awaitVisible(label)

    private fun awaitLabelContaining(fragment: String): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 5_000L
        do {
            visibleNodesContaining(fragment).firstOrNull()?.let { return it }
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Expected visible node containing '$fragment'")
    }

    private fun assertNoLabel(label: String) {
        runner.uiAutomation.waitForIdle(200, 1500)
        assertTrue("Expected no visible node '$label'", visibleNodes(label).isEmpty())
    }

    private fun clickLabel(label: String) {
        val node = awaitVisible(label)
        val target = generateSequence(node) { it.parent }.first { it.isEnabled && it.isClickable }
        check(target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK.id)) { "Click failed on $label" }
    }

    private fun clickTab(label: String) {
        val node = awaitVisible(label) { !it.isHeading }
        val target = generateSequence(node) { it.parent }.first { it.isEnabled && it.isClickable }
        check(target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK.id)) { "Tab click failed on $label" }
    }

    private fun bounds(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)

    private fun eventually(description: String, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 6_000L
        do {
            if (predicate()) return
            SystemClock.sleep(80)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Timed out waiting for $description")
    }

    private fun setAppearanceAndSettle(
        activity: MainActivity,
        model: DashboardModel,
        appearance: Appearance,
        expectDark: Boolean,
    ) {
        runner.runOnMainSync { model.chooseAppearance(appearance) }
        eventually("appearance $appearance") {
            model.appearance.value == appearance && model.state.value.appearance == appearance
        }
        runner.uiAutomation.waitForIdle(400, 5_000)
        SystemClock.sleep(600)
        eventually("theme pixels settled for $appearance") {
            val sample = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            val ready = CountDownLatch(1)
            val status = AtomicInteger(-1)
            runner.runOnMainSync {
                PixelCopy.request(activity.window, Rect(0, 0, 16, 16), sample, { res ->
                    status.set(res)
                    ready.countDown()
                }, Handler(Looper.getMainLooper()))
            }
            try {
                if (!ready.await(3, TimeUnit.SECONDS) || status.get() != PixelCopy.SUCCESS) return@eventually false
                val px = sample.getPixel(8, 8)
                val luma = 0.299 * android.graphics.Color.red(px) +
                    0.587 * android.graphics.Color.green(px) +
                    0.114 * android.graphics.Color.blue(px)
                if (expectDark) luma < 40.0 else luma > 200.0
            } finally {
                sample.recycle()
            }
        }
        runner.waitForIdleSync()
    }

    private fun captureFrame(activity: MainActivity, name: String) {
        if (InstrumentationRegistry.getArguments().getString("frames") != "true") return
        runner.waitForIdleSync()
        val bitmap = AtomicReference<Bitmap>()
        val status = AtomicInteger(-1)
        val ready = CountDownLatch(1)
        runner.runOnMainSync {
            val window = activity.window
            check(window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
            val decor = window.decorView
            val area = Rect(0, 0, decor.width, decor.height)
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
            val dir = app.cacheDir.resolve("home-agenda-verify-frames")
            check(dir.isDirectory || dir.mkdirs())
            dir.resolve("$name.png").outputStream().use {
                check(output.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            output.recycle()
        }
    }
}
