package dev.msritian.portal

import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64

class DdddSecurityCodeRecognizerTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application

    private fun renderSyntheticCode(
        code: String,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG,
        transparentBg: Boolean = false,
        bgColor: Int = Color.WHITE,
        fgColor: Int = Color.BLACK,
    ): String {
        val width = 180
        val height = 64
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(if (transparentBg) Color.TRANSPARENT else bgColor)
        if (code.isNotEmpty()) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fgColor
                textSize = 36f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val startX = 24f
            val baselineY = 44f
            for (i in code.indices) {
                canvas.drawText(code[i].toString(), startX + i * 27f, baselineY, paint)
            }
        }
        val out = ByteArrayOutputStream()
        bitmap.compress(format, 95, out)
        bitmap.recycle()
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }

    @Test
    fun onnxRuntimeManifestExcludesTelemetryProviderWhilePreservingGeckoNetworkStatePermission() {
        val pm = app.packageManager
        val pkgInfo = pm.getPackageInfo(
            app.packageName,
            PackageManager.PackageInfoFlags.of(
                (PackageManager.GET_PERMISSIONS or PackageManager.GET_PROVIDERS).toLong(),
            ),
        )
        val requested = pkgInfo.requestedPermissions?.toList().orEmpty()
        assertTrue(
            "GeckoNetworkManager requires ACCESS_NETWORK_STATE to remain merged",
            "android.permission.ACCESS_NETWORK_STATE" in requested,
        )
        val providers = pkgInfo.providers?.map { it.name }.orEmpty()
        assertFalse(
            "ORT TelemetryInitializer provider must be stripped from merged manifest",
            providers.any { it.contains("TelemetryInitializer", ignoreCase = true) },
        )
    }

    @Test
    fun ddddRecognizerRecognizesCleanSyntheticCodesAcrossPngJpegAndAlphaAndAbstainsOnBlankOrInvalid() = runBlocking {
        val recognizer = DdddSecurityCodeRecognizer.shared(app)
        recognizer.warmUp()

        val pngB64 = renderSyntheticCode("A7B2C", Bitmap.CompressFormat.PNG, transparentBg = false)
        assertEquals("A7B2C", recognizer.recognize(pngB64, "image/png"))

        val jpegB64 = renderSyntheticCode("X4M9P", Bitmap.CompressFormat.JPEG, transparentBg = false)
        assertEquals("X4M9P", recognizer.recognize(jpegB64, "image/jpeg"))

        val alphaB64 = renderSyntheticCode("K8N3W", Bitmap.CompressFormat.PNG, transparentBg = true)
        assertEquals("K8N3W", recognizer.recognize(alphaB64, "image/png"))

        // Low-contrast gray text on light-gray background triggers percentile contrast fallback
        val faintB64 = renderSyntheticCode(
            "F6H9R",
            Bitmap.CompressFormat.PNG,
            transparentBg = false,
            bgColor = Color.rgb(218, 218, 218),
            fgColor = Color.rgb(185, 185, 185),
        )
        assertEquals("F6H9R", recognizer.recognize(faintB64, "image/png"))

        // Blank image abstains (returns null)
        val blankB64 = renderSyntheticCode("", Bitmap.CompressFormat.PNG, transparentBg = false)
        assertNull(recognizer.recognize(blankB64, "image/png"))

        // Malformed / MIME mismatch / oversized inputs abstain safely
        assertNull(recognizer.recognize(pngB64, "image/jpeg"))
        assertNull(recognizer.recognize(pngB64, "image/gif"))
        assertNull(recognizer.recognize("not-valid-base64", "image/png"))
        assertNull(recognizer.recognize("", "image/png"))

        val tiny = Bitmap.createBitmap(200, 1, Bitmap.Config.ARGB_8888)
        val tinyStream = ByteArrayOutputStream()
        tiny.compress(Bitmap.CompressFormat.PNG, 100, tinyStream)
        tiny.recycle()
        assertNull(recognizer.recognize(Base64.getEncoder().encodeToString(tinyStream.toByteArray()), "image/png"))
        assertTrue(true)
    }
}
