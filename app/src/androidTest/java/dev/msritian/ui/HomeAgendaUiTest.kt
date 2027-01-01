package dev.msritian.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import dev.msritian.data.EntrySource
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.SmartOverrideKind
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.SmartTimetableStore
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Instrumentation tests for the Home agenda redesign:
 * - Combined calendar + bounded 3-row timeline window, Back to now, Full day / Show less, gestures
 * - College events / holiday / exam / unavailable coverage states
 * - Due soon ordering, filtering, date/profile isolation, Planner completion sync
 * - Attendance card with healthy Overall, below-target warning rows, overflow, rounding/null/zero
 * - Scrolled idle Home title pill suppression while sync & errors remain visible
 * - Narrow/large-text/RTL/accent/offline-reopen/reduced-motion checks and frame profiling
 *
 * Uses synthetic fixtures only. Never logs device serials or real student records.
 */
@OptIn(ExperimentalComposeUiApi::class)
class HomeAgendaUiTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application
    private val zone = ZoneId.of("Asia/Kolkata")
    private val baseDate = LocalDate.of(2027, 1, 4) // Monday
    private val focusTime = LocalDateTime.of(2027, 1, 4, 10, 24)
    private val morningTime = LocalDateTime.of(2027, 1, 4, 9, 30)

    // 7-course fixture whose compatible counts sum to 437 / 500 = 87.4% exact,
    // with Data Structures at 29 / 40 = 72.5% exact (< 75%), all others >= 85%.
    private fun sevenCourses(profileId: String, savedAt: Long = 1_700_000_000_000L): List<CourseSnapshot> = listOf(
        CourseSnapshot(
            Course(courseKey(profileId, "CH101"), profileId, "CH101", "Chemistry", CourseType.THEORY,
                present = 45, absent = 5, conducted = 50, reportedPercent = 90.0,
                equalWeight = true, savedAt = savedAt),
        ),
        CourseSnapshot(
            Course(courseKey(profileId, "MA102"), profileId, "MA102", "Mathematics", CourseType.THEORY,
                present = 45, absent = 5, conducted = 50, reportedPercent = 90.0,
                equalWeight = true, savedAt = savedAt),
        ),
        CourseSnapshot(
            Course(courseKey(profileId, "CS103"), profileId, "CS103", "Data Structures", CourseType.THEORY,
                present = 29, absent = 11, conducted = 40, reportedPercent = 72.5,
                equalWeight = true, savedAt = savedAt),
        ),
        CourseSnapshot(
            Course(courseKey(profileId, "CSL104"), profileId, "CSL104", "Networks Lab", CourseType.LAB,
                present = 92, absent = 8, conducted = 100, reportedPercent = 92.0,
                equalWeight = true, savedAt = savedAt),
        ),
        CourseSnapshot(
            Course(courseKey(profileId, "CS105"), profileId, "CS105", "Database Systems", CourseType.THEORY,
                present = 88, absent = 12, conducted = 100, reportedPercent = 88.0,
                equalWeight = true, savedAt = savedAt),
        ),
        CourseSnapshot(
            Course(courseKey(profileId, "CS106"), profileId, "CS106", "Operating Systems", CourseType.THEORY,
                present = 70, absent = 10, conducted = 80, reportedPercent = 87.5,
                equalWeight = true, savedAt = savedAt),
        ),
        CourseSnapshot(
            Course(courseKey(profileId, "CS107"), profileId, "CS107", "Compiler Design", CourseType.THEORY,
                present = 68, absent = 12, conducted = 80, reportedPercent = 85.0,
                equalWeight = true, savedAt = savedAt),
        ),
    )

    private fun sevenDayTimetable(
        profileId: String,
        courses: List<CourseSnapshot>,
        dayOfWeek: Int = baseDate.dayOfWeek.value,
    ): List<TimetableEntry> {
        val slots = listOf(
            Triple(480, 530, "LHC 101"),  // 08:00-08:50 Chemistry
            Triple(540, 590, "LHC 102"),  // 09:00-09:50 Mathematics
            Triple(600, 650, "DES 204"),  // 10:00-10:50 Data Structures (ongoing at 10:24)
            Triple(660, 760, "LAB 301"),  // 11:00-12:40 Networks Lab
            Triple(810, 860, "ESB 105"),  // 13:30-14:20 Database Systems
            Triple(870, 920, "ESB 106"),  // 14:30-15:20 Operating Systems
            Triple(930, 980, "ESB 107"),  // 15:30-16:20 Compiler Design
        )
        return courses.zip(slots).mapIndexed { idx, (snapshot, slot) ->
            TimetableEntry(
                id = "tt-7-${idx + 1}",
                profileId = profileId,
                courseId = snapshot.course.id,
                dayOfWeek = dayOfWeek,
                startMinute = slot.first,
                endMinute = slot.second,
                room = slot.third,
            )
        }
    }

    private fun fixedClock(dateTime: LocalDateTime): Clock =
        Clock.fixed(ZonedDateTime.of(dateTime, zone).toInstant(), zone)

    @Test
    fun sevenClassDayShowsFocusedWindowScrollsReturnsAndExpandsFullDay() {
        val db = "test-home-agenda-seven.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(focusTime)) {
            error("Offline Home agenda fixture")
        }
        val profile = Profile("fixture-agenda-7", "Sample Learner", 4)
        val courses = sevenCourses(profile.id)
        val timetable = sevenDayTimetable(profile.id, courses)
        val clockState = mutableStateOf(focusTime)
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
                                localTime = clockState.value,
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

            // Single combined calendar card; timetable renders inside CalendarScheduleCard (no separate card shell).
            val calendar = awaitTagBounds(activity, "home_calendar_schedule_card")
            findTagBounds(activity, "home_timetable_card")?.let { innerTimetable ->
                assertTrue(
                    "home_timetable_card must be nested inside CalendarScheduleCard, not a separate card",
                    calendar.contains(innerTimetable.centerX(), innerTimetable.centerY()) &&
                        innerTimetable.bottom <= calendar.bottom + 4,
                )
            }
            val timeline = awaitTagBounds(activity, "homeTimeline")
            assertTrue("homeTimeline must sit inside CalendarScheduleCard", calendar.contains(timeline.centerX(), timeline.centerY()))
            assertTrue("homeTimeline bottom must be within card", timeline.bottom <= calendar.bottom + 4)

            // Focused 3-row window at 10:24: Mathematics (past), Data Structures (ongoing), Networks Lab (next).
            assertTextVisibleIn(activity, timeline, "Mathematics")
            assertTextVisibleIn(activity, timeline, "Data Structures")
            assertTextVisibleIn(activity, timeline, "Networks Lab")
            assertTextVisibleIn(activity, timeline, "DES 204")
            assertNoLabel("In progress")
            assertFalse("Past classes must never be marked Attended", hasVisibleTextIn(activity, timeline, "Attended"))
            assertFalse("Chemistry should be above the initial 3-row window", isTextFullyVisibleIn(activity, timeline, "Chemistry"))
            assertFalse("Database Systems should be below the initial 3-row window", isTextFullyVisibleIn(activity, timeline, "Database Systems"))
            assertFalse("Compiler Design should be below the initial 3-row window", isTextFullyVisibleIn(activity, timeline, "Compiler Design"))
            assertNoLabel("Back to now")
            awaitLabel("Full day")
            captureFrame(activity, "home-agenda-7class-focused")

            // Scroll inside homeTimeline via touch drag down to the last class.
            swipeVertical(timeline, up = true, fraction = 0.85f)
            runner.uiAutomation.waitForIdle(350, 5000)
            var attempts = 0
            while (!isTextFullyVisibleIn(activity, timeline, "Compiler Design") && attempts < 4) {
                swipeVertical(timeline, up = true, fraction = 0.85f)
                runner.uiAutomation.waitForIdle(300, 5000)
                attempts++
            }
            assertTextVisibleIn(activity, timeline, "Compiler Design")
            awaitLabel("Back to now")
            captureFrame(activity, "home-agenda-7class-scrolled-end")

            // Clock tick while manually scrolled must NOT steal the user's position.
            runner.runOnMainSync { clockState.value = focusTime.plusMinutes(66) } // 11:30
            runner.uiAutomation.waitForIdle(350, 5000)
            assertTextVisibleIn(activity, timeline, "Compiler Design")
            awaitLabel("Back to now")

            // Reset clock and test explicit Back to now.
            runner.runOnMainSync { clockState.value = focusTime }
            runner.uiAutomation.waitForIdle(250, 3000)
            clickLabel("Back to now")
            eventually("timeline returned to focused window") {
                val bounds = findTagBounds(activity, "homeTimeline") ?: return@eventually false
                isTextFullyVisibleIn(activity, bounds, "Mathematics") &&
                    isTextFullyVisibleIn(activity, bounds, "Data Structures") &&
                    isTextFullyVisibleIn(activity, bounds, "Networks Lab")
            }
            assertNoLabel("Back to now")

            // TalkBack/accessibility scroll action works on homeTimeline.
            assertTrue("homeTimeline must support accessibility scroll forward", scrollNodeBySemantics(activity, "homeTimeline", 180f))
            eventually("Back to now shown after semantic scroll") { visibleNodes("Back to now").isNotEmpty() }
            clickLabel("Back to now")
            assertNoLabel("Back to now")

            // Full day renders all 7 rows in the outer scroll (single scroll owner) with Show less.
            clickLabel("Full day")
            awaitLabel("Show less")
            assertNoLabel("Full day")
            assertNoLabel("Back to now")
            assertEquals("Full day should use one vertical scroll owner", 1, countPlacedVerticalScrollables(activity))
            listOf("Chemistry", "Mathematics", "Data Structures", "Networks Lab", "Database Systems", "Operating Systems", "Compiler Design").forEach { title ->
                assertTrue("Full day must reach $title via outer scroll", scrollOuterToText(activity, title))
            }
            captureFrame(activity, "home-agenda-7class-full-day")

            // Show less collapses back to focused window and keeps calendar card visible.
            scrollOuterToTop(activity)
            clickLabel("Show less")
            awaitLabel("Full day")
            assertNoLabel("Show less")
            val restoredCalendar = awaitTagBounds(activity, "home_calendar_schedule_card")
            val restoredTimeline = awaitTagBounds(activity, "homeTimeline")
            assertTrue("Calendar must remain visible after Show less", restoredCalendar.height() > 0)
            assertTextVisibleIn(activity, restoredTimeline, "Data Structures")
            assertFalse("Compiler Design hidden again after Show less", isTextFullyVisibleIn(activity, restoredTimeline, "Compiler Design"))

            // Horizontal week paging selects another week/date; browsing another date hides Back to now.
            val pager = awaitTagBounds(activity, "home_weekly_pager")
            swipeHorizontal(pager, leftToRight = false)
            eventually("week pager changed date away from today") {
                findTagBounds(activity, "week_day_${baseDate.plusWeeks(1)}")?.isEmpty == false
            }
            assertNoLabel("Back to now")
        } finally {
            close(activity)
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun shortDayHidesExtraControlsAndEmptyDateKeepsAddExtra() {
        val db = "test-home-agenda-short.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(focusTime)) {
            error("Offline short day fixture")
        }
        val profile = Profile("fixture-agenda-short", "Sample Learner", 4)
        val courses = sevenCourses(profile.id).take(2)
        val timetable = listOf(
            TimetableEntry("tt-s-1", profile.id, courses[0].course.id, baseDate.dayOfWeek.value, 540, 590, room = "LHC 101"),
            TimetableEntry("tt-s-2", profile.id, courses[1].course.id, baseDate.dayOfWeek.value, 600, 650, room = "LHC 102"),
        )
        val emptyDate = baseDate.plusDays(1) // Tuesday with no entries -> unknown coverage
        val selected = mutableStateOf(baseDate)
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
                                requestedDate = selected.value.toEpochDay() to selected.value,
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
            awaitLabel("Chemistry")
            awaitLabel("Mathematics")
            assertNoLabel("Full day")
            assertNoLabel("Show less")
            assertNoLabel("Back to now")
            awaitLabel(app.getString(R.string.smart_add_for_date_action))

            // Switch to empty date with unknown coverage -> "No classes listed" + Add extra class preserved.
            runner.runOnMainSync { selected.value = emptyDate }
            awaitLabel("No classes listed")
            awaitLabel(app.getString(R.string.smart_add_for_date_action))
            assertNoLabel("Full day")
            assertNoLabel("Back to now")
        } finally {
            close(activity)
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun eventsBandPrioritizesExamRetainsHolidayClassAndDeduplicatesHoliday() {
        val db = "test-home-agenda-events.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(focusTime)) {
            error("Offline events fixture")
        }
        val profile = Profile("fixture-agenda-events", "Sample Learner", 4)
        val courses = sevenCourses(profile.id).take(2)
        val dayStr = baseDate.toString()
        val timetable = listOf(
            TimetableEntry("tt-hol-1", profile.id, courses[0].course.id, baseDate.dayOfWeek.value, 600, 650, room = "DES 101"),
            TimetableEntry("tt-hol-2", profile.id, courses[1].course.id, baseDate.dayOfWeek.value, 660, 710, room = "DES 102"),
        )
        val plans = listOf(
            PlanItem(profile.id, "hol-shared", PlanKind.HOLIDAY, "Foundation Day", dayStr, source = EntrySource.PORTAL),
            PlanItem(profile.id, "ev-portal-1", PlanKind.REMINDER, "Tech Symposium", dayStr, source = EntrySource.PORTAL),
            PlanItem(profile.id, "ev-portal-2", PlanKind.REMINDER, "Library Workshop", dayStr, source = EntrySource.PORTAL),
            PlanItem(profile.id, "ev-portal-3", PlanKind.REMINDER, "Alumni Talk", dayStr, source = EntrySource.PORTAL),
            PlanItem(profile.id, "ev-portal-deadline", PlanKind.DEADLINE, "Portal Report Due", dayStr, minute = 960, source = EntrySource.PORTAL),
            PlanItem(profile.id, "ev-exam-manual", PlanKind.EXAM, "Midterm Quiz", dayStr, minute = 840, endMinute = 900, location = "Exam Hall B", source = EntrySource.MANUAL),
        )
        runBlocking {
            SmartTimetableStore.saveOverride(
                app,
                SmartTimetableOverride(
                    id = "ovr-keep-hol",
                    profileId = profile.id,
                    kind = SmartOverrideKind.INCLUDE_ON_HOLIDAY,
                    sourceEntryId = timetable[0].id,
                    courseId = courses[0].course.id,
                    sourceDate = dayStr,
                    targetDate = dayStr,
                    updatedAt = 1L,
                ),
            )
        }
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
                                    plans = plans,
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

            // Initially collapsed: Exam is prioritized first with time/location, valid retained class stays active.
            awaitLabel("Midterm Quiz")
            awaitLabelContaining("Exam Hall B")
            awaitLabel("Chemistry")
            assertEquals("Foundation Day must not appear before expanding overflow", 0, visibleNodesContaining("Foundation Day").size)

            // Portal deadline shown in Due soon (homeAgenda) must NOT also appear in the calendar event band.
            val calendarBounds = awaitTagBounds(activity, "home_calendar_schedule_card")
            assertFalse("Portal deadline in Due soon must not duplicate in event band", hasVisibleTextIn(activity, calendarBounds, "Portal Report Due"))
            assertTrue("Portal deadline must appear in Due soon", scrollOuterToText(activity, "Portal Report Due"))
            val dueSoonBounds = awaitTagBounds(activity, "homeAgenda")
            assertTrue("Portal deadline must sit inside homeAgenda (Due soon)", hasVisibleTextIn(activity, dueSoonBounds, "Portal Report Due"))
            scrollOuterToTop(activity)

            // Expand event band overflow: holiday appears exactly once (not duplicated) and portal event opens details.
            clickLabel("Show 4 more")
            assertEquals("Foundation Day must not be duplicated", 1, visibleNodesContaining("Foundation Day").size)
            assertFalse("Portal deadline stays excluded from expanded event band", hasVisibleTextIn(activity, awaitTagBounds(activity, "home_calendar_schedule_card"), "Portal Report Due"))
            clickLabelContaining("Tech Symposium")
            awaitLabel(app.getString(R.string.portal_entry_readonly_event))
            clickLabel(app.getString(R.string.portal_entry_close))
            captureFrame(activity, "home-agenda-events-holiday-exam")
        } finally {
            close(activity)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun dueSoonOrdersDeadlinesExcludesOthersStaysScopedToTodayAndOpensPlanner() {
        val db = "test-home-agenda-duesoon.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(morningTime)) {
            error("Offline Due soon fixture")
        }
        val store = PortalAccountStore(app)
        val prefs = app.getSharedPreferences("home_display", Context.MODE_PRIVATE)
        val prevTarget = if (prefs.contains("attendance_target")) prefs.getInt("attendance_target", 85) else null
        var activity: MainActivity? = null
        try {
            resetStore(db)
            val account = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
            val profileA = Profile("portal-${account.id}-4", "Sample Learner", 4)
            val profileB = Profile("portal-${account.id}-3", "Sample Learner", 3)
            val nowSavedAt = fixedClock(morningTime).millis()
            val coursesA = sevenCourses(profileA.id, nowSavedAt)
            val coursesB = sevenCourses(profileB.id, nowSavedAt).take(1)
            val repo = DashboardModel.sharedRepository(app)
            val todayStr = baseDate.toString()
            val tomorrowStr = baseDate.plusDays(1).toString()
            val yesterdayStr = baseDate.minusDays(1).toString()
            runBlocking {
                repo.savePortalBatch(AcademicBatch(profileA, coursesA), nowSavedAt)
                repo.savePortalBatch(AcademicBatch(profileB, coursesB), nowSavedAt)
                DashboardModel.selectActiveProfile(app, profileA.id)
                listOf(
                    PlanItem(profileA.id, "d-overdue", PlanKind.DEADLINE, "Overdue Task", yesterdayStr),
                    PlanItem(profileA.id, "d-done", PlanKind.DEADLINE, "Completed Task", todayStr, minute = 600, completed = true),
                    PlanItem(profileA.id, "d-study", PlanKind.STUDY, "Study Block", todayStr, minute = 600),
                    PlanItem(profileA.id, "d-rem", PlanKind.REMINDER, "Hydrate Reminder", todayStr, minute = 600),
                    PlanItem(profileA.id, "d-exam", PlanKind.EXAM, "Unit Exam", todayStr, minute = 600),
                    PlanItem(profileA.id, "d-hol", PlanKind.HOLIDAY, "Local Holiday", todayStr),
                    PlanItem(profileA.id, "d-today-timed", PlanKind.DEADLINE, "Lab report", todayStr, minute = 840),
                    PlanItem(profileA.id, "d-today-untimed", PlanKind.DEADLINE, "Submit form", todayStr, minute = null),
                    PlanItem(profileA.id, "d-tomorrow", PlanKind.DEADLINE, "Quiz prep", tomorrowStr, minute = 600),
                ).forEach { repo.savePlan(profileA.id, it) }
            }
            activity = launch()
            awaitLabel("Due soon")
            awaitLabel("See all")
            val firstBounds = bounds(awaitVisible("Lab report"))
            val secondBounds = bounds(awaitVisible("Submit form"))
            assertTrue("Timed deadline today must appear before untimed deadline today", firstBounds.top < secondBounds.top)
            assertNoLabel("Quiz prep")
            listOf("Overdue Task", "Completed Task", "Study Block", "Hydrate Reminder").forEach { excluded ->
                assertNoLabel(excluded)
            }
            captureFrame(activity, "home-agenda-due-soon")

            // Selecting another date on the calendar must leave Due soon unchanged.
            val tomorrowDesc = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()).format(baseDate.plusDays(1))
            clickByDescriptionPrefix(tomorrowDesc)
            runner.uiAutomation.waitForIdle(350, 5000)
            awaitLabel("Lab report")
            awaitLabel("Submit form")

            // See all opens Planner agenda; completing Lab report removes it on return Home.
            clickLabel("See all")
            awaitLabel("To-do")
            clickLabel("Complete Lab report")
            eventually("Lab report marked completed") {
                runBlocking { repo.plans(profileA.id).first().first { it.id == "d-today-timed" }.completed }
            }
            clickTab("Home")
            awaitLabel("Due soon")
            assertNoLabel("Lab report")
            awaitLabel("Submit form")
            awaitLabel("Quiz prep")

            // Switching to empty profile clears old profile's deadlines and hides Due soon.
            runBlocking { DashboardModel.selectActiveProfile(app, profileB.id) }
            eventually("Due soon hidden on empty profile") {
                visibleNodes("Due soon").isEmpty() && visibleNodes("Submit form").isEmpty()
            }
        } finally {
            activity?.let(::close)
            if (prevTarget == null) prefs.edit().remove("attendance_target").apply()
            else prefs.edit().putInt("attendance_target", prevTarget).apply()
            store.forget()
            resetStore(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun attendanceCardShowsHealthyOverallWithBelowTargetWarningAndOverflow() {
        val db = "test-home-agenda-attendance.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(morningTime)) {
            error("Offline attendance fixture")
        }
        val store = PortalAccountStore(app)
        val prefs = app.getSharedPreferences("home_display", Context.MODE_PRIVATE)
        val prevTarget = if (prefs.contains("attendance_target")) prefs.getInt("attendance_target", 85) else null
        var activity: MainActivity? = null
        try {
            resetStore(db)
            prefs.edit().putInt("attendance_target", 75).apply()
            val account = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
            val profileId = "portal-${account.id}-4"
            val profile = Profile(profileId, "Sample Learner", 4)
            val nowSavedAt = fixedClock(morningTime).millis()
            val courses = sevenCourses(profileId, nowSavedAt)
            // Omit Mathematics (09:00-09:50) initially so adding ongoing Algorithms (09:00-09:50) below does not overlap.
            val timetable = sevenDayTimetable(profileId, courses).filterNot { it.id == "tt-7-2" }
            val repo = DashboardModel.sharedRepository(app)
            runBlocking {
                repo.savePortalBatch(AcademicBatch(profile, courses), nowSavedAt)
                DashboardModel.selectActiveProfile(app, profileId)
                timetable.forEach { repo.saveTimetableEntry(profileId, it) }
            }
            activity = launch()
            awaitLabel("Attendance")
            assertNoLabel("Classes today")
            assertNull("Benchmark bar must be removed", findTagBounds(activity, "home_attendance_progress_bar"))
            assertNull("75% tick must be removed", findTagBounds(activity, "home_attendance_tick_75"))
            assertNull("85% tick must be removed", findTagBounds(activity, "home_attendance_tick_85"))
            assertNull("Classes today count must be removed", findTagBounds(activity, "home_classes_today_count"))

            scrollOuterToText(activity, "87.4%")
            awaitLabel("Overall")
            awaitLabel("87.4%")
            val dsNameBounds = bounds(awaitVisible("Data Structures"))
            val dsPercentBounds = bounds(awaitVisible("72.5%"))
            assertTrue("Percentage must sit to the right of course name", dsPercentBounds.left >= dsNameBounds.right - 2)
            awaitLabelContaining("Below 75% target · Today at 10:00")
            captureFrame(activity, "home-agenda-attendance-single")

            // Check unified spoken description on the warning row.
            val spoken = findWarningDescription(activity, "Data Structures")
            assertNotNull("Warning row must expose a unified spoken description", spoken)
            assertTrue("Spoken description mentions 72.5%: $spoken", spoken!!.contains("72.5"))
            assertTrue("Spoken description mentions 75: $spoken", spoken.contains("75"))

            // Browsing another calendar date keeps today's attendance warning unchanged.
            scrollOuterToTop(activity)
            val tomorrowDesc = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()).format(baseDate.plusDays(1))
            clickByDescriptionPrefix(tomorrowDesc)
            scrollOuterToText(activity, "Below 75% target")
            awaitLabelContaining("Below 75% target · Today at 10:00")

            // Unscheduled lower attendance must outrank the ongoing class.
            val ongoingCourse = CourseSnapshot(
                Course(courseKey(profileId, "CS108"), profileId, "CS108", "Algorithms", CourseType.THEORY,
                    present = 14, absent = 6, conducted = 20, reportedPercent = 70.0,
                    equalWeight = true, savedAt = nowSavedAt + 10),
            )
            val additional = listOf("Logic" to 50, "Design" to 60).map { (name, percent) ->
                val code = "CS$percent"
                CourseSnapshot(Course(courseKey(profileId, code), profileId, code, name, CourseType.THEORY,
                    present = percent, absent = 100 - percent, conducted = 100,
                    reportedPercent = percent.toDouble(), equalWeight = true, savedAt = nowSavedAt + 10))
            }
            runBlocking {
                repo.savePortalBatch(AcademicBatch(profile, courses + ongoingCourse + additional), nowSavedAt + 10)
                repo.saveTimetableEntry(
                    profileId,
                    TimetableEntry("tt-algo-ongoing", profileId, ongoingCourse.course.id, baseDate.dayOfWeek.value, 540, 590, room = "ESB 201"),
                )
            }
            eventually("Three lowest subjects shown with remaining count") {
                findWarningDescription(activity, "Algorithms") != null
            }
            scrollOuterToPixels(activity, 100000)
            val warningTops = listOf("Logic", "Design", "Algorithms").map { bounds(awaitVisible(it)).top }
            assertTrue(warningTops.zipWithNext().all { (a, b) -> a < b })
            assertNull(findWarningDescription(activity, "Data Structures"))
            awaitLabelContaining("View all below target (1 more)")
            captureFrame(activity, "home-agenda-attendance-overflow")

            // Tapping View all below target opens Academics filtered to below target.
            clickLabelContaining("View all below target")
            awaitLabel("Attendance by subject")
            awaitLabel(app.getString(R.string.home_below_target_filter, 75))
            awaitLabel("Algorithms")
            awaitLabel("Data Structures")
            assertNoLabel("Networks Lab")
        } finally {
            activity?.let(::close)
            if (prevTarget == null) prefs.edit().remove("attendance_target").apply()
            else prefs.edit().putInt("attendance_target", prevTarget).apply()
            store.forget()
            resetStore(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun attendanceHandlesZeroNullAndCancelledClassWithoutMisleadingWarning() {
        val db = "test-home-agenda-att-edge.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(morningTime)) {
            error("Offline attendance edge fixture")
        }
        val profile = Profile("fixture-att-edge", "Sample Learner", 4)
        val zeroCourse = CourseSnapshot(
            Course(courseKey(profile.id, "ZR101"), profile.id, "ZR101", "Zero Subject", CourseType.THEORY,
                present = 0, absent = 5, conducted = 5, reportedPercent = 0.0,
                equalWeight = true),
        )
        val nullCourse = CourseSnapshot(
            Course(courseKey(profile.id, "NL102"), profile.id, "NL102", "Pending Subject", CourseType.THEORY,
                present = null, absent = null, conducted = null, reportedPercent = null),
        )
        val equalCourse = CourseSnapshot(
            Course(courseKey(profile.id, "EQ103"), profile.id, "EQ103", "Exact Target", CourseType.THEORY,
                present = 3, absent = 1, conducted = 4, reportedPercent = 75.0,
                equalWeight = true),
        )
        val timetable = listOf(
            TimetableEntry("tt-zr-cancel", profile.id, zeroCourse.course.id, baseDate.dayOfWeek.value, 600, 650, room = "R1"),
        )
        runBlocking {
            SmartTimetableStore.saveOverride(
                app,
                SmartTimetableOverride(
                    id = "ovr-cancel-zr",
                    profileId = profile.id,
                    kind = SmartOverrideKind.CANCELLED,
                    sourceEntryId = timetable.first().id,
                    courseId = zeroCourse.course.id,
                    sourceDate = baseDate.toString(),
                    targetDate = baseDate.toString(),
                    updatedAt = 1L,
                ),
            )
        }
        val mode = mutableStateOf(0)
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
                                    courses = if (mode.value == 0) listOf(zeroCourse, equalCourse) else listOf(nullCourse),
                                    timetable = if (mode.value == 0) timetable else emptyList(),
                                    loaded = true,
                                    accountLoaded = true,
                                ),
                                busy = false,
                                error = null,
                                today = baseDate,
                                localTime = morningTime,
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
            // Zero counts as below target (0%), exact 75% is NOT below 75%, cancelled class omits "Today at".
            awaitLabel("Zero Subject")
            awaitLabel("0%")
            assertNoLabelContaining("Today at 10:00")
            assertNoLabel("Exact Target")

            // All-null attendance shows unavailable state without misleading warning.
            runner.runOnMainSync { mode.value = 1 }
            runner.uiAutomation.waitForIdle(400, 5000)
            awaitLabel("Overall")
            awaitLabel(app.getString(R.string.agenda_unavailable))
            assertNoLabelContaining("Below 75% target")
        } finally {
            close(activity)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun scrolledIdleHomeSuppressesTitlePillWhileSyncAndErrorsRemainVisible() {
        val db = "test-home-agenda-header.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(focusTime)) {
            error("Offline header fixture")
        }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            resetStore(db)
            val account = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
            val profileId = "portal-${account.id}-4"
            val profile = Profile(profileId, "Sample Learner", 4)
            val nowSavedAt = fixedClock(focusTime).millis()
            val courses = sevenCourses(profileId, nowSavedAt)
            val timetable = sevenDayTimetable(profileId, courses)
            val repo = DashboardModel.sharedRepository(app)
            runBlocking {
                repo.savePortalBatch(AcademicBatch(profile, courses), nowSavedAt)
                DashboardModel.selectActiveProfile(app, profileId)
                timetable.forEach { repo.saveTimetableEntry(profileId, it) }
                repo.savePlan(profileId, PlanItem(profileId, "p-1", PlanKind.DEADLINE, "Lab report", baseDate.toString(), minute = 840))
            }
            val screen = launch()
            activity = screen
            val model = ViewModelProvider(screen)[DashboardModel::class.java]
            val syncLabel = app.getString(R.string.portal_sync_action)

            for (appearance in listOf(Appearance.LIGHT, Appearance.DARK)) {
                runner.runOnMainSync { model.chooseAppearance(appearance) }
                runBlocking { withTimeout(5000) { model.state.first { it.appearance == appearance } } }
                val theme = appearance.name.lowercase()
                scrollOuterToTop(screen)
                awaitVisible(app.getString(homeGreetingResource(focusTime.hour)))
                awaitVisible("Sample") { it.isHeading }
                awaitVisible(syncLabel)
                captureFrame(screen, "home-agenda-$theme-top")

                // A scrolled screenshot alone cannot detect a sync-dependent top inset.
                val greeting = awaitTagBounds(screen, "home_greeting_name")
                val calendar = awaitTagBounds(screen, "home_calendar_schedule_card")
                fun assertStationaryHome() {
                    assertEquals(greeting, awaitTagBounds(screen, "home_greeting_name"))
                    assertEquals(calendar, awaitTagBounds(screen, "home_calendar_schedule_card"))
                }
                val overlay = RefreshHandle()
                runner.runOnMainSync {
                    overlay.cancel = { model.refresh.value = null }
                    overlay.stage = PillStage.FETCHING
                    model.refresh.value = overlay
                }
                awaitLabel(app.getString(R.string.sync_pill_fetching))
                awaitTagBounds(screen, "header_cancel_sync")
                assertStationaryHome()
                captureFrame(screen, "home-agenda-$theme-sync-top")
                runner.runOnMainSync { overlay.stage = PillStage.UPDATED }
                awaitLabel(app.getString(R.string.sync_pill_updated))
                assertStationaryHome()
                runner.runOnMainSync { model.refresh.value = null }
                awaitVisible(syncLabel)
                assertStationaryHome()

                // Scroll past greeting: idle Home title pill AND its hit target must be suppressed.
                scrollOuterToPixels(screen, pixels(220))
                runner.uiAutomation.waitForIdle(350, 5000)
                assertTrue("Scrolled idle Home must not expose Home title pill", visibleNodes("Home").none { it.isHeading })
                assertFalse("Idle Home title pill must not keep an invisible clickable hit area", isTagClickable(screen, "glass_header_pill"))
                assertFalse("Home must not be a pane title", hasPaneTitle(screen, "Home"))
                assertNull("Idle Home has no title surface", findTagBounds(screen, "glass_header_pill"))
                awaitVisible(syncLabel)
                captureFrame(screen, "home-agenda-$theme-scrolled")

                // Active sync pill IS visible while scrolled.
                val handle = RefreshHandle()
                runner.runOnMainSync {
                    handle.cancel = { model.refresh.value = null }
                    handle.stage = PillStage.FETCHING
                    model.refresh.value = handle
                }
                awaitLabel(app.getString(R.string.sync_pill_fetching))
                awaitTagBounds(screen, "header_cancel_sync")
                captureFrame(screen, "home-agenda-$theme-sync")

                // Completion pill IS visible.
                runner.runOnMainSync { handle.stage = PillStage.UPDATED }
                awaitLabel(app.getString(R.string.sync_pill_updated))
                runner.runOnMainSync { model.refresh.value = null }
                eventually("After sync clears, idle Home pill hides again") {
                    !isTagClickable(screen, "glass_header_pill")
                }
                assertTrue("After sync clears, Home title pill stays absent", visibleNodes("Home").none { it.isHeading })

                // Other tabs keep their header pill when scrolled.
                clickTab("Academics")
                awaitLabel("Attendance by subject")
                scrollOuterToPixels(screen, pixels(160))
                awaitVisible("Academics") { it.isHeading }
                clickTab("Home")
                awaitVisible("Sample")
            }

            if (InstrumentationRegistry.getArguments().getString("frameRuns") == "true") {
                runFrameBenchmarks(screen)
            }
        } finally {
            activity?.let(::close)
            store.forget()
            resetStore(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun narrowLargeTextRtlAlternateAccentAndOfflineReopen() {
        val db = "test-home-agenda-a11y.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(focusTime)) {
            error("Offline a11y fixture")
        }
        val profile = Profile("fixture-agenda-a11y", "Sample Learner", 4)
        val courses = sevenCourses(profile.id)
        val timetable = sevenDayTimetable(profile.id, courses)
        val plans = listOf(PlanItem(profile.id, "d-1", PlanKind.DEADLINE, "Long assignment submission report", baseDate.toString(), minute = 840))
        val darkState = mutableStateOf(false)
        val activity = launch()
        try {
            runner.runOnMainSync {
                activity.setContent {
                    CompositionLocalProvider(
                        LocalDensity provides Density(LocalDensity.current.density, 2.0f),
                        LocalLayoutDirection provides LayoutDirection.Rtl,
                    ) {
                        DashboardTheme(darkState.value, AccentColor.TEAL) {
                            Box(Modifier.width(320.dp).background(MsritianTheme.colors.background)) {
                                Column(
                                    Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp, vertical = 16.dp),
                                ) {
                                    HomeScreen(
                                        state = DashboardState(
                                            profile = profile,
                                            profiles = listOf(profile),
                                            courses = courses,
                                            timetable = timetable,
                                            plans = plans,
                                            loaded = true,
                                            accountLoaded = true,
                                        ),
                                        busy = false,
                                        error = "Offline sync unavailable",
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
            for (dark in listOf(false, true)) {
                runner.runOnMainSync { darkState.value = dark }
                runner.uiAutomation.waitForIdle(400, 5000)
                awaitLabel("Offline sync unavailable")
                awaitLabel("Data Structures")
                assertTrue("Full day must be reachable at 2x font RTL", scrollOuterToText(activity, "Full day"))
                awaitLabel("Full day")
                assertTrue("Due soon must be reachable at 2x font RTL", scrollOuterToText(activity, "Due soon"))
                awaitLabel("Due soon")
                assertTrue("87.4% must be reachable at 2x font RTL", scrollOuterToText(activity, "87.4%"))
                awaitLabel("87.4%")
                captureFrame(activity, "home-agenda-rtl-2x-${if (dark) "dark" else "light"}")
                scrollOuterToTop(activity)
            }
        } finally {
            close(activity)
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun reducedMotionAndOfflineReopenPreserveState() {
        val db = "test-home-agenda-reduced.db"
        PortalSyncEnvironment.configureTestEnvironment(db, fixedClock(focusTime)) {
            error("Offline reduced motion fixture")
        }
        val prevScale = shell("settings get global animator_duration_scale").trim()
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            resetStore(db)
            shell("settings put global animator_duration_scale 0")
            val account = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
            val profileId = "portal-${account.id}-4"
            val profile = Profile(profileId, "Sample Learner", 4)
            val nowSavedAt = fixedClock(focusTime).millis()
            val courses = sevenCourses(profileId, nowSavedAt)
            val timetable = sevenDayTimetable(profileId, courses)
            val repo = DashboardModel.sharedRepository(app)
            runBlocking {
                repo.savePortalBatch(AcademicBatch(profile, courses), nowSavedAt)
                DashboardModel.selectActiveProfile(app, profileId)
                timetable.forEach { repo.saveTimetableEntry(profileId, it) }
                repo.savePlan(profileId, PlanItem(profileId, "rm-1", PlanKind.DEADLINE, "Project draft", baseDate.toString(), minute = 900))
            }
            activity = launch()
            awaitLabel("Data Structures")
            awaitLabel("Full day")
            clickLabel("Full day")
            awaitLabel("Show less")
            clickLabel("Show less")
            awaitLabel("Full day")
            awaitLabel("Due soon")
            awaitLabel("Project draft")

            // Offline close & reopen preserves timeline, Due soon and attendance.
            close(activity)
            activity = null
            DashboardModel.closeSharedDatabase()
            activity = launch()
            awaitLabel("Data Structures")
            awaitLabel("Due soon")
            awaitLabel("Project draft")
            scrollOuterToText(activity, "87.4%")
            awaitLabel("87.4%")
        } finally {
            activity?.let(::close)
            val restore = if (prevScale.isBlank() || prevScale == "null") "1.0" else prevScale
            shell("settings put global animator_duration_scale $restore")
            store.forget()
            resetStore(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    private fun runFrameBenchmarks(activity: MainActivity) {
        val dir = app.cacheDir.resolve("home-agenda-perf").apply { mkdirs() }
        fun measure(name: String, action: () -> Unit) {
            SystemClock.sleep(600)
            repeat(6) { i ->
                shell("dumpsys gfxinfo ${app.packageName} reset")
                action()
                SystemClock.sleep(400)
                File(dir, "frames-$name-$i.txt").writeText(shell("dumpsys gfxinfo ${app.packageName} framestats"))
            }
        }
        measure("home-busy-scroll") {
            shell("input swipe 540 1740 540 620 500")
            SystemClock.sleep(350)
            shell("input swipe 540 620 540 1740 500")
        }
        clickTab("Academics")
        awaitLabel("Attendance by subject")
        measure("academics-to-home") {
            clickTab("Home")
            runner.uiAutomation.waitForIdle(250, 3000)
            clickTab("Academics")
            runner.uiAutomation.waitForIdle(250, 3000)
        }
        clickTab("Home")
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

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(runner.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }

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

    private fun isTagClickable(activity: MainActivity, tag: String): Boolean {
        fun SemanticsNode.search(): SemanticsNode? =
            if (layoutInfo.isPlaced && config.getOrNull(SemanticsProperties.TestTag) == tag) this
            else children.firstNotNullOfOrNull { it.search() }

        var clickable = false
        runner.runOnMainSync {
            val root = composeRoot(activity.window.decorView) ?: return@runOnMainSync
            val node = root.semanticsOwner.unmergedRootSemanticsNode.search() ?: return@runOnMainSync
            clickable = node.config.getOrNull(SemanticsActions.OnClick) != null
        }
        return clickable
    }

    private fun hasPaneTitle(activity: MainActivity, expected: String): Boolean {
        fun SemanticsNode.search(): Boolean =
            (layoutInfo.isPlaced && config.getOrNull(SemanticsProperties.PaneTitle) == expected) ||
                children.any { it.search() }
        var found = false
        runner.runOnMainSync {
            val root = composeRoot(activity.window.decorView) ?: return@runOnMainSync
            found = root.semanticsOwner.unmergedRootSemanticsNode.search()
        }
        return found
    }

    private fun findWarningDescription(activity: MainActivity, courseName: String): String? {
        fun SemanticsNode.search(): SemanticsNode? {
            if (!layoutInfo.isPlaced) return null
            val desc = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
            if (desc.contains(courseName)) return this
            return children.firstNotNullOfOrNull { it.search() }
        }
        var found: String? = null
        runner.runOnMainSync {
            val root = composeRoot(activity.window.decorView) ?: return@runOnMainSync
            val node = root.semanticsOwner.rootSemanticsNode.search() ?: return@runOnMainSync
            found = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
        }
        return found
    }

    private fun countPlacedVerticalScrollables(activity: MainActivity): Int {
        fun SemanticsNode.count(): Int {
            if (!layoutInfo.isPlaced) return 0
            val self = if (config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null) 1 else 0
            return self + children.sumOf { it.count() }
        }
        var count = 0
        runner.runOnMainSync {
            val root = composeRoot(activity.window.decorView) ?: return@runOnMainSync
            count = root.semanticsOwner.unmergedRootSemanticsNode.count()
        }
        return count
    }

    private fun scrollNodeBySemantics(activity: MainActivity, tag: String, dy: Float): Boolean {
        fun SemanticsNode.search(): SemanticsNode? =
            if (layoutInfo.isPlaced && config.getOrNull(SemanticsProperties.TestTag) == tag) this
            else children.firstNotNullOfOrNull { it.search() }
        var ok = false
        runner.runOnMainSync {
            val root = composeRoot(activity.window.decorView) ?: return@runOnMainSync
            val container = root.semanticsOwner.unmergedRootSemanticsNode.search() ?: return@runOnMainSync
            fun SemanticsNode.scrollable(): SemanticsNode? =
                if (config.getOrNull(SemanticsActions.ScrollBy) != null && config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null) this
                else children.firstNotNullOfOrNull { it.scrollable() }
            val scrollable = container.scrollable() ?: return@runOnMainSync
            ok = scrollable.config[SemanticsActions.ScrollBy].action?.invoke(0f, dy) == true
        }
        return ok
    }

    private fun scrollOuterToPixels(activity: MainActivity, targetPx: Int) {
        fun SemanticsNode.scrollables(): Sequence<SemanticsNode> = sequence {
            if (!layoutInfo.isPlaced) return@sequence
            if (config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null) yield(this@scrollables)
            children.forEach { yieldAll(it.scrollables()) }
        }
        eventually("outer scroll to $targetPx") {
            var settled = false
            runner.runOnMainSync {
                val root = composeRoot(activity.window.decorView)?.semanticsOwner?.unmergedRootSemanticsNode
                    ?: return@runOnMainSync
                val page = root.scrollables().maxByOrNull {
                    it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
                } ?: return@runOnMainSync
                val range = page.config[SemanticsProperties.VerticalScrollAxisRange]
                val clamped = targetPx.toFloat().coerceIn(0f, range.maxValue())
                val delta = clamped - range.value()
                if (abs(delta) <= 2f) settled = true
                else page.config[SemanticsActions.ScrollBy].action?.invoke(0f, delta)
            }
            settled
        }
    }

    private fun scrollOuterToTop(activity: MainActivity) = scrollOuterToPixels(activity, 0)

    private fun scrollOuterToText(activity: MainActivity, label: String): Boolean {
        if (visibleNodesContaining(label).isNotEmpty()) return true
        repeat(8) {
            var moved = false
            runner.runOnMainSync {
                val root = composeRoot(activity.window.decorView)?.semanticsOwner?.unmergedRootSemanticsNode
                    ?: return@runOnMainSync
                fun SemanticsNode.scrollables(): Sequence<SemanticsNode> = sequence {
                    if (!layoutInfo.isPlaced) return@sequence
                    if (config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null) yield(this@scrollables)
                    children.forEach { yieldAll(it.scrollables()) }
                }
                val page = root.scrollables().maxByOrNull {
                    it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
                } ?: return@runOnMainSync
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

    private fun isTextFullyVisibleIn(activity: MainActivity, container: Rect, label: String): Boolean =
        visibleNodesContaining(label).any { node ->
            val b = bounds(node)
            !b.isEmpty && b.top >= container.top - 4 && b.bottom <= container.bottom + 4
        }

    private fun hasVisibleTextIn(activity: MainActivity, container: Rect, label: String): Boolean =
        visibleNodesContaining(label).any { node ->
            val b = bounds(node)
            !b.isEmpty && Rect.intersects(container, b)
        }

    private fun awaitVisibleIn(activity: MainActivity, container: Rect, label: String): AccessibilityNodeInfo {
        var found: AccessibilityNodeInfo? = null
        eventually("visible '$label' inside $container") {
            found = visibleNodesContaining(label).firstOrNull { Rect.intersects(container, bounds(it)) }
            found != null
        }
        return checkNotNull(found)
    }

    private fun assertTextVisibleIn(activity: MainActivity, container: Rect, label: String) {
        eventually("'$label' fully visible inside $container") {
            isTextFullyVisibleIn(activity, container, label)
        }
    }

    private fun awaitVisible(
        label: String,
        predicate: (AccessibilityNodeInfo) -> Boolean = { true },
    ): AccessibilityNodeInfo {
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

    private fun assertNoLabelContaining(fragment: String) {
        runner.uiAutomation.waitForIdle(200, 1500)
        assertTrue("Expected no visible node containing '$fragment'", visibleNodesContaining(fragment).isEmpty())
    }

    private fun clickLabel(label: String) {
        val node = awaitVisible(label)
        val target = generateSequence(node) { it.parent }.first { it.isEnabled && it.isClickable }
        tapCenter(bounds(target))
    }

    private fun clickLabelContaining(fragment: String) {
        val node = awaitLabelContaining(fragment)
        val target = generateSequence(node) { it.parent }.first { it.isEnabled && it.isClickable }
        tapCenter(bounds(target))
    }

    private fun clickTab(label: String) {
        val node = awaitVisible(label) { !it.isHeading }
        val target = generateSequence(node) { it.parent }.first { it.isEnabled && it.isClickable }
        tapCenter(bounds(target))
    }

    private fun clickByDescriptionPrefix(prefix: String) {
        val deadline = SystemClock.elapsedRealtime() + 5_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            val match = visibleNodesContaining(prefix).firstOrNull {
                it.contentDescription?.toString()?.startsWith(prefix) == true
            }
            if (match != null) {
                val target = generateSequence(match) { it.parent }.first { it.isEnabled && it.isClickable }
                check(target.performAction(AccessibilityAction.ACTION_CLICK.id)) { "Failed click on $prefix" }
                return
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("Missing node with description prefix '$prefix'")
    }

    private fun bounds(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)

    private fun tapCenter(hit: Rect) {
        val start = SystemClock.uptimeMillis()
        MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, hit.exactCenterX(), hit.exactCenterY(), 0).also {
            it.source = InputDevice.SOURCE_TOUCHSCREEN
            try { runner.sendPointerSync(it) } finally { it.recycle() }
        }
        SystemClock.sleep(50)
        MotionEvent.obtain(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, hit.exactCenterX(), hit.exactCenterY(), 0).also {
            it.source = InputDevice.SOURCE_TOUCHSCREEN
            try { runner.sendPointerSync(it) } finally { it.recycle() }
        }
    }

    private fun swipeVertical(area: Rect, up: Boolean, fraction: Float = 0.8f) {
        val x = area.centerX()
        val inset = (area.height() * (1f - fraction) / 2f).roundToInt().coerceAtLeast(8)
        val y1 = if (up) area.bottom - inset else area.top + inset
        val y2 = if (up) area.top + inset else area.bottom - inset
        shell("input swipe $x $y1 $x $y2 320")
    }

    private fun swipeHorizontal(area: Rect, leftToRight: Boolean) {
        val y = area.centerY()
        val x1 = if (leftToRight) area.left + 40 else area.right - 40
        val x2 = if (leftToRight) area.right - 40 else area.left + 40
        shell("input swipe $x1 $y $x2 $y 300")
    }

    private fun eventually(description: String, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 6_000L
        do {
            if (predicate()) return
            SystemClock.sleep(80)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Timed out waiting for $description")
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
            val dir = app.cacheDir.resolve("home-agenda-frames")
            check(dir.isDirectory || dir.mkdirs())
            dir.resolve("$name.png").outputStream().use {
                check(output.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            output.recycle()
        }
    }
}
