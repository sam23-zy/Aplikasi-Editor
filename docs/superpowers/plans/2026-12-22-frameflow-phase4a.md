# FRAMEFLOW Studio Phase 4 Part A — Audio, Text, Captions and Transitions Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the video editor multitrack. Music, sound effects, voice-overs and extracted sound
sit under the picture. Text and captions sit over it. Transitions join the clips. Preview and
export render all of it from one plan, verified on real media in the CI emulator. Release 0.4.0.

**Architecture:**
- **Plan.** A pure `RenderPlan` is built from the document. It lists the video layers (the main
  track, plus a transition layer when there are transitions) as runs of pieces and gaps covering
  the project length. It also lists the audio lanes and the text lanes.
- **Composition.** `CompositionFactory` turns the plan into Media3 sequences:
  - one layer: the main sequence plus audio-only sequences;
  - several layers: a transparent clock sequence on top, then the layers, then the audio-only
    sequences.
  - Media3's compositor stacks the layers with our `VideoCompositorSettings`.
  - One composition-level `OverlayEffect` draws the texts and captions.
- **Sound.** Volume and fades are applied by our own gain processor.
- **Edits.** Content edits stay pure functions on `ProjectDocument`.
- **New engines.** Waveforms, synthesized sounds, voice recording, fonts and text bitmaps live in
  `core:media` and `core:data`. The Music picker lives in `feature:gallery`.

**Tech Stack:** Kotlin 2.4.21, Compose (BOM 2026.12.00), Media3 1.11.1 (transformer, effect,
`DefaultVideoCompositor`, `OverlayEffect`/`BitmapOverlay`, `SeparableConvolution`), MediaCodec,
MediaMuxer, AudioRecord, `StaticLayout`, Hilt 2.61, Robolectric 4.18.1, AndroidX Test on the API 34
emulator in GitHub Actions, `glslangValidator`.

**Spec:** `docs/superpowers/specs/2026-12-22-frameflow-phase4-design.md`, Part A of §17. The brief
is `docs/superpowers/specs/2026-12-21-frameflow-product-brief.md`. Part B (overlays, keyframes, the
main-clip transform, chroma key, masks, effects, freeze, reverse and photo additions) is a later
plan. Nothing here offers those features.

## Global Constraints

**Platform and media**
- Package `com.frameflow.studio`; minSdk 26, targetSdk 36, compileSdk 37.2.
- Originals are never modified.
- Media the app makes for a project lives in `filesDir/projects/<id>/media/`, under the URI
  `ff-project:<file name>`. It is copied with the project and deleted with it.
- Built-in sounds use `ff-sound:<id>` and are generated into `filesDir/sounds/`.
- Preview and export render the same `RenderPlan`. Nothing plays in one and not the other.

**Timeline rules**
- The project length is the end of the main track. Items past it stay in the document, are drawn
  dimmed, and are neither played nor exported.
- Track order in `Timeline.tracks`: MAIN, OVERLAY (bottom up), TEXT (bottom up), CAPTIONS, AUDIO.
- Lanes on screen, top to bottom: captions, text (top layer first), overlays (top layer first),
  main, audio.
- Lanes of one track never overlap their items.

**Limits**
- Tracks: 3 overlay, 6 text, 1 caption, 6 audio.
- Text: 500 characters. Captions: 300 characters each, 5,000 cues. Characters are counted as code
  points.
- Transitions: 0.1–2 s, and at most half of each neighbouring clip.
- Fades: each 0–10 s, and together at most the clip's length.
- Recording: 30 minutes. Fonts: 50, of up to 30 MB each.
- Memory: text bitmap cache 24 MB; waveform memory cache 4 MB.

**Behaviour**
- Fades and crossfades are equal-power: sin rising, cos falling.
- Every committed gesture or panel choice is one undo step. Typing in the text panel is one step
  per pause of 1 s.
- No control that does nothing. A tool appears in the task that makes it work.
- Every new user-visible string exists in `values`, `values-ms` and `values-in`. New controls carry
  TalkBack labels.
- UI uses the design system (`FrameflowTheme`, `Ff*`, `FfIcons`), with no new colours.

**Code and build**
- New icons come from Material Symbols Rounded 300 through `tools/icons/convert_material_symbols.py`.
- Shaders live in `core/media/src/main/assets/shaders/` as GLSL ES 1.00 and pass
  `glslangValidator <file>` before commit.
- Media3 1.11.1 behaviour this plan relies on was read in its sources. Device tests pin each fact:
  - every effect, compositor callback and overlay sees composition time;
  - the compositor draws input 0 on top and lower inputs beneath, in index order;
  - preview and export register sequence 0 first, so it is the primary and drives output frame
    times;
  - preview gap frames are opaque black;
  - item audio processors are flushed with the item-relative position after speed.
- Local build: `cd /home/user/Aplikasi-Editor && export ANDROID_HOME=/opt/android-sdk`, then
  `./gradlew --offline -q …`. A step that adds a dependency runs once without `--offline`.
- Device tests run in CI (`media-tests`). Push after Tasks 6, 7, 9 and 14, and read their results
  before the next task that builds on them.
- Commits end with the session's Co-Authored-By and Claude-Session trailers.

## Review Focus

1. **Real-world SRT files.**
   - Inputs: UTF-16 with a byte-order mark, Windows-1252, no blank line between cues, `.`
     milliseconds, missing numbers, `{\an8}` tags, overlapping cues, a 3 MB file.
   - Expected: read, or refused with a reason. A partial import is never silent.
   - Tests: Task 3 `parse_readsUtf16WithBom`, `parse_toleratesMissingBlankLinesAndIndices`,
     `parse_refusesFilesOverTwoMegabytes`.
2. **Audio the phone cannot use**, picked from Files: an `.amr` with no decoder, a 0-byte file, a
   text file named `.mp3`.
   - Expected: refused with a message, nothing added, and the timeline never crashes on its
     waveform.
   - Tests: Task 8 device `waveform_ofUndecodableFileIsNull`; Task 13
     `pickedAudioThatCannotBeReadIsRefused`.
3. **The microphone fails.** It is busy (a call is in progress) or its permission is revoked
   while recording.
   - Expected: recording stops, keeps what was captured if anything, and says so.
   - Tests: Task 9 `startFailureIsReportedAndLeavesNoFile`; Task 13
     `recordingThatFailsMidwayKeepsWhatWasRecorded`.
4. **A long project being edited.**
   - Expected: playhead moves, selection, zoom and lane taps never rebuild the preview. Only
     content changes do.
   - Test: Task 6 `onlyContentChangesRebuildThePreview`.
5. **A project opened on another phone**, as an `.ffproj` without its fonts or recordings.
   - Expected: text shows in Sans and the Font tab names the missing font. Recordings are offline
     and can be relinked.
   - Tests: Task 14 `missingFontFallsBackToSans`; Task 15 `fontTabNamesAMissingFont`; Task 13
     `offlineRecordingCanBeRelinked`.

---

### Task 1: Tracks, texts, captions, transitions and fades in the model

**Files:**
- Modify `core/model/src/main/kotlin/com/frameflow/studio/core/model/`:
  - `Timeline.kt`
  - `ClipEdits.kt`: packing, split, duplicate, fades fitted, AUDIO trims
  - `DocumentOps.kt`: `relinkAsset` clamps AUDIO clips too
  - `ProjectDocument.kt`: `clipCount` counts main-track clips
- Create in the same folder:
  - `TextClip.kt`: `TextClip`, `TextStyle`, `TextAlignment`, `TextAnimation`, `TextEnter`,
    `TextExit`, `TextLoop`, `LayerPlacement`, `CaptionStyle`, `CaptionPosition`
  - `Transition.kt`
- Modify `core/data/src/main/kotlin/com/frameflow/studio/core/data/project/ProjectFileCodec.kt`.
- Tests: `core/model/src/test/.../TimelineTest.kt`, `ClipEditsTest.kt`,
  `ProjectDocumentJsonTest.kt`, new `TextClipTest.kt`, and
  `core/data/src/test/.../project/ProjectFileCodecTest.kt`.

**Interfaces:**
- Produces (all `@Serializable`; defaults change nothing):
  - **`TrackKind`.** `enum class TrackKind { MAIN, OVERLAY, AUDIO, TEXT, CAPTIONS }` with
    `val TrackKind.maxTracks: Int` (MAIN 1, OVERLAY 3, TEXT 6, CAPTIONS 1, AUDIO 6).
  - **`Clip` gains:**
    - `fadeInUs: Long = 0`, `fadeOutUs: Long = 0`;
    - `transitionIn: Transition? = null`, for MAIN clips only: the transition from the clip
      before.
    - `fun Clip.withFadesFitted(): Clip` clamps each fade to `0..MAX_FADE_US`. When together they
      exceed `durationUs`, it shortens `fadeOutUs` first, then `fadeInUs`.
  - **`Track` gains:**
    - `texts: List<TextClip> = emptyList()`, for TEXT and CAPTIONS tracks;
    - `captionStyle: CaptionStyle? = null`, for the CAPTIONS track.
    - `endUs` covers clips and texts.
    - `fun packed(): Track` (MAIN) normalizes, then lays out:
      1. The first clip's `transitionIn` becomes null.
      2. Each other transition is clamped to `transitionLimitUs(i)`. One below `Transition.MIN_US`
         becomes null.
      3. Clip 0 starts at 0. Clip i starts at `end(i−1) − transitionIn(i).durationUs`.
    - `fun transitionLimitUs(index: Int): Long` is
      `min(clips[i−1].durationUs, clips[i].durationUs) / 2`, capped at `Transition.MAX_US`. It is 0
      for index 0 or out of range.
    - `fun ownPart(index: Int): LongRange` is the timeline range of clip i outside both overlaps:
      `startUs + tIn until endUs − tOut`.
    - `fun Timeline.mainClipAt(atUs: Long): Clip?` is the main clip whose `ownPart` holds `atUs`.
      With nothing selected, Split acts on it (spec §16).
  - **`Timeline`.**
    - `durationUs` is now the main track's `endUs`, or 0 without one.
    - `val texts: List<TextClip>` is every TEXT and CAPTIONS item.
    - `val captionTrack: Track?`.
    - `fun trackOf(itemId: String): Track?`.
  - **`TextClip(id, startUs, durationUs, text, style = TextStyle(), placement = LayerPlacement(),
    animation = TextAnimation())`.** Part B adds `keyframes`. The schema stays 1.
    - Has `endUs`.
    - `fun isValidFor(kind: TrackKind)`: duration in `MIN_CLIP_US..MAX_ITEM_US`; start ≥ 0; text
      ≤ `MAX_TEXT` (500) code points on TEXT tracks or `MAX_CUE_TEXT` (300) on CAPTIONS; and the
      style, placement and animation are valid.
    - Companion: `DEFAULT_US = 3_000_000`, `CAPTION_DEFAULT_US = 2_000_000`,
      `CAPTION_MIN_ADD_US = 500_000`.
  - **`TextStyle`.** Each field has a default and a range:

    | Field | Default | Range |
    |---|---|---|
    | `fontId` | `SANS` | see the regex below |
    | `size` | `0.07f` | 0.02..0.4 |
    | `colorArgb` | `0xFFFFFFFF.toInt()` | |
    | `bold` | `true` | |
    | `italic` | `false` | |
    | `align` | `TextAlignment.CENTER` | |
    | `letterSpacing` | `0f` | −0.1..0.5 em |
    | `lineSpacing` | `0f` | −0.3..1, added to 1× |
    | `outlineArgb` | `0xFF000000.toInt()` | |
    | `outlineWidth` | `0f` | 0..0.3 |
    | `shadowArgb` | `0x99000000.toInt()` | |
    | `shadowBlur` | `0.08f` | 0..0.5 |
    | `shadowDistance` | `0.04f` | 0..0.5 |
    | `backgroundArgb` | `0` (none) | |
    | `backgroundRadius` | `0.25f` | 0..1 |
    | `backgroundPadding` | `0.25f` | 0..1 |

    - `isValid` checks the ranges and that every value is finite.
    - Companion:
      - `SANS = "system:sans"`;
      - `SYSTEM_FONTS = listOf("sans", "medium", "black", "condensed", "light", "serif", "mono",
        "casual", "script")`;
      - `fun font(id: String) = "font:$id"`;
      - font ids match `^(system:(sans|medium|black|condensed|light|serif|mono|casual|script)|font:[A-Za-z0-9_-]{1,64})$`;
      - `val CAPTION_DEFAULT = TextStyle(size = 0.055f, outlineWidth = 0.12f, shadowArgb = 0)`.
  - **Enums.**
    - `enum class TextAlignment { START, CENTER, END }`.
    - `enum class TextEnter { NONE, FADE, SLIDE_UP, SLIDE_DOWN, SLIDE_LEFT, SLIDE_RIGHT, POP, ZOOM, TYPEWRITER }`.
    - `enum class TextExit { NONE, FADE, SLIDE_UP, SLIDE_DOWN, SLIDE_LEFT, SLIDE_RIGHT, POP, ZOOM }`.
    - `enum class TextLoop { NONE, PULSE, WIGGLE, FLOAT, BLINK }`.
  - **`TextAnimation(enter = NONE, enterUs = 500_000, exit = NONE, exitUs = 500_000, loop = NONE)`.**
    `isValid` requires both lengths in 100_000..2_000_000.
  - **`LayerPlacement(centerX = 0.5f, centerY = 0.5f, scale = 1f, rotationDegrees = 0f, opacity = 1f)`.**
    - `isValid`: finite; centre −0.5..1.5; scale 0.05..10; rotation −720..720 (clockwise);
      opacity 0..1.
    - `fun clamped()` brings each value into its range.
  - **`CaptionStyle(style = TextStyle.CAPTION_DEFAULT, position = CaptionPosition.BOTTOM, offset = 0.08f)`.**
    `enum class CaptionPosition { TOP, MIDDLE, BOTTOM }`. The offset is in −0.3..0.3.
    `fun CaptionPosition.defaultOffset` is 0.08 for TOP and BOTTOM and 0 for MIDDLE.
  - **Transitions.**
    - `enum class TransitionKind { DISSOLVE, DIP_BLACK, DIP_WHITE, SLIDE_LEFT, SLIDE_RIGHT, SLIDE_UP, SLIDE_DOWN, PUSH_LEFT, PUSH_RIGHT, PUSH_UP, PUSH_DOWN, ZOOM_IN, ZOOM_OUT, SPIN, WIPE_LEFT, WIPE_RIGHT, WIPE_UP, WIPE_DOWN, CIRCLE, BLUR, GLITCH }`
      (21 kinds).
    - `data class Transition(val kind: TransitionKind, val durationUs: Long = DEFAULT_US)`, valid
      in `MIN_US..MAX_US`. Companion: `MIN_US = 100_000`, `MAX_US = 2_000_000`,
      `DEFAULT_US = 500_000`.
  - **Constants:** `MAX_ITEM_US = MAX_PHOTO_US` (10 minutes) and `MAX_FADE_US = 10_000_000`.
  - **Edit rules.**
    - Every clip-changing edit (`editTrackOf`) stores `withFadesFitted()` clips.
    - `splitClip`: the first part keeps `transitionIn` and `fadeInUs`, with `fadeOutUs = 0`. The
      second part gets `transitionIn = null` and `fadeInUs = 0`, and keeps `fadeOutUs`.
    - `duplicateClip`: the copy gets `transitionIn = null`.
    - `canSplit` on a MAIN clip needs `atUs` inside `ownPart` with at least `MIN_CLIP_US` on each
      side.
    - `Clip.trimmedBy` treats AUDIO like VIDEO, within its source.

