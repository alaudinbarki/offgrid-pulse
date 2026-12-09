# Product Requirement Doc — OffGrid Pulse

Status: filled (pre-implementation) — 2026-12-09

## What this product is

A free, open-source Android app that lets people send encrypted text
messages to nearby phones — 1:1, broadcast channels, and an SOS/location
beacon — with no internet, no cell towers, no accounts, and no central
server. It forms a mesh over Bluetooth LE and Wi-Fi Direct/Aware, relaying
messages phone-to-phone until they reach their destination or a hop limit
is hit.

## Who it's for

People in a disaster or infrastructure-outage situation (earthquake,
hurricane, flood, grid failure) where cell towers and internet are down
but they're still near other people with phones. Not built for everyday
use as a general messenger, and not built to resist state-level
surveillance (see Non-goals) — it's built to work when the network itself
is gone.

## Result the user gets

- Opens the app, sees nearby peers automatically (no pairing codes, no
  setup).
- Can send a 1:1 message, which gets encrypted and relayed until it
  reaches the recipient, with a status (sent → relayed → delivered).
- Can join/create a named broadcast channel to reach anyone nearby on
  that name (e.g. "zone-4-shelter").
- Can hit one SOS button to broadcast their location repeatedly across
  the mesh until someone acknowledges it.
- Gets days of usable battery life out of the app, not hours, because it
  only scans/relays in short duty cycles instead of continuously.

## Goals

See the shared design spec's Goals section:
[`docs/superpowers/specs/2026-12-09-disaster-mesh-apps-design.md`](superpowers/specs/2026-12-09-disaster-mesh-apps-design.md).
Summarized: open source, free, no accounts/servers, end-to-end encrypted,
usable with zero technical setup, low CPU/RAM/battery footprint.

## Non-goals / anti-goals

See the same spec's Non-goals and Anti-goals sections. Summarized: not a
censorship-resistance tool, not inventing new cryptography, not targeting
iOS in this app (that's App C), must never drain the battery fast enough
to be useless, must never silently drop a message with no feedback.

## Pricing / distribution

Free, open source (Unlicense), distributed as source on GitHub and as an
APK via GitHub Releases. Not distributed through Google Play initially
(matches how the real Bitchat shipped — Play Store carries fake clones of
that project, and avoiding the same issue here means pointing people to
the GitHub release directly).

## Success looks like

- A message sent on one phone is reliably readable, encrypted in transit,
  on another phone within mesh range or via store-and-forward once back
  in range.
- The app survives a multi-hour test run without materially draining the
  battery or growing memory unbounded (see the plan's Task 11 profiling
  step).
- The project is inspectable and reviewable by anyone — no closed
  components, no telemetry.
