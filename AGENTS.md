# Agent instructions

TV Agent lets the owner control the Samsung TVs at home by voice through the official Claude apps.
It is an MCP server in Java that runs on the user's PC and drives the TVs over the home network;
Claude is the brain, the server only offers tools.

## Constraints that are easy to break

- Never use the Claude subscription programmatically: no Agent SDK with subscription login, no
  extracted OAuth tokens, no process that calls `claude -p`. Anthropic's terms forbid it and the
  owner could lose the account.
- Zero recurring cost. Free tiers only; any external account or key is created by the user. Ask
  first.
- Never expose the TV ports (8001, 8002, 8080, 9197) or the MCP server to the internet. Stage 2
  publishes only the MCP endpoint, behind OAuth, after user approval.
- stdout of the stdio server is the MCP protocol. Log to stderr or a file only; never
  `System.out`, never a console appender on stdout. A test enforces this.
- No personal data in the repository: no real IP or MAC addresses, device UUIDs, tokens, keys or
  viewing history. They live in `~/.tv-agent/` (`TV_AGENT_HOME`), outside the repo. Reading
  `~/.tv-agent/secrets/` is denied to agents.
- Respect robots.txt and service terms: no scraping MEGOGO or Sweet.tv, no DRM circumvention.

## Commands

Windows: use `gradlew.bat` and the `.ps1` scripts instead of `./gradlew` and `.sh`.

| What | Command |
|---|---|
| Build everything | `./gradlew build` |
| Run one test class | `./gradlew :tv-client:test --tests 'dev.tvagent.tv.SomeTest'` |
| Full check (build, tests, repo checks) | `./scripts/verify.sh` |
| Init: build, smoke check against configured TVs, print the Claude Desktop snippet | `./scripts/init.sh` |
| Run the MCP server locally (stdio, waits for JSON-RPC on stdin) | `java -jar mcp-server/build/libs/tv-agent.jar` |

JDK 25 is required. Config for real TVs: `~/.tv-agent/config.yml` (example in `README.md`).

## Session start

1. Confirm the working directory is the repository root.
2. Read "Current state" in `PROGRESS.md` and the last few commits (`git log --oneline -10`).
3. Open `features.json`; take the feature `PROGRESS.md` recommends, otherwise the first unblocked
   one in file order (order is priority) whose dependencies are `done`.
4. Read its spec and the docs it links to.
5. Run `./scripts/init.sh` and make sure the build is green before changing anything.
6. If it is red, fixing it is the first task.

## Working rules

- One feature per session. If it is finished early, update the state and stop; do not start the
  next one without the user.
- No implementation without an approved spec. Approval rules and the template: skill
  `write-spec` (`.claude/skills/write-spec/SKILL.md`). A spec that changes behaviour, scope,
  dependencies or constraints needs the user's approval.
- Put requirement IDs in test names or `@DisplayName`, and `// Implements: <ID>` at the method
  that implements a requirement, so `grep <ID>` finds spec, code and tests.
- When reality differs from the spec, fix the spec and add a changelog line saying why. A
  statement about how a library, protocol or TV behaves names the source you opened (library
  file and version, doc URL, or a `docs/device/` entry); one you have not checked goes under Open
  questions or is marked where it stands ("Inferred from <what>, not observed"), never into the
  changelog as fact: later sessions build on these lines. This holds for spec lines and
  `docs/device/` entries.
- `features.json`: change only `status`, `spec`, `passes`, `notes`; add entries with a reason in `notes`;
  never delete entries or rewrite another feature's scope. `passes` becomes true only after the
  automated checks pass and, if `on_device` is set, after the user confirmed it in this session.
- Decisions live in `docs/decisions/` (ADRs). Do not re-argue them; with new evidence write a new
  ADR that supersedes the old one. The one exception: adding a module updates ADR-0002's module
  list in place, as that ADR says.
- Java style: `final` on parameters, locals and loop variables in new code; libraries
  (`tv-client`, later `memory`) stay free of Spring.
- Small commits that reference the feature ID, e.g. `F-TV-001: store tokens per TV`. Commit to
  `main`. No AI attribution lines in commits.
- Talk to the user in Ukrainian; write everything in the repository in English. Ukrainian text
  such as TV menu labels or sample user requests is quoted as data.
- Leave the tree clean and verify green.

## Session end

1. Run `./scripts/verify.sh`.
2. Run an independent review of the diff against the spec: the `spec-reviewer` subagent
   (`.claude/agents/spec-reviewer.md`), or any reviewer that has not seen the session. Wait for
   its report before touching the state files; check each finding against the code or spec and
   fix the confirmed ones, and if code, tests or the spec changed, run step 1 again.
3. Update `features.json`, the spec status, `docs/device/qn85c.md` if hardware was touched, and
   `PROGRESS.md` ("Current state" rewritten, 3–6 lines appended to "Session log"). Take test
   counts and timings from the last verify run.
4. If anything besides `features.json`, the spec status and `PROGRESS.md` changed after step 3,
   go back to step 1; otherwise commit.
5. Report to the user: what changed, what is verified, what needs their action.

## Stop and ask the user when

- A product decision or scope change is needed.
- Something costs money or needs an account or key.
- A step needs physical action at a TV: a pairing prompt, confirming what the screen shows,
  power state. Agents cannot see the screen; never claim a visual result without the user.
- Something is irreversible (factory reset, uninstall, deleting data).
- Two attempts at the same problem have failed.

Read-only network probes of the TVs (`GET` on ports 8001/8002/8080, SSDP) are fine without asking;
anything that changes TV state (WebSocket connection, launch, keys, power) needs the user to know
first, because people may be watching.

## Where things are

- `docs/README.md`: the documentation map; start there to find any document.
- `.claude/skills/write-spec/` and `.claude/skills/on-device-check/`: procedures for writing and
  approving specs and for hardware checks with the user. Any agent can read them.
