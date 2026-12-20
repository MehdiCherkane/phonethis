# Development

PhoneThis has four independently runnable parts. Android downloads and saves the files. The desktop extension sends user-selected links. The optional relay queues encrypted requests. The website provides installation instructions and a local demo.

| Directory | Start here |
| --- | --- |
| [android](../android/) | Kotlin and Compose. [ReceiverService](../android/app/src/main/java/dev/phonethis/service/ReceiverService.kt) manages receipt. [DownloadCoordinator](../android/app/src/main/java/dev/phonethis/jobs/DownloadCoordinator.kt) manages jobs. |
| [extension](../extension/) | Manifest V3. [background.js](../extension/src/background.js) handles the context menu. [options.js](../extension/src/options.js) handles pairing. |
| [relay](../relay/) | [API handler](../relay/api/%5Baction%5D.js), [pairing and queue logic](../relay/secure.js), and [private storage](../relay/storage.js). |
| [website](../website/) | Static HTML, CSS, JavaScript and locally hosted assets. |

## Local setup

Use JDK 21, Android SDK platform 36 and build-tools 36.0.0. Set `ANDROID_HOME` or configure `sdk.dir` in the untracked `android/local.properties`. Use Node.js 22 or newer for the JavaScript tests. You can develop entirely over [local Wi-Fi](guide.md#local-wi-fi) without any cloud credentials.

Run these commands from the repository root.

```sh
(cd android && ./gradlew :app:testDebugUnitTest :app:assembleDebug)
(cd extension && node --test)
(cd relay && npm ci && npm test)
```

On Windows use `gradlew.bat`. For device testing, use a dedicated Android 10+ ARM64 device or x86_64 emulator. With one test device connected, run `adb install -r android/app/build/outputs/apk/debug/app-debug.apk`. The debug and release builds share the same app ID and use different signing keys. Use a separate emulator to protect an existing install.

In Chrome or Brave, open the extensions page, enable **Developer mode**, and choose **Load unpacked**. Select the repository’s `extension/` directory directly. After changing a service worker or manifest, reload the extension. Run Android's storage tests on the test device with `cd android && ./gradlew :app:connectedDebugAndroidTest`.

## How a request travels

1. The context menu selects a URL, format, quality and playlist flag. The browser checks the destination and encrypts the job using the saved pairing.
2. Local mode asks the phone for a single-use challenge. Relay mode sends an encrypted job to the phone’s queue. See the [wire protocol](protocol.md) for message formats, authentication and limits.
3. Android checks the initial destination and queues accepted jobs. A successful send means the request was accepted. Playback becomes available after download and processing.
4. While receiving, Android warms up Python and yt-dlp. The downloader uses fresh per-job options, handles playlists in sequence and uses FFmpeg for media processing. Android saves completed media through MediaStore.

The downloader and FFmpeg perform additional lookups and redirects. Initial URL checks cannot guarantee the safety of external content. Test only with trusted, permitted media.

## Run your own relay

1. Deploy only `relay/` as a separate Vercel project. Attach a private Vercel Blob store and configure `BLOB_READ_WRITE_TOKEN` using the store integration.
2. In the project environment, set `PAIRING_SECRET` to 32 random bytes encoded as 64 hexadecimal characters. Keep it persistent and private. Changing it invalidates issued credentials. The optional `RELAY_TOKEN_SHA256` is for legacy personal relay codes.
3. Replace the hosted origin in [RelayApi.kt](../android/app/src/main/java/dev/phonethis/net/RelayApi.kt), [secure.js](../extension/src/lib/secure.js) and both the host permissions and connection policy in [manifest.json](../extension/manifest.json). Update test expectations for the new domain.
4. Rebuild Android, reload the extension and pair with a fresh QR code. Verify an authorized sample download, then revoke the computer and confirm the extension has to pair again.

Never embed the server environment variables in either client. Review hosting limits before opening a relay to other users.

## Preview the website

```sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory website
```

Visit [the local site](http://127.0.0.1:8080/). The three-click demonstration works without downloaded binaries. A fresh checkout does not contain release files. For package generation and the production site, see [Publishing](publishing.md).
