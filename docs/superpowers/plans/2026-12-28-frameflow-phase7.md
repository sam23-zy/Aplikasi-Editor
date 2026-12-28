# FRAMEFLOW Studio — Phase 7 (performance, compatibility, fixes, Play release 1.0.0) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn the 0.6.1 preview into the 1.0.0 release. The work has five parts:
- Prove the app on Android 8.0, 14 and 16 (the last with 16 KB pages), with device tests that drive the app screen by screen.
- Make it start and run faster: a Baseline Profile, large pictures scaled to the frame early, one filmstrip reader per clip, LUTs parsed off the main thread, and a small silent track.
- Fix what earlier phases deferred.
- Add the two Settings rows the brief lists (hardware encoding, notifications) and the AI report that Play requires.
- Ship a signed App Bundle path, the store listing, graphics, screenshots, privacy policy and Play guide.

**Architecture:**
- Build and CI changes live in `app/build.gradle.kts`, `build-logic`, a new `:baselineprofile` test module and `.github/`.
- The app's own device tests live in a new `app/src/androidTest`. They run the real `FrameflowApplication` and Hilt graph under the AndroidX Test Orchestrator, with ffmpeg-made fixtures seeded into MediaStore.
- Performance changes stay inside the modules that own them:
  - `core:media`: the pre-fit, LUT reading, the silent-track bitrate and the reader pool.
  - `core:data`: the media sweep and the index rebuild, run by `StartupTasks`.
- Fixes and Settings rows follow the existing view-model and UiState patterns.
- The report sheet is shared in `core:ui`.

**Tech Stack:**
- Unchanged: Kotlin 2.4.21, AGP 9.5.3, Hilt 2.61, Compose BOM 2026.12.00, Media3 1.11.1, Room 2.8.5, DataStore 1.3.0, JUnit 4.13.2, Robolectric 4.18.1, Turbine.
- New:
  - `androidx.baselineprofile` plugin 1.5.0;
  - `androidx.benchmark:benchmark-macro-junit4` 1.5.0;
  - `androidx.test.uiautomator:uiautomator` 2.4.1;
  - `androidx.profileinstaller:profileinstaller` 1.4.1;
  - `androidx.browser:browser` 1.10.0;
  - `androidx.test:orchestrator` 1.6.1 and `androidx.test.services:test-services` 1.6.0.
- Python 3 (`unittest`, Pillow) for the 16 KB check and the store graphics; ffmpeg for fixtures.

**Spec:** `docs/superpowers/specs/2026-12-28-frameflow-phase7-design.md`, sections 4 to 14 and rulings R1–R42. The brief is `docs/superpowers/specs/2026-12-21-frameflow-product-brief.md`. Earlier phases' decision records are `docs/superpowers/plans/*-decisions.md`.

Every command runs from `/home/user/Aplikasi-Editor` after `export ANDROID_HOME=/opt/android-sdk`.
- `./gradlew --offline -q` prints nothing when it passes, so "PASS" below means exit 0 with no failure printed.
- New libraries need one online run (drop `--offline`) the first time they are resolved.
- Before a test run, delete stale results: `find . -path '*/build/test-results/*' -name '*.xml' -delete`.
- On "No cached version", run `rm -rf .gradle/configuration-cache` and repeat.

**Device tests.** This container has no emulator.
- A device-test step's local check is that it compiles: `:app:assembleDebugAndroidTest`, `:core:media:assembleDebugAndroidTest` or `:baselineprofile:assemble`.
- Its RED and GREEN are read from the CI job logs after a push, with `gh api repos/sam23-zy/Aplikasi-Editor/actions/runs?per_page=5`, `…/runs/<id>/jobs` and `…/actions/jobs/<id>/logs`.
- Failures found there are fixed in Task 17.
- Read a run's logs before the next push's `build` job finishes: that job deletes older completed runs.

## Global Constraints

- **The brief:** "a real, working app; no button that does nothing; no fake progress, exports or AI; dark, minimal and professional; never promise 4K, high frame rates or GPU features on hardware without them."
- **The owner:**
  - "the preview is published as a plain `.apk` (never a zip)";
  - "one release (`preview-latest`) and one Actions run are kept";
  - "reports are in Malay";
  - "nothing goes to `main` without the owner's explicit yes".
- **Target API:** `targetSdk` stays 36 and `compileSdk` 37 (minor 2); `minSdk` 26.
- **16 KB pages:** "every native library aligned at 16 KB".
- **The toolchain stays as it is**: AGP 9.5.3, Kotlin 2.4.21, Compose BOM 2026.12.00, Media3 1.11.1, Room 2.8.5, Hilt 2.61. "Only the libraries this phase needs are added", as listed in the Tech Stack.
- **No secret in the repository:** "the upload key, its passwords and any private report address are configured outside it." Signing values never reach a log or an artifact. The user's personal details never go into the repository, the privacy policy or a report destination.
- **Nothing is uploaded as an artifact,** "because artifacts are zips". What comes back from CI comes through the log, as base64 of gzip between markers.
- **Skips:** "Device tests skip only where Phase 6 allowed it (a model the phone does not have), and each skip says why in the log."
- **Numbers:** "emulator timings are reported as emulator timings, never as phone timings."
- **Store text** promises nothing the app doesn't do:
  - no "4K on every phone";
  - no "free AI": cloud AI runs on the person's own key;
  - resolution and frame-rate claims carry "where your phone supports it".
- **Strings:**
  - every new string in English, Malay and Indonesian;
  - ms and in plurals only `quantity="other"`;
  - Indonesian uses "Anda";
  - apostrophes escaped as `\'`.
- **Feature R classes:** imported as `com.frameflow.studio.core.ui.R as CoreUiR`, placed last.
- **Lint** at or under the baseline:
  - app at most 6 after Task 1 (five GradleDependency, one UnusedTranslation);
  - designsystem 2;
  - others 0.
- **Translation parity:** 0 problems, checked with `timeout 100 python3 -I $SP/parity.py /home/user/Aplikasi-Editor | grep -v "^  " | tail -3`.
- **Git:**
  - work and push only on `claude/blissful-franklin-lljftr`;
  - commits end with the two trailer lines `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` and `Claude-Session: https://claude.ai/code/session_01Q19pqziPdbZtws4U6Zou38`;
  - no model names in code, docs or commits.

## Review Focus

1. **Phones record portrait 4K video.** It is stored 3840 × 2160 with a rotation of 90. The pre-fit must use the upright size and the size the clip is drawn at, or every portrait 4K clip is blurred or squashed. Task 6 tests this: `rotatedLargeClipIsFittedByItsUprightSize` and `zoomedLargeClipKeepsThePixelsItsZoomNeeds`.
2. **A person following the Play guide writes `storeFile=upload.jks` in `keystore.properties`.** The relative path must resolve against the repository root, not the `app` folder. Task 1 tests this: `relativeStoreFileResolvesAgainstTheFilesFolder`.
3. **Hardware encoding turned off, with saved export defaults the software encoder can't do** (1080p60 on a phone whose software encoder stops at 1080p30). The defaults must fall back to the nearest choice offered, never fail an export. Task 14 tests this: `savedDefaultsOutsideTheSoftwareRangeFallBack`.
4. **Camera and MKV files with two audio tracks, AC-3 and AAC.** They must be accepted, because one track decodes; only files where no track decodes are refused. Task 12 tests this: `soundWithOneDecodableTrackOfTwoIsAccepted`.
5. **A video deleted or replaced in the gallery while its filmstrip reader is cached.** The reader that fails must be closed and opened afresh, never reused. Task 8 tests this: `readerThatFailsIsClosedAndOpenedAgain`.

---

### Task 1: The release build (1.0.0), upload signing and the build job's Play checks

**Files:**
- Create: `build-logic/convention/src/main/kotlin/UploadSigning.kt`
- Create: `build-logic/convention/src/test/kotlin/UploadSigningTest.kt`
- Modify: `build-logic/convention/build.gradle.kts` (add `testImplementation(libs.junit)`)
- Modify: `app/build.gradle.kts`
- Move: `app/src/main/res/mipmap-anydpi-v26/` → `app/src/main/res/mipmap-anydpi/`
- Modify: `app/src/main/res/values/colors.xml` (remove `ff_canvas_light`)
- Create: `.github/scripts/check-16kb.py`, `.github/scripts/test_check_16kb.py`
- Modify: `.github/workflows/android.yml` (job `build`)

**Interfaces:**
- Produces (build-logic, public, top level):
  ```kotlin
  sealed interface UploadSigning {
      data object None : UploadSigning
      data class Incomplete(val missing: List<String>) : UploadSigning
      data class Complete(val storeFile: File, val storePassword: String, val keyAlias: String, val keyPassword: String) : UploadSigning
  }
  fun uploadSigning(env: (String) -> String?, properties: Map<String, String>?, baseDir: File): UploadSigning
  const val UPLOAD_ENV_STORE_FILE = "FRAMEFLOW_UPLOAD_STORE_FILE"   // and _STORE_PASSWORD, _KEY_ALIAS, _KEY_PASSWORD
  ```
  The rules:
  - Any non-blank environment variable makes the environment the source, and all four are then required.
  - Otherwise, a `properties` map (from `keystore.properties`) is the source, with the keys `storeFile`, `storePassword`, `keyAlias` and `keyPassword`.
  - With neither source: `None`.
  - Blank counts as missing.
  - A relative `storeFile` resolves against `baseDir`, the repository root.
  - A `storeFile` that doesn't exist is reported in `missing` as `"storeFile (no file at <path>)"`.
  - `missing` names environment variables when the environment is the source, and `keystore.properties: <key>` otherwise.
- Produces (Python): `.github/scripts/check-16kb.py`, with `problems(apk_path: str) -> list[str]` and a `main` that prints each problem and exits 1 if there are any. A problem is:
  - a `lib/<abi>/*.so` entry that is compressed (`ZIP_DEFLATED`);
  - a `.so` whose data offset in the zip is not a multiple of 16384;
  - a `.so` with an ELF `PT_LOAD` segment whose `p_align` is below 16384.

  ELF32 and ELF64 are read in either byte order, through `struct`.

- [ ] **Step 1: Write the failing tests**

`UploadSigningTest` (JUnit 4, `TemporaryFolder`):
- `noValuesMeansNone`: an empty env and `properties = null` give `UploadSigning.None`.
- `allFourEnvironmentValuesMakeAComplete`: env with all four (the store file exists in the temp folder) gives `Complete`, with those values.
- `someEnvironmentValuesNameTheMissingOnes`: env with only `FRAMEFLOW_UPLOAD_STORE_FILE` and `FRAMEFLOW_UPLOAD_KEY_ALIAS` gives `Incomplete(listOf("FRAMEFLOW_UPLOAD_STORE_PASSWORD", "FRAMEFLOW_UPLOAD_KEY_PASSWORD"))`.
- `environmentWinsOverTheFile`: one env value plus a complete properties map gives `Incomplete`, naming three env variables.
- `propertiesFileMakesAComplete`: a complete map gives `Complete`.
- `relativeStoreFileResolvesAgainstTheFilesFolder`: `storeFile=upload.jks`, with `baseDir/upload.jks` present, gives `Complete(storeFile = File(baseDir, "upload.jks"), …)`.
- `blankValueCountsAsMissing`: `keyPassword=" "` gives `Incomplete(listOf("keystore.properties: keyPassword"))`.
- `missingStoreFileIsNamed`: a complete map whose file doesn't exist gives `Incomplete`, whose single entry starts with `"storeFile (no file at "`.

