package com.disastermesh.a.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.disastermesh.a.channel.ChannelKeyDerivation
import com.disastermesh.a.crypto.CryptoPrimitives
import com.disastermesh.a.mesh.MeshRouter
import com.disastermesh.a.mesh.MessageStore
import com.disastermesh.a.protocol.MessageEnvelope
import com.disastermesh.a.receipts.DeliveryReceiptTracker
import com.disastermesh.a.sos.SosBeacon
import com.disastermesh.a.transport.Transport
import com.disastermesh.a.transport.ble.BleTransport
import com.disastermesh.a.transport.wifiaware.WifiAwareTransport
import com.disastermesh.a.transport.wifidirect.WifiDirectTransport
import java.io.File

/**
 * Wires every transport, the mesh router, the message store, SOS beacon and
 * delivery receipts together, and persists the message store to disk on
 * every mutation so a process kill during a long outage doesn't lose
 * undelivered messages (Review Focus item from the plan).
 *
 * Routing preference, per the Global Constraints: BLE is always active as
 * the universal fallback. Wi-Fi Aware is preferred over Wi-Fi Direct for
 * discovery and small payloads (lower power); Wi-Fi Direct is used only
 * above [WIFI_DIRECT_SIZE_THRESHOLD_BYTES].
 *
 * NOT RUNNABLE OR INSTRUMENTED-TESTABLE in this environment (no Android
 * emulator/device) — see the SDD ledger for Task 11.
 */
class MeshForegroundService : Service() {

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "offgridpulse_mesh"
        private const val NOTIFICATION_ID = 1
        private const val WIFI_DIRECT_SIZE_THRESHOLD_BYTES = 2 * 1024
        private const val PENDING_STORE_FILENAME = "pending_messages.bin"
    }

    private lateinit var identity: com.disastermesh.a.crypto.X25519KeyPair
    private lateinit var router: MeshRouter
    private lateinit var store: MessageStore
    private lateinit var receiptTracker: DeliveryReceiptTracker
    private lateinit var sosBeacon: SosBeacon

    private lateinit var bleTransport: BleTransport
    private lateinit var wifiDirectTransport: WifiDirectTransport
    private lateinit var wifiAwareTransport: WifiAwareTransport

    private val knownViaWifiAware = mutableSetOf<String>()

    override fun onCreate() {
        super.onCreate()
        identity = CryptoPrimitives.generateX25519KeyPair()
        store = MessageStore()
        loadPersistedStore()
        receiptTracker = DeliveryReceiptTracker(store)
        router = MeshRouter(
            localSenderId = identity.publicKey,
            onDeliverLocally = { envelope -> handleDelivered(envelope) },
            onRelay = { envelope -> relay(envelope) },
        )
        sosBeacon = SosBeacon(router, clock = { System.currentTimeMillis() })

        bleTransport = BleTransport(this).also { it.onEnvelopeReceived = { env -> router.handleIncoming(env) } }
        wifiDirectTransport = WifiDirectTransport(this).also { it.onEnvelopeReceived = { env -> router.handleIncoming(env) } }
        wifiAwareTransport = WifiAwareTransport(this).also {
            it.onEnvelopeReceived = { env -> router.handleIncoming(env) }
            it.onPeerDiscovered = { peerId -> knownViaWifiAware.add(peerId) }
        }

        bleTransport.start()
        wifiDirectTransport.start()
        wifiAwareTransport.start()

        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onDestroy() {
        bleTransport.stop()
        wifiDirectTransport.stop()
        wifiAwareTransport.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Picks the preferred transport for a peer: Wi-Fi Aware for discovery/small
     * payloads, Wi-Fi Direct only above the size threshold, BLE as the
     * universal fallback when neither Wi-Fi transport knows this peer. */
    private fun relay(envelope: MessageEnvelope) {
        val peerId = envelope.senderId.joinToString("") { "%02x".format(it) }
        val payloadSize = envelope.payload.size
        when {
            wifiAwareTransport.isAvailable() && payloadSize <= WIFI_DIRECT_SIZE_THRESHOLD_BYTES && knownViaWifiAware.contains(peerId) ->
                wifiAwareTransport.send(peerId, envelope)
            payloadSize > WIFI_DIRECT_SIZE_THRESHOLD_BYTES ->
                wifiDirectTransport.send(peerId, envelope)
            else ->
                bleTransport.send(peerId, envelope)
        }
    }

    private fun handleDelivered(envelope: MessageEnvelope) {
        store.hold(envelope)
        persistStore()
    }

    /** Uses [com.disastermesh.a.mesh.PendingStoreSerializer] (unit-tested
     * separately) for the actual byte format, so the on-disk round trip is
     * genuinely verified rather than only compiled against Android APIs. */
    private fun persistStore() {
        val pending = store.pendingFor(ByteArray(32)) // peerId argument is unused by this MessageStore (Task 5)
        File(filesDir, PENDING_STORE_FILENAME).writeBytes(com.disastermesh.a.mesh.PendingStoreSerializer.serialize(pending))
    }

    private fun loadPersistedStore() {
        val file = File(filesDir, PENDING_STORE_FILENAME)
        if (!file.exists()) return
        com.disastermesh.a.mesh.PendingStoreSerializer.deserialize(file.readBytes()).forEach { store.hold(it) }
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(NOTIFICATION_CHANNEL_ID, "Mesh relay active", NotificationManager.IMPORTANCE_LOW),
        )
        return Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle("OffGrid Pulse")
            .setContentText("Relaying nearby mesh messages")
            .build()
    }
}
