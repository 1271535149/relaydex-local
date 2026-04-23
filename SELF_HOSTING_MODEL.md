# Public Repo and Self-Hosting

This repository is intended to be useful without relying on private waitlists, private deployment scripts, or unpublished infrastructure.

If you cloned this project from GitHub, the intended paths are:

1. run everything locally on your own machine
2. self-host the relay on infrastructure you control

## What the Public Repo Includes

- the Windows-friendly host bridge
- the Android client source code
- a minimal relay server you can run directly from `relay/`
- self-hosting and privacy documentation

## What the Public Repo Does Not Include

- private relay hostnames
- private credentials
- dedicated pairing payloads
- release-only signing material
- personal deployment automation

## Local-Only Path

The simplest public setup is fully local:

- run `relay/server.js`
- point the bridge at `ws://127.0.0.1:8787/relay`
- build the Android app from source
- pair your phone to your own host bridge

## Remote Self-Hosted Path

If you want to connect over the internet:

- deploy the `relay/` server behind your own `wss://` endpoint
- set `RELAYDEX_RELAY` to that endpoint on the host bridge
- keep TLS termination, reverse proxy settings, and credentials in your own environment

## Why the Repo Stays Generic

The repository stays generic on purpose so that:

- the transport and pairing code can be audited
- the project can be run without private defaults baked into source control
- forks can be honest about their own infrastructure

## Keep These Private

If you fork or self-host this project, do not commit:

- your deployed hostname
- your VPS IP addresses
- signing keys
- private build overrides
- dedicated pairing payloads
- private notification or webhook credentials

For a practical setup walkthrough, read [Docs/self-hosting.md](Docs/self-hosting.md).
