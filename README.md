<img src="app/src/main/res/drawable/vpmusic_icon.png" width="112" alt="VPMusic icon">

# VPMusic for Android

[Download VPMusic 1.0 for Android](https://github.com/Skyfall009/VPMusic_Android/releases/download/v1.0/VPMusic_Android.apk) · [View the macOS edition](https://github.com/Skyfall009/VPMusic_macOS)

VPMusic plays local music on Android 9 and newer. Pick a folder, include nested albums if you like, and tap a song. Your music stays on your phone. The app requests no internet permission.

## Screenshots

<p align="center">
  <img src="screenshots/Screenshots_2.png" width="42%" alt="Android player with playback controls and the song list">
  <img src="screenshots/Screenshots_1.png" width="42%" alt="Android player with the five band equalizer open">
</p>

## Get started

1. Download the APK above and open it in Files. Follow the Android installation prompts.
2. Tap **Open Folder** and choose a music folder. Android may restrict access to the root of your storage.
3. Tap a song to start playback. Use **EQ** to adjust five frequency bands or **Flat** to reset them.

VPMusic remembers your folder and audio settings. Format support and equalizer availability depend on your device.

## Android Auto

The app includes a media browser service for Android Auto. Choose your folder and adjust the equalizer on your phone while parked. This development build has not been tested with a vehicle or emulator.

## Build from source

Open the project in Android Studio with JDK 17, Gradle 8.9 and Android SDK Platform 35. Sync the project and run `gradle :app:assembleDebug`. Gradle uses your local debug key.

For a manual build, set `ANDROID_SDK_ROOT` and install Android SDK Build Tools 35.0.0 and zip. Set `KEYSTORE` to your own keystore path and `KEY_ALIAS` to the signing alias. Run the Bash script in the project root and enter the password when prompted. The signing key is private.

Version 1.0 uses internal build number 222 so phones running development build 221 can accept the update with the same signing key.

## License

VPMusic is released into the public domain under [the Unlicense](LICENSE). You can use, modify, share, or sell it without attribution.