- [ ] **Step 1: Write the failing tests**
  - `TimelineTest`:
    - `packed_overlapsEachClipByItsTransition`: 3 s, 3 s and 3 s clips, the second with a 1 s
      dissolve. Starts are 0, 2 s and 5 s; `durationUs` is 8 s.
    - `packed_clampsTransitionsToHalfTheShorterNeighbour`: 2 s, then 0.6 s with 1 s. Stored as
      300 ms.
    - `packed_dropsTheFirstClipsTransitionAndOnesThatCannotFit`: a neighbour of 0.15 s drops its
      transition.
    - `durationIsTheMainTracksEnd`: an audio clip running past the main end changes nothing.
    - `ownPartExcludesBothOverlaps`.
  - `ClipEditsTest`:
    - `splitClip_keepsTheIncomingTransitionAndFadesOnTheOuterEnds`;
    - `canSplit_refusesInsideATransition`;
    - `duplicateClip_copyHasNoTransition`;
    - `removingAClipBetweenTransitionsRefitsThem`;
    - `speedChangeRefitsFades`: a 4 s clip with fades of 2 s and 2 s at 2× becomes 2 s with 1 s
      and 1 s.
    - `trimmedBy_audioStaysInsideItsSource`.
  - `TextClipTest`:
    - `defaultsAreValid`;
    - `fontIdsAreChecked`: `"evil:x"` and `"font:"` are invalid, `"font:a_b-1"` is valid;
    - `cueLengthIsCountedInCodePoints`: 300 emoji are valid on CAPTIONS and 301 are not;
    - `placementRanges`.
  - `ProjectDocumentJsonTest.phase3DocumentsDecodeWithoutTheNewFields`: JSON with no
    `texts`/`fadeInUs`/`transitionIn` decodes to the defaults.
    `multitrackDocumentRoundTrips`.
  - `ProjectFileCodecTest.decode_rejectsDamagedProjectsTheEditorCannotOpen` gains these cases:
    - a transition on an audio clip;
    - a 3 s transition;
    - a fade of 11 s, and fades longer than their clip;
    - two caption tracks, and seven audio tracks;
    - a text on an audio track, and a clip on a text track;
    - an audio-track clip using a photo;
    - overlapping items on one lane;
    - a 501-character text, and a 301-character cue;
    - a caption style on a text track;
    - a text style with size 0.5, and a placement with scale 20;
    - a clip and a text sharing an id.

    New `decode_acceptsMultitrackProjectsAndNormalizesTheMainTrack`: a main track written with
    gaps comes back packed.

- [ ] **Step 2: Run to verify they fail**
  Run: `./gradlew --offline -q :core:model:test :core:data:testDebugUnitTest`.
  Expected: compilation fails on the new names.

- [ ] **Step 3: Implement**

  **The types and rules above.** `ProjectFileCodec.canBeOpened` also checks:
  - track ids are distinct, and item ids (clips and texts) are distinct across the document;
  - each kind's track count is within `maxTracks`;
  - MAIN clips use visual assets, and AUDIO clips use AUDIO assets or VIDEO assets with sound;
  - TEXT and CAPTIONS tracks hold no clips, and other tracks hold no texts;
  - `captionStyle` appears only on CAPTIONS, and is valid;
  - non-main items are sorted and do not overlap;
  - fades are in range and fit their clips;
  - `transitionIn` appears only on MAIN clips and is valid.

  `decode` returns the document with its main track `packed()`.

- [ ] **Step 4: Run to verify they pass** with the same command. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(model): tracks, texts, captions, transitions and fades`.

### Task 2: Lane and audio edits

**Files:**
- Create `core/model/src/main/kotlin/com/frameflow/studio/core/model/LaneEdits.kt` and
  `AudioEdits.kt`.
- Modify `DocumentOps.kt`: `removeClip` becomes a call to `removeItem`, and the old name stays.
- Modify `ClipEdits.kt`: `setClipVolume` and `setClipSpeed` accept AUDIO assets.
- Tests: `core/model/src/test/.../LaneEditsTest.kt` and `AudioEditsTest.kt`.

**Interfaces:**
- Consumes: Task 1 types.
- Produces (each returns the same document `===` when it does not apply, else sets
  `updatedAtMillis`):
  - **Lane order.**
    - `fun Timeline.lanesInScreenOrder(): List<Track>`: CAPTIONS, TEXT (last stored first),
      OVERLAY (last stored first), MAIN, AUDIO (stored order).
    - `fun Timeline.withNewTrack(track: Track): Timeline` keeps the storage order. A new TEXT or
      OVERLAY track becomes the top layer of its group. A new AUDIO track goes last.
    - `fun Track.fits(startUs: Long, durationUs: Long, ignoringId: String? = null): Boolean` is
      true when `startUs >= 0` and the half-open range overlaps no other item.
  - **`data class TrimRange(val earliestStartUs: Long, val latestEndUs: Long)`** and
    `fun ProjectDocument.trimRange(itemId: String): TrimRange?`. Bounds:
    - its lane neighbours, and 0;
    - for media, the source: `startUs − sourceStartUs / speed` and
      `endUs + (asset.durationUs − sourceEndUs) / speed`;
    - for texts, `MAX_ITEM_US`;
    - for MAIN clips, only the source and photo limits.
  - **Placing and moving.**
    - `placeClip(kind: TrackKind, clip: Clip, newTrackId: () -> String, nowMillis: Long)` and
      `placeText(kind: TrackKind, text: TextClip, newTrackId: () -> String, nowMillis: Long)`
      place the item at its own `startUs`. They use the first lane of `kind`, in screen order,
      where it fits. Failing that, a new lane if under `maxTracks` (a new CAPTIONS track gets
      `captionStyle = CaptionStyle()`). Failing that, `this`.
    - `moveItem(itemId: String, toStartUs: Long, toTrackId: String?, newTrackId: () -> String, nowMillis: Long)`
      works on non-main items, with the start clamped at 0. It tries `toTrackId` if that is a
      lane of the same kind, then the item's own lane, then the other lanes of the kind in screen
      order, then a new lane. Failing all of those, it returns `this`.
  - **Editing items.**
    - `trimItem(itemId: String, edge: TrimEdge, deltaUs: Long, nowMillis: Long)`: MAIN clips go
      to `trimClip`. Lane clips use `trimmedBy` clamped to `trimRange`. Texts move their start or
      end within `trimRange`, keeping `MIN_CLIP_US..MAX_ITEM_US`.
    - `canSplitItem(itemId: String, atUs: Long): Boolean` and
      `splitItem(itemId: String, atUs: Long, newId: String, nowMillis: Long)`:
      - MAIN clips go to `splitClip`.
      - Lane clips split like `splitClip`.
      - Texts give two items with the same content. The first gets `exit = NONE` and the second
        `enter = NONE`.
    - `duplicateItem(itemId: String, newId: String, newTrackId: () -> String, nowMillis: Long)`:
      MAIN clips go to `duplicateClip`. Others go right after the original on its lane if they
      fit. Otherwise they go at the same start through `placeClip`/`placeText`.
    - `removeItem(itemId: String, nowMillis: Long)` removes a clip or text from any track and
      clears the selection if it was the item. Non-main lanes left empty are removed.
    - `setTrackOff(trackId: String, off: Boolean, nowMillis: Long)` sets `muted` on MAIN and AUDIO
      tracks and `hidden` on the others.
  - **Audio edits.**
    - `addAudio(asset: MediaAsset, atUs: Long, newId: String, newTrackId: () -> String, nowMillis: Long, fitToProject: Boolean = true)`:
      - The asset must be AUDIO. An asset with the same `uri` is reused; otherwise it is appended.
      - The clip spans `sourceStartUs = 0` to its length. With `fitToProject`, the length is the
        asset's length or the rest of the project from `atUs`, whichever is shorter. Below
        `MIN_CLIP_US` of rest, it is the asset's own length.
      - The clip is placed with `placeClip(AUDIO, …)`. When no lane takes it, the result is
        `this`.
    - `setClipFades(clipId: String, fadeInUs: Long, fadeOutUs: Long, nowMillis: Long)` applies to
      AUDIO clips and VIDEO clips with sound. The fades are fitted.
    - `extractAudio(clipId: String, newId: String, newTrackId: () -> String, nowMillis: Long)`:
      - For a MAIN VIDEO clip with sound.
      - Places an AUDIO-track clip with the same asset, `startUs`, source range, speed, volume and
        fades.
      - Sets the video clip's volume to 0.
      - Returns `this` when no lane fits.
    - `setClipSpeed` on a lane clip is limited so the clip never overlaps the next item: the
      slowest speed allowed is `sourceLength / (nextStart − startUs)`.

- [ ] **Step 1: Write the failing tests**
  - `LaneEditsTest`:
    - `screenOrderPutsCaptionsFirstAndTopLayersFirst`;
    - `newTextTrackBecomesTheTopLayer`;
    - `placeText_usesTheFirstLaneWithRoomThenANewOne`;
    - `placeText_refusesASeventhTextLane` (`assertSame`);
    - `moveItem_toAnOccupiedSpotGoesToAnotherLane`;
    - `moveItem_neverCrossesKinds`: moving audio onto a text lane keeps it on audio;
    - `trimItem_stopsAtTheNeighbour`;
    - `trimRange_ofAnAudioClipIsLimitedByItsSource`;
    - `splitItem_textGivesTwoHalvesWithTheAnimationSplit`;
    - `duplicateItem_goesAfterTheOriginalOrOnAnotherLane`;
    - `removeItem_dropsTheEmptyLaneAndTheSelection`;
    - `setTrackOff_mutesAudioAndHidesText`;
    - `removingAMainClipMovesNothingOnOtherTracks` (spec §16).
  - `AudioEditsTest`:
    - `addAudio_fitsTheRestOfTheProject`: a 4-minute song at 10 s of a 30 s project gives 20 s;
    - `addAudio_atTheEndKeepsItsOwnLength`;
    - `addAudio_reusesTheAssetWithTheSameUri`;
    - `addAudio_refusesWhenSixLanesAreFull`;
    - `setClipFades_areFittedToTheClip`;
    - `extractAudio_addsTheSoundAndSilencesTheVideo`: same source range and speed; video volume
      0;
    - `extractAudio_refusesAVideoWithoutSound`;
    - `slowingALaneClipStopsBeforeTheNextItem`.
- [ ] **Step 2: Run to verify they fail.** Run: `./gradlew --offline -q :core:model:test`.
  Expected: compilation fails.
- [ ] **Step 3: Implement** the functions above. Lanes are rewritten through one private helper
  that sorts the items, fits fades, and removes empty non-main lanes.
- [ ] **Step 4: Run to verify they pass.** Same command. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(model): lanes, audio clips, fades and extracted sound`.