`test_check_16kb.py` (`unittest`; it loads `check-16kb.py` with `importlib.util.spec_from_file_location`; fixtures are built in a temp dir with `zipfile` and `struct`):
- `test_aligned_stored_library_passes`: an ELF64 `.so` with one `PT_LOAD` of `p_align` 16384, stored at offset 16384, gives `[]`.
- `test_compressed_library_fails`: the same `.so` deflated gives one problem containing `compressed`.
- `test_misaligned_offset_fails`: a stored `.so` whose data offset is 4096 gives one problem containing `offset`.
- `test_small_segment_alignment_fails`: `p_align` 4096 gives one problem containing `4096`.

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew --offline -q -p build-logic :convention:test; python3 -I -m unittest discover -s .github/scripts -p 'test_*.py'`
Expected: FAIL. The Kotlin side fails on the unresolved reference `uploadSigning`. The Python side fails with a `FileNotFoundError` for `check-16kb.py`.

- [ ] **Step 3: Implement `uploadSigning` and `check-16kb.py`**

Use the rules in Interfaces. Find the zip data offset from the local header: `ZipInfo.header_offset + 30 + len(filename) + len(extra)`, with the lengths read from the local header itself.

- [ ] **Step 4: Run the tests to verify they pass**

Run: the Step 2 command.
Expected: PASS. Kotlin prints nothing; Python prints `OK` after 4 tests.

- [ ] **Step 5: Use it in the app build, and make 1.0.0**

In `app/build.gradle.kts`:
- `versionName = "1.0.0"`.
- `androidResources { localeFilters += listOf("en", "ms", "in") }`.
- Read the four variables with `providers.environmentVariable(…)`, and `keystore.properties` at `rootProject.file("keystore.properties")` when it is a file, into a map with `java.util.Properties`. Call `uploadSigning(…, baseDir = rootDir)`:
  - `None` → `logger.warn("FRAMEFLOW: no upload key is set, so release builds are unsigned. See docs/play-release.md.")`;
  - `Incomplete` → `throw GradleException("FRAMEFLOW upload key is incomplete. Missing: " + missing.joinToString())`;
  - `Complete` → `signingConfigs.create("upload")` from its values, and `buildTypes.release.signingConfig` = it.

  The `preview` type keeps `signingConfigs.preview`. It must not inherit `upload` through `initWith(release)`, so set it again after `initWith`.
- Move `mipmap-anydpi-v26` to `mipmap-anydpi`. Delete the `ff_canvas_light` line.

In `.github/workflows/android.yml`, job `build`:
- add the input `play_bundle` (boolean, default false, description "Build the signed Play bundle (needs the upload key secrets)") under `workflow_dispatch.inputs`;
- after "Build preview APK", add these steps:
  - "Check 16 KB pages": `python3 -I -m unittest discover -s .github/scripts -p 'test_*.py'`, then `"$ANDROID_HOME/build-tools/37.0.0/zipalign" -c -P 16 -v 4 app/build/outputs/apk/preview/app-preview.apk | tail -1`, then `python3 -I .github/scripts/check-16kb.py app/build/outputs/apk/preview/app-preview.apk`.
  - "Build the release bundle (unsigned check)": `./gradlew :app:bundleRelease -Pframeflow.versionCode=${{ github.run_number }} -Pframeflow.commit=${{ github.sha }} --stacktrace`.
- after "Publish the APK", add the step "Build and attach the signed Play bundle". It runs only `if: github.event_name == 'workflow_dispatch' && inputs.play_bundle`, with the four secrets in `env`.
  1. It fails with `::error::Missing secrets: …` (secret names only) when any of `FRAMEFLOW_UPLOAD_KEYSTORE_BASE64`, `FRAMEFLOW_UPLOAD_STORE_PASSWORD`, `FRAMEFLOW_UPLOAD_KEY_ALIAS` or `FRAMEFLOW_UPLOAD_KEY_PASSWORD` is empty.
  2. It decodes the keystore to `$RUNNER_TEMP/upload.jks`.
  3. It exports the four `FRAMEFLOW_UPLOAD_*` variables, runs `:app:bundleRelease` with the same `versionCode` and `commit`, and runs `jarsigner -verify app/build/outputs/bundle/release/app-release.aab | grep -q "jar verified"`.
  4. It copies the bundle to `FRAMEFLOW-Studio-${version}-build${run_number}.aab`.
  5. It runs `gh release upload preview-latest <aab>`, then `gh release edit preview-latest --notes-file`, with the notes plus the line `Play bundle: <aab file name> (signed with the upload key).`
  6. It deletes `$RUNNER_TEMP/upload.jks` in an `if: always()` follow-up line.
  7. It never echoes a secret.

- [ ] **Step 6: Verify the build, the bundle, signing and lint**

Run:
```bash
./gradlew --offline -q :app:assemblePreview :app:bundleRelease 2>&1 | grep -c "no upload key"
$(ls /opt/android-sdk/build-tools/*/aapt2 | tail -1) dump badging app/build/outputs/apk/preview/app-preview.apk | grep -E "^(package|locales):"
python3 -I .github/scripts/check-16kb.py app/build/outputs/apk/preview/app-preview.apk; echo "16kb exit $?"
FRAMEFLOW_UPLOAD_KEY_ALIAS=x ./gradlew --offline -q :app:help 2>&1 | grep -o "Missing: .*"
```
Expected:
- the warning count is at least `1`;
- `versionName='1.0.0-preview'`;
- `locales: '--_--' 'en' 'in' 'ms'`, with no other locale;
- `16kb exit 0`;
- `Missing: FRAMEFLOW_UPLOAD_STORE_FILE, FRAMEFLOW_UPLOAD_STORE_PASSWORD, FRAMEFLOW_UPLOAD_KEY_PASSWORD`.

Then make a throwaway key in `$SP/upload-test/` with `keytool -genkeypair -keystore $SP/upload-test/t.jks -alias t -keyalg RSA -keysize 2048 -validity 1 -storepass testpass -keypass testpass -dname CN=t`. Build with the four variables pointing at it, and run `jarsigner -verify app/build/outputs/bundle/release/app-release.aab`.
Expected: `jar verified.` Delete `$SP/upload-test/` afterwards.

Then: `./gradlew --offline -q :app:lintDebug`, and parse `app/build/reports/lint-results-debug.xml`.
Expected: 6 warnings (GradleDependency 5, UnusedTranslation 1).

- [ ] **Step 7: Commit**

```bash
git add build-logic app/build.gradle.kts app/src/main/res .github
git commit -F $SP/msg-t1.txt   # "Release build 1.0.0: upload signing, locale filters, 16 KB and bundle checks"
```

---

### Task 2: The device matrix in CI, and the 2× Blur export measured before the pre-fit

**Files:**
- Modify: `.github/workflows/android.yml` (job `media-tests` → `device-tests`)
- Create: `core/media/src/androidTest/assets/twice-frame-2160x3840.mp4` (ffmpeg; its command goes in `core/media/src/androidTest/assets/README.md`)
- Create: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/LargeClipDeviceTest.kt`

**Interfaces:**
- Consumes: the `DeviceMedia` helpers (`project`, `wholeClip`, `factory`, `render`) and the effect model, as used by the existing device tests.
- Produces: the matrix job `device-tests`, which later tasks extend (Task 3 adds the app tests, Task 16 the screenshots). It logs the `FfDiag` line `prefit twice-frame blur export: <ms> ms (<label>)`, which Task 6 logs again after its change.

- [ ] **Step 1: Make the fixture**

Run: `ffmpeg -hide_banner -loglevel error -f lavfi -i "gradients=s=2160x3840:r=30:speed=0.02:d=2" -c:v libx264 -preset veryfast -crf 30 -profile:v high -level 5.1 -pix_fmt yuv420p -movflags +faststart core/media/src/androidTest/assets/twice-frame-2160x3840.mp4 && ffprobe -v error -show_entries stream=width,height,nb_frames -of csv=p=0 core/media/src/androidTest/assets/twice-frame-2160x3840.mp4 && du -k core/media/src/androidTest/assets/twice-frame-2160x3840.mp4`
Expected: `2160,3840,60`, at under 2,000 KB. Write the command and a line saying no one owns the content into the assets README.

- [ ] **Step 2: Write the device test**

`LargeClipDeviceTest.twiceFrameClipWithBlurExports`:
1. Copy the fixture from `InstrumentationRegistry.getInstrumentation().context.assets` into the target's cache dir.
2. Build a 1080 × 1920 project at 30 fps with the clip whole and one Blur effect at its default strength.
3. Render it with `DeviceMedia.render`.
4. Assert the output is 1080 × 1920 and lasts 2 s ± 0.1 s.
5. Log `Log.w("FfDiag", "prefit twice-frame blur export: $ms ms (before)")`.

The label is a `private const val LABEL = "before"`, which Task 6 changes to `"after"`.

Run: `./gradlew --offline -q :core:media:assembleDebugAndroidTest`
Expected: PASS (it compiles).

- [ ] **Step 3: Make the matrix**

Rename `media-tests` to `device-tests`, with `name: device-tests (API ${{ matrix.api }})`, `timeout-minutes: 120` and `strategy: { fail-fast: false, matrix: { include: [...] } }`:

| `api` | `target` |
|---|---|
| 26 | `google_apis` |
| 34 | `google_apis_playstore` |
| 36 | `google_apis_playstore_ps16k` |

The emulator runner takes `api-level: ${{ matrix.api }}`, `target: ${{ matrix.target }}`, `arch: x86_64` and `profile: pixel_2`, and keeps its options and script. The script must not skip a class silently on any API.

- [ ] **Step 4: Commit and push**

```bash
git add .github core/media/src/androidTest
git commit -F $SP/msg-t2.txt   # "CI: device tests on API 26, 34 and 36; measure a 2x-frame Blur export"
for i in 1 2 3 4; do if git push -q -u origin claude/blissful-franklin-lljftr 2>&1 | tail -2; then break; fi; sleep $((i*4)); done
```

- [ ] **Step 5: Read the run**

When the three `device-tests` jobs finish, read their logs.
Expected:
- each job reaches its tests;
- the API 34 job prints `prefit twice-frame blur export: … ms (before)`; copy that number into the ledger;
- failures on API 26 or 36 are listed in the ledger for Task 17, not fixed here.

If the `ps16k` image will not boot or the action refuses the target, API 36 uses `google_apis_playstore`, and the 16 KB check from Task 1 stands in for it (R8). Ledger this as a ruling.

Do not push again until this run's device jobs have finished and their logs are read.

---

### Task 3: App device tests I — the harness, test tags and navigation

**Files:**
- Modify: `gradle/libs.versions.toml` (versions `androidxTestOrchestrator = "1.6.1"`, `androidxTestServices = "1.6.0"`, `uiautomator = "2.4.1"`; the matching libraries)
- Modify: `app/build.gradle.kts`:
  - `testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"`;
  - `testInstrumentationRunnerArguments["clearPackageData"] = "true"`;
  - `testOptions { execution = "ANDROIDX_TEST_ORCHESTRATOR"; animationsDisabled = true }`;
  - `androidTestImplementation`: runner, core, ext junit, compose `ui-test-junit4`, uiautomator;
  - `androidTestUtil`: orchestrator and test-services;
  - `debugImplementation(compose ui-test-manifest)`.
- Create: `core/ui/src/main/kotlin/com/frameflow/studio/core/ui/TestTags.kt`
- Modify, adding tags only:
  - `core/designsystem/.../component/FfBottomBar.kt` (`FfNavItem` gains `testTag: String? = null`, applied to the item);
  - `app/.../FrameflowApp.kt` (the nav items' tags, and `Modifier.semantics { testTagsAsResourceId = true }` on the root);
  - `feature/home/.../HomeScreen.kt`;
  - `feature/gallery/.../MediaGrid.kt` and `SelectionTray.kt`;
  - `feature/editor/.../PreviewSurface.kt` (the play button and the time shown);
  - `feature/export/.../ExportScreen.kt`;
  - `feature/editor/.../photo/PhotoCanvas.kt`.
- Create: `app/src/androidTest/assets/clip-a.mp4`, `clip-b.mp4`, `photo.jpg`, `README.md`
- Create: `app/src/androidTest/kotlin/com/frameflow/studio/device/AppDevice.kt`, `TestMediaStore.kt`, `NavigationDeviceTest.kt`
- Create: `.github/scripts/app-tests.sh`; Modify: `.github/workflows/android.yml` (`device-tests` runs it after `media-tests.sh`)

**Interfaces:**
- Produces:
  ```kotlin
  object TestTags {
      fun tab(destinationName: String): String = "tab_" + destinationName.lowercase()   // tab_home, tab_projects, tab_ai_studio, tab_templates, tab_settings
      const val HOME_NEW_VIDEO = "home_new_video"
      const val HOME_NEW_PHOTO = "home_new_photo"
      fun galleryTile(mediaStoreId: Long): String = "gallery_tile_$mediaStoreId"
      const val GALLERY_CONFIRM = "gallery_confirm"
      const val EDITOR_PLAY = "editor_play"
      const val EDITOR_TIME = "editor_time"
      const val EXPORT_START = "export_start"
      const val PHOTO_CANVAS = "photo_canvas"
  }
  // app androidTest
  data class SeededMedia(val clipA: Uri, val clipB: Uri, val photo: Uri) { val clipAId: Long; val clipBId: Long; val photoId: Long }
  object AppDevice {
      fun grantPermissions()                 // pm grant through uiAutomation.executeShellCommand, for the API level
      fun seedMedia(): SeededMedia           // TestMediaStore.seed(context), idempotent
      fun str(@StringRes id: Int, vararg args: Any): String   // the target context's string
  }
  ```
- `TestMediaStore.seed` finds or inserts `clip-a.mp4` and `clip-b.mp4` in `Movies/FRAMEFLOW test`, and `photo.jpg` in `Pictures/FRAMEFLOW test`, by display name and folder:
  - API 29 and later: `RELATIVE_PATH` with `IS_PENDING`.
  - API 26–28: a file copy into the public folder, then `MediaScannerConnection.scanFile`, waited on with a latch.
- The permissions granted:
  - API 33+: `READ_MEDIA_VIDEO`, `READ_MEDIA_IMAGES`, `READ_MEDIA_AUDIO` and `POST_NOTIFICATIONS`;
  - below 33: `READ_EXTERNAL_STORAGE`;
  - 26–28: also `WRITE_EXTERNAL_STORAGE`;
  - always: `RECORD_AUDIO`.
- The gallery tile's id is the MediaStore row id the gallery item already carries. `EDITOR_TIME` sits on the text that shows the playhead's time.
- `GALLERY_CONFIRM` sits on the tray's action button, whatever its text.

- [ ] **Step 1: Make the fixtures**

Run:
```bash
cd app/src/androidTest/assets
ffmpeg -hide_banner -loglevel error -f lavfi -i "mandelbrot=s=1280x720:r=30" -f lavfi -i "sine=f=440:sample_rate=48000" -t 6 -c:v libx264 -preset veryfast -crf 30 -pix_fmt yuv420p -c:a aac -b:a 96k -movflags +faststart clip-a.mp4
ffmpeg -hide_banner -loglevel error -f lavfi -i "gradients=s=1280x720:r=30:speed=0.05" -f lavfi -i "sine=f=660:sample_rate=48000" -t 6 -c:v libx264 -preset veryfast -crf 30 -pix_fmt yuv420p -c:a aac -b:a 96k -movflags +faststart clip-b.mp4
ffmpeg -hide_banner -loglevel error -f lavfi -i "mandelbrot=s=2000x1500" -frames:v 1 -q:v 4 photo.jpg
for f in clip-a.mp4 clip-b.mp4; do ffprobe -v error -show_entries format=duration:stream=codec_name,width,height -of csv=p=0 $f; done; du -ck *.mp4 *.jpg | tail -1; cd -
```
Expected:
- `h264,1280,720` and `aac` for each clip, each about `6.0`;
- the three files under 2,500 KB in total.

The README holds the commands and says that no one owns the content.

- [ ] **Step 2: Write the navigation tests**

`NavigationDeviceTest` (`createAndroidComposeRule<MainActivity>()`; `@Before` calls `AppDevice.grantPermissions()`; nodes are found by tag or by `AppDevice.str(…)`, never by typed English):
- `everyTabOpens`: for each `TopLevelDestination`, tap `TestTags.tab(it.name)` and wait up to 5 s for the destination's title text.
- `everySettingsPageOpensAndBackReturns`:
  - each page row (AI on this phone, AI providers, Storage, Privacy, About, and About › Licences) opens a page showing its title, and `Espresso.pressBack()` returns to the row;
  - each choice row (theme, language, resolution, frame rate, aspect, photo duration, video format, video quality, photo format, photo quality) opens its chooser, and Back closes it.
- `helpAndSupportSendsItsLink`:
  1. Add `Instrumentation.ActivityMonitor(IntentFilter(Intent.ACTION_VIEW).apply { addDataScheme("https") }, Instrumentation.ActivityResult(0, null), true)` before tapping Help & support.
  2. Assert `monitor.waitForActivityWithTimeout(5_000)` was hit once.
  3. Assert the intent's data is the URL the Help row uses.
- `themeSwitchesToLightAndBack`: choose Light, and assert the theme row's summary shows the Light label. Choose Dark, and assert again.
- `languageSwitchesToMalayAndBack`:
  1. Choose Bahasa Melayu.
  2. Wait up to 10 s for the Settings title in Malay: `createConfigurationContext` with `Locale("ms")`, then `getString`.
  3. Choose English, and wait for the English title.

- [ ] **Step 3: Verify that they compile**

Run: `./gradlew :app:assembleDebugAndroidTest -q` (online once for the new libraries), then `./gradlew --offline -q :app:testDebugUnitTest :core:designsystem:testDebugUnitTest`.
Expected:
- before the tags exist: FAIL with unresolved references to `TestTags` or `FfNavItem.testTag`;
- after Step 4: PASS.

- [ ] **Step 4: Add the tags, the root flag, the script and the CI step**

`.github/scripts/app-tests.sh`:
1. Clears logcat and streams `'*:W'` to `build/device-results/app.log`.
2. Runs `./gradlew :app:connectedDebugAndroidTest --stacktrace "-Pandroid.testInstrumentationRunnerArguments.notClass=com.frameflow.studio.device.StoreScreenshotsDeviceTest"`.
3. Greps `FfDiag` and `StrictMode` lines from the log. StrictMode lines are summarised by the first FRAMEFLOW frame, with counts.
4. Copies `app/build/outputs/androidTest-results/connected` into `build/device-results/app`.
5. Exits with the Gradle status.

The `device-tests` job runs it after `media-tests.sh`, and fails if either fails.

Run: the Step 3 commands.
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add gradle/libs.versions.toml app core/ui core/designsystem feature .github
git commit -F $SP/msg-t3.txt   # "App device tests: orchestrator, fixtures, test tags, navigation"
```

---

### Task 4: App device tests II — the flows, memory and StrictMode

**Files:**
- Create in `app/src/androidTest/kotlin/com/frameflow/studio/device/`: `VideoProjectDeviceTest.kt`, `PhotoProjectDeviceTest.kt`, `AutoEditDeviceTest.kt`, `TemplateDeviceTest.kt`, `AiStudioDeviceTest.kt`, `EditorMemoryDeviceTest.kt`, `Flows.kt` (shared steps)
- Create: `app/src/debug/kotlin/com/frameflow/studio/DebugChecks.kt`; Create: `app/src/release/kotlin/com/frameflow/studio/DebugChecks.kt` (empty `install`)
- Modify: `app/src/main/kotlin/com/frameflow/studio/FrameflowApplication.kt` (calls `DebugChecks.install()` first in `onCreate`)

**Interfaces:**
- Consumes: Task 3's `TestTags`, `AppDevice`, `SeededMedia`.
- Produces:
  ```kotlin
  // Flows.kt
  fun AndroidComposeTestRule<*, *>.newVideoProject(media: SeededMedia)      // Home › New video › Video tab › clip A, clip B › Create; waits for "timeline"
  fun AndroidComposeTestRule<*, *>.newPhotoProject(media: SeededMedia)      // Home › New photo › Photo tab › photo › confirm; waits for PHOTO_CANVAS
  fun AndroidComposeTestRule<*, *>.playheadSeconds(): Double                 // parses EDITOR_TIME's text (m:ss or m:ss.f)
  // DebugChecks (debug source set)
  object DebugChecks { fun install() }  // StrictMode: thread policy detectDiskReads/Writes/Network + penaltyLog; VM policy detectLeakedClosableObjects/LeakedSqlLiteObjects/ActivityLeaks + penaltyLog
  ```
  `release` and `preview` get the empty `install()` through the `release` source set. Set `preview`'s `sourceSets` to use `src/release/kotlin` too, if `matchingFallbacks` doesn't already give it.

- [ ] **Step 1: Write the flow tests**

- `VideoProjectDeviceTest`:
  - `twoPickedClipsShowTheirOrderAndOpenTheEditor`:
    1. Seed the media and open Home › New video.
    2. Tap clip A's tile, then clip B's. Their `stateDescription` must be `AppDevice.str(gallery_cd_selected, 1)` and `(…, 2)`.
    3. Tap Create. The timeline must show two `timeline_clip_` nodes.
  - `playingMovesThePlayhead`: tap `EDITOR_PLAY`, wait 2 s, tap it again. `playheadSeconds()` must have risen by 1.0 to 3.0.
  - `recreationKeepsTheClipsAndThePlayhead`:
    1. Play to about 2 s, then pause.
    2. `activityRule.scenario.recreate()`.
    3. Still two clips, and `playheadSeconds()` within 0.5 of the value before.
  - `aRealRotationKeepsTheProject`: `UiDevice.setOrientationLandscape()`, wait for idle, `setOrientationNatural()`, `unfreezeRotation()`. Still two clips.
  - `exportFromTheEditorSavesAVideoOfTheProjectsLength`:
    1. Remember the time before.
    2. Tap the editor's Export, then `EXPORT_START`.
    3. Wait up to 180 s for the export screen's saved text.
    4. Query MediaStore Video for rows with `DATE_ADDED` ≥ that time. Exactly one must be new, with `DURATION` within 200 ms of 12,000 ms (the two 6 s clips).
- `PhotoProjectDeviceTest.filterSurvivesRecreationAndExportSaves`:
  1. Make a new photo project and open the Filters tool.
  2. Tap the first look after "None", and remember its name.
  3. `recreate()`. The look must still show as selected.
  4. Export › Start, and wait up to 60 s for the saved text.
- `AutoEditDeviceTest.autoEditOfTwoClipsPlaysAndOpensInTheEditor`:
  1. Home › Auto Edit › clip A, clip B › confirm.
  2. Wait up to 240 s for the result's play control, and play for 2 s.
  3. Tap "Open in editor". The timeline appears.
- `TemplateDeviceTest.firstVideoTemplateFilledWithTheClipsOpensInTheEditor`:
  1. Templates tab › the first poster whose template has video placeholders.
  2. Fill each placeholder with clip A or B in turn.
  3. Wait up to 180 s for the result.
  4. Open in editor. The timeline appears.
- `AiStudioDeviceTest.everyFeatureShowsAStatusAndAnAvailableOneOpens`:
  1. Scroll the list. Every feature row's status text must be one of the four status labels.
  2. Tap the first row whose status is Available and whose place is on this phone. Its screen title appears.
- `EditorMemoryDeviceTest.fiveOpensOfTheEditorGrowPssByLessThan40Mb`:
  1. Make the video project, then go back to Projects.
  2. Five times: open the project, wait for the timeline, go Back, run `Runtime.getRuntime().gc()` twice with 500 ms sleeps, and read `Debug.getPss()` (KB).
  3. Log `FfDiag memory editor pss_kb=<list>` and `FfDiag memory editor open pss_kb=<PSS read while the first editor is open>`.
  4. Assert `pss[4] - pss[0] < 40 * 1024`.

Run: `./gradlew --offline -q :app:assembleDebugAndroidTest`
Expected: FAIL to compile until `Flows.kt` exists, then PASS.

- [ ] **Step 2: Add `DebugChecks` and call it**

Run: `./gradlew --offline -q :app:assembleDebug :app:assemblePreview :app:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 3: Commit and push**

```bash
git add app
git commit -F $SP/msg-t4.txt   # "App device tests: video, export, photo, Auto Edit, template, AI Studio, memory; StrictMode in debug"
for i in 1 2 3 4; do if git push -q -u origin claude/blissful-franklin-lljftr 2>&1 | tail -2; then break; fi; sleep $((i*4)); done
```
Read the run's three `device-tests` logs when they finish. List every failing app test in the ledger for Task 17, and copy the memory `FfDiag` lines.

---

### Task 5: The Baseline Profile module, the start-up benchmark, the minified journey and the release-checks job

**Files:**
- Modify: `gradle/libs.versions.toml`:
  - versions `baselineprofile = "1.5.0"`, `benchmarkMacro = "1.5.0"`, `profileinstaller = "1.4.1"`;
  - plugins `android-test = { id = "com.android.test", version.ref = "agp" }` and `baselineprofile = { id = "androidx.baselineprofile", version.ref = "baselineprofile" }`;
  - libraries `androidx-benchmark-macro-junit4` and `androidx-profileinstaller`.
- Modify: `build.gradle.kts` (both plugins `apply false`); `settings.gradle.kts` (`include(":baselineprofile")`)
- Create: `build-logic/convention/src/main/kotlin/AndroidTestConventionPlugin.kt` (`frameflow.android.test`: applies `com.android.test`, SDK levels from `FrameflowSdk`, `minSdk = 28`, `targetSdk = 36`); register it in `build-logic/convention/build.gradle.kts` and the catalogue
- Create: `baselineprofile/build.gradle.kts`, `baselineprofile/src/main/AndroidManifest.xml`
- Create: `baselineprofile/src/main/kotlin/com/frameflow/studio/baselineprofile/Journeys.kt`, `BaselineProfileGenerator.kt`, `StartupBenchmark.kt`, `MinifiedJourneyTest.kt`
- Modify: `app/build.gradle.kts`:
  - the `baselineprofile` plugin;
  - `baselineProfile { mergeIntoMain = true; automaticGenerationDuringBuild = false; saveInSrc = true }`;
  - `implementation(libs.androidx.profileinstaller)`;
  - `baselineProfile(project(":baselineprofile"))`.
- Create: `.github/scripts/release-checks.sh`; Modify: `.github/workflows/android.yml` (job `release-checks`)

**Interfaces:**
- Consumes: Task 3's tags (through `testTagsAsResourceId`, as resource ids `By.res("home_new_video")` and so on) and the fixtures in `app/src/androidTest/assets`.
- Produces:
  ```kotlin
  // Journeys.kt (UiAutomator, target package = "com.frameflow.studio")
  fun MacrobenchmarkScope.grantAndSeed()            // pm grant (shell) for the target; media already pushed by the job
  fun MacrobenchmarkScope.visitEveryTab()
  fun MacrobenchmarkScope.scrollTemplatesAndOpenOne()
  fun MacrobenchmarkScope.makeVideoProjectAndPlay()  // Home › New video › first seeded clip › Create › play 2 s › Back
  fun UiDevice.makeVideoProjectAndPlay(packageName: String)   // the same, for MinifiedJourneyTest
  ```
  - `BaselineProfileGenerator.generate`: `BaselineProfileRule().collect("com.frameflow.studio", includeInStartupProfile = true)`, running cold start to Home, `visitEveryTab()`, `scrollTemplatesAndOpenOne()` and `makeVideoProjectAndPlay()`.
  - `StartupBenchmark.startupWithoutProfile` and `startupWithProfile`: `MacrobenchmarkRule().measureRepeated(packageName = "com.frameflow.studio", metrics = listOf(StartupTimingMetric()), compilationMode = CompilationMode.None()` (or `CompilationMode.Partial(BaselineProfileMode.Require)`), `startupMode = StartupMode.COLD, iterations = 8) { pressHome(); startActivityAndWait() }`.
  - `MinifiedJourneyTest.makesAVideoProjectAndPlaysIt`: a plain UiAutomator test against the installed benchmark build. It asserts that the time shown has moved after 2 s of play.

- [ ] **Step 1: Add the module, the plugin and the journeys**

Run: `./gradlew -q :baselineprofile:assemble :app:assemblePreview` (online the first time), then `./gradlew --offline -q tasks --all | grep -E "generate(Release)?BaselineProfile|connectedBenchmarkReleaseAndroidTest" | head`
Expected:
- PASS;
- the task list shows `:app:generateReleaseBaselineProfile` and `:baselineprofile:connectedBenchmarkReleaseAndroidTest`.

If the plugin fails with AGP 9.5.3, follow the fallback in spec §7.1: two app build types, `profiling` (not minified) and `benchmark` (minified), both `isProfileable = true`, `initWith(release)` and signed with the preview key, with the module targeting them. Ledger it.

If the generated benchmark build types are unsigned, set `signingConfigs.preview` on them with `buildTypes.matching { it.name.startsWith("benchmark") || it.name.startsWith("nonMinified") }.configureEach { … }`. Ledger it.

- [ ] **Step 2: Write `release-checks.sh` and the job**

The job `release-checks` (`needs: build` is not used; it builds for itself) runs on the API 34 `google_apis_playstore` x86_64 `pixel_2` emulator, `timeout-minutes: 90`. Before the emulator it runs `./gradlew :app:assemblePreview`. The script:
1. Seeds the media:
   - `adb shell mkdir -p "/sdcard/Movies/FRAMEFLOW test" "/sdcard/Pictures/FRAMEFLOW test"`;
   - `adb push` the three fixtures into those folders;
   - wait until `adb shell content query --uri content://media/external/video/media --projection _display_name` lists both clips (up to 30 s).
2. Runs the monkey:
   - `adb install -r app/build/outputs/apk/preview/app-preview.apk`;
   - `pm grant` the preview package's permissions;
   - `adb shell monkey -p com.frameflow.studio.preview -s 7 --throttle 120 --pct-syskeys 0 -v 3000 > build/monkey.txt`;
   - print its last 40 lines;
   - `adb logcat -d | grep -E "frameflow|AndroidRuntime|FATAL"` (last 300 lines) into the log;
   - fail if `grep -E "// CRASH|// NOT RESPONDING" build/monkey.txt` finds anything.
3. Generates the profile:
   - `./gradlew :app:generateReleaseBaselineProfile --stacktrace`;
   - then, for `app/src/main/generated/baselineProfiles/baseline-prof.txt`, print `profile rules: <count>`, the counts of added and removed rules against `git show HEAD:<path>` (0 and all-added when none is committed), and `FRAMEFLOW-BASELINE-PROFILE-BEGIN`, `gzip -9c <file> | base64 -w 0`, `FRAMEFLOW-BASELINE-PROFILE-END`.
4. Runs the benchmark:
   - `./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest "-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=Macrobenchmark" "-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR"`;
   - a `python3 -I` reader of `baselineprofile/build/outputs/connected_android_test_additional_output/**/*benchmarkData.json` prints `FfDiag startup <test name>: median <ms> min <ms> max <ms> (timeToInitialDisplayMs, emulator)` for each test.
5. Runs the minified journey: `./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.frameflow.studio.baselineprofile.MinifiedJourneyTest"`.
6. Exits non-zero if any part failed. It always runs every part.

Run: `bash -n .github/scripts/release-checks.sh && ./gradlew --offline -q :baselineprofile:assemble`
Expected: no syntax error; PASS.

- [ ] **Step 3: Commit and push**

```bash
git add gradle settings.gradle.kts build.gradle.kts build-logic baselineprofile app/build.gradle.kts .github
git commit -F $SP/msg-t5.txt   # "Baseline Profile module, start-up benchmark, minified journey, release checks with the monkey"
for i in 1 2 3 4; do if git push -q -u origin claude/blissful-franklin-lljftr 2>&1 | tail -2; then break; fi; sleep $((i*4)); done
```
When `release-checks` finishes, read its log:
- copy the monkey result and the startup `FfDiag` lines into the ledger;
- decode the profile block into `app/src/main/generated/baselineProfiles/baseline-prof.txt` with `base64 -d | gunzip`, to be committed in Task 18;
- list any failure for Task 17.

---

### Task 6: Large pictures are shrunk to the size they are drawn at, before their colour and effects

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/preview/PreFit.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/preview/CompositionFactory.kt` (`pictureItem`)
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/preview/PreFitTest.kt`, `CompositionFactoryTest.kt`
- Modify: `core/media/src/androidTest/.../LargeClipDeviceTest.kt` (`LABEL = "after"`)

**Interfaces:**
- Produces:
  ```kotlin
  internal object PreFit {
      /** The factor (below 1) a picture of width × height is first shrunk by, or null when it is drawn at its own size or larger. */
      fun scale(width: Int, height: Int, frameWidth: Int, frameHeight: Int, largestPlacementScale: Float): Float?
      /** The largest scale the clip's placement and keyframes reach (1 when it has neither); × 1.25 when an easing can overshoot. */
      fun largestPlacementScale(clip: Clip): Float
  }
  /** Shrinks its input to PreFit.scale of it, worked out from the input's own size, so rotation and crop are already in it. */
  internal class PreFitEffect(val frameWidth: Int, val frameHeight: Int, val largestPlacementScale: Float) : MatrixTransformation
  ```
  - `scale` is `min(frameWidth / width, frameHeight / height) * largestPlacementScale`, the size the `LAYOUT_SCALE_TO_FIT` fit and the placement then draw it at. It returns null when that is 1 or more.
  - `PreFitEffect.configure(w, h)` gives `Size(round(w * s), round(h * s))`, at least 1 × 1, or the input size when `s` is null. `isNoOp(w, h)` is true when `s` is null. `getMatrix` is the identity.
  - In `pictureItem`, the effect sits right after `clip.transform.videoEffects()` and before `gradeEffects`, `clipEffects` and `keyAndMaskOf`. It applies to the preview and the export alike.
- The spec says "a scale to fit the frame". The factor here includes the placement's largest zoom, so a zoomed clip keeps the pixels it shows. Ledger this as a ruling: it only ever shrinks less than the spec's fit, and the look is unchanged.

- [ ] **Step 1: Write the failing tests**

`PreFitTest`:
- `pictureLargerThanTheFrameShrinksToItsDrawnSize`: `scale(3840, 2160, 720, 1280, 1f)` is `0.1875f` (± 1e-4).
- `pictureNoLargerThanItsDrawnSizeIsLeftAlone`: `scale(640, 360, 720, 1280, 1f)` is null.
- `zoomedLargeClipKeepsThePixelsItsZoomNeeds`: `scale(3840, 2160, 720, 1280, 4f)` is `0.75f`.
- `zoomBeyondTheSourceSizeIsLeftAlone`: `scale(3840, 2160, 720, 1280, 6f)` is null.
- `rotatedLargeClipIsFittedByItsUprightSize`: `PreFitEffect(720, 1280, 1f).configure(2160, 3840)` is `Size(720, 1280)`, and `.configure(3840, 2160)` is `Size(720, 405)`.
- `smallInputMakesTheEffectANoOp`: `PreFitEffect(720, 1280, 1f).isNoOp(640, 360)` is true.
- `largestPlacementScaleReadsKeyframes`: a clip with placement scale 1.5 and keyframes at scales 2 and 3 (smooth easing) gives `3f`.

`CompositionFactoryTest`:
- `largeClipIsShrunkBeforeItsColourAndEffects`: a 3840 × 2160 video with a grade and one Blur. The picture item's video effects hold one `PreFitEffect`, after the transform effects and before the first `ColorGradeEffect` and `ClipEffect`.
- `photoItemsGetThePreFitToo`: the same for an image asset.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*PreFitTest' --tests '*CompositionFactoryTest'`
Expected: FAIL on the unresolved `PreFit` and `PreFitEffect`.

- [ ] **Step 3: Implement `PreFit`, `PreFitEffect` and the insertion in `pictureItem`**

Read the easing enum. The 1.25 factor applies only if an easing value overshoots its end points.

- [ ] **Step 4: Run them to verify they pass, and run the module**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest :core:media:assembleDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/media
git commit -F $SP/msg-t6.txt   # "Shrink pictures larger than their drawn size before colour, effects, key and mask"
```
The 2× Blur "after" number comes from the next CI run. Copy it into the ledger next to the "before" one.

---

### Task 7: LUTs are read before an export's composition, and a silent export's track is 32 kbps

**Files:**
- Modify: `core/media/.../preview/CompositionFactory.kt` (inject `@IoDispatcher io`; add `readLuts`; `build` gains `luts`)
- Modify: `core/media/.../export/VideoExporter.kt`, `core/media/.../export/ExportRules.kt`
- Modify: every place that constructs `CompositionFactory` in tests (`DeviceMedia.factory`, `CompositionFactoryTest`, any fakes)
- Test: `core/media/src/test/.../preview/CompositionFactoryTest.kt`, `core/media/src/test/.../export/ExportRulesTest.kt`
- Create: `core/media/src/androidTest/.../SilentExportDeviceTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  // CompositionFactory
  suspend fun readLuts(plan: RenderPlan): Map<FilterChoice, Lut3d?>     // every graded clip's filter, read on io
  fun build(plan: RenderPlan, canvas: Canvas, projectId: String, target: RenderTarget = RenderTarget.Preview, luts: Map<FilterChoice, Lut3d?>? = null): Composition?
  // ExportRules
  const val SILENT_AUDIO_BPS = 32_000
  fun audioBitrate(settings: VideoExportSettings, hasSound: Boolean): Int   // hasSound ? settings.audioKbps * 1000 : SILENT_AUDIO_BPS
  ```
  - With `luts` given, `gradeEffects` takes the LUT from the map. A choice missing from the map falls back to `lutSource.lut`.
  - `VideoExporter.export` calls `readLuts(plan)` after `warm(plan)`, and passes the map to `build`.
  - The audio encoder settings take `audioBitrate(settings, plan.hasSound)`.
  - "No sound source" is `RenderPlan.hasSound == false`: no piece on an audio lane, and no clip with a sound track at a volume above 0.

- [ ] **Step 1: Write the failing tests**

`CompositionFactoryTest`:
- `exportBuildTakesItsLutsFromTheMapItWasGiven`: a `LutSource` fake counts its calls. `build(plan, canvas, id, RenderTarget.Export(…), luts = factory.readLuts(plan))`, called inside `runTest`, leaves the count at the number of distinct filters `readLuts` read (one), and `build` adds none.
- `readLutsReadsEachFilterOnce`: two clips with the same imported filter give one call and a map of one entry.

`ExportRulesTest`:
- `silentExportAsksFor32Kbps`: `audioBitrate(settings(audioKbps = 192), hasSound = false)` is `32_000`.
- `exportWithSoundAsksForItsSetting`: with `hasSound = true` it is `192_000`.

If `RenderPlannerTest` has no case for it, add `clipsAtVolumeZeroWithNoAudioLaneHaveNoSound`: a plan of one clip at volume 0 and no audio lane has `hasSound == false`.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*CompositionFactoryTest' --tests '*ExportRulesTest' --tests '*RenderPlannerTest'`
Expected: FAIL on the unresolved `readLuts` and `audioBitrate`. The planner test may already pass; note it in the ledger as pinning existing behaviour.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Write the device test**

`SilentExportDeviceTest.silentExportsAudioAveragesAtMost48Kbps`:
1. A 10 s `TestMedia.twoColourVideo` clip at volume 0, exported at 720p.
2. Read the audio track with `MediaExtractor`, and sum its sample sizes. `bits / seconds` must be ≤ 48,000.
3. Log `FfDiag silent export: file <bytes> B, audio <bps> bit/s`.

Run: `./gradlew --offline -q :core:media:testDebugUnitTest :core:media:assembleDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/media
git commit -F $SP/msg-t7.txt   # "Read LUTs on I/O before an export's composition; 32 kbps silent tracks"
```

---

### Task 8: One reader per clip for the filmstrip

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/thumbnail/ReaderPool.kt`, `FrameReaders.kt`
- Modify: `core/media/.../thumbnail/MediaBitmaps.kt` (an overload that takes a retriever), `VideoFrameFetcher.kt` (`Factory(context, readers)`)
- Modify: `app/src/main/kotlin/com/frameflow/studio/FrameflowApplication.kt` (injects `FrameReaders` and passes it to the factory)
- Test: `core/media/src/test/.../thumbnail/ReaderPoolTest.kt`, `VideoFrameFetcherTest.kt`
- Create: `core/media/src/androidTest/.../FilmstripDeviceTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  class ReaderPool<K : Any, R : Any>(
      private val scope: CoroutineScope,
      private val open: (K) -> R,
      private val close: (R) -> Unit,
      private val capacity: Int = 3,
      private val idleMillis: Long = 10_000,
  ) {
      suspend fun <T> use(key: K, read: (R) -> T): T
      suspend fun closeAll()
  }
  @Singleton class FrameReaders @Inject constructor(@ApplicationContext context: Context, @ApplicationScope scope: CoroutineScope) {
      suspend fun <T> use(uri: String, read: (MediaMetadataRetriever) -> T): T
  }
  // MediaBitmaps
  fun videoFrameCovering(retriever: MediaMetadataRetriever, atUs: Long, widthPx: Int, heightPx: Int): Bitmap?
  ```
  - Uses of one key run one at a time, through that entry's `Mutex`.
  - A fourth key closes the least recently used entry: at once if it is idle, or right after its current use.
  - An entry unused for `idleMillis` is closed.
  - When `read` throws, the reader is closed and dropped, and the exception is rethrown.
  - A failed `open` caches nothing.
  - `FrameReaders` opens `MediaMetadataRetriever().apply { setDataSource(context, uri.toUri()) }` and closes with `release()`. `MediaMetadataRetriever` is not `AutoCloseable` before API 29, hence `close`.
  - Use the application scope `StartupTasks` already gets. Its qualifier is whatever `core:common` defines.

- [ ] **Step 1: Write the failing tests**

`ReaderPoolTest` (`runTest`; the pool's scope is `backgroundScope`; `open` and `close` record calls):
- `sameKeyReusesOneReader`: two uses of `"a"` give one open.
- `fourthKeyClosesTheLeastRecentlyUsed`: uses of a, b, c, a, d close exactly `b`.
- `readerIdleForTenSecondsIsClosed`: after one use, `advanceTimeBy(9_999)` closes nothing; `advanceTimeBy(2)` closes it.
- `usesOfOneKeyRunOneAtATime`: two concurrent uses of `"a"`, each suspending inside `read` on a `CompletableDeferred`, never overlap (an in-use counter never exceeds 1).
- `evictedReaderInUseClosesAfterItsUse`: while a use of `"a"` is suspended, uses of b, c and d don't close `"a"` until that use returns.
- `readerThatFailsIsClosedAndOpenedAgain`: a `read` that throws closes the reader, and the next use opens a new one (two opens, one close).
- `failedOpenCachesNothing`: an `open` that throws once is retried by the next use.

`VideoFrameFetcherTest` keeps passing with the factory's new constructor.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*ReaderPoolTest'`
Expected: FAIL on the unresolved `ReaderPool`.

- [ ] **Step 3: Implement the pool, `FrameReaders`, the overload, the factory and the wiring**

- [ ] **Step 4: Write the device test**

`FilmstripDeviceTest.twentyFramesOfOneClip`:
1. A 10 s `TestMedia.textureVideo`.
2. Through `FrameReaders.use` and the new `videoFrameCovering`, read 20 frames at 0.5 s steps, at 96 × 170 px.
3. Assert every frame is non-null.
4. Log `FfDiag filmstrip 20 frames: <ms> ms (one reader)`.
5. For comparison, read the same 20 through the old per-frame `MediaBitmaps.videoFrameCovering(context, …)`, and log `(a reader per frame)`.

Run: `./gradlew --offline -q :core:media:testDebugUnitTest :app:assemblePreview :core:media:assembleDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/media app/src/main
git commit -F $SP/msg-t8.txt   # "Filmstrip: one reader per clip, three kept, released after 10 s idle"
```

---

### Task 9: The start-up storage sweep

**Files:**
- Modify: `core/data/.../project/ProjectDocumentStore.kt` (`projectIds`, `sweepMedia`)
- Modify: `core/data/.../project/ProjectRepository.kt`, `DefaultProjectRepository.kt` (`sweepMedia`)
- Modify: `core/testing/.../FakeProjectRepository.kt` (implements it and counts calls)
- Modify: `app/src/main/kotlin/com/frameflow/studio/StartupTasks.kt`
- Test: `core/data/src/test/.../project/ProjectDocumentStoreTest.kt`, `DefaultProjectRepositoryTest.kt`; `app/src/test/.../StartupTasksTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  // ProjectDocumentStore
  fun projectIds(): List<String>                                   // folders under the root whose names are valid ids
  fun sweepMedia(id: String, modifiedBeforeMillis: Long): Int      // files deleted
  // ProjectRepository
  suspend fun sweepMedia(): Int
  const val MEDIA_SWEEP_MIN_AGE_MILLIS: Long = 60L * 60 * 1_000      // in ProjectRepository.kt
  ```
  `sweepMedia(id, …)` runs under the store's lock for `id`:
  1. `project.json` must exist and decode. The backup and every snapshot that exists must decode. If any fails, nothing is deleted and the result is 0.
  2. The names kept are every `ff-project:([A-Za-z0-9._-]{1,100})` value in the text of `project.json`, its backup, every snapshot, and every other file in the project folder whose name starts with `project.json` (the temp and `.damaged` copies, text only).
  3. Only regular files directly in `media/` are deleted, and only when their name is not kept and their `lastModified` is before `modifiedBeforeMillis`. Nothing outside `media/` is touched, nor anything in a sub-folder of it.
- `DefaultProjectRepository.sweepMedia()` does this for each id in `store.projectIds()`, trashed projects included:
  1. Take `lockFor(id).withLock`.
  2. Skip the project if `sessions[id] != null`.
  3. Call `store.sweepMedia(id, clock.nowMillis() - MEDIA_SWEEP_MIN_AGE_MILLIS)`.
  4. Catch and log per project, and sum the results.
- The one-hour age floor is a plan ruling: a file written by a flow that saves the file before the document cannot be swept in between. The cost is that an orphan from the last hour waits for a later start.
- `StartupTasks.run()` order: `rebuild project index` (Task 10), `purge trash`, `sweep project media`, then the existing steps.

- [ ] **Step 1: Write the failing tests**

`ProjectDocumentStoreTest` (temp root; files get old `lastModified` with `setLastModified(0)` unless a test says otherwise):
- `sweepDeletesOnlyUnreferencedMediaFiles`: a document naming `ff-project:rec-1.m4a`, and media `rec-1.m4a` and `rec-2.m4a`. The sweep returns 1, and only `rec-2.m4a` is gone.
- `sweepKeepsFilesNamedByTheBackupOrAnySnapshot`: `rec-2` named only in the backup, `rec-3` only in a snapshot. Both stay.
- `sweepKeepsEverythingWhenASnapshotDoesNotDecode`: a truncated snapshot file. The sweep returns 0, and every media file stays.
- `sweepKeepsEverythingWhenTheDocumentIsMissing`: no `project.json`. Returns 0.
- `sweepKeepsFilesNewerThanTheCutoff`: an unreferenced file with `lastModified` = cutoff + 1 stays.
- `sweepNeverTouchesAnythingOutsideMedia`: an unreferenced thumbnail, a stray file in the project folder, and a file in `media/sub/` all stay.
- `sweepCountsNamesInADamagedCopy`: `project.json.damaged` naming `rec-4` keeps it.

`DefaultProjectRepositoryTest`:
- `sweepSkipsAProjectOpenInASession`: an open session's project keeps its unreferenced old file.
- `sweepCleansAClosedProject`: after the session closes, the file goes.

`StartupTasksTest`:
- `startupSweepsProjectMediaAfterPurgingTrash`: the fake repository records the call order `purgeTrash`, then `sweepMedia`.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:data:testDebugUnitTest --tests '*ProjectDocumentStoreTest' --tests '*DefaultProjectRepositoryTest' :app:testDebugUnitTest --tests '*StartupTasksTest'`
Expected: FAIL on the unresolved `sweepMedia`.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to verify they pass, with every module that implements `ProjectRepository`**

Run: `./gradlew --offline -q :core:data:testDebugUnitTest :core:testing:compileDebugKotlin :app:testDebugUnitTest :feature:projects:testDebugUnitTest :feature:editor:compileDebugUnitTestKotlin`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/data core/testing app/src
git commit -F $SP/msg-t9.txt   # "Sweep unreferenced project media at start-up"
```

---

### Task 10: Rebuilding the project index

**Files:**
- Modify: `core/data/.../project/ProjectRepository.kt`, `DefaultProjectRepository.kt` (`rebuildIndex`), `core/testing/.../FakeProjectRepository.kt`, `app/.../StartupTasks.kt`
- Test: `DefaultProjectRepositoryTest.kt`, `StartupTasksTest.kt`

**Interfaces:**
- Produces: `suspend fun rebuildIndex(): Int` (rows added).
  - For each id in `store.projectIds()`, under `lockFor(id).withLock`, when `dao.get(id) == null`, it calls `store.read(id)`:
    - `Ok` or `Recovered` → `dao.upsert(document.toEntity(previous = null))`, as an active project, with the thumbnail file if `store.thumbnailFile(id)` has one;
    - `Missing` or `Unreadable` → skipped.
  - Rows are never removed or changed.
- `deletePermanently` and the trash purge must not leave a window in which a half-deleted folder is read back. Check that they delete the folder under `lockFor(id)` before or with the row. If they don't, make them take the lock. Ledger what you find.

- [ ] **Step 1: Write the failing tests**

`DefaultProjectRepositoryTest`:
- `rebuildIndexAddsARowForAFolderWithoutOne`: write a document through the store only. `rebuildIndex()` returns 1, and `observeProjects()` lists it with its name.
- `rebuildIndexUsesTheBackupWhenTheDocumentIsDamaged`: a garbage `project.json` and a good backup give 1, with the backup's name.
- `rebuildIndexSkipsAFolderWithoutAnyDocument`: a folder holding only `media/` gives 0.
- `rebuildIndexNeverRemovesOrChangesRows`: an existing trashed project stays trashed, and its row is unchanged.

`StartupTasksTest`:
- `startupRebuildsTheIndexFirst`: the recorded order starts `rebuildIndex`, `purgeTrash`, `sweepMedia`.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:data:testDebugUnitTest --tests '*DefaultProjectRepositoryTest' :app:testDebugUnitTest --tests '*StartupTasksTest'`
Expected: FAIL on the unresolved `rebuildIndex`.

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run them to verify they pass**

Run: the Task 9 Step 4 command.
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/data core/testing app/src
git commit -F $SP/msg-t10.txt   # "Rebuild missing project index rows from project folders at start-up"
```

---

### Task 11: Cancel after the gallery copy, and a failed `.ffproj` export

**Files:**
- Modify: `feature/export/.../ExportManager.kt`; Test: `feature/export/src/test/.../ExportManagerTest.kt` (and `ExportFakes.kt`: a save gate)
- Modify: `core/data/.../files/DocumentStreams.kt` (`delete`), `core/testing/.../FakeDocumentStreams.kt`
- Modify: `feature/projects/.../ProjectsViewModel.kt`, `ProjectsScreen.kt` (message), strings ×3
- Test: `feature/projects/src/test/.../ProjectsViewModelTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  // DocumentStreams
  suspend fun delete(uri: String): Boolean        // DocumentsContract.deleteDocument; false on refusal or any exception
  // FakeDocumentStreams
  val deleted: List<String>; var refuseDelete: Boolean
  // ProjectsMessage
  ExportFailedPartial
  ```
- `ExportManager.run`: once `engine.save` starts, the save and the move to `Done` run in `withContext(NonCancellable)`. `cancel()` does nothing while saving; a `saving` flag is set just before the save. So Cancel after the copy has begun ends as `Done`, with the screen and the notification showing Saved. A save that throws still ends as `Failed`.
- `ProjectsViewModel.onExportTarget(uri)`: on failure it calls `documents.delete(uri)`. Deleted → `ExportFailed` (as now). Refused → `ExportFailedPartial`.
- The new string is `projects_message_export_partial`:
  - en "Couldn\'t save the project file. The file left in that folder may be incomplete."
  - ms "Fail projek tidak dapat disimpan. Fail yang tertinggal dalam folder itu mungkin tidak lengkap."
  - in "File proyek tidak dapat disimpan. File yang tertinggal di folder itu mungkin tidak lengkap."

- [ ] **Step 1: Write the failing tests**

`ExportManagerTest`:
- `cancelWhileSavingEndsAsSaved`: the fake engine's save suspends on a gate. `cancel()` during it, then open the gate. The state is `Done` with the saved uri.
- `saveFailureAfterCancelStillFails`: the gated save throws after `cancel()`. The state is `Failed`.
- `cancelDuringRenderStillCancels` (if not already covered): `Idle`, and no save.

`ProjectsViewModelTest`:
- `failedExportDeletesTheHalfWrittenFile`: a stream that throws on write. `deleted` holds the uri, and the message is `ExportFailed`.
- `failedExportThatCannotDeleteSaysTheFileMayBeIncomplete`: with `refuseDelete = true`, the message is `ExportFailedPartial`.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :feature:export:testDebugUnitTest --tests '*ExportManagerTest' :feature:projects:testDebugUnitTest --tests '*ProjectsViewModelTest'`
Expected: FAIL. The cancel test ends `Idle`, not `Done`. `deleted` and `ExportFailedPartial` are unresolved.

- [ ] **Step 3: Implement, with the strings in en, ms and in**

- [ ] **Step 4: Run them to verify they pass**

Run: the Step 2 command, plus `:core:data:testDebugUnitTest`.
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add feature/export feature/projects core/data core/testing
git commit -F $SP/msg-t11.txt   # "Cancel after the gallery copy ends as Saved; a failed project export removes its file"
```

---

### Task 12: Sounds the phone cannot decode, and album covers' rotation

**Files:**
- Modify: `core/media/.../probe/MediaProbe.kt` (`AndroidMediaProbe` gains `AudioDecoders`; `readAudio` refuses)
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/probe/SoundFormats.kt`
- Modify: the Hilt module that provides `AndroidMediaProbe` (binds `AudioDecoders` to `DeviceAudioDecoders`)
- Modify: `feature/editor/.../EditorViewModel.kt` (the sound add, near line 2721), `EditorScreen.kt` (message), strings ×3
- Modify: `core/media/.../store/MediaStoreSource.kt` (`DeviceAlbum.coverRotationDegrees`), `AlbumGrouping.kt`, `feature/gallery/.../AlbumList.kt`
- Test: `core/media/src/test/.../probe/AndroidMediaProbeTest.kt`, `SoundFormatsTest.kt`, `core/media/src/test/.../store/AlbumGroupingTest.kt`, `feature/editor/src/test/.../EditorViewModelTest.kt`
- Create: `core/media/src/androidTest/assets/ac3-sound.mp4` (ffmpeg), `core/media/src/androidTest/.../UndecodableSoundDeviceTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  class UnsupportedSoundFormatException(val formatName: String) : MediaProbeException("No decoder for $formatName")   // MediaProbeException becomes open if it is not
  fun interface AudioDecoders { fun canDecode(format: MediaFormat): Boolean }
  class DeviceAudioDecoders @Inject constructor() : AudioDecoders   // MediaCodecList(REGULAR_CODECS).findDecoderForFormat(format) != null
  object SoundFormats { fun displayName(mime: String): String }
  // EditorMessage
  data class SoundFormatUnsupported(val formatName: String) : EditorMessage
  // DeviceAlbum
  val coverRotationDegrees: Int = 0
  ```
  - `readAudio` collects every audio track's `MediaFormat`. If none of them `canDecode`, it throws `UnsupportedSoundFormatException(SoundFormats.displayName(firstAudioMime))`. One decodable track is enough.
  - `displayName`: `audio/ac3` → "AC-3", `audio/eac3` → "E-AC-3", `audio/eac3-joc` → "E-AC-3", `audio/ac4` → "AC-4", `audio/vnd.dts` → "DTS", `audio/vnd.dts.hd` → "DTS-HD", `audio/true-hd` → "TrueHD". Anything else is the subtype without a leading `x-`, upper-cased (`audio/x-ape` → "APE").
  - The editor's sound add shows `SoundFormatUnsupported` when the probe's failure is that exception, and keeps its current message otherwise.
  - Auto Edit's phone song already refuses an unreadable file before any work, with its own message. It keeps that message (a plan ruling; the cost is that it doesn't name the format).
- The new string is `editor_message_sound_format`:
  - en "This phone can\'t play this sound\'s format (%1$s)."
  - ms "Telefon ini tidak dapat memainkan format bunyi ini (%1$s)."
  - in "Ponsel ini tidak dapat memutar format suara ini (%1$s)."
- Album covers: `AlbumGrouping` copies the cover item's orientation into `coverRotationDegrees`, and `AlbumList` passes it to `MediaThumbnail(…, rotationDegrees = album.coverRotationDegrees)`.

- [ ] **Step 1: Write the failing tests**

- `SoundFormatsTest.knownFormatsHaveTheirNamesAndOthersTheirSubtype`: the seven mappings above, plus `audio/x-ape` → "APE" and `audio/flac` → "FLAC".
- `AndroidMediaProbeTest` (Robolectric, shadowed `MediaExtractor` as the existing tests do; the decoder fake is a lambda):
  - `soundWithNoDecodableTrackIsRefusedNamingItsFormat`: one `audio/ac3` track, `canDecode = { false }`. The result fails with `UnsupportedSoundFormatException("AC-3")`.
  - `soundWithOneDecodableTrackOfTwoIsAccepted`: tracks `audio/ac3` and `audio/mp4a-latm`; `canDecode` is true only for AAC. The result succeeds, as an audio asset.
- `AlbumGroupingTest.albumCarriesItsCoversRotation`: an album whose newest item has orientation 90 has `coverRotationDegrees == 90`.
- `EditorViewModelTest.addingASoundWithNoDecoderSaysItsFormat`: a fake probe failing with `UnsupportedSoundFormatException("DTS")` shows `EditorMessage.SoundFormatUnsupported("DTS")`, and the document is unchanged.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*SoundFormatsTest' --tests '*AndroidMediaProbeTest' --tests '*AlbumGroupingTest' :feature:editor:testDebugUnitTest --tests '*EditorViewModelTest'`
Expected: FAIL on the unresolved `SoundFormats`, `UnsupportedSoundFormatException`, `coverRotationDegrees` and `SoundFormatUnsupported`.

- [ ] **Step 3: Implement, with the strings in en, ms and in**

- [ ] **Step 4: Add the device check**

Make the fixture: `ffmpeg -hide_banner -loglevel error -f lavfi -i "sine=f=440:sample_rate=48000:d=3" -c:a ac3 -b:a 192k core/media/src/androidTest/assets/ac3-sound.mp4`. Add its command to the assets README.

`UndecodableSoundDeviceTest.ac3SoundIsRefusedWhereNoDecoderExists`:
- When `DeviceAudioDecoders` finds an AC-3 decoder for the file's track, log `FfDiag ac3: this phone has a decoder` and assert that the probe succeeds. That is a different, true outcome, not a skip.
- Otherwise, assert that the probe fails with `UnsupportedSoundFormatException("AC-3")`.
- If the extractor reports no audio track at all (older versions), assert that the probe fails, and log which way it failed.

Run: `./gradlew --offline -q :core:media:testDebugUnitTest :feature:editor:testDebugUnitTest :feature:gallery:testDebugUnitTest :core:media:assembleDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/media feature/editor feature/gallery
git commit -F $SP/msg-t12.txt   # "Refuse sounds no decoder plays, naming the format; album covers keep their rotation"
```

---

### Task 13: Small fixes

Fixes: removal messages, the month count, the count line, the licences chevron, the damaged-file message, Home's AI tools and AI Studio's empty statuses.

**Files:**
- Editor: `feature/editor/.../EditorViewModel.kt`, `EditorScreen.kt`, strings ×3. Test: `EditorViewModelTest.kt`
- Cloud: `core/ai/.../cloud/CloudAccounts.kt`. Test: `core/ai/src/test/.../cloud/CloudAccountsTest.kt`
- Projects:
  - `feature/projects/.../ProjectsViewModel.kt` (`ProjectsUiState.showsCount`, `ProjectsMessage.DamagedProjectFile`);
  - `ProjectsScreen.kt`;
  - strings ×3;
  - `core/data/.../project/ProjectFileCodec.kt` (`InvalidProjectFileException(damaged)`).
  - Tests: `ProjectsContentTest.kt`, `ProjectsViewModelTest.kt`, `core/data/src/test/.../ProjectFileCodecTest.kt`.
- About: `feature/settings/.../AboutScreen.kt`
- Home: `feature/home/.../HomeTools.kt`, `HomeScreen.kt`, strings ×3 (remove the unused ones). Test: `feature/home/src/test/.../HomeContentTest.kt`
- AI Studio: `feature/aistudio/.../AiStudioViewModel.kt`, `AiStudioScreen.kt`. Tests: `AiStudioContentTest.kt`, `AiStudioViewModelTest.kt`
- Device: `app/src/androidTest/.../NavigationDeviceTest.kt` (`homeAiToolsOpenAiStudio`)

**Interfaces:**
- Produces:
  ```kotlin
  // EditorEffect: replaces ClipRemoved
  data class ItemRemoved(val itemId: String, val kind: TrackKind) : EditorEffect
  // CloudAccounts: the accounts flow also combines
  internal fun monthTicks(): Flow<UsageMonth>    // the current month now, then again at each month's start + 1 s; waits at most 1 h between checks
  // ProjectsUiState
  val showsCount: Boolean                        // false while a search matches nothing
  // ProjectFileCodec
  class InvalidProjectFileException(val damaged: Boolean, cause: Throwable? = null) : Exception(cause)
  // ProjectsMessage
  DamagedProjectFile
  // AiStudioUiState
  val shownStatuses: List<AiFeatureStatus>       // AiFeatureStatus.entries with a count above 0, in that order
  ```
  - **Removal.** `removeClip(id)` reads which lane held the item before the edit, and sends `ItemRemoved(id, kind)`. The screen shows the existing `editor_clip_removed` for `MAIN`, with Undo as now, and a new string for each other kind. In en / ms / in:

    | kind | string | en | ms | in |
    |---|---|---|---|---|
    | `OVERLAY` | `editor_overlay_removed` | "Overlay removed" | "Tindanan dibuang" | "Overlay dihapus" |
    | `AUDIO` | `editor_sound_removed` | "Sound removed" | "Bunyi dibuang" | "Suara dihapus" |
    | `TEXT` | `editor_text_removed` | "Text removed" | "Teks dibuang" | "Teks dihapus" |
    | `CAPTIONS` | `editor_caption_removed` | "Caption removed" | "Sari kata dibuang" | "Subtitel dihapus" |
  - **Damaged files.** `damaged` is true when the bytes parse as JSON whose root `format` is `"frameflow-project"`, or when the text that fails to parse matches `"format"\s*:\s*"frameflow-project"` within its first 256 characters, but the document can't be decoded or opened. Anything else is `damaged = false`, which keeps "That file isn't a FRAMEFLOW project file." The new string is `projects_message_damaged`:
    - en "That project file is damaged and can\'t be opened."
    - ms "Fail projek itu rosak dan tidak boleh dibuka."
    - in "File proyek itu rusak dan tidak dapat dibuka."
  - **Home's AI tools.** `HomeTool` loses `arrivesInPhase` and `isAvailable`. AI video and AI photo open the AI Studio tab, like the other tools' direct actions. `announceComing`, `home_tool_soon`, `home_tool_coming` and `home_open_ai_studio` go when nothing else uses them. The tools open the AI Studio tab, not a filtered category (spec §8.13, R41).
  - **AI Studio.** The status chips and the legend loop over `shownStatuses`. A status with no features is neither a filter nor a legend line (spec §8.14, R42).
  - **The licences row** gets `trailing = { FfIconImage(FfIcons.ChevronRight, …) }`, as `AlbumList` draws it. No test, since it is a decorative icon: a plan ruling.

- [ ] **Step 1: Write the failing tests**

- `EditorViewModelTest.removingATextSaysTextRemoved`: removing a text item sends `ItemRemoved(id, TrackKind.TEXT)`.
- `EditorViewModelTest.removingAClipSaysClipRemoved`: removing a main clip sends `ItemRemoved(id, TrackKind.MAIN)`.
- `CloudAccountsTest.monthCountReadsAgainWhenTheMonthTurns`:
  1. A clock at 2026-12-31 23:59:00 in the test zone, with usage recorded for 2026-12. The first accounts show that count.
  2. Move the clock to 2027-01-01 00:00:02 and `advanceTimeBy(61_000)`. The accounts show 0, for 2027-01.
- `ProjectsContentTest.countLineIsHiddenWhenTheSearchMatchesNothing`: with `showsCount = false`, the count text isn't shown, and the no-matches text is.
- `ProjectsViewModelTest.searchWithNoMatchesHidesTheCount`: a query matching nothing gives `showsCount == false`; clearing it gives `true`.
- `ProjectFileCodecTest`:
  - `truncatedFrameflowFileIsDamaged`: the first half of a real exported file's bytes. `decode` throws with `damaged == true`.
  - `otherJsonIsNotAProject`: `{"a":1}` gives `damaged == false`.
  - `frameflowFileWithABadDocumentIsDamaged`: valid outer JSON with `format` right and a document that fails validation gives `damaged == true`.
- `ProjectsViewModelTest.importingADamagedFileSaysDamaged`: the message is `DamagedProjectFile`.
- `HomeContentTest.aiToolsOpenAiStudioAndSayNothingAboutAPhase`: no node shows the "Soon" label. Tapping "AI video" and "AI photo" each calls `onOpenAiStudio` once.
- `AiStudioContentTest.statusesWithNoFeaturesAreNotOffered`: with counts that are zero for In development, neither its chip nor its legend line is shown.
- `AiStudioViewModelTest.shownStatusesLeaveOutEmptyOnes`.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*EditorViewModelTest' :core:ai:testDebugUnitTest --tests '*CloudAccountsTest' :feature:projects:testDebugUnitTest :core:data:testDebugUnitTest --tests '*ProjectFileCodecTest' :feature:home:testDebugUnitTest :feature:aistudio:testDebugUnitTest`
Expected: FAIL, each on its own missing name or behaviour (`ItemRemoved`, `showsCount`, `damaged`, `shownStatuses`), and the month test on the stale count.

- [ ] **Step 3: Implement, with the strings in en, ms and in**

Add `homeAiToolsOpenAiStudio` to `NavigationDeviceTest`: tap the "AI video" tool, and the AI Studio tab is selected.

- [ ] **Step 4: Run them to verify they pass**

Run: the Step 2 command, plus `:feature:settings:testDebugUnitTest :app:assembleDebugAndroidTest`.
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add feature core/ai core/data app/src/androidTest
git commit -F $SP/msg-t13.txt   # "Fixes: removal messages, month count, count line, licences chevron, damaged files, Home AI tools, empty AI statuses"
```

---

### Task 14: Settings — hardware encoding and notifications

**Files:**
- Modify: `core/model/.../AppSettings.kt` (`hardwareEncoding: Boolean = true`)
- Modify: `core/datastore/.../SettingsDataSource.kt` (key `hardware_encoding`, `setHardwareEncoding`)
- Modify: the settings repository and its fake, wherever `setPhotoQuality` passes through (follow it)
- Modify: `core/media/.../capabilities/EncoderCatalog.kt`
- Modify: `core/media/.../export/ExportRules.kt` (`VideoExportSettings.softwareEncoders: Boolean = false`), `VideoExporter.kt`
- Modify: `feature/export/.../ExportViewModel.kt`, `CompressViewModel.kt`, `VideoChoices.kt` callers
- Modify: `feature/settings/.../SettingsViewModel.kt`, `SettingsScreen.kt`, strings ×3
- Create: `feature/settings/src/main/kotlin/com/frameflow/studio/feature/settings/AppNotifications.kt` (interface, Android implementation, Hilt binding)
- Test: `SettingsDataSourceTest.kt`, `core/media/src/test/.../capabilities/AndroidEncoderCatalogTest.kt` (or the existing catalogue test), `feature/export/src/test/.../VideoChoicesTest.kt`, `ExportViewModelTest.kt`, `feature/settings/src/test/.../SettingsViewModelTest.kt`, `SettingsContentTest.kt`
- Modify: `app/src/androidTest/.../NavigationDeviceTest.kt` (`notificationsRowOpensTheSystemSettings`)

**Interfaces:**
- Produces:
  ```kotlin
  // EncoderCatalog
  fun hasBothKinds(codec: VideoCodec): Boolean           // a hardware and a software encoder of codec
  fun softwareOnly(): EncoderCatalog
  fun EncoderCatalog.forHardware(enabled: Boolean): EncoderCatalog = if (enabled) this else softwareOnly()
  // VideoEncoder gains
  val software: Boolean
  internal fun isSoftwareCodecName(name: String): Boolean  // starts with "OMX.google." or "c2.android."
  // AppNotifications
  interface AppNotifications { fun enabled(): Boolean; fun settingsIntent(): Intent }
  // SettingsUiState gains
  val hardwareEncoding: Boolean, val showsHardwareEncoding: Boolean, val notificationsOn: Boolean
  // SettingsViewModel gains
  fun setHardwareEncoding(on: Boolean); fun refreshNotifications()
  ```
  - `deviceVideoEncoders()` sets `software = info.isSoftwareOnly` on API 29+, and `isSoftwareCodecName(info.name)` before.
  - `VideoExporter.encoders(settings)` adds `setVideoEncoderSelector`, when `settings.softwareEncoders` is set, that keeps only the software encoders of the MIME type.
  - `ExportViewModel` and `CompressViewModel` build their choices from `catalog.forHardware(settings.hardwareEncoding)`, and set `softwareEncoders = !settings.hardwareEncoding` on the settings they start.
  - In Settings, the video format choices use `exportCodecs(catalog.forHardware(…))`.
  - The rows go in the Export section, after the existing ones:
    - "Hardware encoding" is a switch, shown only when `catalog.hasBothKinds(VideoCodec.H264)`.
    - "Notifications" opens `appNotifications.settingsIntent()`, which is `Settings.ACTION_APP_NOTIFICATION_SETTINGS` with `EXTRA_APP_PACKAGE`.

    The screen calls `refreshNotifications()` from a `LifecycleResumeEffect`.
- Strings:

  | name | en | ms | in |
  |---|---|---|---|
  | `settings_hardware_encoding` | "Hardware encoding" | "Pengekodan perkakasan" | "Encoding perangkat keras" |
  | `settings_hardware_encoding_on` | "Uses the phone\'s video chip. Fastest." | "Menggunakan cip video telefon. Paling pantas." | "Memakai chip video ponsel. Paling cepat." |
  | `settings_hardware_encoding_off` | "Software encoder: slower. Try it if exported videos look broken." | "Pengekod perisian: lebih perlahan. Cuba jika video yang dieksport kelihatan rosak." | "Encoder perangkat lunak: lebih lambat. Coba jika video hasil ekspor terlihat rusak." |
  | `settings_notifications` | "Notifications" | "Pemberitahuan" | "Notifikasi" |
  | `settings_notifications_on` | "On" | "Hidup" | "Aktif" |
  | `settings_notifications_off` | "Off — exports can\'t show their progress" | "Mati — eksport tidak dapat menunjukkan kemajuannya" | "Nonaktif — ekspor tidak dapat menampilkan progresnya" |

- [ ] **Step 1: Write the failing tests**

- `SettingsDataSourceTest.hardwareEncodingDefaultsOnAndIsSaved`.
- Catalogue tests:
  - `softwareOnlyKeepsOnlySoftwareEncoders`: two H.264 encoders, a hardware one to 2160p and a software one to 1080p. `softwareOnly().supports(H264, 3840, 2160, 30)` is false, and `supports(H264, 1920, 1080, 30)` is true.
  - `hasBothKindsNeedsOneOfEach`.
  - `namePrefixesMarkSoftwareEncoders`: "OMX.google.h264.encoder" and "c2.android.avc.encoder" are software; "c2.qti.avc.encoder" is not.
- `VideoChoicesTest.savedDefaultsOutsideTheSoftwareRangeFallBack`: defaults of 1080p at 60 fps with H.265, and a software-only catalogue of H.264 to 1080p30. `initial` gives H.264, 1080p, 30 fps.
- `ExportViewModelTest.withHardwareEncodingOffOnlySoftwareChoicesAreOfferedAndTheExportUsesThem`: the offered resolutions exclude 2160p, and the started job's settings have `softwareEncoders == true`.
- `SettingsViewModelTest`:
  - `hardwareEncodingIsShownOnlyWithBothEncoderKinds`;
  - `turningHardwareEncodingOffOffersOnlySoftwareFormats`;
  - `notificationsSummaryFollowsTheSystem`: a fake `AppNotifications` flips to off, then `refreshNotifications()`, then `notificationsOn == false`.
- `SettingsContentTest.notificationsRowShowsOffWithItsReason`.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:datastore:testDebugUnitTest :core:media:testDebugUnitTest :feature:export:testDebugUnitTest :feature:settings:testDebugUnitTest`
Expected: FAIL on the missing names. The fallback test may already pass through `VideoChoices.initial`; ledger it as pinning existing behaviour.

- [ ] **Step 3: Implement, with the strings in en, ms and in**

In `NavigationDeviceTest`, add `notificationsRowOpensTheSystemSettings`: a blocking `ActivityMonitor` on `Settings.ACTION_APP_NOTIFICATION_SETTINGS` is hit once, and the extra package is the app's.

- [ ] **Step 4: Run them to verify they pass, and run every module that uses the catalogue**

Run: the Step 2 command, plus `:app:testDebugUnitTest :app:compilePreviewJavaWithJavac :app:assembleDebugAndroidTest`.
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core feature app/src/androidTest
git commit -F $SP/msg-t14.txt   # "Settings: hardware encoding where both encoder kinds exist; notifications row"
```

---

### Task 15: Reporting AI results

**Files:**
- Modify: `gradle/libs.versions.toml` (`androidxBrowser = "1.10.0"`, `androidx-browser`)
- Modify: `core/ui/build.gradle.kts`:
  - `buildFeatures.buildConfig = true`;
  - `buildConfigField("String", "REPORT_URL", …)` from `providers.gradleProperty("frameflow.reportUrl")`, or the default when it is blank, escaped for Java;
  - `implementation(libs.androidx.browser)`.
- Create in `core/ui/src/main/kotlin/com/frameflow/studio/core/ui/report/`: `ReportLinks.kt`, `AiReport.kt`, `ReportSheet.kt`
- Create: core:ui strings ×3 (`report_*`)
- Modify, adding the Report action and sheet:
  - `feature/aistudio/.../generate/ImageScreen.kt` (`ImageResult`), `MusicScreen.kt`, `VideoScreen.kt`;
  - `feature/editor/.../photo/ErasePanel.kt`, `UpscalePanel.kt`, `EnhancePanel.kt`.
- Modify: `feature/settings/.../PrivacyScreen` content and strings ×3 (`privacy_reports_title`, `privacy_reports_body`)
- Create: `.github/ISSUE_TEMPLATE/content-report.yml`
- Modify: `.github/workflows/android.yml`: pass `-Pframeflow.reportUrl="${{ vars.FRAMEFLOW_REPORT_URL }}"` to the APK and bundle builds. Empty means the default.
- Test: `core/ui/src/test/.../report/ReportLinksTest.kt`, `AiReportTest.kt`; `feature/aistudio/src/test/.../generate/MusicScreenTest.kt` (a Report case)

**Interfaces:**
- Produces:
  ```kotlin
  object ReportLinks {
      const val DEFAULT_TEMPLATE = "https://github.com/sam23-zy/Aplikasi-Editor/issues/new?template=content-report.yml&title={title}&feature={feature}&provider={provider}&reason={reason}&details={details}&prompt={prompt}&app={app}"
      fun fill(template: String, values: Map<String, String>): String   // each {name} → URLEncoder(UTF-8) with "+" → "%20"; absent → ""
      fun isPublic(url: String): Boolean                                // host is github.com
  }
  enum class ReportFeature(val english: String) { IMAGE("Image generation"), MUSIC("Music generation"), VIDEO("Video generation"), PHOTO_TO_VIDEO("Photo to video"), ERASE("Erase"), UPSCALE("Upscale"), ENHANCE("Enhance") }
  enum class ReportReason(@StringRes val label: Int, val english: String) { SEXUAL(…, "Sexual content"), VIOLENCE(…, "Violence or gore"), HATE(…, "Hate or harassment"), DANGEROUS(…, "Dangerous or illegal"), OTHER(…, "Something else") }
  data class ReportSubject(val feature: ReportFeature, val provider: String, val model: String, val prompt: String?)
  data class AiReport(val subject: ReportSubject, val reason: ReportReason, val details: String, val includePrompt: Boolean, val appVersion: String, val dayUtc: String) {
      fun values(): Map<String, String>
  }
  @Composable fun ReportSheet(subject: ReportSubject, onDismiss: () -> Unit)
  ```
  `values()` gives:
  - `title` = "Content report: <feature.english>";
  - `feature` = `feature.english`;
  - `provider` = "<provider> · <model>";
  - `reason` = `reason.english`;
  - `details` = the details cut to 500 characters;
  - `prompt` = the prompt cut to 1,000 characters only if `includePrompt`, else "";
  - `app` = "FRAMEFLOW Studio <appVersion>, <dayUtc>".

  The prompt cut is a plan ruling: the filled link stays under GitHub's URL length.
- `ReportSheet`:
  - It reads the version with `PackageManager.getPackageInfo`, and the UTC day as `yyyy-MM-dd`.
  - It shows the reason choices (one must be picked before Open report is enabled), the details field (500 at most, with a counter), "Include my prompt" (off, only when `prompt != null`), the "what is sent" line, the public line when `ReportLinks.isPublic(BuildConfig.REPORT_URL)`, and "Open report".
  - It opens the URL with `CustomTabsIntent.Builder().build().launchUrl(context, uri)`. On `ActivityNotFoundException`, it shows `report_no_browser`.
- Each result's subject:

  | Result | Provider | Model | Prompt |
  |---|---|---|---|
  | Image | "Stability AI" | "Stable Image Core" | the prompt |
  | Music | "Stability AI" | "Stable Audio 2.5" | the prompt |
  | Video | "Google Gemini API" | the screen's chosen Veo model | the prompt; `PHOTO_TO_VIDEO` when it started from a photo |
  | Erase | "Stability AI" | "Erase" | none |
  | Upscale | "Stability AI" | "Fast Upscaler" | none |
  | Enhance | "Stability AI" | "Conservative Upscaler" | none |

  Use the app's own model names where Phase 6B already shows them.
- Strings (core:ui):

  | name | en | ms | in |
  |---|---|---|---|
  | `report_action` | "Report" | "Laporkan" | "Laporkan" |
  | `report_title` | "Report this result" | "Laporkan hasil ini" | "Laporkan hasil ini" |
  | `report_reason_sexual` | "Sexual content" | "Kandungan seksual" | "Konten seksual" |
  | `report_reason_violence` | "Violence or gore" | "Keganasan atau adegan ngeri" | "Kekerasan atau adegan sadis" |
  | `report_reason_hate` | "Hate or harassment" | "Kebencian atau gangguan" | "Kebencian atau pelecehan" |
  | `report_reason_dangerous` | "Dangerous or illegal" | "Berbahaya atau menyalahi undang-undang" | "Berbahaya atau ilegal" |
  | `report_reason_other` | "Something else" | "Perkara lain" | "Hal lain" |
  | `report_details` | "Details (optional)" | "Butiran (pilihan)" | "Detail (opsional)" |
  | `report_include_prompt` | "Include my prompt" | the AI Studio Malay word for prompt, "Sertakan … saya" | likewise "Sertakan … saya" |
  | `report_sent` | "Sent: the feature, the provider and model, the app version, today\'s date, your reason and details. Never the result itself, a key or a file name." | translated | translated |
  | `report_sent_prompt` | the same, with "and your prompt" | translated | translated |
  | `report_public` | "Reports on GitHub are public." | "Laporan di GitHub boleh dilihat oleh umum." | "Laporan di GitHub bersifat publik." |
  | `report_open` | "Open report" | "Buka laporan" | "Buka laporan" |
  | `report_no_browser` | "No browser on this phone can open the report." | "Tiada pelayar pada telefon ini yang dapat membuka laporan." | "Tidak ada browser di ponsel ini yang dapat membuka laporan." |
- The issue form `content-report.yml`:
  - `name: Report AI content`, `labels: ["content-report"]`;
  - inputs with ids `feature`, `provider`, `reason` and `app`; textareas `details` and `prompt`;
  - a markdown note that reports are public.

- [ ] **Step 1: Write the failing tests**

`ReportLinksTest`:
- `fillEncodesEveryValue`:
  - "Sexual content" → `Sexual%20content`;
  - "a&b=c" → `a%26b%3Dc`;
  - "ü" → `%C3%BC`;
  - "line\nnext" → `line%0Anext`;
  - "#1" → `%231`.
- `absentValuesBecomeEmpty`: `{prompt}` with no value gives `prompt=`.
- `defaultTemplateFillsToTheIssueForm`: it starts with `https://github.com/sam23-zy/Aplikasi-Editor/issues/new?template=content-report.yml&title=`.
- `gitHubPagesArePublicAndFormsAreNot`: `isPublic` is true for the default, and false for `https://docs.google.com/forms/d/e/x/viewform?entry.1={reason}`.

`AiReportTest`:
- `promptIsLeftOutUnlessTicked`;
- `detailsAreCutAt500AndThePromptAt1000`;
- `appLineHoldsVersionAndUtcDay` ("FRAMEFLOW Studio 1.0.0, 2026-12-28");
- `providerLineHoldsTheModel`.

`MusicScreenTest.resultHasAReportAction`: the result shows `report_action`, and tapping it shows `report_title`.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew :core:ui:testDebugUnitTest -q` (online once for `browser`), then `./gradlew --offline -q :feature:aistudio:testDebugUnitTest --tests '*MusicScreenTest'`
Expected: FAIL on the unresolved `ReportLinks`, `AiReport` and `report_action`.

- [ ] **Step 3: Implement the links, the sheet, the seven entry points, the privacy text and the form**

- [ ] **Step 4: Run them to verify they pass**

Run: `./gradlew --offline -q :core:ui:testDebugUnitTest :feature:aistudio:testDebugUnitTest :feature:editor:testDebugUnitTest :feature:settings:testDebugUnitTest :app:assemblePreview`, then `$(ls /opt/android-sdk/build-tools/*/aapt2 | tail -1) dump strings app/build/outputs/apk/preview/app-preview.apk | grep -c "content-report.yml"`
Expected:
- PASS;
- a count of at least `1` (the default template is in the APK);
- with `-Pframeflow.reportUrl=https://example.org/r?x={reason}`, a rebuilt APK holds that URL instead. Check it once, then rebuild without the property.

- [ ] **Step 5: Commit**

```bash
git add gradle core/ui feature .github
git commit -F $SP/msg-t15.txt   # "Report AI results: in-app sheet, prefilled report page in a Custom Tab, issue form"
```

---

### Task 16: Store listing, graphics, privacy policy, Play guide, and the screenshots test

**Files:**
- Create in `fastlane/metadata/android/en-US/`, `ms/` and `id/`: `title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/default.txt`
- Create: `tools/store_graphics.py`, `tools/test_store_graphics.py`
- Create: `fastlane/metadata/android/en-US/images/icon.png`, `featureGraphic.png` (made by the script)
- Create: `app/src/test/kotlin/com/frameflow/studio/StoreListingTest.kt`
- Create: `docs/privacy-policy.md`, `docs/play-release.md`
- Create: `app/src/androidTest/kotlin/com/frameflow/studio/device/StoreScreenshotsDeviceTest.kt`
- Modify: `.github/scripts/app-tests.sh` and the API 34 matrix entry:
  - with `SCREENSHOTS=true`, run that class alone with `-Pandroid.testInstrumentationRunnerArguments.class=…StoreScreenshotsDeviceTest`;
  - then print each PNG from `app/build/outputs/connected_android_test_additional_output/**/store-*.png` as `FRAMEFLOW-SCREENSHOT-<name>-BEGIN`, `gzip -9c | base64 -w 0`, `…-END`.

**Interfaces:**
- Produces: `tools/store_graphics.py`:
  - `clips_from_vector(xml_path: str) -> list[tuple[float, float, float, float, float, str]]` reads `x0, y0, x1, y1, radius, colour` from the launcher foreground's three paths: `M x,y h w a r,r … v … a … h … a … v … a … z`, absolute M, relative h/v/a;
  - `draw_icon(out: str)` draws 512 × 512 RGBA, the inner 72 of 108 units scaled to 512, on `#0B0B0C`;
  - `draw_feature_graphic(out: str)` draws 1024 × 500 RGB: the mark on the left, "FRAMEFLOW" in Geist SemiBold (`core/designsystem/src/main/res/font/geist_semibold.ttf`) in `#F4F4F5`, and "Video · Photo · AI" in Geist Regular in `#A1A1AA`. The accent `#E8B14A` appears only in the mark.
- `StoreListingTest`, a JVM unit test with paths from the project root (`File("..")` from `app/`):
  - for each of `en-US`, `ms` and `id`: the four text files exist and are non-blank, the title is ≤ 30 characters, the short description ≤ 80, the full description ≤ 4,000 and the changelog ≤ 500;
  - each title equals `app_name` in `app/src/main/res/values/strings.xml`;
  - no listing file contains "free AI" or "4K on every phone" (ignoring case), and every line naming 4K or 60 fps also holds the language's "where your phone supports it" phrase;
  - `icon.png` is 512 × 512 with colour type 6, and `featureGraphic.png` is 1024 × 500 with colour type 2, read from the PNG's IHDR.
- `StoreScreenshotsDeviceTest.storeScreenshots`:
  1. Demo mode through shell:
     - `settings put global sysui_demo_allowed 1`;
     - `am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1200`;
     - `… -e command battery -e level 100 -e plugged false`;
     - `… -e command notifications -e visible false`;
     - `… -e command network -e wifi show -e level 4`.
  2. English, dark theme.
  3. Save four screens with `UiAutomation.takeScreenshot()` to `TestStorage().openOutputFile("store-<n>-<name>.png")`: Home, Templates, the editor holding the first template's result project made from the seeded clips, and AI Studio.
  4. Exit demo mode at the end.
- Listing content rules:
  - It describes only what 1.0.0 does.
  - Cloud AI is "with your own Groq, Stability AI or Gemini API key" (ms "dengan kunci API Groq, Stability AI atau Gemini anda sendiri"; id "dengan kunci API Groq, Stability AI, atau Gemini milik Anda sendiri").
  - Resolution and frame-rate claims carry "where your phone supports it" ("jika telefon anda menyokongnya" / "jika ponsel Anda mendukungnya").
- `docs/privacy-policy.md` and `docs/play-release.md` hold exactly the sections spec §11 lists. The Data safety answers and the 18+ audience are recommendations the owner confirms. Contact is through the repository's issues, with no personal address.
- The Play guide also says two things from spec §4:
  - renaming or recreating the workflow file restarts the `versionCode` count, so the next upload would be refused until the code is raised by hand;
  - Play's "upload native debug symbols" notice does not apply, because the only native libraries are AndroidX's, already stripped.

- [ ] **Step 1: Write the failing tests**

`StoreListingTest`, as above; `test_store_graphics.py`'s `test_three_clips_are_read`, which expects the three rectangles of the launcher vector: (34, 35, 46, 73, 4, "#F4F4F5"), (49, 35, 75, 43, 4, "#E8B14A") and (49, 50, 67, 58, 4, "#F4F4F5").

Run: `./gradlew --offline -q :app:testDebugUnitTest --tests '*StoreListingTest'; python3 -I -m unittest discover -s tools -p 'test_*.py'`
Expected: FAIL. The files are missing, and `store_graphics.py` can't be found.

- [ ] **Step 2: Write the listing, the script, the images and the docs**

Run: `python3 -I tools/store_graphics.py && python3 -I -c "from PIL import Image; [print(p, Image.open(p).size, Image.open(p).mode) for p in ['fastlane/metadata/android/en-US/images/icon.png','fastlane/metadata/android/en-US/images/featureGraphic.png']]"`
Expected: `(512, 512) RGBA` and `(1024, 500) RGB`. Look at both images (Read tool) before going on.

- [ ] **Step 3: Run the tests to verify they pass**

Run: the Step 1 commands, plus `./gradlew --offline -q :app:assembleDebugAndroidTest`.
Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git add fastlane tools app/src/test app/src/androidTest docs/privacy-policy.md docs/play-release.md .github
git commit -F $SP/msg-t16.txt   # "Store listing in three languages, graphics script, privacy policy, Play guide, screenshots test"
```

---

### Task 17: Device fixes

**Files:** whatever the failures name.

**Interfaces:**
- Consumes: the failures the ledger lists from the CI runs of Tasks 2, 4, 5, 6 and later.
- Produces: one commit on which every `device-tests` job (API 26, 34 and 36) and `release-checks` are green.

- [ ] **Step 1: Push the work so far and read the run**

Push. When the run finishes, list each failing test and job step in the ledger, with its first error line.

- [ ] **Step 2: For each failure, find the cause before any change (systematic debugging)**

Read the test's log section and the `FfDiag` and `AndroidRuntime` lines. Name the cause in the ledger.

- [ ] **Step 3: For each cause, write the failing test first**

- When the cause can be shown off the device, write a unit test that fails locally.
- Otherwise the failing device test from CI is the RED.

Fix the cause. Do not skip or weaken a test. A test may skip only where Phase 6 allowed it, with the reason in the log.

The specific cases:
- **API 26 or 36 behaviour a test assumed:** fix the test's assumption, or the app where the app is wrong.
- **R8:** add a keep rule only for a failure the minified run shows, with a comment naming it (R7).
- **StrictMode:** a violation on the main thread during start-up or while the editor opens, whose stack holds FRAMEFLOW code, is fixed. Others are listed for the decisions record (R12).

Ledger each fix as `Task 17: Ruling: <failure> — <fix> — <cost if wrong>`.

- [ ] **Step 4: Run the local suite before each push**

Run: `./gradlew --offline -q :core:model:test :core:common:test :core:autoedit:test testDebugUnitTest :app:assemblePreview :app:assembleDebugAndroidTest --continue` (in the background; parse the XML results).
Expected: PASS.

- [ ] **Step 5: Repeat Steps 1–4 until one run is green throughout**

Record that run's id and commit in the ledger.

---

### Task 18: The generated profile, the screenshots and the measurements

**Files:**
- Create: `app/src/main/generated/baselineProfiles/baseline-prof.txt` (from the release-checks log), and `startup-prof.txt` if the plugin writes one
- Create: `fastlane/metadata/android/en-US/images/phoneScreenshots/1.png` to `4.png` (from the API 34 log)
- Modify: `app/src/test/.../StoreListingTest.kt` (`screenshotsAreFourPortraitPngs`: each 1080 × 1920, colour type 2 or 6)
- Modify: `docs/superpowers/specs/2026-12-28-frameflow-phase7-design.md` §17 (the numbers)

**Interfaces:**
- Consumes: the markers Tasks 5 and 16 print.

- [ ] **Step 1: Write the failing test**

Add `screenshotsAreFourPortraitPngs` to `StoreListingTest`.

Run: `./gradlew --offline -q :app:testDebugUnitTest --tests '*StoreListingTest'`
Expected: FAIL, because `phoneScreenshots/1.png` is missing.

- [ ] **Step 2: Decode the blocks from the green run's logs**

Use `sed -n '/…-BEGIN/,/…-END/p'`, strip the markers and the timestamp prefix, then `base64 -d | gunzip`. Write the profile and the four screenshots (renamed 1–4 in the order Home, Templates, editor, AI Studio). Look at each screenshot (Read tool).

Run: the Step 1 command, plus `head -3 app/src/main/generated/baselineProfiles/baseline-prof.txt && wc -l app/src/main/generated/baselineProfiles/baseline-prof.txt`
Expected:
- PASS;
- the profile starts with rules naming `com/frameflow/studio`, `androidx/compose` or both, and has more than 1,000 lines.

- [ ] **Step 3: Record the measurements**

In design §17, write a table of every spec §7.6 number, labelled "emulator, API 34, x86_64, swiftshader". The rows:
- cold start without and with the profile (median, minimum, maximum);
- editor-open PSS and its growth over five opens;
- the 10 s 1080p export (existing `FfDiag`);
- the 2× Blur before and after;
- 20 filmstrip frames, with one reader and with one per frame;
- the silent export's audio bitrate;
- Auto Edit and Scenes analysis in seconds per minute of footage, from the existing `FfDiag` lines (or the device tests that log them);
- the APK and bundle sizes (`du -k`).

A number not measured is written as "not measured" with the reason.

- [ ] **Step 4: Commit and push**

```bash
git add app/src/main/generated fastlane app/src/test docs/superpowers/specs/2026-12-28-frameflow-phase7-design.md
git commit -F $SP/msg-t18.txt   # "Commit the generated Baseline Profile and store screenshots; record Phase 7 measurements"
```
Push. The next `release-checks` run must report 0 added and 0 removed rules against the committed profile, or the counts it reports, which are ledgered. Its start-up line with the profile is the number §17 keeps.

---

### Task 19: Translations, docs, verification and the 1.0.0 release

**Files:**
- Modify: any `values-ms` or `values-in` string files that parity flags
- Modify: `README.md` (a "Release" section: building the signed bundle by hand with Play bundle, where the listing and graphics are, how the device tests and release checks run, and the 1.0.0 feature list)
- Modify: `docs/superpowers/specs/2026-12-28-frameflow-phase7-design.md` §17 ("As built": what was built, and every ruling taken while building)

- [ ] **Step 1: Run parity and lint**

Run: `timeout 100 python3 -I $SP/parity.py /home/user/Aplikasi-Editor | grep -v "^  " | tail -3`, then `./gradlew --offline -q lintDebug --continue`, and parse every `lint-results-debug.xml`.
Expected:
- `problems: 0`;
- app 6 warnings, designsystem 2, every other module 0.

- [ ] **Step 2: Write the README section and §17**

- [ ] **Step 3: Run the full suite and the release builds**

Run (in the background): `./gradlew --offline -q :core:model:test :core:common:test :core:autoedit:test testDebugUnitTest :app:assemblePreview :app:bundleRelease :app:assembleDebugAndroidTest :baselineprofile:assemble --continue`, then the 16 KB check and the badging from Task 1 Step 6.
Expected:
- every test passes (parse the XML: 0 failures, 0 errors);
- `versionName='1.0.0-preview'`;
- `locales: '--_--' 'en' 'in' 'ms'`;
- `16kb exit 0`;
- `targetSdkVersion:'36'`.

- [ ] **Step 4: Commit, push, and confirm the release**

```bash
git add README.md docs app feature core
git commit -F $SP/msg-t19.txt   # "1.0.0: translations, README release section, Phase 7 as built"
```
Push. Then confirm:
- `preview-latest` holds `FRAMEFLOW-Studio-1.0.0-build<N>.apk`, and only that asset;
- the Actions list keeps one run;
- the run's device jobs and release checks are green.

Download the APK through the asset API and check its badging.

---

## Final verification (after Task 19)

Run each of these and compare it with its Expected line before the final review package:
- `./gradlew --offline -q :core:model:test :core:common:test :core:autoedit:test testDebugUnitTest --continue`, then parse the results. Expected: every test passes.
- Parity and lint, as in Task 19 Step 1. Expected: parity 0; lint app ≤ 6, designsystem 2, others 0.
- The APK checks from Task 1 Step 6. Expected: 1.0.0, three locales, 16 KB clean, target 36.
- The last CI run. Expected:
  - `build` green, with the unsigned bundle built;
  - `device-tests` green on API 26, 34 and 36 (or the ledgered fallback);
  - `release-checks` green: monkey without CRASH or NOT RESPONDING, the benchmark printed, the journey passed.
- `git status --short`. Expected: clean, apart from untracked scratch outside the repository.
- `git log --oneline origin/claude/blissful-franklin-lljftr -1`. Expected: the last commit, pushed.
