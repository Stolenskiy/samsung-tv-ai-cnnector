# Samsung QN85C 65" (config id `qn85c`): measured facts

Primary target of v1. Every entry has a date and the method. Agents update this file after each
on-device check (skill `on-device-check`). No IP addresses, MAC addresses, device UUIDs or tokens
here (ADR-0006); those live in the local `config.yml`.

## Identity (2026-12-20, `GET /api/v2/` from the PC, read-only)

| Field | Value |
|---|---|
| `modelName` | TQ65QN85CATXXC |
| `model` (platform code) | 22_PONTUSM_QTV |
| `name` | Samsung QN85CA 65 |
| `OS` | Tizen; `firmwareVersion` reported as "Unknown" by the API |
| API `version` | 2.0.25 |
| `TokenAuthSupport` | true |
| `ImeSyncedSupport` | true |
| `networkType` | wireless (Wi-Fi), same /24 subnet as the owner's Mac |
| `Language` / `countryCode` | uk_UA / PL (Smart Hub region is not UA; may affect the app store) |
| `developerMode` | 0 |
| DRM flags in `isSupport` | `DMP_DRM_PLAYREADY` false, `DMP_DRM_WIDEVINE` false (DLNA player, not apps) |

Firmware version and Tizen / One UI Tizen version: not yet read (needs the TV menu: Settings ›
Support › About This TV). Owner action, part of the E2 spike.

## Network endpoints (2026-12-20, read-only probes)

| Port | What answered | Method |
|---|---|---|
| 8001 | REST `/api/v2/` over HTTP | curl |
| 8002 | REST `/api/v2/` over HTTPS; WebSocket not opened yet (it would show a pairing prompt) | curl, openssl |
| 8080 | DIAL 2.2 REST: `/ws/app/<Name>` (the Application-URL) and `/ws/apps/<Name>` answer the same XML; `<link rel="run">` present | curl `GET` |
| 7678 | DIAL device description; header `Application-URL: http://<tv>:8080/ws/app/` | curl |
| 9197 | UPnP MediaRenderer (DMR) | SSDP |
| 9119 | Screen sharing service | SSDP |

TLS certificate on 8002: `CN=SmartViewSDK`, issuer `SmartViewSDK Root Ceritificate Authority`,
valid 2016-09-21 to 2036-09-21, SHA-256
`04:26:AC:7F:01:AF:E6:49:4C:5C:6C:00:80:70:CB:1D:AA:A3:C7:AB:F8:FC:F0:73:8F:D5:2C:33:33:62:EA:8A`.
The 2024 and 2025 TVs in the house present a different, shared certificate (see `other-tvs.md`),
so the certificate identifies the generation, not the device.

JDK 25 client check (2026-12-20, F-TV-001, read-only `GET /api/v2/` on 8002 with a trust manager
like `TvCertificateTrust`): HTTP 200 over TLSv1.3 `TLS_AES_256_GCM_SHA384`; the TV sends a chain
of 2 (leaf + SmartViewSDK CA); the leaf is RSA, `SHA256withRSA`, and its SHA-256 equals the one
above. So the JDK accepts the TV's TLS, and the pin applies to the leaf certificate.

## App status over REST (2026-12-20, `GET /api/v2/applications/{id}`)

| App id | Result |
|---|---|
| `3201907018807` (Netflix) | 200, `running: true`, `visible: false`, version 70.23.15090. The first request of the session returned an empty body; the repeat returned the JSON. |
| `111299001912` (YouTube) | 200, `running: true`, `visible: false`, version 2.1.513 |
| `org.tizen.browser` | 404: not the browser id on this TV |
| `3201907018784` (older browser id) | 404 |
| `3202010022079` (browser) | 200, `name: Browser`, version 5.4.05270 (found 2026-12-20 18:40 from the community list in the samsungtvws repository, `APPLICATIONS.md`) |
| `11101200001` (old Netflix id) | 404 |
| `/api/v2/applications/` (list) | 404: no installed-apps list over REST |

