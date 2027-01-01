package dev.msritian.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.msritian.R

internal val LocalResourceQuery = compositionLocalOf { "" }

@Composable
internal fun ResourceSearchDock(backdrop: GraphicsLayer, query: String, update: (String) -> Unit, hint: String) {
    val colors = MsritianTheme.colors
    val manager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    fun dismiss() {
        manager.clearFocus()
        keyboard?.hide()
    }
    BackHandler(focused) { dismiss() }
    val expanded = focused || query.isNotEmpty()
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 420f),
        label = "Search expansion",
    )
    val showClose by remember { derivedStateOf { progress > 0f } }
    DockFrame(Modifier.imePadding()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            DockGlass(backdrop, Modifier.fillMaxWidth().layout { child, constraints ->
                val width = (constraints.maxWidth - (64.dp * progress).roundToPx()).coerceAtLeast(0)
                val field = child.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(constraints.maxWidth, field.height) { field.placeRelative(0, 0) }
            }) {
                Row(Modifier.heightIn(min = 56.dp)
                    .drawBehind {
                        drawRoundRect(colors.surface, cornerRadius = CornerRadius(size.minDimension / 2),
                            alpha = .64f * progress)
                    }
                    .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_pdf_search), null, Modifier.size(20.dp), tint = colors.muted)
                    SheetField(query, { update(it.take(120)) }, hint,
                        Modifier.weight(1f).focusRequester(requester).onFocusChanged { focused = it.isFocused })
                    if (query.isNotEmpty()) IconButton(onClick = {
                        update("")
                        requester.requestFocus()
                        keyboard?.show()
                    }) {
                        Icon(painterResource(R.drawable.ic_pdf_close), "Clear search", Modifier.size(18.dp), tint = colors.muted)
                    }
                }
            }
            if (showClose) DockGlass(backdrop, Modifier.size(56.dp).graphicsLayer {
                alpha = progress
                scaleX = .75f + .25f * progress
                scaleY = scaleX
            }) {
                IconButton(onClick = { update(""); dismiss() }, enabled = expanded, modifier = Modifier.fillMaxSize()) {
                    Icon(painterResource(R.drawable.ic_pdf_close), "Close search", Modifier.size(22.dp), tint = colors.accentText)
                }
            }
        }
    }
}
