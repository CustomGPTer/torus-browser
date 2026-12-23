// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import org.json.JSONObject

/**
 * Registrable domains ("bbc.co.uk" for "www.news.bbc.co.uk", "one.pages.dev" for "one.pages.dev"),
 * from the same public suffix list Shields uses, so a switch set on one site never reaches
 * another site that happens to share a hosting domain.
 */
object PublicSuffix {
    private var rules: Set<String> = emptySet()
    private var wild: Set<String> = emptySet()
    private var except: Set<String> = emptySet()
    @Volatile private var loaded = false
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Loads the compiled list ({r, w, e}). Called with the bundled copy on first use. */
    fun load(json: String) {
        val o = JSONObject(json)
        fun set(k: String): Set<String> { val a = o.optJSONArray(k) ?: return emptySet(); return (0 until a.length()).mapTo(HashSet()) { a.getString(it) } }
        rules = set("r"); wild = set("w"); except = set("e")
        cache.clear()
        loaded = true
    }

    private fun ensure() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                val app = uk.jj.torusbrowser.TorusApp.instance
                load(app.assets.open("shields/lists/psl.json").bufferedReader().use { it.readText() })
            }.onFailure { loaded = true }
        }
    }

    /** True when [host] is itself a public suffix (like "pages.dev" or "co.uk"). */
    fun isSuffix(host: String): Boolean { ensure(); return suffix(host) == host }

    private fun suffix(host: String): String {
        val labels = host.split('.')
        for (i in labels.indices) {
            val cand = labels.subList(i, labels.size).joinToString(".")
            if (cand in except) return labels.subList(i + 1, labels.size).joinToString(".")
            if (cand in rules) return cand
            val rest = labels.subList(i + 1, labels.size).joinToString(".")
            if (rest.isNotEmpty() && rest in wild) return cand
        }
        return labels.last()
    }

    fun domain(host: String): String {
        val h = host.lowercase().trimEnd('.')
        if (h.isEmpty() || h.all { it.isDigit() || it == '.' } || ':' in h || '.' !in h) return h
        ensure()
        cache[h]?.let { return it }
        val d = if (rules.isEmpty()) fallback(h) else {
            val suf = suffix(h)
            if (suf == h) h else {
                val left = h.substring(0, h.length - suf.length - 1)
                left.substring(left.lastIndexOf('.') + 1) + "." + suf
            }
        }
        if (cache.size > 5000) cache.clear()
        cache[h] = d
        return d
    }

    // Only if the bundled list can't be read.
    private fun fallback(h: String): String {
        val parts = h.split('.')
        if (parts.size <= 2) return h
        val two = parts.takeLast(2).joinToString(".")
        val second = setOf("co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk", "ltd.uk", "plc.uk", "net.uk", "sch.uk", "nhs.uk",
            "com.au", "net.au", "org.au", "co.nz", "co.jp", "co.in", "com.br", "co.za", "com.mx", "com.cn", "com.tr", "github.io", "co.kr",
            "pages.dev", "blogspot.com", "com.sg", "netlify.app", "vercel.app", "web.app", "firebaseapp.com", "herokuapp.com")
        return if (two in second) parts.takeLast(3).joinToString(".") else two
    }
}
