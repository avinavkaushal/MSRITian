package dev.msritian.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
    DockFrame(Modifier.imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DockGlass(backdrop, Modifier.weight(1f)) {
                Row(Modifier.heightIn(min = 56.dp)
                    .background(colors.surface.copy(alpha = .64f), CircleShape)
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
            if (focused || query.isNotEmpty()) DockGlass(backdrop, Modifier.size(56.dp)) {
                IconButton(onClick = { update(""); dismiss() }, modifier = Modifier.fillMaxSize()) {
                    Icon(painterResource(R.drawable.ic_pdf_close), "Close search", Modifier.size(22.dp), tint = colors.accentText)
                }
            }
        }
    }
}
