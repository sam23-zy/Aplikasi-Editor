# FRAMEFLOW Studio Phase 4 Part B — Overlays, Keyframes, Effects, Freeze, Reverse and Photo Additions Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Put photos and videos over the picture on up to three overlay tracks, and move overlays,
titles and main clips over time with keyframes (the Transform tool for main clips). Key, mask and
add effects to clips; freeze a frame; reverse a clip. Give photos text, a border, effects and
perspective. Preview and export render all of it from one plan, verified on real media in the CI
emulator. Release 0.4.1.

**Architecture:**
- **Model.** New fields, each with a default so Part A files open unchanged:
  - clips: a placement, keyframes, up to three effects, a chroma key and a mask (overlays only),
    and the source a reversed copy came from;
  - titles: keyframes;
  - photos: texts, a border, effects and perspective.
- **Plan.** `RenderPlanner` adds a layer for each visible overlay track, above the transition and
  main layers, top track first. A project with an overlay is layered.
- **Picture chain.** Each piece's effects run in the spec's order:
  rotate/flip/crop → colour → effects → chroma key and mask → fit → placement → transition finish.
  - Placement is one per-frame matrix: the item's keyframed placement at the frame's time.
  - The compositor keeps Part A's transition motion and gives overlays their opacity.
  - A fitted overlay's letterbox is transparent, so only its picture covers the layers beneath.
- **Shaders.** Effects, key and mask are GLSL ES 1.00 assets. One `EffectProgram` per kind draws
  both the Media3 effect and the photo renderer's pass, so video and photos share each look.
- **New engines.**
  - Freeze takes the exact frame with `MediaMetadataRetriever` and saves a PNG.
  - Reverse is our own engine. A pure `ReversePlan` lists decode passes over groups of pictures.
    MediaCodec decodes into GL textures, and H.264 is encoded from them last first. The sound is
    reversed as PCM and encoded to AAC.
- **Editor.**
  - Overlays are picked in the gallery's single-pick mode and move on the stage like titles.
  - A ◆ button by the transport adds and removes keyframes; diamonds on the selected item seek to
    them.
  - New panels: Opacity, Chroma key, Mask, Effects and Transform.
  - Freeze and Reverse run from the tool row with progress.

**Tech Stack:** Kotlin 2.4.21, Compose (BOM 2026.12.00), Media3 1.11.1 (transformer, effect,
`GlMatrixTransformation`, `BaseGlShaderProgram`, `DefaultVideoCompositor`), MediaCodec,
MediaMuxer, EGL14/GLES20, `MediaMetadataRetriever`, Hilt 2.61, Robolectric 4.18.1, AndroidX Test
on the API 34 emulator in GitHub Actions, `glslangValidator`.

**Spec:** `docs/superpowers/specs/2026-12-22-frameflow-phase4-design.md`, Part B of §17 (§3, §4,
§10–§16). Part A's plan and decisions are `docs/superpowers/plans/2026-12-22-frameflow-phase4a.md`
and `…-phase4a-decisions.md`. The brief is `docs/superpowers/specs/2026-12-21-frameflow-product-brief.md`.

## Global Constraints

**Platform and media**
- Package `com.frameflow.studio`; minSdk 26, targetSdk 36, compileSdk 37.2. `versionName` becomes
  `0.4.1` in Task 17.
- Originals are never modified. Freeze stills and reversed copies are project media in
  `filesDir/projects/<id>/media/`, under the URI `ff-project:<file name>`. They are copied with the
  project, deleted with it, and never deleted while it exists (spec §14).
- Preview and export render the same `RenderPlan` with the same effect chain.
- Effect order (spec §4): rotate/flip/crop → colour → effects → chroma key and mask → fit →
  placement → finish.
- HDR clips are tone-mapped to SDR before effects (Part A). Reverse refuses HDR sources with a
  reason rather than shift their colours.
- Reverse output (spec §11):
  - the source's stored size, or the largest the device's AVC encoder makes within it, at most
    3840×2160;
  - H.264 at a bitrate at least the source's, as far as the encoder allows;
  - AAC-LC at 192 kb/s;
  - the source's rotation, kept as the file's orientation.

**Timeline rules**
- Items keep their project times; main-track edits move nothing on other tracks (Part A).
- Overlay lanes: the top lane is drawn on top. A hidden overlay lane draws nothing and plays
  nothing.
- Keyframes are in content time: the source position for video, and the time since the item's
  start for photos and titles (spec §16).
- A keyframe is at the playhead when it is within 20 ms of it in timeline time.
- Split, Freeze and Reverse are not offered while the playhead is inside a transition overlap
  (`Track.ownPart`), as spec §16 says.

**Limits** (spec §14)
- 3 effects per clip, of distinct kinds. 50 keyframes per item. Reverse: 60 s of trimmed source.
- Overlay tracks: 3 (Part A). Photo texts: 20, as image layers. Border: 0–20% of the shorter side.
  Perspective: −1..1 each way.
- Reverse holds at most 128 MiB of decoded frames.

**Behaviour**
- Every committed gesture or panel choice is one undo step.
- Long work shows progress: Freeze a spinner, Reverse a percentage with Cancel. A failure says why
  and leaves the document as it was.
- No control does nothing: a tool appears in the task that makes it work.
- Every new user-visible string exists in `values`, `values-ms` and `values-in`. New controls carry
  TalkBack labels.
- UI uses the design system (`FrameflowTheme`, `Ff*`, `FfIcons`), with no new colours.

**Code and build**
- New icons come from Material Symbols Rounded 300 through
  `tools/icons/convert_material_symbols.py` (listed in `tools/icons/icons.txt`).
- Shaders live in `core/media/src/main/assets/shaders/` as GLSL ES 1.00 (`frameflow_*.frag`) and
  pass `glslangValidator <file>` before commit.
- Media3 facts this plan relies on, pinned by Part A's device tests:
  - effects, compositor callbacks and overlays see composition time;
  - input 0 (the clock) is on top, then the inputs in index order;
  - preview gap frames are opaque black;
  - a fitted frame's letterbox is transparent.
- Local build: `cd /home/user/Aplikasi-Editor && export ANDROID_HOME=/opt/android-sdk`, then
  `./gradlew --offline -q …`.
- Device tests run in CI (`media-tests`). Push after Tasks 4, 6 and 8, and read their results
  before the tasks that build on them.
- Commits end with the session's Co-Authored-By and Claude-Session trailers. No model names in
  commits or code.

## Review Focus

1. **Keyframes through edits.**
   - Inputs: split, a trim of a photo's or title's start, a speed change, duplicate, and reverse
     and restore of an item with keyframes.
   - Expected: the motion stays where it was in the picture, with no jump at a cut.
   - Tests: Task 2 `split_keepsTheMotionOnBothSides`, `trimStart_keepsPhotoKeyframesInPlace`,
     `speed_keepsVideoKeyframesOnTheirFrames`; Task 3 `reverse_mapsKeyframesOntoTheCopy`,
     `restore_mapsTheTrimBackToTheOriginal`.
2. **Sources Reverse meets in the wild.**
   - Inputs: B-frames (presentation order differs from decode order), a trim that starts between
     sync frames, a group of pictures longer than the frame budget, a phone video recorded
     sideways, a video without sound, a size the encoder cannot make, an HDR clip.
   - Expected: every frame once, last first; orientation kept; no sound track when there was none;
     the size reduced to what the encoder makes; HDR refused with a reason.
   - Tests: Task 8 `passes_sortBFrameTimes`, `passes_startBetweenSyncFramesSeeksEarlier`,
     `passes_splitALongGroupWithinTheBudget`, `outputSize_fitsTheEncoder`,
     `ReverseDeviceTest.sidewaysSourceKeepsItsOrientation`,
     `ReverseDeviceTest.sourceWithoutSoundGivesNoSoundTrack`.
3. **Cancel and failure leave nothing behind.**
   - Inputs: Cancel during Reverse; Reverse failing midway; Freeze on a frame the retriever cannot
     read.
   - Expected: no half-written copy under its final name, the clip unchanged, and a message.
   - Tests: Task 8 `ReverseDeviceTest.cancelLeavesNoFile`; Task 14 `cancelReverse_keepsTheClip`,
     `failedFreeze_saysSoAndChangesNothing`.
4. **Old and hand-edited files.**
   - Inputs: a Part A file; files with 51 keyframes, unsorted keyframes, four effects, one kind
     twice, a time-only effect on a photo, a chroma key on a main clip, a NaN mask, or a reverse
     source naming a missing asset.
   - Expected: the Part A file opens; the others are refused as invalid, never a crash.
   - Tests: Task 1's codec tests.
5. **Overlays at the edges.**
   - Inputs: an overlay past the project end, an offline overlay, a hidden overlay lane, an
     overlay narrower than the frame, an overlay being moved.
   - Expected:
     - cut at the end;
     - offline draws no box;
     - a hidden lane draws nothing and is silent;
     - the letterbox shows the layers beneath;
     - a moving overlay is left out of the preview until release.
   - Tests: Task 4 `plan_cutsAnOverlayAtTheEnd`, `plan_offlineOverlayLeavesAGap`,
     `plan_hiddenOverlayLaneIsNoLayer`, `plan_leavesOutAnExcludedOverlay`,
     `OverlayDeviceTest.letterboxShowsTheMainLayer`.

---

### Task 1: Model additions and file validation

**Files:**
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/Keyframes.kt`
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/Effects.kt`
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/Keying.kt`
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/Timeline.kt` (`Clip`)
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/TextClip.kt` (`TextClip`)
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/PhotoEdit.kt`
- Modify: `core/data/src/main/kotlin/com/frameflow/studio/core/data/project/ProjectFileCodec.kt`
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/PartBModelTest.kt`
- Test: `core/data/src/test/kotlin/com/frameflow/studio/core/data/project/ProjectFileCodecTest.kt`

**Interfaces:**
- Produces (all `@Serializable`, every new field defaulted):

```kotlin
enum class Easing { SMOOTH, LINEAR }
data class Keyframe(val atUs: Long, val placement: LayerPlacement, val easing: Easing = Easing.SMOOTH)
const val MAX_KEYFRAMES = 50
/** At most MAX_KEYFRAMES; times ≥ 0 and strictly increasing; placements valid. */
val List<Keyframe>.areValidKeyframes: Boolean

enum class EffectKind(val forPhotos: Boolean) {
    BLUR(true), GLOW(true), GLITCH(false), VHS(true), FILM(true),
    RETRO(true), LIGHT_LEAK(true), SHAKE(false), WAVE(false), NOISE_REDUCTION(true),
}
data class EffectChoice(val kind: EffectKind, val intensity: Float = DEFAULT_INTENSITY) {
    val isValid: Boolean // intensity finite, in 0..1
    companion object { const val DEFAULT_INTENSITY = 0.5f }
}
const val MAX_EFFECTS = 3
/** At most MAX_EFFECTS, of distinct kinds, each valid; on a photo only kinds that are forPhotos. */
fun List<EffectChoice>.areValidEffects(forPhoto: Boolean): Boolean

data class ChromaKey(
    val colorArgb: Int = DEFAULT_COLOR,
    val strength: Float = 0.4f,
    val softness: Float = 0.2f,
    val spill: Float = 0.5f,
) {
    val isValid: Boolean // strength, softness and spill finite, in 0..1
    companion object { const val DEFAULT_COLOR = 0xFF00B140.toInt() }
}
enum class MaskShape { LINEAR, MIRROR, CIRCLE, RECTANGLE }
/** In fractions of the overlay's own picture (after crop and turns). */
data class LayerMask(
    val shape: MaskShape,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val width: Float = 0.5f,
    val height: Float = 0.5f,
    val rotationDegrees: Float = 0f,
    val feather: Float = 0.05f,
    val roundness: Float = 0f,
    val invert: Boolean = false,
) {
    // All finite; centre in 0..1; width and height in MIN_SIZE..MAX_SIZE;
    // rotation in −180..180; feather and roundness in 0..1.
    val isValid: Boolean
    companion object { const val MIN_SIZE = 0.02f; const val MAX_SIZE = 2f }
}
/** What a reversed clip showed before Reverse: its asset and trimmed source range. */
data class ReverseSource(val assetId: String, val sourceStartUs: Long, val sourceEndUs: Long)

// Clip gains, after transitionIn:
//   val placement: LayerPlacement = LayerPlacement(), val keyframes: List<Keyframe> = emptyList(),
//   val effects: List<EffectChoice> = emptyList(), val chromaKey: ChromaKey? = null,
//   val mask: LayerMask? = null, val reversedFrom: ReverseSource? = null
// TextClip gains: val keyframes: List<Keyframe> = emptyList(). isValidFor(kind) also requires
//   areValidKeyframes, and none at all on a CAPTIONS cue.
// PhotoEdit gains: val texts: List<PhotoText> = emptyList(), val border: PhotoBorder? = null,
//   val effects: List<EffectChoice> = emptyList(), val perspective: Perspective = Perspective()

