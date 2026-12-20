# Progress

## Current state

Rewritten by every session. Last update: 2026-12-20 (end of session 1, kickoff + F-TV-001).

- Works: E0 is done (F-FND-001..005). F-TV-001 is implemented: tool `tv_pair`, `paired` in
  `tv_status`, pairings in `TV_AGENT_HOME/secrets/tv-<id>.token` (owner-only), TV certificate pinned
  per connection (trust on first use), `TvChannels` as the only gate to the remote channel. The
  fake TV serves a JDK-only TLS WebSocket channel. `./scripts/verify.sh` is green with 85 tests.
- Broken: nothing known.
- Waiting for the user, at the QN85C: F-TV-001 AC6 (accept the "TV Agent" prompt once; a second
  `tv_pair` must connect without a prompt), and the F-DEV-001 spike.
- Next:
  - If the user is at the TV: F-TV-001 AC6 with the `on-device-check` skill. Announce the prompt
    first. Run `tv_pair` through the jar or Claude Code with the real config. The token goes to
    `~/.tv-agent/secrets/tv-qn85c.token`, which agents must not read. Spec Q5 (revoked token)
    can be checked in the same visit. Then F-DEV-001.
  - Otherwise: F-TV-002 (Wake-on-LAN), then F-TV-004. F-TV-003, 005, 006 and 007 wait until
    F-TV-001 is `done`.

## Session log

Newest first, 3–6 lines per session.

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
