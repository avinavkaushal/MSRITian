package dev.msritian.ui

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.credits.AccountCreditsState
import dev.msritian.credits.CreditsStatus
import dev.msritian.credits.CreditsView
import dev.msritian.credits.ProfileGpa
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.portal.ExamHistory
import dev.msritian.portal.ExamPeriod
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.portal.dashboardBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReadabilityUiTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application

    private fun launch(): MainActivity = runner.startActivitySync(
        Intent(runner.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    ) as MainActivity

    private fun collectVisibleLabels(): List<String> {
        if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        val root = runner.uiAutomation.rootInActiveWindow ?: return emptyList()
        val result = mutableListOf<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isVisibleToUser) {
                node.text?.toString()?.takeIf { it.isNotBlank() }?.let(result::add)
                node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(result::add)
            }
            repeat(node.childCount) { node.getChild(it)?.let(queue::add) }
        }
        return result
    }

    private fun awaitLabel(label: String) {
        repeat(100) {
            if (collectVisibleLabels().any { it == label }) return
            SystemClock.sleep(50)
        }
        error("Missing label: $label in ${collectVisibleLabels()}")
    }

    private fun tapLabel(activity: MainActivity, label: String) {
        val bounds = dashboardBounds(activity, label)
        val down = SystemClock.uptimeMillis()
        for (action in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
            val event = android.view.MotionEvent.obtain(
                down,
                SystemClock.uptimeMillis(),
                action,
                bounds.exactCenterX(),
                bounds.exactCenterY(),
                0,
            )
            runner.sendPointerSync(event)
            event.recycle()
        }
        runner.waitForIdleSync()
    }

    @Test
    fun profileGpaKeepsColumnsLabeledAndMaskStableWithoutJump() {
        val db = "test-readability-profile.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline fixture") }
        val activity = launch()
        val records = mutableStateOf<CreditsView?>(null)
        val ready = CreditsView(
            AccountCreditsState(
                accountKey = "sample",
                examHistory = ExamHistory(
                    overall = 8.67,
                    terms = listOf(ExamPeriod("Odd Dec 2026", sgpa = 8.40, cgpa = 8.67)),
                    readAt = 1L,
                ),
            ),
            CreditsStatus.READY,
        )
        try {
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(false) {
                        Column(Modifier.padding(24.dp)) {
                            ProfileGpa("sample", records)
                            Text("Preferences")
                        }
                    }
                }
            }
            awaitLabel("Loading GPA records")
            val beforeBounds = dashboardBounds(activity, "Preferences")
            val loadingLabels = collectVisibleLabels()
            assertTrue(loadingLabels.contains("GPA records hidden"))
            assertFalse(loadingLabels.contains("8.67"))
            assertFalse(loadingLabels.contains("8.40"))
            assertFalse(loadingLabels.contains("SGPA"))
            assertFalse(loadingLabels.contains("CGPA"))

            runner.runOnMainSync { records.value = ready }
            awaitLabel("Show GPA records")
            assertEquals(beforeBounds, dashboardBounds(activity, "Preferences"))
            val maskedLabels = collectVisibleLabels()
            assertTrue(maskedLabels.contains("GPA records hidden"))
            assertFalse(maskedLabels.contains("8.67"))
            assertFalse(maskedLabels.contains("8.40"))

            tapLabel(activity, "Show GPA records")
            awaitLabel("SGPA")
            awaitLabel("CGPA")
            awaitLabel("8.40")
            awaitLabel("8.67")
            assertEquals(beforeBounds, dashboardBounds(activity, "Preferences"))

            tapLabel(activity, "Hide GPA records")
            awaitLabel("Show GPA records")
            val reMaskedLabels = collectVisibleLabels()
            assertTrue(reMaskedLabels.contains("GPA records hidden"))
            assertFalse(reMaskedLabels.contains("8.67"))
            assertFalse(reMaskedLabels.contains("8.40"))
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun courseDetailDistinguishesBenchmarkAndHidesRawIssueCode() {
        val db = "test-readability-course.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline fixture") }
        val activity = launch()
        val snapshot = mutableStateOf(
            CourseSnapshot(
                course = Course(
                    id = "sample:CS302",
                    profileId = "sample",
                    code = "CS302",
                    name = "Synthetic Algorithms",
                    type = CourseType.THEORY,
                    present = 16,
                    absent = 4,
                    conducted = 20,
                    reportedPercent = 80.0,
                    threshold = 85.0,
                    attendanceIssue = "ATT_STATUS",
                ),
            ),
        )
        try {
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(false) {
                        Column(Modifier.padding(24.dp)) {
                            CourseDetailScreen(snapshot.value, LocalDate.of(2026, 5, 20)) {}
                        }
                    }
                }
            }
            awaitLabel("Below 85% target")
            awaitLabel("Meets 75% benchmark")
            val labels = collectVisibleLabels()
            assertTrue(labels.none { it.contains("ATT_") })
            assertTrue(labels.any { it.contains("present or absent labels") })

            runner.runOnMainSync {
                snapshot.value = snapshot.value.copy(
                    course = snapshot.value.course.copy(threshold = 75.0, attendanceIssue = null),
                )
            }
            awaitLabel("Meets 75% target")
            awaitLabel("Below 85% benchmark")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
