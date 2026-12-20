import { test } from "node:test";
import assert from "node:assert/strict";
import { randomBytes } from "node:crypto";
import { dispatch } from "./secure.js";
import { sealJob } from "../extension/src/lib/secure.js";

process.env.PAIRING_SECRET = randomBytes(32).toString("hex");

function relay() {
  const claims = new Map();
  const phones = new Map();
  const cache = new Map();
  const store = {
    reserve(id, phone) {
      if (!claims.has(id)) claims.set(id, phone);
      return claims.get(id) === phone;
    },
    claimedPhone: id => claims.get(id),
    transact(phone, change) {
      const state = structuredClone(phones.get(phone) || { devices: [], jobs: [], removed: [], recent: [], sends: [] });
      const { changed, result } = change(state);
      if (changed) phones.set(phone, state);
      return result;
    },
    cache: (key, value) => cache.set(key, value),
    cached: key => cache.get(key),
    wake: phone => cache.set("wake:" + phone, crypto.randomUUID()),
  };
  const now = Date.now();
  return (action, token, body = {}, delta = 0) => dispatch(action, token, body, store, now + delta);
}

async function pair(call, seed) {
  const session = await call("start");
  const { receiver } = await call("claim", seed, { ticket: session.ticket });
  const { sender } = await call("pair-status", session.statusToken);
  return { ...session, sender, receiver, key: randomBytes(32).toString("base64url") };
}

test("tickets expire, separate claim and status, and bind to just one phone", async () => {
  const call = relay();
  const { ticket, statusToken } = await call("start");
  await assert.rejects(call("claim", "a".repeat(64), { ticket }, 120000), /expired/);
  await assert.rejects(call("pair-status", ticket), /unauthorized/);
  await assert.rejects(call("claim", "a".repeat(64), { ticket: statusToken }), /unauthorized/);
  const scans = await Promise.allSettled(["a", "b"].map(c => call("claim", c.repeat(64), { ticket })));
  assert.equal(scans.filter(item => item.status === "fulfilled").length, 1);
  assert.equal(scans.find(item => item.status === "rejected").reason.message, "already_used");
});

test("private queues, encrypted messages, acknowledgement and revocation", async () => {
  const call = relay();
  const a = await pair(call, "a".repeat(64));
  const b = await pair(call, "a".repeat(64));
  const c = await pair(call, "b".repeat(64));
  assert.equal(a.receiver, b.receiver);
  assert.notEqual(a.sender, b.sender);
  assert.notEqual(a.receiver, c.receiver);
  const request = { url: "https://example.com/secret", format: "mp3", quality: "best" };
  const item = await sealJob(a, request);
  assert.equal((await call("receive", a.receiver)).job, null);
  await assert.rejects(call("receive", a.sender), /unauthorized/);
  await assert.rejects(call("send", a.receiver, item), /unauthorized/);
  await assert.rejects(call("send", a.sender, request), /invalid_request/);
  await call("send", a.sender, item);
  await call("send", a.sender, item);
  const { job } = await call("receive", a.receiver);
  assert.equal(job.device, a.id);
  assert.equal(job.ciphertext, item.ciphertext);
  assert.ok(!JSON.stringify(job).includes(request.url));
  assert.equal((await call("receive", c.receiver)).job, null);
  assert.equal((await call("receive", a.receiver, { ack: job.id })).job, null);
  await call("send", a.sender, item);
  assert.equal((await call("receive", a.receiver)).job, null);
  await call("send", a.sender, await sealJob(a, request));
  await call("send", b.sender, await sealJob(b, request));
  await call("remove", a.receiver, { id: a.id });
  await assert.rejects(call("claim", "a".repeat(64), { ticket: a.ticket }), /already_used/);
  await assert.rejects(call("send", a.sender, item), /unpaired/);
  assert.equal((await call("receive", b.receiver)).job.device, b.id);
  await call("disconnect", b.sender);
  assert.deepEqual((await call("devices", a.receiver)).devices, []);
  assert.equal((await call("devices", c.receiver)).devices.length, 1);
});

test("queue depth, expiry and send limits apply independently per phone", async () => {
  const call = relay();
  const a = await pair(call, "a".repeat(64));
  const item = await sealJob(a, { url: "https://example.com" });
  const send = () => call("send", a.sender, { ...item, id: crypto.randomUUID() });
  for (let i = 0; i < 20; i++) await send();
  await assert.rejects(send(), /queue_full/);
  for (let i = 0; i < 11; i++) {
    const { job } = await call("receive", a.receiver);
    await call("receive", a.receiver, { ack: job.id });
  }
  for (let i = 0; i < 10; i++) await send();
  await assert.rejects(send(), /rate_limited/);
  assert.equal((await call("receive", a.receiver, {}, 86400001)).job, null);
});