### Task 3: Text, caption and transition edits; SRT files

**Files:**
- Create in `core/model/src/main/kotlin/com/frameflow/studio/core/model/`: `TextEdits.kt`,
  `CaptionEdits.kt`, `TransitionEdits.kt` and `Srt.kt`.
- Tests: `TextEditsTest.kt`, `CaptionEditsTest.kt`, `TransitionEditsTest.kt` and `SrtTest.kt`.

**Interfaces:**
- Consumes: Task 1 and 2 (`placeText`, `TrackKind.CAPTIONS`).
- Produces:
  - **Text edits.**
    - `addText(text: TextClip, newTrackId: () -> String, nowMillis: Long)` is `placeText(TEXT, …)`.
    - `updateText(text: TextClip, nowMillis: Long)` finds the item by id and replaces its text,
      style, placement and animation. Times are kept. Text is cut to the limit (code points), and
      placement is `clamped()`. An invalid style or animation returns `this`.
  - **Captions.**
    - `val ProjectDocument.captions: List<TextClip>` lists the cues in time order.
    - `canAddCaption(atUs: Long): Boolean` is false inside a cue, or when less than
      `CAPTION_MIN_ADD_US` remains before the next cue.
    - `addCaption(atUs: Long, newId: String, text: String, newTrackId: () -> String, nowMillis: Long)`
      adds a cue of `CAPTION_DEFAULT_US`, shortened to end at the next cue.
    - `setCaptionText(id: String, text: String, nowMillis: Long)`.
    - `setCaptionStart(id: String, atUs: Long, nowMillis: Long)` and
      `setCaptionEnd(id: String, atUs: Long, nowMillis: Long)` keep `MIN_CLIP_US` and stay within
      the neighbours.
    - `shiftCaptions(deltaUs: Long, nowMillis: Long)` moves every cue, with the shift limited so
      the first cue stays at or after 0.
    - `setCaptionStyle(style: CaptionStyle, nowMillis: Long)`.
    - `importCaptions(cues: List<Cue>, replace: Boolean, newId: () -> String, newTrackId: () -> String, nowMillis: Long)`
      replaces the cues, or merges them with the existing ones. Merged cues follow the same
      overlap rule as `Srt.parse`. At most `Srt.MAX_CUES` are kept.
  - **Transitions.**
    - `transitionLimitUs(clipId: String): Long` is 0 for the first clip, for a clip not on the
      main track, and for a boundary where `Transition.MIN_US` does not fit.
    - `setTransition(clipId: String, transition: Transition?, nowMillis: Long)` sets the boundary
      before `clipId`, clamped to its limit.
    - `setTransitionForAll(transition: Transition?, nowMillis: Long)` does the same for every
      boundary, each clamped to its own limit.
  - **SRT files.**
    - `data class Cue(val startUs: Long, val endUs: Long, val text: String)`.
    - `data class SrtFile(val cues: List<Cue>, val skipped: Int)`.
    - `class SrtTooLargeException : Exception()`.
    - `object Srt { const val MAX_BYTES = 2 * 1024 * 1024; const val MAX_CUES = 5_000; const val MAX_CUE_CHARS = 300; fun parse(bytes: ByteArray): SrtFile; fun write(cues: List<Cue>): String }`.
  - **How `parse` reads a file:**
    1. **Size.** Over `MAX_BYTES` it throws.
    2. **Charset.** A UTF-16 LE/BE byte-order mark selects UTF-16. Otherwise it reads strict
       UTF-8, BOM stripped, falling back to Windows-1252.
    3. **Splitting into cues.** Cues are found by their time lines, so blank lines and index lines
       are optional.
    4. **Time lines** match
       `(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})`.
    5. **Clean-up.** Text is stripped of `<…>` and `{\…}` tags, and lines are trimmed.
    6. **Skipped cues.** Cues that are blank, have end ≤ start, or are over `MAX_CUE_CHARS` code
       points are skipped and counted. So are cues past `MAX_CUES`.
    7. **Overlaps.** Cues are sorted by start. A cue overlapping the next ends at the next start.
       If that would leave it under 100 ms, the two are joined: earlier start, later end, texts
       on two lines.
  - **`write`** emits 1-based indices, `HH:MM:SS,mmm --> HH:MM:SS,mmm` and CRLF line endings.

- [ ] **Step 1: Write the failing tests**
  - `TextEditsTest`:
    - `addText_goesOnTheTopTextLaneWithRoom`;
    - `updateText_cutsTextToFiveHundredCodePoints`;
    - `updateText_keepsTimesAndRefusesAnInvalidStyle`.
  - `CaptionEditsTest`:
    - `addCaption_shortensToTheNextCue`;
    - `cannotAddInsideACue`;
    - `setCaptionEnd_staysBeforeTheNextCue`;
    - `shiftCaptions_neverMovesTheFirstBeforeZero`;
    - `importCaptions_replaceDropsTheOldCues`;
    - `importCaptions_addMergesWithTheOverlapRule`;
    - `importCaptions_createsTheTrackWithTheDefaultStyle`.
  - `TransitionEditsTest`:
    - `setTransition_isClampedToTheLimit`;
    - `firstClipHasNoLimit`;
    - `setTransitionForAll_clampsEachBoundary`;
    - `setTransitionNullRemovesIt`.
  - `SrtTest`:
    - `parse_readsATypicalFile`;
    - `parse_readsUtf16WithBom`;
    - `parse_fallsBackToWindows1252`: byte 0xE9 gives "é";
    - `parse_toleratesMissingBlankLinesAndIndices`;
    - `parse_acceptsDotMilliseconds`;
    - `parse_stripsTags`: `{\an8}<i>Hi</i>` gives "Hi";
    - `parse_skipsAndCountsBadCues`;
    - `parse_trimsOrJoinsOverlaps`;
    - `parse_keepsAtMostFiveThousandCues`;
    - `parse_refusesFilesOverTwoMegabytes`;
    - `write_usesCrlfAndCommaMilliseconds`;
    - `writeThenParseRoundTrips`.
- [ ] **Step 2: Run to verify they fail.** Run: `./gradlew --offline -q :core:model:test`.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run to verify they pass.** Same command. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(model): text, captions, transitions and SRT files`.

### Task 4: The render plan and transition motion

**Files:**
- Create in `core/media/src/main/kotlin/com/frameflow/studio/core/media/render/`:
  `RenderPlan.kt` (types), `RenderPlanner.kt` and `TransitionMotion.kt`.
- Tests: `core/media/src/test/.../render/RenderPlannerTest.kt` and `TransitionMotionTest.kt`
  (plain JUnit).

**Interfaces:**
- Consumes: Tasks 1–3.
- Produces:
  - **`RenderPlan`.**
    - `data class RenderPlan(val lengthUs: Long, val layers: List<VideoLayer>, val audio: List<AudioLane>, val texts: List<TextLane>)`.
    - `layers` run top to bottom: TRANSITION above MAIN. Empty layers are left out.
    - `texts` run bottom to top, with captions last.
    - `val isLayered = layers.size > 1`.
    - `val hasSound` is true when any piece is `audible`.
    - `val isEmpty` is true when no MAIN piece shows media.
  - **Layers and pieces.**
    - `enum class LayerRole { TRANSITION, MAIN }`. Part B adds OVERLAY.
    - `data class VideoLayer(val role: LayerRole, val pieces: List<Piece>)`. The pieces are
      contiguous from 0 to `lengthUs`.
    - `sealed interface Piece { val startUs: Long; val durationUs: Long }`, with `GapPiece`.
    - `MediaPiece(startUs, durationUs, clip: Clip, asset: MediaAsset, sourceStartUs, sourceEndUs, motion: TransitionWindow?, gain: List<GainRamp>, audible: Boolean)`.
      A photo's source range is `0..durationUs`.
    - `data class TransitionWindow(val kind: TransitionKind, val startUs: Long, val durationUs: Long, val incoming: Boolean)`.
    - `data class GainRamp(val startUs: Long, val durationUs: Long, val rising: Boolean)`. Times
      are relative to the piece and may start before it.
  - **Audio and text lanes.**
    - `data class AudioLane(val trackId: String, val pieces: List<Piece>)`, padded to `lengthUs`.
    - `data class TextLane(val trackId: String, val items: List<TextClip>, val captions: CaptionStyle?)`.
  - **`object RenderPlanner { fun plan(document: ProjectDocument, offlineAssetIds: Set<String>, excludedIds: Set<String> = emptySet()): RenderPlan }`.**
    - **Main layer.** Main clip i, with `t = transitionIn?.durationUs ?: 0`, becomes a MAIN piece
      over `[start + t, end)`. Its source starts `t × speed` in.
    - **Transition layer.** When `t > 0`, a TRANSITION piece covers `[start, start + t)` with the
      first `t × speed` of the source. Its window has `incoming = true`.
    - **Outgoing side.** The MAIN piece before a transition gets the same window with
      `incoming = false`.
    - **Missing media.** A clip whose asset is offline or missing becomes gaps of its length.
    - **Gains.**
      - Each clip's fade-in starts at the clip's start, and its fade-out ends at the clip's end.
        A fade goes on every piece it touches, relative to that piece.
      - At a transition, the outgoing piece gets a falling ramp over the window, and the incoming
        piece a rising one.
      - `audible` requires sound: a VIDEO asset with audio, or AUDIO. It also requires
        `volume > 0` and a track that is not muted.
    - **Audio tracks.**
      - Muted audio tracks are left out.
      - Clips at or after `lengthUs` are left out. A clip crossing it is cut there, with its
        fade-out moved to end at `lengthUs`.
      - A lane with nothing audible is left out.
    - **Text tracks.**
      - Hidden TEXT and CAPTIONS tracks are left out.
      - Items at or after the end are dropped, and an item crossing it is cut.
      - Ids in `excludedIds` are dropped.
  - **Transition motion.**
    - `data class LayerLook(alpha = 1f, offsetX = 0f, offsetY = 0f, scale = 1f, rotationDegrees = 0f, wipe: Wipe? = null, circle: Float? = null, dipArgb = 0, dip = 0f, blur = 0f, glitch = 0f)`.
      Offsets are fractions of the frame, with +y down. Rotation is clockwise.
    - `data class Wipe(val direction: WipeDirection, val edge: Float)`, with
      `enum class WipeDirection { LEFT, RIGHT, UP, DOWN }`.
    - `object TransitionMotion { fun progress(window, timeUs): Float; fun incoming(kind, p): LayerLook; fun outgoing(kind, p): LayerLook }`.
    - With `e = p²(3 − 2p)`:

      | Kind | Incoming (transition layer) | Outgoing (main layer) |
      |---|---|---|
      | DISSOLVE | alpha e | — |
      | DIP_BLACK, DIP_WHITE | alpha 1 when e ≥ 0.5, else 0; dip 2(1 − e) when e ≥ 0.5 | dip min(1, 2e) |
      | SLIDE_LEFT / RIGHT / UP / DOWN | offsetX +(1−e) / −(1−e); offsetY +(1−e) / −(1−e) | — |
      | PUSH_LEFT / RIGHT / UP / DOWN | as SLIDE | offsetX −e / +e; offsetY −e / +e |
      | ZOOM_IN | alpha e, scale 0.6 + 0.4e | scale 1 + 0.4e |
      | ZOOM_OUT | alpha e, scale 1.4 − 0.4e | scale 1 − 0.4e |
      | SPIN | alpha min(1, 2e), scale max(0.05, e), rotation 180(1 − e) | — |
      | WIPE_LEFT / RIGHT / UP / DOWN | wipe with edge e (visible where x ≥ 1−e / x ≤ e / y ≥ 1−e / y ≤ e) | — |
      | CIRCLE | circle e (radius as a fraction of the half-diagonal) | — |
      | BLUR | alpha e; blur 1 when e < 0.5, else 2(1 − e) | blur min(1, 2e) |
      | GLITCH | alpha 1 when e ≥ 0.5, else 0; glitch 1 − abs(2e − 1) | glitch 1 − abs(2e − 1) |

    - DIP_BLACK uses `0xFF000000.toInt()` and DIP_WHITE uses `0xFFFFFFFF.toInt()`.

- [ ] **Step 1: Write the failing tests**
  - `RenderPlannerTest`:
    - `oneClipIsOneMainLayer`;
    - `transitionPutsTheIncomingHeadOnTheTransitionLayer`: two 3 s clips with a 1 s dissolve.
      Length 5 s. MAIN is `[0,3)` of clip 1, then `[3,5)` of clip 2 from source 1 s. TRANSITION is
      a gap `[0,2)`, clip 2's source `0..1 s` at `[2,3)`, then a gap `[3,5)`. Windows: incoming on
      the head, outgoing on clip 1;
    - `headSourceFollowsSpeed`: 2× gives a head source of `0..2 s`;
    - `offlineClipsBecomeGapsOfTheirLength`;
    - `everyLayerAndLaneCoversTheWholeLength`;
    - `noTransitionLayerWithoutTransitions`;
    - `crossfadeRampsOnBothSides`;
    - `fadeInContinuesFromTheHeadIntoTheRest`: a fade-in of 2 s with t = 0.5 s gives the MAIN
      piece a ramp at −0.5 s;
    - `audioIsCutAtTheEndWithItsFadeOutMovedBeforeTheCut`;
    - `mutedTracksAreSilentAndHiddenTracksAreLeftOut`;
    - `excludedTextsAreLeftOut`;
    - `itemsPastTheEndAreLeftOut`;
    - `selectionPlayheadAndNameDoNotChangeThePlan` (`assertEquals` on two documents).
  - `TransitionMotionTest`:
    - `everyKindIsFullyInAtTheEndAndUntouchedAtTheStart`: `incoming(k, 1)` and `outgoing(k, 0)`
      equal `LayerLook()`;
    - `dissolveIsHalfwayAtHalfTime`;
    - `slideLeftEntersFromTheRight`;
    - `pushMovesBothClips`;
    - `dipToBlackIsBlackInTheMiddle`;
    - `wipeEdgeSweeps`;
    - `progressIsClampedOutsideTheWindow`.
- [ ] **Step 2: Run to verify they fail.** Run:
  `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*render*'`.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run to verify they pass.** Same command. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(media): render plan and transition motion`.

