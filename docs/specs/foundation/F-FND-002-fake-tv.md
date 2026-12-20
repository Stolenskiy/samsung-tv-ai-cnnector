# F-FND-002: Fake TV for tests (REST device info and app status)

- Status: implemented
- Approval: approved-by: user, 2026-12-20
- Epic: E0-foundation · Depends on: F-FND-001
- Parent docs: ADR-0005, `docs/device/qn85c.md` (measured response shapes)

## Context

Most sessions have no TV. The fake TV imitates the Samsung endpoints our client uses, on
ephemeral ports, so tests check the wire format. E0 needs only the REST part used by `tv_status`;
F-TV-001 adds TLS and the WebSocket channel, later features add DIAL and app launch.

Response shapes are taken from the QN85C on 2026-12-20 (`GET /api/v2/`,
`GET /api/v2/applications/{id}`), with fictional values.

## Requirements

- **FND-FAKE-R1** The fake TV shall start on an ephemeral port chosen by the OS, expose its host
  and port, and release the port when closed (`AutoCloseable`).
- **FND-FAKE-R2** When it receives `GET /api/v2/`, the fake shall return status 200 and a JSON
  body with the same structure as the real TV (top-level `device`, `id`, `isSupport` as a JSON
  string, `name`, `remote`, `type`, `uri`, `version`; `device` with at least `modelName`,
  `model`, `name`, `OS`, `PowerState`, `TokenAuthSupport`, `networkType`, `wifiMac`, `ip`,
  `type`, `firmwareVersion`). Values are configurable; defaults are fictional (documentation MAC
  and UUID ranges, no real identifiers).
- **FND-FAKE-R3** When it receives `GET /api/v2/applications/{id}` for a configured app, the fake
  shall return 200 with `id`, `name`, `running`, `version`, `visible`; for an unknown id it shall
  return 404 with `{"code":404,"message":"Not found error.","status":404}`.
- **FND-FAKE-R4** The fake shall support scripted faults per endpoint: delay before responding,
  HTTP 500, an empty 200 body for the next N requests (seen once on the QN85C), and "offline"
  (the port refuses connections).
- **FND-FAKE-R5** The fake shall record every request (method, path, query, headers, body) for
  assertions.
- **FND-FAKE-R6** The fake shall use only the JDK (`com.sun.net.httpserver`) and be used only as a
  test dependency of other modules.

## Acceptance criteria

- **AC1** (R1): two fakes started in one test get different ports; after `close()` the port
  refuses connections.
- **AC2** (R2): `GET /api/v2/` returns JSON whose `device.modelName` equals the configured value
  and whose `isSupport` parses as JSON.
- **AC3** (R3): configured app → 200 with fields; unknown → 404 body as specified.
- **AC4** (R4): delay, 500, empty-body-once and offline each observable from a plain
  `java.net.http.HttpClient`.
- **AC5** (R5): the request log lists the requests in order.

## Out of scope

- TLS on 8002, WebSocket channel, pairing prompt simulation (F-TV-001).
- DIAL endpoints and app launch (F-TV-005).
- Wake-on-LAN listener (F-TV-002).

## Open questions

- None.

## Verification

- Automated: `./gradlew :tv-fake:test`

## Plan

1. `FakeTv` with builder (device fields, apps), start/close, request log.
2. Device-info and app-status handlers with fault injection.
3. Tests for AC1–AC5.

## Changelog

- 2026-12-20: implemented; verify green.
- 2026-12-20: approved by the user.
- 2026-12-20: created (draft).
