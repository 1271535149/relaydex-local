# Relay

This folder contains a minimal WebSocket relay that you can run locally or deploy yourself.

## What It Does

- accepts WebSocket connections at `/relay/{sessionId}`
- pairs one host bridge with one live mobile client for a session
- forwards secure control messages and encrypted payloads between the host and the mobile client
- exposes a lightweight `/healthz` endpoint

## What It Does Not Do

- it does not run Codex
- it does not execute git commands
- it does not contain your repository checkout
- it does not persist your local workspace

Codex, git, and file operations still run on the user's host computer.

## Start It

```powershell
cd relay
npm install
npm start
```

By default it listens on:

- relay endpoint: `ws://127.0.0.1:8787/relay/<sessionId>`
- health check: `http://127.0.0.1:8787/healthz`

## Files

- `relay.js`: core relay logic
- `server.js`: minimal runnable HTTP + WebSocket server
- `package.json`: dependency and start script

## Protocol Notes

- path: `/relay/{sessionId}`
- required header: `x-role: mac` or `x-role: iphone`
- close code `4000`: invalid session or role
- close code `4001`: previous Mac connection replaced
- close code `4002`: session unavailable / Mac disconnected
- close code `4003`: previous iPhone connection replaced
