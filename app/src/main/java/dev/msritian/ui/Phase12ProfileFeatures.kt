package dev.msritian.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import dev.msritian.data.rememberSmartTimetableOverrides
import dev.msritian.export.PdfExportSummary
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.widget.HomeWidgetManager
import dev.msritian.widget.buildHomeWidgetSnapshot
import dev.msritian.widget.buildTodoWidgetSnapshot
import dev.msritian.widget.formatHomeWidgetDisplayModel
import java.time.LocalDate
import java.time.LocalDateTime

internal fun launchDocumentPicker(
    onMissingProvider: () -> Unit,
    launch: () -> Unit,
): Boolean = try {
    launch()
    true
} catch (_: ActivityNotFoundException) {
    onMissingProvider()
    false
} catch (_: SecurityException) {
    onMissingProvider()
    false
}

internal fun dismissWidgetSheet(
    tour: TourStage?,
    clearLocalSheet: () -> Unit,
) {
    clearLocalSheet()
    if (tour != null && tour.step == QuickTourStep.WIDGET && !tour.entering && !tour.leaving) {
        tour.leaving = true
    }
}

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
    GroupedSheet(stringResource(R.string.semester_history_sheet_title), dismiss = onDismiss) {
        SheetGroup(footer = stringResource(R.string.semester_history_sheet_subtitle)) {
            SemesterHistoryListRows(semesterHistory, busy) { id ->
                onSwitchSemester(id)
                onDismiss()
            }
        }
    }
}

