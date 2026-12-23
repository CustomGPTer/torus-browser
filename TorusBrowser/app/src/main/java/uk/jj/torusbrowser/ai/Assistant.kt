// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.torusbrowser.TorusApp
import uk.jj.torusbrowser.engine.Engine
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AiModel(val id: String, val name: String, val blurb: String, val url: String, val size: Long, val sha256: String)
data class Turn(val user: Boolean, var text: String)

/**
 * The Assistant: a small AI model that runs entirely on the phone. Pages you ask
 * about are never sent anywhere. Off until the user downloads a model.
 */
object Assistant {
    val models = listOf(
        AiModel(
            "qwen05", "Fast", "Qwen 2.5 0.5B · 547 MB · quick answers and short summaries",
            "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            546_660_344L, "e608953f169aeb1bd7b9155fec2559825e08453fc209b84eda3a781ed0452fd2",
        ),
        AiModel(
            "qwen15", "Smarter", "Qwen 2.5 1.5B · 1.6 GB · better summaries, needs a recent phone",
            "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.task",
            1_598_556_720L, "82968d0a6c3872cf016fdbcfc591571605f4c7fd2b0f64d2533df502cc6596b3",
        ),
    )

    var downloading by mutableStateOf<String?>(null)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var busy by mutableStateOf(false)
        private set
    val chat = mutableStateListOf<Turn>()
    /** The tab the conversation belongs to: a different tab starts a fresh one. */
    private var owner: Long = -1L
    private var ownerPrivate = false
    private var llm: LlmInference? = null
    @Volatile private var dlConn: HttpURLConnection? = null
    private var loadedPath = ""
    private var dlJob: Job? = null
    private var genJob: Job? = null

    private fun dir() = File(TorusApp.instance.filesDir, "ai").apply { mkdirs() }
    fun file(m: AiModel) = File(dir(), m.id + ".task")
    fun installed(): AiModel? {
        val s = TorusApp.instance.settings
        return models.firstOrNull { it.id == s.aiModelFile && file(it).length() == it.size }
    }

