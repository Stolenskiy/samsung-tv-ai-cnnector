# Architecture overview

Status: approved-by: user, 2026-12-20. Decisions behind it are in `docs/decisions/`.

## Context

```mermaid
flowchart LR
  user((User voice/text)) --> app[Claude app<br/>Desktop now, mobile later]
  app -- "MCP over stdio (stage 1)<br/>Streamable HTTP + OAuth (stage 2)" --> srv[TV Agent MCP server<br/>Java, on the user's PC]
  srv -- "REST 8001/8002, WebSocket 8002,<br/>DIAL 8080, Wake-on-LAN UDP 9" --> tvs[(Samsung TVs<br/>home LAN)]
  srv -. "HTTPS (deferred, optional)" .-> tmdb[TMDB API]
  srv --- home[(TV_AGENT_HOME<br/>config, secrets, SQLite, logs)]
  app -- "own web search" --> web[(Web)]
```

Claude decides what to do; the server only offers tools, prompts and resources. The server never
calls Claude.

## Modules

| Module | Kind | Responsibility | Depends on |
|---|---|---|---|
| `tv-client` | plain Java library, no Spring | Samsung local API: device info, app status, launch ladder, remote keys, text input, browser, Wake-on-LAN; per-TV token store; TV TLS trust | JDK, Jackson |
| `tv-fake` | test library | In-process fake TV on ephemeral ports that imitates the endpoints `tv-client` uses, with scriptable behaviour (offline, slow, deny pairing) | JDK |
| `mcp-server` | Spring Boot app | MCP tools/prompts/resources, TV registry, configuration, request logging; wires the other modules | `tv-client`, later `catalog`, `memory` |
| `repo-checks` | tests only | Validates `features.json` against its schema, spec links and requirement IDs in tests | Jackson, JSON Schema validator |
| `catalog` (deferred) | plain Java library | TMDB search, details, recommendations and UA watch providers; created only if the user approves the TMDB features | JDK, Jackson |
| `memory` (E4) | plain Java library | Preferences, standing instructions, request log, feedback, imported history in SQLite | sqlite-jdbc |

`catalog` and `memory` are created when their epics start (ADR-0002). Libraries stay free of
Spring so they can be tested fast and reused by a future CLI.

## Interfaces between modules (target shape; specs refine names)

- `tv-client`
  - `TvTarget` (record): id, name, host, MAC, ports. Ports are configurable so tests can point at
    the fake TV.
  - `SamsungTvClient` per target: `deviceInfo()`, `appStatus(appId)`, `launch(app, options)`
    (the ladder with a status check after each step), `sendKeys(...)`, `sendText(text)`,
    `openBrowser(url)`, `powerOff()`.
  - `WakeOnLan`: `wake(mac, broadcastAddress)`.
  - `TokenStore`: `load(tvId)`, `save(tvId, pairing)`, where a pairing is the token plus the
    TV certificate's SHA-256; one file `tv-<id>.token` per TV under `TV_AGENT_HOME/secrets/`.
  - `RemoteChannel`: `pair(target, stored)` (may show the TV prompt) and `connect(target, stored)`,
    which returns `NotPaired` without opening a connection when nothing is stored.
  - Results are values with an explicit outcome (`OK`, `UNREACHABLE`, `UNAUTHORIZED`,
    `NOT_INSTALLED`, `TIMEOUT`, …) rather than exceptions, so MCP tools can explain failures to
    Claude in plain words.
- `mcp-server`
  - `TvRegistry`: the configured TVs; resolves the `tv` argument of a tool by id, name or room
    alias; without it uses the default TV.
  - `TvChannels`: the only way tools reach a TV's remote channel; pairing stores the result,
    every other use needs a stored pairing (`NOT_PAIRED` otherwise).
  - Tool classes per area (`TvStatusTools`, later `TvControlTools`, `CatalogTools`,
    `MemoryTools`) annotated with `@McpTool`; each tool call passes through one request-log
    interceptor (E4).
- `catalog` / `memory` expose plain Java interfaces; the MCP layer maps them to tool results.

## Main data flow (S1: "which subscription has <film>, open it")

1. Claude reads the user's subscriptions and region from the server (tool or resource) and finds
   where the title is available with its own web search. (If the deferred TMDB features are
   approved, `catalog_*` tools add structured search and UA providers.)
