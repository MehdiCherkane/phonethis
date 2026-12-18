import { formatPairing, parsePairing } from "./lib/pairing.js";
import { pingPhone } from "./lib/client.js";
import { ERROR_TEXT, pingMessage } from "./lib/messages.js";

const STORAGE_KEY = "pairing";
const form = document.getElementById("pairing-form");
const input = document.getElementById("pairing-input");
const button = document.getElementById("save-button");
const status = document.getElementById("status");

function setStatus(text, kind) {
  status.textContent = text;
  status.dataset.kind = kind;
}

async function init() {
  try {
    const stored = (await chrome.storage.local.get(STORAGE_KEY))[STORAGE_KEY];
    const pairing = parsePairing(stored);
    if (pairing) {
      input.value = formatPairing(pairing);
      setStatus("Paired. Turn on Ready to receive on your phone, then Save & test.", "idle");
    }
  } catch (error) {
    console.error(error);
  }
}

async function saveAndTest() {
  const pairing = parsePairing(input.value);
  if (!pairing) {
    setStatus("That pairing code doesn't look right. Copy it again from the phone app.", "error");
    return;
  }
  button.disabled = true;
  try {
    setStatus("Allowing access to your phone…", "idle");
    const granted = await chrome.permissions.request({ origins: [pairing.originPattern] });
    if (!granted) {
      setStatus("Chrome blocked access to your phone's address. Allow it and try again.", "error");
      return;
    }
    const previous = parsePairing((await chrome.storage.local.get(STORAGE_KEY))[STORAGE_KEY]);
    if (previous && previous.originPattern !== pairing.originPattern) {
      await chrome.permissions.remove({ origins: [previous.originPattern] });
    }
    await chrome.storage.local.set({ [STORAGE_KEY]: formatPairing(pairing) });
    input.value = formatPairing(pairing);
    setStatus("Checking phone…", "idle");
    const result = await pingPhone(pairing);
    setStatus(pingMessage(result), result.ok ? "ok" : "error");
  } finally {
    button.disabled = false;
  }
}

form.addEventListener("submit", (event) => {
  event.preventDefault();
  if (button.disabled) return;
  void saveAndTest().catch((error) => {
    console.error(error);
    setStatus(ERROR_TEXT.server_error, "error");
  });
});

void init();
