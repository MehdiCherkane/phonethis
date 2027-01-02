const lifetime = 86_400_000;
const devicePattern = /^[\w-]{22}$/;
const secretPattern = /^[a-f0-9]{64}$/;
const jobPattern = /^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/;

class RelayError extends Error {
  constructor(status, code) {
    super(code);
    this.status = status;
  }
}

function requireValid(condition, status = 400, code = "invalid_request") {
  if (!condition) throw new RelayError(status, code);
}

function readOnly(result) {
  return { result, changed: false };
}

function commit(result = {}) {
  return { result, changed: true };
}

function findDevice(state, id) {
  const device = state.devices.find(item => item.id === id);
  requireValid(device, 401, "unpaired");
  return device;
}

function remove(state, id, now) {
  const device = state.devices.find(item => item.id === id);
  if (!device) return readOnly({});
  state.devices = state.devices.filter(item => item.id !== id);
  state.jobs = state.jobs.filter(item => item.device !== id);
  state.removed = state.removed.filter(item => item.expiry > now);
  if (device.expiry > now) state.removed.push(device);
  return commit();
}

function send(state, device, body, now) {
  findDevice(state, device);
  const { id, iv, ciphertext } = body;
  requireValid(typeof id === "string" && jobPattern.test(id));
  requireValid(typeof iv === "string" && /^[\w-]{16}$/.test(iv));
  requireValid(typeof ciphertext === "string" && /^[\w-]{24,11000}$/.test(ciphertext));
  state.jobs = state.jobs.filter(job => job.expires > now);
  if (state.jobs.some(job => job.id === id) || state.recent.includes(id)) return readOnly({});
  state.sends = state.sends.filter(time => time > now - 60_000);
  requireValid(state.sends.length < 30, 429, "rate_limited");
  requireValid(state.jobs.length < 20, 429, "queue_full");
  state.sends.push(now);
  state.jobs.push({ id, device, iv, ciphertext, expires: now + lifetime });
  return commit();
}

function addDevice(state, id, expiry) {
  if (state.devices.some(item => item.id === id)) return readOnly();
  requireValid(!state.removed.some(item => item.id === id), 409, "already_used");
  requireValid(state.devices.length < 12, 409, "device_limit");
  state.devices.push({ id, expiry });
  return commit();
}

function receiveHead(state, ack, now) {
  requireValid(ack === undefined || (typeof ack === "string" && jobPattern.test(ack)));
  const before = state.jobs.length;
  if (ack && state.jobs[0]?.id === ack) {
    state.jobs.shift();
    state.recent = [...state.recent.slice(-63), ack];
  }
  state.jobs = state.jobs.filter(job => job.expires > now);
  return { result: { job: state.jobs[0] ?? null }, changed: before !== state.jobs.length };
}

function parseJob({ url, format, quality, playlist = false }) {
  if (typeof url !== "string" || url.length > 2048 || !/^https?:\/\//.test(url) ||
      /[\s\p{Cc}\\]/u.test(url) || !URL.canParse(url)) return null;
  if (typeof playlist !== "boolean") return null;
  const valid = (format === "mp3" && quality === "best") ||
    (format === "mp4" && ["best", "2160", "1440", "1080", "720", "480", "360", "240", "144"].includes(quality));
  return valid ? { url, format, quality, playlist } : null;
}

export {
  lifetime, devicePattern, secretPattern, RelayError, requireValid, readOnly,
  addDevice, findDevice, remove, send, receiveHead, parseJob,
};
