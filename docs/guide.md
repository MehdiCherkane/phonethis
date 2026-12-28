# Using PhoneThis

[Install both apps and pair](../README.md#installation) · [Interactive demo](https://phonethis.vercel.app/#demo) · [Privacy](https://phonethis.vercel.app/privacy.html)

## Choose a connection

**QR pairing** works even if the computer and phone are on different networks. Each computer gets its own key. A browser profile pairs with one phone, and a phone can pair with up to 12 computers. The relay holds up to 20 pending requests per phone. They expire after 24 hours.

**Local Wi-Fi** sends encrypted requests straight to your phone on port 8765. Both devices must be able to reach one another on the local network. In either mode the phone needs internet access to fetch online media.

## Local Wi-Fi

1. Connect the computer and phone to the same trusted network. Turn off **Ready to receive** before switching modes. In Android **Settings**, select **Use local Wi-Fi** if you previously used the relay.
2. Turn **Ready to receive** back on. Tap **Copy pairing code**. The current code begins with `lan2@`.
3. Open the PhoneThis extension and expand **Local Wi-Fi or existing relay code**. If you see a paired computer instead, disconnect it before switching. Transfer the code privately, paste it into the field, then click **Save & test**.
4. Allow access to the phone’s address. The extension checks the reply before saving the pairing. If the phone gets a new IP address, repeat steps 2 and 3.

Older local pairing codes need a one-time replacement. For the original personal relay, codes beginning with `relay#` allow the server to read queued links. Prefer QR pairing when using the internet relay.

## Send and manage downloads

Right-click a link or the current page and open **Send to phone**. Choose **Video (Best)**, **Video (1080p)**, **Video (720p)** or **Audio (MP3)**. Resolution options are upper limits. The phone can only download formats the source provides.

For a playlist, choose a **Full playlist** option. Items are processed in order. Tap a finished card to play it, or open `Movies/PhoneThis` or `Music/PhoneThis` in your file manager. Downloaded media stays in shared storage after the app closes.

| Control | Result |
| --- | --- |
| Pause | Holds a queued item or interrupts an active transfer before conversion and saving. |
| Resume | Returns the job to the queue. The source may require restarting from the beginning. |
| Retry | Tries a failed job again. |
| Retry remaining | Continues a playlist without repeating items already saved. |

Keep the receiver on for these controls. Turning it off marks running and queued jobs as failed. The queue lives in memory and partial files live in the app cache. Android can reclaim either.

## Remove access

- In Android **Settings → Paired computers**, tap **Unpair** beside a computer to revoke it and drop its pending relay requests. The extension also offers **Disconnect this computer**.
- For local Wi-Fi, stop the receiver and choose **Settings → Reset Wi-Fi code**. This revokes every computer using the old local code. Pair trusted computers again.
- Keep pairing codes, QR images and private URLs out of public reports. If exposed, revoke the affected pairing.

## Updates

Existing QR pairings continue to work through the Cloudflare migration. Update Android in place to enable WebSocket notifications. The previous extension can keep sending links. Updating the extension lets it contact Cloudflare directly. Keep both apps’ stored data and skip the pairing steps.

Download both files from the [latest release](https://github.com/MehdiCherkane/phonethis/releases/latest). Install the new signed APK over your release build. A debug build may use a different key. Preserve your data before switching installations.

For the extension, extract the new ZIP, replace the files in the same folder, then click **Reload** on the extension management page. Keeping the same location helps preserve the extension identity and pairing.

## Troubleshooting

| Symptom | What to try |
| --- | --- |
| The QR code has expired | Generate a new code in the extension. Scan it within two minutes using PhoneThis Settings. |
| Both devices show the pairing but sending says “Not paired” | Use **Reload PhoneThis** if offered. Otherwise reload the unpacked extension in Chrome or Brave. Check the computer ID again before pairing twice. |
| Reconnecting to relay | Check the phone’s internet connection, bring PhoneThis to the foreground and tap **Retry now**. A queued link can arrive later. |
| The extension cannot reach the phone on Wi-Fi | Check that the receiver is on, refresh the code, and check local browser permissions. Guest networks, VPNs and client isolation can block local traffic. |
| The video takes a while to start | Check **Settings → Last download startup**. Host checks, engine startup and media extraction happen before the first bytes arrive. |
| A job fails | Check storage, connectivity and the error on its card before retrying. Private, paid, DRM-protected, login-only and live content are unsupported. |
| Playback fails | Open the file from shared storage with an app that supports the format. |

Still stuck? [Report a bug](../CONTRIBUTING.md#report-a-bug) with the versions and a reproducible example.
