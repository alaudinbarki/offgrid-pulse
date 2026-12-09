package com.disastermesh.a.crypto

/**
 * Noise Protocol Framework state machine for the two patterns this app needs,
 * implemented directly against noiseprotocol.org/noise.html (revision with
 * sections 5.1-5.3, 7.4, 7.5): `Noise_XX_25519_ChaChaPoly_SHA256` for live
 * mutually-authenticated sessions, `Noise_X_25519_ChaChaPoly_SHA256` for
 * one-way store-and-forward messages. DHLEN=32, HASHLEN=32 throughout.
 */

private const val DHLEN = 32

/** Noise `CipherState`: section 5.1. */
private class CipherState(private var k: ByteArray?) {
    private var n: Long = 0

    private fun nonceBytes(): ByteArray {
        // Noise's 8-byte nonce is little-endian per the ChaCha20-Poly1305 cipher
        // function binding (section 12.3); ChaCha20Poly1305 here uses a 12-byte
        // nonce with the 8-byte counter in the last 8 bytes, first 4 bytes zero.
        val b = ByteArray(12)
        for (i in 0 until 8) {
            b[4 + i] = ((n ushr (8 * i)) and 0xFF).toByte()
        }
        return b
    }

    fun encryptWithAd(ad: ByteArray, plaintext: ByteArray): ByteArray {
        val key = k ?: return plaintext
        val result = CryptoPrimitives.chaCha20Poly1305Encrypt(key, nonceBytes(), plaintext, ad)
        n++
        return result
    }

    fun decryptWithAd(ad: ByteArray, ciphertext: ByteArray): ByteArray {
        val key = k ?: return ciphertext
        val result = CryptoPrimitives.chaCha20Poly1305Decrypt(key, nonceBytes(), ciphertext, ad)
        n++
        return result
    }

    fun hasKey(): Boolean = k != null
}

/** Noise `SymmetricState`: section 5.2. */
private class SymmetricState {
    private lateinit var ck: ByteArray
    lateinit var h: ByteArray
    private lateinit var cipher: CipherState

    fun initializeSymmetric(protocolName: ByteArray) {
        h = if (protocolName.size <= 32) {
            protocolName.copyOf(32)
        } else {
            CryptoPrimitives.sha256(protocolName)
        }
        ck = h.copyOf()
        cipher = CipherState(null)
    }

    fun mixKey(inputKeyMaterial: ByteArray) {
        val output = CryptoPrimitives.hkdfSha256(inputKeyMaterial, ck, ByteArray(0), 64)
        ck = output.copyOfRange(0, 32)
        val tempK = output.copyOfRange(32, 64)
        cipher = CipherState(tempK)
    }

    fun mixHash(data: ByteArray) {
        h = CryptoPrimitives.sha256(h + data)
    }

    fun encryptAndHash(plaintext: ByteArray): ByteArray {
        val ciphertext = cipher.encryptWithAd(h, plaintext)
        mixHash(ciphertext)
        return ciphertext
    }

    fun decryptAndHash(ciphertext: ByteArray): ByteArray {
        val plaintext = cipher.decryptWithAd(h, ciphertext)
        mixHash(ciphertext)
        return plaintext
    }

    fun hasKey(): Boolean = cipher.hasKey()

    /** Returns (temp_k1, temp_k2), each 32 bytes. */
    fun split(): Pair<ByteArray, ByteArray> {
        val output = CryptoPrimitives.hkdfSha256(ByteArray(0), ck, ByteArray(0), 64)
        return output.copyOfRange(0, 32) to output.copyOfRange(32, 64)
    }
}

/** `Noise_XX_25519_ChaChaPoly_SHA256`: mutual authentication, forward secrecy. */
class NoiseXXSession(private val localStatic: X25519KeyPair) {

    private val ss = SymmetricState().apply { initializeSymmetric("Noise_XX_25519_ChaChaPoly_SHA256".toByteArray()) }
    private var localEphemeral: X25519KeyPair? = null
    private var remoteEphemeral: ByteArray? = null
    private var remoteStatic: ByteArray? = null
    private var isInitiator: Boolean? = null

    fun remoteStaticKey(): ByteArray = remoteStatic ?: error("handshake not complete")

    // -> e
    fun writeMessage1(): ByteArray {
        isInitiator = true
        val e = CryptoPrimitives.generateX25519KeyPair()
        localEphemeral = e
        ss.mixHash(e.publicKey)
        val payload = ss.encryptAndHash(ByteArray(0))
        return e.publicKey + payload
    }

    fun readMessage1(msg: ByteArray) {
        isInitiator = false
        val re = msg.copyOfRange(0, DHLEN)
        remoteEphemeral = re
        ss.mixHash(re)
        ss.decryptAndHash(msg.copyOfRange(DHLEN, msg.size))
    }

