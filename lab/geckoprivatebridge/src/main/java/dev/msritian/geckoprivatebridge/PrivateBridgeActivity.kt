package dev.msritian.geckoprivatebridge

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import dev.msritian.geckoprivatebridge.PrivateBridgePolicy.FailureReason
import dev.msritian.geckoprivatebridge.PrivateBridgePolicy.ValidationResult
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread

/**
 * Isolated GeckoView private-mode + WebExtension bridge probe on a one-shot synthetic fixture.
 */
class PrivateBridgeActivity : Activity() {
    private enum class BridgeState {
        PENDING,
        PASSED,
        FAILED,
    }

    private lateinit var runtime: GeckoRuntime
    private lateinit var session: GeckoSession
    private lateinit var geckoView: GeckoView
    private lateinit var statusView: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeoutRunnable = Runnable { failClosed(FailureReason.TIMEOUT) }

    @Volatile
    private var state = BridgeState.PENDING

    @Volatile
    private var expectedFixtureUrl: String? = null

    @Volatile
    private var isClosingServer = false

    private var serverSocket: ServerSocket? = null
    private var registeredExtension: WebExtension? = null
    private var fixtureLoadPermitted = false
    private var fixtureLocationReached = false

    private val backCallback = OnBackInvokedCallback {
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )

