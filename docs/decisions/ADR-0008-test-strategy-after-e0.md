# ADR-0008: Test strategy after E0 (supersedes ADR-0005)

- Status: accepted (records how E0 implemented ADR-0005; no change of direction)
- Date: 2026-12-20
- Deciders: agent (the user was told at the end of session 1)

## Context

ADR-0005 set the test strategy before any code existed. Implementing E0 changed two details, and
a third was left open in a way that read as already decided:

- The stdio integration tests use a small raw JSON-RPC client
  (`mcp-server/src/test/java/dev/tvagent/mcp/testsupport/StdioMcpSession.java`) instead of the MCP
  Java SDK client. The raw client sees every stdout line, so a test can fail on any line that is
  not JSON-RPC. That check is the main purpose of these tests.
- `scripts/verify` runs `./gradlew build`. That is `check` plus the jar, and `init` and the
  Claude Desktop snippet need the jar (FND-BUILD-R3).
- ADR-0005 said the fake TV's WebSocket channel uses "the smallest test-only library". F-FND-002
  (FND-FAKE-R6) then made the fake JDK-only, and the F-TV-001 draft proposes JDK-only for the
  WebSocket channel too.

## Decision

Items 2, 4, 5 and 6 of ADR-0005 stay as they were. Items 1, 3 and 7 now read:

1. `tv-fake`: an in-process fake TV, started per test on ephemeral ports, that records every
   request. HTTP endpoints (REST, DIAL) use the JDK `HttpServer`. The TLS WebSocket channel is
   added by F-TV-001. That spec decides between a JDK-only server and a test-only library
   (F-TV-001 Q2); if a library is chosen, FND-FAKE-R6 changes in the same commit.
3. MCP integration tests start the built jar with config pointing at `tv-fake`, speak JSON-RPC
   over stdio through the test's own client, call tools, and fail on any non-protocol line on
   stdout.
7. `scripts/verify` = `./gradlew build`: compile, all tests, repo checks and the jar. The target
   is under one minute on a warm machine; measured at 1 s warm and 11 s for a full rerun on
   2026-12-20.

## Alternatives

- The MCP Java SDK client in tests: less code to own, but it may skip or only log lines that
  are not JSON-RPC, which would hide exactly the failure these tests exist to catch.
- `./gradlew check` plus a separate jar step: two commands where one is enough.

## Consequences

The raw client has to follow MCP protocol changes by hand. It covers `initialize`, `tools/list`
and `tools/call`. If a feature needs more of the protocol, extend the client, or use the SDK
client next to it for that test only.
