# Contributing to OffGrid Pulse

Thanks for considering it. This is a disaster-communication tool — code
quality and honest security claims matter more here than in most
projects, because someone might trust it with their safety during an
actual outage.

## Before you start

1. Read [`docs/superpowers/specs/2026-12-09-disaster-mesh-apps-design.md`](docs/superpowers/specs/2026-12-09-disaster-mesh-apps-design.md)
   for the why and the constraints.
2. Read [`docs/superpowers/plans/2026-12-09-app-a-ble-wifi-mesh.md`](docs/superpowers/plans/2026-12-09-app-a-ble-wifi-mesh.md)
   for the current task breakdown and what's already decided vs. left open.
3. Check open issues and the Status checklist in [README.md](README.md) so
   you don't duplicate work in progress.

## Ground rules

- **No telemetry, no analytics, no network calls to any server we run.**
  This app talks to nearby devices only. A PR that adds any kind of
  phone-home behavior will be rejected regardless of intent.
- **No accounts, phone numbers, or persistent identifiers tied to a real
  identity.** Peer IDs are ephemeral cryptographic keys, not anything else.
- **Crypto changes need extra scrutiny.** Don't modify `crypto/` or
  `protocol/` without test vectors and a clear explanation of what
  property you're preserving or fixing. Prefer citing the
  [Noise Protocol spec](https://noiseprotocol.org/noise.html) section
  you're implementing.
- **Resource efficiency is a requirement, not a nice-to-have.** Any change
  to scanning behavior, background services, or the message store needs
  to explain its effect on battery and memory — see the Global Constraints
  section of the design doc.

## How to contribute code

1. Fork the repo, create a branch off `main`.
2. Follow test-driven development: write the failing test from the plan
   (or a new one for your change), confirm it fails, implement, confirm it
   passes.
3. Run the full test suite before opening a PR: `./gradlew test connectedAndroidTest`
   (the latter needs a connected device/emulator for BLE/Wi-Fi Direct tests).
4. Keep PRs scoped to one task/one concern — small PRs get reviewed faster.
5. Update the relevant `docs/0?-*.md` file in the same PR if your change
   affects scope, architecture, flows, design, or schema (see the repo's
   six-document standard).
6. Open the PR against `main` with a clear description of what changed and
   why, and link the issue or plan task it addresses.

## Reporting bugs

Open a GitHub issue using the bug report template. For anything that looks
like a security or cryptographic issue, see [SECURITY.md](SECURITY.md)
instead — please don't open a public issue for those.

## Reporting security issues

See [SECURITY.md](SECURITY.md) — do not open a public issue for a
vulnerability that isn't already public knowledge.

## Code of conduct

This project follows the [Contributor Covenant](CODE_OF_CONDUCT.md).