data class PhotoText(
    val id: String,
    val text: String,
    val style: TextStyle = TextStyle(),
    val placement: LayerPlacement = LayerPlacement(),
) {
    val isValid: Boolean // not blank, at most TextClip.MAX_TEXT code points, style and placement valid
    companion object { const val MAX_TEXTS = 20 }
}
data class PhotoBorder(val width: Float = 0.05f, val colorArgb: Int = 0xFFFFFFFF.toInt()) {
    val isValid: Boolean // width finite, in 0..MAX_WIDTH
    companion object { const val MAX_WIDTH = 0.2f }
}
data class Perspective(val vertical: Float = 0f, val horizontal: Float = 0f) {
    val isValid: Boolean // each finite, in −1..1
    val isNone: Boolean get() = vertical == 0f && horizontal == 0f
}
```

- Codec rules added to `ProjectFileCodec.canBeOpened`:
  - each clip: placement valid; `areValidKeyframes`; `areValidEffects(forPhoto = false)`;
    chroma key and mask valid when present;
  - a reverse source names an asset of the project, with `0 ≤ sourceStartUs < sourceEndUs`;
  - a chroma key or a mask only on an OVERLAY track;
  - an AUDIO track's clips have no keyframes, no effects and the default placement;
  - photo: at most `MAX_TEXTS` texts, each valid; text ids distinct from each other and from
    layer ids; border valid; `areValidEffects(forPhoto = true)`; perspective valid.

- [ ] **Step 1: Write the failing model tests** in `PartBModelTest`:

```kotlin
@Test fun keyframes_mustBeInOrderWithDistinctTimes() {
    val a = Keyframe(0, LayerPlacement())
    val b = Keyframe(1_000_000, LayerPlacement(scale = 2f))
    assertTrue(listOf(a, b).areValidKeyframes)
    assertFalse(listOf(b, a).areValidKeyframes)
    assertFalse(listOf(a, a.copy(placement = LayerPlacement(scale = 3f))).areValidKeyframes)
    assertFalse(listOf(Keyframe(-1, LayerPlacement())).areValidKeyframes)
}
@Test fun keyframes_atMostFifty() {
    val fifty = List(50) { Keyframe(it * 10_000L, LayerPlacement()) }
    assertTrue(fifty.areValidKeyframes)
    assertFalse((fifty + Keyframe(600_000, LayerPlacement())).areValidKeyframes)
}
@Test fun effects_atMostThreeDistinctKinds() {
    val three = listOf(EffectChoice(EffectKind.BLUR), EffectChoice(EffectKind.VHS), EffectChoice(EffectKind.WAVE))
    assertTrue(three.areValidEffects(forPhoto = false))
    assertFalse((three + EffectChoice(EffectKind.FILM)).areValidEffects(forPhoto = false))
    assertFalse(listOf(EffectChoice(EffectKind.BLUR), EffectChoice(EffectKind.BLUR, 0.9f)).areValidEffects(forPhoto = false))
    assertFalse(listOf(EffectChoice(EffectKind.BLUR, 1.5f)).areValidEffects(forPhoto = false))
}
@Test fun effects_photosTakeOnlyTimelessKinds() {
    assertTrue(listOf(EffectChoice(EffectKind.LIGHT_LEAK)).areValidEffects(forPhoto = true))
    assertFalse(listOf(EffectChoice(EffectKind.GLITCH)).areValidEffects(forPhoto = true))
}
@Test fun chromaKey_valuesAreZeroToOne() {
    assertTrue(ChromaKey().isValid)
    assertFalse(ChromaKey(strength = 1.2f).isValid)
    assertFalse(ChromaKey(spill = Float.NaN).isValid)
}
@Test fun mask_rejectsNaNAndSizesOutOfRange() {
    assertTrue(LayerMask(MaskShape.CIRCLE).isValid)
    assertFalse(LayerMask(MaskShape.CIRCLE, centerX = Float.NaN).isValid)
    assertFalse(LayerMask(MaskShape.RECTANGLE, width = 0.01f).isValid)
    assertFalse(LayerMask(MaskShape.LINEAR, rotationDegrees = 200f).isValid)
}
@Test fun photoText_needsWords() {
    assertTrue(PhotoText("t1", "Hello").isValid)
    assertFalse(PhotoText("t1", "  ").isValid)
}
@Test fun border_widthUpToTwentyPercent() {
    assertTrue(PhotoBorder(0.2f).isValid)
    assertFalse(PhotoBorder(0.25f).isValid)
}
@Test fun perspective_isWithinMinusOneToOne() {
    assertTrue(Perspective(-1f, 1f).isValid)
    assertFalse(Perspective(vertical = 1.5f).isValid)
}
```

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :core:model:test --tests '*PartBModelTest*'`
Expected: compilation fails on `Keyframe`, `EffectChoice`, `ChromaKey` and the other new types.

- [ ] **Step 3: Add the types and the new fields** named in Interfaces, in the files listed.

- [ ] **Step 4: Run them to make sure they pass**

Run: `./gradlew --offline -q :core:model:test --tests '*PartBModelTest*'`
Expected: PASS.

- [ ] **Step 5: Write the failing codec tests** in `ProjectFileCodecTest`. Each refusal test
  builds a valid Part B document, changes one thing, encodes it, and asserts that `decode` throws
  `InvalidProjectFileException`:
  - `partADocumentsOpenWithDefaults`: encode a Part A–shaped document, then remove every Part B
    key (`placement`, `keyframes`, `effects`, `chromaKey`, `mask`, `reversedFrom`, `texts`,
    `border`, `perspective`) from the JSON. It decodes with `clip.placement == LayerPlacement()`,
    `clip.keyframes.isEmpty()` and `photo.texts.isEmpty()`.
  - `partBFieldsRoundTrip`: a document with every new field set decodes equal to itself.
  - `refusesFiftyOneKeyframes`, `refusesUnsortedKeyframes`, `refusesFourEffects`,
    `refusesOneEffectKindTwice`, `refusesGlitchOnAPhoto`, `refusesAChromaKeyOnAMainClip`,
    `refusesANaNMask`, `refusesAReverseSourceOfAMissingAsset`, `refusesKeyframesOnASound`,
    `refusesTwentyOnePhotoTexts`, `refusesAPhotoTextWithALayersId`,
    `refusesABorderOverTwentyPercent`, `refusesPerspectiveOutOfRange`.

- [ ] **Step 6: Run them to make sure the refusals fail**

Run: `./gradlew --offline -q :core:data:testDebugUnitTest --tests '*ProjectFileCodecTest*'`
Expected: the two opening tests PASS and the `refuses…` tests FAIL (nothing thrown).

- [ ] **Step 7: Add the codec rules** listed in Interfaces to `canBeOpened`, `Track.canBeOpened`
  and `photoCanBeOpened`.

- [ ] **Step 8: Run the tests**

Run: `./gradlew --offline -q :core:model:test :core:data:testDebugUnitTest --tests '*ProjectFileCodecTest*'`
Expected: PASS.

- [ ] **Step 9: Commit**

```bash
git add core/model core/data
git commit -m "feat(model): placement, keyframes, effects, keys, masks and photo additions"
```

### Task 2: Keyframe maths and placement edits

**Files:**
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/Keyframes.kt`
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/PlacementEdits.kt`
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/ClipEdits.kt` (`splitAt`,
  `trimmedBy`)
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/LaneEdits.kt` (`splitItem`
  and `trimItem` for titles)
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/KeyframesTest.kt`
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/PlacementEditsTest.kt`

**Interfaces:**
- Consumes: Task 1's `Keyframe`, `Easing`, `MAX_KEYFRAMES`, `Clip.placement`, `Clip.keyframes`
  and `TextClip.keyframes`.
- Produces:

```kotlin
/** SMOOTH is t²(3 − 2t); LINEAR is t. */
fun Easing.ease(t: Float): Float
/**
 * The placement at content time [atUs]: [base] when there are no keyframes; the first one's
 * before it and the last one's after it; between two, each value (centre, scale, turn, opacity)
 * goes linearly by the eased fraction, eased by the earlier keyframe's easing.
 */
fun List<Keyframe>.placementAt(atUs: Long, base: LayerPlacement): LayerPlacement

/** The source position at timeline [timeUs] for video (Part A's rounding); time since the start otherwise. */
fun Clip.contentUsAt(timeUs: Long, kind: MediaKind): Long
/** The timeline time showing content [contentUs]; the inverse of contentUsAt, not held to the clip. */
fun Clip.timelineUsOf(contentUs: Long, kind: MediaKind): Long
fun Clip.placementAt(timeUs: Long, kind: MediaKind): LayerPlacement
fun TextClip.placementAt(timeUs: Long): LayerPlacement

const val KEYFRAME_TOLERANCE_US = 20_000L
/** Visual clips on MAIN or OVERLAY tracks, and titles; never sounds or caption cues. */
fun ProjectDocument.takesKeyframes(itemId: String): Boolean
fun ProjectDocument.placementAt(itemId: String, timeUs: Long): LayerPlacement?
/** The keyframe within KEYFRAME_TOLERANCE_US of [timeUs], or null. */
fun ProjectDocument.keyframeAt(itemId: String, timeUs: Long): Keyframe?
/** The timeline times of the item's keyframes that fall inside it, in order. */
fun ProjectDocument.keyframeTimes(itemId: String): List<Long>
/**
 * With [timeUs] inside the item: removes the keyframe there, or adds one there with the current
 * placement (SMOOTH) while there are fewer than MAX_KEYFRAMES. Otherwise returns this.
 */
fun ProjectDocument.toggleKeyframe(itemId: String, timeUs: Long, nowMillis: Long): ProjectDocument
/**
 * Without keyframes, sets the item's own placement. With keyframes, sets the keyframe at
 * [timeUs], or adds one there if there are fewer than MAX_KEYFRAMES (otherwise returns this).
 * The placement is clamped; a main clip's opacity stays 1.
 */
fun ProjectDocument.setItemPlacement(itemId: String, placement: LayerPlacement, timeUs: Long, nowMillis: Long): ProjectDocument
fun ProjectDocument.setKeyframeEasing(itemId: String, timeUs: Long, easing: Easing, nowMillis: Long): ProjectDocument

/**
 * [this] cut at content [atUs]. The first part keeps the keyframes before the cut, the second
 * those after it, with its times moved by [secondShiftUs]. A part whose other side has keyframes
 * also gets one at the cut, with the placement there, so neither part's motion changes. A
 * keyframe exactly at the cut goes to both parts.
 */
internal fun List<Keyframe>.splitAt(atUs: Long, base: LayerPlacement, secondShiftUs: Long): Pair<List<Keyframe>, List<Keyframe>>
```

- Rules for existing edits:
  - **Split** (main clips in `ClipEdits`, lane clips and titles in `LaneEdits`): use `splitAt`.
    The cut is in content time. `secondShiftUs` is 0 for video and minus the first part's length
    for photos and titles.
  - **Trimming a start edge** by `deltaUs`: a photo's or title's keyframe times move by
    `−deltaUs`, so each keeps its moment on the timeline. Video keyframes stay, being in source
    time.
  - **Move, duplicate and speed** need no rule: content time already carries keyframes with them.

- [ ] **Step 1: Write the failing maths tests** in `KeyframesTest`:

```kotlin
private val left = LayerPlacement(centerX = 0f)
private val right = LayerPlacement(centerX = 1f)

@Test fun noKeyframesGivesTheBase() =
    assertEquals(right, emptyList<Keyframe>().placementAt(5, right))
@Test fun holdsBeforeTheFirstAndAfterTheLast() {
    val keys = listOf(Keyframe(1_000_000, left), Keyframe(2_000_000, right))
    assertEquals(left, keys.placementAt(0, LayerPlacement()))
    assertEquals(right, keys.placementAt(9_000_000, LayerPlacement()))
}
@Test fun smoothEasesAQuarterOfTheWayToAFraction() {
    val keys = listOf(Keyframe(0, left), Keyframe(1_000_000, right))
    assertEquals(0.15625f, keys.placementAt(250_000, LayerPlacement()).centerX, 1e-5f)
}
@Test fun linearIsProportional() {
    val keys = listOf(Keyframe(0, left, Easing.LINEAR), Keyframe(1_000_000, right))
    assertEquals(0.25f, keys.placementAt(250_000, LayerPlacement()).centerX, 1e-5f)
}
@Test fun theEarlierKeyframesEasingShapesTheMove() {
    val keys = listOf(Keyframe(0, left, Easing.LINEAR), Keyframe(1_000_000, right, Easing.SMOOTH), Keyframe(2_000_000, left))
    assertEquals(0.25f, keys.placementAt(250_000, LayerPlacement()).centerX, 1e-5f)
    assertEquals(1f - 0.15625f, keys.placementAt(1_250_000, LayerPlacement()).centerX, 1e-5f)
}
@Test fun scaleTurnAndOpacityMoveToo() {
    val keys = listOf(Keyframe(0, LayerPlacement(scale = 1f, rotationDegrees = 0f, opacity = 1f), Easing.LINEAR),
        Keyframe(1_000_000, LayerPlacement(scale = 3f, rotationDegrees = 90f, opacity = 0f)))
    val half = keys.placementAt(500_000, LayerPlacement())
    assertEquals(2f, half.scale, 1e-5f); assertEquals(45f, half.rotationDegrees, 1e-4f); assertEquals(0.5f, half.opacity, 1e-5f)
}
```

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :core:model:test --tests '*KeyframesTest*'`
Expected: compilation fails on `placementAt`.

- [ ] **Step 3: Implement `ease` and `placementAt`** in `Keyframes.kt`. Find the segment by binary
  search on `atUs`.

- [ ] **Step 4: Run them to make sure they pass**

Run: `./gradlew --offline -q :core:model:test --tests '*KeyframesTest*'`
Expected: PASS.

- [ ] **Step 5: Write the failing edit tests** in `PlacementEditsTest`. Fixtures: a 10 s main
  video clip; an overlay photo clip at 2–6 s; a title at 1–4 s; a sound clip; a caption cue.
  - `toggle_addsAKeyframeWithTheCurrentPlacementThenRemovesIt`: on the overlay at 3 s,
    `keyframes == listOf(Keyframe(1_000_000, overlay.placement))`; toggling again at 3.01 s
    empties them.
  - `toggle_outsideTheItemDoesNothing`: at 7 s the same document instance comes back.
  - `toggle_atFiftyKeyframesDoesNotAdd`.
  - `toggle_refusesSoundsAndCaptionCues`.
  - `placement_withoutKeyframesIsTheItemsOwn`.
  - `placement_withKeyframesUpdatesTheOneAtThePlayhead`: the count is unchanged and the value
    replaced.
  - `placement_withKeyframesElsewhereAddsOne`.
  - `placement_ofAMainClipKeepsFullOpacity`.
  - `videoKeyframesAreInSourceTime`: a clip at `startUs` 2 s, `sourceStartUs` 1 s, speed 2.
    A keyframe added at timeline 3 s has `atUs == 3_000_000`, and `timelineUsOf(3_000_000)` is
    3 s.
  - `easing_isSetOnTheKeyframeAtThePlayhead`.
  - `keyframeTimes_listOnlyThoseInsideTheItem`.
  - `split_keepsTheMotionOnBothSides`: a 4 s photo overlay at 2–6 s, with LINEAR keyframes at
    content 0 (`centerX` 0) and 4 s (`centerX` 1), split at 4 s. The first part ends with a
    keyframe at 2 s with `centerX` 0.5; the second starts with one at 0 with `centerX` 0.5 and
    ends with one at 2 s with `centerX` 1. Placements 1 ms before and after the cut are within
    0.001 of each other.
  - `split_ofAVideoKeepsSourceTimes`: no shift; both parts carry the cut keyframe at the source
    position of the cut.
  - `split_withAllKeyframesBeforeTheCutAddsNoneToTheFirst`.
  - `trimStart_keepsPhotoKeyframesInPlace`: the overlay with a keyframe at content 3 s, trimmed
    at its start by +1 s, has the keyframe at 2 s, and its timeline time is still 5 s.
  - `trimStart_keepsTitleKeyframesInPlace`.
  - `speed_keepsVideoKeyframesOnTheirFrames`: `setClipSpeed` to 2 keeps `atUs`; `keyframeTimes`
    moves to the new timeline time.
  - `duplicate_copiesKeyframes`.

- [ ] **Step 6: Run them to make sure they fail**

Run: `./gradlew --offline -q :core:model:test --tests '*PlacementEditsTest*'`
Expected: compilation fails on `toggleKeyframe` and the other new edits.

- [ ] **Step 7: Implement `PlacementEdits.kt`**, and the split and trim rules in `ClipEdits.kt` and
  `LaneEdits.kt`. Titles are changed through the existing `updateText`; clips through `editClip`.

- [ ] **Step 8: Run the model tests**

Run: `./gradlew --offline -q :core:model:test`
Expected: PASS, Part A's tests included.

- [ ] **Step 9: Commit**

```bash
git add core/model
git commit -m "feat(model): keyframe maths and placement edits that keep motion through cuts"
```

### Task 3: Overlay, effect, keying, freeze, reverse and photo edits

**Files:**
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/OverlayEdits.kt`
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/FreezeReverseEdits.kt`
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/PhotoEdits.kt`
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/OverlayEditsTest.kt`
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/FreezeReverseEditsTest.kt`
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/PhotoAdditionsTest.kt`

**Interfaces:**
- Consumes: Task 1's types, Task 2's `Clip.placementAt`, Part A's `placeClip`, `editClip`,
  `splitClip`, `Track.ownPart` and `packed`.
- Produces:

```kotlin
const val OVERLAY_PHOTO_US = 3_000_000L
val DEFAULT_OVERLAY_PLACEMENT = LayerPlacement(scale = 0.5f)
/**
 * Adds the visual [asset] at [atUs] on the first overlay lane with room, or a new one while there
 * are fewer than 3, centred at half size. A photo lasts OVERLAY_PHOTO_US. A video lasts its
 * length, up to the project end; at the end, or past it, it keeps its own length. An asset of
 * the project with the same uri is used instead of a copy. Returns this when nothing fits.
 */
