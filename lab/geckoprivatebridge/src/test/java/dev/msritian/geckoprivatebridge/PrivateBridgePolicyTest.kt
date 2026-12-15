package dev.msritian.geckoprivatebridge

import dev.msritian.geckoprivatebridge.PrivateBridgePolicy.FailureReason
import dev.msritian.geckoprivatebridge.PrivateBridgePolicy.ValidationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateBridgePolicyTest {
    private val expectedUrl = "http://127.0.0.1:43210/fixture"

    @Test
    fun exactLoopbackFixtureUrlOnly() {
        assertTrue(PrivateBridgePolicy.isExactFixtureUrl(expectedUrl, expectedUrl))
        assertFalse(PrivateBridgePolicy.isExactFixtureUrl("http://localhost:43210/fixture", expectedUrl))
        assertFalse(PrivateBridgePolicy.isExactFixtureUrl("http://127.0.0.1:43211/fixture", expectedUrl))
        assertFalse(PrivateBridgePolicy.isExactFixtureUrl("http://127.0.0.1:43210/fixture?a=1", expectedUrl))
        assertFalse(PrivateBridgePolicy.isExactFixtureUrl("http://127.0.0.1:43210/fixture#frag", expectedUrl))
        assertFalse(PrivateBridgePolicy.isExactFixtureUrl("https://127.0.0.1:43210/fixture", expectedUrl))
        assertFalse(PrivateBridgePolicy.isExactFixtureUrl("https://example.invalid/", expectedUrl))
        assertFalse(PrivateBridgePolicy.isExactFixtureUrl(null, expectedUrl))
    }

    @Test
    fun oneShotTopLevelNavigationEnforcement() {
        assertTrue(
            PrivateBridgePolicy.isAllowedTopLevelLoad(
                candidateUri = expectedUrl,
                expectedFixtureUrl = expectedUrl,
                target = PrivateBridgePolicy.TARGET_WINDOW_CURRENT,
                isRedirect = false,
                isDirectNavigation = true,
                alreadyConsumed = false,
            ),
        )
        assertFalse(
            PrivateBridgePolicy.isAllowedTopLevelLoad(
                candidateUri = expectedUrl,
                expectedFixtureUrl = expectedUrl,
                target = PrivateBridgePolicy.TARGET_WINDOW_CURRENT,
                isRedirect = false,
                isDirectNavigation = true,
                alreadyConsumed = true,
            ),
        )
        assertFalse(
            PrivateBridgePolicy.isAllowedTopLevelLoad(
                candidateUri = expectedUrl,
                expectedFixtureUrl = expectedUrl,
                target = PrivateBridgePolicy.TARGET_WINDOW_CURRENT,
                isRedirect = true,
                isDirectNavigation = true,
                alreadyConsumed = false,
            ),
        )
        assertFalse(
            PrivateBridgePolicy.isAllowedTopLevelLoad(
                candidateUri = expectedUrl,
                expectedFixtureUrl = expectedUrl,
                target = 2,
                isRedirect = false,
                isDirectNavigation = true,
                alreadyConsumed = false,
            ),
        )
        assertFalse(
            PrivateBridgePolicy.isAllowedTopLevelLoad(
                candidateUri = expectedUrl,
                expectedFixtureUrl = expectedUrl,
                target = PrivateBridgePolicy.TARGET_WINDOW_CURRENT,
                isRedirect = false,
                isDirectNavigation = false,
                alreadyConsumed = false,
            ),
        )
    }

    @Test
    fun nativeMessageRequiresPrivateSessionIncognitoContextTrustedSenderAndExactMarks() {
        assertEquals(ValidationResult.Pass, validate())

        assertEquals(
            ValidationResult.Fail(FailureReason.NOT_PRIVATE_SESSION),
            validate(sessionPrivateMode = false),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(senderSameSession = false),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(senderSessionPrivateMode = false),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(senderExtensionPrivateAllowed = false),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(senderExtensionId = "other@msritian.invalid"),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(senderExtensionBuiltIn = false),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(senderExtensionEnabled = false),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(senderEnvironmentType = 1),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(senderIsTopLevel = false),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(senderUrl = "http://127.0.0.1:43210/other"),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.NOT_INCOGNITO_CONTEXT),
            validate(payloadInIncognitoContext = false),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.NOT_INCOGNITO_CONTEXT),
            validate(payloadInIncognitoContext = null),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNTRUSTED_SENDER),
            validate(payloadIsTopWindow = false),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            validate(payloadMarks = "[0, null, 28.5]"),
        )
        assertEquals(
            ValidationResult.Fail(FailureReason.UNEXPECTED_PAYLOAD),
            validate(payloadMarks = "[0,0,28.5]"),
        )
    }

    @Test
    fun httpRequestAndResponseGuards() {
        assertTrue(PrivateBridgePolicy.isAllowedHttpRequestLine("GET /fixture HTTP/1.1"))
        assertFalse(PrivateBridgePolicy.isAllowedHttpRequestLine("GET /favicon.ico HTTP/1.1"))
        assertFalse(PrivateBridgePolicy.isAllowedHttpRequestLine("POST /fixture HTTP/1.1"))

        val response = PrivateBridgePolicy.buildHttpFixtureResponse("<p>ok</p>").decodeToString()
        assertTrue(response.contains("Cache-Control: no-store\r\n"))
        assertTrue(response.contains("Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'\r\n"))
        assertTrue(response.contains("Content-Length: 9\r\n"))
        assertTrue(response.endsWith("\r\n\r\n<p>ok</p>"))
    }

    private fun validate(
        nativeApp: String = PrivateBridgePolicy.NATIVE_APP_NAME,
        sessionPrivateMode: Boolean = true,
        senderSameSession: Boolean = true,
        senderSessionPrivateMode: Boolean = true,
        senderExtensionId: String? = PrivateBridgePolicy.EXTENSION_ID,
        senderExtensionBuiltIn: Boolean = true,
        senderExtensionPrivateAllowed: Boolean = true,
        senderExtensionEnabled: Boolean = true,
        senderEnvironmentType: Int = PrivateBridgePolicy.ENV_TYPE_CONTENT_SCRIPT,
        senderIsTopLevel: Boolean = true,
        senderUrl: String? = expectedUrl,
        payloadInIncognitoContext: Boolean? = true,
        payloadIsTopWindow: Boolean? = true,
        payloadMarks: String? = PrivateBridgePolicy.EXPECTED_MARKS_JSON,
    ): ValidationResult {
        return PrivateBridgePolicy.validateNativeMessage(
            nativeApp = nativeApp,
            sessionPrivateMode = sessionPrivateMode,
            senderSameSession = senderSameSession,
            senderSessionPrivateMode = senderSessionPrivateMode,
            senderExtensionId = senderExtensionId,
            senderExtensionBuiltIn = senderExtensionBuiltIn,
            senderExtensionPrivateAllowed = senderExtensionPrivateAllowed,
            senderExtensionEnabled = senderExtensionEnabled,
            senderEnvironmentType = senderEnvironmentType,
            senderIsTopLevel = senderIsTopLevel,
            senderUrl = senderUrl,
            expectedFixtureUrl = expectedUrl,
            payloadInIncognitoContext = payloadInIncognitoContext,
            payloadIsTopWindow = payloadIsTopWindow,
            payloadMarks = payloadMarks,
        )
    }
}
