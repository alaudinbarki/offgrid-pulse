# Technical Requirement Doc — OffGrid Pulse

Status: filled (pre-implementation) — 2026-12-09

## Stack

- Language: Kotlin
- Platform: Android only for this app (native, no cross-platform
  framework) — chosen for direct, reliable access to BLE and Wi-Fi
  Direct/Aware APIs and better background-service/battery behavior than
  a framework's plugin layer would give.
- UI: Jetpack Compose
- Crypto: BouncyCastle (`org.bouncycastle:bcprov-jdk18on`) for X25519,
  ChaCha20-Poly1305, SHA-256/HKDF primitives, with a hand-rolled Noise
  Protocol (`Noise_XX`, `Noise_X`) handshake state machine on top (no
  mainstream maintained Kotlin/JVM Noise library exists, so this is
  implemented directly against the Noise spec, revision 34).
- Persistence: Room (or an equivalent bounded local store) for the
  message store, so pending store-and-forward messages survive a process
  restart.
- Tests: JUnit for pure logic, Robolectric/instrumented (`androidTest`)
  for anything touching real BLE/Wi-Fi Direct APIs or Compose UI.

## Architecture

```
UI (Compose)
   │
Foreground Service ── owns lifecycle of:
   │
   ├── MeshRouter ── dedupe + TTL + relay decision
   │     ├── MessageStore ── bounded, pruned, persisted store-and-forward
   │     ├── SosBeacon ── capped/backoff rebroadcast
   │     └── DeliveryReceiptTracker ── sent/relayed/delivered status
   │
   ├── BleTransport ── GATT dual-role, duty-cycled scan, fragmentation
   └── WifiDirectTransport ── P2P group + socket, higher throughput
         │
   both produce/consume MessageEnvelope (binary wire format)
         │
   payloads are Noise-encrypted before ever reaching a transport
```

Full module-by-module file layout and task breakdown:
[`docs/superpowers/plans/2026-12-09-app-a-ble-wifi-mesh.md`](superpowers/plans/2026-12-09-app-a-ble-wifi-mesh.md).

## Transport selection

BLE is always active as the universal fallback (every Android device
supports it). Wi-Fi Direct/Aware is used opportunistically per-peer when
available, for larger/faster payloads — selection logic is owned by
`MeshForegroundService` wiring both `Transport` implementations into one
`MeshRouter`.

## Encryption

- `Noise_XX_25519_ChaChaPoly_SHA256` for live two-way sessions (mutual
  authentication, forward secrecy).
- `Noise_X_25519_ChaChaPoly_SHA256` for one-way store-and-forward
  messages (sender knows recipient's static key in advance).
- Channel (broadcast) messages: symmetric key derived via
  `HKDF-SHA256(ikm = channel name, salt = "disastermesh-channel-v1")` —
  deterministic from the name, no directory server needed.

## Resource constraints (hard requirements)

- BLE/Wi-Fi scanning: duty-cycled (scan/rest windows), never continuous
  (`ScanSettings.SCAN_MODE_LOW_LATENCY` is explicitly disallowed for
  background scanning).
- Message store: bounded (default cap documented per component, e.g. 500
  entries in `MessageStore`, 10,000 seen-IDs in `MeshRouter`'s dedupe set),
  oldest-first pruning.
- No polling loops — all radio and relay logic is event/callback-driven.
- Crypto: lightweight primitives only (no RSA, no heavy KDFs).
- Every build must pass a battery-drain and memory-profile check
  (Android Studio Profiler / Battery Historian) before being considered
  done.

## Minimum supported Android version

minSdk left to the implementer (plan Task 1), expected around API 26,
since Wi-Fi Aware specifically requires API 26+; Wi-Fi Direct and BLE are
available on older versions, so the exact floor is a build-time decision
documented in `app/build.gradle.kts` once set.

## Testing strategy

- Unit tests (JUnit) for all pure logic: crypto primitives, Noise
  handshakes, wire format encode/decode, mesh router dedupe/TTL,
  message store bounds, channel key derivation, SOS beacon backoff,
  delivery receipt tracking.
- Instrumented tests (`androidTest`) for anything needing real Android
  APIs or two devices: BLE fragmentation/transport, Wi-Fi Direct
  transport, foreground service restart persistence, Compose UI.
- No full network simulation harness planned initially — multi-device
  mesh behavior (3+ hops) is verified manually before each release, since
  it's hard to unit test radio behavior fully.
