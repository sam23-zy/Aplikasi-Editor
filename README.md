# FRAMEFLOW Studio

An Android video and photo editor, built in phases. This repository holds **Phases 1 to 3**: the
foundation every later phase builds on — projects you can create, keep and resume, a custom
gallery, and an honest view of what is still to come — the core video editor: a zoomable timeline
under a large preview, with trim, split, speed, volume, crop, rotate, flip, undo and redo — and the
photo editor, colour for photos and clips, and export: videos and photos saved to the gallery,
shared, and compressed.

## Install the preview APK

Every push builds the app and publishes the APK, as a plain `.apk` file, in a single release:
**[preview-latest](https://github.com/sam23-zy/Aplikasi-Editor/releases/tag/preview-latest)**,
which always holds the newest build at a link that never changes. Each push replaces it, older
builds are not kept, and each successful build removes the older runs from the Actions list.

1. On an Android phone (Android 8.0 or newer), open
   [preview-latest](https://github.com/sam23-zy/Aplikasi-Editor/releases/tag/preview-latest) and
   download its `.apk` (for example `FRAMEFLOW-Studio-0.3.0-build30.apk`).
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
menggantikan build sebelumnya. Hanya satu keluaran disimpan: setiap push menggantikan APK di
`preview-latest`, dan setiap build yang berjaya memadam run lama daripada senarai Actions.

## What Phase 3 contains

- **Photo editor** — a photo project opens on the photo, drawn by the GPU at screen resolution:
  pinch or double-tap to zoom up to 5×, and hold **Compare** to see it without colour and layers.
  Crop (free or a shape, rotate, flip), Adjust, Filters, Layers and Info, with undo and redo for
  every edit.
- **Adjust** — exposure, brightness, contrast, highlights, shadows, whites, blacks, saturation,
  temperature, tint, sharpness and vignette, each from −100 to +100 (sharpness 0–100) with a live
  preview; **HSL** for eight colours (hue, saturation, luminance) and **Curves** for RGB, red, green
  and blue.
- **Filters** — twelve looks made for FRAMEFLOW, each shown on your own picture, with an intensity
  slider. Import your own `.cube` LUTs, save the whole colour as a preset, and rename or delete
  them; a project whose LUT is not on this phone opens without it and says so.
- **Layers** — put up to 20 photos over a photo: drag, pinch and twist them, set their opacity, and
  bring them forward or send them back. TalkBack can move, size and turn them too.
- **Colour on clips** — a selected clip in a video project gets the same Adjust and Filters, and
  the preview shows them.
- **Export** — the editor's Export button opens choices that are only what this phone can make.
  Videos: resolution (480p to 2160p), frame rate (never above the footage's), H.264 or H.265,
  quality with each bitrate, and AAC sound when there is some, with the estimated size. Photos:
  JPEG, PNG or WebP, quality, and the original size or smaller ones, never enlarged. Exports show
  their real progress, keep going in the background with a notification and Cancel, are saved in
  Movies/FRAMEFLOW or Pictures/FRAMEFLOW, and can be shared or opened. A failure says why, leaves no
  partial file, and offers Try again.
- **Compress** — Home's Compress picks one video and makes a smaller copy, "<name>
  compressed.mp4": never above the video's own resolution or bitrate, with every frame kept, and
  the video itself left as it was.
- **Settings** — the export defaults: video codec and quality, photo format and quality.
- **Checked on real media** — on the emulator in CI, the GPU's colour is held within 3/255 of the
  reference maths for every step, and photos and videos are exported and read back: size, format,
  codec, frame rate, bitrate and pixels.

Not yet: audio, text, subtitles and transitions (Phase 4); Auto Edit and template content (Phase 5);
AI processing (Phase 6).

## What Phase 2 contains

- **Timeline** — the project's clips as filmstrips under a large preview, with a time ruler. The
  playhead stays in the middle: drag to scrub, fling, and pinch to zoom from the whole project down
  to single frames. Tap a clip to select it, drag its edges to trim (they snap to the playhead), and
  long-press a clip to lift it and drop it somewhere else.
- **Playback** — tap the picture to play or pause, step one frame back or forward, tap the time to
  go to an exact time (`mm:ss:ff`, `m:ss` or seconds such as `12.5`), and watch full screen.
- **Clip tools** — Split at the playhead, Speed (0.25×–4×, pitch kept), Volume (0–200%, mute),
  Crop (free or 9:16, 16:9, 1:1, 4:5, with Rotate 90° and Flip), Duplicate and Delete; Duration for
  photos (0.5–30 s). Ratio sets the project's shape (9:16, 16:9, 1:1, 4:5, 21:9, or the first
  clip's own). A tool is only offered where it applies: no Speed on a photo, no Volume on a clip
  without sound.
- **Undo and redo** — up to 100 steps while the project is open. Every edit is still saved as you
  go, and your original files are never changed.
- **Home quick tools** — Trim and Speed pick one video and open it in the editor, ready for that
  tool.
- **Checked on real media** — every push also runs the editing engine on an Android emulator in
  CI: trimmed, split, sped-up, cropped, flipped, rotated and muted videos are made, exported and
  measured, and the preview player is played.

The editor shows what it will export: preview and export share one composition.

## What Phase 1 contains

- **Home** — new video or photo project, import media, and continue recent projects and drafts.
  Tools that later phases bring (Compress, Auto Edit, AI tools) are shown dimmed and say which
  phase brings them.
- **Gallery** — Video · Photo · Album tabs with thumbnails and durations, ordered multi-select of
  up to 100 items, Android 14 partial photo access, and the system Photo Picker as a fallback.
- **Projects from your media** — each item is probed for duration, resolution, rotation, frame
  rate and audio, and the project gets a thumbnail. Your original files are never changed, moved or
  copied: projects store links and metadata only.
- **Project workspace** — real playback of the project's clips, add media, remove a clip, relink
  media that went missing, rename. Phase 2 turned it into the editor above.
- **Projects** — search, sort, filter (all, video, photo, drafts), rename, duplicate, delete to
  Recently deleted (restorable for 30 days), and export or import a `.ffproj` project file.
- **Autosave and resume** — every change is saved automatically, including where you were in a
  project. After a force-close or crash, the next launch offers to resume.
- **AI Studio and Templates** — every planned feature is listed and marked *Available*, *In
  development* or *Requires API*. Nothing pretends to work.
- **Settings** — theme, app language (English, Bahasa Melayu, Bahasa Indonesia), defaults for new
  projects (only the resolutions and frame rates the device can encode are offered), storage usage
  and cleanup, privacy, help, and about with the open-source licences.

## Build it yourself

You need JDK 21 (what CI uses) and the Android SDK with `platforms;android-37.2` and
`build-tools;37.0.0`. Point `ANDROID_HOME`, or `sdk.dir` in `local.properties`, at the SDK.

```bash
./gradlew :core:model:test :core:common:test testDebugUnitTest   # unit tests, as CI runs them
./gradlew :app:assemblePreview    # optimised preview APK in app/build/outputs/apk/preview/
./gradlew :core:media:connectedDebugAndroidTest   # real media tests; needs a device or emulator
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
| `core:media` | MediaStore, media probing, thumbnails and filmstrip frames, the editing composition, colour (GPU shader, LUTs, looks), the photo renderer, video and photo export, saving to the gallery, encoder capabilities |
| `core:testing` | Fakes and rules for tests |
| `feature:*` | Screens: `home`, `gallery`, `projects`, `editor` (timeline, photo editor, tools, crop, colour, layers), `export` (export choices, progress, Compress, the background export), `aistudio`, `templates`, `settings` |

Each phase has a design, an implementation plan and a record of the decisions taken while building
it, in [`docs/superpowers/specs`](docs/superpowers/specs) and
[`docs/superpowers/plans`](docs/superpowers/plans): Phase 1 in the `2026-12-21-frameflow-phase1*`
files, Phase 2 in the `2026-12-22-frameflow-phase2*` files, Phase 3 in the `2026-12-22-frameflow-phase3*` files. The owner's product brief is
[`2026-12-21-frameflow-product-brief.md`](docs/superpowers/specs/2026-12-21-frameflow-product-brief.md).
