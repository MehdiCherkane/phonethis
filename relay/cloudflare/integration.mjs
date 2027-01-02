// Run against the local Workers runtime only. Use new identities on each run.
import { after, test } from "node:test";
import assert from "node:assert/strict";
import { createHash, randomBytes } from "node:crypto";
import { once } from "node:events";
import { createServer } from "vite";
import WebSocket from "ws";
import { sealJob } from "../../extension/src/lib/secure.js";

const seed = () => randomBytes(32).toString("hex");
const personal = seed().slice(0, 32);
process.env.PAIRING_SECRET = seed();
process.env.RELAY_TOKEN_SHA256 = createHash("sha256").update(personal).digest("hex");
const server = await createServer({ mode: "test", server: { host: "127.0.0.1", port: 0 }, logLevel: "error" });
after(() => server.close());
await server.listen();
const base = new URL("/api/", server.resolvedUrls.local[0]).href;

async function call(action, token, body = {}, status = 200) {
  const response = await fetch(base + action, {
    method: "POST",
    headers: { "Content-Type": "application/json", "X-Auth-Token": token || "" },
    body: JSON.stringify(body),
  });
  const result = await response.json();
  assert.equal(response.status, status, action + ": " + result.error);
  return result;
}

async function pair() {
  const { id, ticket, statusToken } = await call("start");
  assert.ok((await call("pair-status", statusToken)).pending);
  const { receiver } = await call("claim", seed(), { ticket });
  const { sender } = await call("pair-status", statusToken);
  return { id, receiver, sender, key: randomBytes(32).toString("base64url") };
}

function socket(token) {
  return new WebSocket(base.replace("http", "ws") + "listen", {
    headers: { "X-Auth-Token": token }, handshakeTimeout: 4000,
  });
}

async function message(ws) {
  const [data] = await once(ws, "message", { signal: AbortSignal.timeout(5000) });
  return data.toString();
}

async function denied(token) {
  const ws = socket(token);
  const [, refusal] = await once(ws, "unexpected-response", { signal: AbortSignal.timeout(5000) });
  refusal.destroy();
  assert.equal(refusal.statusCode, 401);
}

test("tickets are single-phone and purpose-bound", async () => {
  const { ticket, statusToken } = await call("start");
  const phone = seed();
  await call("claim", phone, { ticket: statusToken }, 401);
  const first = await call("claim", phone, { ticket });
  assert.equal((await call("claim", phone, { ticket })).receiver, first.receiver);
  await call("claim", seed(), { ticket }, 409);
  await call("pair-status", ticket, {}, 401);
});

test("authenticated wakeups, queue isolation, offline replay, retries and revocation", async t => {
  const a = await pair();
  const b = await pair();
  await call("receive", a.sender, {}, 401);
  await denied(a.sender);
  // A correctly shaped token with an unknown fingerprint must also fail.
  const unknown = a.receiver.slice(0, -43) + randomBytes(32).toString("base64url");
  await denied(unknown);
  await call("receive", unknown, {}, 401);
  const first = socket(a.receiver);
  t.after(() => first.terminate());
  assert.equal(await message(first), "ready");
  const body = await sealJob(a, { url: "https://example.org/" + "x".repeat(1600) });
  const wake = message(first);
  await call("send", a.sender, body);
  assert.equal(await wake, "pending");
  assert.equal((await call("receive", b.receiver)).job, null);
  assert.equal((await call("receive", a.receiver)).job.id, body.id);
  first.terminate();
  await call("send", a.sender, body);
  const second = await sealJob(a, { url: "https://example.org/offline" });
  await call("send", a.sender, second);
  const reconnect = socket(a.receiver);
  t.after(() => reconnect.terminate());
  assert.equal(await message(reconnect), "ready");
  assert.equal((await call("receive", a.receiver, { ack: second.id })).job.id, body.id);
  assert.equal((await call("receive", a.receiver, { ack: body.id })).job.id, second.id);
  await call("send", a.sender, body);
  assert.equal((await call("receive", a.receiver, { ack: second.id })).job, null);
  await call("remove", a.receiver, { id: a.id });
  await call("send", a.sender, body, 401);
  await call("check", b.sender);
  await call("disconnect", b.sender);
});

test("oversized and malformed messages are rejected before queue operations", async () => {
  await call("receive", "", { payload: "x".repeat(12289) }, 413);
  await call("send", "", null, 400);
  await call("devices", seed(), {}, 401);
});

test("the personal relay code still supports polling and wakeups", async t => {
  const ws = socket(personal);
  t.after(() => ws.terminate());
  assert.equal(await message(ws), "ready");
  const wake = message(ws);
  const request = { url: "https://example.org/", format: "mp4", quality: "2160", playlist: true };
  await call("enqueue", personal, request);
  assert.equal(await wake, "pending");
  const { job } = await call("poll", personal);
  assert.deepEqual(job.request, request);
  assert.equal((await call("poll", personal, { ack: job.id })).job, null);
});
