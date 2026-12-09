# Disaster-Resilient Offline Mesh Messaging — Three Independent Apps

Date: 2026-12-09
Status: proposed (awaiting approval)

## Intent & why

When cell towers are down (earthquake, hurricane, flood, grid failure), people
need to send text between nearby phones and relay SOS/location without any
internet or carrier infrastructure. Existing projects each solve only part of
this:

- **Bitchat** (Jack Dorsey, open source, github.com/permissionlesstech/bitchat) —
  BLE mesh only, phone-only, no hardware, ~100-300m/hop, Noise Protocol
  encryption, unaudited. Proves the phone-only BLE approach works.
- **Meshtastic** — long range (km+) but needs a separate LoRa radio per
  person; the phone is just a remote for the radio.
- **Briar** — Bluetooth/Wi-Fi/Tor, only syncs between pre-verified contacts,
  short range, reportedly in low-maintenance mode.
- **Bridgefy** — BLE mesh SDK, largest user base, but independent audits
  found real crypto weaknesses (tracking, forgery, impersonation).
- **Serval Mesh** — same idea, dormant since ~2017.

Nothing phone-only combines multiple radios (BLE + Wi-Fi Direct/Aware) under
one encrypted app, and nothing phone-only offers an optional path to much
longer range via cheap hardware. This builds three standalone, open-source,
encrypted apps, each a different transport strategy, as **independent
codebases** (the owner's explicit choice — no shared library between them,
even though they overlap conceptually) so each can be built, evaluated, and
deployed without carrying the others' complexity.

## Goals

- Fully open source (permissive license), free, no accounts, no internet
  dependency for core messaging.
- End-to-end encrypted for every message type (1:1, group/broadcast, SOS).
- Usable by an ordinary person with a phone already in their pocket — no
  technical setup required for the core app.
- **Low CPU/RAM/battery footprint on every supported device**, including
  older/low-end phones. In a disaster, phones won't get recharged for days;
  a scanning/relay service that drains the battery in hours or needs a
  high-end CPU makes the app useless exactly when it's needed. This applies
  to all three apps, not just as an afterthought:
  - BLE/Wi-Fi scanning uses duty-cycled (not continuous) scan windows.
  - Message store is bounded (oldest/delivered messages pruned) so RAM and
    storage don't grow unbounded during a multi-day outage.
  - No continuous foreground polling loops; event-driven radio callbacks only.
  - Crypto operations use lightweight primitives (Noise's X25519/ChaCha20,
    not anything RSA/heavyweight) so low-end CPUs aren't a bottleneck.
  - Each app's build includes a battery-drain and memory-profile check
    (Android Battery Historian / Studio Profiler) before being called done,
    not just a functional test.
- Each app ships as its own independent codebase/repo.

## Non-goals

- Censorship-resistance / deniability hardening against a surveilling state
  — different threat model. Priority here is range and reliability during
  infrastructure failure, not evading monitoring.
- Inventing new cryptography from scratch — reuse the proven Noise Protocol
  Framework patterns (same family Bitchat uses) rather than rolling our own.
- Supporting iOS in Apps A and B (see Constraints) — only App C reaches iOS.

## Anti-goals (failure even if it "works")

- A build that drains the battery so fast it's dead within hours of an outage.
- A mesh that silently drops messages with no feedback to the sender.
- Crypto that's "good enough" marketing but actually broken, the way
  Bridgefy's audited weaknesses turned out to be.
- An app that needs a technical setup step (pairing codes, manual key
  exchange, config files) before a scared, non-technical person can use it.

## Constraints

- Android's BLE / Wi-Fi Direct / Wi-Fi Aware APIs are the only phone-only
  radios usable without extra hardware.
- iOS forbids Wi-Fi Direct and restricts background BLE scanning — this is
  exactly why Bitchat itself is BLE-only on iOS. Apps A and B are therefore
  Android-only; App C (BLE-only) is the one built to also reach iPhones.
- LoRa hardware (App B) requires an external module (e.g. an SX1262-based,
  Meshtastic-compatible board) connected over BLE or USB — it cannot be
  phone-only by nature.

## Approaches considered (for the transport question)

1. **Phone-only, Android, BLE + Wi-Fi Direct/Aware** — zero hardware
   dependency, works the instant towers go down, ceiling is still
   short-range relay (~100-300m/hop).
2. **Phone-only core + optional LoRa hardware bridge** — same floor as #1,
   but if even one person nearby has a ~$20-30 LoRa module, it becomes a
   long-range (km) relay for the whole local mesh. Best real-world range
   without requiring universal hardware ownership.