2. Claude applies the user's standing instructions (from a memory tool or prompt) to choose the
   service and language.
3. Claude calls `tv_power_on` if needed, then `tv_play` (Netflix: DIAL with the title ID;
   MEGOGO/Sweet.tv: launch the app, then type the title into its search).
4. The server logs every call; Claude asks the user to confirm what the TV shows when a result
   can't be checked through the API.

## Samsung local API surface used

| Purpose | Endpoint | Evidence |
|---|---|---|
| Device info (no auth, no prompt) | `GET http://<tv>:8001/api/v2/` or `https://<tv>:8002/api/v2/` | Measured on all three TVs, 2026-12-20 |
| App status | `GET http://<tv>:8001/api/v2/applications/{appId}` → `running`, `visible` | Measured on QN85C for Netflix and YouTube |
| Launch / close app | `POST` / `DELETE` same path | Library source; on-device check in E2 |
| Remote control, launch events, text input | `wss://<tv>:8002/api/v2/channels/samsung.remote.control?name=<base64>&token=<token>`; methods `ms.remote.control`, `ms.channel.emit` (`ed.apps.launch`), `SendInputString`/`SendInputEnd` | Library source (samsungtvws 3.0.7); first connection shows a pairing prompt |
| DIAL | `http://<tv>:8080/ws/app/<Name>` (the `Application-URL`; `/ws/apps/<Name>` answers the same), `GET` state, `POST` launch with body | `GET` measured for Netflix and YouTube on QN85C; `POST` in E2 |
| Browser | `ed.apps.launch` with the browser app id and the URL as `metaTag`; id `3202010022079` on the QN85C (`org.tizen.browser` is 404 there) | Id measured on QN85C; launch in E2 |
| Power on | Wake-on-LAN magic packet to the TV MAC, UDP 9, subnet broadcast | On-device check in E2 (the TVs are on Wi-Fi) |

The TVs present a TLS certificate (`CN=SmartViewSDK`, issued by the private "SmartViewSDK Root
Ceritificate Authority", valid to 2036) that no public trust store accepts. Trust is scoped to TV
connections only: trust on first use of the leaf certificate's SHA-256 fingerprint, recorded next
to the token, through a trust manager in the `SSLContext` of that one connection (F-TV-001,
TV-PAIR-R5). Certificate checking is never disabled globally, because the same JVM will talk to
other HTTPS services.

## Configuration and files (ADR-0006)

`TV_AGENT_HOME` (default `~/.tv-agent`, a volume in Docker) holds everything that is local:

| Path | Content | Secret |
|---|---|---|
| `config.yml` | TVs (id, name, room aliases, host, MAC, default), subscriptions, region | no |
| `secrets/` | pairing tokens per TV, TMDB token | yes (agents may not read it) |
| `data/` | SQLite database (E4) | personal |
| `logs/` | server log files | may contain titles |

The server reads `config.yml` itself and binds it with Spring's binder; environment variables
override any value, and a broken file is reported by the tools instead of stopping the server
(ADR-0009). Nothing in the repository contains real hosts, MACs or tokens.

## Logging

stdout belongs to the MCP protocol (C5). Logback writes to stderr and to
`TV_AGENT_HOME/logs/`. The Spring banner is off. A test starts the real jar over stdio and fails
if any non-protocol byte appears on stdout.

## Testing without the TV (ADR-0008)

- Unit and component tests run `tv-client` against `tv-fake` on ephemeral ports.
- MCP integration tests start the built jar with its config pointing at `tv-fake` and call tools
  over stdio with a raw JSON-RPC client that fails on any non-protocol stdout line.
- `repo-checks` keep the backlog, specs and tests consistent.
- Behaviour that only the real TV can show is an on-device check: the agent prepares it, the user
  runs it, the result goes to `docs/device/qn85c.md` (skill `on-device-check`).

## What changes in later stages

- Stage 2: add the WebMVC MCP starter with `spring.ai.mcp.server.protocol=STREAMABLE`, OAuth 2.0
  with PKCE, rate limiting and a tunnel. Tools stay the same. Only the MCP endpoint is public.
- Stage 3: a Docker image with `TV_AGENT_HOME` as a volume. On Linux it runs with host networking
  so Wake-on-LAN and SSDP discovery work; Docker Desktop on macOS/Windows may block broadcasts, so
  power-on may need the jar or an extra relay there (ADR-0007).
