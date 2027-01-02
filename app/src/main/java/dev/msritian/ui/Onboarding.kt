package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.Shape
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.msritian.R
import dev.msritian.portal.SecondaryVerification
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

internal enum class OnboardingMode {
    FRESH_INSTALL,
    SETUP,
}

internal fun canSubmitPortalForm(
    mode: OnboardingMode,
    busy: Boolean,
    usn: String,
    dobDigits: String,
    method: String?,
    digits: String,
): Boolean = !busy && (method == null || digits.length == 4) &&
    (mode == OnboardingMode.SETUP || (usn.isNotBlank() && dobDigits.length == 8))

internal fun filterUsnInput(raw: String): String =
    raw.uppercase(Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }.take(20)

internal fun filterDobDigits(raw: String): String =
    raw.filter { it in '0'..'9' }.take(8)

internal fun formatDobDigits(digits: String): String =
    if (digits.length == 8) {
        "${digits.substring(0, 2)}/${digits.substring(2, 4)}/${digits.substring(4, 8)}"
    } else {
        digits
    }

internal class DobVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val formatted = buildString {
            for (i in raw.indices) {
                append(raw[i])
                if (i == 1 || i == 3) {
                    append('/')
                }
            }
        }
        val offsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val clamped = offset.coerceIn(0, raw.length)
                val mapped = when {
                    clamped <= 1 -> clamped
                    clamped <= 3 -> clamped + 1
                    else -> clamped + 2
                }
                return mapped.coerceAtMost(formatted.length)
            }

            override fun transformedToOriginal(offset: Int): Int {
                val clamped = offset.coerceIn(0, formatted.length)
                val mapped = when {
                    clamped <= 2 -> clamped
                    clamped <= 5 -> clamped - 1
                    else -> clamped - 2
                }
                return mapped.coerceAtMost(raw.length)
            }
        }
        return TransformedText(AnnotatedString(formatted), offsetMapping)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PortalAccountScreen(
    mode: OnboardingMode,
    busy: Boolean,
    storeError: String?,
    onClearError: () -> Unit,
    onSubmit: (usn: String, dob: LocalDate, verification: SecondaryVerification?) -> Unit,
    onDismiss: (() -> Unit)?,
) {
    val colors = MsritianTheme.colors
    val focusManager = LocalFocusManager.current
    val dobFocusRequester = remember { FocusRequester() }

    // Never persist credentials in rememberSaveable.
    var usnInput by remember(mode) { mutableStateOf("") }
    var dobDigits by remember(mode) { mutableStateOf("") }
    var method by remember(mode) { mutableStateOf<String?>(null) }
    var digits by remember(mode) { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var usnError by remember { mutableStateOf<String?>(null) }
    var dobError by remember { mutableStateOf<String?>(null) }
    var submitAttempts by remember { mutableIntStateOf(0) }
    var showDatePicker by remember { mutableStateOf(false) }

    val usnEmptyErrorText = stringResource(R.string.onboarding_usn_empty_error)
    val usnErrorText = stringResource(R.string.onboarding_usn_error)
    val dobEmptyErrorText = stringResource(R.string.onboarding_dob_empty_error)
    val dobErrorText = stringResource(R.string.onboarding_dob_error)
    val pickerDesc = stringResource(R.string.onboarding_dob_picker_desc)

    fun resolveUsnError(normalizedUsn: String): String? = when {
        normalizedUsn.isEmpty() -> usnEmptyErrorText
        !isValidUsn(normalizedUsn) -> usnErrorText
        else -> null
    }

    fun resolveDobError(digitsOnly: String, parsedDob: LocalDate?): String? = when {
        digitsOnly.isEmpty() -> dobEmptyErrorText
        parsedDob == null -> dobErrorText
        else -> null
    }

    val fresh = mode == OnboardingMode.FRESH_INSTALL
    val canSubmit = canSubmitPortalForm(mode, busy, usnInput, dobDigits, method, digits)

    fun validateAndSubmit() {
        if (!canSubmit) return
        val normalizedUsn = normalizeUsn(usnInput)
        val parsedDob = parseDobInput(formatDobDigits(dobDigits))
        val validUsn = isValidUsn(normalizedUsn)
        usnError = resolveUsnError(normalizedUsn)
        dobError = resolveDobError(dobDigits, parsedDob)
        if (validUsn && parsedDob != null) {
            usnInput = normalizedUsn
            dobDigits = filterDobDigits(formatDobInput(parsedDob))
            onSubmit(normalizedUsn, parsedDob, method?.let { SecondaryVerification(it, digits) })
        } else {
            submitAttempts++
        }
    }

    if (showDatePicker) {
        val today = remember { LocalDate.now() }
        val preselectedMillis = remember(dobDigits) {
            parseDobInput(formatDobDigits(dobDigits), today)
                ?.atStartOfDay(ZoneOffset.UTC)
                ?.toInstant()
                ?.toEpochMilli()
        }
        val defaultMonthMillis = remember(preselectedMillis) {
            preselectedMillis ?: LocalDate.of(2005, 1, 1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        }
        val selectableDates = remember(today) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val date = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    return date.year >= 1900 && date.isBefore(today)
                }

                override fun isSelectableYear(year: Int): Boolean = year in 1900..today.year
            }
        }
        val pickerState = remember(preselectedMillis, defaultMonthMillis, today) {
            DatePickerState(
                locale = dashboardPickerLocale,
                initialSelectedDateMillis = preselectedMillis,
                initialDisplayedMonthMillis = defaultMonthMillis,
                yearRange = 1900..today.year,
                selectableDates = selectableDates,
            )
        }
        DashboardPickerDialog(
            state = pickerState,
            dismiss = { showDatePicker = false },
            secure = true,
            title = stringResource(R.string.onboarding_dob_picker_title),
            confirm = stringResource(R.string.onboarding_dob_picker_confirm),
            cancel = stringResource(R.string.onboarding_dob_picker_cancel),
        ) { picked ->
            dobDigits = filterDobDigits(formatDobInput(picked))
            dobError = null
            onClearError()
            showDatePicker = false
        }
    }

    val dobVisualTransformation = remember { DobVisualTransformation() }
    val verificationChoices = listOf(
        null to stringResource(R.string.onboarding_verification_manual),
        "father" to stringResource(R.string.onboarding_verification_father),
        "mother" to stringResource(R.string.onboarding_verification_mother),
        "abc" to stringResource(R.string.onboarding_verification_abc),
    )
    val selectedVerificationLabel = verificationChoices.firstOrNull { it.first == method }?.second
        ?: stringResource(R.string.onboarding_verification_manual)

    val focusRingColor = if (!fresh) colors.focusRing else if (colors.isDark) Color(0xFF99C7FF) else Color(0xFF1854CE)
    // Scrolling with the IME open can put errors directly over the cyan highlight.
    val errorLabelColor = if (!fresh && colors.isDark) colors.error else colors.onErrorContainer
    val secondary = if (fresh) portalSecondary(colors.isDark) else colors.muted

    PortalFormCanvas(fresh, busy) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(if (fresh) Color.Transparent else colors.background)
                .safeDrawingPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val viewportHeight = maxHeight
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxSize()
                    .verticalScroll(androidx.compose.runtime.key(mode) { rememberScrollState() })
                    .heightIn(min = viewportHeight)
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.Top,
            ) {
                if (fresh) {
                    Spacer(Modifier.height(60.dp))
                    PortalWordmark(Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(.70f))
                } else if (onDismiss != null) {
                    TertiaryButton(
                        onClick = onDismiss,
                        enabled = !busy,
                        modifier = Modifier.align(Alignment.End).padding(end = 10.dp).testTag("onboarding_cancel_button"),
                    ) { Text(stringResource(R.string.onboarding_cancel)) }
                }
                Spacer(Modifier.height(42.dp))
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(if (fresh) R.string.onboarding_fresh_title else R.string.onboarding_setup_title),
                        style = MsritianTheme.typography.title1.copy(fontSize = 25.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.text,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (!fresh) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.onboarding_setup_subtitle),
                            style = MsritianTheme.typography.bodySecondary,
                            color = colors.muted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Spacer(Modifier.height(if (fresh) 40.dp else 34.dp))
                LoginGroup(stringResource(R.string.onboarding_login_details)) {
                    CredentialRow(
                        shape = if (fresh) RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp) else MsritianTheme.shapes.card,
                        label = stringResource(R.string.onboarding_usn_label),
                        value = usnInput,
                        placeholder = stringResource(R.string.onboarding_usn_placeholder),
                        onValueChange = { raw ->
                            val filtered = filterUsnInput(raw)
                            if (normalizeUsn(filtered) != normalizeUsn(usnInput)) {
                                digits = ""
                            }
                            usnInput = filtered
                            if (usnError != null) {
                                usnError = resolveUsnError(normalizeUsn(filtered))
                            }
                            onClearError()
                        },
                        enabled = !busy,
                        error = usnError,
                        shakeTrigger = submitAttempts,
                        focusRingColor = focusRingColor,
                        errorLabelColor = errorLabelColor,
                        textStyle = MsritianTheme.typography.body,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            keyboardType = KeyboardType.Ascii,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { dobFocusRequester.requestFocus() },
                        ),
                        modifier = Modifier.testTag("onboarding_usn_field"),
                    )

                    HairlineDivider(startIndent = 16.dp)
                    CredentialRow(
                        shape = if (fresh) RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp) else MsritianTheme.shapes.card,
                        label = stringResource(R.string.onboarding_dob_label),
                        value = dobDigits,
                        placeholder = stringResource(R.string.onboarding_dob_placeholder),
                        onValueChange = { raw ->
                            val filtered = filterDobDigits(raw)
                            dobDigits = filtered
                            if (dobError != null) {
                                dobError = resolveDobError(
                                    filtered,
                                    parseDobInput(formatDobDigits(filtered)),
                                )
                            }
                            onClearError()
                        },
                        enabled = !busy,
                        error = dobError,
                        shakeTrigger = submitAttempts,
                        focusRingColor = focusRingColor,
                        errorLabelColor = errorLabelColor,
                        textStyle = MsritianTheme.typography.body.tabularFigures(),
                        visualTransformation = dobVisualTransformation,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                validateAndSubmit()
                            },
                        ),
                        modifier = Modifier
                            .focusRequester(dobFocusRequester)
                            .testTag("onboarding_dob_field"),
                        trailing = {
                            IconButton(
                                onClick = {
                                    if (!busy) {
                                        focusManager.clearFocus()
                                        showDatePicker = true
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .size(48.dp)
                                    .testTag("onboarding_dob_picker_button")
                                    .semantics { contentDescription = pickerDesc },
                            ) {
                                CalendarPickerIcon(
                                    tint = if (busy) secondary else colors.accentText,
                                )
                            }
                        },
                    )
                }
                Spacer(Modifier.height(24.dp))
                LoginGroup(stringResource(R.string.onboarding_verification_label)) {
                    VerificationSelectorRow(
                        label = stringResource(R.string.onboarding_verification_label),
                        selectedLabel = selectedVerificationLabel,
                        selectedKey = method,
                        choices = verificationChoices,
                        expanded = expanded,
                        enabled = !busy,
                        focusRingColor = focusRingColor,
                        onExpandChange = { open ->
                            if (open) focusManager.clearFocus()
                            expanded = open
                        },
                        onSelect = { key ->
                            if (method != key) {
                                method = key
                                digits = ""
                                onClearError()
                            }
                            expanded = false
                        },
                    )

                    if (method != null) {
                        HairlineDivider(startIndent = 16.dp)
                        VerificationDigits(
                            digits = digits,
                            onDigits = { digits = it; onClearError() },
                            enabled = !busy,
                            onDone = {
                                if (canSubmit) {
                                    focusManager.clearFocus()
                                    validateAndSubmit()
                                }
                            },
                        )
                    }
                }

                if (!storeError.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    NoticeBanner(
                        tone = NoticeTone.ERROR,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    ) {
                        Text(storeError)
                    }
                }

                Spacer(Modifier.weight(1f))
                Spacer(Modifier.height(20.dp))

                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PrivacyLockIcon(secondary, Modifier.size(16.dp))
                    Text(stringResource(R.string.onboarding_encryption_note), style = MsritianTheme.typography.caption,
                        color = secondary, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(14.dp))
                PrimaryButton(
                    onClick = {
                        focusManager.clearFocus()
                        validateAndSubmit()
                    },
                    enabled = canSubmit,
                    modifier = Modifier
                        .fillMaxWidth().padding(horizontal = 20.dp)
                        .heightIn(min = 54.dp)
                        .testTag("onboarding_save_and_sync_button"),
                    shape = CircleShape,
                    colors = if (fresh) MsritianButtonDefaults.primaryColors(
                        containerColor = Color(0xFF205AD4),
                        contentColor = Color.White,
                        disabledContainerColor = portalDisabledFill(colors.isDark),
                        disabledContentColor = portalDisabledInk(colors.isDark),
                    ) else MsritianButtonDefaults.primaryColors(),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = if (fresh) androidx.compose.material3.LocalContentColor.current else colors.onAction,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.onboarding_saving),
                            style = if (fresh) MsritianTheme.typography.action else androidx.compose.material3.LocalTextStyle.current,
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.onboarding_sync_semester),
                            style = if (fresh) MsritianTheme.typography.action else androidx.compose.material3.LocalTextStyle.current,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun PortalWordmark(modifier: Modifier) {
    val dark = MsritianTheme.colors.isDark
    val entrance = remember { Animatable(if (ValueAnimator.areAnimatorsEnabled()) .95f else 1f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, spring(.79f, 225f)) }
    // Alpha mask from the website wordmark (Inter 630 and Instrument Serif Italic).
    Image(
        painterResource(R.drawable.portal_wordmark),
        contentDescription = stringResource(R.string.onboarding_brand_name),
        modifier = modifier.aspectRatio(1056f / 210f)
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                scaleX = entrance.value
                scaleY = entrance.value
            }
            .drawWithCache {
                val gradient = Brush.verticalGradient(
                    if (dark) listOf(Color.White, Color(0xFFDEECFF), Color(0xFFA8CBFF))
                    else listOf(Color(0xFF061431), Color(0xFF143D8D), Color(0xFF275FB7)),
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(gradient, blendMode = BlendMode.SrcIn)
                }
            },
    )
}

