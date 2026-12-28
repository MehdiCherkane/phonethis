import { test } from "node:test";
import assert from "node:assert/strict";
import { MENU_JOBS, jobFromMenuId, pingPhone, sendJob } from "../src/lib/client.js";

const pairing = {
  relay: true,
  token: "0123456789abcdef0123456789abcdef",
  baseUrl: "https://phonethis-relay.mehdicherkane538.workers.dev/api",
};
const job = { url: "https://www.youtube.com/watch?v=abc", format: "mp4", quality: "1080" };
const jsonResponse = (status, body) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

test("menu ids map to the four single jobs then four full-playlist jobs", () => {
  assert.deepEqual(Object.keys(MENU_JOBS), [
    "phonethis-mp3",
    "phonethis-mp4-best",
    "phonethis-mp4-1080",
    "phonethis-mp4-720",
    "phonethis-mp3-playlist",
    "phonethis-mp4-best-playlist",
    "phonethis-mp4-1080-playlist",
    "phonethis-mp4-720-playlist",
  ]);
  assert.deepEqual(jobFromMenuId("phonethis-mp3"), { format: "mp3", quality: "best", label: "Audio (MP3)" });
  assert.deepEqual(jobFromMenuId("phonethis-mp4-best"), { format: "mp4", quality: "best", label: "Video (Best)" });
  assert.deepEqual(jobFromMenuId("phonethis-mp4-1080"), { format: "mp4", quality: "1080", label: "Video (1080p)" });
  assert.deepEqual(jobFromMenuId("phonethis-mp4-720"), { format: "mp4", quality: "720", label: "Video (720p)" });
  assert.deepEqual(jobFromMenuId("phonethis-mp3-playlist"), {
    format: "mp3",
    quality: "best",
    playlist: true,
    label: "Full playlist · Audio (MP3)",
  });
  assert.deepEqual(jobFromMenuId("phonethis-mp4-best-playlist"), {
    format: "mp4",
    quality: "best",
    playlist: true,
    label: "Full playlist · Video (Best)",
  });
  assert.deepEqual(jobFromMenuId("phonethis-mp4-1080-playlist"), {
    format: "mp4",
    quality: "1080",
    playlist: true,
    label: "Full playlist · Video (1080p)",
  });
  assert.deepEqual(jobFromMenuId("phonethis-mp4-720-playlist"), {
    format: "mp4",
    quality: "720",
    playlist: true,
    label: "Full playlist · Video (720p)",
  });
  assert.equal(jobFromMenuId("phonethis"), null);
  assert.equal(jobFromMenuId("nope"), null);
});

test("sendJob posts only url, format, quality with token and an abort signal", async () => {
  let seen;
  const fetchImpl = async (url, init) => {
    seen = { url, init };
    return jsonResponse(200, { ok: true });
  };
  const result = await sendJob(pairing, { ...job, label: "ignored" }, { fetchImpl });
  assert.deepEqual(result, { ok: true });
  assert.equal(seen.url, "https://phonethis-relay.mehdicherkane538.workers.dev/api/enqueue");
  assert.equal(seen.init.method, "POST");
  assert.equal(seen.init.headers["X-Auth-Token"], pairing.token);
  assert.equal(seen.init.headers["Content-Type"], "application/json");
  assert.deepEqual(JSON.parse(seen.init.body), job);
  assert.ok(seen.init.signal instanceof AbortSignal);
});

test("sendJob includes playlist true only for playlist jobs", async () => {
  let seen;
  const fetchImpl = async (url, init) => {
    seen = { url, init };
    return jsonResponse(200, { ok: true });
  };
  const playlistJob = { url: "https://www.youtube.com/playlist?list=PL1", format: "mp3", quality: "best" };
  await sendJob(pairing, { ...playlistJob, playlist: true }, { fetchImpl });
  assert.deepEqual(JSON.parse(seen.init.body), { ...playlistJob, playlist: true });

  await sendJob(pairing, { ...playlistJob, playlist: false }, { fetchImpl });
  assert.deepEqual(JSON.parse(seen.init.body), playlistJob);
});

test("sendJob maps every HTTP failure and bad success bodies", async () => {
  const cases = [[401, "unauthorized"], [400, "invalid_request"], [413, "invalid_request"], [429, "queue_full"], [500, "server_error"], [404, "server_error"]];
  for (const [status, error] of cases) {
    const result = await sendJob(pairing, job, { fetchImpl: async () => jsonResponse(status, { ok: false, error: "x" }) });
    assert.deepEqual(result, { ok: false, error }, `status ${status}`);
  }
  const nonJson = await sendJob(pairing, job, { fetchImpl: async () => new Response("not json", { status: 200 }) });
  assert.deepEqual(nonJson, { ok: false, error: "server_error" });
  const okFalse = await sendJob(pairing, job, { fetchImpl: async () => jsonResponse(200, { ok: false }) });
  assert.deepEqual(okFalse, { ok: false, error: "server_error" });
});

test("network errors and timeouts are unreachable", async () => {
  const refused = await sendJob(pairing, job, { fetchImpl: async () => { throw new TypeError("fetch failed"); } });
  assert.deepEqual(refused, { ok: false, error: "unreachable" });

  let seenSignal;
  const fetchImpl = (_url, init) => new Promise((_resolve, reject) => {
    seenSignal = init.signal;
    init.signal.addEventListener("abort", () => reject(init.signal.reason));
  });
  const timedOut = await sendJob(pairing, job, { fetchImpl, timeoutMs: 10 });
  assert.deepEqual(timedOut, { ok: false, error: "unreachable" });
  assert.equal(seenSignal.aborted, true);
});

test("pingPhone uses GET /ping with token and maps 401", async () => {
  let seen;
  const ok = await pingPhone(pairing, {
    fetchImpl: async (url, init) => {
      seen = { url, init };
      return jsonResponse(200, { ok: true });
    },
  });
  assert.deepEqual(ok, { ok: true });
  assert.equal(seen.url, "https://phonethis-relay.mehdicherkane538.workers.dev/api/ping");
  assert.equal(seen.init.method, "GET");
  assert.equal(seen.init.headers["X-Auth-Token"], pairing.token);
  assert.equal(seen.init.body, undefined);

  const wrong = await pingPhone(pairing, { fetchImpl: async () => jsonResponse(401, { ok: false, error: "unauthorized" }) });
  assert.deepEqual(wrong, { ok: false, error: "unauthorized" });
});
