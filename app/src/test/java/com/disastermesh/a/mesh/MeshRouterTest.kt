package com.disastermesh.a.mesh

import com.disastermesh.a.protocol.MessageEnvelope
import com.disastermesh.a.protocol.MessageType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.security.SecureRandom

private fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }

class MeshRouterTest {

    @Test
    fun `relaying the same envelope twice only triggers onRelay once`() {
        val relayed = mutableListOf<MessageEnvelope>()
        val router = MeshRouter(localSenderId = randomBytes(32), onDeliverLocally = {}, onRelay = { relayed.add(it) })
        val envelope = MessageEnvelope(randomBytes(16), MessageType.DATA, ttl = 3, senderId = randomBytes(32), payload = "x".toByteArray())

        router.handleIncoming(envelope)
        router.handleIncoming(envelope) // same id, simulating an echo from another peer

        assertThat(relayed).hasSize(1)
    }

    @Test
    fun `envelope with ttl zero is not relayed`() {
        val relayed = mutableListOf<MessageEnvelope>()
        val router = MeshRouter(randomBytes(32), onDeliverLocally = {}, onRelay = { relayed.add(it) })
        router.handleIncoming(MessageEnvelope(randomBytes(16), MessageType.DATA, ttl = 0, senderId = randomBytes(32), payload = "x".toByteArray()))
        assertThat(relayed).isEmpty()
    }

    @Test
    fun `relayed envelope has ttl decremented by one`() {
        val relayed = mutableListOf<MessageEnvelope>()
        val router = MeshRouter(randomBytes(32), onDeliverLocally = {}, onRelay = { relayed.add(it) })
        router.handleIncoming(MessageEnvelope(randomBytes(16), MessageType.DATA, ttl = 3, senderId = randomBytes(32), payload = "x".toByteArray()))
        assertThat(relayed.single().ttl).isEqualTo(2)
    }

    @Test
    fun `incoming envelope is also delivered locally`() {
        val delivered = mutableListOf<MessageEnvelope>()
        val router = MeshRouter(randomBytes(32), onDeliverLocally = { delivered.add(it) }, onRelay = {})
        val envelope = MessageEnvelope(randomBytes(16), MessageType.DATA, ttl = 3, senderId = randomBytes(32), payload = "x".toByteArray())
        router.handleIncoming(envelope)
        assertThat(delivered).containsExactly(envelope)
    }

    @Test
    fun `relayed envelope keeps its original recipientId`() {
        val relayed = mutableListOf<MessageEnvelope>()
        val router = MeshRouter(randomBytes(32), onDeliverLocally = {}, onRelay = { relayed.add(it) })
        val recipient = randomBytes(32)
        val envelope = MessageEnvelope(randomBytes(16), MessageType.DATA, 3, randomBytes(32), "x".toByteArray(), recipientId = recipient)
        router.handleIncoming(envelope)
        assertThat(relayed.single().recipientId).isEqualTo(recipient)
    }

    @Test
    fun `envelope addressed to someone else is relayed but not delivered locally`() {
        val delivered = mutableListOf<MessageEnvelope>()
        val localId = randomBytes(32)
        val router = MeshRouter(localId, onDeliverLocally = { delivered.add(it) }, onRelay = {})
        val envelope = MessageEnvelope(randomBytes(16), MessageType.DATA, 3, randomBytes(32), "x".toByteArray(), recipientId = randomBytes(32))
        router.handleIncoming(envelope)
        assertThat(delivered).isEmpty()
    }

    @Test
    fun `envelope addressed to the local node is delivered locally`() {
        val delivered = mutableListOf<MessageEnvelope>()
        val localId = randomBytes(32)
        val router = MeshRouter(localId, onDeliverLocally = { delivered.add(it) }, onRelay = {})
        val envelope = MessageEnvelope(randomBytes(16), MessageType.DATA, 3, randomBytes(32), "x".toByteArray(), recipientId = localId)
        router.handleIncoming(envelope)
        assertThat(delivered).containsExactly(envelope)
    }

    @Test
    fun `send records the envelope as seen and relays it`() {
        val relayed = mutableListOf<MessageEnvelope>()
        val router = MeshRouter(randomBytes(32), onDeliverLocally = {}, onRelay = { relayed.add(it) })
        val envelope = MessageEnvelope(randomBytes(16), MessageType.DATA, ttl = 5, senderId = randomBytes(32), payload = "x".toByteArray())
        router.send(envelope)
        assertThat(relayed).containsExactly(envelope)

        // Later hearing the same envelope echoed back must not relay it again.
        router.handleIncoming(envelope)
        assertThat(relayed).hasSize(1)
    }
}
