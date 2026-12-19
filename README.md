**English** · [Русский](README.ru.md)

# TG WS Ram for Android

Run a local MTProto proxy for Telegram on your phone. TG WS Ram wraps [Flowseal/tg-ws-proxy](https://github.com/Flowseal/tg-ws-proxy) (MIT). It is independent of Telegram and Flowseal.

**Android 8.0+** · **arm64-v8a and x86_64** · [Releases](https://github.com/anridro/tg-ws-android/releases)

## Release status

Version **0.2.0** has been tested on Wi-Fi and mobile data. [Download the signed APK and checksums](https://github.com/anridro/tg-ws-android/releases/tag/v0.2.0). GitHub Actions debug artifacts are for testing only.

## Connect Telegram

1. Start the proxy in TG WS Ram and allow notifications if prompted.
2. Open Telegram from the app and confirm the local proxy.
3. Send a message and a media file. A listening local port alone does not establish that Telegram is reachable.
4. Test switching networks, background delivery with the screen off and stopping and restarting the proxy.

Stopping the proxy ends its separate process. Upstream fallback routes can use third-party domains. Automatic startup and advanced diagnostics are not implemented.

## Updates and installation safety

Check GitHub Releases manually or opt into automatic checks at most once a day. When an update is available, review its version and release notes and follow the link. The app does not download or install APKs automatically.

Android may warn about APKs installed outside Google Play. Open source alone does not establish that a file is safe. Keep Play Protect enabled. Check the source, SHA-256 checksum and signing certificate before installing.

Earlier CI builds used temporary debug keys. Android can reject an in-place update when certificates differ. Moving to a consistently signed release may require a one-time reinstall. Uninstalling clears local app data.

## Build a debug APK

Use JDK 17, Android SDK 35, Gradle 8.9 and Python 3.11.

```bash
bash fetch-upstream.sh
gradle :app:assembleDebug
```

The upstream core is pinned to `22e3bb111c68856f873bd1514be59afadc07e605`. GitHub Actions also builds debug APKs.

## Troubleshooting

Inspect local logs with `adb logcat -s TgWsProxy python.stderr python.stdout`. Remove proxy secrets, private URLs and identifying details before sharing an error report.
