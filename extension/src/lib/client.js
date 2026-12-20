import { relayOrigin, sendEncrypted } from "./secure.js";
import { lanRequest } from "./lan.js";
import { isDownloadUrl } from "./target.js";

export const MENU_JOBS = Object.freeze({
  "phonethis-mp3": { format: "mp3", quality: "best", label: "Audio (MP3)" },
  "phonethis-mp4-best": { format: "mp4", quality: "best", label: "Video (Best)" },
  "phonethis-mp4-1080": { format: "mp4", quality: "1080", label: "Video (1080p)" },
  "phonethis-mp4-720": { format: "mp4", quality: "720", label: "Video (720p)" },
  "phonethis-mp3-playlist": { format: "mp3", quality: "best", playlist: true, label: "Full playlist · Audio (MP3)" },
  "phonethis-mp4-best-playlist": { format: "mp4", quality: "best", playlist: true, label: "Full playlist · Video (Best)" },
  "phonethis-mp4-1080-playlist": { format: "mp4", quality: "1080", playlist: true, label: "Full playlist · Video (1080p)" },
  "phonethis-mp4-720-playlist": { format: "mp4", quality: "720", playlist: true, label: "Full playlist · Video (720p)" },
});

export function jobFromMenuId(menuItemId) {
  return MENU_JOBS[menuItemId] ?? null;
}

async function request(pairing, path, { method, body, fetchImpl = fetch, timeoutMs = pairing.relay ? 15000 : 5000 }) {
  const signal = AbortSignal.timeout(timeoutMs);
  if (!pairing.relay) {
    if (!pairing.lan) return { ok: false, error: "unpaired" };
    try {
      return await lanRequest(pairing, path, body, fetchImpl, signal);
    } catch {
      return { ok: false, error: "unreachable" };
    }
  }
  if (pairing.baseUrl !== relayOrigin + "/api") return { ok: false, error: "unpaired" };
  const headers = { "X-Auth-Token": pairing.token };
  const init = { method, headers, redirect: "error", credentials: "omit", cache: "no-store", signal };
  if (body !== undefined) {
    headers["Content-Type"] = "application/json";
    init.body = JSON.stringify(body);
  }
  let response;
  try {
    response = await fetchImpl(`${pairing.baseUrl}${path}`, init);
  } catch {
    return { ok: false, error: "unreachable" };
  }
  if (response.status === 200) {
    try {
      const parsed = await response.json();
      return parsed?.ok === true ? { ok: true } : { ok: false, error: "server_error" };
    } catch {
      return { ok: false, error: "server_error" };
    }
  }
  if (response.status === 401) return { ok: false, error: "unauthorized" };
  if (response.status === 400 || response.status === 413) return { ok: false, error: "invalid_request" };
  if (response.status === 429) return { ok: false, error: "queue_full" };
  return { ok: false, error: "server_error" };
}

export async function sendJob(pairing, { url, format, quality, playlist = false }, options = {}) {
  if (!isDownloadUrl(url)) return { ok: false, error: "invalid_request" };
  const body = playlist ? { url, format, quality, playlist: true } : { url, format, quality };
  if (pairing.version === 2) return sendEncrypted(pairing, body, options.fetchImpl);
  return request(pairing, "/enqueue", { ...options, method: "POST", body });
}

export function pingPhone(pairing, options = {}) {
  return request(pairing, "/ping", { ...options, method: "GET" });
}
