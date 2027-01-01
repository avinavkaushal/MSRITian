package dev.msritian.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.Locale as ComposeLocale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import dev.msritian.R
import dev.msritian.backup.BackupExportSummary
import dev.msritian.backup.BackupRestoreSummary
import dev.msritian.credits.ProfileGpa
import dev.msritian.data.MarksScenario
import dev.msritian.data.SemesterHistorySummary
import dev.msritian.export.PdfExportSummary
import dev.msritian.portal.PortalSyncEnvironment
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun ProfileScreen(
    state: DashboardState,
    today: LocalDate,
    error: String?,
    onOpenSettings: () -> Unit,
    showSyncAgain: Boolean = false,
    syncAgainEnabled: Boolean = false,
    syncing: Boolean = false,
    onSyncAgain: () -> Unit = {},
    marksMethod: MarksScenario?,
    onMarksMethod: (MarksScenario?) -> Unit,
    attendanceTarget: Int,
    labBatch: String?,
    onTarget: (Int) -> Unit,
    onBatch: (String?) -> Unit,
) {
    val colors = MsritianTheme.colors
    if (LocalPageControls.current == null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).largeHeaderTitle()) { Title(stringResource(R.string.profile_title)) }
        HeaderActions {
            val gear = remember { MutableInteractionSource() }
            val pressed by gear.collectIsPressedAsState()
            val stage = LocalTour.current
            val previewPress = stage?.step == QuickTourStep.SYNC && stage.tap.value in 0.2f..0.7f
            val angle by animateFloatAsState(if (pressed || previewPress) 32f else 0f, tween(90), label = "Gear press")
            IconButton(modifier = Modifier.tourEntry(QuickTourStep.SYNC), onClick = tactileClick(onOpenSettings), interactionSource = gear) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.profile_settings_title),
                    modifier = Modifier.rotate(angle), tint = colors.accentText)
            }
        }
    }
    if (error != null) ErrorText(error)

    val account = state.account
    if (account != null) {
        val locale = ComposeLocale.current.platformLocale
        val syncedName = activeAccountDisplayName(account, state.profile, state.profiles)
        val name = syncedName?.let { formatProfileName(it, locale) }
        val semester = state.profile?.semester?.let { stringResource(R.string.profile_semester_value, it) }
        val section = state.profile?.section?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { stringResource(R.string.profile_section_name, it) }
        val branch = state.profile?.branch?.trim()?.takeIf { it.isNotEmpty() }
        val academicContext = listOfNotNull(branch, semester, section).joinToString(" · ")

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            GroupedCard(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(resolveProfileDisplayName(account.usn, name),
                    Modifier.testTag("profile_display_name"), style = MsritianTheme.typography.title2, color = colors.text)
                if (name != null) {
                    Text(account.usn, Modifier.testTag("profile_usn_value"),
                        style = MsritianTheme.typography.bodySecondary, color = colors.muted)
                }
                if (academicContext.isNotEmpty()) {
                    Text(academicContext, Modifier.testTag("profile_branch_value"),
                        style = MsritianTheme.typography.caption, color = colors.muted)
                }
            }
            Text(
                profileLastSyncLabel(state.lastSyncAt, today, locale),
                Modifier.padding(start = 4.dp).testTag("profile_last_sync_value"),
                style = MsritianTheme.typography.caption,
                color = colors.muted,
            )
        }
        ProfileGpa(state.profile?.id)
        Column(Modifier.tourAnchor(QuickTourStep.PROFILE), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ProfilePreferences(state, attendanceTarget, labBatch, onTarget, onBatch, marksMethod, onMarksMethod)
        }
    }
    if (showSyncAgain) {
        GroupedCard(onClick = onSyncAgain, enabled = syncAgainEnabled,
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.testTag("profile_sync_again")) {
            Row(Modifier.fillMaxWidth().heightIn(min = MsritianButtonDefaults.MinTouchHeight).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically) {
                if (syncing) CircularProgressIndicator(Modifier.size(15.dp), color = colors.muted, strokeWidth = 2.dp)
                Text(
                    stringResource(if (syncing) R.string.profile_syncing else R.string.profile_sync_again),
                    style = MsritianTheme.typography.action,
                    color = if (syncAgainEnabled) colors.accentText else colors.muted,
                )
            }
        }
    }
    if (state.accountLoadError) {
        Text(
            stringResource(R.string.profile_locked_subtitle),
            Modifier.fillMaxWidth().padding(vertical = 24.dp),
            style = MsritianTheme.typography.bodySecondary,
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

private val nameWords = Regex("""\p{L}[\p{L}\p{M}]*""")

internal fun formatProfileName(name: String, locale: Locale): String = nameWords.replace(name) { match ->
    val word = match.value
    val cased = if (word.any(Char::isLowerCase)) word else word.lowercase(locale)
    cased.replaceFirstChar { it.titlecase(locale) }
}

@Composable
private fun profileLastSyncLabel(millis: Long?, today: LocalDate, locale: Locale): String {
    if (millis == null) return stringResource(R.string.profile_last_sync_never)
    val zone = PortalSyncEnvironment.clock().zone
    val sync = Instant.ofEpochMilli(millis).atZone(zone)
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(sync)
    return when (sync.toLocalDate()) {
        today -> stringResource(R.string.profile_last_sync_today, time)
        today.minusDays(1) -> stringResource(R.string.profile_last_sync_yesterday, time)
        else -> {
            val date = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(locale).format(sync)
            stringResource(R.string.profile_last_sync_label, date)
        }
    }
}

@Composable
internal fun ProfileSettingsScreen(
    state: DashboardState,
    semesterHistory: List<SemesterHistorySummary>,
    busy: Boolean,
    error: String?,
    onBack: () -> Unit,
    onAppearance: (Appearance, Offset) -> Unit,
    onAccent: (AccentColor) -> Unit,
    onReplayTour: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleReminders: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onDismissReminderHint: () -> Unit,
    onExportBackup: (Uri, CharArray, (Result<BackupExportSummary>) -> Unit) -> Unit,
    onRestoreBackup: (Uri, CharArray, (Result<BackupRestoreSummary>) -> Unit) -> Unit,
    onExportPdf: (Uri, String, Boolean, (Result<PdfExportSummary>) -> Unit) -> Unit,
    onRetryAccount: () -> Unit,
    onEditLogin: () -> Unit,
    onSignOut: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val context = LocalContext.current
    val account = state.account
    var confirmSignOut by remember { mutableStateOf(false) }

    if (LocalPageControls.current == null) DetailPageHeader(stringResource(R.string.profile_title), stringResource(R.string.profile_settings_title),
        "Back to Profile", onBack) {
        ThemeShortcut(colors.isDark, !busy, onAppearance)
    }
    if (error != null) ErrorText(error)

    SettingsSection(stringResource(R.string.profile_appearance_title)) {
        val centers = remember { mutableMapOf<Appearance, Offset>() }
        SegmentedControl(
            items = Appearance.entries,
            trackColor = colors.control,
            selected = state.appearance,
            onSelect = { mode ->
                if (mode != state.appearance) onAppearance(mode, centers[mode] ?: Offset.Unspecified)
            },
            itemModifier = { mode ->
                Modifier.onGloballyPositioned { centers[mode] = it.boundsInRoot().center }
            },
            label = { it.label },
            enabled = !busy,
            role = Role.RadioButton,
            fitLabels = true,
        )
        Box(Modifier.padding(top = 6.dp)) { AccentPicker(state.accent, enabled = !busy, onSelect = onAccent) }
    }
    if (account != null) {
        SettingsSection("Portal sync") {
            key(account.id) { PortalSyncSettings(account.id, state.lastSyncAt, busy) }
        }
        SettingsSection(stringResource(R.string.profile_notifications_title)) {
            GroupedListCard {
                key(account.id) { AcademicAlertSettings(account.id) }
                HairlineDivider(startIndent = 16.dp)
                PlannerReminderSettings(
                    reminders = state.plannerReminders,
                    busy = busy,
                    onToggle = onToggleReminders,
                    onOpenSettings = onOpenNotificationSettings,
                    onDismissHint = onDismissReminderHint,
                )
            }
        }
        SettingsSection(stringResource(R.string.profile_tools_title)) {
            Phase12ToolsSection(state, semesterHistory, busy, onExportBackup, onRestoreBackup, onExportPdf)
        }
    }
    if (state.accountLoadError || account != null) {
        SettingsSection(stringResource(R.string.profile_account_title)) {
            GroupedListCard {
                if (state.accountLoadError) {
                    GroupedRow(stringResource(R.string.profile_locked_title),
                        subtitle = stringResource(R.string.profile_locked_subtitle))
                    HairlineDivider(startIndent = 16.dp)
                    GroupedRow(stringResource(R.string.profile_retry_action),
                        modifier = Modifier.testTag("profile_retry_button"),
                        enabled = !busy, role = Role.Button, onClick = onRetryAccount)
                } else {
                    GroupedRow(stringResource(R.string.profile_change_credentials),
                        modifier = Modifier.testTag("profile_change_credentials_button"),
                        enabled = !busy, role = Role.Button, onClick = onEditLogin,
                        trailing = {
                            Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(14.dp))
                        })
                }
            }
        }
    }
    SettingsSection("Diagnostics") { DiagnosticsSettings() }
    SettingsSection(stringResource(R.string.profile_about_title)) {
        GroupedListCard {
            GroupedRow(stringResource(R.string.quick_tour_replay), role = Role.Button, onClick = onReplayTour)
            HairlineDivider(startIndent = 16.dp)
            GroupedRow(stringResource(R.string.profile_check_updates),
                modifier = Modifier.testTag("profile_check_updates"),
                enabled = !busy, role = Role.Button, onClick = onCheckUpdates)
            HairlineDivider(startIndent = 16.dp)
            GroupedRow(stringResource(R.string.profile_send_feedback),
                modifier = Modifier.testTag("profile_feedback"),
                role = Role.Button, onClick = { openFeedbackIssue(context) })
        }
    }
    if (state.accountLoadError || account != null) {
        GroupedListCard {
            GroupedRow(
                title = stringResource(R.string.profile_sign_out),
                modifier = Modifier.testTag("profile_sign_out_button"),
                enabled = !busy,
                role = Role.Button,
                titleColor = if (colors.isDark) colors.error else colors.onErrorContainer,
                onClick = { confirmSignOut = true },
            )
        }
    }
    SettingsVersion()
    if (confirmSignOut) {
        AppAlertDialog(
            onDismissRequest = { if (!busy) confirmSignOut = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text(stringResource(R.string.profile_sign_out_dialog_title)) },
            text = { Text(stringResource(R.string.profile_sign_out_dialog_body)) },
            confirmButton = {
                DialogAction(destructive = true,
                    enabled = !busy,
                    modifier = Modifier.testTag("profile_sign_out_confirm_button"),
                    onClick = {
                        confirmSignOut = false
                        onSignOut()
                    },
                ) { Text(stringResource(R.string.profile_sign_out_confirm)) }
            },
            dismissButton = {
                DialogAction(enabled = !busy, onClick = { confirmSignOut = false }) {
                    Text(stringResource(R.string.onboarding_cancel))
                }
            },
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SettingsSectionLabel(title)
        content()
    }
}

@Composable
internal fun SettingsSectionLabel(title: String) {
    Text(
        title,
        Modifier.padding(start = 4.dp).semantics { heading() },
        style = MsritianTheme.typography.captionMedium,
        color = MsritianTheme.colors.muted,
    )
}

@Composable
private fun SettingsVersion() {
    val version = rememberInstalledVersionName()
    Text(
        if (version != null) stringResource(R.string.profile_build_version, version)
        else stringResource(R.string.profile_build_label),
        Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("profile_build_version"),
        textAlign = TextAlign.Center,
        style = MsritianTheme.typography.caption,
        color = MsritianTheme.colors.muted,
    )
}

/**
 * Reads the versionName of the installed package at runtime so the footer follows the
 * installed build without a generated BuildConfig constant.
 */
@Composable
private fun rememberInstalledVersionName(): String? {
    val context = LocalContext.current
    return remember(context.packageName) {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT < 33) {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            } else context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0L),
            ).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}

private fun openFeedbackIssue(context: Context) {
    val issue = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://github.com/avinavkaushal/MSRITian/issues/new"),
    )
    try {
        context.startActivity(issue)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.profile_no_feedback_app, Toast.LENGTH_SHORT).show()
    }
}
