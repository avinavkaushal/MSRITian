package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shared defaults for MSRITian action buttons.
 */
object MsritianButtonDefaults {
    val MinTouchHeight: Dp = 48.dp
    val MinHeight: Dp = 50.dp
    val MinWidth: Dp = 64.dp
    val ContentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
    val TextButtonContentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 10.dp)

    @Composable
    fun primaryColors(
        containerColor: Color = MsritianTheme.colors.action,
        contentColor: Color = MsritianTheme.colors.onAction,
        disabledContainerColor: Color = if (MsritianTheme.colors.isDark) {
            MsritianTheme.colors.highlight
        } else {
            MsritianTheme.colors.controls
        },
        disabledContentColor: Color = MsritianTheme.colors.muted,
    ): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = containerColor,
        contentColor = contentColor,
        disabledContainerColor = disabledContainerColor,
        disabledContentColor = disabledContentColor,
    )

    @Composable
    fun secondaryColors(
        containerColor: Color = MsritianTheme.colors.surface,
        contentColor: Color = MsritianTheme.colors.text,
        disabledContainerColor: Color = MsritianTheme.colors.controls,
        disabledContentColor: Color = MsritianTheme.colors.muted,
    ): ButtonColors = ButtonDefaults.outlinedButtonColors(
        containerColor = containerColor,
        contentColor = contentColor,
        disabledContainerColor = disabledContainerColor,
        disabledContentColor = disabledContentColor,
    )

    @Composable
    fun secondaryAccentColors(
        containerColor: Color = MsritianTheme.colors.surface,
        contentColor: Color = MsritianTheme.colors.accentText,
        disabledContainerColor: Color = MsritianTheme.colors.controls,
        disabledContentColor: Color = MsritianTheme.colors.muted,
    ): ButtonColors = ButtonDefaults.outlinedButtonColors(
        containerColor = containerColor,
        contentColor = contentColor,
        disabledContainerColor = disabledContainerColor,
        disabledContentColor = disabledContentColor,
    )

    @Composable
    fun tertiaryColors(
        containerColor: Color = Color.Transparent,
        contentColor: Color = MsritianTheme.colors.accentText,
        disabledContainerColor: Color = Color.Transparent,
        disabledContentColor: Color = MsritianTheme.colors.muted,
    ): ButtonColors = ButtonDefaults.textButtonColors(
        containerColor = containerColor,
        contentColor = contentColor,
        disabledContainerColor = disabledContainerColor,
        disabledContentColor = disabledContentColor,
    )

    @Composable
    fun destructiveColors(
        containerColor: Color = MsritianTheme.colors.error,
        contentColor: Color = MsritianTheme.colors.onError,
        disabledContainerColor: Color = if (MsritianTheme.colors.isDark) {
            MsritianTheme.colors.highlight
        } else {
            MsritianTheme.colors.controls
        },
        disabledContentColor: Color = MsritianTheme.colors.muted,
    ): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = containerColor,
        contentColor = contentColor,
        disabledContainerColor = disabledContainerColor,
        disabledContentColor = disabledContentColor,
    )

    @Composable
    fun secondaryDestructiveColors(
        containerColor: Color = MsritianTheme.colors.surface,
        contentColor: Color = MsritianTheme.colors.error,
        disabledContainerColor: Color = MsritianTheme.colors.controls,
        disabledContentColor: Color = MsritianTheme.colors.muted,
    ): ButtonColors = ButtonDefaults.outlinedButtonColors(
        containerColor = containerColor,
        contentColor = contentColor,
        disabledContainerColor = disabledContainerColor,
        disabledContentColor = disabledContentColor,
    )

    @Composable
    fun secondaryBorder(enabled: Boolean): BorderStroke = BorderStroke(
        width = 1.dp,
        color = if (enabled) MsritianTheme.colors.input else MsritianTheme.colors.border,
    )

    @Composable
    fun destructiveBorder(enabled: Boolean): BorderStroke = BorderStroke(
        width = 1.dp,
        color = if (enabled) MsritianTheme.colors.error.copy(alpha = 0.55f) else MsritianTheme.colors.border,
    )
}

