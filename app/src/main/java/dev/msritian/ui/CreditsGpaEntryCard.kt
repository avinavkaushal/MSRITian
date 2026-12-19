package dev.msritian.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.msritian.R

@Composable
internal fun CreditsGpaEntryCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MsritianTheme.colors
    val shape = MsritianTheme.shapes.card
    val rim = Brush.verticalGradient(
        listOf(
            colors.accent.copy(alpha = 0.85f),
            colors.accent.copy(alpha = 0.30f),
            colors.accent.copy(alpha = 0.55f),
        ),
    )

    GroupedCard(
        onClick = onClick,
        modifier = modifier
            .testTag("credits_gpa_entry")
            .semantics { role = Role.Button }
            .shadow(
                elevation = if (colors.isDark) 12.dp else 0.dp,
                shape = shape,
                clip = false,
                ambientColor = colors.accent,
                spotColor = colors.accent,
            ),
        containerColor = colors.accentContainer.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, rim),
        contentPadding = PaddingValues(0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp)
                .drawWithCache {
                    // A static translucent wash and directional highlight approximate frosted glass.
                    val tint = Brush.linearGradient(
                        listOf(colors.accent.copy(alpha = 0.20f), colors.surface.copy(alpha = 0.42f)),
                    )
                    val highlight = Brush.radialGradient(
                        colors = listOf(
                            (if (colors.isDark) colors.accent else Color.White).copy(alpha = 0.30f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.18f, 0f),
                        radius = size.width * 0.75f,
                    )
                    onDrawBehind {
                        drawRect(tint)
                        drawRect(highlight)
                    }
                }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(colors.accent, MsritianTheme.shapes.button),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_graduation_cap),
                    contentDescription = null,
                    tint = colors.onAccent,
                    modifier = Modifier.size(28.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.phase11_card_title),
                    style = MsritianTheme.typography.title2,
                    color = colors.text,
                )
                Text(
                    text = stringResource(R.string.credits_gpa_entry_subtitle),
                    style = MsritianTheme.typography.bodySecondary,
                    color = colors.onAccentContainer,
                )
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(colors.accent.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron),
                    contentDescription = null,
                    tint = colors.onAccentContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
