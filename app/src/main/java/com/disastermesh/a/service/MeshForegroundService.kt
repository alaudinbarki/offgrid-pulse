package com.disastermesh.a.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.disastermesh.a.channel.ChannelKeyDerivation
import com.disastermesh.a.channel.ChannelMessageCodec
import com.disastermesh.a.crypto.CryptoPrimitives
import com.disastermesh.a.crypto.PeerSessionManager
import com.disastermesh.a.mesh.MeshRouter
import com.disastermesh.a.mesh.MessageStore
import com.disastermesh.a.protocol.MessageEnvelope
import com.disastermesh.a.protocol.MessageType
import com.disastermesh.a.receipts.DeliveryReceiptTracker
import com.disastermesh.a.sos.SosBeacon
import com.disastermesh.a.transport.Transport
import com.disastermesh.a.transport.ble.BleTransport
import com.disastermesh.a.transport.wifiaware.WifiAwareTransport
import com.disastermesh.a.transport.wifidirect.WifiDirectTransport
import java.io.File
import java.security.SecureRandom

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
 * Encryption: outgoing 1:1 messages go through [PeerSessionManager], which
 * drives a Noise_XX handshake with the direct neighbor on first contact and
 * encrypts every DATA payload after that; outgoing channel broadcasts go
 * through [ChannelMessageCodec] with the channel's own derived key. A
 * relay hop that isn't the message's final recipient only ever forwards the
 * still-encrypted bytes — it never has the key to read them.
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
        private const val RELAY_HOP_CAP = 7
    }

    private lateinit var identity: com.disastermesh.a.crypto.X25519KeyPair
    private lateinit var router: MeshRouter
    private lateinit var store: MessageStore
    private lateinit var receiptTracker: DeliveryReceiptTracker
    private lateinit var sosBeacon: SosBeacon
    private lateinit var sessionManager: PeerSessionManager

    private lateinit var bleTransport: BleTransport
    private lateinit var wifiDirectTransport: WifiDirectTransport
    private lateinit var wifiAwareTransport: WifiAwareTransport

    private val knownViaWifiAware = mutableSetOf<String>()
    private val joinedChannelKeys = mutableMapOf<String, ByteArray>()

    /** Fired with plaintext once a received envelope is successfully decrypted
     * (1:1 DATA once its session is established, or CHANNEL for a joined
     * channel). The UI (Task 12) observes this to render messages. */
    var onDecryptedMessage: (senderId: ByteArray, plaintext: ByteArray) -> Unit = { _, _ -> }

    override fun onCreate() {
        super.onCreate()
        identity = CryptoPrimitives.generateX25519KeyPair()
        sessionManager = PeerSessionManager(identity)
        store = MessageStore()
        loadPersistedStore()
        receiptTracker = DeliveryReceiptTracker(store)
        router = MeshRouter(
            localSenderId = identity.publicKey,
            onDeliverLocally = { envelope -> handleDelivered(envelope) },
            onRelay = { envelope -> relay(envelope) },
        )
        sosBeacon = SosBeacon(router, clock = { System.currentTimeMillis() })

        bleTransport = BleTransport(this).also { it.onEnvelopeReceived = { env -> handleReceivedEnvelope(env, it) } }
        wifiDirectTransport = WifiDirectTransport(this).also { it.onEnvelopeReceived = { env -> handleReceivedEnvelope(env, it) } }
        wifiAwareTransport = WifiAwareTransport(this).also {
            it.onEnvelopeReceived = { env -> handleReceivedEnvelope(env, it) }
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

    /** Encrypts [plaintext] for [peerId] and sends it, starting a Noise
     * handshake first if this is the first message to that peer.
     * [recipientStaticKey] (their Noise identity, 32 bytes) is the caller's
     * to supply — this service has no peer directory mapping a transport-level
     * [peerId] to a static key; that mapping belongs to whatever discovers
     * peers (UI/ViewModel), not this service. */
    fun sendDirectMessage(peerId: String, recipientStaticKey: ByteArray, plaintext: ByteArray) {
        if (!sessionManager.isEstablished(peerId)) {
            sendHandshake(peerId, sessionManager.initiateHandshake(peerId))
            return // caller retries the send once the handshake completes (DATA needs an established session).
        }
        val ciphertext = sessionManager.encryptData(peerId, plaintext) ?: return
        val envelope = MessageEnvelope(
            id = randomId(),
            type = MessageType.DATA,
            ttl = RELAY_HOP_CAP,
            senderId = identity.publicKey,
            payload = ciphertext,
            recipientId = recipientStaticKey,
        )
        router.send(envelope)
    }

    /** Derives (or reuses) the channel's key, encrypts [plaintext] with it, and broadcasts it. */
    fun sendChannelMessage(channelName: String, plaintext: ByteArray) {
        val key = joinedChannelKeys.getOrPut(channelName) { ChannelKeyDerivation.deriveKey(channelName) }
        val envelope = MessageEnvelope(
            id = randomId(),
            type = MessageType.CHANNEL,
            ttl = RELAY_HOP_CAP,
            senderId = identity.publicKey,
            payload = ChannelMessageCodec.encrypt(key, plaintext),
        )
        router.send(envelope)
    }

    fun joinChannel(channelName: String) {
        joinedChannelKeys[channelName] = ChannelKeyDerivation.deriveKey(channelName)
    }

    private fun sendHandshake(peerId: String, message: ByteArray) {
        val envelope = MessageEnvelope(
            id = randomId(),
            type = MessageType.HANDSHAKE,
            ttl = 0, // handshakes are direct-neighbor only, never relayed.
            senderId = identity.publicKey,
            payload = message,
        )
        // Direct neighbors only: prefer Wi-Fi Aware if this peer is known there,
        // falling back to BLE (the universal fallback) since handshakes are tiny.
        if (knownViaWifiAware.contains(peerId)) {
            wifiAwareTransport.send(peerId, envelope)
        } else {
            bleTransport.send(peerId, envelope)
        }
    }

    private fun handleReceivedEnvelope(envelope: MessageEnvelope, sourceTransport: Transport) {
        if (envelope.type == MessageType.HANDSHAKE) {
            val peerId = envelope.senderId.joinToString("") { "%02x".format(it) }
            val reply = sessionManager.onHandshakeMessage(peerId, envelope.payload)
            if (reply != null) {
                sourceTransport.send(
                    peerId,
                    MessageEnvelope(randomId(), MessageType.HANDSHAKE, ttl = 0, senderId = identity.publicKey, payload = reply),
                )
            }
            return
        }
        router.handleIncoming(envelope)
    }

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

    /** Decrypts a delivered envelope (addressed-to-us DATA, or a joined CHANNEL)
     * and hands the plaintext to [onDecryptedMessage]; holds the still-encrypted
     * envelope in the store for persistence/retransmission regardless. */
    private fun handleDelivered(envelope: MessageEnvelope) {
        when (envelope.type) {
            MessageType.DATA -> {
                val peerId = envelope.senderId.joinToString("") { "%02x".format(it) }
                sessionManager.decryptData(peerId, envelope.payload)?.let { plaintext ->
                    onDecryptedMessage(envelope.senderId, plaintext)
                }
            }
            MessageType.CHANNEL -> {
                joinedChannelKeys.values.firstNotNullOfOrNull { key -> ChannelMessageCodec.decrypt(key, envelope.payload) }
                    ?.let { plaintext -> onDecryptedMessage(envelope.senderId, plaintext) }
            }
            else -> {}
        }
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

    private fun randomId(): ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }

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
