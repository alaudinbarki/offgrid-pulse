# Backend Schema Doc — OffGrid Pulse

Status: filled (pre-implementation) — 2026-12-09

## There is no backend

By design, this app has no server, no database-as-a-service, no API, and
no account system. All of that is the point — it must work with zero
infrastructure. This doc instead covers the **on-device local schema**,
which is the closest equivalent.

## On-device local store

Persisted via Room (or an equivalent bounded local store), owned by
`MeshForegroundService` (see
[`docs/superpowers/plans/2026-12-09-app-a-ble-wifi-mesh.md`](superpowers/plans/2026-12-09-app-a-ble-wifi-mesh.md),
Task 11). Nothing here is ever sent anywhere except as part of an
encrypted mesh message to another device running this same app.

### `identity` (single row)

| Column | Type | Notes |
|---|---|---|
| `public_key` | BLOB (32 bytes) | X25519 public key, this device's mesh identity |
| `private_key` | BLOB (32 bytes) | X25519 private key, never leaves the device |

### `pending_messages` (the persisted form of `MessageStore`)

| Column | Type | Notes |
|---|---|---|
| `envelope_id` | BLOB (16 bytes) | primary key, matches `MessageEnvelope.id` |
| `type` | INTEGER | `MessageType` enum ordinal |
| `ttl` | INTEGER | remaining hop count at time of storage |
| `sender_id` | BLOB (32 bytes) | sender's public key |
| `payload` | BLOB | Noise-encrypted ciphertext, opaque at this layer |
| `created_at` | INTEGER | epoch millis, used for oldest-first pruning |
| `delivered` | INTEGER (bool) | set by `DeliveryReceiptTracker.onAckReceived` |

Bounded at `maxEntries` (default 500, see Technical Requirement Doc);
oldest non-delivered rows are pruned first when the cap is exceeded.

### `known_peers` (local cache, not a directory)

| Column | Type | Notes |
|---|---|---|
| `public_key` | BLOB (32 bytes) | primary key |
| `display_name` | TEXT | locally-chosen nickname, never verified/unique |
| `last_seen_transport` | TEXT | `"BLE"` or `"WIFI_DIRECT"` |
| `last_seen_at` | INTEGER | epoch millis |

This table exists only so the UI can show a peer's last-known transport
and recency; it is never synced anywhere and holds no data about a peer
beyond what that peer's device itself has broadcast.

## What's explicitly absent

- No user accounts table — there are no accounts.
- No message content ever stored in plaintext at rest — `payload` in
  `pending_messages` is the Noise ciphertext; plaintext exists only
  transiently in memory for display.
- No server-side schema of any kind, because there is no server.
