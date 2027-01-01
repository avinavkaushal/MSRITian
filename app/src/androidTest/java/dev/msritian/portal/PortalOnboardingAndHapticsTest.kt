package dev.msritian.portal

import dev.msritian.ui.expectedHomeGreeting

import dev.msritian.geckocourse.SyntheticFixtureServer
import dev.msritian.geckocourse.PrivateCoursePolicy.SyntheticFixture
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.Profile
import dev.msritian.data.courseKey
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.FrameLayout
import androidx.activity.compose.setContent
import org.mozilla.geckoview.GeckoRuntimeSettings
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.ui.AccountSummary
import dev.msritian.ui.ActionHapticKind
import dev.msritian.ui.ActionHaptics
import dev.msritian.ui.DashboardModel
import dev.msritian.ui.DashboardTheme
import dev.msritian.ui.LocalActionHaptics
import dev.msritian.ui.OnboardingMode
import dev.msritian.ui.PlatformActionHaptics
import dev.msritian.ui.PortalAccountScreen
import dev.msritian.ui.PrimaryButton
import dev.msritian.ui.SecondaryButton
import dev.msritian.ui.TertiaryButton
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class PortalOnboardingAndHapticsTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application
    private val testDb = "test-onboarding-haptics.db"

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

    private var scrollDown = true

    private fun scrollIntoView(target: AccessibilityNodeInfo?) {
        if (target != null && target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)) {
            return
        }
        val action = if (scrollDown) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN
            else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP
        val moved = findNodes { it.isScrollable && it.isVisibleToUser }.any { it.performAction(action.id) }
        if (!moved) scrollDown = !scrollDown
    }

    private fun awaitNode(
        description: String,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 20_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            runner.uiAutomation.clearCache()
            val match = findNodes { it.isVisibleToUser && predicate(it) }.firstOrNull()
            if (match != null) return match
            scrollIntoView(findNodes(predicate).firstOrNull())
            SystemClock.sleep(120)
        }
        fail("Timed out waiting for synthetic node: $description")
        error("Unreachable")
    }

    private fun awaitLabel(label: String) {
        awaitNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
    }

    private fun awaitNoLabel(label: String) {
        val deadline = SystemClock.elapsedRealtime() + 5_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            runner.uiAutomation.clearCache()
            if (findNodes { it.isVisibleToUser && it.text?.toString() == label }.isEmpty()) return
            SystemClock.sleep(100)
        }
        val editableTexts = findNodes { it.isEditable }.map { it.text?.toString() }
        fail("Label still present: $label (editables=$editableTexts)")
    }

    private fun awaitLabelContaining(substring: String) {
        awaitNode(substring) {
            it.text?.toString()?.contains(substring) == true ||
                it.contentDescription?.toString()?.contains(substring) == true
        }
    }

    private fun clickLabel(label: String) {
        val deadline = SystemClock.elapsedRealtime() + 20_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            runner.uiAutomation.clearCache()
            val match = findNodes {
                it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label)
            }.firstOrNull()
            if (match != null) {
                var clickable: AccessibilityNodeInfo? = match
                while (clickable != null && !clickable.isClickable) clickable = clickable.parent
                if (clickable?.isEnabled == true && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    runner.waitForIdleSync()
                    return
                }
            } else {
                scrollIntoView(
                    findNodes {
                        it.text?.toString() == label || it.contentDescription?.toString() == label
                    }.firstOrNull(),
                )
            }
            SystemClock.sleep(120)
        }
        fail("Timed out clicking label: $label")
    }

    private fun setEditableField(index: Int, value: String) {
        val deadline = SystemClock.elapsedRealtime() + 20_000L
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
                    runner.uiAutomation.waitForIdle(250, 5000)
                    if (runner.uiAutomation.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) {
                        runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                        runner.uiAutomation.waitForIdle(250, 5000)
                    }
                    return
                }
            }
            SystemClock.sleep(120)
        }
        fail("Timed out setting editable field $index")
    }

    private fun resetEnv() {
        DashboardModel.closeSharedDatabase()
        app.deleteDatabase(testDb)
        runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        PortalAccountStore(app).forget()
    }

    private fun launchMain(): MainActivity = runner.startActivitySync(
        Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    ) as MainActivity

    @Test
    fun signingInUsesUnifiedStageScreenWithoutShowPortal() {
        PortalSyncEnvironment.configureTestEnvironment(testDb) { error("No browser expected") }
        resetEnv()
        val activity = launchMain()
        try {
            var stage by mutableStateOf(SyncStage.SIGNING_IN)
            var courseCount by mutableIntStateOf(0)
            var courseIndex by mutableIntStateOf(0)
            var courseCode by mutableStateOf("")
            var fetchKind by mutableStateOf("")
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(dark = true) {
                        when (stage) {
                            SyncStage.CANCELLED -> PortalCancelledScreen(onRestart = {}, onClose = {})
                            else -> PortalStageScreen(
                                stage = stage,
                                courseCount = courseCount,
                                currentCourseIndex = courseIndex,
                                currentCourseCode = courseCode,
                                currentCourseName = if (courseIndex > 0) "Systems" else "",
                                currentFetchKind = fetchKind,
                                progressCurrent = if (courseIndex > 0) 1 else 0,
                                progressTotal = if (courseCount > 0) courseCount * 2 + 3 else 0,
                                onCancel = { stage = SyncStage.CANCELLED },
                            )
                        }
                    }
                }
            }
            awaitLabel("Read courses")
            awaitLabel("1/4")
            awaitLabel("Now")
            awaitLabel("Signing in")
            awaitLabel("This takes a few seconds")
            awaitLabel("Sign in")
            awaitLabel("Check account")
            assertTrue(
                "Show portal button must not be shown",
                findNodes { it.text?.toString() == "Show portal" }.isEmpty(),
            )

            runner.runOnMainSync {
                courseCount = 2
                stage = SyncStage.VERIFYING_ACCOUNT
            }
            awaitLabel("Checking signed-in account…")
            awaitLabel("2/4")

            runner.runOnMainSync {
                stage = SyncStage.READING
                courseIndex = 1
                courseCode = "CS301"
                fetchKind = "Attendance"
            }
            awaitLabel("3/4")
            awaitLabel("Fetching attendance")
            awaitLabel("Course 1 of 2 · CS301 · Systems")
            runner.runOnMainSync { stage = SyncStage.SAVING }
            awaitLabel("4/4")
            awaitLabel(app.getString(R.string.portal_sync_stage_saving))

            runner.runOnMainSync {
                stage = SyncStage.SIGNING_IN
                courseCount = 0
                courseIndex = 0
                courseCode = ""
                fetchKind = ""
            }
            awaitLabel("Signing in")
            clickLabel(app.getString(R.string.portal_sync_cancel_read))
            awaitLabel(app.getString(R.string.portal_sync_cancelled))
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    private fun startBenignLoopbackServer(
        hidePortalDuringAutoSignIn: Boolean = false,
        holdResponse: Boolean = false,
        typed: AtomicBoolean? = null,
        pendingLogin: java.util.concurrent.CountDownLatch? = null,
    ): Triple<ServerSocket, AtomicBoolean, Thread> {
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val initialUrl = "http://127.0.0.1:$port/login"
        val stopping = AtomicBoolean(false)
        val serverThread = thread(isDaemon = true) {
            while (!stopping.get()) {
                try {
                    val socket = server.accept()
                    thread(isDaemon = true) {
                        runCatching {
                            socket.use { s ->
                                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                                val request = reader.readLine()
                                if (request?.startsWith("GET /login ") == true) pendingLogin?.countDown()
                                if (request?.startsWith("GET /typed ") == true) typed?.set(true)
                                while (true) {
                                    val line = reader.readLine() ?: break
                                    if (line.isEmpty()) break
                                }
                                // A settled unknown page deliberately reveals the browser after four seconds.
                                // Keep the synthetic request pending while exercising dashboard gestures.
                                if (holdResponse) {
                                    while (!stopping.get()) SystemClock.sleep(50)
                                    return@use
                                }
                                // Signal only a match, never send field contents.
                                val html = if (typed != null) """
                                    <!doctype html><meta name="viewport" content="width=device-width">
                                    <input aria-label="Sample field" style="position:fixed;inset:0;width:100%;height:100%"
                                      oninput="if(this.value==='abc') fetch('/typed')">
                                """.trimIndent() else "<!doctype html><html><body><p>Waiting</p></body></html>"
                                val bytes = html.toByteArray(Charsets.UTF_8)
                                val out = s.getOutputStream()
                                out.write(
                                    (
                                        "HTTP/1.1 200 OK\r\n" +
                                            "Content-Type: text/html; charset=utf-8\r\n" +
                                            "Content-Length: ${bytes.size}\r\n" +
                                            "Connection: close\r\n\r\n"
                                        ).toByteArray(Charsets.US_ASCII),
                                )
                                out.write(bytes)
                                out.flush()
                            }
                        }
                    }
                } catch (_: SocketException) {
                    break
                }
            }
        }
        val target = object : PortalBridgePolicy.SessionTarget {
            override val initialUrl: String = initialUrl
            override val allowInsecureConnections: Int = GeckoRuntimeSettings.ALLOW_ALL
            override val hidePortalDuringAutoSignIn: Boolean = hidePortalDuringAutoSignIn
            override fun isAllowedTopLevelLoad(
                candidateUri: String?,
                target: Int,
                isRedirect: Boolean,
                isDirectNavigation: Boolean,
                consumedInitialLoad: Boolean,
            ): Boolean = candidateUri == initialUrl

            override fun isAllowedSubframeLoad(candidateUri: String?): Boolean = false
            override fun isAllowedLocation(url: String?, initialReached: Boolean): Boolean =
                url == initialUrl || (!initialReached && (url == null || url == "about:blank"))

            override fun isAllowedSenderUrl(senderUrl: String?): Boolean = senderUrl == initialUrl
        }
        PortalSyncEnvironment.configureTestEnvironment(testDb) { target }
        return Triple(server, stopping, serverThread)
    }

    @Test
    fun portalSyncActivitySignInCancelBackAndFallback() {
        val (server, stopping, serverThread) = startBenignLoopbackServer(hidePortalDuringAutoSignIn = false)
        resetEnv()
        PortalAccountStore(app).configure(
            usn = "1MS24ZZ000",
            dob = LocalDate.of(2005, 5, 14),
            verification = SecondaryVerification("father", "1234"),
        )
        val syncActivity = runner.startActivitySync(
            Intent(app, PortalSyncActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        ) as PortalSyncActivity
        try {
            awaitLabel(app.getString(R.string.portal_sync_waiting))

            // 1. Trigger SIGNING_IN and verify system Back cancels the whole sign-in process.
            runner.runOnMainSync { syncActivity.triggerSignInForTest(timeoutMs = 15_000L) }
            awaitLabel("Signing in")
            awaitLabel("Sign in")
            assertTrue(
                "Show portal button must not be shown",
                findNodes { it.text?.toString() == "Show portal" }.isEmpty(),
            )
            runner.runOnMainSync {
                assertEquals(SyncStage.SIGNING_IN, syncActivity.currentSyncStageForTest())
                assertTrue(syncActivity.isGeckoViewVisibleForTest())
                assertTrue(syncActivity.isStageOverlayVisibleForTest())
            }
            runner.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            awaitLabel(app.getString(R.string.portal_sync_cancelled))
            runner.runOnMainSync {
                assertEquals(SyncStage.CANCELLED, syncActivity.currentSyncStageForTest())
                assertFalse(syncActivity.isGeckoViewVisibleForTest())
            }

            // 2. Restart, trigger SIGNING_IN, and verify Cancel button cancels sign-in.
            clickLabel(app.getString(R.string.portal_sync_action_restart))
            awaitLabel(app.getString(R.string.portal_sync_waiting))
            runner.runOnMainSync { syncActivity.triggerSignInForTest(timeoutMs = 15_000L) }
            awaitLabel("Signing in")
            clickLabel(app.getString(R.string.portal_sync_cancel_read))
            awaitLabel(app.getString(R.string.portal_sync_cancelled))

            // 3. Restart, trigger SIGNING_IN with timeout fallback, and verify hidden portal reveals.
            clickLabel(app.getString(R.string.portal_sync_action_restart))
            awaitLabel(app.getString(R.string.portal_sync_waiting))
            runner.runOnMainSync { syncActivity.triggerSignInForTest(timeoutMs = 2_500L) }
            awaitLabel("Signing in")
            awaitLabel(app.getString(R.string.portal_sync_waiting))
            runner.runOnMainSync {
                assertEquals(SyncStage.BROWSER, syncActivity.currentSyncStageForTest())
                assertTrue(syncActivity.isGeckoViewVisibleForTest())
                assertFalse(syncActivity.isStageOverlayVisibleForTest())
            }
        } finally {
            stopping.set(true)
            runCatching { server.close() }
            runCatching { serverThread.join(1_000) }
            runner.runOnMainSync { syncActivity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun firstFailureThenRetryInvitesOnce() {
        var fixture = SyntheticFixture.SEMESTER_EXPIRED
        PortalSyncEnvironment.configureTestEnvironment(testDb) {
            PortalDashboardTest.FixtureTarget(SyntheticFixtureServer(runner.context.assets, fixture) {})
        }
        resetEnv()
        // Simulate a successful sync followed by logout within the five-minute window.
        val accounts = PortalAccountStore(app)
        val previous = accounts.configure("1MS24ZZ000", LocalDate.of(2004, 1, 1))
        runBlocking {
            PortalSyncEnvironment.preferences(app).edit {
                it[dev.msritian.ui.lastPortalSyncKey(previous.id)] = System.currentTimeMillis()
            }
        }
        accounts.forget()
        var host = launchMain()
        fun submit() {
            awaitLabel(app.getString(R.string.onboarding_fresh_title))
            setEditableField(0, "1MS24ZZ000")
            setEditableField(1, "01012004")
            clickLabel(app.getString(R.string.onboarding_sync_semester))
        }
        try {
            submit()
            awaitLabel(app.getString(R.string.portal_fail_verification_required))
            clickLabel(app.getString(R.string.portal_sync_return_dashboard))
            awaitLabel(app.getString(R.string.onboarding_fresh_title))
            assertEquals(null, PortalAccountStore(app).current())
            fixture = SyntheticFixture.SEMESTER_CORRECTION
            runner.runOnMainSync { host.finish() }
            runner.waitForIdleSync()
            host = launchMain()
            submit()
            awaitLabel(app.getString(R.string.quick_tour_title))
            clickLabel(app.getString(R.string.quick_tour_not_now))
            awaitLabel(app.expectedHomeGreeting())
            runner.runOnMainSync { host.finish() }
            runner.waitForIdleSync()
            host = launchMain()
            awaitLabel(app.expectedHomeGreeting())
            awaitNoLabel(app.getString(R.string.quick_tour_title))
        } finally {
            runner.runOnMainSync { host.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    // The active accessibility window belongs to the refresh activity. Locate the
    // underlying dashboard controls directly, then inject real screen touches.
    private fun refreshTexture(portal: PortalRefreshActivity): android.view.TextureView {
        val browser = portal.findViewById<ViewGroup>(R.id.portal_gecko_view)
        val children = (0 until browser.childCount).map(browser::getChildAt)
        assertFalse(children.any { it is android.view.SurfaceView })
        return children.filterIsInstance<android.view.TextureView>().single()
    }

    @Test
    fun floatingSyncAllowsCourseAndTabBack() = withFloatingRefresh(holdResponse = true) { portal, handle, host, bounds ->
        runner.runOnMainSync { portal.triggerSignInForTest(timeoutMs = 60_000) }
        tapBounds(bounds)
        SystemClock.sleep(500)
        tapBounds(dashboardBounds(host, "Motion Sample"))
        dashboardBounds(host, "Back to courses")
        SystemClock.sleep(500)
        runner.runOnMainSync {
            assertTrue(portal.hasWindowFocus())
            assertEquals(0f, portal.window.decorView.alpha)
            assertTrue(refreshTexture(portal).isAvailable)
        }
        // Opt in on devices with an attached SystemUI edge handler.
        if (InstrumentationRegistry.getArguments().getString("edgeSwipe") == "true") {
            val bounds = app.resources.displayMetrics
            val y = bounds.heightPixels / 2
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                runner.uiAutomation.executeShellCommand("input swipe 1 $y ${bounds.widthPixels / 2} $y 300")
            ).use { it.readBytes() }
        } else runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        SystemClock.sleep(600)
        assertEquals(PillStage.SIGNING_IN, handle.stage)
        dashboardBounds(host, "Attendance by subject")
        SystemClock.sleep(500)
        runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        dashboardBounds(host, app.expectedHomeGreeting())
        assertEquals(PillStage.SIGNING_IN, handle.stage)
        tapBounds(dashboardBounds(host, app.getString(R.string.cancel_floating_sync)))
        SystemClock.sleep(500)
        dashboardBounds(host, app.expectedHomeGreeting())
        assertTrue(portal.isFinishing)
    }

    @Test
    fun floatingRefreshRevealsSameSessionForManualVerification() = withFloatingRefresh(holdResponse = true) { portal, handle, host, bounds ->
        tapBounds(bounds)
        dashboardBounds(host, "Motion Sample")
        dashboardBounds(host, "Syncing…")
        runner.runOnMainSync {
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            assertEquals(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, portal.window.attributes.flags and flags)
            assertEquals(0f, portal.window.decorView.alpha)
            val texture = refreshTexture(portal)
            portal.triggerSecondaryReadyForTest(clearVerification = true)
            assertEquals(SyncStage.BROWSER, portal.currentSyncStageForTest())
            assertEquals(app.getString(R.string.portal_sync_secondary_fallback), portal.currentStatusTextForTest())
            assertEquals(null, handle.stage)
            assertTrue(texture === refreshTexture(portal))
            assertEquals(0, portal.window.attributes.flags and flags)
            assertEquals(1f, portal.window.decorView.alpha)
            assertTrue(portal.isGeckoViewVisibleForTest())
            assertFalse(portal.isStageOverlayVisibleForTest())
        }
        awaitLabel(app.getString(R.string.portal_sync_title))
        clickLabel(app.getString(R.string.portal_sync_close))
        awaitLabel("Motion Sample")
    }

    @Test
    fun syntheticRefreshCompletionReturnsToHomeAndDismisses() = withFloatingRefresh(holdResponse = true) { portal, handle, host, _ ->
        // Inject only presentation events. No portal import or live authentication.
        runner.runOnMainSync {
            portal.triggerSignInForTest(timeoutMs = 20_000)
            portal.showProgressForTest(SyncStage.READING)
        }
        SystemClock.sleep(600)
        val frames = java.util.concurrent.CopyOnWriteArrayList<Long>()
        val listener = android.view.Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            frames.add(metrics.getMetric(android.view.FrameMetrics.INTENDED_VSYNC_TIMESTAMP))
        }
        host.window.addOnFrameMetricsAvailableListener(listener, android.os.Handler(host.mainLooper))
        try {
            SystemClock.sleep(2000)
        } finally {
            host.window.removeOnFrameMetricsAvailableListener(listener)
        }
        if (frames.size > 1) {
            val fps = (frames.size - 1) * 1e9 / (frames.last() - frames.first())
            runner.sendStatus(0, Bundle().apply { putString("steady_pill_fps", fps.toString()) })
        }
        fun assertHidden(stage: PillStage) {
            runner.runOnMainSync {
                assertEquals(stage, handle.stage)
                assertEquals(0f, portal.window.decorView.alpha)
                assertTrue(portal.hasWindowFocus())
                refreshTexture(portal)
            }
        }
        assertHidden(PillStage.FETCHING)
        for (stage in listOf(PillStage.CIE, PillStage.SAVING)) {
            runner.runOnMainSync {
                if (stage == PillStage.CIE) portal.showProgressForTest(SyncStage.READING, "CIE")
                else portal.showProgressForTest(SyncStage.SAVING)
            }
            SystemClock.sleep(600)
            assertHidden(stage)
        }
        runner.runOnMainSync {
            portal.setResult(android.app.Activity.RESULT_OK)
            portal.finish()
        }
        val updated = app.getString(R.string.sync_pill_updated)
        awaitLabel(updated)
        SystemClock.sleep(1400)
        runner.uiAutomation.clearCache()
        assertTrue(findNodes { it.contentDescription?.toString() == updated }.isEmpty())
        awaitLabel(app.expectedHomeGreeting())
    }

    @Test
    fun stalledRefreshRevealsEditablePortal() {
        val typed = AtomicBoolean(false)
        withFloatingRefresh(typed = typed) { portal, handle, _, _ ->
            // No automatic entry is possible on this unknown form. Let the real timeout fire.
            awaitLabel(app.getString(R.string.portal_sync_waiting))
            val bounds = android.graphics.Rect()
            runner.runOnMainSync {
                assertEquals(null, handle.stage)
                assertEquals(SyncStage.BROWSER, portal.currentSyncStageForTest())
                assertEquals(1f, portal.window.decorView.alpha)
                assertTrue(portal.hasWindowFocus())
                assertTrue(refreshTexture(portal).getGlobalVisibleRect(bounds))
            }
            tapBounds(bounds)
            SystemClock.sleep(700)
            runner.sendStringSync("abc")
            val deadline = SystemClock.elapsedRealtime() + 5000
            while (!typed.get() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100)
            assertTrue("Loopback field did not receive input", typed.get())
        }
    }

    private fun withFloatingRefresh(
        holdResponse: Boolean = false,
        typed: AtomicBoolean? = null,
        check: (PortalRefreshActivity, RefreshHandle, MainActivity, android.graphics.Rect) -> Unit,
    ) {
        val pendingLogin = java.util.concurrent.CountDownLatch(1)
        val (server, stopping, thread) = startBenignLoopbackServer(
            hidePortalDuringAutoSignIn = true, holdResponse = holdResponse, typed = typed, pendingLogin = pendingLogin,
        )
        resetEnv()
        val account = PortalAccountStore(app).configure("1MS24ZZ000", LocalDate.of(2005, 5, 14))
        val id = "portal-${account.id}-4"
        val course = Course(courseKey(id, "GEN101"), id, "GEN101", "Motion Sample", CourseType.THEORY,
            present = 18, absent = 2, conducted = 20, reportedPercent = 90.0, finalCie = 40.0, maxCie = 50.0)
        runBlocking {
            DashboardModel.sharedRepository(app).savePortalBatch(
                AcademicBatch(Profile(id, "Sample Student", 4), listOf(CourseSnapshot(course))),
                System.currentTimeMillis(),
            )
        }
        val host = launchMain()
        val monitor = runner.addMonitor(PortalRefreshActivity::class.java.name, null, false)
        try {
            awaitLabel(app.expectedHomeGreeting())
            val bounds = android.graphics.Rect()
            awaitNode("Academics tab") {
                it.text?.toString() == "Academics" || it.contentDescription?.toString() == "Academics"
            }.getBoundsInScreen(bounds)
            clickLabel(app.getString(R.string.portal_sync_action))
            val portal = runner.waitForMonitorWithTimeout(monitor, 10_000) as PortalRefreshActivity
            val handle = portal.intent.extras?.getBinder(RefreshHandle.KEY) as RefreshHandle
            val deadline = SystemClock.uptimeMillis() + 5000
            while (handle.stage == null && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50)
            assertEquals(PillStage.SIGNING_IN, handle.stage)
            // Initial navigation clears stale reading progress. Inject stages only once
            // the loopback server is holding that navigation's response.
            if (holdResponse) assertTrue("Login request missing", pendingLogin.await(15, java.util.concurrent.TimeUnit.SECONDS))
            else SystemClock.sleep(700)
            check(portal, handle, host, bounds)
        } finally {
            runner.removeMonitor(monitor)
            runner.runOnMainSync { monitor.lastActivity?.finish(); host.finish() }
            val teardownDeadline = SystemClock.uptimeMillis() + 5000
            while (!host.isDestroyed && SystemClock.uptimeMillis() < teardownDeadline) SystemClock.sleep(50)
            runner.waitForIdleSync()
            stopping.set(true)
            server.close()
            thread.join(1_000)
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun portalSyncActivityHiddenOcrAndSecondaryFallbackFlow() {
        val (server, stopping, serverThread) = startBenignLoopbackServer(hidePortalDuringAutoSignIn = true)
        resetEnv()
        PortalAccountStore(app).configure(
            usn = "1MS24ZZ000",
            dob = LocalDate.of(2005, 5, 14),
            verification = null,
        )
        val syncActivity = runner.startActivitySync(
            Intent(app, PortalSyncActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        ) as PortalSyncActivity
        try {
            // 1. Starts hidden immediately even without secondary verification configured.
            awaitLabel(app.getString(R.string.portal_sync_stage_signing_in))
            runner.runOnMainSync {
                assertEquals(SyncStage.SIGNING_IN, syncActivity.currentSyncStageForTest())
                assertTrue(syncActivity.isGeckoViewVisibleForTest())
                assertTrue(syncActivity.isStageOverlayVisibleForTest())
            }

            // 2. Unrecognized settled loopback page auto-reveals GeckoView via bounded timeout.
            awaitLabel(app.getString(R.string.portal_sync_waiting))
            runner.runOnMainSync {
                assertEquals(SyncStage.BROWSER, syncActivity.currentSyncStageForTest())
                assertTrue(syncActivity.isGeckoViewVisibleForTest())
                assertFalse(syncActivity.isStageOverlayVisibleForTest())
            }

            // 3. OCR match stays hidden, and Page 2 with verification=null reveals portal manually.
            runner.runOnMainSync {
                syncActivity.triggerSignInForTest(timeoutMs = 15_000L)
                syncActivity.triggerOcrRecognitionForTest("A7B2C")
                assertEquals(SyncStage.SIGNING_IN, syncActivity.currentSyncStageForTest())
                assertTrue(syncActivity.isStageOverlayVisibleForTest())
                syncActivity.triggerSecondaryReadyForTest(clearVerification = true)
            }
            awaitLabel(app.getString(R.string.portal_sync_secondary_fallback))
            runner.runOnMainSync {
                assertEquals(SyncStage.BROWSER, syncActivity.currentSyncStageForTest())
                assertFalse(syncActivity.isStageOverlayVisibleForTest())
                assertTrue(syncActivity.isGeckoViewVisibleForTest())
            }

            // 4. With saved secondary verification, OCR abstention/reject reveals portal while preserving verification.
            runner.runOnMainSync {
                syncActivity.triggerSignInForTest(timeoutMs = 15_000L)
                syncActivity.triggerOcrAttemptFallbackForTest(rejectedByPortal = false)
            }
            awaitLabel(app.getString(R.string.portal_sync_ocr_fallback))
            runner.runOnMainSync {
                assertEquals(SyncStage.BROWSER, syncActivity.currentSyncStageForTest())
                assertFalse(syncActivity.isStageOverlayVisibleForTest())
                assertTrue(syncActivity.hasSavedVerificationForTest())

                syncActivity.triggerSignInForTest(timeoutMs = 15_000L)
                syncActivity.triggerOcrAttemptFallbackForTest(rejectedByPortal = true)
            }
            awaitLabel(app.getString(R.string.portal_sync_ocr_fallback))
            runner.runOnMainSync {
                assertEquals(SyncStage.BROWSER, syncActivity.currentSyncStageForTest())
                assertTrue(syncActivity.hasSavedVerificationForTest())

                // 5. Missing security code image reveals portal cleanly while preserving verification.
                syncActivity.triggerSignInForTest(timeoutMs = 15_000L)
                syncActivity.triggerSecurityCodeUnavailableForTest()
            }
            awaitLabel(app.getString(R.string.portal_sync_autofill_ready))
            runner.runOnMainSync {
                assertEquals(SyncStage.BROWSER, syncActivity.currentSyncStageForTest())
                assertTrue(syncActivity.hasSavedVerificationForTest())

                // 6. Page 2 with saved verification stays hidden and clears verification on timeout.
                syncActivity.triggerSecondaryReadyForTest(clearVerification = false)
                assertEquals(SyncStage.SIGNING_IN, syncActivity.currentSyncStageForTest())
                assertTrue(syncActivity.isStageOverlayVisibleForTest())
                syncActivity.triggerSignInForTest(timeoutMs = 2_000L)
            }
            awaitLabel(app.getString(R.string.portal_sync_secondary_fallback))
            runner.runOnMainSync {
                assertEquals(SyncStage.BROWSER, syncActivity.currentSyncStageForTest())
                assertFalse(syncActivity.isStageOverlayVisibleForTest())
                assertFalse(syncActivity.hasSavedVerificationForTest())
            }
        } finally {
            stopping.set(true)
            runCatching { server.close() }
            runCatching { serverThread.join(1_000) }
            runner.runOnMainSync { syncActivity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun sharedCtaButtonsRespectEnabledOptOutAndRecomposition() {
        PortalSyncEnvironment.configureTestEnvironment(testDb) { error("No browser expected") }
        resetEnv()
        val activity = launchMain()
        try {
            val haptics = mutableListOf<ActionHapticKind>()
            val spyHaptics = ActionHaptics { kind -> haptics += kind }
            var primaryClicks by mutableIntStateOf(0)
            var disabledClicks by mutableIntStateOf(0)
            var secondaryClicks by mutableIntStateOf(0)
            var cancelOptOutClicks by mutableIntStateOf(0)
            var tertiaryClicks by mutableIntStateOf(0)
            var recomposeCount by mutableIntStateOf(0)

            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(dark = false) {
                        CompositionLocalProvider(LocalActionHaptics provides spyHaptics) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text("Recomposed $recomposeCount")
                                PrimaryButton(
                                    onClick = { primaryClicks++ },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Enabled Primary")
                                }
                                PrimaryButton(
                                    onClick = { disabledClicks++ },
                                    enabled = false,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Disabled Primary")
                                }
                                SecondaryButton(
                                    onClick = { secondaryClicks++ },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Enabled Secondary")
                                }
                                SecondaryButton(
                                    onClick = { cancelOptOutClicks++ },
                                    hapticEnabled = false,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Opted Out Cancel")
                                }
                                TertiaryButton(
                                    onClick = {
                                        tertiaryClicks++
                                        recomposeCount++
                                    },
                                ) {
                                    Text("Minor Tertiary")
                                }
                            }
                        }
                    }
                }
            }

            awaitLabel("Enabled Primary")
            clickLabel("Enabled Primary")
            assertEquals(1, primaryClicks)
            assertEquals(listOf(ActionHapticKind.PRIMARY_CTA), haptics)

            val disabledNode = awaitNode("Disabled Primary") { it.text?.toString() == "Disabled Primary" }
            var disabledClickable: AccessibilityNodeInfo? = disabledNode
            while (disabledClickable != null && !disabledClickable.isClickable) {
                disabledClickable = disabledClickable.parent
            }
            assertFalse(disabledClickable?.isEnabled ?: false)
            disabledClickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            runner.waitForIdleSync()
            assertEquals(0, disabledClicks)
            assertEquals(1, haptics.size)

            clickLabel("Enabled Secondary")
            assertEquals(1, secondaryClicks)
            assertEquals(
                listOf(ActionHapticKind.PRIMARY_CTA, ActionHapticKind.SECONDARY_CTA),
                haptics,
            )

            clickLabel("Opted Out Cancel")
            assertEquals(1, cancelOptOutClicks)
            assertEquals(2, haptics.size)

            // Recomposition via minor TertiaryButton emits zero extra haptics.
            clickLabel("Minor Tertiary")
            awaitLabel("Recomposed 1")
            assertEquals(1, tertiaryClicks)
            assertEquals(2, haptics.size)
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun onboardingSaveAndSyncEmitsOneHapticInFreshAndEditAtLargeFontAndDark() {
        PortalSyncEnvironment.configureTestEnvironment(testDb) { error("No browser expected") }
        resetEnv()
        val activity = launchMain()
        try {
            val haptics = mutableListOf<ActionHapticKind>()
            val spyHaptics = ActionHaptics { kind -> haptics += kind }
            val submissions = mutableListOf<Triple<String, LocalDate, Boolean>>()
            var mode by mutableStateOf(OnboardingMode.FRESH_INSTALL)
            var dark by mutableStateOf(false)
            var busy by mutableStateOf(false)
            var dismissed by mutableIntStateOf(0)
            val verification = SecondaryVerification("abc", "0" + (100..999).random())
            var submittedVerification: SecondaryVerification? = null
            val syntheticAccount = AccountSummary(
                id = "0123456789abcdef0123456789abcdef",
                account = PortalAccount(
                    id = "0123456789abcdef0123456789abcdef",
                    usn = "1MS24ZZ999",
                    dob = LocalDate.of(2004, 3, 5),
                    verification = verification,
                ),
            )

            runner.runOnMainSync {
                activity.setContent {
                    val baseDensity = LocalDensity.current
                    DashboardTheme(dark = dark) {
                        CompositionLocalProvider(
                            LocalActionHaptics provides spyHaptics,
                            LocalDensity provides Density(baseDensity.density, fontScale = 1.6f),
                        ) {
                            PortalAccountScreen(
                                mode = mode,
                                dark = dark,
                                busy = busy,
                                initialAccount = if (mode == OnboardingMode.EDIT) syntheticAccount else null,
                                storeError = null,
                                onClearError = {},
                                onSubmit = { usn, dob, saved, launchSync ->
                                    submittedVerification = saved
                                    submissions += Triple(usn, dob, launchSync)
                                    busy = true
                                },
                                onDismiss = if (mode == OnboardingMode.FRESH_INSTALL) {
                                    null
                                } else {
                                    { dismissed++ }
                                },
                            )
                        }
                    }
                }
            }

            awaitLabel(app.getString(R.string.onboarding_fresh_title))
            awaitLabel(app.getString(R.string.onboarding_fresh_subtitle))
            clickLabel(app.getString(R.string.onboarding_privacy_info_desc))
            awaitLabel(app.getString(R.string.onboarding_privacy_sheet_title))
            awaitLabel(app.getString(R.string.onboarding_privacy_encrypted_title))
            awaitLabel(app.getString(R.string.onboarding_privacy_portal_only_title))
            awaitLabel(app.getString(R.string.onboarding_privacy_verification_title))
            clickLabel(app.getString(R.string.onboarding_privacy_sheet_done))

            // Invalid click shows errors and produces 1 button tap haptic without submitting.
            clickLabel(app.getString(R.string.onboarding_sync_semester))
            awaitLabelContaining(app.getString(R.string.onboarding_usn_empty_error))
            awaitLabelContaining(app.getString(R.string.onboarding_dob_empty_error))
            assertEquals(1, haptics.size)
            assertTrue(submissions.isEmpty())

            // Valid submission normalizes USN/DOB, fires 1 haptic, and recomposing to busy emits 0 extra.
            setEditableField(0, " 1ms24zz999 ")
            setEditableField(1, "05/03/2004")
            clickLabel(app.getString(R.string.onboarding_sync_semester))
            awaitLabel(app.getString(R.string.onboarding_saving))
            assertEquals(1, submissions.size)
            assertEquals(Triple("1MS24ZZ999", LocalDate.of(2004, 3, 5), true), submissions.single())
            assertEquals(
                listOf(ActionHapticKind.PRIMARY_CTA, ActionHapticKind.PRIMARY_CTA),
                haptics,
            )

            // Disabled while busy: clicking Saving… emits 0 haptics.
            val savingNode = awaitNode("saving") { it.text?.toString() == app.getString(R.string.onboarding_saving) }
            var savingClickable: AccessibilityNodeInfo? = savingNode
            while (savingClickable != null && !savingClickable.isClickable) {
                savingClickable = savingClickable.parent
            }
            assertFalse(savingClickable?.isEnabled ?: false)
            savingClickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            runner.waitForIdleSync()
            assertEquals(2, haptics.size)

            // Switch to OLED Dark EDIT mode without touching haptics during recomposition/redirect.
            runner.runOnMainSync {
                busy = false
                dark = true
                mode = OnboardingMode.EDIT
            }
            awaitLabel(app.getString(R.string.onboarding_edit_title))
            assertEquals(2, haptics.size)

            clickLabel(app.getString(R.string.onboarding_save_and_sync))
            assertTrue(submittedVerification?.method == verification.method)
            assertTrue(submittedVerification?.digits == verification.digits)
            assertEquals(2, submissions.size)
            assertEquals(Triple("1MS24ZZ999", LocalDate.of(2004, 3, 5), true), submissions[1])
            assertEquals(
                listOf(
                    ActionHapticKind.PRIMARY_CTA,
                    ActionHapticKind.PRIMARY_CTA,
                    ActionHapticKind.SECONDARY_CTA,
                ),
                haptics,
            )

            // Back button is a minor TertiaryButton and stays silent.
            runner.runOnMainSync { busy = false }
            clickLabel(app.getString(R.string.onboarding_back))
            assertEquals(1, dismissed)
            assertEquals(3, haptics.size)
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun onboardingValidationVerificationAndPrivacySheetAt200PercentScale() {
        PortalSyncEnvironment.configureTestEnvironment(testDb) { error("No browser expected") }
        resetEnv()
        val activity = launchMain()
        try {
            var privacyPolicyClicks by mutableIntStateOf(0)
            var submittedVerification: SecondaryVerification? = null
            var submissions by mutableIntStateOf(0)

            runner.runOnMainSync {
                activity.setContent {
                    val baseDensity = LocalDensity.current
                    DashboardTheme(dark = false) {
                        CompositionLocalProvider(
                            LocalDensity provides Density(baseDensity.density, fontScale = 2.0f),
                        ) {
                            PortalAccountScreen(
                                mode = OnboardingMode.SETUP,
                                dark = false,
                                busy = false,
                                initialAccount = null,
                                storeError = null,
                                onClearError = {},
                                onSubmit = { _, _, verification, _ ->
                                    submittedVerification = verification
                                    submissions++
                                },
                                onDismiss = {},
                                onOpenPrivacyPolicy = { privacyPolicyClicks++ },
                            )
                        }
                    }
                }
            }

            awaitLabel(app.getString(R.string.onboarding_setup_title))
            clickLabel(app.getString(R.string.onboarding_privacy_info_desc))
            awaitLabel(app.getString(R.string.onboarding_privacy_sheet_title))
            clickLabel(app.getString(R.string.onboarding_privacy_policy_action))
            assertEquals(1, privacyPolicyClicks)
            clickLabel(app.getString(R.string.onboarding_privacy_sheet_done))

            // Empty submit -> empty errors; invalid partial edits -> format errors; valid edits -> clear live.
            clickLabel(app.getString(R.string.onboarding_sync_semester))
            awaitLabel(app.getString(R.string.onboarding_usn_empty_error))
            awaitLabel(app.getString(R.string.onboarding_dob_empty_error))

            setEditableField(0, "1MS")
            awaitLabel(app.getString(R.string.onboarding_usn_error))
            setEditableField(0, "1MS24ZZ000")
            awaitNoLabel(app.getString(R.string.onboarding_usn_error))

            setEditableField(1, "01012099")
            awaitLabel(app.getString(R.string.onboarding_dob_error))
            setEditableField(1, "01012004")
            awaitNoLabel(app.getString(R.string.onboarding_dob_error))

            // Verification dropdown -> ABC ID -> Last 4 digits error & live clear -> submit.
            clickLabel(app.getString(R.string.onboarding_verification_manual))
            clickLabel(app.getString(R.string.onboarding_verification_abc))
            awaitLabel(app.getString(R.string.onboarding_verification_pin_label))

            setEditableField(2, "12")
            clickLabel(app.getString(R.string.onboarding_sync_semester))
            awaitLabel(app.getString(R.string.onboarding_pin_error))
            assertEquals(0, submissions)

            setEditableField(2, "1234")
            awaitNoLabel(app.getString(R.string.onboarding_pin_error))
            clickLabel(app.getString(R.string.onboarding_sync_semester))
            assertEquals(1, submissions)
            assertEquals("abc", submittedVerification?.method)
            assertEquals("1234", submittedVerification?.digits)
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun platformActionHapticsRespectsViewSettingAndManifestSupportsSyncConfirmation() {
        val packageInfo = app.packageManager.getPackageInfo(
            app.packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
        )
        val requested = packageInfo.requestedPermissions?.toList().orEmpty()
        assertTrue(
            "Rich sync confirmation requires VIBRATE",
            "android.permission.VIBRATE" in requested,
        )

        PortalSyncEnvironment.configureTestEnvironment(testDb) { error("No browser expected") }
        resetEnv()
        val activity = launchMain()
        try {
            runner.runOnMainSync {
                assertTrue(
                    "Onboarding launch must enforce FLAG_SECURE",
                    activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0,
                )
            }

            val performed = mutableListOf<Int>()
            var composeFallbacks = 0
            var acceptConstant = HapticFeedbackConstants.KEYBOARD_TAP
            val spyComposeHaptic = object : HapticFeedback {
                override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                    composeFallbacks++
                }
            }

            lateinit var testView: View
            runner.runOnMainSync {
                testView = object : View(activity) {
                    override fun performHapticFeedback(feedbackConstant: Int): Boolean {
                        performed += feedbackConstant
                        return feedbackConstant == acceptConstant
                    }
                }
                val container = FrameLayout(activity)
                container.addView(testView)
                activity.addContentView(
                    container,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
            runner.waitForIdleSync()

            runner.runOnMainSync {
                assertTrue(testView.isAttachedToWindow)
                val platformHaptics = PlatformActionHaptics(
                    view = testView,
                    haptic = spyComposeHaptic,
                    supportsRichHaptics = true,
                )

                // View setting disabled: zero calls.
                testView.isHapticFeedbackEnabled = false
                platformHaptics.trigger(ActionHapticKind.PRIMARY_CTA)
                assertTrue(performed.isEmpty())
                assertEquals(0, composeFallbacks)

                // View enabled, stops on first constant accepted (no double feedback).
                testView.isHapticFeedbackEnabled = true
                acceptConstant = HapticFeedbackConstants.CONFIRM
                platformHaptics.trigger(ActionHapticKind.PRIMARY_CTA)
                assertEquals(listOf(HapticFeedbackConstants.CONFIRM), performed)
                assertEquals(0, composeFallbacks)

                // System setting off (platform returns false for all): does not bypass or fallback.
                performed.clear()
                acceptConstant = -1
                platformHaptics.trigger(ActionHapticKind.PRIMARY_CTA)
                assertEquals(
                    listOf(
                        HapticFeedbackConstants.CONFIRM,
                        HapticFeedbackConstants.CONTEXT_CLICK,
                        HapticFeedbackConstants.VIRTUAL_KEY,
                        HapticFeedbackConstants.KEYBOARD_TAP,
                    ),
                    performed,
                )
                assertEquals(0, composeFallbacks)
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            resetEnv()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun dashboardBounds(host: MainActivity, label: String): android.graphics.Rect {
    val runner = InstrumentationRegistry.getInstrumentation()
    fun root(view: android.view.View): ViewRootForTest? {
        if (view is ViewRootForTest) return view
        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) {
            root(view.getChildAt(i))?.let { return it }
        }
        return null
    }
    fun find(node: SemanticsNode): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
        ) return node
        return node.children.firstNotNullOfOrNull(::find)
    }
    repeat(80) {
        var result: android.graphics.Rect? = null
        runner.runOnMainSync {
            val tree = checkNotNull(root(host.window.decorView)).semanticsOwner.unmergedRootSemanticsNode
            find(tree)?.boundsInWindow?.let {
                result = android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
            }
        }
        result?.takeUnless { it.isEmpty }?.let { return it }
        SystemClock.sleep(100)
    }
    error("Missing dashboard control: $label")
}

internal fun tapBounds(bounds: android.graphics.Rect) {
    val runner = InstrumentationRegistry.getInstrumentation()
    val start = SystemClock.uptimeMillis()
    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
        val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action,
            bounds.exactCenterX(), bounds.exactCenterY(), 0)
        runner.sendPointerSync(event)
        event.recycle()
    }
    runner.waitForIdleSync()
}
