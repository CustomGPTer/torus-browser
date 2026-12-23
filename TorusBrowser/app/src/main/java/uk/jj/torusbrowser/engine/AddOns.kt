// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController

data class Recommended(val slug: String, val name: String, val blurb: String)

/** Firefox add-ons. Only the ones the user installs; nothing else runs. */
object AddOns {
    val installed = mutableStateListOf<WebExtension>()
    var busy by mutableStateOf<String?>(null)
    /** A toolbar add-on's pop-up, shown in a sheet. */
    var popup by mutableStateOf<GeckoSession?>(null)
    var popupTitle by mutableStateOf("")
    val actions = mutableStateListOf<Pair<WebExtension, WebExtension.Action>>()

    val recommended = listOf(
        Recommended("ublock-origin", "uBlock Origin", "The best-known content blocker, for people who want fine control on top of Shields+."),
        Recommended("darkreader", "Dark Reader", "A dark theme for every website."),
        Recommended("bitwarden-password-manager", "Bitwarden", "Open-source password manager that syncs between your devices."),
        Recommended("sponsorblock", "SponsorBlock", "Skips sponsored segments in videos."),
        Recommended("privacy-badger17", "Privacy Badger", "Learns to block trackers as you browse, by the EFF."),
        Recommended("localcdn-fork-of-decentraleyes", "LocalCDN", "Serves common web libraries from the phone instead of CDNs that log you."),
    )