    // <- e, ee, s, es
    fun writeMessage2(): ByteArray {
        val e = CryptoPrimitives.generateX25519KeyPair()
        localEphemeral = e
        ss.mixHash(e.publicKey)
        ss.mixKey(CryptoPrimitives.x25519(e.privateKey, remoteEphemeral!!)) // ee
        val encryptedStatic = ss.encryptAndHash(localStatic.publicKey) // s
        ss.mixKey(CryptoPrimitives.x25519(localStatic.privateKey, remoteEphemeral!!)) // es (responder: DH(s, re))
        val payload = ss.encryptAndHash(ByteArray(0))
        return e.publicKey + encryptedStatic + payload
    }

    fun readMessage2(msg: ByteArray) {
        var offset = 0
        val re = msg.copyOfRange(offset, offset + DHLEN); offset += DHLEN
        remoteEphemeral = re
        ss.mixHash(re)
        ss.mixKey(CryptoPrimitives.x25519(localEphemeral!!.privateKey, re)) // ee
        val encryptedStaticLen = DHLEN + 16
        val encryptedStatic = msg.copyOfRange(offset, offset + encryptedStaticLen); offset += encryptedStaticLen
        remoteStatic = ss.decryptAndHash(encryptedStatic) // s
        ss.mixKey(CryptoPrimitives.x25519(localEphemeral!!.privateKey, remoteStatic!!)) // es (initiator: DH(e, rs))
        ss.decryptAndHash(msg.copyOfRange(offset, msg.size))
    }

    // -> s, se
    fun writeMessage3(): ByteArray {
        val encryptedStatic = ss.encryptAndHash(localStatic.publicKey) // s
        ss.mixKey(CryptoPrimitives.x25519(localStatic.privateKey, remoteEphemeral!!)) // se (initiator: DH(s, re))
        val payload = ss.encryptAndHash(ByteArray(0))
        return encryptedStatic + payload
    }

    fun readMessage3(msg: ByteArray) {
        var offset = 0
        val encryptedStaticLen = DHLEN + 16
        val encryptedStatic = msg.copyOfRange(offset, offset + encryptedStaticLen); offset += encryptedStaticLen
        remoteStatic = ss.decryptAndHash(encryptedStatic) // s
        ss.mixKey(CryptoPrimitives.x25519(localEphemeral!!.privateKey, remoteStatic!!)) // se (responder: DH(e, rs))
        ss.decryptAndHash(msg.copyOfRange(offset, msg.size))
    }

    /** Returns (sendKey, receiveKey) for this party, from this party's point of view. */
    fun split(): Pair<ByteArray, ByteArray> {
        val (k1, k2) = ss.split()
        return if (isInitiator == true) k1 to k2 else k2 to k1
    }
}

/** `Noise_X_25519_ChaChaPoly_SHA256`: one-shot, recipient's static key known in advance. */
class NoiseXSession(private val localStatic: X25519KeyPair, private val remoteStaticPublicKey: ByteArray) {

    private val ss = SymmetricState().apply {
        initializeSymmetric("Noise_X_25519_ChaChaPoly_SHA256".toByteArray())
        mixHash(remoteStaticPublicKey) // pre-message "<- s"
    }

    // -> e, es, s, ss
    fun writeMessage(payload: ByteArray): ByteArray {
        val e = CryptoPrimitives.generateX25519KeyPair()
        ss.mixHash(e.publicKey)
        ss.mixKey(CryptoPrimitives.x25519(e.privateKey, remoteStaticPublicKey)) // es (initiator: DH(e, rs))
        val encryptedStatic = ss.encryptAndHash(localStatic.publicKey) // s
        ss.mixKey(CryptoPrimitives.x25519(localStatic.privateKey, remoteStaticPublicKey)) // ss
        val encryptedPayload = ss.encryptAndHash(payload)
        return e.publicKey + encryptedStatic + encryptedPayload
    }

    companion object {
        fun readMessage(localStatic: X25519KeyPair, msg: ByteArray): ByteArray {
            val ss = SymmetricState().apply {
                initializeSymmetric("Noise_X_25519_ChaChaPoly_SHA256".toByteArray())
                mixHash(localStatic.publicKey) // pre-message "<- s", same value both sides mix
            }
            var offset = 0
            val re = msg.copyOfRange(offset, offset + DHLEN); offset += DHLEN
            ss.mixHash(re)
            ss.mixKey(CryptoPrimitives.x25519(localStatic.privateKey, re)) // es (responder: DH(s, re))
            val encryptedStaticLen = DHLEN + 16
            val encryptedStatic = msg.copyOfRange(offset, offset + encryptedStaticLen); offset += encryptedStaticLen
            val remoteStatic = ss.decryptAndHash(encryptedStatic) // s
            ss.mixKey(CryptoPrimitives.x25519(localStatic.privateKey, remoteStatic)) // ss
            return ss.decryptAndHash(msg.copyOfRange(offset, msg.size))
        }
    }
}
