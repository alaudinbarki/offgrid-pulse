package com.disastermesh.a.crypto

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class PeerSessionManagerTest {

    @Test
    fun `two peers complete a handshake and can exchange encrypted data in both directions`() {
        val alice = PeerSessionManager(CryptoPrimitives.generateX25519KeyPair())
        val bob = PeerSessionManager(CryptoPrimitives.generateX25519KeyPair())

        val msg1 = alice.initiateHandshake("bob")
        val msg2 = bob.onHandshakeMessage("alice", msg1)!!
        val msg3 = alice.onHandshakeMessage("bob", msg2)!!
        val mustBeNull = bob.onHandshakeMessage("alice", msg3)

        assertThat(mustBeNull).isNull()
        assertThat(alice.isEstablished("bob")).isTrue()
        assertThat(bob.isEstablished("alice")).isTrue()

        val fromAlice = alice.encryptData("bob", "hello bob".toByteArray())!!
        assertThat(bob.decryptData("alice", fromAlice)).isEqualTo("hello bob".toByteArray())

        val fromBob = bob.encryptData("alice", "hello alice".toByteArray())!!
        assertThat(alice.decryptData("bob", fromBob)).isEqualTo("hello alice".toByteArray())
    }

    @Test
    fun `encryptData returns null before the handshake with that peer has completed`() {
        val alice = PeerSessionManager(CryptoPrimitives.generateX25519KeyPair())
        assertThat(alice.encryptData("bob", "too early".toByteArray())).isNull()
    }

    @Test
    fun `decryptData returns null for a peer with no established session`() {
        val alice = PeerSessionManager(CryptoPrimitives.generateX25519KeyPair())
        assertThat(alice.decryptData("stranger", byteArrayOf(1, 2, 3))).isNull()
    }

    @Test
    fun `successive messages from the same established session use distinct nonces so ciphertexts differ`() {
        val alice = PeerSessionManager(CryptoPrimitives.generateX25519KeyPair())
        val bob = PeerSessionManager(CryptoPrimitives.generateX25519KeyPair())
        val msg2 = bob.onHandshakeMessage("alice", alice.initiateHandshake("bob"))!!
        bob.onHandshakeMessage("alice", alice.onHandshakeMessage("bob", msg2)!!)

        val first = alice.encryptData("bob", "same plaintext".toByteArray())!!
        val second = alice.encryptData("bob", "same plaintext".toByteArray())!!
        assertThat(first).isNotEqualTo(second)
        assertThat(bob.decryptData("alice", first)).isEqualTo("same plaintext".toByteArray())
        assertThat(bob.decryptData("alice", second)).isEqualTo("same plaintext".toByteArray())
    }
}
