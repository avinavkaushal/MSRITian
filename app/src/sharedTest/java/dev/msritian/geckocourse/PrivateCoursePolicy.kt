package dev.msritian.geckocourse

import java.net.URI
import java.util.Locale
import kotlin.math.abs

/**
 * Fail-closed policy, URL allowlisting, HTTP response building, and sender checks
 * for isolated one-course and full-semester GeckoView retrieval (synthetic fixture + live portal).
 */
object PrivateCoursePolicy {
    const val EXTENSION_ASSET_URI = "resource://android/assets/extension/"
    const val EXTENSION_ID = "geckocourse@msritian.invalid"
    const val NATIVE_APP_NAME = "geckocourse"
    const val LIVE_PORTAL_URL = "https://parents.msrit.edu/newparents/"
    const val LIVE_PORTAL_HOST = "parents.msrit.edu"
    const val LIVE_PORTAL_PREFIX = "/newparents"

    const val SYNTHETIC_DASHBOARD_PATH = "/dashboard"
    const val SYNTHETIC_ATTENDANCE_PATH = "/cs301-attendance"
    const val SYNTHETIC_MARKS_PATH = "/cs301-marks"
    const val SYNTHETIC_CSL302_ATTENDANCE_PATH = "/csl302-attendance"
    const val SYNTHETIC_CSL302_MARKS_PATH = "/csl302-marks"
    const val SYNTHETIC_HS303_ATTENDANCE_PATH = "/hs303-attendance"
    const val SYNTHETIC_HS303_MARKS_PATH = "/hs303-marks"

    val ALLOWED_SYNTHETIC_PATHS = setOf(
        SYNTHETIC_DASHBOARD_PATH,
        SYNTHETIC_ATTENDANCE_PATH,
        SYNTHETIC_MARKS_PATH,
        SYNTHETIC_CSL302_ATTENDANCE_PATH,
        SYNTHETIC_CSL302_MARKS_PATH,
        SYNTHETIC_HS303_ATTENDANCE_PATH,
        SYNTHETIC_HS303_MARKS_PATH,
    )

    const val TARGET_WINDOW_CURRENT = 1
    const val ENV_TYPE_CONTENT_SCRIPT = 2

    const val SOCKET_ACCEPT_TIMEOUT_MS = 15_000
    const val SOCKET_CLIENT_READ_TIMEOUT_MS = 3_000
    const val MAX_HTTP_HEADER_LINES = 64
    const val MAX_HTTP_HEADER_LINE_LENGTH = 4096

    const val READ_TIMEOUT_MS = 25_000L
    const val STEP_STALL_TIMEOUT_MS = 35_000L
    const val SEMESTER_BASE_TIMEOUT_MS = 15_000L
    const val SEMESTER_PER_COURSE_TIMEOUT_MS = 12_000L
    const val MAX_SEMESTER_READ_TIMEOUT_MS = 180_000L

    const val MAX_BATCH_COURSES = 24
    const val MAX_SINGLE_PAYLOAD_CHARS = 512_000
    const val MAX_BATCH_PAYLOAD_CHARS = 2_000_000

    val COURSE_CODE_REGEX = Regex("[A-Z0-9][A-Z0-9./_-]{0,23}")
    private val BLOCKED_PAYLOAD_KEYS = setOf(
        "cookie", "cookies", "header", "headers", "password", "usn", "dob", "captcha", "token",
    )

    enum class SessionMode {
        SAVED,
        SYNTHETIC,
        LIVE,
    }

    enum class DbScope {
        LIVE,
        FIXTURE,
    }

