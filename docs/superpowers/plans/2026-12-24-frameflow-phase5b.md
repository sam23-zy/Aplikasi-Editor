# FRAMEFLOW Studio — Phase 5 Part B (Templates and creative assets, 0.5.1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Templates a person can browse, preview and fill with their own photos and videos; Replace and Save as template in the editor; and the app's own stickers, shapes, backgrounds, frames, ten display fonts and six more sounds — released as 0.5.1.

**Architecture:** A template is a recipe in beats (`core:model`). The thirty built-in ones are Kotlin data in `core:autoedit`, filled by a pure `TemplateBuilder` that reuses Part A's footage scoring, window choice and styling, re-timed to the music's beat grid; saved ones are JSON files kept by a store in `core:data`. Every picture the app makes (sticker, shape, background card, frame, placeholder) is drawn by `core:media` to a PNG named by an `ff-` URI, so it is an ordinary photo clip or overlay that the existing preview, renderer and export already handle. The Templates tab lives in `feature:templates`; the template screen and the template result screen live in `feature:autoedit` beside Auto Edit, whose preview, sheets, looking and music they share.

**Tech Stack:** Kotlin 2.4.21, AGP 9.5.3, Compose BOM 2026.12.00, Hilt 2.61, Media3 1.11.1, kotlinx.serialization, `android.graphics` Canvas and Path for the art, Robolectric 4.18.1 (native graphics for pixel checks), JUnit, Turbine; device tests on the CI's API 34 emulator.

**Spec:** `docs/superpowers/specs/2026-12-24-frameflow-phase5-design.md` — §9 Templates, §10 Creative assets, §11 storage and limits, §12 testing, §14 Part B, §15 calls 12–17 — with the brief `docs/superpowers/specs/2026-12-21-frameflow-product-brief.md` and Part A's rulings in `docs/superpowers/plans/2026-12-24-frameflow-phase5a-decisions.md`.

Every command runs from `/home/user/Aplikasi-Editor` after `export ANDROID_HOME=/opt/android-sdk`. `./gradlew --offline -q` prints nothing when it passes, so "PASS" below means exit 0 with no failure printed.

## Global Constraints

