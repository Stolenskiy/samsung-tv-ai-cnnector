# Vision: TV Agent

Status: approved-by: user, 2026-12-20.
This document supersedes `kickoff-prompt.md` as the statement of intent. Changes to it need user
approval and a changelog line.

## Problem

The owner wants to control the Samsung TVs at home by voice through Claude: find where a film is
available among the household's subscriptions and open it, get recommendations limited to those
subscriptions, open pages in the TV browser and get step-by-step help with TV maintenance. The TVs
have no Claude app, the Samsung voice assistant (Bixby) does not know the subscriptions, and the
streaming services do not share catalogs with each other.

## Users

- Primary: the owner, a household with several Samsung TVs in different rooms, one Claude Pro
  subscription, no home server. Talks to Claude in Ukrainian.
- Later (stage 3): anyone with Samsung Tizen TVs and their own Claude subscription who runs the
  server with one Docker command. Nothing in the product may assume the owner's TVs, subscriptions
  or region.

## How it works (one paragraph)

The "brain" is the official Claude app: Claude Desktop now, the Claude mobile app in voice mode
later. Claude calls tools of our MCP server, which runs on the user's PC (Windows, macOS or Linux)
and talks to the TVs over the home network through the Samsung local API (REST, WebSocket, DIAL,
Wake-on-LAN). The server also keeps the user's preferences, standing instructions and a log of
requests. Claude finds where a title is available with its own web search; a TMDB catalog is a
later, optional addition (deferred by the user on 2026-12-20). Nothing runs on the TVs.

## Household inventory (measured 2026-12-20, details in `docs/device/`)

| Id (config) | TV | Year | Notes |
|---|---|---|---|
| `qn85c` | Samsung QN85C 65" Neo QLED | 2023 | Bedroom; the default TV; primary target of v1, all on-device checks start here |
| `neo-qled-55` | Samsung QN1EF 55" Neo QLED | 2025 | Second TV, supported through the same API |
| `crystal-55` | Samsung DU7100 55" Crystal UHD | 2024 | Third TV, supported through the same API |

All three answer the local REST API and report token authentication support. Rooms of the other
two TVs are not assigned yet; they are addressed by id or name. MEGOGO and Sweet.tv are installed
on the QN85C (user, 2026-12-20).

## Voice scenarios

| Id | The user says | Expected result | Stage |
|---|---|---|---|
| S1 | "Find which of my subscriptions has <film> and open it." | Claude says where it is available (UA region) and opens it on the TV: by title ID where the service allows it (Netflix), otherwise opens the app and types the title into its search. | 1 |
| S2 | "Recommend something based on what I like, only from my subscriptions." | 3–5 suggestions available in the user's subscriptions, respecting language rules and past feedback. | 1 |
| S3 | "Find <film> in the TV browser." | The TV browser opens a search page for the film. | 1 |
| S4 | "Install <app>" / "Fix <problem>" on the TV. | A step-by-step key-press procedure, each step confirmed by the user, because the server cannot see the screen. | 1 (lowest priority) |
| S5 | "Turn on the TV", "Open YouTube", "Turn it off", "Type <text>". | Basic control works on the chosen TV. | 1 |
| S6 | "Remember that I…", "I liked it", "What did I watch last week?" | Preferences, feedback and standing instructions persist across sessions and clients; every request is logged. | 1 |
| S7 | "…on the bedroom TV." | The command goes to the named TV; without a name it goes to the default TV. | 1 |
| S8 | Any of the above, spoken to the phone on the sofa. | Works through Claude mobile voice mode, or through dictation if voice mode does not call custom connectors. | 2 |
| S9 | Someone else runs one Docker command with their own TVs. | The server starts, discovers or accepts their TVs and works with their Claude app. | 3 |

## Content preferences (initial standing instructions)

- Audio language order: Ukrainian dubbing, then original audio with Ukrainian subtitles, then
  original audio with English subtitles.
- No content in Russian at all: no Russian audio, no Russian subtitles, no Russian-language
  versions or sources.
