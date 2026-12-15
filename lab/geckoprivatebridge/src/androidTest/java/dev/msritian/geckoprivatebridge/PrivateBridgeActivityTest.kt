package dev.msritian.geckoprivatebridge

import android.content.Intent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoView

@RunWith(AndroidJUnit4::class)
class PrivateBridgeActivityTest {
    @Test
    fun privateExtensionBridgeReachesVisibleNativePassWithSafeguards() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(instrumentation.targetContext, PrivateBridgeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val activity = instrumentation.startActivitySync(intent) as PrivateBridgeActivity
        try {
            val expectedPass = activity.getString(R.string.status_pass)
            var currentText = ""
            var flagSecureSet = false
            var autofillDisabled = false
            var importantNoAutofill = false
            var privateModeSet = false

            val deadline = System.currentTimeMillis() + 25_000L
            while (System.currentTimeMillis() < deadline) {
                instrumentation.runOnMainSync {
                    val statusView = activity.findViewById<TextView>(R.id.bridge_status)
                    val geckoView = activity.findViewById<GeckoView>(R.id.gecko_view)
                    currentText = statusView.text.toString()
                    flagSecureSet =
                        (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
                    autofillDisabled = !geckoView.autofillEnabled
                    importantNoAutofill =
                        geckoView.importantForAutofill == View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                    privateModeSet = geckoView.session?.settings?.usePrivateMode == true
                }
                if (currentText.startsWith("PASS · ") || currentText.startsWith("FAIL · ")) {
                    break
                }
                Thread.sleep(200)
            }

            assertTrue("FLAG_SECURE must be enabled", flagSecureSet)
            assertTrue("GeckoView autofill must be disabled", autofillDisabled)
            assertTrue("View must exclude autofill descendants", importantNoAutofill)
            assertTrue("GeckoSession must run in private mode", privateModeSet)
            assertFalse("Bridge failed closed with: $currentText", currentText.startsWith("FAIL · "))
            assertEquals(expectedPass, currentText)
        } finally {
            instrumentation.runOnMainSync {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    activity.finish()
                }
            }
            instrumentation.waitForIdleSync()
        }
    }
}
