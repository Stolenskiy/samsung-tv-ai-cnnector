# ADR-0002: Module split, created lazily

- Status: accepted (user reviewed the architecture, 2026-12-20)
- Date: 2026-12-20
- Deciders: agent (kickoff suggested the split; asks to confirm it in an ADR)

## Context

The kickoff suggests `tv-client`, `tv-fake`, `catalog`, `memory`, `mcp-server`. Repo checks must
run on every OS as part of verify. Empty modules add build time and reading cost for agents.

## Decision

- Modules now: `tv-client` (plain Java), `tv-fake` (test library), `mcp-server` (Spring Boot app),
  `repo-checks` (tests that validate the repository itself).
- `memory` (E4) is added by the first feature of its epic, with the same rule: plain Java, no
  Spring. `catalog` (TMDB) is added only if the user approves the deferred TMDB features.
- Dependency direction: `mcp-server` → libraries; libraries never depend on each other unless a
  spec says so; `tv-fake` is a test dependency only.
- Base package `dev.tvagent.<module>`.

## Alternatives

- Single module: simpler build, but the protocol code would drift into Spring and the fake TV
  would leak into production code.
- Creating all modules now: empty modules mislead later agents into thinking work exists.
- Repo checks as a Gradle plugin in `buildSrc`: slows every build configuration; a test module is
  enough.

## Consequences

`tv-client` can be reused by a future CLI or a different MCP transport without Spring. Adding a
module means editing `settings.gradle.kts`, `docs/architecture/overview.md` and this ADR's list.
