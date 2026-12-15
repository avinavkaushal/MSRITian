package dev.msritian.ui

import android.view.HapticFeedbackConstants
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalOnboardingAndHapticsTest {
    @Test
    fun primaryAndSecondaryPatternsAdaptToRichAndClassicHardwareWithoutIgnoreFlags() {
        val primaryRich = hapticPatternFor(ActionHapticKind.PRIMARY_CTA, supportsRichHaptics = true)
        assertEquals(HapticFeedbackType.Confirm, primaryRich.composeFallback)
        assertEquals(
            listOf(
                HapticFeedbackConstants.CONFIRM,
                HapticFeedbackConstants.CONTEXT_CLICK,
                HapticFeedbackConstants.VIRTUAL_KEY,
                HapticFeedbackConstants.KEYBOARD_TAP,
            ),
            primaryRich.nativeConstants.toList(),
        )

        val primaryClassic = hapticPatternFor(ActionHapticKind.PRIMARY_CTA, supportsRichHaptics = false)
        assertEquals(HapticFeedbackType.KeyboardTap, primaryClassic.composeFallback)
        assertEquals(
            listOf(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.VIRTUAL_KEY,
            ),
            primaryClassic.nativeConstants.toList(),
        )

        val secondaryRich = hapticPatternFor(ActionHapticKind.SECONDARY_CTA, supportsRichHaptics = true)
        assertEquals(HapticFeedbackType.ContextClick, secondaryRich.composeFallback)
        assertEquals(
            listOf(
                HapticFeedbackConstants.CONTEXT_CLICK,
                HapticFeedbackConstants.VIRTUAL_KEY,
                HapticFeedbackConstants.KEYBOARD_TAP,
            ),
            secondaryRich.nativeConstants.toList(),
        )

        val secondaryClassic = hapticPatternFor(ActionHapticKind.SECONDARY_CTA, supportsRichHaptics = false)
        assertEquals(HapticFeedbackType.VirtualKey, secondaryClassic.composeFallback)
        assertEquals(
            listOf(
                HapticFeedbackConstants.VIRTUAL_KEY,
                HapticFeedbackConstants.KEYBOARD_TAP,
            ),
            secondaryClassic.nativeConstants.toList(),
        )
    }

    @Test
    fun nativeDispatchEmitsAtMostOnceAndRespectsSystemAndViewSettings() {
        val attempted = mutableListOf<Int>()
        var fallbacks = 0

        // Stops on first accepted constant (strictly one pulse).
        val acceptedSecond = dispatchNativeHapticChain(
            isAttachedToWindow = true,
            isViewHapticEnabled = true,
            constants = intArrayOf(
                HapticFeedbackConstants.CONFIRM,
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.VIRTUAL_KEY,
            ),
            performNative = { constant ->
                attempted += constant
                constant == HapticFeedbackConstants.KEYBOARD_TAP
            },
            performComposeFallback = { fallbacks++ },
        )
        assertTrue(acceptedSecond)
        assertEquals(
            listOf(HapticFeedbackConstants.CONFIRM, HapticFeedbackConstants.KEYBOARD_TAP),
            attempted,
        )
        assertEquals(0, fallbacks)

        // Respects view haptic opt-out completely.
        attempted.clear()
        val blockedByView = dispatchNativeHapticChain(
            isAttachedToWindow = true,
            isViewHapticEnabled = false,
            constants = intArrayOf(HapticFeedbackConstants.KEYBOARD_TAP),
            performNative = {
                attempted += it
                true
            },
            performComposeFallback = { fallbacks++ },
        )
        assertFalse(blockedByView)
        assertTrue(attempted.isEmpty())
        assertEquals(0, fallbacks)

        // Does not bypass system haptic setting when platform rejects all constants.
        attempted.clear()
        val rejectedBySystem = dispatchNativeHapticChain(
            isAttachedToWindow = true,
            isViewHapticEnabled = true,
            constants = intArrayOf(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.VIRTUAL_KEY,
            ),
            performNative = {
                attempted += it
                false
            },
            performComposeFallback = { fallbacks++ },
        )
        assertFalse(rejectedBySystem)
        assertEquals(
            listOf(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.VIRTUAL_KEY),
            attempted,
        )
        assertEquals(0, fallbacks)

        // Unattached view still respects isViewHapticEnabled and otherwise triggers one Compose fallback.
        val unattachedBlocked = dispatchNativeHapticChain(
            isAttachedToWindow = false,
            isViewHapticEnabled = false,
            constants = intArrayOf(HapticFeedbackConstants.KEYBOARD_TAP),
            performNative = {
                attempted += it
                true
            },
            performComposeFallback = { fallbacks++ },
        )
        assertFalse(unattachedBlocked)
        assertEquals(0, fallbacks)

        val unattachedFallback = dispatchNativeHapticChain(
            isAttachedToWindow = false,
            isViewHapticEnabled = true,
            constants = intArrayOf(HapticFeedbackConstants.KEYBOARD_TAP),
            performNative = {
                attempted += it
                true
            },
            performComposeFallback = { fallbacks++ },
        )
        assertTrue(unattachedFallback)
        assertEquals(1, fallbacks)
    }

    @Test
    fun ctaActivationGatePreventsDisabledAndOptOutHaptics() {
        val triggered = mutableListOf<ActionHapticKind>()
        var clicks = 0
        val spy = ActionHaptics { kind -> triggered += kind }

        // Enabled major CTA fires once.
        activateWithHaptic(
            enabled = true,
            hapticEnabled = true,
            kind = ActionHapticKind.PRIMARY_CTA,
            actionHaptics = spy,
        ) { clicks++ }
        assertEquals(listOf(ActionHapticKind.PRIMARY_CTA), triggered)
        assertEquals(1, clicks)

        // Disabled CTA emits zero haptics and does not invoke callback.
        activateWithHaptic(
            enabled = false,
            hapticEnabled = true,
            kind = ActionHapticKind.PRIMARY_CTA,
            actionHaptics = spy,
        ) { clicks++ }
        assertEquals(1, triggered.size)
        assertEquals(1, clicks)

        // Opted-out secondary/cancel CTA runs callback without emitting a haptic.
        activateWithHaptic(
            enabled = true,
            hapticEnabled = false,
            kind = ActionHapticKind.SECONDARY_CTA,
            actionHaptics = spy,
        ) { clicks++ }
        assertEquals(1, triggered.size)
        assertEquals(2, clicks)
    }
}
