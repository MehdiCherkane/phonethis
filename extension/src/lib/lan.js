const encoder = new TextEncoder();
const decoder = new TextDecoder();
const IV_BYTES = 12;

async function readPacket(response, limit) {
  // A different device may have acquired the phone's IP address.
  const bytes = new Uint8Array(limit);
  const reader = response.body.getReader();
  let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) return bytes.subarray(0, size);
    if (size + value.length > limit) {
      await reader.cancel();
      throw new Error("Unexpected reply size");
    }
    bytes.set(value, size);
    size += value.length;
  }
}

export async function lanRequest(pairing, path, body, fetchImpl, signal) {
  const options = { signal, cache: "no-store", credentials: "omit", redirect: "error" };
  const challenge = await fetchImpl(pairing.baseUrl + "/challenge", options);
  if (!challenge.ok) return { ok: false, error: "unauthorized" };
  const ticket = decoder.decode(await readPacket(challenge, 32));
  if (!/^[0-9a-f]{32}$/.test(ticket)) return { ok: false, error: "unauthorized" };

  const raw = Uint8Array.from(pairing.token.match(/../g), hex => parseInt(hex, 16));
  const key = await crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt", "decrypt"]);
  const iv = crypto.getRandomValues(new Uint8Array(IV_BYTES));
  const additionalData = encoder.encode(`pt-lan2:request:${path}:${ticket}`);
  const ciphertext = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv, additionalData }, key, encoder.encode(JSON.stringify(body ?? {})),
  );
  const response = await fetchImpl(pairing.baseUrl + path, {
    ...options,
    method: "POST",
    headers: { "Content-Type": "application/octet-stream", "X-PhoneThis-Challenge": ticket },
    body: new Uint8Array([...iv, ...new Uint8Array(ciphertext)]),
  });
  if (response.headers.get("content-type") !== "application/octet-stream") {
    return { ok: false, error: "unauthorized" };
  }
  const packet = await readPacket(response, 512);
  const prefix = encoder.encode(`pt-lan2:response:${path}:${ticket}:${response.status}`);
  try {
    const plaintext = await crypto.subtle.decrypt({
      name: "AES-GCM", iv: packet.slice(0, IV_BYTES), additionalData: new Uint8Array([...prefix, ...iv]),
    }, key, packet.subarray(IV_BYTES));
    const reply = JSON.parse(decoder.decode(plaintext));
    if (response.status === 200 && reply.ok === true) return { ok: true };
    if (response.status === 429) return { ok: false, error: "queue_full" };
    return { ok: false, error: "invalid_request" };
  } catch {
    return { ok: false, error: "unauthorized" };
  }
}
