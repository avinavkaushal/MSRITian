package dev.msritian.portal

import dev.msritian.portal.PortalBridgePolicy.CheckResult
import dev.msritian.portal.PortalBridgePolicy.FailureReason
import dev.msritian.portal.PortalBridgePolicy.RosterEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalBridgePolicyTest {
    @Test
    fun allowsManualRestartMatchesFailClosedPolicyIncludingIdentityAndSemesterFailures() {
        assertTrue(PortalBridgePolicy.allowsManualRestart(FailureReason.ACCOUNT_UNCONFIRMED))
        assertTrue(PortalBridgePolicy.allowsManualRestart(FailureReason.SEMESTER_UNRESOLVED))
        assertTrue(PortalBridgePolicy.allowsManualRestart(FailureReason.SEMESTER_CONFLICT))
        assertTrue(PortalBridgePolicy.allowsManualRestart(FailureReason.ACCOUNT_MISMATCH))
        assertTrue(PortalBridgePolicy.allowsManualRestart(FailureReason.VERIFICATION_REQUIRED))
        assertTrue(PortalBridgePolicy.allowsManualRestart(FailureReason.UNEXPECTED_PAYLOAD))
        assertTrue(PortalBridgePolicy.allowsManualRestart(FailureReason.TIMEOUT))

        assertFalse(PortalBridgePolicy.allowsManualRestart(FailureReason.NOT_PRIVATE_SESSION))
        assertFalse(PortalBridgePolicy.allowsManualRestart(FailureReason.ACCESS_DENIED))
        assertFalse(PortalBridgePolicy.allowsManualRestart(FailureReason.RATE_LIMITED))
        assertFalse(PortalBridgePolicy.allowsManualRestart(FailureReason.ACCOUNT_CHANGED))
        assertFalse(PortalBridgePolicy.allowsManualRestart(FailureReason.UNTRUSTED_SENDER))
    }

    @Test
    fun rosterValidationAndSemesterReadRequireCompleteUniqueRoster() {
        val entries = listOf(
            RosterEntry("CS301", "Synthetic Systems", 90.0),
            RosterEntry("CSL302", "Synthetic Lab", 85.0),
        )
        assertEquals(CheckResult.Pass, PortalBridgePolicy.validateRosterEntries(entries, 0))
        assertTrue(PortalBridgePolicy.canReadSemester(entries, incomplete = false, semester = 0))
        assertFalse(PortalBridgePolicy.canReadSemester(entries, incomplete = true, semester = 0))
        assertFalse(PortalBridgePolicy.canReadSemester(emptyList(), incomplete = false, semester = 0))

        assertEquals(
            CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            PortalBridgePolicy.validateRosterEntries(
                listOf(entries[0], entries[0]),
                4,
            ),
        )
        assertNull(PortalBridgePolicy.sanitizeTrustedStudentName("Dr. Faculty"))
        assertEquals("Mira Example", PortalBridgePolicy.sanitizeTrustedStudentName("  Mira Example  "))
    }

    @Test
    fun livePortalTargetHidesBrowserDuringAutoSignInWhileSyntheticTargetsDefaultVisible() {
        assertTrue(PortalBridgePolicy.LivePortalTarget.hidePortalDuringAutoSignIn)
        val loopbackTarget = object : PortalBridgePolicy.SessionTarget {
            override val initialUrl: String = "http://127.0.0.1:8080/login"
            override val allowInsecureConnections: Int = 2
            override fun isAllowedTopLevelLoad(
                candidateUri: String?,
                target: Int,
                isRedirect: Boolean,
                isDirectNavigation: Boolean,
                consumedInitialLoad: Boolean,
            ): Boolean = true

            override fun isAllowedSubframeLoad(candidateUri: String?): Boolean = false
            override fun isAllowedLocation(url: String?, initialReached: Boolean): Boolean = true
            override fun isAllowedSenderUrl(senderUrl: String?): Boolean = true
        }
        assertFalse(loopbackTarget.hidePortalDuringAutoSignIn)
    }
}
