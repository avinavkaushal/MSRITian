package dev.msritian.portal

import android.app.AlertDialog
import android.content.Intent
import android.widget.EditText
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import org.junit.Assert.*
import org.junit.Test

class PromptStyleTest {
    @Test fun frameworkPromptRetainsInputChoicesAndButtonCallbacks() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val activity = runner.startActivitySync(Intent(runner.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            for (dark in listOf(false, true)) {
                var result = ""
                lateinit var prompt: AlertDialog
                runner.runOnMainSync {
                    val builder = AlertDialog.Builder(activity, if (dark) R.style.MSRITianDialogDark else R.style.MSRITianDialog)
                        .setTitle("Sample prompt")
                        .setNegativeButton("Cancel") { _, _ -> result = "cancel" }
                    if (dark) {
                        builder.setMultiChoiceItems(arrayOf("Option"), booleanArrayOf(false), null)
                            .setPositiveButton("OK") { dialog, _ ->
                                result = (dialog as AlertDialog).listView.isItemChecked(0).toString()
                            }
                    } else {
                        val input = EditText(activity).apply { setText("Sample") }
                        builder.setMessage("Edit sample").setView(input)
                            .setPositiveButton("OK") { _, _ -> result = input.text.toString() }
                    }
                    prompt = builder.show()
                    prompt.stylePrompt(dark)
                }
                runner.waitForIdleSync()
                runner.runOnMainSync {
                    if (dark) prompt.listView.setItemChecked(0, true)
                    val ok = prompt.getButton(AlertDialog.BUTTON_POSITIVE)
                    val cancel = prompt.getButton(AlertDialog.BUTTON_NEGATIVE)
                    assertTrue(ok.isShown && ok.width > 0 && cancel.width == ok.width)
                    ok.performClick()
                }
                runner.waitForIdleSync()
                assertEquals(if (dark) "true" else "Sample", result)
                assertFalse(prompt.isShowing)
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
        }
    }
}
