package com.disastermesh.a.receipts

import com.disastermesh.a.mesh.MessageStore
import com.disastermesh.a.protocol.MessageEnvelope
import com.disastermesh.a.protocol.MessageType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.security.SecureRandom

private fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }

class DeliveryReceiptTrackerTest {

    @Test
    fun `status is SENT immediately after onSent`() {
        val tracker = DeliveryReceiptTracker(MessageStore())
        val id = randomBytes(16)
        tracker.onSent(id)
        assertThat(tracker.statusOf(id)).isEqualTo(DeliveryStatus.SENT)
    }

    @Test
    fun `status becomes DELIVERED after matching ack and store marks it delivered`() {
        val store = MessageStore()
        val tracker = DeliveryReceiptTracker(store)
        val envelope = MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), "x".toByteArray())
        store.hold(envelope)
        tracker.onSent(envelope.id)
        tracker.onAckReceived(envelope.id)
        assertThat(tracker.statusOf(envelope.id)).isEqualTo(DeliveryStatus.DELIVERED)
        assertThat(store.pendingFor(randomBytes(32))).doesNotContain(envelope)
    }

    @Test
    fun `unknown envelope id has no tracked status`() {
        val tracker = DeliveryReceiptTracker(MessageStore())
        assertThat(tracker.statusOf(randomBytes(16))).isNull()
    }
}
