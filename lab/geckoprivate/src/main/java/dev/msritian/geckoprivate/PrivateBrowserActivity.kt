package dev.msritian.geckoprivate

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.util.Calendar
import java.util.Locale

class PrivateBrowserActivity : Activity() {
    private lateinit var runtime: GeckoRuntime
    private lateinit var session: GeckoSession
    private lateinit var geckoView: GeckoView
    private lateinit var statusView: TextView
    private var activeDialog: AlertDialog? = null
    private var canGoBack = false
    private var blockedOrErrored = false

    private val backCallback = OnBackInvokedCallback {
        if (canGoBack) {
            session.goBack()
        } else {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )

        statusView = TextView(this).apply {
            setText(R.string.status_loading)
            textSize = 14f
            setTextColor(Color.DKGRAY)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val closeButton = Button(this).apply {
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
        configureDelegates()
        session.open(runtime)
        geckoView.setSession(session)
        session.loadUri(PORTAL_URL)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::runtime.isInitialized) {
            runtime.configurationChanged(newConfig)
        }
    }

    private fun configureDelegates() {
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                this@PrivateBrowserActivity.canGoBack = canGoBack
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                if (!isAllowedPortalUri(request.uri)) {
                    blockedOrErrored = true
                    statusView.setText(R.string.status_blocked_external)
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                blockedOrErrored = false
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }

            override fun onSubframeLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                return if (isAllowedPortalUri(request.uri)) {
                    GeckoResult.fromValue(AllowOrDeny.ALLOW)
                } else {
                    GeckoResult.fromValue(AllowOrDeny.DENY)
                }
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String,
            ): GeckoResult<GeckoSession>? {
                statusView.setText(R.string.status_blocked_window)
                return null
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError,
            ): GeckoResult<String>? {
                blockedOrErrored = true
                statusView.text = getString(R.string.status_load_error, error.code)
                return GeckoResult.fromValue(null)
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                blockedOrErrored = false
                statusView.setText(R.string.status_loading)
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                if (!blockedOrErrored) {
                    statusView.setText(
                        if (success) R.string.status_loaded else R.string.status_stopped,
                    )
                }
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                statusView.setText(R.string.status_blocked_download)
            }
        }