3. **Cross-platform BLE-only (matches Bitchat's ceiling)** — reaches the
   most people (iPhones included) but, alone, doesn't go beyond what
   Bitchat already does.

Decision: build all three, as separate apps, in this order: **A, then C,
then B** (owner's call — A ships value fastest with the least complexity;
C extends reach to iPhones next; B, the hardware-integration app, is the
most complex and comes last).

## Shared design decisions across all three

- **Crypto**: Noise Protocol Framework — Noise XX for live two-way sessions
  (mutual auth + forward secrecy), Noise X for one-way store-and-forward
  messages. My call: this is the one phone-mesh crypto scheme with real
  deployed history (Bitchat) rather than bespoke crypto.
- **License**: Unlicense or MIT (public-domain-style). My call, to match the
  permissive-license norm in this space (Bitchat, Meshtastic) and maximize
  reuse/trust.
- No phone numbers, no accounts, no central server — ever, in any of the
  three.
- Relay uses a bounded hop count (TTL), same mechanism Bitchat uses (cap
  ~7 hops as a starting point), tuned per app's expected range profile, to
  stop infinite relay loops and bound resource use.
- Resource-efficiency requirements from the Goals section apply identically
  to all three.

---

## App A — Phone-only, Android, BLE + Wi-Fi Direct/Aware (build first)

- **Platform/stack**: Native Kotlin, Android. minSdk chosen for BLE +
  Wi-Fi Direct/Aware feature parity (exact minSdk left to the builder —
  likely API 26+; Wi-Fi Aware specifically needs API 26+ and
  hardware-dependent availability, so Wi-Fi Direct is the more universal
  secondary transport and Aware is used opportunistically where present).
- **Transports**: BLE mesh (GATT, dual peripheral/central role like
  Bitchat) as the universal fallback that always works; Wi-Fi Direct (or
  Wi-Fi Aware/NAN where supported) as a higher-throughput secondary
  transport. Per-peer transport is chosen automatically based on what's
  available and faster — left to the builder exactly how (e.g. BLE for
  discovery/handshake, upgrade to Wi-Fi Direct for larger payloads).
- **Features** (owner's selection):
  - 1:1 chat and group/broadcast channels (CB-radio style — anyone nearby
    on a channel name sees the message).
  - SOS/location beacon: one tap, repeats across the mesh with GPS
    coordinates (if location permission/fix available) until acknowledged.
  - Store-and-forward with delivery receipts: messages held and relayed
    opportunistically; sender gets a receipt once confirmed delivered
    somewhere down the mesh.
- **Data model**: Each message is encrypted/authenticated per Noise
  session for 1:1; broadcast/channel messages use a symmetric key derived
  from the channel name/passphrase (no central membership directory to
  manage any other way). My call — flag if contact-based private channels
  are wanted instead of passphrase-named public ones.
- **UI scope**: nearby-peer list, 1:1 chat, channel list/join-by-name, SOS
  button, per-message status (sent → relayed → delivered).
- **Resource efficiency**: duty-cycled BLE/Wi-Fi scanning (not continuous),
  bounded message store with pruning, event-driven service (no polling
  loops), lightweight Noise primitives (X25519/ChaCha20-Poly1305).
- **Left to the builder**: exact GATT service/characteristic UUIDs,
  Wi-Fi Direct group-formation handling, background-service battery
  optimization exemptions (Android's Doze/App Standby), which Kotlin/JVM
  Noise Protocol library to use (or a minimal hand-rolled implementation of
  just the patterns needed), exact minSdk.

## App C — Cross-platform BLE-only, Android + iOS (build second)

Light design now; full detailed design to be written when this app's turn
comes, following the same process as App A.

- Same crypto (Noise), same message/channel/SOS feature set as App A, same
  resource-efficiency requirements.
- BLE-only (no Wi-Fi Direct/Aware — iOS doesn't support it), so range ceiling
  matches Bitchat's, not App A's.
- Two native codebases (Kotlin for Android, Swift for iOS) sharing a wire
  protocol/message format but not shared code, consistent with "fully
  independent codebases."
- iOS-specific constraint to resolve at design time: background BLE
  scanning limits (iOS throttles/suspends BLE scanning in the background),
  which affects how reliably it relays messages when not in the foreground.

## App B — Phone-only core + optional LoRa hardware bridge (build third)

Light design now; full detailed design to be written when this app's turn
comes.

- Same crypto, same message/channel/SOS feature set, same resource
  constraints, same phone-only floor as App A (BLE + Wi-Fi Direct/Aware).
- Adds: a hardware bridge protocol so the app can talk to an external
  LoRa module (Meshtastic-compatible SX126x-class hardware) over BLE or
  USB, treating it as a long-range relay node in the mesh rather than a
  required component.
- Open question to resolve before building: whether to speak Meshtastic's
  existing protocol to reuse its hardware/firmware ecosystem directly, or
  define a simpler bridge protocol of our own — affects how much existing
  LoRa hardware "just works" versus needing custom firmware.

## What's left to the builder (all three)

- Exact minSdk/target SDK versions.
- Specific Noise Protocol library choice per platform.
- GATT UUIDs, Wi-Fi Direct/Aware API wiring details.
- Test strategy (unit tests for crypto/relay logic; manual multi-device
  range/battery testing, since mesh behavior is hard to unit test fully).
- Repo setup following the standard six-doc structure
  (`docs/01-product-requirement.md` through `06-implementation-plan.md`)
  once each app's own repo is created.
