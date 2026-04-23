# relaydex bridge

`relaydex` is the host-side CLI bridge used by this repository.

It keeps Codex running on the host machine while a paired Android client controls the session remotely.

## What it does

- starts local `codex app-server`
- connects to a relay session
- prints a pairing QR code and raw pairing payload
- forwards JSON-RPC traffic between the host and the mobile client
- handles host-side git and workspace actions

## Source Usage

```powershell
cd phodex-bridge
npm install
npm start
```

If you are using the bundled local relay, set:

```powershell
$env:RELAYDEX_RELAY = "ws://127.0.0.1:8787/relay"
```

## Commands

```powershell
node .\bin\relaydex.js up
node .\bin\relaydex.js reset-pairing
node .\bin\relaydex.js resume
node .\bin\relaydex.js watch <threadId>
```

## Environment Variables

`relaydex` accepts both `RELAYDEX_*` names and legacy `REMODEX_*` names.

- `RELAYDEX_RELAY`: relay URL
- `RELAYDEX_CODEX_ENDPOINT`: connect to an existing Codex WebSocket
- `RELAYDEX_REFRESH_ENABLED`: enable desktop refresh explicitly
- `RELAYDEX_REFRESH_DEBOUNCE_MS`: adjust desktop refresh debounce timing
- `RELAYDEX_FIXED_SESSION_ID`: reuse a fixed session id
- `RELAYDEX_PAIRING_TTL_MS`: adjust pairing TTL

## Publish Safety

This source tree disables accidental npm publish in `package.json`.

If you want to publish your own package, rename it, set your own metadata, and review the repository contents first.
