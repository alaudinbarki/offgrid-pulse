# Security Policy

## Current status

**OffGrid Pulse has not had an independent security audit.** It is under
active development, implementing a Noise Protocol-based encryption scheme
(the same family used by Bitchat, Signal, and WireGuard) over custom BLE
and Wi-Fi Direct transports. Reusing a well-studied cryptographic
framework reduces risk, but a correct-looking implementation can still
have bugs an audit would catch.

**Do not rely on this app where a failure could risk someone's safety**
until this notice is updated to reflect a completed audit.

## What this app does and doesn't protect against

- **Does:** encrypt message content and authenticate peers using Noise
  Protocol handshakes (`Noise_XX` for live sessions, `Noise_X` for
  store-and-forward), so a passive observer capturing BLE/Wi-Fi traffic
  can't read message contents.
- **Does not (yet, and possibly not ever — this is a different threat
  model):** hide *that* you're using the app, hide your device's
  Bluetooth/Wi-Fi MAC-layer presence from someone physically nearby with
  radio equipment, or resist a targeted state-level adversary. See the
  design doc's Non-goals section — this project optimizes for
  reliability during infrastructure failure, not deniability.

## Reporting a vulnerability

If you find a security issue — a cryptographic flaw, a way to impersonate
a peer, a way to crash or drain the battery of a device remotely, or
anything else that undermines the guarantees above — please report it
privately rather than opening a public issue:

1. Use GitHub's **"Report a vulnerability"** flow under this repo's
   Security tab (private advisory), or
2. If that's unavailable, open an issue titled only "Security contact
   requested" with no technical details, and a maintainer will follow up
   for a private channel.

Please include:
- A description of the issue and its impact.
- Steps to reproduce, or a proof of concept if you have one.
- Which part of the app is affected (crypto, transport, relay logic, UI).

We'll acknowledge reports within a reasonable time and credit reporters
(unless they prefer otherwise) once a fix ships.

## Scope

This policy covers this repository only. The two sibling apps (Wi-Fi
Direct + optional LoRa bridge, and the cross-platform BLE-only app) are
separate codebases with their own security policies once published.
