# App A — Phone-Only BLE + Wi-Fi Direct Mesh Messenger Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build an Android app that lets two or more phones exchange end-to-end encrypted text (1:1, broadcast channels, SOS beacons) over BLE, Wi-Fi Direct, and Wi-Fi Aware, with an optional ultrasonic discovery handshake for first contact, with no internet, no accounts, and no central server, with low CPU/RAM/battery footprint suitable for a multi-day outage.

**Architecture:** A transport-agnostic mesh router sits between three radio transports (BLE GATT dual-role, Wi-Fi Direct, Wi-Fi Aware/NAN) and a Noise-Protocol crypto layer, plus an ultrasonic audio transport used only for a short discovery beacon. The router deduplicates, decrements TTL, and relays messages; a bounded on-device store holds undelivered messages for store-and-forward; a foreground service drives duty-cycled scanning so the app survives for days on battery. Transport preference for discovery/small messages is Wi-Fi Aware first (lowest power), falling back to Wi-Fi Direct for large payloads, with BLE always active as the universal fallback. Compose UI sits on top, driven by the router's message/peer state.

**Tech Stack:** Kotlin, Android Jetpack Compose, Android BLE (`BluetoothGatt`/`BluetoothLeAdvertiser`) and Wi-Fi Direct (`WifiP2pManager`) APIs, BouncyCastle (`org.bouncycastle`) for X25519/ChaCha20-Poly1305/SHA-256 primitives, Room or a hand-rolled bounded store for persistence, JUnit + Robolectric/instrumented tests.

**Spec:** `docs/superpowers/specs/2026-12-09-disaster-mesh-apps-design.md` (App A section + shared/global sections) — this plan argues from that spec; implementers read both.

## Global Constraints

- License: Unlicense or MIT (public-domain-style) for the whole app.
- No phone numbers, no accounts, no central server anywhere in the app.
- Crypto: Noise Protocol Framework — Noise XX pattern for live 1:1 sessions
  (mutual auth + forward secrecy), Noise X pattern for one-way
  store-and-forward messages.
- Crypto primitives: X25519 (ECDH), ChaCha20-Poly1305 (AEAD), SHA-256
  (hashing/HKDF) — no RSA or heavier primitives.
- Relay hop cap (TTL): 7 hops starting point.
- Channel messages: symmetric key derived from the channel name/passphrase
  (no central membership directory exists to manage it any other way).
- Resource efficiency (hard requirement, not polish): duty-cycled BLE/Wi-Fi
  scanning (never continuous), bounded message store with pruning of
  oldest/delivered messages, event-driven service (no polling loops),
  lightweight crypto primitives only.
