package com.disastermesh.a.mesh

import com.disastermesh.a.protocol.MessageEnvelope
import com.disastermesh.a.protocol.MessageType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.security.SecureRandom

private fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }

class PendingStoreSerializerTest {

    @Test
    fun `serializing then deserializing an empty list round-trips to an empty list`() {
        assertThat(PendingStoreSerializer.deserialize(PendingStoreSerializer.serialize(emptyList()))).isEmpty()
    }

    @Test
    fun `serializing then deserializing several envelopes preserves order and content`() {
        val envelopes = listOf(
            MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), "first".toByteArray()),
            MessageEnvelope(randomBytes(16), MessageType.SOS, 3, randomBytes(32), ByteArray(0)),
            MessageEnvelope(randomBytes(16), MessageType.CHANNEL, 5, randomBytes(32), "third message".toByteArray()),
        )
        val roundTripped = PendingStoreSerializer.deserialize(PendingStoreSerializer.serialize(envelopes))
        assertThat(roundTripped).isEqualTo(envelopes)
    }

    @Test
    fun `this is the exact format MeshForegroundService persists pending messages as, surviving a simulated process restart`() {
        val store = MessageStore()
        val envelope = MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), "held across a restart".toByteArray())
        store.hold(envelope)

        // Simulate a process kill and restart: persist, discard the in-memory
        // store, create a fresh one, and reload from the persisted bytes.
        val persisted = PendingStoreSerializer.serialize(store.pendingFor(randomBytes(32)))
        val freshStore = MessageStore()
        PendingStoreSerializer.deserialize(persisted).forEach { freshStore.hold(it) }

        assertThat(freshStore.pendingFor(randomBytes(32))).contains(envelope)
    }
}
