# F-TV-008: Discover the MEGOGO and Sweet.tv app IDs

- Status: approved
- Approval: approved-by: user, 2026-12-20
- Epic: E1-tv-control · Depends on: F-TV-004
- Parent docs: `docs/product/vision.md` (S1; C6), `docs/device/qn85c.md`

## Context

MEGOGO and Sweet.tv are installed on the QN85C (owner, 2026-12-20) but their ids are not in public
lists. The REST list `/api/v2/applications/` answers 404 on the QN85C; the WebSocket event
`ed.installedApp.get` may still return the installed apps ("not available on all TVs",
samsungtvws `remote.py`). Fallbacks: the `data-app-id` attribute on Samsung's public app pages,
read by the user, and checking candidate ids with the read-only status request.

## Requirements

- **TV-APPID-R1** The MCP tool `tv_list_apps` (optional `tv`) shall send `ed.installedApp.get`
  over the channel and return each app's id and name, or `UNSUPPORTED` when the TV does not answer
  within 10 s.
- **TV-APPID-R2** When the list is available, the server shall fill the `megogo` and `sweettv`
  aliases for that TV by matching app names, ignoring case and punctuation.
- **TV-APPID-R3** The probe shall check candidate ids from the alias catalogue with the status
  request (TV-APPS-R4) and report which are installed; it shall use only `GET` for this.
- **TV-APPID-R4** While the TV is not paired, `tv_list_apps` shall return `NOT_PAIRED`; the
  candidate probe (R3) works without pairing.
- **TV-APPID-R5** Ids found on the QN85C during the spike shall be added to the built-in candidate
  lists, so other users' TVs of the same generation work without discovery.

## Acceptance criteria

- **AC1** (TV-APPID-R1, R2): fake TV answering `ed.installedApp.get` with "MEGOGO" and "Sweet.TV"
  entries → both aliases resolve to the fake ids.
- **AC2** (TV-APPID-R1): fake that never answers → `UNSUPPORTED` after the (shortened) wait.
- **AC3** (TV-APPID-R3): candidates `A` (404) and `B` (200) → `B` reported; the fake log shows only
  `GET`.
- **AC4** (on device): the QN85C ids for MEGOGO and Sweet.tv are found; `tv_launch_app megogo`
  and `tv_launch_app sweettv` each open the app (with F-TV-005 done; otherwise by id with the
  spike tool).

## Out of scope

- Scraping Samsung's app store or the services' sites (C6); Tizen Studio / Developer Mode.

## Open questions

- Q1: Does the QN85C answer `ed.installedApp.get`? (DEV-APPS-R1)

## Verification

- Automated: `./gradlew :tv-client:test --tests '*AppIdProbe*' :mcp-server:test --tests '*ListApps*'`
- On device: AC4.

## Plan

1. Fake TV answers or ignores `ed.installedApp.get`.
2. `installedApps()` and the candidate probe in `tv-client`; `tv_list_apps`; on-device AC4.

## Changelog

- 2026-12-20: approved by the user.
- 2026-12-20: verification also runs the MCP tool's tests in `mcp-server`; AC4 launches by alias (moved here from F-TV-005 AC4).
- 2026-12-20: created (draft).
