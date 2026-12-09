package com.disastermesh.a.crypto

/**
 * Manages a `Noise_XX` session per directly-connected peer (keyed by that
 * peer's transport-level id), driving the handshake message-by-message and
 * encrypting/decrypting application data once it completes.
 *
 * Scope: one session per direct neighbor. A multi-hop end-to-end session
 * between two devices that are never directly connected (going through
 * mesh relays) is a larger feature this does not attempt — relays here
 * only ever forward DATA payloads they cannot decrypt (see
 * `MeshRouter`/`MessageEnvelope.recipientId`); they never participate in
 * someone else's handshake.
 */
class PeerSessionManager(private val localStatic: X25519KeyPair) {

    private sealed class SessionState {
        class AwaitingMessage2(val session: NoiseXXSession) : SessionState()
        class AwaitingMessage3(val session: NoiseXXSession) : SessionState()
        class Established(val sendKey: ByteArray, val receiveKey: ByteArray) : SessionState() {
            var sendCounter: Long = 0
            var receiveCounter: Long = 0
        }
    }

    private val sessions = mutableMapOf<String, SessionState>()

    /** Starts a handshake as initiator; returns the message-1 bytes to send to [peerId]. */
    fun initiateHandshake(peerId: String): ByteArray {
        val session = NoiseXXSession(localStatic)
        val message1 = session.writeMessage1()
        sessions[peerId] = SessionState.AwaitingMessage2(session)
        return message1
    }

    /**
     * Feeds one incoming handshake message from [peerId]. Returns the next
     * message to send back, or `null` once the handshake is complete and
     * there is nothing more for this side to send.
     */
    fun onHandshakeMessage(peerId: String, message: ByteArray): ByteArray? {
        return when (val state = sessions[peerId]) {
            null -> {
                // No session yet for this peer: we are the responder receiving message 1.
                val session = NoiseXXSession(localStatic)
                session.readMessage1(message)
                val message2 = session.writeMessage2()
                sessions[peerId] = SessionState.AwaitingMessage3(session)
                message2
            }
            is SessionState.AwaitingMessage2 -> {
                state.session.readMessage2(message)
                val message3 = state.session.writeMessage3()
                val (sendKey, receiveKey) = state.session.split()
                sessions[peerId] = SessionState.Established(sendKey, receiveKey)
                message3
            }
            is SessionState.AwaitingMessage3 -> {
                state.session.readMessage3(message)
                val (sendKey, receiveKey) = state.session.split()
                sessions[peerId] = SessionState.Established(sendKey, receiveKey)
                null
            }
            is SessionState.Established -> null
        }
    }

    fun isEstablished(peerId: String): Boolean = sessions[peerId] is SessionState.Established

    fun encryptData(peerId: String, plaintext: ByteArray): ByteArray? {
        val state = sessions[peerId] as? SessionState.Established ?: return null
        val nonce = counterNonce(state.sendCounter)
        state.sendCounter++
        return CryptoPrimitives.chaCha20Poly1305Encrypt(state.sendKey, nonce, plaintext, ByteArray(0))
    }

    fun decryptData(peerId: String, ciphertext: ByteArray): ByteArray? {
        val state = sessions[peerId] as? SessionState.Established ?: return null
        val nonce = counterNonce(state.receiveCounter)
        return try {
            CryptoPrimitives.chaCha20Poly1305Decrypt(state.receiveKey, nonce, ciphertext, ByteArray(0)).also {
                state.receiveCounter++
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun counterNonce(counter: Long): ByteArray {
        val bytes = ByteArray(12)
        for (i in 0 until 8) {
            bytes[4 + i] = ((counter ushr (8 * i)) and 0xFF).toByte()
        }
        return bytes
    }
}
