import { updateLink } from "./lib/updates.js";
import { formatPairing, parsePairing } from "./lib/pairing.js";
import { pingPhone } from "./lib/client.js";
import { ERROR_TEXT, pingMessage } from "./lib/messages.js";
import { qrPayload, relayCall, startPairing } from "./lib/secure.js";
import { senderReady } from "./lib/sender.js";
import { encode } from "./vendor/uqr-0.1.3/index.mjs";

const byId = id => document.getElementById(id);
const input = byId("pairing-input");
const status = byId("status");
const canvas = byId("relay-qr");
const generate = byId("generate");
const disconnect = byId("disconnect");
const manual = byId("manual");
const reload = byId("reload");
let pairing;
let session;
let pollTimer;
let clock;
let pairingAttempt = 0;

function setStatus(text, kind) {
  status.textContent = text;
  status.dataset.kind = kind;
}

function stopWaiting() {
  pairingAttempt++;
  session = null;
  clearTimeout(pollTimer);
  clearInterval(clock);
  byId("relay-pairing").hidden = true;
  canvas.width = 0;
}

function drawCode(payload) {
  const { data, size } = encode(payload, { ecc: "M", border: 4 });
  const scale = 8;
  canvas.width = canvas.height = size * scale;
  canvas.style.width = size * 4 + "px";
  const context = canvas.getContext("2d");
  context.fillStyle = "#fff";
  context.fillRect(0, 0, canvas.width, canvas.height);
  context.fillStyle = "#000";
  data.forEach((row, y) => row.forEach((dark, x) => {
    if (dark) context.fillRect(x * scale, y * scale, scale, scale);
  }));
  byId("relay-pairing").hidden = false;
}

function showConnected(value) {
  stopWaiting();
  pairing = value;
  const secure = value.version === 2;
  byId("connected").hidden = false;
  byId("connection").textContent = secure ? "Computer · " + value.id.slice(0, 6)
    : value.relay ? "Original relay connection" : "Local Wi-Fi · " + value.host;
  byId("description").textContent = secure
    ? "Links are encrypted on this computer. Manage access in PhoneThis Settings on your phone."
    : value.relay ? "Scan a new QR code to switch this computer to encrypted delivery."
      : "Links are encrypted on this computer. Pair by QR code to send across different networks.";
  disconnect.hidden = false;
  generate.hidden = secure;
  generate.textContent = "Pair with a QR code";
  manual.hidden = secure;
  manual.open = false;
  input.value = "";
  setStatus("Right-click a link and choose Send to phone.", "ok");
}

async function save(value) {
  const previous = pairing;
  await chrome.storage.local.set({ pairing: formatPairing(value) });
  await chrome.storage.local.remove("pending");
  showConnected(value);
  if (previous && !previous.relay && previous.originPattern !== value.originPattern) {
    await chrome.permissions.remove({ origins: [previous.originPattern] });
  }
}

function expired(message) {
  stopWaiting();
  setStatus(message, "idle");
  generate.hidden = false;
  generate.textContent = "Get a new QR code";
}

async function poll(current, reopen = false) {
  if (session !== current) return;
  try {
    const result = await relayCall("pair-status", current.statusToken);
    if (session !== current) return;
    if (result.sender) {
      await save({ version: 2, id: current.id, key: current.key, token: result.sender, relay: true });
      return;
    }
    setStatus("Waiting for your phone to scan…", "busy");
  } catch (e) {
    if (session !== current) return;
    if (e.message === "expired") {
      if (reopen) return begin(true);
      return expired("This QR code has expired.");
    }
    if (e.message === "rate_limited") return expired(ERROR_TEXT.rate_limited);
    setStatus("Reconnecting to the relay…", "busy");
  }
  if (Date.now() >= current.expires + 5000) return expired("This QR code has expired.");
  pollTimer = setTimeout(() => poll(current), 1500);
}

async function begin(refresh = false) {
  stopWaiting();
  const attempt = pairingAttempt;
  generate.hidden = true;
  byId("connected").hidden = true;
  disconnect.hidden = true;
  manual.hidden = false;
  setStatus("Creating a private QR code…", "busy");
  try {
    const pending = await navigator.locks.request("phonethis-pair", async () => {
      const { pending } = await chrome.storage.local.get("pending");
      if (!refresh && pending) return pending;
      const next = await startPairing();
      if (attempt !== pairingAttempt) return;
      await chrome.storage.local.set({ pending: next });
      return next;
    });
    if (attempt !== pairingAttempt) return;
    session = pending;
    drawCode(qrPayload(session));
    setStatus("Waiting for your phone to scan…", "busy");
    const tick = () => {
      const seconds = Math.max(0, Math.ceil((pending.expires - Date.now()) / 1000));
      byId("expires").textContent = "Expires in " + Math.floor(seconds / 60) + ":" + String(seconds % 60).padStart(2, "0");
      if (seconds === 0) {
        byId("relay-pairing").hidden = true;
        clearInterval(clock);
      }
    };
    clock = setInterval(tick, 1000);
    tick();
    await poll(pending, !refresh);
  } catch (e) {
    if (attempt !== pairingAttempt) return;
    expired(e.message === "rate_limited" ? ERROR_TEXT.rate_limited : "Couldn’t connect. Check your internet connection.");
  }
}

