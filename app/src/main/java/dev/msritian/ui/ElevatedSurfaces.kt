package dev.msritian.ui

import android.animation.ValueAnimator
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import java.util.function.Consumer

/** Install only on the prompt window. The system can turn blur off mid-dialog. */
internal fun Window.observePromptBlur(onChange: (Boolean) -> Unit): () -> Unit {
    setDimAmount(.42f)
    if (Build.VERSION.SDK_INT < 31) return {}
    val manager = windowManager
    val listener = Consumer<Boolean> { enabled ->
        if (enabled) {
            attributes = attributes.apply { blurBehindRadius = 36 }
            addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        } else clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        onChange(enabled)
    }
    manager.addCrossWindowBlurEnabledListener(context.mainExecutor, listener)
    return { manager.removeCrossWindowBlurEnabledListener(listener) }
}

internal val MsritianColors.destructiveDialogText: Color
    get() = if (isDark) Color(0xFFFF6961) else Color(0xFFCD0000)

@Composable
internal fun DialogAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    primary: Boolean = false,
    hapticEnabled: Boolean = primary,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MsritianTheme.colors
    val style = ButtonDefaults.buttonColors(
        containerColor = colors.control,
        contentColor = if (destructive) colors.destructiveDialogText else colors.textPrimary,
    )
    val padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    if (primary) {
        PrimaryButton(onClick, modifier, enabled, CircleShape, style, contentPadding = padding,
            hapticEnabled = hapticEnabled, content = content)
    } else {
        TertiaryButton(onClick, modifier, enabled, CircleShape, style, contentPadding = padding,
            hapticEnabled = hapticEnabled, content = content)
    }
}

/** Measure the actual labels, including font scaling and localized button padding. */
@Composable
internal fun PromptActions(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxWidth()) { children, constraints ->
        val gap = 10.dp.roundToPx()
        val half = (constraints.maxWidth - gap) / 2
        val columns = if (children.size > 1 && children.all { it.maxIntrinsicWidth(Constraints.Infinity) <= half }) 2 else 1
        val width = if (columns == 2) half else constraints.maxWidth
        val rows = children.map { it.measure(Constraints.fixedWidth(width)) }.chunked(columns)
        val heights = rows.map { row -> row.maxOf { it.height } }
        layout(constraints.maxWidth, heights.sum() + gap * (rows.size - 1).coerceAtLeast(0)) {
            var top = 0
            rows.forEachIndexed { index, row ->
                row.forEachIndexed { column, button ->
                    button.placeRelative(column * (width + gap), top + (heights[index] - button.height) / 2)
                }
                top += heights[index] + gap
            }
        }
    }
}

@Composable
internal fun PickerWindow(
    onDismissRequest: () -> Unit,
    properties: DialogProperties,
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest, properties) {
        if (MsritianTheme.colors.isDark) ElevatedTheme(dialog = true, content = content)
        else content()
    }
}

@Composable
internal fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    scrollableList: Boolean = false,
) {
    val width = (LocalConfiguration.current.screenWidthDp - 48).coerceIn(1, 320).dp
    Dialog(onDismissRequest, properties) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        var blur by remember { mutableStateOf(false) }
        DisposableEffect(window) {
            val remove = window.observePromptBlur { blur = it }
            onDispose { remove() }
        }
        val entrance = remember { Animatable(if (ValueAnimator.areAnimatorsEnabled()) 0f else 1f) }
        LaunchedEffect(Unit) { entrance.animateTo(1f, spring(dampingRatio = .82f, stiffness = 460f)) }
        ElevatedTheme(dialog = true) {
            val colors = MsritianTheme.colors
            Surface(
                modifier = Modifier.width(width).graphicsLayer {
                    alpha = entrance.value.coerceIn(0f, 1f)
                    scaleX = .94f + .06f * entrance.value
                    scaleY = scaleX
                },
                shape = RoundedCornerShape(34.dp),
                color = if (colors.isDark) colors.surfaceElevated else colors.surfaceElevated.copy(alpha = if (blur) .87f else .98f),
                border = BorderStroke(.5.dp, Color.White.copy(alpha = if (colors.isDark) .18f else .38f)),
                tonalElevation = 0.dp,
            ) {
                BoxWithConstraints {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 20.dp)) {
                        val scrolling = if (scrollableList) Modifier else Modifier.verticalScroll(rememberScrollState())
                        Column(Modifier.weight(1f, fill = false).then(scrolling).padding(horizontal = 4.dp)) {
                            CompositionLocalProvider(LocalContentColor provides colors.textPrimary) {
                                Box(Modifier.semantics { heading() }) {
                                    ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold), title)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            CompositionLocalProvider(LocalContentColor provides colors.textSecondary) {
                                ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp), text)
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        PromptActions(Modifier.heightIn(max = this@BoxWithConstraints.maxHeight * .55f).verticalScroll(rememberScrollState())) {
                            dismissButton?.invoke()
                            confirmButton()
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    scrimColor: Color = MsritianTheme.colors.scrim,
    dragHandle: @Composable () -> Unit = { BottomSheetDefaults.DragHandle() },
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    sheetGesturesEnabled: Boolean = true,
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.windowInsets },
    content: @Composable ColumnScope.() -> Unit,
) {
    ElevatedTheme {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            modifier = modifier,
            shape = shape,
            containerColor = MsritianTheme.colors.surfaceElevated,
            contentColor = MsritianTheme.colors.textPrimary,
            tonalElevation = 0.dp,
            scrimColor = scrimColor,
            dragHandle = dragHandle,
            properties = properties,
            sheetGesturesEnabled = sheetGesturesEnabled,
            contentWindowInsets = contentWindowInsets,
            content = content,
        )
    }
}
