# FRAMEFLOW Studio — Phase 1 decisions

Decisions taken while building Phase 1 where the plan was silent, unclear or wrong, each with what it
costs if it proves wrong; then the final review's findings and the minor issues left for later. The
[spec](../specs/2026-12-21-frameflow-phase1-design.md) and the [plan](2026-12-21-frameflow-phase1.md)
remain the authority; this file records how they were applied. Later phases should read it before
changing the code these decisions touch.

## Rulings, task by task

### Task 1

- Kotlin 2.4.21 instead of 2.5.0 — Hilt 2.61 shaded kotlin-metadata reads only up to 2.4 metadata (hiltJavaCompile failed) — cost if wrong: none; bump when Hilt supports 2.5.
- compileSdk 37 + compileSdkMinor 2 (android-37.2) — Compose 1.13.1 and Coil 3.7 require 37.1+ — cost: CI must install platform 37.2.
- Maven Central via Google mirror in ~/.gradle/init.d (local only, not in repo) — sandbox hit Maven Central rate limits — cost: none for CI.

### Task 3

- DocumentOps.appendAssets takes `newId: () -> String` instead of `IdGenerator` — keeps core:model free of core:common (pure, no DI types); callers pass `ids::newId` — cost if wrong: none, one-line adapter.
- JSON lives in `object ProjectJson { format; encode(); decode() }` instead of `ProjectDocument.json` — decode runs a schemaVersion migration map before deserialising, one place for future upgrades — cost: none.
- TimelineTest written after Timeline.kt (Timeline was written in the GREEN step for DocumentOps) — verified by mutation (durationUs ignoring speed → clipDuration_accountsForSpeed FAILED, log t3-mutation.log), then restored — cost: none.

### Task 3→CI

- CI run 1 failed (:core:datastore:testDebugUnitTest found generated R/Hilt classes but no tests → Gradle 9 failOnNoDiscoveredTests); set failOnNoDiscoveredTests = file("src/test").exists() in the convention plugin — keeps the misconfiguration check where tests exist — cost: a module whose tests live elsewhere would skip the check (none do).

### Task 4

- FfIcon is a value class over a drawable resource (not ImageVector) — icons can live in enums/nav destinations and later in notifications; FfIconImage draws them — cost: none.
- FfSearchField takes a caller-owned TextFieldState instead of query/onQueryChange — the String BasicTextField is deprecated and syncing a String both ways drops keystrokes; screens bridge with snapshotFlow — cost: VM tests call onQueryChange directly.
- added FfButtonStyle.Outline/Ghost/Danger, FfSpinner, FfSheetItem, FfConfirmDialog/FfTextFieldDialog beyond the brief's list — needed by the screens in T12–T16 — cost: none.

### Task 5

- ProjectDocumentStore(rootDir) without a Json parameter — it uses ProjectJson so reads go through the schema migration path — cost: none.
- added recovery details beyond the brief — a complete project.json.tmp left by an interrupted rename is committed (Ok, not "recovered"); a recovered document is written back and the damaged file kept as project.json.damaged so the next open is clean and the good .bak is not overwritten; copyProject copies document + thumbnail only (no history, whose JSON carries the old id) — cost: none.

### Task 6

- ProjectDao also has getAll() and setThumbnail(id, path); settings setters reject frame rates / photo durations outside AppSettings lists and the reader falls back to defaults for unknown stored values — needed by T7 reconciliation and thumbnails; keeps prefs valid — cost: none.

### Task 7

- autosave schedules a save at most 300 ms (content) / 1 s (editor state) after the FIRST unsaved change and later changes never postpone it (throttle, not pure debounce) — playback updates the playhead constantly and would otherwise starve content saves; "3 edits within 300 ms → 1 write" still holds — cost: none.
- snapshot policy — "created"/"imported" on creation, "open" when the document changed since the newest snapshot, "autosave" at most once per 60 s of content saves, "before-restore" before a restore; editor-state saves never snapshot — cost: history granularity of one minute.
- createProject(type, assets, settings, name = null) — default name is the locale-formatted creation date/time; PHOTO projects keep only the first image (no timeline) and use the photo's own reduced aspect (new CanvasRules.photoAspect, tested in core:model) — cost: callers wanting another name pass it.
- thumbnails are versioned files (thumbnail-<millis>.jpg) via store.writeThumbnail/thumbnailFile(id): File? — a fixed file name lets image caches show stale covers; T5 test updated accordingly — cost: none.
- ThumbnailCache is an interface in core:data; its Coil implementation is bound in the app module with the ImageLoader (T10) — core:data cannot see Coil — cost: none.
- while a project has an open session, repository rename/duplicate/export go through or flush that session (single writer); openSession first closes any older session for the same project; documents read for id X always carry id X — cost: none.
- ProjectSession constructor and ProjectSessionStorage are public so feature tests can build sessions over fakes — cost: none.

