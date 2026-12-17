package dev.msritian.ui

import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.datastore.preferences.core.edit
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.credits.CreditsGpaStore
import dev.msritian.credits.PublishedCourseAcademicMeta
import dev.msritian.credits.PublishedExamEligibility
import dev.msritian.credits.PublishedSemesterAcademicMeta
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Assessment
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.courseKey
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class Phase11CreditsGpaUiTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application

    private fun findNodes(predicate: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
        val root = runner.uiAutomation.rootInActiveWindow ?: return emptyList()
        val result = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
            if (node.packageName == app.packageName && predicate(node)) {
                result += node
            }
        }
        return result
    }

    private fun countVisibleLabels(label: String): Int =
        findNodes {
            it.isVisibleToUser &&
                (it.text?.toString() == label || it.contentDescription?.toString() == label)
        }.size

    private fun assertNoLabel(label: String) {
        runner.uiAutomation.waitForIdle(300, 5000)
        runner.uiAutomation.clearCache()
        assertEquals("Unexpected UI label found: $label", 0, countVisibleLabels(label))
    }

    private fun assertNoLabelContaining(substring: String) {
        runner.uiAutomation.waitForIdle(300, 5000)
        runner.uiAutomation.clearCache()
        val matches = findNodes {
            it.isVisibleToUser && (
                it.text?.toString()?.contains(substring, ignoreCase = true) == true ||
                    it.contentDescription?.toString()?.contains(substring, ignoreCase = true) == true
                )
        }
        assertEquals("Unexpected UI label containing '$substring'", 0, matches.size)
    }

    private var scrollForwardNext = true

    private fun scrollIntoView(target: AccessibilityNodeInfo?) {
        if (target != null && target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)) {
            return
        }
        val action = if (scrollForwardNext) {
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
        } else {
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
        }
        var moved = false
        findNodes { it.isScrollable && it.isVisibleToUser }.forEach { container ->
            if (container.performAction(action)) moved = true
        }
        if (!moved) scrollForwardNext = !scrollForwardNext
    }

    private fun awaitNode(
        description: String,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 25_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            runner.uiAutomation.clearCache()
            val match = findNodes { it.isVisibleToUser && predicate(it) }.firstOrNull()
            if (match != null) return match
            scrollIntoView(findNodes(predicate).firstOrNull())
            SystemClock.sleep(150)
        }
        fail("Timed out waiting for synthetic Phase 11 UI: $description")
        error("Unreachable")
    }

    private fun clickNode(
        description: String,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ) {
        val deadline = SystemClock.elapsedRealtime() + 25_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            runner.uiAutomation.clearCache()
            val match = findNodes { it.isVisibleToUser && predicate(it) }.firstOrNull()
            if (match != null) {
                var action: AccessibilityNodeInfo? = match
                while (action != null && !action.isClickable) action = action.parent
                if (action?.isEnabled == true && action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            } else {
                scrollIntoView(findNodes(predicate).firstOrNull())
            }
            SystemClock.sleep(150)
        }
        fail("Timed out clicking synthetic Phase 11 UI: $description")
    }

    private fun awaitLabel(label: String) {
        awaitNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
    }

    private fun awaitLabelContaining(substring: String) {
        awaitNode(substring) {
            it.text?.toString()?.contains(substring) == true ||
                it.contentDescription?.toString()?.contains(substring) == true
        }
    }

    private fun click(label: String) =
        clickNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }

    private fun setEditableField(index: Int, value: String) {
        val deadline = SystemClock.elapsedRealtime() + 25_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            runner.uiAutomation.clearCache()
            val editables = findNodes { it.isEditable }
            if (index >= editables.size) scrollIntoView(null)
            val target = editables.getOrNull(index)
            if (target != null) {
                if (!target.isVisibleToUser) {
                    scrollIntoView(target)
                    SystemClock.sleep(120)
                }
                target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                runner.waitForIdleSync()
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                }
                if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                    runner.uiAutomation.waitForIdle(300, 5000)
                    if (runner.uiAutomation.windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }) {
                        runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                        runner.uiAutomation.waitForIdle(300, 5000)
                    }
                    return
                }
            }
            SystemClock.sleep(150)
        }
        fail("Timed out setting editable field index $index")
    }

    private fun launch() = runner.startActivitySync(
        Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    )

    @Test
    fun creditsEligibilitySgpaCgpaHooksPersistOfflineAndStayAccountScoped() {
        val dbName = "test-phase11-ui.db"
        PortalSyncEnvironment.configureTestEnvironment(dbName) {
            error("Offline Phase 11 verification must not launch browser sync")
        }
        fun reset() {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            CreditsGpaStore.clearForTests(app)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        }
        reset()

        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ098", LocalDate.of(2000, 4, 20))
        val profileId = "portal-${account.id}-4"
        val profile = Profile(profileId, "Mira Example", 4)
        val repo = DashboardModel.sharedRepository(app)

        val cs401Id = courseKey(profileId, "CS401")
        val cs402Id = courseKey(profileId, "CS402")
        val batch = AcademicBatch(
            profile = profile,
            courses = listOf(
                CourseSnapshot(
                    course = Course(
                        id = cs401Id,
                        profileId = profileId,
                        code = "CS401",
                        name = "Synthetic Operating Systems",
                        type = CourseType.THEORY,
                        present = 38,
                        absent = 2,
                        conducted = 40,
                        reportedPercent = 95.0,
                        equalWeight = true,
                        finalCie = 49.0,
                        maxCie = 50.0,
                    ),
                    assessments = listOf(
                        Assessment(cs401Id, "t1", "CIE 1", "CIE", Publication.PUBLISHED, 29.0, 30.0),
                    ),
                ),
                CourseSnapshot(
                    course = Course(
                        id = cs402Id,
                        profileId = profileId,
                        code = "CS402",
                        name = "Synthetic Compilers",
                        type = CourseType.THEORY,
                        present = 10,
                        absent = 10,
                        conducted = 20,
                        reportedPercent = 50.0,
                        equalWeight = true,
                        finalCie = 0.0,
                        maxCie = 50.0,
                    ),
                    assessments = listOf(
                        Assessment(cs402Id, "t1", "CIE 1", "CIE", Publication.PUBLISHED, 0.0, 30.0),
                    ),
                ),
            ),
        )

        runBlocking {
            repo.savePortalBatch(batch, System.currentTimeMillis())
        }
        // Explicitly publish eligibility on CS402 (eligible despite 50% attendance) while leaving CS401 unknown.
        CreditsGpaStore.savePublishedCourses(
            context = app,
            profileId = profileId,
            entries = listOf(
                PublishedCourseAcademicMeta(
                    courseCode = "CS402",
                    credits = 3.0,
                    examEligibility = PublishedExamEligibility.ELIGIBLE,
                    eligibilityDetail = "Verified by synthetic fixture",
                ),
            ),
            knownCourseCodes = setOf("CS401", "CS402"),
        )
        val initialSaved = runBlocking { repo.courses(profileId).first() }

        var activity = launch()
        try {
            awaitLabel("Welcome back")

            // 1. Check CourseDetailScreen hook: CS401 remains Unknown despite 95% attendance and 49/50 CIE.
            click("Academics")
            click("Synthetic Operating Systems")
            awaitLabel("Credits & exam eligibility")
            awaitLabel("Unknown")
            awaitLabelContaining("Attendance does not determine eligibility")
            click(app.getString(R.string.phase11_edit_scenario_action))
            setEditableField(0, "4")
            setEditableField(1, "9")
            click(app.getString(R.string.phase11_save))
            awaitLabelContaining("4 cr · 9/10 pt")
            click(app.getString(R.string.course_detail_back))

            // 2. Check MarksSection closed hook (omits literal "CGPA" label) & MarksCourseDetailSheet hook.
            click(app.getString(R.string.academics_segment_marks))
            awaitLabel(app.getString(R.string.phase11_card_title))
            awaitLabel("9.00")
            awaitLabelContaining("1 eligible · 0 not eligible · 1 unknown")
            assertNoLabelContaining("CGPA")

            click("Synthetic Compilers")
            awaitLabel("Credits & exam eligibility")
            awaitLabel("Eligible")
            awaitLabel("3 cr")
            assertNoLabelContaining("CGPA")
            click(app.getString(R.string.phase11_edit_scenario_action))
            // Keep published 3 cr blank and enter published-style 0 grade point.
            setEditableField(1, "0")
            click(app.getString(R.string.phase11_save))
            awaitLabelContaining("0/10 pt")
            click("Done")

            // Weighted SGPA = (4*9 + 3*0) / 7 = 5.14
            awaitLabel("5.14")

            // 3. Open full SemesterCreditsAndGpaSheet: add prior term, switch scale, check warning, restore scale.
            click(app.getString(R.string.phase11_card_title))
            awaitLabel("Published records")
            awaitLabel("Scenario estimate")
            awaitLabel("5.14")
            click(app.getString(R.string.phase11_add_prior_term))
            setEditableField(0, "Semester 1")
            setEditableField(1, "1")
            setEditableField(2, "20")
            setEditableField(3, "8.5")
            click(app.getString(R.string.phase11_save))
            // Cumulative CGPA = (36 + 0 + 170) / 27 = 7.63
            awaitLabel("7.63")

            click("4")
            awaitLabelContaining("Check scale")
            click("10")
            awaitLabel("7.63")
            click(app.getString(R.string.phase11_done))

            // 4. Verify zero Room mutation & offline reopening.
            assertEquals(initialSaved, runBlocking { repo.courses(profileId).first() })
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            CreditsGpaStore.reloadForTests(app)
            activity = launch()
            awaitLabel("Welcome back")
            click("Academics")
            click(app.getString(R.string.academics_segment_marks))
            awaitLabel("5.14")
            awaitLabel("7.63")

            // 5. Verify account isolation when switching to a different USN.
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            val other = store.configure("1MS24ZZ099", LocalDate.of(2001, 5, 10))
            val otherProfileId = "portal-${other.id}-4"
            runBlocking {
                repo.savePortalBatch(
                    AcademicBatch(
                        profile = Profile(otherProfileId, "Other Student", 4),
                        courses = listOf(
                            CourseSnapshot(
                                Course(
                                    id = courseKey(otherProfileId, "CS401"),
                                    profileId = otherProfileId,
                                    code = "CS401",
                                    name = "Other Course",
                                    type = CourseType.THEORY,
                                    present = 18,
                                    absent = 2,
                                    conducted = 20,
                                    reportedPercent = 90.0,
                                    equalWeight = true,
                                ),
                            ),
                        ),
                    ),
                    System.currentTimeMillis(),
                )
            }
            activity = launch()
            awaitLabel("Welcome back")
            click("Academics")
            click(app.getString(R.string.academics_segment_marks))
            awaitLabel(app.getString(R.string.phase11_card_title))
            assertNoLabel("5.14")
            assertNoLabel("7.63")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
