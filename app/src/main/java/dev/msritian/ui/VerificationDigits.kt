package dev.msritian.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.msritian.R

/** One password editor owns IME, paste and accessibility. Slots only draw occupancy. */
@Composable
internal fun VerificationDigits(
    digits: String,
    onDigits: (String) -> Unit,
    enabled: Boolean = true,
    onDone: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val label = stringResource(R.string.onboarding_verification_pin_label)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (enabled) colors.textPrimary else colors.textSecondary
    val type = MsritianTheme.typography
    BasicTextField(
        value = TextFieldValue(digits, selection = TextRange(digits.length)),
        onValueChange = { edit ->
            val next = edit.text.filter { it in '0'..'9' }.take(4)
            if (next != digits) onDigits(next)
        },
        modifier = Modifier.fillMaxWidth().testTag("verification_pin").semantics { contentDescription = label },
        enabled = enabled,
        singleLine = true,
        interactionSource = interaction,
        visualTransformation = PasswordVisualTransformation(),
        cursorBrush = SolidColor(Color.Transparent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        decorationBox = { editor ->
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                val stacked = maxWidth < 284.dp || LocalDensity.current.fontScale > 1.15f
                val slots: @Composable () -> Unit = {
                    Box(Modifier.widthIn(max = 162.dp).height(48.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.matchParentSize().alpha(0f)) { editor() }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            repeat(4) { index ->
                                val active = enabled && focused && digits.length == index
                                val scale by animateFloatAsState(
                                    if (index < digits.length) 1f else 0f,
                                    spring(.72f, 650f), label = "Masked digit",
                                )
                                val shape = RoundedCornerShape(11.dp)
                                Box(
                                    Modifier.weight(1f).height(42.dp)
                                        .background(if (active) colors.focusRing.copy(alpha = .12f) else ink.copy(alpha = .06f), shape)
                                        .border(if (active) 2.dp else 1.dp, if (active) colors.focusRing else ink.copy(alpha = .28f), shape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(Modifier.size(9.dp).graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }.background(ink, CircleShape))
                                }
                            }
                        }
                    }
                }
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(label, color = ink, style = type.captionMedium)
                        slots()
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(label, Modifier.weight(1f), color = ink, style = type.body)
                        slots()
                    }
                }
            }
        },
    )
}
