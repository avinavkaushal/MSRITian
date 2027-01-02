package dev.msritian.ui

import androidx.activity.compose.BackHandler
import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.msritian.data.Course
import androidx.compose.ui.window.SecureFlagPolicy
import dev.msritian.R
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupedSheet(
    title: String,
    dismiss: () -> Unit,
    closeLabel: String = "Done",
    closeEnabled: Boolean = true,
    closeTag: String? = null,
    action: String? = null,
    actionEnabled: Boolean = true,
    actionTag: String? = null,
    titleTag: String? = null,
    onAction: () -> Unit = {},
    secure: Boolean = false,
    tour: QuickTourStep? = null,
    page: SheetPage? = null,
    fullHeight: Boolean = false,
    trailingDismiss: Boolean = closeLabel == "Done" && action == null,
    doneOnLeft: Boolean = false,
    hideBeforeAction: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MsritianTheme.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val stage = LocalTour.current?.takeIf { it.step == tour }
    val guide = LocalSheetGuide.current
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = sheet,
        sheetGesturesEnabled = closeEnabled && page == null,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = if (colors.isDark) colors.surface else colors.background,
        contentColor = colors.textPrimary,
        tonalElevation = 0.dp,
        scrimColor = colors.scrim,
        properties = ModalBottomSheetProperties(
            securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
        ),
        dragHandle = if (page == null) {
            {
                Box(Modifier.padding(top = 6.dp).size(36.dp, 5.dp)
                    .background(colors.textSecondary.copy(alpha = .38f), RoundedCornerShape(3.dp)))
            }
        } else null,
    ) {
        val back = page?.onBack ?: dismiss
        val scope = rememberCoroutineScope()
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        BackHandler(enabled = page != null) { back() }
        SearchFocusArea { dismissFocus ->
        Column(dismissFocus.fillMaxWidth().then(if (fullHeight) Modifier.fillMaxHeight() else Modifier)
            .navigationBarsPadding().imePadding()) {
            // Reserve the wider action on both sides so long labels never shift the title.
            Layout(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                content = {
                    val close: @Composable () -> Unit = {
                        TextButton(colors = dev.msritian.ui.accentButtonColors(),
                            onClick = back,
                            enabled = closeEnabled,
                            modifier = closeTag?.let { Modifier.testTag(it) } ?: Modifier,
                        ) { Text(closeLabel, style = MsritianTheme.typography.headline) }
                    }
                    Box {
                        if (page != null) {
                            TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = back) { Text("‹ Back") }
                        } else if (!trailingDismiss) {
                            close()
                        }
                    }
                    Box {
                        if (page == null) {
                            if (action != null) TextButton(colors = dev.msritian.ui.accentButtonColors(),
                                onClick = tactileClick {
                                    if (hideBeforeAction) {
                                        focus.clearFocus()
                                        keyboard?.hide()
                                        scope.launch {
                                            sheet.hide()
                                            onAction()
                                        }
                                    } else onAction()
                                },
                                enabled = actionEnabled,
                                modifier = actionTag?.let { Modifier.testTag(it) } ?: Modifier,
                            ) { Text(action, style = MsritianTheme.typography.headline) }
                            else if (trailingDismiss) close()
                        }
                    }
                    Text(page?.title ?: title, style = MsritianTheme.typography.headline, textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() }.then(titleTag?.let { Modifier.testTag(it) } ?: Modifier))
                },
            ) { children, constraints ->
                val w = constraints.maxWidth
                val side = constraints.copy(minWidth = 0, maxWidth = w / 3, minHeight = 0)
                val left = children[0].measure(side)
                val right = children[1].measure(side)
                val available = w - 2 * maxOf(left.width, right.width)
                val stacked = available < 136.dp.roundToPx()
                val label = children[2].measure(side.copy(maxWidth = if (stacked) w else available))
                val row = maxOf(left.height, right.height, if (stacked) 0 else label.height)
                layout(w, row + if (stacked) label.height else 0) {
                    // Some sheets reserve the physical right edge for their primary action.
                    if (page == null && closeLabel == "Done") {
                        val done = if (trailingDismiss) right else left
                        val other = if (trailingDismiss) left else right
                        done.place(if (doneOnLeft) 0 else w - done.width, (row - done.height) / 2)
                        other.place(if (doneOnLeft) w - other.width else 0, (row - other.height) / 2)
                    } else {
                        left.placeRelative(0, (row - left.height) / 2)
                        right.placeRelative(w - right.width, (row - right.height) / 2)
                    }
                    label.placeRelative((w - label.width) / 2, if (stacked) row else (row - label.height) / 2)
                }
            }
            val pageKey = page?.title
            val retainer = remember { SheetPageRetainer<SheetPage> { it.title } }
            retainer.update(page)
            var previousPageKey by remember { mutableStateOf(pageKey) }
            LaunchedEffect(pageKey) {
                if (previousPageKey != null && previousPageKey != pageKey) {
                    focus.clearFocus()
                    keyboard?.hide()
                }
                previousPageKey = pageKey
            }
            val formScroll = rememberScrollState()
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val sheetTransition = updateTransition(targetState = pageKey, label = "sheetPage")
            LaunchedEffect(pageKey, sheetTransition.currentState, sheetTransition.targetState, sheetTransition.isRunning) {
                if (sheetTransition.currentState == pageKey && sheetTransition.targetState == pageKey && !sheetTransition.isRunning) {
                    retainer.prune(pageKey)
                }
            }
            sheetTransition.AnimatedContent(
                transitionSpec = {
                    val forward = sheetSlideDirection(targetIsPage = targetState != null, rtl = rtl)
                    slideInHorizontally { it * forward } togetherWith slideOutHorizontally { -it * forward }
                },
            ) { slotKey ->
                val active = slotKey == pageKey
                val displayed = if (slotKey == null) null else retainer.resolve(slotKey, page)
                val body = if (slotKey == null) content else displayed?.content
                if (body != null) {
                    val scroll = if (slotKey == null) formScroll else rememberScrollState()
                    val viewport = if (slotKey == null || displayed?.scrollContent != false) {
                        Modifier.verticalScroll(scroll)
                    } else Modifier.fillMaxHeight()
                    val interaction = if (active) Modifier else Modifier
                        .clearAndSetSemantics { }
                        .onPreviewKeyEvent { true }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    Column(
                        Modifier.fillMaxWidth().then(interaction).then(viewport).padding(16.dp, 10.dp, 16.dp, 18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        content = body,
                    )
                }
            }
        }
        if (stage != null) {
            LaunchedEffect(stage, sheet) {
                snapshotFlow { sheet.currentValue == SheetValue.Expanded && stage.bounds != null }.first { it }
                withFrameNanos { }
                stage.hideSheet = { sheet.hide() }
                stage.settled = true
            }
            guide()
        }
        }
    }
}

