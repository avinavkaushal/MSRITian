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
import androidx.compose.runtime.*
import androidx.compose.ui.draw.rotate
import androidx.compose.material3.Switch
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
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
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.profile_accent_colour)
    GroupedListCard {
        GroupedRow(label, enabled = enabled, onClick = { open = true }, trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(18.dp).background(selected.swatch, CircleShape)
                    .border(1.dp, swatchEdge(selected.swatch, colors.surface), CircleShape))
                Text(selected.label, style = MsritianTheme.typography.bodySecondary, color = colors.accentText)
                val rotation = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 0f else 180f
                BackChevronGlyph(colors.muted, Modifier.size(14.dp).rotate(rotation))
            }
        })
    }
    if (open) GroupedSheet(label, { open = false }) {
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            AccentColor.entries.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { colour ->
                        val checked = selected == colour
                        Column(Modifier.weight(1f).heightIn(min = 48.dp)
                            .selectable(checked, enabled = enabled, role = Role.RadioButton) {
                                if (!checked) {
                                    haptics.trigger(ActionHapticKind.SECONDARY_CTA)
                                    onSelect(colour)
                                }
                            }.semantics { contentDescription = colour.label }.padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { AccentDot(colour.swatch, checked) }
                            Text(colour.label, style = MsritianTheme.typography.caption,
                                color = if (checked) colors.accentText else colors.text)
                        }
                    }
                }
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
            itemVerticalAlignment = Alignment.CenterVertically) {
            PrimaryButton(onClick = { open = false }) { Text("Done") }
            Switch(true, null, colors = settingsSwitchColors())
            Text("Home", Modifier.background(colors.accentContainer, CircleShape)
                .padding(horizontal = 16.dp, vertical = 10.dp), color = colors.onAccentContainer,
                style = MsritianTheme.typography.captionMedium)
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
