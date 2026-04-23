<p align="center">
  <img src="assets/feature-graphic-1024x500.png" alt="Relaydex Local banner" />
</p>

# Relaydex Local

[![License: ISC](https://img.shields.io/badge/License-ISC-blue.svg)](LICENSE)

[English README](README.md)

Relaydex Local は、Windows ホスト + Android クライアントでローカル Codex セッションを扱うための、公開向けに整理したリポジトリです。

この公開版では、オープンソース利用者に必要なものだけを残しています。

- ローカル Codex の横で動く host bridge
- Android クライアントのソースコード
- 自分で動かせる最小 relay server
- self-hosting と contribution のための文書

逆に、private relay、waitlist、個人連絡先、専用 pairing payload、配布 APK などは含めていません。

## 概要

Relaydex Local は、スマホ上で Codex 本体を動かすものではありません。

- Codex は自分のホスト PC 上で動きます
- bridge も自分のホスト PC 上で動きます
- git と workspace 操作はホスト側に残ります
- Android アプリは paired remote client として接続します

## 含まれるもの

- `phodex-bridge/`: Node.js 製の host bridge
- `android/`: Android Studio project
- `relay/`: 自分で起動できる最小 relay server
- `Docs/`: self-hosting と privacy の補助文書

## 含まれないもの

- private relay domain や credential
- dedicated build payload
- 個人向け waitlist / outreach 導線
- release binary
- 未公開 hosted-service integration

## クイックスタート

### 1. 前提

- Windows ホスト
- Node.js 18+
- `codex` コマンドとして使える Codex CLI
- Android アプリをビルドするなら JDK 17+
- Android Studio または Android command line toolchain

### 2. ローカル Relay を起動する

```powershell
cd relay
npm install
npm start
```

デフォルトでは `ws://127.0.0.1:8787/relay/<sessionId>` で待ち受けます。

### 3. Bridge を起動する

Codex に作業させたい project directory で、別ターミナルから実行します。

```powershell
$env:RELAYDEX_RELAY = "ws://127.0.0.1:8787/relay"
cd phodex-bridge
npm install
npm start
```

bridge は `codex app-server` を起動し、QR code と pairing payload を表示します。

### 4. Android アプリをビルドする

```powershell
cd android
.\gradlew.bat assembleDebug
```

debug APK の一般的な出力先:

```text
android/app/build/outputs/apk/debug/app-debug.apk
```

端末に APK を入れ、アプリを開き、QR を読むか pairing payload を貼り付けて接続します。

## Bridge コマンド

`phodex-bridge/` で実行します。

```powershell
npm start
node .\bin\relaydex.js reset-pairing
node .\bin\relaydex.js resume
node .\bin\relaydex.js watch <threadId>
```

## 環境変数

bridge は `RELAYDEX_*` と legacy の `REMODEX_*` の両方を受け付けます。

| Variable | 説明 |
|----------|------|
| `RELAYDEX_RELAY` | relay URL。例: `ws://127.0.0.1:8787/relay` や自前の `wss://` |
| `RELAYDEX_CODEX_ENDPOINT` | `codex app-server` を起動せず既存 WebSocket に接続する |
| `RELAYDEX_REFRESH_ENABLED` | desktop refresh を明示的に有効化する |
| `RELAYDEX_REFRESH_DEBOUNCE_MS` | desktop refresh の debounce 時間 |
| `RELAYDEX_CODEX_BUNDLE_ID` | 必要なら macOS の Codex bundle id を上書きする |
| `RELAYDEX_FIXED_SESSION_ID` | dedicated 用に固定 session id を使う |
| `RELAYDEX_PAIRING_TTL_MS` | pairing の有効時間を調整する |
| `RELAYDEX_ALLOW_PHONE_REPLACEMENT` | 新しい phone bootstrap で古い trusted phone を置き換える |

## アーキテクチャ

```text
[Android client]
        <-> relay WebSocket session <->
[relaydex bridge on host]
        <-> stdin/stdout JSON-RPC <->
[codex app-server]
```

## リポジトリ構成

```text
relaydex-local/
|-- android/                    # Kotlin + Compose Android client
|-- phodex-bridge/              # Host bridge package
|-- relay/                      # 最小 runnable relay server
|-- Docs/                       # Self-hosting と privacy notes
|-- assets/                     # Public graphics
|-- THIRD_PARTY_NOTICES.md      # Third-party notices
`-- UPSTREAM_ACKNOWLEDGEMENTS.md
```

## Self-Hosting

完全ローカルでも、自前の relay でも運用できます。

- ローカル専用: `relay/server.js` を自分の PC で起動して `ws://127.0.0.1:8787/relay` を使う
- リモート relay: `relay/` を自分の `wss://` endpoint の後ろで動かす

詳しくは [Docs/self-hosting.md](Docs/self-hosting.md) を参照してください。

## セキュリティ

mobile client と bridge は upstream Remodex と同じ end-to-end encrypted session model を使っています。内部 field 名に `mac` や `iphone` が残っているのは protocol 由来の名残であり、実際の platform 制約ではありません。

## コントリビュート

ローカル検証手順や PR の前提は [CONTRIBUTING.md](CONTRIBUTING.md) を参照してください。

## 感謝

この公開版は次の上流プロジェクトに支えられています。

- [Ranats/relaydex](https://github.com/Ranats/relaydex)
- [Emanuele-web04/remodex](https://github.com/Emanuele-web04/remodex)

再配布や派生 fork を行う場合は、[UPSTREAM_ACKNOWLEDGEMENTS.md](UPSTREAM_ACKNOWLEDGEMENTS.md) を先に読んでください。

## ライセンス

[ISC](LICENSE)