/**
 * Shared defaults for MSRITian outlined text inputs with 14.dp corners and semantic control colours.
 */
object MsritianInputDefaults {
    val Shape: Shape = RoundedCornerShape(14.dp)
    val MinHeight: Dp = 52.dp

    @Composable
    fun colors(
        focusedContainerColor: Color = MsritianTheme.colors.control,
        unfocusedContainerColor: Color = MsritianTheme.colors.control,
        disabledContainerColor: Color = MsritianTheme.colors.controls,
        errorContainerColor: Color = MsritianTheme.colors.control,
        focusedTextColor: Color = MsritianTheme.colors.text,
        unfocusedTextColor: Color = MsritianTheme.colors.text,
        disabledTextColor: Color = MsritianTheme.colors.muted,
        errorTextColor: Color = MsritianTheme.colors.text,
        focusedBorderColor: Color = MsritianTheme.colors.accent,
        unfocusedBorderColor: Color = MsritianTheme.colors.input,
        disabledBorderColor: Color = MsritianTheme.colors.border,
        errorBorderColor: Color = MsritianTheme.colors.error,
        focusedLabelColor: Color = MsritianTheme.colors.accentText,
        unfocusedLabelColor: Color = MsritianTheme.colors.muted,
        disabledLabelColor: Color = MsritianTheme.colors.muted,
        errorLabelColor: Color = MsritianTheme.colors.error,
        focusedPlaceholderColor: Color = MsritianTheme.colors.muted.copy(alpha = 0.72f),
        unfocusedPlaceholderColor: Color = MsritianTheme.colors.muted.copy(alpha = 0.72f),
        disabledPlaceholderColor: Color = MsritianTheme.colors.muted.copy(alpha = 0.55f),
        focusedSupportingTextColor: Color = MsritianTheme.colors.muted,
        unfocusedSupportingTextColor: Color = MsritianTheme.colors.muted,
        disabledSupportingTextColor: Color = MsritianTheme.colors.muted,
        errorSupportingTextColor: Color = MsritianTheme.colors.error,
        cursorColor: Color = MsritianTheme.colors.accent,
        errorCursorColor: Color = MsritianTheme.colors.error,
    ): TextFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = focusedTextColor,
        unfocusedTextColor = unfocusedTextColor,
        disabledTextColor = disabledTextColor,
        errorTextColor = errorTextColor,
        focusedContainerColor = focusedContainerColor,
        unfocusedContainerColor = unfocusedContainerColor,
        disabledContainerColor = disabledContainerColor,
        errorContainerColor = errorContainerColor,
        cursorColor = cursorColor,
        errorCursorColor = errorCursorColor,
        selectionColors = TextSelectionColors(
            handleColor = focusedBorderColor,
            backgroundColor = focusedBorderColor.copy(alpha = 0.20f),
        ),
        focusedBorderColor = focusedBorderColor,
        unfocusedBorderColor = unfocusedBorderColor,
        disabledBorderColor = disabledBorderColor,
        errorBorderColor = errorBorderColor,
        focusedLabelColor = focusedLabelColor,
        unfocusedLabelColor = unfocusedLabelColor,
        disabledLabelColor = disabledLabelColor,
        errorLabelColor = errorLabelColor,
        focusedPlaceholderColor = focusedPlaceholderColor,
        unfocusedPlaceholderColor = unfocusedPlaceholderColor,
        disabledPlaceholderColor = disabledPlaceholderColor,
        focusedSupportingTextColor = focusedSupportingTextColor,
        unfocusedSupportingTextColor = unfocusedSupportingTextColor,
        disabledSupportingTextColor = disabledSupportingTextColor,
        errorSupportingTextColor = errorSupportingTextColor,
        focusedLeadingIconColor = focusedBorderColor,
        unfocusedLeadingIconColor = unfocusedLabelColor,
        disabledLeadingIconColor = disabledLabelColor,
        errorLeadingIconColor = errorBorderColor,
        focusedTrailingIconColor = focusedBorderColor,
        unfocusedTrailingIconColor = unfocusedLabelColor,
        disabledTrailingIconColor = disabledLabelColor,
        errorTrailingIconColor = errorBorderColor,
    )
}