        // Android sends onDismiss after selection and cancellation. Only construct
        // a Gecko response inside the guard, since confirm/dismiss consume the prompt.
        session.promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                var done = false
                fun finishOnce() {
                    if (!done) {
                        done = true
                        result.complete(prompt.dismiss())
                    }
                }
                showDialog(
                    AlertDialog.Builder(this@PrivateBrowserActivity)
                        .setTitle(prompt.title?.takeIf { it.isNotBlank() })
                        .setMessage(prompt.message)
                        .setPositiveButton(android.R.string.ok) { _, _ -> finishOnce() }
                        .setOnCancelListener { finishOnce() }
                        .setOnDismissListener { finishOnce() }
                        .create(),
                )
                return result
            }

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                fun complete(response: () -> GeckoSession.PromptDelegate.PromptResponse) {
                    if (!prompt.isComplete) result.complete(response())
                }
                showDialog(
                    AlertDialog.Builder(this@PrivateBrowserActivity)
                        .setTitle(prompt.title?.takeIf { it.isNotBlank() })
                        .setMessage(prompt.message)
                        .setPositiveButton(android.R.string.ok) { _, _ ->
                            complete { prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE) }
                        }
                        .setNegativeButton(android.R.string.cancel) { _, _ ->
                            complete { prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE) }
                        }
                        .setOnCancelListener { complete { prompt.dismiss() } }
                        .setOnDismissListener { complete { prompt.dismiss() } }
                        .create(),
                )
                return result
            }

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                fun complete(response: () -> GeckoSession.PromptDelegate.PromptResponse) {
                    if (!prompt.isComplete) result.complete(response())
                }
                val input = EditText(this@PrivateBrowserActivity).apply {
                    setText(prompt.defaultValue.orEmpty())
                }
                showDialog(
                    AlertDialog.Builder(this@PrivateBrowserActivity)
                        .setTitle(prompt.title?.takeIf { it.isNotBlank() })
                        .setMessage(prompt.message)
                        .setView(input)
                        .setPositiveButton(android.R.string.ok) { _, _ ->
                            complete { prompt.confirm(input.text.toString()) }
                        }
                        .setNegativeButton(android.R.string.cancel) { _, _ ->
                            complete { prompt.dismiss() }
                        }
                        .setOnCancelListener { complete { prompt.dismiss() } }
                        .setOnDismissListener { complete { prompt.dismiss() } }
                        .create(),
                )
                return result
            }

            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ChoicePrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val flatChoices = flattenChoices(prompt.choices)
                if (flatChoices.isEmpty()) {
                    return GeckoResult.fromValue(prompt.dismiss())
                }
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                fun complete(response: () -> GeckoSession.PromptDelegate.PromptResponse) {
                    if (!prompt.isComplete) result.complete(response())
                }
                val labels = flatChoices.map { it.label }.toTypedArray()
                val builder = AlertDialog.Builder(this@PrivateBrowserActivity)
                    .setTitle(prompt.title?.takeIf { it.isNotBlank() })
                    .setOnCancelListener { complete { prompt.dismiss() } }
                    .setOnDismissListener { complete { prompt.dismiss() } }

                if (prompt.type == GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE) {
                    val checked = BooleanArray(flatChoices.size) { flatChoices[it].selected }
                    builder
                        .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                            checked[which] = isChecked
                        }
                        .setPositiveButton(android.R.string.ok) { _, _ ->
                            val selected = flatChoices.filterIndexed { index, _ -> checked[index] }
                                .toTypedArray()
                            complete { prompt.confirm(selected) }
                        }
                        .setNegativeButton(android.R.string.cancel) { _, _ ->
                            complete { prompt.dismiss() }
                        }
                } else {
                    val selectedIndex = flatChoices.indexOfFirst { it.selected }
                    builder
                        .setSingleChoiceItems(labels, selectedIndex) { dialog, which ->
                            complete { prompt.confirm(flatChoices[which]) }
                            dialog.dismiss()
                        }
                        .setNegativeButton(android.R.string.cancel) { _, _ ->
                            complete { prompt.dismiss() }
                        }
                }
                showDialog(builder.create())
                return result
            }

            override fun onDateTimePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.DateTimePrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                if (prompt.type != GeckoSession.PromptDelegate.DateTimePrompt.Type.DATE) {
                    return GeckoResult.fromValue(prompt.dismiss())
                }
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                fun complete(response: () -> GeckoSession.PromptDelegate.PromptResponse) {
                    if (!prompt.isComplete) result.complete(response())
                }
                val calendar = Calendar.getInstance()
                val parts = prompt.defaultValue?.split("-")
                val year = parts?.getOrNull(0)?.toIntOrNull() ?: calendar.get(Calendar.YEAR)
                val month = (parts?.getOrNull(1)?.toIntOrNull()?.minus(1)) ?: calendar.get(Calendar.MONTH)
                val day = parts?.getOrNull(2)?.toIntOrNull() ?: calendar.get(Calendar.DAY_OF_MONTH)
                val dialog = DatePickerDialog(
                    this@PrivateBrowserActivity,
                    { _, y, m, d ->
                        val formatted = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                        complete { prompt.confirm(formatted) }
                    },
                    year,
                    month,
                    day,
                )
                dialog.setOnCancelListener { complete { prompt.dismiss() } }
                dialog.setOnDismissListener { complete { prompt.dismiss() } }
                if (!isFinishing && !isDestroyed) {
                    activeDialog?.dismiss()
                    activeDialog = dialog
                    dialog.show()
                } else {
                    complete { prompt.dismiss() }
                }
                return result
            }

            override fun onLoginSave(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSaveOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                GeckoResult.fromValue(request.dismiss())

            override fun onLoginSelect(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSelectOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                GeckoResult.fromValue(request.dismiss())

            override fun onAddressSave(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.AddressSaveOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                GeckoResult.fromValue(request.dismiss())

            override fun onAddressSelect(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.AddressSelectOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                GeckoResult.fromValue(request.dismiss())

            override fun onCreditCardSave(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.CreditCardSaveOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                GeckoResult.fromValue(request.dismiss())

            override fun onCreditCardSelect(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.CreditCardSelectOption>,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> =
                GeckoResult.fromValue(request.dismiss())
        }
    }

    private fun showDialog(dialog: AlertDialog) {
        if (isFinishing || isDestroyed) {
            dialog.cancel()
            return
        }
        activeDialog?.dismiss()
        activeDialog = dialog
        dialog.show()
    }

    private fun flattenChoices(
        choices: Array<GeckoSession.PromptDelegate.ChoicePrompt.Choice>?,
    ): List<GeckoSession.PromptDelegate.ChoicePrompt.Choice> {
        if (choices == null) return emptyList()
        val result = ArrayList<GeckoSession.PromptDelegate.ChoicePrompt.Choice>()
        for (choice in choices) {
            if (choice.separator || choice.disabled) continue
            val children = choice.items
            if (children != null && children.isNotEmpty()) {
                result.addAll(flattenChoices(children))
            } else {
                result.add(choice)
            }
        }
        return result
    }

    override fun onDestroy() {
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
        activeDialog?.dismiss()
        activeDialog = null
        if (::geckoView.isInitialized) {
            geckoView.releaseSession()
        }
        if (::session.isInitialized) {
            session.close()
        }
        if (isFinishing && ::runtime.isInitialized) {
            runtime.storageController.clearData(StorageController.ClearFlags.ALL)
        }
        super.onDestroy()
    }

    companion object {
        private const val PORTAL_URL = "https://parents.msrit.edu/newparents/"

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
                        .allowInsecureConnections(GeckoRuntimeSettings.HTTPS_ONLY)
                        .build(),
                ).also { sharedRuntime = it }
            }
        }

        private fun isAllowedPortalUri(rawUri: String?): Boolean {
            val uri = rawUri?.let { Uri.parse(it) } ?: return false
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            val path = uri.encodedPath ?: ""
            return scheme == "https" &&
                host == "parents.msrit.edu" &&
                (path == "/newparents" || path.startsWith("/newparents/"))
        }
    }
}
