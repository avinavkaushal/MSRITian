package dev.msritian.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.msritian.R

internal const val DarkCardTint = 0.12f
internal const val DarkCardHighlight = 0.14f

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
        containerColor = if (colors.isDark) colors.accentContainer else colors.accentContainer.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, rim),
        contentPadding = PaddingValues(0.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .drawWithCache {
                    val tint = Brush.linearGradient(
                        listOf(colors.accent.copy(alpha = if (colors.isDark) DarkCardTint else 0.20f), colors.surface.copy(alpha = 0.42f)),
                    )
                    val highlight = Brush.radialGradient(
                        colors = listOf(
                            if (colors.isDark) colors.accent.copy(alpha = DarkCardHighlight) else GlassWhite.copy(alpha = 0.30f),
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
                .padding(horizontal = 20.dp, vertical = 22.dp)
                .heightIn(min = 56.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.phase11_card_title),
                    style = MsritianTheme.typography.title2, fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary)
                Text(stringResource(R.string.credits_gpa_entry_subtitle),
                    style = MsritianTheme.typography.bodySecondary, color = colors.onAccentContainer)
            }
            Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(16.dp),
                tint = colors.onAccentContainer)
        }
    }
}
