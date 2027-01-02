import { relayOrigin, sendEncrypted } from "./secure.js";
import { lanRequest } from "./lan.js";
import { isDownloadUrl } from "./target.js";

const singleJobs = {
  "phonethis-mp3": { format: "mp3", quality: "best", label: "Audio (MP3)" },
};
for (const quality of ["best", "2160", "1440", "1080", "720", "480", "360", "240", "144"]) {
  const label = { best: "Best", 2160: "4K · 2160p", 1440: "2K · 1440p" }[quality] ?? `${quality}p`;
  singleJobs[`phonethis-mp4-${quality}`] = { format: "mp4", quality, label: `Video (${label})` };
}

export const MENU_JOBS = Object.freeze({
  ...singleJobs,
  ...Object.fromEntries(Object.entries(singleJobs).map(([id, job]) => [
    `${id}-playlist`, { ...job, playlist: true },
  ])),
});

export function jobFromMenuId(menuItemId) {
  return Object.hasOwn(MENU_JOBS, menuItemId) ? MENU_JOBS[menuItemId] : null;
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
