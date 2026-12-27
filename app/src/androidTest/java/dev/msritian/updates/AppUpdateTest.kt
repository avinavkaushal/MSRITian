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

    @Test fun serviceRejectsUntrustedCompletedFileAfterRecreation() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val activity = runner.startActivitySync(Intent(app, dev.msritian.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val release = sample.copy(version = "99.0.0", size = 3)
        val root = File(app.cacheDir, "updates").apply { mkdirs() }
        val part = File(root, release.partialName())
        val verified = File(root, "verified/MSRITian-v99.0.0.apk")
        try {
            part.writeText("abc")
            runner.runOnMainSync { Transfer.start(app, release) }
            val deadline = android.os.SystemClock.elapsedRealtime() + 15_000
            while (Transfer.state.value is UpdateState.Downloading &&
                android.os.SystemClock.elapsedRealtime() < deadline) android.os.SystemClock.sleep(50)
            assertTrue(Transfer.state.value is UpdateState.Failure)
            assertFalse(verified.exists())
            assertFalse(part.exists())
        } finally {
            runner.runOnMainSync { Transfer.dismiss(app); activity.finish() }
            part.delete()
        }
    }

    @Test fun offlineNotificationPauseRetainsPartialDownload() {
        org.junit.Assume.assumeTrue(android.provider.Settings.Global.getInt(app.contentResolver,
            android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) == 1)
        val runner = InstrumentationRegistry.getInstrumentation()
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            runner.uiAutomation.grantRuntimePermission(app.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        }
        val activity = runner.startActivitySync(Intent(app, dev.msritian.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val release = sample.copy(version = "99.0.0")
        val part = File(File(app.cacheDir, "updates").apply { mkdirs() }, release.partialName())
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        fun notice() = manager.activeNotifications.firstOrNull { it.notification.channelId == "app_downloads" }
        try {
            part.writeText("abc")
            runner.runOnMainSync { Transfer.start(app, release) }
            val deadline = android.os.SystemClock.elapsedRealtime() + 15_000
            while (notice() == null && android.os.SystemClock.elapsedRealtime() < deadline) android.os.SystemClock.sleep(50)
            val pause = requireNotNull(notice()).notification.actions.single()
            assertEquals("Pause", pause.title.toString())
            pause.actionIntent.send()
            while (notice() != null && android.os.SystemClock.elapsedRealtime() < deadline) android.os.SystemClock.sleep(50)
            assertNull(notice())
            assertNull(Transfer.state.value)
            assertEquals(release.digest, Transfer.pending(app)?.digest)
            assertEquals("abc", part.readText())
        } finally {
            runner.runOnMainSync { Transfer.dismiss(app); activity.finish() }
            part.delete()
        }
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