        statusView = TextView(this).apply {
            id = R.id.bridge_status
            setText(R.string.status_starting)
            textSize = 15f
            setTextColor(Color.DKGRAY)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val closeButton = Button(this).apply {
            id = R.id.action_close
            setText(R.string.action_close)
            setOnClickListener { finish() }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#F5F5F5"))
            setPadding(32, 20, 24, 20)
            addView(statusView)
            addView(closeButton)
        }

        geckoView = GeckoView(this).apply {
            id = R.id.gecko_view
            setAutofillEnabled(false)
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            addView(header)
            addView(geckoView)
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.ime(),
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        setContentView(root)

        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            backCallback,
        )

        runtime = getOrCreateRuntime(applicationContext)
        session = GeckoSession(
            GeckoSessionSettings.Builder()
                .usePrivateMode(true)
                .build(),
        )
        if (!session.settings.usePrivateMode) {
            failClosed(FailureReason.NOT_PRIVATE_SESSION)
            return
        }

        configureDelegates()
        session.open(runtime)
        geckoView.setSession(session)

        mainHandler.postDelayed(timeoutRunnable, PrivateBridgePolicy.BRIDGE_TIMEOUT_MS)
        preparePrivateExtension()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::runtime.isInitialized) {
            runtime.configurationChanged(newConfig)
        }
    }

    private fun preparePrivateExtension() {
        runtime.webExtensionController.ensureBuiltIn(
            PrivateBridgePolicy.EXTENSION_ASSET_URI,
            PrivateBridgePolicy.EXTENSION_ID,
        ).accept(
            { installed ->
                if (isFinishing || isDestroyed || state != BridgeState.PENDING) return@accept
                if (installed == null) {
                    failClosed(FailureReason.EXTENSION_INSTALL_FAILED)
                    return@accept
                }
                statusView.setText(R.string.status_preparing_extension)
                runtime.webExtensionController
                    .setAllowedInPrivateBrowsing(installed, true)
                    .accept(
                        { permitted ->
                            if (isFinishing || isDestroyed || state != BridgeState.PENDING) {
                                return@accept
                            }
                            if (permitted == null ||
                                permitted.id != PrivateBridgePolicy.EXTENSION_ID ||
                                !permitted.isBuiltIn ||
                                !permitted.metaData.allowedInPrivateBrowsing ||
                                !permitted.metaData.enabled
                            ) {
                                failClosed(FailureReason.PRIVATE_PERMISSION_DENIED)
                                return@accept
                            }
                            startOneShotFixture(permitted)
                        },
                        {
                            if (!isFinishing && !isDestroyed) {
                                failClosed(FailureReason.PRIVATE_PERMISSION_DENIED)
                            }
                        },
                    )
            },
            {
                if (!isFinishing && !isDestroyed) {
                    failClosed(FailureReason.EXTENSION_INSTALL_FAILED)
                }
            },
        )
    }

    private fun startOneShotFixture(extension: WebExtension) {
        if (state != BridgeState.PENDING || isFinishing || isDestroyed) return
        val socket = try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        } catch (_: Exception) {
            failClosed(FailureReason.SERVER_ERROR)
            return
        }
        serverSocket = socket
        isClosingServer = false
        val url = "http://127.0.0.1:${socket.localPort}${PrivateBridgePolicy.FIXTURE_PATH}"
        expectedFixtureUrl = url
        registeredExtension = extension

        val delegate = object : WebExtension.MessageDelegate {
            override fun onMessage(
                nativeApp: String,
                message: Any,
                sender: WebExtension.MessageSender,
            ): GeckoResult<Any>? {
                val action = Runnable { handleNativeMessage(nativeApp, message, sender, url) }
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    action.run()
                } else {
                    runOnUiThread(action)
                }
                return null
            }

            override fun onConnect(port: WebExtension.Port) {
                port.disconnect()
            }
        }
        session.webExtensionController.setMessageDelegate(
            extension,
            delegate,
            PrivateBridgePolicy.NATIVE_APP_NAME,
        )

        statusView.setText(R.string.status_waiting_fixture)
        serveOneShotFixture(socket)
        session.loadUri(url)
    }

    private fun serveOneShotFixture(socket: ServerSocket) {
        thread(name = "gecko-private-fixture") {
            try {
                socket.use { server ->
                    server.soTimeout = PrivateBridgePolicy.SOCKET_ACCEPT_TIMEOUT_MS
                    server.accept().use { client ->
                        client.soTimeout = PrivateBridgePolicy.SOCKET_CLIENT_READ_TIMEOUT_MS
                        val input = BufferedReader(
                            InputStreamReader(client.getInputStream(), Charsets.US_ASCII),
                        )
                        val requestLine = readBoundedLine(input)
                        require(PrivateBridgePolicy.isAllowedHttpRequestLine(requestLine))
                        var headerLines = 0
                        while (true) {
                            val line = readBoundedLine(input) ?: break
                            if (line.isEmpty()) break
                            headerLines++
                            require(headerLines <= PrivateBridgePolicy.MAX_HTTP_HEADER_LINES)
                        }
                        val html = assets.open("fixture.html").bufferedReader(Charsets.UTF_8).use {
                            it.readText()
                        }
                        val response = PrivateBridgePolicy.buildHttpFixtureResponse(html)
                        client.getOutputStream().apply {
                            write(response)
                            flush()
                        }
                    }
                }
            } catch (err: SocketException) {
                if (!isClosingServer && state == BridgeState.PENDING) {
                    runOnUiThread { failClosed(FailureReason.SERVER_ERROR) }
                } else {
                    val _ignored = err
                }
            } catch (_: Exception) {
                if (!isClosingServer && state == BridgeState.PENDING) {
                    runOnUiThread { failClosed(FailureReason.SERVER_ERROR) }
                }
            } finally {
                closeServer()
            }
        }
    }

    private fun readBoundedLine(reader: BufferedReader): String? {
        val sb = StringBuilder()
        while (true) {
            val ch = reader.read()
            if (ch == -1) {
                return if (sb.isEmpty()) null else sb.toString()
            }
            if (ch == '\n'.code) {
                if (sb.isNotEmpty() && sb[sb.length - 1] == '\r') {
                    sb.deleteCharAt(sb.length - 1)
                }
                return sb.toString()
            }
            sb.append(ch.toChar())
            require(sb.length <= PrivateBridgePolicy.MAX_HTTP_HEADER_LINE_LENGTH)
        }
    }

    private fun handleNativeMessage(
        nativeApp: String,
        message: Any,
        sender: WebExtension.MessageSender,
        expectedUrl: String,
    ) {
        if (state != BridgeState.PENDING || isFinishing || isDestroyed) return
        val json = message as? JSONObject
        val payloadInIncognito = json?.opt("inIncognitoContext") as? Boolean
        val payloadIsTopWindow = json?.opt("isTopWindow") as? Boolean
        val payloadMarks = json?.opt("marks") as? String
        val senderMeta = sender.webExtension.metaData

        val validation = PrivateBridgePolicy.validateNativeMessage(
            nativeApp = nativeApp,
            sessionPrivateMode = session.settings.usePrivateMode,
            senderSameSession = sender.session === session,
            senderSessionPrivateMode = sender.session?.settings?.usePrivateMode == true,
            senderExtensionId = sender.webExtension.id,
            senderExtensionBuiltIn = sender.webExtension.isBuiltIn,
            senderExtensionPrivateAllowed = senderMeta.allowedInPrivateBrowsing,
            senderExtensionEnabled = senderMeta.enabled,
            senderEnvironmentType = sender.environmentType,
            senderIsTopLevel = sender.isTopLevel,
            senderUrl = sender.url,
            expectedFixtureUrl = expectedUrl,
            payloadInIncognitoContext = payloadInIncognito,
            payloadIsTopWindow = payloadIsTopWindow,
            payloadMarks = payloadMarks,
        )

        when (validation) {
            ValidationResult.Pass -> finishPass()
            is ValidationResult.Fail -> failClosed(validation.reason)
        }
    }

    private fun finishPass() {
        if (state != BridgeState.PENDING) return
        state = BridgeState.PASSED
        mainHandler.removeCallbacks(timeoutRunnable)
        closeServer()
        clearMessageDelegate()
        statusView.setText(R.string.status_pass)
        statusView.setTextColor(Color.parseColor("#1B5E20"))
    }

    private fun failClosed(reason: FailureReason) {
        if (state != BridgeState.PENDING) return
        state = BridgeState.FAILED
        mainHandler.removeCallbacks(timeoutRunnable)
        closeServer()
        clearMessageDelegate()
        if (::session.isInitialized && session.isOpen) {
            session.stop()
        }
        statusView.setText(failureStringRes(reason))
        statusView.setTextColor(Color.parseColor("#B71C1C"))
    }

    private fun failureStringRes(reason: FailureReason): Int = when (reason) {
        FailureReason.NOT_PRIVATE_SESSION -> R.string.status_fail_private_session
        FailureReason.EXTENSION_INSTALL_FAILED -> R.string.status_fail_extension_install
        FailureReason.PRIVATE_PERMISSION_DENIED -> R.string.status_fail_private_permission
        FailureReason.NOT_INCOGNITO_CONTEXT -> R.string.status_fail_not_incognito_context
        FailureReason.UNTRUSTED_SENDER -> R.string.status_fail_untrusted_sender
        FailureReason.UNEXPECTED_PAYLOAD -> R.string.status_fail_unexpected_payload
        FailureReason.BLOCKED_NAVIGATION -> R.string.status_fail_blocked_navigation
        FailureReason.BLOCKED_SUBFRAME -> R.string.status_fail_blocked_subframe
        FailureReason.BLOCKED_WINDOW -> R.string.status_fail_blocked_window
        FailureReason.BLOCKED_DOWNLOAD -> R.string.status_fail_blocked_download
        FailureReason.LOAD_ERROR -> R.string.status_fail_load_error
        FailureReason.PAGE_STOPPED -> R.string.status_fail_page_stopped
        FailureReason.SESSION_CRASHED -> R.string.status_fail_session_crashed
        FailureReason.SERVER_ERROR -> R.string.status_fail_server_error
        FailureReason.TIMEOUT -> R.string.status_fail_timeout
    }

    private fun configureDelegates() {
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                val expected = expectedFixtureUrl
                val allowed = expected != null && PrivateBridgePolicy.isAllowedTopLevelLoad(
                    candidateUri = request.uri,
                    expectedFixtureUrl = expected,
                    target = request.target,
                    isRedirect = request.isRedirect,
                    isDirectNavigation = request.isDirectNavigation,
                    alreadyConsumed = fixtureLoadPermitted,
                )
                if (!allowed) {
                    failClosed(FailureReason.BLOCKED_NAVIGATION)
                    return GeckoResult.deny()
                }
                fixtureLoadPermitted = true
                return GeckoResult.allow()
            }

            override fun onSubframeLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                failClosed(FailureReason.BLOCKED_SUBFRAME)
                return GeckoResult.deny()
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String,
            ): GeckoResult<GeckoSession>? {
                failClosed(FailureReason.BLOCKED_WINDOW)
                return null
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError,
            ): GeckoResult<String>? {
                failClosed(FailureReason.LOAD_ERROR)
                return GeckoResult.fromValue(null)
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                val expected = expectedFixtureUrl
                if (expected != null && url == expected) {
                    fixtureLocationReached = true
                    return
                }
                val isInitialBlank = !fixtureLocationReached && url == "about:blank"
                if (url != null && !isInitialBlank) {
                    failClosed(FailureReason.BLOCKED_NAVIGATION)
                }
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                if (!success) {
                    failClosed(FailureReason.PAGE_STOPPED)
                }
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                failClosed(FailureReason.BLOCKED_DOWNLOAD)
            }

            override fun onCrash(session: GeckoSession) {
                failClosed(FailureReason.SESSION_CRASHED)
            }

            override fun onKill(session: GeckoSession) {
                failClosed(FailureReason.SESSION_CRASHED)
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback,
            ) {
                callback.reject()
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission,
            ): GeckoResult<Int> {
                return GeckoResult.fromValue(
                    GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY,
                )
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback,
            ) {
                callback.reject()
            }
        }

        session.promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onBeforeUnloadPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt,
            ) = GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))

            override fun onRepostConfirmPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt,
            ) = GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onFolderUploadPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FolderUploadPrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onWebAuthnRelatedOriginPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.WebAuthnRelatedOriginPrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onAuthPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AuthPrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ChoicePrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onColorPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ColorPrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onDateTimePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.DateTimePrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onFilePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FilePrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onPopupPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.PopupPrompt,
            ) = GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))

            override fun onRedirectPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.RedirectPrompt,
            ) = GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))

            override fun onSharePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.SharePrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onLoginSave(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSaveOption>,
            ) = GeckoResult.fromValue(request.dismiss())

            override fun onLoginSelect(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSelectOption>,
            ) = GeckoResult.fromValue(request.dismiss())

            override fun onAddressSave(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.AddressSaveOption>,
            ) = GeckoResult.fromValue(request.dismiss())

            override fun onAddressSelect(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.AddressSelectOption>,
            ) = GeckoResult.fromValue(request.dismiss())

            override fun onCreditCardSave(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.CreditCardSaveOption>,
            ) = GeckoResult.fromValue(request.dismiss())

            override fun onCreditCardSelect(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.CreditCardSelectOption>,
            ) = GeckoResult.fromValue(request.dismiss())

            override fun onRequestCertificate(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.CertificateRequest,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onSelectIdentityCredentialProvider(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.ProviderSelectorPrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onSelectIdentityCredentialAccount(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.AccountSelectorPrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())

            override fun onShowPrivacyPolicyIdentityCredential(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.PrivacyPolicyPrompt,
            ) = GeckoResult.fromValue(prompt.dismiss())
        }
    }

    private fun clearMessageDelegate() {
        val ext = registeredExtension ?: return
        registeredExtension = null
        if (::session.isInitialized) {
            session.webExtensionController.setMessageDelegate(
                ext,
                null,
                PrivateBridgePolicy.NATIVE_APP_NAME,
            )
        }
    }

    private fun closeServer() {
        isClosingServer = true
        val socket = serverSocket ?: return
        serverSocket = null
        runCatching { socket.close() }
    }

    override fun onDestroy() {
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
        mainHandler.removeCallbacksAndMessages(null)
        closeServer()
        clearMessageDelegate()
        if (::geckoView.isInitialized) {
            geckoView.releaseSession()
        }
        if (::session.isInitialized) {
            session.navigationDelegate = null
            session.progressDelegate = null
            session.contentDelegate = null
            session.permissionDelegate = null
            session.promptDelegate = null
            if (session.isOpen) {
                session.stop()
                session.close()
            }
        }
        if (isFinishing && ::runtime.isInitialized) {
            runtime.storageController.clearData(StorageController.ClearFlags.ALL)
        }
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var sharedRuntime: GeckoRuntime? = null

        private fun getOrCreateRuntime(context: Context): GeckoRuntime {
            sharedRuntime?.let { return it }
            return synchronized(this) {
                sharedRuntime ?: GeckoRuntime.create(
                    context,
                    GeckoRuntimeSettings.Builder()
                        .loginAutofillEnabled(false)
                        .consoleOutput(false)
                        .debugLogging(false)
                        .remoteDebuggingEnabled(false)
                        .aboutConfigEnabled(false)
                        .translationsOfferPopup(false)
                        .allowInsecureConnections(GeckoRuntimeSettings.ALLOW_ALL)
                        .build(),
                ).also { sharedRuntime = it }
            }
        }
    }
}