- Package `com.frameflow.studio`; minSdk 26; targetSdk 36. "No new permission."
- "Generated assets (music, stickers, shapes, backgrounds, frames) are made on the phone from fixed parameters and made again when missing. Nothing is downloaded." (call 15)
- "Ten open-licence fonts are bundled with their licences." (call 16)
- "A saved template keeps only the app's own media and music. The person's media and phone music are left out, and the dialog says so." (call 17)
- "Blend modes stay out." "Collage stays out of Phase 5." (calls 13, 14)
- "Templates: up to 16 slots, and 6 text lanes as the editor allows." "My templates: 100 at most."
- Storage: "`filesDir/music`, `filesDir/assets` (stickers, shapes, backgrounds, frames) and `filesDir/templates`."
- Brief: "Do not create buttons that do nothing." "Do not use fake editing progress or simulated export results." "Every implemented feature must have functional logic." "Do not copy another application's interface. Create an original professional design."
- Owner: "Jangan terlalu banyak warna atau kad" — minimal, premium, few colours and few cards; build from the design system (`FfChip`, `FfButton`, `FfIconButton`, `FfSlider`, `FfSpinner`, `FfEmptyState`, the sheets) and `FrameflowTheme` tokens.
- Every new user-facing string gets its `values-ms` and `values-in` translation in the same task (MissingTranslation fails a module's lint). Proper names (fonts, music tracks, templates) are data or `translatable="false"`.
- Template names and placeholder words are our own, in English, like the music titles.
- Work stays on `claude/blissful-franklin-lljftr`; the version becomes 0.5.1; nothing is pushed to main.
- No model identifiers in code, docs or commit messages.

## Review Focus

1. Phone music shorter than the template: the cuts after the song ends keep its tempo and the edit runs its full length. → Task 8, `cutsPastTheSongKeepItsTempo`.
2. Every picked video too short for every slot, even slowed to 0.25×: the result screen says nothing could be used instead of making an empty project. → Task 14, `itemsThatFitNoSlotSayNothingUsable`.
3. The fastest setting (×0.5 at 150 BPM, one-beat slots with transitions): every clip stays at least 0.1 s, transitions are cut to fit and the cuts stay on half beats. → Task 8, `fastestScaleKeepsEveryClipValid`.
4. Replace on a reversed or keyframed clip: one undo step, the reversed source forgotten, the keyframes kept in order inside the new window. → Task 1, `replaceForgetsAReversedSource`; Task 17, `replaceIsOneUndoStep`.
5. Art that cannot be stored (full storage): the editor says so and adds nothing; a template still plays without that picture. → Task 13, `artThatCannotBeMadeIsLeftOut`; Task 18, `artThatCannotBeMadeSaysSo`.

## File structure

| Module | New or changed | Responsibility |
|---|---|---|
| `core:model` | `Art.kt`, `ArtEdits.kt`, `ReplaceEdits.kt`, `OwnedMedia.kt`, `TextClip.kt` | Art URIs and sizes; frame, card and canvas-colour edits; Replace; `builtin:` font ids |
| `core:model` | `Template.kt`, `TemplateRules.kt`, `TemplateCodec.kt` | The template recipe, its rules, its JSON |
| `core:media` | `art/` (`ArtPainter`, `ArtFiles`, `ArtLibrary`, `Backdrop`, `FrameArt`, `ShapeArt`, `StickerArt`, `PlaceholderArt`, `TemplateAssets`) | Drawing and keeping every app picture; making a template's pictures and sounds ready |
| `core:media` | `audio/SoundSynth.kt`; `text/BuiltinFonts.kt`; `assets/fonts/` | Six more sounds; ten bundled fonts and their licences |
| `core:media` | `files/MediaDirectories.kt`, `files/MediaLocator.kt` | `filesDir/assets`, `filesDir/templates`, `cacheDir/placeholders`; art URIs to files |
| `core:autoedit` | `template/` (`TemplateLibrary`, `BeatClock`, `SlotFilling`, `WindowPicker`, `TemplateBuilder`, `TemplateMaker`) | The thirty templates; filling a template; turning a project into one |
| `core:data` | `templates/` (`TemplateStore`, `FileTemplateStore`, `TemplateCatalog`); `importing/ImportMediaUseCase.kt`; `fonts/DefaultFontLibrary.kt`; `project/ProjectFileCodec.kt` | Saved templates; replacing a clip's media; built-in fonts; the file check |
| `feature:templates` | `TemplatesScreen`, `TemplatesViewModel`, `PosterCard` | The Templates tab |
| `feature:autoedit` | `EditMaterials`, `template/` (`TemplateViewModel`, `TemplateScreen`, `TemplateResultViewModel`, `TemplateResultScreen`, sheets), `navigation/TemplateNavigation.kt` | The template screen and the template result screen |
| `feature:gallery` | `GalleryMode`, `GalleryRoute`, `GalleryViewModel` | TEMPLATE, TEMPLATE_SLOT and REPLACE_CLIP |
| `feature:editor` | toolbar, panels, `EditorViewModel` | Replace, Save as template, Stickers, Shapes, Backgrounds, Frames, fonts, sounds |
| `feature:settings` | Licences, Storage | The fonts' licences; art and template sizes |
| `app` | `FrameflowNavHost.kt` | Wiring the template flow |

---

### Task 1: Art URIs, built-in font ids, art edits and Replace

**Files:**
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/Art.kt`, `ArtEdits.kt`, `ReplaceEdits.kt`
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/OwnedMedia.kt`, `TextClip.kt`; `core/data/src/main/kotlin/com/frameflow/studio/core/data/project/ProjectFileCodec.kt`
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/ArtUrisTest.kt`, `ArtEditsTest.kt`, `ReplaceEditsTest.kt`; `core/data/src/test/kotlin/com/frameflow/studio/core/data/project/ProjectFileCodecTest.kt`

**Interfaces:**
- Produces:
  - `enum class ShapeKind { RECT, ROUNDED, CIRCLE, TRIANGLE, STAR, HEART, LINE, ARROW }` (URI name = `name.lowercase()`)
  - `data class ShapeSpec(val kind: ShapeKind, val argb: Int, val filled: Boolean)`
  - `data class SizedArt(val id: String, val width: Int, val height: Int)`; `data class ArtSize(val width: Int, val height: Int)`
  - `object ArtSizes { const val STICKER_PX = 1024; const val LONG_SIDE = 1920; fun forAspect(aspect: AspectRatio): ArtSize }` — long side 1920, short side `2 * round(1920 * short / long / 2)`
  - `OwnedMedia`: `STICKER = "ff-sticker:"`, `SHAPE = "ff-shape:"`, `BACKGROUND = "ff-bg:"`, `FRAME = "ff-frame:"`; `stickerUri(id): String`, `stickerId(uri): String?` (id `^[a-z][a-z0-9-]{0,31}$`); `shapeUri(spec): String` (`ff-shape:<kind>-<8 lowercase hex>-<fill|outline>`), `shapeSpec(uri): ShapeSpec?`; `backgroundUri(id, width, height)`, `background(uri): SizedArt?`, `frameUri(id, width, height)`, `frame(uri): SizedArt?` (`<id>-<w>x<h>`, sides 16..4096); `isArt(uri): Boolean` (any of the four); `isOverlayArt(uri): Boolean` (sticker, shape or frame)
  - `TextStyle.builtin(id: String): String` = `"builtin:$id"`; `FONT_ID` also accepts `builtin:[a-z0-9-]{1,32}`
  - `fun ProjectDocument.addFrameOverlay(asset: MediaAsset, atUs: Long, newId: String, newTrackId: () -> String, nowMillis: Long): ProjectDocument`
  - `fun ProjectDocument.addBackgroundCard(asset: MediaAsset, atUs: Long, lengthUs: Long, newId: String, nowMillis: Long): ProjectDocument`
  - `fun ProjectDocument.setCanvasColor(argb: Long, nowMillis: Long): ProjectDocument`
  - `fun ProjectDocument.replaceClipMedia(clipId: String, asset: MediaAsset, nowMillis: Long): ProjectDocument?` — null when refused

- [ ] **Step 1: Write the failing URI tests** in `ArtUrisTest.kt`:

```kotlin
@Test fun stickerUrisRoundTrip() {
    assertEquals("ff-sticker:party-hat", OwnedMedia.stickerUri("party-hat"))
    assertEquals("party-hat", OwnedMedia.stickerId("ff-sticker:party-hat"))
    listOf("ff-sticker:Heart", "ff-sticker:", "ff-sticker:a/b", "ff-sticker:" + "a".repeat(33)).forEach { assertNull(it, OwnedMedia.stickerId(it)) }
}
@Test fun shapeUrisRoundTrip() {
    val star = ShapeSpec(ShapeKind.STAR, 0xFFFFCC00.toInt(), filled = true)
    assertEquals("ff-shape:star-ffffcc00-fill", OwnedMedia.shapeUri(star))
    assertEquals(star, OwnedMedia.shapeSpec("ff-shape:star-ffffcc00-fill"))
    assertEquals(ShapeSpec(ShapeKind.ROUNDED, 0x80FFFFFF.toInt(), false), OwnedMedia.shapeSpec("ff-shape:rounded-80ffffff-outline"))
    listOf("ff-shape:hexagon-ffffffff-fill", "ff-shape:star-fff-fill", "ff-shape:star-ffffffff-solid").forEach { assertNull(it, OwnedMedia.shapeSpec(it)) }
}
@Test fun sizedArtRoundTrips() {
    assertEquals("ff-bg:sunset-1080x1920", OwnedMedia.backgroundUri("sunset", 1080, 1920))
    assertEquals(SizedArt("sunset", 1080, 1920), OwnedMedia.background("ff-bg:sunset-1080x1920"))
    assertEquals(SizedArt("film", 1920, 1080), OwnedMedia.frame("ff-frame:film-1920x1080"))
    assertNull(OwnedMedia.background("ff-bg:sunset-8x8"))
    assertNull(OwnedMedia.frame("ff-frame:film-5000x1080"))
    assertTrue(OwnedMedia.isOverlayArt("ff-frame:film-1920x1080"))
    assertFalse(OwnedMedia.isOverlayArt("ff-bg:sunset-1080x1920"))
}
@Test fun artSizesKeepTheCanvasShape() {
    assertEquals(ArtSize(1080, 1920), ArtSizes.forAspect(AspectRatio.Portrait9x16))
    assertEquals(ArtSize(1920, 1080), ArtSizes.forAspect(AspectRatio.Landscape16x9))
    assertEquals(ArtSize(1536, 1920), ArtSizes.forAspect(AspectRatio.Portrait4x5))
    assertEquals(ArtSize(1920, 822), ArtSizes.forAspect(AspectRatio.Cinema21x9))
}
@Test fun builtinFontIdsAreValid() {
    assertTrue(TextStyle(fontId = TextStyle.builtin("bebas")).isValid)
    assertFalse(TextStyle(fontId = "builtin:Bebas").isValid)
}
```

- [ ] **Step 2: Run** `./gradlew --offline -q :core:model:test --tests '*ArtUrisTest'`. Expected: FAIL, unresolved references (`ShapeSpec`, `stickerUri`, `ArtSizes`, `builtin`).
- [ ] **Step 3: Implement** `Art.kt`, the `OwnedMedia` additions and the `FONT_ID` change, following the patterns of `soundUri`/`soundId`.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Write the failing edit tests.** `ArtEditsTest.kt` (a 10 s project of two clips, A 0–3 s photo and B 3–10 s video, unless the test says otherwise):
  - `aFrameCoversThePictureToTheEnd` — `addFrameOverlay(frameAsset, atUs = 4_000_000, …)`: one OVERLAY clip from 4 s to 10 s with `placement == LayerPlacement()`.
  - `aFrameNearTheEndLastsThreeSeconds` — at 9.8 s it lasts `OVERLAY_PHOTO_US`.
  - `aBackgroundCardGoesAfterTheClipUnderThePlayhead` — clips A 0–3 s and B 3–6 s, `addBackgroundCard(card, atUs = 4_000_000, lengthUs = 3_000_000, …)`: the main track is A, B, card; the card starts at 6 s, lasts 3 s, `sourceStartUs == 0`.
  - `aBackgroundCardOnAnEmptyMainTrackIsFirst` and `aKnownCardAssetIsReused` (a second card of the same URI adds no asset).
  - `theCanvasColourMustBeOpaque` — `setCanvasColor(0xFF112233, …)` sets `canvas.backgroundArgb`; `0x80112233` returns the document unchanged.

  `ReplaceEditsTest.kt` (main clip `b`: a 10 s video, source 2–6 s at speed 2, so 2 s on the timeline; `transitionIn` DISSOLVE 400 ms; a grade, one effect, keyframes at source 2 s and 6 s; a crop in `transform`):
  - `replaceKeepsTheClipsPlaceLookAndMotion` — with a 20 s video: same id, `startUs`, `durationUs`, speed 2, source 0–4 s, the same transition, grade and effects, keyframes at 0 and 4 s, `transform == ClipTransform()`.
  - `aShorterVideoIsSlowedToFill` — a 2 s clip at speed 1 replaced by a 1 s video: speed 0.5, source 0–1 s, still 2 s long.
  - `aVideoTooShortEvenSlowedIsRefused` — a 2 s clip and a 0.4 s video (needs 0.5 s at 0.25×): `null`.
  - `aPhotoMakesAPhotoClipOfTheSameLength` — speed 1, source 0 to the clip's length, keyframes at 0 and the length.
  - `replaceForgetsAReversedSource` — a clip with `reversedFrom` set has `reversedFrom == null` afterwards.
  - `theOldAssetGoesWhenNothingElseUsesIt`, `theOldAssetStaysWhenAnotherClipUsesIt`, `aKnownAssetIsReused` (a replacement whose URI an asset already has adds none).
  - `onlyMainClipsCanBeReplaced` — an overlay clip id gives `null`; so does an audio asset.
- [ ] **Step 6: Run** `./gradlew --offline -q :core:model:test --tests '*ArtEditsTest' --tests '*ReplaceEditsTest'`. Expected: FAIL, unresolved references.
- [ ] **Step 7: Implement** `ArtEdits.kt` and `ReplaceEdits.kt`:
  - A frame lasts from `atUs` to the project's end when at least 0.5 s remains, else `OVERLAY_PHOTO_US`, at `LayerPlacement()`, placed with `placeClip(TrackKind.OVERLAY, …)` like `addOverlay`.
  - A card is a photo clip after the main clip whose span holds `atUs` (start ≤ atUs < end), at the end when none does, first on an empty track; the track is `packed()`.
  - Replace: main-track visual clips only. Keep id, start, timeline length, speed, volume, fades, transition, grade, effects and placement. A video needs `length × speed` of source from 0; shorter media lowers the speed to `duration / length` when that is at least `MIN_SPEED`, else the edit is refused. A photo gets speed 1 and source 0 to the length. Keyframe times move proportionally from the old content window to the new one (a video's content time is its source position, a photo's the time since its start). `transform` resets, `reversedFrom` goes, and the old asset is dropped when no clip, reversed source or photo layer still uses it.
- [ ] **Step 8: Run** the Step 6 command. Expected: PASS.
- [ ] **Step 9: Write the failing codec test** `artUrisMustBeWellFormedImages` in `ProjectFileCodecTest.kt`: a document with an IMAGE asset `ff-sticker:heart` opens; the same URI as AUDIO, `ff-shape:blob-ffffffff-fill` and `ff-bg:sunset-8x8` are refused.
- [ ] **Step 10: Run** `./gradlew --offline -q :core:data:testDebugUnitTest --tests '*ProjectFileCodecTest'`. Expected: FAIL on the refused cases.
- [ ] **Step 11: Implement** the four art branches in `uriIsWellFormed` (parses and `kind == MediaKind.IMAGE`). Run Step 10 again. Expected: PASS.
- [ ] **Step 12: Commit** — `git add core/model core/data && git commit -m "feat(model): art uris, built-in font ids, frames, cards, canvas colour and replace"`.

### Task 2: The template model and its JSON

**Files:**
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/Template.kt`, `TemplateRules.kt`, `TemplateCodec.kt`
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/TemplateTest.kt`, `TemplateCodecTest.kt`

**Interfaces:**
- Consumes: Task 1's `OwnedMedia.isOverlayArt`, `OwnedMedia.background`, `OwnedMedia.soundId`, `OwnedMedia.musicId` patterns.
- Produces (all `@Serializable`):
  - `enum class TemplateCategory { TRENDING, CINEMATIC, GAMING, TRAVEL, SOCIAL, BUSINESS, PHOTOGRAPHY, BIRTHDAY, SLIDESHOW, INTRO_OUTRO }`
  - `enum class MediaHint { ANY, PREFER_VIDEO, PREFER_PHOTO }`; `enum class SlotMotion { NONE, ZOOM_IN, ZOOM_OUT, PAN_LEFT, PAN_RIGHT }`
  - `data class TemplateTransition(val kind: TransitionKind, val beats: Float)`
  - `data class TemplateSlot(val beats: Float, val transition: TemplateTransition? = null, val speed: Float = 1f, val grade: ColorGrade = ColorGrade(), val effects: List<EffectChoice> = emptyList(), val motion: SlotMotion = SlotMotion.NONE, val placement: LayerPlacement? = null, val hint: MediaHint = MediaHint.ANY, val art: String? = null)` — `placement` null fills the frame; `art` is an `ff-bg:` card shown instead of the person's media
  - `data class TemplateText(val startBeat: Float, val beats: Float, val text: String, val style: TextStyle = TextStyle(), val animation: TextAnimation = TextAnimation(), val placement: LayerPlacement = LayerPlacement(), val lane: Int = 0)`
  - `data class TemplateOverlay(val uri: String, val startBeat: Float, val beats: Float, val placement: LayerPlacement = DEFAULT_OVERLAY_PLACEMENT, val effects: List<EffectChoice> = emptyList())`
  - `data class TemplateMusic(val trackId: String, val startBar: Int = 0)`; `data class TemplateSound(val soundId: String, val beat: Float, val volume: Float = 1f)`; `data class TemplateColors(val top: Long, val bottom: Long)`
  - `data class Template(val version: Int = VERSION, val id: String, val name: String, val category: TemplateCategory? = null, val aspect: AspectRatio, val tempoBpm: Float, val slots: List<TemplateSlot>, val texts: List<TemplateText> = emptyList(), val overlays: List<TemplateOverlay> = emptyList(), val music: TemplateMusic? = null, val sounds: List<TemplateSound> = emptyList(), val colors: TemplateColors = TemplateColors(0xFF2A2A33, 0xFF0E0E12), val canvasArgb: Long = 0xFF000000)` with `val mediaSlots: Int` (slots without art), `val beats: Float` (sum of slot beats), `fun lengthUs(bpm: Double = tempoBpm.toDouble()): Long`, and companion constants `VERSION = 1`, `MAX_SLOTS = 16`, `MAX_TEXTS = 24`, `MAX_OVERLAYS = 20`, `MAX_SOUNDS = 32`, `MAX_NAME = 60`, `MIN_BPM = 40f`, `MAX_BPM = 240f`, `MAX_SLOT_BEATS = 64f`, `MIN_TRANSITION_BEATS = 0.25f`, `MAX_TRANSITION_BEATS = 4f`. `category` null marks one the person saved.
  - `val Template.isValid: Boolean` (in `TemplateRules.kt`)
  - `object TemplateCodec { fun encode(template: Template): String; fun decode(json: String): Template? }` — `ignoreUnknownKeys`; null for broken JSON, a newer `version`, or a template that is not valid

- [ ] **Step 1: Write the failing tests** — `TemplateTest.kt`, each building on one valid template (eight 2-beat slots at 120 BPM, 9:16, one text):
  - `lengthFollowsTheTempo` — `lengthUs() == 8_000_000`; `lengthUs(60.0) == 16_000_000`.
  - `mediaSlotsLeaveOutArtSlots` — one slot with `art = OwnedMedia.backgroundUri("ink", 1080, 1920)` gives `mediaSlots == 7`.
  - `aTemplateHoldsOneToSixteenSlots` (0 and 17 invalid, 16 valid); `aTemplateNeedsAMediaSlot` (only art slots invalid).
  - `slotBeatsComeInHalfBeats` (1.5 valid; 1.25, 0 and 64.5 invalid).
  - `theFirstSlotHasNoTransition`; `transitionsLastAQuarterBeatToFourBeats` (0.25 and 4 valid; 0.2 and 4.5 invalid).
  - `textsOnOneLaneDoNotOverlap`; `textLanesStayWithinSix` (lane 6 invalid); `textsStayInsideTheTemplate` (ending past `beats` invalid); `textsAreNotBlank`.
  - `overlaysAreTheAppsStickersShapesAndFrames` (an `ff-bg:` or `content://` overlay invalid); `artSlotsShowBackgrounds` (a sticker as `art` invalid).
  - `soundsAndMusicAreNamedWell` (`soundId = "Boom!"` invalid; `trackId = "Neon"` invalid; `startBar = -1` invalid).
  - `tempoStaysBetween40And240`; `namesAreOneToSixtyCharacters`; `idsAreLowercaseWords` (`"Beat Drop"` invalid, `"mine-3f2a"` valid).

  `TemplateCodecTest.kt`: `codecRoundTrips` (decode(encode(t)) == t); `codecRefusesNewerVersions` (`version = 2`); `codecRefusesInvalidTemplates`; `codecIgnoresUnknownKeys` (an extra `"colour":"x"` key decodes); `codecRefusesGarbage` (`"{"` and `""` give null).
- [ ] **Step 2: Run** `./gradlew --offline -q :core:model:test --tests '*TemplateTest' --tests '*TemplateCodecTest'`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement** `Template.kt`, `TemplateRules.kt` and `TemplateCodec.kt`. The rules: version 1..VERSION; id `^[a-z0-9-]{1,64}$`; name trimmed 1..60; tempo 40..240; 1..16 slots with at least one media slot; slot beats a multiple of 0.5 in 0.5..64; speed `MIN_SPEED..MAX_SPEED`; `grade.isValid`; `effects.areValidEffects(forPhoto = false)`; `placement?.isValid`; slot 0 without a transition and the rest within 0.25..4 beats; `art` null or a well-formed `ff-bg:`; texts ≤ 24, start ≥ 0, length ≥ 0.25, ending within `beats`, text 1..`TextClip.MAX_TEXT` and not blank, style, animation and placement valid, lane 0 until `TrackKind.TEXT.maxTracks`, no overlap on a lane; overlays ≤ 20, `isOverlayArt`, start ≥ 0, length > 0, placement and effects valid; sounds ≤ 32, id matching the sound-id pattern, beat in 0..`beats`, volume 0..`MAX_VOLUME`; music id matching the music-id pattern and `startBar ≥ 0`.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit** — `git add core/model && git commit -m "feat(model): templates as recipes in beats, their rules and their json"`.

### Task 3: The art library — shapes, backgrounds, frames and placeholders

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/art/ArtPainter.kt`, `ArtFiles.kt`, `ArtLibrary.kt`, `Backdrop.kt`, `FrameArt.kt`, `ShapeArt.kt`, `PlaceholderArt.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/files/MediaDirectories.kt`, `MediaLocator.kt`, the Hilt module that provides `MediaDirectories`, and every test that builds one (search `MediaDirectories(`)
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/art/ShapeArtTest.kt`, `BackdropTest.kt`, `FrameArtTest.kt`, `PlaceholderArtTest.kt`, `ArtLibraryTest.kt`; `files/MediaLocatorTest.kt`

**Interfaces:**
- Consumes: Task 1's specs and URIs.
- Produces:
  - `MediaDirectories(…, val art: File /* filesDir/assets */, val templates: File /* filesDir/templates */, val placeholders: File /* cacheDir/placeholders */)`
  - `enum class Backdrop(val id: String, val topArgb: Int, val bottomArgb: Int) { val isGradient: Boolean }` — twelve solids `ink, graphite, slate, fog, snow, sand, blush, coral, crimson, amber, moss, cobalt`, then eight gradients `sunset, ocean, aurora, peach, dusk, mint, ember, lilac`
  - `enum class FrameArt(val id: String) { INSTANT("instant"), FILM("film"), VIGNETTE("vignette"), DOTS("dots"), THIRDS("thirds"), CORNERS("corners") }`
  - `object ArtPainter { fun draw(uri: String): Bitmap?; fun preview(uri: String, px: Int): Bitmap? }` — null for a URI that names no art (stickers come in Task 4)
  - `object ArtFiles { const val VERSION = 1; fun file(dir: File, uri: String): File }` — `<kind>-<rest>-v1.png`, e.g. `shape-star-ffffcc00-fill-v1.png`
  - `@Singleton class ArtLibrary @Inject constructor(dirs: MediaDirectories, @IoDispatcher io: CoroutineDispatcher)` with `suspend fun ensure(uri: String): File` (IOException when it cannot be stored, IllegalArgumentException when the URI names no art), `fun asset(uri: String, displayName: String, nowMillis: Long): MediaAsset?` (IMAGE, `image/png`, its pixel size, id `"art-" + uri.removePrefix("ff-").replace(':', '-')`), `suspend fun placeholder(slot: Int, size: ArtSize, nowMillis: Long): MediaAsset` (a file URI in `dirs.placeholders`)
  - `MediaLocator.uriOf` returns the art file's `file://` URI for an art URI

- [ ] **Step 1: Write the failing pixel tests** (Robolectric, `@GraphicsMode(GraphicsMode.Mode.NATIVE)`, as the photo renderer's tests do):
  - `ShapeArtTest`: `aFilledCircleCoversTheCentreAndLeavesCornersClear` (1024 × 1024; `getPixel(512, 512)` is the colour; the alpha at (4, 4) is 0); `anOutlinedCircleLeavesTheCentreClear` (alpha 0 at the centre, 255 on the ring at (512, 112)); `everyKindDrawsSomethingBothWays` (every kind, filled and outlined, covers 1–90 % of the pixels); `theLineRunsThroughTheMiddle` (opaque at (512, 512), clear at (512, 200)).
  - `BackdropTest`: `thereAreTwelveSolidsAndEightGradients`; `solidsAreOpaqueAndDistinct`; `aSolidFillsEveryPixel`; `aGradientRunsTopToBottom` (row 0 within 3/255 of `topArgb`, the last row of `bottomArgb`); `theSizeFollowsTheUri` (`ff-bg:sunset-1080x1920` is 1080 × 1920).
  - `FrameArtTest`: `everyFrameLeavesTheCentreClear`; `everyFrameDrawsAtTheEdges` (opaque pixels in the outer 10 % band); `theInstantBorderIsThickerAtTheBottom`.
  - `PlaceholderArtTest`: `placeholdersDifferBySlot` (the centre-left pixel of slot 1 ≠ slot 2); `aPlaceholderIsTheAskedSize`.
  - `ArtLibraryTest` (temporary directories): `ensureWritesAPngOnce` (it decodes; a second call keeps `lastModified`); `aMissingFileIsDrawnAgain`; `unknownArtIsRefused` (`ff-frame:nothing-1080x1920` throws IllegalArgumentException); `assetDescribesThePicture` (`art-shape-star-ffffcc00-fill`, IMAGE, 1024 × 1024); `placeholdersLiveInTheCache`.
  - `MediaLocatorTest`: `artUrisPointAtTheirFiles`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*.art.*' --tests '*MediaLocatorTest'`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement**, drawing with `android.graphics` only and to these measures:
  - **Shapes** on a transparent 1024 px square, inset 8 %, outlines 6 % wide with round joins; a 5-point star (inner radius 0.45); a heart from two cubics; rounded corners 18 %; an upward triangle; a horizontal line with round caps; a right-pointing arrow.
  - **Backdrops** as vertical gradients at the URI's size (a solid's colours are equal).
  - **Frames** with a clear centre:
    - INSTANT: a white border, 6 % of the short side, and 20 % at the bottom.
    - FILM: black bands, 9 % of the short side, along the long edges, with white rounded sprocket holes.
    - VIGNETTE: black rounded corners, radius 6 %, fading to clear by 70 % of the half-diagonal.
    - DOTS: white dots, radius 0.6 %, every 3 % on a 4 % inset.
    - THIRDS: white lines at 60 % alpha and 0.3 % width at the thirds.
    - CORNERS: white L marks inset 5 %, arms 10 %, 1 % wide.
  - **Placeholders**: a diagonal gradient of hue `slot × 47 mod 360` (saturation 0.45, value 0.55 to 0.30), the slot number in bold white at 40 % of the short side, and a thin white rounded border inset 3 %.
  - **Writing**: PNG to a temporary file and then a rename, under a `Mutex`; an existing non-empty file is complete.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Run** `./gradlew --offline -q :core:media:testDebugUnitTest :core:data:testDebugUnitTest :feature:editor:testDebugUnitTest` (the new `MediaDirectories` fields reach these modules' tests). Expected: PASS.
- [ ] **Step 6: Commit** — `git add core/media core/data core/testing feature && git commit -m "feat(media): shapes, backgrounds, frames and placeholders drawn on the phone"`.

### Task 4: Thirty stickers

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/art/StickerArt.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/art/ArtPainter.kt` (sticker URIs)
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/art/StickerArtTest.kt`

**Interfaces:**
- Consumes: `ArtPainter`, `ArtLibrary`, `OwnedMedia.stickerUri`.
- Produces: `enum class StickerArt(val id: String)` — in this order: `heart, star, sparkle, arrow, speech, thought, badge, party-hat, balloons, crown, flame, music-note, camera, plane, map-pin, sun, moon, cloud, rainbow, trophy, gift, cake, lightning, clapper, smile, confetti, burst, flower, gem, check` — with `fun draw(canvas: Canvas, size: Float)` and `val uri: String`.

- [ ] **Step 1: Write the failing tests**: `thereAreThirtyStickersWithWellFormedIds` (`stickerId(uri) == id` for each); `everyStickerStaysInsideItsMargin` (the outer 4 % band of a 1024 px draw is clear); `everyStickerCoversAFairShare` (5–85 % opaque); `stickersAreTheSameEveryTime` (two draws give the same pixel hash); `everyStickerLooksDifferent` (thirty distinct hashes); `theLibraryMakesStickerFiles` (`ensure("ff-sticker:heart")` decodes to 1024 × 1024).
- [ ] **Step 2: Run** `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*StickerArtTest'`. Expected: FAIL, unresolved `StickerArt`.
- [ ] **Step 3: Implement** thirty original flat illustrations with Paths:
  - within an 8 % margin, in a fixed palette of about eight colours, with no text;
  - each with a white die-cut edge, 3 % wide, drawn as a stroke under the fill;
  - the speech and thought bubbles are white with a dark outline;
  - the badge is a rosette with two ribbons;
  - the plane is a paper plane;
  - the clapper is a film clapperboard.
- [ ] **Step 4: Run** the Step 2 command, then `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*.art.*'`. Expected: PASS.
- [ ] **Step 5: Commit** — `git add core/media && git commit -m "feat(media): thirty stickers drawn on the phone"`.

### Task 5: Six more sounds

**Files:**
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/audio/SoundSynth.kt`; `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/audio/AudioUi.kt`; `feature/editor/src/main/res/values/strings.xml`, `values-ms/strings.xml`, `values-in/strings.xml`
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/audio/SoundSynthTest.kt`; the editor's sounds panel test (search `SoundRow` in `feature/editor/src/test`)

**Interfaces:**
- Produces: `Sound.GLITCH("glitch", 600 ms)`, `HEARTBEAT("heartbeat", 1.2 s)`, `TYPEWRITER("typewriter", 1.6 s)`, `BASS_DROP("bass_drop", 1.8 s)`, `NOTIFICATION("notification", 700 ms)`, `APPLAUSE("applause", 2.5 s)`, appended after `SPARKLE`, so the twelve older sounds keep their seeds.

- [ ] **Step 1: Write the failing tests.** The existing per-sound loops (deterministic, −1 dBFS peak, fades, length) cover the new entries. Add:
  - `heartbeatThumpsTwiceEachBeat` — four energy peaks in 50 ms windows.
  - `typewriterClicksAtLeastEightTimes` — onsets.
  - `bassDropFallsInPitch` — the zero-crossing rate of the first quarter is over twice the last quarter's.
  - `notificationRisesInPitch` — the zero-crossing rate rises from the first half to the second.
  - `applauseIsDenseNoise` — the zero-crossing rate is over 0.2, and each 250 ms window but the last is above −40 dBFS.
  - `glitchIsChopped` — at least three silent 20 ms gaps.
  - The editor: `theSoundsSheetListsEighteenSounds`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*SoundSynthTest'`. Expected: FAIL, unresolved `Sound.GLITCH`.
- [ ] **Step 3: Implement** with the synth's oscillators, filters and envelopes:
  - **glitch**: bit-crushed square and noise, gated in 30–60 ms chops.
  - **heartbeat**: two "lub-dub" pairs of 55 Hz falling thumps, 0.18 s apart, at 0 and 0.6 s.
  - **typewriter**: ten band-passed 2–4 kHz clicks, 8 ms each, 120–160 ms apart from the seeded Random, then a short return zip.
  - **bass drop**: a sub thump and a 120 → 35 Hz sweep over 1.5 s, then a 0.3 s tail.
  - **notification**: 880 Hz then 1320 Hz, 120 ms apart, with exponential decay.
  - **applause**: dense 10 ms filtered-noise claps under a swell-and-fade envelope.

  Then add the six editor labels:

  | Key | en | ms | in |
  |---|---|---|---|
  | `sound_glitch` | Glitch | Glic | Glitch |
  | `sound_heartbeat` | Heartbeat | Degupan jantung | Detak jantung |
  | `sound_typewriter` | Typewriter | Mesin taip | Mesin ketik |
  | `sound_bass_drop` | Bass drop | Bes jatuh | Bass drop |
  | `sound_notification` | Notification | Pemberitahuan | Notifikasi |
  | `sound_applause` | Applause | Tepukan | Tepuk tangan |
- [ ] **Step 4: Run** `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*SoundSynthTest' :feature:editor:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** — `git add core/media feature/editor && git commit -m "feat(media): glitch, heartbeat, typewriter, bass drop, notification and applause"`.

### Task 6: Ten built-in fonts, their licences, and the storage rows

**Files:**
- Create: `core/media/src/main/assets/fonts/<id>.ttf` and `<id>-OFL.txt` for the ten fonts; `core/media/src/main/kotlin/com/frameflow/studio/core/media/text/BuiltinFonts.kt`
- Modify:
  - `core/data/src/main/kotlin/com/frameflow/studio/core/data/fonts/DefaultFontLibrary.kt`;
  - `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeFonts.kt`;
  - `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/text/StylePickers.kt`, and wherever the editor builds the picker's `faces` map;
  - `feature/settings/src/main/res/raw/licence_ofl_geist.txt`, renamed to `licence_ofl.txt`, with the settings `Licence` enum;
  - `licence_ofl_components` in en, ms and in;
  - the Storage screen, its view model and its strings.
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/text/BuiltinFontsTest.kt`; `DefaultFontLibraryTest`; an editor font picker test; `LicencesScreenTest`; the Storage screen test

**Interfaces:**
- Produces:
  - `enum class BuiltinFont(val id: String, val displayName: String)`, with `val fontId: String` (`TextStyle.builtin(id)`). Its entries:

    | Entry | id | displayName |
    |---|---|---|
    | `BEBAS` | bebas | Bebas Neue |
    | `ANTON` | anton | Anton |
    | `ARCHIVO_BLACK` | archivo-black | Archivo Black |
    | `ABRIL` | abril | Abril Fatface |
    | `PACIFICO` | pacifico | Pacifico |
    | `GREAT_VIBES` | great-vibes | Great Vibes |
    | `BANGERS` | bangers | Bangers |
    | `PRESS_START` | press-start | Press Start 2P |
    | `AUDIOWIDE` | audiowide | Audiowide |
    | `MONOTON` | monoton | Monoton |
  - `@Singleton class BuiltinFonts @Inject constructor(@ApplicationContext context: Context) : FontSource` — `typeface("builtin:<id>")` from `assets/fonts/<id>.ttf`, cached; null for anything else; `warm` does nothing.
  - `DefaultFontLibrary.typeface` answers `builtin:` ids through `BuiltinFonts`.

- [ ] **Step 1: Fetch the fonts** into a new empty directory for untrusted files. Run:

```bash
D=$(mktemp -d /tmp/claude-0/s/682890313454/scratchpad/fonts.XXXXXX)
for f in bebasneue/BebasNeue-Regular anton/Anton-Regular archivoblack/ArchivoBlack-Regular abrilfatface/AbrilFatface-Regular pacifico/Pacifico-Regular greatvibes/GreatVibes-Regular bangers/Bangers-Regular pressstart2p/PressStart2P-Regular audiowide/Audiowide-Regular monoton/Monoton-Regular; do
  curl -fsSL -o "$D/${f##*/}.ttf" "https://raw.githubusercontent.com/google/fonts/main/ofl/$f.ttf"
  curl -fsSL -o "$D/${f##*/}-OFL.txt" "https://raw.githubusercontent.com/google/fonts/main/ofl/${f%%/*}/OFL.txt"
done
```

  Then check with a separate `python3 -I` script, kept outside `$D`, that:
  - every `.ttf` begins with `00 01 00 00`, `true` or `OTTO` and is under 1 MB;
  - every licence holds "SIL OPEN FONT LICENSE Version 1.1" and a "Copyright" line.

  Copy each pair into `core/media/src/main/assets/fonts/` as `<id>.ttf` and `<id>-OFL.txt`. Expected: twenty files, every check passing.
- [ ] **Step 2: Write the failing tests:**
  - `BuiltinFontsTest` (Robolectric):
    - `everyBuiltinFontLoads`;
    - `anUnknownBuiltinFontIsNull` (`builtin:nothing`);
    - `otherIdsAreNotBuiltin` (`system:sans` gives null);
    - `fontFilesAreFonts` (magic bytes);
    - `everyFontCarriesItsLicence`.
  - `DefaultFontLibraryTest.builtinFontsResolveThroughTheLibrary`.
  - Editor, `builtinFontsComeFirstInThePicker`: the first chip reads "Bebas Neue", and choosing it sets `fontId = "builtin:bebas"`.
  - `LicencesScreenTest.theOpenFontLicenceNamesTheDisplayFonts`: the OFL entry's components and its text mention Bebas Neue and Monoton.
  - Storage, `showsStickersAndTemplatesWithSizes`: two new rows read the sizes of `dirs.art` and `dirs.templates`.
- [ ] **Step 3: Run** `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*BuiltinFontsTest' :core:data:testDebugUnitTest --tests '*DefaultFontLibraryTest'`. Expected: FAIL, unresolved `BuiltinFonts`.
- [ ] **Step 4: Implement:**
  - `BuiltinFonts`, and the library's delegation to it.
  - The picker:
    - built-in chips come before the phone's typefaces, each drawn in its own face;
    - `faces` includes every built-in font;
    - the names are data, not strings.
  - `licence_ofl.txt`: the Geist notice, then the ten fonts' copyright lines, then the OFL 1.1 text.
  - The components string, in English: "Geist and Geist Mono, by Vercel in collaboration with basement.studio; and the display fonts Bebas Neue, Anton, Archivo Black, Abril Fatface, Pacifico, Great Vibes, Bangers, Press Start 2P, Audiowide and Monoton, by their designers." It is translated in ms and in, with the font names kept.
  - The Storage rows. Their labels:

    | Key | en | ms | in |
    |---|---|---|---|
    | `storage_art` | Stickers, shapes and backgrounds | Pelekat, bentuk dan latar | Stiker, bentuk, dan latar |
    | `storage_templates` | Saved templates | Templat disimpan | Template tersimpan |
- [ ] **Step 5: Run** `./gradlew --offline -q :core:media:testDebugUnitTest :core:data:testDebugUnitTest :feature:editor:testDebugUnitTest :feature:settings:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 6: Commit** — `git add core/media core/data core/testing feature && git commit -m "feat(fonts): ten bundled display fonts with their licences; art and template storage rows"`.

### Task 7: Thirty templates

**Files:**
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/template/TemplateLibrary.kt`, `TemplateDsl.kt`
- Test: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/template/TemplateLibraryTest.kt`; `core/media/src/test/kotlin/com/frameflow/studio/core/media/art/TemplateLibraryAssetsTest.kt`

**Interfaces:**
- Consumes: Task 2's model; `MusicTrack`; Task 4's sticker ids, Task 5's sound ids and Task 6's font ids, as strings.
- Produces: `object TemplateLibrary { val all: List<Template>; fun byId(id: String): Template? }`, plus small internal builders in `TemplateDsl.kt` (e.g. `slots(n, beats, …)`, `title(text, font, …)`) so the data stays short.

The thirty, in this order (aspect per category; tempo = the track's BPM; Slots counts media slots, "+1 card" an `ff-bg:` art slot):

| id | Name | Category | Track | Slots | Character |
|---|---|---|---|---|---|
| beat-drop | Beat Drop | TRENDING | pulse-drive | 10 | 2-beat cuts, zoom transitions, shake on accents, bass drop at beat 0, Anton title |
| glow-up | Glow Up | TRENDING | party-lights | 8 | glow, pop texts, sparkle stickers |
| rapid-fire | Rapid Fire | TRENDING | quick-cuts | 12 | 1–2-beat cuts, glitch, Bebas title |
| widescreen | Widescreen | CINEMATIC | wide-horizons | 6 | teal_orange, 4-beat slots, dissolves, Abril title |
| night-drive | Night Drive | CINEMATIC | neon-rush | 8 | noir and dusk looks, slow zoom-ins, film grain |
| epic-reveal | Epic Reveal | CINEMATIC | still-water | 6 | dip from black, light leak, closing title |
| level-up | Level Up | GAMING | quick-cuts | 10 | glitch transitions, Press Start title, stars |
| pixel-rush | Pixel Rush | GAMING | neon-rush | 8 | VHS, Press Start texts, lightning sticker |
| victory-lap | Victory Lap | GAMING | pulse-drive | 8 | shake on accents, Bangers title, trophy, applause |
| passport | Passport | TRAVEL | open-road | 8 | warm, map pin, slides, Bebas title |
| road-trip | Road Trip | TRAVEL | open-road | 10 | paper plane, pans on photos |
| island-days | Island Days | TRAVEL | golden-hour | 8 | vivid, sun sticker, Pacifico title |
| daily-dump | Daily Dump | SOCIAL | feed-loop | 12 | quick cuts, pop text |
| story-time | Story Time | SOCIAL | clear-path | 6 | speech bubble, three text lanes, typewriter |
| loop-it | Loop It | SOCIAL | feed-loop | 6 | zoom transitions, Bangers |
| launch-day | Launch Day | BUSINESS | clear-path | 6 | clean, Archivo Black title, check sticker, notification |
| spotlight | Spotlight | BUSINESS | pulse-drive | 8 | slides, corner-marks frame |
| team-update | Team Update | BUSINESS | still-water | 6 | calm dissolves, lower-third texts |
| portfolio | Portfolio | PHOTOGRAPHY | still-water | 8 | prefers photos, slow zooms, matte |
| contact-sheet | Contact Sheet | PHOTOGRAPHY | late-tape | 8 | film-strip frame, mono, shutter sounds |
| golden-light | Golden Light | PHOTOGRAPHY | golden-hour | 6 | warm, instant-photo frame |
| party-time | Party Time | BIRTHDAY | party-lights | 8 | balloons, party hat, confetti, pop title |
| make-a-wish | Make a Wish | BIRTHDAY | paper-memories | 6 | cake, sparkle sound, Great Vibes title |
| birthday-burst | Birthday Burst | BIRTHDAY | party-lights | 10 | burst sticker, flash cuts, Bangers |
| memory-lane | Memory Lane | SLIDESHOW | paper-memories | 10 | prefers photos, Ken Burns, dissolves, vintage |
| seasons | Seasons | SLIDESHOW | still-water | 8 | slides, pastel |
| family-album | Family Album | SLIDESHOW | late-tape | 8 | instant-photo frame, fade look |
| bold-intro | Bold Intro | INTRO_OUTRO | pulse-drive | 1 +1 card | huge Anton title popping in, boom |
| neon-title | Neon Title | INTRO_OUTRO | neon-rush | 2 | Monoton title, glow, rise |
| the-end | The End | INTRO_OUTRO | clear-path | 1 +1 card | closing "Thanks for watching" title, chime |

- [ ] **Step 1: Write the failing tests** — `TemplateLibraryTest`:
  - `thereAreThirtyTemplatesThreeInEachCategory`; `idsAndNamesAreUnique`; `everyTemplateIsValid`.
  - `aspectsFollowTheirCategory` — CINEMATIC, BUSINESS, SLIDESHOW and INTRO_OUTRO 16:9; PHOTOGRAPHY 4:5; the rest 9:16.
  - `everyTemplateHasLibraryMusicAtItsTempo` — `music.trackId` is a `MusicTrack` id and `tempoBpm == track.bpm`.
  - `lengthsSuitTheirKind` — intros and outros 3–8 s at their tempo, the others 8–30 s.
  - `introsHaveOneOrTwoMediaSlotsABigTitleAndASound` — a text of size ≥ 0.12 with an enter animation, and at least one sound.
  - `everyOtherTemplateHasATitleAndFourSlotsOrMore`.

  `TemplateLibraryAssetsTest` (core:media, Robolectric), the cross-check:
  - every text font id is a `BuiltinFont` id or `system:` + one of `TextStyle.SYSTEM_FONTS`;
  - every overlay URI and every card draws (`ArtPainter.draw != null`);
  - every sound id is a `Sound`;
  - every `builtin:` look is one of `BuiltInLooks`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:autoedit:test --tests '*TemplateLibraryTest'`. Expected: FAIL, unresolved `TemplateLibrary`.
- [ ] **Step 3: Implement** the thirty from the table:
  - Use the app's own transitions, looks, effects, `builtin:` fonts, stickers, frames and sounds.
  - Give each template its own two poster colours.
  - Write the placeholders as short display words, e.g. "LEVEL UP", "Our trip", "Happy birthday".
- [ ] **Step 4: Run** `./gradlew --offline -q :core:autoedit:test --tests '*TemplateLibraryTest' :core:media:testDebugUnitTest --tests '*TemplateLibraryAssetsTest'`. Expected: PASS.
- [ ] **Step 5: Commit** — `git add core/autoedit core/media && git commit -m "feat(templates): thirty original templates, three in each category"`.

### Task 8: The template builder

**Files:**
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/template/BeatClock.kt`, `SlotFilling.kt`, `WindowPicker.kt`, `TemplateBuilder.kt`
- Modify: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/plan/Scoring.kt`, `PlanStyling.kt`, `AutoEditPlanner.kt`
- Test: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/template/BeatClockTest.kt`, `SlotFillingTest.kt`, `WindowPickerTest.kt`, `TemplateBuilderTest.kt`

**Interfaces:**
- Consumes:
  - From Part A: `PlanItem`, `PlanMusic`, `BeatGrid`, `LeftOut`, `LeftOutReason`, `Footage`, `FootageChooser`'s 0.25 s step, and `PlanStyling.fillScale` / `photoMotion`.
  - From Task 2: the template model.
- Produces:
  - `class BeatClock(music: PlanMusic?, tempoBpm: Float) { fun timeUs(beat: Double): Long }`
  - `interface TemplateMedia { fun art(uri: String): MediaAsset?; fun sound(id: String): MediaAsset? }`
  - `data class TemplateRequest(val template: Template, val items: List<PlanItem>, val pinned: Map<Int, PlanItem> = emptyMap(), val music: PlanMusic?, val scale: Float = 1f, val texts: List<String>? = null, val media: TemplateMedia, val resolution: ResolutionPreset, val frameRate: Int, val nowMillis: Long, val newId: () -> String)` — `texts` holds one entry per template text; null keeps the placeholders
  - `data class SlotFill(val slot: Int, val item: PlanItem?, val sourceStartUs: Long)` — `item` is null for a card slot
  - `data class TemplatePlan(val document: ProjectDocument, val durationUs: Long, val fills: List<SlotFill>, val leftOut: List<LeftOut>, val weakBeat: Boolean) { val clipCount: Int }`
  - `object TemplateBuilder`, with:
    - `val SCALES = listOf(0.5f, 0.75f, 1f, 1.5f, 2f)`;
    - `fun scaledBeats(beats: Float, scale: Float): Float`;
    - `fun lengthUs(template: Template, music: PlanMusic?, scale: Float): Long`;
    - `fun build(request: TemplateRequest): TemplatePlan`.
  - Internal: `SlotFilling.assign(slots, items, pinned, fits: (PlanItem, Int) -> Boolean): Assignment` (an item per slot, plus what was left out); `WindowPicker.next(footage: Footage, windowUs: Long, taken: List<LongRange>): Long`.
  - In `plan`:
    - `Scoring(items, motionTarget: Float, soundWeight: Float)`, with the old `(items, style)` constructor delegating to it;
    - `PlanStyling.correction(samples: List<AnalysisSample>): Adjustments`, split out of `grade`;
    - the planner's music track rule, moved to an internal function both builders call.

The rules, each pinned by a test below:
1. **Beat clock.**
   - With music, beat 0 is at `music.startUs` on the music's grid. Integer beats are the grid's beats at or after that point, shifted to timeline time; fractional beats interpolate.
   - Past the grid's last beat, and for a grid with no beats, times go on at the grid's `beatUs`. Without music, `beat × 60 000 000 / tempoBpm`.
2. **Scale.** A slot lasts `scaledBeats(beats, scale)` = `beats × scale` rounded to the nearest half beat (halves up), never under 0.5. Cut k sits at `timeUs(Bₖ)`, where Bₖ is the scaled beats before slot k. The edit lasts `timeUs(B_n)`, whatever the song's length.
3. **Assignment.**
   - Slots take the picked items in order, in rounds, so with fewer items than slots they are reused in order.
   - Within a round, a PREFER_VIDEO slot takes the next unused video if any remains, and a PREFER_PHOTO slot the next photo; otherwise a slot takes the next item.
   - A pinned slot keeps its item. A card slot takes none.
   - An item that cannot fill a slot is passed over for the next one. This means a video shorter than the slot's length × `MIN_SPEED`, or a video without analysis (left out as UNREADABLE, as in the planner).
   - An item that fills no slot is left out as TOO_SHORT. Items beyond the slots are left out as NO_ROOM. A photo needs no analysis.
4. **Windows.**
   - A video's uses, in slot order, take `WindowPicker.next`: the best-scoring window that overlaps none already taken, else the best of all. Starts step 0.25 s from 0, in whole milliseconds; the earliest of equals wins.
   - The score is `Footage.windowScore`, with `Scoring(items, motionTarget = 0.5f, soundWeight = 0f)`.
   - A video shorter than its window × speed plays all of itself, at the lower speed that fills the slot.
5. **Clips.**
   - Transitions: `slot.transition` becomes a `Transition` of `beats` × the local beat length, kept within `Transition.MIN_US..MAX_US` and centred on its cut (Part A's `clipUs`). The track is `packed()`.
   - Placement is `slot.placement`, or the fill scale.
   - The grade is `slot.grade` with `PlanStyling.correction` added to its exposure, contrast and saturation, kept within their limits.
   - Effects are `slot.effects`.
   - Motion: photos follow `slot.motion`. ZOOM_IN and ZOOM_OUT use `photoMotion` at zoom 1.12, with `Rng(slot index + 1)`. PAN_LEFT and PAN_RIGHT run at the fill scale × 1.12, with centre x moving from 0.54 to 0.46 or back.
6. **Texts.**
   - One TEXT track per lane used. A text runs from `timeUs(startBeat × scale)` to `timeUs((startBeat + beats) × scale)`, cut at the end.
   - `texts[i]`, trimmed and at most `TextClip.MAX_TEXT`, replaces placeholder i; a blank one leaves the text out.
7. **Overlays.** Each overlay's `media.art(uri)` becomes a photo clip over the same beats, laid first-fit on up to three overlay lanes. One that the media cannot give, or that finds no lane, is left out.
8. **Music and sounds.**
   - The music track follows Auto Edit's rule, at full volume, and the main track is muted. Without music, the clips keep their sound.
   - Each sound's `media.sound(id)` starts at `timeUs(beat × scale)` on up to five audio lanes, trimmed at the end; one past the end or without a lane is left out.
9. **Document.** A VIDEO project named after the template, with:
   - canvas `template.aspect`, `request.resolution`, `request.frameRate` and `backgroundArgb = template.canvasArgb`;
   - each asset used once;
   - `weakBeat` from the music's grid.

- [ ] **Step 1: Write the failing tests:**
  - `BeatClockTest`:
    - `beatsFollowTheMusicGrid` — a grid with beats every 500 ms and `startUs` 1 s: `timeUs(1.0) == 500_000`.
    - `halfBeatsInterpolate`.
    - `cutsPastTheSongKeepItsTempo` — a 10-beat grid: `timeUs(14.0) == 7_000_000`.
    - `withoutMusicTheTempoTimesTheBeats` — 120 BPM: `timeUs(4.0) == 2_000_000`.
    - `aSilentGridFallsBackToTheTempo`.
  - `SlotFillingTest`:
    - `itemsFillSlotsInPickedOrder`.
    - `fewerItemsAreReusedInOrder` — 3 items in 7 slots go 0, 1, 2, 0, 1, 2, 0.
    - `hintsPreferTheirKindWithinARound` — slots V, P, V, P with items p1, p2, v1, v2 get v1, p1, v2, p2.
    - `pinnedSlotsKeepTheirItem`.
    - `extraItemsAreLeftOutAsNoRoom`.
    - `anItemThatFitsNoSlotIsLeftOutAsTooShort`.
    - `aVideoWithoutAnalysisIsUnreadable`.
  - `WindowPickerTest`:
    - `theFirstUseTakesTheBestWindow`.
    - `aReusedVideoGivesItsNextBestWindow` — the best footage at 2 s, the next best at 6 s: 2 s, then 6 s.
    - `whenEveryWindowIsTakenTheBestIsReused`.
    - `windowsAvoidShotBoundaries`.
    - `windowsStayInsideTheMedia`.
  - `TemplateBuilderTest`:
    - `durationScaleRoundsToHalfBeats` — 1×0.75 → 1.0, 1×0.5 → 0.5, 2×0.75 → 1.5, 3×0.5 → 1.5, 1×1.5 → 1.5.
    - `cutsLandOnTheBeatsWithin1Ms` — each clip's start plus half its transition is `timeUs(Bₖ)`.
    - `transitionsAreCentredAndWithinLimits`.
    - `fastestScaleKeepsEveryClipValid` — ×0.5 at 150 BPM, twelve 1-beat slots with 1-beat transitions: every clip ≥ `MIN_CLIP_US`, every transition valid, every cut on a half beat within 1 ms.
    - `aShortVideoIsSlowedToFill`.
    - `artSlotsShowTheirCard` — the clip's asset URI is the card's.
    - `photoMotionFollowsTheSlot`.
    - `darkFootageIsLifted` — samples with mean luma 0.2 give exposure > 0.
    - `textsFollowTheBeatsAndTheirReplacements`.
    - `aBlankTextIsLeftOut`.
    - `overlaysBecomeOverlayClips` — a sticker at beat 4 for 2 beats at 120 BPM runs 2.0–3.0 s.
    - `musicCoversTheEditAndMutesTheClips`.
    - `withoutMusicTheClipsKeepTheirSound`.
    - `soundsLandOnTheirBeats`.
    - `artTheMediaCannotGiveIsLeftOut`.
    - `theEditIsAnOrdinaryProject` — the main track equals its `packed()`, lanes are within `maxTracks`, and every clip's asset is in `assets`.
    - `theSameRequestGivesTheSamePlan`.
    - `lengthAtEachScale` — `lengthUs(t, null, 2f) == 2 × lengthUs(t, null, 1f)` for whole-beat slots.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:autoedit:test --tests '*.template.*'`. Expected: FAIL, unresolved `BeatClock`, `TemplateBuilder`.
- [ ] **Step 3: Implement** the four files and the three `plan` changes, following the rules above.
- [ ] **Step 4: Run** `./gradlew --offline -q :core:autoedit:test`. Expected: PASS — Part A's planner tests included, since `Scoring`, `PlanStyling` and the music track only moved.
- [ ] **Step 5: Commit** — `git add core/autoedit && git commit -m "feat(templates): the builder fills a template's slots on the music's beats"`.

### Task 9: Saving a project as a template

**Files:**
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/template/TemplateMaker.kt`
- Test: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/template/TemplateMakerTest.kt`

**Interfaces:**
- Consumes: Task 2's model; `OwnedMedia` (art, sound and music URIs); `MusicTrack.byId`; Task 8's `TemplateBuilder` (in a test).
- Produces: `data class LeftOutOfTemplate(val clips: Int, val media: Int, val audio: Int) { val any: Boolean }`; `data class TemplateDraft(val template: Template?, val leftOut: LeftOutOfTemplate)`; `object TemplateMaker { fun fromProject(document: ProjectDocument, name: String, id: String): TemplateDraft }`.

The rules:
- **Tempo.** The first audio clip whose asset is `ff-music:` of a known track gives the tempo and `TemplateMusic(trackId, startBar = round(sourceStartUs / barUs))`. Without one, the tempo is 120 and there is no music.
- **Slots.** The first 16 main clips become slots.
  - Cut 0 is at 0; each later cut is the clip's start plus half its transition; the last ends at the track's end.
  - A slot's beats are its run ÷ the beat length, rounded to the half beat, at least 0.5.
  - A transition keeps its kind, with its beats rounded to the quarter within 0.25..4.
  - Speed, grade, effects and placement are kept.
  - Motion comes from a photo's first and last keyframes: a larger scale is ZOOM_IN, a smaller ZOOM_OUT, centre x falling PAN_LEFT, rising PAN_RIGHT, otherwise NONE.
  - The hint follows the clip's kind. A clip of an `ff-bg:` card keeps the card as `art`.
  - Clips past 16 are counted in `clips`.
- **Texts.** Each TEXT track is a lane in track order, and its texts become placeholders, timed to the quarter beat and kept inside the template.
- **Overlays.** Overlay clips of `isOverlayArt` URIs become `TemplateOverlay`s, at their first keyframe's placement or their own. Other overlay clips are counted in `media`.
- **Sounds.** Audio clips of `ff-sound:` URIs become `TemplateSound`s. Other audio, apart from the library music, is counted in `audio`.
- **The rest.** Aspect and canvas colour come from the canvas; `category` is null; the name is trimmed to 60.
- **No template.** A project with no media clip on the main track gives `template == null`.

- [ ] **Step 1: Write the failing tests:**
  - `mainClipsBecomeSlotsInBeatsOfTheLibraryMusic` — at 120 BPM, clips of 2 s and 1 s give 4 and 2 beats.
  - `withoutLibraryMusicTheTempoIs120`.
  - `transitionsBecomeBeats`.
  - `photoKeyframesBecomeMotion`.
  - `textsBecomePlaceholdersOnTheirLanes`.
  - `appArtSoundsAndMusicAreKept`.
  - `ownMediaAndPhoneMusicAreLeftOutAndCounted`.
  - `onlyTheFirstSixteenClipsBecomeSlots`.
  - `aProjectWithoutMediaClipsMakesNoTemplate`.
  - `theTemplateIsValid`.
  - `aSavedTemplateRebuildsTheSameCuts` — `fromProject`, then `TemplateBuilder.build` with the same media and music, gives the project's cut times within 1 ms when its runs are whole half beats.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:autoedit:test --tests '*TemplateMakerTest'`. Expected: FAIL, unresolved `TemplateMaker`.
- [ ] **Step 3: Implement** `TemplateMaker.kt` by the rules.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit** — `git add core/autoedit && git commit -m "feat(templates): turn a project into a template of the app's own media"`.

### Task 10: The template store and catalogue

**Files:**
- Create: `core/data/src/main/kotlin/com/frameflow/studio/core/data/templates/TemplateStore.kt`, `FileTemplateStore.kt`, `TemplateCatalog.kt`; `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeTemplateStore.kt`
- Modify: the `core:data` Hilt module (bind `TemplateStore` to `FileTemplateStore`)
- Test: `core/data/src/test/kotlin/com/frameflow/studio/core/data/templates/FileTemplateStoreTest.kt`, `TemplateCatalogTest.kt`

**Interfaces:**
- Consumes:
  - From Task 2: `TemplateCodec`.
  - From Task 3: `MediaDirectories.templates`.
  - From Task 7: `TemplateLibrary`.
- Produces:
  - `data class SavedTemplate(val template: Template, val savedAtMillis: Long, val poster: File?)`
  - `sealed interface TemplateSave { data class Saved(val id: String); data object Full; data object Failed }`
  - `interface TemplateStore`, with:
    - `val saved: Flow<List<SavedTemplate>>` — newest first; it reads the folder on first collection and then follows every change;
    - `suspend fun save(template: Template, poster: File?): TemplateSave`;
    - `suspend fun rename(id: String, name: String): Boolean`;
    - `suspend fun delete(id: String)`;
    - `companion object { const val MAX_TEMPLATES = 100 }`.
  - `class FileTemplateStore @Inject constructor(dirs: MediaDirectories, @IoDispatcher io: CoroutineDispatcher, clock: Clock) : TemplateStore`.
  - `class TemplateCatalog @Inject constructor(store: TemplateStore)`, with:
    - `val builtIn: List<Template>`;
    - `val saved: Flow<List<SavedTemplate>>`;
    - `suspend fun find(id: String): Template?` — built-in first.
  - `FakeTemplateStore`, keeping templates in memory.

Files:
- `<id>.json` holds `{"savedAtMillis":…,"template":{…}}`, and `<id>.poster` is a copy of the poster.
- Writes go to a temporary file and then a rename.
- A file that does not decode, or holds a template that is not valid, is skipped (and left in place).
- A 101st save gives `Full`, and an I/O error `Failed`.
- A rename to a blank name, or one over 60 characters, returns false.

- [ ] **Step 1: Write the failing tests:**
  - `savedTemplatesAreListedNewestFirst`.
  - `savingKeepsACopyOfThePoster`.
  - `aHundredIsTheLimit`.
  - `renameChangesOnlyTheName`.
  - `renameRefusesABlankName`.
  - `deleteRemovesBothFiles`.
  - `brokenFilesAreSkipped`.
  - `templatesSurviveANewStore`.
  - `TemplateCatalogTest`: `findsBuiltInAndSavedTemplates`; `anUnknownIdIsNull`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:data:testDebugUnitTest --tests '*.templates.*'`. Expected: FAIL, unresolved `FileTemplateStore`.
- [ ] **Step 3: Implement** the store, the catalogue, the binding and the fake.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit** — `git add core/data core/testing && git commit -m "feat(templates): saved templates as json files beside the built-in library"`.

### Task 11: Shared parts for generated edits

**Files:**
- Create: `feature/autoedit/src/main/kotlin/com/frameflow/studio/feature/autoedit/EditMaterials.kt`
- Modify: `AutoEditViewModel.kt`, `AutoEditPreview.kt`, `AutoEditScreen.kt`, `AutoEditSheets.kt` (same package)
- Test: `feature/autoedit/src/test/kotlin/com/frameflow/studio/feature/autoedit/EditMaterialsTest.kt`; Auto Edit's existing tests stay green

**Interfaces:**
- Consumes: `MediaProbe`, `MediaAnalyzer`, `MusicLibrary`, `MusicBeats`, `IdGenerator`, `Clock`, as `AutoEditViewModel` uses them now.
- Produces (internal to `feature:autoedit`):
  - `class LookedMedia(val items: List<PlanItem>, val unreadable: Int)`
  - `sealed interface MadeMusic { data object None; data class Ready(val music: PlanMusic); data class Failed(val firstTime: Boolean) }`
  - `class EditMaterials @Inject constructor(probe: MediaProbe, analyzer: MediaAnalyzer, music: MusicLibrary, beats: MusicBeats, ids: IdGenerator, clock: Clock)`, with:
    - `suspend fun look(uris: List<String>, dates: List<Long>, onProgress: (done: Int, total: Int) -> Unit): LookedMedia`;
    - `suspend fun lookOne(uri: String, dateMillis: Long): PlanItem?`;
    - `suspend fun music(choice: MusicChoice, startBar: Int = 0, onStatus: (MusicStatus) -> Unit): MadeMusic` — it caches made and failed choices per instance.
  - `@Composable fun EditPreview(frame: AspectRatio, player: Player?, isPlaying: Boolean, waiting: Boolean, onTogglePlay: () -> Unit, modifier: Modifier = Modifier)`, keeping the tag `auto_edit_preview`.
  - `@Composable fun LookingProgress(done: Int, total: Int, onCancel: () -> Unit)`.
  - `ChoiceSheet` and `Choice`, made internal.
  - `@Composable fun SaveButtons(saving: Boolean, onEdit: () -> Unit, onExport: () -> Unit)`.

- [ ] **Step 1: Write the failing tests:** `lookKeepsThePickedOrderAndCountsTheUnreadable`; `lookOneGivesNullForAnUnreadableFile`; `libraryMusicIsMadeOnce`; `aFailureIsReportedFirstTimeOnly`; `libraryMusicStartsAtItsBar` (`startBar = 2` at 120 BPM gives `startUs == 4_000_000`).
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:autoedit:testDebugUnitTest --tests '*EditMaterialsTest'`. Expected: FAIL, unresolved `EditMaterials`.
- [ ] **Step 3: Move** `probeAll`, the analysis call and `musicFor`/`libraryMusic`/`phoneMusic` out of `AutoEditViewModel` into `EditMaterials`, and have the view model call it. The view model still owns the statuses and messages. Then generalise the four composables, which Auto Edit's screen keeps using.
- [ ] **Step 4: Run** `./gradlew --offline -q :feature:autoedit:testDebugUnitTest`. Expected: PASS — the 35 earlier tests and the new ones.
- [ ] **Step 5: Commit** — `git add feature/autoedit && git commit -m "refactor(autoedit): share looking, music and the preview with templates"`.

### Task 12: The Templates tab

**Files:**
- Create: `feature/templates/src/main/kotlin/com/frameflow/studio/feature/templates/TemplatesViewModel.kt`, `PosterCard.kt`
- Modify:
  - `TemplatesScreen.kt`;
  - `navigation/TemplatesNavigation.kt` — `templatesScreen(onOpenTemplate: (String) -> Unit)`;
  - `feature/templates/build.gradle.kts`, for Coil;
  - the strings, in en, ms and in. The placeholder's `templates_arrive` and `templates_explained` go.
  - `app/.../FrameflowNavHost.kt`, passing a temporary no-op until Task 16. Record this as a ruling: it is never a dead button, because Task 16 lands before release.
- Test: `feature/templates/src/test/kotlin/com/frameflow/studio/feature/templates/TemplatesScreenTest.kt` (replaced), `TemplatesViewModelTest.kt`

**Interfaces:**
- Consumes:
  - From Task 10: `TemplateCatalog`, `TemplateStore`.
  - `FontLibrary`, as a `FontSource`.
  - From Task 2: `TemplateCategory`.
- Produces:
  - `@HiltViewModel class TemplatesViewModel @Inject constructor(catalog: TemplateCatalog, store: TemplateStore, fonts: FontLibrary, savedState: SavedStateHandle)`, with `uiState: StateFlow<TemplatesUiState>`, `select(chip: TemplateChip)`, `rename(id: String, name: String)` and `delete(id: String)`.
  - `sealed interface TemplateChip { data object Mine; data class Of(val category: TemplateCategory) }`.
  - `data class TemplatePoster(val id: String, val name: String, val top: Long, val bottom: Long, val fontId: String, val lengthUs: Long, val slots: Int, val image: File?, val mine: Boolean)`.
  - `data class TemplatesUiState(val chips: List<TemplateChip>, val selected: TemplateChip, val posters: List<TemplatePoster>, val faces: Map<String, Typeface>)`.

What the tab shows:
- **Chips.** My templates comes first, only while the person has saved one, then the ten categories. The first chip is selected until the person picks another, and the choice survives process death. Deleting the last saved template while My templates is selected selects Trending.
- **Posters.** A two-column grid of 3:4 drawn posters:
  - the template's two colours as a vertical gradient;
  - its name in its first text's font (Sans without one);
  - "15 s · 8 clips".
  A saved template shows its poster image under the name. The posters use no other colour or card.
- **Taps.** Tapping a poster opens its template. Long-pressing a saved one opens a menu: Rename (a dialog with a name field) and Delete (a confirmation). Built-in posters have no menu.

New strings (en / ms / in):

| Key | en | ms | in |
|---|---|---|---|
| `templates_mine` | My templates | Templat saya | Template saya |
| `templates_poster_detail` | %1$s · %2$s | %1$s · %2$s | %1$s · %2$s |
| plural `templates_clips` | %d clips | %d klip | %d klip |
| `templates_rename` | Rename | Namakan semula | Ganti nama |
| `templates_delete` | Delete | Padam | Hapus |
| `templates_rename_title` | Rename template | Namakan semula templat | Ganti nama template |
| `templates_name` | Name | Nama | Nama |
| `templates_delete_title` | Delete this template? | Padam templat ini? | Hapus template ini? |
| `templates_delete_body` | %1$s will be removed. Projects made with it stay. | %1$s akan dibuang. Projek yang dibuat dengannya kekal. | %1$s akan dihapus. Proyek yang dibuat dengannya tetap ada. |
| `templates_cancel` | Cancel | Batal | Batal |
| `templates_save` | Save | Simpan | Simpan |

- [ ] **Step 1: Write the failing tests:**
  - `myTemplatesAppearsFirstOnlyWithSavedTemplates`.
  - `chipsFilterThePosters` — Gaming shows Level Up, Pixel Rush and Victory Lap.
  - `aPosterShowsItsLengthAndClips`.
  - `tappingAPosterOpensItsTemplate`.
  - `longPressOnASavedTemplateOffersRenameAndDelete`.
  - `builtInPostersHaveNoMenu`.
  - `renameAndDeleteReachTheStore`.
  - `deletingTheLastSavedTemplateSelectsTrending`.
  - `theChosenChipSurvivesProcessDeath`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:templates:testDebugUnitTest`. Expected: FAIL, unresolved `TemplatesViewModel`.
- [ ] **Step 3: Implement** the view model, `PosterCard`, the screen, its strings and the navigation signature.
- [ ] **Step 4: Run** `./gradlew --offline -q :feature:templates:testDebugUnitTest :app:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** — `git add feature/templates app && git commit -m "feat(templates): the Templates tab with categories, posters and my templates"`.

### Task 13: The template screen, playing placeholders

**Files:**
- Create:
  - `core/media/src/main/kotlin/com/frameflow/studio/core/media/art/TemplateAssets.kt`;
  - `feature/autoedit/src/main/kotlin/com/frameflow/studio/feature/autoedit/template/TemplateViewModel.kt`, `TemplateUiState.kt`, `TemplateScreen.kt`;
  - `feature/autoedit/src/main/kotlin/com/frameflow/studio/feature/autoedit/navigation/TemplateNavigation.kt`.
- Modify: `feature:autoedit` strings (en, ms, in)
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/art/TemplateAssetsTest.kt`; `feature/autoedit/src/test/kotlin/com/frameflow/studio/feature/autoedit/template/TemplateViewModelTest.kt`, `TemplateScreenTest.kt`

**Interfaces:**
- Consumes:
  - From Task 3: `ArtLibrary` (`ensure`, `asset`, `placeholder`).
  - `SoundLibrary`.
  - From Task 8: `TemplateMedia`, `TemplateBuilder`.
  - From Task 10: `TemplateCatalog`.
  - From Task 11: `EditMaterials`, `EditPreview`.
  - Part A's `CompositionFactory`, `PreviewPlayerFactory` and `RenderPlanner`, used as Auto Edit uses them.
- Produces:
  - `class TemplateAssets @Inject constructor(art: ArtLibrary, sounds: SoundLibrary, clock: Clock)`, with `suspend fun prepare(template: Template): TemplateMedia`. It makes every card, overlay and sound the template names. What cannot be made (an IOException) is not given by the media it returns.
  - The navigation:
    - `@Serializable data class TemplateRoute(val templateId: String)`;
    - `fun NavController.navigateToTemplate(templateId: String)`;
    - `fun NavGraphBuilder.templateScreen(onBack: () -> Unit, onUseTemplate: (templateId: String, slots: Int) -> Unit)`.
  - `TemplateViewModel` (`@AssistedInject`, with the route), with `uiState`, `player`, `effects`, `togglePlay()`, `seekTo(us)`, `onStop()` and `useTemplate()`.
  - `TemplateUiState(stage: TemplateStage /* Loading, Missing, Ready */, name, lengthUs, mediaSlots, musicTitle: String?, frame: AspectRatio, isPlaying, positionUs, preparingMusic: Boolean)`.
  - `TemplateEffect.UseTemplate(templateId, slots)`.

The view model:
1. It finds the template; an unknown id is `Missing`.
2. It prepares the template's assets.
3. It makes a placeholder for each media slot, `art.placeholder(slot number, ArtSizes.forAspect(aspect), now)`, as a photo `PlanItem` pinned to that slot.
4. It makes the template's track ready with `EditMaterials.music(MusicChoice.Library(id), startBar)`; `preparingMusic` is true meanwhile.
5. It builds at ×1 and plays the composition in the player, as Auto Edit does.

The screen: a back button and the name, `EditPreview`, `PlaybackBar`, the line "15 s · 8 clips · Neon Rush", and the primary **Use template** button. `Missing` shows an `FfEmptyState` with Back.

New strings:

| Key | en | ms | in |
|---|---|---|---|
| `template_use` | Use template | Guna templat | Pakai template |
| `template_summary` | %1$s · %2$s · %3$s | (same) | (same) |
| `template_missing` | This template is no longer here | Templat ini sudah tiada | Template ini sudah tidak ada |
| `template_back` | Back | Kembali | Kembali |

- [ ] **Step 1: Write the failing tests:**
  - `TemplateAssetsTest`:
    - `prepareMakesEveryPictureAndSound`;
    - `artThatCannotBeMadeIsLeftOut` — a read-only art directory: `art(uri) == null`, and `build` still succeeds without it.
  - The view model:
    - `placeholdersFillEverySlotAndThePreviewPlays` — the composition was set and play was called;
    - `aMissingTemplateSaysSo`;
    - `useTemplateAsksForAsManyItemsAsMediaSlots` — Bold Intro gives 1.
  - The screen:
    - `showsTheNameLengthClipsAndMusic`;
    - `useTemplateCallsItsAction`;
    - `missingOffersBack`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*TemplateAssetsTest' :feature:autoedit:testDebugUnitTest --tests '*.template.*'`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement** `TemplateAssets`, the route, the view model, the screen and the strings.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit** — `git add core/media feature/autoedit && git commit -m "feat(templates): the template screen plays the template with numbered placeholders"`.

### Task 14: The template result view model

**Files:**
- Create: `feature/autoedit/src/main/kotlin/com/frameflow/studio/feature/autoedit/template/TemplateResultViewModel.kt`, `TemplateResultUiState.kt`
- Modify: `navigation/TemplateNavigation.kt` (the result route)
- Test: `feature/autoedit/src/test/kotlin/com/frameflow/studio/feature/autoedit/template/TemplateResultViewModelTest.kt`

**Interfaces:**
- Consumes:
  - From Task 8: `TemplateBuilder` (`build`, `lengthUs`, `SCALES`).
  - From Task 13: `TemplateAssets`.
  - From Task 11: `EditMaterials`.
  - `ImportMediaUseCase.saveGenerated`, `SettingsRepository`, `CompositionFactory` and `PreviewPlayerFactory`.
- Produces:
  - The navigation:
    - `@Serializable data class TemplateResultRoute(val templateId: String, val uris: List<String>, val dates: List<Long>)`;
    - `fun NavController.navigateToTemplateResult(templateId: String, uris: List<String>, dates: List<Long>)`;
    - `const val TEMPLATE_SLOT_RESULT = "template_slot_pick"`;
    - `@Serializable data class SlotPick(val slot: Int, val uri: String, val dateMillis: Long)`, handed back as JSON in the result screen's `SavedStateHandle` under `TEMPLATE_SLOT_RESULT`.
  - `TemplateResultViewModel` (`@AssistedInject`, with the route). It has `uiState`, `player` and `effects`, and these actions:
    - `setScale(scale: Float)`;
    - `setText(index: Int, text: String)` — it waits 600 ms after the last key;
    - `setMusic(choice: MusicChoice)`;
    - `pickFromPhone()` and `onMusicPicked(uri: String, name: String)`;
    - `replaceSlot(slot: Int)` and `onSlotPicked(pick: SlotPick)`;
    - `togglePlay()`, `seekTo(us: Long)` and `onStop()`;
    - `edit(fallbackName: String)` and `export(fallbackName: String)`.
  - `data class TemplateResultUiState`, with:
    - `stage: AutoEditStage`;
    - `name: String`, `frame: AspectRatio`;
    - `slots: List<SlotThumb>`, `texts: List<TextEntry>`;
    - `music: MusicChoice`, `musicName: String?`, `templateTrackId: String?`, `musicStatus: MusicStatus`;
    - `scale: Float`, `scaleLengthsUs: List<Long>`, `durationUs: Long`;
    - `clipCount: Int`, `leftOut: Int`;
    - `isPlaying: Boolean`, `positionUs: Long`, `saving: Boolean`.
  - `data class SlotThumb(val slot: Int, val number: Int, val uri: String?, val isVideo: Boolean, val atUs: Long, val replaceable: Boolean)`; `data class TextEntry(val placeholder: String, val value: String)`.
  - `TemplateResultEffect`:
    - `PickForSlot(slot)`, `PickMusic`;
    - `OpenEditor(projectId)`, `OpenExport(projectId)`;
    - `ShowMessage(TemplateMessage)`, where `TemplateMessage { MUSIC_FAILED, SAVE_FAILED, CANNOT_USE, TOO_SHORT_FOR_SLOT, MISSING }`.

How it behaves:
- **Looking.** It looks like Auto Edit, with `Looking` progress. Nothing that fills a slot gives `NothingReadable`.
- **Music.** The default is the template's track, from its bar.
- **Rebuilds.** Every change rebuilds the plan in a job that replaces the last one, then sets a new composition on the same player from 0, as Auto Edit does.
- **Replacing a slot.** A pick that cannot be read says `CANNOT_USE`. A pinned video that fits no slot says `TOO_SHORT_FOR_SLOT`, and the pin is dropped.
- **Saving.** Saving is like Auto Edit's: `saveGenerated` with the template's name, guarded against a second tap.
- **Process death.** Scale, texts, the music choice and the pinned picks are kept in `SavedStateHandle` as JSON.
- **A missing template.** A template that is no longer there says `MISSING`, and the stage is `NothingReadable`.

- [ ] **Step 1: Write the failing tests:**
  - `itemsAreLookedAtThenTheTemplatePlays`.
  - `itemsThatFitNoSlotSayNothingUsable` — two 0.2 s videos for 4-beat slots.
  - `scaleRebuildsWithTheNewLength` — ×2 doubles `durationUs`.
  - `scaleLengthsAreShownForEveryScale`.
  - `textsReplaceThePlaceholders`.
  - `aBlankTextLeavesItOut`.
  - `musicChoicesRebuild` — None, another library track, and the phone.
  - `replacingASlotPinsTheNewItem`.
  - `anUnreadableReplacementSaysSo`.
  - `aReplacementTooShortForItsSlotSaysSo`.
  - `editSavesAndOpensTheEditor`.
  - `exportSavesAndOpensExport`.
  - `aSecondTapSavesOnce`.
  - `choicesSurviveProcessDeath` — scale, texts, music and a pinned pick.
  - `onlyTheLatestChoiceReachesThePlayer`.
  - `aMissingTemplateSaysSo`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:autoedit:testDebugUnitTest --tests '*TemplateResultViewModelTest'`. Expected: FAIL, unresolved `TemplateResultViewModel`.
- [ ] **Step 3: Implement** the view model, its state and the route.
- [ ] **Step 4: Run** `./gradlew --offline -q :feature:autoedit:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** — `git add feature/autoedit && git commit -m "feat(templates): fill a template with the picked media, retime, retitle and replace"`.

### Task 15: The template result screen

**Files:**
- Create: `feature/autoedit/src/main/kotlin/com/frameflow/studio/feature/autoedit/template/TemplateResultScreen.kt`, `TemplateResultSheets.kt`
- Modify: `navigation/TemplateNavigation.kt` (`templateResultScreen`), `feature:autoedit` strings (en, ms, in)
- Test: `feature/autoedit/src/test/kotlin/com/frameflow/studio/feature/autoedit/template/TemplateResultScreenTest.kt`

**Interfaces:**
- Consumes:
  - From Task 14: the view model, its state and its effects.
  - From Task 11: `EditPreview`, `PlaybackBar`, `LookingProgress`, `ChoiceSheet`, `Choice` and `SaveButtons`.
  - `MediaThumbnail` from `core:ui`.
- Produces: `fun NavGraphBuilder.templateResultScreen(onBack: () -> Unit, onReplaceSlot: (slot: Int) -> Unit, onPickMusic: () -> Unit, onOpenEditor: (projectId: String) -> Unit, onOpenExport: (projectId: String) -> Unit)`. It reads the gallery's `TEMPLATE_SLOT_RESULT` and Part A's music hand-back result from its own `SavedStateHandle`, and passes them to the view model.

The screen, from top to bottom:
- A back button and the template's name.
- The preview and the playback bar.
- **The slot strip.** Numbered 56 dp thumbnails: the window's frame of a video, the photo, or the card. Tapping a media slot replaces it; a card slot has no click action.
- **Three rows:**
  - Texts — the first text, or "3 texts";
  - Music — the track's name, From your phone, or No music;
  - Duration — "×1 · 15 s".
- **The summary**, "15 s · 8 clips", with "· 1 left out" when there is one.
- **Edit and Export.**

While looking, it shows `LookingProgress`. When nothing could be used, it shows an `FfEmptyState` with Back.

The sheets:
- **Texts:** a text field for each placeholder, labelled with the placeholder.
- **Music:** the template's track first (detail "Template's music"), then the other library tracks, From your phone, and No music.
- **Duration:** the five scales, each with its length, e.g. "×0.5 · 8 s".

New strings (en; ms and in translated in the same step):

| Key | en |
|---|---|
| `template_result_texts` | Texts |
| plural `template_result_text_count` | %d texts |
| `template_result_music` | Music |
| `template_result_template_music` | Template's music |
| `template_result_from_phone` | From your phone |
| `template_result_no_music` | No music |
| `template_result_duration` | Duration |
| `template_result_scale` | ×%1$s · %2$s |
| `template_result_slot` | Clip %1$d |
| `template_result_replace` | Replace clip %1$d |
| `template_result_card` | Card %1$d |
| `template_result_left_out` | %1$s · %2$d left out |
| `template_result_nothing` | None of these can fill the template |
| `template_result_nothing_body` | Pick photos or longer videos. |
| `template_message_music_failed` | That music could not be used |
| `template_message_save_failed` | The project could not be saved |
| `template_message_cannot_use` | That file cannot be used |
| `template_message_too_short` | That video is too short for this clip |
| `template_message_missing` | This template is no longer here |

- [ ] **Step 1: Write the failing tests:**
  - `theSlotStripShowsEverySlotNumbered`.
  - `tappingASlotAsksToReplaceIt`.
  - `cardSlotsCannotBeReplaced` — `assertHasNoClickAction()`.
  - `theTextsSheetEditsPlaceholders`.
  - `theDurationSheetShowsSeconds` — "×2 · 30 s".
  - `theMusicSheetOffersTheTemplatesTrackLibraryPhoneAndNone`.
  - `editAndExportCallTheirActions`.
  - `lookingShowsProgress`.
  - `nothingUsableOffersBack`.
  - `leftOutItemsAreCounted`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:autoedit:testDebugUnitTest --tests '*TemplateResultScreenTest'`. Expected: FAIL, unresolved `TemplateResultContent`.
- [ ] **Step 3: Implement** the screen, its sheets, its strings and `templateResultScreen`.
- [ ] **Step 4: Run** `./gradlew --offline -q :feature:autoedit:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** — `git add feature/autoedit && git commit -m "feat(templates): the template result screen with slots, texts, music and duration"`.

### Task 16: Gallery modes for templates, and the template flow

**Files:**
- Modify:
  - `feature/gallery/src/main/kotlin/com/frameflow/studio/feature/gallery/GalleryMode.kt`;
  - `navigation/GalleryNavigation.kt`;
  - `GalleryViewModel.kt`;
  - `GalleryScreen.kt`;
  - the gallery strings, in en, ms and in;
  - `core/data/src/main/kotlin/com/frameflow/studio/core/data/importing/ImportMediaUseCase.kt`;
  - `app/src/main/kotlin/com/frameflow/studio/navigation/FrameflowNavHost.kt`.
- Test: `GalleryViewModelTest`, `ImportMediaUseCaseTest`, and the app's navigation tests

**Interfaces:**
- Consumes:
  - From Task 1: `replaceClipMedia`.
  - From Tasks 13–15: the template routes, `TEMPLATE_SLOT_RESULT` and `SlotPick`.
  - From Task 12: `templatesScreen(onOpenTemplate)`.
- Produces:
  - Three gallery modes, each picking videos and photos:
    - `GalleryMode.TEMPLATE`, at most `Template.MAX_SLOTS`;
    - `TEMPLATE_SLOT`, one;
    - `REPLACE_CLIP`, one.
  - `GalleryRoute(…, val templateId: String? = null, val slot: Int? = null, val clipId: String? = null, val limit: Int? = null)`, with `navigateToGallery` taking the same named parameters.
  - `galleryScreen`'s `onPicked` receives the `GalleryRoute` in place of the mode.
  - `enum class ReplaceResult { REPLACED, UNREADABLE, TOO_SHORT }`.
  - `suspend fun ImportMediaUseCase.replaceClip(session: ProjectSession, clipId: String, item: ImportItem): ReplaceResult` — one `session.edit`.
  - `GalleryMessage.TooShortToReplace`.

What each mode does:
- TEMPLATE picks at most `limit`, and hands over the picks in order with their dates (`GalleryEffect.Picked`).
- TEMPLATE_SLOT hands over its one pick.
- REPLACE_CLIP replaces the clip in the project and finishes. It says `CannotUse` when the file cannot be read, and `TooShortToReplace` when the clip refuses it.

The navigation:
- **Templates.** The tab opens a template. **Use template** opens the gallery in TEMPLATE mode, with `templateId` and `limit = slots`.
- **The result screen.**
  - A TEMPLATE pick opens the result screen, with the gallery left underneath (as for Auto Edit).
  - Replacing a slot opens TEMPLATE_SLOT. Its pick is written as `SlotPick` JSON to the previous entry's `SavedStateHandle[TEMPLATE_SLOT_RESULT]`, then the gallery pops.
  - The result screen's music uses Part A's `pickMusicForAutoEdit()` hand-back.
- **Saving.** Edit and Export pop up to the TEMPLATE gallery (inclusive) before opening the editor (and export), so Back returns to the template.

New strings:

| Key | en | ms | in |
|---|---|---|---|
| `gallery_title_template` | Fill the template | Isi templat | Isi template |
| `gallery_title_replace_clip` | Replace clip | Ganti klip | Ganti klip |
| `gallery_message_too_short` | This video is too short for the clip | Video ini terlalu pendek untuk klip itu | Video ini terlalu pendek untuk klip itu |

The modes reuse the existing "Next", "Replace" and "Checking" strings.

- [ ] **Step 1: Write the failing tests:**
  - The gallery:
    - `templateModeHandsOverInPickedOrder`;
    - `templateModePicksNoMoreThanItsLimit`;
    - `templateSlotHandsOverOne`;
    - `replaceClipReplacesAndFinishes`;
    - `aVideoTooShortToReplaceSaysSo`;
    - `anUnreadableReplacementSaysSo`.
  - The importer:
    - `replaceClipKeepsTheClipsLength`;
    - `replaceClipOfAnUnreadableFile`;
    - `replaceClipTooShort`.
  - The app: `aTemplatePickOpensTheResult`; `aSlotPickIsHandedBack`, in the style of the existing navigation tests.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:gallery:testDebugUnitTest :core:data:testDebugUnitTest --tests '*ImportMediaUseCaseTest' :app:testDebugUnitTest`. Expected: FAIL, unresolved `GalleryMode.TEMPLATE` and `replaceClip`.
- [ ] **Step 3: Implement** the modes, the route fields, `replaceClip`, the strings and the wiring.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit** — `git add feature/gallery core/data app && git commit -m "feat(templates): gallery modes and navigation from a template to its result"`.

### Task 17: Replace and Save as template in the editor

**Files:**
- Modify:
  - `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/EditorToolbar.kt`;
  - `EditorViewModel.kt`;
  - `EditorScreen.kt` (the menu and a dialog);
  - `EditorUiState.kt` and the effects file;
  - `navigation/EditorNavigation.kt` (`onReplaceClip`);
  - the editor strings, in en, ms and in;
  - `FrameflowNavHost.kt`.
- Test: the editor's view model and screen tests (new files `ReplaceAndTemplateTest.kt`, `SaveTemplateDialogTest.kt`)

**Interfaces:**
- Consumes:
  - From Task 9: `TemplateMaker`.
  - From Task 10: `TemplateStore`.
  - From Task 16: `GalleryMode.REPLACE_CLIP`.
  - The project's thumbnail file, from the repository as Projects shows it.
- Produces:
  - `Tool.REPLACE`, among a selected main clip's tools, after DURATION.
  - `EditorEffect.ReplaceClip(projectId: String, clipId: String)`.
  - The view model's actions: `replaceClip()`, `openSaveAsTemplate()`, `dismissSaveAsTemplate()` and `saveAsTemplate(name: String)`.
  - `EditorUiState.saveTemplate: SaveTemplateDialog?`, where `data class SaveTemplateDialog(val name: String, val keepsAll: Boolean, val tooMany: Boolean)`.
  - `editorScreen(…, onReplaceClip: (projectId: String, clipId: String) -> Unit)`.

How it behaves:
- **Replace.** The gallery's edit comes back through the session, as relinking does, and one Undo brings the old media back.
- **The menu.** Save as template shows for a video project with a media clip on its main track.
- **The dialog.** It holds:
  - a name field, set to the project's name;
  - the note on what is kept and what is not;
  - when there are more than 16 clips, the line about them;
  - Cancel and Save.
- **Saving.**
  1. It makes `TemplateMaker.fromProject(document, name, "mine-" + ids.newId())`.
  2. It saves it with the project's thumbnail as the poster.
  3. It tells `TemplateSaved`, `TemplatesFull` or `TemplateSaveFailed`.

New strings:

| Key | en | ms | in |
|---|---|---|---|
| `editor_tool_replace` | Replace | Ganti | Ganti |
| `editor_menu_save_template` | Save as template | Simpan sebagai templat | Simpan sebagai template |
| `editor_save_template_name` | Name | Nama | Nama |
| `editor_save_template_note` | The template keeps the timing, transitions, looks, texts, stickers, sounds and the app's music. Your own photos, videos and music are not kept: each clip becomes a slot to fill. | Templat menyimpan masa, peralihan, rupa, teks, pelekat, bunyi dan muzik aplikasi. Foto, video dan muzik anda sendiri tidak disimpan: setiap klip menjadi slot untuk diisi. | Template menyimpan waktu, transisi, tampilan, teks, stiker, suara, dan musik aplikasi. Foto, video, dan musik Anda sendiri tidak disimpan: setiap klip menjadi slot untuk diisi. |
| `editor_save_template_many` | Only the first 16 clips become slots. | Hanya 16 klip pertama menjadi slot. | Hanya 16 klip pertama yang menjadi slot. |
| `editor_save_template_save` | Save | Simpan | Simpan |
| `editor_message_template_saved` | Saved to My templates | Disimpan ke Templat saya | Disimpan ke Template saya |
| `editor_message_templates_full` | You have 100 templates. Delete one to save another. | Anda ada 100 templat. Padam satu untuk menyimpan yang lain. | Anda punya 100 template. Hapus satu untuk menyimpan yang lain. |
| `editor_message_template_failed` | The template could not be saved | Templat tidak dapat disimpan | Template tidak dapat disimpan |

- [ ] **Step 1: Write the failing tests:**
  - `replaceAsksTheGalleryForTheSelectedClip`.
  - `replaceIsOneUndoStep` — after the session replaces clip b, one undo restores its asset and source.
  - `saveAsTemplateStoresATemplateWithThePoster`.
  - `saveAsTemplateWhenFullSaysSo`.
  - `theDialogSaysWhatIsNotKept`.
  - `theDialogWarnsAboutClipsPastSixteen`.
  - `theMenuOffersSaveAsTemplateOnlyWithAClip`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*ReplaceAndTemplateTest' --tests '*SaveTemplateDialogTest'`. Expected: FAIL, unresolved `Tool.REPLACE`.
- [ ] **Step 3: Implement** the tool, the effect, the dialog, the menu item, the strings and the wiring. If the design system has no swap icon, add one in the style of the existing `FfIcons`.
- [ ] **Step 4: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest :app:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** — `git add feature/editor core/designsystem app && git commit -m "feat(editor): replace a clip's media and save a project as a template"`.

### Task 18: Stickers, Shapes and Frames in the editor

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/art/ArtPanels.kt`, `ArtLabels.kt`
- Modify: `EditorToolbar.kt` (three tools after OVERLAY, their panels), `EditorViewModel.kt`, `EditorUiState.kt`, the editor strings (en, ms, in)
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/art/ArtPanelsTest.kt`, `ArtToolsTest.kt` (view model)

**Interfaces:**
- Consumes:
  - From Task 3: `ArtLibrary` and `ArtPainter.preview`.
  - From Task 4: `StickerArt`.
  - From Task 1: `ShapeKind`, `addOverlay`, `addFrameOverlay`, `ArtSizes`.
  - From Task 3: `FrameArt` and `Backdrop`'s solids, used as the shape colours.
- Produces:
  - `Tool.STICKERS`, `Tool.SHAPES` and `Tool.FRAMES`, with their `EditorTool` entries.
  - The view model's actions:
    - `addSticker(sticker: StickerArt)`;
    - `addShape(kind: ShapeKind)`, with `setShapeColor(argb: Int)` and `setShapeFilled(filled: Boolean)`;
    - `addFrame(frame: FrameArt)`.
  - `EditorUiState.shape: ShapeChoice(argb: Int, filled: Boolean)`.
  - `EditorMessage.ArtFailed`.

How each action works:
1. It makes the art's PNG with `ArtLibrary.ensure`. An IOException says `ArtFailed` and changes nothing.
2. It adds the art as one undoable edit, and selects the new overlay:
   - a sticker or shape at the playhead for 3 s, at half size (`addOverlay`);
   - a frame covering the picture, at `frameUri(id, ArtSizes.forAspect(canvas))` (`addFrameOverlay`).
3. When three overlay lanes are full, it says the existing no-room message.

The editor's readability check also makes a missing art file again with `ArtLibrary.ensure`, as it does for sounds and music, so a project made on another version or after the files were cleared opens whole.

The panels:
- **Stickers:** a grid of the thirty, previews drawn off the main thread.
- **Shapes:** the eight kinds; then a swatch row of the twelve solid colours; then Filled and Outline chips.
- **Frames:** the six frames, previewed at the canvas's shape.

Every item has its label as its content description. The labels are strings (en, ms, in):
- the thirty stickers, by their ids;
- the eight shapes: Rectangle, Rounded, Circle, Triangle, Star, Heart, Line, Arrow;
- the six frames: Instant photo, Film strip, Vignette, Dotted, Thirds grid, Corner marks;
- the tools: `editor_tool_stickers` (Stickers / Pelekat / Stiker), `editor_tool_shapes` (Shapes / Bentuk / Bentuk), `editor_tool_frames` (Frames / Bingkai / Bingkai);
- `editor_shape_filled` (Filled / Berisi / Terisi), `editor_shape_outline` (Outline / Garis luar / Garis tepi);
- `editor_message_art_failed` (That picture could not be made. Free some storage and try again. / Gambar itu tidak dapat dibuat. Kosongkan sedikit storan dan cuba lagi. / Gambar itu tidak dapat dibuat. Kosongkan sebagian penyimpanan lalu coba lagi.).

- [ ] **Step 1: Write the failing tests:**
  - `aStickerGoesOverThePictureAtThePlayhead` — an OVERLAY clip at the playhead lasting 3 s, with asset `ff-sticker:heart`, selected.
  - `aShapeUsesTheChosenColourAndStyle` — the URI is `ff-shape:star-<colour>-outline`.
  - `aFrameCoversThePictureToTheEnd`.
  - `noRoomForAnotherOverlaySaysSo`.
  - `artThatCannotBeMadeSaysSo` — a fake `ArtLibrary` directory that cannot be written.
  - `addingArtIsOneUndoStep`.
  - `aMissingArtFileIsMadeAgain` — a project holding `ff-sticker:heart` with no file reads as readable, and the file exists afterwards.
  - The panels: `theStickerGridOffersThirty`; `everyArtItemHasALabel`; `theShapePanelShowsColoursAndStyles`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*.art.*'`. Expected: FAIL, unresolved `Tool.STICKERS`.
- [ ] **Step 3: Implement** the tools, the panels, the labels, the strings and the view model's actions.
- [ ] **Step 4: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** — `git add feature/editor && git commit -m "feat(editor): stickers, shapes and frames as overlays"`.

### Task 19: Backgrounds and the canvas colour in the editor

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/art/BackgroundsPanel.kt`
- Modify: `EditorToolbar.kt` (`Tool.BACKGROUNDS` after FRAMES), `EditorViewModel.kt`, the editor strings (en, ms, in)
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/art/BackgroundsTest.kt`

**Interfaces:**
- Consumes:
  - From Task 1: `addBackgroundCard`, `setCanvasColor`, `ArtSizes`.
  - From Task 3: `Backdrop`, `ArtLibrary`.
  - `SettingsRepository`, for its photo duration.
- Produces: `Tool.BACKGROUNDS`; the view model's actions `addBackground(backdrop: Backdrop)` and `setCanvasColor(argb: Long)`.

How it behaves:
- **Cards.** Twenty swatches, the twelve colours then the eight gradients. Tapping one:
  1. makes `backgroundUri(id, ArtSizes.forAspect(canvas))`;
  2. adds it to the main track after the clip under the playhead, for the default photo duration;
  3. selects it.
- **Canvas colour.** The twelve solid colours, with the current one marked selected, and a note: "Shows behind clips that do not fill the frame". A change is one undo step.

The twenty backdrop names are labels, in en, ms and in. The other strings:
- `editor_tool_backgrounds` (Backgrounds / Latar / Latar);
- `editor_backgrounds_cards` (Cards / Kad / Kartu);
- `editor_backgrounds_canvas` (Canvas colour / Warna kanvas / Warna kanvas);
- `editor_backgrounds_canvas_note` (Shows behind clips that do not fill the frame / Kelihatan di belakang klip yang tidak memenuhi bingkai / Terlihat di belakang klip yang tidak memenuhi bingkai).

- [ ] **Step 1: Write the failing tests:**
  - `aCardGoesOnTheMainTrackAfterTheClipUnderThePlayhead`.
  - `aCardIsSizedToTheCanvas` — a 16:9 project uses `-1920x1080`.
  - `theCanvasColourChangesInOneUndoStep`.
  - `thePanelShowsTwentyCardsAndTwelveCanvasColours`.
  - `theCurrentCanvasColourIsSelected`.
  - `aCardThatCannotBeMadeSaysSo`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*BackgroundsTest'`. Expected: FAIL, unresolved `Tool.BACKGROUNDS`.
- [ ] **Step 3: Implement** the tool, the panel, the strings and the two actions.
- [ ] **Step 4: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** — `git add feature/editor && git commit -m "feat(editor): background cards and the canvas colour"`.

### Task 20: Device tests — a filled template, and a project of art, exported

**Files:**
- Create: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/TemplateDeviceTest.kt`, `ArtDeviceTest.kt`
- Modify: `.github/workflows/android.yml`, only if its media-tests job lists the classes by name

**Interfaces:**
- Consumes:
  - From Tasks 3–8: `ArtLibrary`, `TemplateAssets`, `TemplateLibrary`, `TemplateBuilder`.
  - Part A's device-test helpers (the generated clips, `MediaAnalyzer`, `MusicLibrary`, the export path that `AutoEditDeviceTest` uses).

- [ ] **Step 1: Write the device tests:**
  - **`TemplateDeviceTest.aFilledTemplateExports`.**
    1. Make three generated clips and analyse them.
    2. Fill Loop It with them and its own music, with `TemplateAssets.prepare`.
    3. Export at the smallest preset.
    4. Check: the length is within one frame of `durationUs`, the frame count is within ±2 of fps × length, and there is an audio track.
  - **`ArtDeviceTest.stickersShapesCardsAndFramesExport`.**
    1. Make a 9:16 project with:
       - a 3 s red generated video, then a 2 s `snow` card;
       - a filled yellow star overlay, centred, 0–3 s;
       - a heart sticker;
       - the INSTANT frame, 0–5 s.
    2. Export it.
    3. Check the frame at 1 s: the bottom-centre pixel, in the frame's band, is near white, and the centre is near yellow. The frame at 4 s: the centre is near white (the card).
    4. Check that a pixel in the sticker's clear corner shows the red video beneath, so the PNG's transparency survives into the export.
  - **`ArtDeviceTest.allArtDrawsWithinTenSeconds`.** Drawing the thirty stickers, eight shapes, twenty 1080 × 1920 cards and six frames takes under 10 s, which also checks memory, as each is drawn and released in turn.
- [ ] **Step 2: Compile** with `./gradlew --offline -q :core:media:compileDebugAndroidTestKotlin`. Expected: PASS. The tests themselves run on CI's emulator in Task 21; there is no emulator here.
- [ ] **Step 3: Add the two classes** to the media-tests job if it names its classes.
- [ ] **Step 4: Commit** — `git add core/media .github && git commit -m "test(media): export a filled template and a project of stickers, shapes, cards and frames"`.

### Task 21: Translations, docs, 0.5.1, verification and release

**Files:**
- Modify: `README.md`; `docs/superpowers/specs/2026-12-24-frameflow-phase5-design.md` (a new "## 17. As built (Part B, 0.5.1)"); `app/build.gradle.kts` (`versionName = "0.5.1"`); any string file the parity check flags

- [ ] **Step 1: Run the parity check** — `python3 -I /tmp/claude-0/s/682890313454/scratchpad/parity.py /home/user/Aplikasi-Editor`. Expected: "modules checked, problems: 0"; add any missing ms or in strings it names.
- [ ] **Step 2: Update the README:**
  - The intro: "Phases 1 to 5".
  - A section "## What Phase 5 (Part B) contains", covering:
    - templates: thirty in ten categories, previews, filling, Replace, Save as template, My templates;
    - stickers, shapes, backgrounds and the canvas colour, frames;
    - ten bundled fonts with their licences;
    - six more sounds.
  - The "Not yet" line: AI processing (Phase 6), then Phase 7.
  - The APK example `FRAMEFLOW-Studio-0.5.1-build<number>.apk`.
  - Module rows: `core:autoedit` (templates), `core:media` (art, fonts), `feature:templates`, `feature:autoedit` (template screens).
  - The docs paragraph names the `phase5b` plan and decisions.
- [ ] **Step 3: Write** §17 "As built (Part B, 0.5.1)" in the design, grouped by §9 and §10, with what differs from the design and why. Include:
  - the `ff-bg:`/`ff-frame:` size suffix;
  - overlays generalising stickers;
  - card slots;
  - where the template screens live;
  - the frame length rule;
  - Replace resetting the crop.
- [ ] **Step 4: Set** `versionName = "0.5.1"`.
- [ ] **Step 5: Run the full suite:**
  1. `find . -path '*/build/test-results/*' -name '*.xml' -delete`.
  2. `./gradlew --offline -q :core:model:test :core:common:test :core:autoedit:test testDebugUnitTest :app:assemblePreview --continue > $SP/p5b-full.log 2>&1; echo exit $?`.
  3. Parse the XML results per module.

  Expected: exit 0 and 0 failed. Part A had 1815 tests; this run should have more.
- [ ] **Step 6: Run lint** — `./gradlew --offline -q lintDebug --continue`, then parse `lint-results-debug.xml`. Expected: app 8 and designsystem 2, as at the baseline; every other module 0.
- [ ] **Step 7: Check the APK** — `$(ls /opt/android-sdk/build-tools/*/aapt2 | tail -1) dump badging app/build/outputs/apk/preview/app-preview.apk | head -1`. Expected: `versionName='0.5.1-preview'`. Also note the size: about 1.2 MB of fonts more than 0.5.0's 4,754,533 bytes.
- [ ] **Step 8: Commit and push** — `git add -A && git commit -m "chore: translations, docs and version 0.5.1"`, then `git push -u origin claude/blissful-franklin-lljftr`, retrying up to four times on network errors.
- [ ] **Step 9: Watch CI** with `gh api repos/sam23-zy/Aplikasi-Editor/actions/runs?branch=claude/blissful-franklin-lljftr` and the run's jobs. Expected:
  - build: success;
  - media-tests: success, including `TemplateDeviceTest` and `ArtDeviceTest`;
  - the release `preview-latest`: "FRAMEFLOW Studio 0.5.1 · build N", with `FRAMEFLOW-Studio-0.5.1-buildN.apk` as its only asset, and one run listed.

  A failing device test is debugged with systematic-debugging, fixed with a test, and pushed again.

## Final checks

These are the brief's checks for the end of a phase. They run after Task 21, before the final review:

- **Compilation:** the preview APK builds (Task 21, Step 5).
- **Navigation:**
  - the app's navigation tests: Templates → template → gallery → result → editor or export; slot replacement handed back; the editor's Replace;
  - the Templates tab's chips and posters;
  - Back from each new screen.
- **Real media processing:**
  - the CI device tests: a filled template exported with its music, and art exported over video and on a card;
  - Part A's analysis, scene and Auto Edit device tests still pass.
- **Existing features:** the full suite is green, with Auto Edit's tests after its refactor; lint is at the baseline.
- **Memory and performance:**
  - `allArtDrawsWithinTenSeconds` on the emulator;
  - art drawn one picture at a time under the library's `Mutex`;
  - panel previews drawn small and off the main thread;
  - placeholders cached in `cacheDir`.

  Write the measured time into the decisions doc.
