export function targetUrl(info, tab) {
  for (const candidate of [info?.linkUrl, info?.pageUrl, tab?.url]) {
    if (typeof candidate !== "string" || !candidate.trim()) continue;
    try {
      const url = new URL(candidate.trim());
      if (url.protocol === "http:" || url.protocol === "https:") return url.href;
    } catch {
      // Not a valid URL; try the next candidate.
    }
  }
  return null;
}
