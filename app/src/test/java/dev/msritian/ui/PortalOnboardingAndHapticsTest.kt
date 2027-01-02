package dev.msritian.ui

import android.view.HapticFeedbackConstants
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalOnboardingAndHapticsTest {
    @Test
    fun automaticVerificationRequiresAllFourDigits() {
        fun ready(method: String?, count: Int, busy: Boolean = false) = canSubmitPortalForm(
            OnboardingMode.FRESH_INSTALL, busy, "DEMO01", "0".repeat(8), method, "0".repeat(count),
        )
        assertTrue(ready(null, 0))
        for (method in listOf("father", "mother", "abc")) {
            for (count in 0..3) assertFalse(ready(method, count))
            assertTrue(ready(method, 4))
            assertFalse(ready(method, 4, busy = true))
        }
    }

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

    @Test
    fun dobVisualTransformationFormatsDigitsAndMapsOffsetsSafely() {
        val vt = DobVisualTransformation()

        assertEquals("", vt.filter(AnnotatedString("")).text.text)
        assertEquals("0", vt.filter(AnnotatedString("0")).text.text)
        assertEquals("01/", vt.filter(AnnotatedString("01")).text.text)
        assertEquals("01/0", vt.filter(AnnotatedString("010")).text.text)
        assertEquals("01/01/", vt.filter(AnnotatedString("0101")).text.text)
        assertEquals("01/01/2", vt.filter(AnnotatedString("01012")).text.text)
        assertEquals("01/01/2000", vt.filter(AnnotatedString("01012000")).text.text)

        val full = vt.filter(AnnotatedString("01012000"))
        assertEquals(0, full.offsetMapping.originalToTransformed(0))
        assertEquals(1, full.offsetMapping.originalToTransformed(1))
        assertEquals(3, full.offsetMapping.originalToTransformed(2))
        assertEquals(4, full.offsetMapping.originalToTransformed(3))
        assertEquals(6, full.offsetMapping.originalToTransformed(4))
        assertEquals(10, full.offsetMapping.originalToTransformed(8))

        for (len in 0..8) {
            val sample = "01012000".take(len)
            val transformed = vt.filter(AnnotatedString(sample))
            for (orig in 0..sample.length) {
                val mapped = transformed.offsetMapping.originalToTransformed(orig)
                assertTrue(mapped in 0..transformed.text.length)
                assertEquals(orig, transformed.offsetMapping.transformedToOriginal(mapped))
            }
            for (t in 0..transformed.text.length) {
                val back = transformed.offsetMapping.transformedToOriginal(t)
                assertTrue(back in 0..sample.length)
            }
        }
    }

    @Test
    fun usnAndDobInputFiltersNormalizeAndBoundInputs() {
        assertEquals("1MS24ZZ000", filterUsnInput(" 1ms-24zz_000! "))
        assertEquals("1MS24ZZ0001234567890", filterUsnInput("1ms24zz0001234567890123"))
        assertEquals("01012000", filterDobDigits("01/01/2000"))
        assertEquals("01012000", filterDobDigits("0101200099"))
        assertEquals("01/01/2000", formatDobDigits("01012000"))
    }
}
