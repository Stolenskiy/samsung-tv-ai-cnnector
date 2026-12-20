# F-TV-001: Pairing and per-TV token storage

- Status: draft
- Approval: pending
- Epic: E1-tv-control · Depends on: F-FND-004
- Parent docs: `docs/product/vision.md` (S5, S7; C3, C4), ADR-0006,
  `docs/architecture/overview.md` (TLS note)

## Context

Remote keys, app launch events and text input go over the TV's WebSocket channel
`wss://<tv>:8002/api/v2/channels/samsung.remote.control?name=<base64>&token=<token>`. The first
connection from a client shows an allow/deny prompt on the TV; on "allow" the TV sends
`ms.channel.connect` with `data.token`, and that token avoids the prompt next time (samsungtvws
3.0.7 `connection.py`; hypothesis on the QN85C until DEV-PAIR-R1..R4). The TVs present
self-signed certificates (`docs/device/`); the 2024 and 2025 models share one certificate.

Every later control feature (F-TV-003, 005, 006, 007) uses this channel, so pairing must be
explicit: a prompt must never appear by surprise while someone is watching.

## Requirements

- **TV-PAIR-R1** The client shall open the channel at
  `wss://<host>:<wsPort>/api/v2/channels/samsung.remote.control` (default port 8002) with `name`
  set to the base64 of `TV Agent` and, when a token is stored for the TV, `token=<token>`.
- **TV-PAIR-R2** When the TV sends `ms.channel.connect` with `data.token`, the client shall store
  the token for that TV id, replacing any older one, before it reports success.
- **TV-PAIR-R3** If the TV sends `ms.channel.unauthorized` or closes the connection before
  `ms.channel.connect`, then the client shall report `UNAUTHORIZED` with the hint to accept the
  prompt on the TV or allow "TV Agent" in Device Connection Manager.
- **TV-PAIR-R4** If no `ms.channel.connect` arrives within the pairing timeout (default 30 s,
  configurable), then the client shall close the connection and report `TIMEOUT`, saying that
  the prompt may still be on the screen.
- **TV-PAIR-R5** The client shall trust a TV certificate only on connections to that configured
  TV: on the first successful pairing it records the certificate's SHA-256 fingerprint next to
  the token (trust on first use) and afterwards accepts only that fingerprint. The JVM's default
  trust store, hostname rules for other hosts and global TLS settings shall stay unchanged.
- **TV-PAIR-R6** If the TV presents a certificate whose fingerprint differs from the recorded
  one, then the client shall refuse the connection and report `CERTIFICATE_CHANGED` with the
  hint to re-pair with `tv_pair` and `reset: true` if the TV was replaced or reset.
- **TV-PAIR-R7** The MCP tool `tv_pair` (arguments: optional `tv`, optional `reset`) shall start
  pairing with the resolved TV (without a token when none is stored or `reset` is true), tell
  Claude to ask the user to accept the prompt on that TV, and return `PAIRED`, `UNAUTHORIZED`,
  `TIMEOUT` or `UNREACHABLE`.
- **TV-PAIR-R8** While no token is stored for a TV, every tool that needs the channel shall
  return `NOT_PAIRED` (telling Claude to call `tv_pair` first) instead of opening a connection.
- **TV-PAIR-R9** `tv_status` shall report `paired: true|false` for each TV from the token store,
  without opening a WebSocket (TV-STATUS-R6 stays true).
- **TV-TOKEN-R1** The token store shall keep one file per TV id in `TV_AGENT_HOME/secrets/`,
  created with owner-only permissions where the file system supports POSIX permissions.
- **TV-TOKEN-R2** Tokens shall never appear in logs, tool results, exception messages or stdout;
  logs say only whether a token exists.
- **TV-TOKEN-R3** If a TV id contains characters other than letters, digits, `-` and `_`, then
  the registry shall report it as a configuration problem (it becomes a file name).

## Acceptance criteria

- **AC1** (TV-PAIR-R1, R2, R9, TV-TOKEN-R1): against the fake TV that grants pairing, `tv_pair`
  returns `PAIRED`, the token file exists with owner-only permissions (POSIX), `tv_status` shows
  `paired: true`, and the next connection sends the token.
- **AC2** (TV-PAIR-R3, R4): the fake TV denying or staying silent gives `UNAUTHORIZED` and
  `TIMEOUT` (with a shortened timeout); the stored token is unchanged.
- **AC3** (TV-PAIR-R5, R6): a second fake TV certificate with another fingerprint is refused with
  `CERTIFICATE_CHANGED`; an HTTPS call to another host in the same JVM still uses default trust.
- **AC4** (TV-PAIR-R8): with no token, a channel-using tool returns `NOT_PAIRED` and the fake TV
  sees no WebSocket connection.
- **AC5** (TV-TOKEN-R2): a test scans the log output of AC1–AC4 for the fake token value and
  finds none.
- **AC6** (on device): the user accepts the prompt on the QN85C once; a second `tv_pair` without
  `reset` connects without a prompt.

## Out of scope

- OS keychain storage (ADR-0006 alternative), encrypted-channel models (pre-2016 TVs).
- Pairing the other two TVs (works the same; done when the owner wants it).

## Open questions

- Q1: Does the QN85C accept the remote channel on plain `ws://:8001` too? (on-device check
  DEV-PAIR-R4; the spec assumes 8002 only)
- Q2: The fake TV needs a TLS WebSocket server. The JDK has a WebSocket client but no server;
  either a small RFC 6455 server on `SSLServerSocket` in `tv-fake` (JDK only, test certificate
  made with `keytool` at test start) or a test-scoped library. Proposed: JDK only, which keeps
  FND-FAKE-R6 unchanged; a library changes FND-FAKE-R6 and is allowed by ADR-0008 item 1. (user,
  at approval)
- Q4: After the spike, the TV may already know the client name `TV Agent`. With "Access
  Notification: First Time Only" it may then grant a token without a prompt. AC6 records
  whatever happens (DEV-PAIR-R2 shows the behaviour first).
- Q3: Custom trust in `java.net.http` without a global hostname-verification switch: a scoped
  `X509ExtendedTrustManager` that checks the fingerprint is expected to work; confirm in the
  first implementation task. (research)

## Verification

- Automated: `./gradlew :tv-client:test --tests '*Pairing*' --tests '*TokenStore*' :mcp-server:test --tests '*Pair*'`
- On device: AC6, recorded in `docs/device/qn85c.md`.

## Plan

1. `tv-fake`: TLS WebSocket endpoint with scriptable grant/deny/silence and token check.
2. `tv-client`: `TokenStore` (file), scoped TLS trust, `RemoteChannel` connect/pair with
   outcomes.
3. `mcp-server`: `tv_pair`, `paired` in `tv_status`, id validation.
4. On-device AC6 with the user.

## Changelog

- 2026-12-20: Q2 now names FND-FAKE-R6 and ADR-0008; added Q4, because the spike token is kept
  apart (F-DEV-001) and the TV may remember the client name.
- 2026-12-20: created (draft).
