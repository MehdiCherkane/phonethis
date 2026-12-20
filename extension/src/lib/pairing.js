import { relayOrigin } from "./secure.js";

const PAIRING_RE = /^lan2@(\d{1,3}(?:\.\d{1,3}){3}):8765#([0-9a-fA-F]{64})$/;

export function parsePairing(text) {
  if (text?.version === 2 && /^[\w-]{22}$/.test(text.id) && /^[\w-]{43}$/.test(text.key) &&
      typeof text.token === "string" && text.token.startsWith(text.id + ".")) {
    return { version: 2, relay: true, id: text.id, token: text.token, key: text.key };
  }
  if (typeof text !== "string") return null;
  const remote = /^relay#([0-9a-f]{32})$/i.exec(text.trim());
  if (remote) {
    const origin = relayOrigin;
    return {
      relay: true,
      token: remote[1].toLowerCase(),
      baseUrl: `${origin}/api`,
      originPattern: `${origin}/*`,
    };
  }
  const match = PAIRING_RE.exec(text.trim());
  if (!match) return null;
  const [, host, tokenText] = match;
  if (host.split(".").some((octet) => Number(octet) > 255 || (octet.length > 1 && octet.startsWith("0")))) return null;
  if (!/^(10\.|172\.(1[6-9]|2\d|3[01])\.|192\.168\.)/.test(host)) return null;
  const port = 8765;
  const token = tokenText.toLowerCase();
  const baseUrl = `http://${host}:${port}`;
  return { lan: true, host, port, token, baseUrl, originPattern: `http://${host}/*` };
}

export function formatPairing(pairing) {
  if (pairing.version === 2) return { version: 2, id: pairing.id, token: pairing.token, key: pairing.key };
  if (pairing.relay) return `relay#${pairing.token}`;
  return `lan2@${pairing.host}:${pairing.port}#${pairing.token}`;
}
