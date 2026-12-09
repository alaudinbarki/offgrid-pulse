package com.disastermesh.a.sos

import com.disastermesh.a.mesh.MeshRouter
import com.disastermesh.a.protocol.MessageEnvelope
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.security.SecureRandom

private fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }

class SosBeaconTest {

    @Test
    fun `beacon stops rebroadcasting once acknowledge is called`() {
        val sent = mutableListOf<MessageEnvelope>()
        val router = MeshRouter(randomBytes(32), onDeliverLocally = {}, onRelay = { sent.add(it) })
        val beacon = SosBeacon(router, clock = { 0L })
        beacon.start(location = 1.0 to 2.0)
        beacon.acknowledge()
        repeat(50) { beacon.onTick() }
        assertThat(sent).hasSize(1) // only the initial send; no rebroadcasts after ack
    }

    @Test
    fun `beacon stops after maxRebroadcasts even without an ack`() {
        val sent = mutableListOf<MessageEnvelope>()
        val router = MeshRouter(randomBytes(32), onDeliverLocally = {}, onRelay = { sent.add(it) })
        var now = 0L
        val beacon = SosBeacon(router, clock = { now }, maxRebroadcasts = 3, baseIntervalMs = 1000)
        beacon.start(location = null)
        repeat(100) { now += 100_000; beacon.onTick() }
        assertThat(sent.size).isEqualTo(4) // initial + 3 rebroadcasts, then stops
    }

    @Test
    fun `beacon rebroadcasts with increasing backoff before being acknowledged`() {
        val sent = mutableListOf<MessageEnvelope>()
        val router = MeshRouter(randomBytes(32), onDeliverLocally = {}, onRelay = { sent.add(it) })
        var now = 0L
        val beacon = SosBeacon(router, clock = { now }, maxRebroadcasts = 20, baseIntervalMs = 1000)
        beacon.start(location = null)
        assertThat(sent).hasSize(1)

        now += 500 // well under the first backoff interval
        beacon.onTick()
        assertThat(sent).hasSize(1) // too soon, no rebroadcast yet

        now += 1000 // past the first interval (baseIntervalMs * 2^0 = 1000)
        beacon.onTick()
        assertThat(sent).hasSize(2)
    }
}
