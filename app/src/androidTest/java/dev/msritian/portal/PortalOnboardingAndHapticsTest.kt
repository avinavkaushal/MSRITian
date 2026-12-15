package dev.msritian.portal

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.FrameLayout
import androidx.activity.compose.setContent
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
            val syntheticAccount = AccountSummary(
                id = "0123456789abcdef0123456789abcdef",
                account = PortalAccount(
                    id = "0123456789abcdef0123456789abcdef",
                    usn = "1MS24ZZ999",
                    dob = LocalDate.of(2004, 3, 5),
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
                                onSubmit = { usn, dob, launchSync ->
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
            awaitLabel(app.getString(R.string.portal_onboarding_credentials_header))
            awaitLabel(app.getString(R.string.onboarding_privacy_title))

            // Invalid click shows errors and produces 1 button tap haptic without submitting.
            clickLabel(app.getString(R.string.onboarding_save_and_sync))
            awaitLabelContaining(app.getString(R.string.onboarding_usn_error))
            awaitLabelContaining(app.getString(R.string.onboarding_dob_error))
            assertEquals(1, haptics.size)
            assertTrue(submissions.isEmpty())

            // Valid submission normalizes USN/DOB, fires 1 haptic, and recomposing to busy emits 0 extra.
            setEditableField(0, " 1ms24zz999 ")
            setEditableField(1, "05/03/2004")
            clickLabel(app.getString(R.string.onboarding_save_and_sync))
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
    fun platformActionHapticsRespectsViewSettingAndManifestHasNoVibratePermission() {
        val packageInfo = app.packageManager.getPackageInfo(
            app.packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
        )
        val requested = packageInfo.requestedPermissions?.toList().orEmpty()
        assertFalse(
            "App must not request VIBRATE permission",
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
