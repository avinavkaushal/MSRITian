package dev.msritian.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.pm.PackageManager
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.room.Room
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
import dev.msritian.data.courseKey
import dev.msritian.data.observeAccountSemesterHistory
import dev.msritian.data.portalPlanItemId
import dev.msritian.export.AndroidPdfExporter
import dev.msritian.export.PdfReportOptions
import dev.msritian.widget.HomeWidgetManager
import dev.msritian.widget.HomeWidgetPrefs
import dev.msritian.widget.HomeWidgetSnapshot
import dev.msritian.widget.MsritianHomeWidgetProvider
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
    fun widgetShowsAttendanceAndClearsItWhenHidden() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val parent = android.widget.FrameLayout(context)
            val summary = HomeWidgetSnapshot.AcademicSummary(4, 87.25, 6, 6, 2, 3, "Next 09:00 · CS401", 2, true)
            val views = HomeWidgetManager.summaryViews(context, formatHomeWidgetDisplayModel(summary))
            val view = views.apply(context, parent)
            val density = context.resources.displayMetrics.density
            fun exact(dp: Int) = android.view.View.MeasureSpec.makeMeasureSpec(
                (dp * density).toInt(), android.view.View.MeasureSpec.EXACTLY,
            )
            view.measure(exact(320), exact(156))
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            val percent = view.findViewById<android.widget.TextView>(dev.msritian.R.id.widget_percent)
            assertEquals(dev.msritian.ui.number(87.25) + "%", percent.text.toString())
            assertTrue(percent.layout.getEllipsisCount(0) == 0)
            HomeWidgetManager.summaryViews(context, formatHomeWidgetDisplayModel(HomeWidgetSnapshot.PrivateHidden))
                .reapply(context, view)
            assertEquals("", percent.text.toString())
            assertEquals(android.view.View.GONE, view.findViewById<android.view.View>(dev.msritian.R.id.widget_meter).visibility)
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
    fun widgetProviderDeclaredInManifestAndPrivacyDefaultsHold() = runBlocking {
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(context.packageName)
        val receivers = context.packageManager.queryBroadcastReceivers(
            intent,
            PackageManager.ResolveInfoFlags.of(0L),
        )
        val widgetReceiver = receivers.firstOrNull {
            it.activityInfo.name == MsritianHomeWidgetProvider::class.java.name
        }
        assertNotNull(widgetReceiver)
        assertTrue(widgetReceiver!!.activityInfo.exported)

        assertFalse(HomeWidgetPrefs.isDetailsEnabled(emptyPreferences(), accountA))
        val optedIn = preferencesOf(HomeWidgetPrefs.detailsEnabledForAccount(accountA) to true)
        assertTrue(HomeWidgetPrefs.isDetailsEnabled(optedIn, accountA))
        assertFalse(HomeWidgetPrefs.isDetailsEnabled(optedIn, accountB))

        val display = formatHomeWidgetDisplayModel(HomeWidgetSnapshot.PrivateHidden)
        val views = HomeWidgetManager.buildRemoteViews(context, intArrayOf(1), display)
        assertEquals(context.packageName, views.`package`)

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
