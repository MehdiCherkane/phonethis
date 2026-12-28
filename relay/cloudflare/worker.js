import { DurableObject } from "cloudflare:workers";
import { Buffer } from "node:buffer";
import { createHash, createHmac, randomBytes, timingSafeEqual } from "node:crypto";
import {
  addDevice, devicePattern, findDevice, lifetime, parseJob, readOnly, receiveHead,
  RelayError, remove, requireValid, secretPattern, send,
} from "../queue.js";

const receiverActions = ["devices", "remove", "receive", "listen"];
const senderActions = ["check", "send", "disconnect"];
const personalActions = ["ping", "poll", "enqueue"];
const hash = value => createHash("sha256").update(value).digest("hex");
const equal = (a, b) => typeof a === "string" && typeof b === "string" &&
  Buffer.byteLength(a) === Buffer.byteLength(b) && timingSafeEqual(Buffer.from(a), Buffer.from(b));

function sign(env, purpose, value) {
  requireValid(secretPattern.test(env.PAIRING_SECRET), 503, "unavailable");
  const mac = createHmac("sha256", env.PAIRING_SECRET).update(purpose + ":" + value).digest("base64url");
  return value + "." + mac;
}

function session(env, purpose, token) {
  requireValid(typeof token === "string" && /^[\w-]{22}\.\d{13}\.[\w-]{43}$/.test(token), 401, "unauthorized");
  const [id, time] = token.split(".");
  requireValid(equal(token, sign(env, purpose, id + "." + time)), 401, "unauthorized");
  requireValid(Number(time) + (purpose === "status" ? lifetime : 0) > Date.now(), 410, "expired");
  return { id, expiry: Number(time) };
}

function json(body, status = 200) {
  return Response.json({ ok: status === 200, ...body }, { status, headers: { "Cache-Control": "private, no-store" } });
}

function failure(error) {
  if (error instanceof RelayError) return json({ error: error.message }, error.status);
  console.error(JSON.stringify({ event: "relay_unavailable", type: error?.name }));
  return json({ error: "unavailable" }, 503);
}

function changeQueue(state, action, id, body) {
  const now = Date.now();
  switch (action) {
    case "claim": return addDevice(state, id, body.expiry);
    case "pair-status": return readOnly({ paired: state.devices.some(device => device.id === id) });
    case "devices": return readOnly({ devices: state.devices.map(device => device.id) });
    case "remove":
      requireValid(typeof body.id === "string" && devicePattern.test(body.id));
      return remove(state, body.id, now);
    case "disconnect": return remove(state, id, now);
    case "check":
      findDevice(state, id);
      return readOnly({});
    case "send": return send(state, id, body, now);
    case "receive":
    case "poll": return receiveHead(state, body.ack, now);
    case "enqueue": {
      const request = parseJob(body);
      requireValid(request);
      state.jobs = state.jobs.filter(job => job.expires > now);
      requireValid(state.jobs.length < 20, 429, "queue_full");
      state.jobs.push({ id: crypto.randomUUID(), expires: now + lifetime, request });
      return { result: {}, changed: true };
    }
    default: throw new RelayError(404, "not_found");
  }
}

// One SQLite-backed object per phone. Ticket reservations use separate object names.
// Synchronous storage keeps the read/modify/write in a single event turn.
export class Inbox extends DurableObject {
  async reserve(phone, expiry) {
    const existing = this.ctx.storage.kv.get("claim");
    if (existing) return existing === phone;
    this.ctx.storage.kv.put("claim", phone);
    await this.ctx.storage.setAlarm(expiry + lifetime);
    return true;
  }

  claimedPhone() {
    return this.ctx.storage.kv.get("claim");
  }

  async alarm() {
    await this.ctx.storage.deleteAll();
  }

  apply(action, id, body, legacyHash) {
    try {
      const state = this.ctx.storage.kv.get("phone") ??
        { devices: [], jobs: [], removed: [], recent: [], sends: [] };
      if (legacyHash) {
        // Original credentials were signed by a non-exportable key at Vercel.
        // Sender fingerprints live on the device record and disappear on removal.
        const expected = id ? state.devices.find(d => d.id === id)?.fingerprint : state.fingerprint;
        requireValid(equal(expected, legacyHash), 401, "unauthorized");
      }
      const { result, changed } = changeQueue(state, action, id, body);
      if (changed) {
        this.ctx.storage.kv.put("phone", state);
        if (action === "send" || action === "enqueue") {
          for (const socket of this.ctx.getWebSockets()) {
            try { socket.send("pending"); } catch { /* The job remains queued for reconnect. */ }
          }
        }
      }
      return json(result);
    } catch (error) {
      return failure(error);
    }
  }