### Task 8

- core:media services are interfaces with Android implementations bound in MediaModule (MediaStoreSource, MediaProbe, MediaAccess, ProjectThumbnailGenerator, PreviewPlayer + PreviewPlayerFactory); no separate MediaQuery type — T9/T11/T12 tests need fakes and query(kinds, bucketId) already carries the query — cost if wrong: none functional.
- DeviceMedia.bucketName and DeviceAlbum.name are nullable and the gallery labels null as "All media"/"Unknown" in the user's language, instead of the source writing "Unknown" — per-app language does not reach application-context resources below API 33 — cost if wrong: one elvis in the gallery UI.
- ProjectThumbnailGenerator.generate(asset, atUs, maxSizePx) returns JPEG bytes (null when unreadable) instead of writing a File — ProjectRepository.setThumbnail(id, jpeg) owns versioned thumbnail files (T7) — cost if wrong: none.
- MediaAccess.isReadable is suspend (it opens a descriptor on IO) — cost if wrong: none.
- PreviewState gained failed: Boolean and ThumbnailRequest gained rotationDegrees (default 0) — the workspace can say playback failed instead of showing black; legacy (Android 8-9) MediaStore photo thumbnails and fallback decodes are not upright otherwise — cost if wrong: none.
- preview renders each clip fitted into the canvas at no more than 720p short side (Presentation per item); export in Phase 3 uses the canvas resolution — keeps preview memory/GPU light on all devices — cost if wrong: slightly softer preview on large tablets.
- DeviceMedia.dateTakenMillis is the effective date (taken, else modified) and the source sorts newest-first in memory — rows without a date taken would otherwise sink to the bottom — cost if wrong: an in-memory sort of the library per query (milliseconds).
- the probe trusts the file (MediaMetadataRetriever/MediaExtractor/EXIF) over the gallery hint for size, rotation and length — MediaStore has no video rotation before Android 10 (Review Focus) — cost if wrong: one extra open per imported item.
- ProjectPreviewPlayer (CompositionPlayer) has no unit test — CompositionPlayer needs GL and cannot run under Robolectric; T12 drives a fake PreviewPlayer and playback is checked on a device via the preview APK — cost if wrong: playback bugs only show on a device.
- the Coil thumbnail fetcher returns memory-cached bitmaps (Keyer registered) and relies on the system thumbnail caches rather than Coil's disk cache — cost if wrong: non-MediaStore thumbnails are re-decoded after an app restart.

### Task 9

- ImportMediaUseCase(probe, thumbnails, repository, settings, ids, clock); onProgress defaults to no-op and reports (0, total) first, then once per item, never going backwards — the brief fixed only the methods — cost if wrong: none.
- items are probed up to 4 at a time and the project keeps the selection order (tested with out-of-order completion) — 100 sequential probes would take several seconds — cost if wrong: four descriptors open at once during import.
- addToProject reuses an asset already in the project with the same URI (test addingMediaThatIsAlreadyInTheProjectReusesItsAsset, RED by mutation → GREEN) — so relinking it later fixes every clip that uses it — cost if wrong: none.
- a relink that cannot be read or is a different kind returns ImportResult(imported = 0, skipped = 1) and leaves the document untouched, rather than throwing — the gallery shows one "could not use this item" message for both — cost if wrong: the UI cannot tell the two causes apart.
- a PHOTO project takes the first readable photo; anything else picked counts as skipped; a failed thumbnail write does not fail the import (lists show a placeholder) — cost if wrong: none.

### Task 10

