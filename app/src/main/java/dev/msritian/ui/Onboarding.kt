package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import dev.msritian.R
import dev.msritian.portal.SecondaryVerification
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

internal enum class OnboardingMode {
    FRESH_INSTALL,
    SETUP,
    EDIT,
}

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PortalAccountScreen(
    mode: OnboardingMode,
    dark: Boolean,
    busy: Boolean,
    initialAccount: AccountSummary?,
    storeError: String?,
    onClearError: () -> Unit,
    onSubmit: (usn: String, dob: LocalDate, verification: SecondaryVerification?, launchSync: Boolean) -> Unit,
    onDismiss: (() -> Unit)?,
    onOpenPrivacyPolicy: (() -> Unit)? = null,
) {
    val colors = MsritianTheme.colors
    val focusManager = LocalFocusManager.current
    val dobFocusRequester = remember { FocusRequester() }
    val dismissible = onDismiss != null
    if (dismissible) {
        BackHandler(enabled = !busy) { onDismiss.invoke() }
    }

    // Never persist credentials in rememberSaveable.
    var usnInput by remember(mode, initialAccount?.id) {
        mutableStateOf(if (mode == OnboardingMode.EDIT) filterUsnInput(initialAccount?.usn.orEmpty()) else "")
    }
    var dobDigits by remember(mode, initialAccount) {
        mutableStateOf(
            if (mode == OnboardingMode.EDIT) {
                initialAccount?.dob?.let { filterDobDigits(formatDobInput(it)) }.orEmpty()
            } else {
                ""
            },
        )
    }
    val saved = initialAccount?.account?.verification.takeIf { mode == OnboardingMode.EDIT }
    var method by remember(mode, initialAccount) { mutableStateOf(saved?.method) }
    var digits by remember(mode, initialAccount) { mutableStateOf(saved?.digits.orEmpty()) }
    var pinError by remember(mode, initialAccount) { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var usnError by remember(mode, initialAccount?.id) { mutableStateOf<String?>(null) }
    var dobError by remember(mode, initialAccount) { mutableStateOf<String?>(null) }
    var submitAttempts by remember(mode, initialAccount?.id) { mutableIntStateOf(0) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showPrivacySheet by remember { mutableStateOf(false) }

    val usnEmptyErrorText = stringResource(R.string.onboarding_usn_empty_error)
    val usnErrorText = stringResource(R.string.onboarding_usn_error)
    val dobEmptyErrorText = stringResource(R.string.onboarding_dob_empty_error)
    val dobErrorText = stringResource(R.string.onboarding_dob_error)
    val pinErrorText = stringResource(R.string.onboarding_pin_error)
    val pickerDesc = stringResource(R.string.onboarding_dob_picker_desc)
    val privacyInfoDesc = stringResource(R.string.onboarding_privacy_info_desc)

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

    fun validateAndSubmit(launchSync: Boolean) {
        if (busy) return
        val normalizedUsn = normalizeUsn(usnInput)
        val parsedDob = parseDobInput(formatDobDigits(dobDigits))
        val validUsn = isValidUsn(normalizedUsn)
        usnError = resolveUsnError(normalizedUsn)
        dobError = resolveDobError(dobDigits, parsedDob)
        pinError = method != null && digits.length != 4
        if (validUsn && parsedDob != null && !pinError) {
            usnInput = normalizedUsn
            dobDigits = filterDobDigits(formatDobInput(parsedDob))
            onSubmit(normalizedUsn, parsedDob, method?.let { SecondaryVerification(it, digits) }, launchSync)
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
        val pickerLocale = remember { Locale.getDefault() }
        val pickerState = remember(preselectedMillis, defaultMonthMillis, today, pickerLocale) {
            DatePickerState(
                locale = pickerLocale,
                initialSelectedDateMillis = preselectedMillis,
                initialDisplayedMonthMillis = defaultMonthMillis,
                yearRange = 1900..today.year,
                selectableDates = selectableDates,
            )
        }
        val pickerColors = dashboardDatePickerColors()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            colors = pickerColors,
            confirmButton = {
                val hasSelection = pickerState.selectedDateMillis != null
                TertiaryButton(
                    enabled = hasSelection,
                    onClick = {
                        val millis = pickerState.selectedDateMillis ?: return@TertiaryButton
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        if (picked.year >= 1900 && picked.isBefore(today)) {
                            dobDigits = filterDobDigits(formatDobInput(picked))
                            dobError = null
                            onClearError()
                            showDatePicker = false
                        } else {
                            dobError = dobErrorText
                        }
                    },
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_dob_picker_confirm),
                        color = if (hasSelection) colors.accent else colors.muted,
                    )
                }
            },
            dismissButton = {
                TertiaryButton(onClick = { showDatePicker = false }) {
                    Text(
                        text = stringResource(R.string.onboarding_dob_picker_cancel),
                        color = colors.muted,
                    )
                }
            },
        ) {
            DatePicker(
                state = pickerState,
                colors = pickerColors,
                title = {
                    Text(
                        text = stringResource(R.string.onboarding_dob_picker_title),
                        style = MsritianTheme.typography.action,
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 12.dp),
                    )
                },
            )
        }
    }

    if (showPrivacySheet) {
        PrivacySecuritySheet(
            onDismiss = { showPrivacySheet = false },
            onOpenPrivacyPolicy = onOpenPrivacyPolicy,
        )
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

    val cardBorderColor = if (colors.isDark) colors.input else colors.border
    val focusRingColor = colors.accent.copy(alpha = if (colors.isDark) 0.40f else 0.20f)
    val errorLabelColor = if (colors.isDark) colors.error else colors.onErrorContainer
    val showDismissButton = onDismiss != null && mode != OnboardingMode.FRESH_INSTALL

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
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
            // 1. Top bar: brand + privacy info / dismiss
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = if (showDismissButton) 10.dp else 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.onboarding_brand_name),
                    style = MsritianTheme.typography.headline,
                    color = colors.text,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(
                        onClick = {
                            focusManager.clearFocus()
                            showPrivacySheet = true
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("onboarding_privacy_button")
                            .semantics { contentDescription = privacyInfoDesc },
                    ) {
                        InfoCircleIcon(tint = colors.muted)
                    }
                    if (showDismissButton) {
                        TertiaryButton(
                            onClick = onDismiss,
                            enabled = !busy,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("onboarding_cancel_button"),
                        ) {
                            Text(
                                text = stringResource(
                                    if (mode == OnboardingMode.SETUP) R.string.onboarding_cancel
                                    else R.string.onboarding_back,
                                ),
                                color = if (busy) colors.muted else colors.accent,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(if (mode == OnboardingMode.EDIT) 16.dp else 24.dp))

            // 2. Title + single-line subtitle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = when (mode) {
                        OnboardingMode.FRESH_INSTALL -> stringResource(R.string.onboarding_fresh_title)
                        OnboardingMode.SETUP -> stringResource(R.string.onboarding_setup_title)
                        OnboardingMode.EDIT -> stringResource(R.string.onboarding_edit_title)
                    },
                    style = MsritianTheme.typography.largeTitle,
                    color = colors.text,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = when (mode) {
                        OnboardingMode.FRESH_INSTALL -> stringResource(R.string.onboarding_fresh_subtitle)
                        OnboardingMode.SETUP -> stringResource(R.string.onboarding_setup_subtitle)
                        OnboardingMode.EDIT -> stringResource(R.string.onboarding_edit_subtitle)
                    },
                    style = MsritianTheme.typography.bodySecondary,
                    color = colors.muted,
                )
            }

            Spacer(Modifier.height(32.dp))

            // 3. Separate credential cards
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CredentialTextCard(
                    label = stringResource(R.string.onboarding_usn_label),
                    value = usnInput,
                    placeholder = stringResource(R.string.onboarding_usn_placeholder),
                    onValueChange = { raw ->
                        val filtered = filterUsnInput(raw)
                        if (normalizeUsn(filtered) != normalizeUsn(usnInput)) {
                            digits = ""
                            pinError = false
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
                    cardBorderColor = cardBorderColor,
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
                    fieldModifier = Modifier.testTag("onboarding_usn_field"),
                )

                CredentialTextCard(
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
                    cardBorderColor = cardBorderColor,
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
                            validateAndSubmit(launchSync = mode != OnboardingMode.EDIT)
                        },
                    ),
                    fieldModifier = Modifier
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
                                tint = if (busy) colors.muted else colors.accent,
                            )
                        }
                    },
                )

                VerificationSelectorCard(
                    label = stringResource(R.string.onboarding_verification_label),
                    selectedLabel = selectedVerificationLabel,
                    selectedKey = method,
                    choices = verificationChoices,
                    expanded = expanded,
                    enabled = !busy,
                    cardBorderColor = cardBorderColor,
                    focusRingColor = focusRingColor,
                    onExpandChange = { open ->
                        if (open) focusManager.clearFocus()
                        expanded = open
                    },
                    onSelect = { key ->
                        if (method != key) {
                            method = key
                            digits = ""
                            pinError = false
                            onClearError()
                        }
                        expanded = false
                    },
                )

                if (method != null) {
                    CredentialTextCard(
                        label = stringResource(R.string.onboarding_verification_pin_label),
                        value = digits,
                        placeholder = stringResource(R.string.onboarding_verification_pin_placeholder),
                        onValueChange = { raw ->
                            val filtered = raw.filter { it in '0'..'9' }.take(4)
                            digits = filtered
                            if (pinError && filtered.length == 4) {
                                pinError = false
                            }
                            onClearError()
                        },
                        enabled = !busy,
                        error = if (pinError) pinErrorText else null,
                        shakeTrigger = submitAttempts,
                        cardBorderColor = cardBorderColor,
                        focusRingColor = focusRingColor,
                        errorLabelColor = errorLabelColor,
                        textStyle = MsritianTheme.typography.body.copy(letterSpacing = 4.sp),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                validateAndSubmit(launchSync = mode != OnboardingMode.EDIT)
                            },
                        ),
                        fieldModifier = Modifier.testTag("verification_pin"),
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

            // 4. Primary / Edit actions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (mode == OnboardingMode.EDIT) {
                    PrimaryButton(
                        onClick = {
                            focusManager.clearFocus()
                            validateAndSubmit(launchSync = false)
                        },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("profile_save_account_button"),
                        shape = MsritianTheme.shapes.button,
                        colors = MsritianButtonDefaults.primaryColors(),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = colors.onAction,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.onboarding_saving),
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.onboarding_save_changes),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    SecondaryButton(
                        onClick = {
                            focusManager.clearFocus()
                            validateAndSubmit(launchSync = true)
                        },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("profile_save_and_sync_button"),
                        shape = MsritianTheme.shapes.button,
                        colors = MsritianButtonDefaults.secondaryAccentColors(),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (!busy) colors.accent.copy(alpha = 0.55f) else colors.border,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_save_and_sync),
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    PrimaryButton(
                        onClick = {
                            focusManager.clearFocus()
                            validateAndSubmit(launchSync = true)
                        },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("onboarding_save_and_sync_button"),
                        shape = MsritianTheme.shapes.button,
                        colors = MsritianButtonDefaults.primaryColors(),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = colors.onAction,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.onboarding_saving),
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.onboarding_sync_semester),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CredentialTextCard(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    error: String?,
    shakeTrigger: Int,
    cardBorderColor: Color,
    focusRingColor: Color,
    errorLabelColor: Color,
    textStyle: TextStyle,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    fieldModifier: Modifier = Modifier,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MsritianTheme.colors
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val hasError = error != null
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

    val effectiveLabelColor = if (hasError) errorLabelColor else colors.muted
    val effectiveBorderColor = if (hasError) colors.error else cardBorderColor

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .graphicsLayer { translationX = shakeOffset.value }
                .outerFocusRing(
                    visible = isFocused && enabled,
                    color = focusRingColor,
                ),
            shape = MsritianTheme.shapes.card,
            color = colors.surface,
            contentColor = colors.text,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = BorderStroke(1.dp, effectiveBorderColor),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = fieldModifier
                        .weight(1f)
                        .heightIn(min = 64.dp)
                        .semantics {
                            contentDescription = label
                            if (error != null) error(error)
                        },
                    enabled = enabled,
                    singleLine = true,
                    textStyle = textStyle.copy(color = if (enabled) colors.text else colors.muted),
                    cursorBrush = SolidColor(if (hasError) colors.error else colors.accent),
                    visualTransformation = visualTransformation,
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    interactionSource = interactionSource,
                    decorationBox = { innerTextField ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = 16.dp,
                                    end = if (trailing == null) 16.dp else 4.dp,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = label,
                                style = MsritianTheme.typography.captionMedium,
                                color = effectiveLabelColor,
                            )
                            Spacer(Modifier.height(2.dp))
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (value.isEmpty()) {
                                    Text(
                                        text = placeholder,
                                        style = textStyle,
                                        color = colors.text.copy(alpha = 0.55f),
                                        maxLines = 1,
                                    )
                                }
                                innerTextField()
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
                    .padding(horizontal = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun VerificationSelectorCard(
    label: String,
    selectedLabel: String,
    selectedKey: String?,
    choices: List<Pair<String?, String>>,
    expanded: Boolean,
    enabled: Boolean,
    cardBorderColor: Color,
    focusRingColor: Color,
    onExpandChange: (Boolean) -> Unit,
    onSelect: (String?) -> Unit,
) {
    val colors = MsritianTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val menuContainer = if (colors.isDark) colors.input else colors.surface
    val menuDividerColor = if (colors.isDark) colors.text.copy(alpha = 0.08f) else colors.border

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = { if (enabled) onExpandChange(true) },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .outerFocusRing(
                    visible = (isFocused || expanded) && enabled,
                    color = focusRingColor,
                )
                .semantics {
                    role = Role.DropdownList
                    stateDescription = selectedLabel
                }
                .testTag("verification_method"),
            shape = MsritianTheme.shapes.card,
            color = colors.surface,
            contentColor = colors.text,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = BorderStroke(1.dp, cardBorderColor),
            interactionSource = interactionSource,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = label,
                        style = MsritianTheme.typography.captionMedium,
                        color = colors.muted,
                    )
                    Text(
                        text = selectedLabel,
                        style = MsritianTheme.typography.body,
                        color = if (enabled) colors.text else colors.muted,
                    )
                }
                UpDownChevronIcon(tint = colors.muted)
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
                            { CheckIcon(tint = colors.accent) }
                        } else {
                            null
                        },
                        colors = MenuDefaults.itemColors(
                            textColor = colors.text,
                            trailingIconColor = colors.accent,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrivacySecuritySheet(
    onDismiss: () -> Unit,
    onOpenPrivacyPolicy: (() -> Unit)?,
) {
    val colors = MsritianTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = MsritianTheme.shapes.sheet.copy(
            bottomStart = CornerSize(0.dp),
            bottomEnd = CornerSize(0.dp),
        ),
        containerColor = colors.surface,
        contentColor = colors.text,
        scrimColor = colors.scrim,
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = colors.muted.copy(alpha = 0.35f),
            )
        },
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SheetCenteredHeader(
                title = stringResource(R.string.onboarding_privacy_sheet_title),
                doneLabel = stringResource(R.string.onboarding_privacy_sheet_done),
                onDone = onDismiss,
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                PrivacyDetailRow(
                    title = stringResource(R.string.onboarding_privacy_encrypted_title),
                    body = stringResource(R.string.onboarding_privacy_encrypted_body),
                    icon = { PrivacyLockIcon(tint = colors.onAccentContainer) },
                )
                PrivacyDetailRow(
                    title = stringResource(R.string.onboarding_privacy_portal_only_title),
                    body = stringResource(R.string.onboarding_privacy_portal_only_body),
                    icon = { PrivacyGlobeIcon(tint = colors.onAccentContainer) },
                )
                PrivacyDetailRow(
                    title = stringResource(R.string.onboarding_privacy_verification_title),
                    body = stringResource(R.string.onboarding_privacy_verification_body),
                    icon = { PrivacyShieldCheckIcon(tint = colors.onAccentContainer) },
                )
            }

            if (onOpenPrivacyPolicy != null) {
                TertiaryButton(
                    onClick = onOpenPrivacyPolicy,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    colors = MsritianButtonDefaults.tertiaryColors(contentColor = colors.accent),
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_privacy_policy_action),
                        style = MsritianTheme.typography.bodySecondary.copy(
                            fontSize = 15.sp,
                        ),
                        color = colors.accent,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetCenteredHeader(
    title: String,
    doneLabel: String,
    onDone: () -> Unit,
) {
    val colors = MsritianTheme.colors
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Text(
                text = title,
                style = MsritianTheme.typography.headline,
                color = colors.text,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            TertiaryButton(
                onClick = onDone,
                colors = MsritianButtonDefaults.tertiaryColors(contentColor = colors.accent),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = doneLabel,
                    color = colors.accent,
                )
            }
        },
    ) { measurables, constraints ->
        val gapPx = 8.dp.roundToPx()
        val donePlaceable = measurables[1].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val titleMaxWidth = (constraints.maxWidth - donePlaceable.width - gapPx).coerceAtLeast(0)
        val titlePlaceable = measurables[0].measure(
            constraints.copy(minWidth = 0, maxWidth = titleMaxWidth, minHeight = 0),
        )
        val layoutWidth = constraints.maxWidth
        val layoutHeight = maxOf(titlePlaceable.height, donePlaceable.height)
        val titleY = (layoutHeight - titlePlaceable.height) / 2
        val doneY = (layoutHeight - donePlaceable.height) / 2
        val centeredTitleX = (layoutWidth - titlePlaceable.width) / 2
        val maxTitleX = (layoutWidth - donePlaceable.width - gapPx - titlePlaceable.width).coerceAtLeast(0)

        layout(layoutWidth, layoutHeight) {
            if (layoutDirection == LayoutDirection.Rtl) {
                donePlaceable.placeRelative(x = 0, y = doneY)
                titlePlaceable.placeRelative(
                    x = centeredTitleX.coerceIn(donePlaceable.width + gapPx, layoutWidth - titlePlaceable.width),
                    y = titleY,
                )
            } else {
                donePlaceable.placeRelative(x = layoutWidth - donePlaceable.width, y = doneY)
                titlePlaceable.placeRelative(
                    x = centeredTitleX.coerceIn(0, maxTitleX),
                    y = titleY,
                )
            }
        }
    }
}

