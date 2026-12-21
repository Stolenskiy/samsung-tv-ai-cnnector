# F-TV-001: Pairing and per-TV token storage

- Status: implemented
- Approval: approved-by: user, 2026-12-20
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
  `wss://<host>:<wsPort>/api/v2/channels/samsung.remote.control` (per-TV setting `ws-port`,
  default 8002) with `name`
  set to the base64 of `TV Agent` and, when a token is stored for the TV, `token=<token>`.
- **TV-PAIR-R2** When the TV sends `ms.channel.connect` with `data.token`, the client shall store
  the token for that TV id, replacing any older one, before it reports success.
- **TV-PAIR-R3** If the TV sends `ms.channel.unauthorized` or closes the connection before
  `ms.channel.connect` (Close frame or a dropped connection), or lets the client in without
  ever issuing a token, then the client shall report `UNAUTHORIZED` with the hint to accept the
  prompt on the TV or allow "TV Agent" in Device Connection Manager.
- **TV-PAIR-R4** If no `ms.channel.connect` arrives within the pairing timeout (default 30 s,
  setting `tv-agent.pairing-timeout`), then the client shall close the connection and report `TIMEOUT`, saying that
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
  `TIMEOUT` or `UNREACHABLE` (also `CERTIFICATE_CHANGED` per R6, and `NOT_STARTED` when the
  configuration has problems or no TV matches, as `tv_status` does per FND-MCP-R4/R5).
- **TV-PAIR-R8** While no token is stored for a TV, every tool that needs the channel shall
  return `NOT_PAIRED` (telling Claude to call `tv_pair` first) instead of opening a connection.
- **TV-PAIR-R9** `tv_status` shall report `paired: true|false` for each TV from the token store,
  without opening a WebSocket (TV-STATUS-R6 stays true). When the token store cannot be read for
  a TV, `paired` is left out for that TV and the rest of the status is still reported.
