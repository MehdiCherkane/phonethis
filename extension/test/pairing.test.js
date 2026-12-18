import { test } from "node:test";
import assert from "node:assert/strict";
import { formatPairing, parsePairing } from "../src/lib/pairing.js";

const TOKEN = "0123456789abcdef0123456789abcdef";

test("parses and normalizes a valid pairing code", () => {
  assert.deepEqual(parsePairing(`  192.168.1.42:8765#${TOKEN.toUpperCase()}  `), {
    host: "192.168.1.42",
    port: 8765,
    token: TOKEN,
    baseUrl: "http://192.168.1.42:8765",
    originPattern: "http://192.168.1.42:8765/*",
  });
});

test("formats a normalized pairing code", () => {
  assert.equal(formatPairing(parsePairing(`10.0.0.5:8765#${TOKEN}`)), `10.0.0.5:8765#${TOKEN}`);
});

test("rejects malformed codes", () => {
  const bad = [
    null,
    "",
    "192.168.1.42",
    `192.168.1.42:8765#${TOKEN.slice(1)}`,
    `192.168.1.42:8765#${TOKEN}extra`,
    `256.1.1.1:8765#${TOKEN}`,
    `192.168.001.042:8765#${TOKEN}`,
    `01.2.3.4:8765#${TOKEN}`,
    `192.168.1.42:0#${TOKEN}`,
    `192.168.1.42:70000#${TOKEN}`,
    `192.168.1.42:8765#${"g".repeat(32)}`,
    `http://192.168.1.42:8765#${TOKEN}`,
    `phone.local:8765#${TOKEN}`,
  ];
  for (const value of bad) assert.equal(parsePairing(value), null, `should reject ${String(value)}`);
});
