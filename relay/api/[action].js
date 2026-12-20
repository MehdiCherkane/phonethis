import { createHash, randomUUID, timingSafeEqual } from "node:crypto";
import { get, put, BlobPreconditionFailedError } from "@vercel/blob";
import { getCache } from "@vercel/functions";
import { secureHandler } from "../secure.js";

const queuePath = "pending.json";
const emptyKey = "queue-empty";
const lifetime = 24 * 60 * 60 * 1000;

function authorized(token) {
  const expected = process.env.RELAY_TOKEN_SHA256;
  if (!/^[a-f0-9]{64}$/.test(expected) || !/^[a-f0-9]{32}$/.test(token)) return false;
  return timingSafeEqual(createHash("sha256").update(token).digest(), Buffer.from(expected, "hex"));
}

function parseJob({ url, format, quality, playlist = false }) {
  if (typeof url !== "string" || url.length > 2048 || !/^https?:\/\//.test(url) ||
      /[\s\p{Cc}\\]/u.test(url) || !URL.canParse(url)) return null;
  if (typeof playlist !== "boolean") return null;
  const valid = (format === "mp3" && quality === "best") ||
    (format === "mp4" && ["best", "1080", "720"].includes(quality));
  return valid ? { url, format, quality, playlist } : null;
}

async function updateQueue(job, ack) {
  const cache = getCache();
  if (!job && !ack && await cache.get(emptyKey)) return { job: null };

  for (let attempt = 0; attempt < 5; attempt++) {
    const file = await get(queuePath, { access: "private", useCache: false });
    const saved = file ? await new Response(file.stream).json() : [];
    const pending = saved.filter(item => item.expires > Date.now() && item.id !== ack);
    if (job && pending.length >= 20) return { error: "queue_full" };
    const changed = job || pending.length !== saved.length;
    if (job) pending.push(job);
    if (changed) {
      try {
        await put(queuePath, JSON.stringify(pending), {
          access: "private",
          addRandomSuffix: false,
          allowOverwrite: Boolean(file),
          ifMatch: file?.blob.etag,
          contentType: "application/json",
        });
      } catch (error) {
        // A concurrent creator or writer won. Reload before merging our change.
        if (!file || error instanceof BlobPreconditionFailedError) continue;
        throw error;
      }
    }
    // Only cache a hint. A missed invalidation can delay delivery until expiry.
    if (job) await cache.delete(emptyKey).catch(() => {});
    if (!pending.length) await cache.set(emptyKey, true, { ttl: 360 }).catch(() => {});
    return job ? {} : { job: pending[0] ?? null };
  }
  throw new Error("Queue busy");
}

export default async function handler(req, res) {
  res.setHeader("Cache-Control", "private, no-store");
  const error = (status, code) => res.status(status).json({ ok: false, error: code });
  const path = new URL(req.url, "https://localhost").pathname;
  if (!["/api/ping", "/api/enqueue", "/api/poll"].includes(path)) {
    return secureHandler(req, res, path.slice("/api/".length));
  }
  if (!authorized(req.headers["x-auth-token"])) return error(401, "unauthorized");
  if (path === "/api/ping" && req.method === "GET") return res.json({ ok: true });
  if (!["/api/enqueue", "/api/poll"].includes(path)) return error(404, "not_found");
  if (req.method !== "POST") return error(405, "method_not_allowed");
  if (Number(req.headers["content-length"]) > 8192) return error(413, "invalid_request");
  let body;
  try {
    body = req.body;
  } catch {
    return error(400, "invalid_request");
  }
  if (!body || typeof body !== "object" || Array.isArray(body)) return error(400, "invalid_request");
  if (Buffer.byteLength(JSON.stringify(body)) > 8192) return error(413, "invalid_request");
  let job, ack;
  if (path === "/api/enqueue") {
    const request = parseJob(body);
    if (!request) return error(400, "invalid_request");
    job = { id: randomUUID(), expires: Date.now() + lifetime, request };
  } else {
    ack = body.ack;
    if (ack !== undefined && (typeof ack !== "string" || !/^[0-9a-f-]{36}$/.test(ack))) {
      return error(400, "invalid_request");
    }
  }
  try {
    const result = await updateQueue(job, ack);
    if (result.error) return error(429, result.error);
    return res.json({ ok: true, ...result });
  } catch (err) {
    console.error("Queue unavailable", err.name);
    return error(503, "unavailable");
  }
}
