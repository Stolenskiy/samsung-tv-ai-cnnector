# Progress

## Current state

Rewritten by every session. Last update: 2026-12-20 (end of session 1, kickoff).

- Works: E0 is done. `./scripts/verify.sh` is green, with 52 tests: about 1 s warm and 11 s on a
  full rerun without the build cache. `./scripts/init.sh` builds `mcp-server/build/libs/tv-agent.jar`
  (stdio MCP server, tool `tv_status`, read-only, several TVs). It starts in about 1.2 s and its
  smoke check reached all three TVs in the house. The Stop hook is registered.
- Broken: nothing known.
- Waiting for the user:
  1. F-FND-005 AC4 (`awaiting-device-check`): add the snippet that `./scripts/init.sh` prints to
     Claude Desktop, restart it, ask for the TV status, and confirm the QN85C model appears.
     Already confirmed in Claude Code CLI on 2026-12-20 (spec changelog), not yet in Desktop.
  2. Approve the drafts F-DEV-001 and F-TV-001..009 (F-TV-001 Q2: whether the fake TV's TLS
     WebSocket server is JDK-only or a test library).
  3. Say when they are next to the QN85C for the spike.
- Next:
  - If the user approved F-DEV-001 and is next to the TV: run the spike with the
    `on-device-check` skill. First do the "Agent" list under "Preconditions" in
    `docs/specs/device-spike/F-DEV-001-qn85c-test-matrix.md`: write and commit
    `tools/device-spike/TvWs.java`.
  - Otherwise: get F-TV-001 approved, then implement its automated part against the fake TV.
    E1 features can be built before the spike; their on-device checks then wait in
    `awaiting-device-check`.
  - Mark F-FND-005 `done` as soon as the user confirms AC4.
- Open: F-FND-004 Q1 (should YAML and type errors in `config.yml` be reported by the tools?
  Today the server fails to start and `init.sh` shows the error).

## Session log

Newest first, 3–6 lines per session.

### 2026-12-20, session 1 (kickoff)

- E0 implemented and verified (F-FND-001..004 `done`, F-FND-005 waits for the Claude Desktop
  check). The spec review led to these fixes: one bad host no longer fails `tv_status`; a stray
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
