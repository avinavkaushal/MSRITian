package dev.msritian.ui

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

/**
 * Tactile feedback profiles for shared CTA buttons.
 */
enum class ActionHapticKind {
    PRIMARY_CTA,
    SECONDARY_CTA,
    SYNC_SUCCESS,
    SYNC_ERROR,
}

/**
 * Dispatches a single tactile feedback pulse for an explicit CTA activation.
 */
fun interface ActionHaptics {
    fun trigger(kind: ActionHapticKind)
}

/**
 * Composition local allowing tests to observe CTA haptic triggers without bypassing platform behavior.
 */
val LocalActionHaptics = staticCompositionLocalOf<ActionHaptics?> { null }

internal class HapticPattern(
    val composeFallback: HapticFeedbackType,
    val nativeConstants: IntArray,
)

internal fun hapticPatternFor(
    kind: ActionHapticKind,
    supportsRichHaptics: Boolean,
): HapticPattern = when (kind) {
    ActionHapticKind.SYNC_SUCCESS -> HapticPattern(
        HapticFeedbackType.Confirm, intArrayOf(HapticFeedbackConstants.CONFIRM),
    )
    ActionHapticKind.SYNC_ERROR -> HapticPattern(
        HapticFeedbackType.Reject, intArrayOf(HapticFeedbackConstants.REJECT),
    )
    ActionHapticKind.PRIMARY_CTA -> if (supportsRichHaptics) {
        HapticPattern(
            composeFallback = HapticFeedbackType.Confirm,
            nativeConstants = intArrayOf(
                HapticFeedbackConstants.CONFIRM,
                HapticFeedbackConstants.CONTEXT_CLICK,
                HapticFeedbackConstants.VIRTUAL_KEY,
                HapticFeedbackConstants.KEYBOARD_TAP,
            ),
        )
    } else {
        HapticPattern(
            composeFallback = HapticFeedbackType.KeyboardTap,
            nativeConstants = intArrayOf(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.VIRTUAL_KEY,
            ),
        )
    }

    ActionHapticKind.SECONDARY_CTA -> if (supportsRichHaptics) {
        HapticPattern(
            composeFallback = HapticFeedbackType.ContextClick,
            nativeConstants = intArrayOf(
                HapticFeedbackConstants.CONTEXT_CLICK,
                HapticFeedbackConstants.VIRTUAL_KEY,
                HapticFeedbackConstants.KEYBOARD_TAP,
            ),
        )
    } else {
        HapticPattern(
            composeFallback = HapticFeedbackType.VirtualKey,
            nativeConstants = intArrayOf(
                HapticFeedbackConstants.VIRTUAL_KEY,
                HapticFeedbackConstants.KEYBOARD_TAP,
            ),
        )
    }
}

/**
 * Executes at most one native haptic constant without bypassing view or system touch-feedback settings.
 */
internal fun dispatchNativeHapticChain(
    isAttachedToWindow: Boolean,
    isViewHapticEnabled: Boolean,
    constants: IntArray,
    performNative: (Int) -> Boolean,
    performComposeFallback: () -> Unit,
): Boolean {
    if (!isViewHapticEnabled) return false
    if (!isAttachedToWindow) {
        performComposeFallback()
        return true
    }
    for (constant in constants) {
        if (performNative(constant)) return true
    }
    return false
}

/**
 * Guards CTA activation so disabled controls stay silent and enabled controls emit at most one pulse.
 */
internal inline fun activateWithHaptic(
    enabled: Boolean,
    hapticEnabled: Boolean,
    kind: ActionHapticKind,
    actionHaptics: ActionHaptics,
    onClick: () -> Unit,
) {
    if (!enabled) return
    if (hapticEnabled) {
        actionHaptics.trigger(kind)
    }
    onClick()
}

internal class PlatformActionHaptics(
    private val view: View,
    private val haptic: HapticFeedback,
    private val supportsRichHaptics: Boolean,
) : ActionHaptics {
    override fun trigger(kind: ActionHapticKind) {
        if (kind == ActionHapticKind.SYNC_SUCCESS && supportsRichHaptics &&
            view.isAttachedToWindow && view.isHapticFeedbackEnabled && strongConfirmation()
        ) return
        val pattern = hapticPatternFor(kind, supportsRichHaptics)
        dispatchNativeHapticChain(
            isAttachedToWindow = view.isAttachedToWindow,
            isViewHapticEnabled = view.isHapticFeedbackEnabled,
            constants = pattern.nativeConstants,
            // Never pass FLAG_IGNORE_* flags so system haptic settings remain authoritative.
            performNative = { constant -> view.performHapticFeedback(constant) },
            performComposeFallback = { haptic.performHapticFeedback(pattern.composeFallback) },
        )
    }

    private fun strongConfirmation(): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 33) return false
        val vibrator = view.context.getSystemService(android.os.VibratorManager::class.java)
            ?.defaultVibrator ?: return false
        if (!vibrator.hasVibrator()) return false
        val click = android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
        val thud = android.os.VibrationEffect.Composition.PRIMITIVE_THUD
        if (!vibrator.areAllPrimitivesSupported(click, thud)) return false
        val effect = android.os.VibrationEffect.startComposition()
            .addPrimitive(click, 1f).addPrimitive(thud, 1f, 55).compose()
        val attributes = android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_TOUCH)
        return runCatching { vibrator.vibrate(effect, attributes) }.isSuccess
    }
}

@Composable
internal fun rememberActionHaptics(): ActionHaptics {
    LocalActionHaptics.current?.let { return it }
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val context: Context = LocalContext.current
    val richHaptics = remember(context) { supportsRichHaptics(context) }
    return remember(view, haptic, richHaptics) {
        PlatformActionHaptics(view, haptic, richHaptics)
    }
}
