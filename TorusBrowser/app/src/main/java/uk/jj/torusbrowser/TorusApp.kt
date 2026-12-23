// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser

import android.app.Application
import kotlinx.coroutines.launch
import uk.jj.torusbrowser.data.Db
import uk.jj.torusbrowser.data.Passwords
import uk.jj.torusbrowser.data.Settings
import uk.jj.torusbrowser.engine.AddOns
import uk.jj.torusbrowser.engine.Engine
import uk.jj.torusbrowser.engine.LoginStore
import uk.jj.torusbrowser.engine.NetWatch
import uk.jj.torusbrowser.engine.Tabs

class TorusApp : Application() {
    lateinit var settings: Settings
        private set
    lateinit var db: Db
        private set
    lateinit var passwords: Passwords
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        // The web engine starts helper processes that run this class too; only the main process sets up the browser.
        if (getProcessName() != packageName) return
        uk.jj.torusbrowser.data.CrashNote.install(this)
        settings = Settings(this)
        if (settings.sounds) uk.jj.torusbrowser.ui.Sounds.init(this)
        if (settings.firstRun == 0L) settings.firstRun = System.currentTimeMillis()
        db = Db(this)
        passwords = Passwords(this)
        Engine.init(this)
        Engine.runtime.autocompleteStorageDelegate = LoginStore
        NetWatch.start(this)
        AddOns.init()
        uk.jj.torusbrowser.engine.Downloads.reconcile()
        migrateSiteSwitches()
        Engine.scope.launch { Engine.events.collect { Tabs.onShieldsEvent(it) } }
    }

    /**
     * 1.0.8: site switches are now keyed by the public suffix list. A switch saved for a shared
     * hosting suffix (like "pages.dev" for one.pages.dev) reached every site on it, so it is removed.
     */
    private fun migrateSiteSwitches() {
        val s = settings
        if (s.pslMigrated) return
        fun clean(set: Set<String>) = set.filterNot { uk.jj.torusbrowser.engine.PublicSuffix.isSuffix(it) }.toSet()
        s.siteOff = clean(s.siteOff)
        s.keepSites = clean(s.keepSites)
        s.autoplayAllowed = clean(s.autoplayAllowed)
        s.visitedSites = if (s.forgetByDefault) s.visitedSites else emptySet()
        s.pslMigrated = true
    }

    companion object {
        lateinit var instance: TorusApp
            private set
    }
}