fun ProjectDocument.addOverlay(asset: MediaAsset, atUs: Long, newId: String, newTrackId: () -> String, nowMillis: Long): ProjectDocument
/** Visual clips on MAIN or OVERLAY only, and only lists that areValidEffects(forPhoto = false). */
fun ProjectDocument.setClipEffects(clipId: String, effects: List<EffectChoice>, nowMillis: Long): ProjectDocument
/** OVERLAY clips only; null removes. */
fun ProjectDocument.setClipChromaKey(clipId: String, key: ChromaKey?, nowMillis: Long): ProjectDocument
fun ProjectDocument.setClipMask(clipId: String, mask: LayerMask?, nowMillis: Long): ProjectDocument

const val FREEZE_US = 3_000_000L
const val MAX_REVERSE_US = 60_000_000L
/** A main-track video clip, with [atUs] inside its own part (outside any transition overlap). */
fun ProjectDocument.canFreeze(clipId: String, atUs: Long): Boolean
/** The source position of the frame [clipId] shows at [atUs]: Clip.contentUsAt for video. */
fun ProjectDocument.freezeSourceUs(clipId: String, atUs: Long): Long?
/**
 * Inserts a FREEZE_US clip of [still] (a new IMAGE asset, appended) at [atUs].
 * - Placement relative to the clip:
 *   - before the clip when [atUs] is within MIN_CLIP_US of its own part's start;
 *   - after it when within MIN_CLIP_US of its end;
 *   - otherwise the clip is split at [atUs] (the second part gets [splitId]) and the still goes
 *     between the parts.
 * - What the still keeps: the clip's transform, grade and effects; its placement at [atUs] with
 *   opacity 1.
 * - What it does not: keyframes, fades and transition.
 */
fun ProjectDocument.freezeFrame(clipId: String, atUs: Long, still: MediaAsset, stillClipId: String, splitId: String, nowMillis: Long): ProjectDocument
/**
 * A video clip on MAIN or OVERLAY that is either already reversed (it can always go back) or
 * shows at most MAX_REVERSE_US of source.
 */
fun ProjectDocument.canReverse(clipId: String): Boolean
/**
 * The clip plays [copy] (its trimmed source reversed, appended unless an asset has its uri) from
 * 0 for the same length, at the same speed.
 * - reversedFrom records the original asset and range.
 * - Keyframes move to `sourceEndUs − atUs`, in order.
 * - Volume, fades, effects, keying, placement and transition stay.
 */
fun ProjectDocument.reverseClip(clipId: String, copy: MediaAsset, nowMillis: Long): ProjectDocument
/**
 * Back to reversedFrom's asset. A trim of the copy to [a, b] becomes
 * [from.sourceEndUs − b, from.sourceEndUs − a], held within from's range. Keyframes are mapped
 * back the same way, and reversedFrom is cleared.
 */
fun ProjectDocument.restoreReversed(clipId: String, nowMillis: Long): ProjectDocument

// PhotoEdits.kt
fun ProjectDocument.addPhotoText(text: PhotoText, nowMillis: Long): ProjectDocument      // on top; refused past MAX_TEXTS or invalid
fun ProjectDocument.updatePhotoText(text: PhotoText, nowMillis: Long): ProjectDocument   // by id; placement clamped
fun ProjectDocument.movePhotoText(textId: String, toIndex: Int, nowMillis: Long): ProjectDocument
fun ProjectDocument.removePhotoText(textId: String, nowMillis: Long): ProjectDocument
fun ProjectDocument.setPhotoBorder(border: PhotoBorder?, nowMillis: Long): ProjectDocument   // width clamped to 0..MAX_WIDTH
fun ProjectDocument.setPhotoEffects(effects: List<EffectChoice>, nowMillis: Long): ProjectDocument // only areValidEffects(forPhoto = true)
fun ProjectDocument.setPhotoPerspective(perspective: Perspective, nowMillis: Long): ProjectDocument // clamped to −1..1
```

- [ ] **Step 1: Write the failing tests.**
  - `OverlayEditsTest`:
    - `overlay_goesInAtThePlayheadCentredAtHalfSize`: an OVERLAY lane holds a clip at 2 s with
      `placement == DEFAULT_OVERLAY_PLACEMENT`.
    - `photoOverlay_lastsThreeSeconds`.
    - `videoOverlay_lastsItsLengthUpToTheEnd`: an 8 s video at 5 s in a 10 s project lasts 5 s.
    - `overlay_reusesTheProjectsAssetForTheSameUri`.
    - `overlay_besideThreeFullLanesIsRefused`: three lanes busy at 2 s → the same instance.
    - `overlay_refusesSound`.
    - `effects_keepAtMostThreeDistinct`: four, or a repeated kind, give the same instance.
    - `effects_refusedOnSounds`.
    - `chromaKeyAndMask_onlyOnOverlays`: a main clip gives the same instance; an overlay takes
      both; null removes them.
  - `FreezeReverseEditsTest`:
    - `freeze_splitsAndInsertsAThreeSecondStill`: a main video at 0–4 s frozen at 1 s gives
      clips 0–1 s (video), 1–4 s (the still, IMAGE) and 4–7 s (the rest of the video, starting
      at source 1 s). The still keeps transform, grade and effects; it has no keyframes and no
      transition; the project is 3 s longer.
    - `freeze_nearTheStartGoesBefore`, `freeze_nearTheEndGoesAfter`.
    - `freeze_isRefusedInsideATransition`: `canFreeze` is false 0.2 s into a 0.5 s transition.
    - `freeze_takesThePlacementAtThatMoment`: keyframed zoom 1→2 over the clip gives the still
      the zoom at the freeze time.
    - `freezeSourceUs_followsSpeed`.
    - `reverse_usesTheCopyWithTheSameLengthAndSpeed`.
    - `reverse_mapsKeyframesOntoTheCopy`: source 1–5 s with keyframes at 2 s and 4 s → on the
      copy at 1 s and 3 s, in order.
    - `reverse_againRestoresTheOriginal`.
    - `restore_mapsTheTrimBackToTheOriginal`: the copy trimmed to 0.5–3 s restores to source
      2–4.5 s.
    - `reverse_isLimitedToSixtySecondsOfSource`: 61 s → `canReverse` false; reversed → true.
    - `reverse_refusesPhotosAndSounds`.
  - `PhotoAdditionsTest`:
    - `photoTexts_keepAtMostTwenty`.
    - `photoText_updateClampsThePlacement`.
    - `photoText_movesAndRemoves`.
    - `border_isClampedToTwentyPercent`, `border_nullRemovesIt`.
    - `photoEffects_refuseTimeOnlyKinds`.
    - `perspective_isClamped`.

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :core:model:test --tests '*OverlayEditsTest*' --tests '*FreezeReverseEditsTest*' --tests '*PhotoAdditionsTest*'`
Expected: compilation fails on `addOverlay` and the other new edits.

- [ ] **Step 3: Implement the edits** in the three files.

- [ ] **Step 4: Run the model tests**

Run: `./gradlew --offline -q :core:model:test`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/model
git commit -m "feat(model): overlay, effect, keying, freeze, reverse and photo addition edits"
```

### Task 4: Overlay layers, placement and opacity in the composition

**Files:**
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/render/RenderPlan.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/render/RenderPlanner.kt`
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/render/PlacementMatrix.kt`
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/render/PlacementTransformation.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/render/LayerCompositorSettings.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/preview/CompositionFactory.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/text/TextLaneOverlay.kt`
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/render/RenderPlannerTest.kt`
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/render/PlacementMatrixTest.kt`
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/render/LayerCompositorSettingsTest.kt`
- Device test: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/OverlayDeviceTest.kt`
- Modify: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/TestMedia.kt`

**Interfaces:**
- Consumes: Task 2's `Clip.placementAt`, `Clip.contentUsAt` and `TextClip.placementAt`.
- Produces:

```kotlin
enum class LayerRole { OVERLAY, TRANSITION, MAIN }
data class VideoLayer(val role: LayerRole, val pieces: List<Piece>, val trackId: String? = null)
// RenderPlan.layers is top first: one OVERLAY layer per visible overlay lane (top lane first),
// then TRANSITION, then MAIN. Overlay clips whose id is in excludedIds are left out, as titles are.

object PlacementMatrix {
    /**
     * Column-major 4×4 matrix in NDC that moves a whole frame of [aspect] (width ÷ height) to
     * [placement]: T · A⁻¹ · R · A · S. S scales by placement.scale; A = diag(aspect, 1, 1);
     * R turns by −rotationDegrees (NDC y points up, and a placement turns clockwise);
     * T moves by (2·centerX − 1, 1 − 2·centerY). Opacity is not part of it.
     */
    fun of(placement: LayerPlacement, aspect: Float): FloatArray
}
/** The clip's placement at each frame's time, after the fit; added only when the clip has keyframes or a non-default placement. */
class PlacementTransformation(clip: Clip, kind: MediaKind, aspect: Float) : GlMatrixTransformation
```

- Composition rules:
  - `pictureItem`'s chain becomes `transform + grade + fit + placement + finish`. Tasks 5 and 6
    insert effects, and key and mask, between grade and fit.
  - An overlay piece gets no transition finish.
  - `LayerCompositorSettings`:
    - an OVERLAY piece is drawn with alpha `clip.placementAt(t, kind).opacity`;
    - gaps stay HIDDEN;
    - TRANSITION and MAIN pieces are drawn as in Part A.
  - `TextLaneOverlay`: a title's base placement at time t is `text.placementAt(t)`, and the
    animation goes on top of it (spec §16).

- [ ] **Step 1: Write the failing JVM tests.**
  - `RenderPlannerTest` (fixtures from the file's existing builders):
    - `plan_overlayLanesAreLayersAboveTheMainTopLaneFirst`: roles in order
      `[OVERLAY(top lane), OVERLAY(lower lane), MAIN]`.
    - `plan_hiddenOverlayLaneIsNoLayer`.
    - `plan_cutsAnOverlayAtTheEnd`: an overlay video at 3–8 s in a 6 s project gives a 3 s piece
      with `sourceEndUs == sourceStartUs + 3 s × speed`.
    - `plan_offlineOverlayLeavesAGap`.
    - `plan_leavesOutAnExcludedOverlay`.
    - `plan_projectWithAnOverlayIsLayered`.
    - `plan_overlaySoundIsAudibleUnlessSilenced`.
  - `PlacementMatrixTest` (apply the matrix to `(x, y, 0, 1)`):
    - `defaultPlacementIsTheIdentity`.
    - `halfScaleAtTheTopLeftQuarter`: `LayerPlacement(0.25f, 0.25f, 0.5f)` maps (0, 0) →
      (−0.5, 0.5) and (1, 1) → (0, 1).
    - `quarterTurnOnAWideFramePutsTheRightEdgeBelow`: aspect 16/9, rotation 90° maps (1, 0) →
      (0, −16/9).
    - `transformation_readsKeyframesAtTheFramesTime`: a photo clip at 1 s with LINEAR keyframes
      at content 0 (scale 1) and 2 s (scale 0.5); `getGlMatrixArray(2_000_000)` has
      `m[0] == 0.75f`.
  - `LayerCompositorSettingsTest`:
    - `overlayOpacityFollowsItsKeyframes`: alpha at the middle of a LINEAR 1→0 move is 0.5.
    - `overlayGapIsHidden`.

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*RenderPlannerTest*' --tests '*PlacementMatrixTest*' --tests '*LayerCompositorSettingsTest*'`
Expected: compilation fails on `LayerRole.OVERLAY` and `PlacementMatrix`.