DIAL `GET /ws/apps/Netflix` and `/ws/apps/YouTube`: 200, `state: stopped` at the same time REST
said `running: true`. The two views disagree; the launch ladder must not rely on DIAL state.

Hypothesis for E2: `visible: true` marks the foreground app (two other TVs reported YouTube
`visible: true` while in use). If confirmed, it gives a partial "is this app on screen" check for
known app ids. Evidence so far: at 2026-12-20 18:40 the Browser was `running: true,
visible: true` while Netflix and YouTube were `running: true, visible: false`: one visible app
at a time. What the screen showed was not confirmed by the user, so this stays a hypothesis.

## Pairing with `tv_pair` (2026-12-20, F-TV-001 AC6, with the user at the TV)

Method: the built `tv-agent.jar` over stdio, `tv_pair` for `qn85c`, port 8002, client name
`TV Agent`. Before: `tv_status` reported `powerState: on`, `paired: false`; the spike pairing rows
(DEV-PAIR) had not run, so the TV had not seen this client name before. Firmware: not read.

| Step | Call | Tool result | What the user saw |
|---|---|---|---|
| 1 | `tv_pair` (no token stored) | `PAIRED` after 4.8 s; token and certificate fingerprint stored | A prompt from "TV Agent" over the current picture; pressed Allow |
| 2 | `tv_pair` again, no `reset` | `PAIRED` after 1.5 s: "the TV accepted the stored token without a prompt" | No prompt, nothing changed |

- The first time (no token), the QN85C shows the prompt; after Allow it sends the token, and the
  stored token later connects silently. This answers F-TV-001 Q4 for a client name the TV did not know.
- Timing: the user said the prompt appeared about 20 s after the spoken "starting" message.
  That message was relayed by voice and lagged behind the real call start. The tool returned
  `PAIRED` 4.8 s after the call started, and the TV sends the token only after Allow, so the
  prompt and Allow both fell within those 4.8 s. The 20 s is relay lag, not TV latency.
- Not covered: Deny, timeout, and port 8001 (DEV-PAIR-R3, R4). The spike tool `TvWs` was not
  used, so the matrix rows stay open.

## AC6 repeated, and Q5: a revoked token (2026-12-20/21, with the user at the TV)

Method: `tv_status` and `tv_pair` through Claude Code (the `tv-agent` MCP server, built jar), TV
`qn85c`, port 8002. Times and durations come from the server log. Firmware: not read. The TV menus
are in Ukrainian. Before: `tv_status` reported `paired: false`, so no usable pairing was stored
(no file, or one without a token or fingerprint). The log shows that the pairing from the section
above was usable at 23:40, when the second `tv_pair` used it. Cause, from timestamps and git
history (2026-12-21): the code changed the file name; nothing deleted the file. The servers of 23:39 and 23:40 ran a jar
built before the review fix that added the `tv-` prefix (spec TV-TOKEN-R1, to avoid a clash with
`tmdb.token`; before it the file was `<id>.token`). The jar was rebuilt at 23:44:00 and committed
with the prefix already in place (a6d2871, 3dfc4ac at 23:44:17). The servers from 23:48 looked
for `tv-qn85c.token`, which did not exist yet. `secrets/` now holds two entries (directory link
count); the agent did not look at their names. The second is most likely the old `qn85c.token`
with the 23:39 token. Nobody checked whether the TV still listed "TV Agent"
from 23:39 during steps 2a and 2b. The Access Notification setting was read only in step 4, after
steps 2 and 3.

