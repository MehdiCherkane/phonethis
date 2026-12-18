const PAIRING_RE = /^(\d{1,3}(?:\.\d{1,3}){3}):(\d{1,5})#([0-9a-fA-F]{32})$/;

export function parsePairing(text) {
  if (typeof text !== "string") return null;
  const match = PAIRING_RE.exec(text.trim());
  if (!match) return null;
  const [, host, portText, tokenText] = match;
  if (host.split(".").some((octet) => Number(octet) > 255 || (octet.length > 1 && octet.startsWith("0")))) return null;
  const port = Number(portText);
  if (port < 1 || port > 65535) return null;
  const token = tokenText.toLowerCase();
  const baseUrl = `http://${host}:${port}`;
  return { host, port, token, baseUrl, originPattern: `${baseUrl}/*` };
}

export function formatPairing(pairing) {
  return `${pairing.host}:${pairing.port}#${pairing.token}`;
}
