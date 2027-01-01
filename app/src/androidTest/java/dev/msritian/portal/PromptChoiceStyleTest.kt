package dev.msritian.portal

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.descendants
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptChoiceStyleTest {
    @Test
    fun stylesChoiceRowsAsRegularBodyInLightAndDarkAndKeepsRolesDistinct() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val activity = runner.startActivitySync(
            Intent(runner.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        try {
            val alertTitleId = activity.resources.getIdentifier("alertTitle", "id", "android")
            assertTrue("Expected android:id/alertTitle", alertTitleId != 0)
            val titlePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 18f, activity.resources.displayMetrics,
            )
            val bodyPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 15f, activity.resources.displayMetrics,
            )

            // Single-choice (light) and multi-choice (dark) prompts
            for (dark in listOf(false, true)) {
                val expectedPrimary = if (dark) Color.WHITE else Color.BLACK
                var result = ""
                var prompt: AlertDialog? = null
                try {
                    runner.runOnMainSync {
                        val builder = AlertDialog.Builder(
                            activity,
                            if (dark) R.style.MSRITianDialogDark else R.style.MSRITianDialog,
                        )
                            .setTitle("Synthetic choice prompt")
                            .setNegativeButton("Cancel") { _, _ -> result = "cancel" }
                        if (dark) {
                            builder
                                .setMultiChoiceItems(arrayOf("Option A", "Option B"), booleanArrayOf(false, false), null)
                                .setPositiveButton("OK") { dialog, _ ->
                                    result = (dialog as AlertDialog).listView.isItemChecked(0).toString()
                                }
                        } else {
                            builder.setSingleChoiceItems(arrayOf("Option A", "Option B", "Option C"), 0) { dialog, which ->
                                result = which.toString()
                                dialog.dismiss()
                            }
                        }
                        prompt = builder.show().also { it.stylePrompt(dark) }
                    }
                    runner.waitForIdleSync()
                    runner.runOnMainSync {
                        val activePrompt = checkNotNull(prompt)
                        val titleView = activePrompt.findViewById<TextView>(alertTitleId)
                        assertNotNull(titleView)
                        assertEquals(600, titleView.typeface.weight)
                        assertEquals(titlePx, titleView.textSize, 0.5f)
                        assertEquals(expectedPrimary, titleView.currentTextColor)

                        val list = activePrompt.listView
                        assertTrue("Expected laid-out choice rows", list.childCount > 0)
                        val rows = list.descendants.filterIsInstance<CheckedTextView>().toList()
                        assertTrue("Expected CheckedTextView rows", rows.isNotEmpty())
                        for (row in rows) {
                            assertEquals(400, row.typeface.weight)
                            assertEquals(bodyPx, row.textSize, 0.5f)
                            assertEquals(expectedPrimary, row.currentTextColor)
                        }

                        if (dark) {
                            list.setItemChecked(0, true)
                            activePrompt.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
                        } else {
                            list.performItemClick(list.getChildAt(1), 1, list.getItemIdAtPosition(1))
                        }
                    }
                    runner.waitForIdleSync()
                    assertEquals(if (dark) "true" else "1", result)
                    assertFalse(checkNotNull(prompt).isShowing)
                } finally {
                    runner.runOnMainSync { prompt?.takeIf { it.isShowing }?.dismiss() }
                }
            }

            // Title, message, input and neutral button roles
            var textPrompt: AlertDialog? = null
            var inputResult = ""
            try {
                var neutralSizeBefore = 0f
                var neutralWeightBefore = 0
                runner.runOnMainSync {
                    val input = EditText(activity).apply { setText("Synthetic") }
                    val shown = AlertDialog.Builder(activity, R.style.MSRITianDialog)
                        .setTitle("Text prompt")
                        .setMessage("Helper message")
                        .setView(input)
                        .setNeutralButton("Info", null)
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("OK") { _, _ -> inputResult = input.text.toString() }
                        .show()
                    textPrompt = shown
                    val neutralBefore = shown.getButton(AlertDialog.BUTTON_NEUTRAL)
                    neutralSizeBefore = neutralBefore.textSize
                    neutralWeightBefore = neutralBefore.typeface.weight
                    shown.stylePrompt(dark = false)
                }
                runner.waitForIdleSync()
                runner.runOnMainSync {
                    val activePrompt = checkNotNull(textPrompt)
                    val secondary = activity.getColor(R.color.app_light_text_secondary)
                    val titleView = activePrompt.findViewById<TextView>(alertTitleId)
                    val messageView = activePrompt.findViewById<TextView>(android.R.id.message)
                    val inputView = (activePrompt.window!!.decorView as ViewGroup).descendants.filterIsInstance<EditText>().first()
                    val neutralView = activePrompt.getButton(AlertDialog.BUTTON_NEUTRAL)

                    assertEquals(600, titleView.typeface.weight)
                    assertEquals(titlePx, titleView.textSize, 0.5f)
                    assertEquals(Color.BLACK, titleView.currentTextColor)

                    assertEquals(400, messageView.typeface.weight)
                    assertEquals(bodyPx, messageView.textSize, 0.5f)
                    assertEquals(secondary, messageView.currentTextColor)

                    assertEquals(400, inputView.typeface.weight)
                    assertEquals(bodyPx, inputView.textSize, 0.5f)
                    assertEquals(secondary, inputView.currentTextColor)

                    assertEquals(neutralWeightBefore, neutralView.typeface.weight)
                    assertEquals(neutralSizeBefore, neutralView.textSize, 0.5f)

                    activePrompt.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
                }
                runner.waitForIdleSync()
                assertEquals("Synthetic", inputResult)
                assertFalse(checkNotNull(textPrompt).isShowing)
            } finally {
                runner.runOnMainSync { textPrompt?.takeIf { it.isShowing }?.dismiss() }
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
        }
    }
}