### Task 5: Media the app owns, media location and audio probing

**Files:**
- Create `core/model/.../OwnedMedia.kt`.
- Create in `core/media/src/main/kotlin/com/frameflow/studio/core/media/files/`:
  `MediaDirectories.kt` and `MediaLocator.kt`.
- Modify `core/media/.../di/MediaModule.kt`, `probe/MediaProbe.kt` and `probe/MediaAccess.kt`.
- Modify `core/data/.../di/DataModule.kt`: `AppDirectories.projects` comes from
  `MediaDirectories.projects`.
- Modify `core/data/.../project/ProjectDocumentStore.kt`: `copyProject` copies `media/`.
- Modify `ProjectFileCodec.kt`: `ff-project:` and `ff-sound:` URIs must be well formed.
- Tests:
  - `core/model/src/test/.../OwnedMediaTest.kt`;
  - `core/media/src/test/.../files/MediaLocatorTest.kt` (Robolectric);
  - `core/data/src/test/.../project/ProjectDocumentStoreTest.kt`;
  - `ProjectFileCodecTest.kt`;
  - `core/media/src/androidTest/.../device/ProbeDeviceTest.kt` (new).

**Interfaces:**
- Produces:
  - **`object OwnedMedia`.**
    - `const val PROJECT = "ff-project:"` and `const val SOUND = "ff-sound:"`.
    - `fun projectUri(fileName: String): String` and `fun soundUri(id: String): String`.
    - `fun projectFileName(uri: String): String?` accepts only `^[A-Za-z0-9._-]{1,100}$` without
      `..`.
    - `fun soundId(uri: String): String?` accepts only `^[a-z_]{1,32}$`.
  - **`data class MediaDirectories(val projects: File, val sounds: File, val fonts: File, val waveforms: File)`**,
    provided `@Singleton` from `filesDir/projects`, `filesDir/sounds`, `filesDir/fonts` and
    `cacheDir/waveforms`.
    `object SoundFiles { const val VERSION = 1; fun file(dir: File, id: String) = File(dir, "$id-v$VERSION.wav") }`.
  - **`class MediaLocator @Inject constructor(dirs: MediaDirectories)`.**
    - `fun uriOf(asset: MediaAsset, projectId: String): String` maps `ff-project:` to
      `file://…/projects/<id>/media/<name>` and `ff-sound:` to the sound file. Other URIs pass
      unchanged.
    - `fun projectMediaDir(projectId: String): File` creates the folder.
    - `fun newProjectFile(projectId: String, prefix: String, extension: String, id: String): File`.
  - **Probing.** `MediaProbe.probe` returns AUDIO assets. The kind comes from an `audio/*` MIME
    type, or by sniffing: an audio track and no video track. The duration comes from the
    retriever, else the track. `hasAudio = true` and the size is 0×0. `ImportMediaUseCase` still
    keeps visual items only.
  - **Access.** `MediaAccess.isReadable` handles `file://` URIs.

- [ ] **Step 1: Write the failing tests**
  - `OwnedMediaTest`:
    - `projectNamesRefuseTraversal`: `../x`, `a/b`, an empty name and 101 characters are refused;
    - `soundIdsAreLowercaseWords`.
  - `MediaLocatorTest`:
    - `projectUrisPointIntoTheProjectsMediaFolder`;
    - `soundUrisPointAtTheVersionedFile`;
    - `otherUrisPassThrough`.
  - `ProjectDocumentStoreTest.copyProject_copiesTheProjectsMedia`.
  - `ProjectFileCodecTest.decode_rejectsDamagedProjectsTheEditorCannotOpen` gains
    `ff-project:../x`.
  - Device `ProbeDeviceTest`:
    - `probe_readsAWavAsAudio`: a 2 s tone gives AUDIO with a duration within 20 ms;
    - `probe_readsAnM4aAsAudio`: write one with Transformer from the tone;
    - `probe_refusesATextFileNamedMp3`.
- [ ] **Step 2: Run to verify they fail.** Run:
  `./gradlew --offline -q :core:model:test :core:media:testDebugUnitTest :core:data:testDebugUnitTest :core:media:assembleDebugAndroidTest`.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run to verify they pass.** Same command. Expected: BUILD SUCCESSFUL. The device
  test runs in Task 6's push.
- [ ] **Step 5: Commit** — `feat(media): media the app owns, located per project, and audio probing`.

### Task 6: The sound mix and the one-layer composition

**Files:**
- Create in `core/media/src/main/kotlin/com/frameflow/studio/core/media/audio/`: `GainCurve.kt`
  and `ClipGainProcessor.kt`.
- Rewrite `core/media/.../preview/CompositionFactory.kt` on `RenderPlanner`. Its constructor
  gains `MediaLocator`. Remove `volumeProcessors` from `ClipEffects.kt`.
- Modify `core/media/.../export/ExportRules.kt` (`hasSound(plan: RenderPlan)`) and
  `feature/export/.../VideoChoices.kt`.
- Modify `feature/export/.../ExportViewModel.kt` and `ExportScreen.kt`: an offline-items warning.
- Modify `feature/editor/.../EditorViewModel.kt`:
  - the plan as the preview key;
  - remove `previewTimeOf`/`timelineTimeOf`, since preview time is now timeline time;
  - resolve URIs through `MediaLocator`.
- Tests:
  - `core/media/src/test/.../audio/ClipGainProcessorTest.kt` and `GainCurveTest.kt` (plain JUnit);
  - `CompositionFactoryTest.kt`;
  - `feature/export/src/test/.../VideoChoicesTest.kt` and `ExportViewModelTest.kt`;
  - `EditorViewModelTest.kt`;
  - device `core/media/src/androidTest/.../device/MixDeviceTest.kt`;
  - `TestMedia.kt` gains `toneAudio(context, hz: Double, seconds: Double, amplitude: Double): MediaAsset`
    and `solidVideo(context, argb: Int, name: String, toneHz: Double = 1_000.0): MediaAsset` (2 s,
    30 fps, 320×240, with a half-scale tone);
  - `DeviceMedia.kt` gains `decodePcm(file): Pcm` and
    `Pcm.toneLevel(hz: Double, fromUs: Long, toUs: Long): Double` (Goertzel, 0..1).

**Interfaces:**
- Consumes: Task 4 `RenderPlan`/`RenderPlanner`; Task 5 `MediaLocator`.
- Produces:
  - **`data class GainCurve(val volume: Float, val ramps: List<GainRamp>)`.**
    - `fun gainAt(timeUs: Long): Float` is volume × each ramp's factor:
      - a rising ramp gives 0 before its start, `sin(π/2·x)` across it, and 1 after;
      - a falling ramp gives 1 before its start, `cos(π/2·x)` across it, and 0 after.
    - `fun isUnity(fromUs: Long): Long?` gives the time until which the gain stays exactly 1, or
      null when it is not 1 at `fromUs`.
  - **`class ClipGainProcessor(curve: GainCurve) : BaseAudioProcessor`.**
    - Takes 16-bit PCM and float input.
    - Its frame position is set from `StreamMetadata.positionOffsetUs` in `onFlush`.
    - It multiplies every channel and clamps 16-bit results to `Short.MIN_VALUE..Short.MAX_VALUE`.
      Media3's own `GainProcessor` wraps at volume 2.
    - `isActive` is false when the gain is 1 forever.
  - **`CompositionFactory.build`.** The signature is
    `build(document: ProjectDocument, offlineAssetIds: Set<String>, target: RenderTarget = RenderTarget.Preview, excludedIds: Set<String> = emptySet()): Composition?`.
    It returns null when `plan.isEmpty`. In this task:
    - the MAIN layer becomes one AUDIO+VIDEO sequence (`EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO))`)
      with `addGap` for gaps;
    - each audio lane becomes an AUDIO sequence. Video assets there use `setRemoveVideo(true)`;
    - every piece with sound gets `ClipGainProcessor(GainCurve(volume or 0 when not audible, ramps))`;
    - composition video effects are `[fit]`, so gap frames are scaled to the frame;
    - a layered plan is built from its MAIN layer only, until Task 7.
  - **Export.** `ExportRules.hasSound(plan: RenderPlan): Boolean`.
    `VideoChoices.lengthUs(document, offline)` is `plan.lengthUs`, or 0 when `plan.isEmpty`.
    `ExportUiState.offlineItems: Int`.

- [ ] **Step 1: Write the failing tests**
  - `GainCurveTest`:
    - `equalPowerCrossfadeKeepsPower`: rising² + falling² is 1 at 10 points;
    - `volumeMultipliesTheRamps`;
    - `unityRegionEndsAtTheNextRamp`.
  - `ClipGainProcessorTest`:
    - `doubleVolumeClampsInsteadOfWrapping`: input 30 000 at gain 2 gives 32 767;
    - `positionComesFromTheFlush`: a fade-in flushed at 0.5 s of a 1 s ramp starts at about
      0.707;
    - `floatInputIsScaled`.
  - `CompositionFactoryTest`:
    - `offlineClipsBecomeGapsSoLaterClipsKeepTheirTime`. This replaces
      `offlineAssetsAreLeftOutOfThePreview`: the sequence has a gap of the offline length;
    - `musicLaneIsAnAudioOnlySequence`;
    - `extractedSoundRemovesTheVideo`;
    - `mutedMainTrackGetsZeroGain`;
    - `fadesBecomeAGainCurve`;
    - `allMainClipsOfflineGivesNoComposition`.
  - `VideoChoicesTest.lengthCountsOfflineClipsAsGaps`.
  - `ExportViewModelTest.offlineItemsAreCountedForTheWarning`.
  - `EditorViewModelTest`:
    - `onlyContentChangesRebuildThePreview`: playhead, selection, zoom and rename add no
      composition to `FakePreviewPlayer.compositions`; a volume change adds one;
    - `playheadAndPlayerShareTimeWithOfflineClips`. This replaces the
      `previewTimeOf`/`timelineTimeOf` tests.
  - Device `MixDeviceTest`:
    - `musicIsMixedUnderTheVideo`: a 1 kHz video plus a 440 Hz lane, each with a level above 0.1
      in the export;
    - `fadeInRisesFromSilence`: 1 s fade-in; level over 0–100 ms is below a fifth of that over
      1.2–1.5 s;
    - `fadeFollowsTheTimelineAtDoubleSpeed`;
    - `crossLaneGapsAreSilent`;
    - `offlineClipKeepsLaterClipsInTime`: a 1 s offline clip, then 2 s red. Length 3 s; the frame
      at 0.5 s is black and at 2 s is red;
    - `extractedSoundKeepsItsLevel`: after `extractAudio`, the export's 1 kHz level is within 20%
      of the original's.
- [ ] **Step 2: Run to verify they fail.** Run:
  `./gradlew --offline -q :core:media:testDebugUnitTest :feature:export:testDebugUnitTest :feature:editor:testDebugUnitTest :core:media:assembleDebugAndroidTest`.
