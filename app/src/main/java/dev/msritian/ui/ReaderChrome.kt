package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.msritian.R

private val ReaderBubbleHeight = 48.dp

@Composable
internal fun ReaderToolbar(
    backdrop: GraphicsLayer,
    title: String,
    dimmed: Boolean,
    menu: Boolean,
    onMenu: (Boolean) -> Unit,
    close: () -> Unit,
    navigation: () -> Unit,
    fit: () -> Unit,
    jump: () -> Unit,
    dim: () -> Unit,
    info: () -> Unit,
    openWith: () -> Unit,
) {
    val dismiss = { onMenu(false) }
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        Row(Modifier.align(Alignment.CenterStart), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ReaderPill(backdrop) { ReaderIcon(R.drawable.ic_pdf_back, "Back", action = close) }
            ReaderPill(backdrop) { ReaderIcon(R.drawable.ic_pdf_pages, "Page navigation", action = navigation) }
        }
        Box(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 104.dp),
            contentAlignment = Alignment.Center) {
            ReaderPill(backdrop) {
                Text(title, Modifier.padding(horizontal = 12.dp).semantics { heading() },
                    style = MsritianTheme.typography.headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.align(Alignment.CenterEnd)) {
            ReaderPill(backdrop) { ReaderIcon(R.drawable.ic_pdf_more, "PDF actions") { onMenu(true) } }
            ReaderActionsMenu(menu, dismiss) {
                ReaderMenuRow("Fit page", R.drawable.ic_pdf_fit) { dismiss(); fit() }
                ReaderMenuDivider()
                ReaderMenuRow("Go to page", R.drawable.ic_pdf_pages) { dismiss(); jump() }
                ReaderMenuDivider()
                ReaderMenuRow("Dim pages", if (dimmed) R.drawable.ic_sheet_check else R.drawable.ic_pdf_dim,
                    checked = dimmed) { dismiss(); dim() }
                ReaderMenuDivider()
                ReaderMenuRow("Document info", R.drawable.ic_pdf_info) { dismiss(); info() }
                ReaderMenuDivider()
                ReaderMenuRow("Open with", R.drawable.ic_pdf_external) { dismiss(); openWith() }
            }
        }
    }
}

@Composable
private fun ReaderActionsMenu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    val gap = with(density) { 6.dp.roundToPx() }
    val position = remember(gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
            ): IntOffset {
                val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
                val y = anchorBounds.bottom + gap
                return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
                    y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
            }
        }
    }
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = expanded
    if (!expanded && !visible.currentState) return
    val motion = ValueAnimator.areAnimatorsEnabled()
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    val origin = TransformOrigin(if (rtl) 0f else 1f, 0f)
    Popup(position, onDismissRequest = dismiss, properties = PopupProperties(focusable = true)) {
        AnimatedVisibility(visible,
            enter = if (motion) fadeIn() + scaleIn(spring(.73f, Spring.StiffnessMediumLow), .88f, origin) else EnterTransition.None,
            exit = if (motion) fadeOut() + scaleOut(targetScale = .93f, transformOrigin = origin) else ExitTransition.None) {
            Surface(Modifier.width(230.dp), color = GlassWhite.copy(alpha = .94f), contentColor = GlassBlack,
                shape = RoundedCornerShape(14.dp), shadowElevation = 8.dp,
                border = BorderStroke(.5.dp, GlassBlack.copy(alpha = .12f))) {
                Column(content = content)
            }
        }
    }
}

@Composable
private fun ReaderMenuDivider() = HorizontalDivider(color = GlassBlack.copy(alpha = .12f))