- [ ] **Step 3: Implement** the plan, matrix, transformation, compositor, factory and text
  overlay changes in Interfaces.

- [ ] **Step 4: Run them to make sure they pass**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest`
Expected: PASS, Part A's tests included.

- [ ] **Step 5: Write the device tests** in `OverlayDeviceTest`.
  - Setup: export with `DeviceMedia.export` and read pixels with `DeviceMedia.frameAt` at 1 s.
    Main is `TestMedia.solidVideo(BLUE)` in a 4:3 project; the overlay is
    `TestMedia.solidVideo(RED)`. Colours compare within 24 per channel.
  - `overlayIsDrawnAtItsPlacement`: placement (0.25, 0.25, 0.5) gives red at (0.25w, 0.25h) and
    blue at (0.75w, 0.75h).
  - `overlayOpacityMixesWithTheMainLayer`: opacity 0.5 gives a centre of about (128, 0, 128).
  - `letterboxShowsTheMainLayer`: the 4:3 overlay at scale 1 in a 9:16 project leaves the pixel
    at (0.5w, 0.05h) blue.
  - `keyframedOverlayMovesBetweenKeyframes`: LINEAR centres 0.25 at 0 s and 0.75 at 2 s; the
    frame at 1 s is red at the centre.
  - `mainClipZoomShowsTheLeftHalf`: the main clip is `TestMedia.twoColourVideo`, red left and
    blue right, with placement (1.0, 0.5, 2). Pixels at (0.1w, 0.5h) and (0.9w, 0.5h) are both
    red.
  - `keyframedTitleMovesBetweenKeyframes`, in `TextDeviceTest`: a white title over black is
    left of centre at 0 s and right of centre at 2 s.
  - `previewPlaysAnOverlayCompositionToTheEnd`, in `PreviewDeviceTest`, follows Part A's
    preview test.

- [ ] **Step 6: Build the device tests**

Run: `./gradlew --offline -q :core:media:assembleDebugAndroidTest`
Expected: BUILD SUCCESSFUL. They run in CI after the push in Step 8.

- [ ] **Step 7: Commit**

```bash
git add core/media
git commit -m "feat(media): overlay layers, keyframed placement and overlay opacity"
```

- [ ] **Step 8: Push and read CI.** Run `git push -u origin claude/blissful-franklin-lljftr`, then
  read the run's `media-tests` job. Expected: the new device tests pass and Part A's
  `TransitionDeviceTest` still passes. A failure is debugged before Task 5.

### Task 5: Effect shaders

**Files:**
- Create: `core/media/src/main/assets/shaders/frameflow_effect_<kind>.frag` for each kind (`blur`,
  `glow`, `glitch`, `vhs`, `film`, `retro`, `light_leak`, `shake`, `wave`, `noise_reduction`)
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/effects/EffectShaders.kt`
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/effects/EffectProgram.kt`
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/effects/ClipEffect.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/preview/CompositionFactory.kt`
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/effects/EffectShadersTest.kt`
- Device test: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/EffectsDeviceTest.kt`

**Interfaces:**
- Consumes: Task 1's `EffectKind` and `EffectChoice`; Part A's `GlitchPattern` (in
  `render/GlitchEffect.kt`); `frameflow_layer.vert` (`aFramePosition`, `aSourceCoord`, varying
  `vSource`).
- Produces:

```kotlin
object EffectShaders {
    const val VERTEX = "shaders/frameflow_layer.vert"
    /** "shaders/frameflow_effect_<kind in lower case>.frag" */
    fun fragmentOf(kind: EffectKind): String
}
/**
 * One kind's program. Every shader declares uSource (sampler2D), uIntensity (0..1), uTime
 * (seconds), uFrameSize (the whole frame in this pass's pixels: w, h) and uTexelSize (1/w, 1/h of
 * the input). GLITCH also gets Part A's uShift[12] and uSplit from GlitchPattern.
 */
class EffectProgram(context: Context, val kind: EffectKind) {
    fun draw(inputTexId: Int, inputSize: PixelSize, frameSize: PixelSize, intensity: Float, timeUs: Long,
             quad: FloatArray = GradeGlProgram.FULL_QUAD, source: FloatArray = GradeGlProgram.MEDIA3_CORNERS)
    fun release()
}
/** [choice] on a clip; its time counts from [clipStartUs], so a transition's two parts continue. */
class ClipEffect(val choice: EffectChoice, val clipStartUs: Long) : GlEffect
```

- The chain becomes `transform + grade + clip.effects.map { ClipEffect(it, clip.startUs) } + fit + …`.
- What each shader does. Here i is the intensity and S the frame's shorter side in pixels; i = 0
  leaves the picture exactly as it was.

| Kind | Look |
|------|------|
| BLUR | 24-tap golden-angle disc, radius 0.03·S·i |
| GLOW | pixels with luma above 0.6, blurred by a 16-tap disc of radius 0.04·S, screen-blended with weight 1.5·i |
| GLITCH | at each 1/12 s step, a hash glitches the step when it is below 0.3 + 0.5·i; it then uses GlitchPattern.shifts(step, i) and GlitchPattern.split(i) |
| VHS | chroma smeared sideways by 0.006·i of the width; scanlines of depth 0.15·i; a tracking band 6% high rising once every 4 s, its rows jittered; noise of 0.06·i |
| FILM | grain stepping 24 times a second, of 0.12·i; a vignette of 0.35·i; a warm S-curve mixed in by i; gate weave of 0.002·i of the height |
| RETRO | blacks lifted by 0.08·i; saturation × (1 − 0.35·i); a warm yellow cast of 0.06·i; a vignette of 0.25·i |
| LIGHT_LEAK | two warm radial glows drifting along the edges with a 7 s period, screen-blended by 0.8·i |
| SHAKE | sampling moved by smooth 8 Hz noise of 0.02·i of the frame, and zoomed by 1 + 0.04·i so no edge shows |
| WAVE | x moved by sin(2π(3y + 0.8t))·0.015·i, and y by half of that with x and y swapped |
| NOISE_REDUCTION | 5×5 bilateral filter, spatial sigma 1.5 px, range sigma 0.02 + 0.12·i, mixed in by i |

- [ ] **Step 1: Write the failing JVM test** `EffectShadersTest`. It reads the files from
  `src/main/assets/shaders` (the module directory is the working directory):
  - `everyKindHasAShader`;
  - `everyShaderIsGlslEs100WithTheCommonUniforms`: each starts with `#version 100` and declares
    `uniform sampler2D uSource;` and `uniform float uIntensity;`.

- [ ] **Step 2: Run it to make sure it fails**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*EffectShadersTest*'`
Expected: compilation fails on `EffectShaders`.

- [ ] **Step 3: Write `EffectShaders`, the ten shaders (by the table), `EffectProgram` and
  `ClipEffect`**, and add the effects to `CompositionFactory`'s chain. Check each shader with
  `glslangValidator core/media/src/main/assets/shaders/frameflow_effect_*.frag`
  (expected: no output, exit 0).

- [ ] **Step 4: Run the JVM tests**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Write the device tests** in `EffectsDeviceTest`:
  - `everyEffectAtZeroLeavesThePictureAndAtFullChangesIt`: for each kind except
    NOISE_REDUCTION, `TestMedia.textureVideo` exported with the effect at 0 and at 1, frame at
    0.5 s, compared with the export without it. Mean absolute difference: below 2 at 0, above 6
    at 1.
  - `animatedEffectsChangeOverTime`: for GLITCH, VHS, FILM, LIGHT_LEAK, SHAKE and WAVE at 1, the
    frames at 0.25 s and 1.25 s differ by a mean above 3. The source is a still picture.
  - `blurSoftensTheEdge`: `twoColourVideo` with BLUR at 1 mixes red and blue (each above 40) two
    pixels left of the middle.
  - `noiseReductionQuietsNoise`: on `TestMedia.noiseVideo` (new: a fixed pattern of random
    pixels), the mean local variance in 3×3 windows falls by at least a third.
  - `effectTimeCountsFromTheClipStart`: a SHAKE clip starting at 1 s gives at 1.25 s the frame a
    clip starting at 0 gives at 0.25 s (mean difference below 3).

- [ ] **Step 6: Build the device tests**

Run: `./gradlew --offline -q :core:media:assembleDebugAndroidTest`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add core/media
git commit -m "feat(media): ten clip effects as GLSL ES 1.00 shaders shared with photos"
```

### Task 6: Chroma key and mask shader

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/effects/KeyMaths.kt`
- Create: `core/media/src/main/assets/shaders/frameflow_keymask.frag`
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/effects/KeyAndMaskEffect.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/preview/CompositionFactory.kt`
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/effects/KeyMathsTest.kt`
- Device test: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/KeyMaskDeviceTest.kt`

**Interfaces:**
- Consumes: Task 1's `ChromaKey`, `LayerMask` and `MaskShape`.
- Produces: `KeyMaths`, the reference the shader mirrors line by line. The stage's still also
  uses it (Task 10). The algorithm:

```kotlin
object KeyMaths {
    /** BT.601 chroma (Cb, Cr) of an RGB colour in 0..1. */
    fun chroma(r: Float, g: Float, b: Float): FloatArray =
        floatArrayOf(-0.168736f * r - 0.331264f * g + 0.5f * b, 0.5f * r - 0.418688f * g - 0.081312f * b)

    /** Opacity the key leaves: 0 on its colour, 1 far from it. */
    fun keyAlpha(r: Float, g: Float, b: Float, key: ChromaKey): Float {
        val d = distance(chroma(r, g, b), chroma(key.colorArgb))
        val edge = 0.02f + 0.30f * key.strength
        return smoothstep(edge, edge + 0.001f + 0.25f * key.softness, d)
    }

    /** The colour with the key's cast moved toward grey, by spill × nearness to the key. */
    fun despill(rgb: FloatArray, key: ChromaKey): FloatArray // amount = spill · (1 − smoothstep(edge, edge + 0.15 + 0.25·softness, d)); rgb → mix(rgb, luma, amount)

    /**
     * The mask's opacity at picture fractions (u, v), v down, of a picture of [aspect]. In mask
     * space, p = turn(((u − cx)·aspect, v − cy), −rotation), measured in picture heights.
     * f = max(feather / 2, 0.0001).
     * - LINEAR: inside = −p.y (keeps the side above the line)
     * - MIRROR: inside = height/2 − |p.y|
     * - CIRCLE: inside = (1 − |p ÷ (width·aspect/2, height/2)|) · min(width·aspect, height)/2
     * - RECTANGLE: inside = −roundedBoxDistance(p, half = (width·aspect/2, height/2),
     *   radius = roundness · min(width·aspect, height)/2)
     * alpha = smoothstep(−f, f, inside), and 1 − alpha when inverted.
     */
    fun maskAlpha(u: Float, v: Float, aspect: Float, mask: LayerMask): Float
}
/** Key, then mask, in one pass over an overlay's own picture: rgb despilled, alpha multiplied. */
class KeyAndMaskEffect(val key: ChromaKey?, val mask: LayerMask?) : GlEffect
```

- The chain for an OVERLAY clip with a key or a mask becomes
  `transform + grade + effects + KeyAndMaskEffect + fit + placement`.
- The mask turns clockwise on the picture as `rotationDegrees` grows.

- [ ] **Step 1: Write the failing JVM tests** in `KeyMathsTest`:

```kotlin
@Test fun defaultKeyClearsChromaGreen() = assertEquals(0f, KeyMaths.keyAlpha(0f, 177 / 255f, 64 / 255f, ChromaKey()), 1e-4f)
@Test fun defaultKeyKeepsRedAndSkin() {
    assertEquals(1f, KeyMaths.keyAlpha(1f, 0f, 0f, ChromaKey()), 1e-4f)
    assertTrue(KeyMaths.keyAlpha(224 / 255f, 172 / 255f, 105 / 255f, ChromaKey()) > 0.99f)
}
@Test fun softnessGivesPartialOpacityBetween() {
    val between = KeyMaths.keyAlpha(0.35f, 0.6f, 0.4f, ChromaKey(softness = 1f))
    assertTrue(between > 0f && between < 1f)
}
@Test fun spillPullsTheGreenCastOut() {
    val pale = floatArrayOf(0.5f, 0.6f, 0.5f)
    val none = KeyMaths.despill(pale, ChromaKey(spill = 0f)); val full = KeyMaths.despill(pale, ChromaKey(spill = 1f))
    assertTrue(full[1] - full[0] < none[1] - none[0])
}
@Test fun circleIsOpaqueInsideAndClearOutside() {
    val circle = LayerMask(MaskShape.CIRCLE, width = 0.5f, height = 0.5f, feather = 0f)
    assertEquals(1f, KeyMaths.maskAlpha(0.5f, 0.5f, 1f, circle), 1e-4f)
    assertEquals(0f, KeyMaths.maskAlpha(0.05f, 0.05f, 1f, circle), 1e-4f)
}
@Test fun invertSwaps() = assertEquals(0f, KeyMaths.maskAlpha(0.5f, 0.5f, 1f, LayerMask(MaskShape.CIRCLE, feather = 0f, invert = true)), 1e-4f)
@Test fun linearKeepsTheTopSide() {
    val line = LayerMask(MaskShape.LINEAR, feather = 0f)
    assertEquals(1f, KeyMaths.maskAlpha(0.5f, 0.25f, 1f, line), 1e-4f); assertEquals(0f, KeyMaths.maskAlpha(0.5f, 0.75f, 1f, line), 1e-4f)
}
@Test fun aQuarterTurnKeepsTheRightSide() {
    val line = LayerMask(MaskShape.LINEAR, rotationDegrees = 90f, feather = 0f)
    assertEquals(1f, KeyMaths.maskAlpha(0.75f, 0.5f, 1f, line), 1e-4f); assertEquals(0f, KeyMaths.maskAlpha(0.25f, 0.5f, 1f, line), 1e-4f)
}
@Test fun mirrorKeepsABand() {
    val band = LayerMask(MaskShape.MIRROR, height = 0.2f, feather = 0f)
    assertEquals(1f, KeyMaths.maskAlpha(0.5f, 0.55f, 1f, band), 1e-4f); assertEquals(0f, KeyMaths.maskAlpha(0.5f, 0.8f, 1f, band), 1e-4f)
}
@Test fun roundnessClearsTheCorner() {
    val box = LayerMask(MaskShape.RECTANGLE, width = 0.6f, height = 0.6f, feather = 0f)
    assertEquals(1f, KeyMaths.maskAlpha(0.21f, 0.21f, 1f, box), 1e-4f)
    assertEquals(0f, KeyMaths.maskAlpha(0.21f, 0.21f, 1f, box.copy(roundness = 1f)), 1e-4f)
}
@Test fun featherSoftensTheEdge() {
    val soft = KeyMaths.maskAlpha(0.5f, 0.5f, 1f, LayerMask(MaskShape.LINEAR, feather = 0.2f))
    assertEquals(0.5f, soft, 1e-3f)
}
```

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*KeyMathsTest*'`
Expected: compilation fails on `KeyMaths`.

