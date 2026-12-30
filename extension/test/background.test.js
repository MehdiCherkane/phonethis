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
  const notification = new Promise(resolve => { notify = resolve; });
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
    contextMenus: { onClicked: event(), async removeAll() {}, create() {} },
    notifications: { onClicked: event(), create: ({ message }) => notify(message) },
    storage: { local: {
      async setAccessLevel() {},
      async get(key) { return Array.isArray(key) ? { checkedAt: Date.now() } : { [key]: stored[key] }; },
      async remove(key) { delete stored[key]; },
    } },
  };
  assert.equal(await senderReady(), false);
  chrome.runtime.onMessage.addListener((_msg, _sender, respond) => respond({ version: 1 }));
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
  chrome.contextMenus.onClicked.dispatch({ menuItemId: "phonethis-mp3", linkUrl: "https://example.com/video" }, {});
  assert.equal(await notification, "Queued for phone: Audio (MP3)");
  assert.equal(posted.url, "https://phonethis-relay.mehdicherkane538.workers.dev/api/send");
  assert.equal(posted.options.headers["X-Auth-Token"], stored.pairing.token);
  assert.ok(JSON.parse(posted.options.body).ciphertext);
  assert.ok(!posted.options.body.includes("https://example.com"));
  assert.equal(opened, 1);
});
