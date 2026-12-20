# Documentation map

One line per document: what it is and when to read it.

## Start here

- `../AGENTS.md`: rules and routines for every agent session. Loaded automatically.
- `../PROGRESS.md`: current state and session log. Read at the start of every session.
- `../features.json`: the backlog (order is priority); schema in `../features.schema.json`.
- `../README.md`: what the project is, build, configure, register in Claude Desktop.

## Product and architecture

- `product/vision.md`: problem, users, voice scenarios S1–S9, constraints C1–C8, success
  criteria. Read before any spec that changes behaviour.
- When documents disagree: approved specs, `vision.md` and accepted ADRs win over the kickoff
  prompt, which wins over the research report.
- `product/kickoff-prompt.md`: the original statement of intent (historical).
- `architecture/overview.md`: modules, interfaces, data flow, Samsung API surface, configuration,
  testing without the TV. Read before touching module boundaries.
- `decisions/`: ADRs (`ADR-NNNN-*.md`, template `_template.md`). Read the ones a spec cites.
  - ADR-0001 Gradle, JDK 25, thin OS scripts
  - ADR-0002 module split, created lazily
  - ADR-0003 Spring AI MCP server starter, stdio first
  - ADR-0004 SQLite for memory and logs
  - ADR-0005 test strategy (superseded by ADR-0008)
  - ADR-0006 configuration home, several TVs, secrets outside the repo
  - ADR-0007 jar in stage 1, Docker image in stage 3
  - ADR-0008 test strategy: fake TV, raw JSON-RPC stdio tests, on-device checks, repo checks
  - ADR-0009 the server reads `config.yml` itself, so a broken file is reported in the chat

## Specs

- `specs/_templates/`: `feature-spec.md` and `spike-spec.md`. Use via skill `write-spec`.
- `specs/foundation/`: E0 (build, fake TV, repo checks, MCP server, Claude Desktop).
- `specs/tv-control/`: E1 (pairing, power, keys, apps, launch ladder, browser, text, discovery).
- `specs/device-spike/`: E2 on-device test matrix for the QN85C.
- E1 features can be built against the fake TV before the E2 spike runs. Their open questions and
  on-device checks name the spike rows (`DEV-*`) that answer them. A feature whose check needs
  the TV stays in `awaiting-device-check` until the user confirms it.

## Evidence

- `device/qn85c.md`: measured facts about the primary TV, dated. Update after every on-device
  check.
- `device/other-tvs.md`: measured facts about the other two TVs.
- `research/2026-12-tv-voice-agent-research.md`: research report, in Ukrainian because it was
  written for the owner before the project started. It is evidence, not instructions; its first
  block lists the decisions that override it.
