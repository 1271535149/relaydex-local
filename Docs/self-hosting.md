# Self-Hosting Guide

This repository supports two practical deployment styles:

- fully local, where the relay runs on the same machine as the bridge
- remote self-hosting, where the relay runs on your own VPS or reverse-proxied server

## Option 1: Fully Local

This is the simplest public setup.

### Start the relay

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

### Pair from Android

1. Build and install the Android app from `android/`.
2. Open the app.
3. Scan the QR code shown by the bridge, or paste the pairing payload.

## Option 2: Remote Self-Hosted Relay

If your phone needs to reach the host bridge over the internet, deploy the relay on infrastructure you control.

### Minimal deployment model

1. Run `relay/server.js` on your VPS.
2. Put it behind TLS and expose it as `wss://your-domain/relay`.
3. Set `RELAYDEX_RELAY=wss://your-domain/relay` before starting the bridge.

### Example bridge startup

```powershell
$env:RELAYDEX_RELAY = "wss://your-domain/relay"
cd phodex-bridge
npm install
npm start
```

### Notes

- Keep TLS termination, certificates, and reverse proxy configuration outside this repository.
- Do not commit your deployed hostname, IP address, or credentials.
- The relay is only a transport hop. Codex and git still run on the host machine.

## Health Check

The bundled relay exposes:

- `GET /healthz`

It returns lightweight runtime information that is useful for local smoke tests and reverse proxy checks.
