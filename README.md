<p align="center"><img src="docs/icon.png" width="84" alt=""></p>

<h1 align="center">Squeeze</h1>

<p align="center">
  Compress photos and videos from the Android share menu.<br>
  <a href="https://carnager.github.io/squeeze/">Website</a> ·
  <a href="https://apps.mooned.de/repo/dev.carnager.squeeze_2.apk">Download APK (1.0.1)</a> ·
  <a href="https://apps.mooned.de/">F-Droid repository</a>
</p>

Squeeze sits between your gallery and the app you want to send to. It makes smaller copies on your device, then opens Android’s share sheet so you can pick a destination. Your originals stay untouched.

## Install

Requires **Android 9 or later**. [Download the signed APK](https://apps.mooned.de/repo/dev.carnager.squeeze_2.apk) (1.4 MiB), or add [the Mooned repository](https://apps.mooned.de/) to your F-Droid client and search for **Squeeze** to receive updates.

## Share a photo or video

1. Select one or more photos or videos in your gallery.
2. Tap **Share** and choose **Squeeze**. Keep the app open while it compresses the files.
3. Pick the receiving app when the share sheet opens again.

Open Squeeze directly to change the preset for future shares or use **Choose photos or videos** to start from the file picker.

<p align="center">
  <img src="docs/squeeze.png" width="38%" alt="Squeeze in light mode with Balanced selected">
  <img src="docs/squeeze-dark.png" width="38%" alt="Squeeze in dark mode with the same three compression presets">
</p>

## Compression presets

| Preset | Photo long edge | JPEG quality | Video long edge | Target video bitrate |
| --- | ---: | ---: | ---: | ---: |
| Compact | 1280 px | 70 | 854 px | 0.9 Mbps |
| Balanced (default) | 2048 px | 82 | 1280 px | 2.5 Mbps |
| High quality | 3072 px | 91 | 1920 px | 5 Mbps |

- **Photos** become JPEGs. Smaller photos keep their dimensions. Transparency becomes white. Animated images are unsupported.
- **Videos** become H.264 MP4 files with AAC audio when present. Media3 uses Android’s codecs and prefers hardware encoding. Actual dimensions and bitrate depend on the encoder. Squeeze does not bundle FFmpeg.
- **File size** depends on the source. If a copy is as large as or larger than its original, Squeeze asks before sharing. This check requires the source app to provide the original size.
- **Batches** stop if a file fails. Cancelling discards the unfinished batch.

## Privacy

Squeeze requests no network or broad storage permissions. It reads the files you select and grants the receiving app temporary read access to the copies. Android can clear cached copies at any time. Squeeze also removes output folders older than one day on startup.

## Build and test

Use JDK 21 and Android SDK platform 36. Set `ANDROID_HOME` or specify `sdk.dir` in `local.properties`.

```sh
git clone https://github.com/carnager/squeeze.git
cd squeeze
./gradlew assembleDebug lintDebug
```

With an Android 9+ device or emulator connected, run the instrumentation tests and install the debug build.

```sh
./gradlew connectedDebugAndroidTest
./gradlew installDebug
```

The debug build uses the same package ID as the store release and a different signing key. Use a separate device or emulator if you want to keep the store version installed.

## Feedback

[Open an issue](https://github.com/carnager/squeeze/issues) with your Android version, device model, source app, file type and selected preset. For video issues, include the resolution and codec if known.
