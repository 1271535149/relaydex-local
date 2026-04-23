# Contributing to Relaydex Local

Thanks for helping improve the public Windows host + Android client workflow.

This repository is meant to stay friendly to open source users, so please keep changes focused, readable, and free of private deployment assumptions.

## What Fits Well

- focused bug fixes
- reliability or recovery improvements
- Android UX fixes that preserve the local-first model
- bridge protocol fixes
- documentation improvements

## What Usually Needs Discussion First

- large refactors
- protocol changes that can break existing clients
- changes that add hosted-service assumptions
- changes that introduce private infrastructure or one-off release flows

## Before Opening a PR

- Open an issue first for non-trivial changes.
- Keep one fix or feature per PR.
- Explain what changed, why it changed, and how you verified it.
- If UI changes are involved, include screenshots or a short screen recording.

## Local Setup

### Prerequisites

- Node.js 18+
- Codex CLI installed and available as `codex`
- JDK 17+ for Android builds
- Android Studio or the Android SDK command line tools for app builds

### Start the bundled relay

```powershell
cd relay
npm install
npm start
```

### Start the bridge

```powershell
$env:RELAYDEX_RELAY = "ws://127.0.0.1:8787/relay"
cd phodex-bridge
npm install
npm start
```

### Build the Android app

```powershell
cd android
.\gradlew.bat assembleDebug
```

## Suggested Verification

### Bridge tests

```powershell
cd phodex-bridge
npm test
```

### Android unit tests

```powershell
cd android
.\gradlew.bat testDebugUnitTest
```

### Manual smoke test

1. Start the relay.
2. Start the bridge in a local project directory.
3. Build and install the Android app.
4. Pair with QR or payload.
5. Open or create a thread.
6. Send a message and confirm streaming, completion, and reconnect behavior.

## Project Guardrails

- Keep private relay domains, server IPs, signing keys, and dedicated payloads out of the repository.
- Prefer explicit configuration through environment variables over hardcoded hosted defaults.
- Preserve the current local-first security model.
- If you fork the project, keep upstream credit intact.
