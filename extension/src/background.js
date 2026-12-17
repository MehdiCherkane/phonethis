import { parsePairing } from "./lib/pairing.js";
import { MENU_JOBS, jobFromMenuId, sendJob } from "./lib/client.js";
import { ERROR_TEXT, resultMessage } from "./lib/messages.js";
import { targetUrl } from "./lib/target.js";

const PARENT_ID = "phonethis";
const STORAGE_KEY = "pairing";
const CONTEXTS = ["page", "link", "video", "audio"];

async function createMenus() {
  await chrome.contextMenus.removeAll();
  chrome.contextMenus.create({ id: PARENT_ID, title: "Send to phone", contexts: CONTEXTS });
  for (const [id, job] of Object.entries(MENU_JOBS)) {
    chrome.contextMenus.create({ id, parentId: PARENT_ID, title: job.label, contexts: CONTEXTS });
  }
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
  await notify(resultMessage(result, job.label));
}

chrome.runtime.onInstalled.addListener(() => {
  void createMenus().catch(console.error);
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
