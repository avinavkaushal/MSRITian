package dev.msritian.portal

import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.WebRequestError
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

/**
 * Fail-closed policy, URL allowlisting, roster validation, and sender checks
 * for private GeckoView portal retrieval.
 */
object PortalBridgePolicy {
    const val EXTENSION_ASSET_URI = "resource://android/assets/extension/"
    const val EXTENSION_ID = "geckocourse@msritian.invalid"
    const val NATIVE_APP_NAME = "geckocourse"
    const val LIVE_PORTAL_URL = "https://parents.msrit.edu/newparents/"
    const val LIVE_PORTAL_HOST = "parents.msrit.edu"
    const val LIVE_PORTAL_PREFIX = "/newparents"

    const val TARGET_WINDOW_CURRENT = 1
    const val ENV_TYPE_CONTENT_SCRIPT = 2

    const val READ_TIMEOUT_MS = 25_000L
    const val STEP_STALL_TIMEOUT_MS = 35_000L
    const val SEMESTER_BASE_TIMEOUT_MS = 15_000L
    const val SEMESTER_PER_COURSE_TIMEOUT_MS = 12_000L
    const val MAX_SEMESTER_READ_TIMEOUT_MS = 180_000L

    const val MAX_BATCH_COURSES = 24
    const val MAX_SINGLE_PAYLOAD_CHARS = 512_000
    const val MAX_BATCH_PAYLOAD_CHARS = 2_000_000

    val COURSE_CODE_REGEX = Regex("[A-Z0-9][A-Z0-9./_-]{0,23}")
    private val USN_TOKEN_REGEX = Regex("\\b1MS\\d{2}[A-Z]{2,4}\\d{2,3}\\b", RegexOption.IGNORE_CASE)
    private val STUDENT_NAME_REGEX = Regex("\\p{L}[\\p{L} .'\\-]*[\\p{L}.]")
    private val DISALLOWED_STUDENT_NAME_REGEX = Regex(
        "^(?:student|parent|guardian|father|mother|proctor|mentor|faculty|instructor|teacher|msrit|rit|portal|dashboard|welcome|semester|unknown|null|undefined|none|n/?a|unavailable|pending|name|usn|dob|course|attendance|cie|dr\\.?|prof\\.?)$",
        RegexOption.IGNORE_CASE,
    )
    private val TITLE_PREFIX_REGEX = Regex("^(?:dr|prof)\\.?\\s+", RegexOption.IGNORE_CASE)
    private val SALT_RANDOM = SecureRandom()
    private val SECURITY_CODE_REGEX = Regex("[A-Za-z0-9]{5}")
    private val SECURITY_CODE_ENVELOPE_KEYS = setOf(
        "type", "inIncognitoContext", "isTopWindow", "image", "mime",
    )
    private val BLOCKED_PAYLOAD_KEYS = setOf(
        "cookie", "cookies", "header", "headers", "password", "usn", "dob", "captcha", "token",
    )

    enum class FailureReason {
        NOT_PRIVATE_SESSION,
        EXTENSION_INSTALL_FAILED,
        PRIVATE_PERMISSION_DENIED,
        NOT_INCOGNITO_CONTEXT,
        UNTRUSTED_SENDER,
        UNEXPECTED_PAYLOAD,
        BLOCKED_NAVIGATION,
        BLOCKED_WINDOW,
        BLOCKED_DOWNLOAD,
        LOAD_ERROR,
        SECURITY_ERROR,
        OFFLINE,
        PAGE_STOPPED,
        SESSION_CRASHED,
        ACCESS_DENIED,
        RATE_LIMITED,
        REDIRECT_OR_NETWORK,
        VERIFICATION_REQUIRED,
        ACCOUNT_MISMATCH,
        ACCOUNT_UNCONFIRMED,
        ACCOUNT_CHANGED,
        ACCOUNT_UNAVAILABLE,
        SEMESTER_UNRESOLVED,
        SEMESTER_CONFLICT,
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

