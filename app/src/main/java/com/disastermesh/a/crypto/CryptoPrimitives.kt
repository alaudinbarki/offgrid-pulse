package com.disastermesh.a.crypto

import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.security.SecureRandom

data class X25519KeyPair(val publicKey: ByteArray, val privateKey: ByteArray)

/**
 * Wraps BouncyCastle for the only three primitives this app's Noise Protocol
 * layer needs: X25519 ECDH, ChaCha20-Poly1305 AEAD, and HKDF-SHA256.
 */
object CryptoPrimitives {

    private val random = SecureRandom()

    fun generateX25519KeyPair(): X25519KeyPair {
        val privateKeyParams = X25519PrivateKeyParameters(random)
        val publicKeyParams = privateKeyParams.generatePublicKey()
        return X25519KeyPair(
            publicKey = publicKeyParams.encoded,
            privateKey = privateKeyParams.encoded,
        )
    }

    fun x25519(privateKey: ByteArray, publicKey: ByteArray): ByteArray {
        val agreement = X25519Agreement()
        agreement.init(X25519PrivateKeyParameters(privateKey, 0))
        val sharedSecret = ByteArray(agreement.agreementSize)
        agreement.calculateAgreement(X25519PublicKeyParameters(publicKey, 0), sharedSecret, 0)
        return sharedSecret
    }

    fun chaCha20Poly1305Encrypt(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val cipher = ChaCha20Poly1305()
        cipher.init(true, AEADParameters(KeyParameter(key), 128, nonce, aad))
        val output = ByteArray(cipher.getOutputSize(plaintext.size))
        val len = cipher.processBytes(plaintext, 0, plaintext.size, output, 0)
        val finalLen = cipher.doFinal(output, len)
        return output.copyOf(len + finalLen)
    }

    fun chaCha20Poly1305Decrypt(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
        val cipher = ChaCha20Poly1305()
        cipher.init(false, AEADParameters(KeyParameter(key), 128, nonce, aad))
        val output = ByteArray(cipher.getOutputSize(ciphertext.size))
        val len = cipher.processBytes(ciphertext, 0, ciphertext.size, output, 0)
        val finalLen = cipher.doFinal(output, len)
        return output.copyOf(len + finalLen)
    }

    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, outputLen: Int): ByteArray {
        val generator = HKDFBytesGenerator(org.bouncycastle.crypto.digests.SHA256Digest())
        generator.init(HKDFParameters(ikm, salt, info))
        val output = ByteArray(outputLen)
        generator.generateBytes(output, 0, outputLen)
        return output
    }

    /** Raw SHA-256, needed by Noise's own HASH()/MixHash() — not in Task 1's original
     * list, added here since Task 2 needs it too and it's the same lightweight primitive family. */
    fun sha256(data: ByteArray): ByteArray {
        val digest = org.bouncycastle.crypto.digests.SHA256Digest()
        digest.update(data, 0, data.size)
        val output = ByteArray(digest.digestSize)
        digest.doFinal(output, 0)
        return output
    }
}
