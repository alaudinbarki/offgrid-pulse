package com.disastermesh.a.mesh

import com.disastermesh.a.protocol.MessageEnvelope

/**
 * Dedupes, decrements TTL, and decides whether to relay an incoming
 * envelope. Bounds its "seen" set so memory never grows unbounded during
 * a multi-day outage (resource-efficiency constraint from the spec).
 */
class MeshRouter(
    val localSenderId: ByteArray,
    private val onDeliverLocally: (MessageEnvelope) -> Unit,
    private val onRelay: (MessageEnvelope) -> Unit,
    private val maxSeenEntries: Int = 10_000,
) {
    private val seenIds = LinkedHashSet<String>()

    private fun idHex(envelope: MessageEnvelope): String = envelope.id.joinToString("") { "%02x".format(it) }

    private fun markSeen(idHex: String) {
        seenIds.add(idHex)
        if (seenIds.size > maxSeenEntries) {
            val oldest = seenIds.iterator().next()
            seenIds.remove(oldest)
        }
    }

    fun handleIncoming(envelope: MessageEnvelope) {
        val id = idHex(envelope)
        if (seenIds.contains(id)) return
        markSeen(id)

        if (isAddressedToLocalNode(envelope)) {
            onDeliverLocally(envelope)
        }

        if (envelope.ttl <= 0) return
        val relayed = MessageEnvelope(envelope.id, envelope.type, envelope.ttl - 1, envelope.senderId, envelope.payload, envelope.recipientId)
        onRelay(relayed)
    }

    /** Broadcast/channel envelopes (recipientId all-zero) are delivered to
     * every node; an addressed envelope is delivered only where it says. A
     * relay hop that isn't the intended recipient never sees its contents
     * handed to local application code — it only forwards. */
    private fun isAddressedToLocalNode(envelope: MessageEnvelope): Boolean =
        envelope.recipientId.contentEquals(MessageEnvelope.BROADCAST) || envelope.recipientId.contentEquals(localSenderId)

    fun send(envelope: MessageEnvelope) {
        markSeen(idHex(envelope))
        onRelay(envelope)
    }
}
