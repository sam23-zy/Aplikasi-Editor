# FRAMEFLOW Studio Phase 2 — Core Video Editing Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn the Phase 1 project workspace into a real video editor: zoomable timeline, precise
playback, trim, split, duplicate, delete, reorder, speed, volume, crop/rotate/flip, photo duration,
aspect ratio, undo/redo and full screen, verified on real media in an emulator.

**Architecture:** Pure edit functions on `ProjectDocument` (core/model) are the only way content
changes; the editor view model applies them through the Phase 1 `ProjectSession` (autosave) and keeps
an in-memory `EditHistory`. `CompositionFactory` (core/media) renders every edit for the preview and,
in Phase 3, for export. The timeline is a custom Compose component driven by pure geometry.

**Tech Stack:** Kotlin 2.4.21, Compose (BOM 2026.12.00), Media3 1.11.1 (transformer, effect),
Coil 3.7.0, Hilt 2.61, Robolectric 4.18.1, AndroidX Test on an API 34 emulator in GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-22-frameflow-phase2-design.md` (brief:
`docs/superpowers/specs/2026-12-21-frameflow-product-brief.md`).

## Global Constraints

- Package `com.frameflow.studio`; minSdk 26, targetSdk 36, compileSdk 37.2 (Phase 1).
- Original media is never modified; every content change goes through `ProjectSession.edit`.
- No control that does nothing; a tool is offered only for a clip it applies to.
- Every new user-visible string exists in `values`, `values-ms` and `values-in`.
- All times are microseconds (`Long`); `MIN_CLIP_US = 100_000` (0.1 s) is the shortest clip.
- Speed 0.25..4 with pitch kept; volume 0..2; rotation 0/90/180/270 clockwise; crop normalized 0..1
  with each side ≥ 0.05; photo duration 0.1 s..10 min (`MAX_PHOTO_US = 600_000_000`).
- Render order: rotate → flip → crop → fit into canvas (preview capped at 720p as in Phase 1).
- UI uses the design system (`FrameflowTheme`, `Ff*` components, `FfIcons`); no new colours.
- Local build: `export ANDROID_HOME=/opt/android-sdk` and `./gradlew --offline -q …`; a step that
  adds a dependency runs once without `--offline`.
- Commits end with the session's Co-Authored-By and Claude-Session trailers.

## Review Focus

1. A 2-hour video or hundreds of clips: the timeline asks only for frames it shows, so it stays
   smooth (Task 5 `filmstripTiles_forAHugeClipStayFew`).
2. Undo removes the clip a panel is editing: the panel closes and nothing is applied to a missing
   clip (Task 6 `undoThatRemovesTheEditedClipClosesItsPanel`).
3. Speed on a photo, volume on a clip without sound: not offered, and ignored if called (Task 1
   `setClipSpeed_clampsAndIgnoresPhotos`, `setClipVolume_clampsAndIgnoresClipsWithoutSound`; Task 8
   `toolsMatchTheSelectedClip`).
4. A trim handle dragged past the media's end or past the other handle: clamped, never below 0.1 s
   (Task 1 `trimClip_clampsToMediaAndMinimumLength`).
5. Edits faster than the preview reloads (quick Split/Undo taps): the preview ends on the latest
   document (Task 6 `rapidEdits_leaveThePreviewOnTheLatestDocument`).

---

### Task 1: Clip transform, edits and file validation

**Files:**
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/ClipTransform.kt`
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/ClipEdits.kt`
- Modify: `core/model/.../Timeline.kt` (`Clip.transform`), `core/model/.../EditorState.kt`
- Modify: `core/data/src/main/kotlin/com/frameflow/studio/core/data/project/ProjectFileCodec.kt`
- Test: `core/model/src/test/.../ClipTransformTest.kt`, `core/model/src/test/.../ClipEditsTest.kt`,
  `core/data/src/test/.../project/ProjectFileCodecTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable data class CropRect(left: Float = 0f, top: Float = 0f, right: Float = 1f, bottom: Float = 1f)`
    with `val isFull`, `companion { val Full; const val MIN_SIDE = 0.05f }`.
  - `@Serializable data class ClipTransform(rotationDegrees: Int = 0, flipHorizontal: Boolean = false, flipVertical: Boolean = false, crop: CropRect = CropRect.Full)`
    with `val isIdentity`, `fun rotatedClockwise()`, `fun flippedHorizontally()`, `fun flippedVertically()`.
  - `Clip.transform: ClipTransform = ClipTransform()`; `EditorState.timelineDpPerSecond: Float = 0f`.
  - `enum class TrimEdge { START, END }`; `fun Clip.trimmedBy(edge: TrimEdge, deltaUs: Long, asset: MediaAsset): Clip`.
  - `ProjectDocument.` `trimClip(clipId, edge: TrimEdge, deltaUs: Long, nowMillis)`,
    `canSplit(clipId, atUs: Long): Boolean`, `splitClip(clipId, atUs, newId: String, nowMillis)`,
    `duplicateClip(clipId, newId, nowMillis)`, `moveClip(clipId, toIndex: Int, nowMillis)`,
    `setClipSpeed(clipId, speed: Float, nowMillis)`, `setClipVolume(clipId, volume: Float, nowMillis)`,
    `setClipTransform(clipId, transform: ClipTransform, nowMillis)`, `setCanvasAspect(ratio: AspectRatio, nowMillis)`
    — all return `ProjectDocument`; an unknown clip id, or an edit that does not apply, returns `this`.
  - Constants: `MIN_SPEED = 0.25f`, `MAX_SPEED = 4f`, `MAX_VOLUME = 2f`, `MAX_PHOTO_US = 600_000_000L`.

- [ ] **Step 1: Write the failing tests**

`ClipTransformTest` (quarter values keep floats exact):
```kotlin
@Test fun rotatedClockwise_turnsAndKeepsTheSamePartOfThePicture() {
    val t = ClipTransform(crop = CropRect(0f, 0.25f, 0.5f, 1f)).rotatedClockwise()
    assertEquals(ClipTransform(rotationDegrees = 90, crop = CropRect(0f, 0f, 0.75f, 0.5f)), t)
    assertEquals(ClipTransform(crop = CropRect(0f, 0.25f, 0.5f, 1f)), t.rotatedClockwise().rotatedClockwise().rotatedClockwise())
}
@Test fun rotatedClockwise_swapsTheFlips() =
    assertEquals(ClipTransform(rotationDegrees = 90, flipVertical = true), ClipTransform(flipHorizontal = true).rotatedClockwise())
