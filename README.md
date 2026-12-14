# TechStack

See what the apps on your Android phone are made of. TechStack reads each installed app, tells you which framework it was built with, and lists the libraries inside it, with versions where the app records them.

Everything happens on your phone. The app has no internet permission.

<p align="center">
  <img src="docs/images/apps.png" width="200" alt="The app list, filtered to native apps, with the framework and library count of each" />
  <img src="docs/images/app.png" width="200" alt="Firefox's page: built as native Android, with its size, Android versions and top libraries" />
  <img src="docs/images/search.png" width="200" alt="Searching for Room finds every app that uses it, with the version" />
  <img src="docs/images/insights.png" width="200" alt="Insights: apps by framework and the most used libraries" />
</p>

## Features

- **Frameworks.** Recognises 20, including Flutter, React Native, Unity, Unreal Engine, Godot, .NET MAUI, Capacitor, Cordova, Compose Multiplatform and native Android.
- **Libraries.** Knows 127 common ones, such as Jetpack Compose, OkHttp, Room, Firebase and Stripe, grouped by what they do.
- **Deeper lists.** Shows Dart packages in Flutter apps, exact Maven artifact versions the build left behind, and the native `.so` files each app ships.
- **Search.** Look for an app, a library or a version, and see every app that matches and why. Each app's page has its own search too.
- **Insights.** See how your apps split by framework and which libraries they share. Tap any of them to see the apps.
- **Copy.** Tap a library to copy its name and version.

Results are saved, so an app is only scanned again after it updates.

<p align="center">
  <img src="docs/images/libraries.png" width="200" alt="Firefox's libraries, split by category" />
  <img src="docs/images/apps-light.png" width="200" alt="The app list in the light theme" />
  <img src="docs/images/libraries-light.png" width="200" alt="Firefox's libraries in the light theme" />
</p>

## Download

Get the latest APK from [Releases](../../releases). Requires Android 8.0 or newer. The glass controls blur what is behind them on Android 12, and bend light at their edges on Android 13 and newer.

## How it works

An installed app's APK files can be read by other apps, and TechStack looks at them in two passes:

1. **Quick.** Reads only the list of files in the APK. A file such as `libflutter.so` is enough to name the framework, so every app gets a label within moments.
2. **Full.** Reads package names and version strings from the app's code, version files left in `META-INF`, and text inside native libraries. This runs in the background at low priority.

What it looks for is described in [`rules.json`](app/src/main/assets/rules.json). To recognise another library, add an entry there.

### What it can miss

- Code shrinkers rename packages, so a library can be in an app without being found.
- A version only appears when the app still contains it. Many don't.
- Apps that are packed or encrypted hide most of their contents.

TechStack asks for `QUERY_ALL_PACKAGES`, which Android requires before an app can list the others you have installed.

## Building

Open the project in Android Studio, or run:

```sh
./gradlew assembleDebug        # build
./gradlew testDebugUnitTest    # run the tests
./gradlew testDebugUnitTest -PtestApk=/path/to/some.apk    # also analyse a real APK
```

Judge smoothness on a release build (`./gradlew assembleRelease`). Debug builds of Compose apps are much slower.

| Where | What |
|---|---|
| `core/` | The analyzer: plain Kotlin with no Android UI, so it is tested on the JVM |
| `data/` | The list of installed apps and the saved scans |
| `ui/` | The Compose screens, with the glass effect in [`Glass.kt`](app/src/main/java/dev/techstack/ui/components/Glass.kt) |

## Releasing

All work happens on `main`. Every push to it is tested, linted and built by [GitHub Actions](.github/workflows/ci.yml). Pushing a version tag also publishes a signed APK as a GitHub release.

1. Raise `versionName` and `versionCode` in `app/build.gradle.kts`.
2. Optionally, write the release text in `.github/release-notes/v<versionName>.md`.
3. Commit and push to `main`, then push the tag:

```sh
git tag v0.2.0
git push origin v0.2.0
```

The tag must match `versionName` and be on `main`, or the release stops before anything is published. Signing needs four repository secrets, listed at the top of the [workflow](.github/workflows/ci.yml).