- [ ] **Step 3: Implement.** `RenderPlanner` runs in the view model. The key is
  `Playable(plan, canvas)`, so equal plans rebuild nothing. Every `isReadable` check and every
  `MediaItem` URI uses `MediaLocator.uriOf(asset, document.id)`.
- [ ] **Step 4: Run to verify they pass.** Same command, then push. Expected: BUILD SUCCESSFUL,
  and in CI `MixDeviceTest` and `ProbeDeviceTest` pass.
- [ ] **Step 5: Commit** — `feat(media): mixed audio lanes, fades and offline gaps`.

### Task 7: Layered composition: transitions on the GPU, and preview graph switching

**Files:**
- Create in `core/media/src/main/kotlin/com/frameflow/studio/core/media/render/`:
  - `LayerCompositorSettings.kt`
  - `ClockSequence.kt`
  - `LayerFinishEffect.kt` (with `assets/shaders/layer_finish.frag`)
  - `TransitionBlurEffect.kt`
  - `GlitchEffect.kt` (with `assets/shaders/glitch.frag`)
- Modify `CompositionFactory.kt`, `preview/ProjectPreviewPlayer.kt`,
  `core/testing/.../FakePreview.kt` and `feature/editor/.../PreviewSurface.kt`.
- Modify `EditorScreen.kt`: `player` is collected from `PreviewPlayer.player`.
- Tests:
  - `core/media/src/test/.../render/LayerCompositorSettingsTest.kt` (Robolectric);
  - `CompositionFactoryTest.kt`;
  - device `core/media/src/androidTest/.../device/TransitionDeviceTest.kt`;
  - device `PreviewDeviceTest.kt` gains `layeredCompositionPlaysToTheEnd`.

**Interfaces:**
- Consumes: Task 4 `TransitionMotion`, `VideoLayer`; Task 6 `CompositionFactory`.
- Produces:
  - **Layered build.** Sequences are, in order:
    1. `ClockSequence.of(lengthUs, frameRate)`. It is video only: one image item of a 16×16
       transparent PNG held in a `data:image/png;base64,` URI, with `MimeTypes.IMAGE_PNG`.
    2. Each layer, top to bottom, as AUDIO+VIDEO.
    3. The audio lanes.

    `setVideoCompositorSettings(LayerCompositorSettings(plan.layers, frame.width, frame.height))`.
  - **`LayerCompositorSettings : VideoCompositorSettings`.**
    - `getOutputSize` returns the frame.
    - `getOverlaySettings(inputId, timeUs)`:
      - input 0 gets alpha 0;
      - a gap gets alpha 0;
      - a piece with a window gets the `TransitionMotion` look, as `StaticOverlaySettings`:
        `alphaScale = alpha`, `scale = (s, s)`, `rotationDegrees = −rotation`,
        `backgroundFrameAnchor = (2·offsetX, −2·offsetY)`;
      - otherwise the identity.
  - **Item effects** in the layered build come after the fit:
    - `LayerFinishEffect(window, opaque = true)` on TRANSITION pieces, and on MAIN pieces with a
      window. It composites over opaque black, then mixes toward the dip colour by `dip`, then
      sets alpha from the wipe edge (feather 0.04) or circle (feather 0.03).
    - `TransitionBlurEffect(window, maxSigmaFraction = 0.025f)` extends `SeparableConvolution`.
      `getConvolution(t)` uses σ = blur(t) × 2.5% of the shorter side, at least 0.01.
    - `GlitchEffect(window)`: an RGB split of up to 2% of the width, plus 12 bands shifted by up
      to 8% of the width. The pattern changes every 50 ms and is seeded by the band and step.
  - **`PreviewPlayer`** changes:
    - `val player: StateFlow<Player?>`.
    - `fun setMuted(muted: Boolean)`.
    - `PreviewState.layered: Boolean`.
    - `ProjectPreviewPlayer` builds its `CompositionPlayer` with `MultipleInputVideoGraph.Factory()`
      when the composition has more than one video sequence, and `SingleInputVideoGraph.Factory()`
      otherwise.
    - It builds a new player whenever the list of sequences' track types changes, then publishes
      it.
  - **The editor.** A failed layered preview shows `editor_cannot_play_layers`: "This phone can't
    preview these layers together. The export still includes them."

- [ ] **Step 1: Write the failing tests**
  - `LayerCompositorSettingsTest`:
    - `clockIsHidden`;
    - `gapFramesAreHidden`;
    - `dissolveAlphaFollowsTime`;
    - `slideOffsetBecomesTheBackgroundAnchor`;
    - `outputIsTheFrameNotTheClock`.
  - `CompositionFactoryTest`:
    - `transitionGivesClockThenLayersThenAudio`: sequences are clock (video), TRANSITION, MAIN,
      then the audio lanes;
    - `oneLayerHasNoClock`.
  - Device `TransitionDeviceTest`. Each uses a red clip, then a blue clip, with a 1 s transition
    at 2–3 s:
    - `dissolveIsHalfwayAtItsMiddle`: the centre pixel at 2.5 s is within 40 of (128, 0, 128);
    - `slideLeftCoversTheRightHalfAtItsMiddle`;
    - `wipeRightRevealsTheLeftHalfAtItsMiddle`;
    - `dipToBlackIsBlackAtItsMiddle`;
    - `transitionLayerGapsShowNothing`: at 1 s every sampled pixel is red;
    - `exportFrameRateIsTheProjects`: about 30 fps;
    - `crossfadeSwapsTheTonesAtEqualPower`: red with a 1 kHz tone, then blue with 440 Hz. At the
      transition's middle each tone's level is 0.5–0.9 of its level outside the transition.
  - Device `PreviewDeviceTest.layeredCompositionPlaysToTheEnd`: `ProjectPreviewPlayer` reaches
    `STATE_ENDED` without an error.
- [ ] **Step 2: Run to verify they fail.** Run:
  `./gradlew --offline -q :core:media:testDebugUnitTest :feature:editor:testDebugUnitTest :core:media:assembleDebugAndroidTest`,
  then `glslangValidator` on the two shaders.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run to verify they pass.** Same commands, then push. Expected: BUILD SUCCESSFUL,
  and CI's `TransitionDeviceTest` and `PreviewDeviceTest` pass.
- [ ] **Step 5: Commit** — `feat(media): layered transitions and a preview that follows the layers`.

### Task 8: Waveforms and sound effects

**Files:**
- Create in `core/media/src/main/kotlin/com/frameflow/studio/core/media/audio/`:
  - `PcmDecoder.kt`
  - `Waveform.kt` (`Waveform`, `peaksOf`)
  - `WaveformCache.kt`
  - `SoundSynth.kt`
  - `WavWriter.kt`
  - `SoundLibrary.kt`
- Tests:
  - `core/media/src/test/.../audio/WaveformTest.kt`, `SoundSynthTest.kt` and `WavWriterTest.kt`;
  - device `WaveformDeviceTest.kt` and `SoundDeviceTest.kt`.

**Interfaces:**
- Consumes: Task 5 `MediaDirectories`, `MediaLocator`, `SoundFiles`.
- Produces:
  - **Waveforms.**
    - `class Waveform(val peaks: ByteArray, val peaksPerSecond: Int = 50)`. Each peak is the
      window's max absolute sample, mixed to mono, as 0..255.
    - `fun peaksOf(pcm: ShortArray, sampleRate: Int, channels: Int): ByteArray`.
    - `class WaveformCache @Inject constructor(...)` with
      `suspend fun waveform(asset: MediaAsset, projectId: String): Waveform?`.
    - It returns null when the media cannot be decoded.
    - Memory: an LRU of 4 MB.
    - Disk: `waveforms/<sha-256 of uri|size|duration>.peaks`, laid out as the magic `FFWV`,
      version 1, peaks per second (short), count (int), then the peaks.
  - **`object SoundSynth`.**
    - `fun render(sound: Sound): ShortArray` gives 48 kHz mono and is deterministic: noise uses
      `Random(sound.ordinal + 1)`.
    - Each sound is normalized to a peak of −1 dBFS (0.891). It has a 1 ms fade-in and a 5 ms
      fade-out.
    - `enum class Sound(val id: String, val durationUs: Long)`. Recipes:

      | Sound | Length | Recipe |
      |---|---|---|
      | WHOOSH | 0.8 s | white noise through a band-pass sweeping 300 Hz → 3 kHz → 600 Hz; envelope rises 0.35 s, then falls |
      | SWISH | 0.35 s | noise band-pass sweeping 1.5 → 6 kHz; attack 50 ms, then decay |
      | POP | 0.12 s | sine falling 600 → 180 Hz; attack 2 ms; decay with τ 25 ms |
      | CLICK | 0.03 s | a 3 ms noise burst plus a 2.5 kHz ping with τ 4 ms |
      | TAP | 0.08 s | 180 Hz sine plus low-passed noise, τ 12 ms |
      | DING | 1.2 s | 1318.5 Hz plus a 2.76× partial at 0.3; τ 0.35 s |
      | CHIME | 1.6 s | 1046.5, 1318.5 and 1568 Hz starting at 0, 0.12 and 0.24 s; each has 2× and 3× partials at 0.4 and 0.2, τ 0.5 s |
      | RISE | 1.5 s | triangle sweeping 200 → 1600 Hz, plus rising band-passed noise; envelope ramps up, then a 30 ms release |
      | DROP | 1.0 s | sine falling 1200 → 80 Hz; decaying envelope |
      | BOOM | 1.4 s | sine falling 90 → 55 Hz, plus a 0.15 s low-passed noise burst; τ 0.4 s; tanh saturation |
      | SHUTTER | 0.25 s | two noise clicks at 0 and 0.09 s, band-passed 2–6 kHz, τ 15 ms |
      | SPARKLE | 1.2 s | 14 sine pings at seeded times, 2–6 kHz, τ 60 ms |

  - **Writing and storing.**
    - `object WavWriter { fun write(file: File, pcm: ShortArray, sampleRate: Int) }` writes
      16-bit mono PCM.
    - `class SoundLibrary @Inject constructor(dirs: MediaDirectories)` with
      `suspend fun ensure(sound: Sound): File`. It writes the file on first use, atomically.
      `fun asset(sound: Sound, displayName: String, nowMillis: Long): MediaAsset` gives AUDIO,
      uri `ff-sound:<id>`, mime `audio/wav`, the exact duration and the file size.
- [ ] **Step 1: Write the failing tests**
  - `WaveformTest`:
    - `peaksAreTheMaxPerWindow`;
    - `stereoIsMixedByTheLouderChannel`;
    - `aHalfScaleToneGivesPeaksNearHalf`.
  - `SoundSynthTest`:
    - `everySoundHasItsLength`;
    - `everySoundPeaksAtMinusOneDb`, within 0.05 dB;
    - `soundsAreDeterministic`;
    - `edgesAreQuiet`: the first and last 1 ms are below −40 dBFS;
    - `twelveSounds`.
  - `WavWriterTest.headerDescribesTheData`.
  - Device `WaveformDeviceTest`:
    - `waveform_ofAToneIsFlatAtItsLevel`;
    - `waveform_ofAVideoUsesItsSound`;
    - `waveform_ofUndecodableFileIsNull`;
    - `waveform_isCachedOnDisk`.
  - Device `SoundDeviceTest.everySoundIsWrittenAndProbes`: probing gives AUDIO with the right
    duration.
