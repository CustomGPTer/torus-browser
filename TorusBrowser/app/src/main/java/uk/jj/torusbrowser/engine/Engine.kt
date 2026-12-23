// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoPreferenceController.SetGeckoPreference
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.WebExtension
import uk.jj.torusbrowser.BuildConfig
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.data.Settings
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The web engine (GeckoView) and Torus Shields+, its built-in protection.
 * One runtime for the whole app; every tab is a GeckoSession on it.
 */
object Engine {
    private const val TAG = "TorusEngine"
    const val SHIELDS_ID = "shields@torusapps.com"
    /** Must match assets/shields/manifest.json, and goes up with every change to Shields. */
    const val SHIELDS_VERSION = "1.0.8"

    lateinit var runtime: GeckoRuntime
        private set
    var shields: WebExtension? = null
        private set

    /** moz-extension://…/ base of the Shields pages (reader, Tor start page, warnings). */
    var shieldsBase by mutableStateOf("")
        private set
    var ready by mutableStateOf(false)
        private set
    var rules by mutableIntStateOf(0)
        private set
    /** True when the running lists are incomplete (a list couldn't be read, or the build failed). */
    var degraded by mutableStateOf(false)
        private set
    /** Lists that should be running and aren't. */
    var missingLists by mutableStateOf<List<String>>(emptyList())
        private set
    /** The level the running lists were built for. */
    var builtLevel by mutableStateOf("")
        private set
    /** The built-in Shields version that is actually running (checked against this app's copy). */
    var shieldsVersion by mutableStateOf("")
        private set

    /** Messages from Shields: "blocked", "tally", "cleaned", "claimed", "listsUpdated"… */
    val events = MutableSharedFlow<JSONObject>(extraBufferCapacity = 512)

    private var port: WebExtension.Port? = null
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val queued = ArrayList<JSONObject>()
    // A failed background job (saving history, the Privacy Report, a download) is logged, never closes the app.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> uk.jj.torusbrowser.data.CrashNote.background(e) })
    private lateinit var settings: Settings

    fun init(app: TorusApp) {
        settings = app.settings
        val s = settings
        val config = writeEngineConfig(app)
        val blocking = ContentBlocking.Settings.Builder()
            // Shields+ does the blocking itself; Firefox's own lists would phone Mozilla for updates.
            .antiTracking(ContentBlocking.AntiTracking.NONE)
            .safeBrowsing(ContentBlocking.SafeBrowsing.NONE)
            .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.NONE)
            // Total cookie isolation: every site gets its own cookie jar.
            .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
            .cookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
            .queryParameterStrippingEnabled(s.cleanLinks)
            .queryParameterStrippingPrivateBrowsingEnabled(s.cleanLinks)
            .queryParameterStrippingStripList("fbclid", "gclid", "dclid", "msclkid", "mc_eid", "mc_cid", "oly_anon_id", "oly_enc_id",
                "_hsenc", "__hssc", "__hstc", "__hsfp", "_hsmi", "hsctatracking", "vero_id", "wickedid", "yclid", "twclid", "ttclid", "igshid")
            .bounceTrackingProtectionMode(bounceMode(s))
            .build()
        val rs = GeckoRuntimeSettings.Builder()
            .configFilePath(config.absolutePath)
            .contentBlocking(blocking)
            .consoleOutput(BuildConfig.DEBUG)
            .debugLogging(false)
            .remoteDebuggingEnabled(false)
            .aboutConfigEnabled(false)
            .javaScriptEnabled(true)
            .globalPrivacyControlEnabled(s.gpc)
            .allowInsecureConnections(if (s.httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL)
            .trustedRecursiveResolverMode(trrMode(s))
            .trustedRecursiveResolverUri(trrUri(s))
            .preferredColorScheme(colorScheme(s))
            .loginAutofillEnabled(s.savePasswords)
            .webManifest(true)
            .extensionsWebAPIEnabled(true)
            .extensionsProcessEnabled(true)
            .translationsOfferPopup(false)
            .fontSizeFactor(s.textScale)
            .automaticFontSizeAdjustment(false)
            .inputAutoZoomEnabled(true)
            .doubleTapZoomingEnabled(true)
            .forceUserScalableEnabled(true)
            .build()
        runtime = GeckoRuntime.create(app, rs)
        runtime.settings.setFingerprintingProtection(s.fingerprint)
        runtime.settings.setFingerprintingProtectionPrivateBrowsing(true)
        runtime.settings.setBaselineFingerprintingProtection(true)
        applyLivePrefs(torOpen = false)
        installShields()
        scope.launch { s.changes.collect { onSetting(it) } }
    }

