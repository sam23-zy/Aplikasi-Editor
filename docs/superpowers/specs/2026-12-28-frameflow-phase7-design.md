# FRAMEFLOW Studio — Phase 7 design: performance, compatibility, fixes and the Play release (1.0.0)

Status: design for Phase 7, the last phase of the [product brief](2026-12-21-frameflow-product-brief.md)
(section 14: "Optimize performance, test compatibility, fix bugs, and prepare the application for
Google Play Store release"), and for the items Phases 1 to 6 left for it in their decision records.
The owner asked for the work to go on to the end without stopping ("Lanjutkan terus sampai
selesai"), so the calls below are mine (section 16) and the owner may overturn any of them. It builds
on the Phase 1 to 6 designs and their decision records.

## 1. Intent

After Phase 6 the app does what the brief asks of an editor. Phase 7 turns a working preview into a
release:
- **It is proven on the Android versions it claims.** The app runs from Android 8.0 (API 26) to
  Android 16 (API 36, its target). Today the device tests run on one emulator, Android 14. Phase 7
  runs them on Android 8.0, 14 and 16 (16 with 16 KB memory pages), and adds tests that drive the
  app itself, screen by screen, the way a person does.
- **It starts and runs faster where people feel it.** A Baseline Profile makes the first runs after
  installing start faster; a 4K clip stops costing 4K work in every colour and effect pass; the
  filmstrip stops reopening the video for every frame; an export never parses a LUT on the main
  thread; a silent export stops carrying a full-bitrate silent sound track.
- **The bugs earlier phases wrote down are fixed, or ruled on with their cost.**
- **It is ready to upload.** A signed App Bundle can be built by a manual CI run (or locally); the
  store listing in three languages, the graphics, the screenshots, the privacy policy and the Play
  Console answers are in the repository; and Play's policies that apply to this app are met,
  including the in-app report Play requires for generative AI.

**Success:**
1. The owner runs the workflow by hand with "Play bundle", downloads `FRAMEFLOW-Studio-1.0.0-buildN.aab`
   from the release, uploads it to Play Console, pastes the listing text from `fastlane/`, uploads
   the graphics and screenshots, follows `docs/play-release.md` through Data safety, permissions and
   content rating, and submits.
2. The same commit has been run on Android 8.0, 14 and 16 emulators: the media tests, the app's own
   screen-by-screen tests, a 3,000-event monkey run on the minified APK, and a cold-start benchmark,
   all green.
3. Someone who installs 1.0.0 opens it faster on the first runs than 0.6.1 (the profile), previews a
   4K clip with Blur more smoothly, and no longer sees "Clip removed" after deleting a title.
4. A generated image they find offensive has a Report button. The report opens, prefilled, in a tab
   inside the app, and the picture itself is never sent.

### Goals
- Every Android version the app claims, from 8.0 to 16, is exercised by real device tests in CI.
- Every flow a person uses (tabs, every Settings page, a new video project, the editor, the photo
  editor, export, Auto Edit, templates, AI Studio) is driven by a device test at least once.
- Measured numbers for start-up, memory, export and analysis speed, reported honestly as emulator
  numbers.
- Each deferred item from Phases 1 to 6 is fixed or ruled on, with its cost (sections 8 and 12).
- A build that passes Play's technical checks (target API, 16 KB pages, signing, App Bundle) and the
  policies that apply (photo and video permissions, foreground services, generative AI reporting,
  privacy policy, Data safety).

### Non-goals
- New editing features. The exception is the two Settings rows the brief lists that do not exist
  yet: hardware acceleration and notification preferences (section 9).
- Tablet layouts, Android TV, Wear OS, ChromeOS-specific work.
- A server of any kind: no accounts, analytics, crash reporting or report inbox.
- Publishing on Play: only the owner, with their Play Console account, can create the listing and
  submit.

### Anti-goals
- A test that passes because it skipped. Device tests skip only where Phase 6 allowed it (a model
  the phone does not have), and each skip says why in the log.
- Numbers that pretend: emulator timings are reported as emulator timings, never as phone timings.
- Store text that promises more than the app does: no "4K on every phone", no "free AI" (cloud AI
  runs on the person's own key and account).
- Any secret in the repository: the upload key, its passwords and any private report address are
  configured outside it.

## 2. Constraints

- **The brief:** a real, working app; no button that does nothing; no fake progress, exports or AI;
  dark, minimal and professional; never promise 4K, high frame rates or GPU features on hardware
  without them. Each phase checks compilation, navigation, real media processing, existing features,
  memory and performance.
- **The owner:** the preview is published as a plain `.apk` (never a zip); one release
  (`preview-latest`) and one Actions run are kept; reports are in Malay; nothing goes to `main`
  without the owner's explicit yes.
- **Google Play, as checked in December 2026:**
  - New apps and app updates must target Android 16 (API 36) or higher from 31 August 2026 [1].
  - `READ_MEDIA_IMAGES` and `READ_MEDIA_VIDEO` are only for apps whose core use needs broad access,
    with a Play Console declaration; photo and video editors are among the uses Play names, and an app
    must make a reasonable effort for people who do not grant broad access [2]. The gallery already
    offers the system photo picker and handles partial access (Phase 1, Phase 4A).
  - Apps that generate content with AI must let people report or flag offensive content to the
    developer without leaving the app, and must keep their apps from generating restricted content
    [3][4]. The providers' own filters refuse such prompts (Phase 6 Part B maps those refusals); the
    report is new here (section 10).
  - Apps targeting Android 15 or higher must support 16 KB memory pages: every native library aligned
    at 16 KB. The APK of build 78 already is (all four ABIs, both libraries).
- **No Android device in this container** (no KVM). Everything that needs Android runs on the CI
  emulators, and what has to come back from them (a generated profile, screenshots, numbers) comes
  through the job log.
- **The toolchain stays as it is** for the release (AGP 9.5.3, Kotlin 2.4.21, Compose BOM
  2026.12.00, Media3 1.11.1, Room 2.8.5, Hilt 2.61). Only the libraries this phase needs are added:
  `androidx.baselineprofile` 1.5.0 (plugin), `androidx.benchmark:benchmark-macro-junit4` 1.5.0,
  `androidx.test.uiautomator:uiautomator` 2.4.1, `androidx.profileinstaller:profileinstaller` 1.4.1,
  `androidx.browser:browser` 1.10.0, and the AndroidX Test orchestrator.

## 3. Approaches considered

### 3.1 Proving compatibility
- **A matrix of CI emulators: API 26, 34 and 36 (chosen).** Free on a public repository; covers the
  lowest version the app claims, the one it was built on, and its target; the API 36 image runs with
  16 KB pages, so a misaligned library would fail to load there. It cannot show one phone maker's
  codec quirks.
- **Firebase Test Lab on real phones.** Better for codec and GPU differences, but it needs a Google
  Cloud project with billing and a service-account secret that the owner does not have.
- **One emulator and careful reading.** Cheapest; leaves the lowest and the target versions unproven.

### 3.2 Faster start-up
- **A Baseline Profile generated on the CI emulator (chosen).** The standard way to cut Compose
  apps' first-run start-up and early jank; Play and `profileinstaller` apply it at install. The
  generated rules are committed, so builds stay reproducible.
- **Hand-written profile rules.** Brittle, and they miss Compose's own code paths.
- **Rely on Play's cloud profiles.** They arrive days after a release, and never for sideloaded
  preview builds.

### 3.3 The cost of 4K clips
- **Scale a picture larger than the frame down to the frame before its colour, effects, key and mask
  (chosen).** Since Phase 4B the effects measure their strength as a share of the frame, so the look
  stays the same while a 4K clip in a 720p preview does about a ninth of the work in each pass.
- **Proxy media** (small copies for the preview). Doubles storage, makes the preview differ from the
  export in sharpness, and is a large new feature this late.
- **Nothing.** A 4K clip with Blur keeps stuttering in the preview on mid-range phones.

### 3.4 Signing the Play bundle
- **An upload key held in repository secrets, used only by a manual run (chosen).** The owner may have
  no computer with the Android SDK; GitHub secrets can be added from a phone. The key never enters the
  repository or a log.
- **Local builds only.** Needs a computer with the SDK.
- **A key made by CI.** The key would have to leave CI through a log or an artifact.

### 3.5 Reporting AI content
- **An in-app report sheet that opens a prefilled report page in a browser tab inside the app
  (chosen).** The default page is a GitHub issue form in this repository, which the app's Help &
  support row already points to. The owner can switch it to a private Google Form when building,
  without code changes.
- **Email.** Leaves the app for the mail app, and would put an address in the repository.
- **A report server.** There is none, and the brief rules out a backend.

## 4. The release build (1.0.0)

- **Version.** `versionName` becomes `1.0.0`. `versionCode` stays the CI run number
  (`-Pframeflow.versionCode`, default 1), which only ever rises, as Play requires. Renaming or
  recreating the workflow file would restart the count, and the Play guide says so.
- **Target.** `targetSdk` stays 36 and `compileSdk` 37. Android 17 behaviour (target 37) is not
  taken on in this phase; Play will require it from about August 2027.
- **Upload signing.** A `upload` signing config is made when four values are present, from either:
  - environment variables `FRAMEFLOW_UPLOAD_STORE_FILE`, `FRAMEFLOW_UPLOAD_STORE_PASSWORD`,
    `FRAMEFLOW_UPLOAD_KEY_ALIAS` and `FRAMEFLOW_UPLOAD_KEY_PASSWORD`; or
  - a git-ignored `keystore.properties` at the repository root (`storeFile`, `storePassword`,
    `keyAlias`, `keyPassword`).

  The release build type uses it. With none of the values, release builds are unsigned and Gradle
  logs one warning. With some but not all, the build fails and names the missing ones, so a typo
  never ships an unsigned bundle by accident. The preview keeps its public preview key.
- **The bundle.** `:app:bundleRelease` makes the App Bundle. Language splits stay off (in-app
  language switching needs every language in the base). AGP puts the R8 mapping inside the bundle, so
  Play shows readable crash stacks.
- **Languages.** `androidResources.localeFilters` keeps `en`, `ms` and `in`. The APK drops the
  string translations that libraries ship for about 80 other languages, so a phone set to French no
  longer shows English app screens with French library dialogs. The APK's locale list must then hold
  exactly the default plus those three.
- **R8** stays as it is (minify and resource shrinking on, already in the preview). A keep rule is
  added only for a failure a device run shows, with a comment naming that failure.
- **Lint leftovers from Phase 1.**
  - `mipmap-anydpi-v26` moves to `mipmap-anydpi` (ObsoleteSdkInt).
  - The unused `ff_canvas_light` colour is removed (UnusedResources).
  - The `in` UnusedTranslation warning is resolved if it can be without renaming the language code;
    otherwise it stays, with a ruling.
  - The five "Kotlin 2.5.0 is available" warnings stay (the toolchain is frozen).
- **Native debug symbols.** The only native libraries are AndroidX's, already stripped. Play's
  "upload debug symbols" notice does not apply, and the guide says so.

## 5. CI

The workflow keeps its triggers, its one release and its one kept run, and gains a matrix and a job.

- **`build`** (as today, plus checks):
  - unit tests;
  - the preview APK, published to `preview-latest` as today;
  - **a 16 KB check**: `zipalign -c -P 16 -v 4` on the APK, plus
    `.github/scripts/check-16kb.py`, which reads every `.so` in the APK and fails if any `LOAD`
    segment is aligned below 16384 bytes or any library is compressed or misplaced in the zip;
  - **an unsigned `:app:bundleRelease`**, as a check that the release bundle builds (not published);
  - **on a manual run with the input `play_bundle` set to true**:
    - decode `FRAMEFLOW_UPLOAD_KEYSTORE_BASE64` into the runner's temp directory and build the signed
      bundle with the same `versionCode`;
    - check it with `jarsigner -verify`;
    - attach it as `FRAMEFLOW-Studio-<version>-build<N>.aab` to `preview-latest`, next to the APK, and
      add one line to the release notes.

    With any of the four secrets missing, the step fails and names them. The next push replaces the
    release, which then holds only the APK again.
- **`device-tests`** (replaces `media-tests`; matrix, `fail-fast: false`):

  | Android | API | Image | Notes |
  |---|---|---|---|
  | 8.0 | 26 | `google_apis` x86_64 | no Play Store: ML Kit tests skip, as Phase 6 allows |
  | 14 | 34 | `google_apis_playstore` x86_64 | as today |
  | 16 | 36 | `google_apis_playstore_ps16k` x86_64 | 16 KB memory pages |

  - Every job uses the `pixel_2` profile (1080 × 1920; the store needs screenshots no longer than
    twice their width).
  - Each job runs the existing media and AI device tests class by class (the current script), then
    the app's device tests (section 6).
  - The API 34 job also passes the screenshots argument (section 11).
  - If the 16 KB image will not boot on the runners, API 36 uses `google_apis_playstore`, and the
    static 16 KB check above stands in for it (a ruling).
- **`release-checks`** (new; API 34 Play Store image):
  - It seeds the test media by `adb push`. Android 11 and later index pushed files at once.
  - It installs the minified preview APK, grants its permissions with `pm grant`, and runs the
    monkey: `monkey -p com.frameflow.studio.preview -s 7 --throttle 120 --pct-syskeys 0 -v 3000`.
    The job fails on any "CRASH" or "NOT RESPONDING", and the device log of the app's process goes
    into the job log.
  - It generates the Baseline Profile (section 7.1) and prints it into the log as base64 of gzip
    between `BEGIN`/`END` markers, with its rule count and how it differs from the committed one.
  - It runs the start-up benchmark and the minified journey (section 7.2), printing their numbers.
- **What has to come back from CI comes through the log.** The profile and the screenshots are
  printed between markers as base64 of gzip. Nothing is uploaded as an artifact, because artifacts
  are zips.
- **Measurement lines.** Every device job prints every `FfDiag` line, as today, plus the StrictMode
  summary from section 6.

## 6. Device tests of the app

- **Where they live.** A new `app/src/androidTest`. The tests use the real `FrameflowApplication` and
  its real Hilt graph, not a test application. The Android Test Orchestrator runs them with
  `clearPackageData`, so every test starts from a freshly installed state.
- **Media fixtures.** Committed to `app/src/androidTest/assets` and generated by ffmpeg from its
  `mandelbrot` and `gradients` sources, so no one owns them. Their commands are in a README next to
  them.
  - two 6-second 1280 × 720, 30 fps H.264/AAC clips;
  - one 2000 × 1500 JPEG.

  Each test inserts them into MediaStore (`Movies/FRAMEFLOW test`, `Pictures/FRAMEFLOW test`) unless
  they are already there. The same files are the release checks' pushed media.
- **Permissions** are granted through the shell before each test. That means the media permissions
  for the API level, `RECORD_AUDIO`, and `POST_NOTIFICATIONS` on API 33 and later.
- **Test tags.** The app's root sets `testTagsAsResourceId`, so UiAutomator can find tags too. Tags
  go on:
  - the bottom navigation items;
  - Home's new-project actions;
  - gallery tiles and the gallery's Create button;
  - the editor's timeline and play button;
  - the export Start button and the photo editor's canvas.

  Text is found through the app's own string resources, never typed out in English.
- **The tests:**
  1. **Navigation.**
     - Every tab opens.
     - Every Settings row opens its page, and Back returns. The rows that hand over to another
       app (Help & support, Notifications) are checked by the intent they send, not followed.
     - Theme: Light, then Dark again.
     - Language: Bahasa Melayu (the activity is recreated and the strings change), then English
       again.
  2. **Video project.**
     - Gallery › Video: pick both clips; they show order numbers 1 and 2.
     - Create opens the editor with two clips on the timeline.
     - Playing for 2 seconds moves the playhead.
     - A configuration change (activity recreation, the same path a rotation takes) keeps the clips
       and the playhead within half a second.
     - One real rotation with UiAutomator, then back.
  3. **Export from the editor.** Export › Start shows Saved within 180 s, and a new video is in
     MediaStore whose length is within 0.2 s of the project's.
  4. **Photo project.**
     - Gallery › Photo: the photo opens in the photo editor.
     - A filter, then recreation: the filter is still applied.
     - Export: Saved.
  5. **Auto Edit.**
     - Home's Auto Edit with both clips makes a result that plays.
     - "Open in editor" opens it.
  6. **Template.**
     - The first template with video placeholders, filled with the clips, gives a result.
     - The result opens in the editor.
  7. **AI Studio.**
     - Every feature row shows one of the four statuses.
     - An Available on-device feature opens its screen.
  8. **Memory.**
     - The video project's editor is opened and closed five times.
     - After a forced garbage collection, the growth of the process's PSS (`Debug.getPss`) from the
       first close to the fifth must stay under 40 MB.
     - The values are logged as `FfDiag`.
  9. **Store screenshots** (only with the instrumentation argument `screenshots=true`, API 34):
     - status bar in demo mode (12:00, full battery, no notifications);
     - English, dark theme;
     - Home, Templates, the editor with the template project, AI Studio;
     - saved as PNG into the instrumentation's additional test output, which AGP copies back.
- **StrictMode in debug builds**, logging only:
  - thread policy: disk reads and writes, network;
  - VM policy: leaked closeables, leaked SQLite objects, activity leaks.

  The device jobs summarise the violations whose stack holds FRAMEFLOW code. Those on the main
  thread during start-up and while the editor opens are fixed in the device fixes task. Others are
  listed in the decisions record.
- Process death has no device test. Killing the app kills its instrumentation. It stays covered by the
  earlier repository and session tests, and the project's resume after a forced stop is unchanged.

## 7. Performance

### 7.1 Baseline Profile
- **Modules.** A new `:baselineprofile` module (`com.android.test`) with the `androidx.baselineprofile`
  plugin, macrobenchmark and UiAutomator. The app applies the plugin as the consumer, with
  `mergeIntoMain = true` and no generation during ordinary builds, and depends on `profileinstaller`,
  so sideloaded APKs, the preview among them, compile the profile on their first runs too.
- **Journeys:**
  - cold start to Home;
  - each tab;
  - Templates, scrolled;
  - one template opened;
  - Home › new video project from the first seeded clip › editor › play for 2 s › Back.
- **The committed profile** lives in `app/src/main/generated/baselineProfiles/`, regenerated by the
  release-checks job (section 5). This phase commits it once.
- **If the plugin does not work with AGP 9.5.3,** the same module goes without it. The app then gets
  two build types: one not minified, for generating the profile, and one minified, for measuring.
  Both are profileable and signed with the preview key, and the profile is copied from the test's
  output.

### 7.2 Start-up benchmark and the minified journey
- **The benchmark.** Cold start, 8 iterations with `CompilationMode.None()` and 8 with
  `CompilationMode.Partial(BaselineProfileMode.Require)`, measured with `StartupTimingMetric`. The
  median, minimum and maximum time to initial display are printed for each.
- **The minified journey.** A plain UiAutomator test on the minified benchmark build makes a video
  project and plays it. It is the check that R8 has not broken the main flow; the monkey covers the
  rest of the minified APK.

### 7.3 Large pictures are scaled to the frame first
- **The change.** When a picture, after its own rotate, flip and crop, is larger than the frame in
  either direction, a scale to fit the frame goes right after that crop and before the clip's colour
  grade, effects, key and mask. Pictures no larger than the frame are left as they are, since they are
  never enlarged early.
- **What stays.** The fit that follows stays where it is; it then has nothing to scale. This applies
  to the preview and the export, and to video and photo items in video projects. The photo editor's
  renderer is unchanged.
- **The look.** The effects already measure their size as a share of the frame (Phase 4B), so Blur,
  Glow and the others look the same. Film grain and noise reduction work per pixel; after this they
  work at the frame's pixels, the same in the preview and the export, where before they depended on
  the clip's own size.
- **Measured.** A device test exports, at 1080p, a clip twice the frame's size with Blur, and logs the
  time. It first runs before the change, in the matrix task's run, so the decisions record has both
  numbers.

### 7.4 One reader per clip for the filmstrip
- **The change.** Filmstrip frames of one clip share one opened reader instead of opening the video
  for each frame. Up to three clips are kept, the least recently used is released, and a reader
  unused for 10 seconds is released. Frames of one clip are read in turn, since a reader serves one
  call at a time.
- **Measured.** A device test logs the time for 20 frames of one clip.

### 7.5 Smaller things
- **LUTs.** An export reads and parses the imported LUTs it needs on the I/O dispatcher before it
  builds its composition, so no LUT is parsed on the main thread.
- **Silent exports.** An export with no sound source has its silent track encoded at 32 kbps instead
  of the export's audio bitrate. No sound source means no piece on an audio lane, and no clip with a
  sound track at a volume above 0. A device test checks that a silent export's audio track averages
  at most 48 kbps. It logs the size before and after.

### 7.6 What is measured and reported
All emulator numbers, logged as `FfDiag` and written into section 17 as built:
- cold start with and without the profile;
- memory after the editor opens, and its growth over five opens;
- export of a 10-second 1080p project (existing);
- the 2× Blur export before and after section 7.3;
- 20 filmstrip frames;
- Auto Edit analysis, in seconds per minute of footage;
- Scenes, in seconds per minute of footage;
- the sizes of the APK and of the bundle.

Auto Edit and Scenes are measured, not tuned (section 12).

## 8. Fixes from earlier phases

1. **Storage sweep** (Phase 6's project files no longer referenced, which stayed until the project was
   deleted; Phase 4A's recording cut short by a kill).
   - **When and which files.** At start-up, for every project not open in an editor, the sweep
     deletes the files in the project's `media` folder that none of these name: `project.json`, its
     `.bak`, or any snapshot.
   - **How references are read.** From the JSON text, every `ff-project:` value. Snapshots written by
     older versions therefore count too.
   - **Locking.** The sweep runs under the project's lock, so an edit cannot land between reading and
     deleting, and opening a project waits for it.
   - **Never.** It never touches anything outside `media`, and never deletes from a project any of
     whose files it cannot read: a damaged snapshot keeps everything.
   - **Templates are safe.** Saved templates never point into a project folder: their rules allow
     only built-in art, sounds and music (`TemplateRules`).
2. **Rebuilding the project index** (Phase 1).
   - At start-up, every project folder whose project file reads (or its backup, or its newest
     snapshot) and that has no index row gets a row again, built the way the repository builds rows
     when saving.
   - It appears in Projects as an active project.
   - Rows are never removed by this.
3. **Cancel after the gallery copy** (Phase 3). Once the copy into the gallery has finished, Cancel
   no longer changes the outcome: the export ends as Saved, and the screen and the notification say
   so.
4. **A failed `.ffproj` export** (Phase 1). It deletes the document it was writing. If the provider
   refuses the delete, the failure message says the file left there may be incomplete.
5. **Sounds the phone cannot decode** (Phase 4A).
   - Adding a sound whose audio format has no decoder on the phone is refused. Examples are AC-3 and
     DTS on most phones.
   - The refusal names the format: "This phone can't play this sound's format (AC-3)."
6. **Album covers** (Phase 1). An album carries its cover's rotation, and the old thumbnail path
   (Android 8 and 9) turns it.
7. **Removal messages** (Phase 4A). Removing something names what was removed. "Clip removed" is
   only for clips; titles, captions, sounds and overlays get their own messages.
8. **The AI providers' month count** (Phase 6B). While the screen is open it reads the count again
   when the month turns.
9. **Projects** (Phase 1). The count line is hidden while a search matches nothing.
10. **The licences row** (Phase 1) gets a chevron like the other rows that open a page.
11. **A damaged project file** (Phase 1). Its message says the file is damaged, separately from
    "That file isn't a FRAMEFLOW project file."
12. **Whatever the new device runs find** (sections 5 and 6), fixed in the device fixes task. Each fix
    starts from a failing test and is recorded as a ruling.
13. **Home's AI tools** (found while planning). AI video and AI photo on Home still show "Soon" and
    say "coming in Phase 6", though Phase 6 is built. They open the AI Studio tab instead, and the
    phase wording goes.
14. **AI Studio's empty statuses** (found while planning). Every feature is now built, so "In
    development" has none, yet its filter chip ("In development (0)") and its legend line still show.
    A status with no features is neither a filter nor a legend line.

## 9. Settings: hardware encoding and notifications (brief section 10)

- **Hardware encoding** ("Hardware acceleration settings where supported").
  - **Where.** Settings › Export › Hardware encoding, shown only on phones that have both a hardware
    and a software H.264 encoder, which is where the choice means something.
  - **On** (the default): as today.
  - **Off.** Exports and compressions use software encoders only, and Export and the export defaults
    in Settings offer only the formats, sizes and frame rates those encoders support. The encoder
    catalogue is filtered the same way.
  - **Summary.** On: "Uses the phone's video chip. Fastest." Off: "Software encoder: slower. Try it
    if exported videos look broken."
- **Notifications** ("Notification preferences").
  - **Where.** A Settings row, "Notifications".
  - **Summary.** "On", or "Off — exports can't show their progress", read with
    `NotificationManagerCompat.areNotificationsEnabled()` each time the screen resumes.
  - **Tapping it** opens the system's notification settings for FRAMEFLOW, where its channels already
    live.

## 10. Reporting AI results (Play's AI-generated content policy)

- **Where.** On every cloud AI result:
  - AI Studio's image, music and video results;
  - the photo editor's Erase, Upscale and Enhance results, while their panel is open.

  Each gets a "Report" action beside its other actions.
- **The sheet ("Report this result"):**
  - one reason: Sexual content, Violence or gore, Hate or harassment, Dangerous or illegal, or
    Something else;
  - optional details, up to 500 characters;
  - "Include my prompt", off, shown only where there is a prompt;
  - a line saying what is sent;
  - an "Open report" button.
- **What a report holds:** the feature, the provider and model, the app version, the date (UTC day),
  the reason, the details, and the prompt only if ticked. Never the picture, the sound or the video,
  a key, or a file name.
- **Where it goes.** `BuildConfig.REPORT_URL` is a template with `{title}`, `{feature}`, `{provider}`,
  `{reason}`, `{details}`, `{prompt}` and `{app}`, each URL-encoded as it is filled in. It is opened
  in a Custom Tab, or in any browser where there is no Custom Tab.
  - **The default** is this repository's GitHub issue form, prefilled through its field ids:
    `https://github.com/sam23-zy/Aplikasi-Editor/issues/new?template=content-report.yml&title={title}&feature={feature}&provider={provider}&reason={reason}&details={details}&prompt={prompt}&app={app}`
  - **The owner can replace it** with the Gradle property `frameflow.reportUrl` (in CI, the repository
    variable `FRAMEFLOW_REPORT_URL`), for example a Google Form prefill link, which needs no account
    and stays private.
  - When the page is on github.com, the sheet adds that reports there are public.
- **The form.** `.github/ISSUE_TEMPLATE/content-report.yml` defines the form with those field ids.
- **Disclosures.** The in-app privacy page and the privacy policy say what a report holds.

## 11. Store listing and the Play Console package

- **Listing text.** `fastlane/metadata/android/{en-US, ms, id}/` holds `title.txt`,
  `short_description.txt` (up to 80 characters), `full_description.txt` (up to 4,000) and
  `changelogs/default.txt` (up to 500).
  - It describes only what 1.0.0 does.
  - Cloud AI is described as working "with your own Groq, Stability AI or Gemini API key".
  - Resolution and frame-rate claims carry "where your phone supports it".
- **Graphics** in `fastlane/metadata/android/en-US/images/`:
  - `icon.png`, 512 × 512, 32-bit;
  - `featureGraphic.png`, 1024 × 500, no alpha;
  - `phoneScreenshots/1.png` to `4.png`, 1080 × 1920, from section 6.

  `tools/store_graphics.py` (Pillow) draws the first two, reproducibly:
  - **The icon** is the launcher icon's three rounded clips, read from its vector, on `#0B0B0C`, at
    the framing a launcher shows (the inner 72 of 108 units).
  - **The feature graphic** is the same mark with "FRAMEFLOW" in Geist SemiBold and "Video · Photo · AI"
    in Geist Regular, and the accent `#E8B14A` used only on the mark.
- **`StoreListingTest`** (an app unit test) checks:
  - the three languages' files exist and stay within their limits;
  - the title matches `app_name`;
  - the images have the sizes and formats above.
- **`docs/privacy-policy.md`:**
  - what the app keeps, on the phone only;
  - each permission and why;
  - cloud AI: only when asked, after consent, with the person's own key; what goes to which provider,
    with links to the providers' policies;
  - reports;
  - no accounts, ads, analytics or crash reporting;
  - children;
  - changes;
  - contact through the repository's issues (no personal address in the repository).

  Once merged into `main`, its GitHub page is the policy's public URL.
- **`docs/play-release.md`, the owner's checklist:**
  - **One-time setup:**
    - make an upload key with `keytool`;
    - add the four secrets (with the keystore as base64);
    - optionally add the report URL variable.
  - **Building the bundle:** run the workflow by hand with Play bundle.
  - **Play Console:**
    - create the app (package `com.frameflow.studio`: check that it is free, as it cannot change after
      the first upload; check the name too);
    - store listing and privacy policy URL;
    - app access: no sign-in; cloud features need the person's own key, and everything else can be
      tested without one;
    - ads: none;
    - content rating answers;
    - target audience: 18 and over recommended, because the cloud providers' terms require adults;
    - Data safety answers;
    - permission declarations:
      - photos and videos: the editor's own gallery;
      - foreground service types `dataSync` and `mediaProcessing`: exports that keep running in the
        background;
      - microphone: voice recording;
    - generative AI: the report action;
    - internal testing first, then the pre-launch report.
  - **Data safety** (recommended answers, the owner confirms them):
    - Nothing is collected by the developer.
    - When the person uses cloud AI with their own key, what they choose (audio for transcription,
      photos for Erase, Upscale, Enhance and Photo to video, prompts) goes from the phone to that
      provider. It is declared as collected, processed ephemerally, for app functionality, optional,
      encrypted in transit, and not shared.

## 12. Not in Phase 7 (unchanged, with what it costs)

- Proxy media for 4K: a 4K clip still decodes at 4K in the preview; section 7.3 removes the larger
  part of its cost.
- HDR export: HDR footage keeps being tone-mapped to SDR, which every player shows correctly.
- Subsetting the bundled fonts: the APK keeps about 0.9 MB of fonts, and the licences need no extra
  care.
- The layered preview's hitch at item switches: a short pause in the preview only; exports are not
  affected.
- The photo preview's GL context made on the main thread: tens of milliseconds when a photo opens.
- Freeze stills before Android 11 can be 16-bit: possible banding in freeze frames on Android 8 to 10.
- Reverse's per-frame texture copies: reversing a 4K clip is slow but works.
- The overlay still's key and mask on the CPU: a slower still while dragging only.
- Phase 4B and 5B visual minors stay:
  - text opacity on photo texts;
  - perspective beyond the crop;
  - the stage still without effects;
  - the live outline during a mask drag;
  - keyframe diamonds in transition overlaps;
  - the flash on a font change;
  - frames and cards keeping their size when Ratio changes.
- `ArtSizes.MAX_SIDE` stays 4096: a hand-edited project can still ask for one 64 MB card.
- Moving the crop box with TalkBack: TalkBack users still pick aspect shapes, rotate, flip and reset,
  but cannot move the box.
- An open panel after the system ends the app: the editor reopens on the tools row (applied edits are
  saved).
- Go to time keeps a text keyboard, because times need ":".
- The recorder's 3-second retry stays.
- Auto Edit's and Scenes' algorithms are measured, not changed: a ten-minute clip still takes minutes,
  with honest progress and Cancel.
- Cloud backup stays as Phase 1 set it. With more than 25 MB of project files, Android skips the
  cloud backup (device-to-device transfer has no such limit).
- No crash reporting, analytics, in-app review or in-app update prompts.
- Phone layouts on tablets: wide screens get wide margins.
- On-device speech recognition is still unheard on an emulator, because the emulators have no
  offline English recogniser.

## 13. Strings and docs

- Every new string exists in English, Malay and Indonesian, following the existing rules (ms and in
  plurals only `other`, `Anda` in Indonesian, apostrophes escaped).
- The README gains a "Release" section: how to build the bundle, where the listing is, how the device
  tests run.
- Section 17 records what was built and measured.

## 14. Verification (the brief's per-phase checks)

- **Compilation:**
  - the build;
  - lint at or under the baseline (app at most 6 after section 4);
  - translation parity 0.
- **Navigation:** the app's device tests on API 26, 34 and 36.
- **Real media:** the media device tests on the three, the export through the UI, and the monkey.
- **Existing features:** the full unit suite, the existing device suites, and the minified journey.
- **Memory and performance:** section 7.6's numbers and the memory test's bound.
- **Play checks:**
  - target 36;
  - the 16 KB check;
  - the unsigned bundle builds on every push;
  - the signed bundle builds on a manual run once the owner has added the secrets;
  - `StoreListingTest`.

## 15. Left to the builder

- Exact class and test names, and the order of steps inside each test.
- The emulator runner's options per matrix entry, and the plugin's task names.
- Which composable takes each test tag.
- The fixture generation commands and the exact screenshot choreography.
- How the encoder catalogue is filtered for software encoders: by `MediaCodecInfo.isSoftwareOnly` from
  Android 10, by the `OMX.google.` and `c2.android.` name prefixes before.
- The removal message for each kind of item.

## 16. Rulings

Each is my call on the owner's behalf; the cost is what it costs if it is wrong.

1. **R1** — Version 1.0.0; `versionCode` stays the CI run number. Cost: recreating the workflow resets
   the count, and the next upload would be refused until the code is raised by hand.
2. **R2** — `targetSdk` stays 36 (Play's requirement since 31 August 2026); Android 17 behaviour is
   left out. Cost: about August 2027 the target must move to 37, with its own testing.
3. **R3** — The upload key comes from four environment variables or a git-ignored
   `keystore.properties`. With none of them, release builds are unsigned; with some, the build fails.
   Cost: a local release build without them makes an unsigned bundle that Play refuses (with a
   warning).
4. **R4** — The signed bundle is built only by a manual run with `play_bundle`, from secrets, and is
   attached to the one release; the next push removes it. Cost: the owner must download it before
   pushing again, or run the build again.
5. **R5** — `localeFilters` en, ms, in. Cost: on a phone in another language, library dialogs (for
   example the system photo picker's fallback) show in English like the app.
6. **R6** — A 16 KB check in CI (zipalign plus ELF alignment), and API 36 tested on a 16 KB page
   image. Cost: none beyond a minute of CI.
7. **R7** — R8 rules change only for failures a device run shows. Cost: an R8 problem in a flow no
   test or monkey reaches would ship.
8. **R8** — Device matrix: API 26 (Google APIs), 34 (Play Store), 36 (Play Store, 16 KB). Cost:
   Android 9 to 13 and 15 are inferred, not run.
9. **R9** — App device tests run the real application and Hilt graph, with the orchestrator clearing
   data, and seed committed ffmpeg-made fixtures. Cost: slower tests, and about 2 MB of fixtures in
   the repository (not in the APK).
10. **R10** — Rotation is tested through activity recreation, plus one real rotation. Cost: a
    rotation bug that only appears with a real sensor-driven change on a phone would be missed.
11. **R11** — The memory check is open/close five times with a 40 MB PSS growth bound, with no
    LeakCanary (unmaintained since 2024, and slow on emulators). Cost: a small leak under the bound,
    or one outside the editor, passes.
12. **R12** — StrictMode in debug builds, log only; main-thread violations from FRAMEFLOW code during
    start-up and the editor's opening are fixed, others listed. Cost: other violations stay until a
    later release.
13. **R13** — A Baseline Profile with the official plugin, generated on the CI emulator and committed;
    `profileinstaller` added. Cost: the profile goes stale as code changes until it is generated again
    (one manual step).
14. **R14** — Start-up is benchmarked on the emulator, 8 cold starts for each mode. Cost: the numbers
    show the direction, not what a phone sees.
15. **R15** — A 3,000-event monkey run with a fixed seed on the minified preview. Cost: random taps
    reach some flows rarely.
16. **R16** — Pictures larger than the frame are scaled to it before colour, effects, key and mask.
    Cost: grain and noise reduction on large clips now look as they would at the frame's size, a
    little stronger than in 0.6.1 exports of 4K clips.
17. **R17** — LUTs are parsed on I/O before an export's composition. Cost: none expected.
18. **R18** — A silent export's audio track is 32 kbps. Cost: none audible, since it is silence.
19. **R19** — One reader per clip for the filmstrip (three cached, 10 s idle release). Cost: two
    filmstrip rows of the same clip wait for each other's frames.
20. **R20** — The start-up storage sweep counts every `ff-project:` value in the project file, its
    backup and every snapshot, skips open projects and anything unreadable. Cost: files referenced
    only by an open editor's undo history survive until the next start (never deleted early).
21. **R21** — The index is rebuilt from project files at start-up; rows are never removed. Cost: a
    project that was in Recently deleted when the database was lost comes back as an active one.
22. **R22** — Cancel after the gallery copy counts as Saved. Cost: someone who wanted the copy gone
    must delete it in their gallery.
23. **R23** — A failed `.ffproj` export deletes its document. Cost: with a provider that refuses
    deletes, a partial file stays (the message says so).
24. **R24** — A sound with no decoder on the phone is refused when added. Cost: such a file cannot be
    used even as a placeholder to replace later.
25. **R25** — Album covers carry their rotation. Cost: none.
26. **R26** — Removal messages name the kind removed. Cost: none.
27. **R27** — The month count re-reads at the turn of the month. Cost: none.
28. **R28** — Phase 1's three small fixes (count line, chevron, damaged-file message). Cost: none.
29. **R29** — Hardware encoding: a switch shown only where both encoder kinds exist; when off, the
    export choices follow the software encoders. Cost: phones with only hardware encoders get no
    switch, which is right for them, but a broken encoder there has no workaround.
30. **R30** — The Notifications row opens the system settings for the app instead of in-app toggles.
    Cost: one more screen to reach, but the system already holds per-channel switches.
31. **R31** — The report sheet opens a prefilled page in an in-app browser tab; the default is a
    GitHub issue form, and the owner can set a private form. Cost: on the default, a reporter needs a
    GitHub account, and the report is public; if Play's reviewer wants a fully in-app form, the owner
    sets the Google Form URL (no code change).
32. **R32** — The store listing lives in the fastlane layout in three languages, with `default.txt`
    changelogs, checked by a unit test. Cost: none if the owner pastes it by hand instead.
33. **R33** — The icon and feature graphic are drawn by a committed script from the app's own icon
    and font. Cost: a plain feature graphic; a designer's would be livelier.
34. **R34** — Four real screenshots come from the CI emulator, with generated fractal media in the
    editor. Cost: they show patterns, not real footage; the owner may replace them with phone
    screenshots.
35. **R35** — The privacy policy is a Markdown page in the repository, with contact through issues.
    Cost: its public URL works only after merging into `main` (or as a branch URL until then).
36. **R36** — The Play guide recommends the 18+ audience and gives Data safety answers. Cost: the
    owner may choose differently; the answers must match whatever they choose.
37. **R37** — Section 12's items stay as they are, each with its cost there.
38. **R38** — The toolchain is frozen for the release; only this phase's new libraries are added.
    Cost: lint keeps its five "newer version" warnings.
39. **R39** — No crash reporting, analytics or in-app review: Play's Android vitals is the crash
    signal. Cost: no stack traces from users outside Play's reports.
40. **R40** — Measurements are reported as emulator numbers, with Auto Edit and Scenes measured but
    not tuned. Cost: no phone numbers until the owner tries a build.
41. **R41** — Home's AI video and AI photo open the AI Studio tab, not a category inside it. Cost: one
    more tap to reach a category.
42. **R42** — AI Studio offers only the statuses that have features. Cost: none; a status comes back
    when a feature has it.

## 17. As built

Where Phase 7 as built differs from or settles what sections 4 to 14 leave open, as the person
sees it. The plan's record of decisions
(`docs/superpowers/plans/2026-12-28-frameflow-phase7-decisions.md`) has every ruling, its reason
and what each costs if wrong. Every number here is an emulator's, never a phone's.

**The release build (section 4).**
- The app is 1.0.0. The preview APK reads 1.0.0-preview with its CI build number. The release
  bundle builds, unsigned, on every push, and is signed only on a manual run with the owner's
  upload key.
- The APK holds the default language (English), Malay and Indonesian. The other languages that
  libraries ship are gone, so a phone set to French shows the app and its dialogs in English.
- A build given only some of the four upload values fails and names the missing ones; given none,
  Gradle says that release builds are unsigned. A manual signed run refuses when the release
  already holds another run's build.

**CI (section 5).**
- One kept run and one release, as before. `build` adds the 16 KB check and the unsigned bundle.
- Device tests run on Android 8 (API 26), 14 (API 34) and 16 with 16 KB pages (API 36), each
  emulator with 4 GB of memory. A download that fails is tried again, up to three times, before a
  job fails.
- A device test still running after two minutes logs every thread; after four minutes its process
  is ended and the test fails, so a hung test can no longer hold a run. Each test's start and end
  are printed as they happen.
- `release-checks` makes the Baseline Profile, runs the start-up benchmark, the minified journey
  and the monkey, and fails a step whose test reports anything but passed, a skipped test included.
- The profile and the screenshots come back through the log, as base64 of gzip; nothing is
  uploaded.
- On the Play Store images, the Play Store updates Google Play services while the jobs run, and
  Play services then ends the app's process: its update stops every app that uses it, and its
  module loader kills a process whose module set-up changed under it. This is Play services' own
  doing, not the app's; on a phone it can happen after a Play services update, and the app reopens
  where autosave left it. A test, media test class or release-checks step whose process the log
  shows Play services ended runs once more, with a warning, and has to pass then. `release-checks`
  turns the Play Store off first; the device-test jobs keep it, so the ML Kit modules can download.

**Device tests of the app (section 6).**
- Eighteen app tests run on each level:
  - navigation: every tab, every Settings page and Back, theme, language, and Help and
    Notifications by the intent they send;
  - the video project: order numbers, playing, recreation, a real rotation, and export;
  - the photo project, Auto Edit, a template, AI Studio, and the editor's memory over five opens.

  The store screenshots run on their own on Android 14.
- While a test waits on the app, time passes for the screen too, as on a phone. A test that only
  slept froze the screen's clock and read a stale screen.
- A test skips only where the phone lacks what it needs, and logs why:
  - Android 8 has no decoder for the 4K clip of the 2× Blur measurement;
  - the emulators have no offline speech recogniser;
  - Android 8's image has no Play Store, and its Play services (20.24) offers no subject
    segmentation module, so the cut-out check runs on Android 14 and 16, where the module
    downloads and cuts the subject out. On Android 16 it also skips, saying why, if the module
    fails on 16 KB pages, as Play services' older module did in runs 82 and 83.
- StrictMode no longer reports FRAMEFLOW disk reads at start-up or when the editor opens: the app's
  folders are named without asking the disk, and whether a music track is made is looked up off
  the main thread. Two reads outside those moments stay, listed in the decisions record: AppCompat's
  own read when a language is picked, and the delete of an old file when an export starts.

**Performance (section 7).**
- The Baseline Profile and the start-up profile are committed (45,049 rules each, made by the
  journey in CI run 97), and
  profileinstaller compiles them on a sideloaded APK's first runs, the preview's included.
- A picture larger than the frame is shrunk to the size it is drawn at, allowing for its largest
  zoom, right after its crop; one no larger is left as it is. An effect at 0 no longer runs a
  GPU pass.
- The filmstrip keeps one reader per clip, for up to three clips, each let go after 10 s unused.
- An export reads its LUTs before it starts; an export with no sound writes a 32 kbps silent
  track.

Measured on the emulator: API 34, x86_64, swiftshader (CI run 95; the two start-up rows over runs
95 to 99, eight starts each, as emulator start-up times vary from run to run).

| What | Measured |
|---|---|
| Cold start to Home, without the profile | median 1,048 ms in run 99 (min 995, max 1,121); 904 ms in run 98; 928 ms in run 97; 1,071 ms in run 96; 1,154 ms in run 95 |
| Cold start to Home, with the profile | median 942 ms in run 99 (min 842, max 1,048); 843 ms in run 98; 911 ms in run 97; 1,015 ms in run 96; 929 ms in run 95 (each run measured the profile it had just made, except run 96, whose profile journey failed and which measured the committed one; the app ships run 97's) |
| Memory after the editor opens (PSS) | 222,335 KB |
| Growth over five opens of the editor | 984 KB (197,345 → 198,329 KB) |
| Export of a 10 s 1080p project (1440 × 1080) | 9,518 ms |
| 2× Blur, before the pre-fit | 115,341 ms, rendered as the 720p preview (run 79) |
| 2× Blur, after the pre-fit | 19,236 ms as the same 720p preview (run 81); 33,725 ms as a 1080p export |
| 2× Blur as a 1080p export, before the pre-fit | not measured: the test rendered the 720p preview until after the change was made |
| 20 filmstrip frames | 486 ms with one reader, 558 ms with a reader per frame |
| A silent export's audio | 31,999 bit/s |
| Auto Edit analysis | 11.7 s per minute of footage |
| Scenes | 11.4 s per minute of footage |
| Preview APK | 6,353 KB |
| Release bundle (unsigned) | 13,673 KB |

**Fixes from earlier phases (section 8).**
- At start-up the project index is rebuilt first, then the bin is emptied of expired projects,
  then each closed project's `media` folder loses the files that its project, its backup and its
  snapshots no longer name. A file written in the last hour always stays.
- A rebuilt project whose file names another id is listed under its folder's id, as opening it
  already did.
- Cancel after the gallery copy ends as Saved. A failed `.ffproj` export deletes its half-written
  file; a project that vanished while exporting keeps its own message.
- A sound the phone cannot decode is refused by name: "This phone can't play this sound's format
  (AC-3)."
- Removing a title, caption, sound or overlay says what was removed; "Clip removed" is only for
  clips.
- A damaged project file says it is damaged. A file over 8 MB is called "not a project", since it
  is never read.
- Projects hides its count line while a search matches nothing, and keeps the sort control at the
  end.
- Home's AI video and AI photo open AI Studio; the "Soon" wording is gone. AI Studio shows no
  filter or legend line for a status without features.
- The editor's and Auto Edit's previews show the first frame as soon as it is drawn, paused or
  playing, instead of a black stage.
- A preview made while its screen is out of sight (a template's sample, a template's edit, an Auto
  Edit plan) is neither prepared nor played behind another screen or app: it is prepared and starts
  when the person comes back. A preview paused by leaving its screen stays paused.
- The release monkey's crash (a back gesture's progress arriving after the window let go of its
  input on Android 14) is gone with androidx.navigationevent 1.2.0.

**Settings (section 9).**
- Hardware encoding sits in Settings › Export after Photo quality, only on phones with both kinds
  of H.264 encoder. Off keeps exports and compressions to the software encoders. A saved Off is
  ignored on a phone without both kinds, so Export can never be left with no encoder; a format
  that has no software encoder still exports on hardware.
- With hardware encoding off, Settings' video format follows the software encoders, while new
  projects' sizes and frame rates still list every encoder's; Export fits a project to the
  encoders and shows that before exporting.
- Notifications opens the system's notification settings for the app, or the app's details page
  on a phone that has none.

**Reporting AI results (section 10).**
- Report sits on AI Studio's image, music and video results, and in the photo editor's Erase,
  Upscale and Enhance panels while the photo is that tool's result: the editor closes the tool
  when a result arrives, so the person opens it again to report. It also shows on Upscale's "too
  large" and Enhance's refusal. A report needs no saved key.
- The page opens in a Custom Tab; without a browser the sheet says so. "Include my prompt" sends
  the words sent at Make; a screen opened after the job started sends the job's 40-character
  title. An Enhance report leaves the description out.
- Reports go to this repository's issue form, which asks for words rather than attachments and no
  keys or contact details. Its `content-report` label is created by the owner (the Play guide says
  so); until then reports arrive unlabelled. The date sent is the UTC day.

**Store listing and the Play Console package (section 11).**
- The listing, in English, Malay and Indonesian, puts Erase, Upscale, Enhance, image, music and
  video generation and Groq captions under "Cloud AI with your own key", and every line naming 4K,
  2160p or 60 fps carries "where your phone supports it".
- The feature graphic keeps 96 px clear on every edge. The screenshots are Home, Templates, the
  editor with a template project played for 1.5 s and paused, and AI Studio, in English and the dark
  theme.
- The privacy policy also covers AI on the phone (ML Kit's anonymous usage data), says the app is
  meant for people aged 18 and over, and says that a Gemini key on the unpaid tier lets Google use
  what is sent to improve its products. Its public address exists once it is merged into `main`.
- The Play guide also covers creating the report label, a local `keystore.properties`, restarting
  the version code with an offset, where Report appears for the Generative AI declaration, and
  ML Kit's diagnostics in Data safety.

**Verification (section 14).**
- 2,981 unit tests pass, and build-logic's 8 (run by hand: CI does not run them); lint is at the
  baseline (app 6, designsystem 2, others 0); translation parity has no problems.
- CI run 99 is green: the device tests on API 26, 34 and 36, the release checks (monkey,
  benchmark, journey) and the build with the 16 KB check and the unsigned bundle. The APK targets
  API 36. Two emulator faults came first: in run 98 the rotation test hung on API 26, in Compose's
  test library rather than the app, and the test now waits for the restarted activity; in run 99
  the emulator's codec service stalled a template export on API 34, which passed when its job ran
  again.

## Sources

1. Google Play Console Help, "Target API level requirements for Google Play apps":
   https://support.google.com/googleplay/android-developer/answer/11926878
2. Google Play Console Help, "Details on Google Play's Photo and Video Permissions policy":
   https://support.google.com/googleplay/android-developer/answer/14115180
3. Google Play Console Help, "AI-Generated Content" policy:
   https://support.google.com/googleplay/android-developer/answer/13985936
4. Google Play Console Help, "Understanding Google Play's AI-Generated Content policy":
   https://support.google.com/googleplay/android-developer/answer/14094294
