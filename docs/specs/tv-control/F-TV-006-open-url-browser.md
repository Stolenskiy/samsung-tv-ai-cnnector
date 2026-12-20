# F-TV-006: Open a URL in the TV browser

- Status: approved
- Approval: approved-by: user, 2026-12-20
- Epic: E1-tv-control · Depends on: F-TV-001, F-DEV-001
- Parent docs: `docs/product/vision.md` (S3; C6)

## Context

S3: "Find <film> in the TV browser." samsungtvws opens a URL by launching the browser with the URL
as `metaTag` (`ed.apps.launch`, `NATIVE_LAUNCH`). On the QN85C the browser id is `3202010022079`
(`docs/device/qn85c.md`); whether it accepts a URL this way is DEV-BROWSER-R1..R3. Claude builds
the search URL itself (for example a search engine with the percent-encoded title); playing DRM
video in the TV browser is not expected to work (hypothesis).

## Requirements

- **TV-BROWSER-R1** The MCP tool `tv_open_url` (arguments: `url`, optional `tv`) shall launch the
  `browser` alias (F-TV-004) with the URL as `metaTag`, using the action type the spike confirms
  (default `NATIVE_LAUNCH`).
- **TV-BROWSER-R2** The tool shall accept only absolute `http` and `https` URLs up to 2048
  characters; anything else is rejected without contacting the TV.
- **TV-BROWSER-R3** After launching, the tool shall check that the browser is running (and
  visible, once confirmed) and say that whether the page loaded cannot be checked, so Claude asks
  the user.
- **TV-BROWSER-R4** While the TV is not paired, the tool shall return `NOT_PAIRED`.

## Acceptance criteria

- **AC1** (TV-BROWSER-R1, R3): the fake TV receives `ed.apps.launch` with the browser id and the
  URL; the result reports the browser running.
- **AC2** (TV-BROWSER-R2): `file:`, `javascript:`, relative and over-long URLs are rejected and the
  fake receives nothing.
- **AC3** (on device): the TV browser opens the requested page, including a URL with a Ukrainian
  query.

## Out of scope

- Reading page content, scrolling or clicking inside the browser.

## Open questions

- Q1: `NATIVE_LAUNCH` or `DEEP_LINK` for the URL on the QN85C? (DEV-BROWSER-R1, R2)

## Verification

- Automated: `./gradlew :tv-client:test --tests '*Browser*' :mcp-server:test --tests '*OpenUrl*'`
- On device: AC3.

## Plan

1. `openBrowser(url)` in `tv-client` on top of the launch event.
2. `tv_open_url` with URL validation; on-device AC3.

## Changelog

- 2026-12-20: approved by the user.
- 2026-12-20: verification also runs the MCP tool's tests in `mcp-server`.
- 2026-12-20: created (draft).
