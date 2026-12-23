// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession.ContentDelegate.ContextElement
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse

/** Things the web engine asks the user. The browser screen shows the first one in the queue. */
sealed class Ask {
    abstract val tab: BrowserTab?

    class Alert(override val tab: BrowserTab?, val title: String, val message: String, val done: () -> Unit) : Ask()
    class Confirm(
        override val tab: BrowserTab?, val title: String, val message: String,
        val yes: String, val no: String, val third: String? = null, val done: (Int) -> Unit,
    ) : Ask()
    class Text(override val tab: BrowserTab?, val title: String, val message: String, val value: String, val done: (String?) -> Unit) : Ask()
    class Auth(override val tab: BrowserTab?, val host: String, val message: String, val onlyPassword: Boolean, val done: (String?, String?) -> Unit) : Ask()
    class Choice(
        override val tab: BrowserTab?, val title: String, val multiple: Boolean,
        val items: List<PromptDelegate.ChoicePrompt.Choice>, val done: (List<PromptDelegate.ChoicePrompt.Choice>?) -> Unit,
    ) : Ask()
    class Permission(
        override val tab: BrowserTab?, val host: String, val what: String, val icon: String,
        val done: (allow: Boolean, remember: Boolean) -> Unit,
    ) : Ask()
    class SaveLogin(override val tab: BrowserTab?, val host: String, val user: String, val update: Boolean, val done: (Boolean) -> Unit) : Ask()
    class PickLogin(override val tab: BrowserTab?, val host: String, val users: List<String>, val done: (Int?) -> Unit) : Ask()
    class AddOn(override val tab: BrowserTab?, val name: String, val permissions: List<String>, val title: String? = null, val done: (Boolean) -> Unit) : Ask()
    class Download(override val tab: BrowserTab?, val name: String, val size: Long, val mime: String, val done: (Boolean) -> Unit) : Ask()
    class Menu(override val tab: BrowserTab?, val element: ContextElement) : Ask()
}

object Prompts {
    val queue = mutableStateListOf<Ask>()
    var toast by mutableStateOf<Toast?>(null)

    data class Toast(val text: String, val action: String? = null, val time: Long = System.currentTimeMillis(), val onAction: (() -> Unit)? = null, val long: Boolean = false)

    fun show(a: Ask) { queue.add(a) }
    fun done(a: Ask) { queue.remove(a) }
    fun dropFor(tab: BrowserTab) { queue.removeAll { it.tab === tab } }

    fun toast(text: String, action: String? = null, long: Boolean = false, onAction: (() -> Unit)? = null) { toast = Toast(text, action, onAction = onAction, long = long) }

    /** Helper: a GeckoResult that the UI completes. */
    fun <T> result(): GeckoResult<T> = GeckoResult()

    fun dismiss(p: PromptDelegate.BasePrompt): PromptResponse = p.dismiss()
}
