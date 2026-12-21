# Progress

## Current state

Rewritten by every session. Last update: 2026-12-21 (end of session 2, F-TV-001 device check).

- Works: E0 is done (F-FND-001..005). F-TV-001 is done: AC6 confirmed by the user at the QN85C
  on 2026-12-20 and again in session 2. The QN85C is paired (`tv_status`: `paired: true`).
  Pairings live in `TV_AGENT_HOME/secrets/tv-<id>.token`, which agents must not read.
  `./scripts/verify.sh` is green with 92 tests.
- Broken: no failing check. Two gaps found in session 2 (`docs/device/qn85c.md`, "AC6
  repeated, and Q5"):
  - A token revoked on the TV brings the prompt back (spec Q5). By the code, a channel tool would
    then show an unannounced prompt and return `TIMEOUT` after 5 s. Fix approved for F-TV-003
    (TV-REVOKE-R1..R3, 2026-12-21): the channel gate deletes a pairing that the TV does not let
    in within 5 s (`NOT_PAIRED`), or when the connection ends before `ms.channel.connect`
    (`UNAUTHORIZED`: unauthorized event, Close frame or drop).
  - The server ignores `notifications/cancelled`, so a cancelled `tv_pair` holds the connection
    for up to 30 s. Tracked as F-TV-011 (planned, after F-TV-010).
- Waiting for the user:
  - deleting the leftover `~/.tv-agent/secrets/qn85c.token` (agents must not touch `secrets/`);
  - the F-DEV-001 spike at the QN85C;
  - at the next visit: the Access Notification item, whether a prompt goes away when the
    connection closes (F-TV-003 Q3), what the TV sends when a prompt is denied (Q4), and the
    00:16:58 screen (not confirmed yet).
- Next:
  - If the user is at the TV: F-DEV-001 with the `on-device-check` skill. TV menus are in
    Ukrainian: give menu paths in Ukrainian.
  - Otherwise: F-TV-002 (Wake-on-LAN), then F-TV-004. F-TV-003, 005, 006 and 007 are unblocked
    (F-TV-001 is `done`); F-TV-003 includes the approved TV-REVOKE-R1..R3.

## Session log

Newest first, 3–6 lines per session.

### 2026-12-20/21, session 2 (F-TV-001 AC6 repeat, Q5)

- The 23:39 pairing was stored under the pre-review name `qn85c.token`; the rebuilt jar reads
  `tv-qn85c.token`, so AC6 ran again: 1st `tv_pair` `TIMEOUT` (user missed it), 2nd prompt +
  Allow, 3rd silent.
- Q5: after the user deleted "TV Agent" on the TV, `tv_pair` with the old token showed the prompt
  again and stored the token sent after Allow. Access Notification read as "Вимк."; Q6 added.
- A `tv_pair` cancelled in Claude Code ran on for 30 s on the server: F-TV-011 planned.
- Docs only: device log, specs F-TV-001 and F-TV-003, `features.json` (notes, F-TV-011).
- Two spec reviews; the first narrowed R3 to Close frames only, the fix restored the user's
  words (a drop deletes too). No code yet: F-TV-003 waits for the next session.

### 2026-12-20, session 1 (continued: F-FND-004 Q1, F-TV-001)

- F-FND-004 Q1: the server reads `config.yml` itself (ADR-0009). Bad YAML or wrong types are
  reported by `tv_status` instead of stopping the server.
- F-TV-001 is implemented against the fake TV: JDK-only RFC 6455 server over TLS with `keytool`
  certificates, a scoped `X509ExtendedTrustManager` (Q3 answered), token store, `tv_pair`.
- A read-only HTTPS GET on the QN85C's port 8002 showed that JDK 25 accepts its TLS (TLSv1.3,
  RSA leaf, chain of 2). A test that logged the token on purpose turned both AC5 tests red.
- The spec review found gaps: a grant without a token counted as paired, an untested close path,
  the AC5 scan was too narrow, and a name clash with `tmdb.token`. All are fixed, and my unchecked
  `ms.channel.timeOut` claim is gone (samsungtvws has no such event).

### 2026-12-20, session 1 (kickoff)

- E0 implemented and verified. F-FND-005 passed in Claude Code CLI, which the user accepted for
  stage 1. The user approved F-DEV-001 and F-TV-001..009. The spec review led to these fixes: one bad host no longer fails `tv_status`; a stray
  `./application.yml` can no longer break stdout; the spec text now matches the code.
- Drafted F-DEV-001 (spike matrix) and F-TV-001..009 (E1); added F-TV-010 (vision success
  criteria 1 and 4) and ADR-0008 (test strategy as built) after the fresh-agent check. More read-only probes found that the
  QN85C browser id is `3202010022079` and that the DIAL `Application-URL` is `/ws/app/`.
- Interview: Windows/macOS/Linux, Gradle + JDK 25 (installed Temurin 25.0.5.1 on the owner's Mac),
  three TVs found on the LAN (QN85C is the bedroom default), jar now and Docker later (stage 3),
  TMDB deferred, no Russian-language content, commits to `main`.
- Read-only probes recorded in `docs/device/`: REST and DIAL answer on all TVs; browser id
  `org.tizen.browser` is 404 on the QN85C; REST `visible` flag may mark the foreground app.
- Wrote vision, architecture overview, ADR-0001..0007, layout, backlog (38 features), AGENTS.md,
  skills, spec-reviewer.
