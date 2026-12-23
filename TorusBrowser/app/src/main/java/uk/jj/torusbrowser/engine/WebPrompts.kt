// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import android.content.Intent
import android.net.Uri
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse
import uk.jj.torusbrowser.TorusApp

/** Dialogs a page can ask for (alert, confirm, select lists, file pickers, passwords…), shown in the app's own style. */
class WebPrompts(private val tab: BrowserTab) : PromptDelegate {
    private fun host() = tab.host.ifEmpty { "This page" }

    override fun onAlertPrompt(session: GeckoSession, prompt: PromptDelegate.AlertPrompt): GeckoResult<PromptResponse> {
        val r = GeckoResult<PromptResponse>()
        Prompts.show(Ask.Alert(tab, prompt.title ?: host() + " says", prompt.message ?: "") { r.completeOnce { prompt.dismiss() } })
        return r
    }

    override fun onButtonPrompt(session: GeckoSession, prompt: PromptDelegate.ButtonPrompt): GeckoResult<PromptResponse> {
        val r = GeckoResult<PromptResponse>()
        Prompts.show(Ask.Confirm(tab, prompt.title ?: host() + " says", prompt.message ?: "", "OK", "Cancel") { b ->
            r.completeOnce { if (b == 0) prompt.confirm(PromptDelegate.ButtonPrompt.Type.POSITIVE) else prompt.confirm(PromptDelegate.ButtonPrompt.Type.NEGATIVE) }
        })
        return r
    }

    override fun onTextPrompt(session: GeckoSession, prompt: PromptDelegate.TextPrompt): GeckoResult<PromptResponse> {
        val r = GeckoResult<PromptResponse>()
        Prompts.show(Ask.Text(tab, prompt.title ?: host() + " says", prompt.message ?: "", prompt.defaultValue ?: "") { v ->
            r.completeOnce { if (v == null) prompt.dismiss() else prompt.confirm(v) }
        })
        return r
    }

    override fun onAuthPrompt(session: GeckoSession, prompt: PromptDelegate.AuthPrompt): GeckoResult<PromptResponse> {
        val r = GeckoResult<PromptResponse>()
        val onlyPass = prompt.authOptions.flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD != 0
        Prompts.show(Ask.Auth(tab, Uri.parse(prompt.authOptions.uri ?: "").host ?: host(), prompt.message ?: "", onlyPass) { u, p ->
            r.completeOnce { when {
                    p == null -> prompt.dismiss()
                    onlyPass -> prompt.confirm(p)
                    else -> prompt.confirm(u ?: "", p)
                } }
        })
        return r
    }

    override fun onChoicePrompt(session: GeckoSession, prompt: PromptDelegate.ChoicePrompt): GeckoResult<PromptResponse> {
        val r = GeckoResult<PromptResponse>()
        val flat = ArrayList<PromptDelegate.ChoicePrompt.Choice>()
        fun walk(items: Array<PromptDelegate.ChoicePrompt.Choice>) { for (c in items) { if (c.items != null) { flat += c; walk(c.items!!) } else flat += c } }
        walk(prompt.choices)
        Prompts.show(Ask.Choice(tab, prompt.title ?: "", prompt.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE, flat) { picked ->
            r.completeOnce { if (picked == null) prompt.dismiss() else prompt.confirm(picked.toTypedArray()) }
        })
        return r
    }

    override fun onColorPrompt(session: GeckoSession, prompt: PromptDelegate.ColorPrompt): GeckoResult<PromptResponse> {
        val r = GeckoResult<PromptResponse>()
        Prompts.show(Ask.Text(tab, "Pick a colour", "Type a colour like #8B5CF6", prompt.defaultValue ?: "#000000") { v ->
            r.completeOnce { if (v == null || !Regex("^#[0-9a-fA-F]{6}$").matches(v)) prompt.dismiss() else prompt.confirm(v.lowercase()) }
        })
        return r
    }

    override fun onDateTimePrompt(session: GeckoSession, prompt: PromptDelegate.DateTimePrompt): GeckoResult<PromptResponse> {
        val r = GeckoResult<PromptResponse>()
        val hint = when (prompt.type) {
            PromptDelegate.DateTimePrompt.Type.DATE -> "YYYY-MM-DD"
            PromptDelegate.DateTimePrompt.Type.TIME -> "HH:MM"
            PromptDelegate.DateTimePrompt.Type.MONTH -> "YYYY-MM"
            PromptDelegate.DateTimePrompt.Type.WEEK -> "YYYY-Www"
            else -> "YYYY-MM-DDTHH:MM"
        }
        Prompts.show(Ask.Text(tab, prompt.title ?: "Choose", "Format: $hint", prompt.defaultValue ?: "") { v ->
            r.completeOnce { if (v == null) prompt.dismiss() else prompt.confirm(v) }
        })
        return r
    }

    override fun onFilePrompt(session: GeckoSession, prompt: PromptDelegate.FilePrompt): GeckoResult<PromptResponse> {
        val r = GeckoResult<PromptResponse>()
        val ui = Tabs.ui
        if (ui == null) r.completeOnce { prompt.dismiss() } else ui.pickFile(prompt, r)
        return r
    }

