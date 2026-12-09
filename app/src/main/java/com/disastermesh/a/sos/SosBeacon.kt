package com.disastermesh.a.sos

import com.disastermesh.a.mesh.MeshRouter
import com.disastermesh.a.protocol.MessageEnvelope
import com.disastermesh.a.protocol.MessageType
import java.security.SecureRandom

private const val RELAY_HOP_CAP = 7

/**
 * One tap broadcasts a location across the mesh, repeating with
 * exponential backoff until acknowledged or [maxRebroadcasts] is reached —
 * never forever, so it can't drain the battery or flood the mesh
 * (Review Focus item from the plan).
 */
class SosBeacon(
    private val router: MeshRouter,
    private val clock: () -> Long,
    private val maxRebroadcasts: Int = 20,
    private val baseIntervalMs: Long = 5_000,
) {
    private var envelopeId: ByteArray = ByteArray(16)
    private var rebroadcastCount = 0
    private var nextDueAt = Long.MAX_VALUE
    private var acknowledged = false
    private var started = false

    fun start(location: Pair<Double, Double>?) {
        envelopeId = ByteArray(16).also { SecureRandom().nextBytes(it) }
        rebroadcastCount = 0
        acknowledged = false
        started = true
        router.send(buildEnvelope(location))
        nextDueAt = clock() + backoffIntervalMs(0)
    }

    fun onTick() {
        if (!started || acknowledged) return
        if (rebroadcastCount >= maxRebroadcasts) return
        if (clock() < nextDueAt) return
        rebroadcastCount++
        router.send(buildEnvelope(location = null))
        nextDueAt = clock() + backoffIntervalMs(rebroadcastCount)
    }

    fun acknowledge() {
        acknowledged = true
    }

    private fun backoffIntervalMs(attempt: Int): Long = baseIntervalMs * (1L shl attempt)

    private fun buildEnvelope(location: Pair<Double, Double>?): MessageEnvelope {
        val payload = location?.let { "${it.first},${it.second}".toByteArray() } ?: ByteArray(0)
        return MessageEnvelope(envelopeId, MessageType.SOS, RELAY_HOP_CAP, router.localSenderId, payload)
    }
}
