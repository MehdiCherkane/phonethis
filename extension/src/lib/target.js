export function isDownloadUrl(value) {
  if (typeof value !== "string" || value.length > 2048 || !/^https?:\/\//.test(value)) return false;
  try {
    const url = new URL(value);
    const host = url.hostname.replace(/\.$/, "");
    return !url.username && !url.password && host.includes(".") &&
      !/^\d+(\.\d+)*$/.test(host) && !host.includes(":") &&
      !/(^|\.)(localhost|local|lan|internal|home\.arpa)$/.test(host);
  } catch {
    return false;
  }
}

export function targetUrl(info, tab) {
  for (const candidate of [info?.linkUrl, info?.pageUrl, tab?.url]) {
    if (typeof candidate !== "string" || !candidate.trim()) continue;
    try {
      const url = new URL(candidate.trim());
      if (url.protocol === "http:" || url.protocol === "https:") {
        return isDownloadUrl(url.href) ? url.href : null;
      }
    } catch {
      if (/^https?:/i.test(candidate.trim())) return null;
    }
  }
  return null;
}
