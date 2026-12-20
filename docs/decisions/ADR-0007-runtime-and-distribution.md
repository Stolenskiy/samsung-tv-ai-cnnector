# ADR-0007: Run the jar directly in stage 1; Docker image in stage 3

- Status: accepted (user reviewed the architecture, 2026-12-20)
- Date: 2026-12-20
- Deciders: agent, from the kickoff interview ("run the jar directly in stage 1; later anyone
  should start it in Docker with one command")

## Context

Claude Desktop starts stdio servers as child processes. Wake-on-LAN uses UDP broadcast and TV
discovery uses SSDP multicast. Docker Desktop on macOS and Windows runs containers in a VM, where
broadcast and multicast to the home LAN are unreliable; Linux with `--network host` passes them.

## Decision

- Stage 1: Claude Desktop runs `java -jar mcp-server/build/libs/tv-agent.jar` (absolute paths in
  `claude_desktop_config.json`); `scripts/init` builds it and prints the snippet.
- Stage 3 (epic E8): a Docker image (JDK 25 runtime, `TV_AGENT_HOME=/data` as a volume) and a
  documented one-command start. Whether Docker Desktop can deliver Wake-on-LAN, and what the
  fallback is, is the first spike of that epic.

## Alternatives

- Docker in stage 1: adds VM networking problems before the basics work.
- Native image (GraalVM) for faster startup: possible later if startup becomes a problem; not
  needed now.

## Consequences

Stage 1 users need JDK 25 on the PC. The jar must not depend on its working directory, because
Claude Desktop starts it from an arbitrary one.