/**
 * Semantic tone for [NoticeBanner].
 */
enum class NoticeTone {
    INFO,
    ACCENT,
    WARNING,
    ERROR,
    SUCCESS,
    SEARCH,
}

private fun Modifier.pressFeedbackAndFocus(
    interactionSource: MutableInteractionSource,
    enabled: Boolean,
    shape: Shape,
    focusRingColor: Color,
    pressedScaleTarget: Float = 0.975f,
    insetFocusRing: Boolean = false,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScaleTarget else 1f,
        animationSpec = if (animatorsEnabled) {
            spring(dampingRatio = 0.85f, stiffness = 750f)
        } else {
            snap()
        },
        label = "InteractivePressScale",
    )

    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.drawWithContent {
        drawContent()
        if (focused && enabled) {
            val strokePx = 2.dp.toPx()
            val offsetPx = if (insetFocusRing) -1.dp.toPx() else 2.dp.toPx()
            val haloWidth = (size.width + offsetPx * 2f).coerceAtLeast(1f)
            val haloHeight = (size.height + offsetPx * 2f).coerceAtLeast(1f)
            val outline = shape.createOutline(Size(haloWidth, haloHeight), layoutDirection, this)
            translate(left = -offsetPx, top = -offsetPx) {
                drawOutline(
                    outline = outline,
                    color = focusRingColor,
                    style = Stroke(width = strokePx),
                )
            }
        }
    }
}

/**
 * Primary action button matching Material 3 [Button] common parameters with a 48dp+ target,
 * 14.dp rounded corners, spring press compression, accessible disabled contrast, focus ring,
 * and single tactile feedback on enabled activation (set [hapticEnabled] to false to opt out).
 */
@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = MsritianTheme.shapes.button,
    colors: ButtonColors = MsritianButtonDefaults.primaryColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = MsritianButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    hapticEnabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val resolvedInteraction = interactionSource ?: remember { MutableInteractionSource() }
    val actionHaptics = rememberActionHaptics()
    val currentEnabled by rememberUpdatedState(enabled)
    val currentHapticEnabled by rememberUpdatedState(hapticEnabled)
    val currentOnClick by rememberUpdatedState(onClick)
    Button(
        onClick = {
            activateWithHaptic(
                enabled = currentEnabled,
                hapticEnabled = currentHapticEnabled,
                kind = ActionHapticKind.PRIMARY_CTA,
                actionHaptics = actionHaptics,
                onClick = currentOnClick,
            )
        },
        modifier = modifier
            .defaultMinSize(
                minWidth = MsritianButtonDefaults.MinWidth,
                minHeight = MsritianButtonDefaults.MinHeight,
            )
            .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
            .pressFeedbackAndFocus(
                interactionSource = resolvedInteraction,
                enabled = enabled,
                shape = shape,
                focusRingColor = MsritianTheme.colors.focusRing,
            ),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = resolvedInteraction,
        content = content,
    )
}

/**
 * Secondary outlined button matching Material 3 [OutlinedButton] common parameters with a 48dp+
 * target, 14.dp corners, crisp border states, press feedback, accessible focus ring, and single
 * tactile feedback on enabled activation (set [hapticEnabled] to false for minor or cancel actions).
 */
@Composable
fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = MsritianTheme.shapes.button,
    colors: ButtonColors = MsritianButtonDefaults.secondaryColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = MsritianButtonDefaults.secondaryBorder(enabled),
    contentPadding: PaddingValues = MsritianButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    hapticEnabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val resolvedInteraction = interactionSource ?: remember { MutableInteractionSource() }
    val actionHaptics = rememberActionHaptics()
    val currentEnabled by rememberUpdatedState(enabled)
    val currentHapticEnabled by rememberUpdatedState(hapticEnabled)
    val currentOnClick by rememberUpdatedState(onClick)
    OutlinedButton(
        onClick = {
            activateWithHaptic(
                enabled = currentEnabled,
                hapticEnabled = currentHapticEnabled,
                kind = ActionHapticKind.SECONDARY_CTA,
                actionHaptics = actionHaptics,
                onClick = currentOnClick,
            )
        },
        modifier = modifier
            .defaultMinSize(
                minWidth = MsritianButtonDefaults.MinWidth,
                minHeight = MsritianButtonDefaults.MinHeight,
            )
            .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
            .pressFeedbackAndFocus(
                interactionSource = resolvedInteraction,
                enabled = enabled,
                shape = shape,
                focusRingColor = MsritianTheme.colors.focusRing,
            ),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = resolvedInteraction,
        content = content,
    )
}