- only the five tab routes exist after T10; GalleryRoute, EditorRoute, TrashRoute, StorageRoute, AboutRoute and PrivacyRoute are added with their screens (T11, T12, T14, T16) — a route without a screen is dead code — cost if wrong: none.
- the five tab screens are title-only placeholders until T13–T16 replace them; T17 checks that none ships — cost if wrong: none (interim).
- new module core:testing (FakeProjectRepository, FakeSettingsRepository; more fakes join as tasks need them), wired as testImplementation into every feature and app; hilt-android-testing added for Robolectric tests on the real Hilt graph — VM tests in T11–T16 need a repository that behaves — cost if wrong: one extra module.
- the splash stays until the saved theme is read; content composes in DARK meanwhile, and system bar icons follow the theme — avoids a light/dark flash — cost if wrong: none.
- Auto Backup includes files/projects/, the settings DataStore and the database; the session (resume) marker and caches stay on the device (spec: documents, database, settings) — media URIs may not resolve after a restore, which the workspace shows as offline with relink — cost if wrong: none.
- Coil memory cache 15% of app memory; disk cache 64 MB in cacheDir/thumbnails (cleared by Settings → Storage) — cost if wrong: none.

### Task 11

- core:media lint had 46 Media3 opt-in errors — @OptIn(UnstableApi[, ExperimentalApi]) on CompositionFactory, PreviewPlayer, ProjectPreviewPlayer; Uri.parse -> toUri (core-ktx) — lint clean — cost: none.
- added ProjectRepository.activeSession(id) + ProjectSession.isOpen — add/relink must go through the editor's open session, or two sessions on one project overwrite each other — cost: one interface member.
- GalleryViewModel gets its route by Hilt assisted injection (@HiltViewModel(assistedFactory) + hiltViewModel(creationCallback)), not SavedStateHandle.toRoute — plain JVM tests — cost: selection is not restored after process death while the gallery is open.
- ShowMessage carries a typed GalleryMessage (LimitReached, NothingImported, CannotUse, ProjectUnavailable, ImportFailed); OpenEditor/Finished carry the skipped count — VM holds no Context; skipped count reaches the editor (route arg, or previousBackStackEntry savedStateHandle[IMPORT_SKIPPED_RESULT]) — cost: none.
- EditorRoute(projectId, importSkipped) + stand-in EditorScreen created now (unreachable until Home gets buttons in T13), replaced in T12 — cost: none.
- one MediaStore query per load for the mode's kinds; tabs, albums, album items derived in memory with now-public AlbumGrouping; unused MediaStoreSource.albums() removed — consistent counts, half the I/O — cost: whole library held in memory (~10 MB at 50k items); paging later if needed.
- tray length counts photos at the photo-duration setting (VM reads SettingsRepository) — it is the length the video will have — cost: none.
- permission asked once automatically when the gallery opens without access; images+video (+USER_SELECTED on 14+) requested together in every mode — one prompt covers all modes — cost: photo-only modes also ask for video.
- gallery composables written before GalleryContentTest/GalleryRouteTest; RED shown by 4 mutations (tray action, blocked state, pick-number semantics, progress text), each failing its intended test — cost: none.
- FINDING — R8 renamed route enums (ProjectFilter -> ae2, GalleryMode -> hx0) and Navigation resolves enum args via Class.forName(serialName) when building the graph, so preview APKs since T10 (0675e02) would crash at launch; fixed with `-keep enum com.frameflow.studio.** { *; }` + @Keep on GalleryMode (lint MissingKeepAnnotation); mapping.txt verified — cost: our enums are not unboxed/obfuscated (negligible).
- FfSnackbarHost added to the design system (raised surface, no accent) — reused by later screens — cost: none.
- app-level Home -> Gallery navigation test deferred to T13 (Home has no buttons yet); GalleryRouteTest proves the enum + nullable args survive navigation — cost: Hilt wiring of the gallery VM is checked by compilation only until T13.

### Task 12

