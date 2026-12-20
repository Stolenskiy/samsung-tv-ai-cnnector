# F-TV-009: Discover Samsung TVs on the LAN (SSDP)

- Status: approved
- Approval: approved-by: user, 2026-12-20
- Epic: E1-tv-control · Depends on: F-FND-004
- Parent docs: `docs/product/vision.md` (S7, S9; C4, C7), ADR-0006

## Context

The house has three TVs, and stage 3 users must set up their own without reading router pages.
On 2026-12-20 the three TVs were found by SSDP and confirmed with `GET /api/v2/`
(`docs/device/`). Samsung TVs answer SSDP searches for their DIAL service
(`urn:dial-multiscreen-org:service:dial:1`, Application-URL header seen on the QN85C) and, per
community integrations, for `urn:samsung.com:device:RemoteControlReceiver:1` (hypothesis).

## Requirements

- **TV-DISCO-R1** The MCP tool `tv_discover` shall send SSDP `M-SEARCH` requests to
  `239.255.255.250:1900` for both search targets above on every up, multicast-capable IPv4
  interface, and collect answers for 3 s (configurable).
- **TV-DISCO-R2** For each answering address, the server shall call `GET /api/v2/` and keep only
  devices whose device info says they are Samsung TVs; it shall return model name, TV name, host,
  `wifiMac` and whether the TV is already configured (same host or same MAC).
- **TV-DISCO-R3** For TVs not yet configured, the result shall include a ready `config.yml`
  snippet (id suggested from the model, host, mac) and the config file path.
- **TV-DISCO-R4** Discovery shall be read-only: SSDP and `GET` only, no WebSocket, no prompt.
- **TV-DISCO-R5** Discovered addresses and MACs shall appear only in the tool result, never in
  log lines at INFO level or above.

## Acceptance criteria

- **AC1** (TV-DISCO-R1, R2): an in-process SSDP responder on loopback plus the fake TV are found;
  a responder whose `/api/v2/` is not a Samsung TV is dropped.
- **AC2** (TV-DISCO-R2, R3): one fake configured and one not → `configured: true/false`, snippet
  only for the second.
- **AC3** (TV-DISCO-R4, R5): the fake logs only `GET`; INFO logs contain no address of the fake.
- **AC4** (on device, read-only): `tv_discover` lists the three TVs in the house with model names.

## Out of scope

- Discovery from inside Docker Desktop (multicast does not cross its NAT; E8 documents it).
- mDNS, router queries, port sweeps.

## Open questions

- Q1: Which search target do all three TVs answer? (read-only check, agent; no user action)
- Q2: Can the SSDP test run on loopback on every OS (multicast on loopback is off on some
  systems)? If not, the responder is reached by unicast in the test. (implementation)

## Verification

- Automated: `./gradlew :tv-client:test --tests '*Discovery*' :mcp-server:test --tests '*TvDiscover*'`
- On device (read-only, agent): AC4.

## Plan

1. SSDP search and response parsing in `tv-client`, with a test responder.
2. Device-info filter and the config snippet; `tv_discover`; read-only AC4.

## Changelog

- 2026-12-20: approved by the user.
- 2026-12-20: verification also runs the MCP tool's tests in `mcp-server`.
- 2026-12-20: created (draft).
