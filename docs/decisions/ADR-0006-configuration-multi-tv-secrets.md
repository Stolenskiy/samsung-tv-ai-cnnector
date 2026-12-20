# ADR-0006: Configuration home, several TVs, secrets outside the repository

- Status: accepted (user reviewed the architecture, 2026-12-20); how `config.yml` is loaded is
  superseded by ADR-0009
- Date: 2026-12-20
- Deciders: agent, from the kickoff interview (several TVs in different rooms; later anyone may
  run it in Docker)

## Context

The household has three Samsung TVs (`docs/device/`), and the owner will control each of them.
Stage 3 makes the server usable by other people, so nothing may assume the owner's network, and
the repository may become public (C4). Agents must not read pairing tokens or API keys.

## Decision

- One local home directory, `TV_AGENT_HOME` (default `~/.tv-agent`; `/data` in Docker), with
  `config.yml`, `secrets/`, `data/`, `logs/`. Spring imports `config.yml` through
  `spring.config.import=optional:file:${TV_AGENT_HOME}/config.yml`, so environment variables can
  override any value.
- `config.yml` lists TVs under `tv-agent.tvs[]`: `id`, `name`, `rooms` (aliases), `host`, `mac`,
  `default`. Exactly one TV is the default when more than one is configured.
- Every TV tool takes an optional `tv` argument (id, name or room alias); without it the default TV
  is used. `tv_status` without `tv` reports all TVs.
- Pairing tokens are stored per TV id in `secrets/`. If the deferred TMDB features are approved,
  the TMDB token comes from the environment variable `TMDB_API_TOKEN` or `secrets/tmdb.token`.
- `.claude/settings.json` denies agent reads of `~/.tv-agent/secrets/**`; `.gitignore` excludes
  local config, tokens and `.env` files.
- The repository and its docs never contain real IP addresses, MAC addresses, device UUIDs or
  tokens; `docs/device/` records models, firmware and behaviour only.

## Alternatives

- Config inside the repository folder (gitignored): easy to commit by accident and does not map to
  a Docker volume.
- OS keychain for tokens: better at rest, but differs on each OS and in Docker; revisit if the
  repository becomes public with many users.
- A single TV now, several later: the tool signatures and token store would change; cheaper now.

## Consequences

The first run needs a `config.yml`; the README gives an example and `tv_status` explains what is
missing. A later `tv_discover` tool (SSDP) can generate the TV list, which helps stage 3.
