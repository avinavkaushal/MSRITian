package dev.msritian.ui

import android.view.InputDevice
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.*

private class SearchBounds(var focused: Rect? = null) {
    val keepFocus = mutableMapOf<Any, Rect>()
}

// The parent sees the initial down before a menu can request a non-focusable popup.
internal fun Modifier.keepFieldFocus() = composed {
    val owner = LocalSearchBounds.current ?: return@composed this
    val key = remember { Any() }
    DisposableEffect(owner) { onDispose { owner.keepFocus.remove(key) } }
    onGloballyPositioned { owner.keepFocus[key] = it.boundsInRoot() }
}
private val LocalSearchBounds = compositionLocalOf<SearchBounds?> { null }

internal fun Modifier.searchFocus() = composed {
    val focus = LocalFocusManager.current
    val owner = LocalSearchBounds.current
    // A connected keyboard may be idle while the user types on the IME.
    var hardware by remember { mutableStateOf(false) }
    val shown = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var focused by remember { mutableStateOf(false) }
    var previous by remember { mutableStateOf(false) }
    var rect by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(shown, focused, hardware) {
        if (focused && previous && !shown && !hardware) focus.clearFocus()
        previous = focused && shown
    }
    onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (key.isPrintingKey || key.keyCode == android.view.KeyEvent.KEYCODE_DEL) {
            hardware = key.device?.let {
                !it.isVirtual && it.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
            } == true
        }
        false
    }.onGloballyPositioned {
        rect = it.boundsInRoot()
        if (focused) owner?.focused = rect
    }.onFocusChanged {
        focused = it.hasFocus
        if (!focused) hardware = false
        if (focused) owner?.focused = rect else if (owner?.focused == rect) owner.focused = null
    }
}

@Composable
internal fun SearchFocusArea(content: @Composable (Modifier) -> Unit) {
    val bounds = remember { SearchBounds() }
    val focus = LocalFocusManager.current
    var root by remember { mutableStateOf(Rect.Zero) }
    CompositionLocalProvider(LocalSearchBounds provides bounds) {
        content(Modifier.onGloballyPositioned { root = it.boundsInRoot() }.pointerInput(focus) {
            awaitEachGesture {
                val down = awaitFirstDown(false, PointerEventPass.Initial)
                val field = bounds.focused ?: return@awaitEachGesture
                val point = root.topLeft + down.position
                if (!field.contains(point) && bounds.keepFocus.values.none { it.contains(point) }) focus.clearFocus()
            }
        })
    }
}
