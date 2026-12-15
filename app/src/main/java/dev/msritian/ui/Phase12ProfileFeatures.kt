package dev.msritian.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import dev.msritian.R
import dev.msritian.backup.BackupExportSummary
import dev.msritian.backup.BackupRestoreSummary
import dev.msritian.backup.LocalBackupEngine
import dev.msritian.data.Profile
import dev.msritian.data.SemesterHistorySummary
import dev.msritian.export.PdfExportSummary
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.widget.HomeWidgetManager
import dev.msritian.widget.HomeWidgetSnapshot
import dev.msritian.widget.buildHomeWidgetSnapshot
import dev.msritian.widget.formatHomeWidgetDisplayModel
import java.time.LocalDate
import java.time.LocalDateTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreviousSemesterBanner(
    active: Profile,
    semesterHistory: List<SemesterHistorySummary>,
    busy: Boolean,
    onSwitchSemester: (String) -> Unit,
    onOpenAllSemesters: () -> Unit,
) {
    val latest = remember(semesterHistory) {
        semesterHistory.maxByOrNull { it.profile.semester }?.profile
    } ?: return
    if (semesterHistory.size <= 1 || active.semester >= latest.semester) return

    val colors = MsritianTheme.colors
    NoticeBanner(
        tone = NoticeTone.ACCENT,
        announcePolitely = false,
        modifier = Modifier.testTag("previous_semester_banner"),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.semester_history_viewing_previous, active.semester),
                style = MsritianTheme.typography.captionMedium,
                color = colors.onAccentContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TertiaryButton(
                    onClick = { onSwitchSemester(latest.id) },
                    enabled = !busy,
                    hapticEnabled = true,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("previous_semester_switch_latest"),
                ) {
                    Text(stringResource(R.string.semester_history_switch_latest, latest.semester))
                }
                TertiaryButton(
                    onClick = onOpenAllSemesters,
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("previous_semester_open_all"),
                ) {
                    Text(stringResource(R.string.semester_history_all_action))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SemesterHistorySection(
    semesterHistory: List<SemesterHistorySummary>,
    busy: Boolean,
    onSwitchSemester: (String) -> Unit,
) {
    if (semesterHistory.isEmpty()) return
    SectionHeader(stringResource(R.string.semester_history_title))
    GroupedListCard(modifier = Modifier.testTag("semester_history_card")) {
        SemesterHistoryListRows(
            semesterHistory = semesterHistory,
            busy = busy,
            onSwitchSemester = onSwitchSemester,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SemesterHistoryListRows(
    semesterHistory: List<SemesterHistorySummary>,
    busy: Boolean,
    onSwitchSemester: (String) -> Unit,
) {
    val colors = MsritianTheme.colors
    semesterHistory.forEachIndexed { index, item ->
        if (index > 0) HairlineDivider(startIndent = 16.dp)
        val subtitle = buildList {
            item.profile.branch?.takeIf { it.isNotBlank() }?.let { add(it) }
            item.profile.section?.takeIf { it.isNotBlank() }?.let { add("Sec $it") }
            add("${item.courseCount} ${if (item.courseCount == 1) "course" else "courses"}")
            item.overallAttendance.overallPercent?.let { add("${number(it)}% att.") }
            if (item.totalCieCourses > 0) {
                add("${item.publishedCieCount}/${item.totalCieCourses} CIE")
            }
        }.joinToString(" · ")

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
                .testTag("semester_history_row_${item.profile.semester}")
                .then(
                    if (!item.isSelected) {
                        Modifier
                    } else {
                        Modifier.background(colors.highlight.copy(alpha = 0.55f))
                    },
                )
                .let { mod ->
                    mod.padding(0.dp)
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GroupedRow(
                title = stringResource(R.string.profile_semester_value, item.profile.semester),
                subtitle = subtitle,
                onClick = if (!item.isSelected && !busy) {
                    { onSwitchSemester(item.profile.id) }
                } else {
                    null
                },
                enabled = !busy,
                role = if (item.isSelected) null else Role.Button,
                trailing = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (item.isLatest && semesterHistory.size > 1) {
                            TagBadge(stringResource(R.string.semester_history_latest_badge))
                        }
                        if (item.isSelected) {
                            Surface(
                                shape = MsritianTheme.shapes.badge,
                                color = colors.accentContainer,
                                contentColor = colors.onAccentContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.semester_history_active_badge),
                                    style = MsritianTheme.typography.captionMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron),
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = colors.muted,
                            )
                        }
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SemesterSwitcherSheet(
    semesterHistory: List<SemesterHistorySummary>,
    busy: Boolean,
    onSwitchSemester: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MsritianTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.semester_history_sheet_title),
                    style = MsritianTheme.typography.title2,
                    color = colors.text,
                    modifier = Modifier.semantics { heading() },
                )
                TertiaryButton(onClick = onDismiss) {
                    Text(stringResource(R.string.portal_entry_close))
                }
            }
            Text(
                text = stringResource(R.string.semester_history_sheet_subtitle),
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )
            GroupedListCard {
                SemesterHistoryListRows(
                    semesterHistory = semesterHistory,
                    busy = busy,
                    onSwitchSemester = { id ->
                        onSwitchSemester(id)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
internal fun Phase12ToolsSection(
    state: DashboardState,
    semesterHistory: List<SemesterHistorySummary>,
    widgetDetailsEnabled: Boolean,
    busy: Boolean,
    onToggleWidgetDetails: (Boolean) -> Unit,
    onExportBackup: (Uri, CharArray, (Result<BackupExportSummary>) -> Unit) -> Unit,
    onRestoreBackup: (Uri, CharArray, (Result<BackupRestoreSummary>) -> Unit) -> Unit,
    onExportPdf: (Uri, String, Boolean, (Result<PdfExportSummary>) -> Unit) -> Unit,
) {
    if (state.account == null) return
    var showWidgetSheet by rememberSaveable { mutableStateOf(false) }
    var showBackupSheet by rememberSaveable { mutableStateOf(false) }
    var showPdfSheet by rememberSaveable { mutableStateOf(false) }

    SectionHeader(stringResource(R.string.profile_tools_title))
    GroupedListCard {
        GroupedRow(
            title = stringResource(R.string.profile_widget_row_title),
            subtitle = stringResource(
                if (widgetDetailsEnabled) R.string.profile_widget_state_visible
                else R.string.profile_widget_state_private,
            ),
            onClick = { showWidgetSheet = true },
            enabled = !busy,
            role = Role.Button,
            modifier = Modifier.testTag("profile_widget_row"),
            trailing = {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            },
        )
        HairlineDivider(startIndent = 16.dp)
        GroupedRow(
            title = stringResource(R.string.profile_backup_row_title),
            subtitle = stringResource(R.string.profile_backup_row_subtitle),
            onClick = { showBackupSheet = true },
            enabled = !busy,
            role = Role.Button,
            modifier = Modifier.testTag("profile_backup_row"),
            trailing = {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            },
        )
        HairlineDivider(startIndent = 16.dp)
        val activeProfile = state.profile
        GroupedRow(
            title = stringResource(R.string.profile_pdf_row_title),
            subtitle = if (activeProfile != null) {
                stringResource(R.string.profile_pdf_row_subtitle, activeProfile.semester)
            } else {
                stringResource(R.string.home_no_synced_semester)
            },
            onClick = if (activeProfile != null) {
                { showPdfSheet = true }
            } else {
                null
            },
            enabled = !busy && activeProfile != null,
            role = if (activeProfile != null) Role.Button else null,
            modifier = Modifier.testTag("profile_pdf_row"),
            trailing = {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            },
        )
    }

    if (showWidgetSheet) {
        HomeWidgetConfigSheet(
            state = state,
            widgetDetailsEnabled = widgetDetailsEnabled,
            busy = busy,
            onToggleWidgetDetails = onToggleWidgetDetails,
            onDismiss = { showWidgetSheet = false },
        )
    }
    if (showBackupSheet) {
        BackupRestoreSheet(
            hasSyncedSemesters = semesterHistory.isNotEmpty(),
            busy = busy,
            onExportBackup = onExportBackup,
            onRestoreBackup = onRestoreBackup,
            onDismiss = { showBackupSheet = false },
        )
    }
    if (showPdfSheet && state.profile != null) {
        PdfExportSheet(
            state = state,
            semesterHistory = semesterHistory,
            busy = busy,
            onExportPdf = onExportPdf,
            onDismiss = { showPdfSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeWidgetConfigSheet(
    state: DashboardState,
    widgetDetailsEnabled: Boolean,
    busy: Boolean,
    onToggleWidgetDetails: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MsritianTheme.colors
    val clock = PortalSyncEnvironment.clock()
    val previewSnapshot = remember(state, widgetDetailsEnabled) {
        buildHomeWidgetSnapshot(
            accountId = state.account?.id,
            accountLockedOrError = state.accountLoadError,
            detailsOptedIn = widgetDetailsEnabled,
            profiles = state.profiles,
            selectedProfileId = state.profile?.id,
            courses = state.courses,
            timetable = state.timetable,
            plans = state.plans,
            today = LocalDate.now(clock),
            now = LocalDateTime.now(clock),
        )
    }
    val previewDisplay = remember(previewSnapshot) {
        formatHomeWidgetDisplayModel(previewSnapshot)
    }
    var pinFeedback by remember { mutableStateOf<String?>(null) }
    val pinUnsupportedMsg = stringResource(R.string.widget_sheet_pin_unsupported)
    val pinRequestedMsg = stringResource(R.string.widget_sheet_pin_requested)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.widget_sheet_title),
                    style = MsritianTheme.typography.title2,
                    color = colors.text,
                    modifier = Modifier.semantics { heading() },
                )
                TertiaryButton(onClick = onDismiss) {
                    Text(stringResource(R.string.portal_entry_close))
                }
            }

            GroupedCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
                        .clip(MsritianTheme.shapes.small)
                        .toggleable(
                            value = widgetDetailsEnabled,
                            enabled = !busy,
                            role = Role.Switch,
                            onValueChange = onToggleWidgetDetails,
                        )
                        .testTag("widget_privacy_switch")
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.widget_sheet_privacy_title),
                        style = MsritianTheme.typography.headline,
                        color = colors.text,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = widgetDetailsEnabled,
                        onCheckedChange = null,
                        enabled = !busy,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.muted,
                            uncheckedTrackColor = colors.controls,
                            uncheckedBorderColor = colors.input,
                        ),
                    )
                }
                Text(
                    text = stringResource(R.string.widget_sheet_privacy_body),
                    style = MsritianTheme.typography.caption,
                    color = colors.muted,
                )
            }

            Text(
                text = stringResource(R.string.widget_sheet_preview_label),
                style = MsritianTheme.typography.captionMedium,
                color = colors.muted,
            )
            GroupedCard(
                modifier = Modifier.testTag("widget_preview_card"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = previewDisplay.headerLabel,
                        style = MsritianTheme.typography.captionMedium,
                        color = colors.muted,
                    )
                    Surface(
                        shape = MsritianTheme.shapes.badge,
                        color = colors.accentContainer,
                        contentColor = colors.onAccentContainer,
                    ) {
                        Text(
                            text = previewDisplay.badgeText,
                            style = MsritianTheme.typography.micro,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Text(
                    text = previewDisplay.primaryText,
                    style = MsritianTheme.typography.numericTitle,
                    color = colors.text,
                )
                Text(
                    text = previewDisplay.secondaryText,
                    style = MsritianTheme.typography.caption,
                    color = colors.muted,
                )
                Text(
                    text = previewDisplay.footerText,
                    style = MsritianTheme.typography.micro,
                    color = colors.muted,
                )
            }

            pinFeedback?.let { msg ->
                NoticeBanner(tone = NoticeTone.INFO) { Text(msg) }
            }

            PrimaryButton(
                onClick = {
                    val requested = HomeWidgetManager.canRequestPin(context) &&
                        HomeWidgetManager.requestPinWidget(context)
                    pinFeedback = if (requested) pinRequestedMsg else pinUnsupportedMsg
                },
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("widget_pin_button"),
            ) {
                Text(stringResource(R.string.widget_sheet_pin_action))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackupRestoreSheet(
    hasSyncedSemesters: Boolean,
    busy: Boolean,
    onExportBackup: (Uri, CharArray, (Result<BackupExportSummary>) -> Unit) -> Unit,
    onRestoreBackup: (Uri, CharArray, (Result<BackupRestoreSummary>) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MsritianTheme.colors
    // Never store passphrases in rememberSaveable.
    var exportPass by remember { mutableStateOf("") }
    var exportConfirm by remember { mutableStateOf("") }
    var restorePass by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var statusTone by remember { mutableStateOf<NoticeTone?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            exportPass = ""
            exportConfirm = ""
            restorePass = ""
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val passChars = exportPass.toCharArray()
        val confirmChars = exportConfirm.toCharArray()
        exportPass = ""
        exportConfirm = ""
        val validationError = runCatching {
            LocalBackupEngine.validateNewPassphrase(passChars, confirmChars)
        }.exceptionOrNull()
        confirmChars.fill('\u0000')
        if (validationError != null) {
            passChars.fill('\u0000')
            statusTone = NoticeTone.ERROR
            statusText = validationError.message
            return@rememberLauncherForActivityResult
        }
        working = true
        statusText = null
        onExportBackup(uri, passChars) { result ->
            working = false
            result.onSuccess { summary ->
                statusTone = NoticeTone.SUCCESS
                statusText = "Saved encrypted backup (${summary.semesterCount} semesters, ${summary.courseCount} courses)."
            }.onFailure { err ->
                statusTone = NoticeTone.ERROR
                statusText = err.message ?: "Could not create backup."
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val passChars = restorePass.toCharArray()
        restorePass = ""
        if (passChars.isEmpty()) {
            statusTone = NoticeTone.ERROR
            statusText = "Enter the backup passphrase before selecting a file."
            return@rememberLauncherForActivityResult
        }
        working = true
        statusText = null
        onRestoreBackup(uri, passChars) { result ->
            working = false
            result.onSuccess { summary ->
                statusTone = NoticeTone.SUCCESS
                statusText = "Restored ${summary.semestersRestored} semester(s): " +
                    "${summary.coursesAdded} added, ${summary.coursesUpdated} updated, ${summary.coursesPreserved} preserved."
            }.onFailure { err ->
                statusTone = NoticeTone.ERROR
                statusText = err.message ?: "Could not restore backup."
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!working) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.backup_sheet_title),
                    style = MsritianTheme.typography.title2,
                    color = colors.text,
                    modifier = Modifier.semantics { heading() },
                )
                TertiaryButton(onClick = onDismiss, enabled = !working) {
                    Text(stringResource(R.string.portal_entry_close))
                }
            }

            NoticeBanner(tone = NoticeTone.INFO, announcePolitely = false) {
                Text(stringResource(R.string.backup_sheet_privacy_body), style = MsritianTheme.typography.caption)
            }

            statusText?.let { msg ->
                NoticeBanner(tone = statusTone ?: NoticeTone.INFO) {
                    Text(msg)
                }
            }

            GroupedCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.backup_export_section),
                    style = MsritianTheme.typography.headline,
                    color = colors.text,
                )
                AppTextField(
                    value = exportPass,
                    onValueChange = { exportPass = it.take(LocalBackupEngine.MAX_PASSPHRASE_LENGTH) },
                    enabled = !busy && !working && hasSyncedSemesters,
                    label = { Text(stringResource(R.string.backup_passphrase_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.testTag("backup_export_passphrase"),
                )
                AppTextField(
                    value = exportConfirm,
                    onValueChange = { exportConfirm = it.take(LocalBackupEngine.MAX_PASSPHRASE_LENGTH) },
                    enabled = !busy && !working && hasSyncedSemesters,
                    label = { Text(stringResource(R.string.backup_passphrase_confirm_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.testTag("backup_export_confirm"),
                )
                PrimaryButton(
                    onClick = {
                        val p = exportPass.toCharArray()
                        val c = exportConfirm.toCharArray()
                        val err = runCatching { LocalBackupEngine.validateNewPassphrase(p, c) }.exceptionOrNull()
                        p.fill('\u0000')
                        c.fill('\u0000')
                        if (err != null) {
                            statusTone = NoticeTone.ERROR
                            statusText = err.message
                        } else {
                            statusText = null
                            val dateStamp = LocalDate.now(PortalSyncEnvironment.clock()).toString()
                            createBackupLauncher.launch("msritian-backup-$dateStamp.msritian")
                        }
                    },
                    enabled = !busy && !working && hasSyncedSemesters,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_export_button"),
                ) {
                    Text(
                        if (working) stringResource(R.string.backup_working)
                        else stringResource(R.string.backup_export_action),
                    )
                }
            }

            GroupedCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.backup_restore_section),
                    style = MsritianTheme.typography.headline,
                    color = colors.text,
                )
                AppTextField(
                    value = restorePass,
                    onValueChange = { restorePass = it.take(LocalBackupEngine.MAX_PASSPHRASE_LENGTH) },
                    enabled = !busy && !working,
                    label = { Text(stringResource(R.string.backup_restore_passphrase_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.testTag("backup_restore_passphrase"),
                )
                SecondaryButton(
                    onClick = {
                        if (restorePass.isEmpty()) {
                            statusTone = NoticeTone.ERROR
                            statusText = "Enter the backup passphrase first."
                        } else {
                            statusText = null
                            openBackupLauncher.launch(arrayOf("*/*"))
                        }
                    },
                    enabled = !busy && !working,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_restore_button"),
                ) {
                    Text(stringResource(R.string.backup_restore_action))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PdfExportSheet(
    state: DashboardState,
    semesterHistory: List<SemesterHistorySummary>,
    busy: Boolean,
    onExportPdf: (Uri, String, Boolean, (Result<PdfExportSummary>) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MsritianTheme.colors
    val availableSemesters = remember(semesterHistory, state.profile) {
        if (semesterHistory.isNotEmpty()) semesterHistory.map { it.profile }
        else listOfNotNull(state.profile)
    }
    var selectedProfileId by rememberSaveable(state.profile?.id) {
        mutableStateOf(state.profile?.id ?: availableSemesters.firstOrNull()?.id.orEmpty())
    }
    val targetProfile = availableSemesters.firstOrNull { it.id == selectedProfileId }
        ?: state.profile
        ?: return

    // Privacy default: USN excluded unless student explicitly opts in.
    var includeUsn by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var statusTone by remember { mutableStateOf<NoticeTone?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }

    val createPdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        working = true
        statusText = null
        savedUri = null
        onExportPdf(uri, targetProfile.id, includeUsn) { result ->
            working = false
            result.onSuccess { summary ->
                savedUri = uri
                statusTone = NoticeTone.SUCCESS
                statusText = "Saved Semester ${summary.semester} PDF (${summary.courseCount} courses, ${summary.pageCount} page(s))."
            }.onFailure { err ->
                statusTone = NoticeTone.ERROR
                statusText = err.message ?: "Could not save PDF report."
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!working) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.pdf_sheet_title),
                    style = MsritianTheme.typography.title2,
                    color = colors.text,
                    modifier = Modifier.semantics { heading() },
                )
                TertiaryButton(onClick = onDismiss, enabled = !working) {
                    Text(stringResource(R.string.portal_entry_close))
                }
            }

            Text(
                text = stringResource(R.string.pdf_sheet_body),
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )

            if (availableSemesters.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.pdf_semester_label),
                        style = MsritianTheme.typography.captionMedium,
                        color = colors.muted,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        availableSemesters.forEach { prof ->
                            val selected = prof.id == targetProfile.id
                            FilterChip(
                                selected = selected,
                                enabled = !busy && !working,
                                onClick = { selectedProfileId = prof.id },
                                modifier = Modifier.heightIn(min = MsritianButtonDefaults.MinTouchHeight),
                                shape = MsritianTheme.shapes.small,
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = colors.surface,
                                    labelColor = colors.text,
                                    selectedContainerColor = colors.accentContainer,
                                    selectedLabelColor = colors.onAccentContainer,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = !busy && !working,
                                    selected = selected,
                                    borderColor = colors.input,
                                    selectedBorderColor = colors.accent,
                                ),
                                label = { Text("Sem ${prof.semester}") },
                            )
                        }
                    }
                }
            }

            GroupedCard(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
                        .clip(MsritianTheme.shapes.small)
                        .toggleable(
                            value = includeUsn,
                            enabled = !busy && !working,
                            role = Role.Switch,
                            onValueChange = { includeUsn = it },
                        )
                        .testTag("pdf_include_usn_switch")
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.pdf_include_usn_label),
                            style = MsritianTheme.typography.headline,
                            color = colors.text,
                        )
                        Text(
                            text = stringResource(R.string.pdf_include_usn_hint),
                            style = MsritianTheme.typography.caption,
                            color = colors.muted,
                        )
                    }
                    Switch(
                        checked = includeUsn,
                        onCheckedChange = null,
                        enabled = !busy && !working,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.muted,
                            uncheckedTrackColor = colors.controls,
                            uncheckedBorderColor = colors.input,
                        ),
                    )
                }
            }

            statusText?.let { msg ->
                NoticeBanner(tone = statusTone ?: NoticeTone.INFO) {
                    Text(msg)
                }
            }

            PrimaryButton(
                onClick = {
                    createPdfLauncher.launch("MSRITian-Semester-${targetProfile.semester}.pdf")
                },
                enabled = !busy && !working,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_save_button"),
            ) {
                Text(
                    if (working) stringResource(R.string.pdf_working)
                    else stringResource(R.string.pdf_save_action),
                )
            }

            savedUri?.let { uri ->
                val noViewerText = stringResource(R.string.pdf_no_viewer)
                SecondaryButton(
                    onClick = {
                        val viewIntent = Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri, "application/pdf")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        try {
                            context.startActivity(viewIntent)
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(context, noViewerText, Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = !working,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_open_saved_button"),
                ) {
                    Text(stringResource(R.string.pdf_open_saved_action))
                }
            }
        }
    }
}
