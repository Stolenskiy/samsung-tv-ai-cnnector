# F-TV-002: Power on with Wake-on-LAN

- Status: implemented (AC4 on device pending)
- Approval: approved-by: user, 2026-12-21 (changes of 2026-12-21; first version 2026-12-20)
- Epic: E1-tv-control · Depends on: F-FND-004
- Parent docs: `docs/product/vision.md` (S5, S7; C7), ADR-0006, ADR-0007

## Context

"Turn on the TV" (S5). A TV in standby does not answer the local API, so the only way to wake it
from the PC is a Wake-on-LAN magic packet to its MAC address. All three TVs are on Wi-Fi
(`docs/device/`); Wi-Fi WoL depends on the TV setting "Power On with Mobile" and may not work
from deep standby (hypothesis; DEV-POWER-R3, R4). WoL broadcasts do not leave Docker Desktop's
network on macOS and Windows (ADR-0007), so this feature targets the jar.

A TV that answers the REST API is not necessarily on. On 2026-12-21 at 19:09 and 19:10 a
read-only `GET /api/v2/` on the QN85C's port 8001 got HTTP 200 with the device info and
`PowerState: ""` while the user confirmed the TV was in standby (turned off with the remote; how
long it had been off is not known). When it was on, on 2026-12-20, the same field was `on`
(`docs/device/qn85c.md`). So the tool decides "on" by `PowerState`, not by an answer.

## Requirements

- **TV-WOL-R1** The client shall send a magic packet (6 bytes `0xFF`, then the MAC 16 times)
  over UDP to port 9 of the TV's broadcast address, three times 100 ms apart.
- **TV-WOL-R2** The broadcast address shall be configurable per TV (`wol-broadcast`), default
  `255.255.255.255` until DEV-POWER-R3 shows which address works. A value that is not an IPv4
  address in dotted form (`a.b.c.d`) is a configuration problem (FND-MCP-R4).
- **TV-WOL-R3** The MCP tool `tv_power_on` (optional `tv`) shall first probe device info once;
  when the TV answers with `PowerState` `on`, it shall return `ALREADY_ON` without sending a
  packet. Any other answer (an empty or other `PowerState`, no answer) means the TV is not on.
- **TV-WOL-R4** Otherwise `tv_power_on` shall send the packets and probe `GET /api/v2/` once a
  second for up to `power-on-timeout` (default 20 s), and return `ON` with the seconds from the
  first packet as soon as the TV answers with `PowerState` `on`, or `NO_RESPONSE` with what the TV
  answered last (no answer, or the power state it reported) and hints: "Power On with Mobile"
  setting, deep standby on Wi-Fi, wrong MAC, different subnet.
- **TV-WOL-R5** If the TV has no `mac` and the R3 probe did not find it on, then `tv_power_on`
  shall return `NOT_CONFIGURED` and say that the MAC is the `wifiMac` field of the TV's device
  info (read when the TV is on).
- **TV-WOL-R6** The configuration shall accept MACs as `AA:BB:CC:DD:EE:FF` or
  `AA-BB-CC-DD-EE-FF` in any case; any other form is a configuration problem (FND-MCP-R4).
- **TV-WOL-R7** If the operating system refuses to send the packets, then `tv_power_on` shall
  return `SEND_FAILED` with the error and a hint to check `wol-broadcast` and the PC's network.
- **TV-WOL-R8** If the configuration has problems or no single TV can be chosen, then
  `tv_power_on` shall return `NOT_STARTED` with the reason and send nothing (FND-MCP-R4,
  FND-MCP-R6), as `tv_pair` does.

## Acceptance criteria

- **AC1** (TV-WOL-R1, R6): a unit test captures the packets on a loopback UDP socket and checks
  length 102, content and count; both MAC forms parse, a malformed one is a config problem.
- **AC2** (TV-WOL-R3, R4): with the fake TV on → `ALREADY_ON` and no packet; a fake that is
  offline and comes on 2 s after it receives the packet → `ON` with about 2 s; a fake in standby
  (answers with `PowerState` `""`) that comes on after the packet → `ON`; a fake that never comes
  on → `NO_RESPONSE` after the (shortened) limit, saying what it answered last.
- **AC3** (TV-WOL-R5): no `mac` → `NOT_CONFIGURED`, no packet; no `mac` with the TV on →
  `ALREADY_ON`.
- **AC5** (TV-WOL-R2, R7, R8): a malformed `wol-broadcast` is a config problem; config problems
  or an unknown `tv` → `NOT_STARTED`, no packet; a send the JDK refuses → `SEND_FAILED`.
- **AC4** (on device): from standby, the QN85C turns on within 15 s after `tv_power_on`.

## Out of scope

- WoL from inside Docker Desktop (documented limitation, E8).
- SmartThings power-on (out of scope for v1).

## Open questions

- Q1: Which broadcast address wakes the QN85C, and does it wake from 30+ minutes of standby?
  (on-device check DEV-POWER-R3, R4)
- Q2: What does `GET /api/v2/` answer in standby: no answer or `PowerState: standby`? If the
  latter, TV-WOL-R3 must treat `standby` as off. (DEV-POWER-R2) Partly answered 2026-12-21: in a
  standby of unknown length the QN85C answers with `PowerState: ""` (Context). Whether it stops
  answering after a long standby stays open (DEV-POWER-R2, R4).

## Verification

- Automated: `./gradlew :tv-client:test --tests '*WakeOnLan*' :mcp-server:test --tests '*PowerOn*'`
- On device: AC4, recorded in `docs/device/qn85c.md`.

## Plan

1. `WakeOnLan` in `tv-client` with a packet test.
2. The fake TV receives magic packets on a loopback UDP port and comes on (online, `PowerState`
   `on`) a set time after a packet for its `wifiMac`; it can start offline or in standby.
3. `tv_power_on` with the state check and polling, `wol-broadcast`, `power-on-timeout`.
4. On-device AC4.

## Changelog

- 2026-12-21: R3 and R4 decide "on" by `PowerState` `on`, because the QN85C in standby answers
  `GET /api/v2/` with `PowerState: ""` (read-only probe, standby confirmed by the user;
  `docs/device/qn85c.md`). R2 validates the address, R4 names `power-on-timeout`, R7
  (`SEND_FAILED`) and R8 (`NOT_STARTED`) added, AC2 and AC5 follow. Approved by the user.
- 2026-12-21: R5 and AC3 say what R3's "first" already implied: the probe runs before the `mac`
  check, so a TV that is on gives `ALREADY_ON` without a `mac` (spec review). approved-by: agent
  (refinement, no new product decision).
- 2026-12-20: approved by the user.
- 2026-12-20: created (draft).
