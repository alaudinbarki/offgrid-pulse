package com.disastermesh.a.crypto

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class NoiseHandshakeTest {

    @Test
    fun `NoiseXX handshake between initiator and responder derives matching keys`() {
        val initiator = NoiseXXSession(CryptoPrimitives.generateX25519KeyPair())
        val responder = NoiseXXSession(CryptoPrimitives.generateX25519KeyPair())

        responder.readMessage1(initiator.writeMessage1())
        initiator.readMessage2(responder.writeMessage2())
        responder.readMessage3(initiator.writeMessage3())

        val (initSend, initRecv) = initiator.split()
        val (respSend, respRecv) = responder.split()
        assertThat(initSend).isEqualTo(respRecv)
        assertThat(initRecv).isEqualTo(respSend)
    }

    @Test
    fun `NoiseXX handshake authenticates both parties' static keys`() {
        val initiatorStatic = CryptoPrimitives.generateX25519KeyPair()
        val responderStatic = CryptoPrimitives.generateX25519KeyPair()
        val initiator = NoiseXXSession(initiatorStatic)
        val responder = NoiseXXSession(responderStatic)

        responder.readMessage1(initiator.writeMessage1())
        initiator.readMessage2(responder.writeMessage2())
        responder.readMessage3(initiator.writeMessage3())

        assertThat(initiator.remoteStaticKey()).isEqualTo(responderStatic.publicKey)
        assertThat(responder.remoteStaticKey()).isEqualTo(initiatorStatic.publicKey)
    }

    @Test
    fun `NoiseX one-shot message decrypts with recipient static key`() {
        val recipientStatic = CryptoPrimitives.generateX25519KeyPair()
        val sender = NoiseXSession(CryptoPrimitives.generateX25519KeyPair(), recipientStatic.publicKey)
        val envelope = sender.writeMessage("store and forward".toByteArray())
        val plaintext = NoiseXSession.readMessage(recipientStatic, envelope)
        assertThat(plaintext).isEqualTo("store and forward".toByteArray())
    }

    @Test
    fun `NoiseX fails to decrypt with the wrong recipient static key`() {
        val recipientStatic = CryptoPrimitives.generateX25519KeyPair()
        val wrongStatic = CryptoPrimitives.generateX25519KeyPair()
        val sender = NoiseXSession(CryptoPrimitives.generateX25519KeyPair(), recipientStatic.publicKey)
        val envelope = sender.writeMessage("secret".toByteArray())

        org.junit.jupiter.api.Assertions.assertThrows(Exception::class.java) {
            NoiseXSession.readMessage(wrongStatic, envelope)
        }
    }
}
