# <FEATURE-ID>: <spike title>

- Status: draft | approved | done
- Approval: pending | approved-by: user, YYYY-MM-DD
- Epic: <E?-slug> · Depends on: <FEATURE-IDs or none>
- Feeds: the specs whose assumptions this spike confirms or refutes

## Questions

What the spike must answer, each linked to the hypothesis it tests.

## Preconditions

What the user prepares (TV state, settings, apps) and what the agent prepares (build, commands).

## Test matrix

| Id | Check | How (exact command or user action) | Expected if hypothesis holds | Result (date, observed) |
|---|---|---|---|---|

Requirement-style IDs for each row (`DEV-<TOPIC>-R<n>`) so results can be cited.

## Safety

Anything that could change TV state (pairing, power, launching apps): announce it before running.

## Recording

Results go to `docs/device/<tv>.md` with the date; affected specs get a changelog line.

## Changelog

- YYYY-MM-DD: created.