| Step | Time | Call | Tool result | What the user saw or did |
|---|---|---|---|---|
| 1 | 23:48 | `tv_status` | reachable, `powerState: on`, `paired: false` | |
| 2a | 23:49 | `tv_pair` (no token stored) | `TIMEOUT` after 30.1 s, nothing stored | The user said they missed it |
| 2b | 23:57 | `tv_pair` (no token stored) | `PAIRED` after 8.9 s, token stored | A prompt from "TV Agent"; pressed Allow ("Дозволити") |
| 3 | 23:57 | `tv_pair`, no `reset` | `PAIRED` after 1.4 s: the TV accepted the stored token | No prompt, nothing changed |
| 4 | before 00:16 | none | | In Device Connection Manager deleted "TV Agent"; read "Сповіщення щодо доступу" (Access Notification) as "Вимк." (Off) |
| 5a | 00:16:58 | `tv_pair`, no `reset`, revoked token stored | Claude Code cancelled the call after 10 s; the server ignored the cancel and returned `TIMEOUT` after 30 s; nothing stored | Not confirmed. The user's "declined by accident" came with the cancel of the Claude Code call, so most likely it was that call and not a Deny on the TV (not confirmed). Not evidence for DEV-PAIR-R3 |
| 5b | 00:17:54 | `tv_pair`, no `reset`, revoked token stored | `PAIRED` after 4.1 s; the TV sent a token in `ms.channel.connect`, which replaced the stored one | A prompt; accepted |
| 6 | 00:18 | `tv_status` | `paired: true` | |

- AC6 holds again: a connection without a token shows the prompt, and the stored token connects
  without one.
- F-TV-001 Q5: after "TV Agent" is deleted in Device Connection Manager, the old token does not
  get in silently and is not refused either. The TV shows the prompt again and, after Allow,
  sends a token. Whether its value differs from the old one cannot be seen (TV-TOKEN-R2).
  Observed with Access Notification read as Off.
- Inferred from step 5b and the code, not observed: a channel tool that connects after such a
  revocation would show a prompt nobody announced. With the 5 s connect deadline it would then
  return `TIMEOUT` and close the connection. Whether the prompt stays on the screen after the
  close was not checked.
- Prompts appeared in steps 2b and 5b although the user read Access Notification as Off. Which
  setting that Ukrainian label maps to was not checked.
- Cancelling: the server logs `No handler registered for notification method:
  notifications/cancelled` and waits out the full pairing timeout. A cancelled `tv_pair` keeps the
  connection open for up to 30 s. Whether a prompt it caused stays on screen that long was not
  checked. Tracked as F-TV-011 (planned).
- For the next visit (the user, 2026-12-21): which menu item and value Access Notification really
  is, and whether a prompt goes away from the screen when the client closes the connection.

## REST answer in standby (2026-12-21, read-only, standby confirmed by the user)

Method: `./scripts/init.sh` smoke (`tv_status`) at about 19:08, then `curl -m 3` `GET /api/v2/` on
port 8001 at 19:09:03 and 19:10:22, printing only `PowerState`. Firmware: not read. The user
confirmed right after the second probe that the TV was off with the remote (standby); how long it
had been off is not known.

- HTTP 200 with the full device info, `PowerState: ""` (empty string) both times; `tv_status`
  reported `reachable: true`, `powerState: ""`. The `device` object has a `wifiMac` field (value
  not recorded here). Inferred, not observed: with `networkType: wireless` it is the MAC of the
  interface a Wake-on-LAN packet must reach; DEV-POWER-R3 checks that a packet to it wakes the TV.
- When the TV was on (2026-12-20, sections above), `PowerState` was `on`. So an answer on 8001
  does not mean the TV is on; F-TV-002 decides "on" by `PowerState` (spec changelog 2026-12-21).
- Not covered: whether the TV still answers after 30+ minutes of standby, and the timed
  procedure of DEV-POWER-R2 (1 min after `KEY_POWER`). Both rows stay open.

## Open questions for the E2 spike

Pairing deny and port 8001 (prompt and token reuse: see the pairing section above), Wake-on-LAN over Wi-Fi from standby, each launch-ladder step for Netflix
and YouTube, URL opening in the browser (`3202010022079`), text input, MEGOGO and Sweet.tv app
ids, power off. The test matrix is in
`docs/specs/device-spike/F-DEV-001-qn85c-test-matrix.md`.
