import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { test } from "node:test";
import { parseJob } from "./queue.js";
import handler from "./api/[action].js";

const token = "a".repeat(32);
process.env.RELAY_TOKEN_SHA256 = createHash("sha256").update(token).digest("hex");

async function call(action, body, credential = token) {
  const req = {
    method: action === "ping" ? "GET" : "POST",
    url: "/api/" + action,
    headers: { "x-auth-token": credential },
    body,
  };
  const res = {
    statusCode: 200,
    setHeader(name, value) {
      assert.equal(name, "Cache-Control");
      assert.match(value, /no-store/);
    },
    status(code) {
      this.statusCode = code;
      return this;
    },
    json(payload) {
      return { status: this.statusCode, ...payload };
    },
  };
  return handler(req, res);
}

test("the relay requires a valid code for every operation", async () => {
  assert.deepEqual(await call("ping"), { status: 200, ok: true });
  for (const action of ["ping", "enqueue", "poll"]) {
    for (const bad of ["", "b".repeat(32), "relay#" + token]) {
      assert.equal((await call(action, {}, bad)).status, 401);
    }
  }
});

test("malformed jobs and acknowledgements are rejected before storage", async () => {
  const job = { url: "https://example.com/video", format: "mp3", quality: "best" };
  for (const invalid of [{ url: "file:///video" }, { quality: "720" }, { playlist: 1 }]) {
    assert.equal((await call("enqueue", { ...job, ...invalid })).status, 400);
  }
  assert.equal((await call("enqueue", { ...job, url: "a".repeat(8193) })).status, 413);
  assert.equal((await call("poll", { ack: 1 })).status, 400);
});

test("personal relay accepts all video choices for individual and playlist downloads", () => {
  const video = { url: "https://example.com/v", format: "mp4" };
  for (const quality of ["best", "2160", "1440", "1080", "720", "480", "360", "240", "144"]) {
    for (const playlist of [false, true]) {
      const job = { ...video, quality, playlist };
      assert.deepEqual(parseJob(job), job);
    }
  }
  for (const quality of ["4K", 2160, "2160p", "0", "9999"]) {
    assert.equal(parseJob({ ...video, quality }), null);
  }
});
