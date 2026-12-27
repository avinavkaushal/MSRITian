package dev.msritian.portal

import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64

class PortalSecurityCodeRecognizerTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val testAssets = InstrumentationRegistry.getInstrumentation().context.assets

    private fun assetBase64(name: String): String {
        val bytes = testAssets.open(name).use { it.readBytes() }
        return Base64.getEncoder().encodeToString(bytes)
    }

    private fun renderBlankPng(): String {
        val bitmap = Bitmap.createBitmap(180, 64, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.WHITE)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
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
    fun portalRecognizerRecognizesSyntheticFixturesAndAbstainsOnBlankOrInvalid() = runBlocking {
        val recognizer = PortalSecurityCodeRecognizer.shared(app)
        recognizer.warmUp()

        val pngB64 = assetBase64("synthetic/ocr/portal_png_alpha.png")
        assertEquals("NTFJE", recognizer.recognize(pngB64, "image/png"))

        val jpegB64 = assetBase64("synthetic/ocr/portal_jpeg.jpg")
        assertEquals("A5W5D", recognizer.recognize(jpegB64, "image/jpeg"))

        // Low-contrast fixture requires the contrast-normalized crop path.
        val faintB64 = assetBase64("synthetic/ocr/portal_faint.png")
        assertEquals("D64JA", recognizer.recognize(faintB64, "image/png"))

        // Blank image abstains (returns null)
        val blankB64 = renderBlankPng()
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
    }
}
