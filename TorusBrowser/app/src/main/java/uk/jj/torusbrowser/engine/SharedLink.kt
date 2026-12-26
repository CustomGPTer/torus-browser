// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

/** Finds the link in text shared from another app, without the full stop or bracket that follows it in the sentence. */
object SharedLink {
    private val link = Regex("https?://\\S+")
    private const val STOPS = ".,;:!?'\"\u2019\u201d\u00bb\u2026\u3002\u3001\uff0c\uff01\uff1f\uff1b\uff1a"
    private const val OPENS = "([{<\uff08\u300c\u300e\u3010"
    private const val CLOSES = ")]}>\uff09\u300d\u300f\u3011"

    fun find(text: String): String? {
        val m = link.find(text) ?: return null
        var url = m.value
        // A link alone on its line is taken exactly as it is: some addresses really end in a full stop.
        val line = text.substring(text.lastIndexOf('\n', m.range.first) + 1).substringBefore('\n').trim()
        if (line == url) return url
        while (url.isNotEmpty()) {
            val c = url.last(); val b = CLOSES.indexOf(c)
            val extra = c in STOPS || b >= 0 && url.count { it == c } > url.count { it == OPENS[b] }
            if (!extra) break
            url = url.dropLast(1)
        }
        return url.takeIf { it.substringAfter("://").isNotEmpty() }
    }
}
