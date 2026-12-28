# PhoneThis for Android

Copyright © 2026 PhoneThis contributors

PhoneThis for Android is free software. You may redistribute and modify it under the terms of the GNU General Public License version 3 as published by the Free Software Foundation. It is provided without warranty, including any implied warranty of merchantability or fitness for a particular purpose. See [LICENSE](LICENSE) for the complete terms.

This grant applies to the original PhoneThis Android app code. Third-party components remain under their own terms. It does not set terms for the browser extension, website or relay.

## Building version 0.3.0

Use JDK 21, Android SDK platform 36 and Android build-tools 36. Set `ANDROID_HOME` to the SDK directory. In this directory run

```sh
./gradlew :app:testReleaseUnitTest :app:assembleRelease
```

The unsigned APK is written to `app/build/outputs/apk/release/`. Sign with your own Android signing key to install locally, or use `./gradlew :app:assembleDebug` for development. A different signing key cannot replace an installed release in place.

The [Android source](app/src/main/) and build scripts are in this directory. Dependencies and versions are declared in [the version catalog](gradle/libs.versions.toml) and [the app build](app/build.gradle.kts). Gradle resolves dependencies from Google and Maven Central.

## Third-party software

The [release downloads](https://github.com/MehdiCherkane/phonethis/releases/tag/v0.3.0) include a companion archive containing downloader source, native build materials and the OkHttp and Okio sources. The app uses the published library artifacts without patching them.

- [youtubedl-android](https://github.com/yausername/youtubedl-android/tree/0.18.1) library, common and FFmpeg modules 0.18.1, [GPLv3](LICENSE). See the upstream [FFmpeg](https://github.com/yausername/youtubedl-android/blob/0.18.1/BUILD_FFMPEG.md) and [Python](https://github.com/yausername/youtubedl-android/blob/0.18.1/BUILD_PYTHON.md) build instructions.
- [FFmpeg 7.1.1](https://ffmpeg.org/releases/ffmpeg-7.1.1.tar.xz) and [Termux native package recipes](https://github.com/termux/termux-packages/tree/de5f604e60ba4a9d0d989c8d56e0c307fe6e3a0c/packages/ffmpeg) for this version. FFmpeg in this build is GPL-enabled. The Termux tree contains patches, source URLs and versions for native dependencies. The upstream binary release does not specify the exact Termux tree commit.
- [yt-dlp 2025.11.12](https://github.com/yt-dlp/yt-dlp/tree/335653be82d5ef999cfc2879d005397402eebec1), [Unlicense](licenses/Unlicense.txt). The app can update this engine after installation.
- [Python 3.12.11](https://github.com/python/cpython/tree/v3.12.11), [Python license](licenses/PSF-2.0.txt), and [QuickJS](https://bellard.org/quickjs/), [MIT terms](licenses/QuickJS.txt).
- [NanoHTTPD 2.3.1](https://github.com/NanoHttpd/nanohttpd/tree/nanohttpd-project-2.3.1), [BSD terms](licenses/NanoHTTPD.txt).
- [OkHttp 5.3.2](https://github.com/square/okhttp) and [Okio 3.16.4](https://github.com/square/okio), [Apache License 2.0](licenses/Apache-2.0.txt).
- [AndroidX](https://android.googlesource.com/platform/frameworks/support/), [Kotlin](https://github.com/JetBrains/kotlin), [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines), [ZXing](https://github.com/zxing/zxing) and [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded) use [Apache License 2.0](licenses/Apache-2.0.txt).

