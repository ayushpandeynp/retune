# Android app

The app is plain Java against the Android SDK, with no third-party libraries. It is built directly with
the SDK command-line tools rather than Gradle, so a build takes a few seconds and the APK is about
35 KB.

- Package: `dev.songtuner` (kept from the first version so updates install over it)
- Min SDK 26 (Android 8.0), target SDK 36
- Permission: microphone only

## Requirements

- JDK 21 (`brew install openjdk@21`)
- Android SDK with `platforms;android-36` and `build-tools;36.0.0`

```bash
brew install --cask android-commandlinetools
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=$HOME/Library/Android/sdk
sdkmanager --sdk_root=$ANDROID_HOME "platforms;android-36" "build-tools;36.0.0" "platform-tools"
```

`build.sh` uses those two locations by default; set `JAVA_HOME` / `ANDROID_HOME` to override.

## Build

```bash
cd android
./build.sh          # -> build/Retune.apk
./build.sh test     # DSP accuracy checks on the desktop JVM
```

The steps are `aapt2` (resources and manifest), `javac`, `d8` (DEX), `zipalign`, `apksigner`.

## Signing

The first build creates `android/debug.keystore`. It is git-ignored. **Keep a copy:** Android only
installs an update over an existing app if both are signed with the same key. If the keystore is lost,
uninstall the old app before installing a new build.

## Install

Copy the APK to the phone and open it, or with USB debugging:

```bash
adb install -r build/Retune.apk
```

## Code map

| File | Role |
|---|---|
| `Dsp.java` | FFT, YIN pitch detection, RMS, and `OffsetEstimator` (calibration). No Android imports, so it runs in the desktop tests. |
| `MicEngine.java` | Reads the mic on a background thread (`UNPROCESSED` source where supported) and hands out a sliding 8192-sample window every 2048 samples. |
| `MainActivity.java` | The Tune and Song tabs, mode switching, string choice, smoothing, screen colour. |
| `DialView.java` | Semicircular cents gauge, note name, idle mic-level icon. |
| `HeadstockView.java` | Headstock with six tappable pegs. |
| `SongViews.java` | Listen ring, confidence bars, deviation histogram. |
| `TonePlayer.java` | Reference tone synthesis. |
| `Icons.java`, `Theme.java` | Line icons and colours. |
