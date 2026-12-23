// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * Every user setting. Each one is Compose state (screens update as it changes)
 * backed by SharedPreferences on the phone. Nothing here ever leaves the phone.
 */
class Settings(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _changes = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val changes: SharedFlow<String> = _changes

    // ---- First run ----
    var onboarded by bool("onboarded", false)
    var firstRun by long("first_run", 0L)

    // ---- Search ----
    var searchEngine by str("search_engine", "brave")
    var customSearch by str("custom_search", "")
    var searchSuggestions by bool("search_suggestions", false)

    // ---- Look and layout ----
    var barBottom by bool("bar_bottom", true)
    var hideBarOnScroll by bool("hide_bar", true)
    var theme by str("theme", "system")          // system | dark | light
    var wallpaper by int("wallpaper", 0)
    var textScale by float("text_scale", 1.0f)
    var showStatsOnNewTab by bool("ntp_stats", true)
    var sounds by bool("sounds", true)
    var askedNotifications by bool("asked_notifications", false)
    var haptics by bool("haptics", true)
    var newsOn by bool("news_on", false)
    var newsSources by strSet("news_sources", setOf("bbc", "guardian", "sky", "verge"))

    // ---- Shields+ ----
    var shieldsLevel by str("shields_level", "standard")   // standard | aggressive | off
    var cookieReject by bool("cookie_reject", true)
    var cleanLinks by bool("clean_links", true)
    var skipAmp by bool("skip_amp", true)
    var cosmetic by bool("cosmetic", true)
    var bounceProtection by bool("bounce_protection", true)
    var fingerprint by bool("fingerprint", true)
    var httpsOnly by bool("https_only", true)
    var dns by str("dns", "quad9")                  // quad9 | cloudflare | mullvad | adguard | nextdns | custom | off
    var dnsCustom by str("dns_custom", "")
    var dnsStrict by bool("dns_strict", false)
    var gpc by bool("gpc", true)
    var listUpdates by bool("list_updates", true)
    var siteOff by strSet("site_off", emptySet())         // Shields off on these sites
    var autoplayBlock by bool("autoplay_block", true)
    var dataSaver by str("data_saver", "off")             // off | mobile | always

    // ---- Cookies and data ----
    var forgetByDefault by bool("forget_default", true)
    var keepSites by strSet("keep_sites", emptySet())
    var visitedSites by strSet("visited_sites", emptySet())
    var history by bool("history", true)
    var restoreTabs by bool("restore_tabs", true)

    // ---- Per site ----
    var jsOff by strSet("js_off", emptySet())
    var desktopSites by strSet("desktop_sites", emptySet())
    var autoplayAllowed by strSet("autoplay_allowed", emptySet())
    var neverTranslate by strSet("never_translate", emptySet())

    // ---- Security ----
    var vpnMode by str("vpn_mode", "off")                  // off | warn | block
    var lockApp by bool("lock_app", false)
    var lockPrivate by bool("lock_private", false)
    var screenshotsInPrivate by bool("private_screenshots", false)
    var savePasswords by bool("save_passwords", true)
    /** Ask before Burn (off makes Burn instant). */
    var burnConfirm by bool("burn_confirm", true)
    /** Saved site switches were moved to the public suffix list once (1.0.8). */
    var pslMigrated by bool("psl_migrated", false)

    // ---- Extras ----
    var aiEnabled by bool("ai_enabled", false)
    var aiModelFile by str("ai_model_file", "")
    var readerTheme by str("reader_theme", "dark")
    var updateCheck by bool("update_check", true)
    var lastUpdateCheck by long("last_update_check", 0L)
    var latestVersion by str("latest_version", "")
    var addonsSeen by bool("addons_seen", false)

    // ------------------------------------------------------------------------
    fun toggleIn(name: String, set: Set<String>, value: String): Set<String> =
        if (value in set) set - value else set + value

    private fun changed(key: String) { _changes.tryEmit(key) }

    private inner class Pref<T>(
        val key: String,
        read: () -> T,
        val write: SharedPreferences.Editor.(T) -> Unit,
    ) : ReadWriteProperty<Any?, T> {
        val state: MutableState<T> = mutableStateOf(read())
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            if (state.value == value) return
            state.value = value
            sp.edit().apply { write(value) }.apply()
            changed(key)
        }
    }

    private fun bool(k: String, d: Boolean) = Pref(k, { sp.getBoolean(k, d) }, { putBoolean(k, it) })
    private fun str(k: String, d: String) = Pref(k, { sp.getString(k, d) ?: d }, { putString(k, it) })
    private fun int(k: String, d: Int) = Pref(k, { sp.getInt(k, d) }, { putInt(k, it) })
    private fun long(k: String, d: Long) = Pref(k, { sp.getLong(k, d) }, { putLong(k, it) })
    private fun float(k: String, d: Float) = Pref(k, { sp.getFloat(k, d) }, { putFloat(k, it) })
    private fun strSet(k: String, d: Set<String>) =
        Pref(k, { sp.getStringSet(k, d)?.toSet() ?: d }, { putStringSet(k, it.toSet()) })

    /** Wipes every setting (used by "Reset Torus Browser"). */
    fun resetAll() { sp.edit().clear().commit() }
}
