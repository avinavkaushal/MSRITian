package dev.msritian.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.portal.PortalSyncEnvironment
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import org.junit.Test

/**
 * Isolated androidTest-only visual capture suite for EVERY distinct Compose dialog,
 * alert variant, picker, Quick Tour card, and update dialog state across the app.
 *
 * Uses a synthetic MainActivity host without FLAG_SECURE so separate dialog windows
 * (including dialogs marked SecureOn in production) can be captured safely.
 * No production data, credentials, or real identifiers are used.
 */
class AllDialogsCaptureTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application
    private val tag = "AllDialogsCapture"

    private data class SceneSpec(
        val id: String,
        val file: String,
        val dark: Boolean,
        val accent: AccentColor = AccentColor.DEFAULT,
        val waitText: String,
        val tapBeforeShot: String? = null,
        val content: @Composable () -> Unit,
    )

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun captureAllComposeDialogs() {
        val db = "test-all-dialogs-capture.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline fixture") }
        val outDir = File(app.getExternalFilesDir(null) ?: app.filesDir, "portal-dialogs/compose").apply {
            deleteRecursively()
            mkdirs()
        }
        Log.i(tag, "OUTPUT_DIR=${outDir.absolutePath}")
        val wm = app.getSystemService(WindowManager::class.java)
        val blurEnabled = if (Build.VERSION.SDK_INT >= 31) wm?.isCrossWindowBlurEnabled else false
        Log.i(tag, "API=${Build.VERSION.SDK_INT} CROSS_WINDOW_BLUR_ENABLED=$blurEnabled")

        val syntheticLogs = listOf(
            "2027-01-02T10:15:00Z [SYNTHETIC] app_start cold=true duration_ms=142",
            "2027-01-02T10:15:02Z [SYNTHETIC] cache=hit route=home items=8",
            "2027-01-02T10:15:08Z [SYNTHETIC] sync_stage=reading course=CS301",
            "2027-01-02T10:15:11Z [SYNTHETIC] sync_complete courses=6 errors=0",
        )

        val scenes = buildList {
            fun addBothThemes(
                baseId: String,
                waitText: String,
                tapBeforeShot: String? = null,
                content: @Composable () -> Unit,
            ) {
                add(SceneSpec("${baseId}_dark", "${baseId}_dark.png", true, AccentColor.DEFAULT, waitText, tapBeforeShot, content))
                add(SceneSpec("${baseId}_light", "${baseId}_light.png", false, AccentColor.DEFAULT, waitText, tapBeforeShot, content))
            }

            // 1. CourseSyllabus.kt:101 — syllabus download failed
            addBothThemes("syllabus_download_failed", "Couldn’t download syllabus") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Couldn’t download syllabus") },
                    text = { Text("Check your connection or visit the department page in Resources.") },
                    confirmButton = { DialogAction(onClick = {}) { Text("Close") } },
                )
            }

            // 2. DiagnosticsSettings.kt:53 — empty logs
            addBothThemes("diagnostics_logs_empty", "Diagnostic logs") {
                AppAlertDialog(
                    onDismissRequest = {},
                    scrollableList = true,
                    title = { Text("Diagnostic logs") },
                    text = {
                        LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            item { Text("Enable recording to capture future events.") }
                        }
                    },
                    confirmButton = {
                        DialogAction(destructive = true, onClick = {}, enabled = false) { Text("Clear logs") }
                        DialogAction(onClick = {}) { Text("Done") }
                    },
                )
            }

            // 3. DiagnosticsSettings.kt:53 — populated logs
            addBothThemes("diagnostics_logs_populated", "Diagnostic logs") {
                AppAlertDialog(
                    onDismissRequest = {},
                    scrollableList = true,
                    title = { Text("Diagnostic logs") },
                    text = {
                        LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(syntheticLogs) { entry ->
                                Text(entry, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            }
                        }
                    },
                    confirmButton = {
                        DialogAction(destructive = true, onClick = {}, enabled = true) { Text("Clear logs") }
                        DialogAction(onClick = {}) { Text("Done") }
                        DialogAction(onClick = {}) { Text("Copy logs") }
                        DialogAction(onClick = {}) { Text("Share logs") }
                    },
                )
            }

            // 4. DiagnosticsSettings.kt:84 — clear diagnostic logs
            addBothThemes("diagnostics_clear_logs", "Clear all diagnostic logs?") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Clear all diagnostic logs?") },
                    text = { Text("This only deletes the report on this device.") },
                    confirmButton = { DialogAction(destructive = true, onClick = {}) { Text("Clear") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                )
            }

            // 5. DownloadedPdfs.kt:47 — clear downloaded PDF cache
            addBothThemes("clear_downloaded_pdf_cache", "Clear downloaded PDF cache?") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Clear downloaded PDF cache?") },
                    text = {
                        Text(
                            "This frees 14.2 MB. Imported PDFs, favourites and bookmarks are kept. " +
                                "You’ll need a connection to download files again.",
                        )
                    },
                    confirmButton = { DialogAction(destructive = true, onClick = {}) { Text("Clear") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                )
            }

            // 6. Phase12ProfileFeatures.kt:619 — restore backup (SecureOn in prod; Inherit here for capture)
            addBothThemes("restore_backup_confirm", "Restore this backup?") {
                AppAlertDialog(
                    onDismissRequest = {},
                    properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.Inherit),
                    title = { Text("Restore this backup?") },
                    text = { Text("This can overwrite matching academic records on this device. Local plans and class changes are kept.") },
                    confirmButton = { DialogAction(destructive = true, onClick = {}) { Text("Restore") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                )
            }

            // 7. PlannerArchive.kt:145 — direct real ArchiveConfirmation composable (single & multiple)
            addBothThemes("archive_delete_single", "Delete 1 completed to-do?") {
                ArchiveConfirmation(count = 1, cancel = {}, confirm = {})
            }
            addBothThemes("archive_delete_multiple", "Delete 3 completed to-dos?") {
                ArchiveConfirmation(count = 3, cancel = {}, confirm = {})
            }

            // 8. PlannerScreen.kt:834 — delete to-do over bottom sheet
            addBothThemes("delete_todo_over_sheet", "Delete to-do?") {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                AppBottomSheet(onDismissRequest = {}, sheetState = sheetState) { SampleSheetContent() }
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Delete to-do?") },
                    text = { Text("Synthetic lab report") },
                    confirmButton = { DialogAction(destructive = true, onClick = {}, hapticEnabled = true) { Text("Delete") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                )
            }

            // 9. ProfileScreen.kt:282 — sign out (SecureOn in prod; Inherit here for capture)
            addBothThemes("profile_sign_out", app.getString(R.string.profile_sign_out_dialog_title)) {
                AppAlertDialog(
                    onDismissRequest = {},
                    properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.Inherit),
                    title = { Text(stringResource(R.string.profile_sign_out_dialog_title)) },
                    text = { Text(stringResource(R.string.profile_sign_out_dialog_body)) },
                    confirmButton = {
                        DialogAction(destructive = true, onClick = {}) {
                            Text(stringResource(R.string.profile_sign_out_confirm))
                        }
                    },
                    dismissButton = {
                        DialogAction(onClick = {}) { Text(stringResource(R.string.onboarding_cancel)) }
                    },
                )
            }
            // Extra dark accent variant (GREEN) for elevated-over-sheet destructive alert
            add(
                SceneSpec(
                    "alert_over_sheet_green_dark",
                    "alert_over_sheet_green_dark.png",
                    true,
                    AccentColor.GREEN,
                    "Delete to-do?",
                ) {
                    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                    AppBottomSheet(onDismissRequest = {}, sheetState = sheetState) { SampleSheetContent() }
                    AppAlertDialog(
                        onDismissRequest = {},
                        title = { Text("Delete to-do?") },
                        text = { Text("Synthetic lab report") },
                        confirmButton = { DialogAction(destructive = true, onClick = {}) { Text("Delete") } },
                        dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                    )
                },
            )

            // 10. ResourceSaved.kt:332 — remove imported / remove multiple from Favourites
            addBothThemes("favourites_remove_imported", "Remove imported PDF?") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Remove imported PDF?") },
                    text = { Text("Imported copies are deleted after the Undo window.") },
                    dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                    confirmButton = { DialogAction(destructive = true, onClick = {}) { Text("Remove") } },
                )
            }
            addBothThemes("favourites_remove_multiple", "Remove 3 from Favourites?") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Remove 3 from Favourites?") },
                    text = { Text("Offline copies and bookmarks stay on this device.") },
                    dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                    confirmButton = { DialogAction(destructive = true, onClick = {}) { Text("Delete") } },
                )
            }

            // 11. ResourceSyllabus.kt:267 — direct real ConfirmDownloadRemoval composable
            addBothThemes("confirm_download_removal", "Remove download?") {
                ConfirmDownloadRemoval(onDismiss = {}, onRemove = {})
            }

            // 12. ResourcesSection.kt:143 — clear recent files
            addBothThemes("clear_recent_files", "Clear recent files?") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Clear recent files?") },
                    text = { Text("Your saved files and bookmarks will remain available.") },
                    confirmButton = { DialogAction(destructive = true, onClick = {}) { Text("Clear") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                )
            }

            // 13. SmartTimetableUi.kt:550 — remove extra class
            addBothThemes("remove_extra_class", "Remove extra class?") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Remove extra class?") },
                    text = { Text("Synthetic Systems Lab") },
                    confirmButton = { DialogAction(destructive = true, onClick = {}) { Text("Remove") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                )
            }

            // 14. SyllabusReader.kt:276 — Document info (PDF reader stays light in production)
            add(SceneSpec("pdf_document_info_light", "pdf_document_info_light.png", false, waitText = "Document info") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Document info") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Synthetic Course Syllabus")
                            Text("Year 2 · 2026 Edition")
                            Text("synthetic-syllabus.pdf")
                            Text("42 pages · 2.4 MB")
                        }
                    },
                    confirmButton = { DialogAction(onClick = {}) { Text("Done") } },
                )
            })

            // 15. SyllabusReader.kt:290 — Search PDF unavailable (always light in production)
            add(SceneSpec("pdf_search_unavailable_light", "pdf_search_unavailable_light.png", false, waitText = "Search PDF") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Search PDF") },
                    text = { Text("Search this PDF in another reader on this Android version.") },
                    confirmButton = { DialogAction(onClick = {}) { Text("Open with") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                )
            })

            // 16. SyllabusReader.kt:611 — direct real SelectionPanel composable (reader stays light)
            add(SceneSpec("pdf_selection_panel_light", "pdf_selection_panel_light.png", false, waitText = "Copy") {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    SelectionPanel(
                        message = "Selected text ready to copy from synthetic page 3.",
                        action = "Copy",
                        dismiss = {},
                        perform = {},
                    )
                }
            })

            // 17. TimetableEditorSheet.kt:146 — delete weekly class
            addBothThemes("delete_weekly_class", app.getString(R.string.timetable_delete_dialog_title)) {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text(stringResource(R.string.timetable_delete_dialog_title)) },
                    text = { Text(stringResource(R.string.timetable_delete_dialog_body)) },
                    confirmButton = {
                        DialogAction(destructive = true, onClick = {}) { Text(stringResource(R.string.timetable_delete_confirm)) }
                    },
                    dismissButton = {
                        DialogAction(onClick = {}) { Text(stringResource(R.string.onboarding_cancel)) }
                    },
                )
            }

            // 18. PortalSyncActivity.kt:539 — secondary verification dialog (uses real VerificationDigits)
            addBothThemes("portal_sync_verification_empty", "Secondary verification") {
                SamplePortalVerificationDialog(initialDigits = "")
            }
            addBothThemes("portal_sync_verification_filled", "Secondary verification") {
                SamplePortalVerificationDialog(initialDigits = "1234")
            }

            // 19. AppUpdateDialog.kt:46 — all UpdateState variants
            addBothThemes("update_checking", "Checking for updates…") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Checking for updates…") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            LinearProgressIndicator(Modifier.fillMaxWidth(), trackColor = MsritianTheme.colors.control)
                        }
                    },
                    confirmButton = {},
                    dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                )
            }
            addBothThemes("update_current", "You’re up to date") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("You’re up to date") },
                    text = { Text("MSRITian v1.0.49 is installed. No newer stable release is available.") },
                    confirmButton = { DialogAction(onClick = {}) { Text("Done") } },
                )
            }
            addBothThemes("update_available", "Update available") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Update available") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("MSRITian v1.0.50 · 112.4 MB", style = MaterialTheme.typography.titleMedium)
                            Text("Synthetic release notes: updated dialog surface palette and masked verification slots.")
                            Text("Download from GitHub. Android will ask you to confirm installation.", style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    confirmButton = { DialogAction(primary = true, onClick = {}) { Text("Update now") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Later") } },
                )
            }
            addBothThemes("update_available_resume", "Update available") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Update available") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("MSRITian v1.0.50 · 112.4 MB", style = MaterialTheme.typography.titleMedium)
                            Text("Download from GitHub. Android will ask you to confirm installation.", style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    confirmButton = { DialogAction(primary = true, onClick = {}) { Text("Resume update") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Later") } },
                )
            }
            addBothThemes("update_downloading", "Downloading update") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Downloading update") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            LinearProgressIndicator(progress = { 0.64f }, modifier = Modifier.fillMaxWidth(), trackColor = MsritianTheme.colors.control)
                            Text("64% · You can switch apps. After pausing, resume from Profile → Settings → About → Check for updates.")
                        }
                    },
                    confirmButton = {},
                    dismissButton = { DialogAction(onClick = {}) { Text("Pause") } },
                )
            }
            addBothThemes("update_verifying", "Verifying update…") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Verifying update…") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            LinearProgressIndicator(progress = { 1f }, modifier = Modifier.fillMaxWidth(), trackColor = MsritianTheme.colors.control)
                            Text("100% · You can switch apps. After pausing, resume from Profile → Settings → About → Check for updates.")
                        }
                    },
                    confirmButton = {},
                    dismissButton = { DialogAction(onClick = {}) { Text("Pause") } },
                )
            }
            addBothThemes("update_ready_install", "Update verified") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Update verified") },
                    text = { Text("MSRITian v1.0.50 is ready. Confirm the update in Android to keep your saved data.") },
                    confirmButton = { DialogAction(primary = true, onClick = {}) { Text("Install") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Later") } },
                )
            }
            addBothThemes("update_ready_permission", "Update verified") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Update verified") },
                    text = { Text("To install v1.0.50, allow installs from MSRITian in Android settings. Then come back and tap Install.") },
                    confirmButton = { DialogAction(primary = true, onClick = {}) { Text("Open settings") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Later") } },
                )
            }
            addBothThemes("update_failure", "Update unavailable") {
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Update unavailable") },
                    text = { Text("Couldn’t reach or verify the GitHub release. Check your connection and try again.") },
                    confirmButton = { DialogAction(onClick = {}) { Text("Try again") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Close") } },
                )
            }

            // 20. Non-destructive elevated-over-sheet comparison
            addBothThemes("alert_nondestructive_over_sheet", "Confirm update?") {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                AppBottomSheet(onDismissRequest = {}, sheetState = sheetState) { SampleSheetContent() }
                AppAlertDialog(
                    onDismissRequest = {},
                    title = { Text("Confirm update?") },
                    text = { Text("Apply the synthetic timetable change to this week only.") },
                    confirmButton = { DialogAction(primary = true, destructive = false, onClick = {}) { Text("Apply") } },
                    dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
                )
            }

            // 21. DashboardDatePicker.kt — direct real composables (calendar, text input, DOB non-secure host, over sheet)
            addBothThemes("date_picker_calendar", "Select date") {
                DashboardDateDialog(initial = LocalDate.of(2027, 1, 2), dismiss = {}, secure = false, onSelect = {})
            }
            addBothThemes("date_picker_input", "Select date", tapBeforeShot = "Switch to text input mode") {
                DashboardDateDialog(initial = LocalDate.of(2027, 1, 2), dismiss = {}, secure = false, onSelect = {})
            }
            add(SceneSpec("date_picker_over_sheet_dark", "date_picker_over_sheet_dark.png", true, waitText = "Select date") {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                AppBottomSheet(onDismissRequest = {}, sheetState = sheetState) { SampleSheetContent() }
                DashboardDateDialog(initial = LocalDate.of(2027, 1, 2), dismiss = {}, secure = false, onSelect = {})
            })
            addBothThemes("dob_date_picker", app.getString(R.string.onboarding_dob_picker_title)) {
                val state = androidx.compose.material3.rememberDatePickerState(
                    initialSelectedDateMillis = LocalDate.of(2005, 5, 14).utcMillis(),
                    initialDisplayedMonthMillis = LocalDate.of(2005, 5, 1).utcMillis(),
                    yearRange = 1900..2027,
                )
                DashboardPickerDialog(
                    state = state,
                    dismiss = {},
                    secure = false, // SecureOn in production; disabled only for synthetic capture
                    title = stringResource(R.string.onboarding_dob_picker_title),
                    confirm = stringResource(R.string.onboarding_dob_picker_confirm),
                    cancel = stringResource(R.string.onboarding_dob_picker_cancel),
                    onSelect = {},
                )
            }

            // 22. DashboardTimeSheet.kt — direct real composable (with & without allowEndOfDay)
            addBothThemes("time_picker", app.getString(R.string.picker_time_title)) {
                DashboardTimeSheet(
                    initial = 9 * 60 + 30,
                    title = stringResource(R.string.picker_time_title),
                    dismiss = {},
                    allowEndOfDay = false,
                    onSelect = {},
                )
            }
            addBothThemes("time_picker_end_of_day", "Select time") {
                DashboardTimeSheet(
                    initial = 9 * 60 + 30,
                    title = "Select time",
                    dismiss = {},
                    allowEndOfDay = true,
                    onSelect = {},
                )
            }

            // 23. QuickTour.kt — direct real composable
            addBothThemes("quick_tour_card", app.getString(R.string.quick_tour_title)) {
                QuickTourCard(step = null, onDismiss = {}, onContinue = {})
            }

            // 24. HomeScreen.kt:432 — direct real AttendanceTargetDialog GroupedSheet
            addBothThemes("attendance_target_sheet", app.getString(R.string.home_choose_attendance_target)) {
                AttendanceTargetDialog(currentTarget = 75, onSelectTarget = {}, onDismiss = {})
            }
        }

        val activity = runner.startActivitySync(
            Intent(runner.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        ) as MainActivity

        var activeScene by mutableStateOf<SceneSpec?>(null)
        try {
            runner.runOnMainSync {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                activity.setContent {
                    val scene = activeScene ?: return@setContent
                    DashboardTheme(dark = scene.dark, accent = scene.accent) {
                        SyntheticBackdrop(scene.id)
                        scene.content()
                    }
                }
            }

            for (scene in scenes) {
                runner.runOnMainSync { activeScene = null }
                runner.waitForIdleSync()
                SystemClock.sleep(100)
                runner.runOnMainSync { activeScene = scene }
                awaitVisibleText(scene.waitText)
                scene.tapBeforeShot?.let { target ->
                    clickVisibleText(target)
                    SystemClock.sleep(450)
                }
                SystemClock.sleep(650)
                runner.waitForIdleSync()
                val bitmap = captureFullDisplay()
                val target = File(outDir, scene.file)
                FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Log.i(tag, "SAVED ${scene.id} -> ${target.name} (${bitmap.width}x${bitmap.height})")
                bitmap.recycle()
            }
        } finally {
            runner.runOnMainSync {
                activeScene = null
                activity.finish()
            }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Composable
    private fun SamplePortalVerificationDialog(initialDigits: String) {
        val choices = listOf("Father’s mobile", "Mother’s mobile", "ABC ID")
        var selected by remember { mutableStateOf(0) }
        var digits by remember { mutableStateOf(initialDigits) }
        AppAlertDialog(
            onDismissRequest = {},
            title = { Text("Secondary verification") },
            text = {
                Column {
                    Text("Submit once for this sync. The four digits aren’t saved.")
                    choices.forEachIndexed { index, label ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                if (selected != index) digits = ""
                                selected = index
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected == index, onClick = null, modifier = Modifier.padding(12.dp))
                            Text(label)
                        }
                    }
                    VerificationDigits(digits = digits, onDigits = { digits = it }, onDone = {})
                }
            },
            confirmButton = {
                DialogAction(enabled = digits.length == 4, onClick = {}) { Text("Submit after login") }
            },
            dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
        )
    }

    @Composable
    private fun SyntheticBackdrop(label: String) {
        val colors = MsritianTheme.colors
        val type = MsritianTheme.typography
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .systemBarsPadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Planner", style = type.largeTitle, color = colors.textPrimary)
            Text("Synthetic fixture • $label", style = type.bodySecondary, color = colors.textSecondary)
            repeat(4) { idx ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface,
                    border = colors.cardStroke,
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("CS30${idx + 1} • Synthetic Course ${idx + 1}", style = type.headline, color = colors.textPrimary)
                        Text("Upcoming lab deadline · Room 20${idx + 1}", style = type.bodySecondary, color = colors.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("82%", style = type.body, color = colors.accentText)
                            Text("Due Friday 14:00", style = type.bodySecondary, color = colors.textSecondary)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(48.dp).background(colors.accent, RoundedCornerShape(14.dp)))
        }
    }

    @Composable
    private fun SampleSheetContent() {
        val colors = MsritianTheme.colors
        val type = MsritianTheme.typography
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Edit synthetic item", style = type.title2, color = colors.textPrimary)
            Text("Sheet surface check behind elevated dialog", style = type.bodySecondary, color = colors.textSecondary)
            SheetRow("Title", value = "Synthetic lab report")
            SheetRow("Due date", value = "Fri, 8 Jan 2027")
            SheetRow("Reminder", value = "1 hour before")
            SheetRow("Delete item", destructive = true, onClick = {})
            Spacer(Modifier.height(24.dp))
        }
    }

    private fun awaitVisibleText(label: String) {
        repeat(120) {
            if (findNodeByText(label) != null) return
            SystemClock.sleep(50)
        }
        error("Timed out waiting for visible text: $label")
    }

    private fun clickVisibleText(label: String) {
        val node = findNodeByText(label) ?: error("Could not find clickable node: $label")
        val clickable = generateSequence(node) { it.parent }.firstOrNull { it.isClickable } ?: node
        clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        runner.waitForIdleSync()
    }

    private fun findNodeByText(target: String): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        val roots = buildList {
            runner.uiAutomation.rootInActiveWindow?.let(::add)
            runner.uiAutomation.windows.forEach { w -> w.root?.let(::add) }
        }
        for (root in roots) {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                val text = node.text?.toString()
                val desc = node.contentDescription?.toString()
                if (node.isVisibleToUser && (text == target || desc == target)) return node
                repeat(node.childCount) { node.getChild(it)?.let(queue::add) }
            }
        }
        return null
    }

    private fun captureFullDisplay(): Bitmap {
        var shot = runner.uiAutomation.takeScreenshot()
        repeat(5) {
            if (shot != null) return shot
            SystemClock.sleep(100)
            shot = runner.uiAutomation.takeScreenshot()
        }
        error("uiAutomation.takeScreenshot() returned null")
    }
}