@Test fun flippedHorizontally_mirrorsTheCrop() // (0, .25, .5, 1) -> (.5, .25, 1, 1), flag on; twice = original
@Test fun flippedVertically_mirrorsTheCrop()   // (0, .25, .5, 1) -> (0, 0, .5, .75)
@Test fun identity() // ClipTransform().isIdentity; any rotation, flip or non-full crop is not
```
`ClipEditsTest` (fixtures from `TestFixtures.kt`; a video asset with `hasAudio = true` unless named):
- `trimClip_movesTheEdgeAndRepacksTheMainTrack` — video 10 s + photo 3 s; START +2 s → source 2..10 s, starts `[0, 8 s]`.
- `trimClip_clampsToMediaAndMinimumLength` — END +5 s on an untrimmed clip keeps `sourceEndUs == 10 s`; START +100 s and END −100 s each leave `durationUs == MIN_CLIP_US`.
- `trimClip_honoursSpeed` — speed 2: END −1 s of timeline moves `sourceEndUs` by −2 s.
- `trimClip_changesAPhotosDuration` — photo 3 s: END +2 s → 5 s; START +1 s → 2 s with `sourceStartUs == 0`; END +1 h → `MAX_PHOTO_US`.
- `splitClip_makesTwoClipsThatPlayTheSameMedia` — 10 s video, split at 4 s → sources `0..4 s` and `4..10 s`, ids `["c1", "new"]`, same total length, speed/volume/transform copied.
- `splitClip_honoursSpeedAndClipStart` — second clip starting at 3 s, speed 2, source 0..8 s: split at 4 s → source split 2 s.
- `splitClip_refusesWithinATenthOfASecondOfAnEdge` — `canSplit` false at start+50 ms and end−50 ms; `splitClip` returns the same instance.
- `splitClip_splitsAPhoto` — 3 s photo at 1 s → durations `[1 s, 2 s]`, both `sourceStartUs == 0`.
- `duplicateClip_insertsACopyAfterTheOriginal`; `moveClip_reordersAndRepacks` (`[a,b,c]`, a→2 gives `[b,c,a]`; index clamped).
- `setClipSpeed_clampsAndIgnoresPhotos` (8 → 4, 0.1 → 0.25, photo unchanged).
- `setClipVolume_clampsAndIgnoresClipsWithoutSound` (3 → 2, −1 → 0; video with `hasAudio = false` and photo unchanged).
- `setClipTransform_appliesToVisualClips`; `setCanvasAspect_changesOnlyTheAspect`.
- `editsOfAnUnknownClipChangeNothing` — every edit with id `"missing"` returns the same instance (`assertSame`); every real edit sets `updatedAtMillis`.

`ProjectFileCodecTest.decode_rejectsDamagedProjectsTheEditorCannotOpen` gains cases: rotation 45;
crop left ≥ right; crop side 0.04; crop outside 0..1; speed 0.2 and 5; volume 2.5 and −0.1.
New `decode_acceptsTransformedClips` — rotation 270, both flips, crop (0.25, 0.25, 0.75, 0.75),
speed 0.25 and 4, volume 0 and 2.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew --offline -q :core:model:test :core:data:testDebugUnitTest`
Expected: compilation fails on the new names.