    private fun bounceMode(s: Settings) =
        if (s.bounceProtection) ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED
        else ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_DISABLED

    fun trrUri(s: Settings): String = when (s.dns) {
        "cloudflare" -> "https://mozilla.cloudflare-dns.com/dns-query"
        "mullvad" -> "https://dns.mullvad.net/dns-query"
        "adguard" -> "https://dns.adguard-dns.com/dns-query"
        "nextdns" -> "https://firefox.dns.nextdns.io/"
        "custom" -> s.dnsCustom.ifBlank { "https://dns.quad9.net/dns-query" }
        else -> "https://dns.quad9.net/dns-query"
    }

    fun trrMode(s: Settings): Int = when {
        s.dns == "off" -> GeckoRuntimeSettings.TRR_MODE_OFF
        s.dnsStrict -> GeckoRuntimeSettings.TRR_MODE_ONLY
        else -> GeckoRuntimeSettings.TRR_MODE_FIRST
    }

    private fun colorScheme(s: Settings) = when (s.theme) {
        "dark" -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
        "light" -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
        else -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
    }

    /**
     * Engine preferences written before the engine starts. Each one closes a
     * way the engine could talk to someone the user didn't choose.
     */
    private val startPrefs = LinkedHashMap<String, Any>()

    private fun writeEngineConfig(ctx: Context): File {
        val prefs = startPrefs
        prefs += linkedMapOf<String, Any>(
            // No Mozilla services in the background
            "toolkit.telemetry.enabled" to false, "toolkit.telemetry.unified" to false, "datareporting.healthreport.uploadEnabled" to false,
            "datareporting.policy.dataSubmissionEnabled" to false, "browser.ping-centre.telemetry" to false, "app.normandy.enabled" to false,
            "app.shield.optoutstudies.enabled" to false, "browser.region.update.enabled" to false, "browser.region.network.url" to "",
            "network.captive-portal-service.enabled" to false, "network.connectivity-service.enabled" to false, "captivedetect.canonicalURL" to "",
            "dom.push.enabled" to false, "dom.push.connection.enabled" to false, "extensions.getAddons.cache.enabled" to false,
            "browser.safebrowsing.malware.enabled" to false, "browser.safebrowsing.phishing.enabled" to false,
            "browser.safebrowsing.downloads.enabled" to false, "browser.safebrowsing.downloads.remote.enabled" to false,
            "dom.private-attribution.submission.enabled" to false, "geo.provider.network.url" to "",
            // No guessing ahead: nothing is fetched before you tap it
            "network.dns.disablePrefetch" to true, "network.dns.disablePrefetchFromHTTPS" to true, "network.prefetch-next" to false,
            "network.predictor.enabled" to false, "network.predictor.enable-prefetch" to false, "network.http.speculative-parallel-limit" to 0,
            "browser.places.speculativeConnect.enabled" to false, "network.preload" to false,
            // Leaks
            "media.peerconnection.ice.default_address_only" to true, "media.peerconnection.ice.no_host" to true,
            "media.peerconnection.ice.proxy_only_if_behind_proxy" to true, "dom.battery.enabled" to false, "beacon.enabled" to false,
            "network.http.referer.XOriginTrimmingPolicy" to 2, "network.IDN_show_punycode" to true, "security.OCSP.enabled" to 0,
            "privacy.partition.network_state" to true, "privacy.partition.serviceWorkers" to true,
            "privacy.query_stripping.strip_on_share.enabled" to true, "dom.security.https_first" to true,
            "browser.contentblocking.report.lockwise.enabled" to false, "signon.firefoxRelay.feature" to "disabled",
            "dom.webnotifications.enabled" to true, "permissions.default.desktop-notification" to 0,
            "media.autoplay.default" to 1, "media.autoplay.blocking_policy" to 0,
            "pdfjs.disabled" to false, "browser.translations.enable" to true, "browser.translations.automaticallyPopup" to false,
            "layout.css.prefers-color-scheme.content-override" to 2,
        )
        if (BuildConfig.DEBUG) {
            // Test builds run in a software-only emulator.
            prefs["gfx.webrender.software"] = true
            prefs["layers.gpu-process.enabled"] = false
        }
        val sb = StringBuilder("prefs:\n")
        for ((k, v) in prefs) {
            val value = when (v) { is String -> "\"" + v.replace("\"", "\\\"") + "\""; else -> v.toString() }
            sb.append("  ").append(k).append(": ").append(value).append('\n')
        }
        val f = File(ctx.filesDir, "geckoview-config.yaml")
        f.writeText(sb.toString())
        return f
    }

