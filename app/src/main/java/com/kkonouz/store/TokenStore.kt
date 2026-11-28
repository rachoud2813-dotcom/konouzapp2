package com.kkonouz.store

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.util.Base64
import android.util.Log
import org.json.JSONException
import org.json.JSONObject
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Session(val access: String, val refresh: String, val userName: String?)

/**
 * Tokens are encrypted with an AES-256-GCM key that lives in the Android Keystore (it never leaves it)
 * and only the ciphertext is written to SharedPreferences. A session that can never be read again (corrupted
 * keystore, restored device) is deleted, which signs the customer out; a temporary failure is retried. Nothing
 * is ever stored in clear text.
 */
class TokenStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("konouz_secure", Context.MODE_PRIVATE)

    // The decrypted session is kept in memory after the first read: the Keystore is touched once per launch (and
    // MainActivity warms it up off the main thread), not on every call.
    @Volatile
    private var cached: Session? = null

    @Volatile
    private var loaded = false

    @Synchronized
    fun save(access: String, refresh: String, userName: String?) {
        // The session works for this run even if writing it to disk fails; it is only lost at the next launch.
        cached = Session(access, refresh, userName)
        loaded = true

        val json = JSONObject().put("a", access).put("r", refresh).put("n", userName ?: "")

        try {
            prefs.edit().putString(KEY, encrypt(json.toString())).apply()
        } catch (e: Exception) {
            Log.w(TAG, "Could not store the session: " + e.javaClass.simpleName)
        }
    }

    @Synchronized
    fun load(): Session? {
        if (loaded) return cached

        val blob = prefs.getString(KEY, null)

        if (blob == null) {
            loaded = true
            return null
        }

        return try {
            val json = JSONObject(decrypt(blob))
            Session(json.getString("a"), json.getString("r"), json.optString("n").ifEmpty { null }).also {
                cached = it
                loaded = true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the stored session: " + e.javaClass.simpleName)

            // Only data that can never be read again is deleted. A temporary Keystore problem keeps the stored
            // session and is retried at the next call.
            val permanent = e is AEADBadTagException || e is KeyPermanentlyInvalidatedException ||
                e is UnrecoverableKeyException || e is JSONException || e is IllegalArgumentException

            if (permanent) {
                prefs.edit().remove(KEY).apply()
                cached = null
                loaded = true
            }

            null
        }
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY).apply()
        cached = null
        loaded = true
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val out = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun decrypt(blob: String): String {
        val raw = Base64.decode(blob, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        return String(cipher.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    }

    private companion object {
        const val TAG = "TokenStore"
        const val KEY = "session"
        const val ALIAS = "konouz_token_key"
    }
}