async function init() {
  if (!await senderReady()) {
    reload.hidden = false;
    setStatus("The browser sender needs a reload. Your saved pairing will stay on this computer.", "error");
    return;
  }
  manual.hidden = false;
  const stored = await chrome.storage.local.get(["pairing", "pending"]);
  if (isOldLanCode(stored.pairing)) {
    await chrome.storage.local.remove(["pairing", "pending"]);
    const host = stored.pairing.split(":")[0];
    await chrome.permissions.remove({ origins: [`http://${host}/*`] }).catch(() => {});
    manual.open = true;
    return expired("Wi-Fi pairing has changed. Update PhoneThis on Android and paste the new lan2@ code below.");
  }
  const saved = parsePairing(stored.pairing);
  if (saved) {
    showConnected(saved);
    if (saved.version === 2) setStatus("Checking relay connection…", "busy");
  }
  if (!saved || (stored.pending && saved.version !== 2)) return begin();
  await checkConnection();
}

function isOldLanCode(value) {
  return typeof value === "string" && /^[\d.]+:\d+#[a-f0-9]{32}$/i.test(value);
}

async function checkConnection() {
  const saved = pairing;
  if (saved?.version !== 2 || disconnect.disabled) return;
  try {
    await relayCall("check", saved.token);
    if (pairing === saved) setStatus("Right-click a link and choose Send to phone.", "ok");
  } catch (e) {
    if (pairing !== saved || disconnect.disabled) return;
    if (["unpaired", "unauthorized"].includes(e.message)) {
      await chrome.storage.local.remove("pairing");
    } else {
      setStatus("Couldn’t reach the relay. Check your connection.", "error");
    }
  }
}

document.addEventListener("visibilitychange", () => {
  if (!document.hidden) void checkConnection();
});

generate.addEventListener("click", () => begin(true));

reload.addEventListener("click", reloadExtension);
byId("apply-update").addEventListener("click", reloadExtension);

async function reloadExtension({ currentTarget: button }) {
  button.disabled = true;
  try {
    await chrome.storage.local.set({ reopenOptions: true });
    chrome.runtime.reload();
  } catch {
    setStatus("Open the browser’s extensions page and click the reload arrow on PhoneThis.", "error");
    button.disabled = false;
  }
}

disconnect.addEventListener("click", async () => {
  disconnect.disabled = true;
  try {
    if (pairing.version === 2) await relayCall("disconnect", pairing.token);
    if (!pairing.relay) await chrome.permissions.remove({ origins: [pairing.originPattern] });
    await chrome.storage.local.remove(["pairing", "pending"]);
    pairing = null;
    input.value = "";
    await begin();
  } catch {
    setStatus("Couldn’t disconnect. Check your connection and try again.", "error");
  } finally {
    disconnect.disabled = false;
  }
});

byId("pairing-form").addEventListener("submit", async event => {
  event.preventDefault();
  const value = parsePairing(input.value);
  if (isOldLanCode(input.value.trim())) {
    return setStatus("Update PhoneThis on Android and copy the new lan2@ Wi-Fi code.", "error");
  }
  if (!value) return setStatus("Check the code and try again.", "error");
  const button = byId("save-button");
  button.disabled = true;
  try {
    if (!value.relay && !await chrome.permissions.request({ origins: [value.originPattern] })) {
      return setStatus("Allow access to your phone’s Wi-Fi address to connect.", "error");
    }
    stopWaiting();
    setStatus("Checking connection…", "busy");
    const result = await pingPhone(value);
    if (result.ok) await save(value);
    else {
      if (!value.relay && value.originPattern !== pairing?.originPattern) {
        await chrome.permissions.remove({ origins: [value.originPattern] });
      }
      generate.hidden = false;
    }
    setStatus(pingMessage(result, value.relay), result.ok ? "ok" : "error");
  } catch {
    expired("Couldn’t save this pairing. Try again.");
  } finally {
    button.disabled = false;
  }
});

chrome.storage.onChanged.addListener((changes, area) => {
  if (area !== "local" || !reload.hidden) return;
  const saved = parsePairing(changes.pairing?.newValue);
  if (saved) showConnected(saved);
  if (changes.pairing && !saved && !disconnect.disabled && !isOldLanCode(changes.pairing.oldValue)) {
    pairing = null;
    input.value = "";
    void begin();
  }
  if (changes.pending?.newValue && session && session.id !== changes.pending.newValue.id) {
    void begin();
  }
});

void init().catch(() => expired("Couldn’t load settings. Reopen PhoneThis."));

const installed = chrome.runtime.getManifest().version;
byId("version").textContent = "Version " + installed;
const checkButton = byId("check-update");
const updateStatus = byId("update-status");
function renderRelease(version) {
  const link = updateLink(version, installed);
  byId("update-guide").hidden = !link;
  if (link) byId("download-update").href = link;
  updateStatus.textContent = link ? `Extension ${version} is available.` : "";
}
chrome.storage.onChanged.addListener((changes, area) => {
  if (area === "local" && changes.available) renderRelease(changes.available.newValue);
});
void chrome.storage.local.get("available").then(({ available }) => renderRelease(available));
checkButton.addEventListener("click", async () => {
  checkButton.disabled = true;
  updateStatus.textContent = "Checking GitHub…";
  try {
    const result = await chrome.runtime.sendMessage({ type: "check-release" });
    if (!result || result.error) throw new Error();
    renderRelease(result.available);
    if (!result.available) updateStatus.textContent = "You’re up to date.";
  } catch {
    updateStatus.textContent = "Couldn’t check GitHub. Try again later.";
  } finally {
    checkButton.disabled = false;
  }
});
