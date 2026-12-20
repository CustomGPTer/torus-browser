// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.compose.runtime.mutableStateListOf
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
        }
    }

    private fun save() {
        val arr = JSONArray()
        for (l in logins) arr.put(JSONObject().apply {
            put("guid", l.guid); put("origin", l.origin); put("action", l.formActionOrigin ?: ""); put("realm", l.httpRealm ?: "")
            put("user", l.username); put("pass", l.password); put("created", l.created); put("used", l.used)
        })
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.iv + c.doFinal(arr.toString().toByteArray(Charsets.UTF_8))
        val tmp = File(file.parentFile, "logins.tmp")
        tmp.writeBytes(out)
        tmp.renameTo(file)
    }

    fun forDomain(domain: String): List<Login> {
        val d = domain.removePrefix("www.")
        return logins.filter {
            val h = runCatching { android.net.Uri.parse(it.origin).host ?: "" }.getOrDefault("").removePrefix("www.")
            h == d || h.endsWith(".$d") || d.endsWith(".$h")
        }
    }

    fun upsert(origin: String, action: String?, realm: String?, user: String, pass: String, guid: String?) {
        val now = System.currentTimeMillis()
        val i = logins.indexOfFirst { (guid != null && it.guid == guid) || (it.origin == origin && it.username == user) }
        if (i >= 0) logins[i] = logins[i].copy(password = pass, username = user, formActionOrigin = action ?: logins[i].formActionOrigin, used = now)
        else logins += Login(guid ?: UUID.randomUUID().toString(), origin, action, realm, user, pass, now, now)
        save()
    }

    fun used(guid: String) {
        val i = logins.indexOfFirst { it.guid == guid }
        if (i >= 0) { logins[i] = logins[i].copy(used = System.currentTimeMillis()); save() }
    }

    fun remove(guid: String) { logins.removeAll { it.guid == guid }; save() }
    fun clear() { logins.clear(); save() }

    companion object { private const val ALIAS = "torus_logins" }
}
