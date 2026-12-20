# One command for a fresh checkout or a new session:
# 1. builds and tests everything,
# 2. starts the MCP server jar over stdio and calls tv_status for the TVs in
#    $env:TV_AGENT_HOME (default ~/.tv-agent)/config.yml (read-only probes),
# 3. prints the snippet for claude_desktop_config.json.
# Implements: FND-BUILD-R4
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
& .\gradlew.bat build --console=plain @args
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& .\gradlew.bat --quiet :mcp-server:smoke
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& .\gradlew.bat --quiet :mcp-server:claudeDesktopConfig
exit $LASTEXITCODE