- [ ] **Step 2: Run to verify they fail.** Run:
  `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*audio*' :core:media:assembleDebugAndroidTest`.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run to verify they pass.** Same command. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(media): waveforms and synthesized sound effects`.

### Task 9: Voice recording engine

**Files:**
- Create in `core/media/src/main/kotlin/com/frameflow/studio/core/media/audio/`:
  `AacFileWriter.kt`, `VoiceRecorder.kt` (the interface, `RecordingSession`, `LevelMeter`) and
  `AndroidVoiceRecorder.kt`.
- Modify `core/media/.../di/MediaModule.kt` and `core/testing/.../FakeMedia.kt`
  (`FakeVoiceRecorder`).
- Tests: `core/media/src/test/.../audio/LevelMeterTest.kt` and device `RecorderDeviceTest.kt`.

**Interfaces:**
- Produces:
  - **`class AacFileWriter(output: File, sampleRate: Int = 48_000, channels: Int = 1, bitrate: Int = 128_000)`.**
    - `fun write(pcm: ShortArray, count: Int)`.
    - `fun finish(): Long` returns the duration in µs.
    - `fun abort()` deletes the file.
    - It uses MediaCodec AAC-LC into a MediaMuxer MPEG-4 file.
  - **`interface VoiceRecorder`.**
    - `val canReduceNoise: Boolean` is `NoiseSuppressor.isAvailable()`.
    - `fun start(output: File, reduceNoise: Boolean): RecordingSession` throws
      `RecordingException` when the microphone cannot be opened.
  - **`interface RecordingSession`.**
    - `val level: StateFlow<Float>` (0..1) and `val elapsedUs: StateFlow<Long>`.
    - `val ended: StateFlow<RecordingEnd?>`.
    - `suspend fun stop(): RecordedAudio?` returns null when nothing was captured.
    - `fun cancel()`.
  - **Results.**
    - `data class RecordedAudio(val file: File, val durationUs: Long)`.
    - `enum class RecordingEnd { STOPPED, LIMIT_REACHED, FAILED }`.
  - **`AndroidVoiceRecorder`.**
    - Captures `MIC` at 48 kHz mono 16-bit, or 44.1 kHz when 48 kHz is refused.
    - Attaches `NoiseSuppressor` when asked and available.
    - Reads on its own thread.
    - Ends with `LIMIT_REACHED` at 30 minutes.
    - A read error ends with `FAILED`, keeping what was written.
  - **`object LevelMeter { fun levelOf(pcm: ShortArray, count: Int): Float }`** maps the RMS in
    dBFS from −60..0 to 0..1.
- [ ] **Step 1: Write the failing tests**
  - `LevelMeterTest`:
    - `silenceIsZero`;
    - `fullScaleSineIsNearOne`;
    - `minusThirtyDbIsHalf`.
  - Device `RecorderDeviceTest`:
    - `aacWriterMakesAPlayableFile`: a 2 s 1 kHz tone gives an AUDIO probe of 2 s ± 50 ms and a
      tone level above 0.2;
    - `abortLeavesNoFile`;
    - `startFailureIsReportedAndLeavesNoFile`: start with an unwritable output; the call throws
      and no file is left.
- [ ] **Step 2: Run to verify they fail.** Run:
  `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*LevelMeter*' :core:media:assembleDebugAndroidTest`.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run to verify they pass.** Same command, then push. Expected: BUILD SUCCESSFUL,
  and CI's `WaveformDeviceTest`, `SoundDeviceTest` and `RecorderDeviceTest` pass.
- [ ] **Step 5: Commit** — `feat(media): voice recording to AAC with noise suppression`.

### Task 10: Music picker

**Files:**
- Create `core/media/.../store/AudioStoreSource.kt` (`DeviceAudio`, `AudioStoreSource`,
  `AndroidAudioStoreSource`) and `core/media/.../audio/AudioPreview.kt` (`AudioPreview`,
  `ExoAudioPreview`, `AudioPreviewFactory`).
- Create in `feature/gallery/src/main/kotlin/com/frameflow/studio/feature/gallery/music/`:
  `MusicPickerViewModel.kt`, `MusicPickerScreen.kt` and `AudioPermissions.kt`.
- Create `feature/gallery/.../navigation/MusicNavigation.kt`.
- Modify `feature/gallery/src/main/AndroidManifest.xml` (`READ_MEDIA_AUDIO`), the
  `app/.../navigation/FrameflowNavHost.kt` wiring (`musicScreen`), and core/testing fakes
  (`FakeAudioStoreSource`, `FakeAudioPreview`).
- Tests: `feature/gallery/src/test/.../music/MusicPickerViewModelTest.kt` and
  `MusicPickerScreenTest.kt`.

**Interfaces:**
- Produces:
  - **Device audio.**
    - `data class DeviceAudio(val uri: String, val title: String, val artist: String?, val durationMs: Long, val sizeBytes: Long, val mimeType: String?)`.
    - `interface AudioStoreSource { suspend fun query(): List<DeviceAudio>; fun changes(): Flow<Unit> }`
      gives the newest first, with `DURATION > 0`.
  - **`interface AudioPreview`.**
    - `val playing: StateFlow<String?>`.
    - `fun play(uri: String)` stops any other and plays this one once.
    - `fun stop()` and `fun release()`.
    - `fun interface AudioPreviewFactory { fun create(): AudioPreview }`.
  - **Navigation.**
    - `@Serializable data class MusicRoute(val projectId: String, val relinkAssetId: String? = null)`.
    - `fun NavController.navigateToMusic(projectId: String, relinkAssetId: String? = null)`.
    - `fun NavGraphBuilder.musicScreen(onClose: () -> Unit, onPicked: (uri: String, relinkAssetId: String?) -> Unit)`.
    - `const val AUDIO_PICK_RESULT = "frameflow.audio_pick"`. Its value is an
      `ArrayList<String>` of `[uri, relinkAssetId or ""]`, set on the previous entry. The NavHost
      sets it and pops.
  - **The screen:**
    - a top bar with Back and a search field, filtering titles and artists case-insensitively;
    - rows of title, then "artist · m:ss", with a play/pause button tagged `music_play_<index>`;
    - tapping a row picks it;
    - "Browse files" opens `OpenDocument(arrayOf("audio/*"))` and takes persistable read
      permission;
    - with access refused, it explains and offers Allow (or Settings once refused for good) and
      Browse files;
    - an empty state when there is no music.
- [ ] **Step 1: Write the failing tests**
  - `MusicPickerViewModelTest`:
    - `searchFiltersTitleAndArtist`;
    - `playTogglesThePreview`;
    - `leavingStopsThePreview`;
    - `deniedAccessShowsNoList`.
  - `MusicPickerScreenTest`:
    - `rowsShowTitleArtistAndLength`;
    - `tappingARowPicksIt`;
    - `deniedOffersBrowseFiles`;
    - `emptyLibraryExplains`.
- [ ] **Step 2: Run to verify they fail.** Run: `./gradlew --offline -q :feature:gallery:testDebugUnitTest`.
- [ ] **Step 3: Implement** (Malay and Indonesian strings included).
- [ ] **Step 4: Run to verify they pass.** Same command, plus `:app:assemblePreview`. Expected:
  BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(gallery): music picker with search, preview and files`.

### Task 11: Timeline lanes

**Files:**
- Split `feature/editor/.../timeline/TimelineView.kt`. It keeps the frame, ruler, playhead and
  gestures.
- Create in `timeline/`:
  - `TimelineLanes.kt`: lane and item drawing, and the gutter;
  - `LaneGeometry.kt`: pure maths;
  - `WaveformStrip.kt`.
- Modify `EditorViewModel.kt` (lanes in the UI state, waveforms, any-item selection,
  `setTrackOff`), `EditorScreen.kt`, `EditorActions` and the test fake `RecordingActions.kt`.
- Tests: `feature/editor/src/test/.../timeline/LaneGeometryTest.kt`, `TimelineViewTest.kt` and
  `EditorViewModelTest.kt`.

**Interfaces:**
- Consumes: Task 2 (`lanesInScreenOrder`, `trimRange`, `setTrackOff`, `removeItem`); Task 8
  `WaveformCache`.
- Produces:
  - **Lane UI types.**
    - `data class LaneUi(val trackId: String, val kind: TrackKind, val off: Boolean, val items: List<LaneItemUi>)`.
      `EditorUiState.lanes` holds every lane in screen order, main included, where main items
      come from `clips`.
    - `data class LaneItemUi(val id: String, val trackId: String, val startUs: Long, val durationUs: Long, val label: String, val clip: Clip?, val asset: MediaAsset?, val text: TextClip?, val offline: Boolean, val trim: TrimRange)`.
  - **Selection.** `sealed interface Selection { MainClip(ClipUi), LaneClip(LaneItemUi), Text(LaneItemUi), Caption(LaneItemUi) }`
    is in `EditorUiState.selection`. `selectClip(id)` accepts any item id.
  - **State and actions.** `EditorUiState.waveforms: Map<String, Waveform>` is keyed by asset id
    and loaded for audio lanes. `EditorActions.setTrackOff(trackId: String, off: Boolean)`.
  - **Geometry.**
    - `fun mainClipSpans(clips: List<Clip>): List<LongRange>`: each main clip is drawn from the
      middle of its incoming overlap to the middle of its outgoing one, so the clips sit back to
      back.
    - `fun laneTops(lanes: List<LaneUi>): List<Float>` in dp.
  - **Sizes.** Main lane 56 dp; other lanes 36 dp; gap 4 dp; gutter 28 dp, fixed at the left
    edge over the scrolling content. The lanes scroll vertically under a fixed ruler and playhead.
    The timeline height is at most 40% of the stage.
  - **Drawing.**
    - Text and caption items show their words.
    - Audio shows its waveform, or a flat line while loading, and its name.
    - Offline audio shows the offline badge.
    - Anything past the project end is drawn at 40% alpha.
    - An off lane is drawn at 50%, and its gutter reads "Muted" or "Hidden" for TalkBack.
  - **Tags.** `lane_<trackId>`, `item_<id>`, `gutter_<trackId>`. Each item reads out its kind,
    name and times for TalkBack ("Audio, Song, 0:05 to 0:25").
  - **Editing the selection.** `split()`, `duplicate()` and `removeClip(id)` act on the selected
    item through `splitItem`, `duplicateItem` and `removeItem`. `canSplit` uses `canSplitItem`.
    With nothing selected, Split acts on `mainClipAt(playhead)`. `OpenPanel.isValidIn` accepts
    lane items.
- [ ] **Step 1: Write the failing tests**
  - `LaneGeometryTest`:
    - `mainClipsAreDrawnBackToBackThroughTransitions`;
    - `laneTopsStackInScreenOrder`.
  - `TimelineViewTest`:
    - `lanesAppearInScreenOrder`;
    - `tappingAnAudioItemSelectsIt`;
    - `tappingEmptySpaceClearsTheSelection`;
    - `gutterTogglesTheLane`;
    - `offLaneIsAnnounced`;
    - `itemPastTheEndIsDimmed`;
    - `manyLanesScroll`: eight lanes; the last is reachable by scrolling.
  - `EditorViewModelTest`:
    - `lanesFollowTheDocumentInScreenOrder`;
    - `selectingAnAudioClipGivesALaneSelection`;
    - `splitActsOnTheSelectedLaneItem`;
    - `splitWithNothingSelectedSkipsTransitionOverlaps`;
    - `waveformsLoadForAudioLanes`;
    - `setTrackOffIsOneUndoStepAndRebuildsThePreview`.
- [ ] **Step 2: Run to verify they fail.** Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run to verify they pass.** Same command. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(editor): multitrack timeline lanes`.

### Task 12: Moving and trimming across lanes, with snapping

**Files:**
- Modify `timeline/TimelineView.kt`, `timeline/LaneGeometry.kt`, `EditorViewModel.kt`,
  `EditorActions` and `RecordingActions.kt`.
- Tests: `LaneGeometryTest.kt` and `TimelineViewTest.kt`.

**Interfaces:**
- Consumes: Task 2 `moveItem`, `trimItem`, `TrimRange`.
- Produces:
  - **Actions.** `EditorActions.moveItem(itemId: String, startUs: Long, trackId: String?)` and
    `EditorActions.trimItem(itemId: String, edge: TrimEdge, deltaUs: Long)`. Main clips keep
    `move(clipId, toIndex)` and `trim`.
  - **Snapping.**
    - `fun snapTargets(lanes: List<LaneUi>, mainSpans: List<LongRange>, playheadUs: Long, lengthUs: Long, movingId: String): List<Long>`
      gives the playhead, 0, the length, main boundaries, and every other item's start and end.
    - `fun snap(startUs: Long, durationUs: Long, targets: List<Long>, thresholdUs: Long): Long`
      moves the start so the nearer of its start and end meets a target within the threshold.
    - `fun snapEdge(edgeUs: Long, targets: List<Long>, thresholdUs: Long): Long`.
    - The threshold is 10 dp at the current zoom.
  - **Gestures.**
    - A long press and drag lifts a lane item. Its lane follows the finger's lane among lanes of
      its kind.
    - A drop calls `moveItem`. The model settles collisions.
    - The selected lane item shows trim handles, clamped live by `trim`.
    - Moves and trims snap, with `HapticFeedbackType.SegmentTick` when an edge first snaps.
    - Main-clip trims snap too.
- [ ] **Step 1: Write the failing tests**
  - `LaneGeometryTest`:
    - `snapPrefersTheNearerEdge`;
    - `nothingWithinTheThresholdLeavesItAlone`;
    - `snapTargetsSkipTheMovingItem`.
  - `TimelineViewTest`:
    - `draggingAnAudioItemMovesItWithSnap`: dropped near the playhead, it starts at the playhead;
    - `draggingOntoAnotherAudioLaneGivesThatTrack`;
    - `trimHandleIsClampedByTheNeighbour`;
    - `mainTrimSnapsToTheMusicEnd`.