    fun download(m: AiModel, done: (Boolean) -> Unit) {
        // Only one download at a time, and never while a cancelled one is still winding down.
        if (downloading != null || dlJob?.isActive == true) return
        if (uk.jj.torusbrowser.engine.NetWatch.mustHold()) { done(false); return }
        downloading = m.id; progress = 0f
        dlJob = Engine.scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val part = File(dir(), m.id + ".part")
                    var have = if (part.exists()) part.length() else 0L
                    var url = m.url
                    var c: HttpURLConnection
                    var hops = 0
                    while (true) {
                        ensureActive()
                        c = URL(url).openConnection() as HttpURLConnection
                        dlConn = c
                        c.instanceFollowRedirects = false
                        c.connectTimeout = 15000; c.readTimeout = 30000
                        if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                        val code = c.responseCode
                        if (code in 300..399 && hops++ < 5) { url = URL(URL(url), c.getHeaderField("Location")).toString(); c.disconnect(); continue }
                        if (code == 200) have = 0
                        check(code == 200 || code == 206) { "HTTP $code" }
                        break
                    }
                    java.io.FileOutputStream(part, have > 0).use { out ->
                        c.inputStream.use { inp ->
                            val buf = ByteArray(256 * 1024)
                            var n = have
                            while (true) {
                                ensureActive()
                                val k = inp.read(buf); if (k < 0) break
                                out.write(buf, 0, k); n += k
                                progress = n.toFloat() / m.size
                            }
                        }
                    }
                    c.disconnect()
                    dlConn = null
                    // Check the file is exactly the published model before using it.
                    val md = MessageDigest.getInstance("SHA-256")
                    part.inputStream().use { inp -> val b = ByteArray(1 shl 20); while (true) { ensureActive(); val k = inp.read(b); if (k < 0) break; md.update(b, 0, k) } }
                    val hex = md.digest().joinToString("") { "%02x".format(it) }
                    if (hex != m.sha256) { part.delete(); error("checksum") }
                    ensureActive()
                    // Swap in the checked file first; the old model is only removed once that worked.
                    val target = file(m)
                    val staged = File(dir(), m.id + ".ready")
                    staged.delete()
                    check(part.renameTo(staged)) { "rename" }
                    if (target.exists() && !target.delete()) error("replace")
                    check(staged.renameTo(target)) { "rename" }
                    close()
                    for (other in models) if (other.id != m.id) file(other).delete()
                }.onFailure { dlConn?.disconnect(); dlConn = null }.isSuccess
            }
            if (ok) { TorusApp.instance.settings.aiModelFile = m.id; TorusApp.instance.settings.aiEnabled = true }
            downloading = null
            done(ok)
        }
    }

    /** Stops the download: the connection is closed and the job is waited for before another can start. */
    fun cancelDownload() {
        val j = dlJob ?: run { downloading = null; return }
        j.cancel()
        Thread { runCatching { dlConn?.disconnect() } }.start()
        Engine.scope.launch { runCatching { j.join() }; downloading = null }
    }

    init { uk.jj.torusbrowser.engine.NetWatch.whenVpnLost { if (downloading != null) cancelDownload() } }

    /** A private tab closed: its conversation goes with it, and any answer still coming is dropped. */
    fun forgetTab(tab: uk.jj.torusbrowser.engine.BrowserTab) { if (owner == tab.id) forgetAll() }

    /** Burn, or a private conversation ending: nothing of it stays in memory. */
    fun forgetAll() {
        genJob?.cancel(); genJob = null
        chat.clear()
        owner = -1L; ownerPrivate = false
        busy = false
    }

    fun delete() {
        close()
        for (m in models) { file(m).delete(); File(dir(), m.id + ".part").delete() }
        TorusApp.instance.settings.aiModelFile = ""
        TorusApp.instance.settings.aiEnabled = false
        chat.clear()
    }

    private fun ensure(): LlmInference? {
        val m = installed() ?: return null
        val path = file(m).absolutePath
        if (llm != null && loadedPath == path) return llm
        close()
        llm = LlmInference.createFromOptions(
            TorusApp.instance,
            LlmInference.LlmInferenceOptions.builder().setModelPath(path).setMaxTokens(if (m.id == "qwen15") 4096 else 1280).setMaxTopK(40).build(),
        )
        loadedPath = path
        return llm
    }

    fun close() { runCatching { llm?.close() }; llm = null; loadedPath = "" }

    private fun prompt(system: String, history: List<Turn>, max: Int): String {
        val sb = StringBuilder("<|im_start|>system\n").append(system).append("<|im_end|>\n")
        for (t in history.takeLast(6)) sb.append(if (t.user) "<|im_start|>user\n" else "<|im_start|>assistant\n").append(t.text.take(max)).append("<|im_end|>\n")
        sb.append("<|im_start|>assistant\n")
        return sb.toString()
    }

    /** The conversation for [tab]: a different tab (or a different kind of tab) starts a new one. */
    fun useTab(tab: uk.jj.torusbrowser.engine.BrowserTab) {
        if (owner == tab.id) return
        if (owner != -1L || chat.isNotEmpty()) forgetAll()
        owner = tab.id; ownerPrivate = tab.isPrivate
    }

    /** Ask about the page (its text, title and address) or anything else. */
    fun ask(question: String, pageTitle: String, pageText: String) {
        if (busy) return
        val m = installed() ?: return
        val budget = if (m.id == "qwen15") 9000 else 2600
        chat += Turn(true, question)
        chat += Turn(false, "")
        val idx = chat.size - 1
        busy = true
        val system = "You are Torus Assistant, a helpful assistant inside the Torus Browser that runs entirely on the user's phone. " +
            "Answer clearly and briefly in British English. If the question is about the page, use only the page text below." +
            if (pageText.isNotBlank()) "\n\nPAGE TITLE: $pageTitle\nPAGE TEXT:\n" + pageText.take(budget) else ""
        val p = prompt(system, chat.dropLast(1), 1200)
        val forOwner = owner
        genJob = Engine.scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val l = ensure() ?: error("no model")
                    val f = l.generateResponseAsync(p) { partial, _ ->
                        Engine.scope.launch {
                            if (owner == forOwner && idx < chat.size) chat[idx] = Turn(false, (chat[idx].text + partial).replace("<|im_end|>", ""))
                        }
                    }
                    f.get()
                }.onFailure { e ->
                    withContext(Dispatchers.Main) {
                        if (owner == forOwner && idx < chat.size) chat[idx] = Turn(false, "Sorry, the assistant couldn't answer (${e.message ?: "error"}).")
                    }
                }
            }
            if (owner == forOwner) busy = false
        }
    }
}
