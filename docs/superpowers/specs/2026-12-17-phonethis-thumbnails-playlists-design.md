# PhoneThis Thumbnails and Full Playlists Design

## Intent

Downloaded MP3/MP4 files should carry the video thumbnail as cover art, and finished job cards in PhoneThis should show that thumbnail. The extension should also offer a full-playlist option that downloads every item in a YouTube playlist into the selected tab, saving each finished item as it completes.

## Goals

- Embed the thumbnail inside every downloaded MP3 and MP4.
- Show the saved thumbnail on PhoneThis job cards (format icon fallback when missing).
- Add four "Full playlist · …" items to the extension's Send to phone menu using the same format/quality choices.
- Run a playlist as one job card with `itemIndex / itemCount` progress, per-item title, overall percentage, and a saved/failed summary.
- Save each playlist item to `Movies/PhoneThis` or `Music/PhoneThis` as soon as it finishes.
- Continue after a failed item; fail the whole job only when nothing was saved or playlist resolution fails.
- Keep normal single-video menu items unchanged (`--no-playlist`).

## Non-goals

- No in-app playback controls, playlist browsing, retry UI, persistent history, or channel-specific handling.
- No new Android or extension dependencies.
- No changes to quality/format selection or progress-template fields.

## Constraints

- LAN-only protocol; playlist flag is optional boolean `playlist` in `POST /enqueue`, default false.
- Playlist URLs and expanded entry URLs follow the existing absolute `http(s)` URL rules.
- One playlist counts as one queued job (queue limit unchanged).
- Work directories stay per job and are deleted; thumbnails are copied into a small cache directory before cleanup.
- Existing Videos / Audio / Settings structure and labels stay unchanged; playlist cards appear in the tab matching their format.

## Approach

On the phone, a playlist job first resolves entries with yt-dlp `--flat-playlist` and JSON-encoded `--print` lines (`PT_LIST` / `PT_ENTRY`). The coordinator then downloads each entry one at a time through the existing single-video engine call into its own subdirectory, saves the media through MediaStore, copies the thumbnail to the cache, and deletes the subdirectory. This reuses the existing download, progress, and save paths and saves files incrementally.

Thumbnails are produced by adding `--write-thumbnail --convert-thumbnails jpg --embed-thumbnail` to the common yt-dlp options. The embedded image covers music/gallery players; the retained `.jpg` is copied to the cache for Compose to render. `OutputFilePicker.pick` ignores image files and a new `pickThumbnail` finds the image.

## Data Model

- `DownloadRequest(url, format, quality, playlist: Boolean = false)`.
- `DownloadJob` gains `title`, `thumbnailPath`, `itemIndex`, `itemCount`, `itemTitle`, `savedCount`, `failedCount`.
- `DownloadProgress` stays unchanged; playlist overall percent is computed by the coordinator and stored in its `percent`.
- `PlaylistEntry(url, title)` and `PlaylistListing(title, entries)`.

## UI Behavior

- Single done/running/failed cards use the thumbnail when present, otherwise the format badge.
- Playlist queued: format label + "Full playlist · Waiting in queue".
- Playlist running: playlist title (fallback "Full playlist"), status like `2 of 5 · Video (Best)`, current item title, percentage, progress bar, and item size/speed/ETA.
- Playlist done: playlist title, `N saved` (and `M failed` when any), destination folder, no tap-to-play action, not clickable.
- Playlist failed: title/fallback, "Download failed", last error line.
