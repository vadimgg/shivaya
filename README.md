# Shivaya

Shivaya is an offline chanting app for **Aum Namah Shivaya** and **Shiva Shiva**. Choose a session length in rounds or minutes, chant along to synchronized words and animation, then stay for a quiet meditation. Settings control visuals, session length options, the meditation timer, and daily reminders.

## Get started

### iOS

Open [`ios/Chant.xcodeproj`](ios/Chant.xcodeproj) in Xcode and run the **Chant** scheme. Use Xcode 26 with an installed iOS simulator runtime and Python 3. The app supports iOS 17 and later.

```sh
make sim
make test
```

The Make targets choose an available simulator, preferring a booted one. Set `SIMULATOR` to a simulator name or UDID to override it. To run on a physical device, select your team locally in Xcode for the app and Live Activity targets, then select the device as the run destination.

### Android

Open [`android/`](android/) in Android Studio. Use its bundled JDK or set `JAVA_HOME` to a compatible Gradle JDK for terminal builds. Install SDK Platform 37 and make Python 3 available as `python3`. Set `ANDROID_HOME` for terminal builds or let Android Studio set the SDK in its local properties file.

```sh
cd android
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Android supports Android 8.1 (API 27) and later with OpenGL ES 3.0. From the repository root, `make android` builds and runs an optimized APK signed with the local debug key. Use `make android-debug` for a debuggable build. Select among connected devices with `ANDROID_SERIAL`, or select an installed emulator with `AVD`. Use `./gradlew :app:assembleRelease` for the unsigned release build. See the [Android developer notes](android/README.md).

## Project layout

| Location | Contents |
| --- | --- |
| [`ios/`](ios/) | SwiftUI app, Metal renderers, Live Activity extension, and tests |
| [`android/`](android/) | Kotlin/Compose app, OpenGL ES renderers, and tests |
| [`shared/`](shared/) | Bundled chant loops, cue files, graphics assets, typefaces, icons, theme, and shared test fixtures |
| [`artwork/`](artwork/README.md) | Editable source art, audio timing analysis, and local production inputs |
| [`tools/`](tools/) | Asset generators, Blender scripts, and macOS preview renderers |
| [`docs/`](docs/) | [Architecture and verification notes](docs/development.md) and the [Kailash animation guide](docs/design/shiva-animation.md) |

Both builds read `shared/` from the repository root. Edit the shared JSON to change theme or shader constants, then run `make tokens` or `make shader-constants` and commit the generated source updates. Use `make icons` after changing the shared icon artwork.

## Build and preview output

| Local path | Contents |
| --- | --- |
| `build/ios/` | DerivedData and test results for the Make targets |
| `build/android/` | Gradle outputs, including APKs and test/lint reports under `app/` |
| `build/tools/` | Compiled macOS preview tools and Metal libraries |
| `build/previews/` | Preview videos and stills |
| `build/artwork/` | Blender renders, atlas checks, and candidate layer exports |
| `build/releases/` | Signed Android APKs for distribution |

Xcode uses its normal DerivedData location when launched directly. Gradle and IDE caches use their standard local locations. Git ignores these outputs and local signing files. `make clean` removes compiled builds and keeps preview and artwork renders.

The macOS previews use the installed Xcode Metal toolchain and FFmpeg. Run `make preview` for Aum and `make session-shiva` for Shiva. Set `FROM` and `TO` in seconds to pick a shorter passage. See the [asset inventory](artwork/README.md) for rebuilding graphics or audio.

## Versioning

The initial beta is **0.1.0-beta.1**, tagged `v0.1.0-beta.1`. Android uses that version name with version code **1**. iOS uses numeric version **0.1.0**, build **1**, for the app and its extension. Record beta changes in the [changelog](CHANGELOG.md), increment platform build numbers for distributed builds, and tag each beta snapshot.

## Publish an Android release

Use the same private release keystore for each APK so existing installations can update. Set `KEYSTORE` to its path or place it at `~/.config/shivaya/android-release.p12`. Signing prompts for the password. For unattended builds, pass `KEYSTORE_PASSWORD_FILE` with the path to a private file containing the password. Set `KEY_ALIAS` if your keystore holds multiple keys.

```sh
make release-apk
make release
```

`make release-apk` builds, signs, and verifies the APK in `build/releases/`. Install Android SDK Build Tools under `ANDROID_HOME` or set `APKSIGNER` to its executable.

`make release` additionally pushes the current branch and its version tag to `origin`, then uploads the APK to GitHub with the matching [changelog](CHANGELOG.md) entry. Install and sign in to `gh` first. Commit the release metadata and tag that commit as `v<versionName>` before running it. Versions with a suffix such as `-beta.1` publish as prereleases.