/**
 * Low-emphasis text action button matching Material 3 [TextButton] common parameters with a
 * 48dp+ touch target, press feedback, and focus ring. Haptic feedback is off by default.
 */
@Composable
fun TertiaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = MsritianTheme.shapes.button,
    colors: ButtonColors = MsritianButtonDefaults.tertiaryColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = MsritianButtonDefaults.TextButtonContentPadding,
    interactionSource: MutableInteractionSource? = null,
    hapticEnabled: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val resolvedInteraction = interactionSource ?: remember { MutableInteractionSource() }
    val actionHaptics = rememberActionHaptics()
    val currentEnabled by rememberUpdatedState(enabled)
    val currentHapticEnabled by rememberUpdatedState(hapticEnabled)
    val currentOnClick by rememberUpdatedState(onClick)
    TextButton(
        onClick = {
            activateWithHaptic(
                enabled = currentEnabled,
                hapticEnabled = currentHapticEnabled,
                kind = ActionHapticKind.SECONDARY_CTA,
                actionHaptics = actionHaptics,
                onClick = currentOnClick,
            )
        },
        modifier = modifier
            .defaultMinSize(
                minWidth = MsritianButtonDefaults.MinTouchHeight,
                minHeight = MsritianButtonDefaults.MinTouchHeight,
            )
            .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
            .pressFeedbackAndFocus(
                interactionSource = resolvedInteraction,
                enabled = enabled,
                shape = shape,
                focusRingColor = MsritianTheme.colors.focusRing,
            ),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = resolvedInteraction,
        content = content,
    )
}

/**
 * Apple-style grouped card container with 16.dp corners and hairline border.
 */
@Composable
fun GroupedCard(
    modifier: Modifier = Modifier,
    shape: Shape = MsritianTheme.shapes.card,
    containerColor: Color = MsritianTheme.colors.surface,
    contentColor: Color = MsritianTheme.colors.text,
    border: BorderStroke? = MsritianTheme.colors.cardStroke,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(8.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = border,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}

/**
 * Interactive Apple-style grouped card with a 48dp+ target, gentle press scale, and focus ring.
 */
@Composable
fun GroupedCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = MsritianTheme.shapes.card,
    containerColor: Color = MsritianTheme.colors.surface,
    contentColor: Color = MsritianTheme.colors.text,
    border: BorderStroke? = MsritianTheme.colors.cardStroke,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(8.dp),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val resolvedInteraction = interactionSource ?: remember { MutableInteractionSource() }
    Surface(
        onClick = tactileClick(onClick),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
            .pressFeedbackAndFocus(
                interactionSource = resolvedInteraction,
                enabled = enabled,
                shape = shape,
                focusRingColor = MsritianTheme.colors.focusRing,
                pressedScaleTarget = 0.988f,
            ),
        enabled = enabled,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = border,
        interactionSource = resolvedInteraction,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}

/**
 * Inset-grouped list card for stacking [GroupedRow] items separated by [HairlineDivider].
 */
@Composable
fun GroupedListCard(
    modifier: Modifier = Modifier,
    shape: Shape = MsritianTheme.shapes.card,
    containerColor: Color = MsritianTheme.colors.surface,
    contentColor: Color = MsritianTheme.colors.text,
    border: BorderStroke? = MsritianTheme.colors.cardStroke,
    content: @Composable ColumnScope.() -> Unit,
) {
    GroupedCard(
        modifier = modifier,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        border = border,
        contentPadding = PaddingValues(0.dp),
        verticalArrangement = Arrangement.Top,
        content = content,
    )
}

/**
 * Single row inside a [GroupedListCard] with a 48dp+ touch target when clickable.
 */
@Composable
fun GroupedRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    role: Role? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    interactionSource: MutableInteractionSource? = null,
    titleColor: Color = MsritianTheme.colors.text,
) {
    val resolvedInteraction = interactionSource ?: remember { MutableInteractionSource() }
    val rowModifier = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
            .pressFeedbackAndFocus(
                interactionSource = resolvedInteraction,
                enabled = enabled,
                shape = RoundedCornerShape(0.dp),
                focusRingColor = MsritianTheme.colors.focusRing,
                pressedScaleTarget = 0.992f,
                insetFocusRing = true,
            )
            .clickable(
                interactionSource = resolvedInteraction,
                indication = LocalIndication.current,
                enabled = enabled,
                role = role,
                onClick = tactileClick(onClick),
            )
            .padding(contentPadding)
    } else {
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
            .padding(contentPadding)
    }

    val titleInk = if (enabled) titleColor else MsritianTheme.colors.muted
    val subtitleColor = MsritianTheme.colors.muted

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) {
            CompositionLocalProvider(LocalContentColor provides titleInk) {
                leading()
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MsritianTheme.typography.headline,
                color = titleInk,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MsritianTheme.typography.caption,
                    color = subtitleColor,
                )
            }
        }
        if (trailing != null) {
            CompositionLocalProvider(LocalContentColor provides subtitleColor) {
                trailing()
            }
        }
    }
}