- [ ] **Step 2: Run to verify they fail.** Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run to verify they pass.** Same command. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(editor): move and trim across lanes with snapping`.

### Task 13: Audio tools in the editor

**Files:**
- Create in `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/audio/`:
  - `AudioMenuPanel.kt`
  - `SoundsPanel.kt`
  - `RecordPanel.kt`
  - `RecordingController.kt`
  - `MicPermission.kt`
- Modify:
  - `EditorTool.kt` (AUDIO, SOUNDS, RECORD);
  - `EditorToolbar.kt` (`Tool.AUDIO`, `Tool.EXTRACT_AUDIO`, `toolsFor(selection)`);
  - `ToolPanels.kt` (VolumePanel gains Fade in / Fade out; SpeedPanel takes audio clips);
  - `feature/editor/src/main/AndroidManifest.xml` (`RECORD_AUDIO`);
  - `EditorViewModel.kt`, `EditorScreen.kt`;
  - `navigation/EditorNavigation.kt` (`onPickMusic`, collecting `AUDIO_PICK_RESULT`);
  - `app/.../FrameflowNavHost.kt`.
- Icons: `mic`, `stop_circle`, `graphic_eq`, `folder_open` and `music_video`, added to
  `tools/icons/icons.txt` and `FfIcons`.
- Tests: `feature/editor/src/test/.../audio/AudioPanelsTest.kt` and `EditorAudioTest.kt`. Move
  the view-model setup from `EditorViewModelTest` into a shared test `EditorTestRig.kt`.

**Interfaces:**
- Consumes:
  - Tasks 2, 5, 8 and 9;
  - Task 10 `AUDIO_PICK_RESULT`, `navigateToMusic`, `AudioPreviewFactory`;
  - Task 11 `Selection`.
- Produces (view model and actions):
  - **Adding audio.**
    - `onAudioPicked(uri: String, relinkAssetId: String?)` probes the URI. AUDIO is added at the
      playhead with `addAudio`, or relinks an AUDIO asset. Otherwise it shows `AudioUnreadable`.
    - A full set of lanes shows `NoRoom(TrackKind.AUDIO)`.
    - `addSound(sound: Sound)` names the sound in the current language.
    - `previewSound(sound: Sound)`.
  - **Recording.**
    - `startRecording(reduceNoise: Boolean)`, `stopRecording()`, `cancelRecording()`.
    - `EditorUiState.recording: RecordingUi?`, with
      `data class RecordingUi(val elapsedUs: Long, val level: Float, val canReduceNoise: Boolean)`.
    - Recording writes `rec-<id>.m4a` into the project media. It plays the preview muted from the
      playhead.
    - Stop places the clip where recording started with `fitToProject = false`. The asset's name
      is "Voice n", counting existing recordings.
    - Cancel deletes the file.
    - `onStop()` stops and keeps.
    - `RecordingEnd.FAILED` keeps what was captured and shows `RecordingFailed`.
    - While recording, the timeline, tools and transport are locked; only Stop and Cancel work.
  - **Clip sound.** `setFades(clipId: String, fadeInUs: Long, fadeOutUs: Long)` and
    `extractAudio(clipId: String)` (one undo step).
  - **Readability.** The readability check calls `SoundLibrary.ensure` for `ff-sound:` assets.
  - **Tools.**
    - Nothing selected: Split, Add, Audio, Ratio.
    - Audio clip: Split, Volume, Speed, Duplicate, Delete.
    - Offline audio: Relink (Music in relink mode), Delete.
    - Main video with sound: Split, Speed, Volume, Extract audio, Crop, Adjust, Filters,
      Duplicate, Delete.
  - **Panels.**
    - The Audio menu offers Music, Sounds and Record.
    - Sounds: rows tagged `sound_<id>`, with ▶ and +.
    - Record:
      - idle: a record button, plus "Reduce background noise" only when available, on by default;
      - recording: timer, level bar, Stop, Cancel;
      - microphone refused: an explanation, plus Settings once refused for good.
- [ ] **Step 1: Write the failing tests**
  - `EditorAudioTest`:
    - `pickedMusicGoesAtThePlayheadForTheRestOfTheProject`;
    - `pickedAudioThatCannotBeReadIsRefused`;
    - `fullAudioLanesSaySo`;
    - `soundIsAddedAtThePlayhead`;
    - `recordingIsPlacedWhereItStarted`: uses `FakeVoiceRecorder`; checks the file in project
      media and the preview muted while recording;
    - `cancelledRecordingLeavesNoFile`;
    - `recordingThatFailsMidwayKeepsWhatWasRecorded`;
    - `leavingTheAppStopsAndKeeps`;
    - `extractAudioIsOneUndoStep`;
    - `offlineRecordingCanBeRelinked`;
    - `fadesAreSetFromTheVolumePanel`.
  - `AudioPanelsTest`:
    - `audioMenuOffersThreeSources`;
    - `soundsPlayAndAdd`;
    - `recordPanelHidesNoiseSwitchWithoutSuppressor`;
    - `recordingShowsTimerAndStop`;
    - `refusedMicrophoneExplains`;
    - `volumePanelShowsFadesForAudio`;
    - `extractAudioOnlyForVideoWithSound`.
- [ ] **Step 2: Run to verify they fail.** Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`.
- [ ] **Step 3: Implement** (icons regenerated; Malay and Indonesian strings).
- [ ] **Step 4: Run to verify they pass.** Same command, plus `:app:assemblePreview`. Expected:
  BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(editor): music, sounds, voice-over, fades and extracted audio`.

### Task 14: Text engine: fonts, text bitmaps, motion and the overlay

**Files:**
- Create in `core/media/src/main/kotlin/com/frameflow/studio/core/media/text/`:
  - `FontSource.kt` (with `SystemFonts`)
  - `TextRenderer.kt`
  - `TextMotion.kt`
  - `TextLaneOverlay.kt`
  - `CaptionLayout.kt`
- Create in `core/data/src/main/kotlin/com/frameflow/studio/core/data/fonts/`: `FontLibrary.kt`
  and `DefaultFontLibrary.kt`.
- Modify `CompositionFactory.kt` (composition effects gain the text `OverlayEffect`; constructor
  gains `TextRenderer`), `DataModule.kt` and `core/testing` (`FakeFontLibrary`).
- Tests:
  - `core/media/src/test/.../text/TextMotionTest.kt` (plain JUnit) and `CaptionLayoutTest.kt`;
  - `core/data/src/test/.../fonts/DefaultFontLibraryTest.kt` (Robolectric);
  - device `TextDeviceTest.kt`.

**Interfaces:**
- Consumes: Task 1 text types; Task 4 `TextLane`; Task 5 `MediaDirectories.fonts`.
- Produces:
  - **Fonts.**
    - `interface FontSource { fun typeface(fontId: String): Typeface?; suspend fun warm(fontIds: Collection<String>) }`.
      System ids resolve through
      `SystemFonts.family = mapOf("sans" to "sans-serif", "medium" to "sans-serif-medium", "black" to "sans-serif-black", "condensed" to "sans-serif-condensed", "light" to "sans-serif-light", "serif" to "serif", "mono" to "monospace", "casual" to "casual", "script" to "cursive")`.
    - `fun FontSource.typefaceOrSans(fontId: String): Typeface`.
    - `data class UserFont(val id: String, val name: String, val addedAtMillis: Long)`.
    - `sealed interface FontImport { Imported(UserFont), TooLarge, NotAFont, Full, Unreadable }`.
  - **`interface FontLibrary : FontSource`.**
    - `val fonts: StateFlow<List<UserFont>>`.
    - `suspend fun import(uri: String, displayName: String?): FontImport`.
    - `suspend fun delete(id: String)`.
    - Companion: `MAX_FONTS = 50`, `MAX_BYTES = 30 * 1024 * 1024`.
    - Files are `fonts/<id>.<ttf|otf|ttc>`, with an index in `fonts/library.json`.
    - A font is accepted when `Typeface.Builder(file).build()` is not null.
    - The name is the file name without its extension.
  - **`data class TextFrame(val alpha: Float, val offsetX: Float, val offsetY: Float, val scale: Float, val rotationDegrees: Float, val visibleGraphemes: Int?)`.**
  - **`object TextMotion`.**
    - `fun at(item: TextClip, timeUs: Long): TextFrame` with τ = time − start.
    - `fun maxScale(animation: TextAnimation): Float`.
    - With a = clamp(τ/enterUs), b = clamp((d − τ)/exitUs), out(x) = 1 − (1 − x)³ and
      backOut(x) = 1 + 2.70158(x − 1)³ + 1.70158(x − 1)²:
      - **Enter:**
        - FADE: alpha × out(a).
        - SLIDE_UP/DOWN/LEFT/RIGHT: offset ±0.12(1 − out(a)) on y or x, from below, above, the
          right or the left; alpha × out(a).
        - POP: scale × backOut(a); alpha × min(1, 3a).
        - ZOOM: scale × (0.4 + 0.6·out(a)); alpha × out(a).
        - TYPEWRITER: `visibleGraphemes = ceil(a × count)`.
      - **Exit** uses b with the mirrored motions: slides leave toward their named direction,
        POP uses backOut(b), and ZOOM grows to 1 + 0.6(1 − out(b)).
      - **Loop:**
        - PULSE: scale × (1 + 0.06·sin(2πτ/1.2 s)).
        - WIGGLE: rotation + 4°·sin(2πτ/0.6 s).
        - FLOAT: offsetY + 0.015·sin(2πτ/2 s).
        - BLINK: alpha × (1 when τ mod 1 s < 0.6 s, else 0.15).
      - **Max scale.** `maxScale` is max(POP 1.1, exit ZOOM 1.6, 1) × (PULSE ? 1.06 : 1).
      - **Graphemes** are counted with `android.icu.text.BreakIterator.getCharacterInstance()`,
        behind a `GraphemeCounter` that JVM tests replace with a code-point counter.
  - **`class TextRenderer @Inject constructor(fonts: FontSource)`.**
    - `fun render(text: String, style: TextStyle, frameWidth: Int, frameHeight: Int, scale: Float, visibleGraphemes: Int?): Bitmap?`.
      Blank text gives null.
    - **Size.** The text size is `style.size × min(w, h) × scale`. Lines wrap at
      `0.9 × frameWidth × scale`, then the layout is redone at the widest line for a tight
      bitmap. No side may exceed 4096; above that the scale drops and the caller compensates.
    - **Drawing order:**
      1. the rounded background, padded by `backgroundPadding × size`, with radius
         `backgroundRadius × size`;
      2. a shadow pass (`setShadowLayer(blur × size, 0, distance × size)`);
      3. an outline stroke of `2 × outlineWidth × size`, with round joins;
      4. the fill.
    - **Typewriter.** Hidden graphemes are drawn transparent in every pass, so lines never move.
    - **Cache.** An LRU keyed by all inputs, at most 24 MB. It is thread-safe, because overlays
      call it on GL threads.
  - **`class TextLaneOverlay(lane: TextLane, frameWidth: Int, frameHeight: Int, renderer: TextRenderer) : BitmapOverlay`.**
    - Shows the item active at `presentationTimeUs`, found by binary search.
    - With no active item, it shows a shared 1×1 transparent bitmap at alpha 0.
    - Settings: `alphaScale = placement.opacity × alpha`;
      `scale = placement.scale × frame.scale / renderScale`;
      `rotationDegrees = −(placement.rotation + frame.rotation)`;
      `backgroundFrameAnchor = (2(cx + dx) − 1, 1 − 2(cy + dy))`.
    - Captions place through `CaptionLayout.center(style, blockHeightFraction)`:
      - BOTTOM: y = 1 − offset − h/2;
      - TOP: y = offset + h/2;
      - MIDDLE: y = 0.5 + offset;
      - x = 0.5, scale 1, rotation 0, no animation.
  - **Composition effects** are `[fit, OverlayEffect(text overlays bottom to top, then captions)]`
    when `plan.texts` is not empty. Fonts are warmed before the build.
- [ ] **Step 1: Write the failing tests**
  - `TextMotionTest`:
    - `fadeInIsHalfAtTheCubicMidpoint`;
    - `slideUpStartsBelow`;
    - `popOvershootsByAboutTenPercent`;
    - `typewriterRevealsWholeGraphemes`;
    - `exitZoomGrows`;
    - `blinkDims`;
    - `noAnimationIsStill`;
    - `maxScaleCoversEveryFrame`: sample 200 frames; scale ≤ maxScale.
  - `CaptionLayoutTest`:
    - `bottomSitsAboveTheOffset`;
    - `middleCentres`.
  - `DefaultFontLibraryTest`:
    - `importsAFontAndListsIt`, using a TTF fixture in `core/data/src/test/resources/` written by
      a script;
    - `refusesAFileThatIsNotAFont`;
    - `refusesFilesOverThirtyMegabytes`;
    - `isFullAtFifty`;
    - `deleteRemovesTheFile`;
    - `missingFontFallsBackToSans`.
  - Device `TextDeviceTest`:
    - `textAppearsOnlyInItsTime`: white text at the centre from 1 to 2 s over black; the centre
      is bright at 1.5 s and dark at 0.5 s and 2.5 s;
    - `textSitsWhereItIsPlaced`: centre (0.25, 0.25) gives a bright pixel in the top-left
      quadrant;
    - `captionSitsAtTheBottom`;
    - `fadeInIsPartlyTransparentHalfway`;
    - `textOverATransitionStaysOnTop`.
- [ ] **Step 2: Run to verify they fail.** Run:
  `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*text*' :core:data:testDebugUnitTest :core:media:assembleDebugAndroidTest`.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run to verify they pass.** Same command, then push. Expected: BUILD SUCCESSFUL,
  and CI's `TextDeviceTest` passes.
