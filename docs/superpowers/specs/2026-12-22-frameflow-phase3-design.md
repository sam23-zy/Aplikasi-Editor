# FRAMEFLOW Studio — Phase 3 design: photo editing, colour and export

Status: design for Phase 3 of the [product brief](2026-12-21-frameflow-product-brief.md) ("Implement
photo editing, filters, image adjustments, layers, and export"). The owner asked for every phase to be
built without stopping for review, so the calls below are mine (section 11) and the owner may
overturn any of them. Builds on the [Phase 1](2026-12-21-frameflow-phase1-design.md) and
[Phase 2](2026-12-22-frameflow-phase2-design.md) designs and their decision records.

## 1. Intent

After Phase 2, videos can be edited but a photo project only shows the photo, and nothing can leave
the app. Phase 3 makes the photo side a real editor — crop, colour adjustments, filters, image
layers, before/after — gives video clips the same colour tools, and adds the Export Center: video and
photo export with honest settings, saved to the device gallery and shareable. Home's Compress tool,
promised for Phase 3, works.

Success: a person opens a photo, crops and straightens it, lifts the shadows, warms it, picks a
filter at 70%, adds a logo as a layer at half opacity, holds the picture to compare with the
original, exports a full-resolution JPEG to the gallery and shares it — and the file looks exactly
like the preview. They grade a video clip the same way and export the project as a 1080p H.265 MP4
while using another app, a notification showing the progress.

### Goals
- Every tool shown works on real media, with a reset; edits are non-destructive, autosaved and undoable.
- One colour engine: what the preview shows is what export renders, for photos and for videos.
- Export offers only what the device can make, estimates the size, shows real progress, can be
  cancelled, continues in the background, saves into the gallery and shares.
- Real processing verified on the CI emulator: GPU output compared with the reference maths, and
  exported files checked for size, codec, bitrate and pixels.

### Non-goals (later phases)
- Text, stickers, frames and borders; video overlay layers and picture-in-picture; perspective
  correction, blur and noise reduction (Phase 4, with text and the advanced tools).
- Collage (Phase 5, with templates and layouts).
- Healing, object and background removal, background blur (Phase 6, AI).
- MOV export: Android has no MOV muxer, so it is not supported and never offered.
- HDR output: HDR clips are tone-mapped to SDR in preview and export (revisit in Phase 7).

### Anti-goals
- A slider whose preview differs from the exported file.
- An export option the device cannot make; a progress bar not driven by the real export; "Saved"
  for a file that is not in the gallery.
- Touching an original: exports are always new files; projects keep links only.
- An export that fails silently: every failure says why, and partial files are removed.

## 2. Approaches considered

**Colour and photo rendering.**
1. *One GLSL colour shader, two hosts* (chosen). A small OpenGL ES renderer for photos (on-screen
   preview, offscreen export at full resolution, filter thumbnails) and a Media3 `GlEffect` wrapping
   the same shader for video clips. Preview and export share the code; photo sliders update live
   because only shader uniforms change. Both hosts use Media3's GL utilities (`GlProgram`, `GlUtil`).
2. *Media3's frame processor for photos too.* One host, but its still-image path re-registers a
   stream per change, live sliders and layers are awkward, and the API is unstable.
3. *CPU bitmaps for photos* (`ColorMatrix` plus per-pixel Kotlin). Slow at 12–50 MP and a second
   implementation whose look drifts from the video one.

**Filters.**
1. *Every filter is a 3D LUT* (chosen). Built-in looks are written as colour functions in Kotlin and
   baked into 33³ LUTs; imported `.cube` files become the same kind of object. One sampling path,
   and the looks are testable on the JVM.
2. *Filters as stored slider settings.* Cheap, but cannot express film-like looks and cannot take
   `.cube` files.
3. *Bundled LUT files made elsewhere.* Licensing and originality problems.

**Export.**
1. *Media3 Transformer in a foreground service* (chosen): renders into app storage, then copies the
   finished file into the gallery (MediaStore), so the gallery only ever sees complete files; keeps
   going when the person leaves the app; one export at a time.
2. *WorkManager.* Another dependency; Transformer needs a looper thread anyway; nothing gained for
   one export at a time.
3. *Export only while the screen is open.* Fails "background export where supported".

**Colour on video while dragging.**
1. *Commit on release* (chosen for Phase 3): the composition rebuilds after the slider is released,
   as Phase 2's sliders do; the panel shows the value while dragging.
2. *Live uniforms with a forced redraw*: smoother, but ties the panel to the player's internals.
   Revisit after Phase 3.

## 3. Data model (core/model)

- `ColorGrade(adjustments, hsl, curves, filter)`, identity by default, with `isIdentity` and `isValid`.
- `Adjustments`: exposure, brightness, contrast, highlights, shadows, whites, blacks, saturation,
  temperature, tint, vignette (each −1..1) and sharpness (0..1); 0 changes nothing.
- `hsl: Map<HslBand, HslShift>` — eight bands (red, orange, yellow, green, aqua, blue, purple,
  magenta), each with hue, saturation and luminance shifts in −1..1; absent bands are unchanged.
- `ToneCurves(master, red, green, blue)`: control points sorted by x in 0..1, the first at x = 0 and
  the last at x = 1, at most 16; the default is the straight line.
- `FilterChoice(id, intensity 0..1)`: `builtin:<name>` or `lut:<id>` for an imported LUT.
- `Clip.grade: ColorGrade` for clips of video projects (videos and photos on the timeline).
- `ProjectDocument.photo: PhotoEdit` for photo projects: `transform` (Phase 2's `ClipTransform`:
  crop, quarter turns, flips), `grade`, and `layers: List<ImageLayer>`. The base photo stays the
  first image asset; layer images are added to the project's assets.
- `ImageLayer(id, assetId, centerX, centerY, width, rotationDegrees, opacity)`: position and width as
  fractions of the output frame, so a layer keeps its place when the crop changes.
- Edits are pure functions returning a new document, or the same document when nothing changes
  (Phase 2's rule): set a clip's grade; set the photo's transform or grade; add layers; change,
  reorder and remove a layer (its asset goes when no layer uses it).
- Undo and redo cover the new content (the photo edit joins timeline, assets and canvas).
- `.ffproj` import validates every new field; the format stays at schema 1 (new fields default).
- Outside projects: imported LUTs (copied into app storage, with a name) and saved colour presets
  (`ColorPreset(id, name, grade)`) belong to the app. A project whose LUT is missing renders without
  it, and the Filters panel says so.
- `AppSettings` gains export defaults: video codec, video quality, photo format and photo quality.

## 4. Colour engine (core/media)

Per pixel, on gamma-encoded RGB in 0..1, in this order:

1. sharpen — an unsharp mask on luma from the 3×3 neighbourhood;
2. exposure — gain of 2^(2·exposure);
3. white balance — temperature and tint as channel gains that keep luma;
4. contrast — an S-curve around mid-grey;
5. highlights and shadows — smooth luma-weighted lifts and cuts;
6. whites and blacks — moving the white and black points;
7. brightness — a midtone lift that keeps black and white;
8. HSL — per band, with smooth weights between neighbouring hues;
9. saturation — keeping luma;
10. curves — master, then red, green and blue, from 256-entry tables (monotone cubic through the
    control points);
11. filter — the 3D LUT, sampled trilinearly, mixed by intensity;
12. vignette — radial, following the frame's shape;
13. clamp to 0..1.

- `ColorMath` (Kotlin) is the reference implementation of every step; JVM tests pin identity,
  direction, range and monotonicity; the emulator tests compare the GPU output with it (±3/255).
- LUTs are 33³, uploaded as a 2D atlas (33·33 × 33) so OpenGL ES 2.0 is enough. The `.cube` parser
  takes `LUT_3D_SIZE` 2–64, `DOMAIN_MIN`/`DOMAIN_MAX`, titles and comments; it refuses 1D LUTs,
  malformed numbers, wrong counts and files over 16 MB.
- Twelve built-in looks, designed for FRAMEFLOW, each a Kotlin colour function, baked once and cached.
- HDR clips are tone-mapped to SDR before effects (`HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL`) in
  preview and export, so the colour tools work the same on every clip.

## 5. Photo editor (feature/editor, photo projects)

```
┌─────────────────────────────────────────┐
│ ←  Beach day       ◐  ↶  ↷  ⇪  ⋮        │
├─────────────────────────────────────────┤
│                                         │
│          PHOTO (pinch to zoom)          │  hold: before
│                                         │
├─────────────────────────────────────────┤
│   Crop   Adjust   Filters   Layers  Info│
└─────────────────────────────────────────┘
```

- **Top bar (as built):** Back, the name, Compare (◐), Undo, Redo, Export (⇪, an accent-tinted icon,
  shown when there is something to export) and More.
- **Preview:** drawn by the GPU at screen resolution; pinch or double-tap zoom up to 5× (a double
  tap zooms to 2.5× about the tap; see section 11 for how sharp it stays).
- **Before/after:** holding Compare in the top bar shows the photo with the same framing but without
  colour and layers. (As built: a hold on the picture would fight pinch-zoom and the layer gestures,
  and a button can be found and used with TalkBack.)
- **Crop:** Phase 2's crop editor on the photo (free and shapes, rotate, flips, reset).
- **Adjust:** the twelve adjustments as a scrolling row of labelled icons; the chosen one gets a
  −100..+100 slider with a live preview; double-tapping the slider or Reset returns it to 0; Reset
  all (it keeps the look, which belongs to Filters). HSL and Curves are in the same row and open their own panels: eight colour swatches with hue,
  saturation and luminance sliders; a curve editor with RGB, red, green and blue (tap adds a point,
  drag moves it, dragging it off the curve or double-tapping removes it).
- **Filters:** the photo shown with each look (see section 11), None first; tapping applies it at
  100% and shows an intensity slider. Import LUT reads a `.cube` file through the system file picker.
  Save preset keeps the whole current colour under a name; saved presets come first. Long-pressing
  an imported look or a preset offers Rename and Delete.
- **Layers:** Add image opens the gallery for photos (up to 10 at once, 20 layers in all); a new
  layer is centred at 40% of the width. The selected layer has a frame: drag to move, pinch to scale, twist to rotate.
  The panel lists layers (top first) with opacity, Bring forward, Send backward and Delete.
- **Info:** Phase 1's details (file, size, date taken).
- Undo and redo appear in photo projects and cover every edit; a slider drag is one step.
- The project's thumbnail (Home, Projects) shows the edited photo, rendered when the editor closes.

## 6. Video editor additions

- A selected clip (video or photo) gains **Adjust** and **Filters**, the same panels as the photo
  editor; they commit on release and the preview rebuilds. Filter thumbnails use the clip's frame at
  the playhead.
- An **Export** button in the top bar: an accent-tinted icon before More, shown when a clip (or
  the photo) is there to export.

## 7. Export Center (feature/export; engines in core/media)

**Video export sheet**
- Resolution: 480p, 720p, 1080p, 1440p, 2160p in the project's shape — only those an encoder can
  make at the chosen frame rate. Starts at the project's resolution.
- Frame rate: 24, 25, 30, 50, 60 — only those supported at the chosen resolution. The rate is a
  maximum: faster footage is reduced to it, slower footage keeps its own frames (none are invented);
  the sheet says so.
- Codec: H.264, and H.265 when an HEVC encoder supports the size and rate. Container: MP4.
- Quality: Smaller file, Recommended, Higher quality — bitrates from a table by resolution, frame
  rate and codec, shown in Mbps, as three rows each with its bitrate.
- Audio: AAC at 128, 192, 256 or 320 kb/s within the encoder's range, starting at 192; hidden when
  nothing has sound.
- Every value shown makes a valid export with the rest of the choice, so a pick never needs undoing.
  The sheet starts at the project's resolution and rate (a lower rate before a lower resolution),
  in the codec and quality from Settings.
- Estimated size: (video + audio bitrate) × the length of the clips that can be read (offline clips
  are left out of the file). Free space is checked before starting (the render and the gallery copy
  need about twice the size).

**Photo export sheet**
- Format: JPEG, PNG, WebP; quality 50–100 for JPEG and WebP (default 92).
- Size: Original (the crop at full resolution) and long sides of 4096, 2048 and 1080 px when smaller.
  Never enlarged; the largest size is limited by the GPU's texture size and the memory available.

**Running an export**
- Progress screen with the real percentage and Cancel (a photo shows a moving bar: its render
  reports no percentage). The export continues in a foreground service when the person leaves; its
  notification shows progress and Cancel. One export at a time: Export while one is running opens
  it. A result shows on its own project's screen, and leaving the screen dismisses it.
- Done: "Saved to Movies/FRAMEFLOW" (videos) or "Pictures/FRAMEFLOW" (photos), with Share and Open.
- Failure: a reason (no space, media missing, the encoder failed) and Try again; partial files are
  deleted.
- Names: "<project name> <date> <time>.mp4" (or .jpg, .png, .webp).
- Permissions: Android 8–9 ask for storage write access before saving (refused: nothing starts, and
  the screen says why); Android 13 and higher ask for notifications at each Export while they are not
  allowed (Android itself stops asking after two refusals) — exports run either way.

## 8. Compress (Home)

Home → Compress → gallery (one video) → Compress screen: the video's resolution, size, length and
bitrate; choices of resolution (not above the video's own), quality and codec; the estimated new
size; Compress runs the same export. No project is created; the result is saved as
"<name> compressed.mp4" and the original stays as it was.

As built:
- The gallery hands the video back without importing it; the Compress screen reads it. Back goes
  where the gallery was opened from (Home).
- The frame rate is not a choice: the copy uses the lowest export rate at or above the video's own
  (29.97 → 30, 15 → 24; faster than 60 → 60), so every frame is kept.
- The video bitrate is capped at the video's average bitrate less the new sound, so the copy is
  not made larger than the video (an encoder can still overshoot its target a little); the
  estimate reads "About 45 MB (now 120 MB)". Sound is AAC at 128 kb/s.
- It starts at the largest size made no larger than the video, in the codec and quality from
  Settings (H.264 when it makes a larger size).
- A video that cannot be read, one already below 480p, or one no encoder makes says so, with Back.

## 9. Settings

An Export section with the defaults the sheets start from: video codec, video quality, photo format
and photo quality (only codecs the device has are offered; a saved H.265 reads as H.264 on a device
without it, and photo quality is hidden while the format is PNG).

## 10. Testing

- **JVM:** model edits and validation; `ColorMath` steps; curve tables; LUT baking, atlas layout and
  `.cube` parsing; built-in looks; scene geometry (crop, turns, flips, layers, zoom); export option
  rules (supported sizes and rates, bitrates, estimated size, photo sizes, names).
- **Robolectric:** view models and Compose UI for the photo editor (with a fake renderer), colour
  panels, layers gestures, export sheets, progress, done and failure, Compress, Settings, navigation.
- **Emulator (CI `media-tests`):** GPU output against `ColorMath` for every step, LUT sampling,
  curves; photo renderer crop, turns, flips and layer opacity; photo export in each format and size;
  video export with a grade (pixels), resolution, codec, bitrate and frame rate read back from the
  file; cancel leaves no file; saving into MediaStore.

## 11. Builder notes (settled after reading this design as the person who will build it)

These answer what a builder would otherwise have to ask. Each one is my decision.

- **Photo preview.** A `TextureView` draws the picture on its own GL thread, and Compose draws the
  crop and layer frames on top. The preview texture is the photo decoded once. Its long side is at
  most min(4096, the GPU's largest texture), and it is mipmapped when OpenGL ES 3 is available.
  Zooming samples that texture, so it stays sharp up to about 12 MP photos. Larger photos soften a
  little at extreme zoom, and no region is decoded again. This replaces "renders the zoomed region"
  in section 5.
- **Filter thumbnails** use the reference colour maths (`ColorMath`) on a copy of the picture no
  larger than 96 px, rather than the GPU. Sharpening is left out at that size. This replaces
  "rendered on the GPU" in section 5.
- **Where the grade goes on a clip.** It comes after the clip's crop, turns and flips, and before
  the fit into the canvas, so the vignette follows the clip's own frame. A clip whose grade is the
  identity gets no effect, as in Phase 2.
- **Sharpening** steps by one output pixel. Preview and export at the same scale match. A preview
  shown smaller than the export sharpens a little less visibly.
- **HDR.** The composition is set to `HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL` for both preview
  and export. Media3's default SDR working space is gamma-encoded BT.709 (checked in 1.11.1), so the
  shader sees video pixels encoded the way photo pixels are.
- **Video export geometry.** The composition is fitted to the chosen resolution in the project's
  shape; preview stays at 720p or less. Photos on the timeline get the chosen frame rate. Video
  above the chosen rate is thinned by the app's frame cap: at most one frame in each 1/rate of a
  second, counted from the clip's first frame. (Media3's frame-drop effect, the first choice, keeps
  every frame unless the rate is below two thirds of the footage's, so 30 to 24 kept 30.)
- **Adding layers** goes through the gallery: photos only, up to 10, imported as Add media imports
  (probed, linked, never copied). The import adds one layer per photo, and the editor records the
  change as one undo step.
- **Compress** uses the gallery in a mode that picks one video and returns it, probed, to the
  Compress screen. Nothing is written into any project.
- **Project covers.** A photo project's cover is re-rendered at 512 px, with its edits, when the
  editor closes. A video project's cover stays its first frame, without colour.
- **Undo** restores the photo edit together with the timeline, media and canvas.
- **Looks library.** The library lives under `filesDir/looks/`: a `library.json` index plus a copy
  of each imported `.cube` file. It is written atomically (temporary file, then rename), with at
  most 50 LUTs and 100 presets.
- **Exported photos** carry no EXIF data (no camera, date taken or location).
- **Bitrates** in Mbit/s for H.264 at 30 fps and the Recommended quality: 480p 2.5, 720p 5,
  1080p 10, 1440p 16, 2160p 35. Above 30 fps ×1.5. H.265 ×0.6. Smaller ×0.6, Higher ×1.5. The
  result is clamped to the encoder's bitrate range.
- **Background export service.** It runs as a foreground service: type `dataSync` on Android 14
  and `mediaProcessing` on Android 15 and later. It starts only from the app while the app is on
  screen, and stops when the export ends.
- **Photo export size.** The output is limited to the GPU's largest texture on each side and to
  the pixels for which two copies (the render and its read-back) fit in half the free heap. The
  sheet shows the actual pixel size.
- **GLSL.** Shaders are GLSL ES 1.00, so OpenGL ES 2.0 is enough. 3D LUTs are a 2D atlas (33 slices
  of 33 × 33), sampled trilinearly by hand. Curves are one 256 × 1 texture holding the master curve
  then each channel.

## 12. Calls (my decisions; the owner may overturn any)

1. Colour runs on the GPU with one shader for photos and videos. 2. Filters are LUTs: twelve original
looks plus imported `.cube` files. 3. HDR clips are tone-mapped to SDR. 4. Video colour commits on
release; photo colour is live. 5. Before keeps the framing and turns colour and layers off. 6. Layers
keep their own look: the photo's colour applies to the photo only. 7. Photo export never enlarges and
is limited by GPU and memory. 8. MOV is never offered. 9. Frame rate is a maximum; frames are never
invented. 10. Background export in a foreground service, one at a time. 11. Exports render into app
storage and are copied into the gallery when complete. 12. Compress creates no project. 13. Imported
LUTs and saved presets belong to the app, not to project files. 14. Text, stickers, frames,
perspective, blur, noise reduction, collage and AI tools are later phases.