@Composable
private fun LoginGroup(title: String, content: @Composable () -> Unit) {
    val colors = MsritianTheme.colors
    Column(Modifier.padding(horizontal = 20.dp)) {
        Text(title, style = MsritianTheme.typography.captionMedium,
            color = if (!LocalPortalGlass.current) colors.muted else portalSecondary(colors.isDark),
            modifier = Modifier.padding(start = 14.dp, bottom = 8.dp).semantics { heading() })
        PortalCard(content)
    }
}

@Composable
private fun CredentialRow(
    shape: Shape,
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    error: String?,
    shakeTrigger: Int,
    focusRingColor: Color,
    errorLabelColor: Color,
    textStyle: TextStyle,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    modifier: Modifier = Modifier,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MsritianTheme.colors
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val glass = LocalPortalGlass.current
    val hint = if (glass) portalSecondary(colors.isDark) else colors.muted
    val hasError = error != null
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val stacked = density.fontScale > 1.15f || windowWidth < with(density) { 360.dp.roundToPx() }
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(hasError, shakeTrigger) {
        if (hasError && ValueAnimator.areAnimatorsEnabled()) {
            try {
                for (targetDp in listOf(7f, -7f, 5f, -5f, 2f, 0f)) {
                    shakeOffset.animateTo(
                        targetValue = with(density) { targetDp.dp.toPx() },
                        animationSpec = tween(durationMillis = 42),
                    )
                }
            } finally {
                shakeOffset.snapTo(0f)
            }
        } else {
            shakeOffset.snapTo(0f)
        }
    }

    val ring by animateFloatAsState(if (isFocused && enabled) 1f else 0f, spring(.85f, 650f), label = "Field focus")
    val effectiveLabelColor = if (hasError) errorLabelColor else colors.text

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .graphicsLayer { translationX = shakeOffset.value },
            shape = shape,
            color = Color.Transparent,
            contentColor = colors.text,
            border = when {
                hasError -> BorderStroke(1.dp, if (glass) errorLabelColor else colors.error)
                glass && ring > 0f -> BorderStroke(2.dp, focusRingColor.copy(alpha = ring.coerceIn(0f, 1f)))
                !glass && isFocused && enabled -> BorderStroke(2.dp, focusRingColor)
                else -> null
            },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = modifier
                        .weight(1f)
                        .heightIn(min = 58.dp)
                        .semantics {
                            contentDescription = label
                            if (error != null) error(error)
                        },
                    enabled = enabled,
                    singleLine = true,
                    textStyle = textStyle.copy(
                        color = if (enabled) colors.text else hint,
                        textAlign = if (stacked) TextAlign.Start else TextAlign.End,
                    ),
                    cursorBrush = SolidColor(when {
                            hasError -> if (glass) errorLabelColor else colors.error
                            glass -> focusRingColor
                            else -> colors.accent
                        }),
                    visualTransformation = visualTransformation,
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    interactionSource = interactionSource,
                    decorationBox = { innerTextField ->
                        val padding = Modifier.fillMaxWidth().padding(
                            start = 16.dp, end = if (trailing == null) 16.dp else 4.dp, top = 10.dp, bottom = 10.dp,
                        )
                        val input: @Composable (Modifier) -> Unit = { modifier ->
                            Box(if (glass && !stacked) modifier.padding(end = 6.dp) else modifier, contentAlignment = if (stacked) Alignment.CenterStart else Alignment.CenterEnd) {
                                if (value.isEmpty()) Text(placeholder, style = textStyle, color = hint, maxLines = 1)
                                innerTextField()
                            }
                        }
                        if (stacked) {
                            Column(padding, verticalArrangement = Arrangement.Center) {
                                Text(label, style = MsritianTheme.typography.captionMedium, color = effectiveLabelColor)
                                input(Modifier.fillMaxWidth())
                            }
                        } else {
                            Row(padding, verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(label, style = MsritianTheme.typography.body, color = effectiveLabelColor)
                                input(Modifier.weight(1f))
                            }
                        }
                    },
                )
                if (trailing != null) {
                    trailing()
                }
            }
        }
        if (error != null) {
            Text(
                text = error,
                style = MsritianTheme.typography.caption,
                color = errorLabelColor,
                modifier = Modifier
                    .padding(horizontal = if (glass) 16.dp else 4.dp, vertical = if (glass) 6.dp else 0.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun VerificationSelectorRow(
    label: String,
    selectedLabel: String,
    selectedKey: String?,
    choices: List<Pair<String?, String>>,
    expanded: Boolean,
    enabled: Boolean,
    focusRingColor: Color,
    onExpandChange: (Boolean) -> Unit,
    onSelect: (String?) -> Unit,
) {
    val colors = MsritianTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val turn by animateFloatAsState(
        if (expanded && LocalPortalGlass.current) 180f else 0f,
        spring(.86f, 500f), label = "Verification choices",
    )
    val secondary = if (LocalPortalGlass.current) portalSecondary(colors.isDark) else colors.muted
    val menuContainer = colors.surfaceElevated
    val menuDividerColor = colors.divider

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = { if (enabled) onExpandChange(true) },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .semantics {
                    contentDescription = label
                    role = Role.DropdownList
                    stateDescription = selectedLabel
                }
                .testTag("verification_method"),
            shape = when {
                !LocalPortalGlass.current -> MsritianTheme.shapes.card
                selectedKey == null -> RoundedCornerShape(20.dp)
                else -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            },
            color = Color.Transparent,
            contentColor = colors.text,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = if ((isFocused || expanded) && enabled) BorderStroke(2.dp, focusRingColor) else null,
            interactionSource = interactionSource,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(selectedLabel, Modifier.weight(1f), style = MsritianTheme.typography.body,
                    color = if (enabled) colors.text else secondary)
                UpDownChevronIcon(if (enabled || !LocalPortalGlass.current) colors.accentText else secondary, Modifier.graphicsLayer { rotationZ = turn })
            }
        }

        // End-aligned zero-height anchor so the 264dp menu stays flush with the card's end edge.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .width(264.dp)
                .height(0.dp),
        ) {
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { onExpandChange(false) },
                offset = DpOffset(x = 0.dp, y = 4.dp),
                modifier = Modifier.width(264.dp),
                shape = MsritianTheme.shapes.input,
                containerColor = menuContainer,
                tonalElevation = 0.dp,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, menuDividerColor),
            ) {
                choices.forEachIndexed { index, (key, optionLabel) ->
                    val isSelected = key == selectedKey
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = optionLabel,
                                style = MsritianTheme.typography.bodySecondary,
                                color = colors.text,
                            )
                        },
                        onClick = { onSelect(key) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .semantics { selected = isSelected },
                        trailingIcon = if (isSelected) {
                            { CheckIcon(tint = colors.accentText) }
                        } else {
                            null
                        },
                        colors = MenuDefaults.itemColors(
                            textColor = colors.text,
                            trailingIconColor = colors.accentText,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    )
                    if (index < choices.lastIndex) {
                        HairlineDivider(color = menuDividerColor)
                    }
                }
            }
        }
    }
}

