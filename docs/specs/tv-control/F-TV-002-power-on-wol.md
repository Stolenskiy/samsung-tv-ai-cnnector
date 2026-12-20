# F-TV-002: Power on with Wake-on-LAN

- Status: approved
- Approval: approved-by: user, 2026-12-20
- Epic: E1-tv-control · Depends on: F-FND-004
- Parent docs: `docs/product/vision.md` (S5, S7; C7), ADR-0006, ADR-0007

## Context

"Turn on the TV" (S5). A TV in standby does not answer the local API, so the only way to wake it
from the PC is a Wake-on-LAN magic packet to its MAC address. All three TVs are on Wi-Fi
(`docs/device/`); Wi-Fi WoL depends on the TV setting "Power On with Mobile" and may not work
from deep standby (hypothesis; DEV-POWER-R3, R4). WoL broadcasts do not leave Docker Desktop's
network on macOS and Windows (ADR-0007), so this feature targets the jar.

## Requirements

- **TV-WOL-R1** The client shall send a magic packet (6 bytes `0xFF`, then the MAC 16 times)
  over UDP to port 9 of the TV's broadcast address, three times 100 ms apart.
- **TV-WOL-R2** The broadcast address shall be configurable per TV (`wol-broadcast`), default
  `255.255.255.255` until DEV-POWER-R3 shows which address works.
- **TV-WOL-R3** The MCP tool `tv_power_on` (optional `tv`) shall first probe device info; when
  the TV answers with power state `on`, it shall return `ALREADY_ON` without sending a packet.
- **TV-WOL-R4** Otherwise `tv_power_on` shall send the packets and poll `GET /api/v2/` every
  second for up to 20 s (configurable), and return `ON` with the seconds it took, or
  `NO_RESPONSE` with hints: "Power On with Mobile" setting, deep standby on Wi-Fi, wrong MAC,
  different subnet.
- **TV-WOL-R5** If the TV has no `mac`, then `tv_power_on` shall return `NOT_CONFIGURED` and say
  that the MAC is the `wifiMac` field of the TV's device info (read when the TV is on).
- **TV-WOL-R6** The configuration shall accept MACs as `AA:BB:CC:DD:EE:FF` or
  `AA-BB-CC-DD-EE-FF` in any case; any other form is a configuration problem (FND-MCP-R4).

## Acceptance criteria

- **AC1** (TV-WOL-R1, R6): a unit test captures the packets on a loopback UDP socket and checks
  length 102, content and count; both MAC forms parse, a malformed one is a config problem.
- **AC2** (TV-WOL-R3, R4): with the fake TV online → `ALREADY_ON` and no packet; fake offline
  that comes online after 2 s → `ON` with about 2 s; never online → `NO_RESPONSE` after the
  (shortened) limit.
- **AC3** (TV-WOL-R5): no `mac` → `NOT_CONFIGURED`, no packet.
- **AC4** (on device): from standby, the QN85C turns on within 15 s after `tv_power_on`.

## Out of scope

- WoL from inside Docker Desktop (documented limitation, E8).
- SmartThings power-on (out of scope for v1).

## Open questions

- Q1: Which broadcast address wakes the QN85C, and does it wake from 30+ minutes of standby?
  (on-device check DEV-POWER-R3, R4)
- Q2: What does `GET /api/v2/` answer in standby: no answer or `PowerState: standby`? If the
  latter, TV-WOL-R3 must treat `standby` as off. (DEV-POWER-R2)

## Verification

- Automated: `./gradlew :tv-client:test --tests '*WakeOnLan*' :mcp-server:test --tests '*PowerOn*'`
- On device: AC4, recorded in `docs/device/qn85c.md`.

## Plan

1. `WakeOnLan` in `tv-client` with a packet test.
2. `tv_power_on` with the state check and polling; fake TV scripted to come online later.
3. On-device AC4.

## Changelog

- 2026-12-20: approved by the user.
- 2026-12-20: created (draft).