/**
 * Crisp 1.dp hairline separator matching the active theme's border token.
 */
@Composable
fun HairlineDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = 0.dp,
    color: Color = MsritianTheme.colors.divider,
) {
    HorizontalDivider(
        modifier = modifier.padding(start = startIndent),
        thickness = 1.dp,
        color = color,
    )
}

/**
 * Accessible section heading with an optional trailing action slot.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MsritianTheme.typography.title,
            color = MsritianTheme.colors.text,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/**
 * Outlined text field styled with restrained 14.dp corners and MSRITian semantic colors.
 */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = MsritianTheme.typography.body,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape = MsritianInputDefaults.Shape,
    colors: TextFieldColors = MsritianInputDefaults.colors(),
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MsritianInputDefaults.MinHeight),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        supportingText = supportingText,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        interactionSource = interactionSource,
        shape = shape,
        colors = colors,
    )
}

internal const val SegmentedSelectionMillis = 230

/**
 * Apple-style segmented pill selector using `controls` track and `selection` active thumb.
 */

@Composable
fun <T> SegmentedControl(
    items: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: Role = Role.Tab,
    trackColor: Color = MsritianTheme.colors.track,
    fitLabels: Boolean = false,
    itemModifier: (T) -> Modifier = { Modifier },
) {
    val colors = MsritianTheme.colors
    val shapes = MsritianTheme.shapes
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    val selectionFeedback = rememberActionHaptics()
    val position by animateFloatAsState(
        targetValue = items.indexOfFirst { it == selected }.toFloat(),
        animationSpec = if (animatorsEnabled) tween(SegmentedSelectionMillis) else snap(),
        label = "Selection position",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .background(trackColor, shapes.segmentedTrack)
            .padding(4.dp)
            .drawWithContent {
                if (items.isNotEmpty() && position >= 0f) {
                    val gap = 4.dp.roundToPx().toFloat()
                    val width = ((size.width + gap) / items.size - gap).coerceAtLeast(0f)
                    val index = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) {
                        items.lastIndex - position
                    } else position
                    val outline = shapes.segmentedThumb.createOutline(
                        size.copy(width = width), layoutDirection, this,
                    )
                    translate(left = index * (width + gap)) {
                        drawOutline(outline, colors.selection)
                        if (colors.isDark) drawOutline(outline, colors.cardBorder, style = Stroke(1.dp.toPx()))
                    }
                }
                drawContent()
            },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { item ->
            val isSelected = item == selected
            val interactionSource = remember(item) { MutableInteractionSource() }
            val contentColor by animateColorAsState(
                targetValue = when {
                    !enabled -> colors.muted
                    isSelected -> colors.text
                    else -> colors.muted
                },
                animationSpec = if (animatorsEnabled) tween(160) else snap(),
                label = "SegmentText",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                    .pressFeedbackAndFocus(
                        interactionSource = interactionSource,
                        enabled = enabled,
                        shape = shapes.segmentedThumb,
                        focusRingColor = colors.focusRing,
                        pressedScaleTarget = 0.98f,
                        insetFocusRing = true,
                    )
                    .clip(shapes.segmentedThumb)
                    .then(itemModifier(item))
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = role,
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = {
                            if (!isSelected) selectionFeedback.trigger(ActionHapticKind.SELECTION)
                            onSelect(item)
                        },
                    )
                    .padding(horizontal = if (fitLabels) 5.dp else 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                val style = MsritianTheme.typography.action.copy(color = contentColor, textAlign = TextAlign.Center)
                if (fitLabels) {
                    BasicText(label(item), style = style, maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = style.fontSize, stepSize = .5.sp))
                } else {
                    Text(label(item), style = style)
                }
            }
        }
    }
}

