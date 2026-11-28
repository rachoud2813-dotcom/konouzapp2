package com.kkonouz.store

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * PKCE (RFC 7636, S256) for the website-login hand-off. The verifier never leaves the app until the exchange;
 * the server only ever sees its SHA-256 (the challenge) until then.
 */
object Pkce {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

    fun newVerifier(): String {
        val random = SecureRandom()
        return buildString { repeat(64) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }
    }

    /** base64url(SHA-256(verifier)) without padding: always 43 characters. */
    fun challenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
