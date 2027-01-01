<p align="center">
  <a href="https://phonethis.vercel.app/"><img src="website/assets/phone.png" width="100" height="100" alt="PhoneThis logo"></a>
</p>

<h1 align="center"><a href="https://phonethis.vercel.app/">PhoneThis</a></h1>

<p align="center">
  <strong>Just 3 clicks. Watch offline.</strong><br>
  Right-click a link in Chrome or Brave, choose <strong>Send to phone</strong>, then pick video or MP3.<br>
  Your Android phone downloads the media directly. No account required.
</p>

<p align="center">
  <strong><a href="https://github.com/MehdiCherkane/phonethis/releases/latest/download/PhoneThis.apk">Download APK</a></strong> ·
  <strong><a href="https://github.com/MehdiCherkane/phonethis/releases/latest/download/PhoneThis-extension.zip">Get extension</a></strong> ·
  <a href="https://phonethis.vercel.app/">Website</a> ·
  <a href="https://phonethis.vercel.app/#demo">Try the demo</a> ·
  <a href="#installation">Installation</a> ·
  <a href="https://github.com/MehdiCherkane/phonethis/releases">Releases</a>
</p>

<p align="center">
  <a href="https://github.com/MehdiCherkane/phonethis/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/MehdiCherkane/phonethis?label=release&amp;color=ff702e"></a>
  <img alt="Android 10 or newer" src="https://img.shields.io/badge/Android-10%2B-3ddc84">
  <img alt="Desktop Chrome and Brave" src="https://img.shields.io/badge/desktop-Chrome%20%7C%20Brave-4285f4">
  <a href="#license"><img alt="MIT and GPLv3" src="https://img.shields.io/badge/license-MIT%20%2B%20GPLv3-8657bd"></a>
  <a href="https://github.com/MehdiCherkane/phonethis/releases"><img alt="GitHub release downloads" src="https://img.shields.io/github/downloads/MehdiCherkane/phonethis/total?color=278956"></a>
</p>

<a href="https://phonethis.vercel.app/#demo"><img src="docs/images/phonethis.jpg" width="100%" alt="PhoneThis demo showing the Send to phone menu on a computer and a video downloading on Android"></a>

## Installation

Install the Android app to download on your phone. The browser extension is optional and lets you send links from a computer. You can [verify the files with SHA-256](https://github.com/MehdiCherkane/phonethis/releases/latest/download/SHA256SUMS.txt).

**Updating from v0.3.0 or earlier?** Install the APK over the existing release. Replace the extension files in their current folder and click **Reload** on the extensions page. Your pairing stays in place. Starting with v0.3.1, Android can download updates on Wi-Fi and install them with your permission. The extension alerts you when a new ZIP is available. [Read the update guide](docs/guide.md#updates).

### 1. Install the Android app

1. On a phone running **Android 10 or newer** (64-bit ARM or x86), download [PhoneThis.apk](https://github.com/MehdiCherkane/phonethis/releases/latest/download/PhoneThis.apk).
2. Open the APK from Downloads. If Android asks, allow installation from this source only if you trust it. Tap **Install**. You can turn the permission off again afterward.
3. In YouTube, tap **Share → PhoneThis**, then choose **Download MP4** or **Download MP3**. You can also paste a link in PhoneThis under **Videos** or **Audio**. You can leave the receiver off. [See download options](docs/guide.md#download-on-your-phone).

### 2. Install the desktop extension (optional)

1. Download [PhoneThis-extension.zip](https://github.com/MehdiCherkane/phonethis/releases/latest/download/PhoneThis-extension.zip) on your computer. Extract it into a folder you’ll keep.
2. Enter `chrome://extensions` in Chrome or `brave://extensions` in Brave.
3. Turn on **Developer mode**, click **Load unpacked**, and select the extracted folder containing `manifest.json`.
4. Open **PhoneThis** from the extensions menu to see a QR code. Keep it private.

### 3. Pair your computer (optional)

In the Android app, tap **Settings → Scan QR code**. Allow camera access and scan the code on your computer within two minutes. Turn on **Ready to receive**.

Now right-click a video link, choose **Send to phone**, and pick **Video (Best)** or **Audio (MP3)**. Tap the finished download on your phone to play it. Only download media you have permission to save.

QR pairing works across networks. Prefer to stay on your home network? Follow the [local Wi-Fi instructions](docs/guide.md#local-wi-fi).

## Screenshots

<p align="center">
  <img src="docs/images/videos.png" width="30%" alt="Videos with progress, Pause and Resume controls">
  &nbsp;
  <img src="docs/images/audio.png" width="30%" alt="Audio downloads in the Music folder">
  &nbsp;
  <img src="docs/images/settings.png" width="30%" alt="Android settings with Scan QR code and save locations">
</p>

<details>
  <summary>View the paired desktop extension</summary>
  <p align="center"><img src="docs/images/extension.png" width="640" alt="PhoneThis extension showing a paired computer and how to disconnect it"></p>
</details>

The screenshots use sample downloads and a demo computer. The top image shows the [interactive browser demo](https://phonethis.vercel.app/#demo).

## How it works

- **Pick a format.** Save MP4 at the best available quality or cap it at 1080p or 720p. Choose MP3 for audio. The same choices work for supported playlists.
- **Control downloads.** Pause, resume, or retry on Android. For playlists, **Retry remaining** skips items already saved.
- **Keep the files.** Videos go to `Movies/PhoneThis` and audio to `Music/PhoneThis`.
- **Choose a connection.** With QR pairing, the computer encrypts the request before it reaches the relay. Local Wi-Fi sends it directly to your phone. The phone fetches the media from the source, which can use mobile data.

## Documentation

| I want to… | Read |
| --- | --- |
| Manage devices, update, or fix a download | [User guide](docs/guide.md) |
| Understand what data leaves my devices | [Privacy](https://phonethis.vercel.app/privacy.html) · [Protocol](docs/protocol.md) |
| Build, test, or host my own relay | [Development guide](docs/development.md) |
| Report a bug or open a pull request | [Contributing](CONTRIBUTING.md) |
| Package a release or deploy the website | [Publishing](docs/publishing.md) |

## License

The extension, relay, website and project tooling use the [MIT License](LICENSE). The Android app uses [GPLv3](android/LICENSE). Bundled dependencies, fonts and icons retain their respective terms. See [third-party notices](docs/licenses.md).
