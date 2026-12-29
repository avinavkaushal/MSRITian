package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.layout.*
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.draw.rotate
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
                    BackChevronGlyph(tint, Modifier.size(16.dp).rotate(if (LocalLayoutDirection.current == LayoutDirection.Rtl) 180f else 0f))
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (cancel) "Cancel" else parent, color = tint)
            }
        }
    }
}

@Composable
internal fun DetailPageHeader(
    parent: String, title: String, backDescription: String, onBack: () -> Unit,
    subtitle: String? = null, backModifier: Modifier = Modifier, enabled: Boolean = true,
    titleModifier: Modifier = Modifier,
    action: @Composable RowScope.() -> Unit = {},
) {
    Column(Modifier.fillMaxWidth()) {
        DetailBackButton(parent, backDescription, backModifier, enabled = enabled, onBack = onBack)
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).then(titleModifier)) { Title(title) }
            action()
        }
        if (subtitle != null) Text(subtitle, style = MsritianTheme.typography.caption,
            color = MsritianTheme.colors.textSecondary)
    }
}
