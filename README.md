# FRAMEFLOW Studio

An Android video and photo editor, built in phases. This repository holds **Phase 1**: the
foundation every later phase builds on — projects you can create, keep and resume, a custom
gallery, and an honest view of what is still to come.

## Install the preview APK

Every push builds the app and publishes the APK, as a plain `.apk` file, on the
[Releases page](https://github.com/sam23-zy/Aplikasi-Editor/releases):

- **[preview-latest](https://github.com/sam23-zy/Aplikasi-Editor/releases/tag/preview-latest)**
  always holds the newest build and is listed first.
- Every build is also kept as `preview-build-<n>` (the newest 30). GitHub lists these by tag name,
  so build 10 appears below build 9: go by the build number in the title.

1. On an Android phone (Android 8.0 or newer), open
   [preview-latest](https://github.com/sam23-zy/Aplikasi-Editor/releases/tag/preview-latest) and
   download its `.apk` (for example `FRAMEFLOW-Studio-0.1.0-build12.apk`).
2. Open the file. If Android asks, allow your browser or file manager to install unknown apps.
3. Open **FRAMEFLOW Preview**.

Each preview build installs over the previous one. Preview builds use the package
`com.frameflow.studio.preview`, so they sit beside a future Play Store version, and are signed
with a public test key kept in this repository: they are for testing, not for distribution.

### Cara memasang (Bahasa Melayu)

Di telefon Android (8.0 ke atas), buka keluaran
[preview-latest](https://github.com/sam23-zy/Aplikasi-Editor/releases/tag/preview-latest), yang
sentiasa memegang build terbaru, dan muat turun fail `.apk`nya. Buka fail itu, benarkan pemasangan
apl tidak dikenali jika diminta, kemudian buka **FRAMEFLOW Preview**. Setiap build baharu dipasang
menggantikan build sebelumnya. Build lama disimpan sebagai `preview-build-<n>`; GitHub
menyusunnya mengikut nama tag, jadi rujuk nombor build pada tajuknya.

## What Phase 1 contains

- **Home** — new video or photo project, import media, and continue recent projects and drafts.
  Tools that later phases bring (quick tools, Auto Edit, AI tools, templates) are shown dimmed and
  say which phase brings them.
- **Gallery** — Video · Photo · Album tabs with thumbnails and durations, ordered multi-select of
  up to 100 items, Android 14 partial photo access, and the system Photo Picker as a fallback.
- **Projects from your media** — each item is probed for duration, resolution, rotation, frame
  rate and audio, and the project gets a thumbnail. Your original files are never changed, moved or
  copied: projects store links and metadata only.
- **Project workspace** — real playback of the project's clips, add media, remove a clip, relink
  media that went missing, rename. The timeline editor arrives in Phase 2.
- **Projects** — search, sort, filter (all, video, photo, drafts), rename, duplicate, delete to
  Recently deleted (restorable for 30 days), and export or import a `.ffproj` project file.
- **Autosave and resume** — every change is saved automatically, including where you were in a
  project. After a force-close or crash, the next launch offers to resume.
- **AI Studio and Templates** — every planned feature is listed and marked *Available*, *In
  development* or *Requires API*. Nothing pretends to work.
- **Settings** — theme, app language (English, Bahasa Melayu, Bahasa Indonesia), defaults for new
  projects (only the resolutions and frame rates the device can encode are offered), storage usage
  and cleanup, privacy, help, and about with the open-source licences.

Not in Phase 1: timeline editing (Phase 2); exporting videos and photos, and the photo editor
(Phase 3); audio, text, subtitles and transitions (Phase 4); Auto Edit and template content
(Phase 5); AI processing (Phase 6).

## Build it yourself

You need JDK 21 (what CI uses) and the Android SDK with `platforms;android-37.2` and
`build-tools;37.0.0`. Point `ANDROID_HOME`, or `sdk.dir` in `local.properties`, at the SDK.

```bash
./gradlew :core:model:test :core:common:test testDebugUnitTest   # unit tests, as CI runs them
./gradlew :app:assemblePreview    # optimised preview APK in app/build/outputs/apk/preview/
./gradlew :app:assembleDebug      # debug APK
./gradlew lintDebug               # Android lint
```

`-Pframeflow.versionCode=<n>` and `-Pframeflow.commit=<sha>` stamp a build; CI passes its run
number and commit, which Settings › About shows.

## Project layout

| Module | Holds |
| --- | --- |
| `app` | The application: navigation, dependency injection, startup |
| `core:model` | The project document and its rules (pure Kotlin) |
| `core:common` | Shared utilities (pure Kotlin) |
| `core:designsystem` | Theme, type, icons and components |
| `core:ui` | Shared media and project thumbnails |
| `core:database` | The Room index of projects |
| `core:datastore` | Saved settings |
| `core:data` | Project storage, autosave, recovery and storage usage |
| `core:media` | MediaStore, media probing, thumbnails, preview playback, encoder capabilities |
| `core:testing` | Fakes and rules for tests |
| `feature:*` | Screens: `home`, `gallery`, `projects`, `editor` (project workspace), `aistudio`, `templates`, `settings` |

The Phase 1 design is in
[`docs/superpowers/specs/2026-12-21-frameflow-phase1-design.md`](docs/superpowers/specs/2026-12-21-frameflow-phase1-design.md)
and its implementation plan in
[`docs/superpowers/plans/2026-12-21-frameflow-phase1.md`](docs/superpowers/plans/2026-12-21-frameflow-phase1.md).