internal class SheetPage(
    val title: String,
    val onBack: () -> Unit,
    val scrollContent: Boolean = true,
    val content: @Composable ColumnScope.() -> Unit,
)

internal fun sheetSlideDirection(targetIsPage: Boolean, rtl: Boolean): Int =
    if (targetIsPage != rtl) 1 else -1

/** Retain outgoing nested sheet pages through exit transitions while preferring live instances. */
internal class SheetPageRetainer<T>(private val key: (T) -> String) {
    private val retained = mutableMapOf<String, T>()

    fun update(page: T?) {
        if (page != null) retained[key(page)] = page
    }

    fun resolve(pageKey: String?, current: T?): T? {
        if (pageKey == null) return null
        return current?.takeIf { key(it) == pageKey } ?: retained[pageKey]
    }

    fun prune(keepKey: String?) {
        retained.keys.removeAll { it != keepKey }
    }
}

@Composable
internal fun CourseSheetOptions(
    courses: List<Course>,
    selectedId: String?,
    allowNone: Boolean,
    optionTagPrefix: String? = null,
    onSelect: (Course?) -> Unit,
) {
    SheetGroup {
        if (allowNone) SheetChoiceRow("None", checked = selectedId == null, onClick = { onSelect(null) })
        courses.forEachIndexed { index, course ->
            if (index > 0 || allowNone) SheetDivider()
            SheetChoiceRow(course.name, course.code, checked = course.id == selectedId,
                modifier = optionTagPrefix?.let { Modifier.testTag(it + course.code) } ?: Modifier, onClick = { onSelect(course) })
        }
    }
}