  // Only the Worker can call this upgrade handler. A socket carries wakeups only.
  fetch(request) {
    const legacyHash = request.headers.get("X-Legacy-Fingerprint");
    if (legacyHash && !equal(this.ctx.storage.kv.get("phone")?.fingerprint, legacyHash)) {
      return json({ error: "unauthorized" }, 401);
    }
    const [client, server] = Object.values(new WebSocketPair());
    this.ctx.acceptWebSocket(server);
    for (const old of this.ctx.getWebSockets()) {
      if (old !== server) old.close(1000, "Reconnected");
    }
    // Subscribe before the phone fetches the queue to avoid a missed wakeup.
    server.send("ready");
    return new Response(null, { status: 101, webSocket: client });
  }

  webSocketMessage(socket) {
    socket.close(1008, "Receive only");
  }

  webSocketClose(socket, code) {
    if (code !== 1006 && socket.readyState === WebSocket.CLOSING) socket.close();
  }

  webSocketError(socket) {
    socket.close(1011, "Reconnect");
  }
}

async function readBody(request) {
  const limit = 12288;
  requireValid(Number(request.headers.get("content-length") || 0) <= limit, 413);
  requireValid(request.body);
  const chunks = [];
  let size = 0;
  for await (const chunk of request.body) {
    size += chunk.byteLength;
    requireValid(size <= limit, 413);
    chunks.push(chunk);
  }
  let body;
  try { body = JSON.parse(Buffer.concat(chunks).toString()); }
  catch { throw new RelayError(400, "invalid_request"); }
  requireValid(body && typeof body === "object" && !Array.isArray(body));
  return body;
}

async function handle(request, env, ctx) {
  const action = new URL(request.url).pathname.match(/^\/api\/([a-z-]+)$/)?.[1];
  const socket = action === "listen";
  const setup = action === "start" || action === "claim";
  requireValid(setup || action === "pair-status" || personalActions.includes(action) ||
    senderActions.includes(action) || receiverActions.includes(action), 404, "not_found");
  requireValid(request.method === (socket || action === "ping" ? "GET" : "POST"), 405, "method_not_allowed");
  const ip = request.headers.get("CF-Connecting-IP") || "local";
  const limit = await (setup ? env.SETUP : env.REQUESTS).limit({ key: hash(ip) });
  requireValid(limit.success, 429, "rate_limited");
  const token = request.headers.get("X-Auth-Token");
  const body = request.method === "POST" ? await readBody(request) : {};
  const inbox = key => ctx.exports.Inbox.getByName(key);
  const queue = phone => inbox("phone:" + phone);

  if (action === "start") {
    const id = randomBytes(16).toString("base64url");
    const expires = Date.now() + 120_000;
    const value = id + "." + expires;
    return json({ id, expires, ticket: sign(env, "claim", value), statusToken: sign(env, "status", value) });
  }
  if (action === "claim") {
    const { id, expiry } = session(env, "claim", body.ticket);
    requireValid(secretPattern.test(token), 401, "unauthorized");
    const phone = hash(token);
    requireValid(await inbox("ticket:" + id).reserve(phone, expiry), 409, "already_used");
    const response = await queue(phone).apply("claim", id, { expiry });
    if (!response.ok) return response;
    return json({ id, receiver: sign(env, "receiver", phone) });
  }
  if (action === "pair-status") {
    const { id, expiry } = session(env, "status", token);
    const phone = await inbox("ticket:" + id).claimedPhone();
    if (phone) {
      const response = await queue(phone).apply("pair-status", id, {});
      if (!response.ok) return response;
      if ((await response.json()).paired) return json({ sender: sign(env, "sender", id + "." + phone) });
    }
    requireValid(Date.now() < expiry, 410, "expired");
    return json({ pending: true });
  }

  if (personalActions.includes(action) || (socket && /^[a-f0-9]{32}$/.test(token))) {
    requireValid(/^[a-f0-9]{32}$/.test(token) && equal(hash(token), env.RELAY_TOKEN_SHA256), 401, "unauthorized");
    if (action === "ping") return json({});
    const personal = inbox("personal");
    return socket ? upgrade(personal, request) : personal.apply(action, null, body);
  }

  const sender = senderActions.includes(action);
  requireValid(token && token.length <= 180, 401, "unauthorized");
  const parts = token.split(".");
  const id = sender ? parts.shift() : null;
  const [phone, mac] = parts;
  requireValid(parts.length === 2 && (!sender || devicePattern.test(id)) &&
    secretPattern.test(phone) && /^[\w-]{43}$/.test(mac), 401, "unauthorized");
  const expected = sender ? sign(env, "sender", id + "." + phone) : sign(env, "receiver", phone);
  const legacyHash = equal(token, expected) ? null : hash(token);
  return socket ? upgrade(queue(phone), request, legacyHash) : queue(phone).apply(action, id, body, legacyHash);
}

function upgrade(inbox, request, legacyHash) {
  requireValid(request.headers.get("upgrade")?.toLowerCase() === "websocket", 426, "upgrade_required");
  const headers = new Headers({ Upgrade: "websocket" });
  if (legacyHash) headers.set("X-Legacy-Fingerprint", legacyHash);
  return inbox.fetch(new Request("https://inbox/listen", { headers }));
}

export default {
  async fetch(request, env, ctx) {
    try { return await handle(request, env, ctx); }
    catch (error) { return failure(error); }
  },
};
