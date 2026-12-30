import { test } from "node:test";
import assert from "node:assert/strict";
import { latestVersion, registerUpdates, updateLink } from "../src/lib/updates.js";

const release = {
  draft: false, prerelease: false, tag_name: "v0.3.10",
  assets: [{ name: "PhoneThis-extension.zip", state: "uploaded", size: 123,
    browser_download_url: "https://untrusted.example/bad.zip" }],
};

test("only offer strictly newer numeric releases from the fixed project", () => {
  assert.equal(updateLink("0.3.10", "0.3.9"),
    "https://github.com/MehdiCherkane/phonethis/releases/download/v0.3.10/PhoneThis-extension.zip");
  for (const version of ["0.3.9", "0.2.99", "0.4.0-rc", "0.4.1/", "0.4.65536", null]) {
    assert.equal(updateLink(version, "0.3.9"), null);
  }
});

test("ignore drafts, prereleases, incomplete uploads and failed requests", async t => {
  for (const change of [{ draft: true }, { prerelease: true }, { tag_name: "v1.0.0-beta" },
    { assets: [] }, { assets: [{ ...release.assets[0], state: "starter" }] }]) {
    const mock = t.mock.method(globalThis, "fetch", async () => Response.json({ ...release, ...change }));
    await assert.rejects(latestVersion);
    mock.mock.restore();
  }
  t.mock.method(globalThis, "fetch", async () => new Response(null, { status: 403 }));
  await assert.rejects(latestVersion);
});

test("daily checks share a request, notify once, preserve pairing and clear stale alerts on update", async t => {
  let notices = 0, requests = 0, opened = 0, installed = "0.3.9", badge, period;
  const stored = { pairing: "private" };
  const event = () => ({ addListener(fn) { this.fire = fn; } });
  const original = globalThis.chrome;
  t.after(() => { globalThis.chrome = original; });
  globalThis.chrome = {
    storage: { local: {
      async get() { return { ...stored }; },
      async set(value) { Object.assign(stored, value); },
      async remove(key) { delete stored[key]; },
    } },
    action: { async setBadgeText({ text }) { badge = text; } },
    alarms: { onAlarm: event(), async get() {}, create(_, info) { period = info.periodInMinutes; } },
    runtime: { id: "self", getManifest: () => ({ version: installed }), getURL: s => s,
      onMessage: event(), openOptionsPage() { opened++; } },
    notifications: { onClicked: event(), async create() { notices++; }, async clear() {} },
  };
  t.mock.method(globalThis, "fetch", async (url, options) => {
    assert.equal(url, "https://api.github.com/repos/MehdiCherkane/phonethis/releases/latest");
    assert.equal(options.credentials, "omit");
    requests++;
    return Response.json(release);
  });
  const tick = () => new Promise(resolve => setImmediate(resolve));
  registerUpdates();
  await tick();
  assert.equal(period, 1440);
  assert.equal(notices, 1);
  assert.equal(badge, "NEW");
  chrome.notifications.onClicked.fire("extension-update");
  assert.equal(opened, 1);
  chrome.alarms.onAlarm.fire({ name: "check-releases" });
  const manual = await new Promise(resolve =>
    chrome.runtime.onMessage.fire({ type: "check-release" }, { id: "self" }, resolve));
  assert.deepEqual(manual, { available: "0.3.10" });
  assert.equal(requests, 2);
  assert.equal(notices, 1);
  installed = "0.3.10";
  registerUpdates();
  await tick();
  assert.equal(stored.available, undefined);
  assert.equal(stored.pairing, "private");
  assert.equal(badge, "");
});
