package dev.msritian.portal

import dev.msritian.ui.expectedHomeGreeting
import dev.msritian.diagnostics.AppLogs
import dev.msritian.diagnostics.AppEvent
import dev.msritian.diagnostics.RequestTrace

import android.app.Application
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.DEMO_PROFILE
import dev.msritian.data.Profile
import dev.msritian.data.courseKey
import dev.msritian.data.dayOfWeekFullName
import dev.msritian.data.dayOfWeekShortName
import dev.msritian.data.demoBatch
import dev.msritian.data.formatTimeMinute
import dev.msritian.geckocourse.PrivateCoursePolicy
import dev.msritian.geckocourse.PrivateCoursePolicy.SyntheticFixture
import dev.msritian.geckocourse.SyntheticFixtureServer
import dev.msritian.ui.DashboardModel
import dev.msritian.ui.ForegroundSyncWindow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.mozilla.geckoview.GeckoRuntimeSettings
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import dev.msritian.data.partitionAttendance

class PortalDashboardTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application
    private val database = "test-portal-dashboard.db"

    internal class FixtureTarget(server: SyntheticFixtureServer) : PortalBridgePolicy.SessionTarget {
        private val fixture = server
        override val initialUrl = fixture.start()
        override val allowInsecureConnections = GeckoRuntimeSettings.ALLOW_ALL
        override fun isAllowedTopLevelLoad(
            candidateUri: String?,
            target: Int,
            isRedirect: Boolean,
            isDirectNavigation: Boolean,
            consumedInitialLoad: Boolean,
        ) = PrivateCoursePolicy.isAllowedTopLevelLoad(
            PrivateCoursePolicy.SessionMode.SYNTHETIC,
            candidateUri,
            initialUrl,
            target,
            isRedirect,
            isDirectNavigation,
            consumedInitialLoad,
        )

        @Volatile var blockedFrameSeen = false
        override fun isAllowedSubframeLoad(candidateUri: String?): Boolean {
            if (candidateUri == initialUrl.substringBeforeLast('/') + "/cs301-marks") blockedFrameSeen = true
            return false
        }

        fun assertFrameBlocked() {
            assertTrue("Expected GeckoView to request the synthetic frame", blockedFrameSeen)
            val paths = fixture.requestedPaths
            assertEquals(1, paths.count { it == "/cs301-marks" })
            // The first course's paired requests may reach the server in either order.
            assertEquals(1, paths.count { it == "/cs301-attendance" })
            val next = paths.indexOfFirst { it.startsWith("/csl302-") }
            if (next >= 0) {
                assertTrue(paths.indexOf("/cs301-attendance") < next)
                assertTrue(paths.indexOf("/cs301-marks") < next)
            }
        }

        fun assertStoppedAtSecondCourse() {
            val paths = fixture.requestedPaths
            assertEquals(1, paths.count { it == "/csl302-marks" })
            assertFalse(paths.any { it.startsWith("/hs303-") })
        }

        override fun isAllowedLocation(url: String?, initialReached: Boolean) =
            url == initialUrl || (!initialReached && (url == null || url == "about:blank"))

        override fun isAllowedSenderUrl(senderUrl: String?) = senderUrl == initialUrl

        @Volatile var closed = false
        override fun onSessionClosed() {
            fixture.close()
            closed = true
        }
    }

    private fun findNodes(predicate: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
        runner.uiAutomation.clearCache()
        val root = runner.uiAutomation.rootInActiveWindow ?: return emptyList()
        val result = mutableListOf<AccessibilityNodeInfo>()
        val nodes = ArrayDeque<AccessibilityNodeInfo>()
        nodes.add(root)
        while (nodes.isNotEmpty()) {
            val node = nodes.removeFirst()
            for (i in 0 until node.childCount) node.getChild(i)?.let { nodes.add(it) }
            if (node.packageName == app.packageName && predicate(node)) {
                result.add(node)
            }
        }
        return result
    }

    private fun countVisibleLabels(label: String): Int =
        findNodes { it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label) }.size

    private fun assertNoLabel(label: String) {
        runner.waitForIdleSync()
        assertEquals("Unexpected UI label found: $label", 0, countVisibleLabels(label))
    }

    private fun assertRowAbsent(fragment: String) {
        runner.uiAutomation.waitForIdle(300, 5000)
        assertTrue("Unexpected timetable row containing $fragment", findNodes {
            it.isVisibleToUser && (it.text?.contains(fragment) == true ||
                it.contentDescription?.contains(fragment) == true)
        }.isEmpty())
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
        val deadline = SystemClock.elapsedRealtime() + 25000
        while (SystemClock.elapsedRealtime() < deadline) {
            val visibleMatch = findNodes { it.isVisibleToUser && predicate(it) }.firstOrNull()
            if (visibleMatch != null) return visibleMatch
            scrollIntoView(findNodes(predicate).firstOrNull())
            SystemClock.sleep(150)
        }
        fail("Timed out waiting for fictional test UI: $description")
        error("Unreachable")
    }

    private fun clickNode(
        description: String,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ) {
        val deadline = SystemClock.elapsedRealtime() + 25000
        while (SystemClock.elapsedRealtime() < deadline) {
            val match = findNodes { it.isVisibleToUser && predicate(it) }.firstOrNull()
            if (match != null) {
                var action: AccessibilityNodeInfo? = match
                while (action != null && !action.isClickable &&
                    action.actionList.none { it.id == AccessibilityNodeInfo.ACTION_CLICK }
                ) action = action.parent
                if (action?.isEnabled == true && action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            } else {
                scrollIntoView(findNodes(predicate).firstOrNull())
            }
            SystemClock.sleep(150)
        }
        fail("Timed out clicking fictional test UI: $description")
    }

    private fun awaitLabel(label: String, click: Boolean = false) {
        if (click) {
            clickNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
        } else {
            awaitNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
        }
    }

    private fun awaitLabelContaining(substring: String) {
        awaitNode(substring) {
            it.text?.toString()?.contains(substring) == true ||
                it.contentDescription?.toString()?.contains(substring) == true
        }
    }

    private fun clickByContentDescriptionPrefix(prefix: String) {
        clickNode("desc:$prefix") { it.contentDescription?.toString()?.startsWith(prefix) == true }
    }

    private fun clickLabelContaining(substring: String) {
        clickNode("contains:$substring") {
            it.text?.toString()?.contains(substring) == true ||
                it.contentDescription?.toString()?.contains(substring) == true
        }
    }

    private fun setEditableField(index: Int, value: String) {
        val deadline = SystemClock.elapsedRealtime() + 25000
        while (SystemClock.elapsedRealtime() < deadline) {
            val target = findNodes { it.isEditable }.getOrNull(index)
            if (target == null || !target.isVisibleToUser) {
                scrollIntoView(target)
            } else if (target.isEnabled) {
                // Focus and IME transitions can invalidate the node between SET_TEXT and
                // readback. Reacquire and retry within the same deadline, without appending.
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                }
                if (target.text?.toString() != value) {
                    target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                }
                runner.uiAutomation.waitForIdle(300, 5000)
                if (runner.uiAutomation.windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }) {
                    runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                    runner.uiAutomation.waitForIdle(300, 5000)
                }
                val current = findNodes { it.isEditable }.getOrNull(index)
                if (current?.text?.toString() == value) return
            }
            SystemClock.sleep(150)
        }
        fail("Timed out setting editable field index $index")
    }

    private fun swipeHorizontal(bounds: Rect, leftToRight: Boolean) {
        val start = SystemClock.uptimeMillis()
        val y = bounds.centerY().toFloat()
        val startX = if (leftToRight) bounds.left + bounds.width() * 0.15f else bounds.right - bounds.width() * 0.15f
        val endX = if (leftToRight) bounds.right - bounds.width() * 0.15f else bounds.left + bounds.width() * 0.15f
        for (step in 0..15) {
            val action = when (step) {
                0 -> MotionEvent.ACTION_DOWN
                15 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val x = startX + (endX - startX) * (step / 15f)
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                assertTrue(runner.uiAutomation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
            SystemClock.sleep(14)
        }
    }

    private fun click(label: String) = awaitLabel(label, true)
    private fun launch() = runner.startActivitySync(
        Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    )

    @Test fun tenSubjectCharts() {
        val db = "test-ten-subjects.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline chart test") }
        DashboardModel.closeSharedDatabase()
        app.deleteDatabase(db)
        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
        val profile = Profile("portal-${account.id}-3", "Mira Example", 3)
        val rows = (1..10).map { i ->
            val code = "CS${100 + i}"
            CourseSnapshot(Course(courseKey(profile.id, code), profile.id, code,
                "Subject ${100 + i}", CourseType.THEORY, reportedPercent = 70.0 + i * 2.5,
                finalCie = if (i == 2) null else 30.0, maxCie = 40.0))
        }
        runBlocking { DashboardModel.sharedRepository(app).applyBatch(AcademicBatch(profile, rows)) }
        val activity = launch()
        try {
            awaitLabel(app.expectedHomeGreeting())
            awaitLabel("Mira")
            assertEquals(1, countVisibleLabels(app.expectedHomeGreeting()))
            assertNoLabel("Mira Example")
            click("Academics")
            awaitLabel("Attendance by subject")
            clickByContentDescriptionPrefix("CS101 · Subject 101 · 72.5% · Below 75%")
            awaitLabel("Subject 101 · 72.5%")
            click("Marks")
            awaitLabel("Final CIE by subject")
            clickByContentDescriptionPrefix("CS102 · Subject 102 · Final CIE pending")
            awaitLabel("Subject 102 · Final CIE pending")
            val chart = awaitNode("horizontal chart") { node ->
                node.actionList.any { it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.id }
            }
            repeat(3) {
                chart.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.id)
                runner.uiAutomation.waitForIdle(350, 5000)
            }
            clickByContentDescriptionPrefix("CS110 · Subject 110 · 30/40")
            awaitLabel("Subject 110 · 30/40 · 37.5/50 scaled")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun firstLaunchHidesStoredLegacyDemoRecordsAndOpensDatePicker() {
        PortalSyncEnvironment.configureTestEnvironment("test-onboarding.db") {
            error("Opening the date picker must not start a browser session")
        }
        val store = PortalAccountStore(app)
        val prefs = PortalSyncEnvironment.preferences(app)
        try {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase("test-onboarding.db")
            store.forget()
            val repo = DashboardModel.sharedRepository(app)
            val legacy = Profile("portal-4", "Legacy Hidden", 4)
            val manual = Profile("manual-hidden", "Manual Hidden", 2)
            runBlocking {
                repo.applyBatch(demoBatch())
                repo.applyBatch(AcademicBatch(legacy))
                repo.applyBatch(AcademicBatch(manual))
                prefs.edit {
                    it[stringPreferencesKey("active_profile")] = DEMO_PROFILE
                    it[booleanPreferencesKey("onboarding_dismissed")] = true
                }
            }
            for (mode in listOf("LIGHT", "DARK")) {
                runBlocking {
                    prefs.edit {
                        it[stringPreferencesKey("theme")] = mode
                        it[stringPreferencesKey("active_profile")] = DEMO_PROFILE
                        it[booleanPreferencesKey("onboarding_dismissed")] = true
                    }
                }
                val home = launch()
                try {
                    awaitLabel(app.getString(R.string.onboarding_fresh_title))
                    assertNoLabel("Continue offline")
                    assertNoLabel("Legacy Hidden")
                    assertNoLabel("Manual Hidden")
                    assertNoLabel("Demo data")
                    runner.runOnMainSync {
                        assertTrue(home.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                    }
                    click(app.getString(R.string.onboarding_dob_picker_desc))
                    awaitLabel(app.getString(R.string.onboarding_dob_picker_title))
                    click(app.getString(R.string.onboarding_dob_picker_cancel))
                    awaitLabel(app.getString(R.string.onboarding_fresh_title))
                    click(app.getString(R.string.onboarding_sync_semester))
                    awaitLabelContaining(app.getString(R.string.onboarding_usn_empty_error))
                    awaitLabelContaining(app.getString(R.string.onboarding_dob_empty_error))
                    assertNull(store.current())
                    assertEquals(3, runBlocking { repo.profiles.first().size })
                } finally {
                    runner.runOnMainSync { home.finish() }
                    runner.waitForIdleSync()
                }
            }
        } finally {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase("test-onboarding.db")
            runBlocking { prefs.edit { it.clear() } }
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun homeKeepsSyncRunning() = backgroundRead(false)
    @Test fun notificationCancelsAfterHome() = backgroundRead(true)

    private fun backgroundRead(cancel: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            runner.uiAutomation.grantRuntimePermission(app.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        }
        PortalSyncEnvironment.configureTestEnvironment(database) {
            FixtureTarget(SyntheticFixtureServer(runner.context.assets, SyntheticFixture.SEMESTER_CANCEL) {})
        }
        val store = PortalAccountStore(app)
        store.forget()
        store.stage("1MS24ZZ000", LocalDate.of(2000, 1, 1))
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        fun notice() = manager.activeNotifications.firstOrNull { it.notification.channelId == "academic_sync" }?.notification
        val activity = runner.startActivitySync(Intent(app, PortalSyncActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as PortalSyncActivity
        try {
            eventually { (notice()?.extras?.getInt(android.app.Notification.EXTRA_PROGRESS) ?: 0) > 0 }
            val action = notice()!!.actions.single()
            assertEquals("Cancel", action.title.toString())
            runner.uiAutomation.executeShellCommand("input keyevent HOME").let {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() }
            }
            eventually { !activity.hasWindowFocus() }
            if (cancel) {
                action.actionIntent.send()
                eventually {
                    var cancelled = false
                    runner.runOnMainSync { cancelled = activity.currentSyncStageForTest() == SyncStage.CANCELLED }
                    cancelled
                }
                assertNull(store.current())
            } else {
                eventually { store.current() != null }
            }
            eventually { notice() == null }
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(database)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun onlyFailureAllowsCaptureAndCopiesSafeDetails() {
        var fixture = SyntheticFixture.SEMESTER_EXPIRED
        PortalSyncEnvironment.configureTestEnvironment(database) {
            FixtureTarget(SyntheticFixtureServer(runner.context.assets, fixture) {})
        }
        val store = PortalAccountStore(app)
        store.forget()
        store.stage("1MS24ZZ000", LocalDate.of(2000, 1, 1))
        val activity = runner.startActivitySync(
            Intent(app, PortalSyncActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        fun secure(): Boolean {
            var result = false
            runner.runOnMainSync {
                result = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
            }
            return result
        }
        try {
            assertTrue(secure())
            awaitLabel(app.getString(R.string.portal_fail_verification_required))
            assertNull(store.current())
            eventually { !secure() }
            awaitLabel(app.getString(R.string.sync_unchanged))
            awaitLabel(app.getString(R.string.sync_details))
            click(app.getString(R.string.portal_copy_error))
            val clipboard = app.getSystemService(android.content.ClipboardManager::class.java)
            eventually {
                clipboard.primaryClip?.getItemAt(0)?.text?.toString()?.startsWith(
                    "Error: VERIFICATION_REQUIRED\nStage: CIE\nCourse progress: 2/3\nMSRITian ",
                ) == true
            }
            fixture = SyntheticFixture.SEMESTER_CANCEL
            click("Sign in again")
            eventually { secure() }
            click(app.getString(R.string.portal_sync_cancel_read))
            awaitLabel(app.getString(R.string.portal_sync_return_dashboard))
            assertTrue(secure())
            assertNull(store.current())
        } finally {
            store.forget()
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(database)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun recoveryDoesNotRetryDeniedRequests() {
        val policy = PortalBridgePolicy
        val failures = PortalBridgePolicy.FailureReason.entries
        for (reason in failures.filter { it.name in setOf("ACCESS_DENIED", "RATE_LIMITED", "UNTRUSTED_SENDER") }) {
            assertFalse(policy.allowsManualRestart(reason))
        }
        assertTrue(policy.allowsManualRestart(PortalBridgePolicy.FailureReason.VERIFICATION_REQUIRED))
        assertEquals(
            PortalBridgePolicy.FailureReason.OFFLINE,
            policy.mapLoadError(org.mozilla.geckoview.WebRequestError.ERROR_OFFLINE, 0),
        )
        assertEquals(
            PortalBridgePolicy.FailureReason.TIMEOUT,
            policy.mapLoadError(org.mozilla.geckoview.WebRequestError.ERROR_NET_TIMEOUT, 0),
        )
    }

    private fun advanceSyncWindow() {
        // Age the local cooldown without invalidating the fixture's wall-clock payload.
        val account = requireNotNull(PortalAccountStore(app).forSync())
        runBlocking {
            PortalSyncEnvironment.preferences(app).edit {
                it[dev.msritian.ui.lastPortalSyncKey(account.id)] = PortalSyncEnvironment.clock().millis() - 900_000
            }
        }
    }

    private fun pullToRefresh() {
        val metrics = app.resources.displayMetrics
        val start = SystemClock.uptimeMillis()
        for (step in 0..25) {
            val action = when (step) {
                0 -> MotionEvent.ACTION_DOWN
                25 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val event = MotionEvent.obtain(
                start,
                SystemClock.uptimeMillis(),
                action,
                metrics.widthPixels * 0.5f,
                metrics.heightPixels * (0.23f + step * 0.023f),
                0,
            )
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                assertTrue(runner.uiAutomation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
            SystemClock.sleep(14)
        }
    }

    private fun eventually(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 25000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(100)
        }
        fail("Timed out waiting for automatic semester sync")
    }

    @Test fun semesterFromHomeHidesNonAccountDataNavigatesFourTabsAndReopens() {
        var fixture = SyntheticFixture.SEMESTER_STANDARD
        var allowSyncSession = true
        lateinit var target: FixtureTarget
        PortalSyncEnvironment.configureTestEnvironment(database) {
            check(allowSyncSession) { "Offline reopening must not launch browser sync" }
            if (fixture == SyntheticFixture.SEMESTER_FUTURE) {
                // Append advance entries without dropping the previous semester history.
                fun page(name: String) = runner.context.assets.open("synthetic/$name.html").bufferedReader().use { it.readText() }
                fun advance(days: Long) = "<table><tr><th>Sl</th><th>Date</th><th>Time</th><th>Status</th></tr>" +
                    "<tr><td>4</td><td>${LocalDate.now().plusDays(days)}</td><td>13:00 to 14:50</td><td>Present</td></tr></table>"
                CustomLoopbackTarget(mapOf(
                    "/dashboard" to page("semester/dashboard"),
                    "/cs301-attendance" to page("standard/cs301-attendance") + advance(3),
                    "/cs301-marks" to page("standard/cs301-marks"),
                    "/csl302-attendance" to page("semester/csl302-attendance") + advance(4),
                    "/csl302-marks" to page("semester/csl302-marks"),
                    "/hs303-attendance" to page("semester/hs303-attendance"),
                    "/hs303-marks" to page("semester/hs303-marks"),
                ))
            } else FixtureTarget(SyntheticFixtureServer(runner.context.assets, fixture, probeBlockedFrame = true) {})
                .also { target = it }
        }
        fun reset() {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(database)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        }
        reset()
        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
        val repo = DashboardModel.sharedRepository(app)
        val manual = Profile("manual-test", "A fictional profile", 2)
        val legacy = Profile("portal-4", "Legacy Portal", 4)
        val foreign = Profile("portal-ffffffffffffffffffffffffffffffff-5", "Foreign Student", 5)
        val foreignCourse = Course(
            courseKey(foreign.id, "FOR501"),
            foreign.id,
            "FOR501",
            "Foreign Hidden Course",
            CourseType.THEORY,
        )
        runBlocking {
            repo.applyBatch(demoBatch())
            repo.applyBatch(AcademicBatch(manual))
            repo.applyBatch(AcademicBatch(legacy))
            repo.applyBatch(AcademicBatch(foreign, listOf(CourseSnapshot(foreignCourse))))
            DashboardModel.selectActiveProfile(app, manual.id)
        }
        var home = launch()
        try {
            awaitLabel(app.expectedHomeGreeting())
            awaitLabel("Sync semester")
            assertNoLabel("A fictional profile")
            assertNoLabel("Legacy Portal")
            assertNoLabel("Foreign Student")
            assertNoLabel("Foreign Hidden Course")
            assertNoLabel("Demo data")
            assertNoLabel("Connect demo portal")
            assertNoLabel("Create profile")
            assertNoLabel("Add course")
            assertNoLabel("Open official portal")
            assertNoLabel("Open portal in browser")
            assertNoLabel("Settings")

            click("Profile")
            awaitLabel("1MS24ZZ000")
            awaitLabel(app.getString(R.string.profile_last_sync_never))
            assertNoLabel("Semester 4")
            click("Home")

            click("Sync semester")
            eventually { runBlocking { repo.profiles.first().size == 5 } }
            val profile = runBlocking {
                repo.profiles.first().single { it.id == "portal-${account.id}-4" }
            }
            assertEquals(4, profile.semester)
            assertEquals("Mira Example", profile.name)
            awaitLabel("Mira")
            val semesterLabel = "Semester ${profile.semester}"
            assertNoLabel(semesterLabel)
            awaitLabel(app.getString(R.string.agenda_attendance))
            awaitLabel(app.getString(R.string.agenda_overall))
            awaitLabel("100%")
            assertNoLabel("Based on 1 of 3 courses")
            awaitLabelContaining(app.getString(R.string.agenda_below, 85))
            assertNoLabel("Classes today")
            target.assertFrameBlocked()
            val saved = runBlocking { repo.courses(profile.id).first() }
            assertEquals(setOf("CS301", "CSL302", "HS303"), saved.map { it.course.code }.toSet())
            runBlocking {
                assertTrue(manual in repo.profiles.first())
                assertTrue(legacy in repo.profiles.first())
                assertTrue(foreign in repo.profiles.first())
                val error = runCatching {
                    repo.savePortalBatch(AcademicBatch(profile, saved.take(2)), System.currentTimeMillis())
                }.exceptionOrNull()
                assertTrue(error is IllegalArgumentException && error.message.orEmpty().contains("missing"))
            }

            val original = target
            click("Sync semester")
            runner.waitForIdleSync()
            assertTrue(target === original)
            pullToRefresh()
            runner.waitForIdleSync()
            awaitLabel(app.getString(R.string.agenda_overall))
            assertTrue(target === original)
            click("Academics")
            awaitLabel(app.getString(R.string.academics_segment_courses))
            advanceSyncWindow()
            pullToRefresh()
            runner.waitForIdleSync()
            assertTrue(target === original)
            click("Sync semester")
            eventually { target !== original && target.closed }
            // Floating refresh preserves the current tab.
            awaitLabel(app.getString(R.string.academics_segment_courses))
            click("Home")
            awaitLabel(app.expectedHomeGreeting())
            target.assertFrameBlocked()
            assertEquals(saved, runBlocking { repo.courses(profile.id).first() })

            awaitLabelContaining(app.getString(R.string.agenda_below, 85))
            clickLabelContaining(app.getString(R.string.agenda_below, 85))
            awaitLabel("Fictional Systems Lab")
            assertNoLabel("Fictional Systems")
            assertNoLabel("Edit course")
            assertNoLabel("Add course")
            assertNoLabel("Foreign Hidden Course")

            click(app.getString(R.string.courses_filter_all))
            awaitLabel("Fictional Systems")
            awaitLabel("Fictional Seminar")

            click(app.getString(R.string.academics_segment_marks))
            awaitLabel("Final CIE by subject")
            awaitLabel("28.5 / 40")
            awaitLabel("41 / 50")
            awaitLabel("0 / 20")
            click("Fictional Systems")
            awaitLabel("Components")
            awaitLabel("Pending")
            click("Back to marks")
            awaitLabel("Final CIE by subject")

            click(app.getString(R.string.academics_segment_courses))
            awaitLabel("Attendance by subject")

            click("Fictional Systems Lab")
            awaitLabel("Fictional Systems Lab")
            assertNoLabel("75% & 85% benchmarks")
            awaitLabel(app.getString(R.string.home_calendar_month_toggle))
            if (LocalDate.now() != LocalDate.of(2026, 5, 11)) click(app.getString(R.string.course_detail_calendar_latest))
            awaitLabelContaining(
                DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
                    .format(LocalDate.of(2026, 5, 1)),
            )
            click("Back to courses")
            awaitLabel("Fictional Systems")

            click("Planner")
            awaitLabel("To-do")

            click("Profile")
            awaitLabel("Mira Example")
            awaitLabel("1MS24ZZ000")
            awaitLabel(semesterLabel)
            assertNoLabel(app.getString(R.string.profile_last_sync_never))
            click("Settings")
            click(app.getString(R.string.profile_change_credentials))
            awaitLabel(app.getString(R.string.onboarding_edit_title))
            click(app.getString(R.string.onboarding_back))
            awaitLabel("Edit login")
            click("Back to Profile")
            awaitLabel("Mira Example")

            click("Home")
            awaitLabel(app.expectedHomeGreeting())

            fixture = SyntheticFixture.SEMESTER_CANCEL
            advanceSyncWindow()
            val monitor = runner.addMonitor(PortalRefreshActivity::class.java.name, null, false)
            try {
                click("Sync semester")
                val refresh = runner.waitForMonitorWithTimeout(monitor, 10_000) as PortalRefreshActivity
                var hidden = false
                eventually {
                    var reading = false
                    runner.runOnMainSync {
                        reading = refresh.currentSyncStageForTest() == SyncStage.READING
                        hidden = refresh.window.decorView.alpha == 0f
                    }
                    reading
                }
                if (hidden) {
                    tapBounds(dashboardBounds(home as MainActivity, app.getString(R.string.cancel_floating_sync)))
                } else {
                    click(app.getString(R.string.portal_sync_cancel_read))
                    click(app.getString(R.string.portal_sync_return_dashboard))
                }
            } finally {
                runner.removeMonitor(monitor)
            }
            eventually { target.closed }
            awaitLabel(app.expectedHomeGreeting())
            assertEquals(saved, runBlocking { repo.courses(profile.id).first() })

            for ((scenario, message) in listOf(
                SyntheticFixture.SEMESTER_LATE_DENIED to R.string.portal_fail_access_denied,
                SyntheticFixture.SEMESTER_EXPIRED to R.string.portal_fail_verification_required,
            )) {
                fixture = scenario
                click("Sync semester")
                awaitLabel(app.getString(message))
                target.assertFrameBlocked()
                target.assertStoppedAtSecondCourse()
                assertEquals(saved, runBlocking { repo.courses(profile.id).first() })
                if (scenario == SyntheticFixture.SEMESTER_EXPIRED) {
                    fixture = SyntheticFixture.SEMESTER_STANDARD
                    val prior = target
                    click("Sign in again")
                    eventually { target !== prior && target.closed }
                    target.assertFrameBlocked()
                } else {
                    click("Return to dashboard")
                }
                awaitLabel(app.expectedHomeGreeting())
                assertEquals(saved, runBlocking { repo.courses(profile.id).first() })
            }

            val futureCs301 = LocalDate.now().plusDays(3).toString()
            val futureCsl302 = LocalDate.now().plusDays(4).toString()
            fixture = SyntheticFixture.SEMESTER_FUTURE
            // Advancing the app clock again would expire the browser's wall-clock payload.
            runBlocking {
                PortalSyncEnvironment.preferences(app).edit { prefs ->
                    val key = dev.msritian.ui.lastPortalSyncKey(account.id)
                    prefs[key] = PortalSyncEnvironment.clock().millis() - 900_000
                }
            }
            click("Sync semester")
            eventually {
                runBlocking { repo.courses(profile.id).first() }
                    .any { c -> c.course.code == "CSL302" && c.slots.any { it.date == futureCsl302 } }
            }
            awaitLabel(app.expectedHomeGreeting())
            assertNoLabel("Review semester")
            assertNoLabel("Discard")
            assertNoLabel("Save without these entries")

            val savedWithFuture = runBlocking { repo.courses(profile.id).first() }
            val futureCs301Snapshot = savedWithFuture.single { it.course.code == "CS301" }
            val futureCsl302Snapshot = savedWithFuture.single { it.course.code == "CSL302" }
            assertTrue(futureCs301Snapshot.slots.any { it.date == futureCs301 && it.present })
            assertTrue(futureCsl302Snapshot.slots.any { it.date == futureCsl302 && it.present })
            click("Academics")
            awaitLabelContaining("in advance")

            click("Fictional Systems Lab")
            awaitLabel("Fictional Systems Lab")
            click(app.getString(R.string.course_detail_calendar_latest))
            awaitLabelContaining("Recorded in advance")
            awaitLabelContaining("Portal recorded total")
            click("Back to courses")
            awaitLabel("Attendance by subject")
            click("Home")
            awaitLabel(app.expectedHomeGreeting())

            // Offline reopen preserves all persisted future records on the current day
            runner.runOnMainSync { home.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            allowSyncSession = false
            home = launch()
            awaitLabel(app.expectedHomeGreeting())
            awaitLabel("Mira")
            click("Academics")
            awaitLabelContaining("in advance")
            assertEquals(savedWithFuture, runBlocking { DashboardModel.sharedRepository(app).courses(profile.id).first() })

            // Offline date rollover (+5 days) automatically moves future slots into elapsed counts
            // without touching Room or overwriting portal totals
            runner.runOnMainSync { home.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            val rolledDate = LocalDate.now().plusDays(5)
            PortalSyncEnvironment.setTestClock(
                Clock.fixed(
                    rolledDate.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant(),
                    ZoneId.systemDefault(),
                ),
            )
            // Simulate an earlier offline attempt in this window. A fresh window would
            // intentionally request a foreground sync before we can inspect cached rows.
            val clock = PortalSyncEnvironment.clock()
            runBlocking {
                assertTrue(ForegroundSyncWindow.claim(PortalSyncEnvironment.preferences(app), account.id,
                    ForegroundSyncWindow.current(clock), clock, savedWithFuture.maxOf { it.course.savedAt }))
            }
            home = launch()
            awaitLabel(app.expectedHomeGreeting())
            val reopenedAfterRollover = runBlocking { DashboardModel.sharedRepository(app).courses(profile.id).first() }
            assertEquals(savedWithFuture, reopenedAfterRollover)
            assertEquals(0, reopenedAfterRollover.sumOf { it.partitionAttendance(rolledDate).advanceCount })
            assertNoLabel("Recorded in advance")
        } finally {
            runner.runOnMainSync { home.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    private class CustomLoopbackTarget(
        private val routes: Map<String, String>,
    ) : PortalBridgePolicy.SessionTarget {
        private var serverSocket: ServerSocket? = null
        @Volatile private var closing = false
        private val recordedPaths = Collections.synchronizedList(mutableListOf<String>())
        private val connectionCount = AtomicInteger(0)

        val requestedPaths: List<String>
            get() = synchronized(recordedPaths) { recordedPaths.toList() }

        override val initialUrl: String by lazy { startServer() }
        override val allowInsecureConnections = GeckoRuntimeSettings.ALLOW_ALL

        private fun startServer(): String {
            val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = socket
            closing = false
            val dashboardUrl = "http://127.0.0.1:${socket.localPort}${PrivateCoursePolicy.SYNTHETIC_DASHBOARD_PATH}"
            thread(name = "custom-loopback-portal") {
                try {
                    socket.use { server ->
                        server.soTimeout = PrivateCoursePolicy.SOCKET_ACCEPT_TIMEOUT_MS
                        while (!closing && connectionCount.get() < 64) {
                            val client = try {
                                server.accept()
                            } catch (_: SocketTimeoutException) {
                                continue
                            } catch (_: SocketException) {
                                break
                            }
                            connectionCount.incrementAndGet()
                            thread(name = "custom-loopback-client") {
                                handleClient(client)
                            }
                        }
                    }
                } finally {
                    onSessionClosed()
                }
            }
            return dashboardUrl
        }

        private fun handleClient(client: Socket) {
            runCatching {
                client.use { conn ->
                    conn.soTimeout = PrivateCoursePolicy.SOCKET_CLIENT_READ_TIMEOUT_MS
                    val reader = BufferedReader(InputStreamReader(conn.getInputStream(), Charsets.US_ASCII))
                    val requestLine = reader.readLine() ?: return
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val path = requestLine.split(' ').getOrNull(1).orEmpty()
                    recordedPaths += path
                    val html = routes[path]
                    val resp = if (html != null) {
                        PrivateCoursePolicy.buildHttpResponse(
                            statusLine = "HTTP/1.1 200 OK",
                            contentType = "text/html; charset=utf-8",
                            body = html.toByteArray(Charsets.UTF_8),
                        )
                    } else {
                        PrivateCoursePolicy.buildHttpResponse(
                            statusLine = "HTTP/1.1 404 Not Found",
                            contentType = "text/plain; charset=utf-8",
                            body = ByteArray(0),
                        )
                    }
                    conn.getOutputStream().apply { write(resp); flush() }
                }
            }
        }

        override fun isAllowedTopLevelLoad(
            candidateUri: String?,
            target: Int,
            isRedirect: Boolean,
            isDirectNavigation: Boolean,
            consumedInitialLoad: Boolean,
        ) = PrivateCoursePolicy.isAllowedTopLevelLoad(
            PrivateCoursePolicy.SessionMode.SYNTHETIC,
            candidateUri,
            initialUrl,
            target,
            isRedirect,
            isDirectNavigation,
            consumedInitialLoad,
        )

        override fun isAllowedSubframeLoad(candidateUri: String?) = false
        override fun isAllowedLocation(url: String?, initialReached: Boolean) =
            url == initialUrl || (!initialReached && (url == null || url == "about:blank"))
        override fun isAllowedSenderUrl(senderUrl: String?) = senderUrl == initialUrl

        override fun onSessionClosed() {
            closing = true
            runCatching { serverSocket?.close() }
        }
    }

    @Test fun missingSemesterAndIdentityOrRosterFailuresFailClosedAndAutoResolveUnambiguousRoster() {
        val db = "test-semester-resolution.db"
        fun twoCourseRoutes(
            headerLines: String,
            usnText: String,
            futureSecondAbsent: Boolean,
            dayPast: LocalDate,
            dayFuturePresent: LocalDate,
            dayFutureSecond: LocalDate,
            nameHeader: String = "<p>Student Name<br>:<br>Mira Example</p>",
        ): Map<String, String> {
            val dashboard = """
                <!doctype html><html><body>
                $nameHeader
                <p>$usnText</p>
                $headerLines
                <table>
                  <tr><th>Course Code</th><th>Course Name</th><th>Faculty</th><th>Dept</th><th>Attendance</th><th>CIE Marks</th></tr>
                  <tr><td>CS301</td><td>Synthetic Systems</td><td>F</td><td>CS</td><td><a href="/cs301-attendance">75%</a></td><td><a href="/cs301-marks">35 / 50</a></td></tr>
                  <tr><td>CSL302</td><td>Synthetic Lab</td><td>F</td><td>CS</td><td><a href="/csl302-attendance">100%</a></td><td><a href="/csl302-marks">20 / 20</a></td></tr>
                </table>
                </body></html>
            """.trimIndent()
            val secondStatus = if (futureSecondAbsent) "Absent" else "Present"
            val cs301Att = """
                <!doctype html><html><body>
                <table>
                  <tr><th>#</th><th>Date</th><th>Time</th><th>Status</th></tr>
                  <tr><td>1</td><td>$dayPast</td><td>09:00 - 10:00</td><td>Present</td></tr>
                  <tr><td>2</td><td>$dayFuturePresent</td><td>10:00 - 11:00</td><td>Present</td></tr>
                  <tr><td>3</td><td>$dayFutureSecond</td><td>11:00 - 12:00</td><td>$secondStatus</td></tr>
                </table>
                </body></html>
            """.trimIndent()
            val cs301Marks = """
                <!doctype html><html><body>
                <table>
                  <tr><th>Quiz 1</th><th>Final CIE</th><th>Attendance</th></tr>
                  <tr><td>0 / 10</td><td>35 / 50</td><td>75%</td></tr>
                </table>
                </body></html>
            """.trimIndent()
            val csl302Att = """
                <!doctype html><html><body>
                <h3>Present <span>CLASSES 2</span></h3>
                <table>
                  <tr><th>#</th><th>Date</th><th>Time</th><th>Status</th></tr>
                  <tr><td>1</td><td>$dayFuturePresent</td><td>14:00 - 16:00</td><td>Present</td></tr>
                  <tr><td>2</td><td>$dayFuturePresent</td><td>14:00 - 16:00</td><td>Present</td></tr>
                </table>
                <h3>Absent List <span>CLASSES 0</span></h3>
                <table><tr><th>#</th><th>Date</th><th>Time</th><th>Status</th></tr></table>
                </body></html>
            """.trimIndent()
            val csl302Marks = """
                <!doctype html><html><body>
                <table>
                  <tr><th>Lab 1</th><th>Final CIE</th><th>Attendance</th></tr>
                  <tr><td>20 / 20</td><td>20 / 20</td><td>100%</td></tr>
                </table>
                </body></html>
            """.trimIndent()
            return mapOf(
                PrivateCoursePolicy.SYNTHETIC_DASHBOARD_PATH to dashboard,
                PrivateCoursePolicy.SYNTHETIC_ATTENDANCE_PATH to cs301Att,
                PrivateCoursePolicy.SYNTHETIC_MARKS_PATH to cs301Marks,
                PrivateCoursePolicy.SYNTHETIC_CSL302_ATTENDANCE_PATH to csl302Att,
                PrivateCoursePolicy.SYNTHETIC_CSL302_MARKS_PATH to csl302Marks,
            )
        }

        val today = LocalDate.now()
        val past = today.minusDays(2)
        val futPresent = today.plusDays(2)
        val futSecond = today.plusDays(4)

        var customRoutes: Map<String, String>? = null
        var assetFixture = SyntheticFixture.SEMESTER_INCOMPLETE_ROSTER
        var activeCustomTarget: CustomLoopbackTarget? = null
        PortalSyncEnvironment.configureTestEnvironment(db) {
            val routes = customRoutes
            if (routes != null) {
                CustomLoopbackTarget(routes).also { activeCustomTarget = it }
            } else {
                FixtureTarget(SyntheticFixtureServer(runner.context.assets, assetFixture) {})
            }
        }
        fun reset() {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        }
        reset()
        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
        val repo = DashboardModel.sharedRepository(app)
        var home = launch()
        try {
            awaitLabel(app.expectedHomeGreeting())

            // 1. Uncertain identity (no USN) fails closed before course fetches
            customRoutes = twoCourseRoutes(
                headerLines = "<p>Current semester: 4</p>",
                usnText = "Student Profile",
                futureSecondAbsent = true,
                dayPast = past,
                dayFuturePresent = futPresent,
                dayFutureSecond = futSecond,
            )
            click("Sync semester")
            awaitLabel(app.getString(R.string.portal_fail_account_unconfirmed))
            assertTrue(
                requireNotNull(activeCustomTarget).requestedPaths.none { it.contains("attendance") || it.contains("marks") },
            )
            click(app.getString(R.string.portal_sync_return_dashboard))
            awaitLabel(app.expectedHomeGreeting())

            // 2. Mismatched USN fails closed before course fetches
            customRoutes = twoCourseRoutes(
                headerLines = "<p>Current semester: 4</p>",
                usnText = "USN: 1MS24ZZ999",
                futureSecondAbsent = true,
                dayPast = past,
                dayFuturePresent = futPresent,
                dayFutureSecond = futSecond,
            )
            click("Sync semester")
            awaitLabel(app.getString(R.string.portal_fail_account_mismatch))
            assertTrue(
                requireNotNull(activeCustomTarget).requestedPaths.none { it.contains("attendance") || it.contains("marks") },
            )
            click(app.getString(R.string.portal_sync_return_dashboard))
            awaitLabel(app.expectedHomeGreeting())

            // 3. Conflicting/ambiguous semester with no saved same-account roster match fails closed
            customRoutes = twoCourseRoutes(
                headerLines = "<p>Current semester: 4</p><p>Current semester: 5</p>",
                usnText = "USN: 1MS24ZZ000",
                futureSecondAbsent = true,
                dayPast = past,
                dayFuturePresent = futPresent,
                dayFutureSecond = futSecond,
            )
            click("Sync semester")
            awaitLabel(app.getString(R.string.portal_fail_semester_conflict))
            click(app.getString(R.string.portal_sync_return_dashboard))
            awaitLabel(app.expectedHomeGreeting())
            assertTrue(runBlocking { repo.profiles.first() }.none { it.id.startsWith("portal-${account.id}-") })

            // 4. Missing labels require a choice. Cancellation writes nothing.
            customRoutes = twoCourseRoutes(
                headerLines = "",
                usnText = "USN: 1MS24ZZ000",
                futureSecondAbsent = true,
                dayPast = past,
                dayFuturePresent = futPresent,
                dayFutureSecond = futSecond,
                nameHeader = "",
            )
            click("Sync semester")
            awaitLabel("Confirm your semester")
            click("Cancel without saving")
            awaitLabel(app.expectedHomeGreeting())
            assertTrue(runBlocking { repo.profiles.first() }.none { it.id.startsWith("portal-${account.id}-") })
            click("Sync semester")
            awaitLabel("Confirm your semester")
            click("Sem 4")
            click("Save to semester 4")
            val profileId = "portal-${account.id}-4"
            eventually {
                runBlocking { repo.courses(profileId).first() }.size == 2
            }
            awaitLabel(app.expectedHomeGreeting())
            assertNoLabel("Mira")
            assertEquals("MSRIT", runBlocking { repo.profiles.first().single().name })
            val firstSaved = runBlocking { repo.courses(profileId).first() }
            val lab = firstSaved.single { it.course.code == "CSL302" }
            assertTrue(lab.course.countsVerified)
            assertEquals(setOf(0, 1), lab.slots.map { it.occurrence }.toSet())
            val cs301First = firstSaved.single { it.course.code == "CS301" }
            assertEquals(2, cs301First.course.present)
            assertEquals(1, cs301First.course.absent)
            assertFalse(cs301First.slots.single { it.date == futSecond.toString() }.present)

            // Refresh an existing unnamed semester with the same courses and a paired identity heading.
            customRoutes = twoCourseRoutes(
                headerLines = "<p>Current semester: 4</p>",
                usnText = "",
                futureSecondAbsent = true,
                dayPast = past,
                dayFuturePresent = futPresent,
                dayFutureSecond = futSecond,
                nameHeader = """
                    <div style="background:red;color:white">
                      <img alt="" width="48" height="48">
                      <div><span>MIRA EXAMPLE</span><br><span>1MS24ZZ000</span></div>
                    </div>
                """.trimIndent(),
            )
            advanceSyncWindow()
            click("Sync semester")
            awaitLabel(app.expectedHomeGreeting())
            awaitLabel("Mira")
            assertNoLabel("MIRA EXAMPLE")
            assertEquals("MIRA EXAMPLE", runBlocking { repo.profiles.first().single().name })
            assertEquals(firstSaved, runBlocking { repo.courses(profileId).first() })
            click("Profile")
            awaitLabel("Mira Example")
            assertNoLabel("MIRA EXAMPLE")
            click("Home")
            awaitLabel("Mira")

            // 5. Missing semester now unambiguously matches exact saved sem 4 roster and updates future slot
            customRoutes = twoCourseRoutes(
                headerLines = "",
                usnText = "USN: 1MS24ZZ000",
                futureSecondAbsent = false,
                dayPast = past,
                dayFuturePresent = futPresent,
                dayFutureSecond = futSecond,
            )
            advanceSyncWindow()
            click("Sync semester")
            eventually {
                runBlocking { repo.courses(profileId).first() }
                    .singleOrNull { it.course.code == "CS301" }
                    ?.slots?.singleOrNull { it.date == futSecond.toString() }
                    ?.present == true
            }
            awaitLabel(app.expectedHomeGreeting())
            awaitLabel("Mira")
            val updatedSaved = runBlocking { repo.courses(profileId).first() }

            // 6. Incomplete roster and missing course fail closed and preserve prior snapshot
            customRoutes = null
            for (badFixture in listOf(
                SyntheticFixture.SEMESTER_INCOMPLETE_ROSTER,
                SyntheticFixture.SEMESTER_MISSING_COURSE,
            )) {
                assetFixture = badFixture
                if (badFixture == SyntheticFixture.SEMESTER_MISSING_COURSE) {
                    val routes = twoCourseRoutes("<p>Current semester: 4</p>", "USN: 1MS24ZZ000", false, past, futPresent, futSecond)
                    val path = PrivateCoursePolicy.SYNTHETIC_DASHBOARD_PATH
                    customRoutes = routes + (path to routes.getValue(path).lines().filterNot { it.contains("<td>CSL302</td>") }.joinToString("\n"))
                }
                advanceSyncWindow()
                click("Sync semester")
                awaitLabel(app.getString(R.string.portal_fail_unexpected_payload))
                click(app.getString(R.string.portal_sync_return_dashboard))
                awaitLabel(app.expectedHomeGreeting())
                assertEquals(updatedSaved, runBlocking { repo.courses(profileId).first() })
            }
        } finally {
            runner.runOnMainSync { home.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun offlineDiagnosticsAndSyncControls() {
        val db = "test-diagnostics.db"
        PortalSyncEnvironment.configureTestEnvironment(db) {
            FixtureTarget(SyntheticFixtureServer(runner.context.assets, SyntheticFixture.SEMESTER_CORRECTION) {})
        }
        val account = PortalAccountStore(app)
        val initialAuto = ForegroundSyncWindow.enabled(app)
        val initialLogging = AppLogs.enabled(app)
        AppLogs.enable(app, false)
        AppLogs.clear(app)
        AppLogs.event(app, AppEvent.GLITCH_MARKED)
        assertTrue(AppLogs.report(app).isEmpty())
        AppLogs.enable(app, true)
        ForegroundSyncWindow.setEnabled(app, true)
        DashboardModel.closeSharedDatabase()
        app.deleteDatabase(db)
        runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        account.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
        val activity = launch()
        try {
            click("Sync semester")
            eventually { AppLogs.report(app).contains("saved=true") }
            val syncReport = AppLogs.report(app)
            listOf("requests=", "NAVIGATE", "PAGE_START", "ROSTER", "VERIFIED", "READ_START",
                "CACHE_READY", "Reader hints=", "Parsed timetable=", "SAVE_START", "SAVED").forEach {
                assertTrue("missing diagnostic $it", syncReport.contains(it))
            }
            awaitLabel(app.expectedHomeGreeting())
            click("Profile")
            click("Settings")
            click("Automatic sync")
            eventually { !ForegroundSyncWindow.enabled(app) }
            click("Record diagnostics")
            eventually { !AppLogs.enabled(app) }
            click("Record diagnostics")
            click("Mark a glitch")
            AppLogs.crash(app, IllegalStateException("DO_NOT_EXPORT"))
            val report = AppLogs.report(app)
            assertTrue(report.contains("GLITCH_MARKED"))
            assertTrue(report.contains("CRASH state"))
            assertFalse(report.contains("DO_NOT_EXPORT"))
            assertFalse(report.contains("1MS24ZZ000"))
            assertFalse(report.contains("CS301"))
            click("View and share logs")
            awaitLabel("Share logs")
            click("Copy logs")
            val clipboard = app.getSystemService(android.content.ClipboardManager::class.java)
            eventually { clipboard.primaryClip?.getItemAt(0)?.text.toString() == report }
            click("Clear logs")
            click("Clear")
            eventually { AppLogs.report(app).isEmpty() }
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            account.forget()
            AppLogs.clear(app)
            AppLogs.enable(app, initialLogging)
            ForegroundSyncWindow.setEnabled(app, initialAuto)
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun automaticSyncStaysPausedUntilManualRecovery() {
        val account = java.util.UUID.randomUUID().toString()
        val auto = ForegroundSyncWindow.enabled(app)
        try {
            ForegroundSyncWindow.setEnabled(app, true)
            val limited = FailedSync.record(app, account, SyncOutcome.LIMITED, 8_000)
            assertEquals(8_000, FailedSync.waitSeconds(app, account, limited.at))
            assertFalse(ForegroundSyncWindow.eligible(app, account, limited.at + 120_000_000))
            assertTrue(ForegroundSyncWindow.eligible(app, "other", limited.at))
            val recovered = FailedSync.record(app, account, SyncOutcome.SAVED)
            assertFalse(ForegroundSyncWindow.eligible(app, account, recovered.at + AUTO_INTERVAL - 1))
            assertTrue(ForegroundSyncWindow.eligible(app, account, recovered.at + 120_000_000))
            ForegroundSyncWindow.setEnabled(app, false)
            assertFalse(ForegroundSyncWindow.eligible(app, account, recovered.at + 120_000_000))
        } finally {
            ForegroundSyncWindow.setEnabled(app, auto)
            val prefs = app.getSharedPreferences("failed_sync", 0)
            val edit = prefs.edit()
            prefs.all.keys.filter { it.endsWith(account) }.forEach { edit.remove(it) }
            edit.apply()
        }
    }

    @Test fun rejectsUntrustedDiagnosticFields() {
        val row = org.json.JSONObject().put("stage", "Attendance").put("phase", "done")
            .put("start", 12).put("ms", 100).put("http", 200).put("url", "DO_NOT_EXPORT")
        val source = org.json.JSONObject().put("trace", org.json.JSONArray().put(row)).put("peak", 1)
        row.put("cause", "DO_NOT_EXPORT")
        source.put("decisions", org.json.JSONObject().put("hints", "received")
            .put("timetable", "DO_NOT_EXPORT").put("events", "reuse").put("DO_NOT_EXPORT", "reuse"))
        val summary = requireNotNull(RequestTrace.from(source)).summary
        assertFalse(summary.contains("DO_NOT_EXPORT"))
        assertTrue(summary.contains("Reader hints=received events=reuse"))
        assertNull(RequestTrace.from(source.put("peak", 3)))
        row.put("stage", "private")
        assertNull(RequestTrace.from(source.put("peak", 1)))
    }

    @Test fun profileUsnFallbackThemeSignOutAndOfflineIsolation() {
        var allowSyncSession = true
        PortalSyncEnvironment.configureTestEnvironment("test-profile-signout.db") {
            check(allowSyncSession) { "Offline reopening must not launch browser sync" }
            FixtureTarget(SyntheticFixtureServer(runner.context.assets, SyntheticFixture.SEMESTER_CORRECTION) {})
        }
        fun reset() {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase("test-profile-signout.db")
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        }
        reset()
        val store = PortalAccountStore(app)
        val primaryAccount = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
        val repo = DashboardModel.sharedRepository(app)
        var activity = launch()
        try {
            awaitLabel("Sync semester")
            click("Sync semester")
            eventually { runBlocking { repo.profiles.first().size == 1 } }
            val primaryProfile = runBlocking { repo.profiles.first().single() }
            val semesterLabel = "Semester ${primaryProfile.semester}"
            assertEquals("portal-${primaryAccount.id}-${primaryProfile.semester}", primaryProfile.id)
            assertEquals("MSRIT", primaryProfile.name)
            awaitLabel(app.expectedHomeGreeting())
            assertNoLabel(semesterLabel)
            assertEquals(1, countVisibleLabels(app.expectedHomeGreeting()))
            assertNoLabel("MSRIT")

            click("Profile")
            awaitLabel("1MS24ZZ000")
            assertEquals(1, countVisibleLabels("1MS24ZZ000"))
            awaitLabel(semesterLabel)
            assertNoLabel("Sign out")
            click("Settings")
            val installedVersion = app.packageManager.getPackageInfo(app.packageName, 0).versionName
            awaitLabel("Build $installedVersion")
            awaitLabel(app.getString(R.string.profile_send_feedback))
            assertNoLabel(app.getString(R.string.profile_last_sync_never))
            click("Dark")
            click("Light")

            click(app.getString(R.string.profile_sign_out))
            awaitLabel(app.getString(R.string.profile_sign_out_dialog_title))
            click(app.getString(R.string.onboarding_cancel))
            awaitLabel("Edit login")

            click(app.getString(R.string.profile_sign_out))
            awaitLabel(app.getString(R.string.profile_sign_out_dialog_title))
            click(app.getString(R.string.profile_sign_out_confirm))
            awaitLabel(app.getString(R.string.onboarding_fresh_title))
            assertNull(store.current())
            assertNoLabel(semesterLabel)
            assertNoLabel("Fictional Systems")
            assertEquals(1, runBlocking { repo.profiles.first().size })

            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()

            allowSyncSession = false
            val reentered = store.stage("1MS24ZZ000", LocalDate.of(2000, 1, 2))
            assertEquals(primaryAccount.id, reentered.id)
            assertNull(store.current())
            activity = launch()
            awaitLabel(app.getString(R.string.onboarding_fresh_title))
            assertNoLabel("Fictional Systems")
            assertNoLabel(app.getString(R.string.agenda_attendance))
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.cancelPending()
            assertFalse(store.completeSync(reentered))
            assertNull(store.current())
            allowSyncSession = true
            store.stage(reentered.usn, reentered.dob)
            runner.startActivitySync(
                Intent(app, PortalSyncActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            eventually { store.current()?.id == primaryAccount.id }
            runner.waitForIdleSync()
            allowSyncSession = false
            activity = launch()
            awaitLabel(app.expectedHomeGreeting())
            awaitLabel(app.getString(R.string.agenda_overall))
            click("Academics")
            awaitLabel("Fictional Systems")
            click("Home")

            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()

            store.configure("1MS24ZZ001", LocalDate.of(2001, 2, 2))
            activity = launch()
            awaitLabel(app.expectedHomeGreeting())
            awaitLabel(app.getString(R.string.home_no_synced_semester))
            assertNoLabel(semesterLabel)
            assertNoLabel("CSL302 · Fictional Systems Lab")
            assertNoLabel("Fictional Systems")
            assertEquals(1, runBlocking { DashboardModel.sharedRepository(app).profiles.first().size })
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun homeCalendarTimetableCrudOverlapRefreshAndIsolation() {
        var fixture = SyntheticFixture.SEMESTER_STANDARD
        var allowSyncSession = true
        PortalSyncEnvironment.configureTestEnvironment("test-home-timetable.db") {
            check(allowSyncSession) { "Offline reopening must not launch browser sync" }
            FixtureTarget(SyntheticFixtureServer(runner.context.assets, fixture) {})
        }
        fun reset() {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase("test-home-timetable.db")
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        }
        reset()
        val store = PortalAccountStore(app)
        val primaryAccount = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 1))
        val repo = DashboardModel.sharedRepository(app)
        var activity = launch()
        try {
            awaitLabel("Sync semester")
            click("Sync semester")
            eventually { runBlocking { repo.profiles.first().size == 1 } }
            val profile = runBlocking { repo.profiles.first().single() }
            val semesterLabel = "Semester ${profile.semester}"
            awaitLabel("Mira")
            assertNoLabel(semesterLabel)
            awaitLabel("100%")
            awaitLabelContaining(app.getString(R.string.agenda_below, 85))

            // Calendar: expand month, navigate tomorrow, return to Today, swipe week
            val today = LocalDate.now()
            val tomorrow = today.plusDays(1)
            val dateDescFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())
            // Swipe the weekly pager before expanding the month so the row cannot
            // move under the pointer while the month grid is collapsing.
            runner.uiAutomation.waitForIdle(700, 5000)
            val todayNode = awaitNode("today cell") {
                it.contentDescription?.toString()?.contains(", today") == true
            }
            val row = Rect().also { todayNode.getBoundsInScreen(it) }
            row.left = 0
            row.right = app.resources.displayMetrics.widthPixels
            swipeHorizontal(row, leftToRight = false)
            runner.uiAutomation.waitForIdle(700, 5000)
            val nextWeekDate = today.plusWeeks(1)
            awaitNode("selected next week date") {
                it.contentDescription?.toString()?.startsWith(dateDescFormatter.format(nextWeekDate)) == true &&
                    generateSequence(it) { p -> p.parent }.any { p -> p.isSelected }
            }
            click(app.getString(R.string.home_calendar_today))
            awaitNode("today selected") {
                it.contentDescription?.toString()?.contains(", today") == true &&
                    generateSequence(it) { p -> p.parent }.any { p -> p.isSelected }
            }

            click(app.getString(R.string.home_calendar_month_toggle))
            awaitNode("Previous month") { it.contentDescription?.toString() == "Previous month" }
            awaitNode("Next month") { it.contentDescription?.toString() == "Next month" }
            if (tomorrow.month != today.month) {
                clickNode("Next month") { it.contentDescription?.toString() == "Next month" }
            }
            clickByContentDescriptionPrefix(dateDescFormatter.format(tomorrow))
            awaitNode("tomorrow selected") {
                it.contentDescription?.toString()?.startsWith(dateDescFormatter.format(tomorrow)) == true &&
                    generateSequence(it) { p -> p.parent }.any { p -> p.isSelected }
            }
            click(app.getString(R.string.home_calendar_today))
            awaitNode("today selected again") {
                it.contentDescription?.toString()?.contains(", today") == true &&
                    generateSequence(it) { p -> p.parent }.any { p -> p.isSelected }
            }
            click(app.getString(R.string.home_calendar_week_toggle))

            runner.uiAutomation.waitForIdle(700, 5000)

            // Add timetable class via synced course selection + invalid time rejection
            val nowTime = LocalTime.now()
            val (firstStart, firstEnd, expectedStatus) = when {
                nowTime.hour >= 1 -> Triple("00:05", "00:35", "Past")
                else -> Triple("21:30", "22:25", "Next")
            }

            click("Planner")
            click("Week")
            click(app.getString(R.string.home_add_class_action))
            awaitLabel(app.getString(R.string.timetable_save_action))
            runner.uiAutomation.waitForIdle(300, 5000)
            click(app.getString(R.string.timetable_course_label))
            awaitLabel("Fictional Systems")
            awaitLabel("CS301")
            awaitLabel("Fictional Systems Lab")
            awaitLabel("CSL302")
            awaitLabel("Fictional Seminar")
            awaitLabel("HS303")
            // Switch away from default-selected CS301 then back (Compose strips ACTION_CLICK from checked RadioButtons).
            click("Fictional Systems Lab")
            runner.uiAutomation.waitForIdle(300, 5000)
            click(app.getString(R.string.timetable_course_label))
            runner.uiAutomation.waitForIdle(300, 5000)
            click("Fictional Systems")
            runner.uiAutomation.waitForIdle(300, 5000)
            setEditableField(0, "09:00")
            setEditableField(1, "08:30")
            click(app.getString(R.string.timetable_save_action))
            awaitLabel("End time must be after start time.")

            setEditableField(0, firstStart)
            setEditableField(1, firstEnd)
            setEditableField(2, "DES 302")
            click(app.getString(R.string.timetable_save_action))

            click("Home")
            awaitLabel("DES 302")
            awaitLabel(firstStart)
            awaitLabel(firstEnd)
            assertNoLabel(expectedStatus)
            assertNoLabel("Present")
            assertNoLabel("Absent")
            awaitNode("class indicator on today") {
                val desc = it.contentDescription?.toString().orEmpty()
                desc.contains(", today") && desc.contains(", has classes")
            }

            // Add second entry: test overlap rejection then back-to-back success
            val firstStartMin = firstStart.substringBefore(':').toInt() * 60 + firstStart.substringAfter(':').toInt()
            val firstEndMin = firstEnd.substringBefore(':').toInt() * 60 + firstEnd.substringAfter(':').toInt()
            val overlapStart = formatTimeMinute(firstStartMin + 10)
            val overlapEnd = formatTimeMinute(firstEndMin + 20)
            val secondEnd = formatTimeMinute(firstEndMin + 55)

            click("Planner")
            click("Week")
            click(app.getString(R.string.home_add_class_action))
            awaitLabel(app.getString(R.string.timetable_save_action))
            runner.uiAutomation.waitForIdle(300, 5000)
            click(app.getString(R.string.timetable_course_label))
            awaitLabel("Fictional Systems Lab")
            click("Fictional Systems Lab")
            runner.uiAutomation.waitForIdle(300, 5000)
            setEditableField(0, overlapStart)
            setEditableField(1, overlapEnd)
            click(app.getString(R.string.timetable_save_action))
            awaitLabelContaining("Overlaps with CS301")

            setEditableField(0, firstEnd)
            click("+55 min")
            eventually { findNodes { it.isEditable }.getOrNull(1)?.text?.toString() == secondEnd }
            click(app.getString(R.string.timetable_save_action))
            click("Home")
            awaitLabel(firstEnd)
            awaitLabel(secondEnd)

            // Optional In-progress verification when clock isn't in edge hours
            val hasInProgressEntry = nowTime.hour in 2..22
            val liveStart = if (hasInProgressEntry) {
                formatTimeMinute(nowTime.hour * 60 + nowTime.minute - 10)
            } else null
            val liveEnd = if (hasInProgressEntry) {
                formatTimeMinute(nowTime.hour * 60 + nowTime.minute + 20)
            } else null
            if (liveStart != null && liveEnd != null) {
                click("Planner")
                click("Week")
                click(app.getString(R.string.home_add_class_action))
                awaitLabel(app.getString(R.string.timetable_save_action))
                runner.uiAutomation.waitForIdle(300, 5000)
                click(app.getString(R.string.timetable_course_label))
                awaitLabel("Fictional Seminar")
                click("Fictional Seminar")
                runner.uiAutomation.waitForIdle(300, 5000)
                setEditableField(0, liveStart)
                setEditableField(1, liveEnd)
                setEditableField(2, "SEM 1")
                click(app.getString(R.string.timetable_save_action))
                click("Home")
                awaitLabel(liveStart)
                awaitLabel(liveEnd)
                assertNoLabel("In progress")
            }

            // Refresh / correction preserves manual timetable
            fixture = SyntheticFixture.SEMESTER_CORRECTION
            advanceSyncWindow()
            click("Sync semester")
            eventually {
                runBlocking {
                    repo.courses(profile.id).first()
                        .first { it.course.code == "CS301" }.course.reportedPercent == 91.0
                }
            }
            awaitLabel("DES 302")
            awaitLabel(firstEnd)
            awaitLabel(secondEnd)
            if (hasInProgressEntry) awaitLabel("SEM 1")

            // Edit first class room and delete second class via Planner -> Week -> Edit recurring weekly class
            click("Planner")
            click("Week")
            clickLabelContaining("DES 302")
            click(app.getString(R.string.smart_override_edit_weekly))
            awaitLabel(app.getString(R.string.timetable_edit_title))
            setEditableField(2, "LHC 204")
            click(app.getString(R.string.timetable_save_action))
            awaitLabelContaining("LHC 204")
            assertRowAbsent("DES 302")

            clickLabelContaining("$firstEnd – $secondEnd")
            click(app.getString(R.string.smart_override_edit_weekly))
            awaitLabel(app.getString(R.string.timetable_edit_title))
            click(app.getString(R.string.timetable_delete_action))
            awaitLabel(app.getString(R.string.timetable_delete_dialog_title))
            click(app.getString(R.string.timetable_delete_confirm))
            assertRowAbsent("$firstEnd – $secondEnd")
            if (hasInProgressEntry) {
                clickLabelContaining("SEM 1")
                click(app.getString(R.string.smart_override_edit_weekly))
                awaitLabel(app.getString(R.string.timetable_edit_title))
                click(app.getString(R.string.timetable_delete_action))
                awaitLabel(app.getString(R.string.timetable_delete_dialog_title))
                click(app.getString(R.string.timetable_delete_confirm))
                assertRowAbsent("SEM 1")
            }

            // Offline reopen preserves timetable
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            allowSyncSession = false
            activity = launch()
            awaitLabel("LHC 204")
            awaitLabel(firstStart)
            awaitLabel(firstEnd)

            // Account isolation: second account does not see primary account's timetable
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            store.configure("1MS24ZZ001", LocalDate.of(2001, 2, 2))
            activity = launch()
            awaitLabel(app.getString(R.string.home_no_synced_semester))
            assertNoLabel("LHC 204")

            // Re-entering primary account restores timetable offline
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            assertEquals(primaryAccount.id, store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 2)).id)
            activity = launch()
            awaitLabel("LHC 204")
            awaitLabel(firstStart)
            awaitLabel(firstEnd)
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            store.forget()
            reset()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun portalTimetableAndEventsImportDisplaysBranchSectionPreservesManualAndReopensOffline() {
        scheduleScenario(false)
    }

    @Test fun holidayCacheReusesEventsAndHistoryWithoutDashboardTerm() {
        scheduleScenario(true)
    }

    @Test fun committedImportSurvivesUnavailableExamHistoryStore() {
        scheduleScenario(holiday = false, unavailableHistory = true)
    }

    private fun scheduleScenario(holiday: Boolean, unavailableHistory: Boolean = false) {
        val db = if (unavailableHistory) "test-portal-gpa.db" else "test-portal-schedule-$holiday.db"
        val broken = if (unavailableHistory) dev.msritian.ui.syntheticCreditsFile(app, db) else null
        val requests = java.util.concurrent.CopyOnWriteArrayList<String>()
        var blank = false
        var allowSyncSession = true
        val today = LocalDate.now()
        val mondayThisWeek = dev.msritian.data.weekStartFor(today)
        val mondayStr = mondayThisWeek.format(DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.US))
        val nextMonday = mondayThisWeek.plusWeeks(1)
        val nextMondayStr = nextMonday.format(DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.US))
        val previousMonday = mondayThisWeek.minusWeeks(1)
        val previousMondayStr = previousMonday.format(DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.US))
        val targetMonthHeading = DateTimeFormatter.ofPattern("MMMM-yyyy", Locale.US).format(mondayThisWeek).uppercase(Locale.US)
        val eventDay = mondayThisWeek
        val eventMonthShort = DateTimeFormatter.ofPattern("MMM", Locale.US).format(eventDay)
        val ordinalSuffix = when {
            eventDay.dayOfMonth in 11..13 -> "th"
            eventDay.dayOfMonth % 10 == 1 -> "st"
            eventDay.dayOfMonth % 10 == 2 -> "nd"
            eventDay.dayOfMonth % 10 == 3 -> "rd"
            else -> "th"
        }
        val eventLine = "$eventMonthShort ${eventDay.dayOfMonth}$ordinalSuffix-Orientation"

        var includeConflictHeader = false
        val createdTargets = mutableListOf<PortalBridgePolicy.SessionTarget>()

        val routeHandler: (Map<String, String>) -> PortalBridgePolicy.SessionTarget = { routes ->
            object : PortalBridgePolicy.SessionTarget {
                val server = object {
                    private val sock = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
                    @Volatile var closed = false
                    val port = sock.localPort
                    val baseUrl = "http://127.0.0.1:$port"
                    init {
                        thread(isDaemon = true) {
                            while (!closed) {
                                val client = try { sock.accept() } catch (_: SocketException) { break }
                                thread(isDaemon = true) {
                                    client.use { s ->
                                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                                        val req = reader.readLine().orEmpty()
                                        while (reader.readLine()?.isNotEmpty() == true) {}
                                        val path = req.split(' ').getOrNull(1).orEmpty().substringBefore('#')
                                        if ((holiday || unavailableHistory) && path in routes && path != PrivateCoursePolicy.SYNTHETIC_DASHBOARD_PATH) {
                                            requests.add(path)
                                        }
                                        val body = routes[path]
                                        val out = s.getOutputStream()
                                        if (body == null) {
                                            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray())
                                        } else {
                                            val bytes = body.toByteArray(Charsets.UTF_8)
                                            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                            out.write(bytes)
                                        }
                                        out.flush()
                                    }
                                }
                            }
                        }
                    }
                    fun stop() { closed = true; runCatching { sock.close() } }
                }
                override val initialUrl = server.baseUrl + PrivateCoursePolicy.SYNTHETIC_DASHBOARD_PATH
                override val allowInsecureConnections = GeckoRuntimeSettings.ALLOW_ALL
                override fun isAllowedTopLevelLoad(
                    candidateUri: String?,
                    target: Int,
                    isRedirect: Boolean,
                    isDirectNavigation: Boolean,
                    consumedInitialLoad: Boolean,
                ) = PrivateCoursePolicy.isAllowedTopLevelLoad(
                    PrivateCoursePolicy.SessionMode.SYNTHETIC,
                    candidateUri,
                    initialUrl,
                    target,
                    isRedirect,
                    isDirectNavigation,
                    consumedInitialLoad,
                )
                override fun isAllowedSubframeLoad(candidateUri: String?) = false
                override fun isAllowedLocation(url: String?, initialReached: Boolean) =
                    url == initialUrl || (!initialReached && (url == null || url == "about:blank"))
                override fun isAllowedSenderUrl(senderUrl: String?) = senderUrl == initialUrl
                override fun onSessionClosed() { server.stop() }
            }
        }

        fun buildRoutes(conflict: Boolean): Map<String, String> {
            val dashboard = """
                <!doctype html><html><body>
                <p>Student Name: Mira Example</p>
                <p>USN: 1MS24ZZ000</p>
                <table>
                  <tr><th>Course Code</th><th>Course Name</th><th>Faculty</th><th>Dept</th><th>Attendance</th><th>CIE Marks</th></tr>
                  <tr><td>24CS31</td><td>Sample Course</td><td>F</td><td>CS</td><td><a href="/att-1">90%</a></td><td><a href="/cie-1">20 / 25</a></td></tr>
                  <tr><td>24CSL36</td><td>Sample Lab</td><td>F</td><td>CS</td><td><a href="/att-2">100%</a></td><td><a href="/cie-2">18 / 20</a></td></tr>
                </table>
                <a href="/timetable">Time Table</a>
                <a href="/events">Calendar of Events</a>
                <a href="/history">Exam History</a>
                </body></html>
            """.trimIndent()
            val att = """
                <!doctype html><html><body><table>
                <tr><th>#</th><th>Date</th><th>Time</th><th>Status</th></tr>
                <tr><td>1</td><td>$mondayThisWeek</td><td>09:00 - 10:00</td><td>Present</td></tr>
                </table></body></html>
            """.trimIndent()
            val cie = """
                <!doctype html><html><body><table>
                <tr><th>Quiz</th><th>Final CIE</th><th>Attendance</th></tr>
                <tr><td>20 / 25</td><td>20 / 25</td><td>90%</td></tr>
                </table></body></html>
            """.trimIndent()
            val ttHeader = if (conflict) "B.E. CS, SEM 04, SEC B" else "B.E. CS, SEM 03, SEC B"
            val ttW1 = """
                <!doctype html><html><body>
                <h2>$ttHeader</h2>
                <a href="/timetable?w=next">Next Week</a>
                <a href="/timetable?w=previous">Previous Week</a>
                <h3>Timetable MONDAY $mondayStr</h3>
                <div>
                  <div>09:00 - 10:50</div>
                  <div>24CS31 - Sample Course</div>
                  <div>Dr. Faculty One</div>
                  <div>ESB 204</div>
                </div>
                <div>
                  <div>09:00 - 10:50</div>
                  <div>21CS99 - Alternate Scheme</div>
                  <div>Prof. Other</div>
                  <div>ESB 999</div>
                </div>
                <div>
                  <div>14:00 - 16:45</div>
                  <div>24CSL36 - Sample Lab</div>
                  <div>Dr. Lab</div>
                  <div>BATCH 1</div>
                  <div>LAB 101</div>
                </div>
                </body></html>
            """.trimIndent()
            val ttW2 = """
                <!doctype html><html><body>
                <h2>$ttHeader</h2>
                <h3>Timetable MONDAY $nextMondayStr</h3>
                <div>
                  <div>11:05 - 12:00</div>
                  <div>24CS31 - Sample Course</div>
                  <div>Dr. Faculty One</div>
                  <div>LHC 305</div>
                </div>
                </body></html>
            """.trimIndent()
            val ttW0 = """
                <!doctype html><html><body>
                <h2>$ttHeader</h2>
                <h3>Timetable MONDAY $previousMondayStr</h3>
                <div>
                  <div>10:00 - 10:55</div>
                  <div>24CS31 - Sample Course</div>
                  <div>Dr. Faculty One</div>
                  <div>LHC 201</div>
                </div>
                </body></html>
            """.trimIndent()
            val eventsHtml = """
                <!doctype html><html><body>
                <h2>COE For B.E. CS 3rd SEMESTER 2026-2027</h2>
                <p>Start Date : ${mondayThisWeek.withDayOfMonth(1)}</p>
                <p>End Date : ${mondayThisWeek.plusMonths(2)}</p>
                <div>Legend Holiday Minor-Exam Marks / Attendance Display Feedback</div>
                <h3>$targetMonthHeading</h3>
                <table><tr><td style="background:#f99">15</td></tr></table>
                <h4>Events</h4>
                <ul><li>$eventLine</li></ul>
                </body></html>
            """.trimIndent()
            return mapOf(
                PrivateCoursePolicy.SYNTHETIC_DASHBOARD_PATH to dashboard,
                "/att-1" to att,
                "/cie-1" to cie,
                "/att-2" to att,
                "/cie-2" to cie,
                "/timetable" to ttW1,
                "/timetable?w=next" to ttW2,
                "/timetable?w=previous" to ttW0,
                "/events" to eventsHtml,
                "/history" to """<html><body><h2>Cumulative History</h2>
                    <div>CGPA</div><div>7.65</div>
                    <div>ODD Jan 2025 <span>SGPA: 7.2</span> <span>CGPA:</span></div>
                    <div>Even May 2025 <span>SGPA: 8.1</span> <span>CGPA: CGPA : 7.65</span></div>
                    </body></html>""",
            )
        }

        PortalSyncEnvironment.configureTestEnvironment(db) {
            check(allowSyncSession) { "Offline reopening must not launch browser sync" }
            val routes = buildRoutes(includeConflictHeader).toMutableMap()
            if (holiday) {
                val rows = (3..10).joinToString("") { i ->
                    routes["/att-$i"] = routes.getValue("/att-1")
                    routes["/cie-$i"] = routes.getValue("/cie-1")
                    """<tr><td>LAB10$i</td><td>Example $i</td><td>F</td><td>CS</td>
                        <td><a href="/att-$i">90%</a></td><td><a href="/cie-$i">20 / 25</a></td></tr>"""
                }
                val path = PrivateCoursePolicy.SYNTHETIC_DASHBOARD_PATH
                routes[path] = routes.getValue(path).replace("</table>", "$rows</table>")
                routes["/timetable"] = if (blank) "<html><body></body></html>"
                    else routes.getValue("/timetable").lines().filterNot { "timetable?w=" in it }.joinToString("\n")
            }
            routeHandler(routes).also { createdTargets += it }
        }
        val store = PortalAccountStore(app)
        val account = store.configure("1MS24ZZ000", LocalDate.of(2000, 1, 2))
        runBlocking {
            app.getSharedPreferences("msritian_onboarding", Application.MODE_PRIVATE).edit()
                .putBoolean("dismissed", true).apply()
            DashboardModel.sharedRepository(app)
        }
        val repo = DashboardModel.sharedRepository(app)
        broken?.writeText("{")
        var activity = launch()
        try {
            awaitLabel(app.expectedHomeGreeting())
            click("Sync semester")
            val profileId = "portal-${account.id}-3"
            eventually {
                runBlocking {
                    repo.profiles.first().any { it.id == profileId && it.branch == "CS" && it.section == "B" } &&
                        repo.plans(profileId).first().any { it.title == "Orientation" }
                }
            }
            awaitLabel(app.expectedHomeGreeting())
            assertNoLabel("Semester 3") // Home never displays Semester N banner
            if (broken != null) {
                val syncKey = dev.msritian.ui.lastPortalSyncKey(account.id)
                eventually { runBlocking { (PortalSyncEnvironment.preferences(app).data.first()[syncKey] ?: 0L) > 0 } }
                assertTrue(requests.contains("/history"))
                assertTrue(runBlocking { repo.courses(profileId).first().isNotEmpty() })
                assertEquals("{", broken.readText())
                return
            }
            val results = requireNotNull(dev.msritian.credits.CreditsGpaStore.getAccountState(app, profileId).examHistory)
            assertEquals(7.65, results.overall)
            val importedTimetable = runBlocking { repo.timetable(profileId).first() }
            if (holiday) {
                assertEquals(23, requests.size)
                assertTrue(importedTimetable.isNotEmpty())
                val syncKey = dev.msritian.ui.lastPortalSyncKey(account.id)
                val codes = runBlocking { repo.database.academicDao().findCourseCodes(profileId) }
                assertEquals(10, codes.size)
                requests.clear()
                blank = true
                advanceSyncWindow()
                val started = PortalSyncEnvironment.clock().millis()
                click("Sync semester")
                eventually { requests.contains("/timetable") }
                awaitLabel(app.expectedHomeGreeting())
                eventually {
                    runBlocking { (PortalSyncEnvironment.preferences(app).data.first()[syncKey] ?: 0L) >= started }
                }
                assertEquals(21, requests.size)
                assertFalse(requests.contains("/events") || requests.contains("/history"))
                assertEquals(importedTimetable, runBlocking { repo.timetable(profileId).first() })
                val later = java.time.Clock.offset(PortalSyncEnvironment.clock(), java.time.Duration.ofHours(25))
                PortalSyncEnvironment.setTestClock(later)
                try {
                    assertEquals(SectionCache(), runBlocking {
                        SectionCache.load(app, account.id, 0, codes, missingLabel = true)
                    })
                } finally {
                    PortalSyncEnvironment.setTestClock(null)
                }
                return
            }
            assertTrue(importedTimetable.any { it.date == previousMonday.toString() && it.room == "LHC 201" })
            assertTrue(importedTimetable.any { it.date == nextMonday.toString() && it.room == "LHC 305" })
            assertEquals(listOf(7.2, 8.1), results.terms.map { it.sgpa })
            assertNull(results.terms.first().cgpa)

            // Week navigation on Home calendar: select Monday this week -> Orientation, ESB 204, Portal badge & read-only sheet;
            // select Monday 2 weeks out -> no indefinite weekly repeat!
            val mondayPrefix = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()).format(mondayThisWeek)
            // Home opens on today. The already selected date has no accessibility click.
            if (mondayThisWeek != today) clickByContentDescriptionPrefix(mondayPrefix)
            awaitLabel("Orientation")
            awaitLabel("Sample Course")
            assertNoLabel(app.getString(R.string.portal_entry_badge))
            awaitLabel("ESB 204")
            click("ESB 204")
            awaitLabel(app.getString(R.string.smart_override_sheet_title))
            click(app.getString(R.string.onboarding_cancel))

            val twoWeeksOutMonday = mondayThisWeek.plusWeeks(2)
            click(app.getString(R.string.home_calendar_month_toggle))
            val monthsAhead = java.time.temporal.ChronoUnit.MONTHS.between(
                java.time.YearMonth.from(mondayThisWeek),
                java.time.YearMonth.from(twoWeeksOutMonday),
            ).toInt()
            repeat(monthsAhead.coerceAtLeast(0)) {
                click("Next month")
            }
            val twoWeeksOutPrefix = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()).format(twoWeeksOutMonday)
            clickByContentDescriptionPrefix(twoWeeksOutPrefix)
            awaitLabel(app.getString(R.string.agenda_empty))
            click(app.getString(R.string.home_calendar_today))

            click("Planner")
            awaitLabel("To-do")
            assertNoLabel("Orientation")
            click("Week")
            awaitLabel("Orientation")
            click("Orientation")
            awaitLabel(app.getString(R.string.portal_entry_readonly_event))
            assertNoLabel(app.getString(R.string.portal_entry_badge))
            click(app.getString(R.string.portal_entry_close))

            assertNoLabel("CS · Sec B")
            awaitLabel("09:00 – 10:50 · ESB 204")
            awaitLabel("14:00 – 16:45 · BATCH 1 · LAB 101")
            // Tap read-only portal class
            click("09:00 – 10:50 · ESB 204")
            awaitLabel(app.getString(R.string.smart_override_sheet_title))
            click(app.getString(R.string.onboarding_cancel))

            // Navigate to Week +2 (not fetched) -> must not repeat indefinitely!
            click("Next week")
            awaitLabel("11:05 – 12:00 · LHC 305")
            click("Next week")
            awaitLabel("Nothing scheduled this week")

            // Add manual class alongside portal classes
            click("Add class")
            awaitLabel(app.getString(R.string.timetable_save_action))
            // The editor defaults to the first course sorted by code (24CS31).
            awaitLabel("Sample Course")
            setEditableField(0, "08:00")
            setEditableField(1, "08:50")
            setEditableField(2, "MANUAL 1")
            click(app.getString(R.string.timetable_save_action))
            awaitLabel("08:00 – 08:50 · MANUAL 1")

            // Profile shows Branch CS & Section B
            click("Profile")
            awaitLabel("CS · Semester 3 · Section B")

            // Simulate incomplete timetable coverage. The dashboard has no semester label.
            app.getSharedPreferences("section_hints_$profileId", Application.MODE_PRIVATE)
                .edit().remove("latest").apply()
            val log = SyncDiagnostics()
            val codes = listOf("24CSL36", "24CS31")
            runBlocking {
                val reuse = SectionCache.load(app, account.id, 0, codes, log, missingLabel = true)
                assertTrue(log.summary().contains("CACHE_ROSTER_MATCH"))
                assertFalse(reuse.timetable)
                assertTrue(reuse.events)
                assertTrue(reuse.history)
                assertEquals(3, reuse.rosterSemester)
                assertEquals(SectionCache(), SectionCache.load(app, account.id, 0, codes, missingLabel = false))
                assertEquals(SectionCache(), SectionCache.load(app, account.id, 4, codes, missingLabel = false))
                assertEquals(SectionCache(), SectionCache.load(app, account.id, 0, codes.take(1), missingLabel = true))
            }

            // A conflicting timetable still fails closed even if the Events request was skipped.
            includeConflictHeader = true
            click("Home")
            advanceSyncWindow()
            click("Sync semester")
            awaitLabel(app.getString(R.string.portal_fail_semester_conflict))
            awaitLabel(app.getString(R.string.portal_recover_semester_conflict))
            assertNoLabel(app.getString(R.string.sync_unchanged))
            click(app.getString(R.string.portal_sync_return_dashboard))
            awaitLabel(app.expectedHomeGreeting())

            // Reopen completely offline
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            allowSyncSession = false
            activity = launch()
            awaitLabel(app.expectedHomeGreeting())
            click("Profile")
            awaitLabel("CS · Semester 3 · Section B")
            click("Planner")
            click("Week")
            awaitLabel("Orientation")
            awaitLabel("09:00 – 10:50 · ESB 204")
            awaitLabel("08:00 – 08:50 · MANUAL 1")
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            if (broken != null) dev.msritian.credits.CreditsGpaStore.clearForTests(app)
            createdTargets.forEach { it.onSessionClosed() }
            store.forget()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
