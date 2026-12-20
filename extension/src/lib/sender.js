// An unpacked options page can read new files while the registered worker still runs old code.
export const SENDER_CHECK = "phonethis:sender";
export const SENDER_VERSION = 2;

export async function senderReady() {
  try {
    const response = await chrome.runtime.sendMessage({ type: SENDER_CHECK });
    return response?.version === SENDER_VERSION;
  } catch {
    return false;
  }
}
