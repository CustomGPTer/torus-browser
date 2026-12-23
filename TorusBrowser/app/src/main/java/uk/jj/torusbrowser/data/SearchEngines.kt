// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.data

import android.net.Uri
import androidx.compose.ui.graphics.Color

data class SearchEngine(
    val id: String,
    val name: String,
    val search: String,          // %s is the search words
    val suggest: String?,        // JSON suggestions (only used when the user switches suggestions on)
    val blurb: String,
    val color: Color,
    val private: Boolean,
)

object SearchEngines {
    val all = listOf(
        SearchEngine("brave", "Brave Search", "https://search.brave.com/search?q=%s", "https://search.brave.com/api/suggest?q=%s",
            "Its own independent index. No profiling.", Color(0xFFFB542B), true),
        SearchEngine("ddg", "DuckDuckGo", "https://duckduckgo.com/?q=%s", "https://duckduckgo.com/ac/?q=%s&type=list",
            "Doesn't keep your searches or build a profile.", Color(0xFFDE5833), true),
        SearchEngine("startpage", "Startpage", "https://www.startpage.com/sp/search?query=%s", null,
            "Google results without Google seeing you.", Color(0xFF6573FF), true),
        SearchEngine("mojeek", "Mojeek", "https://www.mojeek.com/search?q=%s", null,
            "A UK search engine with its own index. No tracking.", Color(0xFF7AB93C), true),
        SearchEngine("qwant", "Qwant", "https://www.qwant.com/?q=%s", null,
            "European search with no personal tracking.", Color(0xFF5C97FF), true),
        SearchEngine("ecosia", "Ecosia", "https://www.ecosia.org/search?q=%s", null,
            "Uses its profits to plant trees.", Color(0xFF36ACB8), false),
        SearchEngine("google", "Google", "https://www.google.com/search?q=%s", "https://suggestqueries.google.com/complete/search?client=firefox&q=%s",
            "The biggest index. Google keeps and profiles your searches.", Color(0xFF4285F4), false),
        SearchEngine("bing", "Bing", "https://www.bing.com/search?q=%s", null,
            "Microsoft's search. Keeps and profiles your searches.", Color(0xFF00A4EF), false),
    )

    fun byId(id: String): SearchEngine = all.firstOrNull { it.id == id } ?: all[0]

    /** The built-in engine with this id, or null (for "custom"). */
    fun find(id: String): SearchEngine? = all.firstOrNull { it.id == id }

    /** A custom search address must be HTTPS and say where the words go (%s). */
    fun validCustom(t: String): Boolean {
        val u = runCatching { Uri.parse(t.replace("%s", "x")) }.getOrNull() ?: return false
        return t.contains("%s") && u.scheme == "https" && !u.host.isNullOrBlank() && u.host!!.contains('.')
    }

    /** Where a custom search goes (shown before it's used). */
    fun customHost(s: Settings): String = runCatching { Uri.parse(s.customSearch.replace("%s", "x")).host }.getOrNull().orEmpty()

    fun searchUrl(s: Settings, words: String): String {
        val q = Uri.encode(words)
        if (s.searchEngine == "custom") {
            if (validCustom(s.customSearch)) return s.customSearch.replace("%s", q)
            // Never sent somewhere else without saying: the search waits until the address is fixed.
            uk.jj.torusbrowser.engine.Prompts.toast("Your custom search address needs to start with https:// and include %s. Fix it in Settings › Search.", long = true)
            return ""
        }
        return byId(s.searchEngine).search.replace("%s", q)
    }

    /** Turns what was typed in the address bar into an address, or a search. */
    fun toUrl(s: Settings, input: String): String {
        val t = input.trim()
        if (t.isEmpty()) return ""
        if (Regex("^(https?|ftp|file|about|moz-extension|data|view-source):", RegexOption.IGNORE_CASE).containsMatchIn(t)) return t
        if (!t.contains(' ')) {
            val hostish = Regex("^(localhost|\\[[0-9a-f:]+]|\\d{1,3}(\\.\\d{1,3}){3}|([a-z0-9-]+\\.)+[a-z][a-z0-9-]{1,62})(:\\d+)?(/.*)?$", RegexOption.IGNORE_CASE)
            if (hostish.matches(t)) return "https://$t"
        }
        return searchUrl(s, t)
    }

    /** The search words, when [url] is a results page of the chosen engine (shown in the bar instead of the address). */
    fun wordsFrom(s: Settings, url: String): String? = runCatching {
        val u = Uri.parse(url)
        val eng = find(s.searchEngine) ?: return null
        val tmpl = Uri.parse(eng.search.replace("%s", "X"))
        if (u.host != tmpl.host || u.path != tmpl.path) return null
        val key = tmpl.queryParameterNames.firstOrNull { tmpl.getQueryParameter(it) == "X" } ?: return null
        u.getQueryParameter(key)
    }.getOrNull()
}
