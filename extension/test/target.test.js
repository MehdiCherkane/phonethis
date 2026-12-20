import { test } from "node:test";
import assert from "node:assert/strict";
import { targetUrl } from "../src/lib/target.js";

test("unsafe HTTP links are rejected without falling back to the page", () => {
  for (const host of ["localhost", "nas.local", "router.home.arpa", "a.lan", "a.internal.",
    "192.168.1.1", "127.1", "[::1]", "user:pass@example.com"]) {
    assert.equal(targetUrl({ linkUrl: "https://" + host, pageUrl: "https://example.com" }, {}), null, host);
  }
});

test("prefers an http(s) link under the cursor over the page", () => {
  assert.equal(
    targetUrl(
      { linkUrl: "https://www.youtube.com/watch?v=next", pageUrl: "https://www.youtube.com/watch?v=current" },
      { url: "https://www.youtube.com/" },
    ),
    "https://www.youtube.com/watch?v=next",
  );
});

test("falls back to the page when the link is missing or non-http and ignores media src", () => {
  assert.equal(
    targetUrl({ srcUrl: "blob:https://www.youtube.com/123", pageUrl: "https://www.youtube.com/watch?v=current" }, {}),
    "https://www.youtube.com/watch?v=current",
  );
  assert.equal(
    targetUrl({ linkUrl: "mailto:a@b.c", pageUrl: "https://www.youtube.com/watch?v=current" }, {}),
    "https://www.youtube.com/watch?v=current",
  );
  assert.equal(targetUrl({}, { url: "https://example.com/watch?v=1" }), "https://example.com/watch?v=1");
});

test("returns null when nothing is http(s)", () => {
  assert.equal(
    targetUrl({ linkUrl: "blob:https://www.youtube.com/123", srcUrl: "https://media.example/video.mp4" }, { url: "chrome://extensions/" }),
    null,
  );
  assert.equal(targetUrl({}, undefined), null);
  assert.equal(targetUrl(null, null), null);
});