- [ ] **Step 3: Implement `KeyMaths`, `frameflow_keymask.frag` (the same maths) and
  `KeyAndMaskEffect`**, and add the effect to the overlay chain. Check the shader with
  `glslangValidator`.

- [ ] **Step 4: Run the JVM tests**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Write the device tests** in `KeyMaskDeviceTest`.
  - Setup: main `solidVideo(BLUE)`; the overlay is `TestMedia.splitVideo(left, right)` (new:
    `writePicture` with chosen colours); pixels read at 1 s.
  - `greenBecomesTransparent`: with a green and red overlay at scale 1 and the default key,
    (0.25w, 0.5h) is blue and (0.75w, 0.5h) is red.
  - `circleMaskShowsTheCentreAndHidesTheCorners`: a solid red overlay with the circle of
    `circleIsOpaqueInsideAndClearOutside`.
  - `invertSwapsTheMask`.
  - `linearMaskKeepsTheTopHalf`.
  - `maskFollowsTheOverlaysPlacement`: the circle on an overlay at (0.25, 0.25, 0.5) is red at
    (0.25w, 0.25h) and blue at (0.05w, 0.05h).

- [ ] **Step 6: Build the device tests**

Run: `./gradlew --offline -q :core:media:assembleDebugAndroidTest`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit, push and read CI**

```bash
git add core/media
git commit -m "feat(media): chroma key and masks on overlays, one shader with a JVM reference"
git push -u origin claude/blissful-franklin-lljftr
```

Expected: the `media-tests` job passes with Tasks 4–6's device tests. A failure is debugged
before Task 7.

### Task 7: Freeze stills

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/edit/FrameStills.kt`
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/edit/RetrieverFrameStills.kt`
- Modify: the `core/media` Hilt module in `core/media/src/main/kotlin/com/frameflow/studio/core/media/di/` (bind it)
- Modify: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/TestMedia.kt`
- Device test: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/FreezeDeviceTest.kt`

**Interfaces:**
- Consumes: Part A's `MediaLocator` (resolving `ff-project:` and other URIs) and `OwnedMedia`.
- Produces:

```kotlin
interface FrameStills {
    /**
     * The frame of [asset] at [sourceUs], full size and upright, saved as a PNG in project
     * [projectId]'s media as `freeze-<newAssetId>.png`, as an IMAGE asset with id [newAssetId].
     */
    suspend fun still(projectId: String, asset: MediaAsset, sourceUs: Long, newAssetId: String): MediaAsset
}
class FreezeException(val reason: Reason, cause: Throwable? = null) : Exception("Freeze failed: $reason", cause) {
    enum class Reason { SOURCE_UNREADABLE, NO_SPACE }
}
```

- Implementation:
  - `MediaMetadataRetriever.getFrameAtTime(sourceUs, OPTION_CLOSEST, params)` at full size, as
    ARGB_8888 through `BitmapParams` on API 28 and later. The retriever returns frames upright.
  - The PNG is written to `<name>.part` and renamed when complete; the part file is deleted on
    any failure.
  - A null frame is SOURCE_UNREADABLE; a write that fails for space is NO_SPACE.
  - Work runs on the IO dispatcher.

- [ ] **Step 1: Add test media.** In `TestMedia`, add:
  - `stepsVideo(context)`: red, green, blue and white for 0.5 s each, with tones of 440, 550, 660
    and 880 Hz, exported from four `solidVideo`s in one sequence;
  - `sideways(context, asset)`: the same samples remuxed with `setOrientationHint(90)`;
  - `silent(context, asset)`: the video track alone.

- [ ] **Step 2: Write the device tests** in `FreezeDeviceTest`:
  - `stillIsTheFrameAtTheSourceTime`: at 1.25 s it is blue; at 0.25 s red.
  - `stillIsFullSize`: 320×240.
  - `sidewaysVideoGivesAnUprightStill`: 240×320, with rotation 0.
  - `stillIsSavedInTheProjectsMedia`: the uri is `ff-project:freeze-<id>.png`; the file exists
    and no `.part` remains.

- [ ] **Step 3: Implement `FrameStills`, `RetrieverFrameStills` and the binding.**

- [ ] **Step 4: Build**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest :core:media:assembleDebugAndroidTest`
Expected: PASS and BUILD SUCCESSFUL. The device tests run in CI after Task 8.

- [ ] **Step 5: Commit**

```bash
git add core/media
git commit -m "feat(media): freeze stills at the exact frame, full size, upright"
```

### Task 8: Reverse engine

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/edit/ReversePlan.kt`
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/edit/ReverseOutput.kt`
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/edit/VideoReverser.kt`
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/edit/MediaCodecReverser.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/audio/PcmDecoder.kt`
- Modify: the `core/media` Hilt module (bind it)
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/edit/ReversePlanTest.kt`
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/edit/ReverseOutputTest.kt`
- Device test: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/ReverseDeviceTest.kt`

**Interfaces:**
- Consumes: Task 7's test media; Part A's `PcmDecoder`, `MediaProbe` and `MediaLocator`.
- Produces:

```kotlin
data class ReversePass(val seekUs: Long, val keepFromUs: Long, val keepToUs: Long)
object ReversePlan {
    const val BUDGET_BYTES = 128L * 1024 * 1024
    /** Frames held at once for RGBA frames of [width]×[height] within [budgetBytes], in 2..64. */
    fun maxFrames(width: Int, height: Int, budgetBytes: Long = BUDGET_BYTES): Int
    /**
     * Passes that give every frame in [frameTimesUs] once, last first. The times are presentation
     * times, in any order.
     * - A group of pictures is the frames from one sync time to the next.
     * - Groups go last first. A group of more than [maxFrames] frames is cut into runs of at most
     *   [maxFrames], its last run first.
     * - Each pass seeks to its group's sync time, the last at or before its first frame, and
     *   keeps the frames from keepFromUs to keepToUs inclusive. No pass keeps frames of two groups.
     */
    fun passes(frameTimesUs: LongArray, syncTimesUs: LongArray, maxFrames: Int): List<ReversePass>
}
object ReverseOutput {
    const val MAX_LONG_SIDE = 3840
    const val MAX_SHORT_SIDE = 2160
    /**
     * [width]×[height], or the largest even size of the same shape that [supports] accepts.
     * Either way it is within 3840×2160, in either orientation. Null when nothing down to 1/8
     * of the size fits.
     */
    fun size(width: Int, height: Int, supports: (Int, Int) -> Boolean): Pair<Int, Int>?
    /** At least the source's (its track bitrate, else its file size over its duration), at least 2 Mb/s, at most [encoderMaxBps]. */
    fun bitrate(trackBps: Int?, sizeBytes: Long, durationUs: Long, encoderMaxBps: Int): Int
}
interface VideoReverser {
    /**
     * [asset]'s source from [fromUs] to [toUs], picture and sound, reversed into project
     * [projectId]'s media as `reverse-<asset id>-<fromUs>-<toUs>.mp4`. It is returned as a VIDEO
     * asset with id [newAssetId].
     * - A finished copy of the same range is reused without rendering.
     * - [onProgress] gets 0..1.
     * - Cancelling stops it, and nothing is left under the final name.
     */
    suspend fun reverse(projectId: String, asset: MediaAsset, fromUs: Long, toUs: Long, newAssetId: String, onProgress: (Float) -> Unit): MediaAsset
}
class ReverseException(val reason: Reason, cause: Throwable? = null) : Exception("Reverse failed: $reason", cause) {
    enum class Reason { SOURCE_UNREADABLE, HDR, ENCODER, NO_SPACE }
}
// PcmDecoder.decode(uri, sink, fromUs: Long = 0, toUs: Long = Long.MAX_VALUE): only samples in the range reach the sink.
```

- `MediaCodecReverser`, in order:
  1. **Reuse.** If the final file exists, probe it and return it.
  2. **Scan.** Read the video track's samples with `MediaExtractor`: presentation times in
     `fromUs..toUs`, and sync times from the sync at or before `fromUs` to `toUs`.
     - The format's `KEY_COLOR_TRANSFER` of ST2084 or HLG is HDR.
     - No video track is SOURCE_UNREADABLE.
  3. **Output.** Size and bitrate come from `ReverseOutput` with the AVC encoder's
     `VideoCapabilities`. With no size, the reason is ENCODER.
  4. **Picture.**
     - Setup: one EGL14 context. The decoder outputs to a `SurfaceTexture` (an OES texture); the
       encoder's input surface is a window surface on the same context.
     - For each pass: seek to `seekUs`, flush, and decode. Each frame with a time in
       `keepFromUs..keepToUs` is drawn, with its texture matrix, into a new RGBA texture. The pass
       stops at the first later frame or the end of input.
     - Then the kept textures are drawn into the encoder last first. Each gets
       `eglPresentationTimeANDROID(lastFrameUs − frameUs)` and a swap; the encoder is drained
       into the muxer; the textures are deleted.
  5. **Sound.** If the source has an audio track:
     - decode `fromUs..toUs` to PCM with `PcmDecoder` and reverse the order of its sample
       frames;
     - more than two channels are mixed down to two;
     - encode it to AAC-LC at 192 kb/s at the source's rate, held in memory (about 1.5 MB for
       60 s), and written once the muxer starts.
  6. **Muxing.**
     - `MediaMuxer` (MPEG-4) writes to `<name>.part`, with `setOrientationHint(asset.rotationDegrees)`.
     - It starts once the video encoder reports its format, and on finish the part file is
       renamed.
     - Then `MediaProbe` makes the asset.
  7. **Progress.** Frames emitted ÷ frames, times 0.9; the sound is the last 0.1.
  8. **Stopping.**
     - Each frame checks for cancellation.
     - On cancel or failure, codecs and EGL are released and the part file deleted;
       `CancellationException` is rethrown.
     - An `IOException` for space is NO_SPACE; codec errors are ENCODER.

- [ ] **Step 1: Write the failing JVM tests.**
  - `ReversePlanTest`. A helper `emitted(passes, times)` flattens each pass's kept times in
    descending order.
    - `passes_giveEveryFrameOnceLastFirst`: 30 fps, syncs every 1 s, 3 s; `emitted` is every
      time, descending.
    - `passes_neverHoldMoreThanMaxFrames`: no pass keeps more than `maxFrames`.
    - `passes_neverSpanTwoGroups`.
    - `passes_seekToTheirGroupsSync`.
    - `passes_sortBFrameTimes`: the times given in decode order (I P B B …) still emit in
      descending presentation order.
    - `passes_startBetweenSyncFramesSeeksEarlier`: frames from 1.1 s with syncs at 0, 1 and 2 s.
      The earliest pass seeks to 1 s and keeps nothing before 1.1 s.
    - `passes_splitALongGroupWithinTheBudget`: one sync and 100 frames with a budget of 16 give
      7 passes, the last run first.
    - `maxFrames_followsTheBudget`: 1920×1080 → 16, 3840×2160 → 4, 160×90 → 64.
  - `ReverseOutputTest`:
    - `outputSize_keepsASupportedSize`.
    - `outputSize_fitsTheEncoder`: with only 1920×1080 or less supported, 3840×2160 becomes
      1920×1080, and 2160×3840 becomes 1080×1920.
    - `outputSize_neverOver4K`: 7680×4320 all supported gives 3840×2160.
    - `outputSize_isEven`.
    - `outputSize_isNullWhenNothingFits`.
    - `bitrate_isAtLeastTheSources`: 20 MB over 8 s gives ≥ 20 Mb/s.
    - `bitrate_isHeldToTheEncoder`.

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*ReversePlanTest*' --tests '*ReverseOutputTest*'`
Expected: compilation fails on `ReversePlan` and `ReverseOutput`.

- [ ] **Step 3: Implement `ReversePlan` and `ReverseOutput`.**

- [ ] **Step 4: Run them to make sure they pass**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*ReversePlanTest*' --tests '*ReverseOutputTest*'`
Expected: PASS.

- [ ] **Step 5: Write the device tests** in `ReverseDeviceTest` (source: `TestMedia.stepsVideo`):
  - `firstFrameIsTheSourcesLast`: white at 0.1 s and red at 1.9 s.
  - `soundIsReversed`: 880 Hz is the strongest tone over 0–0.5 s, and 440 Hz over 1.5–2 s
    (`DeviceMedia.decodePcm(…).toneLevel`).
  - `lengthIsKept`: within 50 ms of 2 s.
  - `aTrimmedRangeIsReversed`: 0.5–1.5 s reversed starts blue and ends green.
  - `sidewaysSourceKeepsItsOrientation`: the copy's rotation is 90.
  - `sourceWithoutSoundGivesNoSoundTrack`.
  - `cancelLeavesNoFile`: cancelled at the first progress; no `reverse-…mp4` and no `.part`.
  - `aSecondReverseReusesTheCopy`: the second call reports no progress and returns the same uri.

