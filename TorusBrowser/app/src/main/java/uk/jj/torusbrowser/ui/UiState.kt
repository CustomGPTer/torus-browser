// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import uk.jj.torusbrowser.engine.TabKind

enum class Screen {
    Browser, Tabs, Settings, SettingsShields, SettingsPrivacy, SettingsSearch, SettingsLook, SettingsSecurity, SettingsSites,
    SettingsLists, SettingsTor, Bookmarks, History, Downloads, Playlist, Passwords, AddOns, Report, About, Assistant, Licences,
}

/** Which screen and which sheet is showing. One activity, one source of truth. */
object UiState {
    var screen by mutableStateOf(Screen.Browser)
        private set
    private val stack = mutableStateListOf<Screen>()

    var command by mutableStateOf(false)
    var commandText by mutableStateOf("")
    var menu by mutableStateOf(false)
    var shield by mutableStateOf(false)
    var find by mutableStateOf(false)
    var assistantSheet by mutableStateOf(false)
    var tabsKind by mutableStateOf(TabKind.NORMAL)
    var locked by mutableStateOf(false)
    var burning by mutableStateOf(false)
    var opening by mutableStateOf(true)
    var siteSettingsHost by mutableStateOf("")
    var bookmarkEdit by mutableStateOf<String?>(null)
    /** The list of pop-ups stopped on this page (opened from the count beside the shield). */
    var popups by mutableStateOf(false)
    /** The crash note preview (Settings › About, or the start-up notice). */
    var crashNote by mutableStateOf(false)
    /** Back opened the tab view because the page had nowhere to go back to: one more Back leaves. */
    var exitArmed = false
    /** Goes up when the app goes to the background, so revealed passwords are hidden again. */
    var hideSecrets by mutableStateOf(0)

    /** Burn, after a confirmation unless the user chose instant Burn. */
    fun askBurn() {
        val s = uk.jj.torusbrowser.TorusApp.instance.settings
        if (!s.burnConfirm) { burning = true; return }
        uk.jj.torusbrowser.engine.Prompts.show(uk.jj.torusbrowser.engine.Ask.Confirm(null, "Burn everything?",
            "Closes every tab and deletes history, cookies, site data, cache, the downloads list and the Privacy Report. Bookmarks, passwords and Playlist stay.",
            "Burn", "Cancel") { b -> if (b == 0) burning = true })
    }

    fun go(s: Screen) {
        if (screen == s) return
        stack.add(screen)
        screen = s
    }

    fun home() {
        stack.clear()
        screen = Screen.Browser
    }

    /** Returns false when there is nothing to go back to (the browser handles back itself). */
    fun back(): Boolean {
        when {
            popups -> { popups = false; return true }
            crashNote -> { crashNote = false; return true }
            command -> { command = false; return true }
            menu -> { menu = false; return true }
            shield -> { shield = false; return true }
            assistantSheet -> { assistantSheet = false; return true }
            find -> { find = false; return true }
        }
        if (stack.isEmpty()) return false
        screen = stack.removeAt(stack.size - 1)
        return true
    }
}