- [ ] **Step 5: Commit** — `feat(media): text and captions rendered over the video`.

### Task 15: Text tools in the editor

**Files:**
- Create in `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/text/`:
  - `TextPanel.kt`: tabs Edit, Font, Style, Animation
  - `TextStageOverlay.kt`: the still, with drag, pinch and turn
  - `LiveText.kt`: the excluded ids and the still's lifetime
  - `ColorSwatches.kt`
- Modify `EditHistory.kt` (coalescing), `EditorTool.kt` (TEXT),
  `EditorToolbar.kt` (`Tool.TEXT`; text tools), `PreviewSurface.kt` (a stage overlay slot),
  `EditorViewModel.kt`, `EditorScreen.kt` and `RecordingActions.kt`.
- Icons: `font_download`, `format_bold`, `format_italic`, `format_align_left`,
  `format_align_center`, `format_align_right`, `format_color_text`, `format_color_fill`,
  `border_color` and `format_line_spacing`.
- Tests: `feature/editor/src/test/.../text/TextPanelTest.kt`, `TextStageOverlayTest.kt`,
  `EditorTextTest.kt` and `EditHistoryTest.kt`.

**Interfaces:**
- Consumes: Tasks 3, 14 and 11.
- Produces:
  - **Coalescing.** `EditHistory.record(before: ProjectDocument, key: String? = null, nowMillis: Long = 0)`.
    A step whose key equals the previous step's key, within 1 s of it, records nothing.
    `EditHistory.breakCoalescing()`.
  - **View model and actions.**
    - `addText()` adds `TextClip(DEFAULT_US)` at the playhead reading "Text". It selects it and
      opens TEXT on the Edit tab. With six text lanes full it shows `NoRoom(TrackKind.TEXT)`.
    - `typeText(id: String, text: String)` uses the coalescing key `"type:<id>"`.
    - `updateText(text: TextClip)` is one step.
    - `setTextTab(tab: TextTab)` breaks coalescing.
    - `moveText(id: String, placement: LayerPlacement)` on release.
    - `importFont(uri: String, displayName: String?)`, `deleteFont(id: String)`.
    - `enum class TextTab { EDIT, FONT, STYLE, ANIMATION }`.
  - **UI state.**
    - `EditorUiState.textPanel: TextPanelUi?`, with
      `data class TextPanelUi(val tab: TextTab, val text: TextClip, val fonts: List<UserFont>, val missingFont: Boolean)`.
    - `EditorUiState.stillTexts: List<StillText>`, with
      `data class StillText(val text: TextClip, val bitmap: Bitmap, val renderScale: Float)`.
      The view model renders them with `TextRenderer` on the compute dispatcher at the preview
      frame size. The stage overlay draws them scaled from frame pixels to the stage.
  - **Live text.**
    - The selected text is excluded from the plan while the TEXT panel is open or a stage gesture
      runs.
    - The still stays until the player is ready with a composition that includes the text again.
    - Closing the panel on blank text removes the item. The add and the removal leave no step
      behind.
  - **Tools for a selected text:** Edit, Font, Style, Animation, Split, Duplicate, Delete.
  - **Font tab.**
    - The nine system styles, the imported fonts (a long press offers Delete), Bold, Italic, and
      Import font (`OpenDocument("*/*")`, keeping `.ttf`/`.otf`/`.ttc`).
    - A missing font shows "This font isn't on this phone; showing Sans."
  - **Style tab.** 20 swatches, an opacity slider, and these blocks: outline (colour, width),
    shadow (colour, blur, distance), background (colour, opacity, roundness), alignment, letter
    spacing, line spacing.
  - **Animation tab.** In, Out and Loop chips, plus length sliders of 0.1–2 s.
- [ ] **Step 1: Write the failing tests**
  - `EditHistoryTest`:
    - `sameKeyWithinASecondIsOneStep`;
    - `aPauseStartsANewStep`;
    - `breakCoalescingStartsANewStep`.
  - `EditorTextTest`:
    - `addTextGoesAtThePlayheadAndOpensTheEditTab`;
    - `typingIsOneUndoStepPerPause`;
    - `openPanelLeavesTheTextOutOfThePreview`: the last composition's excluded ids hold it;
      closing puts it back;
    - `closingOnBlankTextRemovesIt`;
    - `stageGestureIsOneUndoStep`;
    - `fontTabNamesAMissingFont`;
    - `importedFontIsOffered`.
  - `TextPanelTest`:
    - `typingCallsTypeText`;
    - `boldToggles`;
    - `swatchSetsTheColour`;
    - `animationChipsSetInOutAndLoop`;
    - `importFontButtonLaunches`.
  - `TextStageOverlayTest`:
    - `dragMovesTheCentreByTheFrameFraction`;
    - `pinchScales`;
    - `twoFingerTurnRotates`.
- [ ] **Step 2: Run to verify they fail.** Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`.
- [ ] **Step 3: Implement** (icons regenerated; Malay and Indonesian strings).
- [ ] **Step 4: Run to verify they pass.** Same command, plus `:app:assemblePreview`. Expected:
  BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(editor): text with fonts, styles, animation and on-preview moves`.

### Task 16: Captions in the editor

**Files:**
- Create in `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/captions/`:
  `CaptionsPanel.kt`, `CaptionStylePanel.kt` and `CaptionFiles.kt` (reading and writing through
  the content resolver).
- Modify `EditorTool.kt` (CAPTIONS), `EditorToolbar.kt` (`Tool.CAPTIONS`; cue tools),
  `EditorViewModel.kt`, `EditorScreen.kt` and `RecordingActions.kt`.
- Icons: `subtitles` and `upload_file`.
- Tests: `feature/editor/src/test/.../captions/CaptionsPanelTest.kt` and `EditorCaptionsTest.kt`.

**Interfaces:**
- Consumes: Task 3 caption edits and `Srt`; Task 14 caption rendering.
- Produces:
  - **View model and actions.**
    - `addCaption()`, `deleteCaption(id: String)`.
    - `setCaptionText(id: String, text: String)` is committed when the cue's field loses focus or
      IME Done is pressed.
    - `setCaptionStart(id: String)` and `setCaptionEnd(id: String)` use the playhead.
    - `shiftCaptions(deltaUs: Long)` (±100 ms), `setCaptionStyle(style: CaptionStyle)`.
    - `importSrt(bytes: ByteArray, replace: Boolean?)`: null asks Replace or Add when captions
      exist.
    - `exportSrt(): String` covers cues in project time, cut at the end.
    - Choosing a position resets the offset to that position's default.
  - **Messages.** `CaptionsImported(imported, skipped)`, `SrtTooLarge`, `SrtUnreadable`,
    `CaptionsExported`.
  - **The panel.**
    - A cue list (tags `cue_<index>`). The cue at the playhead is highlighted and scrolled into
      view. Tapping a cue seeks to it and edits in place.
    - Add (disabled when `canAddCaption` is false), Delete, Set start, Set end, −0.1 s, +0.1 s,
      Style, Import SRT, Export SRT.
    - Export uses `CreateDocument("application/x-subrip")` with `<project name>.srt`, written as
      UTF-8.
  - **Tools for a selected cue:** Captions (opens the panel at it), Delete.
  - **With nothing selected** the row is now Split, Add, Audio, Text, Captions, Ratio. Overlay
    joins it in Part B.
  - **Caption style panel:** font (as the Font tab), size, colour, outline, background, position
    (Top, Middle, Bottom) and offset.
- [ ] **Step 1: Write the failing tests**
  - `EditorCaptionsTest`:
    - `importAsksReplaceOrAddWhenCaptionsExist`;
    - `importReportsSkippedCues`;
    - `importRefusesLargeFiles`;
    - `exportWritesTheCuesCutAtTheEnd`;
    - `addIsUnavailableInsideACue`;
    - `editingACueIsOneStepOnDone`;
    - `positionChangeResetsTheOffset`.
  - `CaptionsPanelTest`:
    - `listsCuesWithTimes`;
    - `highlightsTheCueAtThePlayhead`;
    - `tappingACueSeeks`;
    - `shiftButtonsShiftAll`;
    - `styleOpensItsPanel`.
- [ ] **Step 2: Run to verify they fail.** Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`.
- [ ] **Step 3: Implement** (Malay and Indonesian strings).
- [ ] **Step 4: Run to verify they pass.** Same command. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(editor): captions with SRT import and export`.

### Task 17: Transitions in the editor

**Files:**
- Create in `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/transitions/`:
  `TransitionsPanel.kt` and `TransitionGlyph.kt` (Compose-drawn pictograms).
- Modify `timeline/TimelineView.kt` (boundary markers), `EditorTool.kt` (TRANSITION),
  `EditorViewModel.kt`, `EditorScreen.kt` and `RecordingActions.kt`.
- Tests: `feature/editor/src/test/.../transitions/TransitionsPanelTest.kt`,
  `EditorTransitionsTest.kt` and `TimelineViewTest.kt`.

**Interfaces:**
- Consumes: Task 3 `transitionLimitUs`, `setTransition`, `setTransitionForAll`; Task 11
  `mainClipSpans`.
- Produces:
  - **View model and actions.**
    - `openTransition(clipId: String)` opens TRANSITION for the boundary before `clipId`. The
      selection is not saved.
    - `setTransition(clipId: String, transition: Transition?)`.
    - `applyTransitionToAll(transition: Transition?)`.
    - `previewTransition(clipId: String)` plays from 0.5 s before the boundary's overlap to 0.5 s
      after it, then pauses.
    - `EditorUiState.transitionPanel: TransitionPanelUi?`, with
      `data class TransitionPanelUi(val clipId: String, val current: Transition?, val limitUs: Long)`.
  - **Markers.**
    - A marker sits at each main boundary whose `transitionLimitUs ≥ Transition.MIN_US`: ◇ for
      none, ◆ for one.
    - Each is tagged `boundary_<clipId>` and labelled "Transition: <name or None>".
  - **The panel.**
    - A grid of None plus 21 tiles (tags `transition_<KIND>`), each drawn by `TransitionGlyph`
      with its name.
    - A duration slider from 0.1 s to `limitUs`, with the limit shown.
    - Apply to all.
    - Choosing a kind plays `previewTransition`.
- [ ] **Step 1: Write the failing tests**
  - `EditorTransitionsTest`:
    - `choosingAKindSetsItAtTheDefaultLength`;
    - `durationIsClampedToTheLimit`;
    - `applyToAllIsOneUndoStep`;
    - `previewPlaysAroundTheBoundaryThenPauses`;
    - `deletingANeighbourClosesThePanel`.
  - `TransitionsPanelTest`:
    - `showsNoneAndTwentyOneKinds`;
    - `tappingAKindCallsSet`;
    - `sliderShowsTheLimit`.
  - `TimelineViewTest`:
    - `markersOnlyWhereATransitionFits`;
    - `tappingAMarkerOpensTheTransition`.
- [ ] **Step 2: Run to verify they fail.** Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`.
- [ ] **Step 3: Implement** (Malay and Indonesian strings).
- [ ] **Step 4: Run to verify they pass.** Same command. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(editor): transitions between clips`.

### Task 18: Translations, docs, full verification, release 0.4.0

**Files:** every `values-ms`/`values-in` file touched, `README.md`, `app/build.gradle.kts`
(`versionName = "0.4.0"`), and the Phase 4 design doc where the build differs.

- [ ] **Step 1: Key parity.** Run `python3 -I /tmp/claude-0/s/682890313454/scratchpad/parity.py`.
  Recreate it if it is gone: it compares the keys in each module's `values`, `values-ms` and
  `values-in`. Expected: 0 problems.
  - Malay wording: Audio = Audio, Text = Teks, Captions = Sari kata, Transition = Peralihan,
    Sounds = Bunyi, Record = Rakam, Fade in/out = Pudar masuk/keluar.
  - Indonesian wording: Captions = Teks terjemahan, Transition = Transisi, Sounds = Suara,
    Record = Rekam, Fade in/out = Muncul/Memudar.
- [ ] **Step 2: Docs.** README gains "What Phase 4 (Part A) contains". The design doc is updated
  where the build differs.
- [ ] **Step 3: Full suite.**
  - `./gradlew --offline -q :core:model:test :core:common:test testDebugUnitTest` → 0 failures.
  - `./gradlew --offline -q lint` → no new issues.
  - `./gradlew --offline -q :app:assemblePreview` → `app-preview.apk` with versionName
    `0.4.0-preview`.
  - `:core:media:assembleDebugAndroidTest` → builds.
- [ ] **Step 4: Release.** Commit `docs: phase 4 part A readme and translations`, then push.
  Confirm CI is green on both jobs and `preview-latest` is build N of 0.4.0.
