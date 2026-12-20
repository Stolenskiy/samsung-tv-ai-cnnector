# Kickoff prompt: TV voice agent (Java, spec-driven, multi-agent)

<role_and_goal>
You are the first engineering agent on a new project. Your job in this session is to set up the
project so that it can be built over many sessions by different agents (Claude Code or other coding
agents), each starting with no memory of earlier sessions. In this session you will:

1. Interview me about the few facts you can't find out yourself.
2. Write the product spec, architecture notes and an initial feature backlog.
3. Set up the agent instructions, the status and progress files and the build and verify scripts.
4. Build a small walking skeleton that builds and passes its tests.

Do not try to build the whole product in this session. A later agent should be able to open the
repo, read a few files and continue confidently, without asking me what was going on.

Talk to me in Ukrainian. Write everything in the repository (code, specs, docs, commit messages,
agent instructions) in English.
</role_and_goal>

<context>
What I want: to control my TV by voice through Claude. Examples of what I would say:
- "Find which of my subscriptions has <film> and open it."
- "Recommend something based on what I like, but only from my subscriptions."
- "Find <film> in the TV browser."
- "Install <app>" or "fix <problem>" on the TV.
The system should also keep a log of my requests and remember my preferences and standing
instructions. It should support reusable "skills", meaning named procedures that Claude can follow.

Environment:
- TV: Samsung QN85C 65" (Neo QLED, 2023, Tizen). Tizen 7 at release; it may already have
  the One UI Tizen (Tizen 9) update.
- Location: Ukraine. Streaming subscriptions: Netflix, MEGOGO, Sweet.tv, YouTube Premium.
- AI: Claude Pro subscription only. No Anthropic API key. No paid services: the monthly cost
  must stay at zero beyond the Pro subscription.
- Devices: a PC or laptop and phones. No home server, NAS or Raspberry Pi.
- Me: a senior Java developer (Java, Spring Boot, PostgreSQL, Kafka, Docker). I review specs and
  can run hardware tests on the TV.

Before starting you, I put two files in the repo: this prompt at
`docs/product/kickoff-prompt.md` and a research report in `docs/research/`. Read the report before
you write specs. The parts you need most are summarised below. Treat the kickoff prompt as the
original statement of intent; once `vision.md` exists, `vision.md` wins.
</context>

<research_findings>
Treat "verified" items as reliable. Treat "reported" and "unverified" items as hypotheses that
the project must test on the real TV before depending on them.

Architecture decision already made: the agent "brain" is the official Claude app. That means
Claude Desktop now, and the Claude mobile app in voice mode later. Claude controls the TV through
our own MCP server, which runs on my PC and talks to the TV over the home network. Nothing runs on
the TV itself: there is no Claude app for Tizen, and sideloading needs per-device certificates.

Delivery stages:
- Stage 1: an MCP server over stdio, registered in Claude Desktop on the PC. No internet exposure.
- Stage 2 (later): the same server gets the Streamable HTTP transport and OAuth. It is published
  over HTTPS on port 443 through a tunnel and added as a custom connector, so the phone can use it.
  Verified: custom connectors need a publicly reachable HTTPS server on port 443, and local stdio
  servers work only in Claude Desktop. Unverified: whether mobile voice mode calls custom
  connectors. Stage 2 starts with a spike that tests this.

TV control (Samsung local API):
- Verified (library source code): WebSocket on wss://<tv>:8002 (8001 without TLS),
  channel `samsung.remote.control`. It supports key presses, app launch through `ed.apps.launch`
  (DEEP_LINK / NATIVE_LAUNCH, optional metaTag), text input through `SendInputString`
  (base64 UTF-8) followed by `SendInputEnd`, and opening the browser at a URL
  (app `org.tizen.browser`). REST on `http(s)://<tv>:800x/api/v2/`: `applications/{id}`
  GET returns whether the app is running, POST launches it, DELETE closes it.
- Verified: on first connection the TV shows a pairing prompt and returns a token, which must be
  stored and reused. The TV setting Access Notification should be "First Time Only". The PC and
  TV must be on the same subnet. The TV can be powered on with Wake-on-LAN (it must be enabled on
  the TV).
