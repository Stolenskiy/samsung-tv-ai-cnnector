# F-FND-004: stdio MCP server skeleton with `tv_status` for several TVs

- Status: implemented
- Approval: approved-by: user, 2026-12-20
- Epic: E0-foundation · Depends on: F-FND-002
- Parent docs: `docs/product/vision.md` (S5, S7, C3, C5, C7), ADR-0003, ADR-0006, ADR-0007,
  `docs/device/qn85c.md`

## Context

The walking skeleton: Claude Desktop starts the jar, the server speaks MCP over stdio and offers
one read-only tool, `tv_status`, which tells Claude which configured TVs answer on the network and
what they are. It establishes configuration (several TVs, `TV_AGENT_HOME`), logging away from
stdout, the `tv` selection rule used by every later tool, and the outcome style of `tv-client`.

`GET http://<tv>:8001/api/v2/` answers without authentication and without a prompt on all three
TVs in the house (measured 2026-12-20); the QN85C once returned an empty body, so one retry is
part of the probe.

## Requirements

Server:

- **FND-MCP-R1** When started as `java -jar tv-agent.jar`, the server shall serve MCP over stdio
  with server name `tv-agent` and the build version.
- **FND-MCP-R2** The server shall write only MCP JSON-RPC messages to stdout; logs shall go to
  stderr and to `TV_AGENT_HOME/logs/tv-agent.log`; the Spring banner shall be off.
- **FND-MCP-R3** The server shall read TVs from `TV_AGENT_HOME/config.yml` (`TV_AGENT_HOME` from
  the environment, default `<user home>/.tv-agent`), let environment variables override values,
  and start normally when the file does not exist.
- **FND-MCP-R4** If the configuration is invalid (malformed YAML, a value of the wrong type in
  the file or an environment variable, duplicate ids, missing id or host, a `rest-port` outside
  1–65535, more than one default), then the server shall still start and every TV tool shall
  return the configuration problems instead of acting. A problem names the setting or the file
  line.
- **FND-MCP-R5** When a TV tool receives a `tv` argument, the server shall resolve it, ignoring
  case, by id, then name, then room alias; if nothing matches, it shall return an error that
  lists the configured TVs (id, name, rooms); if the first level that matches finds several TVs
  (for example a shared room alias), it shall return an error asking for the TV id.
- **FND-MCP-R6** When a TV tool other than `tv_status` receives no `tv` argument, the server shall
  use the TV marked `default`, or the only TV when exactly one is configured; otherwise it shall
  return an error asking which TV to use. (No such tool exists in E0; the rule lives in
  `TvRegistry` and is unit-tested now.)

`tv_status` tool:

- **TV-STATUS-R1** `tv_status` shall take an optional `tv` argument; without it, it shall report
  every configured TV, with it only the resolved TV.
- **TV-STATUS-R2** For each reported TV the result shall contain: id, name, rooms, whether it is
  the default, `reachable`, and when reachable the model name, model code, TV name, OS, API
  version, power state, network type, token-auth support and the response time in milliseconds.
  The TV name is reported with basic HTML entities decoded (some TVs send `55&quot; Neo QLED`).
- **TV-STATUS-R3** The server shall consider a TV reachable when
  `GET http://<host>:<restPort>/api/v2/` (default port 8001) returns 200 with a device JSON within
  the timeout (default 3 s, configurable); after a failed attempt (empty body, I/O error, other
  status or not a device JSON) it shall retry once.
- **TV-STATUS-R4** If a TV does not answer (refused, timeout, unexpected body), then `tv_status`
  shall report it unreachable with the reason and a hint (TV off or in deep standby, wrong
  address, different subnet) and still return results for the other TVs.
- **TV-STATUS-R5** `tv_status` shall probe several TVs in parallel, so the call takes about one
  timeout (plus one retry) regardless of the number of TVs.
- **TV-STATUS-R6** `tv_status` shall only send the `GET` above: no WebSocket connection, no
  pairing prompt, no change on the TV.
- **TV-STATUS-R7** When no TVs are configured, `tv_status` shall say so and name the config file
  path and the README section that explains it.

## Acceptance criteria

- **AC1** (FND-MCP-R1, R2): the built jar, started by an MCP client over stdio with config
  pointing at a fake TV, completes `initialize`, lists `tv_status`, answers a call, and stdout
  contains only valid JSON-RPC lines.
- **AC2** (FND-MCP-R3, R4): no config file → starts, `tv_status` explains (TV-STATUS-R7); config
  with two defaults → starts, `tv_status` returns the problem.
- **AC3** (FND-MCP-R5, R6): `TvRegistry` resolves "QN85C", "спальня" and "Bedroom" to the same TV;
  "kitchen" fails with the list; default rule as specified.
- **AC4** (TV-STATUS-R2, R3): against a fake TV with configured model, the result contains the
  fields; an empty body once then JSON → reachable after the retry.
- **AC5** (TV-STATUS-R4, R5): one fake online, one offline, one delayed past the timeout → two
  unreachable with reasons, one reachable, total time below 2 × timeout + 1 s.
- **AC6** (TV-STATUS-R6): the fake's request log contains only `GET /api/v2/`.
- **AC7** (live, read-only): with the owner's `config.yml`, `scripts/init.sh` shows `qn85c`
  reachable with model TQ65QN85CATXXC (agent check, no user action).

## Out of scope

- Pairing state in `tv_status` (added by F-TV-001), power-on (F-TV-002), discovery (F-TV-009).
- HTTPS on 8002 for status (HTTP 8001 is enough for read-only info).
- Request logging to the database (F-MEM-001).

## Open questions

- Q1 (decided by the user, 2026-12-20): malformed YAML and values of the wrong type are reported
  by the tools like the other problems; the server no longer fails to start (ADR-0009).

## Verification

- Automated: `./gradlew :tv-client:test :mcp-server:test`
- Live (agent, read-only): `./scripts/init.sh` with the owner's config.

## Plan

1. `tv-client`: `TvTarget`, `DeviceInfo`, `StatusProbe` with outcome values, tests against the
   fake TV.
2. `mcp-server`: Spring Boot app, stdio starter, logging config (stderr + file), banner off.
3. Configuration binding and validation (`TvAgentProperties`), `TvRegistry` with resolution
   rules and tests.
4. `tv_status` tool with parallel probes and tests.
5. stdio integration test against the built jar, including the stdout check.
6. Write the owner's `~/.tv-agent/config.yml` (outside the repo) and run the live check.

## Changelog

- 2026-12-20: FND-MCP-R4 extended to malformed YAML and wrong types (the user decided Q1: "виправи", approved-by: user). `config.yml` is now read by `TvAgentConfigLoader` instead of `spring.config.import` (ADR-0009); tests `TvAgentConfigLoaderTest` and `StdioServerTest`.
- 2026-12-20: implemented; verify green.
- 2026-12-20: refinements after the spec review, matching the implementation: R2 (decoded TV
  name), R3 (retry after any failed attempt), R4 (`rest-port` range; YAML and type errors are not
  covered, Q1), R5 (ambiguous match asks for the id). A malformed host is reported for that TV
  only (TV-STATUS-R4), and the server ignores `application.yml` files in its working directory
  (FND-MCP-R2).
- 2026-12-20: the live check showed that the 2024 and 2025 models return the TV name
  HTML-escaped (`55&quot; Neo QLED`); TV-STATUS-R2's TV name is now decoded (basic entities).
  AC7 passed: `qn85c` reachable as TQ65QN85CATXXC; the other two TVs reachable too.
- 2026-12-20: approved by the user.
- 2026-12-20: created (draft).
