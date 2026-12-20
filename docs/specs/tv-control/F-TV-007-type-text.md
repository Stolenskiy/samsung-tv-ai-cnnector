# F-TV-007: Type text into the on-screen keyboard

- Status: approved
- Approval: approved-by: user, 2026-12-20
- Epic: E1-tv-control · Depends on: F-TV-001
- Parent docs: `docs/product/vision.md` (S1, S5; C8)

## Context

MEGOGO and Sweet.tv have no documented deep links, so S1 opens the app and types the title into
its search. The channel accepts `ms.remote.control` with
`{"Cmd": "<base64 of UTF-8 text>", "DataOfCmd": "base64", "TypeOfRemote": "SendInputString"}`
and ends input with `{"TypeOfRemote": "SendInputEnd"}`; the TV announces the keyboard with
`ms.remote.imeStart` and `ms.remote.imeEnd` events (samsungtvws `remote.py`). Whether this works
inside MEGOGO and Sweet.tv, and with Ukrainian text, is DEV-TEXT-R1..R4.

## Requirements

- **TV-TEXT-R1** The MCP tool `tv_type_text` (arguments: `text`, optional `submit`, optional `tv`)
  shall send the text as one `SendInputString` with the UTF-8 bytes base64-encoded, and when
  `submit` is true send `SendInputEnd` afterwards.
- **TV-TEXT-R2** The tool shall send Ukrainian and English text unchanged and accept 1 to 200
  characters; longer or empty text is rejected without contacting the TV.
- **TV-TEXT-R3** Where the TV announces the keyboard (`ms.remote.imeStart`, if DEV-TEXT-R1
  confirms), the tool shall return `NO_KEYBOARD` when no keyboard is active, telling Claude to
  have a search field opened first; otherwise it sends and reports "sent; cannot check what the
  field shows".
- **TV-TEXT-R4** While the TV is not paired, the tool shall return `NOT_PAIRED`.

## Acceptance criteria

- **AC1** (TV-TEXT-R1, R2): the fake TV receives the base64 of "Дюна" and of "dune"
  byte-for-byte, and `SendInputEnd` only with `submit`; empty and 201-character texts are
  rejected.
- **AC2** (TV-TEXT-R3): fake with and without an active keyboard gives "sent" and `NO_KEYBOARD`.
- **AC3** (on device): text in Ukrainian and English appears in the YouTube search field; the same
  in MEGOGO and Sweet.tv is recorded either way.

## Out of scope

- Moving the cursor or deleting text (keys can do that through F-TV-003).
- The REST alternative `POST /api/v2/remoteControl/imeInput/<base64>?token=` (samsungtvws
  `rest.py`); only if the spike shows the WebSocket path fails.

## Open questions

- Q1: Does the QN85C emit `ms.remote.imeStart`, and does `SendInputEnd` submit the search or only
  close the keyboard? (DEV-TEXT-R1, R3)
- Q2: Does text input work inside MEGOGO and Sweet.tv? (DEV-TEXT-R4; S1 depends on it)

## Verification

- Automated: `./gradlew :tv-client:test --tests '*TextInput*' :mcp-server:test --tests '*TypeText*'`
- On device: AC3.

## Plan

1. Fake TV: record input messages, scriptable keyboard events.
2. `sendText` in `tv-client`, `tv_type_text`; on-device AC3.

## Changelog

- 2026-12-20: approved by the user.
- 2026-12-20: verification also runs the MCP tool's tests in `mcp-server`.
- 2026-12-20: created (draft).