- Verified limits: there is no screenshot and no way to read on-screen text. Volume can't be read.
  There is no reliable "current foreground app" query. The installed-apps list is often empty on
  newer TVs. No API installs apps from the Samsung store, so installing means navigating menus with
  key presses, with no feedback.
- Reported: app IDs are Netflix `3201907018807`, YouTube `111299001912`, browser
  `org.tizen.browser`. MEGOGO and Sweet.tv IDs are not public and must be read from the TV.
- Reported: on Tizen 9 firmware DEEP_LINK was sometimes silently ignored. Robust launch is a
  ladder with a check after each step (`GET applications/{id}`): DIAL launch (Netflix body
  `m=https://www.netflix.com/watch/{id}&source_type=4`) → DEEP_LINK → REST POST → NATIVE_LAUNCH.
  The open-source project smartest-tv implements this ladder in Python and is a useful reference.
- No maintained Java library for this protocol was found. Implement it in Java, using the Python
  library samsungtvws (xchwarze/samsung-tv-ws-api, v3.0.7, Nov 2026) as the protocol reference.
- SmartThings cloud API: out of scope for v1. New personal tokens expire after 24 hours, the
  "current app" attribute has been broken on a 2023 model since about August 2026, and it offers
  nothing the local API doesn't.

Content discovery:
- Verified: the TMDB API is free for non-commercial use. It requires attribution to TMDB and, for
  watch-provider data, to JustWatch. Watch providers are queried per region (`watch_region=UA`) and
  return no deep links.
- Unverified: whether MEGOGO and Sweet.tv appear among TMDB/JustWatch providers for Ukraine.
  One API call answers this: `/watch/providers/movie?watch_region=UA`.
- Verified: MEGOGO and Sweet.tv have no public API, and their search pages disallow crawlers in
  robots.txt. Do not scrape them. For those services, Claude's own web search plus in-app search
  on the TV (launch the app, then type the title) is the intended path.
- History import: Netflix lets you download viewing activity as CSV; YouTube history comes from
  Google Takeout (`watch-history.json`). MEGOGO and Sweet.tv have no export, so our own request log
  and my feedback are the only source there.

Java stack (check current versions on official pages before pinning them):
- Spring AI 2.x includes the official MCP Java SDK. It has `@McpTool` annotations and starters for
  an stdio server (`spring-ai-starter-mcp-server`) and a Streamable HTTP server
  (`spring-ai-starter-mcp-server-webmvc`). It requires Spring Boot 4.x. Spring AI 2.1 GA
  (Nov 2026) ships MCP Java SDK 2.2.0. Sources disagree on whether Streamable HTTP is the default
  transport or needs `spring.ai.mcp.server.protocol=STREAMABLE`, so check the reference docs.
- Using Spring is the default because it is my stack. You may propose plain MCP Java SDK in an ADR
  if you find a concrete reason, for example startup time of an stdio server.
  </research_findings>

<constraints>
These come from Anthropic's terms, my budget and safety. Each has a reason; keep them in the
specs as constraints.
- The product is an MCP server used by official Claude apps. Do not build anything that uses my
  Claude subscription programmatically. That rules out the Claude Agent SDK with subscription
  login, extracted OAuth tokens and an always-on daemon that calls `claude -p`. Anthropic does not
  permit subscription credentials in other tools, and an always-on `claude -p` daemon is a grey
  area that could cost me the account.
- Zero recurring cost. Free tiers only, for non-commercial personal use. Any external account
  (TMDB API key, tunnel provider) is created by me. Ask me, and read keys from environment
  variables or a gitignored local config.
- Security: never expose the TV's ports (8001/8002/8080/9197) or the MCP server to the internet in
  stage 1. The TV pairing token, API keys and personal data go in gitignored files only. In stage
  2 only the MCP endpoint is published, behind OAuth.
- stdio MCP servers use stdout for the protocol. All logging must go to stderr or a file;
  anything else printed to stdout breaks the connection with Claude Desktop.
- Respect robots.txt and the terms of every service. No DRM circumvention, no account sharing.
</constraints>

<methodology>
Spec-driven development. The specs are the source of truth for behaviour; code and tests are
derived from them and must trace back to them.

