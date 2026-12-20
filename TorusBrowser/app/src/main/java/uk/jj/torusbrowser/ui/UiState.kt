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
