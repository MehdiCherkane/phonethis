import { parsePairing } from "./lib/pairing.js";
import { MENU_JOBS, jobFromMenuId, sendJob } from "./lib/client.js";
import { ERROR_TEXT, resultMessage } from "./lib/messages.js";
import { targetUrl } from "./lib/target.js";
import { SENDER_CHECK, SENDER_VERSION } from "./lib/sender.js";
import { registerUpdates } from "./lib/updates.js";

const PARENT_ID = "phonethis";
const PLAYLIST_ID = "phonethis-playlist";
const STORAGE_KEY = "pairing";
const CONTEXTS = ["page", "link", "video", "audio"];

void chrome.storage.local.setAccessLevel({ accessLevel: "TRUSTED_CONTEXTS" });

async function createMenus() {
  await chrome.contextMenus.removeAll();
  chrome.contextMenus.create({ id: PARENT_ID, title: "Send to phone", contexts: CONTEXTS });
  function addChoices(parentId, playlist) {
    for (const [id, job] of Object.entries(MENU_JOBS)) {
      if (Boolean(job.playlist) === playlist) {
        chrome.contextMenus.create({ id, parentId, title: job.label, contexts: CONTEXTS });
      }
    }
  }
  addChoices(PARENT_ID, false);
  chrome.contextMenus.create({ id: "phonethis-divider", parentId: PARENT_ID, type: "separator", contexts: CONTEXTS });
  chrome.contextMenus.create({ id: PLAYLIST_ID, parentId: PARENT_ID, title: "Full playlist", contexts: CONTEXTS });
  addChoices(PLAYLIST_ID, true);
}

async function notify(message) {
  await chrome.notifications.create({
    type: "basic",
    iconUrl: chrome.runtime.getURL("icons/icon128.png"),
    title: "PhoneThis",
    message,
  });
}

async function handleClick(info, tab) {
  const job = jobFromMenuId(info.menuItemId);
  if (!job) return;
  const url = targetUrl(info, tab);
  if (!url) {
    await notify(ERROR_TEXT.invalid_request);
    return;
  }
  const pairingRaw = (await chrome.storage.local.get(STORAGE_KEY))[STORAGE_KEY];
  const pairing = parsePairing(pairingRaw);
  if (!pairing) {
    await notify(ERROR_TEXT.unpaired);
    chrome.runtime.openOptionsPage();
    return;
  }
  const result = await sendJob(pairing, { url, format: job.format, quality: job.quality, playlist: job.playlist });
  const label = job.playlist ? `Full playlist · ${job.label}` : job.label;
  await notify(resultMessage(result, label, pairing.relay));
}

registerUpdates();

chrome.runtime.onMessage.addListener((message, sender, respond) => {
  if (sender.id === chrome.runtime.id && message?.type === SENDER_CHECK) {
    respond({ version: SENDER_VERSION });
  }
});

chrome.runtime.onInstalled.addListener(async ({ reason }) => {
  void createMenus().catch(console.error);
  const { reopenOptions } = await chrome.storage.local.get("reopenOptions");
  if (reopenOptions) await chrome.storage.local.remove("reopenOptions");
  if (reason === "install" || reopenOptions) await chrome.runtime.openOptionsPage();
});

chrome.contextMenus.onClicked.addListener((info, tab) => {
  void handleClick(info, tab).catch(async (error) => {
    console.error(error);
    await notify(ERROR_TEXT.server_error).catch(() => {});
  });
});

chrome.action.onClicked.addListener(() => {
  chrome.runtime.openOptionsPage();
});
