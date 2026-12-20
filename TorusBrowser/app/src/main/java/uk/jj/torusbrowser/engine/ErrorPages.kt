// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import android.util.Base64
import org.mozilla.geckoview.WebRequestError

/** The page shown when a site can't be opened. Plain HTML, no outside requests. */
object ErrorPages {
    fun page(uri: String?, error: WebRequestError, tor: Boolean): String {
        val host = runCatching { android.net.Uri.parse(uri).host }.getOrNull() ?: (uri ?: "")
        val (title, body, extra) = when (error.code) {
            WebRequestError.ERROR_OFFLINE -> Triple("You're offline", "Check Wi-Fi or mobile data, then try again.", "")
            WebRequestError.ERROR_UNKNOWN_HOST -> Triple("Can't find $host", "Check the address for typing mistakes. If it's right, the site may be down or your connection may be blocking it.", "")
            WebRequestError.ERROR_CONNECTION_REFUSED, WebRequestError.ERROR_NET_RESET, WebRequestError.ERROR_NET_INTERRUPT ->
                Triple("$host didn't connect", "The site refused or dropped the connection. It may be busy or down.", "")
            WebRequestError.ERROR_NET_TIMEOUT -> Triple("$host is taking too long", "The site didn't answer in time. Try again in a moment.", "")
            WebRequestError.ERROR_HTTPS_ONLY -> Triple(
                "$host has no secure version",
                "HTTPS-only mode is on, so Torus Browser didn't open the unencrypted page. Anyone on your network could read or change it.",
                """<button class="ghost" onclick="location.href='torus://http-ok?u=' + encodeURIComponent(${jsString(uri ?: "")})">Open the unencrypted page</button>""",
            )
            WebRequestError.ERROR_SECURITY_BAD_CERT, WebRequestError.ERROR_SECURITY_SSL, WebRequestError.ERROR_BAD_HSTS_CERT ->
                Triple("Connection isn't private", "$host's security certificate isn't valid. Someone could be pretending to be the site to steal what you type.", "")
            WebRequestError.ERROR_UNKNOWN_PROTOCOL -> Triple("Can't open this kind of link", "No app on this phone can open it.", "")
            WebRequestError.ERROR_REDIRECT_LOOP -> Triple("$host keeps redirecting", "The page sends you round in a circle. Clearing this site's cookies may fix it.", "")
            WebRequestError.ERROR_PROXY_CONNECTION_REFUSED, WebRequestError.ERROR_UNKNOWN_PROXY_HOST ->
                if (tor) Triple("Tor isn't ready yet", "Your Tor tab only opens pages through Tor, and the Tor route isn't ready. Wait a moment, then try again.", "")
                else Triple("Proxy problem", "The connection couldn't go through the proxy.", "")
            WebRequestError.ERROR_CONTENT_CRASHED -> Triple("This page stopped", "Something went wrong showing it.", "")
            else -> Triple("Can't open this page", "Something went wrong while loading $host.", "")
        }
        val html = """<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${esc(title)}</title><style>
:root{color-scheme:dark light;--bg:#0B0D1A;--card:#141833;--ink:#EEF0FF;--muted:#9AA0C8}
@media (prefers-color-scheme: light){:root{--bg:#F6F7FD;--card:#fff;--ink:#101330;--muted:#5B6185}}
*{box-sizing:border-box}html,body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.5 system-ui,Roboto,sans-serif}
.w{min-height:100vh;display:flex;align-items:center;justify-content:center;padding:28px}
.c{max-width:440px;width:100%;background:var(--card);border-radius:28px;padding:32px 26px;text-align:center}
.r{width:84px;height:84px;margin:0 auto 18px;border-radius:50%;background:conic-gradient(from 200deg,#8B5CF6,#22D3EE,#8B5CF6);position:relative}
.r:after{content:"";position:absolute;inset:14px;border-radius:50%;background:var(--card)}
h1{font-size:21px;margin:0 0 8px}p{color:var(--muted);margin:0 0 18px}
.a{font-size:13px;color:var(--muted);word-break:break-all;margin-bottom:18px}
button{border:0;border-radius:999px;padding:14px 20px;font-size:16px;font-weight:600;width:100%;margin-top:10px}
.p{background:linear-gradient(90deg,#8B5CF6,#22D3EE);color:#fff}.ghost{background:transparent;color:var(--muted)}
</style></head><body><div class="w"><div class="c"><div class="r"></div><h1>${esc(title)}</h1><p>${esc(body)}</p>
<div class="a">${esc(uri ?: "")}</div><button class="p" onclick="location.reload()">Try again</button>$extra</div></div></body></html>"""
        return "data:text/html;base64," + Base64.encodeToString(html.toByteArray(), Base64.NO_WRAP)
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun jsString(s: String) = "'" + s.replace("\\", "\\\\").replace("'", "\\'").replace("<", "\\u003c").replace("\"", "\\x22") + "'"
}
