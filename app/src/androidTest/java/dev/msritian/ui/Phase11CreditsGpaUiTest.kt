package dev.msritian.ui

import dev.msritian.portal.configure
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

internal fun syntheticCreditsFile(context: android.content.Context, database: String): java.io.File {
    require(database.startsWith("test-"))
    val hash = java.security.MessageDigest.getInstance("SHA-256").digest(database.toByteArray())
        .take(16).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
    return context.noBackupFilesDir.resolve("phase11-credits-v1-$hash.json")
}

class Phase11CreditsGpaUiTest {
    // Run once with -e gpaRestart seed, force-stop, then run with -e gpaRestart reopen.
    @Test
    fun offlineProcessRestart() = runBlocking {
        val phase = InstrumentationRegistry.getArguments().getString("gpaRestart")
        PortalSyncEnvironment.configureTestEnvironment("test-gpa-restart.db") { error("Offline only") }
        val profile = "fixture"
        try {
            if (phase != "reopen") {
                CreditsGpaStore.clearForTests(app)
                CreditsGpaStore.saveCourseScenario(app, profile, "CS401", 3.0, 0.0)
                CreditsGpaStore.saveTarget(app, profile, "CS401", 0.0, "A")
                CreditsGpaStore.backupState(app, profile)
            }
            val saved = CreditsGpaStore.getAccountState(app, profile)
            assertEquals(dev.msritian.credits.CourseScenarioInput("CS401", 3.0, 0.0, 0.0, "A"),
                saved.semesterInputs[profile]?.get("CS401"))
        } finally {
            if (phase != "seed") CreditsGpaStore.clearForTests(app)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun interruptedAtomicWritesRespectCommittedBaseAndLegacyBackup() {
        val file = syntheticCreditsFile(app, "test-atomic.db")
        val legacy = java.io.File(file.path + ".bak")
        val pending = java.io.File(file.path + ".new")
        val atomic = android.util.AtomicFile(file)
        atomic.delete()
        try {
            val store = dev.msritian.credits.CreditsGpaFileStore.atomic(file)
            val saved = store.saveTarget("fixture", "CS401", 0.0, "A")
            val bytes = file.readBytes()
            legacy.writeText("{")
            assertEquals(dev.msritian.credits.CreditsStatus.CORRUPT, store.reload())
            check(runCatching { store.saveTarget("fixture", "CS401", 20.0, null) }.isFailure)
            check(bytes.contentEquals(file.readBytes()) && legacy.readText() == "{")
            check(legacy.delete())
            check(file.renameTo(legacy))
            val recovered = dev.msritian.credits.CreditsGpaFileStore.atomic(file)
            assertEquals(saved, recovered.getAccountState(saved.accountKey))
            pending.writeText("{")
            assertEquals(saved, recovered.export(saved.accountKey))
            check(bytes.contentEquals(file.readBytes()))
            check(!pending.exists())
            check(file.delete())
            pending.writeText("{")
            val interrupted = dev.msritian.credits.CreditsGpaFileStore.atomic(file)
            check(runCatching { interrupted.saveTarget("fixture", "CS401", 20.0, null) }.isFailure)
            check(!file.exists() && pending.readText() == "{")
        } finally {
            atomic.delete()
        }
    }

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
        if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        assertEquals("Unexpected UI label found: $label", 0, countVisibleLabels(label))
    }

    private fun assertNoLabelContaining(substring: String) {
        runner.uiAutomation.waitForIdle(300, 5000)
        if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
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
            if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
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
            if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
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
        fun awaitSecureWindow(expected: Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 5000L
            while (SystemClock.elapsedRealtime() < deadline) {
                var secure = false
                runner.runOnMainSync {
                    secure = activity.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0
                }
                if (secure == expected) return
                SystemClock.sleep(50)
            }
            fail("Expected FLAG_SECURE=$expected")
        }
        try {
            awaitLabel(app.expectedHomeGreeting())

            click("Profile")
            awaitLabel("Published records")
            awaitSecureWindow(false)
            awaitLabel("GPA records hidden")
            assertNoLabel("Overall CGPA")
            click("Show GPA records")
            awaitLabel("Overall CGPA")
            click("Hide GPA records")
            awaitLabel("Show GPA records")
            awaitLabel("GPA records hidden")
            assertNoLabel("Overall CGPA")
            val predictorLabel = app.getString(R.string.phase11_card_title)
            assertNoLabel(predictorLabel)
            click("Academics")
            awaitLabel("Attendance by subject")
            assertNoLabel(predictorLabel)
            click("Marks")
            awaitLabel("Final CIE by subject")
            awaitLabel(app.getString(R.string.credits_gpa_entry_subtitle))
            click(app.getString(R.string.phase11_card_title))
            val back = awaitNode("Marks parent") { it.contentDescription?.toString() == "Back to marks" }
            val heading = awaitNode("Credits title") { it.text?.toString() == predictorLabel }
            val parentBounds = android.graphics.Rect().also { back.getBoundsInScreen(it) }
            val titleBounds = android.graphics.Rect().also { heading.getBoundsInScreen(it) }
            check(kotlin.math.abs(parentBounds.centerY() - titleBounds.centerY()) <= 1)
            check(parentBounds.right <= titleBounds.left)
            assertNoLabel("Published records")
            awaitLabelContaining("Below the 20/50 CIE cutoff")
            awaitSecureWindow(false)
            val hint = app.getString(R.string.gpa_set_credits_hint)
            val locked = awaitNode("locked exam slider") { it.contentDescription?.toString() == hint }
            val bounds = android.graphics.Rect()
            locked.getBoundsInScreen(bounds)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                runner.uiAutomation.executeShellCommand(
                    "input swipe ${bounds.centerX()} ${bounds.centerY()} ${bounds.left + 8} ${bounds.centerY()} 300"
                )
            ).use { it.readBytes() }
            awaitLabel("Score 35/50 in SEE for an A+")
            awaitLabel("SEE marks needed (out of 50)")
            awaitLabel("B+ · 17.5 (pass)")
            assertNoLabel("B · 17.5 (pass)")
            click("O · 41")
            awaitLabel("Score 35/50 in SEE for an A+")
            click("Set credits")
            click("4 credits")
            awaitLabel("4 cr")
            awaitLabel("Score 35/50 in SEE for an A+")
            click("O · 41")
            awaitLabel("Score 41/50 in SEE for an O")
            click("Back to marks")
            awaitLabel("Final CIE by subject")
            awaitSecureWindow(false)
            click("Profile")
            awaitLabel("Published records")
            awaitSecureWindow(false)
            assertNoLabel("Overall CGPA")
            assertNoLabel(predictorLabel)

            // 4. Verify zero Room mutation & offline reopening.
            assertEquals(initialSaved, runBlocking { repo.courses(profileId).first() })
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            CreditsGpaStore.reloadForTests(app)
            activity = launch()
            awaitLabel(app.expectedHomeGreeting())
            click("Academics")
            click("Marks")
            click(app.getString(R.string.phase11_card_title))
            awaitLabel("4 cr")
            awaitLabel("Score 41/50 in SEE for an O")
            val file = syntheticCreditsFile(app, dbName)
            val held = java.io.File(file.path + ".held")
            check(file.renameTo(held))
            try {
                CreditsGpaStore.reloadForTests(app)
                awaitLabel("Retry loading GPA")
                assertNoLabel("Set credits")
            } finally {
                check(held.renameTo(file))
            }
            click("Retry loading GPA")
            awaitLabel("4 cr")
            awaitLabel("Score 41/50 in SEE for an O")

            // 5. Verify account isolation when switching to a different USN.
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            val other = store.configure("1MS24ZZ099", LocalDate.of(2001, 5, 10))
            val otherProfileId = "portal-${other.id}-4"
            runBlocking {
                DashboardModel.sharedRepository(app).savePortalBatch(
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
            awaitLabel(app.expectedHomeGreeting())
            click("Academics")
            click("Marks")
            click(app.getString(R.string.phase11_card_title))
            awaitLabel("Set credits")
            assertNoLabel("4 cr")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
