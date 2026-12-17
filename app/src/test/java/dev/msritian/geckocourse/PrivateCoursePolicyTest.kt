package dev.msritian.geckocourse

import dev.msritian.geckocourse.PrivateCoursePolicy.CheckResult
import dev.msritian.geckocourse.PrivateCoursePolicy.FailureReason
import dev.msritian.geckocourse.PrivateCoursePolicy.RosterEntry
import dev.msritian.geckocourse.PrivateCoursePolicy.SessionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateCoursePolicyTest {
    private val syntheticUrl = "http://127.0.0.1:43210/dashboard"
    private val liveUrl = "https://parents.msrit.edu/newparents/index.php?view=dash"

    @Test
    fun livePortalUriAllowlistIsStrict() {
        assertTrue(PrivateCoursePolicy.isAllowedLivePortalUri("https://parents.msrit.edu/newparents/"))
        assertTrue(PrivateCoursePolicy.isAllowedLivePortalUri("https://parents.msrit.edu/newparents"))
        assertTrue(PrivateCoursePolicy.isAllowedLivePortalUri(liveUrl))

        assertFalse(PrivateCoursePolicy.isAllowedLivePortalUri("http://parents.msrit.edu/newparents/"))
        assertFalse(PrivateCoursePolicy.isAllowedLivePortalUri("https://parents.msrit.edu/"))
        assertFalse(PrivateCoursePolicy.isAllowedLivePortalUri("https://parents.msrit.edu/other/"))
        assertFalse(PrivateCoursePolicy.isAllowedLivePortalUri("https://parents.msrit.edu/newparents/../logout"))
        assertFalse(PrivateCoursePolicy.isAllowedLivePortalUri("https://user:pass@parents.msrit.edu/newparents/"))
        assertFalse(PrivateCoursePolicy.isAllowedLivePortalUri("https://evil.invalid/newparents/"))
        assertFalse(PrivateCoursePolicy.isAllowedLivePortalUri("https://parents.msrit.edu:8443/newparents/"))
        assertFalse(PrivateCoursePolicy.isAllowedLivePortalUri(null))
    }

    @Test
    fun syntheticDashboardUrlAllowlistIsStrict() {
        assertTrue(PrivateCoursePolicy.isExactSyntheticDashboardUrl(syntheticUrl, syntheticUrl))
        assertFalse(PrivateCoursePolicy.isExactSyntheticDashboardUrl("http://localhost:43210/dashboard", syntheticUrl))
        assertFalse(PrivateCoursePolicy.isExactSyntheticDashboardUrl("http://127.0.0.1:43211/dashboard", syntheticUrl))
        assertFalse(PrivateCoursePolicy.isExactSyntheticDashboardUrl("http://127.0.0.1:43210/dashboard?x=1", syntheticUrl))
        assertFalse(PrivateCoursePolicy.isExactSyntheticDashboardUrl("http://127.0.0.1:43210/cs301-marks", syntheticUrl))
        assertFalse(PrivateCoursePolicy.isExactSyntheticDashboardUrl(liveUrl, syntheticUrl))
    }

    @Test
    fun topLevelAndSubframeNavigationRulesByMode() {
        assertTrue(
            PrivateCoursePolicy.isAllowedTopLevelLoad(
                mode = SessionMode.SYNTHETIC,
                candidateUri = syntheticUrl,
                expectedSyntheticUrl = syntheticUrl,
                target = PrivateCoursePolicy.TARGET_WINDOW_CURRENT,
                isRedirect = false,
                isDirectNavigation = true,
                syntheticAlreadyConsumed = false,
            ),
        )
        assertFalse(
            PrivateCoursePolicy.isAllowedTopLevelLoad(
                mode = SessionMode.SYNTHETIC,
                candidateUri = syntheticUrl,
                expectedSyntheticUrl = syntheticUrl,
                target = PrivateCoursePolicy.TARGET_WINDOW_CURRENT,
                isRedirect = false,
                isDirectNavigation = true,
                syntheticAlreadyConsumed = true,
            ),
        )
        assertFalse(
            PrivateCoursePolicy.isAllowedTopLevelLoad(
                mode = SessionMode.SYNTHETIC,
                candidateUri = syntheticUrl,
                expectedSyntheticUrl = syntheticUrl,
                target = PrivateCoursePolicy.TARGET_WINDOW_CURRENT,
                isRedirect = true,
                isDirectNavigation = true,
                syntheticAlreadyConsumed = false,
            ),
        )
        assertTrue(
            PrivateCoursePolicy.isAllowedTopLevelLoad(
                mode = SessionMode.LIVE,
                candidateUri = liveUrl,
                expectedSyntheticUrl = null,
                target = PrivateCoursePolicy.TARGET_WINDOW_CURRENT,
                isRedirect = true,
                isDirectNavigation = false,
                syntheticAlreadyConsumed = false,
            ),
        )
        assertFalse(
            PrivateCoursePolicy.isAllowedTopLevelLoad(
                mode = SessionMode.LIVE,
                candidateUri = "https://other.invalid/newparents/",
                expectedSyntheticUrl = null,
                target = PrivateCoursePolicy.TARGET_WINDOW_CURRENT,
                isRedirect = true,
                isDirectNavigation = false,
                syntheticAlreadyConsumed = false,
            ),
        )
        assertFalse(PrivateCoursePolicy.isAllowedSubframeLoad(SessionMode.SYNTHETIC, syntheticUrl))
        assertTrue(PrivateCoursePolicy.isAllowedSubframeLoad(SessionMode.LIVE, liveUrl))
        assertFalse(PrivateCoursePolicy.isAllowedSubframeLoad(SessionMode.LIVE, "https://other.invalid/"))
    }

    @Test
    fun senderValidationRequiresPrivateSessionTrustedExtensionAndModeMatchingUrl() {
        assertEquals(CheckResult.Pass, validate(mode = SessionMode.SYNTHETIC, senderUrl = syntheticUrl))
        assertEquals(CheckResult.Pass, validate(mode = SessionMode.LIVE, senderUrl = liveUrl))

        assertEquals(
            CheckResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(mode = SessionMode.LIVE, senderUrl = syntheticUrl),
        )
        assertEquals(
            CheckResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(mode = SessionMode.SYNTHETIC, senderUrl = liveUrl),
        )

        assertEquals(
            CheckResult.Fail(FailureReason.NOT_PRIVATE_SESSION),
            validate(sessionPrivateMode = false),
        )
        assertEquals(
            CheckResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(senderSameSession = false),
        )
        assertEquals(
            CheckResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(senderExtensionPrivateAllowed = false),
        )
        assertEquals(
            CheckResult.Fail(FailureReason.NOT_INCOGNITO_CONTEXT),
            validate(payloadInIncognitoContext = false),
        )
        assertEquals(
            CheckResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(payloadIsTopWindow = false),
        )
    }

    @Test
    fun rosterAndEnvelopeGuardsFailClosed() {
        assertEquals(
            CheckResult.Pass,
            PrivateCoursePolicy.validateRosterEntries(
                listOf(RosterEntry("CS301", "Fictional Systems", 89.5)),
                semester = 4,
            ),
        )
        assertEquals(
            CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            PrivateCoursePolicy.validateRosterEntries(emptyList(), semester = 4),
        )
        assertEquals(
            CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            PrivateCoursePolicy.validateRosterEntries(
                listOf(
                    RosterEntry("CS301", "Course A", 89.5),
                    RosterEntry("CS301", "Course B", 90.0),
                ),
                semester = 4,
            ),
        )
        assertEquals(
            CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            PrivateCoursePolicy.validateRosterEntries(
                listOf(RosterEntry("cs 301", "Bad Code", 89.5)),
                semester = 4,
            ),
        )
        assertEquals(
            CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            PrivateCoursePolicy.validateRosterEntries(
                listOf(RosterEntry("CS301", "Over Percent", 101.0)),
                semester = 4,
            ),
        )
        assertTrue(PrivateCoursePolicy.hasDisallowedEnvelopeKey(listOf("type", "cookies")))
        assertTrue(PrivateCoursePolicy.hasDisallowedEnvelopeKey(listOf("USN")))
        assertFalse(PrivateCoursePolicy.hasDisallowedEnvelopeKey(listOf("type", "courses", "semester")))
    }

    @Test
    fun semesterRosterGatingAllowsOnlyCompleteUniqueOneToTwentyFourRosters() {
        val three = listOf(
            RosterEntry("CS301", "Fictional Systems", 89.5),
            RosterEntry("CSL302", "Fictional Systems Lab", 82.5),
            RosterEntry("HS303", "Fictional Seminar", 100.0),
        )
        assertTrue(PrivateCoursePolicy.canReadSemester(three, incomplete = false, semester = 4))
        assertFalse(PrivateCoursePolicy.canReadSemester(three, incomplete = true, semester = 4))
        assertFalse(PrivateCoursePolicy.canReadSemester(emptyList(), incomplete = false, semester = 4))

        val twentyFour = (1..24).map { RosterEntry("CS${100 + it}", "Course $it", 88.0) }
        assertTrue(PrivateCoursePolicy.canReadSemester(twentyFour, incomplete = false, semester = 0))

        val twentyFive = (1..25).map { RosterEntry("CS${100 + it}", "Course $it", 88.0) }
        assertFalse(PrivateCoursePolicy.canReadSemester(twentyFive, incomplete = false, semester = 0))

        val duplicate = listOf(
            RosterEntry("CS301", "Course A", 89.5),
            RosterEntry("CS301", "Course B", 90.0),
        )
        assertFalse(PrivateCoursePolicy.canReadSemester(duplicate, incomplete = false, semester = 4))
    }

    @Test
    fun semesterTimeoutAvoidsSingleCourseLimitWhileRemainingBounded() {
        assertEquals(25_000L, PrivateCoursePolicy.READ_TIMEOUT_MS)
        assertTrue(PrivateCoursePolicy.semesterReadTimeoutMs(1) >= PrivateCoursePolicy.READ_TIMEOUT_MS)
        assertTrue(PrivateCoursePolicy.semesterReadTimeoutMs(3) > PrivateCoursePolicy.READ_TIMEOUT_MS)
        assertTrue(PrivateCoursePolicy.semesterReadTimeoutMs(10) > PrivateCoursePolicy.READ_TIMEOUT_MS)
        assertTrue(PrivateCoursePolicy.semesterReadTimeoutMs(24) <= PrivateCoursePolicy.MAX_SEMESTER_READ_TIMEOUT_MS)
        assertEquals(
            PrivateCoursePolicy.MAX_SEMESTER_READ_TIMEOUT_MS,
            PrivateCoursePolicy.semesterReadTimeoutMs(24),
        )
        assertEquals(
            PrivateCoursePolicy.MAX_SEMESTER_READ_TIMEOUT_MS,
            PrivateCoursePolicy.semesterReadTimeoutMs(100),
        )
    }

    @Test
    fun batchVerificationAndMissingSavedCourseProtection() {
        val roster = listOf(
            RosterEntry("CS301", "Fictional Systems", 89.5),
            RosterEntry("CSL302", "Fictional Systems Lab", 82.5),
            RosterEntry("HS303", "Fictional Seminar", 100.0),
        )
        assertEquals(
            CheckResult.Pass,
            PrivateCoursePolicy.verifyBatchCoursesMatchRoster(roster, roster),
        )
        assertEquals(
            CheckResult.Pass,
            PrivateCoursePolicy.verifyBatchCoursesMatchRoster(roster, roster.reversed()),
        )
        // Missing course / count mismatch
        assertEquals(
            CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            PrivateCoursePolicy.verifyBatchCoursesMatchRoster(roster, roster.take(2)),
        )
        // Substituted course code
        assertEquals(
            CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            PrivateCoursePolicy.verifyBatchCoursesMatchRoster(
                roster,
                listOf(roster[0], roster[1], RosterEntry("CS999", "Unknown", 100.0)),
            ),
        )
        // Duplicate returned course code
        assertEquals(
            CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            PrivateCoursePolicy.verifyBatchCoursesMatchRoster(
                roster,
                listOf(roster[0], roster[1], roster[0]),
            ),
        )
        // Mismatched name or reported percent
        assertEquals(
            CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            PrivateCoursePolicy.verifyBatchCoursesMatchRoster(
                roster,
                listOf(roster[0], roster[1], roster[2].copy(percent = 99.0)),
            ),
        )
        assertEquals(
            CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            PrivateCoursePolicy.verifyBatchCoursesMatchRoster(
                roster,
                listOf(roster[0], roster[1], roster[2].copy(name = "Altered")),
            ),
        )

        // Missing previously saved course detection
        assertEquals(
            emptyList<String>(),
            PrivateCoursePolicy.findMissingSavedCodes(setOf("CS301"), setOf("CS301", "CSL302", "HS303")),
        )
        assertEquals(
            listOf("HS303"),
            PrivateCoursePolicy.findMissingSavedCodes(setOf("CS301", "CSL302", "HS303"), setOf("CS301", "CSL302")),
        )
    }

    @Test
    fun httpGuardsForSyntheticServer() {
        assertTrue(PrivateCoursePolicy.isAllowedHttpRequestLine("GET /dashboard HTTP/1.1"))
        assertTrue(PrivateCoursePolicy.isAllowedHttpRequestLine("GET /cs301-attendance HTTP/1.1"))
        assertTrue(PrivateCoursePolicy.isAllowedHttpRequestLine("GET /cs301-marks HTTP/1.1"))
        assertTrue(PrivateCoursePolicy.isAllowedHttpRequestLine("GET /csl302-attendance HTTP/1.1"))
        assertTrue(PrivateCoursePolicy.isAllowedHttpRequestLine("GET /csl302-marks HTTP/1.1"))
        assertTrue(PrivateCoursePolicy.isAllowedHttpRequestLine("GET /hs303-attendance HTTP/1.1"))
        assertTrue(PrivateCoursePolicy.isAllowedHttpRequestLine("GET /hs303-marks HTTP/1.1"))
        assertFalse(PrivateCoursePolicy.isAllowedHttpRequestLine("POST /dashboard HTTP/1.1"))
        assertFalse(PrivateCoursePolicy.isAllowedHttpRequestLine("GET /other HTTP/1.1"))

        val response = PrivateCoursePolicy.buildHttpResponse(
            "HTTP/1.1 200 OK",
            "text/html; charset=utf-8",
            "<p>ok</p>".toByteArray(),
        ).decodeToString()
        assertTrue(response.contains("Cache-Control: no-store\r\n"))
        assertTrue(response.contains("X-Content-Type-Options: nosniff\r\n"))
        assertTrue(response.contains("connect-src 'self'"))
        assertTrue(response.endsWith("\r\n\r\n<p>ok</p>"))
    }

    private fun validate(
        mode: SessionMode = SessionMode.SYNTHETIC,
        senderUrl: String? = syntheticUrl,
        sessionPrivateMode: Boolean = true,
        senderSameSession: Boolean = true,
        senderExtensionPrivateAllowed: Boolean = true,
        payloadInIncognitoContext: Boolean? = true,
        payloadIsTopWindow: Boolean? = true,
    ): CheckResult = PrivateCoursePolicy.validateSender(
        mode = mode,
        nativeApp = PrivateCoursePolicy.NATIVE_APP_NAME,
        sessionPrivateMode = sessionPrivateMode,
        senderSameSession = senderSameSession,
        senderSessionPrivateMode = true,
        senderExtensionId = PrivateCoursePolicy.EXTENSION_ID,
        senderExtensionBuiltIn = true,
        senderExtensionPrivateAllowed = senderExtensionPrivateAllowed,
        senderExtensionEnabled = true,
        senderEnvironmentType = PrivateCoursePolicy.ENV_TYPE_CONTENT_SCRIPT,
        senderIsTopLevel = true,
        senderUrl = senderUrl,
        expectedSyntheticUrl = if (mode == SessionMode.SYNTHETIC) syntheticUrl else null,
        payloadInIncognitoContext = payloadInIncognitoContext,
        payloadIsTopWindow = payloadIsTopWindow,
    )
}
