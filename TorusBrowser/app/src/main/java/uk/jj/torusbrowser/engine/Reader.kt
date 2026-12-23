// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.engine

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import uk.jj.torusbrowser.TorusApp
import java.util.Locale

/** Reader mode (a clean article view) and Read aloud (the phone's own voice, nothing sent anywhere). */
object Reader {
    private val texts = HashMap<String, Pair<String, String>>()   // key -> (text, lang)
    private val textOwner = HashMap<String, Long>()                // key -> tab id
    /** The tab being read aloud (speech stops if a private one closes). */
    private var speakingTab: Long = -1
    private var tts: TextToSpeech? = null
    var speaking by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var chunk by mutableIntStateOf(0)
        private set
    var chunks by mutableIntStateOf(0)
        private set
    var speakingTitle by mutableStateOf("")
        private set
    var rate by mutableStateOf(1.0f)
    private var parts: List<String> = emptyList()

    /** Opens the current page in Reader. Returns false when the page has no article. */
    fun open(tab: BrowserTab, done: (Boolean) -> Unit) {
        if (tab.extTabId < 0) { done(false); return }
        Engine.scope.launch {
            val r = Engine.ask("reader", 10_000) { put("tabId", tab.extTabId) }
            val id = r?.optString("id") ?: ""
            if (r == null || !r.optBoolean("ok")) { done(false); return@launch }
            texts[id] = (r.optString("title") + ".\n\n" + r.optString("text")) to r.optString("lang")
            textOwner[id] = tab.id
            val theme = TorusApp.instance.settings.readerTheme
            val source = tab.url
            tab.session.loadUri(Engine.shieldsBase + "reader.html?k=" + id + "&theme=" + theme)
            tab.readerSource = source
            done(true)
        }
    }

    /** Read aloud from Reader (key) or the current page's text. */
    fun speak(tab: BrowserTab, key: String?) {
        speakingTab = tab.id
        val stored = key?.let { texts[it] }
        if (stored != null) { start(stored.first, stored.second, tab.title); return }
        Engine.scope.launch {
            val r = Engine.ask("reader", 10_000) { put("tabId", tab.extTabId) }
            if (r != null && r.optBoolean("ok")) start(r.optString("title") + ".\n\n" + r.optString("text"), r.optString("lang"), r.optString("title"))
            else {
                val t = Engine.ask("text") { put("tabId", tab.extTabId) }?.optJSONObject("text")
                val body = t?.optString("text").orEmpty()
                if (body.isBlank()) Prompts.toast("Nothing to read on this page") else start(body, "", tab.title)
            }
        }
    }

    private fun start(text: String, lang: String, title: String) {
        stop()
        parts = split(text)
        chunks = parts.size
        chunk = 0
        speakingTitle = title
        val app = TorusApp.instance
        tts = TextToSpeech(app) { status ->
            if (status != TextToSpeech.SUCCESS) { Prompts.toast("This phone has no text-to-speech voice"); return@TextToSpeech }
            val t = tts ?: return@TextToSpeech
            val loc = if (lang.isNotBlank()) Locale.forLanguageTag(lang) else Locale.getDefault()
            if (t.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE) t.language = loc
            t.setSpeechRate(rate)
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) { id?.toIntOrNull()?.let { Engine.scope.launch { chunk = it } } }
                override fun onDone(id: String?) {
                    if (id?.toIntOrNull() == parts.size - 1) Engine.scope.launch { speaking = false }
                }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) {}
            })
            speaking = true
            paused = false
            queueFrom(0)
        }
    }

    private fun queueFrom(i: Int) {
        val t = tts ?: return
        t.stop()
        for (k in i until parts.size) t.speak(parts[k], TextToSpeech.QUEUE_ADD, null, k.toString())
    }

    fun pause() { tts?.stop(); paused = true }
    fun resume() { paused = false; tts?.setSpeechRate(rate); queueFrom(chunk) }
    fun skip(by: Int) { chunk = (chunk + by).coerceIn(0, (parts.size - 1).coerceAtLeast(0)); if (!paused) queueFrom(chunk) }

    fun stop() {
        tts?.stop(); tts?.shutdown(); tts = null
        speaking = false; paused = false
        parts = emptyList()
    }

    /** A private tab closed: its articles leave memory and reading it aloud stops. */
    fun forgetTab(tab: BrowserTab) {
        val keys = textOwner.filterValues { it == tab.id }.keys
        for (k in keys) { texts.remove(k); textOwner.remove(k) }
        if (speakingTab == tab.id) { stop(); speakingTitle = ""; speakingTab = -1 }
        Engine.post(org.json.JSONObject().put("type", "forgetArticles"))
    }

    /** Burn: every article kept for Reader goes. */
    fun forgetAll() {
        texts.clear(); textOwner.clear()
        speakingTitle = ""; speakingTab = -1
        Engine.post(org.json.JSONObject().put("type", "forgetArticles"))
    }

    private fun split(text: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (para in text.split(Regex("\\n\\s*\\n"))) {
            val p = para.replace(Regex("\\s+"), " ").trim()
            if (p.isEmpty()) continue
            for (sentence in p.split(Regex("(?<=[.!?])\\s+"))) {
                if (sb.length + sentence.length > 400 && sb.isNotEmpty()) { out += sb.toString(); sb.clear() }
                sb.append(sentence).append(' ')
            }
            if (sb.length > 200) { out += sb.toString(); sb.clear() }
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }
}