    override fun onPopupPrompt(session: GeckoSession, prompt: PromptDelegate.PopupPrompt): GeckoResult<PromptResponse> {
        // Pop-ups that open without a tap are blocked quietly and listed by the shield (no message).
        Tabs.recordPopup(tab, prompt.targetUri?.takeIf { it.startsWith("http") }, "no-tap")
        return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))
    }

    override fun onBeforeUnloadPrompt(session: GeckoSession, prompt: PromptDelegate.BeforeUnloadPrompt): GeckoResult<PromptResponse> {
        val r = GeckoResult<PromptResponse>()
        Prompts.show(Ask.Confirm(tab, "Leave this page?", "Changes you made may not be saved.", "Leave", "Stay") { b ->
            r.completeOnce { prompt.confirm(if (b == 0) AllowOrDeny.ALLOW else AllowOrDeny.DENY) }
        })
        return r
    }

    override fun onRepostConfirmPrompt(session: GeckoSession, prompt: PromptDelegate.RepostConfirmPrompt): GeckoResult<PromptResponse> {
        val r = GeckoResult<PromptResponse>()
        Prompts.show(Ask.Confirm(tab, "Send the form again?", "This page needs to resend what you entered, which may repeat an action such as a payment.", "Resend", "Cancel") { b ->
            r.completeOnce { prompt.confirm(if (b == 0) AllowOrDeny.ALLOW else AllowOrDeny.DENY) }
        })
        return r
    }

    override fun onSharePrompt(session: GeckoSession, prompt: PromptDelegate.SharePrompt): GeckoResult<PromptResponse> {
        val text = listOfNotNull(prompt.title, prompt.text, prompt.uri).joinToString("\n")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        Tabs.ui?.openExternal(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return GeckoResult.fromValue(prompt.confirm(PromptDelegate.SharePrompt.Result.SUCCESS))
    }

    // ---- Passwords -------------------------------------------------------------
    override fun onLoginSave(session: GeckoSession, request: PromptDelegate.AutocompleteRequest<Autocomplete.LoginSaveOption>): GeckoResult<PromptResponse>? {
        val s = TorusApp.instance.settings
        if (tab.isPrivate || !s.savePasswords) return GeckoResult.fromValue(request.dismiss())
        val option = request.options.firstOrNull() ?: return GeckoResult.fromValue(request.dismiss())
        val e = option.value
        // The exact site (scheme, host and port) and sign-in realm: a login saved for a related
        // site (a parent or child domain) is never the one updated.
        val pw = TorusApp.instance.passwords
        val existing = pw.exact(e.origin, e.httpRealm, e.username ?: "")
        val r = GeckoResult<PromptResponse>()
        Prompts.show(Ask.SaveLogin(tab, pw.siteLabel(e.origin), e.username ?: "", existing != null) { yes ->
            if (yes) {
                pw.upsert(e.origin, e.formActionOrigin, e.httpRealm, e.username ?: "", e.password, existing?.guid) { ok ->
                    if (!ok) Prompts.toast("Couldn't save the password. The saved passwords were left as they were.")
                }
                r.completeOnce { request.confirm(option) }
            } else r.completeOnce { request.dismiss() }
        })
        return r
    }

    override fun onLoginSelect(session: GeckoSession, request: PromptDelegate.AutocompleteRequest<Autocomplete.LoginSelectOption>): GeckoResult<PromptResponse>? {
        val opts = request.options
        if (opts.isEmpty()) return GeckoResult.fromValue(request.dismiss())
        val r = GeckoResult<PromptResponse>()
        Prompts.show(Ask.PickLogin(tab, tab.host, opts.map { it.value.username ?: "(no username)" }) { i ->
            r.completeOnce { if (i == null) request.dismiss() else request.confirm(opts[i]) }
        })
        return r
    }
}

/**
 * Answers the page once. A quick double tap on a dialog button (or the page closing the dialog
 * as it's answered) would otherwise answer twice, and the engine throws, closing the app.
 */
private val answered = java.util.Collections.newSetFromMap(java.util.WeakHashMap<GeckoResult<*>, Boolean>())
fun <T> GeckoResult<T>.completeOnce(make: () -> T) {
    // The answer itself (prompt.confirm or dismiss, which throw if a prompt is answered twice) is
    // made inside the guard, and only the first answer is ever made.
    synchronized(answered) { if (!answered.add(this)) return }
    runCatching { complete(make()) }
}

/** Gives the engine the saved passwords for a site (on this phone only). */
object LoginStore : Autocomplete.StorageDelegate {
    private fun entry(l: uk.jj.torusbrowser.data.Login) = Autocomplete.LoginEntry.Builder()
        .guid(l.guid).origin(l.origin).formActionOrigin(l.formActionOrigin).httpRealm(l.httpRealm)
        .username(l.username).password(l.password).build()

    override fun onLoginFetch(domain: String): GeckoResult<Array<Autocomplete.LoginEntry>>? {
        val s = TorusApp.instance.settings
        if (!s.savePasswords) return GeckoResult.fromValue(emptyArray())
        return GeckoResult.fromValue(TorusApp.instance.passwords.forDomain(domain).map { entry(it) }.toTypedArray())
    }

    override fun onLoginFetch(): GeckoResult<Array<Autocomplete.LoginEntry>>? =
        GeckoResult.fromValue(TorusApp.instance.passwords.logins.map { entry(it) }.toTypedArray())

    override fun onLoginSave(login: Autocomplete.LoginEntry) {
        // Saving is confirmed by the user in WebPrompts.onLoginSave.
    }

    override fun onLoginUsed(login: Autocomplete.LoginEntry, usedFields: Int) {
        login.guid?.let { TorusApp.instance.passwords.used(it) }
    }
}
