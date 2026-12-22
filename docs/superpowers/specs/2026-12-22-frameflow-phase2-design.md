# FRAMEFLOW Studio — Phase 2 design: core video editing

**Brief:** `docs/superpowers/specs/2026-12-21-frameflow-product-brief.md` (section 3, "Professional
video editor", and section 14, "PHASE 2: Implement the core video editing engine, timeline,
trimming, splitting, playback, and basic editing tools").
**Builds on:** `docs/superpowers/specs/2026-12-21-frameflow-phase1-design.md`.

The owner asked to continue through every phase without stopping for reviews. Every decision
below that the brief does not fix is my call, marked **Call**, and is listed again in the phase
report so the owner can overturn it.

## 1. Intent

Phase 1 opens a project, plays its clips back to back and lets the user remove clips. Phase 2
turns that workspace into a real video editor: a zoomable timeline under a large preview, precise
playback, and the everyday tools — trim, split, duplicate, delete, reorder, speed, volume, crop,
rotate, flip, photo duration, project aspect ratio, undo and redo, and a full-screen preview.

Success: a person picks a few clips, cuts them to the moments they want, changes speed, crops and
straightens a sideways clip, undoes a mistake, closes the app, and finds everything exactly as they
left it. What they see in the preview is what Phase 3 will export, because both use one composition.

### Goals
- Every tool shown works, on real media, with a reset where it applies.
- Edits are non-destructive: originals are never touched; every edit is autosaved (Phase 1 session).
- Frame-accurate navigation and positioning.
- Real media processing verified on an Android emulator in CI, not only in JVM tests.
- The two Home quick tools promised for Phase 2 (Trim, Speed) work.

### Non-goals (later phases, from the brief's phase list)
Export and the photo editor, filters and colour (Phase 3); extra video/audio/overlay/text tracks,
music, recording, waveforms, fades, text, subtitles, transitions, picture-in-picture, chroma key,
masks, blend modes, keyframes, reverse, freeze frame, stabilization (Phase 4); Auto Edit and
templates (Phase 5); AI (Phase 6).

### Anti-goals
- A tool or button that does nothing, or a tool for a clip it cannot apply to (no Speed on a photo,
  no Volume on a clip without sound).
- A preview that differs from what export will render.
- An edit that cannot be undone during the session, or that is lost after a forced close.

## 2. Approaches considered

**Timeline interaction.**
1. *Fixed playhead in the middle, timeline scrolls under it* (chosen). Scrolling is scrubbing; the
   playhead is always visible; pinch zoom gives frame precision on a phone. Standard touch pattern,
   drawn in FRAMEFLOW's own style.
2. *Fixed timeline with a draggable playhead.* Long projects overflow anyway, so the user both scrolls
   and drags; small targets on a phone.

**How edits reach the preview.**
1. *Rebuild the Media3 composition after each committed edit* (chosen). One `CompositionFactory`
   serves preview and (Phase 3) export, so they cannot disagree. Cost: a short re-buffer after each
   edit; slider tools commit on release, not on every movement.
2. *A separate GL preview pipeline.* Much more code, and preview and export could drift apart.

**Verifying real media processing.**
1. *Instrumented tests on an Android emulator in GitHub Actions* (chosen): real decoders, encoders and
   GL; this container has no KVM, GitHub's Linux runners do and the repository is public, so the
   minutes are free. Cost: about 10 more minutes per CI run, in a second job of the same run.
2. *Robolectric only:* no real codecs, so it cannot show that media is processed.
3. *Manual tests on the owner's phone:* not repeatable.

## 3. Data model (core/model)

`Clip` keeps `speed` and `volume` and gains `transform: ClipTransform = ClipTransform()`:

```kotlin
data class ClipTransform(
    val rotationDegrees: Int = 0,        // clockwise: 0, 90, 180, 270
    val flipHorizontal: Boolean = false, // mirrored as displayed, after rotation
    val flipVertical: Boolean = false,
    val crop: CropRect = CropRect.Full,  // normalized 0..1, y down, in the displayed frame
)
```

Rendering order is fixed: **rotate → flip → crop → fit into the canvas**. Rotating or flipping
moves the crop with the picture, so the same part of the picture stays selected: rotating 90°
clockwise maps crop `(l, t, r, b)` to `(1-b, l, 1-t, r)` and swaps the two flip flags; a horizontal
flip maps it to `(1-r, t, 1-l, b)`; a vertical flip to `(l, 1-b, r, 1-t)`.

`EditorState` gains `timelineDpPerSecond: Float = 0f` (0 = fit the project), so zoom is restored
with the playhead and selection. All new fields have defaults: schema version stays 1, and Phase 1
files open unchanged. `ProjectFileCodec` additionally refuses files with a rotation other than
0/90/180/270, a crop outside 0..1 or smaller than 5% of a side, a speed outside 0.25..4 or a volume
outside 0..2.

### Edits (pure functions on `ProjectDocument`, each returning a new document)
The main track stays magnetic: clips are always packed from zero, in order.

| Edit | Rule |
|---|---|
| `trimClip(id, edge, deltaUs)` | Moves the start or end edge by a timeline distance. Video: kept inside `0..asset.durationUs`, at least `MIN_CLIP_US` (0.1 s) of timeline. Photo: changes its duration, 0.1 s..10 min. The timeline's live drag uses the same rule (`Clip.trimmedBy`). |
| `splitClip(id, atUs, newId)` | Only strictly inside the clip with ≥ 0.1 s on each side; the source split point honours speed. Both halves keep speed, volume and transform. |
| `duplicateClip(id, newId)` | The copy goes right after the original. |
| `moveClip(id, toIndex)` | Reorders the main track. |
| `setClipSpeed(id, speed)` | Video only; 0.25..4, pitch kept. |
| `setClipVolume(id, volume)` | Video with sound only; 0..2 (0–200%). |
| `setClipTransform(id, transform)` | Visual clips. |
| `setCanvasAspect(ratio)` | Project aspect ratio; resolution and frame rate stay (export settings are Phase 3). |
| `removeClip` | Exists (Phase 1). |

**Undo/redo:** an `EditHistory` keeps up to 100 earlier documents in memory for the open session;
every edit records one entry (a slider gesture is one edit, committed on release); a new edit clears
redo; restoring a saved version clears the history. **Call:** the history is not persisted — after a
forced close the work itself is there (autosave), but its undo steps are not; saved versions remain.

## 4. Media engine (core/media)

`CompositionFactory` builds each clip as an `EditedMediaItem` with, in order:
`ScaleAndRotateTransformation` (rotation; Media3 turns counter-clockwise, so `-rotationDegrees`),
`ScaleAndRotateTransformation` (flips as scale −1), `Crop` (normalized rect converted to NDC), then
the existing fit-to-canvas `Presentation`. Identity steps are left out. Speed uses
`EditedMediaItem.Builder.setSpeed(SpeedParameters(constant, shouldMaintainPitch = true))`, which
both `CompositionPlayer` and `Transformer` honour. Volume other than 1 adds a `GainProcessor` with a
constant `DefaultGainProvider`. Preview stays capped at 720p as in Phase 1; Phase 3 adds the
export resolution.

**Filmstrip frames:** a Coil fetcher for `VideoFrameRequest(uri, timeUs, widthPx)` uses
`MediaMetadataRetriever` (`getScaledFrameAtTime` from API 27, scaled `getFrameAtTime` on 26) at the
nearest key frame, cached by Coil's memory cache. Frame times are quantized so scrolling and zooming
reuse frames. Photos use the existing thumbnail request.

## 5. Editor (feature/editor)

```
┌─────────────────────────────────────────┐
│ ←  Summer trip      ↶  ↷           ⋮    │ undo / redo
├─────────────────────────────────────────┤
│                                         │
│              PREVIEW (canvas)        ⤢  │ tap = play/pause, ⤢ = full screen
│                                         │
│  00:03:12 / 00:15:00    ⏮  ▶  ⏭        │ timecode (tap: go to time), frame step
├─────────────────────────────────────────┤
│ 0s        1s        2s        3s        │ ruler
│ ▕▓▓▓▓▓▓▓▓▓▓▓│▓▓▓▓▓▓▓▓▓│▓▓▓▓▓▓▓▓▓▓▓▏  ＋   │ main track, filmstrips; playhead fixed in the middle
├─────────────────────────────────────────┤
│ Split  Speed  Volume  Crop  Copy  Delete│ tools for the selected clip
└─────────────────────────────────────────┘
```

- **Timeline:** one-finger drag scrolls (and seeks; playback pauses while scrubbing), fling
  continues, pinch zooms between 8 and 2000 px per second (at 30 fps a frame is ~66 px at the top).
  Tap selects or deselects a clip. The selected clip shows trim handles; a dragged edge snaps to the
  playhead within 8 dp (with a haptic tick). Long-press lifts a clip; dropping it reorders. The ＋ at
  the timeline's right edge adds media (Phase 1 gallery); it stays there however long the project. The component is drawn for several tracks, but Phase 2
  projects only have the main track.
- **Tools** (a clip selected): Split (at the playhead), Speed, Volume, Crop (crop + rotate + flip),
  Duplicate, Delete; Duration instead of Speed/Volume for photos; offline clips keep Phase 1's
  Relink and Delete only. **No clip selected:** Split (the clip under the playhead), Add media, Ratio (project aspect ratio).
  Undo and redo show in video projects (photo editing is Phase 3).
- **Panels** replace the tool row: Speed (0.25×–4× slider and presets, shows the new length, Reset),
  Volume (0–200%, Mute, Reset), Duration (0.5–30 s, Reset to the Settings default), Ratio (Original,
  9:16, 16:9, 1:1, 4:5, 21:9). Crop opens over the whole workspace (preview, timeline and
  tools): a still frame of the clip at the playhead (its nearest key frame), with the clip's
  rotation and flips, a movable and resizable crop box, aspect presets (Free, Original, 9:16, 16:9,
  1:1, 4:5), Rotate 90°, Flip horizontal, Flip vertical, Reset, Done. Done applies it as one edit;
  Back leaves without applying.
- **Time:** the Phase 1 timecode, `mm:ss:ff` (minutes, seconds, frames at the project frame rate).
  Frame step moves exactly one frame. Tapping the time opens "Go to time" (`mm:ss:ff`, `m:ss` or
  seconds such as `12.5`), snapped to the nearest frame.
- **Full screen:** the same picture grows to fill the screen (top bar, timeline and tools hidden), with
  play/pause, scrubber and time; Back exits. The preview's surface is never handed to another view.
- **Home quick tools:** Trim and Speed open the gallery for one video, create a video project and open
  the editor with that clip selected and the Trim handles or the Speed panel ready.

## 6. Testing

- **JVM:** every edit, the transform algebra, `EditHistory`, timeline geometry (time↔px, zoom
  clamps, snapping, trim from a drag, drop index), filmstrip frame times, time parsing.
- **Robolectric:** `CompositionFactory` output (effects, speed, gain), `EditorViewModel` actions,
  and Compose tests for the timeline gestures, tools, panels, crop box, full screen.
- **Emulator (CI job `media-tests`, API 34 x86_64):** a test video is made on the device (a
  two-colour image rendered by Transformer plus a sine-wave WAV, muxed to MP4), then the real
  composition is exported and checked: trimmed and split lengths, 0.5× and 2× lengths, crop and flip
  (pixel colours of a decoded frame), 90° rotation (frame shape), volume 0 vs 1 (decoded audio RMS),
  the preview player reaching READY and advancing, and filmstrip frame extraction.

## 7. Calls (my decisions; the owner may overturn any)

1. Speed range 0.25×–4× with pitch kept. 2. Volume 0–200%. 3. Undo history of 100 steps, in memory
only. 4. Snapping only to the playhead. 5. Slider tools commit on release. 6. Time stays the Phase 1
frame timecode; Go to time also takes seconds. 7. Crop is edited on a still frame, not the moving preview.
8. Offline clips: only Relink and Delete. 9. Photo duration 0.1 s–10 min on the timeline, 0.5–30 s
on the slider. 10. Zoom saved per project. 11. Emulator tests in CI as a second job.
