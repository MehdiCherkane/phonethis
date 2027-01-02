# Using PhoneThis

[Install PhoneThis](../README.md#installation) · [Interactive demo](https://phonethis.vercel.app/#demo) · [Privacy](https://phonethis.vercel.app/privacy.html)

## Download on your phone

For shared and pasted links, **Best** selects the highest available quality. You can also choose **4K (2160p)**, **2K (1440p)**, **1080p**, **720p**, **480p**, **360p**, **240p** or **144p**. PhoneThis uses the highest available resolution up to your choice, measured on the shorter side for vertical videos. The source determines which resolutions are available. MP3 downloads ignore the video setting.

### Share from YouTube

1. On a video in YouTube, tap **Share** and choose **PhoneThis**. If you don't see it, tap **More** to open Android’s full list of apps.
2. Choose a video quality and tap **Download MP4**. For audio only, tap **Download MP3** directly. Tap **Cancel** to leave the queue unchanged.
3. Follow progress under **Videos** or **Audio** in PhoneThis.

Other apps can share a single public link as text too. To download a full playlist, use the link field instead.

### Paste a link

1. Copy a public video or audio link. In PhoneThis, open **Videos** for MP4 or **Audio** for MP3.
2. Tap **Paste** or enter the link in the field. For video, choose a quality. Leave **Full playlist** off to download a single item.
3. Tap **Download MP4** or **Download MP3**. Follow progress on the same tab and tap the finished card to play it.

Phone downloads work with **Ready to receive** off. They use your phone’s internet connection and can use mobile data. The link goes straight to the downloader on your phone. No computer, relay or pairing is needed. Only download media you have permission to save.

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

Right-click a link or the current page and open **Send to phone**. For one item, choose **Audio (MP3)** or a video quality directly. For the entire playlist, open **Full playlist** and choose from the same options.

Both menus offer **Best**, **4K (2160p)**, **2K (1440p)**, **1080p**, **720p**, **480p**, **360p**, **240p** and **144p**. Use Android v0.3.4 or later for the expanded choices. Each video downloads at up to the selected resolution, depending on the source.

Playlist items are processed in order. Tap a finished card to play it, or open `Movies/PhoneThis` or `Music/PhoneThis` in your file manager. Downloaded media stays in shared storage after the app closes.

| Control | Result |
| --- | --- |
| Pause | Holds a queued item or interrupts an active transfer before conversion and saving. |
| Resume | Returns the job to the queue. The source may require restarting from the beginning. |
| Retry | Tries a failed job again. |
| Retry remaining | Continues a playlist without repeating items already saved. |

Links added on your phone keep downloading when the receiver is off. You can pause, resume and retry them at any time. For links sent from a computer, keep the receiver on. Turning it off marks running and queued computer downloads as failed. The queue lives in memory and partial files live in the app cache. Android can reclaim either.

## Remove access

- In Android **Settings → Paired computers**, tap **Unpair** beside a computer to revoke it and drop its pending relay requests. The extension also offers **Disconnect this computer**.
- For local Wi-Fi, stop the receiver and choose **Settings → Reset Wi-Fi code**. This revokes every computer using the old local code. Pair trusted computers again.
- Keep pairing codes, QR images and private URLs out of public reports. If exposed, revoke the affected pairing.

## Updates

### First upgrade from v0.3.0 or earlier

Get both files from the [latest stable release](https://github.com/MehdiCherkane/phonethis/releases/latest). Install the signed APK over your current release and open PhoneThis once. Extract the extension ZIP into the **same folder** as before, replacing the old files. Go to `brave://extensions` or `chrome://extensions`, keep **Developer mode** on and click **Reload** on PhoneThis. Keep both installed to preserve your pairing. Debug APKs and releases signed with other keys cannot update each other.

### Android from v0.3.1

Open **Settings → App updates**. The app checks GitHub roughly daily, even with the receiver off. Android may delay checks to save battery or wait for connectivity. You can **Check for updates** at any time.

- **Download automatically** uses unmetered Wi-Fi by default. Turn it off to choose when to download. **Download now** can use mobile data.
- **Update now** installs the verified APK. Finish queued and paused downloads and turn off **Ready to receive** first. Android may ask you to allow installs from PhoneThis and confirm the update. You can revoke install access in Android settings.
- **Install automatically** is optional on Android 12 and newer. It requires automatic downloads and permission to install updates. PhoneThis waits until it is in the background with the receiver off. If Android requires confirmation, return to **App updates** to continue. Canceling an installation leaves the current app installed.
- Turn **Ready to receive** back on after updating. The app keeps saved files and pairing data. The in-memory queue resets.

### Brave and Chrome from v0.3.1

The extension checks GitHub daily and displays **NEW** on its icon when an update is available. Click the notification or open PhoneThis settings. **Check for updates** runs the check immediately. Keep **Developer mode** on. Download the ZIP, replace the files in the same folder, then click **Reload after replacing files**. If the settings page closed, use the reload arrow on the browser's extensions page. Unpacked extensions cannot replace their own files.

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
