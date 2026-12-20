# F-FND-005: Register the server in Claude Desktop

- Status: implemented
- Approval: approved-by: user, 2026-12-20
- Epic: E0-foundation · Depends on: F-FND-004
- Parent docs: `docs/product/vision.md` (stage 1, C7), ADR-0003, ADR-0007

## Context

Claude Desktop starts local stdio servers from `claude_desktop_config.json` with an absolute
command path and arguments, from an arbitrary working directory. The user should not have to work
out the paths: a Gradle task prints the entry, and a smoke check proves the jar works over stdio
before the user touches Claude Desktop.

## Requirements

- **FND-REG-R1** `./gradlew :mcp-server:claudeDesktopConfig` shall print a JSON object
  `{"mcpServers": {"tv-agent": {...}}}` whose `command` is the absolute path of the Java 25
  toolchain's `java` executable and whose `args` are `-jar` and the absolute jar path, correctly
  escaped for the current OS.
- **FND-REG-R2** `./gradlew :mcp-server:smoke` shall start the jar over stdio with an MCP client,
  complete `initialize`, list tools, call `tv_status` with the user's real configuration, print
  the result to the console, and fail if the handshake fails, `tv_status` is missing, or stdout
  carries anything that is not JSON-RPC.
- **FND-REG-R3** The jar shall run from any working directory without command-line options or
  environment variables.
- **FND-REG-R4** `README.md` shall describe registration for macOS and Windows (config file
  location, merging the entry, full restart, where logs are) and for Claude Code
  (`claude mcp add`).
- **FND-REG-R5** The smoke task shall print the server's startup time (process start to
  `initialize` response) so it can be tracked against ADR-0003.

## Acceptance criteria

- **AC1** (R1): the printed JSON parses; `command` points to an existing file; the jar path exists.
- **AC2** (R2, R3, R5): `scripts/init.sh` from the repository root and the smoke task started with
  a different working directory both succeed and print the `tv_status` result and the startup
  time.
- **AC3** (R4): README contains the steps.
- **AC4** (on device): in Claude Desktop (after a restart) or in Claude Code (`claude mcp add`,
  new session), the user sees `tv-agent` with `tv_status`, asks for the TV status and gets the
  QN85C model and reachability. Passed in Claude Code CLI on 2026-12-20.

## Out of scope

- Editing `claude_desktop_config.json` automatically (it holds the user's other servers; the user
  merges the entry).
- Claude Desktop on Linux (no official build confirmed; Claude Code covers Linux for now).

## Open questions

- None.

## Verification

- Automated: `./scripts/init.sh`
- On device: AC4, recorded in `PROGRESS.md` and this changelog (client behaviour, not a TV
  fact).

## Plan

1. Shared stdio MCP client helper in `mcp-server` test sources (used by the integration test and
   the smoke check).
2. `smoke` and `claudeDesktopConfig` Gradle tasks.
3. README section; run init; ask the user for AC4.

## Changelog

- 2026-12-20: the user decided that a check in Claude Code CLI is enough for AC4 in stage 1 (approved-by: user). The CLI check above passed, so the feature is done. The Claude Desktop steps stay in the README.
- 2026-12-20: confirmed by the user in Claude Code CLI v2.1.353, registered with `claude mcp add` at local scope. Asked "Який стан телевізора в спальні?", Claude called `tv_status` and answered: QN85C 65" (`TQ65QN85CATXXC`), default TV, power on, Wi-Fi, 49 ms, Tizen API 2.0.25, token auth supported. This proves the server works with a real Claude client. AC4 (Claude Desktop) stays open.
- 2026-12-20: implemented; AC1-AC3 verified (snippet parses and its paths exist; smoke passes from another working directory). AC4 waits for the user.
- 2026-12-20: approved by the user.
- 2026-12-20: created (draft).
