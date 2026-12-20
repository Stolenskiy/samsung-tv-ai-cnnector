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
| 8080 | DIAL REST `/ws/apps/<Name>` | curl `GET` |
| 7678 | DIAL device description; header `Application-URL: http://<tv>:8080/ws/app/` | curl |
| 9197 | UPnP MediaRenderer (DMR) | SSDP |
| 9119 | Screen sharing service | SSDP |

TLS certificate on 8002: `CN=SmartViewSDK`, issuer `SmartViewSDK Root Ceritificate Authority`,
valid 2016-09-21 to 2036-09-21, SHA-256
`04:26:AC:7F:01:AF:E6:49:4C:5C:6C:00:80:70:CB:1D:AA:A3:C7:AB:F8:FC:F0:73:8F:D5:2C:33:33:62:EA:8A`.
The 2024 and 2025 TVs in the house present a different, shared certificate (see `other-tvs.md`),
so the certificate identifies the generation, not the device.

## App status over REST (2026-12-20, `GET /api/v2/applications/{id}`)

| App id | Result |
|---|---|
| `3201907018807` (Netflix) | 200, `running: true`, `visible: false`, version 70.23.15090. The first request of the session returned an empty body; the repeat returned the JSON. |
| `111299001912` (YouTube) | 200, `running: true`, `visible: false`, version 2.1.513 |
| `org.tizen.browser` | 404: the browser has a different app id on this TV (to find in E2) |
| `11101200001` (old Netflix id) | 404 |
| `/api/v2/applications/` (list) | 404: no installed-apps list over REST |

DIAL `GET /ws/apps/Netflix` and `/ws/apps/YouTube`: 200, `state: stopped` at the same time REST
said `running: true`. The two views disagree; the launch ladder must not rely on DIAL state.

Hypothesis for E2: `visible: true` marks the foreground app (two other TVs reported YouTube
`visible: true` while in use). If confirmed, it gives a partial "is this app on screen" check for
known app ids.

## Open questions for the E2 spike

Pairing and token reuse, Wake-on-LAN over Wi-Fi from standby, each launch-ladder step for Netflix
and YouTube, browser app id and URL opening, text input, MEGOGO and Sweet.tv app ids, power off.
