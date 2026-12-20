import { test } from "node:test";
import assert from "node:assert/strict";
import { ERROR_TEXT, pingMessage, resultMessage } from "../src/lib/messages.js";

test("success copy includes the chosen label", () => {
  assert.equal(resultMessage({ ok: true }, "Video (1080p)"), "Sent to phone: Video (1080p)");
});

test("error copy is pinned for every key", () => {
  assert.equal(resultMessage({ ok: false, error: "unreachable" }, "Audio (MP3)"), ERROR_TEXT.unreachable);
  assert.equal(resultMessage({ ok: false, error: "unauthorized" }, "Audio (MP3)"), ERROR_TEXT.unauthorized);
  assert.equal(resultMessage({ ok: false, error: "invalid_request" }, "Audio (MP3)"), ERROR_TEXT.invalid_request);
  assert.equal(resultMessage({ ok: false, error: "queue_full" }, "Audio (MP3)"), ERROR_TEXT.queue_full);
  assert.equal(resultMessage({ ok: false, error: "unknown" }, "Audio (MP3)"), ERROR_TEXT.server_error);
  assert.equal(typeof ERROR_TEXT.unpaired, "string");
  assert.ok(ERROR_TEXT.unpaired.length > 0);
});

test("ping messages reuse error copy", () => {
  assert.match(pingMessage({ ok: true }), /^Connected\./);
  assert.equal(pingMessage({ ok: false, error: "unreachable" }), ERROR_TEXT.unreachable);
  assert.equal(pingMessage({ ok: false, error: "unauthorized" }), ERROR_TEXT.unauthorized);
});

test("remote messages distinguish a queued link from phone delivery", () => {
  assert.match(resultMessage({ ok: true }, "Audio", true), /Queued for phone/);
  assert.match(pingMessage({ ok: true }, true), /Relay connected/);
  assert.match(pingMessage({ error: "unreachable" }, true), /internet/);
});
