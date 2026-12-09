# Implementation Plan Doc — OffGrid Pulse

Status: filled (pre-implementation) — 2026-12-09

The authoritative, step-by-step implementation plan lives at
[`docs/superpowers/plans/2026-12-09-app-a-ble-wifi-mesh.md`](superpowers/plans/2026-12-09-app-a-ble-wifi-mesh.md)
and is kept there (not duplicated here) because it's a living,
checkbox-tracked document meant to be executed task-by-task. This file is
the index entry the repo's six-doc standard expects; update its summary
below if the plan's shape changes materially.

## Summary of the plan

12 tasks, each test-driven (failing test → implementation → passing
test → commit):

1. Crypto primitives wrapper (X25519, ChaCha20-Poly1305, HKDF via
   BouncyCastle), verified against RFC test vectors.
2. Noise Protocol handshake state machines (`Noise_XX`, `Noise_X`).
3. Message envelope wire format (encode/decode, malformed-input
   rejection).
4. Mesh router: dedupe, TTL decrement, relay decision.
5. Bounded, pruned message store for store-and-forward.
6. BLE transport: GATT dual-role, duty-cycled scan, fragmentation for
   payloads over MTU.
7. Wi-Fi Direct transport: P2P group formation, socket-based exchange.
8. Channel key derivation (deterministic from channel name via HKDF).
9. SOS beacon: capped, exponential-backoff rebroadcast.
10. Delivery receipt tracking (sent/relayed/delivered status, ack
    routing).
11. Foreground service: wires everything together, persists the message
    store across process restarts, battery/memory profiling check.
12. UI: peer list, chat, channels, SOS button, message status badges.

## Build order rationale

Crypto and wire-format first (Tasks 1-3) because every other component
depends on them. Mesh logic next (Tasks 4-5) since it's pure, fast to
test, and both transports plug into it. Transports (6-7) can be built and
tested somewhat independently of each other once the router exists.
Features that sit on top of the router (8-10) come next. The foreground
service (11) is where everything gets wired together and is where the
resource-efficiency requirements get verified end-to-end. UI (12) comes
last since it's the one layer that depends on every other piece already
working.

## Execution method

Decided per-session with whoever is executing the plan — either
subagent-driven (a fresh implementer and reviewer per task) or native
(one session implements every task, with a single whole-branch review at
the end). See the plan file's own header for the required sub-skill
either way.
