const ENDPOINT = "https://api.github.com/repos/MehdiCherkane/phonethis/releases/latest";
const RELEASES = "https://github.com/MehdiCherkane/phonethis/releases/download";
const ZIP = "PhoneThis-extension.zip";
const ALARM = "check-releases";
const NOTICE = "extension-update";
const DAY = 24 * 60 * 60 * 1000;

export function updateLink(version, installed) {
  const valid = /^(0|[1-9]\d{0,4})\.(0|[1-9]\d{0,4})\.(0|[1-9]\d{0,4})$/;
  if (typeof version !== "string" || !valid.test(version) || !valid.test(installed)) return null;
  const current = installed.split(".").map(Number);
  const next = version.split(".").map(Number);
  if (next.some(part => part > 65535)) return null;
  const difference = next.findIndex((part, i) => part !== current[i]);
  return difference >= 0 && next[difference] > current[difference]
    ? `${RELEASES}/v${version}/${ZIP}` : null;
}

export async function latestVersion() {
  const response = await fetch(ENDPOINT, {
    credentials: "omit", redirect: "error", cache: "no-store", signal: AbortSignal.timeout(15000),
  });
  if (!response.ok) throw new Error("Release check failed");
  const release = await response.json();
  if (release.draft !== false || release.prerelease !== false || !/^v\d+\.\d+\.\d+$/.test(release.tag_name) ||
      !release.assets?.some(asset => asset.name === ZIP && asset.state === "uploaded" && asset.size > 0)) {
    throw new Error("Incomplete release");
  }
  const version = release.tag_name.slice(1);
  if (!updateLink(version, "0.0.0")) throw new Error("Invalid release version");
  return version;
}

export function registerUpdates() {
  const installed = chrome.runtime.getManifest().version;
  const local = chrome.storage.local;
  let checking;
  async function refresh() {
    await local.set({ attemptedAt: Date.now() });
    const version = await latestVersion();
    const available = updateLink(version, installed) ? version : null;
    const { notifiedRelease } = await local.get("notifiedRelease");
    await local.set({ available, checkedAt: Date.now() });
    await chrome.action.setBadgeText({ text: available ? "NEW" : "" });
    if (!available) {
      await chrome.notifications.clear(NOTICE);
    } else if (notifiedRelease !== version) {
      await chrome.notifications.create(NOTICE, {
        type: "basic", title: "PhoneThis update available",
        iconUrl: chrome.runtime.getURL("icons/icon128.png"),
        message: `Version ${version} is ready. Open settings for the ZIP and update steps.`,
      });
      await local.set({ notifiedRelease: version });
    }
    return available;
  }
  function check() {
    checking ??= refresh().finally(() => { checking = null; });
    return checking;
  }
  async function schedule() {
    const { checkedAt, attemptedAt, available } = await local.get(["checkedAt", "attemptedAt", "available"]);
    const age = Date.now() - (checkedAt || 0);
    if (!await chrome.alarms.get(ALARM)) {
      chrome.alarms.create(ALARM, { periodInMinutes: 1440,
        delayInMinutes: age > 0 && age < DAY ? Math.max(1, (DAY - age) / 60000) : 1440 });
    }
    if (available && !updateLink(available, installed)) {
      await local.remove("available");
      await chrome.notifications.clear(NOTICE);
    }
    await chrome.action.setBadgeText({ text: updateLink(available, installed) ? "NEW" : "" });
    const retryAge = Date.now() - (attemptedAt || 0);
    if ((age >= DAY || age < 0) && (retryAge > 3600000 || retryAge < 0)) await check();
  }
  chrome.alarms.onAlarm.addListener(alarm => {
    if (alarm.name === ALARM) void check().catch(() => {});
  });
  chrome.notifications.onClicked.addListener(id => {
    if (id === NOTICE) void chrome.runtime.openOptionsPage();
  });
  chrome.runtime.onMessage.addListener((message, sender, respond) => {
    if (sender.id !== chrome.runtime.id || message?.type !== "check-release") return;
    check().then(available => respond({ available }), () => respond({ error: true }));
    return true;
  });
  // Browser restarts and unpacked reloads can remove alarms. Restore on each worker start.
  void schedule().catch(() => {});
}