- [ ] **Step 3: Implement** the types and edits above. `trimClip` and the timeline-drag preview share
`Clip.trimmedBy`; edits on the main track repack it (`Track.packed()`); `splitClip` computes the
source point as `sourceStartUs + ((atUs - startUs) * speed).toLong()`. Validation goes into
`ProjectFileCodec.canBeOpened`.

- [ ] **Step 4: Run to verify they pass** — same command; Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `feat(model): clip transform and timeline edits`.

### Task 2: Composition renders speed, volume, rotate, flip, crop

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/preview/ClipEffects.kt`
- Modify: `core/media/.../preview/CompositionFactory.kt`
- Test: `core/media/src/test/.../preview/ClipEffectsTest.kt`, `CompositionFactoryTest.kt`

**Interfaces:**
- Consumes: Task 1 `ClipTransform`, `CropRect`.
- Produces: `internal data class NdcRect(left, right, bottom, top: Float)`; `internal fun CropRect.toNdc(): NdcRect`;
  `internal fun ClipTransform.videoEffects(): List<Effect>`; `internal class ConstantSpeedProvider(val speed: Float) : SpeedProvider`;
  `internal fun volumeProcessors(volume: Float): List<AudioProcessor>`. `CompositionFactory.build` keeps its signature.

- [ ] **Step 1: Write the failing tests**
```kotlin
@Test fun toNdc_convertsAYDownRectToMedia3Coordinates() =
    assertEquals(NdcRect(left = -1f, right = 0f, bottom = -1f, top = 0.5f), CropRect(0f, 0.25f, 0.5f, 1f).toNdc())
@Test fun videoEffects_areRotateThenFlipThenCrop() // ClipTransform(90, flipHorizontal = true, crop = (0,0,.5,1)):
    // [ScaleAndRotate(rotationDegrees = 270f), ScaleAndRotate(scaleX = -1f, scaleY = 1f), Crop]