/**
 * Semantic inline notice / status banner with restrained 14.dp corners and optional live-region announcement.
 */
@Composable
fun NoticeBanner(
    modifier: Modifier = Modifier,
    tone: NoticeTone = NoticeTone.INFO,
    announcePolitely: Boolean = tone == NoticeTone.ERROR || tone == NoticeTone.WARNING,
    shape: Shape = MsritianTheme.shapes.button,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MsritianTheme.colors
    val (container, foreground, stroke) = when (tone) {
        NoticeTone.INFO -> Triple(colors.message, colors.text, colors.cardBorder)
        NoticeTone.ACCENT -> Triple(colors.accentContainer, colors.onAccentContainer, colors.accent.copy(alpha = 0.22f))
        NoticeTone.WARNING -> Triple(colors.warningContainer, colors.onWarningContainer, colors.warning.copy(alpha = 0.35f))
        NoticeTone.ERROR -> Triple(colors.errorContainer, colors.onErrorContainer, colors.error.copy(alpha = 0.35f))
        NoticeTone.SUCCESS -> Triple(colors.successContainer, colors.onSuccessContainer, colors.success.copy(alpha = 0.28f))
        NoticeTone.SEARCH -> Triple(colors.search, colors.onSearch, colors.current.copy(alpha = 0.35f))
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (announcePolitely) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
        shape = shape,
        color = container,
        contentColor = foreground,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, stroke),
    ) {
        ProvideTextStyle(MsritianTheme.typography.bodySecondary) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = content,
            )
        }
    }
}

/**
 * Compact capsule tag badge for secondary labels such as portal-synced items.
 */
@Composable
internal fun TagBadge(
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = MsritianTheme.colors
    Surface(
        modifier = modifier,
        shape = MsritianTheme.shapes.segmentedThumb,
        color = colors.controls,
        contentColor = colors.muted,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = colors.cardStroke,
    ) {
        Text(
            text = label,
            style = MsritianTheme.typography.captionMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

// Keep the same FlowRow wrap point even when the action is absent.
@Composable
internal fun SliderResetAction(visible: Boolean, label: String, modifier: Modifier, onClick: () -> Unit) {
    val padding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
    Box {
        Text(
            label,
            modifier = Modifier.clearAndSetSemantics { }
                .defaultMinSize(minWidth = 58.dp, minHeight = MsritianButtonDefaults.MinTouchHeight)
                .padding(padding),
            style = MaterialTheme.typography.labelLarge,
            color = androidx.compose.ui.graphics.Color.Transparent,
        )
        if (visible) TertiaryButton(onClick = onClick, modifier = modifier, contentPadding = padding) {
            Text(label)
        }
    }
}

@Composable
internal fun accentButtonColors() = androidx.compose.material3.ButtonDefaults.textButtonColors(
    contentColor = MsritianTheme.colors.accentText,
)