@Composable
private fun PrivacyDetailRow(
    title: String,
    body: String,
    icon: @Composable () -> Unit,
) {
    val colors = MsritianTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(colors.accentContainer, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MsritianTheme.typography.subheadline.copy(
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                ),
                color = colors.text,
            )
            Text(
                text = body,
                style = MsritianTheme.typography.bodySecondary.copy(
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                ),
                color = colors.muted,
            )
        }
    }
}

private fun Modifier.outerFocusRing(
    visible: Boolean,
    color: Color,
): Modifier = drawBehind {
    if (!visible) return@drawBehind
    val ringPx = 3.dp.toPx()
    val halfRing = ringPx / 2f
    val cornerPx = 16.dp.toPx() + halfRing
    drawRoundRect(
        color = color,
        topLeft = Offset(-halfRing, -halfRing),
        size = Size(size.width + ringPx, size.height + ringPx),
        cornerRadius = CornerRadius(cornerPx, cornerPx),
        style = Stroke(width = ringPx),
    )
}

@Composable
private fun InfoCircleIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .size(20.dp)
            .clearAndSetSemantics {},
    ) {
        val w = size.width
        val h = size.height
        val stroke = 1.65.dp.toPx()
        drawCircle(
            color = tint,
            radius = w * 0.43f,
            center = Offset(w * 0.50f, h * 0.50f),
            style = Stroke(width = stroke),
        )
        drawCircle(
            color = tint,
            radius = stroke * 0.58f,
            center = Offset(w * 0.50f, h * 0.32f),
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.50f, h * 0.46f),
            end = Offset(w * 0.50f, h * 0.70f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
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
private fun PrivacyGlobeIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .size(20.dp)
            .clearAndSetSemantics {},
    ) {
        val w = size.width
        val h = size.height
        val stroke = 1.65.dp.toPx()
        drawCircle(
            color = tint,
            radius = w * 0.38f,
            center = Offset(w * 0.50f, h * 0.50f),
            style = Stroke(width = stroke),
        )
        drawOval(
            color = tint,
            topLeft = Offset(w * 0.33f, h * 0.12f),
            size = Size(w * 0.34f, h * 0.76f),
            style = Stroke(width = stroke * 0.85f),
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.13f, h * 0.50f),
            end = Offset(w * 0.87f, h * 0.50f),
            strokeWidth = stroke * 0.85f,
        )
    }
}

