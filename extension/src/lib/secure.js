export const relayOrigin = "https://phonethis-relay.mehdicherkane538.workers.dev";

function encodeBytes(bytes) {
  return btoa(String.fromCharCode(...bytes)).replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
}

function decodeBytes(text) {
  return Uint8Array.from(atob(text.replaceAll("-", "+").replaceAll("_", "/")), char => char.charCodeAt(0));
}

export async function relayCall(action, token, body = {}, fetchImpl = fetch) {
  const headers = { "Content-Type": "application/json" };
  if (token) headers["X-Auth-Token"] = token;
  const response = await fetchImpl(relayOrigin + "/api/" + action, {
    method: "POST",
    headers,
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(12000),
    redirect: "error",
    credentials: "omit",
    cache: "no-store",
  });
  const data = await response.json();
  if (!response.ok || !data.ok) throw new Error(data.error || "server_error");
  return data;
}

export async function startPairing() {
  const { id, ticket, statusToken, expires } = await relayCall("start");
  const key = encodeBytes(crypto.getRandomValues(new Uint8Array(32)));
  return { id, ticket, statusToken, expires, key };
}

export function qrPayload(session) {
  return ["pt2", session.ticket, session.key].join(":");
}

export async function sealJob(pairing, request) {
  const id = crypto.randomUUID();
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const key = await crypto.subtle.importKey("raw", decodeBytes(pairing.key), "AES-GCM", false, ["encrypt"]);
  const encoder = new TextEncoder();
  const additionalData = encoder.encode("pt2:" + pairing.id + ":" + id);
  const sealed = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv, additionalData, tagLength: 128 },
    key,
    encoder.encode(JSON.stringify(request)),
  );
  return { id, iv: encodeBytes(iv), ciphertext: encodeBytes(new Uint8Array(sealed)) };
}

export async function sendEncrypted(pairing, body, fetchImpl) {
  if (typeof body.url !== "string" || body.url.length > 2048 || !/^https?:\/\//.test(body.url)) {
    return { ok: false, error: "invalid_request" };
  }
  const envelope = await sealJob(pairing, body);
  // Reuse the same encrypted message ID if the response was lost after a successful write.
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      await relayCall("send", pairing.token, envelope, fetchImpl);
      return { ok: true };
    } catch (e) {
      if (["unpaired", "unauthorized"].includes(e.message)) return { ok: false, error: "revoked" };
      if (["queue_full", "rate_limited", "invalid_request"].includes(e.message)) {
        return { ok: false, error: e.message };
      }
    }
  }
  return { ok: false, error: "unreachable" };
}
