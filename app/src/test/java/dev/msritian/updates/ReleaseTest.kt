package dev.msritian.updates

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ReleaseTest {
    private val sample = Release("1.0.23", "", 3,
        "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")

    @Test fun dailyCheckHasRollingBoundaryAndHandlesClockReset() {
        val now = 100_000_000L
        assertTrue(checkDue(0, now))
        assertFalse(checkDue(now, now + 86_399_999))
        assertTrue(checkDue(now, now + 86_400_000))
        assertTrue(checkDue(now, now - 1))
    }

    @Test fun versionOrderIsNumericAndStrictlyIncreasing() {
        assertTrue(newerRelease("v1.0.100", "1.0.22"))
        assertTrue(newerRelease("v1.1.0", "1.0.99"))
        assertTrue(newerRelease("v2.0.0", "1.9.99"))
        assertFalse(newerRelease("v1.0.22", "1.0.22"))
        assertFalse(newerRelease("v1.0.21", "1.0.22"))
        for (tag in listOf("v1.0.23-beta", "v1.02.3", "1.0.23", "v1.0.23/other")) {
            assertThrows(IllegalArgumentException::class.java) { newerRelease(tag, "1.0.22") }
        }
    }

    @Test fun assetUrlsAndRedirectsAreRestricted() {
        assertEquals("https://github.com/avinavkaushal/MSRITian/releases/download/v1.0.23/MSRITian-v1.0.23.apk", sample.url)
        assetRedirect("https://release-assets.githubusercontent.com/download")
        for (url in listOf("http://objects.githubusercontent.com/x", "https://objects.githubusercontent.com.example.org/x",
            "https://example.org@objects.githubusercontent.com/x", "https://objects.githubusercontent.com:8080/")) {
            assertThrows(IllegalArgumentException::class.java) { assetRedirect(url) }
        }
        assertThrows(IllegalArgumentException::class.java) { sample.copy(size = 0) }
        assertThrows(IllegalArgumentException::class.java) { sample.copy(digest = "sha256:unknown") }
    }

    @Test fun downloadRequiresExactByteCountAndChecksum() {
        val output = ByteArrayOutputStream()
        val progress = mutableListOf<Int>()
        runBlocking { copyVerified("abc".byteInputStream(), output, sample) { progress.add(it) } }
        assertEquals("abc", output.toString())
        assertEquals(100, progress.last())
        for (data in listOf("ab", "abd", "abcd")) {
            assertThrows(InvalidUpdate::class.java) {
                runBlocking { copyVerified(data.byteInputStream(), ByteArrayOutputStream(), sample) {} }
            }
        }
    }
    @Test fun resumeRequiresExactRangeOrFullRestart() {
        assertTrue(resumeResponse(206, 1, 3, "bytes 1-2/3"))
        assertFalse(resumeResponse(200, 1, 3, null))
        for (range in listOf(null, "bytes 0-2/3", "bytes 1-2/4", "bytes 1-1/3")) {
            assertThrows(InvalidUpdate::class.java) { resumeResponse(206, 1, 3, range) }
        }
        assertNotEquals(sample.partialName(), sample.copy(size = 4).partialName())
        assertNotEquals(sample.partialName(), sample.copy(digest = "sha256:" + "0".repeat(64)).partialName())
    }

    @Test fun interruptedDownloadVerifiesSavedPrefixAndRejectsCorruption() {
        val file = java.io.File.createTempFile("synthetic", ".apk")
        fun save(data: String, offset: Long) = runBlocking {
            saveResponse(file, data.byteInputStream(), sample, offset) {}
        }
        fun verify() = runBlocking { file.inputStream().use { copyVerified(it, DiscardBytes, sample) {} } }
        try {
            assertThrows(java.io.EOFException::class.java) { save("a", 0) }
            assertEquals("a", file.readText())
            save("bc", 1)
            verify()
            file.writeText("x")
            save("bc", 1)
            assertThrows(InvalidUpdate::class.java) { verify() }
            save("abc", 0)
            verify()
            assertThrows(InvalidUpdate::class.java) { save("bc", 1) }
            assertThrows(InvalidUpdate::class.java) { save("abcd", 0) }
        } finally {
            file.delete()
        }
    }
}
