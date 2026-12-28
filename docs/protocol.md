# PhoneThis Protocol

Contract between the PhoneThis Android receiver and the PhoneThis browser extension.

## Encrypted internet relay

The hosted relay runs on Cloudflare Workers at `https://phonethis-relay.mehdicherkane538.workers.dev/api`. Use HTTPS JSON POSTs unless a different method is specified. Send credentials in `X-Auth-Token` and disable redirects. The [development guide](development.md#run-your-own-relay) covers self-hosting.

1. The extension calls `/start`, keeps the status token private and displays `pt2:<ticket>:<key>`. The ticket identifies a computer and expires in two minutes. The extension creates the 32-byte AES key locally and shares it with Android through the QR image. Keep the QR private.
2. Android imports the key into Android Keystore and calls `/claim` with the ticket and its own random installation credential. A create-only record binds the ticket to the first phone. Retrying a claim from that phone is idempotent. The receiver credential authorizes `/receive`, `/devices` and `/remove`.
3. The extension exchanges its separate status token at `/pair-status` for a sender credential. It authorizes `/check`, `/send` and `/disconnect`. The relay checks active membership on every send. Removing a computer drops its queued messages.
4. The extension encrypts the JSON job using AES-256-GCM with a fresh 12-byte IV, 128-bit tag and UTF-8 additional data `pt2:<computer ID>:<job UUID>`. It sends the UUID, IV and ciphertext with appended tag. Binary values use unpadded base64url. The relay sees routing metadata, size and timing. Android authenticates the ciphertext before validating the job with the LAN request parser.
5. `/receive` accepts an optional `ack` UUID. Acknowledging the queue head removes it and returns the next job. The phone defers acknowledgement while its local queue is full. The relay remembers the last 64 acknowledgements for duplicate suppression.

One SQLite-backed Durable Object serializes each phone’s queue changes. Separate objects reserve QR tickets. Each phone supports 12 computers, 20 pending jobs and 30 accepted sends per minute. Pending jobs expire after 24 hours and are pruned on access. The Worker applies best-effort per-IP limits of 12 setup requests and 180 other requests per minute. Hosting quotas apply separately.

### WebSocket notifications

Android v0.3.0 opens `wss://phonethis-relay.mehdicherkane538.workers.dev/api/listen` with a receiver credential in the upgrade request header. The relay registers the socket before sending the text frame `ready`. After committing a new job it sends `pending`. Both signals tell the phone to read the queue. All job data and acknowledgements travel over the existing HTTPS API. Client application messages close the socket.

The receiver drains the queue on startup, on either signal and when brought to the foreground. It checks every five minutes while connected as a safeguard against missed notifications. On disconnect it retries with exponential backoff and jitter. Until the socket recovers, idle checks run every two seconds in the foreground or eight seconds in the background. The receiver keeps the last accepted ID across restarts.

### Compatibility with v0.2.0

The [Vercel bridge](../relay/bridge/vercel.json) forwards the original HTTPS API to the same Worker. Old clients can still poll. The migration copied active device records, unexpired jobs, recent acknowledgements and SHA-256 fingerprints of the old receiver and sender credentials. The original signing key stayed on Vercel. The Worker checks imported fingerprints against the appropriate phone or active device. Revoking a computer invalidates its sender credential. New credentials use the Worker’s own signing secret. The relay never needs the QR encryption key.

## Original personal relay

The same Worker supports the original `relay#<32 hex digits>` pairing code. Send only the lowercase hex token in `X-Auth-Token`. This mode uses a separate personal queue and supports the same WebSocket signals. The relay can read links sent in this mode.

- `GET /ping` tests relay credentials. The phone can be offline.
- `POST /enqueue` uses the LAN job format. Success means queued at the relay. The private queue stores URLs and download options, capped at 20 jobs. Jobs expire after 24 hours and are pruned on the next queue access.
- `POST /poll` with `{}` returns `{"ok":true,"job":null}` or a job containing `id`, `expires` (epoch milliseconds) and `request`. Send `{"ack":"<id>"}` on the next poll to remove the accepted job and receive the next one. A full phone queue defers acknowledgement. The phone remembers the last accepted ID across restarts.

## Encrypted Wi-Fi transport

The phone listens on its private Wi-Fi IPv4 address on port 8765. Its new code is `lan2@<ipv4>:8765#<64 hex digits>`. The key is 32 random bytes generated independently from the retired local token. Both clients require the upgrade and a one-time local re-pair. The key stays on the devices. Resetting the Wi-Fi code invalidates every local pairing and leaves the relay credentials unchanged.

1. Call `GET /challenge` for a random 32-character lowercase hex ticket. Each ticket is valid once for 30 seconds. At most 128 outstanding tickets are kept in memory.
2. Use `POST /ping` with plaintext `{}` to test a pairing, or `POST /enqueue` with the job JSON below. Encrypt the UTF-8 plaintext with AES-256-GCM, a random 12-byte IV and 128-bit tag. Additional authenticated data is the UTF-8 string `pt-lan2:request:<path>:<ticket>` with the leading slash in the path. The binary body is the IV followed by ciphertext and tag. Send `Content-Type: application/octet-stream`, a fixed content length and `X-PhoneThis-Challenge` with the ticket. Never transmit the key or a bearer header over LAN.
3. The phone consumes the ticket and authenticates the message before parsing JSON. It encrypts the JSON reply with a fresh IV, the same packet layout and additional authenticated data consisting of UTF-8 `pt-lan2:response:<path>:<ticket>:<status>` followed by the 12 raw request IV bytes. The browser verifies this reply before reporting success or saving the pairing.

The HTTP envelope exposes IPs, paths, status codes, sizes and timing. The channel provides no availability guarantee. Pre-authentication errors have empty bodies. The extension treats unauthenticated replies as failures.

## Download job

Each job is a JSON object with at most 8192 plaintext bytes.

```json
{"url":"https://www.youtube.com/watch?v=abc123","format":"mp4","quality":"1080"}
```

Optional field: `"playlist": true` (boolean, default `false`). A non-boolean value is rejected with `400 invalid_request`. When `true`, the phone resolves the URL as a playlist and downloads each entry sequentially with the chosen format/quality, saving each finished item. When omitted or `false`, only the single video is downloaded (`--no-playlist`).

```json
{"url":"https://www.youtube.com/playlist?list=PL...","format":"mp3","quality":"best","playlist":true}
```

Valid `(format, quality)` pairs:

- `("mp3", "best")` — MP3 audio extracted at V0
- `("mp4", "best")` — best MP4 video with MP4/M4A streams preferred, merged to MP4
- `("mp4", "1080")` — MP4 video capped at height 1080, merged to MP4
- `("mp4", "720")` — MP4 video capped at height 720, merged to MP4

Accepted response: `200 {"ok":true}`. This means the job is queued on the phone, not that the download has finished.

## Wi-Fi errors

| Status | Encrypted error if available | When |
|---|---|---|
| `400` | `invalid_request` | Malformed JSON, missing/wrong-typed fields, non-boolean `playlist`, invalid format/quality pair, URL not `http(s)`, URL longer than 2048 chars, URL containing whitespace/control chars, missing/invalid `Content-Length`, unreadable body |
| `413` | Empty body | Packet larger than 8220 bytes including IV and tag |
| `401` | Empty body | Missing, expired or consumed ticket, invalid authentication, unknown path or unsupported method |
| `429` | `queue_full` | 20 jobs already queued/running |

## URL rules

The phone passes each URL as a separate argument to yt-dlp and ignores external configuration files. It requires an absolute HTTP or HTTPS website link with no credentials. IP literals, single-label hosts and local suffixes are rejected. Before each downloader invocation the phone checks the initial DNS results for private, loopback, link-local and reserved addresses. These checks also apply to playlist entries. They do not control redirects or subsequent DNS and network operations by yt-dlp or FFmpeg.