- [ ] **Step 6: Implement `PcmDecoder`'s range, `VideoReverser`, `ReverseException`,
  `MediaCodecReverser` and the binding.**

- [ ] **Step 7: Build and run the JVM tests**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest :core:media:assembleDebugAndroidTest`
Expected: PASS and BUILD SUCCESSFUL.

- [ ] **Step 8: Commit, push and read CI**

```bash
git add core/media
git commit -m "feat(media): reverse engine with a pure plan of decode passes over groups of pictures"
git push -u origin claude/blissful-franklin-lljftr
```

Expected: `media-tests` passes, with `FreezeDeviceTest` and `ReverseDeviceTest`. A failure is
debugged before Task 14, which builds on both.

### Task 9: Overlay picker and adding

**Files:**
- Modify: `feature/gallery/src/main/kotlin/com/frameflow/studio/feature/gallery/GalleryMode.kt`
- Modify: `feature/gallery/src/main/kotlin/com/frameflow/studio/feature/gallery/navigation/GalleryNavigation.kt`
- Modify: `feature/gallery/src/main/kotlin/com/frameflow/studio/feature/gallery/GalleryViewModel.kt`
- Modify: `feature/gallery/src/main/kotlin/com/frameflow/studio/feature/gallery/GalleryScreen.kt`
- Modify: `core/data/src/main/kotlin/com/frameflow/studio/core/data/importing/ImportMediaUseCase.kt`
- Modify: `app/src/main/kotlin/com/frameflow/studio/navigation/FrameflowNavHost.kt`
- Modify: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/EditorToolbar.kt`
- Modify: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/EditorViewModel.kt`
  and the editor's navigation file (`onAddOverlay`)
- Modify: `tools/icons/icons.txt`; run the converter. All of Part B's icons are added here:
  - `picture_in_picture`, `diamond` (and filled), `transform`, `opacity`, `background_replace`,
    `colorize`, `vignette`, `auto_awesome`, `ac_unit`, `fast_rewind`, `border_outer`,
    `perspective`.
  - A name missing from the package is replaced by the nearest one, and the choice ledgered.
- Strings in `values`, `values-ms` and `values-in`.
- Test: `core/data/src/test/kotlin/com/frameflow/studio/core/data/importing/ImportMediaUseCaseTest.kt`
- Test: `feature/gallery/src/test/kotlin/com/frameflow/studio/feature/gallery/GalleryViewModelTest.kt`,
  `GalleryRouteTest.kt`
- Create test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/EditorToolbarTest.kt`
  (plain JVM tests of `toolsFor`; the rows were only checked through `ToolPanelsTest` before)
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/EditorViewModelTest.kt`

**Interfaces:**
- Consumes: Task 3's `addOverlay`.
- Produces:

```kotlin
enum class OverlayAdd { ADDED, UNREADABLE, NO_ROOM }
/** Probes [item] and adds it as an overlay at [atUs] in the project open in [session]. */
suspend fun ImportMediaUseCase.addOverlay(session: ProjectSession, item: ImportItem, atUs: Long): OverlayAdd
// GalleryMode.ADD_OVERLAY(setOf(MediaKind.VIDEO, MediaKind.IMAGE), maxSelection = 1)
// GalleryRoute gains val atUs: Long? = null; navigateToGallery(mode, projectId, assetId, atUs)
// GalleryMessage.NoRoomForOverlay ("No room for another overlay at this time"); UNREADABLE → NothingImported
// Tool.OVERLAY (icon picture_in_picture, "Overlay"); NOTHING_SELECTED = SPLIT, ADD, OVERLAY, AUDIO, TEXT, CAPTIONS, RATIO
// EditorEffect.AddOverlay(atUs: Long); the screen calls onAddOverlay(projectId, atUs)
```

- [ ] **Step 1: Write the failing tests.**
  - `ImportMediaUseCaseTest`: `addOverlay_putsItAtTheGivenTime`,
    `addOverlay_reportsUnreadableMedia`, `addOverlay_reportsNoRoom`.
  - `GalleryRouteTest`: `atUsSurvivesNavigation`.
  - `GalleryViewModelTest`: `overlayMode_addsThePickAtTheRoutesTime`,
    `overlayMode_saysWhenThereIsNoRoom`.
  - `EditorToolbarTest`: `nothingSelected_offersOverlayAfterAdd`.
  - `EditorViewModelTest`: `overlayTool_opensTheGalleryAtThePlayhead` (effect
    `AddOverlay(playheadUs)`).

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :core:data:testDebugUnitTest --tests '*ImportMediaUseCaseTest*' :feature:gallery:testDebugUnitTest :feature:editor:testDebugUnitTest --tests '*EditorToolbarTest*' --tests '*EditorViewModelTest*'`
Expected: compilation fails on `addOverlay`, `ADD_OVERLAY` and `Tool.OVERLAY`.

- [ ] **Step 3: Implement** everything in Interfaces, the navigation wiring, the icons and the
  strings:
  - `gallery_title_add_overlay` "Add overlay";
  - `gallery_message_no_room_overlay`;
  - `editor_tool_overlay` "Overlay".

- [ ] **Step 4: Run the tests**

Run: the Step 2 command, then `python3 -I /tmp/claude-0/s/682890313454/scratchpad/parity.py /home/user/Aplikasi-Editor`
Expected: PASS, and parity reports 0 problems.

- [ ] **Step 5: Commit**

```bash
git add core/data feature/gallery feature/editor app tools/icons core/designsystem
git commit -m "feat(editor): add overlays from the gallery at the playhead"
```

### Task 10: Overlays on the stage, and their tools

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/thumbnail/ClipStills.kt`
  (`ClipStillSource` and `AndroidClipStillSource`; bound in the `core/media` Hilt module)
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/stage/PlacementGestures.kt`
  (the gesture loop moved out of `TextStageOverlay`)
- Move: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/text/LiveText.kt` →
  `stage/LiveItems.kt`, with the class renamed `LiveItems` and its behaviour unchanged
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/overlay/OverlayStill.kt`
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/overlay/OverlayStageLayer.kt`
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/overlay/OpacityPanel.kt`
- Modify: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/text/TextStageOverlay.kt`
- Modify: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/EditorTool.kt`,
  `EditorToolbar.kt`, `EditorViewModel.kt` and `EditorScreen.kt`
- Strings in `values`, `values-ms` and `values-in`.
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/EditorToolbarTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/overlay/OverlayStageLayerTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/overlay/OverlayStillTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/overlay/EditorOverlayTest.kt`

**Interfaces:**
- Consumes:
  - Task 2's `setItemPlacement` and `Clip.contentUsAt`;
  - Task 4's exclusion of moving overlays from the plan;
  - Task 6's `KeyMaths`;
  - Part A's `MediaBitmaps`, `LiveText` and `TextStageOverlay`.
- Produces:

```kotlin
interface ClipStillSource {
    /** The clip's picture at [sourceUs] (0 for photos): upright, then cropped, turned and flipped by [transform], at most [maxSidePx] a side; null when unreadable. */
    suspend fun still(asset: MediaAsset, transform: ClipTransform, sourceUs: Long, maxSidePx: Int): Bitmap?
}
@Immutable
data class OverlayStill(
    val clipId: String,
    /** As the source shows it: the eyedropper reads this. */
    val picture: Bitmap,
    /** [picture] with the clip's key and mask applied by KeyMaths: the stage draws this. */
    val shownPicture: Bitmap,
    val placement: LayerPlacement,
    val shown: Boolean,
)
/** [picture] keyed and masked as the composition would, at the picture's own size. */
internal fun keyedAndMasked(picture: Bitmap, key: ChromaKey?, mask: LayerMask?): Bitmap
internal data class Movable(val id: String, val placement: LayerPlacement, val boxSizePx: Size)
/**
 * Drag, pinch and twist on [target]. onStart fires as the fingers pass the touch slop; onEnd fires
 * once, as the last one lifts. A tap is left unconsumed.
 */
internal fun Modifier.placementGestures(
    target: () -> Movable?,
    onStart: (String) -> Unit,
    onMove: (String, LayerPlacement) -> Unit,
    onEnd: (String, LayerPlacement) -> Unit,
): Modifier
// EditorUiState gains val overlayStill: OverlayStill? = null
// EditorActions gains moveItemStart(id: String) (leaves it out of the preview), setPlacement(itemId: String, placement: LayerPlacement)
//   (setItemPlacement at the playhead, one undo step; it ends the move) and setOpacity(id: String, opacity: Float)
//   (the placement at the playhead with that opacity, through setPlacement)
// Tool.OPACITY ("Opacity") and EditorTool.OPACITY → OpacityPanel(opacityPercent: Int, onCommit: (Float) -> Unit, onDone: () -> Unit)
```

- Overlay tool rows (the spec's order; Tasks 12–14 insert Chroma key, Mask, Effects and
  Reverse at their places):
  - offline: Relink, Delete;
  - photo: Split, Opacity, Crop, Adjust, Filters, Duplicate, Delete;
  - video: Split, Speed, Volume (with sound), Opacity, Crop, Adjust, Filters, Extract audio (with
    its sound playing), Duplicate, Delete.
- `state.toolClip` resolves a selected overlay as it does a sound, so Speed, Volume, Crop,
  Adjust and Filters act on it.
- Stage behaviour:
  - When an overlay is selected, the preview is paused and the playhead is inside it, the VM
    loads its still. The playhead settles for 150 ms first. The still comes from
    `ClipStillSource` at the clip's content time, at most 720 px a side, and is keyed and masked
    on the default dispatcher.
  - `OverlayStageLayer` frames the overlay at its placement at the playhead. Gestures move it.
  - On start, `LiveItems.move(id)` leaves the overlay out of the preview, and the still follows
    the fingers.
  - On release, `setItemPlacement(id, placement, playheadUs)` commits one undo step. The still
    stays until the preview has the overlay again (Part A's returning rule).
  - The overlay layer sits beneath the title layer.

- [ ] **Step 1: Write the failing tests.**
  - `EditorToolbarTest`:
    - `overlayPhoto_toolsAreSplitOpacityCropAdjustFiltersDuplicateDelete`;
    - `overlayVideo_toolsAddSpeedVolumeAndExtract`;
    - `offlineOverlay_onlyRelinksOrDeletes`.
  - `OverlayStillTest`:
    - `keyedStillHidesTheKeyColour`: a green pixel has alpha 0 and a red one 255;
    - `maskedStillHidesOutsideTheMask`.
  - `OverlayStageLayerTest` (Robolectric):
    - `dragMovesTheOverlayAndReportsOnRelease`: onEnd once, with `centerX` grown by the drag ÷
      the frame width;
    - `tapIsLeftToTheStage`;
    - `noFrameWhilePlaying`.
  - `EditorOverlayTest` (VM, with a fake `ClipStillSource`):
    - `stillIsLoadedForTheSelectedOverlayAtThePlayhead`: the fake receives the content time;
    - `movingAnOverlayLeavesItOutUntilRelease`: the plan's excluded ids hold it during the move;
      after release, the document has the new placement;
    - `overlayMoveWithKeyframesSetsTheOneAtThePlayhead`;
    - `opacityIsOneUndoStep`;
    - `overlay_cropAdjustAndFiltersActOnIt`.

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*EditorToolbarTest*' --tests '*overlay*'`
Expected: compilation fails on `OverlayStill`, `Tool.OPACITY` and the other new names.

- [ ] **Step 3: Implement** the still source, `LiveItems`, `placementGestures` (with
  `TextStageOverlay` moved onto it), the stage layer, the Opacity panel and the VM actions in
  Interfaces. Add the strings: `editor_tool_opacity`, `editor_overlay_description`
  ("Overlay %1$s"), and the TalkBack move actions as titles have.

- [ ] **Step 4: Run the editor tests**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest :core:media:testDebugUnitTest`
Expected: PASS, Part A's text stage tests included.

- [ ] **Step 5: Commit**

```bash
git add core/media feature/editor
git commit -m "feat(editor): move overlays on the stage, overlay tools and opacity"
```

### Task 11: Keyframes in the editor, and the Transform tool

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/keyframes/KeyframesUi.kt`
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/keyframes/KeyframeControls.kt`
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/transform/TransformPanel.kt`
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/transform/TransformStage.kt`
- Modify: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/timeline/TimelineView.kt`
  (diamonds, and `TimelineInteraction` hits on them)
- Modify: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/text/TextStageOverlay.kt`
  (a still is drawn at `text.placementAt(playheadUs)`)
- Modify: `EditorTool.kt`, `EditorToolbar.kt`, `EditorViewModel.kt` and `EditorScreen.kt`
- Strings in `values`, `values-ms` and `values-in`.
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/keyframes/KeyframeControlsTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/keyframes/EditorKeyframesTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/timeline/TimelineKeyframesTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/transform/TransformPanelTest.kt`

**Interfaces:**
- Consumes: Task 2's `takesKeyframes`, `keyframeAt`, `keyframeTimes`, `toggleKeyframe`,
  `setItemPlacement`, `setKeyframeEasing` and `TextClip.placementAt`; Task 10's
  `placementGestures`.
- Produces:

```kotlin
/** The selected item's keyframes, while the playhead is inside it. */
@Immutable
data class KeyframesUi(
    val itemId: String,
    /** Timeline times of its keyframes inside it. */
    val timesUs: List<Long>,
    /** The easing of the keyframe at the playhead, or null when there is none. */
    val atPlayhead: Easing?,
    /** False at MAX_KEYFRAMES, unless one is at the playhead. */
    val canToggle: Boolean,
)
// EditorUiState gains val keyframes: KeyframesUi? = null
// EditorActions gains toggleKeyframe() and setKeyframeEasing(easing: Easing); titles and Transform use Task 10's setPlacement
/** ◆ (outlined: "Add keyframe"; filled: "Remove keyframe") by the time readout; on a keyframe, a Smooth/Linear chip beside it. */
@Composable internal fun KeyframeControls(state: KeyframesUi, onToggle: () -> Unit, onEasing: (Easing) -> Unit, modifier: Modifier = Modifier)
// Timeline: an 8 dp diamond at each of keyframes.timesUs on the selected item's block. A tap within 12 dp of one seeks to its time.
// Tool.TRANSFORM ("Transform") for main video and photo clips → EditorTool.TRANSFORM → TransformPanel(zoomPercent: Int, turnDegrees: Int, onReset: () -> Unit, onDone: () -> Unit)
```