@Composable
private fun PrivacyShieldCheckIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .size(20.dp)
            .clearAndSetSemantics {},
    ) {
        val w = size.width
        val h = size.height
        val stroke = 1.75.dp.toPx()
        val shield = Path().apply {
            moveTo(w * 0.50f, h * 0.10f)
            lineTo(w * 0.84f, h * 0.23f)
            lineTo(w * 0.84f, h * 0.50f)
            cubicTo(w * 0.84f, h * 0.71f, w * 0.68f, h * 0.84f, w * 0.50f, h * 0.90f)
            cubicTo(w * 0.32f, h * 0.84f, w * 0.16f, h * 0.71f, w * 0.16f, h * 0.50f)
            lineTo(w * 0.16f, h * 0.23f)
            close()
        }
        drawPath(
            path = shield,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val check = Path().apply {
            moveTo(w * 0.36f, h * 0.51f)
            lineTo(w * 0.46f, h * 0.61f)
            lineTo(w * 0.65f, h * 0.40f)
        }
        drawPath(
            path = check,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun CalendarPickerIcon(tint: Color, modifier: Modifier = Modifier) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun dashboardDatePickerColors(): androidx.compose.material3.DatePickerColors {
    val colors = MsritianTheme.colors
    return DatePickerDefaults.colors(
        containerColor = colors.surface,
        titleContentColor = colors.muted,
        headlineContentColor = colors.text,
        weekdayContentColor = colors.muted,
        subheadContentColor = colors.text,
        navigationContentColor = colors.text,
        yearContentColor = colors.text,
        currentYearContentColor = colors.accent,
        selectedYearContentColor = colors.onAccent,
        selectedYearContainerColor = colors.accent,
        dayContentColor = colors.text,
        selectedDayContentColor = colors.onAccent,
        selectedDayContainerColor = colors.accent,
        todayContentColor = colors.accent,
        todayDateBorderColor = colors.accent,
        dividerColor = colors.border,
    )
}