@Composable
private fun ReaderMenuRow(label: String, @DrawableRes icon: Int, checked: Boolean? = null, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp)
        .clickable(role = Role.Button, onClick = action)
        .semantics { if (checked != null) stateDescription = if (checked) "On" else "Off" }
        .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Icon(painterResource(icon), null, Modifier.size(18.dp),
            tint = if (checked == true) MsritianTheme.colors.accentText else GlassBlack)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderControls(
    backdrop: GraphicsLayer,
    page: Int,
    count: Int,
    bookmarked: Boolean,
    favourite: Boolean,
    pages: () -> Unit,
    bookmark: () -> Unit,
    toggleFavourite: () -> Unit,
    exports: PdfExportActions,
    search: () -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ReaderPill(backdrop) {
            TextButton(onClick = pages, modifier = Modifier.heightIn(min = ReaderBubbleHeight),
                colors = ButtonDefaults.textButtonColors(contentColor = GlassBlack),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                Text("Page $page / $count", style = MsritianTheme.typography.bodySecondary)
            }
            ReaderIcon(
                if (bookmarked) R.drawable.ic_pdf_bookmark_filled else R.drawable.ic_resource_bookmark,
                if (bookmarked) "Remove bookmark on page $page" else "Bookmark page $page", tint = if (bookmarked) MsritianTheme.colors.accentText else GlassBlack,
                action = bookmark,
            )
        }
        ReaderPill(backdrop) {
            ReaderIcon(if (favourite) R.drawable.ic_resource_star_filled else R.drawable.ic_resource_star,
                if (favourite) "Remove from Favourites" else "Add to Favourites",
                tint = if (favourite) MsritianTheme.colors.accentText else GlassBlack, action = toggleFavourite)
            ReaderIcon(R.drawable.ic_pdf_download, "Save to phone", action = exports.save)
            ReaderIcon(R.drawable.ic_pdf_share, "Share PDF", action = exports.share)
            ReaderIcon(R.drawable.ic_pdf_search, "Search PDF", action = search)
        }
    }
}

@Composable
internal fun ReaderSearchCapsule(
    backdrop: GraphicsLayer,
    query: String,
    update: (String) -> Unit,
    matchCount: String,
    matchDescription: String,
    hasMatches: Boolean,
    previous: () -> Unit,
    next: () -> Unit,
    dismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) { focus.requestFocus() }
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        ReaderPill(backdrop) {
            Icon(painterResource(R.drawable.ic_pdf_search), null, Modifier.padding(start = 12.dp, end = 8.dp).size(19.dp))
            BasicTextField(query, update, Modifier.weight(1f).focusRequester(focus)
                .semantics { contentDescription = "Find words in this PDF" },
                singleLine = true, textStyle = MsritianTheme.typography.body.copy(color = GlassBlack),
                cursorBrush = SolidColor(MsritianTheme.colors.accentText), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                decorationBox = { field ->
                    Box {
                        if (query.isEmpty()) Text("Find in PDF", color = msritianLightColors().textSecondary,
                            style = MsritianTheme.typography.body, maxLines = 1)
                        field()
                    }
                })
            if (matchCount.isNotEmpty()) Text(matchCount, Modifier.padding(start = 4.dp)
                .semantics { contentDescription = matchDescription }, style = MsritianTheme.typography.bodySecondary)
            ReaderSearchStep("Previous match", -90f, hasMatches, previous)
            ReaderSearchStep("Next match", 90f, hasMatches, next)
            ReaderIcon(R.drawable.ic_pdf_close, "Close search", action = dismiss)
        }
    }
}

@Composable
private fun ReaderSearchStep(label: String, rotation: Float, enabled: Boolean, action: () -> Unit) {
    IconButton(action, modifier = Modifier.size(40.dp, 48.dp), enabled = enabled) {
        Icon(painterResource(R.drawable.ic_chevron), label, Modifier.size(14.dp).rotate(rotation),
            tint = if (enabled) GlassBlack else GlassBlack.copy(alpha = .4f))
    }
}

@Composable
private fun ReaderPill(backdrop: GraphicsLayer, content: @Composable RowScope.() -> Unit) {
    Surface(color = Color.Transparent, contentColor = GlassBlack, shape = CircleShape,
        border = BorderStroke(1.dp, GlassWhite.copy(alpha = .8f)), shadowElevation = 4.dp) {
        Box {
            NavigationGlass(backdrop, dark = false)
            Box(Modifier.matchParentSize().background(GlassWhite.copy(alpha = .72f)))
            Row(Modifier.height(ReaderBubbleHeight), verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}