@Composable
internal fun SheetChoiceRow(
    label: String,
    subtitle: String? = null,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    SheetRow(label, modifier.selectable(checked, role = Role.RadioButton, onClick = tactileClick(onClick)),
        subtitle = subtitle, minHeight = 56.dp, maxLines = 2,
        trailing = { Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            if (checked) SheetCheck()
        } })
}

@Composable
internal fun SheetGroup(
    modifier: Modifier = Modifier,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MsritianTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceElevated), content = content)
        if (footer != null) Text(footer, Modifier.padding(horizontal = 12.dp),
            style = MsritianTheme.typography.caption, color = colors.textSecondary)
    }
}

@Composable
internal fun SheetDivider() {
    HorizontalDivider(Modifier.padding(start = 16.dp), thickness = .5.dp, color = MsritianTheme.colors.divider)
}

@Composable
internal fun SheetRow(
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    enabled: Boolean = true,
    action: Boolean = false,
    destructive: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    subtitle: String? = null,
    minHeight: androidx.compose.ui.unit.Dp = 50.dp,
    maxLines: Int = Int.MAX_VALUE,
) {
    val colors = MsritianTheme.colors
    val ink = when {
        !enabled -> colors.textSecondary
        destructive -> colors.error
        action -> colors.accentText
        else -> colors.textPrimary
    }
    Row(
        modifier.fillMaxWidth().heightIn(min = minHeight)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = tactileClick(onClick)) else Modifier)
            .padding(horizontal = 16.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = ink, style = MaterialTheme.typography.bodyLarge, maxLines = maxLines,
                overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = colors.textSecondary,
                style = MsritianTheme.typography.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (value != null) Text(value, Modifier.weight(1.7f), textAlign = TextAlign.End,
            color = colors.textSecondary, style = MaterialTheme.typography.bodyLarge,
            maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        if (trailing != null) trailing()
        else if (onClick != null && !destructive) Icon(painterResource(R.drawable.ic_chevron), null,
            Modifier.size(14.dp), tint = colors.textSecondary)
    }
}

@Composable
internal fun SheetMenu(
    label: String, value: String, enabled: Boolean, options: List<String>, selected: Int,
    keepIme: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var preserveImeFocus by remember { mutableStateOf(false) }
    val ime = WindowInsets.ime
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box {
        SheetRow(label, modifier = if (keepIme) Modifier.keepFieldFocus() else Modifier,
            value = value, enabled = enabled, onClick = {
                preserveImeFocus = keepIme && ime.getBottom(density) > 0
                open = true
            })
        if (keepIme || open) CompactMenu(options, selected, { open = false }, inset = 40.dp,
            preserveImeFocus = preserveImeFocus, animated = keepIme, visible = open) {
            open = false
            onSelect(it)
        }
    }
}

