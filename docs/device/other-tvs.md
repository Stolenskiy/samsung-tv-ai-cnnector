# Other TVs in the house: measured facts

Supported through the same local API; on-device checks run on the QN85C first. Same privacy rule
as `qn85c.md`: no addresses or device IDs here.

## Samsung 55" Neo QLED, 2025 (config id `neo-qled-55`), 2026-12-20, read-only

| Field | Value |
|---|---|
| `modelName` / `model` | GQ55QN1EFAUXZG / 25_RSL_QTV |
| `name` | `55&quot; Neo QLED`: HTML-escaped in the JSON (the QN85C's name has no special characters); `tv_status` decodes it |
| API `version`, `TokenAuthSupport` | 2.0.25, true |
| `networkType`, `countryCode` | wireless, HR |
| TLS certificate | `CN=Samsung SmartViewSDK Cert. G2`, valid to 2072-03-25, SHA-256 `8F:D9:78:33:AE:AF:03:25:4E:E9:36:53:0E:32:47:B4:0B:03:46:84:B3:33:3D:AB:F9:3E:2F:D8:76:31:FA:48` |
| Apps over REST | Netflix `3201907018807` 200 (v80.24.16020, running, not visible); YouTube `111299001912` 200 (running, `visible: true` while in use) |
| DIAL | `GET /ws/apps/Netflix` 200 |

## Samsung 55" Crystal UHD DU7100, 2024 (config id `crystal-55`), 2026-12-20, read-only

| Field | Value |
|---|---|
| `modelName` / `model` | UE55DU7100UXUA / 24_KSUE_UB_T09 |
| `name` | `55&quot; Crystal UHD`: HTML-escaped, like the 2025 TV |
| API `version`, `TokenAuthSupport` | 2.0.25, true |
| `networkType`, `countryCode` | wireless, UA |
| TLS certificate | same G2 certificate and fingerprint as the 2025 TV |
| Apps over REST | Netflix 200 (running, not visible); YouTube 200 (running, `visible: true` while in use) |
| DIAL | `GET /ws/apps/Netflix` 200 |