@Test fun identityTransform_hasNoVideoEffects()
@Test fun build_appliesSpeedWithPitchKept() // speedParameters.speedProvider.getSpeed(0) == 2f, shouldMaintainPitch, getPresentationDurationUs() == clip.durationUs ± 1
@Test fun build_addsGainOnlyWhenVolumeIsNotOne() // 0.5 -> one GainProcessor; 1 -> none
@Test fun build_fitsIntoTheCanvasAfterTheClipEffects() // last video effect is Presentation
```
- [ ] **Step 2:** `./gradlew --offline -q :core:media:testDebugUnitTest` — Expected: fails to compile.
- [ ] **Step 3: Implement.** Rotation passes `(360 - rotationDegrees) % 360` (Media3 turns
  counter-clockwise); identity steps are omitted; `Crop(ndc.left, ndc.right, ndc.bottom, ndc.top)`;
  video clips get `setSpeed(SpeedParameters(ConstantSpeedProvider(speed), true))` when speed ≠ 1;
  volume ≠ 1 adds `GainProcessor(DefaultGainProvider.Builder(volume).build())`.
- [ ] **Step 4:** same command — Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `feat(media): render speed, volume, rotation, flips and crop`.

### Task 3: Real media tests on an Android emulator

**Files:**
- Modify: `gradle/libs.versions.toml` (`androidx-test-runner`), `core/media/build.gradle.kts`
  (`androidTestImplementation`), the library convention (`testInstrumentationRunner` if missing)
- Create: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/TestMedia.kt`,
  `DeviceMedia.kt`, `CompositionDeviceTest.kt`, `PreviewDeviceTest.kt`
- Modify: `.github/workflows/android.yml` (job `media-tests`)

**Interfaces:**
- Consumes: Task 2 `CompositionFactory`, Phase 1 `ProjectPreviewPlayer`, `AndroidMediaProbe`.
- Produces (androidTest only): `TestMedia.twoColourVideo(context): MediaAsset` — 320×240, 30 fps,
  2 s, left half `#FF0000`, right half `#0000FF`, 1 kHz sine at half scale, mono 44.1 kHz, made once
  per run with Transformer (image sequence + WAV sequence) and probed by `AndroidMediaProbe`;
  `DeviceMedia.export(context, composition): File`, `durationUs(file)`, `frameAt(file, timeUs): Bitmap`,
  `audioRms(file): Double` (0..1).

- [ ] **Step 1: Write the device tests** (`CompositionDeviceTest`, canvas 4:3 at 480p = 640×480):
  `trimmedClipExportsAtItsTrimmedLength` (0.5..1.5 s → 1.0 s ± 50 ms);
  `splitClipsKeepTheOriginalLength` (2.0 s ± 70 ms); `doubleSpeedHalvesTheLength` (1.0 s ± 100 ms);
  `halfSpeedDoublesTheLength` (4.0 s ± 100 ms); `flipHorizontalSwapsTheColours` (frame at 0.5 s:
  blue at x = 25 %, red at 75 %); `cropToTheLeftHalfShowsOnlyRed` (centre red, x = 5 % black
  letterbox); `rotatingClockwisePutsTheLeftHalfOnTop` (red at y = 25 %, blue at y = 75 %, x = 5 %
  black); `silentVolumeRemovesTheSound` (RMS < 0.01, at volume 1 > 0.1).
  `PreviewDeviceTest.previewReachesReadyAndPlays` — surface from an `ImageReader`; READY within
  10 s; after `play()` and 1 s, position > 200 ms.
- [ ] **Step 2: Wire CI.** Job `media-tests` on `ubuntu-latest`: checkout, JDK 21, Gradle, SDK
  packages, KVM udev rule, `reactivecircus/android-emulator-runner@v2` (api-level 34, x86_64,
  google_apis, `-no-window -gpu swiftshader_indirect -no-snapshot -noaudio -no-boot-anim`), script
  `./gradlew :core:media:connectedDebugAndroidTest --stacktrace`.
- [ ] **Step 3: Compile locally** — `./gradlew -q :core:media:assembleDebugAndroidTest` (online
  once for the new dependency) — Expected: BUILD SUCCESSFUL.
- [ ] **Step 4: Commit and push;** watch the `media-tests` job — Expected: all device tests pass.
  A failure is debugged from the job log (systematic-debugging), fixed, pushed again.
