package dev.msritian.widget

import dev.msritian.data.Assessment
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.DEMO_PROFILE
import dev.msritian.data.EntrySource
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.SmartOverrideKind
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.TimetableEntry
import dev.msritian.data.TimelineStatus
import dev.msritian.data.buildSmartTimetableIndex
import dev.msritian.data.courseKey
import dev.msritian.data.entryOverrideId
import dev.msritian.data.resolveSmartDaySchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class HomeWidgetPolicyTest {
    @org.junit.Test fun ordinaryUpdatesPreserveDeadlinesAndExhaustion() {
        var retry = nextWidgetRetry(null, 0, 100)
        org.junit.Assert.assertEquals(WidgetRetry(1, 60100), retry)
        for (index in 1..4) {
            org.junit.Assert.assertEquals(retry, nextWidgetRetry(retry, 0, retry.deadline + 1))
            retry = nextWidgetRetry(retry, index, retry.deadline)
        }
        org.junit.Assert.assertEquals(WidgetRetry(4, 0), retry)
        org.junit.Assert.assertEquals(retry, nextWidgetRetry(retry, 0, 9999999))
    }

    @Test fun unlockedReadFailureHidesDataWithoutAnUnlockPrompt() {
        val display = formatHomeWidgetDisplayModel(HomeWidgetSnapshot.ReadError)
        assertTrue(display.rows.isEmpty())
        assertNull(display.compactCard)
        assertTrue(display.showPrivacyNotice)
        assertEquals("Open MSRITian", display.compactEmptySubtitle)
        assertEquals("Open MSRITian to refresh.", display.emptySubtitle)
    }

    @Test
    fun legacyLayoutUsesTheListBreakpointAndHandlesPartialLauncherOptions() {
        assertTrue(legacyWidgetCompact(110, 300))
        assertTrue(legacyWidgetCompact(199, 300))
        assertFalse(legacyWidgetCompact(200, 110))
        assertFalse(legacyWidgetCompact(300, 110))
        assertTrue(legacyWidgetCompact(0, 160))
        assertFalse(legacyWidgetCompact(0, 250))
        assertFalse(legacyWidgetCompact(0, 0))
    }

    private val accountA = "a".repeat(32)
    private val accountB = "b".repeat(32)
    private val zone = ZoneId.of("Asia/Kolkata")
    private val friday = LocalDate.of(2026, 12, 18) // Friday
    private val midMorning = LocalDateTime.of(2026, 12, 18, 11, 20)

    private fun portalProfile(account: String, semester: Int) = Profile(
        id = "portal-$account-$semester",
        name = "Synthetic Student PrivateName",
        semester = semester,
        section = "A",
        demo = false,
        branch = "CS",
    )

    private fun sampleCourse(profileId: String, code: String, name: String) = Course(
        id = courseKey(profileId, code),
        profileId = profileId,
        code = code,
        name = name,
        type = CourseType.THEORY,
        present = 18,
        conducted = 20,
        reportedPercent = 90.0,
        threshold = 85.0,
        equalWeight = true,
        finalCie = 42.0,
        maxCie = 50.0,
    )

    @Test
    fun lockSignoutAndMissingSemesterHideAllAcademicDetails() {
        val profile = portalProfile(accountA, 4)

        val locked = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = true,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = emptyList(),
            timetable = emptyList(),
            plans = emptyList(),
            today = friday,
            now = midMorning,
            zoneId = zone,
        )
        assertEquals(HomeWidgetSnapshot.DeviceLocked, locked)
        val lockedDisplay = formatHomeWidgetDisplayModel(locked, Locale.US)
        assertTrue(lockedDisplay.showPrivacyNotice)
        assertFalse(lockedDisplay.showChevrons)
        assertEquals("Details hidden", lockedDisplay.emptyTitle)
        assertFalse(lockedDisplay.emptySubtitle.orEmpty().contains("PrivateName"))
        assertTrue(lockedDisplay.rows.isEmpty())
        assertNull(lockedDisplay.compactCard)

        val signedOut = buildHomeWidgetSnapshot(
            accountId = null,
            accountLockedOrError = false,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = emptyList(),
            timetable = emptyList(),
            plans = emptyList(),
            today = friday,
            now = midMorning,
            zoneId = zone,
        )
        assertEquals(HomeWidgetSnapshot.SignedOut, signedOut)
        val signedOutDisplay = formatHomeWidgetDisplayModel(signedOut, Locale.US)
        assertTrue(signedOutDisplay.showPrivacyNotice)
        assertFalse(signedOutDisplay.showChevrons)
        assertEquals("Not signed in", signedOutDisplay.emptyTitle)

        val unsynced = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = emptyList(),
            selectedProfileId = null,
            courses = emptyList(),
            timetable = emptyList(),
            plans = emptyList(),
            today = friday,
            now = midMorning,
            zoneId = zone,
        ) as HomeWidgetSnapshot.TimetableDay
        assertFalse(unsynced.hasSyncedSemester)
        val unsyncedDisplay = formatHomeWidgetDisplayModel(unsynced, Locale.US)
        assertFalse(unsyncedDisplay.showPrivacyNotice)
        assertFalse(unsyncedDisplay.showChevrons)
        assertEquals("No synced semester", unsyncedDisplay.emptyTitle)
    }

    @Test
    fun timetableSnapshotIsolatesAccountsOmitsMarksAndAssignsTimelineStatuses() {
        val profile = portalProfile(accountA, 4)
        val foreign = portalProfile(accountB, 5)
        val demo = Profile(DEMO_PROFILE, "Demo", 6, demo = true)
        val osCourse = sampleCourse(profile.id, "CS301", "Operating Systems")
        val dbmsCourse = sampleCourse(profile.id, "CSL302", "DBMS Lab")
        val maCourse = sampleCourse(profile.id, "MA301", "Linear Algebra")
        val ecCourse = sampleCourse(profile.id, "EC305", "Microcontrollers")

        val courses = listOf(osCourse, dbmsCourse, maCourse, ecCourse).map { course ->
            CourseSnapshot(
                course = course,
                assessments = listOf(
                    Assessment(course.id, "cie1", "CIE 1", "Test", Publication.PUBLISHED, 42.0, 50.0),
                ),
            )
        }
        val timetable = listOf(
            TimetableEntry(
                id = "tt-past",
                profileId = profile.id,
                courseId = osCourse.id,
                dayOfWeek = friday.dayOfWeek.value,
                startMinute = 8 * 60 + 30,
                endMinute = 9 * 60 + 30,
                room = "Room 304",
                source = EntrySource.MANUAL,
            ),
            TimetableEntry(
                id = "tt-now",
                profileId = profile.id,
                courseId = dbmsCourse.id,
                dayOfWeek = friday.dayOfWeek.value,
                startMinute = 11 * 60,
                endMinute = 13 * 60,
                room = "Lab 2",
                batch = "Batch 1",
                source = EntrySource.MANUAL,
            ),
            TimetableEntry(
                id = "tt-next",
                profileId = profile.id,
                courseId = maCourse.id,
                dayOfWeek = friday.dayOfWeek.value,
                startMinute = 14 * 60,
                endMinute = 15 * 60,
                room = null,
                batch = null,
                source = EntrySource.MANUAL,
            ),
            TimetableEntry(
                id = "tt-up",
                profileId = profile.id,
                courseId = ecCourse.id,
                dayOfWeek = friday.dayOfWeek.value,
                startMinute = 15 * 60,
                endMinute = 16 * 60,
                room = "Room 118",
                source = EntrySource.MANUAL,
            ),
            TimetableEntry(
                id = "tt-foreign",
                profileId = foreign.id,
                courseId = courseKey(foreign.id, "CS501"),
                dayOfWeek = friday.dayOfWeek.value,
                startMinute = 10 * 60,
                endMinute = 11 * 60,
                room = "Foreign 101",
                source = EntrySource.MANUAL,
            ),
        )
        val plans = listOf(
            PlanItem(profile.id, "p1", PlanKind.REMINDER, "Secret task", friday.toString(), completed = false, source = EntrySource.MANUAL),
        )

        val snapshot = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = listOf(foreign, demo, profile),
            selectedProfileId = foreign.id, // foreign selection must be ignored
            courses = courses,
            timetable = timetable,
            plans = plans,
            today = friday,
            now = midMorning,
            zoneId = zone,
        ) as HomeWidgetSnapshot.TimetableDay

        assertTrue(snapshot.hasSyncedSemester)
        assertEquals(friday, snapshot.selectedDate)
        assertEquals(listOf("CS301", "CSL302", "MA301", "EC305"), snapshot.classes.map { it.courseCode })
        assertEquals(
            listOf(TimelineStatus.PAST, TimelineStatus.IN_PROGRESS, TimelineStatus.NEXT, TimelineStatus.UPCOMING),
            snapshot.classes.map { it.status },
        )

        val display = formatHomeWidgetDisplayModel(snapshot, Locale.US)
        assertEquals("Today", display.headerDayLabel)
        assertEquals("Fri, 18 Dec", display.headerDateText)
        assertTrue(display.showChevrons)
        assertTrue(display.canStepPrev)
        assertTrue(display.canStepNext)
        assertEquals(1, display.scrollTargetIndex)

        assertTrue(display.rows[0].isDimmed)
        assertNull(display.rows[0].statusLabel)
        assertEquals("Room 304", display.rows[0].subtitle)

        assertTrue(display.rows[1].isLive)
        assertEquals("Now", display.rows[1].statusLabel)
        assertEquals("Batch 1 · Lab 2", display.rows[1].subtitle)
        assertEquals("11:00", display.rows[1].startTimeText)
        assertEquals("13:00", display.rows[1].endTimeText)

        assertFalse(display.rows[2].isDimmed)
        assertFalse(display.rows[2].isLive)
        assertNull(display.rows[2].subtitle)

        // Compact 2x2 single card picks NOW and counts remaining classes.
        val compact = requireNotNull(display.compactCard)
        assertEquals("NOW", compact.kickerText)
        assertEquals("DBMS Lab", compact.courseName)
        assertEquals("11:00–13:00 · Lab 2", compact.detailText)
        assertEquals("+2 more today", compact.footerText)

        // Ensure no attendance, marks, or student name leaks into display strings.
        val joined = listOfNotNull(
            display.headerDayLabel,
            display.headerDateText,
            compact.courseName,
            compact.detailText,
            compact.footerText,
        ).joinToString(" ") + " " + display.rows.joinToString(" ") {
            "${it.courseName} ${it.subtitle.orEmpty()} ${it.startTimeText} ${it.endTimeText}"
        }
        assertFalse(joined.contains("PrivateName"))
        assertFalse(joined.contains("90"))
        assertFalse(joined.contains("42"))
        assertFalse(joined.contains("below", ignoreCase = true))
        assertFalse(joined.contains("attendance", ignoreCase = true))
        assertFalse(joined.contains("Secret task"))
    }

    @Test
    fun selectedDateResolutionClampsOffsetAndRespectsHolidayAndCancelledOverrides() {
        val profile = portalProfile(accountA, 4)
        val osCourse = sampleCourse(profile.id, "CS301", "Operating Systems")
        val maCourse = sampleCourse(profile.id, "MA301", "Linear Algebra")
        val courses = listOf(
            CourseSnapshot(osCourse),
            CourseSnapshot(maCourse),
        )
        val saturday = friday.plusDays(1)
        val thursday = friday.minusDays(1)
        val timetable = listOf(
            TimetableEntry(
                id = "tt-thu",
                profileId = profile.id,
                courseId = osCourse.id,
                dayOfWeek = thursday.dayOfWeek.value,
                startMinute = 9 * 60,
                endMinute = 10 * 60,
                room = "Room 304",
                source = EntrySource.MANUAL,
            ),
            TimetableEntry(
                id = "tt-fri",
                profileId = profile.id,
                courseId = maCourse.id,
                dayOfWeek = friday.dayOfWeek.value,
                startMinute = 9 * 60,
                endMinute = 10 * 60,
                room = "Room 210",
                source = EntrySource.MANUAL,
            ),
            TimetableEntry(
                id = "tt-sat",
                profileId = profile.id,
                courseId = osCourse.id,
                dayOfWeek = saturday.dayOfWeek.value,
                startMinute = 10 * 60,
                endMinute = 11 * 60,
                source = EntrySource.MANUAL,
            ),
        )

        // Offset clamps below -1 and shows yesterday's classes at 45% opacity in list.
        val yesterdaySnap = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = courses,
            timetable = timetable,
            plans = emptyList(),
            today = friday,
            now = midMorning,
            dayOffset = -5,
            zoneId = zone,
        ) as HomeWidgetSnapshot.TimetableDay
        assertEquals(TIMETABLE_WIDGET_MIN_DAY_OFFSET, yesterdaySnap.dayOffset)
        assertEquals(thursday, yesterdaySnap.selectedDate)
        val yesterdayDisplay = formatHomeWidgetDisplayModel(yesterdaySnap, Locale.US)
        assertEquals("Thursday", yesterdayDisplay.headerDayLabel)
        assertEquals("Thu, 17 Dec", yesterdayDisplay.headerDateText)
        assertFalse(yesterdayDisplay.canStepPrev)
        assertTrue(yesterdayDisplay.canStepNext)
        assertEquals(1, yesterdayDisplay.rows.size)
        assertTrue(yesterdayDisplay.rows[0].isDimmed)

        // Offset clamps above +6.
        val maxFutureSnap = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = courses,
            timetable = timetable,
            plans = emptyList(),
            today = friday,
            now = midMorning,
            dayOffset = 12,
            zoneId = zone,
        ) as HomeWidgetSnapshot.TimetableDay
        assertEquals(TIMETABLE_WIDGET_MAX_DAY_OFFSET, maxFutureSnap.dayOffset)
        assertEquals(friday.plusDays(6), maxFutureSnap.selectedDate)
        val maxFutureDisplay = formatHomeWidgetDisplayModel(maxFutureSnap, Locale.US)
        assertTrue(maxFutureDisplay.canStepPrev)
        assertFalse(maxFutureDisplay.canStepNext)

        // Holiday on selected date shows Holiday + title.
        val holidayPlans = listOf(
            PlanItem(
                profileId = profile.id,
                id = "hol-1",
                kind = PlanKind.HOLIDAY,
                title = "Founder's Day",
                date = saturday.toString(),
                completed = false,
                source = EntrySource.PORTAL,
            ),
        )
        val holidaySnap = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = courses,
            timetable = timetable,
            plans = holidayPlans,
            today = friday,
            now = midMorning,
            dayOffset = 1,
            zoneId = zone,
        ) as HomeWidgetSnapshot.TimetableDay
        val holidayDisplay = formatHomeWidgetDisplayModel(holidaySnap, Locale.US)
        assertEquals("Saturday", holidayDisplay.headerDayLabel)
        assertTrue(holidayDisplay.rows.isEmpty())
        assertEquals("Holiday", holidayDisplay.emptyTitle)
        assertEquals("Founder's Day", holidayDisplay.emptySubtitle)
        assertEquals("Holiday", holidayDisplay.compactEmptyTitle)
        assertEquals("Founder's Day", holidayDisplay.compactEmptySubtitle)

        // Cancelled override removes class and displays "No classes".
        val cancelOverride = SmartTimetableOverride(
            id = entryOverrideId(profile.id, "tt-fri", friday.toString()),
            profileId = profile.id,
            kind = SmartOverrideKind.CANCELLED,
            sourceEntryId = "tt-fri",
            courseId = maCourse.id,
            sourceDate = friday.toString(),
            targetDate = friday.toString(),
            updatedAt = 1_000L,
        )
        val cancelledSnap = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = courses,
            timetable = timetable,
            plans = emptyList(),
            today = friday,
            now = midMorning,
            overrides = listOf(cancelOverride),
            dayOffset = 0,
            zoneId = zone,
        )
        val cancelledDisplay = formatHomeWidgetDisplayModel(cancelledSnap, Locale.US)
        assertTrue(cancelledDisplay.rows.isEmpty())
        assertEquals("No classes", cancelledDisplay.emptyTitle)
        assertEquals("No classes", cancelledDisplay.compactEmptyTitle)
    }

    @Test
    fun doneForTodayAppliesToBothStandardAndCompactAndNextRefreshTracksBoundaries() {
        val profile = portalProfile(accountA, 4)
        val osCourse = sampleCourse(profile.id, "CS301", "Operating Systems")
        val maCourse = sampleCourse(profile.id, "MA301", "Linear Algebra")
        val tt = listOf(
            TimetableEntry(
                id = "tt-1",
                profileId = profile.id,
                courseId = osCourse.id,
                dayOfWeek = friday.dayOfWeek.value,
                startMinute = 9 * 60,
                endMinute = 10 * 60,
                room = "Room 101",
                source = EntrySource.MANUAL,
            ),
            TimetableEntry(
                id = "tt-2",
                profileId = profile.id,
                courseId = maCourse.id,
                dayOfWeek = friday.dayOfWeek.value,
                startMinute = 11 * 60,
                endMinute = 12 * 60,
                room = "Room 202",
                source = EntrySource.MANUAL,
            ),
        )
        val courses = listOf(CourseSnapshot(osCourse), CourseSnapshot(maCourse))

        // After all classes on today have ended (18:00), both 4x2 list and 2x2 show "Done for today".
        val evening = LocalDateTime.of(2026, 12, 18, 18, 0)
        val eveningSnap = buildHomeWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = courses,
            timetable = tt,
            plans = emptyList(),
            today = friday,
            now = evening,
            zoneId = zone,
        ) as HomeWidgetSnapshot.TimetableDay
        val eveningDisplay = formatHomeWidgetDisplayModel(eveningSnap, Locale.US)
        assertTrue(eveningDisplay.rows.isEmpty())
        assertEquals("Done for today", eveningDisplay.emptyTitle)
        assertNull(eveningDisplay.compactCard)
        assertEquals("Done for today", eveningDisplay.compactEmptyTitle)

        // Verify nextRefreshAtMillis selects next class start -> class end -> next start -> midnight.
        val index = buildSmartTimetableIndex(
            entries = tt,
            coursesById = mapOf(osCourse.id to osCourse, maCourse.id to maCourse),
            plans = emptyList(),
            overrides = emptyList(),
            profileId = profile.id,
        )
        fun millisAt(hour: Int, minute: Int) =
            LocalDateTime.of(2026, 12, 18, hour, minute).atZone(zone).toInstant().toEpochMilli()

        val morningTime = LocalDateTime.of(2026, 12, 18, 8, 30)
        assertEquals(
            millisAt(9, 0),
            computeNextTimetableWidgetRefreshMillis(
                friday,
                morningTime,
                resolveSmartDaySchedule(friday, morningTime, index),
                zone,
            ),
        )
        val inFirstTime = LocalDateTime.of(2026, 12, 18, 9, 30)
        assertEquals(
            millisAt(10, 0),
            computeNextTimetableWidgetRefreshMillis(
                friday,
                inFirstTime,
                resolveSmartDaySchedule(friday, inFirstTime, index),
                zone,
            ),
        )
        val midnightMillis = friday.plusDays(1).atStartOfDay().atZone(zone).toInstant().toEpochMilli()
        assertEquals(midnightMillis, eveningSnap.nextRefreshAtMillis)
    }

    @Test
    fun policyModelHasNoAttendanceFields() {
        val snapshotProps = HomeWidgetSnapshot.TimetableDay::class.java.declaredFields.map { it.name.lowercase() }
        val displayProps = HomeWidgetDisplayModel::class.java.declaredFields.map { it.name.lowercase() }
        val forbidden = listOf("attendance", "percent", "below", "attendancetarget", "pooled", "openplans", "coursecount")
        for (term in forbidden) {
            assertFalse("Snapshot must not contain $term", snapshotProps.any { term in it })
            assertFalse("DisplayModel must not contain $term", displayProps.any { term in it })
        }
    }

    @org.junit.Test fun hiddenWidgetRetriesAreBounded() {
        org.junit.Assert.assertEquals(listOf(1L, 5L, 15L, 30L),
            (0..100).mapNotNull(::widgetRetryDelay).map { it / 60_000 })
        org.junit.Assert.assertNull(widgetRetryDelay(-1))
    }
}
