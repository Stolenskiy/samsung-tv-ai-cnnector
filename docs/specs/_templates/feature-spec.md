# <FEATURE-ID>: <title>

- Status: draft | approved | implemented | superseded by <FEATURE-ID>
- Approval: pending | approved-by: user, YYYY-MM-DD | approved-by: agent (refinement of <parent spec>)
- Epic: <E?-slug> · Depends on: <FEATURE-IDs or none>
- Parent docs: `docs/product/vision.md` (scenarios/constraints it serves), ADRs it relies on

## Context

Why this feature exists and what the user gets. Link evidence in `docs/research/` or
`docs/device/`. Mark unverified assumptions as hypotheses.

## Requirements

Stable IDs `<AREA>-<TOPIC>-R<n>`; never renumber or reuse an ID. EARS wording:

- **<AREA>-<TOPIC>-R1** (ubiquitous) The system shall …
- **<AREA>-<TOPIC>-R2** (event) When …, the system shall …
- **<AREA>-<TOPIC>-R3** (state) While …, the system shall …
- **<AREA>-<TOPIC>-R4** (unwanted) If …, then the system shall …
- **<AREA>-<TOPIC>-R5** (optional) Where …, the system shall …

A dropped requirement stays listed with "(withdrawn YYYY-MM-DD: reason)".

## Acceptance criteria

- **AC1** (<requirement IDs>): Given …, when …, then … (observable result)

## Out of scope

- …

## Open questions

- Q1: … (who answers: user / on-device check / research)

## Verification

- Automated: exact command, e.g. `./gradlew :tv-client:test --tests '*PairingTest'`
- On device (if any): steps the user performs and the expected observation; recorded in
  `docs/device/qn85c.md`.

## Plan

1. Short ordered tasks; each ends in a commit that references the feature ID.

## Changelog

- YYYY-MM-DD: created (draft).
