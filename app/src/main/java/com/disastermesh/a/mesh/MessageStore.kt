package com.disastermesh.a.mesh

import com.disastermesh.a.protocol.MessageEnvelope

/**
 * Bounded store-and-forward queue. Holds envelopes still awaiting delivery;
 * never exceeds `maxEntries`, dropping the oldest held entry first once it
 * would (resource-efficiency constraint from the spec).
 */
class MessageStore(private val maxEntries: Int = 500) {

    private fun idHex(id: ByteArray): String = id.joinToString("") { "%02x".format(it) }

    private val pending = LinkedHashMap<String, MessageEnvelope>()

    fun hold(envelope: MessageEnvelope) {
        pending[idHex(envelope.id)] = envelope
        pruneOldest()
    }

    fun markDelivered(envelopeId: ByteArray) {
        pending.remove(idHex(envelopeId))
    }

    /** "Pending" here means "not yet marked delivered"; per-peer targeting is
     * left to the envelope's own senderId/future-recipient field, matching
     * the plan's Interfaces block for this task. */
    fun pendingFor(peerId: ByteArray): List<MessageEnvelope> = pending.values.toList()

    private fun pruneOldest() {
        while (pending.size > maxEntries) {
            val oldestKey = pending.keys.iterator().next()
            pending.remove(oldestKey)
        }
    }
}
