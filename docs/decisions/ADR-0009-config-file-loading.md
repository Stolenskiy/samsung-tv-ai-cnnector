# ADR-0009: The server reads config.yml itself (supersedes the loading part of ADR-0006)

- Status: accepted
- Date: 2026-12-20
- Deciders: agent, after the user decided F-FND-004 Q1: a broken `config.yml` must be reported
  in the chat, not stop the server

## Context

ADR-0006 loaded `TV_AGENT_HOME/config.yml` through
`spring.config.import=optional:file:...`. Spring then fails at startup on malformed YAML or a
value of the wrong type (checked 2026-12-20: `rest-port: abc` and an unclosed `[` both stop the
jar). The Claude app shows only "server failed", with nothing in the chat.

## Decision

- `application.yml` no longer imports `config.yml`. `TvAgentConfigLoader` reads it with Spring's
  `YamlPropertySourceLoader` and binds `tv-agent.*` with Spring's `Binder`. The binder's sources
  are the environment first, then the file, so environment variables still override any value
  (FND-MCP-R3).
- A YAML error or a binding error becomes a configuration problem (FND-MCP-R4). The server then
  starts with no TVs, and every TV tool returns the problem.
- Everything else in ADR-0006 stands: `TV_AGENT_HOME`, the layout of `config.yml`, several TVs,
  and secrets in `secrets/`.

## Alternatives

- A custom `ConfigDataLoader` behind `spring.config.import`: it keeps the import line, but it
  needs `spring.factories` registration and still does not cover binding errors.
- Leaving startup failures and relying on `scripts/init.sh` to show them: rejected by the user.

## Consequences

`config.yml` holds only `tv-agent.*` settings. Spring settings placed there, such as
`logging.level`, are ignored. Set those as environment variables instead.