    enum class SyntheticFixture(val key: String, val assetFolder: String) {
        STANDARD("standard", "synthetic/standard"),
        CORRECTION("correction", "synthetic/correction"),
        MALFORMED("malformed", "synthetic/malformed"),
        DENIED("denied", "synthetic/denied"),
        PARTIAL("partial", "synthetic/partial"),
        FUTURE("future", "synthetic/future"),
        SEMESTER_STANDARD("semester-standard", "synthetic/semester"),
        SEMESTER_CORRECTION("semester-correction", "synthetic/semester"),
        SEMESTER_PARTIAL("semester-partial", "synthetic/semester"),
        SEMESTER_MISSING_COURSE("semester-missing-course", "synthetic/semester"),
        SEMESTER_EXPIRED("semester-expired", "synthetic/semester"),
        SEMESTER_LATE_DENIED("semester-late-denied", "synthetic/semester"),
        SEMESTER_FUTURE("semester-future", "synthetic/semester"),
        SEMESTER_INCOMPLETE_ROSTER("semester-incomplete-roster", "synthetic/semester"),
        SEMESTER_DUPLICATE_ROSTER("semester-duplicate-roster", "synthetic/semester"),
        SEMESTER_CANCEL("semester-cancel", "synthetic/semester");

        companion object {
            fun fromKey(key: String?): SyntheticFixture =
                entries.firstOrNull { it.key == key } ?: STANDARD
        }
    }

    enum class FailureReason {
        NOT_PRIVATE_SESSION,
        EXTENSION_INSTALL_FAILED,
        PRIVATE_PERMISSION_DENIED,
        NOT_INCOGNITO_CONTEXT,
        UNTRUSTED_SENDER,
        UNEXPECTED_PAYLOAD,
        BLOCKED_NAVIGATION,
        BLOCKED_SUBFRAME,
        BLOCKED_WINDOW,
        BLOCKED_DOWNLOAD,
        LOAD_ERROR,
        PAGE_STOPPED,
        SESSION_CRASHED,
        SERVER_ERROR,
        ACCESS_DENIED,
        RATE_LIMITED,
        REDIRECT_OR_NETWORK,
        VERIFICATION_REQUIRED,
        TIMEOUT,
    }

    data class RosterEntry(
        val code: String,
        val name: String,
        val percent: Double,
    )

    sealed interface CheckResult {
        data object Pass : CheckResult
        data class Fail(val reason: FailureReason) : CheckResult
    }

