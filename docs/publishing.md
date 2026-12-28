# Publishing PhoneThis

## Local website and packages

The static site lives in `website/`. Only serve that directory. The project root contains private credentials. For a local preview, run the following from the project root and open [the preview](http://127.0.0.1:8080/).

```sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory website
```

The APK, extension ZIP and SHA-256 checksums under `website/downloads/` are generated locally and ignored by Git. A fresh checkout or Git-only deployment does not include them. Use JDK 21, Android build-tools 36.0.0 and Python 3.11 or later. Back up the private `.signing/` directory securely outside the project. Its keystore and password together allow anyone to sign updates. Never publish either file or put them in the website.

For an update, increment Android's version code and version name, update the extension manifest version if changed, and review the privacy page. From the project root run

```sh
(cd android && ./gradlew :app:assembleRelease)
python3 scripts/package-site.py
```

The packager signs and verifies the release APK, packages the extension with its manifest at the archive root, writes the checksums, and refreshes the version and size on the homepage. Reuse the original signing key for all updates. Only an independent first release with a new app identity should initialize a new key using `--init-key`. See [Android app signing](https://developer.android.com/studio/publish/app-signing).

## Public website and GitHub Releases

[PhoneThis](https://phonethis.vercel.app/) runs in the Vercel project `phonethis`. The site uses a manual static deployment. Local edits and changes to GitHub's default branch do not update it automatically. The [Cloudflare relay](development.md#run-your-own-relay) deploys independently. The separate Vercel project `phonethis-relay` serves only the compatibility bridge.

[Release v0.3.0](https://github.com/MehdiCherkane/phonethis/releases/tag/v0.3.0) uses the [v0.3.0 source tag](https://github.com/MehdiCherkane/phonethis/tree/v0.3.0) for the Android app and extension. Android's license and dependency references are in [android/NOTICE.md](../android/NOTICE.md).

For a new release, publish reviewed source under the matching version tag and attach `PhoneThis.apk`, `PhoneThis-extension.zip`, `release.json`, `PhoneThis-dependency-sources.zip` and `SHA256SUMS.txt` to the release. Recheck dependency sources against the build. Verify the public release before updating the site. Set `VERCEL_SCOPE` to the Vercel team slug that owns the website. From the project root run

```sh
site_dir="$(mktemp -d)"
python3 scripts/build-public-site.py "$site_dir" &&
  (cd "$site_dir" && vercel link --yes --project phonethis --scope "$VERCEL_SCOPE" && vercel deploy --prod --yes --scope "$VERCEL_SCOPE")
```

The script copies only the static site files and points downloads at the version from `release.json`. It also adds a link to the matching Android source. Keep the generated directory private since the Vercel CLI can create a local environment file there. Do not deploy the workspace root.

## Release checklist

- Test on a clean Android 10+ device and a clean browser profile, including QR pairing, sending a permitted sample link, disconnecting and updating. A release signed with a different key cannot update a debug installation in place. Keep existing test installs intact until any needed data is backed up.
- Keep license texts, notices and corresponding source for the exact APK up to date, including covered dependencies and build scripts. See [GPLv3 sections 5 and 6](https://opensource.org/license/gpl-3.0) and the [FFmpeg dependency](https://central.sonatype.com/artifact/io.github.junkfood02.youtubedl-android/ffmpeg).
- Review the privacy page for the final host, relay and release. Add a public support contact and review relay quotas before inviting users.
- Use a signed-out browser to check the site, demo, privacy page, GitHub release links and both downloads. Verify the downloaded files against the locally built packages and verify the APK signature.
- For manual installation, the website explains how to extract the ZIP and load it in Chrome or Brave. For an update, replace the files in the same folder, then reload the extension from the browser's extensions page.

## Chrome Web Store and Brave

Google [explicitly identifies facilitating YouTube video downloads as a violation](https://developer.chrome.com/docs/webstore/troubleshooting). The current extension sends links to a downloader that supports YouTube. Do not submit this version. A store edition would need genuinely compliant functionality, such as limiting downloads to permitted sources and enforcing that restriction throughout the flow. A disclaimer or listing change alone does not resolve this.

If a compliant edition is ready, follow these steps.

1. Enable two-step verification, [register a developer account](https://developer.chrome.com/docs/webstore/register) and pay Google's one-time fee.
2. In the [Developer Dashboard](https://chrome.google.com/webstore/devconsole) select **New item** and upload the tested ZIP for that edition.
3. Provide the [listing and screenshots](https://developer.chrome.com/docs/webstore/best-listing), support contact, hosted privacy policy, single purpose and justification for each permission. Describe how link data, device information, QR pairing and relay storage work.
4. Select distribution regions. Give reviewers a working Android build and reproducible pairing and testing instructions with authorized sample media. [Submit for review](https://developer.chrome.com/docs/webstore/publish/).
5. Once approved, link to the store listing from the website. [Brave can install extensions from the same listing](https://support.brave.app/hc/en-us/articles/360017909112-How-can-I-add-extensions-to-Brave).
