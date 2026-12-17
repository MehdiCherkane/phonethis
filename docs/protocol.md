# PhoneThis LAN Protocol

Contract between the PhoneThis Android receiver and the PhoneThis browser extension.

## Transport

- Port: `8765`.
- Pairing text: `"<ipv4>:8765#<32 lowercase hex>"`. The token is 16 random bytes, hex-encoded.
- Every request carries the header `X-Auth-Token: <token>`.
- Auth is checked before routing, body reading, or JSON parsing. An unauthenticated request gets `401` without its body being read.
- Success bodies are exactly `{"ok":true}`. Error bodies are exactly `{"ok":false,"error":"<code>"}`.

## Endpoints

### `GET /ping`

Returns `200 {"ok":true}` when the token is valid. Used by "Save & test" in the extension options.

### `POST /enqueue`

`Content-Type: application/json`, body at most 8192 bytes:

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

## Errors

| Status | `error` | When |
|---|---|---|
| `400` | `invalid_request` | Malformed JSON, missing/wrong-typed fields, non-boolean `playlist`, invalid format/quality pair, URL not `http(s)`, URL longer than 2048 chars, URL containing whitespace/control chars, missing/invalid `Content-Length`, unreadable body |
| `413` | `invalid_request` | Declared or actual body larger than 8192 bytes |
| `401` | `unauthorized` | Missing or wrong token |
| `404` | `not_found` | Unknown path |
| `405` | `method_not_allowed` | Wrong method on a known path |
| `429` | `queue_full` | 20 jobs already queued/running |

## URL rules

URLs are passed to yt-dlp as a separate argument, never through a shell. A URL must parse as an absolute `http`/`https` URI with a non-empty host and no leading dash.

## Extension error mapping

The extension maps transport results to internal keys: `unreachable` (network error or 5 second timeout), `unauthorized` (401), `invalid_request` (400/413), `queue_full` (429), `server_error` (anything else, or a non-JSON / `ok:false` 200 body). Success only on HTTP 200 with JSON `{"ok":true}`.
