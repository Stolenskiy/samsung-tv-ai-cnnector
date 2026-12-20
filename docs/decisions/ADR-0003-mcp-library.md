# ADR-0003: Spring AI MCP server starter, stdio first

- Status: accepted (user reviewed the architecture, 2026-12-20)
- Date: 2026-12-20
- Deciders: agent (kickoff default: Spring, the owner's stack)

## Context

Stage 1 needs an stdio MCP server for Claude Desktop; stage 2 needs Streamable HTTP with OAuth on
the same tools. Spring AI 2.1.1 ships the official MCP Java SDK (2.2.x), `@McpTool` annotations,
`spring-ai-starter-mcp-server` (stdio) and `spring-ai-starter-mcp-server-webmvc`. Its reference
docs (checked 2026-12-20) say: stdio is enabled with `spring.ai.mcp.server.stdio=true`; the WebMVC
starter selects SSE unless `spring.ai.mcp.server.protocol=STREAMABLE` is set explicitly.

## Decision

- Stage 1: `spring-ai-starter-mcp-server` with `spring.ai.mcp.server.stdio=true`,
  `spring.main.web-application-type=none`, banner off, logging to stderr/file.
- Tools are Spring beans with `@McpTool`/`@McpToolParam`; tool names use `snake_case` with an area
  prefix (`tv_`, `catalog_`, `memory_`).
- Stage 2: add the WebMVC starter with `protocol=STREAMABLE`; tools do not change.
- Startup time of the stdio server is measured in E0 and recorded in `PROGRESS.md`.

## Alternatives

- Plain MCP Java SDK without Spring: faster startup and fewer dependencies, but OAuth, config and
  HTTP for stage 2 would be hand-built. Revisit with a superseding ADR if measured stdio startup
  makes Claude Desktop time out or exceeds about 5 s.
- Python (samsungtvws, smartest-tv): rejected by the post-research decisions; Java only.

## Consequences

Spring Boot startup cost on every Claude Desktop launch; configuration is standard Spring
(environment variables and `config.yml` work out of the box). The Spring AI version pins the MCP
SDK version; upgrade them together.