- **Transform on the stage.** While TRANSFORM is open and the preview is paused,
  `placementGestures` on the stage move the clip from its placement at the playhead, p0, to p1.
  - **During the gesture,** the preview box is drawn with `graphicsLayer`:
    - translation `(p1.centre − p0.centre) × the frame size`;
    - scale `p1.scale ÷ p0.scale` and rotation `p1.rotation − p0.rotation`;
    - pivot at p0's centre.

    That is exactly the move between the two placements. Titles and overlays on the preview move
    with it until release; this is a plan ruling.
  - **On release,** `setPlacement(clipId, p1)` commits, and the layer resets when the rebuilt
    preview is ready.
- **Reset** sets the default placement the same way: as the clip's own placement, or as its
  keyframe at the playhead.
- **Moving a title** on the stage now commits through `setPlacement`, so with keyframes it sets
  or adds the one at the playhead.

- [ ] **Step 1: Write the failing tests.**
  - `KeyframeControlsTest`:
    - `diamondIsOutlinedOffAKeyframeAndFilledOnOne`;
    - `tapToggles`;
    - `easingChipShowsOnlyOnAKeyframe`;
    - `easingChipSwitchesSmoothAndLinear`;
    - `diamondIsLabelledForTalkBack`.
  - `TimelineKeyframesTest`:
    - `diamondsAreDrawnOnTheSelectedItem`, at the x of each time;
    - `tappingADiamondSeeksToIt`.
  - `TransformPanelTest`:
    - `showsZoomAndTurn`;
    - `resetCallsBack`.
  - `EditorKeyframesTest` (VM):
    - `keyframesUi_onlyWithTheSelectionUnderThePlayhead`;
    - `toggleKeyframe_addsThenRemovesAsTwoUndoSteps`;
    - `easing_isSetOnTheKeyframeAtThePlayhead`;
    - `movingATitleWithKeyframesSetsTheOneAtThePlayhead`;
    - `stillTextUsesThePlacementAtThePlayhead`;
    - `transformGesture_setsTheMainClipsPlacement`;
    - `transformReset_restoresTheDefault`;
    - `transform_isOfferedForMainVideoAndPhotoClips`.

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*Keyframe*' --tests '*Transform*'`
Expected: compilation fails on `KeyframesUi` and `KeyframeControls`.

- [ ] **Step 3: Implement** the controls, diamonds, Transform tool and stage, and the VM actions.
  Add these strings:
  - `editor_keyframe_add` and `editor_keyframe_remove`;
  - `editor_keyframe_smooth` and `editor_keyframe_linear`;
  - `editor_tool_transform`;
  - `editor_transform_hint` ("Pinch, drag and twist the preview");
  - `editor_transform_zoom` and `editor_transform_turn`;
  - `editor_transform_reset`.

- [ ] **Step 4: Run the editor tests**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add feature/editor core/designsystem
git commit -m "feat(editor): keyframe button and diamonds, and the Transform tool for main clips"
```

### Task 12: Chroma key and Mask panels

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/overlay/OverlayGeometry.kt`
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/overlay/ChromaKeyPanel.kt`
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/overlay/MaskPanel.kt`
- Modify: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/overlay/OverlayStageLayer.kt`
- Modify: `EditorTool.kt`, `EditorToolbar.kt`, `EditorViewModel.kt` and `EditorScreen.kt`
- Strings in `values`, `values-ms` and `values-in`.
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/overlay/OverlayGeometryTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/overlay/ChromaKeyPanelTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/overlay/MaskPanelTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/overlay/EditorKeyMaskTest.kt`

**Interfaces:**
- Consumes: Task 3's `setClipChromaKey` and `setClipMask`; Task 10's `OverlayStill` and stage
  layer.
- Produces:

```kotlin
object OverlayGeometry {
    /**
     * The picture point (fractions, v down) of an overlay placed at [placement] under stage
     * point (x, y), in pixels of a [frameWidth]×[frameHeight] frame; null outside the picture.
     * At scale 1 the picture fits the frame, keeping [pictureAspect].
     */
    fun pictureAt(x: Float, y: Float, frameWidth: Float, frameHeight: Float, placement: LayerPlacement, pictureAspect: Float): Offset?
    /** The stage point of picture point (u, v); the inverse of pictureAt. */
    fun stageAt(u: Float, v: Float, frameWidth: Float, frameHeight: Float, placement: LayerPlacement, pictureAspect: Float): Offset
}
@Composable internal fun ChromaKeyPanel(key: ChromaKey?, picking: Boolean, onKey: (ChromaKey?) -> Unit, onPick: (Boolean) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier)
@Composable internal fun MaskPanel(mask: LayerMask?, onMask: (LayerMask?) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier)
// Tool.CHROMA_KEY ("Chroma key") and Tool.MASK ("Mask") join the overlay rows after Opacity; EditorTool.CHROMA_KEY and EditorTool.MASK.
// EditorActions gains setChromaKey(id: String, key: ChromaKey?), setMask(id: String, mask: LayerMask?), pickKeyColour(on: Boolean)
```

- **ChromaKeyPanel** contains:
  - an On switch (On sets `ChromaKey()`, Off removes it);
  - the key colour's chip, and an eyedropper button (`colorize`, "Pick colour");
  - Strength, Softness and Spill sliders, 0–100, each committing on release.
- **MaskPanel** contains:
  - shape chips: None, Linear, Mirror, Circle, Rectangle;
  - Width and Height (Circle and Rectangle), or Band (Mirror's height);
  - Feather; Roundness (Rectangle only); Rotation −180..180; an Invert switch.

  A new shape starts from its defaults and keeps the centre. Sliders commit on release.
- **Eyedropper.** While picking, a tap on the stage inside the overlay reads
  `OverlayStill.picture` at `pictureAt(…)`. That colour becomes the key's, keeping its other
  values, and picking ends. A tap outside the overlay does nothing.
- **Mask centre.** While the Mask panel is open:
  - a one-finger drag on the stage moves the mask's centre to `pictureAt(…)`, held within 0..1;
  - the mask's outline is drawn with `stageAt`;
  - release commits one undo step.

- [ ] **Step 1: Write the failing tests.**
  - `OverlayGeometryTest`:
    - `centreOfAHalfSizeOverlayIsItsPictureCentre`;
    - `pointOutsideThePictureIsNull`;
    - `aSquarePictureInAWideFrameLeavesItsLetterboxOutside`;
    - `turnedOverlayMapsThroughTheTurn`;
    - `stageAtUndoesPictureAt`, for 20 points and turns.
  - `ChromaKeyPanelTest`:
    - `switchOnSetsTheDefaultKey`;
    - `switchOffRemovesIt`;
    - `slidersCommitOnRelease`;
    - `eyedropperStartsPicking`.
  - `MaskPanelTest`:
    - `choosingAShapeSetsItsDefaultsAndKeepsTheCentre`;
    - `roundnessOnlyForRectangle`;
    - `noneRemovesTheMask`;
    - `invertToggles`.
  - `EditorKeyMaskTest`:
    - `eyedropperPicksTheStillsColour`;
    - `tapOutsideTheOverlayPicksNothing`;
    - `maskCentreFollowsTheDrag`;
    - `keyAndMaskAreOneUndoStepEach`;
    - `overlayRowsOfferChromaKeyAndMaskAfterOpacity`.

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*overlay*'`
Expected: compilation fails on `OverlayGeometry`, `ChromaKeyPanel` and `MaskPanel`.

- [ ] **Step 3: Implement** them and the stage behaviour. Add these strings:
  - `editor_tool_chroma_key`;
  - `editor_chroma_pick`, `editor_chroma_pick_hint`;
  - `editor_chroma_strength`, `editor_chroma_softness`, `editor_chroma_spill`;
  - `editor_tool_mask`;
  - `editor_mask_none`, `editor_mask_linear`, `editor_mask_mirror`, `editor_mask_circle`,
    `editor_mask_rectangle`;
  - `editor_mask_width`, `editor_mask_height`, `editor_mask_band`, `editor_mask_feather`,
    `editor_mask_roundness`, `editor_mask_rotation`, `editor_mask_invert`.

- [ ] **Step 4: Run the editor tests**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add feature/editor
git commit -m "feat(editor): chroma key with an eyedropper, and masks dragged on the preview"
```

### Task 13: Effects panel

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/effects/EffectsPanel.kt`
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/effects/EffectNames.kt`
- Modify: `EditorTool.kt`, `EditorToolbar.kt` and `EditorViewModel.kt`
- Strings in `values`, `values-ms` and `values-in`.
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/effects/EffectsPanelTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/effects/EditorEffectsTest.kt`

**Interfaces:**
- Consumes: Task 3's `setClipEffects`; Task 1's `EffectKind` and `MAX_EFFECTS`.
- Produces:

```kotlin
/**
 * A tile for each of [kinds].
 * - Tapping a tile that is not applied adds it and selects it; tapping an applied one selects
 *   it; tapping the selected one removes it.
 * - A fourth goes to [onFull] instead.
 * - The selected one's intensity slider commits on release.
 * - Applied tiles show their order, 1–3.
 */
@Composable internal fun EffectsPanel(effects: List<EffectChoice>, kinds: List<EffectKind>, onEffects: (List<EffectChoice>) -> Unit, onFull: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier)
@StringRes internal fun EffectKind.label(): Int
// Tool.EFFECTS ("Effects", auto_awesome) for main video and photo clips (after Filters) and for overlays (after Filters); EditorTool.EFFECTS.
// The video editor passes EffectKind.entries; the photo editor (Task 16) passes the kinds that are forPhotos.
// EditorMessage.EffectsFull ("Up to 3 effects on a clip")
```

- Plan ruling: the spec says "Tapping one adds or removes it, and the selected effect shows its
  intensity slider". Selecting an applied effect by tapping it, and removing it with a second
  tap, is how the slider can reach each applied effect.

- [ ] **Step 1: Write the failing tests.**
  - `EffectsPanelTest`:
    - `tapAddsAndSelects`;
    - `tapOnAnAppliedOneSelectsIt`;
    - `tapOnTheSelectedOneRemovesIt`;
    - `fourthGoesToOnFull`;
    - `sliderSetsTheSelectedOnesIntensityOnRelease`;
    - `appliedTilesShowTheirOrder`;
    - `photoKindsAreSeven`.
  - `EditorEffectsTest`:
    - `effectsAreOneUndoStep`;
    - `effectsToolShowsForMainClipsAndOverlays`;
    - `fourthEffectSaysUpToThree`.

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*effects*'`
Expected: compilation fails on `EffectsPanel`.

- [ ] **Step 3: Implement** the panel, the labels and the tool. Add these strings:
  - `editor_tool_effects`;
  - `editor_effect_blur`, `editor_effect_glow`, `editor_effect_glitch`, `editor_effect_vhs`,
    `editor_effect_film`, `editor_effect_retro`, `editor_effect_light_leak`,
    `editor_effect_shake`, `editor_effect_wave`, `editor_effect_noise_reduction`;
  - `editor_effect_intensity`;
  - `editor_message_effects_full`.

- [ ] **Step 4: Run the editor tests**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add feature/editor
git commit -m "feat(editor): effects panel with up to three effects a clip"
```

### Task 14: Freeze and Reverse in the editor

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/work/EditorWork.kt`
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/work/WorkDialogs.kt`
  (the Reverse progress dialog with Cancel, and Freeze's spinner)
- Create: `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeFrameStills.kt`
- Create: `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeVideoReverser.kt`
- Modify: `EditorToolbar.kt`, `EditorViewModel.kt` and `EditorScreen.kt`
- Strings in `values`, `values-ms` and `values-in`.
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/work/EditorFreezeReverseTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/work/WorkDialogsTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/EditorToolbarTest.kt`

**Interfaces:**
- Consumes: Task 3's `canFreeze`, `freezeSourceUs`, `freezeFrame`, `canReverse`,
  `reverseClip` and `restoreReversed`; Task 7's `FrameStills`; Task 8's `VideoReverser`.
- Produces:

```kotlin
sealed interface EditorWork {
    data object Freezing : EditorWork
    data class Reversing(val progress: Float) : EditorWork
}
// EditorUiState gains val work: EditorWork? = null, val canFreeze: Boolean = false
// EditorActions gains freeze(), reverse(), cancelReverse()
// Tool.FREEZE ("Freeze", ac_unit): main video clips, enabled when canFreeze.
// Tool.REVERSE ("Reverse", fast_rewind): main and overlay videos when canReverse; disabled, like Split,
//   while the playhead is inside a transition overlap of the clip; on a reversed clip the same button restores it at once.
// EditorMessage gains FreezeFailed, ReverseFailed, ReverseHdr ("Reverse can't keep HDR colour yet; this clip stays as it is")
class FakeFrameStills : FrameStills       // returns an IMAGE asset, or throws a set FreezeException
class FakeVideoReverser : VideoReverser   // reports set progress steps; can be held open until released, or throw
```

- Behaviour:
  - **freeze().** `Freezing` is shown while `FrameStills.still` runs with fresh ids for the
    asset, the still clip and the split. Then `freezeFrame` commits one undo step. A failure
    shows `FreezeFailed` and changes nothing.
  - **reverse().**
    - A reversed clip is restored with `restoreReversed`: one undo step, no work.
    - Otherwise `Reversing(p)` follows the progress. The job runs in `viewModelScope`.
    - Success commits `reverseClip`: one undo step.
    - `cancelReverse()` cancels the job and changes nothing.
    - `ReverseException(HDR)` shows `ReverseHdr`; any other failure `ReverseFailed`.
  - **While work runs,** the timeline, tools and transport are locked, as while recording.
- Tool rows:
  - a main video gets Freeze and Reverse after Effects;
  - an overlay video gets Reverse after Effects;
  - photos get neither.

- [ ] **Step 1: Write the failing tests.**
  - `EditorFreezeReverseTest`:
    - `freeze_insertsTheStillAtThePlayhead`;
    - `failedFreeze_saysSoAndChangesNothing`;
    - `reverse_showsProgressAndUsesTheCopy`;
    - `cancelReverse_keepsTheClip`;
    - `reverseAgain_restoresWithoutRendering`: the fake is never called;
    - `reverseOfAnHdrClip_saysWhy`;
    - `workLocksTheTools`;
    - `freezeAndReverse_areOneUndoStepEach`.
  - `WorkDialogsTest`:
    - `reverseDialogShowsThePercentage`;
    - `cancelCallsBack`.
  - `EditorToolbarTest`:
    - `mainVideo_offersFreezeAndReverse`;
    - `freeze_isDisabledInsideATransition`;
    - `reverse_isDisabledInsideATransition`;
    - `reverse_isHiddenOverSixtySeconds`;
    - `overlayVideo_offersReverseNotFreeze`;
    - `photos_offerNeither`.

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*work*' --tests '*EditorToolbarTest*'`
Expected: compilation fails on `EditorWork`, `FakeFrameStills` and `Tool.FREEZE`.

- [ ] **Step 3: Implement** them; inject `FrameStills` and `VideoReverser` into
  `EditorViewModel`. Add these strings:
  - `editor_tool_freeze`, `editor_freezing`;
  - `editor_tool_reverse`, `editor_reversing` ("Reversing… %1$d%%"), `editor_reverse_cancel`;
  - `editor_message_freeze_failed`, `editor_message_reverse_failed`,
    `editor_message_reverse_hdr`.

- [ ] **Step 4: Run the editor tests**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/testing feature/editor
git commit -m "feat(editor): freeze a frame and reverse a clip, with progress and Cancel"
```

### Task 15: Photo renderer — texts, border, effects and perspective

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/photo/PerspectiveWarp.kt`
- Create: `core/media/src/main/assets/shaders/frameflow_perspective.frag`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/photo/PhotoSpec.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/photo/PhotoRenderer.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/photo/PhotoGeometry.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/photo/PhotoExporter.kt` and
  `PhotoPreview.kt` (they build the renderer with the `TextRenderer`)
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/photo/PerspectiveWarpTest.kt`
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/photo/PhotoGeometryTest.kt`
- Device test: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/PhotoRendererDeviceTest.kt`

**Interfaces:**
- Consumes: Task 1's photo fields; Task 5's `EffectProgram`; Part A's `TextRenderer`.
- Produces:

```kotlin
// PhotoSpec gains val texts: List<PhotoText>, val border: PhotoBorder?, val effects: List<EffectChoice>,
//   val perspective: Perspective, all read from document.photo by PhotoSpec.of.
object PerspectiveWarp {
    /**
     * The part of the cropped picture the frame shows, as fractions (TL, TR, BL, BR as x, y
     * pairs). Each edge narrows by 0.15·|amount| at each end:
     * - vertical > 0 narrows the top edge, and < 0 the bottom;
     * - horizontal > 0 narrows the right edge, and < 0 the left.
     * With a = 0.15·max(v, 0), b = 0.15·max(−v, 0), c = 0.15·max(h, 0), d = 0.15·max(−h, 0):
     * TL = (a, d), TR = (1 − a, c), BL = (b, 1 − d), BR = (1 − b, 1 − c).
     * Every corner lies in the picture, so no corner of the frame is empty.
     */
    fun sourceQuad(perspective: Perspective): FloatArray
    /** The row-major 3×3 homography taking the unit square's corners (TL, TR, BL, BR) to [quad]'s. */
    fun squareToQuad(quad: FloatArray): FloatArray
    fun map(homography: FloatArray, x: Float, y: Float): FloatArray
}
// PhotoRenderer(context: Context, lutSource: LutSource, texts: TextRenderer)
// PhotoGeometry.exportSizes(cropped, maxTextureSize, maxPixels, maxSide: Int = Int.MAX_VALUE); the exporter passes 4096 when the photo has effects or perspective.
```

- Draw order: base (crop, turns, colour) → perspective → effects → image layers → texts → border.
- **Offscreen passes.**
  - Without perspective or effects, the base is drawn straight to the output, as now.
  - With either, the base goes into an offscreen RGBA texture the size of the frame in output
    pixels. Passes ping-pong between two such textures (the warp samples through the homography;
    effects use time 0), and the result is drawn to the output.
  - A zoomed preview draws the whole frame offscreen at the zoomed detail, up to 2048 px a side,
    then shows its visible part.
- **Texts.**
  - Rendering: `TextRenderer.render(text, style, frameW, frameH, placement.scale, null, straight = false)`.
  - Drawing: uploaded and drawn as image layers are (same program and blend), centred at the
    placement, turned, at its opacity.
  - Size: the bitmap's size × (placement.scale ÷ the render's scale).
