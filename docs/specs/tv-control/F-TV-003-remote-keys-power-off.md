# F-TV-003: Remote keys and power off

- Status: approved
- Approval: approved-by: user, 2026-12-20; TV-REVOKE-R1..R3: approved-by: user, 2026-12-21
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

A pairing can be revoked on the TV (Device Connection Manager). The QN85C then shows the pairing
prompt again to a client that connects with the old token, instead of letting it in or refusing
it (F-TV-001 Q5, `docs/device/qn85c.md`, 2026-12-21). Inferred from the code, not observed:
unhandled, every channel tool would show that prompt unannounced. `tv_send_keys` is the first
channel tool, so the shared channel gate (`TvChannels.open`) gets the rule here; F-TV-006, 007
and 008 inherit it through the gate, and their `NOT_PAIRED` requirements stay as they are.
F-TV-005's WebSocket steps inherit it too and keep TV-LAUNCH-R8 (skip when unpaired).
Trade-offs the user accepted (2026-12-21): a TV that needs more
than 5 s to let a valid token in, or a network drop before `ms.channel.connect`, loses the
pairing and needs one announced `tv_pair`. Deleting a pairing also drops the pinned certificate
(one file holds both, TV-TOKEN-R1), so the next `tv_pair` trusts on first use again
(TV-PAIR-R5). Why R3 exists (the user): a refused token left in the store would make every
later command connect with it again; what the TV then shows is Q4.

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
- **TV-REVOKE-R1** If a pairing is stored for the TV and the channel's WebSocket opens, but no
  `ms.channel.connect` arrives within the connect deadline of 5 s, then the channel gate
  (`TvChannels.open`, which every channel tool uses) shall close the connection, delete the
  stored pairing for that TV and return `NOT_PAIRED`. The deadline stays 5 s: on the QN85C a
  valid token got in within 1.4–1.5 s from the start of the call (`docs/device/qn85c.md`,
  2026-12-20; TLS is part of that call, `RemoteChannel.open`), and the margin is for a TV that
  is waking up.
- **TV-REVOKE-R2** The `NOT_PAIRED` result of TV-REVOKE-R1 shall say that the TV did not let the
  stored pairing in within 5 s and that it was deleted, that a pairing prompt from "TV Agent"
  may be on the TV screen now, and that pairing again needs `tv_pair`, announced to the user
  first.
- **TV-REVOKE-R3** If a pairing is stored for the TV, the channel's WebSocket opens, and the TV
  refuses the connection, with `ms.channel.unauthorized` or by closing the connection before
  `ms.channel.connect` (Close frame or a dropped connection, as TV-PAIR-R3 defines it), then the
  channel gate shall delete the stored pairing for that TV and return `UNAUTHORIZED` with a hint
  that pairing again needs `tv_pair`, announced to the user first.

## Acceptance criteria

- **AC1** (TV-KEYS-R1, R5): the fake TV receives the keys in order with gaps of at least the
  configured value; the result reports the count.
- **AC2** (TV-KEYS-R2, R3, R4): an unknown key, `KEY_POWER` and 21 keys are each rejected and the
  fake TV receives nothing.
- **AC3** (TV-POWEROFF-R1, R2): fake offline → `ALREADY_OFF` without a key; fake that goes
  offline after `KEY_POWER` → `OFF`; fake that stays on → `STILL_ON`.
- **AC4** (TV-PAIR-R8): without a token both tools return `NOT_PAIRED`.
- **AC5** (on device): `KEY_HOME` shows the home bar; `tv_power_off` turns the QN85C off.
- **AC6** (TV-REVOKE-R1, R2): the server holds a stored pairing whose token the fake TV no
  longer grants, and the fake stays silent; with a test deadline shorter than 5 s,
  `tv_send_keys` returns `NOT_PAIRED` with the R2 hint, the fake TV sees the connection closed
  and receives no key, the pairing file is gone and `tv_status` reports `paired: false`. A check
  in the same `*SendKeys*` class (placed in `dev.tvagent.mcp.config` to read the package-private
  `CHANNEL_CONNECT_TIMEOUT`) asserts that the production deadline is 5 s.
- **AC7** (TV-REVOKE-R3): with a stored pairing, the fake TV answers the channel with DENY, CLOSE
  and DROP in turn: each time `tv_send_keys` returns `UNAUTHORIZED` with the hint naming
  `tv_pair`, the pairing file is gone and the fake TV receives no key. `tv_pair` without `reset`,
  with a stored token the fake TV refuses (DENY), returns `UNAUTHORIZED` and keeps the pairing.

## Out of scope

- Long presses (`Press`/`Release`), absolute volume (no API), pointer/mouse events.
- `tv_pair` is unchanged: with a revoked token it waits for the announced prompt and stores the
  token sent after Allow (F-TV-001 Q5); its refusals keep the stored pairing (F-TV-001 AC2).

## Open questions

- Q1: Smallest gap at which the QN85C keeps every key (DEV-KEYS-R3).
- Q2: Does a `KEY_POWER` click turn the QN85C off, or does it need a long press? (DEV-POWER-R1)
- Q3: When the gate closes the connection after 5 s (TV-REVOKE-R1), does the prompt go away from
  the QN85C screen? The user checks at the next visit; the answer changes only the R2 wording.
- Q4: What does the QN85C send when the user denies a prompt shown to a revoked token:
  `ms.channel.unauthorized`, a Close frame, a drop or nothing? R1 and R3 cover all four, so the
  answer changes no requirement (the user, at the next visit or DEV-PAIR-R3).

## Verification

- Automated: `./gradlew :tv-client:test --tests '*RemoteKey*' :mcp-server:test --tests '*SendKeys*'`
- On device: AC5, recorded in `docs/device/qn85c.md`.

## Plan

1. Fake TV records `ms.remote.control` messages with timestamps.
2. `sendKeys` in `tv-client`, allow-list, `tv_send_keys`.
3. Revoked or refused pairing in the channel gate (TV-REVOKE-R1..R3): `TokenStore` delete;
   `ChannelResult.NotPaired` carries the reason for the R2 hint; `TvChannels.open` deletes on
   `TIMEOUT` or `UNAUTHORIZED` with a stored pairing; the tool tells the R3 `UNAUTHORIZED` of
   the gate apart from other failures and adds the hint naming `tv_pair`; `tv_pair` outcomes
   unchanged (TV-PAIR-R7); `docs/architecture/overview.md` updated. Tests in the `*SendKeys*`
   class so the verification command runs them.
4. `tv_power_off` with state checks.
5. On-device AC5.

## Changelog

- 2026-12-21: approved by the user: TV-REVOKE-R1..R3, AC6, AC7 and Q3, from the user's decision
  on F-TV-001 Q6 (`docs/device/qn85c.md`, "AC6 repeated, and Q5"). The user added R3 so that a
  denied unannounced prompt does not leave a refused token behind.
- 2026-12-21, after the independent review: R3 follows the user's words again (a closed
  connection includes a drop, as TV-PAIR-R3 defines it); the agent's narrowing to Close frames,
  committed as approved in b3b6f84, was never shown to the user and is withdrawn. R2's hint no
  longer claims a cause the gate cannot see. Inferences marked; F-TV-005 added to the inherit
  list; AC6, AC7 and plan step 3 completed; Q4 added. No other behaviour change.
- 2026-12-21, after the second review: F-TV-005 inherit wording; R3 and AC6 ("after the
  WebSocket opens", test class package); plan step 3 names the R3 hint; Q4 wording.
- 2026-12-20: approved by the user.
- 2026-12-20: created (draft).
