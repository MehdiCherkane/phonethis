# Development

PhoneThis has four independently runnable parts. Android downloads and saves the files. The desktop extension sends user-selected links. The optional relay queues encrypted requests. The website provides installation instructions and a local demo.

| Directory | Start here |
| --- | --- |
| [android](../android/) | Kotlin and Compose. [ReceiverService](../android/app/src/main/java/dev/phonethis/service/ReceiverService.kt) manages receipt. [DownloadCoordinator](../android/app/src/main/java/dev/phonethis/jobs/DownloadCoordinator.kt) manages jobs. |
| [extension](../extension/) | Manifest V3. [background.js](../extension/src/background.js) handles the context menu. [options.js](../extension/src/options.js) handles pairing. |
| [relay](../relay/) | [Cloudflare Worker and Durable Objects](../relay/cloudflare/worker.js), [queue operations](../relay/queue.js) and the [Vercel bridge for older clients](../relay/bridge/vercel.json). |
| [website](../website/) | Static HTML, CSS, JavaScript and locally hosted assets. |

## Local setup

Use JDK 21, Android SDK platform 36 and build-tools 36.0.0. Set `ANDROID_HOME` or configure `sdk.dir` in the untracked `android/local.properties`. Use Node.js 24 for the JavaScript tests. You can develop entirely over [local Wi-Fi](guide.md#local-wi-fi) without any cloud credentials.

Run these commands from the repository root.

```sh
(cd android && ./gradlew :app:testDebugUnitTest :app:assembleDebug)
(cd extension && node --test)
(cd relay && npm ci && npm test)
(cd relay/cloudflare && npm ci && npm test && npm run build)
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

1. Work in `relay/cloudflare/`. The integration tests start a local Worker with temporary credentials and isolated storage. For interactive testing, set the two secret bindings in a private local `.dev.vars` file and run `npm run dev`. The server listens on `127.0.0.1:8792`.
2. Choose a Worker name in [cloudflare.config.ts](../relay/cloudflare/cloudflare.config.ts). Use a persistent random 32-byte `PAIRING_SECRET` encoded as 64 lowercase hex characters. For `RELAY_TOKEN_SHA256`, use the SHA-256 hex digest of the personal code’s lowercase token without its prefix or whitespace. If you only need QR pairing, set this binding to an independent random 64-character hex string. Keep both secrets out of the repository and clients.
3. Sign in with `npx cf auth login` and run `npx cf deploy` in the Worker directory. Supply the secret bindings securely when setting up the Worker. Preserve both the signing secret and the SQLite-backed `Inbox` namespace across updates. Check [Workers limits](https://developers.cloudflare.com/workers/platform/limits/) and [Durable Objects quotas](https://developers.cloudflare.com/durable-objects/platform/pricing/). On the Free plan a quota can interrupt delivery until it resets.
4. For a separate deployment, set `RELAY_HOST` in [RelayApi.kt](../android/app/src/main/java/dev/phonethis/net/RelayApi.kt), the origin in [secure.js](../extension/src/lib/secure.js) and the host permission and connection policy in [manifest.json](../extension/manifest.json). Update test expectations for the new domain. Rebuild both clients and pair them with your new relay.

The hosted relay already migrated its pairings. Keep the `phonethis-relay` Vercel project pointed at [relay/bridge](../relay/bridge/) while older clients are in use. Deploying the original Blob implementation from the parent directory would send clients to a stale queue. A Worker rollback must preserve the current Durable Object data.

## Preview the website

```sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory website
```

Visit [the local site](http://127.0.0.1:8080/). The three-click demonstration works without downloaded binaries. A fresh checkout does not contain release files. For package generation and the production site, see [Publishing](publishing.md).