@Composable
internal fun Phase12ToolsSection(
    state: DashboardState,
    semesterHistory: List<SemesterHistorySummary>,
    busy: Boolean,
    onExportBackup: (Uri, CharArray, (Result<BackupExportSummary>) -> Unit) -> Unit,
    onRestoreBackup: (Uri, CharArray, (Result<BackupRestoreSummary>) -> Unit) -> Unit,
    onExportPdf: (Uri, String, Boolean, (Result<PdfExportSummary>) -> Unit) -> Unit,
) {
    if (state.account == null) return
    var showWidgetSheet by rememberSaveable { mutableStateOf(false) }
    var showBackupSheet by rememberSaveable { mutableStateOf(false) }
    var showPdfSheet by rememberSaveable { mutableStateOf(false) }

    GroupedListCard {
        GroupedRow(
            title = stringResource(R.string.profile_widget_row_title),
            subtitle = stringResource(R.string.profile_widget_state_visible),
            onClick = { showWidgetSheet = true },
            enabled = !busy,
            role = Role.Button,
            modifier = Modifier.tourEntry(QuickTourStep.WIDGET).testTag("profile_widget_row"),
        )
        HairlineDivider(startIndent = 16.dp)
        GroupedRow(
            title = stringResource(R.string.profile_backup_row_title),
            subtitle = stringResource(R.string.profile_backup_row_subtitle),
            onClick = { showBackupSheet = true },
            enabled = !busy,
            role = Role.Button,
            modifier = Modifier.testTag("profile_backup_row"),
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
        )
        DownloadedPdfsRow(!busy)
    }

    val widgetTour = LocalTour.current?.takeIf { it.step == QuickTourStep.WIDGET && !it.entering }
    if (showWidgetSheet || widgetTour != null) {
        HomeWidgetConfigSheet(
            state = state,
            busy = busy,
            onDismiss = {
                dismissWidgetSheet(widgetTour) { showWidgetSheet = false }
            },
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

private enum class HomeWidgetPreviewKind { TIMETABLE, TODO }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeWidgetConfigSheet(
    state: DashboardState,
    busy: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MsritianTheme.colors
    val clock = PortalSyncEnvironment.clock()
    var selectedKind by rememberSaveable { mutableStateOf(HomeWidgetPreviewKind.TIMETABLE) }
    val smartOverrides = rememberSmartTimetableOverrides(state.profile?.id)
    val previewSnapshot = remember(state, smartOverrides) {
        val labBatch = context.getSharedPreferences("home_display", android.content.Context.MODE_PRIVATE)
            .getString("lab_batch_${state.profile?.id}", null)
        buildHomeWidgetSnapshot(
            accountId = state.account?.id,
            accountLockedOrError = state.accountLoadError,
            profiles = state.profiles,
            selectedProfileId = state.profile?.id,
            courses = state.courses,
            timetable = dev.msritian.data.homeBatchEntries(state.timetable, labBatch),
            plans = state.plans,
            today = LocalDate.now(clock),
            now = LocalDateTime.now(clock),
            overrides = smartOverrides,
            zoneId = clock.zone,
        )
    }
    val previewDisplay = remember(previewSnapshot) {
        formatHomeWidgetDisplayModel(previewSnapshot)
    }
    val todoPreviewSnapshot = remember(state) {
        buildTodoWidgetSnapshot(
            accountId = state.account?.id,
            accountLockedOrError = state.accountLoadError,
            profiles = state.profiles,
            selectedProfileId = state.profile?.id,
            courses = state.courses,
            plans = state.plans,
            today = LocalDate.now(clock),
        )
    }
    var pinFeedback by remember { mutableStateOf<String?>(null) }
    val timetableTabLabel = stringResource(R.string.widget_sheet_tab_timetable)
    val todoTabLabel = stringResource(R.string.widget_sheet_tab_todo)
    val pinUnsupportedMsg = stringResource(R.string.widget_sheet_pin_unsupported)
    val todoPinUnsupportedMsg = stringResource(R.string.todo_widget_sheet_pin_unsupported)
    val pinRequestedMsg = stringResource(R.string.widget_sheet_pin_requested)

    GroupedSheet(
        title = stringResource(R.string.profile_widget_row_title),
        dismiss = onDismiss,
        action = stringResource(R.string.widget_sheet_pin_action),
        actionEnabled = !busy,
        actionTag = "widget_pin_button",
        doneOnLeft = true,
        onAction = {
            val requested = HomeWidgetManager.canRequestPin(context) && when (selectedKind) {
                HomeWidgetPreviewKind.TIMETABLE -> HomeWidgetManager.requestPinWidget(context)
                HomeWidgetPreviewKind.TODO -> HomeWidgetManager.requestPinTodoWidget(context)
            }
            pinFeedback = when {
                requested -> pinRequestedMsg
                selectedKind == HomeWidgetPreviewKind.TODO -> todoPinUnsupportedMsg
                else -> pinUnsupportedMsg
            }
        },
        tour = QuickTourStep.WIDGET,
    ) {
        SheetGroup(modifier = Modifier.tourAnchor(QuickTourStep.WIDGET).testTag("widget_kind_selector")) {
            HomeWidgetPreviewKind.entries.forEachIndexed { index, kind ->
                if (index > 0) SheetDivider()
                val chosen = selectedKind == kind
                SheetRow(
                    if (kind == HomeWidgetPreviewKind.TIMETABLE) timetableTabLabel else todoTabLabel,
                    modifier = Modifier.selectable(
                        selected = chosen,
                        enabled = !busy,
                        role = Role.RadioButton,
                        onClick = tactileClick { selectedKind = kind; pinFeedback = null },
                    ),
                    enabled = !busy,
                    trailing = {
                        if (chosen) Icon(painterResource(R.drawable.ic_sheet_check), null,
                            Modifier.size(18.dp), tint = colors.accentText)
                    },
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.widget_sheet_preview_label), Modifier.padding(start = 12.dp),
                style = MsritianTheme.typography.captionMedium, color = colors.textSecondary)
            key(selectedKind) {
                androidx.compose.ui.viewinterop.AndroidView(
                    modifier = Modifier.fillMaxWidth().height(204.dp).testTag("widget_preview_card"),
                    factory = { android.widget.FrameLayout(it) },
                    update = { parent ->
                        when (selectedKind) {
                            HomeWidgetPreviewKind.TIMETABLE -> HomeWidgetManager.applyPreview(parent, previewDisplay)
                            HomeWidgetPreviewKind.TODO -> HomeWidgetManager.applyTodoPreview(parent, todoPreviewSnapshot)
                        }
                    },
                )
            }

        }
        pinFeedback?.let { NoticeBanner(tone = NoticeTone.INFO) { Text(it) } }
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
    val noFilePickerExportMsg = stringResource(R.string.backup_no_file_picker_export)
    val noFilePickerRestoreMsg = stringResource(R.string.backup_no_file_picker_restore)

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

    var pendingRestore by remember { mutableStateOf<Uri?>(null) }
    val openBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> pendingRestore = uri }

    fun restore(uri: Uri) {
        val passChars = restorePass.toCharArray()
        restorePass = ""
        if (passChars.isEmpty()) {
            statusTone = NoticeTone.ERROR
            statusText = "Enter the backup passphrase before selecting a file."
            return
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

    GroupedSheet(
        title = stringResource(R.string.backup_sheet_title),
        dismiss = { if (!working) onDismiss() },
        closeEnabled = !working,
        secure = true,
        trailingDismiss = true,
    ) {
        val canExport = !busy && !working && hasSyncedSemesters
        val password = KeyboardOptions(
            keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done,
        )
        statusText?.let { NoticeBanner(tone = statusTone ?: NoticeTone.INFO) { Text(it) } }
        SheetGroup(footer = stringResource(R.string.backup_export_note)) {
            SheetField(
                exportPass, { exportPass = it.take(LocalBackupEngine.MAX_PASSPHRASE_LENGTH) },
                stringResource(R.string.backup_passphrase_label), Modifier.testTag("backup_export_passphrase"),
                enabled = canExport, keyboardOptions = password.copy(imeAction = ImeAction.Next),
                visualTransformation = PasswordVisualTransformation(),
            )
            SheetDivider()
            SheetField(
                exportConfirm, { exportConfirm = it.take(LocalBackupEngine.MAX_PASSPHRASE_LENGTH) },
                stringResource(R.string.backup_passphrase_confirm_label), Modifier.testTag("backup_export_confirm"),
                enabled = canExport, keyboardOptions = password, visualTransformation = PasswordVisualTransformation(),
            )
            SheetDivider()
            SheetRow(
                stringResource(if (working) R.string.backup_working else R.string.backup_export_action),
                modifier = Modifier.testTag("backup_export_button"), enabled = canExport, action = true,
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
                        launchDocumentPicker(
                            onMissingProvider = {
                                statusTone = NoticeTone.ERROR
                                statusText = noFilePickerExportMsg
                            },
                        ) {
                            createBackupLauncher.launch("msritian-backup-$dateStamp.msritian")
                        }
                    }
                },
            )
        }
        SheetGroup(footer = stringResource(R.string.backup_restore_note)) {
            SheetField(
                restorePass, { restorePass = it.take(LocalBackupEngine.MAX_PASSPHRASE_LENGTH) },
                stringResource(R.string.backup_restore_passphrase_label), Modifier.testTag("backup_restore_passphrase"),
                enabled = !busy && !working, keyboardOptions = password, visualTransformation = PasswordVisualTransformation(),
            )
            SheetDivider()
            SheetRow(
                stringResource(R.string.backup_restore_action),
                modifier = Modifier.testTag("backup_restore_button"), enabled = !busy && !working,
                destructive = true,
                onClick = {
                    if (restorePass.isEmpty()) {
                        statusTone = NoticeTone.ERROR
                        statusText = "Enter the backup passphrase first."
                    } else {
                        statusText = null
                        launchDocumentPicker(
                            onMissingProvider = {
                                statusTone = NoticeTone.ERROR
                                statusText = noFilePickerRestoreMsg
                            },
                        ) {
                            openBackupLauncher.launch(arrayOf("*/*"))
                        }
                    }
                },
            )
        }
        pendingRestore?.let { uri ->
            AppAlertDialog(
                onDismissRequest = { pendingRestore = null },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn),
                title = { Text("Restore this backup?") },
                text = { Text("This can overwrite matching academic records on this device. Local plans and class changes are kept.") },
                confirmButton = {
                    DialogAction(destructive = true, enabled = !busy && !working, onClick = { pendingRestore = null; restore(uri) }) {
                        Text("Restore")
                    }
                },
                dismissButton = { DialogAction(onClick = { pendingRestore = null }) { Text("Cancel") } },
            )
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
    val noFilePickerPdfMsg = stringResource(R.string.pdf_no_file_picker_export)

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

    GroupedSheet(
        title = stringResource(R.string.pdf_sheet_title),
        dismiss = { if (!working) onDismiss() },
        closeEnabled = !working,
        action = stringResource(R.string.pdf_save_action),
        actionEnabled = !busy && !working,
        actionTag = "pdf_save_button",
        onAction = {
            statusText = null
            launchDocumentPicker(
                onMissingProvider = {
                    statusTone = NoticeTone.ERROR
                    statusText = noFilePickerPdfMsg
                },
            ) {
                createPdfLauncher.launch("MSRITian-Semester-${targetProfile.semester}.pdf")
            }
        },
    ) {
        val enabled = !busy && !working
        SheetGroup(footer = stringResource(R.string.pdf_sheet_body) + " " + stringResource(R.string.pdf_include_usn_hint)) {
            val label = stringResource(R.string.pdf_semester_label)
            if (availableSemesters.size > 1) {
                SheetMenu(label, targetProfile.semester.toString(), enabled,
                    availableSemesters.map { "Semester ${it.semester}" },
                    availableSemesters.indexOfFirst { it.id == targetProfile.id },
                ) {
                    selectedProfileId = availableSemesters[it].id
                    savedUri = null
                    statusText = null
                }
            } else SheetRow(label, value = targetProfile.semester.toString())
            SheetDivider()
            SheetRow(
                stringResource(R.string.pdf_include_usn_label),
                modifier = Modifier.toggleable(
                    value = includeUsn, enabled = enabled, role = Role.Switch,
                    onValueChange = tactileToggle {
                        includeUsn = it
                        savedUri = null
                        statusText = null
                    },
                ).testTag("pdf_include_usn_switch"),
                enabled = enabled,
                trailing = {
                    Switch(
                        checked = includeUsn, onCheckedChange = null, enabled = enabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.muted, uncheckedTrackColor = colors.controls,
                            uncheckedBorderColor = colors.textSecondary,
                            disabledUncheckedBorderColor = colors.textSecondary.copy(alpha = .55f),
                        ),
                    )
                },
            )
        }
        if (working) Text(stringResource(R.string.pdf_working), color = colors.textSecondary)
        statusText?.let { NoticeBanner(tone = statusTone ?: NoticeTone.INFO) { Text(it) } }
        savedUri?.let { uri ->
            val noViewerText = stringResource(R.string.pdf_no_viewer)
            SheetGroup {
                SheetRow(
                    stringResource(R.string.pdf_open_saved_action),
                    modifier = Modifier.testTag("pdf_open_saved_button"), enabled = !working, action = true,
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
                )
            }
        }
    }
}
