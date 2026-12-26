// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.ui.theme.T

@Composable
fun Root(activity: MainActivity) {
    val s = TorusApp.instance.settings
    Box(Modifier.fillMaxSize().background(T.tone.bg)) {
        // The browser stays underneath everything, so the page never reloads when you open a screen.
        BrowserScreen(activity)

        val sc = UiState.screen
        AnimatedVisibility(
            visible = sc == Screen.Tabs,
            enter = fadeIn() + androidx.compose.animation.scaleIn(initialScale = 1.04f),
            exit = fadeOut() + androidx.compose.animation.scaleOut(targetScale = 1.04f),
        ) { TabsScreen(activity) }

        val page = sc != Screen.Browser && sc != Screen.Tabs
        AnimatedVisibility(
            visible = page,
            enter = slideInHorizontally { it / 3 } + fadeIn(),
            exit = slideOutHorizontally { it / 3 } + fadeOut(),
        ) {
            Box(Modifier.fillMaxSize().background(T.tone.bg)) { Pages(activity, sc) }
        }

        if (!UiState.opening && !s.onboarded) Onboarding(activity)
        Dialogs(activity)
        ToastHost()
        if (UiState.burning) BurnOverlay()
        if (UiState.covered) LockScreen(activity)
        AnimatedVisibility(visible = UiState.opening, enter = androidx.compose.animation.EnterTransition.None, exit = fadeOut()) {
            OpeningScreen { UiState.opening = false }
        }
    }
}

@Composable
private fun Pages(activity: MainActivity, sc: Screen) {
    when (sc) {
        Screen.Settings -> SettingsHome(activity)
        Screen.SettingsShields -> ShieldsSettings()
        Screen.SettingsPrivacy -> PrivacySettings()
        Screen.SettingsSearch -> SearchSettings()
        Screen.SettingsLook -> LookSettings()
        Screen.SettingsSecurity -> SecuritySettings(activity)
        Screen.SettingsSites -> SiteSettingsList()
        Screen.SettingsLists -> ListsScreen()
        Screen.SettingsTor -> TorScreen()
        Screen.Bookmarks -> BookmarksScreen(activity)
        Screen.History -> HistoryScreen(activity)
        Screen.Downloads -> DownloadsScreen(activity)
        Screen.Playlist -> PlaylistScreen()
        Screen.Passwords -> PasswordsScreen(activity)
        Screen.AddOns -> AddOnsScreen(activity)
        Screen.Report -> PrivacyReport(activity)
        Screen.About -> AboutScreen(activity)
        Screen.Assistant -> AssistantScreen(activity)
        Screen.Licences -> LicencesScreen()
        else -> {}
    }
}
