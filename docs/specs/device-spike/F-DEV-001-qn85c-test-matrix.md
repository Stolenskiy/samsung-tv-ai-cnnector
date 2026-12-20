# F-DEV-001: QN85C on-device test matrix (spike)

- Status: approved
- Approval: approved-by: user, 2026-12-20
- Epic: E2-device-spike · Depends on: F-FND-004
- Feeds: F-TV-001 (pairing), F-TV-002 (power on), F-TV-003 (keys, power off), F-TV-004 (app
  status), F-TV-005 (launch ladder), F-TV-006 (browser), F-TV-007 (text), F-TV-008 (app ids)

## Questions

Each question tests an assumption the E1 specs make. Evidence so far: `docs/device/qn85c.md`
(read-only probes) and the protocol as implemented in samsungtvws 3.0.7 (`remote.py`,
`rest.py`, `connection.py`) and smartest-tv (`drivers/samsung.py`, `dial.py`).

1. Pairing: does the first `wss://<tv>:8002/api/v2/channels/samsung.remote.control` connection
   show a prompt and return a token in `ms.channel.connect`, and does the token avoid the prompt
   afterwards, also after standby? What does a denied prompt look like on the wire?
2. Power: does Wake-on-LAN over Wi-Fi turn the TV on from short and from long standby, and with
   which broadcast address? What does `GET /api/v2/` answer in standby?
3. Launch ladder for Netflix and YouTube: which steps open the app (DIAL, `DEEP_LINK`,
   `POST /api/v2/applications/{id}`, `NATIVE_LAUNCH`), which carry a content id, and does REST
   `visible: true` follow the app on screen? (smartest-tv reports Tizen 9 firmware ignoring
   `DEEP_LINK`; hypothesis, not checked on this TV.)
4. Apps: does `ed.installedApp.get` return the installed apps (it 404s over REST), and what are
   the MEGOGO and Sweet.tv ids?
5. Browser: does `NATIVE_LAUNCH` of `3202010022079` (the browser id on this TV; the library's
   `org.tizen.browser` is 404 here) open a given URL?
6. Text: does `SendInputString` type English and Ukrainian text into the on-screen keyboard of
   YouTube, MEGOGO and Sweet.tv?
7. Keys: do key clicks arrive in order at which spacing, and does `KEY_POWER` turn the TV off?

## Preconditions

User:

- Is next to the QN85C and agrees that the screen, volume and power state will change during
  the session (one row at a time, each announced).
- Reads the software version: Settings › Support › About This TV (the API reports
  `firmwareVersion: Unknown`).
- Sets Settings › General › External Device Manager › Device Connection Manager › Access
  Notification to "First Time Only", and turns on Settings › General › Network › Expert
  Settings › Power On with Mobile (menu names vary by firmware; the user reports the actual
  path).
- Has a Netflix title id that is available in Ukraine and a YouTube video id ready (any title
  they would watch; the ids go into the device notes, the titles do not need to).

Agent:

- `./scripts/verify.sh` green, `./scripts/init.sh` shows `qn85c` reachable.
- Writes `tools/device-spike/TvWs.java` and commits it with the results. It is a diagnostic
  tool for later sessions, not product code: Gradle does not build it and the repo checks do not
  scan it. It is a single-file program that uses only the JDK
  (`java.net.http.WebSocket`, `DatagramSocket`) and runs as
  `java tools/device-spike/TvWs.java --host <tv> <command>`. Commands:
  `pair`, `connect`, `keys <KEY>... [--gap-ms N]`, `launch <appId> <DEEP_LINK|NATIVE_LAUNCH>
  [metaTag]`, `apps`, `text <string>`, `text-end`, `listen <seconds>`, `wol <mac> <broadcast>`.
  - Client name `TV Agent` (base64 in the `name` query parameter).
  - TLS: accepts the TV's certificate only if its SHA-256 fingerprint equals the one recorded in
    `docs/device/qn85c.md` (passed with `--pin`); otherwise it aborts. No global trust change.
  - Token: written to `~/.tv-agent/secrets/spike/qn85c.token` (owner-only permissions) and read
    from there; never printed or logged. It prints event names and non-secret fields only.
    F-TV-001 does not reuse this file; it pairs on its own and keeps its own token store.
- Fallback for diagnosis only: the samsungtvws CLI (`samsungtv --host <tv> ...`) in a throw-away
  Python virtual environment outside the repository, to tell "the TV refuses" from "our client is
  wrong". Not product code.