- core:model gains insertClip(clip, index, nowMillis) (TDD, 2 tests) and undo puts the removed clip back at its index — restoring a saved timeline would also undo edits made in between — cost: undo covers only the latest removal (the newer snackbar replaces the older one, so Undo always means the latest).
- EditorUiState goes beyond the brief: status (LOADING/READY/UNAVAILABLE), projectId, frameRate, photo: PhotoUi?, history; isEmpty/canPlay/selectedClip are derived — the brief's fields cannot show loading, an unopenable project, the photo workspace or version history — cost: none.
- extra actions selectClip(null) (clear), onStart() (re-check media availability after returning: files may be deleted or access revoked meanwhile), retrySave(), dismissRecovered(), loadHistory(), onMediaAdded(skipped) — each backs a visible control or lifecycle need; all covered by tests — cost: none.
- the preview leaves offline clips out (as T8's CompositionFactory does), so the saved playhead and clip-select seeks are in preview time — cost: after a relink the saved playhead may point at a different moment.
- player positions are saved only while the player reports ready (it reports 0 before that), so opening never overwrites the restored playhead — cost: none.
- no preview player is created for photo projects (no codec held for nothing) — cost: none.
- the VM takes a SavedStateHandle so the route's "N items couldn't be added" message shows once, not again after process death; add/relink results arrive via the editor entry's savedStateHandle key, reset to null (not removed) so later results reach the same flow — cost: none.
- SessionTracker writes run in @ApplicationScope; close waits for the open record before clearing it, so leaving quickly cannot leave a stale resume record — cost: none.
- core:testing gains FakePreviewPlayer, TestSessionTracker (the real tracker over a temp DataStore), FakeProjectRepository.recovery/saveFailure; the fake's readSnapshot now throws FileNotFoundException like the real store — tests drive the real SessionTracker and the real CompositionFactory under Robolectric — cost: none.
- a Canvas scrubber with progress semantics (SetProgress) replaces Material3 Slider — M3 1.5.0's value Slider has no thumb/track slots and its default track is heavy for this design — cost: own gesture code to maintain.
- TDD evidence — the 17 VM tests failed to compile before the VM existed, then 15 deliberate mutations of the VM were each caught (t12-mutation.log); the 16 EditorContent tests ran RED on an empty stub (16/16 failing) before the UI was written — cost: none.
- ms/in label the relink action "Ganti", matching the gallery's relink screens ("Ganti video yang hilang") — cost: none.
- the photo workspace decodes at most 2560 px (pinch up to 5x, double-tap 2.5x) and lists file, dimensions, size and date taken with "Photo editing tools arrive in Phase 3." (no dead tool buttons) — cost: deep zoom on large photos is softer than the original.
- version history reloads whenever its sheet appears (also after the app is recreated with the sheet open) — cost: one extra read per rotation while open.

### Task 13

- Import opens the system file picker (SAF open-document, video/* and image/*) and makes a new video project from the picked files on Home itself (HomeViewModel + ImportMediaUseCase, real progress dialog; Cancel or back cancels), not through an onImport navigation callback — New video already opens the gallery of device media, so a second door into the same gallery would duplicate it, while SAF reaches Downloads, cloud drives, SD cards and other apps' files as the spec's SAF line asks; read access is kept with takePersistableUriPermission where the provider allows — cost: a second import surface to maintain; pointing the button at the gallery is a one-line change.
- HomeUiState adds `loaded` (no "No projects yet" flash before the first read) and `importing` (progress) to the brief's recent/draftCount/resume — cost: none.
- the resume offer shows only while its project is in the live (not trashed) list; a record naming a missing or trashed project is left as it is, so restoring that project brings the offer back until it is dismissed or any project is opened — cost: an offer can reappear after a restore from the trash.
- callbacks — one onOpenProject(projectId, importSkipped) serves Recent, Resume and the editor opening after an import; onImport stays inside Home (see above); the other briefed callbacks are as named. Opening the editor clears the offer through SessionTracker.onEditorOpened — cost: none.
- tools row = Import, Auto Edit (Phase 5), AI video and AI photo (Phase 6), Templates, Trim and Speed (Phase 2), Compress (Phase 3, needs export); unbuilt tools are dimmed with a "Soon" tag and answer "<tool> is coming in Phase N."; the AI tools' message carries "Open AI Studio" (the briefed onOpenAiStudio); Templates opens its tab — cost: the phase numbers must stay true as phases ship.
- tool buttons are sized so the last one in view is cut in half when they do not all fit (checked at 360/400 dp; all eight show unscrolled at 700 dp) — the first layout ended exactly at the screen edge and hid Trim/Speed/Compress — cost: none.
- "See all" and "Drafts" open the Projects tab as a fresh ProjectsRoute(ALL / DRAFTS) (app navigateToProjects), not the tab's restored state, so the asked filter wins; Task 14's Projects screen must take route.filter as its starting filter — cost: the Projects tab's last search/scroll is not restored on those two paths.
- the Drafts row shows only when there are drafts; until export exists (Phase 3) every project counts as a draft — cost: none.
- ProjectThumbnail (core:ui) shows a project's saved cover file over a quiet video/photo mark; Task 14's grid reuses it — cost: none.
- core:testing — TestSessionTracker makes its tracker lazily and gains previousRunEndedInEditor(id) to leave a previous run's record; FakeProjectRepository gains createFailure, and its exportTo no longer marks the project exported (the real .ffproj export does not, and the Drafts count rests on that) — cost: none.
- TDD evidence — the 14 VM tests failed to compile before HomeViewModel existed; the 14 HomeContent tests ran on an empty stub (12 failing; the 2 negative ones then proven by mutation); 19 mutations, 18 caught and 1 equivalent (ImportMediaUseCase itself reports 0-of-N first) (t13-mutation.log); the 4 new app navigation tests failed with no-op Home callbacks before the wiring — cost: none.
- the Home→Gallery app test deferred from Task 11 now exists (New video / New photo open the gallery, back returns Home), with Templates tool → Templates tab and AI tool → AI Studio tab — cost: none.

### Task 14

- added DocumentStreams (core:data) with openForWriting/openForReading over the content resolver — the view model needs picked-document streams without Android in its tests; writing opens with "wt" (truncate) and falls back to "w", because a test caught "w" leaving the old file's tail after a shorter export — cost if wrong: a provider refusing both modes gets the "couldn't save" message.
- FakeProjectRepository made faithful to the real one — unknown ids throw ProjectUnavailableException; trash moves and restores of unknown ids do nothing; importFrom sets created/updated time and a fresh editor state; newId skips ids already taken by put(); FakeDocumentStreams gains a gate for slow providers — the view-model tests had passed against behaviour the real repository lacks — cost: none in production code.
- the chosen filter is saved under its own key ("filter_choice"), the route's filter only seeding it — a key named like the route argument would be pre-filled by Navigation and stop following the chips — cost: none; Task 13's fresh-route ruling still holds.
- an imported project file opens straight in the editor — the user just chose it, and the editor is where offline media show and get relinked — cost: one more Back to reach the list.
- Delete in a project's menu acts at once, without a dialog — it only moves the project to Recently deleted, with Undo on a 10 s snackbar; deleting for good (one or all) always asks — cost if wrong: a mistaken tap needs Undo or Recently deleted.
- Name sort uses a Collator at primary strength (case and accents ignored), ties by last edited; Date created and Length sort newest/longest first — cost: collation differs slightly by locale.
- with no projects at all the screen shows "No projects yet" with a New video action (to the gallery) and hides search, chips and sort; Import and Recently deleted stay in the overflow — the spec gives no empty state, and an action beats a dead end — cost: none.
- export and import go through RequestExport/RequestImport effects, the pending export id kept in SavedStateHandle while the system picker is open — survives the app being killed behind the picker — cost: none.
- the import picker offers any file type ("*/*") — .ffproj has no registered MIME type and storage apps label it differently; the contents are checked and a wrong file gets "isn't a FRAMEFLOW project file" — cost: unrelated files are visible in the picker.
- grid columns are adaptive with a 132 dp minimum (two columns on 320–411 dp phones, more on tablets), 4:5 thumbnails, video length on the thumbnail, no badge on photos — cost: none.
- the current order is a small "Last edited" control above the grid (a menu with a check on the current one), not a top-bar icon; the line beside it counts the projects shown after search and filter — keeps the order visible — cost: none.
- each tile's second line is the last-edit time (as on Home) whatever the sort — cost: sorting by date created still shows edit times.
- copy, export and import show an indeterminate bar under the title, in a fixed slot so the grid does not jump — these are single-document operations with no byte progress, so no percentage is invented — cost: none.
- ProjectFilter gets @Keep (core:model now depends on androidx.annotation 1.11.0, the version the app already resolves) — lint flagged the route enum; the app's keep-enum rule already covered it at runtime — cost: one small dependency in the model module.
- TDD evidence — view-model and DocumentStreams tests failed to compile first, and the truncation test failed on "w"; the UI tests ran on empty stubs (26 of 29 failing; the 3 absence checks proven by mutation); 3 UI tests and 3 view-model tests were added after their code, each proven by a mutant it kills; 38+3 mutations, all killed (t14-mutation*.log); the 2 new app navigation tests failed with no-op callbacks before wiring — cost: none.

### Task 15

- AiStudioUiState adds `loaded` (false until the catalogue has been read) and `AiGroup(category, features)`; counts always hold every status (0 included), groups follow AiCategory order and drop empty categories; the filter is saved under "status_filter" — the empty state must not claim "no features" before the catalogue is read — cost: none.
- feature rows are not tappable — in Phase 1 none of the 16 features works, so a tap could only open nothing or a dead end; each row shows its status, the phase that brings it and where it runs instead — cost if wrong: people may expect a details page; rows become tappable as features ship (Phase 5/6).
- the status legend is the first item of the list (one line per status), not behind an info button — always visible without a tap, scrolls away with the list — cost: about 120 dp at the top.
- status tags — Available uses the accent (the only coloured tag), In development is muted with "· Phase N", Requires API is neutral; where it runs (On-device / Cloud API) is a separate outline tag — cost: In development and Requires API are both grey and differ mainly by their words; the legend explains them.
- contrast fixed in the design system after the screenshots showed faint tags — Muted tag text textTertiary→textSecondary (dark 3.27→6.55, light 2.71→5.28), chip counts textTertiary→textSecondary (2.44–3.78→≥4.76), new accentText token for accent-tag text (light 8C5308: 3.59→5.02; dark unchanged), light accent A9690C→A3650B so white numbers on it reach 4.75 (was 4.46); FfTag/FfChip colours moved into tagColors()/chipColors(); ContrastTest pins WCAG AA 4.5:1 for every tag style, chip label and count in both states, and text on the accent, in both themes — cost: Home's "Soon" tag, Projects' filter counts and the gallery's selection badge change slightly.
- Templates shows the ten category chips and, for the chosen one, a plain statement ("Cinematic templates arrive in Phase 5") plus how the library will work; no sample thumbnails — templates that cannot be used would be fake — cost: the tab looks sparse until Phase 5.
- the templates phase comes from AiFeatureId.AUTO_EDIT.targetPhase, so the two never disagree; the chosen category is screen state in rememberSaveable (no view model) and survives recreation — cost: if templates are split from Auto Edit later, the constant must change.
- the ms/in screen titles stay "Studio AI" to match the existing tab labels (Templat/Template likewise) — cost: none.
- TDD evidence — the 6 view-model tests failed to compile before AiStudioViewModel existed; 12 UI tests ran on empty stubs (11 failing; the one absence check later killed by mutation); ContrastTest failed 3/3 on the old colours (dark Muted 3.27, light text on accent 4.46, dark chip count 3.78); the Templates recreation test failed on `remember`; mutation: 24 mutants, 23 killed at first, the survivor ("All" counting only In development) killed by the added allCountsEveryFeatureWhateverItsStatus test (t15-mutation.log, t15-mutation-b.log) — cost: none.

### Task 16

- Settings offer only the resolutions and frame rates one of the device's H.264 encoders accepts — either orientation, checked on a 16:9 frame of each preset, off the main thread, encoder list read once; a device that reports none, or whose codec list cannot be read, is offered only the current choice — the spec forbids promising 4K or high frame rates the hardware lacks, and H.264 is the planned export format — cost: a 21:9 or 4:5 canvas at the top preset can still exceed an encoder's limits, so export (Phase 3) must check its own canvas again.
- choosing a resolution the device can't encode at the saved frame rate lowers the rate to the highest it can (else the lowest) — saved defaults always stay encodable — cost: the earlier frame rate is not restored when the resolution goes back down.
- app language uses AppCompat per-app locales — Android 13+ keeps the choice in the system (and lists the app under App languages), Android ≤12 keeps it through AppLocalesMetadataHolderService with autoStoreLocales; Indonesian is set with the standard tag "id" and read back from "in" or "id"; choosing the language already in use does nothing (no needless recreation); locales_config stays "id" — lint's UnusedTranslation `in` warning is a false positive (on JDK 17+ java.util.Locale maps "in"→"id", so values-in never matches whichever tag is listed) and is left as a warning — cost: on Android ≤12 the stored choice is not in the backup rules, so a restored device starts in the system language.
- language is tested end to end only on the Android 13+ path (Robolectric's LocaleManager shadow); only the Android 16 Robolectric jar is cached offline, so AppCompat's ≤12 path cannot run here — cost: the ≤12 path is unverified until a device test.
- open-source licences are a curated list checked against the POMs of previewRuntimeClasspath plus the bundled assets — Apache 2.0 (AndroidX, Kotlin/kotlinx, Compose Multiplatform runtime, Dagger/Hilt, Coil, Okio, Guava, Accompanist, annotations, javax/Jakarta inject, Material Symbols icons), MIT (Checker Framework qualifiers), BSD-3 (Protocol Buffers inside DataStore), SIL OFL 1.1 (Geist and Geist Mono fonts; the OFL asks that its text be easily viewed by the user) — with the full texts bundled as raw resources of feature:settings (strongly typed ids: a missing text fails the build) and shown reflowed: wrapped lines join, while short lines (headings, titles) and list items keep their own line and rule lines of dashes become paragraph breaks — the words never change; core:designsystem keeps its own copies of the Apache and OFL texts in assets next to the icons and fonts (T4), so the APK carries ~15 KB of duplicate text; the OSS-licences Gradle plugin is not available offline — cost: the list can drift as dependencies change (T17 rechecks it), and two copies of two texts.
- Storage measures the app's own data — projects folder, Coil disk cache, cache/tmp — and labels the total "Projects and caches use …" rather than "FRAMEFLOW uses …", because the app itself, its database and settings are not counted and Android's App info shows a bigger number — cost: none.
- clearing the thumbnail cache or temporary files asks no confirmation — both are rebuilt on demand and never hold user work; the running button says "Clearing…", every Clear is disabled at 0 B and while any clear runs, and a snackbar says how much was freed or that it failed; projects cannot be cleared here (Projects and Recently deleted own that) — cost: an accidental tap makes thumbnails load again once.
- the Storage row in Settings has a static summary, not a live size — measuring walks the projects folder, too costly for every visit to Settings — cost: one more tap to see usage.
- Storage and Privacy share a "Storage & privacy" section (Help & support and About under "About") — a "Storage" header over a single "Storage" row read twice in the screenshots — cost: none.
- Help & support opens the repository's public GitHub issues page (ACTION_VIEW; a snackbar if no app can open links) — the app has no INTERNET permission and no account, and the repo is public with issues enabled — cost: people without a GitHub account cannot post.
- About shows version name, version code, build type and commit; BuildConfig.COMMIT comes from -Pframeflow.commit (letters and digits only, first 7), CI passes github.sha, local builds say "local" — cost: none.
- the new-projects note says the defaults apply to projects created and photos added from now on (photo length is also used when adding photos to an existing project, found in ImportMediaUseCase) and that the resolution is used for export, which arrives in Phase 3 — cost: none.
- Privacy states only what this build guarantees — the merged manifest has no INTERNET permission; the backup rules include projects, the database and settings and leave caches out; media is never uploaded, moved, copied or changed — cost: the text must change when a Cloud API feature ships.
- Storage, Privacy, About and Licences pad their scrolling content (and Storage its snackbar) for the navigation bar, as Trash does — Robolectric has no window insets, so no test covers it — cost: a regression would only show on a device.
- file layout follows the brief — LanguageController.kt also holds AppLanguage and the Hilt binding; PrivacyScreen.kt holds the shared InfoPage scaffold; AboutScreen.kt holds About, Licences and reflow; AppInfo.kt is separate; VideoEncoderCapabilities lives in core:media (bound in MediaModule) — cost: none.

### Task 17

- no translation files are created here — every task wrote its values-ms and values-in with its strings; T17 verified key parity in every module (0 missing, 0 extra) and reviewed each entry identical to English (Video, Album, Import, Offline, File, Build, Trending, Gaming, Intro & Outro, Auto Edit, resolution labels, fps, formats, the MIT copyright notice): all are loanwords, names, formats or legal text — cost: none.
- CI also publishes each build under the fixed pre-release tag preview-latest, replaced only by a higher run number — the live Releases page listed preview-build-10 last, below preview-build-2, although it was the newest (GitHub otherwise orders by date; build 10's release record looks like its neighbours, so the cause is GitHub's), which hid the newest build from the owner, who asked to download and test every version; preview-latest gives a link that always holds the newest APK; numbered preview-build-<n> releases stay and the newest 30 are still kept; the first CI commit's message wrongly blamed tag-name sorting and was corrected in the next commit — cost: one more release (31 at most); two runs finishing in the same seconds can fail that step.
- the commit is split into fix(ci) and docs(readme) instead of the plan's "feat: malay and indonesian translations, readme" — no translation changes in T17 — cost: none.

- After Phase 1, at the owner's request ("keep only one"): CI publishes only preview-latest, removes every numbered preview-build-<n> release and, after a successful build, removes older workflow runs, so one APK and one run remain. This replaces the numbered releases of the ruling above.

## Final review

A review of the whole branch by its author (no independent reviewer was used), which is weaker than a
fresh review. Each fix was proven by a test that failed first.

Fixed:

- damaged .ffproj files crash the editor when opened (negative trim-in, clip < 1 ms, frame rate 0, video without length, duplicate clip ids reach Media3 checkArgument / LazyRow keys on the main thread) — ProjectFileCodecTest.decode_rejectsDamagedProjectsTheEditorCannotOpen RED→GREEN (+ decode_acceptsVideoAndPhotoClips), mutation 13/13 killed, suite 373/373
- a failed settings or resume-marker write (storage full) crashes the app — DataStore IOException escaped viewModelScope (Settings choices, Home's resume Dismiss) and the application scope (editor open/close) — SessionTrackerTest.aMarkerThatCannotBeSaved_doesNotStopEditing, SettingsViewModelTest.aChoiceThatCannotBeSavedIsReportedAndTheSavedOneStays, SettingsScreenTest.aChoiceThatCannotBeSavedSaysSoAndTheSavedOneStays RED→GREEN, suite 373/373

Rulings:

- imported project files keep any positive aspect ratio — photo projects keep the photo's own proportions (27:500 for a long screenshot), so a tight bound would refuse real exports; only ratios past ~994,000:1 overflow the canvas size — cost if wrong: a crafted file with such a ratio could still crash the preview.
- imported clips that run past the end of their media are accepted — the app never writes them, and Media3 reports them as a playback error (the preview says it cannot play), not a crash — cost if wrong: such a project shows a preview error until the clip is relinked or removed.
- a Room write that fails on a full disk after the project file was written (SQLiteFullException) is not caught on import — the file write needs space first and fails first; catching RuntimeException broadly would hide real bugs — cost if wrong: a crash in that narrow window.
- failed resume-marker writes are dropped silently (no log, no message) — the marker is only a hint for the next launch and core:data has no logger; the user sees at worst a resume offer that is not needed, or none after a crash — cost if wrong: a broken marker store goes unnoticed in the field.

## Minor issues left for later

- the message for a damaged project file still says "That file isn't a FRAMEFLOW project file." rather than mentioning damage.
- album covers may show sideways on Android 8–9: DeviceAlbum carries no rotation for its cover, and the old MediaStore thumbnails used there are not rotated (grid and tray pass the rotation and are upright).
- the project index (Room) is not rebuilt from the project files if the database is lost or corrupted; the files stay but the lists would be empty.
- an export that fails part-way may leave a partial .ffproj at the chosen location (the user is told the export failed).
- project tile names truncate on 360 dp screens.
- the "0 projects" count line shows beside the no-matches message in Projects.
- the "Open-source licences" row has no chevron, unlike the other rows that open a page.
- lint warnings left: VectorPath (design system), unused ff_canvas_light, an obsolete mipmap-anydpi-v26 folder, newer dependency versions available.
