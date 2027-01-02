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

test("single and playlist choices have matching labels, wire values and stable IDs", () => {
  const choices = [
    ["best", "Best"], ["2160", "4K · 2160p"], ["1440", "2K · 1440p"],
    ["1080", "1080p"], ["720", "720p"], ["480", "480p"], ["360", "360p"],
    ["240", "240p"], ["144", "144p"],
  ];
  const ids = ["phonethis-mp3", ...choices.map(([quality]) => `phonethis-mp4-${quality}`)];
  assert.deepEqual(Object.keys(MENU_JOBS), [...ids, ...ids.map(id => id + "-playlist")]);
  for (const suffix of ["", "-playlist"]) {
    const flags = suffix ? { playlist: true } : {};
    assert.deepEqual(jobFromMenuId("phonethis-mp3" + suffix), {
      format: "mp3", quality: "best", label: "Audio (MP3)", ...flags,
    });
    for (const [quality, label] of choices) {
      assert.deepEqual(jobFromMenuId(`phonethis-mp4-${quality}${suffix}`), {
        format: "mp4", quality, label: `Video (${label})`, ...flags,
      });
    }
  }
  for (const id of ["phonethis", "phonethis-playlist", "phonethis-divider", "toString", "nope"]) {
    assert.equal(jobFromMenuId(id), null);
  }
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
