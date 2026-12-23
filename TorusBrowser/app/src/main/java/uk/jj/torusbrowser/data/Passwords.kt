// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Login(
    val guid: String,
    val origin: String,
    val formActionOrigin: String?,
    val httpRealm: String?,
    val username: String,
    val password: String,
    val created: Long,
    val used: Long,
)

/**
 * Saved passwords, kept only on this phone, encrypted with a key held in
 * Android's hardware-backed keystore. Never synced, never sent anywhere.
 */
class Passwords(context: Context) {
    private val file = File(context.filesDir, "logins.bin")
    val logins = mutableStateListOf<Login>()
    /** Set when the saved file exists but couldn't be read: then it is never written over. */
    var unreadable by mutableStateOf(false)
        private set
    // Writes happen one at a time, off the main thread.
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "torus-logins").apply { isDaemon = true } }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    init { load() }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun load() {
        if (!file.exists()) return
        unreadable = false
        runCatching {
            val bytes = file.readBytes()
            val iv = bytes.copyOfRange(0, 12)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            val arr = JSONArray(String(c.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8))
            logins.clear()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                logins += Login(
                    o.getString("guid"), o.getString("origin"), o.optString("action").ifEmpty { null },
                    o.optString("realm").ifEmpty { null }, o.optString("user"), o.getString("pass"),
                    o.optLong("created"), o.optLong("used"),
                )
            }
        }.onFailure { e ->
            // Keep the file exactly as it is (the key may come back, for example after the phone unlocks).
            unreadable = true
            android.util.Log.w("TorusPasswords", "saved passwords couldn't be read: ${e.javaClass.simpleName}")
        }
    }

    /** Tries reading the saved file again (after it couldn't be read). */
    fun retryLoad(): Boolean { load(); return !unreadable }

    /**
     * Writes the list on the writer thread and reports whether it is safely on disk. Never runs
     * while the existing file couldn't be read, so an unreadable store is never replaced by a
     * partial one; the new file replaces the old one only once it is completely written.
     */
    private fun save(done: ((Boolean) -> Unit)? = null) {
        if (unreadable) { done?.invoke(false); return }
        val snapshot = logins.toList()
        writer.execute {
            val ok = runCatching {
                val arr = JSONArray()
                for (l in snapshot) arr.put(JSONObject().apply {
                    put("guid", l.guid); put("origin", l.origin); put("action", l.formActionOrigin ?: ""); put("realm", l.httpRealm ?: "")
                    put("user", l.username); put("pass", l.password); put("created", l.created); put("used", l.used)
                })
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.ENCRYPT_MODE, key())
                val out = c.iv + c.doFinal(arr.toString().toByteArray(Charsets.UTF_8))
                val tmp = File(file.parentFile, "logins.tmp")
                java.io.FileOutputStream(tmp).use { fo -> fo.write(out); fo.fd.sync() }
                java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                file.length() == out.size.toLong()
            }.getOrDefault(false)
            if (done != null) main.post { done(ok) }
        }
    }

    /** "accounts.example.com" (or "http://example.com:8080" when it isn't plain HTTPS on the usual port). */
    fun siteLabel(origin: String): String {
        val u = runCatching { android.net.Uri.parse(origin) }.getOrNull() ?: return origin
        val host = u.host ?: return origin
        return if (u.scheme == "https" && (u.port == -1 || u.port == 443)) host else origin
    }

    /** The saved login for exactly this site (scheme, host and port), realm and username. */
    fun exact(origin: String, realm: String?, user: String): Login? =
        logins.firstOrNull { sameOrigin(it.origin, origin) && (it.httpRealm ?: "") == (realm ?: "") && it.username == user }

    private fun sameOrigin(a: String, b: String): Boolean {
        fun norm(o: String): String {
            val u = runCatching { android.net.Uri.parse(o) }.getOrNull() ?: return o.lowercase()
            val scheme = (u.scheme ?: "").lowercase()
            val port = if (u.port == -1) (if (scheme == "https") 443 else if (scheme == "http") 80 else -1) else u.port
            return scheme + "://" + (u.host ?: "").lowercase() + ":" + port
        }
        return norm(a) == norm(b)
    }

    fun forDomain(domain: String): List<Login> {
        val d = domain.removePrefix("www.")
        return logins.filter {
            val h = runCatching { android.net.Uri.parse(it.origin).host ?: "" }.getOrDefault("").removePrefix("www.")
            h == d || h.endsWith(".$d") || d.endsWith(".$h")
        }
    }

    /** Saves or updates one login. Only a login for exactly the same site, realm and username is ever updated. */
    fun upsert(origin: String, action: String?, realm: String?, user: String, pass: String, guid: String?, done: ((Boolean) -> Unit)? = null) {
        if (unreadable && !retryLoad()) { done?.invoke(false); return }
        val now = System.currentTimeMillis()
        val i = logins.indexOfFirst { l ->
            sameOrigin(l.origin, origin) && (l.httpRealm ?: "") == (realm ?: "") && (l.guid == guid || l.username == user)
        }
        if (i >= 0) logins[i] = logins[i].copy(password = pass, username = user, formActionOrigin = action ?: logins[i].formActionOrigin, used = now)
        else logins += Login(UUID.randomUUID().toString(), origin, action, realm, user, pass, now, now)
        save(done)
    }

    fun used(guid: String) {
        val i = logins.indexOfFirst { it.guid == guid }
        if (i >= 0) { logins[i] = logins[i].copy(used = System.currentTimeMillis()); save() }
    }

    fun remove(guid: String, done: ((Boolean) -> Unit)? = null) { if (unreadable) { done?.invoke(false); return }; logins.removeAll { it.guid == guid }; save(done) }
    fun clear() { if (unreadable) return; logins.clear(); save() }

    companion object { private const val ALIAS = "torus_logins" }
}
