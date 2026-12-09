# App Flow Doc — OffGrid Pulse

Status: filled (pre-implementation) — 2026-12-09

## First open

1. App requests Bluetooth and location permissions (location is required
   by Android for BLE scanning, and optionally used for the SOS beacon).
   No account creation, no phone number, no sign-in of any kind.
2. App generates a local X25519 keypair on first launch (the device's
   mesh identity) and stores it locally — this key never leaves the
   device except as the public half, exchanged during a Noise handshake.
3. Foreground service starts: BLE advertising/scanning begins
   (duty-cycled), Wi-Fi Direct discovery begins.
4. User lands on **Peer List** screen — empty until a nearby device
   running the app is discovered.

## Discovering and messaging a peer

```
Peer List screen              Chat screen
┌─────────────────────┐       ┌─────────────────────┐
│ Nearby               │       │ ← Alex (BLE)         │
│  • Alex       (BLE)   │  tap  │                      │
│  • Jordan  (WiFi-Dir) │ ───▶  │ You: on my way   ✓✓  │
│                       │       │ Alex: stay put   ✓   │
│ [ SOS ]      [Channels]│       │ [  type a message… ]│
└─────────────────────┘       └─────────────────────┘
```

1. A peer appears in the list once discovered over BLE or Wi-Fi Direct,
   labeled with which transport is currently in use.
2. Tapping a peer opens a 1:1 **Chat** screen. First message triggers a
   `Noise_XX` handshake with that peer (invisible to the user beyond a
   brief "connecting" state).
3. Each sent message shows a status badge: **Sent** → **Relayed** →
   **Delivered**, updated as acknowledgements arrive back through the
   mesh (not just from a direct connection — delivery can come via a
   relay hop).
4. If the peer goes out of range mid-conversation, further messages are
   held in the store-and-forward queue and marked accordingly; they
   deliver automatically once the mesh reconnects to that peer.

## Channels

```
Channels screen
┌─────────────────────┐
│ Join or create:       │
│ [ zone-4-shelter    ] │
│                [ Go ] │
│                       │
│ #zone-4-shelter        │
│ Maria: water is here   │
│ You: heading there now │
└─────────────────────┘
```

1. User types a channel name and taps Go — no server lookup, the name
   itself derives the channel's symmetric key locally.
2. Any device nearby (or reachable via relay) that joins the same name
   can read and post to that channel's broadcast thread.
3. Messages in a channel show the same relay/delivery mechanics as 1:1
   chat, but delivery status is tracked per-recipient internally, shown
   to the user as an aggregate (e.g. "delivered to 3 nearby").

## SOS beacon

```
Chat / Peer List screen           After tap
┌─────────────────────┐          ┌─────────────────────┐
│               [ SOS ]│   tap    │  🔴 SOS sent          │
│                       │ ───▶    │  Broadcasting your    │
│                       │          │  location every 5s,  │
│                       │          │  backing off...       │
│                       │          │  [ Cancel ]           │
└─────────────────────┘          └─────────────────────┘
```

1. SOS button is always visible, one tap away from anywhere in the app.
2. On tap: captures last known location if permission granted (works
   without it too, just without coordinates), sends an immediate SOS
   broadcast, then repeats with exponential backoff until acknowledged
   by anyone or a rebroadcast cap is reached.
3. Any device that relays or receives the SOS can send an acknowledgement,
   which stops further rebroadcasts and shows the sender "Help is aware."
4. User can cancel manually at any time.

## Settings / about

Minimal: view your own device's public mesh identity (for sharing out of
band if needed), clear local message history, view app version and link
to this repository and its license.
