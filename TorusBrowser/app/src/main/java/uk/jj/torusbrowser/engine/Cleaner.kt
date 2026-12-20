// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * "Copy clean link" and "Share": removes tracking codes from an address, the same
 * way Shields+ does for pages (see assets/shields/clean.js).
 */
object Cleaner {
    private val PARAMS = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "utm_id", "utm_name", "fbclid", "gclid", "gclsrc", "dclid",
        "gbraid", "wbraid", "msclkid", "yclid", "ttclid", "twclid", "li_fat_id", "mc_cid", "mc_eid", "_hsenc", "_hsmi", "__hssc", "__hstc",
        "__hsfp", "hsctatracking", "mkt_tok", "igshid", "oly_anon_id", "oly_enc_id", "rb_clickid", "s_cid", "vero_conv", "vero_id", "wickedid",
        "_openstat", "epik", "srsltid", "icid", "irclickid", "irgwc", "ocid", "trk", "spm", "_branch_match_id", "_branch_referrer", "mibextid",
        "ncid", "sr_share", "pk_campaign", "pk_kwd", "pk_source", "pk_medium", "mtm_campaign", "mtm_source", "mtm_medium", "mtm_content",
        "cmpid", "xtor", "guccounter", "guce_referrer", "guce_referrer_sig", "ref_src", "ref_url", "ef_id", "s_kwcid", "at_campaign", "at_medium",
    )
    private val SITE = mapOf(
        "amazon." to setOf("pd_rd_r", "pd_rd_w", "pd_rd_wg", "pd_rd_i", "pf_rd_p", "pf_rd_r", "pf_rd_s", "pf_rd_t", "pf_rd_i", "pf_rd_m", "ref_", "content-id", "qid", "sr", "sprefix", "crid", "dib", "dib_tag", "linkcode", "tag", "ascsubtag"),
        "youtube.com" to setOf("si", "feature", "pp"),
        "youtu.be" to setOf("si", "feature"),
        "spotify.com" to setOf("si", "context"),
        "twitter.com" to setOf("s", "t", "ref_src"),
        "x.com" to setOf("s", "t"),
        "instagram.com" to setOf("igsh", "img_index"),
        "tiktok.com" to setOf("_r", "_t", "is_from_webapp", "sender_device", "is_copy_url", "share_app_id"),
        "reddit.com" to setOf("share_id", "rdt", "ref", "ref_source"),
        "linkedin.com" to setOf("trackingid", "refid", "lipi", "licu", "trk", "trkinfo", "originalsubdomain"),
        "ebay." to setOf("_trkparms", "_trksid", "amdata", "hash", "mkcid", "mkevt", "mkrid", "campid", "toolid", "customid"),
        "facebook.com" to setOf("__tn__", "mibextid", "ref", "rdid", "share_url"),
        "google." to setOf("ved", "ei", "sxsrf", "gs_lcp", "gs_lp", "sclient", "oq", "uact", "source", "sourceid", "aqs", "gs_ssp", "iflsig", "sca_esv", "sca_upv", "rlz", "biw", "bih", "dpr"),
    )
    private val BOUNCE = listOf(
        Triple(Regex("(^|\\.)google\\.[a-z.]+$"), Regex("^/url$"), listOf("q", "url")),
        Triple(Regex("^(l|lm)\\.facebook\\.com$"), Regex("^/l\\.php$"), listOf("u")),
        Triple(Regex("^l\\.instagram\\.com$"), Regex("^/$"), listOf("u")),
        Triple(Regex("^out\\.reddit\\.com$"), Regex(".*"), listOf("url")),
        Triple(Regex("(^|\\.)youtube\\.com$"), Regex("^/redirect$"), listOf("q")),
        Triple(Regex("(^|\\.)safelinks\\.protection\\.outlook\\.com$"), Regex(".*"), listOf("url")),
        Triple(Regex("^steamcommunity\\.com$"), Regex("^/linkfilter/?$"), listOf("url", "u")),
    )

    fun clean(url: String): String = runCatching { cleanOrNull(url) ?: url }.getOrDefault(url)

    private fun query(u: URI): List<Pair<String, String?>> =
        (u.rawQuery ?: "").split('&').filter { it.isNotEmpty() }.map {
            val i = it.indexOf('=')
            if (i < 0) it to null else it.substring(0, i) to it.substring(i + 1)
        }

    fun cleanOrNull(url: String, depth: Int = 0): String? {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
        val u = URI(url)
        val host = (u.host ?: return null).lowercase()
        val q = query(u)
        if (depth < 3) for ((h, p, keys) in BOUNCE) {
            if (!h.containsMatchIn(host) || !p.matches(u.rawPath ?: "")) continue
            for (k in keys) {
                val v = q.firstOrNull { it.first == k }?.second?.let { URLDecoder.decode(it, "UTF-8") } ?: continue
                if (v.startsWith("http")) return cleanOrNull(v, depth + 1) ?: v
            }
        }
        val site = SITE.filterKeys { k -> if (k.endsWith('.')) host.contains(k) else host == k || host.endsWith(".$k") }.values.flatten().toSet()
        val keep = q.filter { (k, _) ->
            val lk = URLDecoder.decode(k, "UTF-8").lowercase()
            !(lk in PARAMS || lk.startsWith("utm_") || lk in site)
        }
        var path = u.rawPath ?: ""
        val amazon = Regex("(^|\\.)amazon\\.[a-z.]+$").containsMatchIn(host) && Regex("/ref=[^/]*$").containsMatchIn(path)
        if (amazon) path = path.replace(Regex("/ref=[^/]*$"), "")
        if (keep.size == q.size && !amazon) return null
        val sb = StringBuilder().append(u.scheme).append("://").append(u.rawAuthority).append(path)
        if (keep.isNotEmpty()) sb.append('?').append(keep.joinToString("&") { (k, v) -> if (v == null) k else "$k=$v" })
        if (u.rawFragment != null) sb.append('#').append(u.rawFragment)
        return sb.toString()
    }

    @Suppress("unused") private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
