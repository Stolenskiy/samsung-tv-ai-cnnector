# TV Agent

Control Samsung Tizen TVs on your home network by voice or text through the official Claude apps.
TV Agent is a local MCP server written in Java. Claude Desktop starts it on your PC; Claude calls
its tools; the server talks to your TVs over the Samsung local API (REST, WebSocket, DIAL,
Wake-on-LAN). Nothing is installed on the TV, nothing is exposed to the internet, and nothing
costs money beyond your Claude subscription.

Status: early development. What works today is listed in [`PROGRESS.md`](PROGRESS.md); the
plan is in [`features.json`](features.json) and [`docs/`](docs/README.md).

## Requirements

- JDK 25 (for example Eclipse Temurin 25). Check with `java -version`.
  - macOS: `brew install --cask temurin@25`, or a JDK in `~/Library/Java/JavaVirtualMachines`.
  - Windows: `winget install EclipseAdoptium.Temurin.25.JDK`.
  - Linux: your distribution's `openjdk-25-jdk` package or a Temurin archive.
- The PC and the TVs on the same subnet (Samsung refuses remote-control connections across
  subnets).
- On each TV (menu names vary by model year): Settings › General › External Device Manager ›
  Device Connection Manager › Access Notification: "First Time Only". For power-on over the
  network: Settings › General › Network › Expert Settings › "Power On with Mobile" (Wake-on-LAN).

## Build and check

```sh
./scripts/verify.sh      # Windows: .\scripts\verify.ps1   (build, tests, repo checks)
./scripts/init.sh        # Windows: .\scripts\init.ps1     (verify + smoke check + Claude Desktop snippet)
```

The jar is `mcp-server/build/libs/tv-agent.jar`.

## Configure your TVs

The server reads `config.yml` from `TV_AGENT_HOME` (default `~/.tv-agent`; on Windows
`%USERPROFILE%\.tv-agent`). Pairing tokens are written to `TV_AGENT_HOME/secrets/`. Keep both out
of version control.

```yaml
# ~/.tv-agent/config.yml (example addresses; find yours in the router or the TV's network menu)
tv-agent:
  status-timeout: 3s            # optional; how long tv_status waits for a TV
  pairing-timeout: 30s          # optional; how long tv_pair waits for you to accept the prompt
  power-on-timeout: 20s         # optional; how long tv_power_on waits for the TV to report "on"
  tvs:
    - id: qn85c                 # short id used in tool calls and logs
      name: Samsung QN85C 65    # free text
      rooms: [bedroom, спальня] # aliases you may say ("on the bedroom TV")
      host: 192.0.2.10          # IP address of the TV
      mac: "00:00:5E:00:53:01"  # for Wake-on-LAN: the wifiMac field of the TV's device info
      # wol-broadcast: 192.0.2.255  # optional; where wake packets go (default 255.255.255.255)
      default: true             # used when you don't name a TV
      # rest-port: 8001         # optional; ws-port: 8002 (the TV's secure remote-control port)
    - id: living-room
      name: Samsung 55
      host: 192.0.2.11
      mac: "00:00:5E:00:53:02"
```

Environment variables override single settings, for example `TV_AGENT_STATUS_TIMEOUT=5s`.

Find a TV's address and model without pairing: `curl http://<tv-ip>:8001/api/v2/` returns its
device info. `./scripts/init.sh` prints the status of every configured TV.

## Pair with a TV

Keys, app launch and text input need pairing once per TV. Ask Claude, for example "Pair with the
bedroom TV" (tool `tv_pair`). The TV shows an allow/deny prompt for "TV Agent": accept it with the
remote within the pairing timeout (30 seconds unless `pairing-timeout` is set). The token and the
TV certificate's fingerprint are stored in `TV_AGENT_HOME/secrets/tv-<tv id>.token` (owner-only). `tv_status` shows `paired` for each TV.
If you denied the prompt, allow "TV Agent" in the TV's Device Connection Manager (Settings >
General > External Device Manager) and pair again. After a TV is replaced or reset, pairing reports
`CERTIFICATE_CHANGED`; pair again with `reset: true`.

## Turn a TV on

Ask Claude, for example "Turn on the bedroom TV" (tool `tv_power_on`). It sends Wake-on-LAN packets
to the TV's `mac` and waits until the TV reports power state "on" (up to 20 seconds unless
`power-on-timeout` is set). The TV probably needs "Power On with Mobile" switched on (see
Requirements; not yet confirmed on our TVs). A TV
in standby may still answer the network with an empty power state, so `tv_status` showing a TV as
reachable does not mean it is on. If nothing happens, set `wol-broadcast` to the broadcast address
of the TV's subnet.

## Register in Claude Desktop

1. Run `./scripts/init.sh`; its last output is a ready `mcpServers` entry with absolute paths to
   your JDK 25 `java` and the jar.
2. Open the Claude Desktop config file (Claude Desktop › Settings › Developer › Edit Config):
   - macOS: `~/Library/Application Support/Claude/claude_desktop_config.json`
   - Windows: `%APPDATA%\Claude\claude_desktop_config.json`
3. Merge the entry into `mcpServers`, for example:

   ```json
   {
     "mcpServers": {
       "tv-agent": {
         "command": "/path/to/jdk-25/bin/java",
         "args": ["-jar", "/path/to/repo/mcp-server/build/libs/tv-agent.jar"]
       }
     }
   }
   ```

4. Quit Claude Desktop completely and start it again. The tools appear under the connectors /
   tools menu of a new chat. Ask: "What is the status of my TV?"
5. Logs: `~/.tv-agent/logs/tv-agent.log` (the server never writes logs to stdout, which carries
   the MCP protocol).

Claude Code (for debugging):
`claude mcp add tv-agent -- java -jar /path/to/repo/mcp-server/build/libs/tv-agent.jar`.

## Project layout and contributing

Agents and humans start with [`AGENTS.md`](AGENTS.md) and [`docs/README.md`](docs/README.md).
Behaviour is specified in `docs/specs/` before it is implemented; decisions are in
`docs/decisions/`.

## Third-party notices

The Samsung protocol implementation follows the open-source Python library
[samsungtvws](https://github.com/xchwarze/samsung-tv-ws-api) as a reference; no code is copied.
Samsung, Tizen, Netflix, YouTube, MEGOGO and Sweet.tv are trademarks of their owners. This project
is not affiliated with any of them.
