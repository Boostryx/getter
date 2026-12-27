package com.getter.core

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.net.URL
import java.security.KeyStore
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** [site] is the start of an address, as [SiteLogins.siteOf] writes it: "https://nas.example:8443". */
data class SiteLogin(val site: String, val user: String, val password: String) {
    // Keeps the password out of logs and error reports.
    override fun toString(): String = "SiteLogin($site)"
}

/**
 * User names and passwords for sites and servers that ask for them. The saved ones are encrypted with a key
 * that never leaves the phone. A login only goes to the exact site it was entered for, never to
 * another port or the unencrypted version of the site.
 */
object SiteLogins {
    private const val TAG = "SiteLogins"
    private const val FILE = "site_logins"
    private const val KEY_LOGINS = "logins"
    private const val KEY_ALIAS = "getter_site_logins"
    private const val IV_BYTES = 12

    private val lock = Any()
    private var prefs: SharedPreferences? = null
    private var loaded = false

    private val _saved = MutableStateFlow<List<SiteLogin>>(emptyList())
    val saved: StateFlow<List<SiteLogin>> = _saved.asStateFlow()

    /** Logins the person chose not to save. They last until the app closes. */
    private val unsaved = HashMap<String, SiteLogin>()

    fun init(context: Context) = synchronized(lock) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    /** Reads the saved logins. The other functions do this by themselves. */
    fun load() = synchronized(lock) {
        val from = prefs ?: return@synchronized
        if (loaded) return@synchronized
        loaded = true
        val text = from.getString(KEY_LOGINS, null) ?: return@synchronized
        _saved.value = try {
            fromJson(decrypt(text))
        } catch (e: Exception) {
            Log.w(TAG, "Can't read the saved logins: ${e.javaClass.simpleName}")
            emptyList()
        }
    }

    fun find(url: String): SiteLogin? {
        val site = siteOf(url) ?: return null
        return synchronized(lock) {
            load()
            unsaved[site] ?: _saved.value.firstOrNull { it.site == site }
        }
    }

    /** False when the phone couldn't store it safely; the login then works until the app closes. */
    fun put(login: SiteLogin, save: Boolean): Boolean = synchronized(lock) {
        load()
        if (save && store(_saved.value.filter { it.site != login.site } + login)) {
            unsaved.remove(login.site)
            return@synchronized true
        }
        unsaved[login.site] = login
        !save
    }

    fun remove(site: String): Boolean = synchronized(lock) {
        load()
        unsaved.remove(site)
        store(_saved.value.filter { it.site != site })
    }

    /** Adds logins from a backup. The ones already on this phone stay as they are. */
    fun addMissing(logins: List<SiteLogin>): Int = synchronized(lock) {
        load()
        val known = _saved.value.mapTo(HashSet()) { it.site }
        val new = logins.filter { known.add(it.site) }
        if (new.isNotEmpty() && store(_saved.value + new)) new.size else 0
    }

    /** The part of an address a login belongs to. Without "http://" in front, the encrypted site is meant. */
    fun siteOf(address: String): String? {
        val text = address.trim()
        val url = runCatching { URL(if ("://" in text) text else "https://$text") }.getOrNull() ?: return null
        val scheme = url.protocol.lowercase(Locale.ROOT)
        val host = url.host.lowercase(Locale.ROOT).trimEnd('.')
        if ((scheme != "http" && scheme != "https") || host.isEmpty() || host.any { it.isWhitespace() }) return null
        val port = if (url.port == -1 || url.port == url.defaultPort) "" else ":${url.port}"
        return "$scheme://$host$port"
    }

    internal fun toJson(logins: List<SiteLogin>): JSONArray = JSONArray(
        logins.map { JSONObject().put("site", it.site).put("user", it.user).put("password", it.password) }
    )

    internal fun fromJson(text: String): List<SiteLogin> {
        val list = JSONArray(text)
        return (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val site = siteOf(item.optString("site")) ?: return@mapNotNull null
            SiteLogin(site, item.optString("user"), item.optString("password"))
        }.distinctBy { it.site }
    }

    private fun store(logins: List<SiteLogin>): Boolean {
        val to = prefs ?: return false
        val sorted = logins.sortedBy { it.site.substringAfter("://") }
        val done = try {
            if (sorted.isEmpty()) to.edit().remove(KEY_LOGINS).commit()
            else to.edit().putString(KEY_LOGINS, encrypt(toJson(sorted).toString())).commit()
        } catch (e: Exception) {
            Log.w(TAG, "Can't save the logins: ${e.javaClass.simpleName}")
            false
        }
        if (done) _saved.value = sorted
        return done
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(text: String): String {
        val bytes = Base64.decode(text, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
        return String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }
}
