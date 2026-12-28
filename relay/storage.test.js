import assert from "node:assert/strict";
import { test } from "node:test";
import { readBlob } from "./storage.js";

test("large queues retain the original Blob version for conditional writes", async () => {
  const state = { jobs: [{ ciphertext: "x".repeat(2048) }] };
  const fetchBlob = async (path, options) => {
    assert.equal(options.useCache, false);
    const identity = new Headers(options.headers).get("accept-encoding") === "identity";
    return { stream: Response.json(state).body, blob: { etag: identity ? '"v1"' : 'W/"v1"' } };
  };
  assert.deepEqual(await readBlob("phones/test.json", fetchBlob), { data: state, etag: '"v1"' });
});

test("a weak or missing version cannot become an unconditional overwrite", async () => {
  for (const etag of ['W/"v1"', ""]) {
    const fetchBlob = async () => ({ stream: Response.json([]).body, blob: { etag } });
    await assert.rejects(readBlob("pending.json", fetchBlob), /Missing strong Blob ETag/);
  }
});