- [ ] **Step 5: Commit** — `test(media): real export and preview checks on an emulator`.

### Task 4: Filmstrip frames

**Files:**
- Create: `core/media/.../thumbnail/VideoFrameRequest.kt`, `core/media/.../thumbnail/VideoFrameFetcher.kt`
- Modify: `app/src/main/kotlin/com/frameflow/studio/FrameflowApplication.kt` (register fetcher + keyer)
- Test: `core/media/src/test/.../thumbnail/VideoFrameFetcherTest.kt`,
  `core/media/src/androidTest/.../device/VideoFrameDeviceTest.kt`

**Interfaces:**
- Produces: `data class VideoFrameRequest(val uri: String, val timeUs: Long, val widthPx: Int, val heightPx: Int)`;
  `class VideoFrameFetcher { class Factory(context: Context) : Fetcher.Factory<VideoFrameRequest>; class Key : Keyer<VideoFrameRequest> }`.

- [ ] **Step 1: Tests.** `key_namesTheMediaTimeAndSize` — `"frame:content://v@1000000:96x54"`.
  Device: `frameIsUprightAndScaled` — frame at 0.5 s of the test video is ≤ 96 px wide, red on the
  left, blue on the right.
- [ ] **Step 2:** run `:core:media:testDebugUnitTest` — Expected: compile failure.
- [ ] **Step 3: Implement** with `MediaMetadataRetriever` (`getScaledFrameAtTime(…, OPTION_CLOSEST_SYNC, w, h)`
  on API 27+, `getFrameAtTime` + `Bitmap.createScaledBitmap` on 26), always `release()`d; result is a
  `BitmapImage` with `DataSource.DISK`.
- [ ] **Step 4:** unit tests pass; device test passes in CI.
- [ ] **Step 5: Commit** — `feat(media): video frames for the timeline filmstrip`.