    fun isAllowedLivePortalUri(rawUri: String?): Boolean {
        if (rawUri.isNullOrBlank()) return false
        val uri = runCatching { URI(rawUri) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https" || host != LIVE_PORTAL_HOST) return false
        if (uri.port != -1 && uri.port != 443) return false
        if (uri.rawUserInfo != null) return false
        val path = uri.rawPath ?: return false
        if (path != LIVE_PORTAL_PREFIX && !path.startsWith("$LIVE_PORTAL_PREFIX/")) return false
        return !path.split('/').any { it == ".." || it == "." }
    }

    fun isExactSyntheticDashboardUrl(candidateUri: String?, expectedDashboardUrl: String): Boolean {
        if (candidateUri.isNullOrEmpty() || candidateUri != expectedDashboardUrl) return false
        val parsed = runCatching { URI(expectedDashboardUrl) }.getOrNull() ?: return false
        if (parsed.scheme != "http" || parsed.host != "127.0.0.1") return false
        if (parsed.port !in 1..65535) return false
        if (parsed.rawPath != SYNTHETIC_DASHBOARD_PATH ||
            parsed.rawQuery != null ||
            parsed.rawFragment != null ||
            parsed.rawUserInfo != null
        ) {
            return false
        }
        return expectedDashboardUrl == "http://127.0.0.1:${parsed.port}$SYNTHETIC_DASHBOARD_PATH"
    }

    fun isAllowedTopLevelLoad(
        mode: SessionMode,
        candidateUri: String?,
        expectedSyntheticUrl: String?,
        target: Int,
        isRedirect: Boolean,
        isDirectNavigation: Boolean,
        syntheticAlreadyConsumed: Boolean,
    ): Boolean {
        if (target != TARGET_WINDOW_CURRENT) return false
        return when (mode) {
            SessionMode.SYNTHETIC -> !syntheticAlreadyConsumed &&
                !isRedirect &&
                isDirectNavigation &&
                expectedSyntheticUrl != null &&
                isExactSyntheticDashboardUrl(candidateUri, expectedSyntheticUrl)

            SessionMode.LIVE -> isAllowedLivePortalUri(candidateUri)
            SessionMode.SAVED -> false
        }
    }

    fun isAllowedSubframeLoad(mode: SessionMode, candidateUri: String?): Boolean = when (mode) {
        SessionMode.LIVE -> isAllowedLivePortalUri(candidateUri)
        SessionMode.SYNTHETIC, SessionMode.SAVED -> false
    }

    fun isAllowedHttpRequestLine(requestLine: String?): Boolean {
        if (requestLine == null) return false
        val parts = requestLine.split(' ')
        if (parts.size != 3 || parts[0] != "GET" || parts[2] != "HTTP/1.1") return false
        val path = parts[1]
        return path in ALLOWED_SYNTHETIC_PATHS || path == "/favicon.ico"
    }

    fun buildHttpResponse(statusLine: String, contentType: String, body: ByteArray, frameProbe: Boolean = false): ByteArray {
        val headers = buildString {
            append(statusLine).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; connect-src 'self'")
            if (frameProbe) append("; frame-src 'self'")
            append("\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(Charsets.US_ASCII)
        return headers + body
    }

    fun validateSender(
        mode: SessionMode,
        nativeApp: String,
        sessionPrivateMode: Boolean,
        senderSameSession: Boolean,
        senderSessionPrivateMode: Boolean,
        senderExtensionId: String?,
        senderExtensionBuiltIn: Boolean,
        senderExtensionPrivateAllowed: Boolean,
        senderExtensionEnabled: Boolean,
        senderEnvironmentType: Int,
        senderIsTopLevel: Boolean,
        senderUrl: String?,
        expectedSyntheticUrl: String?,
        payloadInIncognitoContext: Boolean?,
        payloadIsTopWindow: Boolean?,
    ): CheckResult {
        if (!sessionPrivateMode) return CheckResult.Fail(FailureReason.NOT_PRIVATE_SESSION)
        if (!senderSameSession || !senderSessionPrivateMode) {
            return CheckResult.Fail(FailureReason.UNTRUSTED_SENDER)
        }
        if (nativeApp != NATIVE_APP_NAME ||
            senderExtensionId != EXTENSION_ID ||
            !senderExtensionBuiltIn ||
            !senderExtensionPrivateAllowed ||
            !senderExtensionEnabled
        ) {
            return CheckResult.Fail(FailureReason.UNTRUSTED_SENDER)
        }
        if (senderEnvironmentType != ENV_TYPE_CONTENT_SCRIPT || !senderIsTopLevel) {
            return CheckResult.Fail(FailureReason.UNTRUSTED_SENDER)
        }
        val urlAllowed = when (mode) {
            SessionMode.SYNTHETIC ->
                expectedSyntheticUrl != null && isExactSyntheticDashboardUrl(senderUrl, expectedSyntheticUrl)

            SessionMode.LIVE -> isAllowedLivePortalUri(senderUrl)
            SessionMode.SAVED -> false
        }
        if (!urlAllowed) return CheckResult.Fail(FailureReason.UNTRUSTED_SENDER)
        if (payloadInIncognitoContext != true) {
            return CheckResult.Fail(FailureReason.NOT_INCOGNITO_CONTEXT)
        }
        if (payloadIsTopWindow != true) {
            return CheckResult.Fail(FailureReason.UNTRUSTED_SENDER)
        }
        return CheckResult.Pass
    }

    fun validateRosterEntries(entries: List<RosterEntry>, semester: Int): CheckResult {
        if (semester !in 0..12 || entries.isEmpty() || entries.size > MAX_BATCH_COURSES) {
            return CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD)
        }
        val seenCodes = HashSet<String>(entries.size)
        for (entry in entries) {
            if (!COURSE_CODE_REGEX.matches(entry.code) || !seenCodes.add(entry.code)) {
                return CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD)
            }
            if (!isSafeLabel(entry.name, 100)) {
                return CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD)
            }
            if (!entry.percent.isFinite() || entry.percent !in 0.0..100.0) {
                return CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD)
            }
        }
        return CheckResult.Pass
    }

    fun canReadSemester(entries: List<RosterEntry>, incomplete: Boolean, semester: Int): Boolean =
        !incomplete && validateRosterEntries(entries, semester) == CheckResult.Pass

    fun semesterReadTimeoutMs(courseCount: Int): Long {
        val bounded = courseCount.coerceIn(1, MAX_BATCH_COURSES)
        val computed = SEMESTER_BASE_TIMEOUT_MS + bounded * SEMESTER_PER_COURSE_TIMEOUT_MS
        return computed.coerceIn(READ_TIMEOUT_MS, MAX_SEMESTER_READ_TIMEOUT_MS)
    }

    fun verifyBatchMatchesRoster(requestedCodes: List<String>, returnedCodes: List<String>): CheckResult {
        if (requestedCodes.isEmpty() || requestedCodes.size > MAX_BATCH_COURSES) {
            return CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD)
        }
        if (requestedCodes.distinct().size != requestedCodes.size) {
            return CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD)
        }
        if (returnedCodes.size != requestedCodes.size ||
            returnedCodes.distinct().size != returnedCodes.size ||
            returnedCodes.toSet() != requestedCodes.toSet()
        ) {
            return CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD)
        }
        return CheckResult.Pass
    }

    fun verifyBatchCoursesMatchRoster(
        requestedRoster: List<RosterEntry>,
        returnedEntries: List<RosterEntry>,
    ): CheckResult {
        val codeCheck = verifyBatchMatchesRoster(
            requestedCodes = requestedRoster.map { it.code },
            returnedCodes = returnedEntries.map { it.code },
        )
        if (codeCheck is CheckResult.Fail) return codeCheck
        val expectedByCode = requestedRoster.associateBy { it.code }
        for (actual in returnedEntries) {
            val expected = expectedByCode[actual.code]
                ?: return CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD)
            if (actual.name != expected.name ||
                !actual.percent.isFinite() ||
                abs(actual.percent - expected.percent) > 1e-9
            ) {
                return CheckResult.Fail(FailureReason.UNEXPECTED_PAYLOAD)
            }
        }
        return CheckResult.Pass
    }

    fun findMissingSavedCodes(existingCodes: Set<String>, incomingCodes: Set<String>): List<String> =
        existingCodes.filterNot { it in incomingCodes }.sorted()

    fun isSafeLabel(value: String, maxLength: Int): Boolean {
        if (value.isBlank() || value.length > maxLength) return false
        return value.none { c -> c.isISOControl() || Character.getType(c) == Character.FORMAT.toInt() }
    }

    fun hasDisallowedEnvelopeKey(keys: Iterable<String>): Boolean =
        keys.any { it.lowercase(Locale.ROOT) in BLOCKED_PAYLOAD_KEYS }

    fun mapReadErrorCode(code: String?): FailureReason = when (code) {
        "ACCESS_DENIED" -> FailureReason.ACCESS_DENIED
        "RATE_LIMITED" -> FailureReason.RATE_LIMITED
        "REDIRECT_OR_NETWORK" -> FailureReason.REDIRECT_OR_NETWORK
        "VERIFICATION_OR_EXPIRED" -> FailureReason.VERIFICATION_REQUIRED
        "TIMEOUT" -> FailureReason.TIMEOUT
        "INCOMPLETE_DATA", "HTTP_ERROR" -> FailureReason.UNEXPECTED_PAYLOAD
        else -> FailureReason.UNEXPECTED_PAYLOAD
    }
}
