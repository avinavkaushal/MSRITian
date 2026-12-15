package dev.msritian.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import dev.msritian.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

internal enum class OnboardingMode {
    FRESH_INSTALL,
    SETUP,
    EDIT,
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
    onSubmit: (usn: String, dob: LocalDate, launchSync: Boolean) -> Unit,
    onDismiss: (() -> Unit)?,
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
        mutableStateOf(if (mode == OnboardingMode.EDIT) initialAccount?.usn.orEmpty() else "")
    }
    var dobInput by remember(mode, initialAccount) {
        mutableStateOf(
            if (mode == OnboardingMode.EDIT) initialAccount?.dob?.let(::formatDobInput).orEmpty() else "",
        )
    }
    var usnError by remember { mutableStateOf<String?>(null) }
    var dobError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    val usnErrorText = stringResource(R.string.onboarding_usn_error)
    val dobErrorText = stringResource(R.string.onboarding_dob_error)
    val pickerDesc = stringResource(R.string.onboarding_dob_picker_desc)

    fun validateAndSubmit(launchSync: Boolean) {
        if (busy) return
        val normalizedUsn = normalizeUsn(usnInput)
        val parsedDob = parseDobInput(dobInput)
        val validUsn = isValidUsn(normalizedUsn)
        usnError = if (validUsn) null else usnErrorText
        dobError = if (parsedDob != null) null else dobErrorText
        if (validUsn && parsedDob != null) {
            usnInput = normalizedUsn
            dobInput = formatDobInput(parsedDob)
            onSubmit(normalizedUsn, parsedDob, launchSync)
        }
    }

    if (showDatePicker) {
        val today = remember { LocalDate.now() }
        val preselectedMillis = remember(dobInput) {
            parseDobInput(dobInput, today)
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
        val pickerColors = DatePickerDefaults.colors(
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
                            dobInput = formatDobInput(picked)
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

    val fieldUnfocusedContainer = if (dark) colors.controls else colors.subtle
    val fieldColors = MsritianInputDefaults.colors(
        focusedContainerColor = colors.surface,
        unfocusedContainerColor = fieldUnfocusedContainer,
        errorContainerColor = colors.surface,
        errorLabelColor = colors.onErrorContainer,
        errorSupportingTextColor = colors.onErrorContainer,
    )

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
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.Top,
        ) {
            // 1. Quiet editorial top chrome
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 3.dp, height = 18.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.accent),
                    )
                    Text(
                        text = stringResource(R.string.onboarding_brand_name),
                        style = MsritianTheme.typography.headline,
                        color = colors.text,
                    )
                }
                if (onDismiss != null && mode != OnboardingMode.FRESH_INSTALL) {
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

            Spacer(Modifier.height(if (mode == OnboardingMode.EDIT) 14.dp else 20.dp))

            // 2. Custom academic motif + editorial heading hierarchy
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AcademicPortalMotif(
                    colors = colors,
                    compact = mode == OnboardingMode.EDIT,
                )

                Surface(
                    shape = MsritianTheme.shapes.badge,
                    color = colors.accentContainer,
                    contentColor = colors.onAccentContainer,
                ) {
                    Text(
                        text = when (mode) {
                            OnboardingMode.FRESH_INSTALL -> stringResource(R.string.portal_onboarding_kicker_fresh)
                            OnboardingMode.SETUP -> stringResource(R.string.portal_onboarding_kicker_setup)
                            OnboardingMode.EDIT -> stringResource(R.string.portal_onboarding_kicker_edit)
                        },
                        style = MsritianTheme.typography.captionMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
            }

            Spacer(Modifier.height(20.dp))

            // 3. Compact grouped credentials card
            GroupedCard(
                shape = MsritianTheme.shapes.card,
                containerColor = colors.surface,
                contentColor = colors.text,
                border = BorderStroke(1.dp, colors.border),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.portal_onboarding_credentials_header),
                        style = MsritianTheme.typography.captionMedium,
                        color = colors.muted,
                    )
                    Text(
                        text = stringResource(R.string.portal_onboarding_local_lock_badge),
                        style = MsritianTheme.typography.micro,
                        color = colors.muted,
                    )
                }

                AppTextField(
                    value = usnInput,
                    onValueChange = { raw ->
                        usnInput = raw.uppercase(Locale.ROOT)
                        usnError = null
                        onClearError()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_usn_field"),
                    enabled = !busy,
                    singleLine = true,
                    shape = MsritianInputDefaults.Shape,
                    colors = fieldColors,
                    label = { Text(stringResource(R.string.onboarding_usn_label)) },
                    placeholder = { Text(stringResource(R.string.onboarding_usn_placeholder)) },
                    isError = usnError != null,
                    supportingText = {
                        Text(usnError ?: stringResource(R.string.onboarding_usn_helper))
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { dobFocusRequester.requestFocus() },
                    ),
                )

                AppTextField(
                    value = dobInput,
                    onValueChange = { raw ->
                        dobInput = raw
                        dobError = null
                        onClearError()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(dobFocusRequester)
                        .testTag("onboarding_dob_field"),
                    enabled = !busy,
                    singleLine = true,
                    shape = MsritianInputDefaults.Shape,
                    colors = fieldColors,
                    label = { Text(stringResource(R.string.onboarding_dob_label)) },
                    placeholder = { Text(stringResource(R.string.onboarding_dob_placeholder)) },
                    isError = dobError != null,
                    supportingText = {
                        Text(dobError ?: stringResource(R.string.onboarding_dob_helper))
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { if (!busy) showDatePicker = true },
                            enabled = !busy,
                            modifier = Modifier
                                .testTag("onboarding_dob_picker_button")
                                .semantics { contentDescription = pickerDesc },
                        ) {
                            CalendarPickerIcon(
                                tint = if (busy) colors.muted else colors.accent,
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            validateAndSubmit(launchSync = mode != OnboardingMode.EDIT)
                        },
                    ),
                )
            }

            Spacer(Modifier.height(12.dp))

            // 4. Dedicated local-privacy cue
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MsritianTheme.shapes.card,
                color = colors.highlight,
                contentColor = colors.text,
                border = BorderStroke(1.dp, colors.border),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(MsritianTheme.shapes.small)
                            .background(colors.accentContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        ShieldLockIcon(
                            tint = colors.onAccentContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_privacy_title),
                            style = MsritianTheme.typography.subheadline,
                            color = colors.text,
                        )
                        Text(
                            text = stringResource(R.string.onboarding_privacy_body),
                            style = MsritianTheme.typography.caption,
                            color = colors.text.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            if (!storeError.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                NoticeBanner(tone = NoticeTone.ERROR) {
                    Text(storeError)
                }
            }

            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(20.dp))

            // 5. Full-width prominent CTA section
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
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
                                text = stringResource(R.string.onboarding_save_and_sync),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Custom editorial semester-notebook and private-portal seal motif rendered in Compose Canvas.
 */
@Composable
private fun AcademicPortalMotif(
    colors: MsritianColors,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val sizeModifier = if (compact) {
        Modifier.size(width = 76.dp, height = 44.dp)
    } else {
        Modifier.size(width = 96.dp, height = 54.dp)
    }
    Canvas(
        modifier = modifier
            .then(sizeModifier)
            .clearAndSetSemantics {},
    ) {
        val w = size.width
        val h = size.height
        val stroke = 1.65.dp.toPx()
        val fineStroke = 1.15.dp.toPx()

        // Tonal architectural backdrop pill framing the open notebook and seal
        drawRoundRect(
            color = colors.accentContainer.copy(alpha = if (colors.isDark) 0.72f else 0.90f),
            topLeft = Offset(0f, h * 0.06f),
            size = Size(w * 0.92f, h * 0.88f),
            cornerRadius = CornerRadius(h * 0.44f),
            style = Fill,
        )
        drawRoundRect(
            color = colors.accent.copy(alpha = if (colors.isDark) 0.30f else 0.16f),
            topLeft = Offset(0f, h * 0.06f),
            size = Size(w * 0.92f, h * 0.88f),
            cornerRadius = CornerRadius(h * 0.44f),
            style = Stroke(width = 1.dp.toPx()),
        )

        // Open semester notebook spread (left/center)
        val folioCover = Path().apply {
            moveTo(w * 0.35f, h * 0.29f)
            cubicTo(w * 0.28f, h * 0.22f, w * 0.18f, h * 0.21f, w * 0.11f, h * 0.26f)
            lineTo(w * 0.11f, h * 0.76f)
            cubicTo(w * 0.18f, h * 0.71f, w * 0.28f, h * 0.72f, w * 0.35f, h * 0.79f)
            cubicTo(w * 0.42f, h * 0.72f, w * 0.52f, h * 0.71f, w * 0.59f, h * 0.76f)
            lineTo(w * 0.59f, h * 0.26f)
            cubicTo(w * 0.52f, h * 0.21f, w * 0.42f, h * 0.22f, w * 0.35f, h * 0.29f)
            close()
        }
        drawPath(
            path = folioCover,
            color = colors.surface.copy(alpha = if (colors.isDark) 0.92f else 0.96f),
            style = Fill,
        )
        drawPath(
            path = folioCover,
            color = colors.accent,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawLine(
            color = colors.accent,
            start = Offset(w * 0.35f, h * 0.29f),
            end = Offset(w * 0.35f, h * 0.79f),
            strokeWidth = fineStroke,
            cap = StrokeCap.Round,
        )

        // Ruled syllabus/ledger strokes on the left spread
        listOf(0.41f, 0.52f, 0.63f).forEachIndexed { index, yFrac ->
            val endX = if (index == 2) w * 0.27f else w * 0.30f
            drawLine(
                color = colors.accent.copy(alpha = 0.48f),
                start = Offset(w * 0.17f, h * yFrac),
                end = Offset(endX, h * yFrac),
                strokeWidth = fineStroke,
                cap = StrokeCap.Round,
            )
        }

        // Miniature attendance ring motif on the right spread
        val arcDiameter = h * 0.26f
        val arcTopLeft = Offset(w * 0.47f - arcDiameter / 2f, h * 0.51f - arcDiameter / 2f)
        drawArc(
            color = colors.accent.copy(alpha = 0.22f),
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = arcTopLeft,
            size = Size(arcDiameter, arcDiameter),
            style = Stroke(width = fineStroke, cap = StrokeCap.Round),
        )
        drawArc(
            color = colors.accent,
            startAngle = -90f,
            sweepAngle = 255f,
            useCenter = false,
            topLeft = arcTopLeft,
            size = Size(arcDiameter, arcDiameter),
            style = Stroke(width = fineStroke, cap = StrokeCap.Round),
        )

        // Subtle bridge rule connecting folio to private portal shield
        drawLine(
            color = colors.accent.copy(alpha = 0.42f),
            start = Offset(w * 0.61f, h * 0.50f),
            end = Offset(w * 0.67f, h * 0.50f),
            strokeWidth = fineStroke,
            cap = StrokeCap.Round,
        )

        // Verified private portal shield seal on the right
        val shield = Path().apply {
            moveTo(w * 0.80f, h * 0.21f)
            lineTo(w * 0.93f, h * 0.29f)
            lineTo(w * 0.93f, h * 0.51f)
            cubicTo(w * 0.93f, h * 0.66f, w * 0.87f, h * 0.76f, w * 0.80f, h * 0.81f)
            cubicTo(w * 0.73f, h * 0.76f, w * 0.67f, h * 0.66f, w * 0.67f, h * 0.51f)
            lineTo(w * 0.67f, h * 0.29f)
            close()
        }
        drawPath(
            path = shield,
            color = colors.surface,
            style = Fill,
        )
        drawPath(
            path = shield,
            color = colors.accent,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val check = Path().apply {
            moveTo(w * 0.745f, h * 0.515f)
            lineTo(w * 0.785f, h * 0.575f)
            lineTo(w * 0.86f, h * 0.44f)
        }
        drawPath(
            path = check,
            color = colors.accent,
            style = Stroke(width = fineStroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun CalendarPickerIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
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

@Composable
private fun ShieldLockIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.75.dp.toPx()
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.08f)
            lineTo(w * 0.85f, h * 0.22f)
            lineTo(w * 0.85f, h * 0.50f)
            cubicTo(w * 0.85f, h * 0.72f, w * 0.68f, h * 0.86f, w * 0.50f, h * 0.92f)
            cubicTo(w * 0.32f, h * 0.86f, w * 0.15f, h * 0.72f, w * 0.15f, h * 0.50f)
            lineTo(w * 0.15f, h * 0.22f)
            close()
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val check = Path().apply {
            moveTo(w * 0.36f, h * 0.52f)
            lineTo(w * 0.46f, h * 0.62f)
            lineTo(w * 0.65f, h * 0.41f)
        }
        drawPath(
            path = check,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