    /** Preferences that change while the browser runs. WebRTC is off everywhere while a Tor tab is open. */
    fun applyLivePrefs(torOpen: Boolean) {
        // Every start-up preference again, through the engine's own preference API, so they hold
        // whether or not the engine read the start-up file.
        val all = ArrayList<SetGeckoPreference<*>>()
        for ((k, v) in startPrefs) when (v) {
            is Boolean -> all += SetGeckoPreference.setBoolPref(k, v, GeckoPreferenceController.PREF_BRANCH_USER)
            is Int -> all += SetGeckoPreference.setIntPref(k, v, GeckoPreferenceController.PREF_BRANCH_USER)
            is String -> all += SetGeckoPreference.setStringPref(k, v, GeckoPreferenceController.PREF_BRANCH_USER)
        }
        val list = all + listOf(
            SetGeckoPreference.setBoolPref("media.peerconnection.enabled", !torOpen, GeckoPreferenceController.PREF_BRANCH_USER),
            SetGeckoPreference.setBoolPref("beacon.enabled", false, GeckoPreferenceController.PREF_BRANCH_USER),
            SetGeckoPreference.setBoolPref("dom.push.enabled", false, GeckoPreferenceController.PREF_BRANCH_USER),
            SetGeckoPreference.setBoolPref("network.prefetch-next", false, GeckoPreferenceController.PREF_BRANCH_USER),
            SetGeckoPreference.setBoolPref("network.dns.disablePrefetch", true, GeckoPreferenceController.PREF_BRANCH_USER),
            SetGeckoPreference.setIntPref("network.http.speculative-parallel-limit", 0, GeckoPreferenceController.PREF_BRANCH_USER),
            SetGeckoPreference.setBoolPref("network.captive-portal-service.enabled", false, GeckoPreferenceController.PREF_BRANCH_USER),
            SetGeckoPreference.setBoolPref("network.connectivity-service.enabled", false, GeckoPreferenceController.PREF_BRANCH_USER),
            SetGeckoPreference.setBoolPref("media.peerconnection.ice.proxy_only_if_behind_proxy", true, GeckoPreferenceController.PREF_BRANCH_USER),
        )
        runCatching {
            GeckoPreferenceController.setGeckoPrefs(list).accept({ r ->
                val bad = r?.filterValues { !it }?.keys.orEmpty()
                if (bad.isNotEmpty()) Log.w(TAG, "prefs not set: $bad") else Log.i(TAG, "prefs set: ${list.size}")
            }, { e -> Log.w(TAG, "prefs failed: $e") })
        }.onFailure { Log.w(TAG, "prefs: $it") }
    }

