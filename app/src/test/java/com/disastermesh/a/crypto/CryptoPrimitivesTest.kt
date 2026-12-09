package com.disastermesh.a.crypto

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

private fun hex(s: String): ByteArray =
    ByteArray(s.length / 2) { i -> ((Character.digit(s[i * 2], 16) shl 4) + Character.digit(s[i * 2 + 1], 16)).toByte() }

class CryptoPrimitivesTest {

    @Test
    fun `x25519 matches RFC 7748 test vector`() {
        val priv = hex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4")
        val pub = hex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c")
        val expected = hex("c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552")
        assertThat(CryptoPrimitives.x25519(priv, pub)).isEqualTo(expected)
    }

    @Test
    fun `chacha20poly1305 round trip decrypts to original plaintext`() {
        val key = ByteArray(32) { it.toByte() }
        val nonce = ByteArray(12) { 0 }
        val aad = "header".toByteArray()
        val plaintext = "hello mesh".toByteArray()
        val ct = CryptoPrimitives.chaCha20Poly1305Encrypt(key, nonce, plaintext, aad)
        assertThat(CryptoPrimitives.chaCha20Poly1305Decrypt(key, nonce, ct, aad)).isEqualTo(plaintext)
    }

    @Test
    fun `chacha20poly1305 decrypt throws on tampered ciphertext`() {
        val key = ByteArray(32) { it.toByte() }
        val nonce = ByteArray(12) { 0 }
        val ct = CryptoPrimitives.chaCha20Poly1305Encrypt(key, nonce, "hi".toByteArray(), ByteArray(0))
        ct[0] = ct[0].inc()
        assertThatThrownBy {
            CryptoPrimitives.chaCha20Poly1305Decrypt(key, nonce, ct, ByteArray(0))
        }.isInstanceOf(org.bouncycastle.crypto.InvalidCipherTextException::class.java)
    }

    @Test
    fun `hkdfSha256 produces deterministic output of the requested length`() {
        val ikm = "input key material".toByteArray()
        val salt = "salt".toByteArray()
        val info = "info".toByteArray()
        val out1 = CryptoPrimitives.hkdfSha256(ikm, salt, info, 32)
        val out2 = CryptoPrimitives.hkdfSha256(ikm, salt, info, 32)
        assertThat(out1).hasSize(32)
        assertThat(out1).isEqualTo(out2)
    }

    @Test
    fun `generateX25519KeyPair produces a usable keypair`() {
        val a = CryptoPrimitives.generateX25519KeyPair()
        val b = CryptoPrimitives.generateX25519KeyPair()
        val sharedA = CryptoPrimitives.x25519(a.privateKey, b.publicKey)
        val sharedB = CryptoPrimitives.x25519(b.privateKey, a.publicKey)
        assertThat(sharedA).isEqualTo(sharedB)
    }
}
