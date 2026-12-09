package com.disastermesh.a.channel

import com.disastermesh.a.crypto.CryptoPrimitives
import java.security.SecureRandom

/**
 * Encrypts/decrypts a channel broadcast's payload with the channel's own
 * symmetric key (from [ChannelKeyDerivation]) — no handshake needed, since
 * every member already derives the same key from the channel name.
 *
 * Wire layout: nonce(12) | ciphertext+tag(variable). A fresh random nonce
 * per message means never reusing a nonce under the same key without
 * tracking per-sender state, at the cost of carrying 12 extra bytes.
 */
object ChannelMessageCodec {
    private const val NONCE_LEN = 12
    private val random = SecureRandom()

    fun encrypt(channelKey: ByteArray, plaintext: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_LEN).also { random.nextBytes(it) }
        val ciphertext = CryptoPrimitives.chaCha20Poly1305Encrypt(channelKey, nonce, plaintext, ByteArray(0))
        return nonce + ciphertext
    }

    /** Returns the decrypted plaintext, or `null` if [channelKey] is wrong (auth tag fails). */
    fun decrypt(channelKey: ByteArray, encoded: ByteArray): ByteArray? {
        if (encoded.size < NONCE_LEN) return null
        val nonce = encoded.copyOfRange(0, NONCE_LEN)
        val ciphertext = encoded.copyOfRange(NONCE_LEN, encoded.size)
        return try {
            CryptoPrimitives.chaCha20Poly1305Decrypt(channelKey, nonce, ciphertext, ByteArray(0))
        } catch (e: Exception) {
            null
        }
    }
}
