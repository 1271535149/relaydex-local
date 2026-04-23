<p align="center">
  <img src="assets/feature-graphic-1024x500.png" alt="Relaydex Local banner" />
</p>

# Relaydex Local

[![License: ISC](https://img.shields.io/badge/License-ISC-blue.svg)](LICENSE)

[Japanese README](README.ja.md)

Relaydex Local is a cleaned-up public repository for the Windows host + Android client workflow around local Codex sessions.

It keeps the parts that are useful to open source users:

- a host bridge that runs next to local Codex
- an Android client that can pair to that bridge
- a minimal relay server you can run yourself
- source-level documentation for setup, self-hosting, and contribution

It intentionally leaves out private waitlist flows, personal contact channels, dedicated pairing payloads, release APKs, and deployment-specific notes.

## What It Is

Relaydex Local does **not** run Codex on the phone.

- Codex runs on your own host machine
- the bridge runs on your own host machine
- git and workspace actions stay on the host
- the Android app is a paired remote client

## What This Repository Includes

- `phodex-bridge/`: the Node.js host bridge
- `android/`: the Android Studio project
- `relay/`: a minimal relay server you can run locally or deploy yourself
- `Docs/`: privacy and self-hosting notes

## What This Repository Does Not Include

- private relay domains or server credentials
- dedicated build payloads
- personal waitlist pages or outreach tools
- bundled release binaries
- unpublished hosted-service integrations

## Quick Start

### 1. Prerequisites

- Windows host machine
- Node.js 18+
- Codex CLI installed and available as `codex`
- JDK 17+ if you want to build the Android app
- Android Studio or the Android command line toolchain if you want to build from source

### 2. Start a Local Relay

```powershell
cd relay
npm install
npm start
```

By default the relay server listens on `ws://127.0.0.1:8787/relay/<sessionId>`.

### 3. Start the Bridge

Open a second terminal in the project you want Codex to control:

```powershell
$env:RELAYDEX_RELAY = "ws://127.0.0.1:8787/relay"
cd phodex-bridge
npm install
npm start
```

The bridge starts `codex app-server`, prints a QR code, and shows the pairing payload.

### 4. Build and Install the Android App

```powershell
cd android
.\gradlew.bat assembleDebug
```

The debug APK is typically written to:

```text
android/app/build/outputs/apk/debug/app-debug.apk
```

Install it on your device, open the app, then scan the QR code or paste the pairing payload.

## Bridge Commands

From `phodex-bridge/`:

```powershell
npm start
node .\bin\relaydex.js reset-pairing
node .\bin\relaydex.js resume
node .\bin\relaydex.js watch <threadId>
```

## Environment Variables

The bridge accepts both `RELAYDEX_*` names and legacy `REMODEX_*` names.

| Variable | Description |
|----------|-------------|
| `RELAYDEX_RELAY` | Relay URL, for example `ws://127.0.0.1:8787/relay` or your own `wss://` endpoint |
| `RELAYDEX_CODEX_ENDPOINT` | Connect to an existing Codex WebSocket instead of spawning `codex app-server` |
| `RELAYDEX_REFRESH_ENABLED` | Enable desktop refresh behavior explicitly |
| `RELAYDEX_REFRESH_DEBOUNCE_MS` | Adjust desktop refresh debounce timing |
| `RELAYDEX_CODEX_BUNDLE_ID` | Override the macOS Codex bundle ID when needed |
| `RELAYDEX_FIXED_SESSION_ID` | Reuse a fixed session id for a dedicated setup |
| `RELAYDEX_PAIRING_TTL_MS` | Extend or shorten pairing lifetime |
| `RELAYDEX_ALLOW_PHONE_REPLACEMENT` | Allow a new phone bootstrap to replace an old trusted phone |

## Architecture

```text
[Android client]
        <-> relay WebSocket session <->
[relaydex bridge on host]
        <-> stdin/stdout JSON-RPC <->
[codex app-server]
```

## Repository Layout

```text
relaydex-local/
|-- android/                    # Kotlin + Compose Android client
|-- phodex-bridge/              # Host bridge package
|-- relay/                      # Minimal runnable relay server
|-- Docs/                       # Self-hosting and privacy notes
|-- assets/                     # Public graphics
|-- THIRD_PARTY_NOTICES.md      # Third-party notices
`-- UPSTREAM_ACKNOWLEDGEMENTS.md
```

## Self-Hosting

You can stay fully local, or point the bridge at your own hosted relay.

- local only: run `relay/server.js` on your own machine and use `ws://127.0.0.1:8787/relay`
- remote relay: deploy the `relay/` server behind your own `wss://` endpoint

More detail is in [Docs/self-hosting.md](Docs/self-hosting.md).

## Security Notes

The mobile client and bridge use the same end-to-end encrypted session model as upstream Remodex. Some internal field names still say `mac` or `iphone` because the protocol evolved from earlier platform assumptions. Those names are wire-format leftovers, not actual platform restrictions.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for the contribution workflow and local verification commands.

## Thanks

This repository is a community-maintained public cleanup based on:

- [Ranats/relaydex](https://github.com/Ranats/relaydex)
- [Emanuele-web04/remodex](https://github.com/Emanuele-web04/remodex)

Please read [UPSTREAM_ACKNOWLEDGEMENTS.md](UPSTREAM_ACKNOWLEDGEMENTS.md) before redistributing your own fork.

## License

[ISC](LICENSE)
