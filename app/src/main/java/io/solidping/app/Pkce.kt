package io.solidping.app

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** The proof that the app finishing a sign-in is the one that started it (RFC 7636, S256). */
object Pkce {
    fun newVerifier(): String = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })

    fun challenge(verifier: String): String =
        encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
