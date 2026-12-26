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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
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
    /** True once the request that opened this screen has been carried out, so it isn't repeated later. */
    private var intentDone = false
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
        UiState.locked = settings.lockApp || UiState.locked
        if (settings.lockApp) UiState.lockedPrivate = false
        // Opened from recent apps, or put back after Android closed the app: the old request comes again.
        intentDone = savedInstanceState?.getBoolean(INTENT_DONE) == true || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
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
            val darkBars = UiState.opening || !settings.onboarded || UiState.covered || (tone?.dark ?: when (settings.theme) { "dark" -> true; "light" -> false; else -> sysDark })
            LaunchedEffect(darkBars) {
                val nav = if (darkBars) androidx.activity.SystemBarStyle.dark(0xFF090B17.toInt()) else androidx.activity.SystemBarStyle.light(0xFFFFFFFF.toInt(), 0x33000000)
                val status = if (darkBars) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(status, nav)
            }
            LaunchedEffect(Unit) {
                // Follows what is on screen, not only the current tab: the private or Tor tab grid and
                // the saved passwords are protected too, even when the current tab is a normal one.
                snapshotFlow { secureScreen() }.collect { secure ->
                    if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { setRecentsScreenshotEnabled(!secure) }
                }
            }
        }
        lifecycleScope.launch {
            if (Tabs.tabs.isEmpty()) {
                // A Burn that was interrupted is finished before any tab comes back.
                val burned = Tabs.finishInterruptedBurn()
                val restored = !burned && Tabs.restore()
                Tabs.forgetLeftovers()
                if (!restored) Tabs.create(TabKind.NORMAL)
            }
            if (!intentDone) handleIntent(intent)
        }
        lifecycleScope.launch {
            // The note stays in Settings › About until it is copied or deleted; this only points to it.
            if (uk.jj.torusbrowser.data.CrashNote.seen) return@launch
            uk.jj.torusbrowser.data.CrashNote.peek(this@MainActivity) ?: return@launch
            uk.jj.torusbrowser.data.CrashNote.seen = true
            kotlinx.coroutines.delay(4000) // after the opening screen
            Prompts.toast("Torus Browser closed unexpectedly last time", "Details", long = true) { UiState.crashNote = true }
        }
        if (UiState.locked) { wentBackground = false; unlock() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Switching to a private or Tor tab from a normal one asks too, not only coming back to one.
                snapshotFlow { UiState.privateDue && UiState.privateOnScreen }.collect { if (it) lockPrivate() }
            }
        }
        lifecycleScope.launch {
            // Once those tabs are gone (closed or burned) there is nothing left to ask about.
            snapshotFlow { UiState.privateDue && Tabs.tabs.none { it.isPrivate } }.collect { if (it && !UiState.locked) UiState.privateDue = false }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(INTENT_DONE, intentDone)
    }

    private fun handleIntent(i: Intent?) {
        i ?: return
        intentDone = true
        when (i.action) {
            Intent.ACTION_VIEW -> i.dataString?.let { url ->
                if (url.startsWith("http") || url.startsWith("https")) openUrl(url)
            }
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { text ->
                openUrl(uk.jj.torusbrowser.engine.SharedLink.find(text) ?: text)
            }
            Intent.ACTION_WEB_SEARCH -> i.getStringExtra("query")?.let { openUrl(it) }
            Intent.ACTION_PROCESS_TEXT -> i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.let { openUrl(it) }
            "uk.jj.torusbrowser.DEBUG_OPENING" -> if (uk.jj.torusbrowser.BuildConfig.DEBUG) UiState.opening = true
            ACTION_PRIVATE -> { UiState.opening = false; UiState.home(); Tabs.create(TabKind.PRIVATE); UiState.command = true }
            ACTION_TOR -> { UiState.opening = false; UiState.home(); Tabs.create(TabKind.TOR) }
            ACTION_NEW -> { UiState.opening = false; UiState.home(); Tabs.create(TabKind.NORMAL); UiState.command = true }
            ACTION_BURN -> { UiState.opening = false; UiState.askBurn() }
        }
        setIntent(Intent())
    }

    private fun openUrl(input: String) {
        UiState.home()
        UiState.opening = false
        val cur = Tabs.current
        if (cur != null && cur.isHome && cur.kind == TabKind.NORMAL) Tabs.load(cur, input) else Tabs.create(TabKind.NORMAL, input)
    }

    /**
     * One rule for the system Back button, the edge gesture and the menu's Back: panels and
     * sheets close first, then full screen, a page still loading, the page's history, then the
     * tab that opened this one. With nowhere left to go, the tab view for the same kind of tab
     * opens (the page is kept); Back from there, or with no other tab, a second Back, leaves.
     */
    private var lastExitTap = 0L
    fun goBack() {
        if (UiState.locked && UiState.lockedPrivate) { toNormalTabs(); return }
        if (UiState.screen == Screen.Tabs && UiState.exitArmed) { UiState.exitArmed = false; UiState.home(); finishSoft(); return }
        UiState.exitArmed = false
        if (UiState.back()) return
        val t = Tabs.current ?: return finishSoft()
        if (t.fullscreen) { t.session.exitFullScreen(); return }
        if (t.canBack) { t.session.goBack(); return }
        if (t.loading && t.pendingUrl != null && !t.committedPage) { t.session.stop(); t.loading = false; return }
        val opener = t.opener
        if (opener != null && opener in Tabs.tabs && opener.kind == t.kind) { Tabs.close(t); return }
        val others = Tabs.tabs.count { it.kind == t.kind && it !== t }
        if (others > 0) {
            UiState.tabsKind = t.kind
            UiState.go(Screen.Tabs)
            UiState.exitArmed = true
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastExitTap < 2500) { lastExitTap = 0; finishSoft(); return }
        lastExitTap = now
        Prompts.toast("Press Back again to leave Torus Browser")
    }

    private fun finishSoft() { moveTaskToBack(true) }

    /** True when what's on screen must not be captured or shown in Recents. */
    private fun secureScreen(): Boolean {
        if (UiState.covered) return true
        if (UiState.screen == Screen.Passwords) return true
        if (settings.screenshotsInPrivate) return false
        if (UiState.screen == Screen.Tabs && UiState.tabsKind != TabKind.NORMAL) return true
        return Tabs.current?.isPrivate == true
    }

    // ---- Lifecycle ---------------------------------------------------------------
    override fun onStart() {
        super.onStart()
        Tabs.current?.session?.setActive(true)
        if (wentBackground && settings.lockApp) { UiState.locked = true; UiState.lockedPrivate = false; unlock() }
        else if (wentBackground && UiState.privateDue && UiState.privateOnScreen) { UiState.locked = true; UiState.lockedPrivate = true; unlock() }
        wentBackground = false
        maybeCheckUpdate()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        wentBackground = true
        if (settings.lockPrivate && !settings.lockApp && Tabs.tabs.any { it.isPrivate }) UiState.privateDue = true
        Tabs.save()
        for (t in Tabs.tabs) if (!t.mediaPlaying) t.session.setActive(false)
        // Private previews and revealed passwords don't survive the app leaving the screen.
        for (t in Tabs.tabs) if (t.isPrivate) t.thumb = null
        UiState.hideSecrets++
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
    /** Why the lock can't ask, or null when it can (fingerprint, face or the screen lock PIN). */
    fun lockProblem(): String? {
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        return when (BiometricManager.from(this).canAuthenticate(auth)) {
            BiometricManager.BIOMETRIC_SUCCESS -> null
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Set a screen lock (PIN, pattern, fingerprint or face) in Android's settings first."
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "The fingerprint or face sensor isn't available right now. Try again."
            else -> "This phone can't confirm it's you right now."
        }
    }

    private fun lockPrivate() {
        if (UiState.locked) return
        UiState.lockedPrivate = true
        UiState.locked = true
        unlock()
    }

    /** Leaves the private tabs locked and goes to the normal tab used last. */
    fun toNormalTabs() {
        if (UiState.locked && !UiState.lockedPrivate) return
        UiState.command = false; UiState.commandText = ""; UiState.menu = false; UiState.shield = false; UiState.find = false
        UiState.assistantSheet = false; UiState.popups = false
        UiState.tabsKind = TabKind.NORMAL
        UiState.home()
        val last = Tabs.tabs.filter { it.kind == TabKind.NORMAL && !it.provisional }.maxByOrNull { it.lastUsed }
        if (last != null) Tabs.select(last) else Tabs.create(TabKind.NORMAL)
        UiState.lockedPrivate = false
        UiState.locked = false
    }

    /** Stays locked until Android confirms it's you; it never opens because the check couldn't run. */
    fun unlock() {
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        lockProblem()?.let { Prompts.toast(it, long = true); return }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { UiState.opened() }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle(if (UiState.lockedPrivate) "Unlock private tabs" else "Unlock Torus Browser").setAllowedAuthenticators(auth).build(),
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
            // A late picture for a tab that's no longer showing (or a private tab after leaving) is dropped.
            if (tab !== Tabs.current || tab !in Tabs.tabs) { bmp.recycle(); return@accept }
            val w = 360
            val h = (bmp.height * w / bmp.width.coerceAtLeast(1)).coerceAtMost(720)
            val scaled = Bitmap.createScaledBitmap(bmp, w, h.coerceAtLeast(1), true)
            tab.thumb = scaled.asImageBitmap()
            // Android hands back the same picture when no scaling was needed: never recycle that one.
            if (scaled !== bmp) bmp.recycle()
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

    /** Opens our own pages (help, updates, add-ons) in a normal tab. */
    fun openInApp(url: String) {
        UiState.home()
        Tabs.create(TabKind.NORMAL, url)
    }

    /**
     * Opens a bookmark or history item in the kind of tab you were using: from a private or Tor
     * tab it stays private (and goes through Tor), never silently switching to a normal tab.
     */
    fun openFromLibrary(url: String) {
        val kind = Tabs.current?.kind ?: TabKind.NORMAL
        UiState.home()
        Tabs.create(kind, url)
    }

    fun share(text: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(i, "Share"))
    }

    companion object {
        /** The app was left. Kept with the app, not the screen: swiping it away can end the screen and keep the tabs. */
        private var wentBackground = false
        private const val INTENT_DONE = "intentDone"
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
