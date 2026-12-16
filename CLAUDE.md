# gorritoid

Android client for Gerrit (Kotlin, Jetpack Compose, OkHttp, kotlinx-serialization), a read,
comment, reply and vote subset of `../gorrit` (Go TUI). Single module `app`, package
`fr.amorin.gorritoid`, minSdk 26, compileSdk 35. No DI, no database.

## Build and test

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
adb -s <serial> install -r app/build/outputs/apk/release/gorritoid-0.1.*-release.apk
```

- Gradle 8.11.1 does not run on the default JDK 27: use `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64`.
- Lint must report 0 errors; warnings about newer dependency versions are expected.
- `versionCode` = git commit count + 1, `versionName` = 0.1.<count>. All builds are signed with the
  committed `keystore/release.jks` (password `gorritoid`), so CI and local builds install over each other.
- Every push to `main` runs `.github/workflows/release.yml`: tests, lint, then GitHub release `v0.1.<count>`.
- Judge speed on the release build (R8, baseline profiles); debug Compose builds are slow. The
  headless emulator renders in software, so its frame times say nothing about a phone.
- The user's phone may be plugged in: always pass `-s` (or `ANDROID_SERIAL`) to adb.

## Layout

```
data/GerritClient.kt  REST calls; "/a/" prefix + basic auth when credentials are set, strips ")]}'"
data/Models.kt        JSON types; Gerrit timestamps are UTC "yyyy-MM-dd HH:mm:ss.SSSSSSSSS"
data/Review.kt        Pure logic ported from gorrit: threads, bots, bug footers, placeholders, votes
data/DiffRows.kt      Gerrit diff → rows with folds, threads anchored by side/line (ported comments too)
data/Settings.kt      SharedPreferences store: credentials, tabs, bots, bug URL
data/Chains.kt        Relation chains: positions from /related, grouping of the change list (as gorrit)
ui/AppState.kt        MainViewModel holds a screen stack; ListState, ChangeState, PatchSetState
                      (one FileSection per file, rows cached with derivedStateOf)
ui/*Screen.kt         Compose screens; Common.kt has theme, shared widgets and the compose dialog
```

## Conventions

- Keep logic in `data/` as pure functions with unit tests; screens only render state.
- Writes to Gerrit (replies, votes, stars) are tested against `MockWebServer`, never a real change.
- Behaviour follows gorrit where it overlaps (bot detection, vote cell, thread replies go to the
  root's patch set, messages to the current one). Check `../gorrit/internal/ui` before diverging.
- Keep README.md in step with features.
