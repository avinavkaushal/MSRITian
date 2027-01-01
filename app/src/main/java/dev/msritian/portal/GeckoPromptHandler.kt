package dev.msritian.portal

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.Dialog
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.widget.EditText
import dev.msritian.R
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import java.util.Calendar
import java.util.Locale

/**
 * Guarded prompt handling for GeckoView so choice and date dialogs check completion
 * before confirming or dismissing, while denying credential autofill, popups, redirects,
 * and file uploads.
 */
class GeckoPromptHandler(private val activity: Activity, private val beforeShow: () -> Unit = {}) : GeckoSession.PromptDelegate {
    private val dialogTheme: Int
        get() {
            val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val dark = activity.intent.getBooleanExtra(PortalSyncActivity.EXTRA_DARK, night == Configuration.UI_MODE_NIGHT_YES)
            return if (dark) R.style.MSRITianDialogDark else R.style.MSRITianDialog
        }

    private var activeDialog: Dialog? = null

    fun dismissActiveDialog() {
        activeDialog?.dismiss()
        activeDialog = null
    }

    private fun showDialog(dialog: Dialog, onAborted: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) {
            dialog.cancel()
            onAborted()
            return
        }
        activeDialog?.dismiss()
        activeDialog = dialog
        beforeShow()
        dialog.show()
        if (dialog is AlertDialog && dialog !is DatePickerDialog) dialog.stylePrompt(dialogTheme == R.style.MSRITianDialogDark)
    }

    private fun completeOnce(
        prompt: GeckoSession.PromptDelegate.BasePrompt,
        result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
        response: () -> GeckoSession.PromptDelegate.PromptResponse,
    ) {
        if (!prompt.isComplete) {
            result.complete(response())
        }
    }

    override fun onAlertPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.AlertPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
        val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
        val dialog = AlertDialog.Builder(activity, dialogTheme)
            .setTitle(prompt.title?.takeIf { it.isNotBlank() })
            .setMessage(prompt.message)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                completeOnce(prompt, result) { prompt.dismiss() }
            }
            .setOnCancelListener { completeOnce(prompt, result) { prompt.dismiss() } }
            .setOnDismissListener { completeOnce(prompt, result) { prompt.dismiss() } }
            .create()
        showDialog(dialog) { completeOnce(prompt, result) { prompt.dismiss() } }
        return result
    }

    override fun onButtonPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.ButtonPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
        val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
        val dialog = AlertDialog.Builder(activity, dialogTheme)
            .setTitle(prompt.title?.takeIf { it.isNotBlank() })
            .setMessage(prompt.message)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                completeOnce(prompt, result) {
                    prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE)
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                completeOnce(prompt, result) {
                    prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE)
                }
            }
            .setOnCancelListener { completeOnce(prompt, result) { prompt.dismiss() } }
            .setOnDismissListener { completeOnce(prompt, result) { prompt.dismiss() } }
            .create()
        showDialog(dialog) { completeOnce(prompt, result) { prompt.dismiss() } }
        return result
    }

    override fun onTextPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.TextPrompt,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
        val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
        val input = EditText(ContextThemeWrapper(activity, dialogTheme)).apply {
            setText(prompt.defaultValue.orEmpty())
        }
        val dialog = AlertDialog.Builder(activity, dialogTheme)
            .setTitle(prompt.title?.takeIf { it.isNotBlank() })
            .setMessage(prompt.message)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                completeOnce(prompt, result) { prompt.confirm(input.text.toString()) }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                completeOnce(prompt, result) { prompt.dismiss() }
            }
            .setOnCancelListener { completeOnce(prompt, result) { prompt.dismiss() } }
            .setOnDismissListener { completeOnce(prompt, result) { prompt.dismiss() } }
            .create()
        showDialog(dialog) { completeOnce(prompt, result) { prompt.dismiss() } }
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
        val labels = flatChoices.map { it.label }.toTypedArray()
        val builder = AlertDialog.Builder(activity, dialogTheme)
            .setTitle(prompt.title?.takeIf { it.isNotBlank() })
            .setOnCancelListener { completeOnce(prompt, result) { prompt.dismiss() } }
            .setOnDismissListener { completeOnce(prompt, result) { prompt.dismiss() } }

        if (prompt.type == GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE) {
            val checked = BooleanArray(flatChoices.size) { flatChoices[it].selected }
            builder
                .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                    checked[which] = isChecked
                }
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val selected = flatChoices.filterIndexed { index, _ -> checked[index] }.toTypedArray()
                    completeOnce(prompt, result) { prompt.confirm(selected) }
                }
                .setNegativeButton(android.R.string.cancel) { _, _ ->
                    completeOnce(prompt, result) { prompt.dismiss() }
                }
        } else {
            val selectedIndex = flatChoices.indexOfFirst { it.selected }
            builder
                .setSingleChoiceItems(labels, selectedIndex) { dialog, which ->
                    completeOnce(prompt, result) { prompt.confirm(flatChoices[which]) }
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel) { _, _ ->
                    completeOnce(prompt, result) { prompt.dismiss() }
                }
        }
        showDialog(builder.create()) { completeOnce(prompt, result) { prompt.dismiss() } }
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
        val calendar = Calendar.getInstance()
        val parts = prompt.defaultValue?.split("-")
        val year = parts?.getOrNull(0)?.toIntOrNull() ?: calendar.get(Calendar.YEAR)
        val month = (parts?.getOrNull(1)?.toIntOrNull()?.minus(1)) ?: calendar.get(Calendar.MONTH)
        val day = parts?.getOrNull(2)?.toIntOrNull() ?: calendar.get(Calendar.DAY_OF_MONTH)
        val dialog = DatePickerDialog(
            activity, dialogTheme,
            { _, y, m, d ->
                val formatted = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                completeOnce(prompt, result) { prompt.confirm(formatted) }
            },
            year,
            month,
            day,
        )
        dialog.setOnCancelListener { completeOnce(prompt, result) { prompt.dismiss() } }
        dialog.setOnDismissListener { completeOnce(prompt, result) { prompt.dismiss() } }
        showDialog(dialog) { completeOnce(prompt, result) { prompt.dismiss() } }
        return result
    }

    override fun onBeforeUnloadPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt,
    ) = GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))

    override fun onRepostConfirmPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt,
    ) = GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))

    override fun onFolderUploadPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.FolderUploadPrompt,
    ) = GeckoResult.fromValue(prompt.dismiss())

    override fun onWebAuthnRelatedOriginPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.WebAuthnRelatedOriginPrompt,
    ) = GeckoResult.fromValue(prompt.dismiss())

    override fun onAuthPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.AuthPrompt,
    ) = GeckoResult.fromValue(prompt.dismiss())

    override fun onColorPrompt(
        session: GeckoSession,
        prompt: GeckoSession.PromptDelegate.ColorPrompt,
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
        request: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.LoginSaveOption>,
    ) = GeckoResult.fromValue(request.dismiss())

    override fun onLoginSelect(
        session: GeckoSession,
        request: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.LoginSelectOption>,
    ) = GeckoResult.fromValue(request.dismiss())

    override fun onAddressSave(
        session: GeckoSession,
        request: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.AddressSaveOption>,
    ) = GeckoResult.fromValue(request.dismiss())

    override fun onAddressSelect(
        session: GeckoSession,
        request: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.AddressSelectOption>,
    ) = GeckoResult.fromValue(request.dismiss())

    override fun onCreditCardSave(
        session: GeckoSession,
        request: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.CreditCardSaveOption>,
    ) = GeckoResult.fromValue(request.dismiss())

    override fun onCreditCardSelect(
        session: GeckoSession,
        request: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.CreditCardSelectOption>,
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
}
