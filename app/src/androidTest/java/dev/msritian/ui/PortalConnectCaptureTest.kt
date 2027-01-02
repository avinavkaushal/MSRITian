package dev.msritian.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.portal.PortalSyncEnvironment
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Isolated androidTest-only capture fixture for the real PortalAccountScreen (FRESH_INSTALL).
 * Uses a synthetic MainActivity host without Dashboard, so FLAG_SECURE is not applied.
 * Never logs raw credential values or verification digits.
 */
class PortalConnectCaptureTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application
    private val tag = "PortalConnectCapture"

    private fun outputDir(): File =
        File(app.getExternalFilesDir(null) ?: app.filesDir, "portal-dialogs/portal").apply { mkdirs() }

    private fun launchSyntheticHost(): MainActivity = runner.startActivitySync(
        Intent(runner.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    ) as MainActivity

    private fun findNodes(predicate: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
        if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        val root = runner.uiAutomation.rootInActiveWindow ?: return emptyList()
        val out = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            repeat(node.childCount) { node.getChild(it)?.let(queue::add) }
            if (node.packageName == app.packageName && predicate(node)) out += node
        }
        return out
    }

    private fun findAllWindowNodes(predicate: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
        if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        val out = mutableListOf<AccessibilityNodeInfo>()
        val roots = mutableListOf<AccessibilityNodeInfo>()
        val active = runner.uiAutomation.rootInActiveWindow
        if (active != null) roots += active
        val seenIds = mutableSetOf<Int>()
        for (window in runner.uiAutomation.windows) {
            if (window.id in seenIds) continue
            seenIds += window.id
            val root = window.root ?: continue
            if (active == null || root.windowId != active.windowId) roots += root
        }
        for (root in roots) {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                repeat(node.childCount) { node.getChild(it)?.let(queue::add) }
                if (node.packageName == app.packageName && predicate(node)) out += node
            }
        }
        return out
    }

    private fun awaitNode(desc: String, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            val found = findAllWindowNodes { it.isVisibleToUser && predicate(it) }.firstOrNull()
            if (found != null) return found
            SystemClock.sleep(80)
        }
        error("Timed out waiting for synthetic node: $desc")
    }

    private fun awaitLabel(label: String) {
        awaitNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
    }

    private fun isSyncEnabled(): Boolean {
        val label = app.getString(R.string.onboarding_sync_semester)
        val node = findNodes { it.text?.toString() == label }.firstOrNull()
            ?: return false
        val clickable = generateSequence(node) { it.parent }.firstOrNull { it.isClickable } ?: node
        return clickable.isEnabled
    }

    private fun awaitSyncEnabled(expected: Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (isSyncEnabled() == expected) return
            SystemClock.sleep(80)
        }
        val label = app.getString(R.string.onboarding_sync_semester)
        val node = findNodes { it.text?.toString() == label }.firstOrNull()
        val clickable = node?.let { generateSequence(it) { p -> p.parent }.firstOrNull { p -> p.isClickable } ?: it }
        error("Sync button enabled state did not reach $expected (foundNode=${node != null}, clickable=${clickable?.isClickable}, enabled=${clickable?.isEnabled})")
    }

    private fun clickLabel(label: String) {
        val node = awaitNode("click:$label") {
            it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label)
        }
        val clickable = generateSequence(node) { it.parent }.firstOrNull { it.isClickable } ?: node
        assertTrue("Failed clicking label=$label", clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        runner.waitForIdleSync()
    }

    private var clearFocusRequest by mutableIntStateOf(0)

    private fun hideImeAndClearFocus(activity: MainActivity) {
        runner.runOnMainSync {
            clearFocusRequest++
            val imm = activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .hide(WindowInsetsCompat.Type.ime())
        }
        runner.waitForIdleSync()
        SystemClock.sleep(300)
        // If IME is still shown (e.g., Gboard holding focus), dismiss via Back once.
        repeat(3) {
            var imeVisible = false
            runner.runOnMainSync {
                imeVisible = ViewCompat.getRootWindowInsets(activity.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
            if (!imeVisible) return
            runner.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            runner.waitForIdleSync()
            SystemClock.sleep(300)
        }
        // Final tap on empty gradient header margin (above wordmark) clears Compose field focus ring.
        val x = 540f
        val y = 210f
        val down = SystemClock.uptimeMillis()
        runner.uiAutomation.injectInputEvent(
            android.view.MotionEvent.obtain(down, down, android.view.MotionEvent.ACTION_DOWN, x, y, 0), true,
        )
        runner.uiAutomation.injectInputEvent(
            android.view.MotionEvent.obtain(down, down + 40, android.view.MotionEvent.ACTION_UP, x, y, 0), true,
        )
        runner.waitForIdleSync()
        SystemClock.sleep(250)
    }

    private fun setField(activity: MainActivity, index: Int, value: String, focusAfter: Boolean = false) {
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        var target: AccessibilityNodeInfo? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            val editables = findNodes { it.isEditable }.sortedBy { node ->
                android.graphics.Rect().also(node::getBoundsInScreen).top
            }
            target = editables.getOrNull(index)
            if (target != null) {
                val rect = android.graphics.Rect().also(target::getBoundsInScreen)
                Log.i(tag, "SET_FIELD index=$index editableCount=${editables.size} top=${rect.top} valueLen=${value.length}")
                break
            }
            SystemClock.sleep(80)
        }
        val chosen = checkNotNull(target) { "Timed out waiting for editable index=$index" }
        if (focusAfter) {
            chosen.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            chosen.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            runner.waitForIdleSync()
            SystemClock.sleep(200)
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        assertTrue("ACTION_SET_TEXT failed on field index=$index", chosen.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
        runner.waitForIdleSync()
        SystemClock.sleep(250)
        if (!focusAfter) {
            hideImeAndClearFocus(activity)
        }
    }

    private fun saveShot(dir: File, fileName: String) {
        SystemClock.sleep(450)
        runner.waitForIdleSync()
        var bitmap: Bitmap? = runner.uiAutomation.takeScreenshot()
        repeat(5) {
            if (bitmap != null) return@repeat
            SystemClock.sleep(100)
            bitmap = runner.uiAutomation.takeScreenshot()
        }
        val shot = checkNotNull(bitmap) { "takeScreenshot() returned null for $fileName" }
        val target = File(dir, fileName)
        FileOutputStream(target).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Log.i(tag, "SAVED ${target.name} (${shot.width}x${shot.height})")
        shot.recycle()
    }

    private fun withFreshPortalHost(
        initialDark: Boolean,
        block: (
            activity: MainActivity,
            setDark: (Boolean) -> Unit,
            setBusy: (Boolean) -> Unit,
            setError: (String?) -> Unit,
            resetForm: () -> Unit,
        ) -> Unit,
    ) {
        val db = "test-portal-connect-capture.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline synthetic host") }
        val activity = launchSyntheticHost()
        var dark by mutableStateOf(initialDark)
        var busy by mutableStateOf(false)
        var storeError by mutableStateOf<String?>(null)
        var active by mutableStateOf(true)
        try {
            fun applySystemBars(isDark: Boolean) {
                val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
            runner.runOnMainSync {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                applySystemBars(initialDark)
                activity.setContent {
                    if (!active) return@setContent
                    val focusManager = LocalFocusManager.current
                    val keyboard = LocalSoftwareKeyboardController.current
                    LaunchedEffect(clearFocusRequest) {
                        if (clearFocusRequest > 0) {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                        }
                    }
                    DashboardTheme(dark = dark) {
                        PortalAccountScreen(
                            mode = OnboardingMode.FRESH_INSTALL,
                            busy = busy,
                            storeError = storeError,
                            onClearError = { storeError = null },
                            onSubmit = { _, _, _ -> },
                            onDismiss = null,
                        )
                    }
                }
            }
            awaitLabel(app.getString(R.string.onboarding_fresh_title))
            block(
                activity,
                { d -> runner.runOnMainSync { dark = d; applySystemBars(d) } },
                { b -> runner.runOnMainSync { busy = b } },
                { e -> runner.runOnMainSync { storeError = e } },
                {
                    runner.runOnMainSync {
                        active = false
                        busy = false
                        storeError = null
                    }
                    runner.waitForIdleSync()
                    SystemClock.sleep(100)
                    runner.runOnMainSync { active = true }
                    awaitLabel(app.getString(R.string.onboarding_fresh_title))
                },
            )
        } finally {
            runner.runOnMainSync {
                active = false
                activity.finish()
            }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test
    fun capturePortalConnectScreenshots() {
        val dir = outputDir().apply { deleteRecursively(); mkdirs() }
        Log.i(tag, "OUTPUT_DIR=${dir.absolutePath}")
        val manual = app.getString(R.string.onboarding_verification_manual)
        val father = app.getString(R.string.onboarding_verification_father)
        val mother = app.getString(R.string.onboarding_verification_mother)
        val pinLabel = app.getString(R.string.onboarding_verification_pin_label)
        val synthUsn = "1MS24ZZ000"
        val synthDob = "14052005"
        val synthPartial = "12"
        val synthComplete = "1234"

        withFreshPortalHost(initialDark = true) { activity, setDark, setBusy, setError, resetForm ->
            for (dark in listOf(true, false)) {
                val theme = if (dark) "dark" else "light"
                resetForm()
                setDark(dark)
                hideImeAndClearFocus(activity)
                awaitSyncEnabled(false)
                Log.i(tag, "PHASE theme=$theme state=empty syncEnabled=false")
                saveShot(dir, "portal_fresh_empty_$theme.png")

                // Fill valid synthetic USN + DOB -> Sync enabled (manual verification)
                setField(activity, 0, synthUsn)
                setField(activity, 1, synthDob)
                awaitSyncEnabled(true)
                Log.i(tag, "PHASE theme=$theme state=enabled_manual syncEnabled=true")
                saveShot(dir, "portal_fresh_enabled_manual_$theme.png")

                // Open verification dropdown
                clickLabel(manual)
                awaitLabel(father)
                Log.i(tag, "PHASE theme=$theme state=dropdown_open")
                saveShot(dir, "portal_fresh_dropdown_open_$theme.png")

                // Select Father's mobile -> 0 slots, Sync disabled
                clickLabel(father)
                awaitLabel(pinLabel)
                awaitSyncEnabled(false)
                Log.i(tag, "PHASE theme=$theme state=slots_0 digitsLen=0 syncEnabled=false")
                saveShot(dir, "portal_fresh_slots_0_$theme.png")

                // Partial 2 digits -> 2 masked slots, Sync disabled (capture unfocused clean + focused ring)
                setField(activity, 2, synthPartial, focusAfter = false)
                awaitSyncEnabled(false)
                Log.i(tag, "PHASE theme=$theme state=slots_2 digitsLen=2 syncEnabled=false")
                saveShot(dir, "portal_fresh_slots_2_$theme.png")

                setField(activity, 2, synthPartial, focusAfter = true)
                SystemClock.sleep(350)
                Log.i(tag, "PHASE theme=$theme state=slots_2_focused digitsLen=2 syncEnabled=false")
                saveShot(dir, "portal_fresh_slots_2_focused_$theme.png")
                hideImeAndClearFocus(activity)

                // Complete 4 digits -> 4 masked slots, Sync enabled
                setField(activity, 2, synthComplete, focusAfter = false)
                awaitSyncEnabled(true)
                Log.i(tag, "PHASE theme=$theme state=slots_4 digitsLen=4 syncEnabled=true")
                saveShot(dir, "portal_fresh_slots_4_$theme.png")

                // Switch method to Mother's mobile -> resets to 0 slots, Sync disabled
                clickLabel(father)
                awaitLabel(mother)
                clickLabel(mother)
                awaitSyncEnabled(false)
                Log.i(tag, "PHASE theme=$theme state=method_reset digitsLen=0 syncEnabled=false")
                saveShot(dir, "portal_fresh_method_reset_$theme.png")

                // Switch back to Enter manually -> slots hidden, Sync enabled again
                clickLabel(mother)
                awaitLabel(manual)
                clickLabel(manual)
                awaitSyncEnabled(true)
                assertTrue("PIN label should hide on manual", findNodes { it.isVisibleToUser && it.text?.toString() == pinLabel }.isEmpty())
                Log.i(tag, "PHASE theme=$theme state=manual_restored syncEnabled=true")
                saveShot(dir, "portal_fresh_manual_restored_$theme.png")

                // Error banner state
                setError("Could not verify synthetic portal session. Try again.")
                Log.i(tag, "PHASE theme=$theme state=store_error")
                saveShot(dir, "portal_fresh_error_$theme.png")
                setError(null)

                // Busy state
                setBusy(true)
                Log.i(tag, "PHASE theme=$theme state=busy")
                saveShot(dir, "portal_fresh_busy_$theme.png")
                setBusy(false)
            }
        }
    }

    @Test
    fun recordPortalConnectFlow() {
        val manual = app.getString(R.string.onboarding_verification_manual)
        val father = app.getString(R.string.onboarding_verification_father)
        val mother = app.getString(R.string.onboarding_verification_mother)
        val pinLabel = app.getString(R.string.onboarding_verification_pin_label)
        val mode = InstrumentationRegistry.getArguments().getString("captureTheme") ?: "dark"
        val initialDark = mode != "light"

        withFreshPortalHost(initialDark = initialDark) { activity, _, _, _, _ ->
            Log.i(tag, "REC_START theme=$mode")
            SystemClock.sleep(1500)
            awaitSyncEnabled(false)

            // Type synthetic USN and DOB to show disabled -> enabled Sync
            setField(activity, 0, "1MS24ZZ000")
            SystemClock.sleep(700)
            setField(activity, 1, "14052005")
            awaitSyncEnabled(true)
            SystemClock.sleep(1200)

            // Open method dropdown and pick Father's mobile (0 slots, Sync disabled)
            clickLabel(manual)
            awaitLabel(father)
            SystemClock.sleep(900)
            clickLabel(father)
            awaitLabel(pinLabel)
            awaitSyncEnabled(false)
            SystemClock.sleep(1200)

            // Enter 2 digits (partial: 2 masked slots, Sync disabled)
            setField(activity, 2, "12", focusAfter = false)
            awaitSyncEnabled(false)
            SystemClock.sleep(1300)

            // Complete 4 digits (complete: 4 masked slots, Sync enabled)
            setField(activity, 2, "1234", focusAfter = false)
            awaitSyncEnabled(true)
            SystemClock.sleep(1400)

            // Method reset -> switch to Mother's mobile (resets to 0 slots, Sync disabled)
            clickLabel(father)
            awaitLabel(mother)
            SystemClock.sleep(800)
            clickLabel(mother)
            awaitSyncEnabled(false)
            SystemClock.sleep(1300)

            // Manual -> switch back to Enter manually (slots hidden, Sync enabled)
            clickLabel(mother)
            awaitLabel(manual)
            SystemClock.sleep(800)
            clickLabel(manual)
            awaitSyncEnabled(true)
            assertFalse("Expected Sync enabled on manual", !isSyncEnabled())
            SystemClock.sleep(1500)
            Log.i(tag, "REC_END theme=$mode")
        }
    }
}