    private fun onSetting(key: String) {
        val s = settings
        val rs = runtime.settings
        when (key) {
            "gpc" -> rs.setGlobalPrivacyControl(s.gpc)
            "https_only" -> rs.setAllowInsecureConnections(if (s.httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL)
            "dns", "dns_custom", "dns_strict" -> { rs.setTrustedRecursiveResolverUri(trrUri(s)); rs.setTrustedRecursiveResolverMode(trrMode(s)) }
            "fingerprint" -> rs.setFingerprintingProtection(s.fingerprint)
            "theme" -> rs.setPreferredColorScheme(colorScheme(s))
            "save_passwords" -> rs.setLoginAutofillEnabled(s.savePasswords)
            "text_scale" -> rs.setFontSizeFactor(s.textScale)
            "clean_links" -> rs.contentBlocking.setQueryParameterStrippingEnabled(s.cleanLinks).setQueryParameterStrippingPrivateBrowsingEnabled(s.cleanLinks)
            "bounce_protection" -> rs.contentBlocking.setBounceTrackingProtectionMode(bounceMode(s))
        }
        if (key in CONFIG_KEYS) sendConfig()
    }

    private val CONFIG_KEYS = setOf("shields_level", "site_off", "cosmetic", "clean_links", "skip_amp", "cookie_reject", "data_saver", "vpn_mode", "list_updates")

    // ---- Shields+ ---------------------------------------------------------------
    private fun installShields() {
        val ctl = runtime.webExtensionController
        ctl.ensureBuiltIn("resource://android/assets/shields/", SHIELDS_ID).accept({ ext ->
            if (ext == null) return@accept
            shields = ext
            shieldsBase = ext.metaData.baseUrl
            ext.setMessageDelegate(messageDelegate, "browser")
            ctl.setAllowedInPrivateBrowsing(ext, true)
            Tabs.tabs.forEach { Tabs.attachShields(it) }
            Log.i(TAG, "Shields ready at $shieldsBase")
        }, { e -> Log.e(TAG, "Shields failed", e) })
    }

    /** Messages that pages and Shields send to the app (content scripts and extension pages use this). */
    val messageDelegate = object : WebExtension.MessageDelegate {
        override fun onConnect(p: WebExtension.Port) {
            port = p
            p.setDelegate(portDelegate)
            sendConfig()
            synchronized(queued) { queued.forEach { p.postMessage(it) }; queued.clear() }
        }

        override fun onMessage(nativeApp: String, message: Any, sender: WebExtension.MessageSender): GeckoResult<Any>? {
            val o = message as? JSONObject ?: return null
            scope.launch { events.emit(o.put("_via", "message")) }
            return GeckoResult.fromValue(true)
        }
    }

    private val portDelegate = object : WebExtension.PortDelegate {
        override fun onPortMessage(message: Any, p: WebExtension.Port) {
            val o = message as? JSONObject ?: return
            when (o.optString("type")) {
                "ready", "engine" -> {
                    rules = o.optInt("rules"); ready = true
                    degraded = o.optBoolean("degraded")
                    builtLevel = o.optString("level")
                    missingLists = o.optJSONArray("missing")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
                    if (o.has("version")) shieldsVersion = o.optString("version")
                    if (o.has("ms")) Log.i(TAG, "Shields lists ready: $rules rules in ${o.optLong("ms")} ms (degraded: $degraded)")
                }
                "hello", "configured" -> {
                    val v = o.optString("version")
                    if (v.isNotEmpty()) shieldsVersion = v
                    // An old copy of Shields left running after an update would miss newer checks.
                    if (v.isNotEmpty() && v != SHIELDS_VERSION) Log.w(TAG, "Shields $v running, $SHIELDS_VERSION expected")
                    if (o.optString("type") == "hello") sendConfig()
                }
            }
            val id = o.optString("id")
            if (id.isNotEmpty()) waiting.remove(id)?.complete(o)
            scope.launch { events.emit(o) }
        }

        override fun onDisconnect(p: WebExtension.Port) { if (port === p) port = null }
    }

    /**
     * Runs [block] once Shields+ is running, so no page loads before blocking is in place. After 8 s
     * it goes ahead, except with "Only browse with a VPN" and no VPN: then it keeps waiting, because
     * Shields is what holds pages back.
     */
    fun afterShields(block: () -> Unit) {
        if (port != null) { block(); return }
        scope.launch {
            withTimeoutOrNull(8000) { while (port == null) kotlinx.coroutines.delay(50) }
            if (port == null && NetWatch.mustHold()) {
                uk.jj.torusbrowser.engine.Prompts.toast("Waiting for a VPN before loading pages")
                while (port == null && NetWatch.mustHold()) kotlinx.coroutines.delay(250)
            }
            block()
        }
    }

    fun post(msg: JSONObject) {
        val p = port
        if (p == null) synchronized(queued) { queued += msg } else p.postMessage(msg)
    }

    /** Ask Shields for something and wait for the answer. */
    suspend fun ask(type: String, timeoutMs: Long = 8000, build: JSONObject.() -> Unit = {}): JSONObject? {
        val id = UUID.randomUUID().toString()
        val d = CompletableDeferred<JSONObject>()
        waiting[id] = d
        post(JSONObject().put("type", type).put("id", id).apply(build))
        return withTimeoutOrNull(timeoutMs) { d.await() }.also { waiting.remove(id) }
    }

    // Live state the app feeds into Shields' config
    var torPort = 0
    var torReady = false
    var torNonce = "a"
    val torTabIds = HashSet<Int>()
    val bypassHosts = HashSet<String>()
    /** Unknown counts as "no VPN" until the network has been looked at. */
    var vpnUp = false
    var metered = false

    fun sendConfig() {
        if (!::settings.isInitialized) return
        val s = settings
        val dataSaver = when (s.dataSaver) { "always" -> true; "mobile" -> metered; else -> false }
        val cfg = JSONObject()
            .put("level", s.shieldsLevel)
            .put("siteOff", JSONArray((s.siteOff + Tabs.sessionSiteOff).toList()))
            .put("cosmetic", s.cosmetic)
            .put("cleanLinks", s.cleanLinks)
            .put("skipAmp", s.skipAmp)
            .put("cookieReject", s.cookieReject)
            .put("dataSaver", dataSaver)
            .put("vpnBlock", s.vpnMode == "block" && !vpnUp)
            .put("torPort", torPort)
            .put("torReady", torReady)
            .put("torNonce", torNonce)
            .put("torTabs", JSONArray(torTabIds.toList()))
            .put("bypass", JSONArray(bypassHosts.toList()))
            .put("listUpdates", s.listUpdates)
        port?.postMessage(JSONObject().put("type", "config").put("config", cfg))
    }
}
