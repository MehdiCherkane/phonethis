import { createHash, createHmac, randomBytes, timingSafeEqual } from "node:crypto";
import { ipAddress } from "@vercel/functions";
import { storage } from "./storage.js";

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

// Purpose separation prevents a QR ticket or status token being used to send or read jobs.
function sign(purpose, value) {
  const mac = createHmac("sha256", process.env.PAIRING_SECRET).update(purpose + ":" + value).digest("base64url");
  return value + "." + mac;
}

function verify(purpose, token) {
  requireValid(typeof token === "string" && token.length <= 180, 401, "unauthorized");
  const value = token.slice(0, token.lastIndexOf("."));
  const expected = Buffer.from(sign(purpose, value));
  const actual = Buffer.from(token);
  requireValid(expected.length === actual.length && timingSafeEqual(expected, actual), 401, "unauthorized");
  return value.split(".");
}

function validSession(token, purpose, now) {
  const [id, expiry] = verify(purpose, token);
  requireValid(Number(expiry) > now, 410, "expired");
  return { id, expiry: Number(expiry) };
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

async function claim(store, token, body, now) {
  const { id, expiry } = validSession(body.ticket, "claim", now);
  requireValid(typeof token === "string" && secretPattern.test(token), 401, "unauthorized");
  const phone = createHash("sha256").update(token).digest("hex");
  requireValid(await store.reserve(id, phone), 409, "already_used");
  await store.transact(phone, state => {
    if (state.devices.some(item => item.id === id)) return readOnly();
    requireValid(!state.removed.some(item => item.id === id), 409, "already_used");
    requireValid(state.devices.length < 12, 409, "device_limit");
    state.devices.push({ id, expiry });
    return commit();
  });
  await store.cache("pair:" + id, phone, 120);
  return { receiver: sign("receiver", phone), id };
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

async function receive(store, phone, ack, now) {
  requireValid(ack === undefined || (typeof ack === "string" && jobPattern.test(ack)));
  const generation = await store.cached("wake:" + phone) || "initial";
  const key = "empty:" + phone + ":" + generation;
  if (!ack && await store.cached(key)) return { job: null };
  const result = await store.transact(phone, state => {
    const before = state.jobs.length;
    if (ack && state.jobs[0]?.id === ack) {
      state.jobs.shift();
      state.recent = [...state.recent.slice(-63), ack];
    }
    state.jobs = state.jobs.filter(job => job.expires > now);
    return { result: { job: state.jobs[0] ?? null }, changed: before !== state.jobs.length };
  });
  if (!result.job) await store.cache(key, true, 900);
  return result;
}

export async function dispatch(action, token, body, store = storage, now = Date.now()) {
  switch (action) {
    case "start": {
      const id = randomBytes(16).toString("base64url");
      const expires = now + 120_000;
      const value = id + "." + expires;
      await store.cache("pair:" + id, "waiting", 15);
      return { id, ticket: sign("claim", value), statusToken: sign("status", value), expires };
    }
    case "claim":
      return claim(store, token, body, now);
    case "pair-status": {
      const [id, expires] = verify("status", token);
      const expired = now >= Number(expires);
      requireValid(now - Number(expires) < lifetime, 410, "expired");
      const marker = await store.cached("pair:" + id);
      if (marker === "waiting" && !expired) return { pending: true };
      const phone = secretPattern.test(marker) ? marker : await store.claimedPhone(id);
      if (!phone) {
        requireValid(!expired, 410, "expired");
        await store.cache("pair:" + id, "waiting", 3);
        return { pending: true };
      }
      const paired = await store.transact(phone, state => readOnly(state.devices.some(device => device.id === id)));
      return paired ? { sender: sign("sender", id + "." + phone) } : { pending: true };
    }
    case "check":
    case "disconnect":
    case "send": {
      const [id, phone] = verify("sender", token);
      const result = await store.transact(phone, state => {
        if (action === "disconnect") return remove(state, id, now);
        if (action === "send") return send(state, id, body, now);
        findDevice(state, id);
        return readOnly({});
      });
      if (action === "send") await store.wake(phone);
      return result;
    }
    case "receive":
    case "devices":
    case "remove": {
      const [phone] = verify("receiver", token);
      if (action === "receive") return receive(store, phone, body.ack, now);
      return store.transact(phone, state => {
        if (action === "devices") return readOnly({ devices: state.devices.map(device => device.id) });
        requireValid(typeof body.id === "string" && devicePattern.test(body.id));
        return remove(state, body.id, now);
      });
    }
    default:
      throw new RelayError(404, "not_found");
  }
}

// Limit anonymous setup and invalid attempts before they consume Blob operations.
// Local counts cover bursts, shared cache counters cover successive instances.
const buckets = new Map();
async function limit(req, action) {
  const minute = Math.floor(Date.now() / 60_000);
  const ip = ipAddress(new Headers(req.headers)) || req.socket?.remoteAddress || "unknown";
  const setup = action === "start" || action === "claim";
  const budget = setup ? 12 : 180;
  const key = "rate:" + createHash("sha256").update(ip + ":" + setup + ":" + minute).digest("hex");
  const count = (buckets.get(key) || 0) + 1;
  if (buckets.size > 5000) buckets.clear();
  buckets.set(key, count);
  requireValid(count <= budget, 429, "rate_limited");
  if (setup) {
    const total = (await storage.cached(key) || 0) + 1;
    requireValid(total <= budget, 429, "rate_limited");
    await storage.cache(key, total, 65);
  }
}

export async function secureHandler(req, res, action) {
  try {
    requireValid(req.method === "POST", 405, "method_not_allowed");
    requireValid(Number(req.headers["content-length"] || 0) <= 12288, 413);
    await limit(req, action);
    let body;
    try {
      body = req.body;
    } catch {
      throw new RelayError(400, "invalid_request");
    }
    requireValid(body && typeof body === "object" && !Array.isArray(body));
    requireValid(Buffer.byteLength(JSON.stringify(body)) <= 12288, 413);
    const result = await dispatch(action, req.headers["x-auth-token"], body);
    return res.json({ ok: true, ...result });
  } catch (e) {
    if (e instanceof RelayError) return res.status(e.status).json({ ok: false, error: e.message });
    console.error("Secure relay unavailable", e.name);
    return res.status(503).json({ ok: false, error: "unavailable" });
  }
}
