import { BlobPreconditionFailedError, get, put } from "@vercel/blob";
import { getCache } from "@vercel/functions";
import { randomUUID } from "node:crypto";

export async function readBlob(path, fetchBlob = get) {
  // Compressed JSON can carry a weak ETag, which never matches a conditional
  // write. Read the original bytes so ifMatch protects the exact version read.
  const result = await fetchBlob(path, {
    access: "private",
    useCache: false,
    headers: { "accept-encoding": "identity" },
  });
  if (!result) return null;
  const etag = result.blob.etag;
  if (!etag || etag.startsWith("W/")) {
    await result.stream.cancel();
    throw new Error("Missing strong Blob ETag");
  }
  return { data: await new Response(result.stream).json(), etag };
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
    const existing = await readBlob(path);
    if (!existing) throw error;
    return existing.data.phone === phone;
  }
}

async function transact(phone, change) {
  const path = "phones/" + phone + ".json";
  for (let attempt = 0; attempt < 6; attempt++) {
    const file = await readBlob(path);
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
    return (await readBlob("claims/" + id + ".json"))?.data.phone;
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