- Platform: native Kotlin, Android only for this app (no iOS).
- Transports: BLE is the universal always-available fallback. Wi-Fi Aware
  (NAN) is preferred for peer discovery and small messages (lower power
  than Wi-Fi Direct's group-formation handshake); Wi-Fi Direct is used only
  when a payload is large enough that its higher throughput matters.
  Ultrasonic audio is used only as a short, zero-permission discovery
  handshake (device identity + public key fingerprint) when BLE/Wi-Fi
  haven't yet found a peer — never as a message-carrying channel, since its
  throughput (10-100 bps) is far too low for that.
- Every app build must pass a battery-drain and memory-profile check
  before being called done, not just a functional test (Task 12, Step 5).

## Review Focus

- A relayed message echoing endlessly between two or more peers because
  TTL/dedupe doesn't actually stop a seen message from being re-broadcast
  — pinned in Task 4 (`MeshRouter` dedupe test).
- A peer joins a channel (or comes back in range) *after* a channel
  message was sent while they were offline/out of range — store-and-forward
  must still deliver it later, not just to peers present at send time —
  pinned in Task 5 (`MessageStore` delayed-delivery test).
- The SOS beacon repeating forever and draining the battery/flooding the
  mesh if nobody ever acknowledges it — pinned in Task 9 (backoff/cap test).
- A message payload larger than a single BLE write (BLE ATT MTU is commonly
  20-512 bytes, far smaller than Wi-Fi Direct's payload limits) arriving
  truncated or dropped instead of being fragmented and reassembled — pinned
  in Task 6 (`BleTransport` fragmentation test).
- The Android OS killing the foreground service/process during a long
  outage and the app losing its message store and peer/session state on
  restart instead of resuming — pinned in Task 11 (service-restart
  persistence test).

---

## File Structure

```
app/src/main/java/com/disastermesh/a/
  crypto/
    CryptoPrimitives.kt        # X25519, ChaCha20-Poly1305, SHA-256/HKDF wrappers
    NoiseHandshake.kt          # Noise XX and Noise X handshake state machines
  protocol/
    MessageType.kt             # enum: DATA, ACK, SOS, CHANNEL
    MessageEnvelope.kt         # binary wire format, encode/decode
  mesh/
    MeshRouter.kt              # dedupe, TTL decrement, relay decision
    MessageStore.kt            # bounded store-and-forward queue, pruning
  transport/
    Transport.kt               # common interface all transports implement
    ble/BleTransport.kt        # GATT central+peripheral, duty-cycled scan, fragmentation
    wifidirect/WifiDirectTransport.kt
    wifiaware/WifiAwareTransport.kt   # NAN discovery + small-message path, preferred over Direct
    ultrasonic/UltrasonicHandshakeTransport.kt  # discovery-only chirp, never carries messages
  channel/
    ChannelKeyDerivation.kt    # passphrase -> symmetric key (HKDF)
  sos/
    SosBeacon.kt                # location capture + capped/backoff rebroadcast
  receipts/
    DeliveryReceiptTracker.kt  # ack message routing + sender-side status
  service/
    MeshForegroundService.kt   # wires transports+router+store, duty cycling, restart persistence
  ui/
    PeerListScreen.kt
    ChatScreen.kt
    ChannelScreen.kt
    SosButton.kt
    MessageStatusBadge.kt
```

---

### Task 1: Project scaffold and crypto primitives wrapper

**Files:**
- Create: `app/build.gradle.kts` (Kotlin, Compose, BouncyCastle dependency)
- Create: `app/src/main/java/com/disastermesh/a/crypto/CryptoPrimitives.kt`
- Test: `app/src/test/java/com/disastermesh/a/crypto/CryptoPrimitivesTest.kt`

**Interfaces:**
- Produces:
  - `CryptoPrimitives.generateX25519KeyPair(): X25519KeyPair` (data class with `publicKey: ByteArray`, `privateKey: ByteArray`)
  - `CryptoPrimitives.x25519(privateKey: ByteArray, publicKey: ByteArray): ByteArray` (shared secret)
  - `CryptoPrimitives.chaCha20Poly1305Encrypt(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray`
  - `CryptoPrimitives.chaCha20Poly1305Decrypt(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray` (throws on auth failure)
  - `CryptoPrimitives.hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, outputLen: Int): ByteArray`

- [ ] **Step 1: Write failing tests using the official X25519 and ChaCha20-Poly1305 RFC 7748 / RFC 8439 test vectors**

```kotlin
@Test fun `x25519 matches RFC 7748 test vector`() {
    val priv = hex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac")
    val pub = hex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4")
    val expected = hex("c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552")
    assertThat(CryptoPrimitives.x25519(priv, pub)).isEqualTo(expected)
}

@Test fun `chacha20poly1305 round trip decrypts to original plaintext`() {
    val key = ByteArray(32) { it.toByte() }
    val nonce = ByteArray(12) { 0 }
    val aad = "header".toByteArray()
    val plaintext = "hello mesh".toByteArray()
    val ct = CryptoPrimitives.chaCha20Poly1305Encrypt(key, nonce, plaintext, aad)
    assertThat(CryptoPrimitives.chaCha20Poly1305Decrypt(key, nonce, ct, aad)).isEqualTo(plaintext)
}

@Test fun `chacha20poly1305 decrypt throws on tampered ciphertext`() {
    val key = ByteArray(32) { it.toByte() }
    val nonce = ByteArray(12) { 0 }
    val ct = CryptoPrimitives.chaCha20Poly1305Encrypt(key, nonce, "hi".toByteArray(), ByteArray(0))
    ct[0] = ct[0].inc()
    assertThrows(AEADBadTagException::class.java) {
        CryptoPrimitives.chaCha20Poly1305Decrypt(key, nonce, ct, ByteArray(0))
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "*.CryptoPrimitivesTest"`
Expected: FAIL — `CryptoPrimitives` unresolved reference.

- [ ] **Step 3: Implement `CryptoPrimitives` using BouncyCastle (`org.bouncycastle:bcprov-jdk18on`)**

Use BouncyCastle's `X25519Agreement`/`X25519PrivateKeyParameters` for ECDH, `ChaCha20Poly1305` cipher class for AEAD, and `HKDFBytesGenerator` for HKDF.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "*.CryptoPrimitivesTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/build.gradle.kts app/src/main/java/com/disastermesh/a/crypto/CryptoPrimitives.kt app/src/test/java/com/disastermesh/a/crypto/CryptoPrimitivesTest.kt
git commit -m "feat: add crypto primitives wrapper (X25519, ChaCha20-Poly1305, HKDF)"
```

---

### Task 2: Noise handshake state machines (XX and X patterns)

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/crypto/NoiseHandshake.kt`
- Test: `app/src/test/java/com/disastermesh/a/crypto/NoiseHandshakeTest.kt`

**Interfaces:**
- Consumes: `CryptoPrimitives` (Task 1) functions.
- Produces:
  - `class NoiseXXSession(localStatic: X25519KeyPair)` with:
    - `fun writeMessage1(): ByteArray`
    - `fun readMessage1(msg: ByteArray)`
    - `fun writeMessage2(): ByteArray`
    - `fun readMessage2(msg: ByteArray)`
    - `fun writeMessage3(): ByteArray`
    - `fun readMessage3(msg: ByteArray)`
    - `fun split(): Pair<ByteArray, ByteArray>` (send key, receive key, post-handshake)
    - `fun remoteStaticKey(): ByteArray` (available once handshake completes, for authentication)
  - `class NoiseXSession(localStatic: X25519KeyPair, remoteStatic: ByteArray)` with:
    - `fun writeMessage(payload: ByteArray): ByteArray` (one-shot encrypted envelope)
    - `fun readMessage(msg: ByteArray): ByteArray` (static factory `NoiseXSession.readMessage(localStatic, msg): ByteArray`)

- [ ] **Step 1: Write failing test proving two `NoiseXXSession` instances (initiator/responder) complete a handshake and derive matching split keys**

```kotlin
@Test fun `NoiseXX handshake between initiator and responder derives matching keys`() {
    val initiator = NoiseXXSession(CryptoPrimitives.generateX25519KeyPair())
    val responder = NoiseXXSession(CryptoPrimitives.generateX25519KeyPair())

    responder.readMessage1(initiator.writeMessage1())
    initiator.readMessage2(responder.writeMessage2())
    responder.readMessage3(initiator.writeMessage3())

    val (initSend, initRecv) = initiator.split()
    val (respSend, respRecv) = responder.split()
    assertThat(initSend).isEqualTo(respRecv)
    assertThat(initRecv).isEqualTo(respSend)
}

@Test fun `NoiseX one-shot message decrypts with recipient static key`() {
    val recipientStatic = CryptoPrimitives.generateX25519KeyPair()
    val sender = NoiseXSession(CryptoPrimitives.generateX25519KeyPair(), recipientStatic.publicKey)
    val envelope = sender.writeMessage("store and forward".toByteArray())
    val plaintext = NoiseXSession.readMessage(recipientStatic, envelope)
    assertThat(plaintext).isEqualTo("store and forward".toByteArray())
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "*.NoiseHandshakeTest"`
Expected: FAIL — classes unresolved.

- [ ] **Step 3: Implement `NoiseXXSession` and `NoiseXSession` following the Noise Protocol Framework spec (noiseprotocol.org, revision 34) `Noise_XX_25519_ChaChaPoly_SHA256` and `Noise_X_25519_ChaChaPoly_SHA256` patterns**

Each message mixes keys via HKDF (Task 1) and encrypts with ChaCha20-Poly1305 using the running handshake hash as AAD, per the spec's symmetric-state rules. This is the one algorithm in this plan not determined by signatures/tests alone — implement exactly the Noise spec's `MixKey`/`MixHash`/`EncryptAndHash` steps for these two patterns.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "*.NoiseHandshakeTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/crypto/NoiseHandshake.kt app/src/test/java/com/disastermesh/a/crypto/NoiseHandshakeTest.kt
git commit -m "feat: implement Noise XX and Noise X handshake state machines"
```

---

### Task 3: Message envelope / wire protocol

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/protocol/MessageType.kt`
- Create: `app/src/main/java/com/disastermesh/a/protocol/MessageEnvelope.kt`
- Test: `app/src/test/java/com/disastermesh/a/protocol/MessageEnvelopeTest.kt`

**Interfaces:**
- Produces:
  - `enum class MessageType { DATA, ACK, SOS, CHANNEL }`
  - `data class MessageEnvelope(val id: ByteArray /* 16 bytes, random */, val type: MessageType, val ttl: Int, val senderId: ByteArray /* 32-byte pubkey */, val payload: ByteArray /* already Noise-encrypted */)`
  - `MessageEnvelope.encode(): ByteArray`
  - `MessageEnvelope.decode(bytes: ByteArray): MessageEnvelope` (throws `MalformedEnvelopeException` on bad input)

- [ ] **Step 1: Write failing tests for round-trip encode/decode and malformed-input rejection**

```kotlin
@Test fun `envelope encode then decode returns an equal envelope`() {
    val original = MessageEnvelope(randomId(), MessageType.DATA, ttl = 7, senderId = randomKey(), payload = "ct".toByteArray())
    assertThat(MessageEnvelope.decode(original.encode())).isEqualTo(original)
}

@Test fun `decode throws MalformedEnvelopeException on truncated bytes`() {
    assertThrows(MalformedEnvelopeException::class.java) {
        MessageEnvelope.decode(byteArrayOf(1, 2, 3))
    }
}

@Test fun `decode throws MalformedEnvelopeException on unknown message type byte`() {
    val original = MessageEnvelope(randomId(), MessageType.DATA, 7, randomKey(), "x".toByteArray())
    val corrupted = original.encode().also { it[16] = 99 /* type byte offset */ }
    assertThrows(MalformedEnvelopeException::class.java) { MessageEnvelope.decode(corrupted) }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "*.MessageEnvelopeTest"`
Expected: FAIL

- [ ] **Step 3: Implement fixed-layout binary format**: `id(16) | type(1) | ttl(1) | senderId(32) | payloadLen(2, big-endian) | payload(variable)`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "*.MessageEnvelopeTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/protocol/ app/src/test/java/com/disastermesh/a/protocol/
git commit -m "feat: add message envelope wire format"
```

---

### Task 4: Mesh router — dedupe, TTL, relay decision

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/mesh/MeshRouter.kt`
- Test: `app/src/test/java/com/disastermesh/a/mesh/MeshRouterTest.kt`

**Interfaces:**
- Consumes: `MessageEnvelope` (Task 3).
- Produces:
  - `class MeshRouter(private val localSenderId: ByteArray, private val onDeliverLocally: (MessageEnvelope) -> Unit, private val onRelay: (MessageEnvelope) -> Unit)`
  - `fun handleIncoming(envelope: MessageEnvelope)` — delivers locally if addressed to/relevant to this node, relays a decremented-TTL copy via `onRelay` if `ttl > 0` and not already seen, drops silently if `ttl == 0` or already seen.
  - `fun send(envelope: MessageEnvelope)` — records as seen, calls `onRelay`.

- [ ] **Step 1: Write failing tests for the dedupe/TTL/relay-loop behavior named in Review Focus**

```kotlin
@Test fun `relaying the same envelope twice only triggers onRelay once`() {
    val relayed = mutableListOf<MessageEnvelope>()
    val router = MeshRouter(localSenderId = randomKey(), onDeliverLocally = {}, onRelay = { relayed.add(it) })
    val envelope = MessageEnvelope(randomId(), MessageType.DATA, ttl = 3, senderId = randomKey(), payload = "x".toByteArray())

    router.handleIncoming(envelope)
    router.handleIncoming(envelope) // same id, simulating an echo from another peer

    assertThat(relayed).hasSize(1)
}

@Test fun `envelope with ttl zero is not relayed`() {
    val relayed = mutableListOf<MessageEnvelope>()
    val router = MeshRouter(randomKey(), onDeliverLocally = {}, onRelay = { relayed.add(it) })
    router.handleIncoming(MessageEnvelope(randomId(), MessageType.DATA, ttl = 0, senderId = randomKey(), payload = "x".toByteArray()))
    assertThat(relayed).isEmpty()
}

@Test fun `relayed envelope has ttl decremented by one`() {
    val relayed = mutableListOf<MessageEnvelope>()
    val router = MeshRouter(randomKey(), onDeliverLocally = {}, onRelay = { relayed.add(it) })
    router.handleIncoming(MessageEnvelope(randomId(), MessageType.DATA, ttl = 3, senderId = randomKey(), payload = "x".toByteArray()))
    assertThat(relayed.single().ttl).isEqualTo(2)
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "*.MeshRouterTest"`
Expected: FAIL

- [ ] **Step 3: Implement `MeshRouter`** using an in-memory `LinkedHashSet<String>` (hex-encoded envelope id) capped at e.g. 10,000 entries with oldest-eviction, to bound memory per the resource-efficiency constraint.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "*.MeshRouterTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/mesh/MeshRouter.kt app/src/test/java/com/disastermesh/a/mesh/MeshRouterTest.kt
git commit -m "feat: add mesh router with dedupe and TTL-bounded relay"
```

---

### Task 5: Message store — bounded store-and-forward with pruning

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/mesh/MessageStore.kt`
- Test: `app/src/test/java/com/disastermesh/a/mesh/MessageStoreTest.kt`

**Interfaces:**
- Consumes: `MessageEnvelope` (Task 3).
- Produces:
  - `class MessageStore(private val maxEntries: Int = 500)`
  - `fun hold(envelope: MessageEnvelope)` — queues an undelivered message.
  - `fun markDelivered(envelopeId: ByteArray)` — removes from the pending queue.
  - `fun pendingFor(peerId: ByteArray): List<MessageEnvelope>` — messages still awaiting delivery to a given peer (for this app, "pending" means "not yet marked delivered"; peer-targeting left to the `senderId`/future-recipient field already on the envelope).
  - `fun pruneOldest()` — called internally once `size > maxEntries`, drops the oldest held (not yet delivered) entries first before dropping anything already delivered.

- [ ] **Step 1: Write failing tests, including the Review Focus case of delayed delivery after a peer returns**

```kotlin
@Test fun `message held before peer is seen is still pending when peer appears later`() {
    val store = MessageStore()
    val peerId = randomKey()
    val envelope = MessageEnvelope(randomId(), MessageType.CHANNEL, 7, randomKey(), "x".toByteArray())
    store.hold(envelope)
    // Simulate time passing / peer appearing later: message is still retrievable.
    assertThat(store.pendingFor(peerId)).contains(envelope)
}

@Test fun `markDelivered removes the message from pending`() {
    val store = MessageStore()
    val envelope = MessageEnvelope(randomId(), MessageType.DATA, 7, randomKey(), "x".toByteArray())
    store.hold(envelope)
    store.markDelivered(envelope.id)
    assertThat(store.pendingFor(randomKey())).doesNotContain(envelope)
}

@Test fun `store never exceeds maxEntries, dropping oldest pending first`() {
    val store = MessageStore(maxEntries = 3)
    val envelopes = (1..5).map { MessageEnvelope(randomId(), MessageType.DATA, 7, randomKey(), "x".toByteArray()) }
    envelopes.forEach { store.hold(it) }
    assertThat(store.pendingFor(randomKey())).hasSize(3)
    assertThat(store.pendingFor(randomKey())).containsExactlyElementsOf(envelopes.takeLast(3))
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "*.MessageStoreTest"`
Expected: FAIL

- [ ] **Step 3: Implement `MessageStore`** with an ordered map keyed by hex envelope id, calling `pruneOldest()` from `hold()` whenever size exceeds `maxEntries`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "*.MessageStoreTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/mesh/MessageStore.kt app/src/test/java/com/disastermesh/a/mesh/MessageStoreTest.kt
git commit -m "feat: add bounded store-and-forward message store"
```

---

### Task 6: BLE transport — GATT dual-role, duty-cycled scan, fragmentation

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/transport/Transport.kt`
- Create: `app/src/main/java/com/disastermesh/a/transport/ble/BleTransport.kt`
- Test: `app/src/androidTest/java/com/disastermesh/a/transport/ble/BleTransportFragmentationTest.kt`
- Test: `app/src/test/java/com/disastermesh/a/transport/ble/BleFragmentationCodecTest.kt`

**Interfaces:**
- Consumes: `MessageEnvelope.encode()/decode()` (Task 3).
- Produces:
  - `interface Transport { fun start(); fun stop(); fun send(peerId: String, envelope: MessageEnvelope); fun onEnvelopeReceived: (MessageEnvelope) -> Unit; fun onPeerDiscovered: (peerId: String) -> Unit }`
  - `class BleFragmentationCodec` with pure, unit-testable logic separated from the Android BLE APIs:
    - `fun fragment(envelope: MessageEnvelope, mtu: Int): List<ByteArray>` (each fragment ≤ `mtu`, carries a 1-byte fragment index + 1-byte total-count header)
    - `fun reassemble(fragments: List<ByteArray>): MessageEnvelope` (throws `IncompleteFragmentsException` if any index missing)
  - `class BleTransport(context: Context) : Transport` — wires `BleFragmentationCodec` to `BluetoothGatt`/`BluetoothLeAdvertiser`/`BluetoothLeScanner`, using duty-cycled scanning (e.g. `ScanSettings.SCAN_MODE_LOW_POWER`, on a scan/rest interval, never `SCAN_MODE_LOW_LATENCY` continuously) per the resource-efficiency constraint.

- [ ] **Step 1: Write failing unit tests for `BleFragmentationCodec` (fast, no device needed) covering the Review Focus case of a payload larger than MTU**

```kotlin
@Test fun `envelope larger than mtu is split into multiple fragments and reassembles exactly`() {
    val big = MessageEnvelope(randomId(), MessageType.DATA, 7, randomKey(), ByteArray(1000) { it.toByte() })
    val fragments = BleFragmentationCodec.fragment(big, mtu = 20)
    assertThat(fragments.size).isGreaterThan(1)
    assertThat(BleFragmentationCodec.reassemble(fragments)).isEqualTo(big)
}

@Test fun `reassemble throws IncompleteFragmentsException when a fragment is missing`() {
    val envelope = MessageEnvelope(randomId(), MessageType.DATA, 7, randomKey(), ByteArray(100))
    val fragments = BleFragmentationCodec.fragment(envelope, mtu = 20)
    assertThrows(IncompleteFragmentsException::class.java) {
        BleFragmentationCodec.reassemble(fragments.dropLast(1))
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "*.BleFragmentationCodecTest"`
Expected: FAIL

- [ ] **Step 3: Implement `BleFragmentationCodec`** with the 2-byte fragment header described above.

- [ ] **Step 4: Run unit tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "*.BleFragmentationCodecTest"`
Expected: PASS

- [ ] **Step 5: Implement `BleTransport`** wiring GATT central (scan + connect + write characteristic) and peripheral (advertise + GATT server + characteristic notify) roles simultaneously, using `BleFragmentationCodec` for any payload over the negotiated MTU, and duty-cycled scan windows (on `AlarmManager`/coroutine-delay driven cycle, not a continuous scan).

- [ ] **Step 6: Write an instrumented two-device test verifying an envelope sent from one `BleTransport` is received intact on another**

```kotlin
@Test fun `envelope sent from one device transport is received intact on the other`() {
    // Requires two physical/emulated BLE-capable devices or a BLE test double;
    // asserts receivedEnvelope == sentEnvelope via onEnvelopeReceived callback.
}
```

Run: `./gradlew connectedDebugAndroidTest --tests "*.BleTransportFragmentationTest"`
Expected: PASS (requires BLE-capable test devices)

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/transport/ app/src/test/java/com/disastermesh/a/transport/ble/ app/src/androidTest/java/com/disastermesh/a/transport/ble/
git commit -m "feat: add BLE dual-role transport with duty-cycled scan and fragmentation"
```

---

### Task 7: Wi-Fi Direct transport — secondary, higher-throughput

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/transport/wifidirect/WifiDirectTransport.kt`
- Test: `app/src/androidTest/java/com/disastermesh/a/transport/wifidirect/WifiDirectTransportTest.kt`

**Interfaces:**
- Consumes: `Transport` interface (Task 6), `MessageEnvelope.encode()/decode()` (Task 3).
- Produces:
  - `class WifiDirectTransport(context: Context) : Transport` — uses `WifiP2pManager` for peer discovery/group formation and a `Socket`/`ServerSocket` pair over the resulting group for sending full (unfragmented, since Wi-Fi Direct's payload limit is far above BLE's) envelope bytes.

- [ ] **Step 1: Write a failing instrumented test that two devices discover each other via Wi-Fi Direct and exchange an envelope**

```kotlin
@Test fun `envelope sent over wifi direct socket is received intact`() {
    // Two devices form a Wi-Fi Direct group, one sends an encoded MessageEnvelope
    // over the socket, the other's onEnvelopeReceived callback fires with an
    // equal envelope.
}
```

Run: `./gradlew connectedDebugAndroidTest --tests "*.WifiDirectTransportTest"`
Expected: FAIL — `WifiDirectTransport` unresolved.

- [ ] **Step 2: Implement `WifiDirectTransport`** using `WifiP2pManager.discoverPeers`/`connect` for group formation and a length-prefixed socket stream (4-byte big-endian length + envelope bytes) for sending.

- [ ] **Step 3: Run instrumented test to verify it passes**

Run: `./gradlew connectedDebugAndroidTest --tests "*.WifiDirectTransportTest"`
Expected: PASS (requires two Wi-Fi Direct-capable test devices)

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/transport/wifidirect/ app/src/androidTest/java/com/disastermesh/a/transport/wifidirect/
git commit -m "feat: add Wi-Fi Direct secondary transport"
```

---

### Task 8: Channel key derivation and channel messaging

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/channel/ChannelKeyDerivation.kt`
- Test: `app/src/test/java/com/disastermesh/a/channel/ChannelKeyDerivationTest.kt`

**Interfaces:**
- Consumes: `CryptoPrimitives.hkdfSha256` (Task 1).
- Produces:
  - `fun ChannelKeyDerivation.deriveKey(channelName: String): ByteArray` (32-byte symmetric key, deterministic given the same name).

- [ ] **Step 1: Write failing test for the Review Focus case: two devices deriving the same channel key independently**

```kotlin
@Test fun `deriving a channel key twice from the same name produces the same key`() {
    assertThat(ChannelKeyDerivation.deriveKey("flood-relief-zone-4"))
        .isEqualTo(ChannelKeyDerivation.deriveKey("flood-relief-zone-4"))
}

@Test fun `different channel names produce different keys`() {
    assertThat(ChannelKeyDerivation.deriveKey("zone-4"))
        .isNotEqualTo(ChannelKeyDerivation.deriveKey("zone-5"))
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "*.ChannelKeyDerivationTest"`
Expected: FAIL

- [ ] **Step 3: Implement `deriveKey`** as `hkdfSha256(ikm = channelName.toByteArray(UTF_8), salt = "disastermesh-channel-v1".toByteArray(), info = ByteArray(0), outputLen = 32)`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "*.ChannelKeyDerivationTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/channel/ app/src/test/java/com/disastermesh/a/channel/
git commit -m "feat: add deterministic channel key derivation"
```

---

### Task 9: SOS beacon — capped/backoff repeating broadcast

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/sos/SosBeacon.kt`
- Test: `app/src/test/java/com/disastermesh/a/sos/SosBeaconTest.kt`

**Interfaces:**
- Consumes: `MeshRouter.send` (Task 4), `MessageEnvelope`/`MessageType.SOS` (Task 3).
- Produces:
  - `class SosBeacon(private val router: MeshRouter, private val clock: () -> Long, private val maxRebroadcasts: Int = 20, private val baseIntervalMs: Long = 5_000)`
  - `fun start(location: Pair<Double, Double>?)` — sends the first SOS envelope immediately.
  - `fun onTick()` — called by an external scheduler; rebroadcasts with exponential backoff (`baseIntervalMs * 2^n`) until `maxRebroadcasts` is reached or `acknowledge()` is called.
  - `fun acknowledge()` — stops further rebroadcasts (called when an ACK for this beacon's envelope id is received).

- [ ] **Step 1: Write failing tests for the Review Focus case: the beacon must stop, not repeat forever**

```kotlin
@Test fun `beacon stops rebroadcasting once acknowledge is called`() {
    val sent = mutableListOf<MessageEnvelope>()
    val router = MeshRouter(randomKey(), onDeliverLocally = {}, onRelay = { sent.add(it) })
    val beacon = SosBeacon(router, clock = { 0L })
    beacon.start(location = 1.0 to 2.0)
    beacon.acknowledge()
    repeat(50) { beacon.onTick() }
    assertThat(sent).hasSize(1) // only the initial send; no rebroadcasts after ack
}

@Test fun `beacon stops after maxRebroadcasts even without an ack`() {
    val sent = mutableListOf<MessageEnvelope>()
    val router = MeshRouter(randomKey(), onDeliverLocally = {}, onRelay = { sent.add(it) })
    var now = 0L
    val beacon = SosBeacon(router, clock = { now }, maxRebroadcasts = 3, baseIntervalMs = 1000)
    beacon.start(location = null)
    repeat(100) { now += 100_000; beacon.onTick() }
    assertThat(sent.size).isEqualTo(4) // initial + 3 rebroadcasts, then stops
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "*.SosBeaconTest"`
Expected: FAIL

- [ ] **Step 3: Implement `SosBeacon`** tracking `rebroadcastCount` and `nextDueAt`, computing `nextDueAt` with exponential backoff each tick, and short-circuiting all logic once `acknowledge()` has been called.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "*.SosBeaconTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/sos/ app/src/test/java/com/disastermesh/a/sos/
git commit -m "feat: add SOS beacon with capped exponential-backoff rebroadcast"
```

---

### Task 10: Delivery receipts — ack routing and sender-side status

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/receipts/DeliveryReceiptTracker.kt`
- Test: `app/src/test/java/com/disastermesh/a/receipts/DeliveryReceiptTrackerTest.kt`

**Interfaces:**
- Consumes: `MeshRouter` (Task 4), `MessageEnvelope`/`MessageType.ACK` (Task 3), `MessageStore.markDelivered` (Task 5).
- Produces:
  - `enum class DeliveryStatus { SENT, RELAYED, DELIVERED }`
  - `class DeliveryReceiptTracker(private val store: MessageStore)`
  - `fun onSent(envelopeId: ByteArray)`
  - `fun onAckReceived(ackedEnvelopeId: ByteArray)` — marks the original envelope delivered in `store` and updates status.
  - `fun statusOf(envelopeId: ByteArray): DeliveryStatus`

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun `status is SENT immediately after onSent`() {
    val tracker = DeliveryReceiptTracker(MessageStore())
    val id = randomId()
    tracker.onSent(id)
    assertThat(tracker.statusOf(id)).isEqualTo(DeliveryStatus.SENT)
}

@Test fun `status becomes DELIVERED after matching ack and store marks it delivered`() {
    val store = MessageStore()
    val tracker = DeliveryReceiptTracker(store)
    val envelope = MessageEnvelope(randomId(), MessageType.DATA, 7, randomKey(), "x".toByteArray())
    store.hold(envelope)
    tracker.onSent(envelope.id)
    tracker.onAckReceived(envelope.id)
    assertThat(tracker.statusOf(envelope.id)).isEqualTo(DeliveryStatus.DELIVERED)
    assertThat(store.pendingFor(randomKey())).doesNotContain(envelope)
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "*.DeliveryReceiptTrackerTest"`
Expected: FAIL

- [ ] **Step 3: Implement `DeliveryReceiptTracker`** with an in-memory `Map<String, DeliveryStatus>` keyed by hex envelope id, bounded/pruned the same way as `MessageStore` (resource-efficiency constraint) — cap at e.g. 1,000 entries, drop oldest `DELIVERED` entries first.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "*.DeliveryReceiptTrackerTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/receipts/ app/src/test/java/com/disastermesh/a/receipts/
git commit -m "feat: add delivery receipt tracking"
```

---

### Task 11: Foreground service — wiring, duty cycling, restart persistence

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/service/MeshForegroundService.kt`
- Test: `app/src/androidTest/java/com/disastermesh/a/service/MeshForegroundServiceRestartTest.kt`

**Interfaces:**
- Consumes: `BleTransport`, `WifiDirectTransport` (Tasks 6-7), `MeshRouter` (Task 4), `MessageStore` (Task 5), `SosBeacon` (Task 9), `DeliveryReceiptTracker` (Task 10).
- Produces:
  - `class MeshForegroundService : Service()` — starts both transports, wires their `onEnvelopeReceived` into `MeshRouter.handleIncoming`, persists `MessageStore` contents to disk (e.g. a Room table or a flat encrypted file) on every mutation so a process kill doesn't lose undelivered messages, and reloads that persisted state in `onCreate`.

- [ ] **Step 1: Write a failing instrumented test for the Review Focus case: service restart must not lose pending messages**

```kotlin
@Test fun `pending messages survive a simulated process restart`() {
    // Start the service, hold a message via MessageStore, stop and recreate the
    // service instance (simulating the OS killing and restarting the process),
    // then assert the recreated service's MessageStore still contains it.
}
```

Run: `./gradlew connectedDebugAndroidTest --tests "*.MeshForegroundServiceRestartTest"`
Expected: FAIL — persistence not yet implemented.

- [ ] **Step 2: Implement `MeshForegroundService`**, persisting `MessageStore`'s pending entries (Task 5) to a Room table or equivalent on every `hold()`/`markDelivered()`, reloading on `onCreate()`.

- [ ] **Step 3: Run test to verify it passes**

Run: `./gradlew connectedDebugAndroidTest --tests "*.MeshForegroundServiceRestartTest"`
Expected: PASS

- [ ] **Step 4: Manual battery/memory profiling check (resource-efficiency constraint)**

Run the service for a sustained period (e.g. 2+ hours) on a test device with Android Studio's Profiler/Battery Historian attached; confirm BLE scan is duty-cycled (visible as periodic, not constant, radio activity) and memory stays bounded (no unbounded growth in heap size over time). Record the result in this task's commit message or a short note in `docs/`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/service/ app/src/androidTest/java/com/disastermesh/a/service/
git commit -m "feat: add mesh foreground service with persisted message store"
```

---

### Task 12: UI — peer list, chat, channel, SOS button, message status

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/ui/PeerListScreen.kt`
- Create: `app/src/main/java/com/disastermesh/a/ui/ChatScreen.kt`
- Create: `app/src/main/java/com/disastermesh/a/ui/ChannelScreen.kt`
- Create: `app/src/main/java/com/disastermesh/a/ui/SosButton.kt`
- Create: `app/src/main/java/com/disastermesh/a/ui/MessageStatusBadge.kt`
- Test: `app/src/androidTest/java/com/disastermesh/a/ui/ChatScreenTest.kt`

**Interfaces:**
- Consumes: `MeshForegroundService` (Task 11) state (peers, messages, delivery status via `DeliveryReceiptTracker`), `SosBeacon.start` (Task 9).
- Produces: Compose screens; no further consumers within this plan.

- [ ] **Step 1: Write a failing Compose UI test asserting a sent message shows a status badge that updates from SENT to DELIVERED**

```kotlin
@Test fun `sent message shows SENT badge then updates to DELIVERED after ack`() {
    // Compose test: render ChatScreen with a fake view-model exposing a message
    // with status SENT, assert "Sent" badge is shown; update the fake
    // view-model's status to DELIVERED, assert the badge text changes to
    // "Delivered".
}
```

Run: `./gradlew connectedDebugAndroidTest --tests "*.ChatScreenTest"`
Expected: FAIL — screens unresolved.

- [ ] **Step 2: Implement `PeerListScreen`** showing discovered peers (from both transports) with name/id and signal transport (BLE/Wi-Fi Direct).

- [ ] **Step 3: Implement `ChatScreen`** showing a 1:1 message thread with `MessageStatusBadge` per sent message reflecting `DeliveryReceiptTracker.statusOf`.

- [ ] **Step 4: Implement `ChannelScreen`** with a text field to join/create a channel by name (feeding `ChannelKeyDerivation.deriveKey`) and a broadcast message thread.

- [ ] **Step 5: Implement `SosButton`** — a prominent always-visible control that calls `SosBeacon.start` with the device's last known location if permission is granted, or `null` otherwise.

- [ ] **Step 6: Run UI test to verify it passes**

Run: `./gradlew connectedDebugAndroidTest --tests "*.ChatScreenTest"`
Expected: PASS

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/ui/ app/src/androidTest/java/com/disastermesh/a/ui/
git commit -m "feat: add peer list, chat, channel, SOS, and message status UI"
```

---

### Task 13: Wi-Fi Aware (NAN) transport, preferred over Wi-Fi Direct for discovery/small messages

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/transport/wifiaware/WifiAwareTransport.kt`
- Modify: `app/src/main/java/com/disastermesh/a/service/MeshForegroundService.kt` (transport preference order)
- Test: `app/src/androidTest/java/com/disastermesh/a/transport/wifiaware/WifiAwareTransportTest.kt`
- Test: `app/src/androidTest/java/com/disastermesh/a/service/TransportPreferenceTest.kt`

**Interfaces:**
- Consumes: `Transport` interface (Task 6), `MessageEnvelope.encode()/decode()` (Task 3).
- Produces:
  - `class WifiAwareTransport(context: Context) : Transport` — uses
    `WifiAwareManager`/`WifiAwareSession` for publish/subscribe-based peer
    discovery and small-message exchange, falling back gracefully
    (`isAvailable(): Boolean`) on devices/chipsets without Wi-Fi Aware
    support (per the Technical Requirement note that Aware needs API 26+
    and hardware support, unlike Wi-Fi Direct which is more universal).
  - Modified transport-selection logic in `MeshForegroundService`:
    prefer `WifiAwareTransport` when available for peer discovery and
    payloads under a size threshold (left to the builder, e.g. 2KB);
    use `WifiDirectTransport` (Task 7) only above that threshold or when
    Wi-Fi Aware isn't available on the device.

- [ ] **Step 1: Write a failing instrumented test that two devices discover each other via Wi-Fi Aware and exchange a small envelope**

```kotlin
@Test fun `envelope sent over wifi aware is received intact`() {
    // Two devices open matching publish/subscribe Wi-Fi Aware sessions,
    // one sends an encoded MessageEnvelope over the resulting link, the
    // other's onEnvelopeReceived callback fires with an equal envelope.
}
```

Run: `./gradlew connectedDebugAndroidTest --tests "*.WifiAwareTransportTest"`
Expected: FAIL — `WifiAwareTransport` unresolved.

- [ ] **Step 2: Implement `WifiAwareTransport`** using `WifiAwareManager.attach`, `PublishConfig`/`SubscribeConfig` for discovery, and `WifiAwareSession`'s messaging API for small payloads.

- [ ] **Step 3: Run test to verify it passes**

Run: `./gradlew connectedDebugAndroidTest --tests "*.WifiAwareTransportTest"`
Expected: PASS (requires two Wi-Fi Aware-capable test devices)

- [ ] **Step 4: Write a failing test for the transport-preference rule**

```kotlin
@Test fun `small payload to a peer reachable by both prefers WifiAware over WifiDirect`() {
    // With both transports available and a peer reachable on both, send
    // a small (under-threshold) message and assert WifiAwareTransport's
    // send() was called, WifiDirectTransport's was not.
}

@Test fun `large payload falls back to WifiDirect even when WifiAware is available`() {
    // Same setup, a payload over the size threshold: assert
    // WifiDirectTransport's send() was called instead.
}
```

Run: `./gradlew connectedDebugAndroidTest --tests "*.TransportPreferenceTest"`
Expected: FAIL

- [ ] **Step 5: Implement the preference logic in `MeshForegroundService`.**

- [ ] **Step 6: Run tests to verify they pass**

Run: `./gradlew connectedDebugAndroidTest --tests "*.TransportPreferenceTest"`
Expected: PASS

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/transport/wifiaware/ app/src/main/java/com/disastermesh/a/service/MeshForegroundService.kt app/src/androidTest/java/com/disastermesh/a/transport/wifiaware/ app/src/androidTest/java/com/disastermesh/a/service/TransportPreferenceTest.kt
git commit -m "feat: add Wi-Fi Aware transport, preferred over Wi-Fi Direct for discovery/small messages"
```

---

### Task 14: Ultrasonic discovery handshake (beacon only, never a message channel)

**Files:**
- Create: `app/src/main/java/com/disastermesh/a/transport/ultrasonic/UltrasonicHandshakeCodec.kt`
- Create: `app/src/main/java/com/disastermesh/a/transport/ultrasonic/UltrasonicHandshakeTransport.kt`
- Modify: `app/src/main/java/com/disastermesh/a/ui/PeerListScreen.kt` (show peers found via ultrasonic handshake before their BLE/Wi-Fi link completes)
- Test: `app/src/test/java/com/disastermesh/a/transport/ultrasonic/UltrasonicHandshakeCodecTest.kt`
- Test: `app/src/androidTest/java/com/disastermesh/a/transport/ultrasonic/UltrasonicHandshakeTransportTest.kt`

**Interfaces:**
- Consumes: `CryptoPrimitives` (Task 1) for the public-key fingerprint.
- Produces:
  - `object UltrasonicHandshakeCodec`:
    - `fun encodeBeacon(publicKeyFingerprint: ByteArray /* 8 bytes */): ShortArray` (PCM samples for a near-ultrasonic 18.5-20kHz chirp encoding just the fingerprint, within the 10-100bps budget — not a full envelope).
    - `fun decodeBeacon(samples: ShortArray): ByteArray?` (returns the 8-byte fingerprint if a valid chirp is detected, `null` otherwise).
  - `class UltrasonicHandshakeTransport(context: Context)`:
    - `fun startBeaconing(publicKeyFingerprint: ByteArray)` — periodically
      (duty-cycled, not continuous, per the resource-efficiency
      constraint) plays the encoded chirp via `AudioTrack`.
    - `fun startListening(onFingerprintHeard: (ByteArray) -> Unit)` — uses
      `AudioRecord` to listen for and decode chirps from nearby devices.
    - This transport never implements `Transport` and never carries a
      `MessageEnvelope` — it only ever bootstraps a BLE/Wi-Fi Aware
      connection attempt once a fingerprint is heard, matching the design
      decision that ultrasonic bandwidth (10-100bps) is too low for real
      messages.

- [ ] **Step 1: Write failing unit tests for the codec (pure DSP logic, no audio hardware needed)**

```kotlin
@Test fun `encoding then decoding a fingerprint returns the original bytes`() {
    val fingerprint = ByteArray(8) { it.toByte() }
    val samples = UltrasonicHandshakeCodec.encodeBeacon(fingerprint)
    assertThat(UltrasonicHandshakeCodec.decodeBeacon(samples)).isEqualTo(fingerprint)
}

@Test fun `decoding silence or noise returns null, not a false match`() {
    val silence = ShortArray(4096) { 0 }
    assertThat(UltrasonicHandshakeCodec.decodeBeacon(silence)).isNull()
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "*.UltrasonicHandshakeCodecTest"`
Expected: FAIL

- [ ] **Step 3: Implement `UltrasonicHandshakeCodec`** using a simple FSK (frequency-shift keying) scheme within the 18.5-20kHz band, matching the near-ultrasonic approach cited in the signal-capabilities research (reliable at 2m, often 10m indoors, ~10-100bps) — sufficient for an 8-byte fingerprint over a few seconds.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "*.UltrasonicHandshakeCodecTest"`
Expected: PASS

- [ ] **Step 5: Write a failing instrumented test that a beaconing device's fingerprint is heard by a listening device and triggers a connection attempt**

```kotlin
@Test fun `a heard fingerprint triggers a BLE/WifiAware connection attempt to that peer`() {
    // Device A starts beaconing its fingerprint; Device B starts
    // listening. Assert B's onFingerprintHeard fires with A's exact
    // fingerprint, and that this is wired to attempt a normal
    // BLE/WifiAware handshake with that peer (not a message send).
}
```

Run: `./gradlew connectedDebugAndroidTest --tests "*.UltrasonicHandshakeTransportTest"`
Expected: FAIL

- [ ] **Step 6: Implement `UltrasonicHandshakeTransport`**, duty-cycled (e.g. a short chirp burst every N seconds, not continuous playback/listening) per the resource-efficiency constraint, wired in `MeshForegroundService` to attempt a normal connection once a fingerprint is heard.

- [ ] **Step 7: Run test to verify it passes**

Run: `./gradlew connectedDebugAndroidTest --tests "*.UltrasonicHandshakeTransportTest"`
Expected: PASS

- [ ] **Step 8: Update `PeerListScreen`** to show a peer discovered via ultrasonic handshake as "connecting…" until its BLE/Wi-Fi Aware link completes, per the UI test from Task 12 extended with this case.

- [ ] **Step 9: Commit**

```bash
git add app/src/main/java/com/disastermesh/a/transport/ultrasonic/ app/src/main/java/com/disastermesh/a/ui/PeerListScreen.kt app/src/test/java/com/disastermesh/a/transport/ultrasonic/ app/src/androidTest/java/com/disastermesh/a/transport/ultrasonic/
git commit -m "feat: add ultrasonic discovery handshake (beacon-only, bootstraps BLE/Wi-Fi Aware)"
```
