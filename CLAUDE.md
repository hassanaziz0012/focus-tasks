# Focus Tasks

Offline Android task tracker and focus timer. One Gradle module, Kotlin, Compose, material3 1.5.0-beta02.
Read `docs/architecture.md` before changing code; it is binding.

## Layout

- `app/src/main/java/app/focustasks/`: `core/`, `data/`, `domain/` (pure logic), `feature/<name>/`.
- `app/src/test/` JVM and Robolectric tests; `app/src/androidTest/` emulator tests; `app/src/sharedTest/` fakes for both.
- `docs/features.md` feature checklist. `docs/licenses.md` third-party assets (record every new one).
- `version.properties` the version. `CHANGELOG.md` what users see before updating.
- `.github/workflows/`: `ci.yml` (every PR), `e2e.yml` (every push to master), `release.yml`.

## Scripts

| Script | Does |
|---|---|
| `scripts/setup-sdk.sh` | Installs the Android SDK |
| `scripts/gw <tasks>` | `./gradlew` behind a machine-wide lock; always use it, one build at a time |
| `scripts/test.sh [--tests '*X']` | Unit and Robolectric tests |
| `scripts/screenshot.sh ['*XTest']` | Renders screenshots to `build/screenshots/` |
| `scripts/build.sh` | Lint, debug and minified release APK |
| `scripts/e2e.sh` | Emulator tests on a connected device (CI) |
| `scripts/smoke-release.sh <apk>` | Installs a release APK and fails if it crashes (CI) |
| `scripts/release.sh` | Opens a release pull request (below) |
| `scripts/tests/release_test.sh` | Tests for the release scripts |
| `scripts/add-icon.sh` | Adds a Material Symbols icon |
| `scripts/make-other-signer-apk.sh` | Rebuilds the updater test's wrongly signed APK |

## Tests and screenshots

Cloud VMs have no `/dev/kvm`, so no emulator: use Robolectric (`ScreenTest`, `TestContainer`) locally and let
`e2e.yml` run the emulator tests after merge (or run it by hand: workflow_dispatch). After UI changes, run
`scripts/screenshot.sh`, open the PNGs and check light, dark, 200% text, landscape and tablet. Compile emulator
tests locally with `scripts/gw :app:assembleDebugAndroidTest`. README images live in `docs/screenshots/`.

## Conventions

- Work on a branch and merge through a pull request. Never push to `master`.
- Add a line under `## [Unreleased]` in `CHANGELOG.md` for every user-visible change.
- Tick `docs/features.md` only for behaviour that works and has a test.
- Plain user-facing text in `res/values/strings_<feature>.xml`.
- Never change the `applicationId` or the signing key.
- Network access belongs to `feature/update` only, HTTPS only. The `http://127.0.0.1` and fake-install hooks are
  for tests and must stay behind `BuildConfig.DEBUG`.

## Releasing

1. Check that `CHANGELOG.md`'s Unreleased section on `master` says what changed.
2. On a clean, current `master`: `scripts/release.sh patch|minor|major` (`--dry-run` previews).
   For the very first release use `scripts/release.sh --initial`, which keeps the current version.
   The script pushes `release/vX.Y.Z` and opens a pull request.
3. Merge it once CI passes. `release.yml` tests, builds, verifies and publishes `focus-tasks-X.Y.Z.apk`
   with its `.sha256`, and creates tag `vX.Y.Z`.
4. If the workflow fails, fix the cause on `master` through a pull request, then run the Release workflow by
   hand (workflow_dispatch). Do not bump the version again. Re-running is safe.

Cloud session limits: pushing tags or `master` may be refused, and only `gh api` REST works (no `gh pr`, no
GraphQL). The scripts and workflow are built around that; no tag is ever pushed from a machine.

## Signing

Every release must be signed with the same key, or installed apps cannot update. The key already exists: never
create another. It is in the owner's `secrets` vault (never commit or print either item):

- file `focus-tasks-release.p12`, alias `focustasks`
- `FOCUS_TASKS_KEYSTORE_PASSWORD`, used for both the store and the key

GitHub Actions has them as `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_PASSWORD` and
`SIGNING_KEY_ALIAS`. The release workflow refuses to publish unless the certificate matches the public
fingerprint in `signing/cert-sha256.txt`.

## Maven Central 429s

Shared cloud IPs get rate-limited. Point Gradle at Google's mirror on that machine only (not in the repo), in
`~/.gradle/init.d/central-mirror.gradle.kts`:

```kotlin
val mirror = uri("https://maven-central.storage-download.googleapis.com/maven2")
fun RepositoryHandler.useMirror() = withType<MavenArtifactRepository>().configureEach {
    if (url.host == "repo.maven.apache.org" || url.host == "repo1.maven.org") url = mirror
}
beforeSettings { pluginManagement.repositories.useMirror(); dependencyResolutionManagement.repositories.useMirror() }
settingsEvaluated { buildscript.repositories.useMirror() }
```