### Task 5: Timeline geometry

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/timeline/TimelineGeometry.kt`
- Test: `feature/editor/src/test/.../timeline/TimelineGeometryTest.kt`

**Interfaces:**
- Produces:
```kotlin
internal data class TimelineScale(val pxPerSecond: Float) {
    fun toPx(us: Long): Float; fun toUs(px: Float): Long; fun zoomedBy(factor: Float): TimelineScale
    companion object { const val MIN_PX_PER_SECOND = 8f; const val MAX_PX_PER_SECOND = 2000f
        const val DEFAULT_PX_PER_SECOND = 100f; fun fitting(durationUs: Long, widthPx: Float): TimelineScale }
}
internal fun snapToPlayhead(timeUs: Long, playheadUs: Long, scale: TimelineScale, thresholdPx: Float): Long
internal fun dropIndex(clips: List<Clip>, draggedIndex: Int, dragCentreUs: Long): Int
internal fun rulerStepUs(scale: TimelineScale, minSpacingPx: Float): Long
internal data class FrameTile(val index: Int, val startPx: Float, val widthPx: Float, val sourceTimeUs: Long)
internal fun filmstripTiles(clip: Clip, scale: TimelineScale, tileWidthPx: Float, visibleFromPx: Float, visibleToPx: Float): List<FrameTile>
```
- [ ] **Step 1: Tests.** `scale_convertsBothWays` (100 px/s: 1.5 s ↔ 150 px);
  `zoom_isClamped` (1000×10 → 2000; 10×0.1 → 8); `fitting_showsTheWholeProjectIn80Percent`
  (10 s in 1000 px → 80 px/s; 0 s → 100); `snap_pullsAnEdgeToThePlayheadWithinTheThreshold`
  (playhead 5 s, 100 px/s, 8 px: 5.05 s → 5 s; 5.1 s unchanged); `dropIndex_usesClipMidpoints`
  (three 2 s clips: a at 3.5 s → 1, at 5.5 s → 2; c at 0.5 s → 0); `rulerStep_keepsLabelsApart`
  (100 px/s & 60 px → 1 s; 10 px/s → 10 s; steps 0.1, 0.2, 0.5, 1, 2, 5, 10, 15, 30, 60, 120, 300, 600 s);
  `filmstripTiles_coverOnlyTheVisiblePart` (10 s clip, 100 px/s, 50 px tiles, visible 200..400 →
  indices 4..7, tile 4 source time 2.2 s: mid-tile time floored to 100 ms, × speed + sourceStart);
  `filmstripTiles_forAHugeClipStayFew` (2 h clip at 2000 px/s, 1080 px visible → ≤ 23 tiles).
- [ ] **Step 2:** `./gradlew --offline -q :feature:editor:testDebugUnitTest` — Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4:** same — Expected: pass.
- [ ] **Step 5: Commit** — `feat(editor): timeline geometry`.

### Task 6: Editor view model — edits, undo/redo, navigation

**Files:**
- Create: `feature/editor/.../EditHistory.kt`, `feature/editor/.../EditorTool.kt`
- Modify: `feature/editor/.../EditorViewModel.kt`, `core/model/.../TimeFormat.kt`
- Test: `feature/editor/src/test/.../EditHistoryTest.kt`, `EditorViewModelTest.kt`,
  `core/model/src/test/.../TimeFormatTest.kt`

**Interfaces:**
- Consumes: Task 1 edits, Task 5 nothing (UI only).
- Produces:
  - `class EditHistory(limit: Int = 100) { val canUndo: Boolean; val canRedo: Boolean; fun record(before: ProjectDocument); fun undo(current: ProjectDocument): ProjectDocument?; fun redo(current: ProjectDocument): ProjectDocument?; fun clear() }`
  - `enum class EditorTool { SPEED, VOLUME, CROP, DURATION, RATIO }`
  - `data class ClipUi(val clip: Clip, val asset: MediaAsset, val offline: Boolean)` keeping the
    Phase 1 getters (`id`, `assetId`, `uri`, `kind`, `durationUs`, `rotationDegrees`) plus
    `startUs`, `hasSound` (video with audio).
  - `EditorUiState` adds `canUndo`, `canRedo`, `canSplit`, `tool: EditorTool?`, `playheadUs`,
    `durationUs`, `timelineDpPerSecond`, `defaultPhotoDurationUs`.
  - `EditorViewModel`: `split()`, `trim(clipId, edge, deltaUs)`, `duplicate(clipId)`, `move(clipId, toIndex)`,
    `setSpeed(clipId, speed)`, `setVolume(clipId, volume)`, `setTransform(clipId, transform)`,
    `setPhotoDuration(clipId, durationUs)`, `setAspect(ratio)`, `undo()`, `redo()`, `stepFrame(direction: Int)`,
    `goTo(text: String): Boolean`, `scrubTo(positionUs)`, `endScrub()`, `setTimelineZoom(dpPerSecond)`,
    `openTool(tool: EditorTool?)`. Phase 1 `undoRemove()` becomes `undo()`.
  - `TimeFormat.parse(text: String, fps: Int): Long?` — `mm:ss:ff`, `h:mm:ss:ff`, `m:ss`, or
    seconds (`12.5`); frames ≥ fps, negatives and junk → null; result on a frame boundary.
- [ ] **Step 1: Tests.** EditHistory: undo/redo order, limit drops the oldest, record clears redo.
  TimeFormat: `"00:02:15"` at 30 fps → 2.5 s; `"1:02"` → 62 s; `"12.5"` → 12.5 s; `"00:01:30"` → null.
  View model: `split_cutsTheSelectedClipAtThePlayhead` (right half selected),
  `split_withoutSelection_cutsTheClipUnderThePlayhead`, `canSplit_isFalseNearAnEdge`,
  `undoAndRedo_walkThroughEdits`, `aNewEditClearsRedo`, `trim_isOneUndoStep`,
  `speedAndVolume_applyToTheClip`, `speedOnAPhoto_isIgnored`, `undoThatRemovesTheEditedClipClosesItsPanel`,
  `stepFrame_movesOneFrameAtTheProjectRate` (30 fps, 1 s → 1 033 333 µs, back → 966 667 µs),
  `goTo_seeksToTheParsedFrame` (invalid → false, no seek), `rapidEdits_leaveThePreviewOnTheLatestDocument`,
  `zoom_isSavedWithTheProject`, `restoringAVersion_clearsHistory`.
- [ ] **Step 2:** `./gradlew --offline -q :core:model:test :feature:editor:testDebugUnitTest` — Expected: failures.
- [ ] **Step 3: Implement.** Every content edit goes through one private `applyEdit(transform)` that
  records history and calls `session.edit`; scrubbing pauses playback; frame step uses
  `round((frame ± 1) × 1e6 / fps)`.
- [ ] **Step 4:** same — Expected: pass, existing editor tests updated for `ClipUi`.
- [ ] **Step 5: Commit** — `feat(editor): edits, undo and redo, frame stepping`.

### Task 7: Timeline component

**Files:**
- Create: `feature/editor/.../timeline/TimelineView.kt`
- Test: `feature/editor/src/test/.../timeline/TimelineViewTest.kt`

**Interfaces:**
- Consumes: Task 5 geometry, Task 4 `VideoFrameRequest`, Phase 1 `ThumbnailRequest`, Task 6 `ClipUi`.
- Produces:
```kotlin
@Composable internal fun TimelineView(
    clips: List<ClipUi>, selectedClipId: String?, playheadUs: Long, durationUs: Long, dpPerSecond: Float,
    onScrub: (Long) -> Unit, onScrubEnd: () -> Unit, onZoom: (Float) -> Unit, onSelect: (String?) -> Unit,
    onTrim: (String, TrimEdge, Long) -> Unit, onMove: (String, Int) -> Unit, onAddMedia: () -> Unit,
    modifier: Modifier = Modifier,
)
```
  Test tags: `timeline`, `timeline_clip_<id>`, `trim_start_<id>`, `trim_end_<id>`, `timeline_add`.
- [ ] **Step 1: Tests** (Robolectric, density 1): `tappingAClipSelectsIt_andAgainDeselects`;
  `draggingTheTrackScrubs` (100 dp/s, swipe left 100 px → `onScrub(playhead + 1 s)`);
  `draggingTheEndHandleTrims` (+50 px → `onTrim(id, END, 500_000)`); `aHandleNearThePlayheadSnaps`;
  `longPressAndDragReorders` (→ `onMove(a, 1)`); `pinchZoomsIn` (`onZoom` > start);
  `addButtonOpensTheGallery`.
- [ ] **Step 2:** run `:feature:editor:testDebugUnitTest` — Expected: compile failure.
- [ ] **Step 3: Implement.** Playhead fixed at the centre; content offset `centre − toPx(playheadUs)`;
  only `filmstripTiles` in view are composed; trim shows `Clip.trimmedBy` live and reports on release.
- [ ] **Step 4:** pass. **Step 5: Commit** — `feat(editor): zoomable timeline with trim and reorder`.

### Task 8: Editor screen — transport, undo/redo, tools, panels, full screen

**Files:**
- Create: `feature/editor/.../EditorToolbar.kt`, `ToolPanels.kt`, `GoToTimeDialog.kt`, `FullScreenPreview.kt`
- Modify: `EditorScreen.kt`, `PreviewSurface.kt`; delete `ClipStrip.kt`; `res/values/strings.xml`
- Test: `EditorContentTest.kt` (updated), `ToolPanelsTest.kt`

**Interfaces:** Consumes Task 6 view model and Task 7 timeline. Tool row tags `tool_<name>`.
- [ ] **Step 1: Tests.** `toolsMatchTheSelectedClip` (video with sound: Split, Speed, Volume, Crop,
  Duplicate, Delete; photo: Split, Duration, Crop, Duplicate, Delete; video without sound: no Volume;
  offline: Relink, Delete; nothing selected: Add media, Ratio); `speedPresetsAndReset` (2× →
  `setSpeed(id, 2f)`, Reset → 1f, new length shown); `volumeMuteAndReset`;
  `durationResetUsesTheSettingsDefault`; `ratioSetsTheProjectAspect`; `undoRedoFollowTheHistory`;
  `frameStepButtons`; `goToTimeAcceptsATimecode_andExplainsABadOne`; `fullScreenOpensAndBackCloses`.
- [ ] **Step 2:** run — fails. **Step 3: Implement.** Sliders commit in `onValueChangeFinished`.
- [ ] **Step 4:** pass. **Step 5: Commit** — `feat(editor): tools, panels, undo and redo, full screen`.

### Task 9: Crop editor

**Files:**
- Create: `feature/editor/.../crop/CropGeometry.kt`, `feature/editor/.../crop/CropEditor.kt`
- Test: `crop/CropGeometryTest.kt`, `crop/CropEditorTest.kt`

**Interfaces:**
- Produces: `internal enum class CropAspect(val ratio: AspectRatio?) { FREE, ORIGINAL, R9x16, R16x9, R1x1, R4x5 }`;
  `internal enum class CropHandle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }`;
  `CropRect.moved(dx, dy)`, `CropRect.resized(handle, dx, dy, frameAspect: Float, lockedAspect: Float?)`,
  `centeredCrop(frameAspect: Float, targetAspect: Float): CropRect`.
- [ ] **Step 1: Tests.** `centeredCrop_isTheLargestCentredRect` (16:9 frame, 1:1 → (7/32, 0, 25/32, 1));
  `moved_staysInsideTheFrame`; `resized_keepsAMinimumSide`; `resized_withALockKeepsTheShape`;
  UI: `resetRestoresTheFullFrame`, `rotateTurnsClockwise`, `aspectPresetCentresACrop`, `doneCommitsOnce`.
- [ ] **Step 2–4:** fail, implement (still frame from `VideoFrameRequest`/`ThumbnailRequest` shown
  with the clip's rotation and flips), pass. **Step 5: Commit** — `feat(editor): crop, rotate and flip`.

### Task 10: Home quick tools Trim and Speed

**Files:** `feature/home/.../HomeTools.kt`, `HomeScreen.kt`, `navigation/HomeNavigation.kt`;
`feature/gallery/.../GalleryMode.kt`, gallery view model and navigation; `feature/editor/.../navigation/EditorNavigation.kt`;
`app/.../navigation/FrameflowNavHost.kt`. Tests in each module.

**Interfaces:** `GalleryMode.QUICK_TRIM` and `QUICK_SPEED` (`setOf(VIDEO)`, max 1, create a video
project); `enum class EditorStartTool { TRIM, SPEED }`; `EditorRoute(projectId, importSkipped, startTool: EditorStartTool? = null)`;
`homeScreen(onQuickTool: (HomeQuickTool) -> Unit, …)`; gallery `onOpenEditor(projectId, skipped, mode)`.
- [ ] **Step 1: Tests.** Home: Trim and Speed are available and call `onQuickTool`; gallery: quick
  modes pick one video and create a project; editor: `startTool = TRIM` selects the first clip,
  `SPEED` also opens the Speed panel; app: Home → gallery in the matching mode.
- [ ] **Step 2–4:** fail, implement, pass. **Step 5: Commit** — `feat(home): trim and speed quick tools`.

### Task 11: Translations, docs, full verification, release

- [ ] **Step 1:** `values-ms` and `values-in` for every new string; key parity check (same script as Phase 1 T17).
- [ ] **Step 2:** README "What Phase 2 contains"; design doc matches what was built.
- [ ] **Step 3:** `./gradlew --offline -q :core:model:test :core:common:test testDebugUnitTest` —
  Expected: all pass; `./gradlew --offline -q lint` (Phase 1 baseline) — no new errors;
  `./gradlew --offline -q :app:assemblePreview` — APK builds.
- [ ] **Step 4:** push; CI `build` and `media-tests` green; `preview-latest` holds the new build.
- [ ] **Step 5: Commit** — `docs: phase 2 readme and translations`.