- **Border.** Four bands, `width × min(frameW, frameH)` wide, inside the frame's edges, in its
  colour. They are drawn with scissored clears.

- [ ] **Step 1: Write the failing JVM tests.**
  - `PerspectiveWarpTest`:
    - `noPerspectiveShowsTheWholePicture`;
    - `cornersMapToTheQuad`, within 1e-5;
    - `quadStaysInsideThePicture`, for v and h in {−1, −0.5, 0, 0.5, 1};
    - `verticalNarrowsTheTop`: v = 1 gives TL.x = 0.15, TR.x = 0.85, BL.x = 0 and BR.x = 1;
    - `horizontalNarrowsTheRight`.
  - `PhotoGeometryTest`: `exportSizes_stopAtTheMaxSide`.

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*PerspectiveWarpTest*' --tests '*PhotoGeometryTest*'`
Expected: compilation fails on `PerspectiveWarp` and the `maxSide` parameter.

- [ ] **Step 3: Implement** `PerspectiveWarp`, the shader (checked with `glslangValidator`), the
  spec fields, the renderer passes, texts and border, and the export cap.

- [ ] **Step 4: Run the JVM tests**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Write the device tests** in `PhotoRendererDeviceTest`:
  - `borderIsDrawnInsideTheFrame`: a white 10% border on the two-colour picture is white at
    (0.02w, 0.5h) and red at (0.25w, 0.5h).
  - `textIsDrawnAboveLayers`: a blue layer at the centre under a large bold white "W" leaves a
    pixel above 200 in every channel in the centre's 10% window.
  - `blurSoftensThePhoto`: BLUR at 1 mixes red and blue two pixels left of the middle.
  - `perspectiveWarpsTheTopRow`: on `TestMedia.linePicture` (new: red, with a green line at
    0.1w), v = 1 leaves no green in the top row and green at 0.1w in the bottom row.
  - `perspectiveLeavesNoEmptyCorner`: with v = −1 and h = 1, the four corner pixels are opaque
    picture colours.

- [ ] **Step 6: Build the device tests**

Run: `./gradlew --offline -q :core:media:assembleDebugAndroidTest`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add core/media
git commit -m "feat(media): photo text, border, effects and perspective in the photo renderer"
```

### Task 16: Photo editor — Text, Border, Effects and Perspective

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/photo/BorderPanel.kt`
- Modify: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/photo/PhotoEditor.kt`
- Modify: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/photo/LayersPanel.kt`,
  `LayerGestures.kt` and `LayerOverlay.kt`
- Modify: the text panel in `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/text/`
  (a `showAnimation` switch)
- Modify: the photo crop UI in `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/crop/`
- Modify: `EditorTool.kt` and `EditorViewModel.kt`
- Strings in `values`, `values-ms` and `values-in`.
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/photo/PhotoTextTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/photo/BorderPanelTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/photo/LayersPanelTest.kt`
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/photo/PhotoEffectsPerspectiveTest.kt`

**Interfaces:**
- Consumes: Task 3's photo edits; Task 13's `EffectsPanel`; Task 15's renderer; Part A's text
  panel and Part 3's layer gestures.
- Produces:

```kotlin
// EditorTool gains BORDER. A photo project's tool row: Crop, Adjust, Filters, Layers, Text, Effects, Border, Info.
// PhotoEditorUi gains val selectedTextId: String? = null
// EditorActions gains addPhotoText(), selectPhotoText(id: String?), updatePhotoText(text: PhotoText),
//   movePhotoText(id: String, toIndex: Int), removePhotoText(id: String), setPhotoBorder(border: PhotoBorder?),
//   setPhotoEffects(effects: List<EffectChoice>), setPhotoPerspective(perspective: Perspective)
@Composable internal fun BorderPanel(border: PhotoBorder?, onBorder: (PhotoBorder?) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier)
```

- **Text.**
  - Text adds the localised word "Text" at the centre, in the default title style, selects it,
    and opens the text panel without the Animation tab.
  - Typing is one undo step per pause, as for titles. The photo editor has no Split.
  - On the canvas, texts move, pinch and twist like image layers, are hit before layers, and
    have a frame when selected.
  - At the limit of 20, Text shows "Up to 20 texts on a photo".
- **Layers panel.** A "Text" group lists the texts above the "Images" group. Each group reorders
  and deletes its own items.
- **Effects.** `EffectsPanel` with the seven kinds that are forPhotos, applied through
  `setPhotoEffects`.
- **Border.** An On switch, a Width slider of 0–20% committing on release, and the text panel's
  colour swatches.
- **Perspective.** In Crop, Vertical and Horizontal sliders (−100..100) go under the frame
  shapes. The canvas redraws live while sliding, and release commits.

- [ ] **Step 1: Write the failing tests.**
  - `PhotoTextTest` (VM and UI):
    - `addTextPutsItAtTheCentreAndOpensThePanel`;
    - `photoTextPanelHasNoAnimationTab`;
    - `typingIsOneUndoStepPerPause`;
    - `textMovesOnTheCanvasAboveLayers`;
    - `twentyFirstTextSaysTheLimit`.
  - `LayersPanelTest`:
    - `textsAreListedAboveImagesInTheirOwnGroup`;
    - `deletingATextRemovesIt`;
    - `reorderingTextsStaysInTheirGroup`.
  - `BorderPanelTest`:
    - `switchOnAddsTheDefaultBorder`;
    - `widthCommitsOnRelease`;
    - `swatchSetsTheColour`;
    - `switchOffRemovesIt`.
  - `PhotoEffectsPerspectiveTest`:
    - `photoEffectsPanelShowsSevenKinds`;
    - `effectsAreOneUndoStep`;
    - `perspectiveSlidersShowInPhotoCropOnly`;
    - `releaseCommitsThePerspective`.

- [ ] **Step 2: Run them to make sure they fail**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*photo*'`
Expected: compilation fails on `BorderPanel`, `addPhotoText` and the other new names.

- [ ] **Step 3: Implement** them. Add these strings:
  - `photo_tool_text`, `photo_tool_effects`, `photo_tool_border`;
  - `photo_text_default`;
  - `photo_layers_texts`, `photo_layers_images`;
  - `photo_border_width`;
  - `photo_crop_vertical`, `photo_crop_horizontal`;
  - `photo_message_texts_full`.

- [ ] **Step 4: Run the editor tests**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add feature/editor
git commit -m "feat(photo): text, border, effects and perspective in the photo editor"
```

### Task 17: Translations, docs, full verification, release 0.4.1

**Files:** every `values-ms` and `values-in` file touched; `README.md`; `app/build.gradle.kts`
(`versionName = "0.4.1"`); and the Phase 4 design doc where the build differs.

- [ ] **Step 1: Key parity and wording.**
  - Run: `python3 -I /tmp/claude-0/s/682890313454/scratchpad/parity.py /home/user/Aplikasi-Editor`.
    Recreate it if it is gone: it compares the keys in each module's `values`, `values-ms` and
    `values-in`. Expected: 0 problems.
  - Malay wording: Overlay = Tindanan, Keyframe = Bingkai kunci, Opacity = Kelegapan, Chroma
    key = Kunci kroma, Mask = Topeng, Effects = Kesan, Transform = Ubah bentuk, Freeze = Beku,
    Reverse = Songsang, Border = Sempadan, Perspective = Perspektif.
  - Indonesian wording: Overlay = Overlay, Keyframe = Keyframe, Opacity = Opasitas, Chroma key =
    Chroma key, Mask = Masker, Effects = Efek, Transform = Transformasi, Freeze = Bekukan,
    Reverse = Putar balik, Border = Bingkai, Perspective = Perspektif.
- [ ] **Step 2: Docs.**
  - README gains "What Phase 4 (Part B) contains", and its layout table gains the new packages
    (`effects`, `edit`, `overlay`, `keyframes`, `transform`, `work`).
  - The design doc gets "(As built: …)" notes where the build differs. Three are known now:
    - Transform moves the whole preview during the gesture;
    - an effect tile is selected by tapping it when applied;
    - the eyedropper reads the overlay's own picture.
- [ ] **Step 3: Full suite.**
  - `./gradlew --offline -q :core:model:test :core:common:test testDebugUnitTest :app:assemblePreview --continue`:
    0 failures, and `app-preview.apk` with versionName `0.4.1-preview`.
  - `./gradlew --offline -q lint --continue`: no new issues against the reports saved before
    Task 1 in `/tmp/claude-0/s/682890313454/scratchpad/lint-before-p4b/`.
  - `./gradlew --offline -q :core:media:assembleDebugAndroidTest`: builds.
  - `glslangValidator` on every `frameflow_*.frag`: no output.
- [ ] **Step 4: Release.** Commit `docs: phase 4 part B readme and translations`, then push.
  Confirm CI is green on both jobs and `preview-latest` is "FRAMEFLOW Studio 0.4.1 · build N",
  with one APK asset.

## Execution notes

- Before Task 1, save the lint reports (`**/build/reports/lint-results-debug.xml`) of a fresh
  `./gradlew --offline -q lint --continue` to `/tmp/claude-0/s/682890313454/scratchpad/lint-before-p4b/`.
- The pushes after Tasks 4, 6 and 8 are the only times device tests run before release. Read the
  `media-tests` job each time:
  `gh api "repos/sam23-zy/Aplikasi-Editor/actions/runs?head_sha=$(git rev-parse HEAD)"`, then
  `/actions/runs/<id>/jobs`.
