export const ERROR_TEXT = Object.freeze({
  unreachable: "Phone not reachable. Check you're on the same Wi-Fi and 'Ready to receive' is on.",
  unauthorized: "Wrong pairing code. Copy a fresh one from the phone app.",
  invalid_request: "That link doesn't look like something the phone can download.",
  queue_full: "Phone queue is full. Try again when a download finishes.",
  server_error: "Phone couldn't accept the request. Open the app to check it.",
  unpaired: "Open PhoneThis and scan the QR code with your phone.",
  revoked: "This computer was unpaired. Open PhoneThis to pair again.",
  rate_limited: "Too many requests. Wait a minute and try again.",
});

function failureMessage(error, relay) {
  if (relay) {
    if (error === "unreachable") return "Relay unreachable. Check your internet connection.";
    if (error === "unauthorized") return "Incorrect relay code. Check your private pairing code.";
    if (error === "queue_full") return "Relay queue full. Turn on the phone receiver to collect jobs.";
    if (error === "server_error") return "Relay unavailable. Try again later.";
  }
  return ERROR_TEXT[error] ?? ERROR_TEXT.server_error;
}

export function resultMessage(result, label, relay = false) {
  if (result.ok && relay) return `Queued for phone: ${label}`;
  if (result.ok) return `Sent to phone: ${label}`;
  return failureMessage(result.error, relay);
}

export function pingMessage(result, relay = false) {
  if (result.ok && relay) return "Relay connected. Your phone collects queued links when its receiver is on.";
  if (result.ok) return "Connected. Right-click a link on any page → Send to phone.";
  return failureMessage(result.error, relay);
}
