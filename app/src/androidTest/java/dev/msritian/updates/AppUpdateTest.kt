package dev.msritian.updates

import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AppUpdateTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val sample = Release("1.0.23", "Test notes", 1234, "sha256:" + "a".repeat(64))

    private fun fixture() = JSONObject("""
        {"tag_name":"v1.0.23","prerelease":false,"draft":false,"body":"## Test notes\n## Install\nDetails",
         "assets":[{"state":"uploaded","name":"MSRITian-v1.0.23.apk","size":1234,
         "digest":"${sample.digest}","browser_download_url":"${sample.url}"}]}
    """)

    @Test fun onlyStableMatchingAssetsAreOffered() {
        assertEquals(sample, latestRelease(fixture(), "1.0.22"))
        assertNull(latestRelease(fixture(), "1.0.23"))
        assertNull(latestRelease(fixture(), "1.0.24"))
        for (flag in listOf("draft", "prerelease")) {
            assertTrue(runCatching { latestRelease(fixture().put(flag, true), "1.0.22") }.isFailure)
        }
        for (field in listOf("digest", "state", "browser_download_url", "name")) {
            val json = fixture()
            json.getJSONArray("assets").getJSONObject(0).put(field, "invalid")
            assertTrue(runCatching { latestRelease(json, "1.0.22") }.isFailure)
        }
    }

    @Test @Suppress("DEPRECATION")
    fun signedArchiveMustUpgradeSamePackageAndMatchVersion() {
        val installed = app.installedApp()
        val archive = requireNotNull(app.packageManager.getPackageArchiveInfo(
            app.applicationInfo.sourceDir, PackageManager.GET_SIGNING_CERTIFICATES))
        val release = sample.copy(version = requireNotNull(archive.versionName))
        assertFalse(matchesUpdate(installed, archive, release))
        installed.setLongVersionCode(archive.longVersionCode - 1)
        assertTrue(matchesUpdate(installed, archive, release))
        assertFalse(matchesUpdate(installed, archive, release.copy(version = "9.9.9")))
        installed.packageName = "dev.example.different"
        assertFalse(matchesUpdate(installed, archive, release))
        installed.packageName = archive.packageName
        archive.signingInfo = null
        assertFalse(matchesUpdate(installed, archive, release))
    }

    @Test fun installerCanOnlyReadVerifiedDirectory() {
        val dir = File(app.cacheDir, "updates/verified").apply { mkdirs() }
        val file = File(dir, "sample.apk")
        file.writeText("sample")
        try {
            val intent = installerIntent(app, file)
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
            assertEquals("content", intent.data?.scheme)
            assertEquals("application/vnd.android.package-archive", intent.type)
            assertEquals("sample", app.contentResolver.openInputStream(intent.data!!)?.bufferedReader()?.use { it.readText() })
            assertTrue(runCatching { installerIntent(app, File(app.cacheDir, "updates/partial.apk")) }.isFailure)
        } finally {
            file.delete()
        }
    }
}
