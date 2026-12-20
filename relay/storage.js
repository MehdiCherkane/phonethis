import { BlobPreconditionFailedError, get, put } from "@vercel/blob";
import { getCache } from "@vercel/functions";
import { randomUUID } from "node:crypto";

async function read(path) {
  const result = await get(path, { access: "private", useCache: false });
  if (!result) return null;
  return { data: await new Response(result.stream).json(), etag: result.blob.etag };
}

async function write(path, value, options) {
  await put(path, JSON.stringify(value), {
    access: "private",
    contentType: "application/json",
    addRandomSuffix: false,
    ...options,
  });
}

// A single create-only object decides which phone wins a simultaneous scan.
async function reserve(id, phone) {
  const path = "claims/" + id + ".json";
  try {
    await write(path, { phone }, { allowOverwrite: false, ttlDays: 1 });
    return true;
  } catch (error) {
    const existing = await read(path);
    if (!existing) throw error;
    return existing.data.phone === phone;
  }
}

async function transact(phone, change) {
  const path = "phones/" + phone + ".json";
  for (let attempt = 0; attempt < 6; attempt++) {
    const file = await read(path);
    const state = file?.data ?? { devices: [], jobs: [], removed: [], recent: [], sends: [] };
    const { result, changed } = change(state);
    if (!changed) return result;
    try {
      await write(path, state, { allowOverwrite: !!file, ifMatch: file?.etag });
      return result;
    } catch (error) {
      if (file && !(error instanceof BlobPreconditionFailedError)) throw error;
    }
  }
  throw new Error("Concurrent writes");
}

export const storage = {
  reserve,
  transact,
  async claimedPhone(id) {
    return (await read("claims/" + id + ".json"))?.data.phone;
  },
  async cached(key) {
    return getCache().get(key).catch(() => null);
  },
  async cache(key, value, ttl) {
    await getCache().set(key, value, { ttl }).catch(() => {});
  },
  async wake(phone) {
    // A concurrent empty poll can only write a hint for its own generation.
    await this.cache("wake:" + phone, randomUUID(), 1800);
  },
};
