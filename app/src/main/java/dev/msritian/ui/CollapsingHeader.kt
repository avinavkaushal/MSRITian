package dev.msritian.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal fun collapseFraction(distance: Float, range: Float): Float =
    if (range <= 0f) 0f else (distance / range).coerceIn(0f, 1f)

private class HeaderState(val scroll: ScrollState, val top: Float, val range: Float) {
    var titleStart by mutableFloatStateOf(Float.POSITIVE_INFINITY)
    var actionStart by mutableFloatStateOf(Float.POSITIVE_INFINITY)
    var actions by mutableStateOf<(@Composable () -> Unit)?>(null)
    var width by mutableStateOf(0.dp)
    val pinned by derivedStateOf { actions != null && scroll.value >= actionStart }
    val fraction get() = collapseFraction(scroll.value - titleStart, range)
    val compact by derivedStateOf { fraction > 0f }
    val smallTitle by derivedStateOf { fraction >= .5f }
}

private val LocalHeader = staticCompositionLocalOf<HeaderState?> { null }

@Composable
internal fun Modifier.largeHeaderTitle(): Modifier {
    val state = LocalHeader.current ?: return this
    return this.onGloballyPositioned {
        // Account for the optional previous-semester banner above the title.
        state.titleStart = it.positionInRoot().y + state.scroll.value - state.top
    }.graphicsLayer {
        alpha = if (state.smallTitle) 0f else 1f
        scaleX = 1f - .12f * state.fraction
        scaleY = scaleX
    }.then(if (state.smallTitle) Modifier.clearAndSetSemantics {} else Modifier)
}

/** Keep the original touch target and callbacks when the actions move out of the scroll viewport. */
@Composable
internal fun HeaderActions(width: Dp = 48.dp, content: @Composable () -> Unit) {
    val state = LocalHeader.current
    if (state == null) {
        content()
        return
    }
    val latest by rememberUpdatedState(content)
    val slot: @Composable () -> Unit = remember { movableContentOf { latest() } }
    DisposableEffect(state, width) {
        state.actions = slot
        state.width = width
        onDispose {
            state.actions = null
            state.width = 0.dp
            state.actionStart = Float.POSITIVE_INFINITY
        }
    }
    Box(Modifier.size(width, 48.dp).onGloballyPositioned {
        state.actionStart = it.positionInRoot().y + state.scroll.value - state.top
    }, contentAlignment = Alignment.Center) {
        if (!state.pinned) slot()
    }
}

@Composable
internal fun CollapsingPage(
    tab: Tab,
    scroll: ScrollState,
    inset: Dp,
    enabled: Boolean,
    modifier: Modifier,
    verticalArrangement: Arrangement.Vertical,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!enabled) {
        Column(modifier, verticalArrangement, content = content)
        return
    }
    val density = LocalDensity.current
    val state = remember(scroll, density, inset) {
        with(density) { HeaderState(scroll, (inset + 2.dp).toPx(), 42.dp.toPx()) }
    }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalHeader provides state) {
            Column(modifier, verticalArrangement, content = content)
        }
        if (state.compact || state.pinned) {
            Box(Modifier.fillMaxWidth().padding(top = inset)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .height(52.dp)) {
                HeaderBackdrop(state, inset)
                Text(
                    tab.label,
                    modifier = Modifier.align(Alignment.Center)
                        .padding(horizontal = state.width + 24.dp)
                        .graphicsLayer {
                            alpha = if (state.smallTitle) 1f else 0f
                            translationY = (1f - state.fraction) * size.height / 2
                        }
                        .then(if (state.smallTitle) Modifier.semantics { heading() } else Modifier.clearAndSetSemantics {}),
                    style = MsritianTheme.typography.headline,
                    color = MsritianTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.pinned) Box(Modifier.align(Alignment.CenterEnd).padding(end = 20.dp)) {
                    state.actions?.invoke()
                }
            }
        }
    }
}

@Composable
private fun BoxScope.HeaderBackdrop(state: HeaderState, inset: Dp) {
    val surface = MsritianTheme.colors.background
    Box(
        Modifier.matchParentSize()
            .wrapContentHeight(Alignment.Top, unbounded = true)
            .height(inset + 108.dp)
            .graphicsLayer {
                translationY = -inset.toPx()
                alpha = if (state.smallTitle) 1f else state.fraction * .18f
            }
            .drawWithContent {
                drawRect(Brush.verticalGradient(
                    0f to surface,
                    ((inset.toPx() + 49.dp.toPx()) / size.height) to surface,
                    ((inset.toPx() + 56.dp.toPx()) / size.height) to surface.copy(alpha = .93f),
                    ((inset.toPx() + 73.dp.toPx()) / size.height) to surface.copy(alpha = .60f),
                    ((inset.toPx() + 91.dp.toPx()) / size.height) to surface.copy(alpha = .20f),
                    ((inset.toPx() + 102.dp.toPx()) / size.height) to surface.copy(alpha = .04f),
                    1f to surface.copy(alpha = 0f),
                ))
            },
    )
}
