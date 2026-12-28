import { bindings, defineConfig, exports } from "cf/config";
import * as entrypoint from "./worker.js" with { type: "cf-worker" };

export default defineConfig({
  worker: {
    name: "phonethis-relay",
    entrypoint,
    compatibilityDate: "2026-12-28",
    compatibilityFlags: ["nodejs_compat"],
    workersDev: true,
    previewUrls: false,
    observability: {
      enabled: true,
      headSamplingRate: 0.01,
      redactQueryString: true,
      logs: { enabled: true, invocationLogs: false },
      traces: { enabled: true },
    },
    env: {
      PAIRING_SECRET: bindings.secret(),
      RELAY_TOKEN_SHA256: bindings.secret(),
      SETUP: bindings.rateLimit({ namespace: "1001", simple: { limit: 12, period: 60 } }),
      REQUESTS: bindings.rateLimit({ namespace: "1002", simple: { limit: 180, period: 60 } }),
    },
    exports: {
      Inbox: exports.durableObject({ storage: "sqlite" }),
    },
  },
});
