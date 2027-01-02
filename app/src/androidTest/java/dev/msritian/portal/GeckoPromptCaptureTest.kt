package dev.msritian.portal

import android.app.AlertDialog
import android.app.Application
import android.app.DatePickerDialog
import android.app.Dialog
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.WindowManager
import android.widget.EditText
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.ui.DashboardTheme
import dev.msritian.ui.MsritianTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Test

/**
 * Isolated androidTest-only visual capture suite for all native GeckoView prompt
 * dialog variants rendered through real AlertDialog.Builder + stylePrompt(dark),
 * plus native DatePickerDialog (excluded from stylePrompt per GeckoPromptHandler.kt:48).
 */
class GeckoPromptCaptureTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application
    private val tag = "GeckoPromptCapture"

    @Test
    fun captureAllNativeGeckoPrompts() {
        val outDir = File(app.getExternalFilesDir(null) ?: app.filesDir, "portal-dialogs/gecko").apply {
            deleteRecursively()
            mkdirs()
        }
        Log.i(tag, "OUTPUT_DIR=${outDir.absolutePath}")
        val activity = runner.startActivitySync(
            Intent(runner.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        ) as MainActivity
        var darkState by mutableStateOf(true)
        var labelState by mutableStateOf("Gecko prompts")
        try {
            runner.runOnMainSync {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                activity.setContent {
                    DashboardTheme(dark = darkState) {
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
                            Text("Portal browser", style = type.largeTitle, color = colors.textPrimary)
                            Text("Synthetic fixture • $labelState", style = type.bodySecondary, color = colors.textSecondary)
                            repeat(3) { idx ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    color = colors.surface,
                                    border = colors.cardStroke,
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Synthetic portal page ${idx + 1}", style = type.headline, color = colors.textPrimary)
                                        Text("Native prompt backdrop", style = type.bodySecondary, color = colors.textSecondary)
                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Text("Offline", style = type.body, color = colors.accentText)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Box(Modifier.fillMaxWidth().height(48.dp).background(colors.accent, RoundedCornerShape(14.dp)))
                        }
                    }
                }
            }

            fun captureDialog(id: String, dark: Boolean, create: () -> Dialog) {
                runner.runOnMainSync {
                    darkState = dark
                    labelState = id
                }
                runner.waitForIdleSync()
                SystemClock.sleep(150)
                var dialog: Dialog? = null
                try {
                    runner.runOnMainSync {
                        val d = create()
                        dialog = d
                        d.show()
                        if (d is AlertDialog && d !is DatePickerDialog) d.stylePrompt(dark)
                    }
                    SystemClock.sleep(650)
                    runner.waitForIdleSync()
                    var shot = runner.uiAutomation.takeScreenshot()
                    repeat(5) {
                        if (shot != null) return@repeat
                        SystemClock.sleep(100)
                        shot = runner.uiAutomation.takeScreenshot()
                    }
                    val bitmap = checkNotNull(shot) { "takeScreenshot() returned null for $id" }
                    val file = File(outDir, "${id}.png")
                    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    Log.i(tag, "SAVED $id -> ${file.name} (${bitmap.width}x${bitmap.height})")
                    bitmap.recycle()
                } finally {
                    runner.runOnMainSync { dialog?.takeIf { it.isShowing }?.dismiss() }
                    runner.waitForIdleSync()
                }
            }

            for (dark in listOf(true, false)) {
                val theme = if (dark) "dark" else "light"
                val style = if (dark) R.style.MSRITianDialogDark else R.style.MSRITianDialog

                // onAlertPrompt
                captureDialog("gecko_alert_prompt_$theme", dark) {
                    AlertDialog.Builder(activity, style)
                        .setTitle("Synthetic portal notice")
                        .setMessage("Your session check needs confirmation before continuing.")
                        .setPositiveButton(android.R.string.ok, null)
                        .create()
                }

                // onButtonPrompt
                captureDialog("gecko_button_prompt_$theme", dark) {
                    AlertDialog.Builder(activity, style)
                        .setTitle("Confirm synthetic action")
                        .setMessage("Reload the synthetic course table for this semester?")
                        .setPositiveButton(android.R.string.ok, null)
                        .setNegativeButton(android.R.string.cancel, null)
                        .create()
                }

                // onTextPrompt
                captureDialog("gecko_text_prompt_$theme", dark) {
                    val input = EditText(ContextThemeWrapper(activity, style)).apply {
                        setText("Synthetic sample value")
                    }
                    AlertDialog.Builder(activity, style)
                        .setTitle("Enter value")
                        .setMessage("Provide a synthetic label for this form prompt.")
                        .setView(input)
                        .setPositiveButton(android.R.string.ok, null)
                        .setNegativeButton(android.R.string.cancel, null)
                        .create()
                }

                // onChoicePrompt (SINGLE)
                captureDialog("gecko_single_choice_prompt_$theme", dark) {
                    AlertDialog.Builder(activity, style)
                        .setTitle("Choose semester")
                        .setSingleChoiceItems(arrayOf("Semester 2", "Semester 4", "Semester 6"), 1, null)
                        .setNegativeButton(android.R.string.cancel, null)
                        .create()
                }

                // onChoicePrompt (MULTIPLE)
                captureDialog("gecko_multi_choice_prompt_$theme", dark) {
                    AlertDialog.Builder(activity, style)
                        .setTitle("Select courses")
                        .setMultiChoiceItems(
                            arrayOf("CS301 • Systems", "CS302 • Algorithms", "HS303 • Ethics"),
                            booleanArrayOf(true, false, true),
                            null,
                        )
                        .setPositiveButton(android.R.string.ok, null)
                        .setNegativeButton(android.R.string.cancel, null)
                        .create()
                }

                // Stacked buttons branch in stylePrompt
                captureDialog("gecko_stacked_buttons_prompt_$theme", dark) {
                    AlertDialog.Builder(activity, style)
                        .setTitle("Stacked action buttons")
                        .setMessage("Long labels stack vertically using the shared prompt button bar.")
                        .setPositiveButton("Continue with synthetic sync", null)
                        .setNegativeButton("Return to dashboard", null)
                        .create()
                }

                // onDateTimePrompt (DatePickerDialog — intentionally excluded from stylePrompt)
                captureDialog("gecko_date_picker_dialog_$theme", dark) {
                    DatePickerDialog(activity, style, { _, _, _, _ -> }, 2027, 0, 2)
                }
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
        }
    }
}