`<tv>` below is the QN85C address from `~/.tv-agent/config.yml`; addresses never go into the
repository.

## Test matrix

Run in this order (it keeps the TV on until the power rows at the end). "Announce" means the
agent tells the user what will change before running the row.

| Id | Check | How (exact command or user action) | Expected if hypothesis holds | Result (date, observed) |
|---|---|---|---|---|
| **DEV-FW-R1** | Software version | User reads Settings › Support › About This TV | Version and Tizen/One UI version recorded | |
| **DEV-PAIR-R1** | First connection shows a prompt and returns a token | Announce. `TvWs pair --pin <sha256>` (no token yet); user accepts on the TV | Prompt "TV Agent" appears; `ms.channel.connect` arrives with `data.token`; token saved | |
| **DEV-PAIR-R2** | Token avoids the prompt | `TvWs connect` | `ms.channel.connect` without a prompt (user confirms nothing appeared) | |
| **DEV-PAIR-R3** | Denied prompt | Announce. `TvWs pair --name "TV Agent test"` with no token; user presses Deny | `ms.channel.unauthorized` (or the close code) recorded; nothing else changes | |
| **DEV-PAIR-R4** | Plain `ws://<tv>:8001` channel | `TvWs connect --port 8001` | Recorded: accepted, prompt, or closed (decides whether F-TV-001 needs 8002 only) | |
| **DEV-KEYS-R1** | One key | Announce. `TvWs keys KEY_HOME` | Home bar appears | |
| **DEV-KEYS-R2** | Volume steps | Announce. `TvWs keys KEY_VOLUP KEY_VOLUP KEY_VOLDOWN KEY_VOLDOWN --gap-ms 300` | Volume indicator goes up two steps and back | |
| **DEV-KEYS-R3** | Key spacing | Announce. From the home bar: `TvWs keys KEY_RIGHT KEY_RIGHT KEY_RIGHT KEY_LEFT --gap-ms 300`, then the same with `--gap-ms 100` | Focus moves 2 net steps both times; if 100 ms drops keys, the smallest safe gap is recorded | |
| **DEV-APPS-R1** | Installed-apps list | `TvWs apps` | List of id and name; MEGOGO and Sweet.tv ids recorded (or "no answer within 10 s") | |
| **DEV-APPS-R2** | App ids without the list | Only if R1 gives nothing: user reads the app ids on Samsung's public app pages (`data-app-id`), agent checks each with `curl http://<tv>:8001/api/v2/applications/<id>` | `200` with `name` MEGOGO / Sweet.tv | |
| **DEV-LAUNCH-R1** | Close an app over REST (clean start for the ladder) | Announce. `curl -X DELETE http://<tv>:8001/api/v2/applications/3201907018807`, then `GET` the same | App leaves the screen; `running: false` (or recorded otherwise) | |
| **DEV-LAUNCH-R2** | DIAL launch of Netflix without content | Announce. `curl -i -X POST -H 'Content-Type: text/plain; charset=utf-8' --data '' http://<tv>:8080/ws/app/Netflix`; after 5 s `GET /api/v2/applications/3201907018807` | `201`; Netflix opens; `visible: true` | |
| **DEV-LAUNCH-R3** | DIAL Netflix with a title | Announce. Same `POST` with body `m=https://www.netflix.com/watch/<titleId>&source_type=4` | The title's page or playback opens | |
| **DEV-LAUNCH-R4** | DIAL YouTube with a video | Announce. `POST http://<tv>:8080/ws/app/YouTube` with body `v=<videoId>` | The video plays | |
| **DEV-LAUNCH-R5** | `DEEP_LINK` over WebSocket | Announce. Close the app (R1 command), then `TvWs launch 3201907018807 DEEP_LINK 'm=https://www.netflix.com/watch/<titleId>&source_type=4'`; same for YouTube with `v=<videoId>` | App opens at the content; or ignored (recorded: smartest-tv issue #20 behaviour) | |
| **DEV-LAUNCH-R6** | REST launch | Announce. Close the app, then `curl -X POST http://<tv>:8001/api/v2/applications/3201907018807`; same for `111299001912` | App opens without content; note whether plain HTTP without a token is accepted | |
| **DEV-LAUNCH-R7** | `NATIVE_LAUNCH` | Announce. Close the app, then `TvWs launch <id> NATIVE_LAUNCH` for Netflix and YouTube | App opens | |
| **DEV-LAUNCH-R8** | `visible` follows the screen | After each launch above: `GET` status of the launched app and of the previous one; user says what is on screen | Exactly the app on screen has `visible: true` | |
| **DEV-LAUNCH-R9** | Launch MEGOGO and Sweet.tv | Announce. `TvWs launch <id> NATIVE_LAUNCH` with the ids from APPS-R1/R2 | Each app opens | |
| **DEV-BROWSER-R1** | Browser with URL | Announce. `TvWs launch 3202010022079 NATIVE_LAUNCH 'https://example.com/'` | Browser shows example.com | |
| **DEV-BROWSER-R2** | Browser with DEEP_LINK | Only if R1 opens the browser without the page: `TvWs launch 3202010022079 DEEP_LINK 'https://example.com/'` | Browser shows example.com | |
| **DEV-BROWSER-R3** | Ukrainian query in a URL | Announce. Launch as in R1 with `https://www.google.com/search?q=%D0%94%D1%8E%D0%BD%D0%B0` | Results page for "Дюна" (no mojibake) | |
| **DEV-TEXT-R1** | Keyboard event and English text | Announce. User (or keys) opens YouTube search so the on-screen keyboard is up; agent runs `TvWs listen 5` while it opens, then `TvWs text "dune"` | `ms.remote.imeStart` seen when the keyboard opens; "dune" appears in the field | |
| **DEV-TEXT-R2** | Ukrainian text | Announce. `TvWs text "Дюна"` in the same field (after clearing it with the remote) | "Дюна" appears correctly | |
| **DEV-TEXT-R3** | End of input | `TvWs text-end` | Keyboard closes or the search runs (recorded which) | |
| **DEV-TEXT-R4** | Text in MEGOGO and Sweet.tv | Announce. User opens each app's search field; `TvWs text "Дюна"` | Text appears in both (research question 3) | |
| **DEV-POWER-R1** | Power off with `KEY_POWER` | Announce. `TvWs keys KEY_POWER` | TV goes to standby; time recorded | |
| **DEV-POWER-R2** | Status in standby | 1 min after R1: `curl -m 3 http://<tv>:8001/api/v2/` | Recorded: timeout, refused, or JSON with `PowerState` (decides what `tv_status` reports for standby) | |
| **DEV-POWER-R3** | Wake-on-LAN from short standby | Announce. 2 min after R1: `TvWs wol <wifiMac> 255.255.255.255`; if no picture in 15 s, repeat with the subnet broadcast, then the TV address | TV turns on; seconds until `GET /api/v2/` answers recorded, with the address that worked | |
| **DEV-POWER-R4** | Wake-on-LAN from long standby | Announce. TV in standby for at least 30 min (user turns it off with the remote, says when), then the address that worked in R3 | TV turns on, or recorded that it does not (then F-TV-002 must say so) | |

Not tested, on purpose: `PUT /api/v2/applications/{id}` (installs apps), factory reset, any
setting change made by the agent.

## Safety

- Every row marked "Announce" changes the screen, sound or power; the agent says what will happen
  and waits for the user's "так" before running it. People may be watching.
- Volume rows return to the starting level. The session ends with the TV in the state the user
  chooses (on-device-check skill, step 4).
- The token is a secret: never printed, never committed, kept in `~/.tv-agent/secrets/`. The
  agent runs `TvWs`, which reads the file itself; the agent never opens it (agents are denied
  that folder). If the permission check blocks running `TvWs`, ask the user instead of working
  around it.
- Read-only rows (`GET`) need no announcement.

## Recording

- Results go to a dated section in `docs/device/qn85c.md` (no addresses, MACs, UUIDs or tokens;
  app ids and versions are fine) and into the Result column above.
- Each E1 spec whose assumption a row confirms or refutes gets a changelog line citing the row
  id; the fake TV (`tv-fake`) is updated when a response shape differs from what it imitates.
- F-DEV-001 is `done` with `passes: true` when every row has a result the user confirmed in that
  session (a row may legitimately record "does not work").

## Changelog

- 2026-12-20: approved by the user.
- 2026-12-20: after the fresh-agent check: `TvWs.java` is committed as a diagnostic tool, and the
  spike token lives in `secrets/spike/`, apart from the F-TV-001 token store.
- 2026-12-20: created (draft). Browser id `3202010022079` and DIAL paths confirmed by read-only
  probes first (`docs/device/qn85c.md`).
