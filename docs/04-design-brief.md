# Design Brief Doc — OffGrid Pulse

Status: filled (pre-implementation) — 2026-12-09

## Design intent

Calm, legible, high-contrast — this app may be used by scared,
non-technical people in low light with shaking hands, possibly on an
older/smaller/cracked-screen phone. Clarity beats cleverness everywhere.

## Visual identity

- **Logo/icon:** [`assets/logo.svg`](../assets/logo.svg) — a radiating
  pulse/heartbeat line inside concentric signal rings, on a dark
  navy-to-blue gradient. Evokes both "signal/mesh" and "life sign."
- **Banner:** [`assets/banner.svg`](../assets/banner.svg) — same motif,
  wide format for the README.
- **Color palette:**
  - Background: near-black navy (`#0b1220` / `#0f172a`) — reduces glare
    and battery draw on OLED screens, matters for a battery-constrained
    app.
  - Primary accent (signal/action): cyan-blue (`#38bdf8` → `#22d3ee`
    gradient) — used for the pulse motif, active states, "delivered"
    status.
  - Alert (SOS only): a clear red, reserved *only* for the SOS button and
    active-SOS state, so it's never confused with ordinary UI.
  - Text: near-white (`#e6f6ff`) on dark backgrounds for contrast in low
    light.
- **Typography:** system default sans-serif (no custom font bundling —
  keeps APK size and load time down), large default text size given the
  stress-use context.

## Key screens (see docs/03-app-flow.md for full flow mockups)

- **Peer List:** primary landing screen. Every peer row shows name/id,
  transport badge (BLE or Wi-Fi Direct), and signal-ish indicator. SOS
  button is persistent and visually distinct (red, bottom-anchored) on
  every screen, not just here.
- **Chat:** standard bubble layout, but every sent bubble carries a
  three-state status badge (Sent/Relayed/Delivered) rendered as small
  checkmarks, same visual language as common messaging apps so it needs
  no explanation.
- **Channels:** a single text field to join/create (no channel
  "directory" to browse, by design — there's no server to list them),
  then the same bubble layout as Chat but unaddressed/broadcast.
- **SOS active state:** full-width red banner, large "Cancel" affordance,
  visible countdown/backoff state so the user knows it's still trying.

## States to design for

- **Empty peer list** — explain in-line that it's actively scanning, not
  broken ("Looking for nearby devices…" with a subtle pulse animation
  reusing the logo motif).
- **Loading/connecting** — brief Noise handshake state when opening a
  chat with a new peer for the first time.
- **Error** — a failed handshake or a transport error shows plainly,
  with a retry action, never a silent failure (ties to the Anti-goal of
  never dropping a message with no feedback).
- **Low battery** — if Android reports battery saver / low power mode
  active, surface a small, non-alarming note that scan frequency may be
  reduced, so the user understands why range/responsiveness might drop.
- **Dark mode only** — there is no light mode; the dark palette above is
  the only theme, both because of the use case (visibility in disaster
  conditions, often at night) and because it's the lower-power choice on
  OLED displays.

## Responsive/device range

Must work and remain legible on small/older phone screens (this app's
users may not have the latest hardware) — avoid dense layouts, favor
large tap targets (SOS button especially), test at both compact
(~360dp width) and larger phone widths.
