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
}
