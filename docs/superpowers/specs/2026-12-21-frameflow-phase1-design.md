# FRAMEFLOW Studio — Phase 1 Design

Date: 2026-12-21
Status: approved in conversation (option B gallery + the owner's additions)

## 1. Intent

FRAMEFLOW Studio (`com.frameflow.studio`) is a premium all-in-one Android editor for video,
photo and AI-assisted editing, meant to be published on Google Play and to compete with the
established editors. The owner's full product spec splits the work into seven phases. Every
shipped feature must really work: no dead buttons, no simulated progress, no pretend AI.

Phase 1 lays the foundation that the next six phases build on:

* app architecture, navigation and the design system;
* the Home dashboard;
* an in-app media gallery (the owner picked option **B**: our own gallery, falling back to the
  system Photo Picker when media permission is refused);
* project management with crash-proof autosave and resume;
* honest AI Studio and Templates screens;
* Settings;
* an automatic APK build on GitHub for every pushed version.

## 2. The owner's additions (verbatim intent)

1. **Gallery:** multi-select videos and photos; tabs Video / Photo / Album; thumbnails;
   video duration; selection order numbers.
2. **Projects:** users can resume a project in its last state, including after the app was
   force-closed.
3. **Auto-save:** project metadata and changes are saved automatically; original files are
   never modified.
4. **UI:** not too many colours or cards. Premium, minimal, tidy; it must look like a real
   professional editor.
5. **AI Studio:** show the planned features, but clearly separate *available*,
   *in development* and *requires API*.
6. **GitHub Actions:** automatic APK builds so every version can be downloaded and tested;
   APK files only, no zip.

## 3. Goals (Phase 1)

* A clean multi-module Kotlin/Compose codebase that later phases extend without rewrites.
* Five top-level destinations: Home, Projects, AI Studio, Templates, Settings.
* Home: new video project, new photo project, import media, quick tools, auto edit, AI
  tools, templates, continue/recent projects, drafts.
* Custom gallery per the owner's additions, with Android 14+ partial access handled.
* Creating a project from selected media produces a real, persisted project with probed
  metadata (duration, resolution, rotation, frame rate, audio presence) and a thumbnail.
* A Phase 1 project workspace: real playback preview of the project's clip sequence, add
  media, remove a clip, relink offline media, rename. (The multitrack timeline editor is
  Phase 2.)
* Project management: search, sort, filter (all / video / photo / drafts), rename,
  duplicate, delete to *Recently deleted* (30-day retention, restore), export/import a
  project file (`.ffproj`).
* Autosave of every change, editor state included (playhead, selected clip), so a project
  reopens exactly where it was left. Unclean exits (force-close, crash, process death) are
  detected and the next launch offers to resume.
* Settings: theme, language, new-project defaults (resolution, frame rate, aspect ratio,
  photo clip duration), storage usage and cleanup, privacy statement, about, help.
* UI languages: English (default), Bahasa Melayu, Bahasa Indonesia.
* CI: unit tests + an optimised, consistently signed APK published as a GitHub Release asset
  on every push.

## 4. Non-goals (Phase 1)

Timeline editing tools (Phase 2); export to video/photo files and the photo editor
(Phase 3); audio, text, subtitles, transitions (Phase 4); Auto Edit and template content
(Phase 5); any AI processing (Phase 6); Play release signing, store listing, performance
tuning (Phase 7). Settings that would control those features are not shown until the
feature exists.

## 5. Anti-goals

* A tappable control that does nothing, or a feature shown as working when it is not.
* Writing to, moving or copying the user's original media.
* Losing project data on crash, force-close or a half-written save.
* A colourful, card-heavy "template app" look.

## 6. Constraints

* minSdk 26 (Android 8.0); targetSdk 36 (Android 16, the Play requirement in force);
  compileSdk 37 (required by current AndroidX, e.g. `core` 1.20).
* Toolchain current as of Dec 2026: AGP 9.5 (built-in Kotlin), Gradle 9.x, Kotlin 2.5,
  KSP 2.3, Hilt 2.61, Compose BOM 2026.12, Media3 1.11, Room 2.8, Navigation 2.10.
* Google Play *Photo and Video Permissions* policy: broad media access needs a Play Console
  declaration; the app must keep working without it (Photo Picker fallback).
* The build machine has no device or emulator: logic is verified with JVM and Robolectric
  tests; real media behaviour is verified by the owner on a phone using the CI APK.
* The repository is public, so CI releases (APKs) are public.

## 7. Approaches considered

### Media picking (decided by the owner)

* **A. System Photo Picker** — no permission, Play-safe, works everywhere; system look, no
  FRAMEFLOW styling.
* **B. Own gallery (chosen)** — premium look, tabs, durations, ordered selection; needs media
  permission and a Play declaration, more work. Falls back to A when permission is refused.

### Project storage (builder's call)

* Room only, document as a JSON column — simple, but a large row rewrite per edit and no
  portable file for backup.
* **Room index + one JSON document file per project (chosen)** — Room answers list queries
  (sort, search, filter); the document file is written atomically with a backup copy and
  history snapshots, is easy to recover, and doubles as the export format.

### Module layout (builder's call)

* Single `app` module — fastest to start, but boundaries erode over seven phases.
* **Multi-module with convention plugins (chosen)** — `core:*` and `feature:*` modules,
  shared build logic in `build-logic`; scales to the media engine and AI providers.

### Preview playback (builder's call)

* ExoPlayer playlist with clipping — simple, but images need special handling and it differs
  from the export path.
* **Media3 `CompositionPlayer` (chosen)** — previews the same `Composition` that Transformer
  will export in Phase 3; handles images; becomes the Phase 2 editor preview.

## 8. Design

### 8.1 Modules

```
app                 Application, MainActivity, root navigation, top-level wiring
build-logic         convention plugins (application, library, compose, feature, hilt, room, jvm)
core/model          pure Kotlin: ProjectDocument, MediaAsset, Timeline, Clip, settings models,
                    time formatting, timeline building rules (JVM module, fast unit tests)
core/common         dispatchers, clock, id generator, result helpers
core/designsystem   theme (colour, type, shape, spacing, motion), icons, base components
core/ui             domain-aware shared composables (project thumbnail, media tile, status badge)
core/database       Room database, entities, DAOs
core/datastore      DataStore preferences (settings, session tracker)
core/data           repositories: projects, documents + autosave, settings, storage, AI catalog
core/media          media engine: MediaStore source, metadata probe, thumbnails, Coil fetcher,
                    composition builder, player wrapper
feature/home        Home dashboard
feature/gallery     custom gallery + Photo Picker fallback + preview
feature/projects    Projects list, Recently deleted, import/export project file
feature/editor      Phase 1 project workspace (preview, clip strip, relink)
feature/aistudio    AI catalogue with status
feature/templates   template categories (content arrives in Phase 5)
feature/settings    Settings and sub-pages
```

Dependency rule: `feature:*` → `core:*`; `core:data` → `core:database`, `core:datastore`,
`core:media`, `core:model`; no feature depends on another feature; `app` wires navigation.

Architecture inside features: MVVM with unidirectional data flow — `ViewModel` exposes one
`StateFlow<UiState>`, screens send intents as function calls, one-off effects via a channel.
DI with Hilt. Coroutines + Flow everywhere; no blocking work on the main thread.

### 8.2 Data model (`core/model`)

* `ProjectDocument` (serialised to JSON with kotlinx.serialization): `schemaVersion`, `id`,
  `name`, `type` (VIDEO / PHOTO), `canvas` (aspect ratio, resolution preset, frame rate,
  background), `assets: List<MediaAsset>`, `timeline: Timeline`, `editorState`
  (playhead µs, selected clip id), timestamps.
* `MediaAsset`: id, content URI, kind (VIDEO / IMAGE / AUDIO), display name, MIME type,
  duration µs, width, height, rotation, frame rate, has-audio, size, date taken, import time.
  Never a copy of the file — only a reference plus metadata.
* `Timeline` → `Track` (MAIN, OVERLAY, AUDIO, TEXT) → `Clip` (asset id, timeline start µs,
  source in/out µs, speed, volume). Phase 1 uses one MAIN track built sequentially; images
  get the default photo duration (3 s, configurable). All times are `Long` microseconds.
* Unknown future fields must not break old documents: lenient JSON, defaults everywhere,
  explicit `schemaVersion` with a migration hook.

### 8.3 Persistence, autosave, resume and recovery (`core/data`)

* Room table `projects`: id, name, type, created/updated/last-opened time, duration,
  aspect ratio, clip count, thumbnail path, exported time (null = draft), deleted time
  (null = active). Drives Home, Projects and search.
* Document files under `filesDir/projects/<id>/`: `project.json` written with
  `AtomicFile` (temp file + fsync + rename, previous version kept as backup);
  `history/` keeps up to 20 snapshots (at most one per minute plus one per structural
  operation) for recovery; `thumb.jpg` project thumbnail.
* `ProjectSession` per open project holds the live document; every edit replaces the
  document in memory and schedules a save (debounced 300 ms; editor-state-only changes
  debounced 1 s and never snapshotted). The session flushes immediately when the editor
  goes to the background (`ON_STOP`) and when it closes. A "Saving… / Saved" hint is shown.
* Loading falls back in order: `project.json` → AtomicFile backup → newest history snapshot;
  a recovered project is reported to the user.
* Session tracker (DataStore): opening the editor records the project id; leaving the
  editor normally clears it. If a launch finds it still set, the previous session ended
  unexpectedly and Home shows a single "Resume" prompt that reopens the editor at the saved
  playhead and selection. Home always lists the last edited project first.
* Delete moves a project to *Recently deleted* (undo snackbar; restore any time within 30
  days; purge on app start). Duplicate copies document and thumbnail under a new id.
* `.ffproj` export = JSON (manifest + document), written through the Storage Access
  Framework; import creates a new project; media that cannot be opened is shown offline.
* Offline media: an asset whose URI can no longer be opened is marked offline in the
  workspace and can be relinked by picking a replacement of the same kind.
* Android Auto Backup includes project documents, the database and settings; caches are
  excluded.

### 8.4 Gallery (`feature/gallery`, `core/media`)

* Entry modes: new video project (videos + photos, up to 100), new photo project (one
  photo), add to project (videos + photos), relink (one item of a given kind).
* Tabs **Video · Photo · Album** (photo-only modes hide the Video tab). Album list starts
  with "All media", then device albums with cover, name and count; opening an album shows
  its items.
* Grid of square thumbnails (3 columns, 4+ on wide screens). Videos show duration
  (`m:ss`). Tap toggles selection; selected items show their order number (1, 2, 3 …) and
  numbering is kept across tabs and albums. Long-press opens a full-screen preview (video
  plays) with a select toggle.
* Selection tray (only when something is selected): ordered strip of the picked items,
  each removable, total count and total duration, primary action.
* Permissions: Android 13+ `READ_MEDIA_IMAGES` + `READ_MEDIA_VIDEO`; Android 14+ also
  `READ_MEDIA_VISUAL_USER_SELECTED` (partial access, shown with a "Manage" banner);
  Android 12 and lower `READ_EXTERNAL_STORAGE`. Denied → explanation, *Allow access*,
  *Open settings* when permanently denied, and *Use system picker* (Photo Picker fallback,
  persisted URI permission).
* MediaStore is queried off the main thread and re-queried on content changes. Thumbnails
  come through Coil with a custom fetcher that uses `ContentResolver.loadThumbnail`
  (API 29+) or the legacy MediaStore thumbnails, then memory/disk cache.
* Import probes each item (MediaStore columns, then `MediaExtractor` /
  `MediaMetadataRetriever` / `ExifInterface` for rotation, frame rate, audio), shows real
  progress, creates the project and opens the workspace.

### 8.5 Screens and look

Visual language (owner addition 4): near-black canvas, three neutral surface steps, hairline
dividers instead of card boxes, one restrained accent used only for state (selection numbers,
playhead, active tab, progress). Primary buttons are light-on-dark monochrome. One typeface
family with tabular figures for timecodes. Thin-line icons. Generous spacing, 4 dp grid,
small radii. Motion is short and functional. Light theme exists but dark is the default.

* **Bottom navigation:** five icon + label items, no colour fills; active item in full
  contrast with a small accent marker.
* **Home:** wordmark; two primary actions (New video, New photo); a Resume row when relevant;
  one row of tools (Import, Auto Edit, AI video, AI photo, Templates, quick tools) as plain
  icon + label buttons; Recent projects as rows (thumbnail, name, edited time, duration);
  a Drafts link with count. Tools not built yet are shown dimmed with a "Soon" tag and tell
  the user which phase brings them when tapped (no silent dead taps).
* **Projects:** search, sort (last edited, name, created, duration), filter chips (All,
  Video, Photo, Drafts), two-column grid of thumbnails with name and date underneath (no card
  boxes); per-project menu (Open, Rename, Duplicate, Export project file, Delete); overflow
  menu (Import project file, Recently deleted).
* **Workspace (Phase 1):** top bar with back, editable name, save hint, menu; preview in the
  project aspect ratio with play/pause, timecode and scrubber; clip strip with thumbnails,
  durations and offline badges; add media; remove clip (undo snackbar); relink. The menu
  also offers *Version history*: the saved snapshots with their times; restoring one first
  snapshots the current state, so a restore can itself be undone. A photo project's
  workspace shows the photo (pinch to zoom) and its details; editing tools arrive in Phase 3.
  *(Builder's calls: version history UI, photo workspace content.)*
* **AI Studio:** legend and filter (All · Available · In development · Requires API) with
  counts; features grouped (Video, Photo, Audio & speech, Generative). Each row: icon, name,
  one-line description, status badge, plus a requirement tag (On-device / Cloud API).
  Status rule: not built yet → *In development* (with target phase); built but its provider
  is not configured → *Requires API*; built and usable → *Available*. In Phase 1 nothing is
  built, so all rows are honestly *In development*.
* **Templates:** category chips (Trending, Cinematic, Gaming, Travel, Social Media, Business,
  Photography, Birthday, Slideshow, Intro & Outro) and a clear statement that the template
  library arrives with Auto Edit in Phase 5.
* **Settings:** Appearance (theme), Language, New projects (resolution, frame rate, aspect
  ratio, photo clip duration), Storage (real sizes; clear thumbnail cache, clear temporary
  files), Privacy (what is stored, all on-device, no analytics), Help & support (GitHub
  issues), About (version, build, licences).

### 8.6 CI and test builds (owner addition 6)

* Workflow on every push and pull request: unit tests, then `assemblePreview`.
* `preview` build type = release settings (R8, resource shrinking, not debuggable) with
  `applicationIdSuffix ".preview"` and app name "FRAMEFLOW Preview", so test builds install
  side by side with a future Play build and stay fast on the phone.
* Signed with a dedicated preview keystore kept in the repository (public test key, never
  used for Play), so each new APK installs over the previous one; `versionCode` = CI run
  number.
* On push (not pull requests) the APK is attached to a GitHub pre-release named after the
  version and build number — a direct `.apk` download, no zip. Only the newest build is kept,
  under the fixed tag `preview-latest`, and each successful build removes the older workflow
  runs (owner's request after Phase 1: keep only one).

### 8.7 Testing

* JVM: timeline building, time formatting, document serialisation and migration, atomic
  save and recovery fallbacks, autosave debouncing, gallery selection ordering, AI status
  rule, storage size computation.
* Robolectric: Room DAOs, settings store, navigation smoke test across the five tabs.
* Device: the owner installs the preview APK (media access, thumbnails, import, playback,
  force-close resume).

## 9. Left to the builder

Exact library versions and dependency wiring; icon source (thin-weight Material Symbols as
vector drawables); bundled typeface; exact colour values within the visual language above;
string wording and translations; small layout details; test structure.
