package com.disastermesh.a.mesh

import com.disastermesh.a.protocol.MessageEnvelope
import com.disastermesh.a.protocol.MessageType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.security.SecureRandom

private fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }

class MessageStoreTest {

    @Test
    fun `message held before peer is seen is still pending when peer appears later`() {
        val store = MessageStore()
        val peerId = randomBytes(32)
        val envelope = MessageEnvelope(randomBytes(16), MessageType.CHANNEL, 7, randomBytes(32), "x".toByteArray())
        store.hold(envelope)
        assertThat(store.pendingFor(peerId)).contains(envelope)
    }

    @Test
    fun `markDelivered removes the message from pending`() {
        val store = MessageStore()
        val envelope = MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), "x".toByteArray())
        store.hold(envelope)
        store.markDelivered(envelope.id)
        assertThat(store.pendingFor(randomBytes(32))).doesNotContain(envelope)
    }

    @Test
    fun `store never exceeds maxEntries, dropping oldest pending first`() {
        val store = MessageStore(maxEntries = 3)
        val envelopes = (1..5).map { MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), "x".toByteArray()) }
        envelopes.forEach { store.hold(it) }
        val pending = store.pendingFor(randomBytes(32))
        assertThat(pending).hasSize(3)
        assertThat(pending).containsExactlyElementsOf(envelopes.takeLast(3))
    }
}
