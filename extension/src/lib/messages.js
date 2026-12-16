export const ERROR_TEXT = Object.freeze({
  unreachable: "Phone not reachable. Check you're on the same Wi-Fi and 'Ready to receive' is on.",
  unauthorized: "Wrong pairing code. Copy a fresh one from the phone app.",
  invalid_request: "That link doesn't look like something the phone can download.",
  queue_full: "Phone queue is full. Try again when a download finishes.",
  server_error: "Phone couldn't accept the request. Open the app to check it.",
  unpaired: "Not paired yet. Click the PhoneThis icon and paste the code from your phone.",
});

export function resultMessage(result, label) {
  if (result.ok) return `Sent to phone: ${label}`;
  return ERROR_TEXT[result.error] ?? ERROR_TEXT.server_error;
}

export function pingMessage(result) {
  if (result.ok) return "Connected. Right-click a link on any page → Send to phone.";
  return ERROR_TEXT[result.error] ?? ERROR_TEXT.server_error;
}
