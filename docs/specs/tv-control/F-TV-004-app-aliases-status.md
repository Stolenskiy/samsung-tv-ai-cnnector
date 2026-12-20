# F-TV-004: App aliases and running check

- Status: approved
- Approval: approved-by: user, 2026-12-20
- Epic: E1-tv-control · Depends on: F-FND-004
- Parent docs: `docs/product/vision.md` (S1, S5, S7), `docs/device/qn85c.md`

## Context

People say "Netflix", "ютуб", "браузер", "мегого", not app ids, and the ids differ by TV year
(Netflix has two; the browser is `org.tizen.browser` on old TVs and `3202010022079` on the
QN85C). `GET /api/v2/applications/{id}` needs no pairing and returns `running`, `visible` and
`version`, or 404 when the app is not installed (`docs/device/qn85c.md`). Hypothesis: `visible`
marks the app on screen (one app visible at a time observed on 2026-12-20; DEV-LAUNCH-R8 decides).

## Requirements

- **TV-APPS-R1** The server shall ship built-in aliases with their candidate ids in order:
  `netflix` (`3201907018807`, `11101200001`; DIAL name `Netflix`), `youtube` (`111299001912`;
  DIAL name `YouTube`), `browser` (`3202010022079`, `3201907018784`, `org.tizen.browser`);
  `megogo` and `sweettv` once F-TV-008 or the spike finds their ids.
- **TV-APPS-R2** Each alias shall carry spoken names in Ukrainian and English (for example
  `нетфлікс`, `ютуб`, `браузер`, `мегого`, `світ тв`, `sweet.tv`); the app argument shall match
  an alias or a spoken name, ignoring case and surrounding spaces.
- **TV-APPS-R3** The configuration shall let the user add aliases and override candidate ids and
  spoken names under `tv-agent.apps`.
- **TV-APPS-R4** For a TV, the app's id shall be the first candidate whose status request
  returns 200; the result shall be cached in memory per TV until the server restarts.
- **TV-APPS-R5** The MCP tool `tv_app_status` (arguments: `app`, optional `tv`) shall return
  `installed`, and when installed `running`, `visible`, `version` and the id used; it shall use
  only REST `GET` (no pairing, no prompt).
- **TV-APPS-R6** If every candidate id returns 404, then the result shall be `NOT_INSTALLED`.
- **TV-APPS-R7** If the app argument matches nothing, then the tool shall return the known
  aliases.
- **TV-APPS-R8** The status request shall retry once after an empty body (seen on the QN85C).

## Acceptance criteria

- **AC1** (TV-APPS-R1, R2, R7): "Netflix", "нетфлікс" and " YOUTUBE " resolve; "kodi" returns the
  alias list.
- **AC2** (TV-APPS-R4, R6): fake TV with only `3201907018807` → id chosen and cached (second call
  makes one request); fake without any Netflix id → `NOT_INSTALLED`.
- **AC3** (TV-APPS-R5, R8): fields match the fake app; an empty body once still gives the result;
  the fake request log contains only `GET`.
- **AC4** (TV-APPS-R3): a config alias `kinoteka` with an id resolves; a config override replaces
  the built-in candidates.
- **AC5** (on device): with Netflix on screen, `tv_app_status netflix` reports it running (and
  visible, if DEV-LAUNCH-R8 confirms the flag).

## Out of scope

- Listing installed apps (F-TV-008), launching (F-TV-005).

## Open questions

- Q1: Does `visible: true` mean "on screen"? (DEV-LAUNCH-R8) Until confirmed, the tool
  description calls it "probably in the foreground".
- Q2: MEGOGO and Sweet.tv ids (DEV-APPS-R1, R2; F-TV-008).

## Verification

- Automated: `./gradlew :tv-client:test --tests '*AppStatus*' :mcp-server:test --tests '*AppStatus*'`
- On device: AC5.

## Plan

1. `appStatus(id)` in `tv-client` with retry and outcomes.
2. Alias catalogue (built-in plus config) and per-TV id cache in `mcp-server`.
3. `tv_app_status`; on-device AC5.

## Changelog

- 2026-12-20: approved by the user.
- 2026-12-20: created (draft).
