package dev.msritian.geckoprivatebridge

import java.net.URI

/**
 * Fail-closed validation rules for the synthetic private GeckoView bridge.
 */
object PrivateBridgePolicy {
    const val EXTENSION_ASSET_URI = "resource://android/assets/probe/"
    const val EXTENSION_ID = "privatebridge@msritian.invalid"
    const val NATIVE_APP_NAME = "privatebridge"
    const val EXPECTED_MARKS_JSON = "[0,null,28.5]"
    const val FIXTURE_PATH = "/fixture"
    const val EXPECTED_HTTP_REQUEST_LINE = "GET /fixture HTTP/1.1"
    const val TARGET_WINDOW_CURRENT = 1
    const val ENV_TYPE_CONTENT_SCRIPT = 2
    const val BRIDGE_TIMEOUT_MS = 20_000L
    const val SOCKET_ACCEPT_TIMEOUT_MS = 15_000
    const val SOCKET_CLIENT_READ_TIMEOUT_MS = 3_000
    const val MAX_HTTP_HEADER_LINES = 64
    const val MAX_HTTP_HEADER_LINE_LENGTH = 4096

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
        TIMEOUT,
    }

    sealed interface ValidationResult {
        data object Pass : ValidationResult
        data class Fail(val reason: FailureReason) : ValidationResult
    }

    /**
     * Checks that [candidateUri] matches [expectedFixtureUrl] byte-for-byte and represents
     * a clean `http://127.0.0.1:<port>/fixture` URL with no credentials, query, or fragment.
     */
    fun isExactFixtureUrl(candidateUri: String?, expectedFixtureUrl: String): Boolean {
        if (candidateUri.isNullOrEmpty() || candidateUri != expectedFixtureUrl) {
            return false
        }
        val parsed = runCatching { URI(expectedFixtureUrl) }.getOrNull() ?: return false
        if (parsed.scheme != "http" || parsed.host != "127.0.0.1") {
            return false
        }
        if (parsed.port !in 1..65535) {
            return false
        }
        if (parsed.rawPath != FIXTURE_PATH ||
            parsed.rawQuery != null ||
            parsed.rawFragment != null ||
            parsed.rawUserInfo != null
        ) {
            return false
        }
        return expectedFixtureUrl == "http://127.0.0.1:${parsed.port}$FIXTURE_PATH"
    }

    /**
     * Permits only the single direct load of the exact synthetic loopback fixture URL.
     */
    fun isAllowedTopLevelLoad(
        candidateUri: String?,
        expectedFixtureUrl: String,
        target: Int,
        isRedirect: Boolean,
        isDirectNavigation: Boolean,
        alreadyConsumed: Boolean,
    ): Boolean {
        return !alreadyConsumed &&
            target == TARGET_WINDOW_CURRENT &&
            !isRedirect &&
            isDirectNavigation &&
            isExactFixtureUrl(candidateUri, expectedFixtureUrl)
    }

    fun isAllowedHttpRequestLine(requestLine: String?): Boolean {
        return requestLine == EXPECTED_HTTP_REQUEST_LINE
    }

    fun buildHttpFixtureResponse(htmlBody: String): ByteArray {
        val bodyBytes = htmlBody.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(Charsets.US_ASCII)
        return headers + bodyBytes
    }

    /**
     * Validates that the native message originated from our built-in private-permitted
     * extension inside an active private session, top-level content script at the exact
     * fixture URL, reporting `inIncognitoContext == true` and the exact fictional marks.
     */
    fun validateNativeMessage(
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
        expectedFixtureUrl: String,
        payloadInIncognitoContext: Boolean?,
        payloadIsTopWindow: Boolean?,
        payloadMarks: String?,
    ): ValidationResult {
        if (!sessionPrivateMode) {
            return ValidationResult.Fail(FailureReason.NOT_PRIVATE_SESSION)
        }
        if (!senderSameSession || !senderSessionPrivateMode) {
            return ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER)
        }
        if (nativeApp != NATIVE_APP_NAME ||
            senderExtensionId != EXTENSION_ID ||
            !senderExtensionBuiltIn ||
            !senderExtensionPrivateAllowed ||
            !senderExtensionEnabled
        ) {
            return ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER)
        }
        if (senderEnvironmentType != ENV_TYPE_CONTENT_SCRIPT ||
            !senderIsTopLevel ||
            !isExactFixtureUrl(senderUrl, expectedFixtureUrl)
        ) {
            return ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER)
        }
        if (payloadInIncognitoContext != true) {
            return ValidationResult.Fail(FailureReason.NOT_INCOGNITO_CONTEXT)
        }
        if (payloadIsTopWindow != true) {
            return ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER)
        }
        if (payloadMarks != EXPECTED_MARKS_JSON) {
            return ValidationResult.Fail(FailureReason.UNEXPECTED_PAYLOAD)
        }
        return ValidationResult.Pass
    }
}
