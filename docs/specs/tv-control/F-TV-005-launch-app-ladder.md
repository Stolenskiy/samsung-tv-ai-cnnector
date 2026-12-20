# F-TV-005: Launch an app by alias with the verified ladder

- Status: approved
- Approval: approved-by: user, 2026-12-20
- Epic: E1-tv-control · Depends on: F-TV-001, F-TV-004
- Parent docs: `docs/product/vision.md` (S1, S5), `docs/research/2026-12-tv-voice-agent-research.md`
  (plan step 4), `docs/device/qn85c.md`

## Context

Samsung TVs offer four launch paths, and firmware is reported to ignore some of them silently
(smartest-tv `drivers/samsung.py`: Tizen 9 dropping `DEEP_LINK`; not checked on the QN85C):

1. DIAL: `POST http://<tv>:8080/ws/app/<Name>` with a body the app interprets (Netflix:
   `m=https://www.netflix.com/watch/<id>&source_type=4`; YouTube: `v=<videoId>`). Only DIAL apps.
   The QN85C advertises `Application-URL: http://<tv>:8080/ws/app/` (DIAL 2.2).
2. WebSocket `ed.apps.launch` with `action_type: DEEP_LINK` and the content in `metaTag`.
3. REST `POST /api/v2/applications/{id}` (no content).
4. WebSocket `ed.apps.launch` with `action_type: NATIVE_LAUNCH` (no content).

The reliable pattern is a ladder with a status check after every step. The order and which steps
work on the QN85C come from DEV-LAUNCH-R1..R9; this draft uses the order above.

## Requirements

- **TV-LAUNCH-R1** The MCP tool `tv_launch_app` (arguments: `app`, optional `content`, optional
  `tv`) shall resolve the app as in F-TV-004 and launch it on the resolved TV.
- **TV-LAUNCH-R2** The client shall try the steps in the configured order (default: DIAL, then
  `DEEP_LINK`, then REST `POST`, then `NATIVE_LAUNCH`), skipping steps that do not apply (DIAL
  only for apps with a DIAL name; `DEEP_LINK` only with content).
- **TV-LAUNCH-R3** After each step the client shall poll the app status every second for up to
  6 s (configurable) and stop at the first step after which the app is running and, once
  DEV-LAUNCH-R8 confirms the flag, visible.
- **TV-LAUNCH-R4** The result shall name the step that worked, the elapsed time and whether that
  step carried the content; when it did not, the result shall say the app opened without the
  title so Claude can search inside the app (F-TV-007).
- **TV-LAUNCH-R5** `content` shall accept, for Netflix, a numeric title id or a
  `netflix.com/title/<id>` or `/watch/<id>` URL, and for YouTube an 11-character video id or a
  `youtube.com/watch?v=` or `youtu.be/` URL; anything else is an error listing the accepted forms.
- **TV-LAUNCH-R6** If the app is not installed (TV-APPS-R6), then the tool shall return
  `NOT_INSTALLED` without launching.
- **TV-LAUNCH-R7** If the TV does not answer device info, then the tool shall return
  `UNREACHABLE` with the hint to call `tv_power_on` first.
- **TV-LAUNCH-R8** While the TV is not paired, the client shall skip the WebSocket steps and say
  so in the result if no other step worked.
- **TV-LAUNCH-R9** If no step leads to a running app, then the result shall be `NOT_STARTED` with
  every step and its outcome.

## Acceptance criteria

- **AC1** (TV-LAUNCH-R2, R3, R4): fake TV that honours DIAL → result `DIAL`, content carried;
  fake that ignores DIAL and `DEEP_LINK` but honours REST `POST` → result `REST`, "opened without
  the title".
- **AC2** (TV-LAUNCH-R5): accepted and rejected content forms, table-driven.
- **AC3** (TV-LAUNCH-R6, R7, R8, R9): not installed, offline, unpaired and nothing-works cases
  give the stated outcomes; the fake sees no launch request in the first two.
- **AC4** (on device): Netflix and YouTube each open on the QN85C within 10 s after
  `tv_launch_app`; a Netflix title id opens that title. MEGOGO and Sweet.tv are checked in
  F-TV-008 AC4, once their ids are known.

## Out of scope

- Content ids for MEGOGO and Sweet.tv (no documented deep links; S1 types the title instead).
- DIAL discovery over SSDP (the Application-URL is fixed per TV model; configurable).

## Open questions

- Q1: Which steps work on the QN85C, in which order, and with which `metaTag` format for
  `DEEP_LINK`? (DEV-LAUNCH-R2..R7)
- Q2: Does REST `POST` work over plain HTTP without a token? If yes, it also works unpaired.
  (DEV-LAUNCH-R6)

## Verification

- Automated: `./gradlew :tv-client:test --tests '*LaunchLadder*' :mcp-server:test --tests '*LaunchApp*'`
- On device: AC4.

## Plan

1. Fake TV: DIAL `POST`, REST `POST`/`DELETE`, `ed.apps.launch`, scriptable "ignores step N",
   state changes on launch.
2. Ladder in `tv-client` with outcomes; content parsing.
3. `tv_launch_app`; on-device AC4.

## Changelog

- 2026-12-20: approved by the user.
- 2026-12-20: AC4 limited to Netflix and YouTube. The MEGOGO and Sweet.tv ids come from F-TV-008,
  which this feature does not depend on, so their launch is checked there.
- 2026-12-20: created (draft).
