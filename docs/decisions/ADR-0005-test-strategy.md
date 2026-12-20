# ADR-0005: Test strategy: fake TV, stdio integration tests, on-device checks, repo checks

- Status: superseded by ADR-0008 (accepted 2026-12-20 after the user reviewed the architecture)
- Date: 2026-12-20
- Deciders: agent

## Context

Most sessions have no access to the TVs, and agents cannot see the screen. Specs are the source of
truth, so tests must trace to requirement IDs. stdout pollution breaks the stdio server silently.

## Decision

1. `tv-fake`: an in-process fake TV started per test on ephemeral ports. HTTP endpoints (REST,
   DIAL) use the JDK `HttpServer`; the WebSocket channel is added by the E1 pairing feature with
   the smallest test-only library that works (decided in that spec). The fake records every
   request so tests assert on what the client sent.
2. Unit and component tests: JUnit 5 and AssertJ; `tv-client` against `tv-fake`.
3. MCP integration tests: start the server (the built jar or the Spring context with stdio) with
   config pointing at `tv-fake`, connect with the MCP Java SDK client over stdio, call tools, and
   fail on any non-protocol output on stdout.
4. Traceability: test names or `@DisplayName` contain the requirement ID; production code has
   `// Implements: <ID>` at the implementing method.
5. On-device checks: prepared by the agent, run by the user, recorded with a date in
   `docs/device/qn85c.md` (skill `on-device-check`). A feature with an on-device check is not
   `passes: true` until the user confirms it in the session.
6. `repo-checks` (JUnit): `features.json` matches `features.schema.json`; every feature with status
   `spec-approved` or later points to an existing spec; every requirement ID in a test exists in a
   spec. JSON Schema validation uses `com.networknt:json-schema-validator`, test scope only.
7. `scripts/verify` = `./gradlew check` (build, all tests, repo checks); target under one minute
   on a warm machine.

## Alternatives

- Mocking the HTTP client instead of a fake server: faster to write but does not catch wire-format
  mistakes, which are the main risk with an undocumented protocol.
- Testing against the real TV in CI: impossible without hardware and would trigger pairing
  prompts.

## Consequences

The fake TV encodes our understanding of the protocol; when an on-device check disagrees, fix the
fake and the spec together and note it in the spec changelog.
