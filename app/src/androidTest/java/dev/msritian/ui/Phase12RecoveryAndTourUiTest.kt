package dev.msritian.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityOptionsCompat
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.data.SemesterHistorySummary
import dev.msritian.data.computeOverallAttendanceSummary
import dev.msritian.portal.PortalSyncEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.ProviderException

class Phase12RecoveryAndTourUiTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val context = runner.targetContext

    private fun allNodes(): List<AccessibilityNodeInfo> {
        if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        val roots = buildList {
            runner.uiAutomation.rootInActiveWindow?.let(::add)
            runner.uiAutomation.windows.mapNotNullTo(this) { it.root }
        }.distinctBy { it.windowId }
        val pending = ArrayDeque(roots)
        return buildList {
            while (pending.isNotEmpty()) {
                val node = pending.removeFirst()
                repeat(node.childCount) { node.getChild(it)?.let(pending::addLast) }
                if (node.packageName == context.packageName) add(node)
            }
        }
    }

    private fun awaitNode(
        label: String,
        timeoutMs: Long = 10_000,
    ): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val current = allNodes()
            val match = current.firstOrNull {
                it.text?.toString() == label || it.contentDescription?.toString() == label
            }
            if (match?.isVisibleToUser == true) return match
            match?.performAction(AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
            SystemClock.sleep(100)
        }
        error("Missing visible accessible node: $label")
    }

    private fun click(label: String): AccessibilityNodeInfo {
        val node = awaitNode(label)
        val target = generateSequence(node) { it.parent }.first { it.isClickable }
        check(target.performAction(AccessibilityAction.ACTION_CLICK.id)) { "Failed to click $label" }
        return target
    }

    private fun setText(label: String, value: String) {
        val node = awaitNode(label)
        val editable = generateSequence(node) { it.parent }.first { it.isEditable }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        check(editable.performAction(AccessibilityAction.ACTION_SET_TEXT.id, args)) {
            "Failed to enter text into $label"
        }
    }

    private fun launchHost(): MainActivity = runner.startActivitySync(
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    ) as MainActivity

    private fun syntheticDashboardAndHistory(): Pair<DashboardState, List<SemesterHistorySummary>> {
        val state = tourDashboard(Appearance.LIGHT, AccentColor.DEFAULT, PortalSyncEnvironment.currentDate())
        val profile = requireNotNull(state.profile)
        val summary = SemesterHistorySummary(
            profile = profile,
            isSelected = true,
            isLatest = true,
            courseCount = state.courses.size,
            overallAttendance = computeOverallAttendanceSummary(state.courses.map { it.course }),
            publishedCieCount = 1,
            totalCieCourses = 1,
            lastSavedAt = null,
            openPlansCount = 0,
            timetableCount = state.timetable.size,
        )
        return state to listOf(summary)
    }

    @Test
    fun recoveryStringsAndLaunchHelperHandleMissingProvidersAndNoLockState() {
        assertTrue(context.getString(R.string.account_save_error_no_screen_lock).contains("PIN"))
        assertTrue(context.getString(R.string.account_save_error_locked).contains("unlocked"))
        assertTrue(context.getString(R.string.account_save_error_generic).isNotBlank())
        assertEquals(
            context.getString(R.string.account_save_error_no_screen_lock),
            resolveAccountSaveErrorMessage(
                error = ProviderException("Keystore key generation failed"),
                isDeviceLocked = false,
                isDeviceSecure = false,
                noScreenLockMessage = context.getString(R.string.account_save_error_no_screen_lock),
                lockedMessage = context.getString(R.string.account_save_error_locked),
                genericMessage = context.getString(R.string.account_save_error_generic),
            ),
        )

        var missing = 0
        assertFalse(
            launchDocumentPicker(onMissingProvider = { missing++ }) {
                throw ActivityNotFoundException("Synthetic missing DocumentsUI")
            },
        )
        assertEquals(1, missing)
    }

    @Test
    fun missingDocumentPickerShowsErrorAndKeepsBackupAndPdfSheetsRecoverable() {
        val host = launchHost()
        val (state, history) = syntheticDashboardAndHistory()
        var launchAttempts = 0
        val missingPickerRegistry = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    launchAttempts++
                    throw ActivityNotFoundException("Synthetic missing file picker")
                }
            }
        }
        try {
            runner.runOnMainSync {
                host.setContent {
                    CompositionLocalProvider(LocalActivityResultRegistryOwner provides missingPickerRegistry) {
                        DashboardTheme(false) {
                            Phase12ToolsSection(
                                state = state,
                                semesterHistory = history,
                                busy = false,
                                onExportBackup = { _, _, _ -> error("Picker launch should fail before export") },
                                onRestoreBackup = { _, _, _ -> error("Picker launch should fail before restore") },
                                onExportPdf = { _, _, _, _ -> error("Picker launch should fail before PDF export") },
                            )
                        }
                    }
                }
            }

            click(context.getString(R.string.profile_backup_row_title))
            setText(context.getString(R.string.backup_passphrase_label), "synthetic-pass-2027")
            setText(context.getString(R.string.backup_passphrase_confirm_label), "synthetic-pass-2027")
            click(context.getString(R.string.backup_export_action))
            awaitNode(context.getString(R.string.backup_no_file_picker_export))
            assertTrue(
                generateSequence(awaitNode(context.getString(R.string.backup_export_action))) { it.parent }
                    .first { it.isClickable }.isEnabled,
            )
            assertEquals(1, launchAttempts)

            setText(context.getString(R.string.backup_restore_passphrase_label), "synthetic-pass-2027")
            click(context.getString(R.string.backup_restore_action))
            awaitNode(context.getString(R.string.backup_no_file_picker_restore))
            assertTrue(
                generateSequence(awaitNode(context.getString(R.string.backup_restore_action))) { it.parent }
                    .first { it.isClickable }.isEnabled,
            )
            assertEquals(2, launchAttempts)

            click("Done")
            click(context.getString(R.string.profile_pdf_row_title))
            click(context.getString(R.string.pdf_save_action))
            awaitNode(context.getString(R.string.pdf_no_file_picker_export))
            assertTrue(
                generateSequence(awaitNode(context.getString(R.string.pdf_save_action))) { it.parent }
                    .first { it.isClickable }.isEnabled,
            )
            assertEquals(3, launchAttempts)
        } finally {
            runner.runOnMainSync { host.finish() }
            runner.waitForIdleSync()
        }
    }

    private fun awaitNodeGone(
        label: String,
        timeoutMs: Long = 10_000,
    ) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val present = allNodes().any {
                it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label)
            }
            if (!present) return
            SystemClock.sleep(100)
        }
        error("Expected node to disappear: $label")
    }

    private fun runWidgetTourAction(
        action: () -> Unit,
        verify: (widgetStage: TourStage, advanced: Int, dismissed: Int, currentStep: QuickTourStep?) -> Unit,
    ) {
        val host = launchHost()
        val (state, history) = syntheticDashboardAndHistory()
        var currentStep by mutableStateOf<QuickTourStep?>(QuickTourStep.WIDGET)
        var advanced = 0
        var dismissed = 0
        lateinit var widgetStage: TourStage
        try {
            runner.runOnMainSync {
                host.setContent {
                    DashboardTheme(false) {
                        val stage = remember(currentStep) {
                            currentStep?.let { step ->
                                TourStage(step).also {
                                    if (step == QuickTourStep.WIDGET) {
                                        it.entering = false
                                        widgetStage = it
                                    }
                                }
                            }
                        }
                        val guide: @Composable () -> Unit = {
                            if (stage != null) {
                                QuickTourCard(
                                    step = stage.step,
                                    stage = stage,
                                    onDismiss = {
                                        dismissed++
                                        currentStep = null
                                    },
                                    onContinue = {
                                        advanced++
                                        currentStep = QuickTourStep.CACHE
                                    },
                                )
                            }
                        }
                        CompositionLocalProvider(LocalTour provides stage, LocalSheetGuide provides guide) {
                            Phase12ToolsSection(
                                state = state,
                                semesterHistory = history,
                                busy = false,
                                onExportBackup = { _, _, _ -> },
                                onRestoreBackup = { _, _, _ -> },
                                onExportPdf = { _, _, _, _ -> },
                            )
                        }
                    }
                }
            }

            awaitNode(QuickTourStep.WIDGET.title)
            action()

            val deadline = SystemClock.elapsedRealtime() + 10_000
            while (SystemClock.elapsedRealtime() < deadline && advanced == 0 && dismissed == 0) {
                SystemClock.sleep(50)
            }
            runner.waitForIdleSync()
            verify(widgetStage, advanced, dismissed, currentStep)
        } finally {
            runner.runOnMainSync { host.finish() }
            runner.waitForIdleSync()
        }
    }

    @Test
    fun widgetTourNextAdvancesTourAndClosesSheet() {
        runWidgetTourAction(
            action = {
                awaitNode(context.getString(R.string.quick_tour_next))
                awaitNode(context.getString(R.string.quick_tour_skip))
                click(context.getString(R.string.quick_tour_next))
            },
            verify = { widgetStage, advanced, dismissed, currentStep ->
                assertTrue(widgetStage.leaving)
                assertEquals(1, advanced)
                assertEquals(0, dismissed)
                assertEquals(QuickTourStep.CACHE, currentStep)
                awaitNodeGone(context.getString(R.string.widget_sheet_pin_action))
            },
        )
    }

    @Test
    fun widgetTourSkipDismissesTourAndClosesSheet() {
        runWidgetTourAction(
            action = { click(context.getString(R.string.quick_tour_skip)) },
            verify = { _, advanced, dismissed, currentStep ->
                assertEquals(0, advanced)
                assertEquals(1, dismissed)
                assertEquals(null, currentStep)
                awaitNodeGone(context.getString(R.string.widget_sheet_pin_action))
                awaitNode(context.getString(R.string.profile_widget_row_title))
            },
        )
    }

    @Test
    fun widgetTourBackDismissesTourAndClosesSheet() {
        runWidgetTourAction(
            action = {
                runner.uiAutomation.executeShellCommand("input keyevent 4")
                    .use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
            },
            verify = { _, advanced, dismissed, currentStep ->
                assertEquals(0, advanced)
                assertEquals(1, dismissed)
                assertEquals(null, currentStep)
                awaitNodeGone(context.getString(R.string.widget_sheet_pin_action))
                awaitNode(context.getString(R.string.profile_widget_row_title))
            },
        )
    }

    @Test
    fun widgetSheetDoneClosesSheetOutsideTour() {
        val host = launchHost()
        val (state, history) = syntheticDashboardAndHistory()
        try {
            runner.runOnMainSync {
                host.setContent {
                    DashboardTheme(false) {
                        Phase12ToolsSection(
                            state = state,
                            semesterHistory = history,
                            busy = false,
                            onExportBackup = { _, _, _ -> },
                            onRestoreBackup = { _, _, _ -> },
                            onExportPdf = { _, _, _, _ -> },
                        )
                    }
                }
            }
            val addLabel = context.getString(R.string.widget_sheet_pin_action)
            val timetableTab = context.getString(R.string.widget_sheet_tab_timetable)
            val todoTab = context.getString(R.string.widget_sheet_tab_todo)
            fun awaitTabSelected(label: String, timeoutMs: Long = 10_000) {
                val deadline = SystemClock.elapsedRealtime() + timeoutMs
                while (SystemClock.elapsedRealtime() < deadline) {
                    val node = allNodes().firstOrNull {
                        it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label)
                    }
                    // Compose exposes a selected radio option as checked to Android.
                    if (node != null && generateSequence(node) { it.parent }.any { it.isCheckable && it.isChecked }) return
                    SystemClock.sleep(100)
                }
                error("Expected tab to be selected: $label")
            }
            fun assertDoneLeftAndAddRight(tab: String) {
                runner.waitForIdleSync()
                val doneNode = generateSequence(awaitNode("Done")) { it.parent }.first { it.isClickable }
                val addNode = generateSequence(awaitNode(addLabel)) { it.parent }.first { it.isClickable }
                assertEquals("$tab: Done and Add should share a window", doneNode.windowId, addNode.windowId)
                val doneBounds = Rect().also(doneNode::getBoundsInScreen)
                val addBounds = Rect().also(addNode::getBoundsInScreen)
                val sheetBounds = Rect().also {
                    generateSequence(doneNode) { it.parent }.last().getBoundsInScreen(it)
                }
                val centerX = sheetBounds.centerX()
                assertFalse("$tab: Done bounds should be non-empty", doneBounds.isEmpty)
                assertFalse("$tab: Add bounds should be non-empty", addBounds.isEmpty)
                assertTrue(
                    "$tab: Done ($doneBounds) should be physically left of Add ($addBounds)",
                    doneBounds.right <= addBounds.left,
                )
                assertTrue(
                    "$tab: Done ($doneBounds) should be on the left half of sheet ($sheetBounds)",
                    doneBounds.centerX() < centerX,
                )
                assertTrue(
                    "$tab: Add ($addBounds) should be on the right half of sheet ($sheetBounds)",
                    addBounds.centerX() > centerX,
                )
                assertTrue(
                    "$tab: Done ($doneBounds) and Add ($addBounds) should share the header row",
                    doneBounds.top < addBounds.bottom && addBounds.top < doneBounds.bottom,
                )
            }

            click(context.getString(R.string.profile_widget_row_title))
            awaitNode(addLabel)
            awaitTabSelected(timetableTab)
            assertDoneLeftAndAddRight(timetableTab)

            click(todoTab)
            awaitTabSelected(todoTab)
            assertDoneLeftAndAddRight(todoTab)

            click("Done")
            awaitNodeGone(addLabel)
            awaitNode(context.getString(R.string.profile_widget_row_title))
        } finally {
            runner.runOnMainSync { host.finish() }
            runner.waitForIdleSync()
        }
    }
}
