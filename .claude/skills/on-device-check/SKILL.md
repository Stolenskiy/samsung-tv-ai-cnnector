---
name: on-device-check
description: Prepares, runs and records a hardware check on a real Samsung TV with the user — announces what will change on screen, gives exact steps, asks what the TV shows, records dated results in docs/device/ and updates specs. Use whenever a spec's verification has an on-device step, for device spikes, or when behaviour on the real TV is in doubt and a read-only probe cannot settle it.
---

# On-device check

Agents cannot see the TV. The user is the only source of visual truth.

## 1. Prepare (before asking the user)

- Build is green (`./scripts/verify.sh`) and `./scripts/init.sh` smoke output shows the target TV
  reachable. If the TV is off or unreachable, ask the user to turn it on first.
- Write the list of checks: id (spec requirement or matrix row), the exact command or tool call,
  what should happen on screen, and how long to wait.
- Read-only probes (`GET` on 8001/8002/8080, SSDP) need no announcement. Anything that changes
  the TV (WebSocket connection with a pairing prompt, launch, keys, power, text) must be announced:
  someone may be watching.

## 2. Ask the user (in Ukrainian)

- Is the user next to the target TV, and is it fine to change what it shows now?
- Settings the check depends on (for example Access Notification "First Time Only", Wake-on-LAN /
  "Power on with mobile", standby vs off).
- Run one check at a time. After each, ask a concrete question with expected answers: "What is on
  the screen now: (a) Netflix home, (b) a pairing prompt, (c) nothing changed, (d) other?"
- Never record a visual result the user did not confirm.

## 3. Record

- Append to `docs/device/<tv>.md` (QN85C: `qn85c.md`) a dated section: firmware if known, the
  check ids, what ran, what the user saw, timings, and anything surprising. No IP or MAC
  addresses, UUIDs or tokens.
- For a spike, fill the Result column of the matrix in its spec as well.
- If a result contradicts a spec or the fake TV, update both in the same commit with a changelog
  line that cites the device entry.
- In `features.json`, set `status: done` and `passes: true` only for features whose on-device
  step the user confirmed in this session. An implemented feature or a started spike whose
  on-device step is still unconfirmed gets `status: awaiting-device-check`.

## 4. Clean up

Leave the TV as the user wants it (ask: turn off, back to the previous app, or leave). Do not
leave apps launched or settings changed without saying so.
