// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ui

import android.app.PictureInPictureParams
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.engine.BrowserTab
import uk.jj.torusbrowser.engine.Engine
import uk.jj.torusbrowser.engine.Media
import uk.jj.torusbrowser.engine.Prompts
import uk.jj.torusbrowser.engine.TabKind
import uk.jj.torusbrowser.engine.Tabs
import uk.jj.torusbrowser.engine.Tor
import uk.jj.torusbrowser.ui.theme.PrivateTone
import uk.jj.torusbrowser.ui.theme.TorTone
import uk.jj.torusbrowser.ui.theme.TorusTheme

class MainActivity : FragmentActivity(), Tabs.Ui {
    lateinit var geckoView: GeckoView
        private set
    private val settings get() = TorusApp.instance.settings
    private var permDone: ((Boolean) -> Unit)? = null
    private var fileResult: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? = null
    private var filePrompt: GeckoSession.PromptDelegate.FilePrompt? = null
    private var wentBackground = false
    var barScroll: ((BrowserTab, Int) -> Unit)? = null

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        permDone?.invoke(res.values.all { it }); permDone = null
    }
    private val fileLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val p = filePrompt; val r = fileResult
        filePrompt = null; fileResult = null
        if (p == null || r == null) return@registerForActivityResult
        if (uris.isEmpty()) r.complete(p.dismiss())
        else if (p.type == GeckoSession.PromptDelegate.FilePrompt.Type.MULTIPLE) r.complete(p.confirm(this, uris.toTypedArray()))
        else r.complete(p.confirm(this, uris.first()))
    }
    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        current = this
        geckoView = GeckoView(this).apply {
            // Texture view composes cleanly with the app's animated bars and sheets on every phone.
            setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW)
            isFocusableInTouchMode = true
        }
        Tabs.ui = this
        if (savedInstanceState != null) UiState.opening = false
        UiState.locked = settings.lockApp
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        })
        setContent {
            val tab = Tabs.current
            val tone = when {
                UiState.screen != Screen.Browser && UiState.screen != Screen.Tabs -> null
                UiState.screen == Screen.Tabs -> when (UiState.tabsKind) { TabKind.PRIVATE -> PrivateTone; TabKind.TOR -> TorTone; else -> null }
                tab?.kind == TabKind.PRIVATE -> PrivateTone
                tab?.kind == TabKind.TOR -> TorTone
                else -> null
            }
            TorusTheme(settings.theme, tone) { Root(this) }
            val sysDark = androidx.compose.foundation.isSystemInDarkTheme()
            val darkBars = UiState.opening || !settings.onboarded || UiState.locked || (tone?.dark ?: when (settings.theme) { "dark" -> true; "light" -> false; else -> sysDark })
            LaunchedEffect(darkBars) {
                val nav = if (darkBars) androidx.activity.SystemBarStyle.dark(0xFF090B17.toInt()) else androidx.activity.SystemBarStyle.light(0xFFFFFFFF.toInt(), 0x33000000)
                val status = if (darkBars) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(status, nav)
            }
            LaunchedEffect(Unit) {
                snapshotFlow { Tabs.current?.isPrivate == true && !settings.screenshotsInPrivate || UiState.locked }.collect { secure ->
                    if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
        lifecycleScope.launch {
            if (Tabs.tabs.isEmpty()) {
                val restored = Tabs.restore()
                Tabs.forgetLeftovers()
                if (!restored) Tabs.create(TabKind.NORMAL)
            }
            handleIntent(intent)
        }
        lifecycleScope.launch {
            val note = uk.jj.torusbrowser.data.CrashNote.takeLast(this@MainActivity) ?: return@launch
            kotlinx.coroutines.delay(4000) // after the opening screen
            Prompts.toast("Torus Browser closed unexpectedly last time", "Copy details", long = true) {
                val cm = getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Torus Browser crash details", note))
                Prompts.toast("Copied. Paste it to get it fixed.")
            }
        }
        if (settings.lockApp) unlock()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        i ?: return
        when (i.action) {
            Intent.ACTION_VIEW -> i.dataString?.let { url ->
                if (url.startsWith("http") || url.startsWith("https")) openUrl(url)
            }
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { text ->
                val link = Regex("https?://\\S+").find(text)?.value
                openUrl(link ?: text)
            }
            Intent.ACTION_WEB_SEARCH -> i.getStringExtra("query")?.let { openUrl(it) }
            Intent.ACTION_PROCESS_TEXT -> i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.let { openUrl(it) }
            "uk.jj.torusbrowser.DEBUG_OPENING" -> if (uk.jj.torusbrowser.BuildConfig.DEBUG) UiState.opening = true
            ACTION_PRIVATE -> { UiState.opening = false; UiState.home(); Tabs.create(TabKind.PRIVATE); UiState.command = true }
            ACTION_TOR -> { UiState.opening = false; UiState.home(); Tabs.create(TabKind.TOR) }
            ACTION_NEW -> { UiState.opening = false; UiState.home(); Tabs.create(TabKind.NORMAL); UiState.command = true }
            ACTION_BURN -> { UiState.opening = false; Prompts.show(uk.jj.torusbrowser.engine.Ask.Confirm(null, "Burn everything?", "Closes every tab and deletes history, cookies, site data, cache, the downloads list and the Privacy Report. Bookmarks, passwords and Playlist stay.", "Burn", "Cancel") { b ->
                if (b == 0) UiState.burning = true
            }) }
        }
        setIntent(Intent())
    }

    private fun openUrl(input: String) {
        UiState.home()
        UiState.opening = false
        val cur = Tabs.current
        if (cur != null && cur.isHome && cur.kind == TabKind.NORMAL) Tabs.load(cur, input) else Tabs.create(TabKind.NORMAL, input)
    }

    fun goBack() {
        if (UiState.back()) return
        val t = Tabs.current ?: return finishSoft()
        if (t.fullscreen) { t.session.exitFullScreen(); return }
        if (t.canBack) { t.session.goBack(); return }
        val opener = t.opener
        if (opener != null && opener in Tabs.tabs) { Tabs.close(t); return }
        finishSoft()
    }

    private fun finishSoft() { moveTaskToBack(true) }

    // ---- Lifecycle ---------------------------------------------------------------
    override fun onStart() {
        super.onStart()
        Tabs.current?.session?.setActive(true)
        if (wentBackground && settings.lockApp) { UiState.locked = true; unlock() }
        else if (wentBackground && settings.lockPrivate && Tabs.current?.isPrivate == true) { UiState.locked = true; unlock() }
        wentBackground = false
        maybeCheckUpdate()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        wentBackground = true
        Tabs.save()
        for (t in Tabs.tabs) if (!t.mediaPlaying) t.session.setActive(false)
    }

    override fun onDestroy() {
        if (current === this) current = null
        if (Tabs.ui === this) Tabs.ui = null
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val t = Tabs.current ?: return
        if (t.fullscreen && t.mediaPlaying) enterPip()
    }

    fun enterPip() {
        val (w, h) = Media.pipAspect ?: (16 to 9)
        val ratio = Rational(w, h).let { r -> if (r.toFloat() > 2.39f) Rational(239, 100) else if (r.toFloat() < 0.42f) Rational(42, 100) else r }
        runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(ratio).build()) }
    }

    var inPip = false
        private set
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        PipState.on = isInPictureInPictureMode
    }

    // ---- Lock --------------------------------------------------------------------
    fun unlock() {
        val bm = BiometricManager.from(this)
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (bm.canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) { UiState.locked = false; return }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { UiState.locked = false }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Torus Browser").setAllowedAuthenticators(auth).build(),
        )
    }

    // ---- Tabs.Ui -------------------------------------------------------------------
    override fun onScroll(tab: BrowserTab, y: Int) { if (tab === Tabs.current) barScroll?.invoke(tab, y) }

    override fun onFullscreen(tab: BrowserTab, on: Boolean) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        if (on) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else c.show(WindowInsetsCompat.Type.systemBars())
    }

    override fun openExternal(intent: Intent): Boolean {
        val i = intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (i.resolveActivity(packageManager) == null && i.action != Intent.ACTION_CHOOSER) return false
        return runCatching { startActivity(i); true }.getOrDefault(false)
    }

    override fun requestAndroidPermissions(perms: Array<String>, done: (Boolean) -> Unit) {
        if (perms.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }) { done(true); return }
        permDone = done
        permLauncher.launch(perms)
    }

    override fun pickFile(prompt: GeckoSession.PromptDelegate.FilePrompt, result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>) {
        filePrompt = prompt; fileResult = result
        val types = prompt.mimeTypes?.filter { it.contains('/') }?.ifEmpty { null } ?: listOf("*/*")
        runCatching { fileLauncher.launch(types.toTypedArray()) }.onFailure { result.complete(prompt.dismiss()); filePrompt = null; fileResult = null }
    }

    override fun release(tab: BrowserTab) {
        if (geckoView.session === tab.session) geckoView.releaseSession()
    }

    override fun captureThumb(tab: BrowserTab) {
        if (tab !== Tabs.current || geckoView.session !== tab.session || tab.isHome) return
        geckoView.capturePixels().accept({ bmp ->
            if (bmp == null) return@accept
            val w = 360
            val h = (bmp.height * w / bmp.width.coerceAtLeast(1)).coerceAtMost(720)
            tab.thumb = Bitmap.createScaledBitmap(bmp, w, h.coerceAtLeast(1), true).asImageBitmap()
            bmp.recycle()
        }, {})
    }

    fun makeDefaultBrowser() {
        val rm = getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER) && !rm.isRoleHeld(RoleManager.ROLE_BROWSER)) {
            roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
        } else if (rm?.isRoleHeld(RoleManager.ROLE_BROWSER) == true) Prompts.toast("Torus Browser is already your default browser")
        else runCatching { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
    }

    fun isDefaultBrowser(): Boolean = getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_BROWSER) == true

    private fun maybeCheckUpdate() {
        if (!settings.updateCheck) return
        if (System.currentTimeMillis() - settings.lastUpdateCheck < 24 * 3600_000L) return
        settings.lastUpdateCheck = System.currentTimeMillis()
        lifecycleScope.launch {
            val v = uk.jj.torusbrowser.torus.TorusLinks.latestVersion() ?: return@launch
            settings.latestVersion = v
        }
    }

    fun openInApp(url: String) {
        UiState.home()
        Tabs.create(TabKind.NORMAL, url)
    }

    fun share(text: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(i, "Share"))
    }

    companion object {
        const val ACTION_PRIVATE = "uk.jj.torusbrowser.PRIVATE"
        const val ACTION_TOR = "uk.jj.torusbrowser.TOR"
        const val ACTION_NEW = "uk.jj.torusbrowser.NEW"
        const val ACTION_BURN = "uk.jj.torusbrowser.BURN"
        var current: MainActivity? = null
            private set
    }
}

object PipState {
    private val state = androidx.compose.runtime.mutableStateOf(false)
    var on: Boolean
        get() = state.value
        set(v) { state.value = v }
}

@Suppress("unused") private val keepImports = listOf(Uri.EMPTY, Tor.State.OFF, Engine)
