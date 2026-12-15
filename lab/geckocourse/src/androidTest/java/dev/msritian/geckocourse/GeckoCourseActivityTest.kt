package dev.msritian.geckocourse

import android.content.Intent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.Spinner
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.data.Publication
import dev.msritian.data.courseKey
import dev.msritian.geckocourse.PrivateCoursePolicy.DbScope
import dev.msritian.geckocourse.PrivateCoursePolicy.SyntheticFixture
import dev.msritian.portal.parsePreview
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoView
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class GeckoCourseActivityTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before
    fun prepareTestStorage() {
        CourseStore.closeAll()
        CourseStore.instrumentationMode = true
        cleanTestStorage()
    }

    @After
    fun finishTestStorage() {
        cleanTestStorage()
        CourseStore.instrumentationMode = false
    }

    private fun cleanTestStorage() {
        CourseStore.closeAll()
        for (scope in DbScope.entries) {
            val name = CourseStore.dbNameFor(scope)
            check(name.startsWith("test-"))
            context.deleteDatabase(name)
        }
    }

    @Test
    fun syntheticSingleCourseEndToEndReviewExplicitSaveAndOfflineReopen() {
        val activity = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.STANDARD.key),
        )
        try {
            waitFor(activity) {
                activity.findViewById<Button>(R.id.action_read_course).isEnabled
            }

            // Verify Phase 1 / Phase 2 privacy safeguards on the live session view
            instrumentation.runOnMainSync {
                val gv = activity.findViewById<GeckoView>(R.id.gecko_view)
                val spinner = activity.findViewById<Spinner>(R.id.course_spinner)
                assertTrue(
                    "FLAG_SECURE must be enabled",
                    (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0,
                )
                assertFalse("GeckoView autofill must be disabled", gv.autofillEnabled)
                assertEquals(
                    View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS,
                    gv.importantForAutofill,
                )
                val session = gv.session!!
                assertTrue("GeckoSession must use private mode", session.settings.usePrivateMode)
                val rtSettings = activity.currentRuntimeSettingsForTest()!!
                assertFalse(rtSettings.loginAutofillEnabled)
                assertFalse(rtSettings.remoteDebuggingEnabled)
                assertFalse(rtSettings.consoleOutputEnabled)
                assertFalse(rtSettings.aboutConfigEnabled)
                assertTrue(spinner.selectedItem.toString().contains("CS301"))
            }

            // Nothing saved before explicit read & explicit native save
            runBlocking {
                assertTrue(CourseStore.loadAll(context, DbScope.FIXTURE).isEmpty())
            }

            // Explicit user action to read selected course
            instrumentation.runOnMainSync {
                activity.findViewById<Button>(R.id.action_read_course).performClick()
            }

            waitFor(activity) {
                activity.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE
            }

            // Still nothing persisted in Room until explicit Save action; Discard keeps DB empty
            // and leaves the same session/port ready for another user-initiated Read.
            runBlocking {
                assertTrue(CourseStore.loadAll(context, DbScope.FIXTURE).isEmpty())
            }
            instrumentation.runOnMainSync {
                activity.findViewById<Button>(R.id.action_discard_review).performClick()
            }
            waitFor(activity) {
                activity.findViewById<View>(R.id.review_panel).visibility == View.GONE &&
                    activity.findViewById<View>(R.id.browser_panel).visibility == View.VISIBLE &&
                    activity.findViewById<Button>(R.id.action_read_course).isEnabled
            }
            runBlocking {
                assertTrue(CourseStore.loadAll(context, DbScope.FIXTURE).isEmpty())
            }
            instrumentation.runOnMainSync {
                activity.findViewById<Button>(R.id.action_read_course).performClick()
            }
            waitFor(activity) {
                activity.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE
            }
            runBlocking {
                assertTrue(CourseStore.loadAll(context, DbScope.FIXTURE).isEmpty())
            }

            instrumentation.runOnMainSync {
                val summary = activity.findViewById<TextView>(R.id.review_summary).text.toString()
                assertTrue(summary.contains("CS301"))
                assertTrue(summary.contains("Quiz: 0 / 10"))
                assertTrue(summary.contains("Lab: 28.5 / 30"))
                assertTrue(summary.contains("Project: Pending"))
                assertTrue(summary.contains("Extra: Does not apply"))
                assertTrue(summary.contains("Final CIE: 28.5 / 40"))
                assertTrue(summary.contains("(55m)"))
                assertTrue(summary.contains("(110m)"))

                activity.findViewById<Spinner>(R.id.semester_spinner).setSelection(4)
                activity.findViewById<Button>(R.id.action_save_course).performClick()
            }

            waitFor(activity) {
                activity.findViewById<View>(R.id.saved_panel).visibility == View.VISIBLE &&
                    activity.findViewById<TextView>(R.id.saved_content).text.toString().contains("CS301")
            }

            // Verify direct Room readback in file-backed fixture database, and live database untouched
            runBlocking {
                val liveProfiles = CourseStore.loadAll(context, DbScope.LIVE)
                assertTrue("Live database must stay isolated from fixture saves", liveProfiles.isEmpty())

                val db = CourseStore.openDatabase(context, DbScope.FIXTURE)
                val snapshot = db.academicDao().findCourse(courseKey("portal-4", "CS301"))!!
                assertEquals("Fictional Systems", snapshot.course.name)
                assertEquals(89.5, snapshot.course.reportedPercent!!, 0.0)
                assertEquals(1, snapshot.course.present)
                assertEquals(1, snapshot.course.absent)
                assertEquals(2, snapshot.course.conducted)
                assertEquals(28.5, snapshot.course.finalCie!!, 0.0)
                assertEquals(40.0, snapshot.course.maxCie!!, 0.0)
                assertTrue(snapshot.course.savedAt > 0L)

                assertEquals(2, snapshot.slots.size)
                val slotByDate = snapshot.slots.associateBy { it.date }
                val s1 = slotByDate["2026-05-04"]!!
                assertEquals(540, s1.startMinute)
                assertEquals(595, s1.endMinute)
                assertTrue(s1.present)
                val s2 = slotByDate["2026-05-05"]!!
                assertEquals(780, s2.startMinute)
                assertEquals(890, s2.endMinute)
                assertFalse(s2.present)

                val marksByKey = snapshot.assessments.associateBy { it.key }
                assertEquals(Publication.PUBLISHED, marksByKey["quiz"]!!.publication)
                assertEquals(0.0, marksByKey["quiz"]!!.marks!!, 0.0)
                assertEquals(10.0, marksByKey["quiz"]!!.maximum!!, 0.0)
                assertEquals(28.5, marksByKey["lab"]!!.marks!!, 0.0)
                assertEquals(30.0, marksByKey["lab"]!!.maximum!!, 0.0)
                assertEquals(Publication.PENDING, marksByKey["project"]!!.publication)
                assertNull(marksByKey["project"]!!.marks)
                assertEquals(Publication.INAPPLICABLE, marksByKey["extra"]!!.publication)
                assertNull(marksByKey["extra"]!!.marks)
            }
        } finally {
            finishActivity(activity)
        }

        // Offline reopen without a new import (close Room singleton first to force cold DB reopen)
        CourseStore.closeAll()
        val reopened = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "saved")
                .putExtra(GeckoCourseActivity.EXTRA_DB_SCOPE, "fixture"),
        )
        try {
            waitFor(reopened) {
                reopened.findViewById<View>(R.id.saved_panel).visibility == View.VISIBLE &&
                    reopened.findViewById<TextView>(R.id.saved_content).text.toString().contains("CS301")
            }
            instrumentation.runOnMainSync {
                assertEquals(View.GONE, reopened.findViewById<View>(R.id.browser_panel).visibility)
                val text = reopened.findViewById<TextView>(R.id.saved_content).text.toString()
                assertTrue(text.contains("portal-4"))
                assertTrue(text.contains("Quiz: 0 / 10"))
                assertTrue(text.contains("Lab: 28.5 / 30"))
                assertTrue(text.contains("Project: Pending"))
                assertTrue(text.contains("Final CIE: 28.5 / 40"))
                assertTrue(text.contains("2026-05-04 09:00–09:55 (55m) · Present"))
                assertTrue(text.contains("2026-05-05 13:00–14:50 (110m) · Absent"))
            }
        } finally {
            finishActivity(reopened)
        }
    }

    @Test
    fun duplicateReplayCorrectionAndFailuresPreservePriorRecords() {
        // 1) Initial save
        saveSyntheticFixture(SyntheticFixture.STANDARD, semester = 4)
        val firstSaved = runBlocking {
            CourseStore.openDatabase(context, DbScope.FIXTURE)
                .academicDao()
                .findCourse(courseKey("portal-4", "CS301"))!!
        }

        // 2) Duplicate replay: savedAt must remain identical
        saveSyntheticFixture(SyntheticFixture.STANDARD, semester = 4)
        val replayed = runBlocking {
            CourseStore.openDatabase(context, DbScope.FIXTURE)
                .academicDao()
                .findCourse(courseKey("portal-4", "CS301"))!!
        }
        assertEquals(firstSaved, replayed)

        // 3) Correction update: Project published 16.5/20, final 35/40, 3rd slot added
        saveSyntheticFixture(SyntheticFixture.CORRECTION, semester = 4)
        val corrected = runBlocking {
            CourseStore.openDatabase(context, DbScope.FIXTURE)
                .academicDao()
                .findCourse(courseKey("portal-4", "CS301"))!!
        }
        assertEquals(3, corrected.slots.size)
        assertEquals(35.0, corrected.course.finalCie!!, 0.0)
        val correctedProject = corrected.assessments.single { it.key == "project" }
        assertEquals(Publication.PUBLISHED, correctedProject.publication)
        assertEquals(16.5, correctedProject.marks!!, 0.0)
        assertEquals(20.0, correctedProject.maximum!!, 0.0)
        assertEquals(0.0, corrected.assessments.single { it.key == "quiz" }.marks!!, 0.0)

        // 4) Malformed mark fails closed without opening review or altering Room
        val malformed = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.MALFORMED.key),
        )
        try {
            waitFor(malformed) { malformed.findViewById<Button>(R.id.action_read_course).isEnabled }
            instrumentation.runOnMainSync {
                malformed.findViewById<Button>(R.id.action_read_course).performClick()
            }
            val expectedFail = malformed.getString(R.string.status_fail_unexpected_payload)
            waitFor(malformed) {
                malformed.findViewById<TextView>(R.id.bridge_status).text.toString() == expectedFail
            }
            instrumentation.runOnMainSync {
                assertEquals(View.GONE, malformed.findViewById<View>(R.id.review_panel).visibility)
            }
        } finally {
            finishActivity(malformed)
        }

        // 5) HTTP 403 on attendance stops immediately without ever requesting CIE marks page
        val denied = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.DENIED.key),
        )
        try {
            waitFor(denied) { denied.findViewById<Button>(R.id.action_read_course).isEnabled }
            instrumentation.runOnMainSync {
                denied.findViewById<Button>(R.id.action_read_course).performClick()
            }
            val expectedDenied = denied.getString(R.string.status_fail_access_denied)
            waitFor(denied) {
                denied.findViewById<TextView>(R.id.bridge_status).text.toString() == expectedDenied
            }
            val paths = denied.currentServerPathsForTest()
            assertTrue(
                "Dashboard page must have been requested",
                paths.contains(PrivateCoursePolicy.SYNTHETIC_DASHBOARD_PATH),
            )
            assertTrue(
                "Attendance page must have been requested before 403",
                paths.contains(PrivateCoursePolicy.SYNTHETIC_ATTENDANCE_PATH),
            )
            assertFalse("Marks page must never be requested after 403", paths.contains(PrivateCoursePolicy.SYNTHETIC_MARKS_PATH))
        } finally {
            finishActivity(denied)
        }

        // 6) Partial data missing previously saved slot/assessment rejected by AcademicRepository.savePortal
        val partial = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.PARTIAL.key),
        )
        try {
            waitFor(partial) { partial.findViewById<Button>(R.id.action_read_course).isEnabled }
            instrumentation.runOnMainSync {
                partial.findViewById<Button>(R.id.action_read_course).performClick()
            }
            waitFor(partial) { partial.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE }
            instrumentation.runOnMainSync {
                partial.findViewById<Spinner>(R.id.semester_spinner).setSelection(4)
                partial.findViewById<Button>(R.id.action_save_course).performClick()
            }
            waitFor(partial) {
                partial.findViewById<TextView>(R.id.review_error).visibility == View.VISIBLE
            }
        } finally {
            finishActivity(partial)
        }

        // Verify Room still matches the intact corrected snapshot after all three failures,
        // and verify stale readAt < savedAt on a modified payload is also rejected cleanly.
        runBlocking {
            val staleTime = corrected.course.savedAt - 1_000L
            val stalePreview = parsePreview(
                JSONObject()
                    .put("readAt", staleTime)
                    .put("semester", 4)
                    .put("expected", 1)
                    .put(
                        "courses",
                        JSONArray().put(
                            JSONObject()
                                .put("code", "CS301")
                                .put("name", "Fictional Systems")
                                .put("percent", 91.0)
                                .put("final", JSONArray().put(36).put(40))
                                .put(
                                    "slots",
                                    JSONArray()
                                        .put(JSONArray().put("2026-05-04").put(540).put(595).put(true))
                                        .put(JSONArray().put("2026-05-05").put(780).put(890).put(false))
                                        .put(JSONArray().put("2026-05-06").put(600).put(655).put(true)),
                                )
                                .put(
                                    "marks",
                                    JSONArray()
                                        .put(JSONArray().put("Quiz").put("PUBLISHED").put(0).put(10))
                                        .put(JSONArray().put("Lab").put("PUBLISHED").put(28.5).put(30))
                                        .put(JSONArray().put("Project").put("PUBLISHED").put(16.5).put(20))
                                        .put(JSONArray().put("Extra").put("INAPPLICABLE").put(JSONObject.NULL).put(JSONObject.NULL)),
                                ),
                        ),
                    ),
            )
            val staleErr = runCatching {
                CourseStore.saveCoursePreview(context, DbScope.FIXTURE, stalePreview, 4)
            }.exceptionOrNull()
            assertTrue(staleErr is IllegalArgumentException)

            val afterFailures = CourseStore.openDatabase(context, DbScope.FIXTURE)
                .academicDao()
                .findCourse(courseKey("portal-4", "CS301"))!!
            assertEquals(corrected, afterFailures)
        }
    }

    @Test
    fun futureSlotRequiresConsentAndIsolatesLiveFromFixtureWhilePreservingPriorCourses() {
        // Seed Live DB with LIVE101 and Fixture DB with CS302 in the same semester 4
        runBlocking {
            val now = System.currentTimeMillis()
            val livePreview = parsePreview(
                JSONObject()
                    .put("readAt", now)
                    .put("semester", 4)
                    .put("expected", 1)
                    .put(
                        "courses",
                        JSONArray().put(
                            JSONObject()
                                .put("code", "LIVE101")
                                .put("name", "Live Seed Course")
                                .put("percent", 92.0)
                                .put("final", JSONArray().put(40).put(50))
                                .put("slots", JSONArray().put(JSONArray().put("2026-05-01").put(540).put(595).put(true)))
                                .put("marks", JSONArray().put(JSONArray().put("T1").put("PUBLISHED").put(24).put(30))),
                        ),
                    ),
            )
            CourseStore.saveCoursePreview(context, DbScope.LIVE, livePreview, 4)

            val priorFixturePreview = parsePreview(
                JSONObject()
                    .put("readAt", now)
                    .put("semester", 4)
                    .put("expected", 1)
                    .put(
                        "courses",
                        JSONArray().put(
                            JSONObject()
                                .put("code", "CS302")
                                .put("name", "Prior Fixture Course")
                                .put("percent", 86.0)
                                .put("final", JSONArray().put(31).put(40))
                                .put("slots", JSONArray().put(JSONArray().put("2026-05-02").put(600).put(655).put(true)))
                                .put("marks", JSONArray().put(JSONArray().put("Quiz").put("PUBLISHED").put(8).put(10))),
                        ),
                    ),
            )
            CourseStore.saveCoursePreview(context, DbScope.FIXTURE, priorFixturePreview, 4)
        }

        val activity = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.FUTURE.key),
        )
        try {
            waitFor(activity) { activity.findViewById<Button>(R.id.action_read_course).isEnabled }
            instrumentation.runOnMainSync {
                activity.findViewById<Button>(R.id.action_read_course).performClick()
            }
            waitFor(activity) { activity.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE }

            val futureDate = LocalDate.now().plusDays(3).toString()
            instrumentation.runOnMainSync {
                activity.findViewById<Spinner>(R.id.semester_spinner).setSelection(4)
                val futureBox = activity.findViewById<View>(R.id.future_dates_box)
                val futureText = activity.findViewById<TextView>(R.id.future_dates_text).text.toString()
                val confirm = activity.findViewById<CheckBox>(R.id.future_dates_confirm)
                val save = activity.findViewById<Button>(R.id.action_save_course)

                assertEquals(View.VISIBLE, futureBox.visibility)
                assertTrue(futureText.contains(futureDate))
                assertFalse("Save must stay disabled until future-date checkbox is checked", save.isEnabled)

                confirm.isChecked = true
                assertTrue(save.isEnabled)
                save.performClick()
            }

            waitFor(activity) {
                activity.findViewById<View>(R.id.saved_panel).visibility == View.VISIBLE &&
                    activity.findViewById<TextView>(R.id.saved_content).text.toString().contains("CS301")
            }

            runBlocking {
                val fixtureCourses = CourseStore.repository(context, DbScope.FIXTURE)
                    .courses("portal-4")
                    .first()
                    .associateBy { it.course.code }
                assertEquals(setOf("CS301", "CS302"), fixtureCourses.keys)
                val cs301 = fixtureCourses["CS301"]!!
                assertEquals(1, cs301.slots.size)
                assertEquals(1, cs301.course.present)
                assertEquals(0, cs301.course.absent)
                assertEquals(89.5, cs301.course.reportedPercent!!, 0.0)

                val liveCourses = CourseStore.repository(context, DbScope.LIVE)
                    .courses("portal-4")
                    .first()
                assertEquals(1, liveCourses.size)
                assertEquals("LIVE101", liveCourses.single().course.code)
            }
        } finally {
            finishActivity(activity)
        }
    }

    @Test
    fun semesterExpansionReplaySelectiveCorrectionAndOfflineReopen() {
        // 1) Start with one saved fictional course (CS301) in semester 4
        saveSyntheticFixture(SyntheticFixture.STANDARD, semester = 4)
        val initialSaved = runBlocking {
            CourseStore.repository(context, DbScope.FIXTURE).courses("portal-4").first()
        }
        assertEquals(listOf("CS301"), initialSaved.map { it.course.code })

        // 2) Expand to the complete 3-course semester via Read semester (3) + Review + Save semester
        val activity = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.SEMESTER_STANDARD.key),
        )
        try {
            waitFor(activity) {
                activity.findViewById<Button>(R.id.action_read_semester).isEnabled
            }
            instrumentation.runOnMainSync {
                val readSem = activity.findViewById<Button>(R.id.action_read_semester)
                val readOne = activity.findViewById<Button>(R.id.action_read_course)
                val progressRow = activity.findViewById<View>(R.id.read_progress_row)
                assertEquals(activity.getString(R.string.action_read_semester_count, 3), readSem.text.toString())
                assertTrue(readOne.isEnabled)
                assertEquals(View.GONE, progressRow.visibility)
                readSem.performClick()
            }

            waitFor(activity) {
                activity.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE
            }

            // Discard preserves DB at 1 course and keeps browser session ready
            runBlocking {
                assertEquals(1, CourseStore.repository(context, DbScope.FIXTURE).courses("portal-4").first().size)
            }
            instrumentation.runOnMainSync {
                activity.findViewById<Button>(R.id.action_discard_review).performClick()
            }
            waitFor(activity) {
                activity.findViewById<View>(R.id.review_panel).visibility == View.GONE &&
                    activity.findViewById<Button>(R.id.action_read_semester).isEnabled
            }
            instrumentation.runOnMainSync {
                activity.findViewById<Button>(R.id.action_read_semester).performClick()
            }
            waitFor(activity) {
                activity.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE
            }

            // Verify whole batch is shown in review including names, marks, reported %, slots, final/max
            instrumentation.runOnMainSync {
                val summary = activity.findViewById<TextView>(R.id.review_summary).text.toString()
                assertTrue(summary.contains("CS301 · Fictional Systems"))
                assertTrue(summary.contains("89.5%"))
                assertTrue(summary.contains("Quiz: 0 / 10"))
                assertTrue(summary.contains("Lab: 28.5 / 30"))
                assertTrue(summary.contains("Final CIE: 28.5 / 40"))

                assertTrue(summary.contains("CSL302 · Fictional Systems Lab"))
                assertTrue(summary.contains("82.5%"))
                assertTrue(summary.contains("Record: 10 / 10"))
                assertTrue(summary.contains("Lab Test: 31 / 40"))
                assertTrue(summary.contains("Viva: Unavailable"))
                assertTrue(summary.contains("Final CIE: 41 / 50"))
                assertTrue(summary.contains("2026-05-06 14:00–15:50 (110m) · Present"))
                assertTrue(summary.contains("2026-05-08 09:00–10:50 (110m) · Absent"))

                assertTrue(summary.contains("HS303 · Fictional Seminar"))
                assertTrue(summary.contains("100%"))
                assertTrue(summary.contains("Report: 0 / 20"))
                assertTrue(summary.contains("Presentation: Pending"))
                assertTrue(summary.contains("Final CIE: 0 / 20"))
                assertTrue(summary.contains("2026-05-07 11:00–11:55 (55m) · Present"))

                val saveBtn = activity.findViewById<Button>(R.id.action_save_course)
                assertEquals(activity.getString(R.string.action_save_semester), saveBtn.text.toString())
                val semSpinner = activity.findViewById<Spinner>(R.id.semester_spinner)
                semSpinner.setSelection(0)
            }
            // Spinner dispatches selection changes during the next layout pass.
            waitFor(activity) { !activity.findViewById<Button>(R.id.action_save_course).isEnabled }
            instrumentation.runOnMainSync {
                activity.findViewById<Spinner>(R.id.semester_spinner).setSelection(4)
            }
            waitFor(activity) { activity.findViewById<Button>(R.id.action_save_course).isEnabled }
            instrumentation.runOnMainSync {
                activity.findViewById<Button>(R.id.action_save_course).performClick()
            }

            waitFor(activity) {
                activity.findViewById<View>(R.id.saved_panel).visibility == View.VISIBLE &&
                    activity.findViewById<TextView>(R.id.saved_content).text.toString().contains("HS303")
            }
        } finally {
            finishActivity(activity)
        }

        val afterExpand = runBlocking {
            assertTrue("Live DB must stay empty", CourseStore.loadAll(context, DbScope.LIVE).isEmpty())
            CourseStore.repository(context, DbScope.FIXTURE).courses("portal-4").first().associateBy { it.course.code }
        }
        assertEquals(setOf("CS301", "CSL302", "HS303"), afterExpand.keys)
        // CS301 was identical to STANDARD so savedAt remained unchanged during expansion!
        assertEquals(initialSaved.single().course.savedAt, afterExpand["CS301"]!!.course.savedAt)
        assertEquals(41.0, afterExpand["CSL302"]!!.course.finalCie!!, 0.0)
        assertEquals(50.0, afterExpand["CSL302"]!!.course.maxCie!!, 0.0)
        assertEquals(0.0, afterExpand["HS303"]!!.course.finalCie!!, 0.0)
        assertEquals(20.0, afterExpand["HS303"]!!.course.maxCie!!, 0.0)
        assertEquals(0.0, afterExpand["HS303"]!!.assessments.single { it.key == "report" }.marks!!, 0.0)

        // 3) Duplicate replay must preserve savedAt timestamps for all 3 courses
        Thread.sleep(5)
        saveSyntheticSemester(SyntheticFixture.SEMESTER_STANDARD, semester = 4)
        val afterReplay = runBlocking {
            CourseStore.repository(context, DbScope.FIXTURE).courses("portal-4").first().associateBy { it.course.code }
        }
        assertEquals(afterExpand, afterReplay)

        // 4) Correction must update intended record (CS301) only, preserving CSL302 and HS303 savedAt
        Thread.sleep(5)
        saveSyntheticSemester(SyntheticFixture.SEMESTER_CORRECTION, semester = 4)
        val afterCorrection = runBlocking {
            CourseStore.repository(context, DbScope.FIXTURE).courses("portal-4").first().associateBy { it.course.code }
        }
        assertTrue(afterCorrection["CS301"]!!.course.savedAt > afterReplay["CS301"]!!.course.savedAt)
        assertEquals(35.0, afterCorrection["CS301"]!!.course.finalCie!!, 0.0)
        assertEquals(3, afterCorrection["CS301"]!!.slots.size)
        assertEquals(afterReplay["CSL302"], afterCorrection["CSL302"])
        assertEquals(afterReplay["HS303"], afterCorrection["HS303"])

        // 5) Offline reopen without network verifies all 3 courses from Room
        CourseStore.closeAll()
        val reopened = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "saved")
                .putExtra(GeckoCourseActivity.EXTRA_DB_SCOPE, "fixture"),
        )
        try {
            waitFor(reopened) {
                reopened.findViewById<View>(R.id.saved_panel).visibility == View.VISIBLE &&
                    reopened.findViewById<TextView>(R.id.saved_content).text.toString().contains("HS303")
            }
            instrumentation.runOnMainSync {
                assertEquals(View.GONE, reopened.findViewById<View>(R.id.browser_panel).visibility)
                val text = reopened.findViewById<TextView>(R.id.saved_content).text.toString()
                assertTrue(text.contains("CS301 · Fictional Systems"))
                assertTrue(text.contains("Project: 16.5 / 20"))
                assertTrue(text.contains("Final CIE: 35 / 40"))
                assertTrue(text.contains("CSL302 · Fictional Systems Lab"))
                assertTrue(text.contains("Final CIE: 41 / 50"))
                assertTrue(text.contains("HS303 · Fictional Seminar"))
                assertTrue(text.contains("Report: 0 / 20"))
                assertTrue(text.contains("Final CIE: 0 / 20"))
            }
        } finally {
            finishActivity(reopened)
        }
    }

    @Test
    fun semesterPartialFailuresMissingSavedCourseLateDenialIncompleteDuplicateAndCancel() {
        // Seed Fixture DB with 3 courses and Live DB with LIVE101
        saveSyntheticSemester(SyntheticFixture.SEMESTER_STANDARD, semester = 4)
        runBlocking {
            val livePreview = parsePreview(
                JSONObject()
                    .put("readAt", System.currentTimeMillis())
                    .put("semester", 4)
                    .put("expected", 1)
                    .put(
                        "courses",
                        JSONArray().put(
                            JSONObject()
                                .put("code", "LIVE101")
                                .put("name", "Live Seed Course")
                                .put("percent", 92.0)
                                .put("final", JSONArray().put(40).put(50))
                                .put("slots", JSONArray().put(JSONArray().put("2026-05-01").put(540).put(595).put(true)))
                                .put("marks", JSONArray().put(JSONArray().put("T1").put("PUBLISHED").put(24).put(30))),
                        ),
                    ),
            )
            CourseStore.saveCoursePreview(context, DbScope.LIVE, livePreview, 4)
        }
        val before = runBlocking {
            CourseStore.repository(context, DbScope.FIXTURE).courses("portal-4").first()
        }
        assertEquals(3, before.size)

        // 1) Incomplete roster disables Read semester while allowing single-course read
        val incomplete = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.SEMESTER_INCOMPLETE_ROSTER.key),
        )
        try {
            waitFor(incomplete) { incomplete.findViewById<Button>(R.id.action_read_course).isEnabled }
            instrumentation.runOnMainSync {
                val readSem = incomplete.findViewById<Button>(R.id.action_read_semester)
                assertFalse("Read semester must stay disabled on incomplete roster", readSem.isEnabled)
                assertEquals(
                    incomplete.getString(R.string.status_roster_partial),
                    incomplete.findViewById<TextView>(R.id.bridge_status).text.toString(),
                )
                incomplete.findViewById<Button>(R.id.action_read_course).performClick()
            }
            waitFor(incomplete) { incomplete.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE }
        } finally {
            finishActivity(incomplete)
        }

        // 2) Duplicate roster fails closed without enabling reads or opening review
        val duplicate = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.SEMESTER_DUPLICATE_ROSTER.key),
        )
        try {
            val expectedFail = duplicate.getString(R.string.status_fail_unexpected_payload)
            waitFor(duplicate) {
                duplicate.findViewById<TextView>(R.id.bridge_status).text.toString() == expectedFail
            }
            instrumentation.runOnMainSync {
                assertFalse(duplicate.findViewById<Button>(R.id.action_read_course).isEnabled)
                assertFalse(duplicate.findViewById<Button>(R.id.action_read_semester).isEnabled)
                assertEquals(View.GONE, duplicate.findViewById<View>(R.id.review_panel).visibility)
            }
        } finally {
            finishActivity(duplicate)
        }

        // 3) Late 403 denial after CS301 succeeds stops immediately without requesting HS303
        val lateDenied = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.SEMESTER_LATE_DENIED.key),
        )
        try {
            waitFor(lateDenied) { lateDenied.findViewById<Button>(R.id.action_read_semester).isEnabled }
            instrumentation.runOnMainSync {
                lateDenied.findViewById<Button>(R.id.action_read_semester).performClick()
            }
            val expectedDenied = lateDenied.getString(R.string.status_fail_access_denied)
            waitFor(lateDenied) {
                lateDenied.findViewById<TextView>(R.id.bridge_status).text.toString() == expectedDenied
            }
            val paths = lateDenied.currentServerPathsForTest()
            assertTrue(paths.contains(PrivateCoursePolicy.SYNTHETIC_ATTENDANCE_PATH))
            assertTrue(paths.contains(PrivateCoursePolicy.SYNTHETIC_MARKS_PATH))
            assertTrue(paths.contains(PrivateCoursePolicy.SYNTHETIC_CSL302_ATTENDANCE_PATH))
            assertTrue(paths.contains(PrivateCoursePolicy.SYNTHETIC_CSL302_MARKS_PATH))
            assertFalse("HS303 attendance must not be requested after 403", paths.contains(PrivateCoursePolicy.SYNTHETIC_HS303_ATTENDANCE_PATH))
            assertFalse("HS303 marks must not be requested after 403", paths.contains(PrivateCoursePolicy.SYNTHETIC_HS303_MARKS_PATH))
            instrumentation.runOnMainSync {
                assertEquals(View.GONE, lateDenied.findViewById<View>(R.id.review_panel).visibility)
            }
        } finally {
            finishActivity(lateDenied)
        }

        // 4) Mid-flight cancel aborts read cleanly without opening review or fetching HS303
        val cancelRun = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.SEMESTER_CANCEL.key),
        )
        try {
            waitFor(cancelRun) { cancelRun.findViewById<Button>(R.id.action_read_semester).isEnabled }
            instrumentation.runOnMainSync {
                cancelRun.findViewById<Button>(R.id.action_read_semester).performClick()
            }
            waitFor(cancelRun) {
                cancelRun.findViewById<View>(R.id.read_progress_row).visibility == View.VISIBLE &&
                    cancelRun.findViewById<Button>(R.id.action_cancel_read).isEnabled &&
                    cancelRun.findViewById<TextView>(R.id.read_progress_text).text.toString().contains("CSL302")
            }
            instrumentation.runOnMainSync {
                cancelRun.findViewById<Button>(R.id.action_cancel_read).performClick()
            }
            val expectedCancelled = cancelRun.getString(R.string.status_read_cancelled)
            waitFor(cancelRun) {
                cancelRun.findViewById<TextView>(R.id.bridge_status).text.toString() == expectedCancelled &&
                    cancelRun.findViewById<View>(R.id.read_progress_row).visibility == View.GONE
            }
            Thread.sleep(300)
            instrumentation.runOnMainSync {
                assertEquals(View.GONE, cancelRun.findViewById<View>(R.id.review_panel).visibility)
                assertTrue(cancelRun.findViewById<Button>(R.id.action_read_semester).isEnabled)
            }
            val paths = cancelRun.currentServerPathsForTest()
            assertFalse("HS303 must never be requested after Cancel", paths.contains(PrivateCoursePolicy.SYNTHETIC_HS303_ATTENDANCE_PATH))
            assertFalse("HS303 marks must never be requested after Cancel", paths.contains(PrivateCoursePolicy.SYNTHETIC_HS303_MARKS_PATH))
        } finally {
            finishActivity(cancelRun)
        }

        // 5) Missing previously saved course (HS303 omitted) rejected on Save semester
        val missingCourse = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.SEMESTER_MISSING_COURSE.key),
        )
        try {
            waitFor(missingCourse) { missingCourse.findViewById<Button>(R.id.action_read_semester).isEnabled }
            instrumentation.runOnMainSync {
                missingCourse.findViewById<Button>(R.id.action_read_semester).performClick()
            }
            waitFor(missingCourse) { missingCourse.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE }
            instrumentation.runOnMainSync {
                missingCourse.findViewById<Spinner>(R.id.semester_spinner).setSelection(4)
                missingCourse.findViewById<Button>(R.id.action_save_course).performClick()
            }
            waitFor(missingCourse) {
                missingCourse.findViewById<TextView>(R.id.review_error).visibility == View.VISIBLE
            }
            instrumentation.runOnMainSync {
                val err = missingCourse.findViewById<TextView>(R.id.review_error).text.toString()
                assertTrue(err.contains("HS303"))
            }
        } finally {
            finishActivity(missingCourse)
        }

        // 6) Partial data in later course rolls back entire transaction (CS301 must not update to 92.0%)
        val partialBatch = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.SEMESTER_PARTIAL.key),
        )
        try {
            waitFor(partialBatch) { partialBatch.findViewById<Button>(R.id.action_read_semester).isEnabled }
            instrumentation.runOnMainSync {
                partialBatch.findViewById<Button>(R.id.action_read_semester).performClick()
            }
            waitFor(partialBatch) { partialBatch.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE }
            instrumentation.runOnMainSync {
                partialBatch.findViewById<Spinner>(R.id.semester_spinner).setSelection(4)
                partialBatch.findViewById<Button>(R.id.action_save_course).performClick()
            }
            waitFor(partialBatch) {
                partialBatch.findViewById<TextView>(R.id.review_error).visibility == View.VISIBLE
            }
        } finally {
            finishActivity(partialBatch)
        }

        // Verify Fixture DB matches initial 3-course snapshot identically and Live DB is untouched
        runBlocking {
            val after = CourseStore.repository(context, DbScope.FIXTURE).courses("portal-4").first()
            assertEquals(before, after)

            val live = CourseStore.repository(context, DbScope.LIVE).courses("portal-4").first()
            assertEquals(listOf("LIVE101"), live.map { it.course.code })
        }
    }

    @Test
    fun semesterFutureDatesRequireConsentAndPreserveAllFutureCourse() {
        val activity = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, SyntheticFixture.SEMESTER_FUTURE.key),
        )
        try {
            waitFor(activity) { activity.findViewById<Button>(R.id.action_read_semester).isEnabled }
            instrumentation.runOnMainSync {
                activity.findViewById<Button>(R.id.action_read_semester).performClick()
            }
            waitFor(activity) { activity.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE }

            val date1 = LocalDate.now().plusDays(3).toString()
            val date2 = LocalDate.now().plusDays(4).toString()
            instrumentation.runOnMainSync {
                activity.findViewById<Spinner>(R.id.semester_spinner).setSelection(4)
                val futureBox = activity.findViewById<View>(R.id.future_dates_box)
                val futureText = activity.findViewById<TextView>(R.id.future_dates_text).text.toString()
                val summary = activity.findViewById<TextView>(R.id.review_summary).text.toString()
                val confirm = activity.findViewById<CheckBox>(R.id.future_dates_confirm)
                val save = activity.findViewById<Button>(R.id.action_save_course)

                assertEquals(View.VISIBLE, futureBox.visibility)
                assertTrue(futureText.contains("CS301: $date1"))
                assertTrue(futureText.contains("CSL302: $date2"))
                assertTrue(summary.contains("No completed attendance entries"))
                assertFalse("Save semester must stay disabled until future dates confirmed", save.isEnabled)

                confirm.isChecked = true
                assertTrue(save.isEnabled)
                save.performClick()
            }

            waitFor(activity) {
                activity.findViewById<View>(R.id.saved_panel).visibility == View.VISIBLE &&
                    activity.findViewById<TextView>(R.id.saved_content).text.toString().contains("HS303")
            }

            runBlocking {
                val courses = CourseStore.repository(context, DbScope.FIXTURE)
                    .courses("portal-4")
                    .first()
                    .associateBy { it.course.code }
                assertEquals(setOf("CS301", "CSL302", "HS303"), courses.keys)

                val cs301 = courses["CS301"]!!
                assertEquals(1, cs301.slots.size)
                assertEquals(1, cs301.course.present)
                assertEquals(0, cs301.course.absent)
                assertEquals(89.5, cs301.course.reportedPercent!!, 0.0)

                val csl302 = courses["CSL302"]!!
                assertTrue(csl302.slots.isEmpty())
                assertNull(csl302.course.present)
                assertNull(csl302.course.absent)
                assertNull(csl302.course.conducted)
                assertEquals(82.5, csl302.course.reportedPercent!!, 0.0)

                val hs303 = courses["HS303"]!!
                assertEquals(1, hs303.slots.size)
                assertEquals(100.0, hs303.course.reportedPercent!!, 0.0)
            }
        } finally {
            finishActivity(activity)
        }
    }

    private fun saveSyntheticFixture(fixture: SyntheticFixture, semester: Int) {
        val activity = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, fixture.key),
        )
        try {
            waitFor(activity) { activity.findViewById<Button>(R.id.action_read_course).isEnabled }
            instrumentation.runOnMainSync {
                activity.findViewById<Button>(R.id.action_read_course).performClick()
            }
            waitFor(activity) { activity.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE }
            instrumentation.runOnMainSync {
                activity.findViewById<Spinner>(R.id.semester_spinner).setSelection(semester)
                activity.findViewById<Button>(R.id.action_save_course).performClick()
            }
            waitFor(activity) {
                activity.findViewById<View>(R.id.saved_panel).visibility == View.VISIBLE &&
                    activity.findViewById<TextView>(R.id.saved_content).text.toString().contains("CS301")
            }
        } finally {
            finishActivity(activity)
        }
    }

    private fun saveSyntheticSemester(fixture: SyntheticFixture, semester: Int) {
        val activity = launchActivity(
            Intent(context, GeckoCourseActivity::class.java)
                .putExtra(GeckoCourseActivity.EXTRA_START_MODE, "synthetic")
                .putExtra(GeckoCourseActivity.EXTRA_FIXTURE, fixture.key),
        )
        try {
            waitFor(activity) { activity.findViewById<Button>(R.id.action_read_semester).isEnabled }
            instrumentation.runOnMainSync {
                activity.findViewById<Button>(R.id.action_read_semester).performClick()
            }
            waitFor(activity) { activity.findViewById<View>(R.id.review_panel).visibility == View.VISIBLE }
            instrumentation.runOnMainSync {
                activity.findViewById<Spinner>(R.id.semester_spinner).setSelection(semester)
                activity.findViewById<Button>(R.id.action_save_course).performClick()
            }
            waitFor(activity) {
                activity.findViewById<View>(R.id.saved_panel).visibility == View.VISIBLE &&
                    activity.findViewById<TextView>(R.id.saved_content).text.toString().contains("HS303")
            }
        } finally {
            finishActivity(activity)
        }
    }

    private fun launchActivity(intent: Intent): GeckoCourseActivity {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return instrumentation.startActivitySync(intent) as GeckoCourseActivity
    }

    private fun finishActivity(activity: GeckoCourseActivity) {
        instrumentation.runOnMainSync {
            if (!activity.isFinishing && !activity.isDestroyed) {
                activity.finish()
            }
        }
        instrumentation.waitForIdleSync()
    }

    private fun waitFor(activity: GeckoCourseActivity, timeoutMs: Long = 35_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            var matched = false
            instrumentation.runOnMainSync {
                if (!activity.isDestroyed) {
                    matched = predicate()
                }
            }
            if (matched) return
            Thread.sleep(100)
        }
        var status = ""
        instrumentation.runOnMainSync {
            status = activity.findViewById<TextView>(R.id.bridge_status).text.toString()
        }
        throw AssertionError("Condition not met within ${timeoutMs}ms (status='$status')")
    }
}
