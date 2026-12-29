package dev.msritian.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.msritian.R

@Composable
internal fun AccentPicker(selected: AccentColor, enabled: Boolean, onSelect: (AccentColor) -> Unit) {
    val colors = MsritianTheme.colors
    val haptics = rememberActionHaptics()
    GroupedCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        // Reserve space for the longest name so switching colours never moves the targets.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stack = maxWidth / LocalDensity.current.fontScale < 248.dp
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
                maxItemsInEachRow = if (stack) 1 else 2,
            ) {
                Text(stringResource(R.string.profile_accent_colour),
                    style = MsritianTheme.typography.headline, color = colors.text)
                Text(selected.label, style = MsritianTheme.typography.bodySecondary, color = colors.accentText)
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val columns = when {
                maxWidth >= 240.dp -> 5
                maxWidth >= 144.dp -> 3
                else -> 2
            }
            val cell = with(LocalDensity.current) {
                (constraints.maxWidth / columns).toDp().coerceIn(48.dp, 64.dp)
            }
            FlowRow(
                Modifier.fillMaxWidth().selectableGroup(),
                maxItemsInEachRow = columns,
                horizontalArrangement = Arrangement.Center,
            ) {
                for (colour in AccentColor.entries) {
                    val checked = selected == colour
                    Box(Modifier.width(cell).height(48.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(48.dp).clip(CircleShape)
                                .selectable(checked, enabled = enabled, role = Role.RadioButton) {
                                    if (!checked) {
                                        haptics.trigger(ActionHapticKind.SECONDARY_CTA)
                                        onSelect(colour)
                                    }
                                }
                                .semantics { contentDescription = colour.label },
                            contentAlignment = Alignment.Center,
                        ) {
                            AccentDot(colour.swatch, checked)
                        }
                    }
                }
            }
        }
    }
}

internal fun swatchEdge(swatch: Color, surface: Color): Color {
    val dot = swatch.luminance() + 0.05f
    val card = surface.luminance() + 0.05f
    if (maxOf(dot, card) >= 3f * minOf(dot, card)) return Color.Transparent
    return lerp(swatch, if (card > dot) Color.Black else Color.White, 0.32f)
}

@Composable
private fun AccentDot(swatch: Color, checked: Boolean) {
    val scale by animateFloatAsState(if (checked) 1f else 0.86f, tween(160), label = "Accent selection")
    val ring = MsritianTheme.colors.accentText
    val edge = swatchEdge(swatch, MsritianTheme.colors.surface)
    if (checked) Box(Modifier.size(42.dp).border(2.dp, ring, CircleShape))
    Box(
        Modifier.size(34.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .background(swatch, CircleShape)
            .then(if (!checked && edge != Color.Transparent) Modifier.border(1.dp, edge, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(
            painterResource(R.drawable.ic_sheet_check), contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = if (swatch.luminance() > 0.179f) Color.Black else Color.White,
        )
    }
}
