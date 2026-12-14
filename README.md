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

## Make commands

Run these commands from the repository root.

| Command | What it does |
| --- | --- |
| `make help` | Print the available commands. |
| `make sim` | Build and run iOS in a simulator. Set `SIMULATOR` to select one or `AUTOSTART` to jump into a session at a given second. |
| `make build-sim` | Build iOS for a simulator without launching it. Accepts `SIMULATOR`. |
| `make test` | Run iOS unit tests and check the generated theme, shader constants, and icons. |
| `make android` | Build and run the optimized local Android APK on a connected device or emulator. |
| `make android-debug` | Build and run the debug APK. Set `AUTOSTART` to jump into a session at a given second. |
| `make build-android` | Build the optimized Android APK with the local debug signing key. |
| `make build-android-debug` | Build the Android debug APK. |
| `make release-apk` | Build and verify a distribution APK signed with the release key. |
| `make release` | Build the signed APK and publish it on GitHub with the matching changelog entry. |
| `make preview-tools` | Compile the macOS preview tools and their Metal libraries. |
| `make preview` | Render an Aum session to `build/previews/aum.mp4`. |
| `make preview-shiva` | Render Kailash at rest to `build/previews/kailash.mp4`. |
| `make blizzard-baked` | Rebuild the composited Android snow switch from the existing artwork and alpha movie. Requires Metal and FFmpeg. |
| `make session-shiva` | Render a Shiva session with audio to `build/previews/shiva-session.mp4`. |
| `make fixtures` | Re-record the shared choreography fixtures after an intentional animation change. |
| `make tokens` | Generate Swift and Kotlin theme values from the shared theme JSON. |
| `make icons` | Regenerate iOS icon assets from the shared artwork. |
| `make shader-constants` | Generate Metal and GLSL constants from the shared chant tuning files. |
| `make levels` | Regenerate Aum's voice-level data for Android. |
| `make blizzard` | Regenerate the Android blizzard video from the iOS source video. |
| `make clean` | Remove compiled iOS, Android, and preview tool output. |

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

The current Android beta is **0.1.0-beta.5**, tagged `v0.1.0-beta.5`, with version code **5**. iOS uses numeric version **0.1.0**, build **1**, for the app and its extension. Record beta changes in the [changelog](CHANGELOG.md), increment platform build numbers for distributed builds, and tag each beta snapshot.

## Publish an Android release

Use the same private release keystore for each APK so existing installations can update. Set `KEYSTORE` to its path or place it at `~/.config/shivaya/android-release.p12`. Signing prompts for the password. For unattended builds, pass `KEYSTORE_PASSWORD_FILE` with the path to a private file containing the password. Set `KEY_ALIAS` if your keystore holds multiple keys.

`make release-apk` builds, signs, and verifies the APK in `build/releases/`. Install Android SDK Build Tools under `ANDROID_HOME` or set `APKSIGNER` to its executable.

To publish, install and sign in to `gh`. Commit the release metadata and tag that commit as `v<versionName>`, then run `make release`. The command builds the signed APK, pushes the branch and tag to `origin`, and publishes the matching [changelog](CHANGELOG.md) entry. Download `shivaya-<versionName>.apk` from **Assets** on the GitHub release page. Versions with a suffix such as `-beta.1` publish as prereleases.
