import { test } from "node:test";
import assert from "node:assert/strict";
import { senderReady } from "../src/lib/sender.js";
import { formatPairing } from "../src/lib/pairing.js";

function event() {
  return { addListener(listener) { this.dispatch = listener; } };
}

test("options detect a stale sender and a reloaded sender accepts the saved QR pairing", async t => {
  const originalChrome = globalThis.chrome;
  const originalFetch = globalThis.fetch;
  t.after(() => {
    globalThis.chrome = originalChrome;
    globalThis.fetch = originalFetch;
  });
  const id = "C".repeat(22);
  const stored = {
    pairing: formatPairing({ version: 2, id, key: "A".repeat(43), token: id + ".test" }),
    reopenOptions: true,
  };
  let opened = 0;
  let notify;
  const menus = new Map();
  const chrome = globalThis.chrome = {
    runtime: {
      id: "extension-id",
      getManifest: () => ({ version: "0.3.1" }),
      onInstalled: event(),
      onMessage: event(),
      async sendMessage(message) {
        if (!this.onMessage.dispatch) throw new Error("Receiving end does not exist.");
        let result;
        this.onMessage.dispatch(message, { id: this.id }, reply => { result = reply; });
        return result;
      },
      getURL: path => path,
      openOptionsPage() { opened++; },
    },
    action: { onClicked: event(), async setBadgeText() {} },
    alarms: { onAlarm: event(), async get() { return {}; } },
    contextMenus: {
      onClicked: event(),
      async removeAll() { menus.clear(); },
      create(item) {
        assert.ok(!menus.has(item.id));
        if (item.parentId) assert.ok(menus.has(item.parentId));
        menus.set(item.id, item);
      },
    },
    notifications: { onClicked: event(), create: ({ message }) => notify(message) },
    storage: { local: {
      async setAccessLevel() {},
      async get(key) { return Array.isArray(key) ? { checkedAt: Date.now() } : { [key]: stored[key] }; },
      async remove(key) { delete stored[key]; },
    } },
  };
  assert.equal(await senderReady(), false);
  chrome.runtime.onMessage.addListener((_msg, _sender, respond) => respond({ version: 3 }));
  assert.equal(await senderReady(), false);

  await import("../src/background.js");
  await chrome.runtime.onInstalled.dispatch({ reason: "update" });
  assert.equal(opened, 1);
  assert.equal(stored.reopenOptions, undefined);
  assert.equal(await senderReady(), true);
  let posted;
  globalThis.fetch = async (url, options) => {
    posted = { url, options };
    return Response.json({ ok: true });
  };
  const choices = parent => [...menus.values()].filter(m => m.parentId === parent && !m.type && m.id !== "phonethis-playlist");
  const singles = choices("phonethis");
  const playlists = choices("phonethis-playlist");
  assert.equal(singles.length, 10);
  assert.equal(menus.get("phonethis-playlist").title, "Full playlist");
  assert.equal(menus.get("phonethis-playlist").parentId, "phonethis");
  assert.deepEqual(playlists.map(m => m.title), singles.map(m => m.title));

  const key = await crypto.subtle.importKey("raw", Buffer.from(stored.pairing.key, "base64url"), "AES-GCM", false, ["decrypt"]);
  const linkUrl = "https://example.com/video?list=PL1";
  for (const item of [...singles, ...playlists]) {
    const notification = new Promise(resolve => { notify = resolve; });
    chrome.contextMenus.onClicked.dispatch({ menuItemId: item.id, linkUrl }, {});
    const playlist = item.parentId === "phonethis-playlist";
    assert.equal(await notification, `Queued for phone: ${playlist ? "Full playlist · " : ""}${item.title}`);
    assert.equal(posted.url, "https://phonethis-relay.mehdicherkane538.workers.dev/api/send");
    assert.equal(posted.options.headers["X-Auth-Token"], stored.pairing.token);
    assert.ok(!posted.options.body.includes("https://example.com"));
    const envelope = JSON.parse(posted.options.body);
    const plaintext = await crypto.subtle.decrypt({
      name: "AES-GCM", iv: Buffer.from(envelope.iv, "base64url"),
      additionalData: Buffer.from(`pt2:${id}:${envelope.id}`),
    }, key, Buffer.from(envelope.ciphertext, "base64url"));
    const [, format, quality = "best"] = item.id.replace(/-playlist$/, "").split("-");
    assert.deepEqual(JSON.parse(Buffer.from(plaintext)), {
      url: linkUrl, format, quality, ...(playlist ? { playlist: true } : {}),
    });
  }
  assert.equal(opened, 1);
});
