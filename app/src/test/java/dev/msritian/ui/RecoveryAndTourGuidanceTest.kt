package dev.msritian.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.security.InvalidKeyException
import java.security.KeyStoreException
import java.security.ProviderException

class RecoveryAndTourGuidanceTest {
    private val noScreenLock = "Set a screen lock."
    private val locked = "Unlock your screen."
    private val generic = "Could not save securely. Try again."

    @Test
    fun detectsKeystoreAndCryptoFailuresAcrossCauseChains() {
        assertTrue(isKeystoreOrCryptoFailure(ProviderException("Keystore key generation failed")))
        assertTrue(isKeystoreOrCryptoFailure(KeyStoreException("Unavailable")))
        assertTrue(isKeystoreOrCryptoFailure(InvalidKeyException("Invalid key")))
        assertTrue(
            isKeystoreOrCryptoFailure(
                RuntimeException("Wrapped", ProviderException("Inner keystore failure")),
            ),
        )
        assertFalse(isKeystoreOrCryptoFailure(IOException("Disk full")))
        assertFalse(isKeystoreOrCryptoFailure(IllegalStateException("Missing alias")))

        val first = RuntimeException("cycle-a")
        val second = RuntimeException("cycle-b", first)
        first.initCause(second)
        assertFalse(isKeystoreOrCryptoFailure(first))
    }

    @Test
    fun selectsActionableAccountSaveGuidanceByLockStateAndFailureType() {
        val keystoreError = ProviderException("Keystore key generation failed")
        val ioError = IOException("Storage full")

        assertEquals(
            locked,
            resolveAccountSaveErrorMessage(keystoreError, true, false, noScreenLock, locked, generic),
        )
        assertEquals(
            locked,
            resolveAccountSaveErrorMessage(ioError, true, true, noScreenLock, locked, generic),
        )
        assertEquals(
            noScreenLock,
            resolveAccountSaveErrorMessage(keystoreError, false, false, noScreenLock, locked, generic),
        )
        assertEquals(
            generic,
            resolveAccountSaveErrorMessage(ioError, false, false, noScreenLock, locked, generic),
        )
        assertEquals(
            generic,
            resolveAccountSaveErrorMessage(keystoreError, false, true, noScreenLock, locked, generic),
        )
        assertEquals(
            generic,
            resolveAccountSaveErrorMessage(ioError, false, true, noScreenLock, locked, generic),
        )
        assertEquals(
            locked,
            resolveAccountSaveErrorMessage(keystoreError, null, null, noScreenLock, locked, generic),
        )
        assertEquals(
            generic,
            resolveAccountSaveErrorMessage(ioError, null, null, noScreenLock, locked, generic),
        )
    }

    @Test
    fun launchDocumentPickerReportsSecurityFailureWithoutThrowing() {
        var missingCount = 0
        assertTrue(launchDocumentPicker(onMissingProvider = { missingCount++ }) {})
        assertEquals(0, missingCount)

        assertFalse(
            launchDocumentPicker(onMissingProvider = { missingCount++ }) {
                throw SecurityException("No document provider allowed")
            },
        )
        assertEquals(1, missingCount)
    }

    @Test
    fun dismissWidgetSheetCoordinatesOnlyActiveWidgetTourStep() {
        var clears = 0
        dismissWidgetSheet(null) { clears++ }
        assertEquals(1, clears)

        val entering = TourStage(QuickTourStep.WIDGET)
        assertTrue(entering.entering)
        dismissWidgetSheet(entering) { clears++ }
        assertEquals(2, clears)
        assertFalse(entering.leaving)

        val active = TourStage(QuickTourStep.WIDGET).apply { this.entering = false }
        dismissWidgetSheet(active) { clears++ }
        assertEquals(3, clears)
        assertTrue(active.leaving)

        dismissWidgetSheet(active) { clears++ }
        assertEquals(4, clears)
        assertTrue(active.leaving)

        val other = TourStage(QuickTourStep.CACHE).apply { this.entering = false }
        dismissWidgetSheet(other) { clears++ }
        assertEquals(5, clears)
        assertFalse(other.leaving)
    }
}
