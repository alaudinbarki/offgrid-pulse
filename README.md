<p align="center">
  <img src="assets/banner.svg" alt="OffGrid Pulse" width="100%">
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: Unlicense" src="https://img.shields.io/badge/license-Unlicense-blue.svg"></a>
  <img alt="Platform: Android" src="https://img.shields.io/badge/platform-Android-3ddc84.svg">
  <img alt="Status: in development" src="https://img.shields.io/badge/status-in%20development-orange.svg">
  <a href="CONTRIBUTING.md"><img alt="PRs welcome" src="https://img.shields.io/badge/PRs-welcome-brightgreen.svg"></a>
</p>

# OffGrid Pulse

**Encrypted phone-to-phone messaging for when the towers are down.**

No internet. No cell signal. No accounts, phone numbers, or central
servers. OffGrid Pulse turns nearby Android phones into a self-forming,
end-to-end encrypted mesh over **Bluetooth LE** and **Wi-Fi Direct/Aware**,
so people can still reach each other during an earthquake, hurricane, flood,
or any outage that takes the network down with it.

This is the first of three sibling, independently-built apps exploring
different offline transport strategies — see [Related apps](#related-apps).

> ⚠️ **Status: in development, unaudited.** This project exists to be read,
> tested, and improved in the open. Do not rely on it for life-safety use
> until it has had independent security review — see [SECURITY.md](SECURITY.md).

---

## Why this exists

When infrastructure fails, existing options each fall short for this
specific situation:

| Project | What it does well | Where it falls short here |
|---|---|---|
| [Bitchat](https://github.com/permissionlesstech/bitchat) | Proves phone-only BLE mesh + Noise encryption works, no hardware needed | BLE only — no secondary transport for range/throughput |
| [Meshtastic](https://meshtastic.org/) | Real long range (km+) | Needs a separate LoRa radio per person |
| [Briar](https://briarproject.org/) | Strong crypto, Tor-capable | Only syncs between pre-verified contacts; reportedly low-maintenance |
| [Bridgefy](https://bridgefy.me/) | Largest user base | Independent audits found real crypto weaknesses |
| Serval Mesh | Same idea, early | Dormant since ~2017 |

OffGrid Pulse starts from what Bitchat proved (phone-only BLE + Noise
Protocol encryption actually works in the field) and adds **Wi-Fi
Direct/Aware as a second transport**, chosen automatically per-peer for
higher throughput when it's available, while BLE remains the universal
fallback that always works.

## How it works

```
 Phone A  ──BLE / Wi-Fi Direct──▶  Phone B  ──BLE / Wi-Fi Direct──▶  Phone C
   │                                  │                                 │
   └─ encrypts with Noise Protocol ───┴─ relays (TTL-bounded, deduped) ─┘
```

- **Transports:** Bluetooth LE (always-on fallback, dual central/peripheral
  role); Wi-Fi Aware (NAN), preferred for discovery and small messages
  since it's lower-power than forming a full Wi-Fi Direct group; Wi-Fi
  Direct, used only for payloads large enough that its higher throughput
  is worth the heavier connection; and an optional ultrasonic chirp that
  only ever carries a device's public-key fingerprint (never a message —
  ultrasonic bandwidth is ~10-100bps, far too low for real chat) to
  bootstrap first contact when BLE/Wi-Fi haven't found a peer yet.
- **Encryption:** [Noise Protocol Framework](https://noiseprotocol.org/) —
  `Noise_XX` for live 1:1 sessions (mutual authentication + forward
  secrecy), `Noise_X` for one-way store-and-forward messages. No phone
  numbers, no accounts, no central key server.
- **Relay:** messages hop phone-to-phone with a bounded TTL (7 hops by
  default) and are deduplicated so the mesh doesn't echo forever.
- **Store-and-forward:** a message held for someone currently out of range
  is kept (bounded, pruned) and delivered once the mesh finds them.
- **Channels:** join a named broadcast channel (like a local CB radio
  channel) — the channel key is derived from the name itself, so there's
  no directory server to coordinate membership.
- **SOS beacon:** one tap broadcasts your location across the mesh,
  repeating with backoff until acknowledged or a cap is reached — not
  forever, so it doesn't drain your battery or flood the mesh.

Full design rationale: [`docs/superpowers/specs/2026-12-09-disaster-mesh-apps-design.md`](docs/superpowers/specs/2026-12-09-disaster-mesh-apps-design.md).
Implementation plan: [`docs/superpowers/plans/2026-12-09-app-a-ble-wifi-mesh.md`](docs/superpowers/plans/2026-12-09-app-a-ble-wifi-mesh.md).

## Built for low-end phones and dead batteries

In a real outage, phones don't get recharged for days and people may be on
older, low-end hardware. So this isn't optional polish — it's a hard
requirement baked into every part of the app:

- Duty-cycled radio scanning, never continuous.
- A bounded, pruned message store — memory and storage don't grow forever.
- Event-driven service, no polling loops.
- Lightweight crypto primitives only (X25519, ChaCha20-Poly1305).
- Every build is checked for battery drain and memory growth before being
  called done, not just functional correctness.

## Project layout

```
app/src/main/java/com/disastermesh/a/
  crypto/      Noise Protocol handshake + primitives (X25519, ChaCha20-Poly1305)
  protocol/    Wire format for messages (envelope encode/decode)
  mesh/        Relay routing (dedupe, TTL) + bounded store-and-forward
  transport/   BLE, Wi-Fi Aware, Wi-Fi Direct, and ultrasonic discovery-beacon transports
  channel/     Passphrase-derived channel keys
  sos/         SOS beacon (capped, backoff rebroadcast)
  receipts/    Delivery receipt tracking
  service/     Foreground service wiring it all together
  ui/          Jetpack Compose screens
```

## Status / roadmap

- [x] Crypto primitives + Noise handshake (Tasks 1-2)
- [x] Wire protocol + mesh router + message store (Tasks 3-5)
- [x] BLE transport (Task 6)
- [x] Wi-Fi Direct transport (Task 7)
- [x] Channels, SOS beacon, delivery receipts (Tasks 8-10)
- [x] Foreground service + battery/memory profiling (Task 11)
- [x] UI (Task 12)
- [x] Wi-Fi Aware transport, preferred over Wi-Fi Direct for discovery (Task 13)
- [x] Ultrasonic discovery handshake (Task 14)
- [x] Noise sessions and channel encryption actually wired into the live send/receive path (post-review follow-up)

All 14 planned tasks are implemented and covered by passing tests
(`./gradlew test` — 54/54). Known limits, not oversights: no Android
emulator/device is available in this project's build environment, so
every Android-API-dependent file (BLE, Wi-Fi Direct, Wi-Fi Aware,
ultrasonic audio, the foreground service, the Compose UI) compiles
clean against the real platform APIs but has not been run on a real
device yet — that's the next thing anyone picking this up should do.
Encryption covers direct-neighbor 1:1 messages and channel
broadcasts; a Noise session spanning multiple relay hops between
devices that are never directly connected is not attempted (relays
only ever forward ciphertext they can't read).

Follow the [implementation plan](docs/superpowers/plans/2026-12-09-app-a-ble-wifi-mesh.md) for task-by-task detail, and open issues for anything found running it on real hardware.

## Related apps

OffGrid Pulse is the first of three independently-built, independently-named
apps exploring different offline transport strategies for the same problem.
The other two are not yet public — links will be added here once they exist:

- **App B** — same phone-only floor, plus an optional bridge to cheap LoRa
  hardware for kilometers of range when someone nearby has one.
- **App C** — cross-platform (Android + iOS), BLE-only, so iPhones can join
  the mesh too.

## Contributing

Bug reports, code review, security feedback, and pull requests are welcome
— see [CONTRIBUTING.md](CONTRIBUTING.md). This project has no company or
funding behind it; it's built in the open because disaster communication
tools should be inspectable by anyone who has to trust their life to them.

## License

Released into the public domain under [The Unlicense](LICENSE) — use it,
fork it, ship it, no attribution required.
