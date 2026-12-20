# F-FND-001: Gradle multi-module build, init/verify scripts and agent guardrails

- Status: implemented
- Approval: approved-by: user, 2026-12-20
- Epic: E0-foundation · Depends on: none
- Parent docs: `docs/product/vision.md` (C5, C7), ADR-0001, ADR-0002, ADR-0005

## Context

Every later feature needs a build that works the same on Windows, macOS and Linux, one command to
check everything, and a guard that stops an agent from ending a turn with a red build. The Stop
hook fires after every agent turn, including turns that only ask the user a question, so it must
skip verify when nothing relevant changed (Claude Code hooks reference, checked 2026-12-20:
exit 2 blocks the stop and feeds stderr to Claude; `stop_hook_active` is true when Claude is
already continuing because of a Stop hook; shell-form hooks run in Git Bash on Windows).

## Requirements

- **FND-BUILD-R1** The repository shall build with the committed Gradle wrapper (Gradle 9.9.4,
  Kotlin DSL, versions in `gradle/libs.versions.toml`) and contain the modules `tv-client`,
  `tv-fake`, `mcp-server` and `repo-checks`.
- **FND-BUILD-R2** All modules shall compile and run tests with the Java 25 toolchain; the build
  shall not download a JDK.
- **FND-BUILD-R3** `scripts/verify.sh` and `scripts/verify.ps1` shall run the full check
  (compile, all tests, repo checks, jar) and exit non-zero when any part fails.
- **FND-BUILD-R4** `scripts/init.sh` and `scripts/init.ps1` shall run the full check, then the
  smoke check (F-FND-005), then print the Claude Desktop snippet (F-FND-005).
- **FND-BUILD-R5** When the build inputs (everything not ignored by git except Markdown outside
  `docs/specs`, `docs/` outside `docs/specs`, and `.claude/`) are unchanged since the last green
  verify, the Stop hook shall exit 0 without running verify.
- **FND-BUILD-R6** When verify passes, the Stop hook shall record a fingerprint of the build
  inputs inside `.git/` (never in a tracked file).
- **FND-BUILD-R7** If the build inputs changed and verify fails, then the Stop hook shall exit 2
  with a failure summary on stderr.
- **FND-BUILD-R8** If verify fails while `stop_hook_active` is true, then the Stop hook shall exit
  0 and print a JSON `systemMessage` warning, so the agent can stop and ask the user.
- **FND-BUILD-R9** `.claude/settings.json` shall deny agent reads of `~/.tv-agent/secrets/**`,
  `*.token` and `.env` files, and register the Stop hook once the build is green.
- **FND-BUILD-R10** Verify on a warm, unchanged machine shall take under 60 s on the owner's Mac
  (target; measured and recorded in `PROGRESS.md`).

## Acceptance criteria

- **AC1** (R1, R2, R3): Given a clean checkout with JDK 25 installed, when `./scripts/verify.sh`
  runs, then it exits 0 and `mcp-server/build/libs/tv-agent.jar` exists.
- **AC2** (R3): Given a failing test, when verify runs, then it exits non-zero.
- **AC3** (R5, R6, R7, R8): Given a temporary git repository with the hook and a stub verify
  script, then: green stub → exit 0 and fingerprint recorded; unchanged inputs with a red stub →
  exit 0 without running the stub; changed input with a red stub → exit 2 with the summary on
  stderr; the same with `"stop_hook_active": true` in the input → exit 0 with `systemMessage`.
- **AC4** (R9): `settings.json` contains the deny rules and a `Stop` hook running
  `scripts/stop-hook.sh`.
- **AC5** (R10): measured time recorded.

## Out of scope

- CI on a hosted service (no account needed now; revisit with stage 3).
- Docker build (E8).
- Code formatting or static-analysis plugins (can be added later by their own spec).

## Open questions

- None.

## Verification

- Automated: `./scripts/verify.sh`; hook behaviour: `./gradlew :repo-checks:test --tests '*StopHook*'`
  (skipped where `bash` is not available).
- Manual (agent): run verify twice and record the warm time; run `scripts/init.sh`.

## Plan

1. Gradle wrapper, settings, version catalog, convention for Java 25 toolchain and JUnit 5.
2. Empty module skeletons with one placeholder test each where needed to prove the wiring.
3. Stop-hook test in `repo-checks`.
4. After the rest of E0 is green: register the Stop hook in `.claude/settings.json`, confirm it
   passes on the green build.

## Changelog

- 2026-12-20: implemented; verify warm ~1 s, full rerun 11 s (R10); Stop hook registered (R9) and checked: first run verifies, next run skips.
- 2026-12-20: approved by the user.
- 2026-12-20: created (draft).
