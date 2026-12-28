# Contributing to PhoneThis

You can help by reproducing a bug, improving installation instructions, testing a device or submitting a patch. For larger changes, open an issue first so we can discuss the approach.

## Report a bug

Search [existing issues](https://github.com/MehdiCherkane/phonethis/issues) before filing a new one. Include the following details.

- Android version, phone model, browser, app version and extension version
- Whether you used QR pairing or local Wi-Fi
- Steps to reproduce, expected result and actual behavior
- For download issues, the format, quality and last visible stage

Use a public sample you have permission to share. Remove private links, QR codes, pairing codes, device identifiers, cookies and account information from screenshots and logs.

If you discover a security issue, contact the maintainer privately through [their GitHub profile](https://github.com/MehdiCherkane). Keep sensitive details out of public issues and pull requests.

## Submit a change

1. Fork the repository and create a focused branch from the latest `main`.
2. Follow the [development guide](docs/development.md). Use a test device or emulator and a separate browser profile.
3. Keep changes focused. Include a regression test for a bug fix. If the request format changes, update the [protocol](docs/protocol.md) and test both clients.
4. Run the checks below for the parts you changed. Include what you tested and any limitations in your pull request.
5. Open a pull request against `main`. Explain the user-visible change, link any relevant issue and include screenshots for interface changes. GitHub requests review from [the code owner](.github/CODEOWNERS).

## Checks

Run commands from the repository root.

| Area | Check |
| --- | --- |
| Android | `cd android && ./gradlew :app:testDebugUnitTest :app:assembleDebug` |
| Extension | `cd extension && node --test` |
| Worker and WebSockets | `cd relay/cloudflare && npm ci && npm test && npm run build` |
| Shared queue and previous relay | `cd relay && npm ci && npm test` |
| Website | Preview locally and check desktop, mobile, keyboard navigation, the demo and the installation dialog. |
| Documentation | Check relative links and read the rendered Markdown on GitHub. |

For pairing changes, test a new connection, sending a permitted link, reconnecting after a reload and revoking access. For download changes, test MP4, MP3, pause, resume and retry. Never commit signing keys, generated packages, local environment files or real pairing details.

## Licensing

Contributions follow the license of the component they modify. The Android app uses [GPLv3](android/LICENSE). Original code elsewhere uses [MIT](LICENSE). Retain [third-party notices](docs/licenses.md) and include license information with any new dependency or asset.
