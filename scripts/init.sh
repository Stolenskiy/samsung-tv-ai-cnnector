#!/usr/bin/env bash
# One command for a fresh checkout or a new session:
# 1. builds and tests everything,
# 2. starts the MCP server jar over stdio and calls tv_status for the TVs in
#    ${TV_AGENT_HOME:-~/.tv-agent}/config.yml (read-only probes, nothing changes on the TVs),
# 3. prints the snippet for claude_desktop_config.json.
# Implements: FND-BUILD-R4
set -euo pipefail
cd "$(dirname "$0")/.."
./gradlew build --console=plain "$@"
./gradlew --quiet :mcp-server:smoke
./gradlew --quiet :mcp-server:claudeDesktopConfig