    interface SessionTarget {
        val initialUrl: String
        val allowInsecureConnections: Int
        val hidePortalDuringAutoSignIn: Boolean get() = false

        fun isAllowedTopLevelLoad(
            candidateUri: String?,
            target: Int,
            isRedirect: Boolean,
            isDirectNavigation: Boolean,
            consumedInitialLoad: Boolean,
        ): Boolean

        fun isAllowedSubframeLoad(candidateUri: String?): Boolean
        fun isAllowedLocation(url: String?, initialReached: Boolean): Boolean
        fun isAllowedSenderUrl(senderUrl: String?): Boolean
        fun onSessionClosed() {}
    }

    object LivePortalTarget : SessionTarget {
        override val initialUrl: String = LIVE_PORTAL_URL
        override val allowInsecureConnections: Int = GeckoRuntimeSettings.HTTPS_ONLY
        override val hidePortalDuringAutoSignIn: Boolean = true

        override fun isAllowedTopLevelLoad(
            candidateUri: String?,
            target: Int,
            isRedirect: Boolean,
            isDirectNavigation: Boolean,
            consumedInitialLoad: Boolean,
        ): Boolean = target == TARGET_WINDOW_CURRENT && isAllowedLivePortalUri(candidateUri)

        override fun isAllowedSubframeLoad(candidateUri: String?): Boolean =
            isAllowedLivePortalUri(candidateUri)

        override fun isAllowedLocation(url: String?, initialReached: Boolean): Boolean =
            url == null || url == "about:blank" || isAllowedLivePortalUri(url)

        override fun isAllowedSenderUrl(senderUrl: String?): Boolean =
            isAllowedLivePortalUri(senderUrl)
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

