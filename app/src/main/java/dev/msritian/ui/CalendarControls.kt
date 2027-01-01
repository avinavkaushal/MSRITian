package dev.msritian.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.msritian.R

@Composable
internal fun DayStepButton(
    forward: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MsritianTheme.colors
    TertiaryButton(
        onClick = onClick,
        modifier = modifier.size(48.dp).semantics { contentDescription = label },
        enabled = enabled,
        shape = CircleShape,
        contentPadding = PaddingValues(0.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_chevron),
            contentDescription = null,
            tint = if (enabled) colors.accentText else colors.muted,
            modifier = Modifier.size(16.dp).rotate(if (forward) 0f else 180f),
        )
    }
}

@Composable
internal fun CalendarDateButton(
    day: Int,
    isSelected: Boolean,
    isToday: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    isAdvance: Boolean = false,
    onClick: () -> Unit,
    indicator: @Composable () -> Unit,
) {
    val colors = MsritianTheme.colors
    val border = if (isToday) {
        Modifier.border(1.dp, if (isSelected) colors.onAccent else colors.accent, CircleShape)
    } else Modifier
    Box(
        modifier.height(48.dp)
            .clip(CircleShape)
            .semantics { contentDescription = description }
            .selectable(selected = isSelected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 40.dp).aspectRatio(1f)
                .background(if (isSelected) colors.accent else Color.Transparent, CircleShape)
                .then(border),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val type = MsritianTheme.typography.numericBody
            Text(
                text = day.toString(),
                modifier = Modifier.weight(1f, fill = false).semantics { hideFromAccessibility() },
                style = type.copy(lineHeight = TextUnit.Unspecified),
                autoSize = androidx.compose.runtime.remember(type.fontSize) { CalendarNumberSize(type.fontSize) },
                color = when {
                    isSelected -> colors.onAccent
                    isAdvance -> colors.accentText
                    else -> colors.text
                },
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Box(Modifier.height(6.dp), contentAlignment = Alignment.Center, content = { indicator() })
            Spacer(Modifier.height(3.dp))
        }
    }
}

// Calendar cells usually fit at full size. Avoid a binary search for every day in that case.
private data class CalendarNumberSize(val maximum: TextUnit) : TextAutoSize {
    private val fallback = TextAutoSize.StepBased(8.sp, maximum, 0.5.sp)

    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        // Fit every cell against the same two digits, including on narrow, large-type calendars.
        val sample = AnnotatedString("28")
        val result = performLayout(constraints, sample, maximum)
        val size = if (!result.hasVisualOverflow && !result.isLineEllipsized(0)) maximum
            else with(fallback) { getFontSize(constraints, sample) }
        // Leave the layout cache holding the actual date.
        performLayout(constraints, text, size)
        return size
    }
}