@Composable
private fun UpDownChevronIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .size(18.dp)
            .clearAndSetSemantics {},
    ) {
        val w = size.width
        val h = size.height
        val stroke = 1.65.dp.toPx()
        val up = Path().apply {
            moveTo(w * 0.28f, h * 0.39f)
            lineTo(w * 0.50f, h * 0.17f)
            lineTo(w * 0.72f, h * 0.39f)
        }
        val down = Path().apply {
            moveTo(w * 0.28f, h * 0.61f)
            lineTo(w * 0.50f, h * 0.83f)
            lineTo(w * 0.72f, h * 0.61f)
        }
        val strokeStyle = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(up, color = tint, style = strokeStyle)
        drawPath(down, color = tint, style = strokeStyle)
    }
}

@Composable
private fun CheckIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .size(18.dp)
            .clearAndSetSemantics {},
    ) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.52f)
            lineTo(w * 0.42f, h * 0.72f)
            lineTo(w * 0.78f, h * 0.30f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun PrivacyLockIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .size(20.dp)
            .clearAndSetSemantics {},
    ) {
        val w = size.width
        val h = size.height
        val stroke = 1.75.dp.toPx()
        val shackle = Path().apply {
            moveTo(w * 0.33f, h * 0.44f)
            lineTo(w * 0.33f, h * 0.32f)
            cubicTo(w * 0.33f, h * 0.16f, w * 0.67f, h * 0.16f, w * 0.67f, h * 0.32f)
            lineTo(w * 0.67f, h * 0.44f)
        }
        drawPath(
            path = shackle,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.21f, h * 0.44f),
            size = Size(w * 0.58f, h * 0.42f),
            cornerRadius = CornerRadius(w * 0.12f),
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawCircle(
            color = tint,
            radius = stroke * 0.65f,
            center = Offset(w * 0.50f, h * 0.65f),
        )
    }
}

@Composable
internal fun CalendarPickerIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .size(20.dp)
            .clearAndSetSemantics {},
    ) {
        val w = size.width
        val h = size.height
        val stroke = 1.75.dp.toPx()
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.12f, h * 0.22f),
            size = Size(w * 0.76f, h * 0.66f),
            cornerRadius = CornerRadius(w * 0.14f),
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.30f, h * 0.12f),
            end = Offset(w * 0.30f, h * 0.30f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.70f, h * 0.12f),
            end = Offset(w * 0.70f, h * 0.30f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.12f, h * 0.44f),
            end = Offset(w * 0.88f, h * 0.44f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = tint,
            radius = stroke * 0.85f,
            center = Offset(w * 0.50f, h * 0.64f),
        )
    }
}
