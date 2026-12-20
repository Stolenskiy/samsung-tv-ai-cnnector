# F-TV-003: Remote keys and power off

- Status: approved
- Approval: approved-by: user, 2026-12-20
- Epic: E1-tv-control · Depends on: F-TV-001
- Parent docs: `docs/product/vision.md` (S4, S5; C8)

## Context

Keys cover navigation, volume steps and playback control (S5) and the step-by-step procedures of
S4. Samsung has no API to read volume, the screen or the focused element
(`docs/research/2026-12-tv-voice-agent-research.md`, section 4), so every key sequence is blind:
C8 requires one step at a time with the user confirming what the TV shows.

Keys go over the paired channel (F-TV-001) as `ms.remote.control` with
`{"Cmd": "Click", "DataOfCmd": "<KEY>", "Option": "false", "TypeOfRemote": "SendRemoteKey"}`
(samsungtvws `remote.py`).

## Requirements

- **TV-KEYS-R1** The MCP tool `tv_send_keys` (arguments: `keys`, a list of key codes; optional
  `tv`) shall send each key as a `Click` over the channel, in order, with a gap between keys
  (default 300 ms, configurable; DEV-KEYS-R3 decides the default).
- **TV-KEYS-R2** The tool shall accept only key codes from a built-in allow-list (navigation,
  `KEY_ENTER`, `KEY_RETURN`, `KEY_HOME`, `KEY_EXIT`, `KEY_MENU`, `KEY_INFO`, `KEY_GUIDE`,
  `KEY_SOURCE`, volume, mute, channel, digits, playback keys); `KEY_POWER` is not in it.
- **TV-KEYS-R3** If any key is unknown, then the tool shall send nothing and return the list of
  allowed keys.
- **TV-KEYS-R4** The tool shall accept at most 20 keys per call; its description shall tell
  Claude that the server cannot see the screen and must ask the user what the TV shows before the
  next navigation step.
- **TV-KEYS-R5** The result shall say how many keys were sent and never claim what the screen
  shows.
- **TV-POWEROFF-R1** The MCP tool `tv_power_off` (optional `tv`) shall return `ALREADY_OFF` when
  device info does not answer or reports a power state other than `on`, without sending a key.
- **TV-POWEROFF-R2** Otherwise it shall send `KEY_POWER` and poll device info every second for up
  to 10 s, returning `OFF` when the TV stops answering or leaves the `on` state, else `STILL_ON`.

## Acceptance criteria

- **AC1** (TV-KEYS-R1, R5): the fake TV receives the keys in order with gaps of at least the
  configured value; the result reports the count.
- **AC2** (TV-KEYS-R2, R3, R4): an unknown key, `KEY_POWER` and 21 keys are each rejected and the
  fake TV receives nothing.
- **AC3** (TV-POWEROFF-R1, R2): fake offline → `ALREADY_OFF` without a key; fake that goes
  offline after `KEY_POWER` → `OFF`; fake that stays on → `STILL_ON`.
- **AC4** (TV-PAIR-R8): without a token both tools return `NOT_PAIRED`.
- **AC5** (on device): `KEY_HOME` shows the home bar; `tv_power_off` turns the QN85C off.

## Out of scope

- Long presses (`Press`/`Release`), absolute volume (no API), pointer/mouse events.

## Open questions

- Q1: Smallest gap at which the QN85C keeps every key (DEV-KEYS-R3).
- Q2: Does a `KEY_POWER` click turn the QN85C off, or does it need a long press? (DEV-POWER-R1)

## Verification

- Automated: `./gradlew :tv-client:test --tests '*RemoteKey*' :mcp-server:test --tests '*SendKeys*'`
- On device: AC5, recorded in `docs/device/qn85c.md`.

## Plan

1. Fake TV records `ms.remote.control` messages with timestamps.
2. `sendKeys` in `tv-client`, allow-list, `tv_send_keys`.
3. `tv_power_off` with state checks.
4. On-device AC5.

## Changelog

- 2026-12-20: approved by the user.
- 2026-12-20: created (draft).