    fun validateSender(
        sessionTarget: SessionTarget,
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
        if (!sessionTarget.isAllowedSenderUrl(senderUrl)) {
            return CheckResult.Fail(FailureReason.UNTRUSTED_SENDER)
        }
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

    fun isSafeLabel(value: String, maxLength: Int): Boolean {
        if (value.isBlank() || value.length > maxLength) return false
        return value.none { c -> c.isISOControl() || Character.getType(c) == Character.FORMAT.toInt() }
    }

    fun hasDisallowedEnvelopeKey(keys: Iterable<String>): Boolean =
        keys.any { it.lowercase(Locale.ROOT) in BLOCKED_PAYLOAD_KEYS }

    fun isValidSecurityCode(code: String?): Boolean =
        code != null && SECURITY_CODE_REGEX.matches(code)

    fun isValidSecurityCodeImagePayload(
        keys: Iterable<String>,
        image: String?,
        mime: String?,
    ): Boolean {
        val keyList = keys.toList()
        if (keyList.any { it !in SECURITY_CODE_ENVELOPE_KEYS }) return false
        if (mime !in SecurityCodeImageProcessor.SUPPORTED_MIMES) return false
        return image != null && image.length in 1..SecurityCodeImageProcessor.MAX_ENCODED_IMAGE_CHARS
    }

    fun isLiveAutofillAllowed(
        sessionTarget: SessionTarget,
        senderUrl: String?,
        hasAccount: Boolean,
    ): Boolean = sessionTarget is LivePortalTarget && hasAccount && isAllowedLivePortalUri(senderUrl)

    fun normalizeUsn(usn: String): String = usn.trim().uppercase(Locale.ROOT)

    fun generateVerificationSalt(): String {
        val bytes = ByteArray(16)
        SALT_RANDOM.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    fun accountVerificationDigest(salt: String, usn: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("$salt:${normalizeUsn(usn)}".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    fun sanitizeTrustedStudentName(raw: String?): String? {
        val cleaned = raw?.trim()?.replace(Regex("\\s+"), " ") ?: return null
        if (cleaned.length !in 2..60 || !isSafeLabel(cleaned, 60)) return null
        if (cleaned.any { it.isDigit() }) return null
        if (USN_TOKEN_REGEX.containsMatchIn(cleaned)) return null
        if (!STUDENT_NAME_REGEX.matches(cleaned)) return null
        if (DISALLOWED_STUDENT_NAME_REGEX.matches(cleaned) || TITLE_PREFIX_REGEX.containsMatchIn(cleaned)) {
            return null
        }
        return cleaned
    }

    fun isSameAccount(
        capturedId: String?,
        capturedUsn: String?,
        capturedDob: LocalDate?,
        currentId: String?,
        currentUsn: String?,
        currentDob: LocalDate?,
    ): Boolean {
        if (capturedId == null) return currentId == null
        if (currentId == null || capturedUsn == null || capturedDob == null ||
            currentUsn == null || currentDob == null
        ) {
            return false
        }
        return capturedId == currentId &&
            normalizeUsn(capturedUsn) == normalizeUsn(currentUsn) &&
            capturedDob == currentDob
    }

    fun mapReadErrorCode(code: String?): FailureReason = when (code) {
        "ACCESS_DENIED" -> FailureReason.ACCESS_DENIED
        "RATE_LIMITED" -> FailureReason.RATE_LIMITED
        "REDIRECT_OR_NETWORK" -> FailureReason.REDIRECT_OR_NETWORK
        "VERIFICATION_OR_EXPIRED" -> FailureReason.VERIFICATION_REQUIRED
        "TIMEOUT" -> FailureReason.TIMEOUT
        "INCOMPLETE_DATA", "HTTP_ERROR" -> FailureReason.UNEXPECTED_PAYLOAD
        else -> FailureReason.UNEXPECTED_PAYLOAD
    }

    fun mapLoadError(errorCode: Int, errorCategory: Int): FailureReason = when {
        errorCode == WebRequestError.ERROR_OFFLINE -> FailureReason.OFFLINE
        errorCode == WebRequestError.ERROR_NET_TIMEOUT -> FailureReason.TIMEOUT
        errorCode == WebRequestError.ERROR_REDIRECT_LOOP -> FailureReason.REDIRECT_OR_NETWORK
        errorCategory == WebRequestError.ERROR_CATEGORY_SECURITY ||
            errorCode == WebRequestError.ERROR_SECURITY_SSL ||
            errorCode == WebRequestError.ERROR_SECURITY_BAD_CERT ||
            errorCode == WebRequestError.ERROR_BAD_HSTS_CERT ||
            errorCode == WebRequestError.ERROR_HTTPS_ONLY -> FailureReason.SECURITY_ERROR
        else -> FailureReason.LOAD_ERROR
    }

    fun allowsManualRestart(reason: FailureReason): Boolean = when (reason) {
        FailureReason.OFFLINE,
        FailureReason.TIMEOUT,
        FailureReason.LOAD_ERROR,
        FailureReason.SECURITY_ERROR,
        FailureReason.PAGE_STOPPED,
        FailureReason.REDIRECT_OR_NETWORK,
        FailureReason.SESSION_CRASHED,
        FailureReason.VERIFICATION_REQUIRED,
        FailureReason.ACCOUNT_MISMATCH,
        FailureReason.ACCOUNT_UNCONFIRMED,
        FailureReason.ACCOUNT_UNAVAILABLE,
        FailureReason.SEMESTER_UNRESOLVED,
        FailureReason.SEMESTER_CONFLICT,
        FailureReason.UNEXPECTED_PAYLOAD,
        FailureReason.BLOCKED_NAVIGATION,
        FailureReason.BLOCKED_WINDOW,
        FailureReason.BLOCKED_DOWNLOAD,
        FailureReason.EXTENSION_INSTALL_FAILED -> true

        FailureReason.NOT_PRIVATE_SESSION,
        FailureReason.PRIVATE_PERMISSION_DENIED,
        FailureReason.NOT_INCOGNITO_CONTEXT,
        FailureReason.UNTRUSTED_SENDER,
        FailureReason.ACCOUNT_CHANGED,
        FailureReason.ACCESS_DENIED,
        FailureReason.RATE_LIMITED -> false
    }
}
