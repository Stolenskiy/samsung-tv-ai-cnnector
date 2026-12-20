# Progress

## Current state

Rewritten by every session. Last update: 2026-12-20 (session 1, kickoff, in progress).

- Works: nothing runnable yet. Vision, architecture and ADR-0001..0007 are approved by the user;
  the repository layout, backlog, agent instructions, scripts and skills exist.
- Broken: the build does not exist yet (no Gradle wrapper or modules), so `scripts/verify.sh`
  fails until F-FND-001 lands.
- In progress: E0 foundation (F-FND-001..005), specs being written in session 1.
- Needs the user: approve the E0 specs.
- Next: finish E0 in session 1; then F-DEV-001 (on-device spike) when the user is next to the
  QN85C, otherwise F-TV-001 (pairing, automated part against the fake TV).

## Session log

Newest first, 3–6 lines per session.

### 2026-12-20, session 1 (kickoff)

- Interview: Windows/macOS/Linux, Gradle + JDK 25 (installed Temurin 25.0.5.1 on the owner's Mac),
  three TVs found on the LAN (QN85C is the bedroom default), jar now and Docker later (stage 3),
  TMDB deferred, no Russian-language content, commits to `main`.
- Read-only probes recorded in `docs/device/`: REST and DIAL answer on all TVs; browser id
  `org.tizen.browser` is 404 on the QN85C; REST `visible` flag may mark the foreground app.
- Wrote vision, architecture overview, ADR-0001..0007, layout, backlog (38 features), AGENTS.md,
  skills, spec-reviewer.
