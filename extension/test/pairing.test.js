import { test } from "node:test";
import assert from "node:assert/strict";
import { formatPairing, parsePairing } from "../src/lib/pairing.js";

const TOKEN = "0123456789abcdef0123456789abcdef";
const KEY = TOKEN.repeat(2);

test("normalizes encrypted Wi-Fi pairing and limits permission to the phone host", () => {
  assert.deepEqual(parsePairing(`  lan2@192.168.1.42:8765#${KEY.toUpperCase()}  `), {
    lan: true,
    host: "192.168.1.42",
    port: 8765,
    token: KEY,
    baseUrl: "http://192.168.1.42:8765",
    originPattern: "http://192.168.1.42/*",
  });
  for (const host of ["10.0.0.5", "172.16.0.1", "172.31.255.254"]) {
    const code = `lan2@${host}:8765#${KEY}`;
    assert.equal(formatPairing(parsePairing(code)), code);
  }
});

test("rejects retired codes, non-private hosts, malformed keys and arbitrary ports", () => {
  const bad = [
    null, "", "192.168.1.42",
    `192.168.1.42:8765#${TOKEN}`,
    `lan2@192.168.1.42:8765#${TOKEN}`,
    `lan2@192.168.1.42:8765#${KEY}extra`,
    `lan2@192.168.1.42:8765#${"g".repeat(64)}`,
    `lan2@192.168.1.42:8766#${KEY}`,
    ...["192.168.1.256", "192.168.001.042", "127.0.0.1", "172.32.1.1", "172.15.1.1",
      "169.254.1.1", "8.8.8.8", "http://192.168.1.42", "phone.local"].map(host => `lan2@${host}:8765#${KEY}`),
  ];
  for (const value of bad) assert.equal(parsePairing(value), null, `should reject ${String(value)}`);
});

test("relay codes grant access only to the production relay", () => {
  const pairing = parsePairing(` relay#${TOKEN.toUpperCase()}\n`);
  assert.equal(formatPairing(pairing), `relay#${TOKEN}`);
  assert.equal(pairing.originPattern, "https://phonethis-relay.mehdicherkane538.workers.dev/*");
  assert.equal(pairing.baseUrl, "https://phonethis-relay.mehdicherkane538.workers.dev/api");
  assert.equal(parsePairing(`relay#${TOKEN}0`), null);
  assert.equal(parsePairing(`relay.evil.example#${TOKEN}`), null);
});