Per feature, the loop is:
1. Spec: write or update `docs/specs/<area>/<FEATURE-ID>-<slug>.md` from the spec template.
   Requirements get stable IDs (for example `TV-LAUNCH-R3`) and use EARS-style wording ("When…,
   the system shall…"). Each spec has acceptance criteria, out-of-scope items, open questions,
   a verification method and a changelog.
2. Approval gate:
    - A spec that changes product behaviour, scope, external dependencies or constraints needs my
      approval. The agent asks me and records "approved-by: user, <date>".
    - A spec that only refines an already approved parent spec, without new product decisions,
      may be self-approved. The agent records "approved-by: agent (refinement of <parent>)".
3. Plan: list the tasks inside the spec under a "Plan" section, short and ordered.
4. Implement with tests. Test names or `@DisplayName` include the requirement ID. Production code
   that implements a requirement has a one-line `// Implements: TV-LAUNCH-R3` comment at the
   relevant method, so `grep` for an ID finds the spec, code and tests.
5. Verify. Automated checks run against a fake TV (an in-process WebSocket/HTTP server that
   imitates the Samsung API), so most behaviour is testable without hardware. Behaviour that needs
   the real TV gets an on-device check that I perform. Visual results can't be confirmed by an
   agent, so for those the agent asks me what the TV shows.
6. Update the state: spec status, `features.json`, `PROGRESS.md`. If implementation revealed that
   the spec was wrong, fix the spec and add a changelog line explaining why. Then commit.

Architecture decisions go in `docs/decisions/ADR-NNNN-<slug>.md` (context, decision,
alternatives, consequences). Decisions are not re-argued in later sessions unless new evidence
appears; when that happens, write a new ADR that supersedes the old one.
</methodology>

<repository_layout>
Create this layout. Adjust it if you have a concrete reason, and record the reason in an ADR.

- `AGENTS.md`: the canonical agent instructions, readable by any coding agent. Short; see below.
- `CLAUDE.md`: imports `@AGENTS.md`. It contains only Claude Code-specific notes such as the
  subagent and skill names.
- `README.md`: for humans. What the project is, how to build and run it, and how to register it
  in Claude Desktop.
- `PROGRESS.md`: the handoff file. At the top is a "Current state" section that each session
  rewrites: what works, what is broken, what is in progress, what needs my action, and the
  recommended next feature. Below it is a "Session log" that each session appends to, newest
  first, in 3–6 lines per session.
- `features.json`: the machine-readable backlog (schema below). JSON, because agents are less
  likely to rewrite structured data by accident than Markdown.
- `docs/README.md`: the documentation map. One line per document: what it is and when to read it.
  It is the entry point for navigation.
- `docs/product/vision.md`: problem, user, voice scenarios, non-goals, constraints, success
  criteria.
- `docs/architecture/overview.md`: components, data flow, interfaces between modules, and how to
  test without the TV.
- `docs/specs/<area>/`: feature specs. Templates live in `docs/specs/_templates/`.
- `docs/decisions/`: ADRs.
- `docs/research/`: the research report and later spike findings. This folder is evidence, not
  instructions.
- `docs/device/qn85c.md`: facts measured on my TV (firmware, Tizen version, app IDs, what works and
  what doesn't), each with a date. Agents update it after every on-device check.
- `scripts/init.(sh|ps1)`: one command that builds, starts whatever is needed and runs a smoke
  check. Provide a script for my OS (the interview tells you which).
- `scripts/verify.(sh|ps1)`: the full automated check (build, tests, repo checks).
- `.claude/settings.json`: deny rules for reading secret files (the pairing token, the local config
  with keys). It also gets a Stop hook that runs the verify script, so a session can't end with a
  red build. A Stop hook fires every time the agent ends a turn, including when it stops to ask me
  a question. So add it only once the build is green (end of step 4), keep verify fast (aim for
  under a minute), and let the hook script exit successfully when nothing under the source folders
  changed since the last green run.
- `.claude/agents/spec-reviewer.md`: a read-only subagent (tools: Read, Grep, Glob). It compares a
  diff against its spec and reports unmet requirements, missing tests and spec drift.
- `.claude/skills/`: procedures that agents use only sometimes. At least:
    - `write-spec`: how to write and approve a spec using the template.
    - `on-device-check`: how to prepare and run a hardware check with me and record the result in
      `docs/device/qn85c.md`.
- Java source in a multi-module build. A suggested split, to be confirmed in an ADR:
    - `tv-client`: pure Java, no Spring. The Samsung protocol, a pairing token store, Wake-on-LAN
      and the launch ladder.
    - `tv-fake`: the fake TV used in tests.
    - `catalog`: TMDB access and provider lookup.
    - `memory`: preferences, the request log and feedback.
    - `mcp-server`: the Spring Boot application that exposes MCP tools, prompts and resources.
- Repo checks run as part of verify:
    - `features.json` matches its schema.
    - Every feature with status "spec-approved" or later points to an existing spec file.
    - Every requirement ID mentioned in a test exists in some spec.
      </repository_layout>

<features_json>
Use this shape for each entry:

```json
{
  "id": "F-TV-003",
  "title": "Launch an app by alias",
  "epic": "E1-tv-control",
  "spec": "docs/specs/tv-control/F-TV-003-launch-app.md",
  "status": "planned | spec-draft | spec-approved | in-progress | awaiting-device-check | done | blocked",
  "depends_on": ["F-TV-001"],
  "verification": {
    "automated": "<exact command, e.g. ./gradlew :tv-client:test --tests '*LaunchApp*'>",
    "on_device": "User confirms Netflix opens on the TV within 10 s"
  },
  "passes": false,
  "notes": ""
}
```

Rules:
- Agents may change `status`, `passes` and `notes`.
- New features may be added; record the reason in `notes`.
- Agents never delete entries or edit another feature's acceptance criteria in place. Scope
  changes go through the spec and its approval gate.
- `passes` becomes true only after the automated checks pass and, if `on_device` is set, after I
  confirmed the on-device result in this session.
  </features_json>

<initial_backlog>
Turn this into specs and `features.json` entries. Split it further where that helps. Order by
dependency and by value to me.

- E0 Foundation: build, fake TV, repo checks, the stdio MCP server skeleton with a `tv_status`
  tool, and registration in Claude Desktop.
- E1 TV control: pairing and token storage, Wake-on-LAN power on, power off, key sequences,
  launching apps by alias with the verified ladder, an "is app running" check, opening a URL in
  the TV browser, typing text, and discovering the MEGOGO and Sweet.tv app IDs.
- E2 Device spike: an on-device test matrix for my QN85C. Record the results in
  `docs/device/qn85c.md`. Run this early, because several E1 assumptions depend on it.
- E3 Catalog:
    - Title search through TMDB (uk-UA with English fallback).
    - The UA provider check and a "where to watch" answer.
    - Playing a title: Netflix by ID through DIAL; MEGOGO and Sweet.tv through in-app search
      macros.
    - Expose these as MCP tools, so that Claude combines them with its own web search.
- E4 Memory:
    - A preference profile.
    - A log of every tool call and request.
    - Explicit feedback ("liked it" / "didn't").
    - Standing instructions.
    - Import of Netflix CSV and YouTube Takeout history.
    - Storage choice goes in an ADR. An embedded file database is the default; nothing extra should
      have to run.
- E5 Skills and prompts:
    - MCP prompts for the main scenarios.
    - A `SKILL.md` and project instructions that I can upload to a claude.ai Project, explaining how
      to use the tools.
    - Recommendations limited to my subscriptions.
- E6 Stage 2 remote access:
    - Starts with a spike: does Claude mobile voice mode call a custom connector?
    - Then the Streamable HTTP transport, OAuth 2.0 with PKCE (Home Assistant's MCP server is a
      working example of the flow Claude expects), and a free HTTPS tunnel.
    - Gated on my approval after the spike.
- E7 TV maintenance: key-press macros for installing an app from the store and for common
  settings fixes. Each macro runs step by step with my confirmation, because there is no screen
  feedback. Lowest priority.
  </initial_backlog>

<agents_md_requirements>
`AGENTS.md` is loaded into every session of every agent, so every line costs attention on every
task. Keep it under about 120 lines and include only what an agent can't work out from the repo.
That means:
- The two-sentence project purpose and the constraints that are easy to violate: no programmatic
  use of the Claude subscription, zero cost, never expose the TV, logging to stderr only.
- Exact commands: build, run one test class, verify, init, and run the MCP server locally.
- The session start routine:
    1. Confirm the working directory.
    2. Read `PROGRESS.md` ("Current state") and the last few commits.
    3. Open `features.json` and pick the recommended or highest-priority unblocked feature.
    4. Read its spec and the docs it links to.
    5. Run the init script and make sure the build is green before changing anything.
    6. If it's red, fixing it is the first task.
- Working rules:
    - One feature per session.
    - No implementation without an approved spec.
    - Requirement IDs in tests and `Implements:` comments.
    - Update the spec when reality differs from it.
    - Small commits that reference the feature ID.
    - Leave the tree clean and green.
- The session end routine:
    1. Run verify.
    2. Run the spec-reviewer (or an equivalent independent review) against the spec.
    3. Update `features.json`, the spec status, `docs/device/qn85c.md` if hardware was touched, and
       `PROGRESS.md`.
    4. Commit.
    5. Give a short report: what changed, what is verified, what needs my action.
- When to stop and ask me:
    - A product decision or scope change.
    - Anything that costs money or needs an account.
    - Any step that needs physical action on the TV (pairing prompt, confirming what is on screen).
    - Anything irreversible.
    - Two failed attempts at the same problem.
- Pointers: `docs/README.md` for the doc map, and the skills for less frequent procedures.

Do not put the architecture or file listing into `AGENTS.md`; agents read the repo and
`docs/README.md`. Write rules in plain language with a reason where it isn't obvious, and don't use
capital letters for emphasis. If a rule must never be broken, enforce it with a hook, a deny rule or
a repo check instead of adding emphasis.
</agents_md_requirements>

<this_session>
Work in this order. Commit at the end of each step, so a usage-limit interruption leaves a state
another agent can resume.

1. Read `docs/research/`. Then interview me in one round of questions about what changes the
   build:
    - The PC's OS.
    - Maven or Gradle.
    - JDK version (default: the newest LTS supported by the current Spring Boot).
    - The TV's IP and MAC address, and whether it's on the same subnet as the PC.
    - Whether to use Docker for stage 1. Warn me that Wake-on-LAN broadcasts and LAN access from
      Docker Desktop may not work on every OS; running the jar directly is the fallback.
    - Whether I already have a TMDB API key.
    - My language and dubbing preferences for content.
      For anything else, choose a sensible default and record it in an ADR.
2. Write `docs/product/vision.md`, `docs/architecture/overview.md` and the first ADRs: build tool,
   module split, MCP library, storage, test strategy with the fake TV. Then stop and ask me to
   review the vision and architecture. Continue after my answer.
3. Create the repository layout, the spec templates, `features.json` with the whole initial
   backlog (status "planned" or "spec-draft"), `PROGRESS.md`, `AGENTS.md`, `CLAUDE.md`,
   `docs/README.md`, the scripts, `.claude/settings.json`, the spec-reviewer subagent and the two
   skills.
4. Write and get approval for the E0 specs, then implement E0:
    - The build and modules.
    - The fake TV.
    - The repo checks.
    - The stdio MCP server with `tv_status`, which pings the TV and reports reachability and model
      info. Behind the fake TV in tests; against the real TV when the config points at it.
    - README steps to register the server in Claude Desktop.
    - Then add the Stop hook described above and check that it passes on the green build.
5. Write the E2 device-spike spec with a concrete test matrix: pairing, token reuse, WoL, each
   launch-ladder step for Netflix and YouTube, browser URL, text input, and the installed-apps
   list. Do not run it unless I say I'm next to the TV.
6. Final check: start a fresh read-only review (the spec-reviewer, or a subagent that hasn't seen
   this session) with only this instruction: "You are a new agent. Using only the repository,
   explain what this project is, what state it's in, and what you would do next, and list anything
   that confused you." Fix what confused it. Then finish with the session end routine.

Done for this session means:
- `scripts/verify` is green.
- A fresh agent can answer "what is this, what's the state, what's next" from the repo alone.
- E0 is done.
- The E1 and E2 specs exist as drafts or approved.
- `PROGRESS.md` tells the next agent exactly where to start.

A final message from you is a report, not proof. Proof is a green verify run and up-to-date state
files.
</this_session>