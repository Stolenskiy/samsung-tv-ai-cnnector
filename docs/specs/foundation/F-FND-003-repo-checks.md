# F-FND-003: Repo checks: backlog schema, spec links, requirement IDs

- Status: implemented
- Approval: approved-by: user, 2026-12-20
- Epic: E0-foundation · Depends on: F-FND-001
- Parent docs: ADR-0005, `AGENTS.md` (working rules), skill `write-spec`

## Context

Agents starting cold rely on `features.json`, the specs and requirement IDs being consistent.
Rules that must never be broken are enforced by checks, not by emphasis in instructions. The
checks run on every OS, so they are JUnit tests in the `repo-checks` module, part of verify.

## Requirements

- **FND-REPO-R1** The checks shall validate `features.json` against `features.schema.json`
  (JSON Schema 2020-12).
- **FND-REPO-R2** Feature ids shall be unique, and every `depends_on` entry shall name an existing
  feature other than itself.
- **FND-REPO-R3** Every feature whose status is not `planned` or `blocked` shall have a non-null
  `spec`, and every non-null `spec` path shall exist.
- **FND-REPO-R4** Every feature with status `spec-approved`, `in-progress`,
  `awaiting-device-check` or `done` shall point to a spec whose `Approval:` line starts with
  `approved-by:`.
- **FND-REPO-R5** `passes` shall be true exactly when status is `done`.
- **FND-REPO-R6** Every requirement ID (pattern `[A-Z]{2,6}-[A-Z0-9]{2,12}-R[0-9]+`) mentioned in
  test sources (`*/src/test/**`) shall be defined in a spec under `docs/specs/` (defined means it
  appears in bold, `**ID**`, outside `_templates`).
- **FND-REPO-R7** Every requirement ID in an `Implements:` comment in main sources
  (`*/src/main/**`) shall be defined in a spec.
- **FND-REPO-R8** A requirement ID shall be defined in only one spec.
- **FND-REPO-R9** When a check fails, it shall report every violation with the file and the
  offending value, not only the first.

## Acceptance criteria

- **AC1** (R1–R8): each check passes on the repository as committed.
- **AC2** (R1–R9): each check, run against a small fixture repository with a deliberate
  violation, fails and names the violation.

## Out of scope

- Checking that every requirement has a test (that is the spec-reviewer's job; a hard check would
  block draft specs).
- Markdown link checking.

## Open questions

- None.

## Verification

- Automated: `./gradlew :repo-checks:test`

## Plan

1. Repository root passed to tests as a system property by Gradle; the fixture repository is
   built by the test in a temporary directory, with fake IDs assembled from parts.
2. Schema validation with `com.networknt:json-schema-validator` (test scope).
3. Structural checks R2–R5, requirement-ID scan R6–R8, collected violations R9.

## Changelog

- 2026-12-20: implemented; verify green.
- 2026-12-20: plan step 1 changed: fixtures are built in a temporary directory instead of
  `src/test/resources/fixtures/`, because R6 scans all of `*/src/test/**` and would report the
  fixture's deliberately undefined IDs. No requirement changed.
- 2026-12-20: approved by the user.
- 2026-12-20: created (draft).
