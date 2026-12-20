import { test } from "node:test";
import assert from "node:assert/strict";
import { pingPhone, sendJob } from "../src/lib/client.js";
import { parsePairing } from "../src/lib/pairing.js";

const key = "ab".repeat(32);
const pairing = parsePairing("lan2@192.168.1.42:8765#" + key);
const job = { url: "https://example.com/v", format: "mp4", quality: "720" };
const ticket = "cd".repeat(16);

test("Wi-Fi sends no bearer or plaintext job and authenticates the phone response", async () => {
  const aes = await crypto.subtle.importKey("raw", Buffer.from(key, "hex"), "AES-GCM", false, ["encrypt", "decrypt"]);
  let count = 0;
  const fetchImpl = async (url, init) => {
    assert.equal(init.redirect, "error");
    assert.equal(init.credentials, "omit");
    assert.equal(init.cache, "no-store");
    assert.equal(JSON.stringify(init.headers ?? {}).includes(key), false);
    if (url.endsWith("/challenge")) return new Response(ticket);
    const path = new URL(url).pathname;
    assert.equal(init.method, "POST");
    assert.equal(init.headers["X-PhoneThis-Challenge"], ticket);
    assert.equal(init.headers["X-Auth-Token"], undefined);
    assert.equal(Buffer.from(init.body).includes(job.url), false);
    const requestIv = init.body.slice(0, 12);
    const input = await crypto.subtle.decrypt({
      name: "AES-GCM", iv: requestIv, additionalData: Buffer.from(`pt-lan2:request:${path}:${ticket}`),
    }, aes, init.body.slice(12));
    assert.deepEqual(JSON.parse(Buffer.from(input)), path === "/ping" ? {} : job);
    count++;
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const additionalData = Buffer.concat([Buffer.from(`pt-lan2:response:${path}:${ticket}:200`), requestIv]);
    const reply = await crypto.subtle.encrypt({ name: "AES-GCM", iv, additionalData }, aes, Buffer.from('{"ok":true}'));
    return new Response(Buffer.concat([iv, Buffer.from(reply)]), { headers: { "Content-Type": "application/octet-stream" } });
  };
  assert.deepEqual(await pingPhone(pairing, { fetchImpl }), { ok: true });
  assert.deepEqual(await sendJob(pairing, job, { fetchImpl }), { ok: true });
  assert.equal(count, 2);
});

test("rejects unauthenticated success and never falls back to plaintext", async () => {
  for (const contentType of ["application/json", "application/octet-stream"]) {
    const fetchImpl = async url => url.endsWith("/challenge") ? new Response(ticket)
      : new Response('{"ok":true}', { headers: { "Content-Type": contentType } });
    assert.deepEqual(await pingPhone(pairing, { fetchImpl }), { ok: false, error: "unauthorized" });
  }
  let calls = 0;
  for (const invalid of [{ ...pairing, lan: false }, { ...pairing, relay: true }]) {
    const result = await sendJob(invalid, job, { fetchImpl: async () => calls++ });
    assert.equal(result.ok, false);
  }
  assert.equal(calls, 0);
});