@Composable
internal fun CompactMenu(
    options: List<String>,
    selected: Int,
    dismiss: () -> Unit,
    inset: androidx.compose.ui.unit.Dp = 0.dp,
    alignStart: Boolean = false,
    menuColor: androidx.compose.ui.graphics.Color = MsritianTheme.colors.surfaceElevated,
    preserveImeFocus: Boolean = false,
    animated: Boolean = false,
    visible: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    val colors = MsritianTheme.colors
    val position = with(androidx.compose.ui.platform.LocalDensity.current) {
        val edge = inset.roundToPx()
        val margin = 8.dp.roundToPx()
        val gap = if (alignStart) 4.dp.roundToPx() else 0
        remember(edge, margin, alignStart, gap) {
            object : PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
                    popupContentSize: IntSize,
                ): IntOffset {
                    val x = when {
                        alignStart && layoutDirection == LayoutDirection.Ltr -> anchorBounds.left
                        alignStart -> anchorBounds.right - popupContentSize.width
                        layoutDirection == LayoutDirection.Ltr -> anchorBounds.right - edge - popupContentSize.width
                        else -> anchorBounds.left + edge
                    }
                    val maxY = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)
                    val below = anchorBounds.bottom + gap
                    val above = anchorBounds.top - popupContentSize.height - gap
                    val y = if (below <= maxY || above < margin) below else above
                    return IntOffset(
                        x.coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)),
                        y.coerceIn(margin, maxY),
                    )
                }
            }
        }
    }
    val open = remember { MutableTransitionState(!animated).apply { targetState = visible } }
    open.targetState = visible
    val animate = animated && ValueAnimator.areAnimatorsEnabled()
    if (preserveImeFocus) BackHandler(enabled = visible, onBack = dismiss)
    if (visible || open.currentState) Popup(
        position,
        onDismissRequest = dismiss,
        properties = PopupProperties(focusable = !preserveImeFocus, dismissOnBackPress = !preserveImeFocus),
    ) {
        val origin = TransformOrigin(if (alignStart) 0f else 1f, 0f)
        AnimatedVisibility(
            visibleState = open,
            enter = if (animate) fadeIn(tween(120)) + scaleIn(tween(150), .96f, origin)
                else androidx.compose.animation.EnterTransition.None,
            exit = if (animate) fadeOut(tween(90)) + scaleOut(tween(100), .96f, origin)
                else androidx.compose.animation.ExitTransition.None,
        ) {
            Surface(modifier = Modifier.width(220.dp), shape = RoundedCornerShape(14.dp),
                color = menuColor, shadowElevation = 8.dp,
                border = androidx.compose.foundation.BorderStroke(.5.dp, if (alignStart) colors.border else colors.divider),
            ) {
                Column(Modifier.heightIn(max = 352.dp).verticalScroll(rememberScrollState())) {
                    options.forEachIndexed { index, name ->
                        if (index > 0) SheetDivider()
                        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            .selectable(index == selected, enabled = visible, role = Role.RadioButton, onClick = tactileClick { onSelect(index) })
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                                color = colors.textPrimary)
                            if (index == selected) SheetCheck()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetCheck() {
    Icon(painterResource(R.drawable.ic_sheet_check), null,
        Modifier.size(18.dp), tint = MsritianTheme.colors.accentText)
}

@Composable
internal fun SheetField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = MsritianTheme.colors
    BasicTextField(
        value = value, onValueChange = onValueChange, enabled = enabled, singleLine = true,
        modifier = modifier.searchFocus().fillMaxWidth().heightIn(min = 50.dp).semantics { contentDescription = label },
        keyboardOptions = keyboardOptions, visualTransformation = visualTransformation,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        decorationBox = { field ->
            Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(label, color = colors.textSecondary, style = MaterialTheme.typography.bodyLarge)
                field()
            }
        },
    )
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClassTimeSheet(initial: Int, start: Boolean, dismiss: () -> Unit, onSelect: (Int) -> Unit) {
    val title = androidx.compose.ui.res.stringResource(if (start) R.string.timetable_start_label else R.string.timetable_end_label)
    DashboardTimeSheet(initial, title, dismiss, allowEndOfDay = !start, onSelect = onSelect)
}