- **TV-TOKEN-R1** The token store shall keep one file per TV id in `TV_AGENT_HOME/secrets/`
  (`tv-<id>.token`, Java properties `token` and `certificate-sha256`; the prefix keeps TV files
  apart from other secrets such as ADR-0006's `tmdb.token`), created with owner-only
  permissions where the file system supports POSIX permissions.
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
- **AC4** (TV-PAIR-R8): with no token, the channel gate that every channel-using tool goes
  through (`TvChannels.open`) returns `NotPaired` and the fake TV sees no WebSocket connection.
  Each channel tool's own spec tests its `NOT_PAIRED` result (F-TV-003 AC4, F-TV-006, 007, 008).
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
- Q2 (decided by the user, 2026-12-20): the fake TV's TLS WebSocket server is JDK only. It is a
  small RFC 6455 server on `SSLServerSocket` in `tv-fake`, with a test certificate made with
  `keytool` at test start. No new dependency; FND-FAKE-R6 is unchanged.
- Q4: After the spike, the TV may already know the client name `TV Agent`. With "Access
  Notification: First Time Only" it may then grant a token without a prompt. AC6 records
  whatever happens (DEV-PAIR-R2 shows the behaviour first). Answered 2026-12-20 (AC6,
  `docs/device/qn85c.md`): the spike had not run, and the first `tv_pair` without a token showed
  the prompt; the user pressed Allow.
- Q3 (answered 2026-12-20): custom trust in `java.net.http` works without a global
  hostname-verification switch. A per-connection `X509ExtendedTrustManager` that checks the
  fingerprint is also responsible for host-name checks and skips them; the pairing tests connect
  to `127.0.0.1` with a `CN=SmartViewSDK` certificate, and default trust in the same JVM still
  rejects it. A read-only HTTPS `GET` on the QN85C's port 8002 with such a trust manager got
  HTTP 200 over TLSv1.3 (`docs/device/qn85c.md`).

- Q5: When a stored token has been revoked on the TV (Device Connection Manager), does a channel
  connection with that token show the prompt again? If it does, a channel tool could cause a
  prompt that nobody announced (Context). The code waits 5 s and closes; the user's AC6 session
  can check it by deleting "TV Agent" on the TV and calling `tv_pair` without `reset`. (device)
  Answered 2026-12-21 (`docs/device/qn85c.md`, "AC6 repeated, and Q5"): yes, with Access
  Notification read by the user as "Off" (read after AC6, before this step). With the revoked
  token the TV showed the prompt again, and after Allow it sent a token in `ms.channel.connect`,
  which replaced the stored one (R2). Inferred from the code, not observed: a channel tool that
  runs after a revocation would show a prompt nobody announced, then return `TIMEOUT` after its
  5 s connect deadline and close the connection. Whether the prompt stays on the screen was not
  checked. See Q6.
- Q6: how channel tools handle a stored token that the TV has revoked. R8 covers only a missing
  token, so the Context goal (no surprise prompt) is not met after a revocation. The 5 s connect
  deadline is a code constant (`TvClientConfiguration`), not a requirement or a setting.
  Decided and approved by the user, 2026-12-21, specified in F-TV-003 (TV-REVOKE-R1..R3), the
  first channel tool; this feature stays `done`:
  - The WebSocket opens but a stored token does not get in within 5 s: the channel gate deletes
    the pairing and returns `NOT_PAIRED`, with a hint that a prompt may be on the screen and
    that `tv_pair` pairs again. The deadline stays 5 s.
  - The TV refuses it (`ms.channel.unauthorized`, or the connection closes before
    `ms.channel.connect`, as TV-REVOKE-R3 defines it): the gate deletes the pairing too, and the
    result stays `UNAUTHORIZED` with a hint naming `tv_pair`.
  - `tv_pair` is unchanged: its refusals keep the stored pairing (AC2).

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

- 2026-12-21: Q6 decided and approved by the user; specified in F-TV-003 (TV-REVOKE-R1..R3).
  No change to this feature's requirements.
- 2026-12-21: AC6 repeated with the user at the QN85C (2026-12-20 23:57): prompt, Allow,
  `PAIRED`; the second `tv_pair` without `reset` connected silently. Q5 answered: a revoked token
  brings the prompt back (`docs/device/qn85c.md`, "AC6 repeated, and Q5"). Q6 added. No
  requirement changes: handling a revocation in channel tools changes behaviour, so it waits for
  the user's decision.
- 2026-12-20: AC6 passed on the QN85C (`docs/device/qn85c.md`, "Pairing with `tv_pair`"):
  prompt, Allow, `PAIRED`; the second `tv_pair` without `reset` connected with the stored token
  and the user saw no prompt. Q4 answered. No change to requirements or the fake TV.
- 2026-12-20: implemented (AC1–AC5 automated; AC6 waits for the user at the TV). Changes from the
  independent review, with the reasons:
  - R3 now names the dropped connection and a grant without a token. Both end before the client
    has a token, so neither can count as paired; otherwise R8 would let tools connect without a
    token and risk a prompt.
  - R7 names the two extra outcomes the tool needs (`CERTIFICATE_CHANGED` from R6, `NOT_STARTED`
    like `tv_status`).
  - R9 says what happens when the store cannot be read.
  - R1, R4 and TOKEN-R1 name the settings and the file (`tv-` prefix, to avoid a clash with
    `tmdb.token`).
  - AC4 is checked at the channel gate, because no channel tool exists yet; F-TV-003 AC4,
    TV-BROWSER-R4, TV-TEXT-R4 and TV-APPID-R4 test the tools.
  - Q3 answered, Q5 added.
  - An earlier draft of this line said that samsungtvws handles an `ms.channel.timeOut` event.
    That was wrong: its `event.py` has no such event, and any event other than connect or
    unauthorized fails its handshake. The mapping was removed; the deadline alone gives `TIMEOUT`.
  - A token the TV renews on a later connection (samsungtvws stores `data.token` whenever present)
    replaces the stored one.
- 2026-12-20: approved by the user; Q2 decided: JDK-only WebSocket server in the fake.
- 2026-12-20: Q2 now names FND-FAKE-R6 and ADR-0008; added Q4, because the spike token is kept
  apart (F-DEV-001) and the TV may remember the client name.
- 2026-12-20: created (draft).