    fun init() {
        val ctl = Engine.runtime.webExtensionController
        ctl.setPromptDelegate(object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(
                extension: WebExtension, permissions: Array<String>, origins: Array<String>, dataCollection: Array<String>,
            ): GeckoResult<WebExtension.PermissionPromptResponse> {
                val r = GeckoResult<WebExtension.PermissionPromptResponse>()
                val list = describe(permissions.toList(), origins.toList(), dataCollection.toList())
                Prompts.show(Ask.AddOn(null, extension.metaData.name ?: "This add-on", list) { yes ->
                    r.complete(WebExtension.PermissionPromptResponse(yes, false, false))
                })
                return r
            }
            // More access for an add-on (in an update, or asked for while it runs) is never given
            // without asking: every new permission, site and kind of data is listed, and closing
            // the question says no.
            override fun onUpdatePrompt(ext: WebExtension, perms: Array<String>, origins: Array<String>, data: Array<String>): GeckoResult<org.mozilla.geckoview.AllowOrDeny> =
                askMore(ext, "Allow ${ext.metaData.name ?: "this add-on"} more access?", perms, origins, data)
            override fun onOptionalPrompt(ext: WebExtension, perms: Array<String>, origins: Array<String>, data: Array<String>): GeckoResult<org.mozilla.geckoview.AllowOrDeny> =
                askMore(ext, "${ext.metaData.name ?: "An add-on"} is asking for more access", perms, origins, data)
        })
        refresh()
    }

    private fun askMore(ext: WebExtension, title: String, perms: Array<String>, origins: Array<String>, data: Array<String>): GeckoResult<org.mozilla.geckoview.AllowOrDeny> {
        val r = GeckoResult<org.mozilla.geckoview.AllowOrDeny>()
        val list = describe(perms.toList(), origins.toList(), data.toList())
        if (list.isEmpty()) return GeckoResult.fromValue(org.mozilla.geckoview.AllowOrDeny.DENY)
        Prompts.show(Ask.AddOn(null, ext.metaData.name ?: "This add-on", list, title) { yes ->
            r.complete(if (yes) org.mozilla.geckoview.AllowOrDeny.ALLOW else org.mozilla.geckoview.AllowOrDeny.DENY)
        })
        return r
    }

    /** Every permission, every site and every kind of data, in plain words (unknown ones by name). */
    private fun describe(perms: List<String>, origins: List<String>, data: List<String> = emptyList()): List<String> {
        val out = ArrayList<String>()
        if (origins.any { it == "<all_urls>" || it.startsWith("*://*/") || it == "*://*/*" }) out += "Read and change everything on every website"
        else for (o in origins) out += "Read and change data on " + o.removePrefix("*://").removeSuffix("/*")
        val names = mapOf(
            "tabs" to "See your open tabs", "history" to "Read your history", "bookmarks" to "Read and change bookmarks",
            "downloads" to "Download files", "webRequest" to "Watch your web traffic", "webRequestBlocking" to "Block or change web traffic",
            "cookies" to "Read cookies", "storage" to "Store its own data", "clipboardRead" to "Read your clipboard", "clipboardWrite" to "Copy to your clipboard",
            "nativeMessaging" to "Talk to other apps", "privacy" to "Change privacy settings", "proxy" to "Route your traffic", "geolocation" to "Know your location",
            "notifications" to "Show notifications", "management" to "Manage other add-ons", "browsingData" to "Clear browsing data", "webNavigation" to "See where you go",
        )
        for (p in perms) out += names[p] ?: "Use the \"$p\" permission"
        val dataNames = mapOf(
            "authenticationInfo" to "sign-in details", "bookmarksInfo" to "bookmarks", "browsingActivity" to "browsing activity",
            "financialAndPaymentInfo" to "payment details", "healthInfo" to "health information", "locationInfo" to "location",
            "personalCommunications" to "messages", "personallyIdentifyingInfo" to "personal details", "searchTerms" to "searches",
            "websiteActivity" to "website activity", "websiteContent" to "website content", "technicalAndInteraction" to "technical and interaction data",
        )
        for (d in data) if (d != "none") out += "Collect and send your " + (dataNames[d] ?: d)
        return out.distinct()
    }

    fun refresh() {
        Engine.runtime.webExtensionController.list().accept({ list ->
            installed.clear()
            list?.filter { it.id != Engine.SHIELDS_ID && !it.isBuiltIn }?.let { installed.addAll(it) }
            for (e in installed) watch(e)
        }, {})
    }

    private fun watch(e: WebExtension) {
        e.setActionDelegate(object : WebExtension.ActionDelegate {
            override fun onBrowserAction(extension: WebExtension, session: GeckoSession?, action: WebExtension.Action) {
                actions.removeAll { it.first.id == extension.id }
                actions.add(extension to action)
            }
            override fun onTogglePopup(extension: WebExtension, action: WebExtension.Action): GeckoResult<GeckoSession>? {
                val s = GeckoSession()
                s.open(Engine.runtime)
                popupTitle = extension.metaData.name ?: ""
                popup = s
                return GeckoResult.fromValue(s)
            }
        })
    }

    fun install(slug: String) {
        busy = slug
        Engine.runtime.webExtensionController.install("https://addons.mozilla.org/firefox/downloads/latest/$slug/latest.xpi").accept({ ext ->
            busy = null
            if (ext != null) { Prompts.toast("${ext.metaData.name} added"); refresh() }
        }, { e ->
            busy = null
            val msg = e?.message ?: ""
            if (!msg.contains("USER_CANCELED", true)) Prompts.toast("Couldn't add the add-on")
        })
    }

    fun remove(e: WebExtension) {
        Engine.runtime.webExtensionController.uninstall(e).accept({ refresh(); Prompts.toast("${e.metaData.name} removed") }, { Prompts.toast("Couldn't remove it") })
    }

    fun setEnabled(e: WebExtension, on: Boolean) {
        val ctl = Engine.runtime.webExtensionController
        val r = if (on) ctl.enable(e, WebExtensionController.EnableSource.USER) else ctl.disable(e, WebExtensionController.EnableSource.USER)
        r.accept({ refresh() }, {})
    }

    fun setPrivate(e: WebExtension, on: Boolean) {
        Engine.runtime.webExtensionController.setAllowedInPrivateBrowsing(e, on).accept({ refresh() }, {})
    }

    fun closePopup() {
        popup?.close()
        popup = null
    }
}
