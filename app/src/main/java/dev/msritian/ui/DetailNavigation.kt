package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun DetailBackButton(
    parent: String,
    backDescription: String,
    modifier: Modifier = Modifier,
    cancelling: Boolean = false,
    enabled: Boolean = true,
    onBack: () -> Unit,
) {
    val tint = if (enabled) MsritianTheme.colors.accentText else MsritianTheme.colors.muted
    TertiaryButton(
        onClick = onBack,
        enabled = enabled,
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.semantics {
            contentDescription = if (cancelling) "Cancel" else backDescription
        },
    ) {
        Crossfade(
            targetState = cancelling,
            animationSpec = if (ValueAnimator.areAnimatorsEnabled()) tween(160) else snap(),
            label = "Back button",
        ) { cancel ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!cancel) {
                    BackChevronGlyph(tint, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (cancel) "Cancel" else parent, color = tint)
            }
        }
    }
}

@Composable
internal fun DetailPageHeader(parent: String, title: String, backDescription: String, onBack: () -> Unit) {
    Column {
        DetailBackButton(parent, backDescription, onBack = onBack)
        Title(title)
    }
}
