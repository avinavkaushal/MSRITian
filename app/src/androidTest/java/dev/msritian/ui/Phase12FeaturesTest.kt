package dev.msritian.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.msritian.credits.CreditsGpaStore
import dev.msritian.data.SmartTimetableStore
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.SmartOverrideKind
import dev.msritian.data.entryOverrideId
import dev.msritian.portal.PortalSyncEnvironment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.backup.BackupException
import dev.msritian.backup.LocalBackupStorage
import dev.msritian.data.AcademicBatch
import dev.msritian.data.AcademicDatabase
import dev.msritian.data.AcademicRepository
import dev.msritian.data.Assessment
import dev.msritian.data.AttendanceSlot
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.DEMO_PROFILE
import dev.msritian.data.EntrySource
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.TimetableEntry
import dev.msritian.data.TimelineStatus
import dev.msritian.data.courseKey
import dev.msritian.data.observeAccountSemesterHistory
import dev.msritian.data.portalPlanItemId
import dev.msritian.export.AndroidPdfExporter
import dev.msritian.export.PdfReportOptions
import dev.msritian.widget.HomeWidgetManager
import dev.msritian.widget.HomeWidgetSnapshot
import dev.msritian.widget.MsritianHomeWidgetProvider
import dev.msritian.widget.TIMETABLE_WIDGET_MIN_DAY_OFFSET
import dev.msritian.widget.TimetableWidgetActionReceiver
import dev.msritian.widget.TimetableWidgetClass
import dev.msritian.widget.TimetableWidgetOffsetStore
import dev.msritian.widget.TimetableWidgetService
import dev.msritian.widget.TodoWidgetActionActivity
import dev.msritian.widget.TodoWidgetActionReceiver
import dev.msritian.widget.TodoWidgetItem
import dev.msritian.widget.TodoWidgetProvider
import dev.msritian.widget.TodoWidgetService
import dev.msritian.widget.TodoWidgetSnapshot
import dev.msritian.widget.formatHomeWidgetDisplayModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class Phase12FeaturesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixedClock = Clock.fixed(Instant.parse("2026-09-10T09:00:00Z"), ZoneOffset.UTC)
    private val syntheticUsnA = "1MS24ZZ001"
    private val syntheticUsnB = "1MS24ZZ002"
    private val accountA = accountIdForUsn(syntheticUsnA)
    private val accountB = accountIdForUsn(syntheticUsnB)

    private fun accountIdForUsn(usn: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(usn.toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { "%02x".format(Locale.ROOT, it) }

    private suspend fun seedAccountSemester(
        db: AcademicDatabase,
        repo: AcademicRepository,
        accountId: String,
        semester: Int,
        courseCode: String = "CS401",
    ): Profile {
        val profile = Profile(
            id = "portal-$accountId-$semester",
            name = "Synthetic Student",
            semester = semester,
            section = "A",
            demo = false,
            branch = "CS",
        )
        val cid = courseKey(profile.id, courseCode)
        val course = Course(
            id = cid,
            profileId = profile.id,
            code = courseCode,
            name = "Synthetic Course $courseCode",
            type = CourseType.THEORY,
            present = 18,
            absent = 2,
            conducted = 20,
            reportedPercent = 90.0,
            threshold = 85.0,
            equalWeight = true,
            finalCie = 0.0,
            maxCie = 40.0,
            sourceDate = "2026-09-10",
        )
        val snapshot = CourseSnapshot(
            course = course,
            assessments = listOf(
                Assessment(cid, "cie1", "CIE 1", "CIE", Publication.PUBLISHED, 0.0, 20.0, 12.0),
            ),
            slots = listOf(
                AttendanceSlot(cid, "2026-09-07", 540, 595, present = true),
            ),
        )
        val tt = TimetableEntry(
            id = "tt-manual-$semester-$courseCode",
            profileId = profile.id,
            courseId = cid,
            dayOfWeek = 1,
            startMinute = 540,
            endMinute = 595,
            source = EntrySource.MANUAL,
        )
        val personalPlan = PlanItem(
            profileId = profile.id,
            id = "plan-personal-$semester",
            kind = PlanKind.REMINDER,
            title = "Synthetic preparation",
            date = "2026-09-12",
            courseId = cid,
            completed = false,
            source = EntrySource.MANUAL,
        )
        val portalHoliday = PlanItem(
            profileId = profile.id,
            id = portalPlanItemId("synthetic-$accountId-$semester-holiday-2026-09-16"),
            kind = PlanKind.HOLIDAY,
            title = "Academic Holiday",
            date = "2026-09-16",
            completed = false,
            source = EntrySource.PORTAL,
        )
        repo.applyBatch(
            AcademicBatch(
                profile = profile,
                courses = listOf(snapshot),
            ),
        )
        repo.saveTimetableEntry(profile.id, tt)
        repo.savePlan(profile.id, personalPlan)
        db.academicDao().upsertPlans(listOf(portalHoliday))
        return profile
    }

    @Test
    fun widgetRendersTimetableRowsCompactAndClearsOnSignOut() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val parent = android.widget.FrameLayout(context)
            val friday = LocalDate.of(2026, 12, 18)
            val snap = HomeWidgetSnapshot.TimetableDay(
                hasSyncedSemester = true,
                today = friday,
                selectedDate = friday,
                dayOffset = 0,
                classes = listOf(
                    TimetableWidgetClass("1", "CS301", "Operating Systems", 510, 570, null, "Room 304", TimelineStatus.PAST),
                    TimetableWidgetClass("2", "CSL302", "DBMS Lab", 660, 780, "Batch 1", "Lab 2", TimelineStatus.IN_PROGRESS),
                    TimetableWidgetClass("3", "MA301", "Linear Algebra", 840, 900, null, "Room 210", TimelineStatus.NEXT),
                ),
                isHoliday = false,
                holidayTitle = null,
            )
            val display = formatHomeWidgetDisplayModel(snap, Locale.US)
            HomeWidgetManager.applyPreview(parent, display)
            val view = parent.getChildAt(0)
            val density = context.resources.displayMetrics.density
            fun exact(dp: Int) = android.view.View.MeasureSpec.makeMeasureSpec(
                (dp * density).toInt(), android.view.View.MeasureSpec.EXACTLY,
            )
            view.measure(exact(320), exact(204))
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)

            assertEquals("Today", view.findViewById<android.widget.TextView>(dev.msritian.R.id.widget_header_day).text.toString())
            assertEquals("Fri, 18 Dec", view.findViewById<android.widget.TextView>(dev.msritian.R.id.widget_header_date).text.toString())
            val list = view.findViewById<android.widget.ListView>(dev.msritian.R.id.widget_timetable_list)
            assertEquals(android.view.View.VISIBLE, list.visibility)
            assertEquals(3, list.adapter.count)

            // Disabled chevron path (offset -1) and dimmed row binding must apply cleanly in RemoteViews.
            val prevMinDisplay = formatHomeWidgetDisplayModel(
                snap.copy(dayOffset = TIMETABLE_WIDGET_MIN_DAY_OFFSET),
                Locale.US,
            )
            HomeWidgetManager.applyPreview(parent, prevMinDisplay)
            assertFalse(view.findViewById<android.view.View>(dev.msritian.R.id.widget_prev_day).isEnabled)
            assertTrue(view.findViewById<android.view.View>(dev.msritian.R.id.widget_next_day).isEnabled)
            HomeWidgetManager.buildRemoteViewsForWidget(context, 1, prevMinDisplay)

            val compactParent = android.widget.FrameLayout(context)
            val compactView = HomeWidgetManager.renderCompact(context, display).apply(context, compactParent)
            compactView.measure(exact(160), exact(160))
            compactView.layout(0, 0, compactView.measuredWidth, compactView.measuredHeight)
            assertEquals("NOW", compactView.findViewById<android.widget.TextView>(dev.msritian.R.id.widget_compact_kicker).text.toString())
            assertEquals("DBMS Lab", compactView.findViewById<android.widget.TextView>(dev.msritian.R.id.widget_compact_course).text.toString())
            assertEquals("+1 more today", compactView.findViewById<android.widget.TextView>(dev.msritian.R.id.widget_compact_footer).text.toString())

            HomeWidgetManager.applyPreview(parent, formatHomeWidgetDisplayModel(HomeWidgetSnapshot.SignedOut, Locale.US))
            assertEquals(android.view.View.GONE, list.visibility)
            assertEquals(android.view.View.VISIBLE, view.findViewById<android.view.View>(dev.msritian.R.id.widget_empty_container).visibility)
            assertEquals("Not signed in", view.findViewById<android.widget.TextView>(dev.msritian.R.id.widget_empty_title).text.toString())
        }
    }

    @Test
    fun backupExportAndNonDestructiveAtomicRestoreProtectExistingDataAndIsolateAccounts() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AcademicDatabase::class.java).build()
        try {
            val repo = AcademicRepository(db, fixedClock)
            val p3 = seedAccountSemester(db, repo, accountA, 3, "CS301")
            val p4 = seedAccountSemester(db, repo, accountA, 4, "CS401")
            // Demo and foreign account rows must never be exported or touched.
            repo.applyBatch(AcademicBatch(Profile(DEMO_PROFILE, "Demo", 1, demo = true)))
            seedAccountSemester(db, repo, accountB, 5, "CS501")

            val pass = "synthetic-local-pass-2026".toCharArray()
            val (backupBytes, exportSummary) = LocalBackupStorage.sealAccountBackup(
                context = context,
                database = db,
                accountId = accountA,
                accountUsn = syntheticUsnA,
                activeProfileId = p4.id,
                passphrase = pass,
                clock = fixedClock,
            )
            assertEquals(2, exportSummary.semesterCount)
            assertEquals(2, exportSummary.courseCount)

            // Add newer local edits before restoring the older backup -> non-destructive merge keeps newer local CIE.
            val c4id = courseKey(p4.id, "CS401")
            val existingCourse = db.academicDao().findCourse(c4id)!!
            repo.applyBatch(
                AcademicBatch(
                    profile = p4,
                    courses = listOf(
                        existingCourse.copy(course = existingCourse.course.copy(finalCie = 36.0)),
                    ),
                ),
            )
            repo.savePlan(
                p4.id,
                PlanItem(p4.id, "extra-local-plan", PlanKind.REMINDER, "Newer local task", "2026-09-14"),
            )

            // Failed restore against wrong account leaves DB untouched and throws BackupException.
            val mismatchError = runCatching {
                LocalBackupStorage.restoreAccountBackupNonDestructive(
                    context = context,
                    database = db,
                    accountId = accountB,
                    accountUsn = syntheticUsnB,
                    passphrase = pass,
                    clock = fixedClock,
                    input = ByteArrayInputStream(backupBytes),
                )
            }.exceptionOrNull()
            assertTrue(mismatchError is BackupException)

            val restoredSummary = LocalBackupStorage.restoreAccountBackupNonDestructive(
                context = context,
                database = db,
                accountId = accountA,
                accountUsn = syntheticUsnA,
                passphrase = pass,
                clock = fixedClock,
                input = ByteArrayInputStream(backupBytes),
            )
            assertEquals(2, restoredSummary.semestersRestored)
            assertEquals(p4.id, restoredSummary.selectedProfileId)

            val afterCourse = db.academicDao().findCourse(c4id)!!
            assertEquals(36.0, afterCourse.course.finalCie!!, 0.001)
            assertTrue(db.academicDao().findPlansForProfile(p4.id).any { it.id == "extra-local-plan" })
            assertNotNull(db.academicDao().findProfile(p3.id))
            // Foreign account remains isolated.
            assertEquals(1, db.academicDao().findCourseCodes("portal-$accountB-5").size)
        } finally {
            db.close()
        }
    }

    @Test
    fun legacyAndCurrentBackupsRestoreAcrossInstallationsAndResumeAfterPartialFailure() = runBlocking {
        val source = Room.inMemoryDatabaseBuilder(context, AcademicDatabase::class.java).build()
        val target = Room.inMemoryDatabaseBuilder(context, AcademicDatabase::class.java).build()
        val legacy = Room.inMemoryDatabaseBuilder(context, AcademicDatabase::class.java).build()
        PortalSyncEnvironment.configureTestEnvironment("test-phase2.db", fixedClock)
        val prefs = PortalSyncEnvironment.preferences(context)
        val key = stringPreferencesKey("phase9_smart_timetable_overrides_test-phase2.db")
        val pass = "synthetic-vault-passphrase-2026".toCharArray()
        suspend fun restore(db: AcademicDatabase, bytes: ByteArray, password: CharArray = pass) =
            LocalBackupStorage.restoreAccountBackupNonDestructive(
                context, db, accountB, syntheticUsnA, password, fixedClock, ByteArrayInputStream(bytes),
            )
        try {
            prefs.edit { it.remove(key) }
            CreditsGpaStore.clearForTests(context)
            val old = InstrumentationRegistry.getInstrumentation().context.assets
                .open("synthetic/phase2-v1.backup").use { it.readBytes() }
            assertEquals(2, restore(legacy, old).semestersRestored)
            assertEquals(0, restore(legacy, old).coursesAdded)
            val id = "portal-$accountB-4"
            val snapshot = requireNotNull(legacy.academicDao().findCourse(courseKey(id, "CS401")))
            assertEquals(0.0, snapshot.assessments.single { it.key == "cie1" }.marks)
            assertEquals(null, snapshot.assessments.single { it.key == "cie2" }.marks)
            assertEquals(123456L, snapshot.course.savedAt)

            val p = seedAccountSemester(source, AcademicRepository(source, fixedClock), accountA, 4)
            val entry = source.academicDao().findTimetableForProfile(p.id).single()
            val cancelled = SmartTimetableOverride(
                entryOverrideId(p.id, entry.id, "2026-09-07"), p.id, SmartOverrideKind.CANCELLED,
                entry.id, entry.courseId, "2026-09-07", "2026-09-07", updatedAt = 123L,
            )
            val moved = cancelled.copy(
                id = entryOverrideId(p.id, entry.id, "2026-09-14"), kind = SmartOverrideKind.RESCHEDULED,
                sourceDate = "2026-09-14", targetDate = "2026-09-15", startMinute = 600, endMinute = 710, room = "Lab",
            )
            SmartTimetableStore.saveOverride(context, cancelled)
            SmartTimetableStore.saveOverride(context, moved)
            CreditsGpaStore.saveCourseScenario(context, p.id, "CS401", 4.0, 8.0)
            CreditsGpaStore.saveTarget(context, p.id, "CS401", 0.0, null)
            val bytes = LocalBackupStorage.sealAccountBackup(
                context, source, accountA, syntheticUsnA, p.id, pass, fixedClock,
            ).first
            val file = syntheticCreditsFile(context, "test-phase2.db")
            val committed = file.readBytes()
            file.writeText("{")
            try {
                val exportError = runCatching {
                    LocalBackupStorage.sealAccountBackup(context, source, accountA, syntheticUsnA, p.id, pass, fixedClock)
                }.exceptionOrNull()
                assertTrue(exportError is BackupException && exportError.message.orEmpty().contains("GPA"))
                val restoreError = runCatching { restore(target, bytes) }.exceptionOrNull()
                assertTrue(restoreError is BackupException && restoreError.message.orEmpty().contains("GPA"))
                assertTrue(target.academicDao().findAllProfiles().isEmpty())
                assertEquals("{", file.readText())
            } finally {
                file.writeBytes(committed)
            }
            CreditsGpaStore.clearForTests(context)
            prefs.edit { it[key] = "unreadable" }
            assertTrue(runCatching { restore(target, bytes, "wrong-passphrase".toCharArray()) }.isFailure)
            assertTrue(target.academicDao().findAllProfiles().isEmpty())
            val interrupted = runCatching { restore(target, bytes) }.exceptionOrNull()
            assertTrue(interrupted is BackupException && interrupted.message.orEmpty().contains("again"))
            assertNotNull(target.academicDao().findProfile(id))
            prefs.edit { it.remove(key) }
            restore(target, bytes)
            val input = CreditsGpaStore.getAccountState(context, id).semesterInputs.getValue(id).getValue("CS401")
            assertEquals(4.0, input.credits)
            assertEquals(0.0, input.seeTarget)
            CreditsGpaStore.saveCourseScenario(context, id, "CS401", 3.0, 9.0)
            val replay = restore(target, bytes)
            assertEquals(0, replay.coursesAdded + replay.timetableAdded + replay.plansAdded)
            val changes = SmartTimetableStore.loadOverrides(prefs.data.first(), id)
            assertEquals(2, changes.size)
            assertEquals("2026-09-15", changes.single { it.kind == SmartOverrideKind.RESCHEDULED }.targetDate)
            assertTrue(changes.all { it.courseId == courseKey(id, "CS401") })
            assertEquals(3.0, CreditsGpaStore.getAccountState(context, id).semesterInputs.getValue(id).getValue("CS401").credits)
        } finally {
            source.close()
            target.close()
            legacy.close()
            prefs.edit { it.remove(key) }
            CreditsGpaStore.clearForTests(context)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun androidPdfExporterProducesValidPdfAndEnforcesAccountScope() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AcademicDatabase::class.java).build()
        try {
            val repo = AcademicRepository(db, fixedClock)
            val p4 = seedAccountSemester(db, repo, accountA, 4, "CS401")
            val foreign = seedAccountSemester(db, repo, accountB, 5, "CS501")

            val (pdfBytes, summary) = AndroidPdfExporter.buildAndRenderSemesterPdfBytes(
                database = db,
                accountId = accountA,
                accountUsn = syntheticUsnA,
                profileId = p4.id,
                options = PdfReportOptions(includeUsn = false),
                clock = fixedClock,
            )
            assertEquals(4, summary.semester)
            assertEquals(1, summary.courseCount)
            assertTrue(summary.pageCount >= 1)
            assertTrue(pdfBytes.size > 100)
            assertEquals("%PDF-1.", pdfBytes.copyOfRange(0, 7).decodeToString())

            val foreignError = runCatching {
                AndroidPdfExporter.buildAndRenderSemesterPdfBytes(
                    database = db,
                    accountId = accountA,
                    accountUsn = syntheticUsnA,
                    profileId = foreign.id,
                    options = PdfReportOptions(includeUsn = true),
                    clock = fixedClock,
                )
            }.exceptionOrNull()
            assertTrue(foreignError is IllegalArgumentException)
        } finally {
            db.close()
        }
    }

    @Test
    fun widgetComponentsOffsetResetAndPrivacyDefaultsHold() = runBlocking {
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(context.packageName)
        val receivers = context.packageManager.queryBroadcastReceivers(
            intent,
            0,
        )
        val widgetReceiver = receivers.firstOrNull {
            it.activityInfo.name == MsritianHomeWidgetProvider::class.java.name
        }
        assertNotNull(widgetReceiver)
        assertTrue(widgetReceiver!!.activityInfo.exported)

        val actionReceiverInfo = context.packageManager.getReceiverInfo(
            ComponentName(context, TimetableWidgetActionReceiver::class.java),
            0,
        )
        assertFalse(actionReceiverInfo.exported)

        val serviceInfo = context.packageManager.getServiceInfo(
            ComponentName(context, TimetableWidgetService::class.java),
            0,
        )
        assertFalse(serviceInfo.exported)
        assertEquals(android.Manifest.permission.BIND_REMOTEVIEWS, serviceInfo.permission)

        val todoProvider = receivers.firstOrNull {
            it.activityInfo.name == TodoWidgetProvider::class.java.name
        }
        assertNotNull(todoProvider)
        assertTrue(todoProvider!!.activityInfo.exported)

        val todoActionReceiverInfo = context.packageManager.getReceiverInfo(
            ComponentName(context, TodoWidgetActionReceiver::class.java),
            0,
        )
        assertFalse(todoActionReceiverInfo.exported)

        val todoActionActivityInfo = context.packageManager.getActivityInfo(
            ComponentName(context, TodoWidgetActionActivity::class.java),
            0,
        )
        assertFalse(todoActionActivityInfo.exported)

        val todoServiceInfo = context.packageManager.getServiceInfo(
            ComponentName(context, TodoWidgetService::class.java),
            0,
        )
        assertFalse(todoServiceInfo.exported)
        assertEquals(android.Manifest.permission.BIND_REMOTEVIEWS, todoServiceInfo.permission)

        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val perms = packageInfo.requestedPermissions?.toList().orEmpty()
        assertFalse("android.permission.SCHEDULE_EXACT_ALARM" in perms)
        assertFalse("android.permission.USE_EXACT_ALARM" in perms)

        val day1 = LocalDate.of(2026, 12, 18)
        val day2 = day1.plusDays(1)
        TimetableWidgetOffsetStore.clearAllOffsets(context)
        assertEquals(0, TimetableWidgetOffsetStore.readDayOffset(context, 77, day1))
        assertEquals(2, TimetableWidgetOffsetStore.stepDayOffset(context, 77, 2, day1))
        assertEquals(6, TimetableWidgetOffsetStore.stepDayOffset(context, 77, 10, day1))
        assertEquals(0, TimetableWidgetOffsetStore.readDayOffset(context, 77, day2))
        TimetableWidgetOffsetStore.clearAllOffsets(context)

        val display = formatHomeWidgetDisplayModel(HomeWidgetSnapshot.DeviceLocked)
        val views = HomeWidgetManager.buildRemoteViews(context, intArrayOf(1), display)
        assertEquals(context.packageName, views.`package`)

        val todoViews = HomeWidgetManager.buildTodoRemoteViewsForWidget(context, 1, TodoWidgetSnapshot.DeviceLocked)
        assertEquals(context.packageName, todoViews.`package`)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val todoParent = android.widget.FrameLayout(context)
            val todoSnap = TodoWidgetSnapshot.Todo(
                items = listOf(
                    TodoWidgetItem("t1", "p1", "OS Lab Record", "CS301", "Yesterday", isOverdue = true),
                    TodoWidgetItem("t2", "p1", "ER Quiz Prep", "CSL302", "Today, 5:00 PM", isOverdue = false),
                ),
                openCount = 2,
                profileId = "p1",
            )
            HomeWidgetManager.applyTodoPreview(todoParent, todoSnap)
            val todoView = todoParent.getChildAt(0)
            val density = context.resources.displayMetrics.density
            fun exact(dp: Int) = android.view.View.MeasureSpec.makeMeasureSpec(
                (dp * density).toInt(), android.view.View.MeasureSpec.EXACTLY,
            )
            todoView.measure(exact(320), exact(204))
            todoView.layout(0, 0, todoView.measuredWidth, todoView.measuredHeight)
            assertEquals("2 open", todoView.findViewById<android.widget.TextView>(dev.msritian.R.id.todo_widget_count).text.toString())
            val list = todoView.findViewById<android.widget.ListView>(dev.msritian.R.id.todo_widget_list)
            assertEquals(android.view.View.VISIBLE, list.visibility)
            assertEquals(2, list.adapter.count)

            HomeWidgetManager.applyTodoPreview(todoParent, TodoWidgetSnapshot.SignedOut)
            assertEquals(android.view.View.GONE, list.visibility)
            assertEquals(android.view.View.VISIBLE, todoView.findViewById<android.view.View>(dev.msritian.R.id.todo_widget_empty).visibility)
            assertEquals("Not signed in", todoView.findViewById<android.widget.TextView>(dev.msritian.R.id.todo_widget_empty_title).text.toString())
        }

        // Observe semester history through Room for account A only.
        val db = Room.inMemoryDatabaseBuilder(context, AcademicDatabase::class.java).build()
        try {
            val repo = AcademicRepository(db, fixedClock)
            val p3 = seedAccountSemester(db, repo, accountA, 3, "CS301")
            val p4 = seedAccountSemester(db, repo, accountA, 4, "CS401")
            seedAccountSemester(db, repo, accountB, 5, "CS501")

            val summaries = observeAccountSemesterHistory(
                database = db,
                accountIdFlow = MutableStateFlow(accountA),
                activeProfileIdFlow = MutableStateFlow(p3.id),
                todayProvider = { fixedClock.instant().atZone(ZoneOffset.UTC).toLocalDate() },
            ).first()
            assertEquals(listOf(4, 3), summaries.map { it.profile.semester })
            assertEquals(p3.id, summaries.first { it.isSelected }.profile.id)
            assertEquals(1, summaries.first().openPlansCount)
        } finally {
            db.close()
        }
    }
}