- Subscriptions: Netflix, MEGOGO, Sweet.tv, YouTube Premium; region UA. These are user settings,
  not product constants.

The memory epic (E4) stores these as editable standing instructions; this section is their seed.

## Delivery stages

1. Stage 1: MCP server over stdio, registered in Claude Desktop on the PC; the jar runs directly.
   No internet exposure.
2. Stage 2: the same server gets Streamable HTTP and OAuth, is published over HTTPS on port 443
   through a free tunnel and added as a Claude custom connector for the phone. Starts with a spike
   that checks whether mobile voice mode calls custom connectors; gated on user approval.
3. Stage 3: a Docker image and a one-command start for anyone (`docker run` or `docker compose`),
   including first-run TV discovery and pairing. Gated on user approval.

## Non-goals

- Any software on the TV itself (no Tizen app, no sideloading).
- Using the Claude subscription programmatically: no Agent SDK with subscription login, no
  extracted OAuth tokens, no daemon that calls `claude -p`.
- Our own speech recognition or speech synthesis.
- Reading the TV screen, its on-screen text, volume or the foreground app (the API does not offer
  it; on-device checks may find partial signals).
- SmartThings cloud API in v1.
- Scraping MEGOGO or Sweet.tv, DRM circumvention, account sharing.
- TV brands other than Samsung Tizen.
- Paid services of any kind.

## Constraints (each with its reason)

| Id | Constraint | Reason |
|---|---|---|
| C1 | The product is an MCP server used by official Claude apps; nothing uses the Claude subscription programmatically. | Anthropic does not permit subscription credentials in other tools; an always-on `claude -p` daemon could cost the account. |
| C2 | Zero recurring cost: free tiers only, non-commercial personal use. External accounts (TMDB, tunnel) are created by the user; keys come from environment variables or gitignored local files. | Budget is the Pro subscription only. |
| C3 | Stage 1 never exposes the TV ports (8001/8002/8080/9197) or the MCP server to the internet. In stage 2 only the MCP endpoint is published, behind OAuth. | Anyone reaching those ports controls the TV. |
| C4 | Pairing tokens, API keys and personal data (LAN addresses, MAC addresses, device IDs, viewing history) live outside the repository. | The repository may become public for stage 3. |
| C5 | stdout of the stdio server carries only MCP protocol messages; logs go to stderr or a file. | Anything else on stdout breaks the connection with Claude Desktop. |
| C6 | Respect robots.txt and the terms of every service. | Legal and account safety. |
| C7 | Runs on Windows, macOS and Linux. | The owner uses several machines; stage 3 users can have any OS. |
| C8 | Multi-step navigation without screen feedback runs one step at a time with user confirmation. | The server cannot see the result of a key press. |

## Success criteria

Stage 1 is successful when, from Claude Desktop on the owner's PC:
1. "Turn on the TV and open Netflix" works on the QN85C within 15 s in 9 of 10 attempts.
2. "Where can I watch <film>?" names which of the user's subscriptions have it in the UA region,
   found with Claude's web search (TMDB/JustWatch data only if the deferred TMDB features are
   approved later, then with attribution).
3. A Netflix title opens by its ID; MEGOGO and Sweet.tv open with the title typed into their search.
4. Each of S5 and S7 works on all three TVs.
5. Every tool call is in the request log; a preference saved in one session is used in the next.
6. Monthly cost stays at zero and no TV port is reachable from the internet.

Stage 2 is successful when a spoken request on the phone produces a tool call visible in the
server log (or the dictation fallback is documented as the supported path).

Stage 3 is successful when a person who has never seen the repository starts the server with one
documented Docker command and controls their TV from Claude.

## Changelog

- 2026-12-20: approved by the user with changes: TMDB deferred, QN85C is the bedroom default TV,
  no Russian-language content at all, MEGOGO and Sweet.tv are installed on the QN85C.
- 2026-12-20: first draft from the kickoff prompt, the research report and the kickoff interview
  (added: three TVs and S7, stage 3 Docker distribution, C7 cross-platform, content language rules).
