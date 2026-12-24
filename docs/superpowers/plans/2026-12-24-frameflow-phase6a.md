# FRAMEFLOW Studio — Phase 6 Part A (AI on this phone, 0.6.0) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Real AI that runs on the phone: cut-out for photos, photo layers and photo overlays; retouch; smart crop; auto captions; speech to text; and voiceover. AI Studio gets four honest statuses, Settings gets "AI on this phone", and the privacy text tells the truth. Released as 0.6.0.

**Architecture:**
- A new Android module, `core:ai`, holds:
  - the feature-facing engine interfaces (`SubjectCutter`, `FaceFinder`, `SpeechListener`, `VoiceMaker`, `EngineInstaller`, `AiEngines`);
  - their ML Kit and text-to-speech implementations, behind thin internal "model" seams, so Robolectric tests can fake the Google clients;
  - the pure logic (cues, resampler, smart-crop path, masks), tested with plain JUnit.
- The project model gains `PhotoEdit.cutout` and `PhotoEdit.retouch`.
- `PhotoRenderer` draws both as frame-sized passes. This works in the preview and in tiled files, and transparency is kept through to PNG and WebP.
- Smart crop and captions become ordinary undoable edits (placements and keyframes; caption cues).
- Voiceovers become ordinary project-owned WAVs on audio lanes.

**Tech Stack:**
- Language and build: Kotlin 2.4.21, AGP 9.5.3, Hilt 2.61, Compose BOM 2026.12.00, Media3 1.11.1.
- ML Kit, through Play services:
  - `play-services-mlkit-subject-segmentation:16.0.0-beta1`
  - `play-services-mlkit-face-detection:17.1.0`
  - `play-services-base` `ModuleInstallClient`
- Speech recognition: ML Kit GenAI `genai-speech-recognition:1.0.0-beta1`.
- Voices: `android.speech.tts.TextToSpeech`.
- Testing: JUnit, Robolectric 4.18.1, Turbine. Device tests run on the CI's API 34 emulator.

**Spec:** `docs/superpowers/specs/2026-12-24-frameflow-phase6-design.md`, Part A. The relevant sections:
- §3–§11: features and settings.
- §14: limits.
- §15: testing.
- §16: builder notes.
- §17: delivery.
- §18: calls.

The brief is `docs/superpowers/specs/2026-12-21-frameflow-product-brief.md`.

Every command runs from `/home/user/Aplikasi-Editor` after `export ANDROID_HOME=/opt/android-sdk`. `./gradlew --offline -q` prints nothing when it passes, so "PASS" below means exit 0 with no failure printed. The ML Kit and play-services artifacts need one online resolve (in Task 6). After that, everything runs `--offline`.

## Global Constraints

**Platform and dependencies**
- Package `com.frameflow.studio`; minSdk 26; targetSdk 36.
- Engines and versions:
  - Subjects: `com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1`
  - Faces: `com.google.android.gms:play-services-mlkit-face-detection:17.1.0`
  - Speech: `com.google.mlkit:genai-speech-recognition:1.0.0-beta1`, "Android 12 (API 31) or later"
  - Voices: `android.speech.tts.TextToSpeech`
- "A ten-line `suspendCancellableCoroutine` adapter is used rather than `kotlinx-coroutines-play-services`."
- Modules: "core:data → core:ai → core:media → core:autoedit → core:model, so nothing loops."

**Permissions and privacy**
- No new runtime permission. ML Kit's speech library brings `INTERNET` and `ACCESS_NETWORK_STATE` through manifest merge. FRAMEFLOW's own code makes no network call in Part A.
- "Only voices that work offline are offered: not `isNetworkConnectionRequired`, and not marked as not installed."
- "These run on your phone. Your photos, videos and sound don't leave it."

**Limits (§14)**

| Limit | Value |
|---|---|
| Faces per photo | 10 |
| Smart-crop frames per clip | 240 |
| Keyframes per clip | 30 |
| Sound per caption run or transcript | 60 minutes |
| Voiceover text | 2000 characters |

**Memory and threads**
- "The models see at most 2048 px photos and 480 px video frames. Bitmaps are recycled as soon as they have been used. Masks are 8-bit. ML Kit clients are closed when their tool closes."
- "All model work runs off the main thread, with progress and Cancel. A model that fails leaves the project as it was."
- "Find again" "writes a new mask file and never overwrites the old one, so undo always has the mask it needs."

**Size**
- "the APK may grow by at most 2 MB in Part A". It was 5,658,441 bytes at 0.5.1, so the 0.6.0 preview APK must be at most 7,755,593 bytes.

**Testing**
- "Where the emulator cannot provide an engine, its test says so in the log (`FfDiag`) and is skipped, not passed."
- Device tests skip with `Assume`, after a `Log.i("FfDiag", …)` line that names the reason.

**Product rules**
- Brief: "Do not create buttons that do nothing." "Do not use fake editing progress or simulated export results." "Never pretend an AI feature works when its model or API is not connected."
- Owner: "Jangan terlalu banyak warna atau kad". Keep it minimal and premium. Build from the design system (`FfChip`, `FfButton`, `FfIconButton`, `FfSlider`, `FfSwitch`, `FfSpinner`, `FfListRow`, `FfEmptyState`, sheets) and `FrameflowTheme` tokens.
- Every new user-facing string gets its `values-ms` and `values-in` translation in the same task (MissingTranslation fails a module's lint). Provider names are `translatable="false"` data.

**Housekeeping**
- Work stays on `claude/blissful-franklin-lljftr`. The version becomes 0.6.0. Nothing is pushed to main.
- No model identifiers in code, docs or commit messages.

## Review Focus

1. **A photo with EXIF rotation and a turn, flip and crop.** The cut-out mask, the face shapes and a layer's cut-out PNG line up with the picture as shown. Tests: Task 2, `shownPointFollowsTurnsFlipsAndCrop`; Task 11, `maskLinesUpWithATurnedCroppedPhoto`.
2. **Undo after Find again.** The earlier mask's file is still there, and undo shows it again. Test: Task 13, `findAgainKeepsTheEarlierMask`.
3. **An asset used twice.** When the cut-out's background photo is also a layer, removing the layer keeps the asset. Test: Task 2, `aCutoutBackgroundPhotoIsNotDroppedWithALayer`.
4. **Captions over the limit, or on music only.** With more than an hour of speech items, nothing is heard and nothing changes. With music only, the result is "No speech found". Tests: Task 8, `moreThanAnHourIsRefusedBeforeListening`; Task 4, `musicAndSoundsAreNotListenedTo`.
5. **Cancel during a model download or a long run.** The project is unchanged and no half edit lands. Tests: Task 16, `cancelledSmartCropChangesNothing`; Task 6, `aCancelledFindWritesNoMask`.

## File structure

| Module | New or changed | Responsibility |
|---|---|---|
| `core:model` | `ai/AiFeature.kt` | Engines, capabilities, providers, the four statuses, places, the status rule |
| `core:model` | `PhotoCutout.kt`, `PhotoRetouch.kt`, `PhotoEdit` in `Photo.kt`, `PhotoEdits.kt`, `AiEdits.kt`, `ClipTransformMath.kt`, `OwnedMedia.kt` | Cut-out and retouch fields; their edits; picture swaps; smart-crop framings; mapping upright points through a clip's framing |
| `core:data` | `project/ProjectFileCodec.kt`, `ai/AiCatalogRepository.kt`, `importing/ImportMediaUseCase.kt` | File rules; runtime statuses; the cut-out background photo |
| `core:ai` (new) | `engine/` | Feature-facing interfaces and value types |
| `core:ai` | `speech/` (`CaptionCues`, `Transcript`, `MonoResampler`, `SpeechItems`, `WordTiming`, `SpeechAudio`, `MlKitSpeechListener`) | Listening |
| `core:ai` | `framing/` (`FramingPath`, `FacePick`, `MlKitFaceFinder`) | Smart crop and faces |
| `core:ai` | `cutout/` (`GreyPng`, `MaskStats`, `Coverage`, `MlKitSubjectCutter`) | Cut-outs |
| `core:ai` | `voice/AndroidVoiceMaker`; `mlkit/` (`TaskAwait`, `PlayModules`, models); `di/AiModule` | Voices, Play services, Hilt |
| `core:media` | `photo/` (`PhotoSpec`, `PhotoRenderer`, `PhotoExporter`, `CutoutPass`, `RetouchPass`, `RetouchMasks`, `UprightPictures`) + shaders; `export/GallerySaver.kt` | Drawing cut-outs and retouch; transparency; upright decoding; saving audio to Music |
| `core:testing` | `FakeSubjectCutter`, `FakeFaceFinder`, `FakeSpeechListener`, `FakeVoiceMaker`, `FakeEngineInstaller`, `FakeAiEngines` | Test doubles |
| `feature:aistudio` | `AiStudioScreen`, `AiFeatureText`, `speech/`, `voice/`, navigation | Four statuses; Speech to text; the Voiceover screen |
| `feature:editor` | `photo/CutoutPanel`, `photo/RetouchPanel`, `captions/AutoCaptionsSheet`, `audio/VoiceoverPanel`, toolbar, `RatioPanel`, `work/`, `EditorViewModel` | The editor tools |
| `feature:gallery` | `GalleryMode`, `GalleryViewModel`, `GalleryScreen` | New quick modes and the background photo pick |
| `feature:export` | `ExportViewModel`, `ExportScreen` | PNG by default for a transparent cut-out; the JPEG note |
| `feature:settings` | `ai/AiOnPhoneScreen`, `ai/AiOnPhoneViewModel`, `PrivacyScreen` strings, navigation | "AI on this phone"; privacy |
| `app` | `FrameflowNavHost.kt` | Taps, start tools, new routes |
| CI | `.github/scripts/media-tests.sh` | Runs `core:ai` device tests too |

---

### Task 1: Four statuses, places and providers in AI Studio

**Files:**
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/ai/AiFeature.kt`; `core/data/src/main/kotlin/com/frameflow/studio/core/data/ai/AiCatalogRepository.kt`; `feature/aistudio/src/main/kotlin/com/frameflow/studio/feature/aistudio/AiStudioScreen.kt`, `AiFeatureText.kt`, `AiStudioViewModel.kt`; `feature/aistudio/src/main/res/values*/strings.xml`
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/ai/AiStatusTest.kt`; `feature/aistudio/src/test/kotlin/com/frameflow/studio/feature/aistudio/AiStudioContentTest.kt`, `AiStudioViewModelTest.kt`

**Interfaces:**
- Produces (core:model, package `…core.model.ai`):
  - `enum class AiEngine { ANALYSIS, SUBJECTS, FACES, SPEECH, VOICES }`
  - `enum class AiProviderId(val displayName: String) { GROQ("Groq"), STABILITY("Stability AI"), GEMINI("Google Gemini API") }`
  - `enum class AiCapability(val provider: AiProviderId) { TRANSCRIPTION(GROQ), IMAGE_EDIT(STABILITY), IMAGE_GENERATION(STABILITY), MUSIC_GENERATION(STABILITY), VIDEO_GENERATION(GEMINI) }`
  - `enum class AiFeatureId(val category: AiCategory, val onDevice: AiEngine?, val cloud: AiCapability?, val targetPhase: Int)`. The new fields replace `requirement`, and `AiRequirement` is deleted. The table:

    | Feature | On device | Cloud |
    |---|---|---|
    | AUTO_EDIT | ANALYSIS | — |
    | SCENE_DETECTION | ANALYSIS | — |
    | SMART_CROP | FACES | — |
    | CAPTIONS | SPEECH | TRANSCRIPTION |
    | BACKGROUND_REMOVER | SUBJECTS | — |
    | BACKGROUND_REPLACEMENT | SUBJECTS | — |
    | PORTRAIT_ENHANCEMENT | FACES | — |
    | IMAGE_ENHANCEMENT | — | IMAGE_EDIT |
    | UPSCALING | — | IMAGE_EDIT |
    | OBJECT_REMOVAL | — | IMAGE_EDIT |
    | SPEECH_TO_TEXT | SPEECH | TRANSCRIPTION |
    | VOICEOVER | VOICES | — |
    | MUSIC_GENERATION | — | MUSIC_GENERATION |
    | IMAGE_GENERATION | — | IMAGE_GENERATION |
    | PHOTO_TO_VIDEO | — | VIDEO_GENERATION |
    | VIDEO_GENERATION | — | VIDEO_GENERATION |

    Categories and target phases are unchanged.
  - `enum class AiFeatureStatus { AVAILABLE, IN_DEVELOPMENT, REQUIRES_API, NOT_ON_THIS_PHONE }`
  - `enum class EngineState { READY, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }`
  - `enum class AiPlace { ON_DEVICE, CLOUD, BOTH }`
  - `data class AiFeatureState(val id: AiFeatureId, val status: AiFeatureStatus, val place: AiPlace)`
  - `fun resolveAiStatus(builtOnDevice: Boolean, builtCloud: Boolean, engine: EngineState?, keySaved: Boolean): AiFeatureStatus`. This replaces the old one.
  - `fun AiFeatureId.placeWith(builtOnDevice: Boolean, builtCloud: Boolean): AiPlace` gives the place from the sides that are built:
    - both sides built → BOTH;
    - only the on-device side → ON_DEVICE;
    - only the cloud side → CLOUD;
    - nothing built → the declared sides (`onDevice` and `cloud` both non-null → BOTH, `cloud == null` → ON_DEVICE, otherwise CLOUD).
- `AiCatalogRepository` keeps `val features: Flow<List<AiFeatureState>>`. In this task it is still static:
  - `builtOnDevice = setOf(AUTO_EDIT, SCENE_DETECTION)`;
  - `builtCloud = emptySet()`;
  - engine `READY` for ANALYSIS, null for the rest;
  - `keySaved = false`.

  Task 10 makes it live.

- [ ] **Step 1: Write the failing status tests.** Replace the cases in `AiStatusTest.kt` with:

```kotlin
@Test fun nothingBuiltIsInDevelopment() =
    assertEquals(AiFeatureStatus.IN_DEVELOPMENT, resolveAiStatus(builtOnDevice = false, builtCloud = false, engine = EngineState.READY, keySaved = true))
@Test fun aReadyDownloadableOrDownloadingEngineIsAvailable() = listOf(EngineState.READY, EngineState.DOWNLOADABLE, EngineState.DOWNLOADING).forEach {
    assertEquals(AiFeatureStatus.AVAILABLE, resolveAiStatus(true, false, it, keySaved = false), "$it")
}
@Test fun anUnavailableEngineWithoutACloudSideIsNotOnThisPhone() =
    assertEquals(AiFeatureStatus.NOT_ON_THIS_PHONE, resolveAiStatus(true, false, EngineState.UNAVAILABLE, keySaved = false))
@Test fun aSavedKeyMakesTheCloudSideAvailable() =
    assertEquals(AiFeatureStatus.AVAILABLE, resolveAiStatus(true, true, EngineState.UNAVAILABLE, keySaved = true))
@Test fun aBuiltCloudSideWithoutAKeyRequiresAnApi() {
    assertEquals(AiFeatureStatus.REQUIRES_API, resolveAiStatus(false, true, null, keySaved = false))
    assertEquals(AiFeatureStatus.REQUIRES_API, resolveAiStatus(true, true, EngineState.UNAVAILABLE, keySaved = false))
}
@Test fun placesFollowWhatIsBuilt() {
    assertEquals(AiPlace.ON_DEVICE, AiFeatureId.CAPTIONS.placeWith(builtOnDevice = true, builtCloud = false))
    assertEquals(AiPlace.BOTH, AiFeatureId.CAPTIONS.placeWith(true, true))
    assertEquals(AiPlace.CLOUD, AiFeatureId.UPSCALING.placeWith(false, false))
    assertEquals(AiPlace.BOTH, AiFeatureId.SPEECH_TO_TEXT.placeWith(false, false))
}
@Test fun everyCloudCapabilityNamesItsProvider() =
    assertEquals(AiProviderId.STABILITY, AiFeatureId.OBJECT_REMOVAL.cloud?.provider)
```

- [ ] **Step 2: Run** `./gradlew --offline -q :core:model:test --tests '*AiStatusTest'`. Expected: FAIL, unresolved references (`EngineState`, `AiPlace`, `placeWith`).
- [ ] **Step 3: Implement** the model as in Interfaces. `resolveAiStatus` applies, in order:
  1. Nothing built → IN_DEVELOPMENT.
  2. The on-device side is built and the engine is READY, DOWNLOADABLE or DOWNLOADING → AVAILABLE.
  3. The cloud side is built and its key is saved → AVAILABLE.
  4. The cloud side is built → REQUIRES_API.
  5. Otherwise → NOT_ON_THIS_PHONE.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Write the failing screen tests** in `AiStudioContentTest.kt`:
  - `fourStatusesHaveFourFilters`: the chips "Available", "In development", "Requires API" and "Not on this phone" are shown.
  - `eachRowSaysWhereItRuns`: a CAPTIONS row with `AiPlace.ON_DEVICE` shows "On this phone". An UPSCALING row that requires an API shows "Cloud · your key · Stability AI".
  - `notOnThisPhoneRowsCannotBeTapped`: tapping such a row calls nothing.
  - `theLegendExplainsNotOnThisPhone`: "Built, but this phone can't run it".

  In `AiStudioViewModelTest.kt`:
  - `filteringByNotOnThisPhoneShowsItsRows`.
  - `countsIncludeTheFourthStatus`.
- [ ] **Step 6: Run** `./gradlew --offline -q :feature:aistudio:testDebugUnitTest`. Expected: FAIL, as the fourth status and places are not shown yet.
- [ ] **Step 7: Implement** the screen:
  - **Status tag styles:** AVAILABLE→Accent, IN_DEVELOPMENT→Muted, REQUIRES_API→Neutral, NOT_ON_THIS_PHONE→Outline.
  - **Place line:** the place is a secondary line under the feature's description. A REQUIRES_API row appends ` · <provider>`.
  - **Strings:**

    | Key | English |
    |---|---|
    | `ai_status_not_on_this_phone` | "Not on this phone" |
    | `ai_legend_not_on_this_phone` | "Built, but this phone can't run it" |
    | `ai_empty_not_on_this_phone_title` | "Nothing is missing here" |
    | `ai_empty_not_on_this_phone_message` | "Every built feature runs on this phone." |
    | `ai_place_on_device` | "On this phone" |
    | `ai_place_cloud` | "Cloud · your key" |
    | `ai_place_both` | "On this phone or cloud" |

  - **Removed:** `ai_requirement_on_device` and `ai_requirement_cloud_api`.
  - **Other places:** `AiCatalogRepository` and the app's `aiFeaturesThatOpen` compile against the new model. ms and in translations are added.
- [ ] **Step 8: Run** `./gradlew --offline -q :core:model:test :core:data:testDebugUnitTest :feature:aistudio:testDebugUnitTest :app:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 9: Commit:** `git add core/model core/data feature/aistudio app && git commit -m "feat(ai): four statuses, places and providers in AI Studio"`.

### Task 2: Cut-out and retouch in the photo model; picture swaps; file rules

**Files:**
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/PhotoCutout.kt`, `PhotoRetouch.kt`, `ClipTransformMath.kt`
- Modify: `Photo.kt` (`PhotoEdit`), `PhotoEdits.kt`, `OwnedMedia.kt`, every edit that drops unused assets (`ReplaceEdits.kt`, the layer and clip removals); `core/data/src/main/kotlin/com/frameflow/studio/core/data/project/ProjectFileCodec.kt`
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/PhotoAiEditsTest.kt`, `ClipTransformMathTest.kt`; `core/data/src/test/kotlin/com/frameflow/studio/core/data/project/ProjectFileCodecTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable data class PhotoCutout(val maskUri: String, val background: CutoutBackground = CutoutBackground.None, val feather: Float = 0.3f, val edge: Float = 0f) { val isValid: Boolean }`. Validity: `maskUri` passes `OwnedMedia.isCutoutFile`, feather is in 0..1, edge is in −1..1, and the background is valid.
  - `@Serializable sealed interface CutoutBackground` with four members:
    - `@SerialName("none") data object None`;
    - `@SerialName("colour") data class Colour(val argb: Long)`, opaque, `0xFF000000..0xFFFFFFFF`;
    - `@SerialName("blur") data class Blur(val amount: Float = 0.5f)`, amount 0..1;
    - `@SerialName("photo") data class Photo(val assetId: String)`.
  - `@Serializable data class FacePoint(val x: Float, val y: Float)`. Coordinates are fractions of the upright photo.
  - `@Serializable data class FaceShape(val oval: List<FacePoint>, val leftEye: List<FacePoint>, val rightEye: List<FacePoint>, val leftBrow: List<FacePoint>, val rightBrow: List<FacePoint>, val outerLips: List<FacePoint>, val innerMouth: List<FacePoint>) { val isValid: Boolean; companion object { const val MIN_POINTS = 3; const val MAX_POINTS = 64 } }`. Each polygon has 3–64 points, and every point is finite and within −0.5..1.5.
  - `@Serializable data class PhotoRetouch(val faces: List<FaceShape>, val smooth: Float = 0.5f, val even: Float = 0.3f, val eyes: Float = 0.3f, val teeth: Float = 0f) { val isValid: Boolean; companion object { const val MAX_FACES = 10 } }`. Validity: 1–10 faces, and each strength in 0..1.
  - `PhotoEdit` gains `val cutout: PhotoCutout? = null` and `val retouch: PhotoRetouch? = null`.
  - Cut-out file names:
    - `OwnedMedia.CUTOUT_PREFIX = "cutout"`;
    - `fun OwnedMedia.isCutoutFile(uri: String): Boolean` accepts a project file named `cutout-<1..64 of [A-Za-z0-9_-]>.png`.
  - `fun ProjectDocument.usesAsset(assetId: String): Boolean` counts clips, reversed sources, photo layers, the base photo and the cut-out's Photo background. Every edit that drops an asset "when nothing else uses it" now asks this.
  - `fun ProjectDocument.setPhotoCutout(cutout: PhotoCutout?, nowMillis: Long): ProjectDocument`:
    - refused (returns `this`) when the project is not a photo project, when the cut-out is invalid, or when a Photo background names no IMAGE asset;
    - a previous Photo background's asset is dropped when it is no longer used.
  - `fun ProjectDocument.setCutoutBackgroundPhoto(asset: MediaAsset, nowMillis: Long): ProjectDocument`. IMAGE only, and only when there is a cut-out. An asset with the same URI is reused.
  - `fun ProjectDocument.setPhotoRetouch(retouch: PhotoRetouch?, nowMillis: Long): ProjectDocument`
  - `fun ProjectDocument.swapLayerPicture(layerId: String, asset: MediaAsset, nowMillis: Long): ProjectDocument`. The layer keeps its id, place, width, turn and opacity. It must be an IMAGE asset, and the old asset is dropped when it is no longer used.
  - `fun ProjectDocument.swapOverlayPicture(clipId: String, asset: MediaAsset, nowMillis: Long): ProjectDocument`. It works only for an OVERLAY clip whose asset is an IMAGE. Everything is kept except the asset.
  - `fun ClipTransform.shownPoint(u: Float, v: Float): FloatArray`. It maps a point of the upright picture to the shown picture's fractions (after turns, flips and crop; outside 0..1 when it is cropped away). The math is that of `PhotoGeometry.framePoint` with `rotationDegrees = 0`.
  - `fun ClipTransform.shownAspect(uprightWidth: Int, uprightHeight: Int): Float`

- [ ] **Step 1: Write the failing tests.** `ClipTransformMathTest.kt`:
  - `shownPointFollowsTurnsFlipsAndCrop`:
    - with no transform, (0.25, 0.75) stays put;
    - a 90° turn maps (0, 0) to (1, 0);
    - flipH maps (0.2, 0.5) to (0.8, 0.5);
    - crop left 0.5 maps (0.75, 0.5) to (0.5, 0.5);
    - a 90° turn plus a crop matches `PhotoGeometry`'s `framePoint` for 0° on the same points (asserted with explicit numbers).
  - `shownAspectSwapsForQuarterTurns`: 4000×3000 at 90° gives 0.75; with crop width 0.5 it gives 0.375.

  `PhotoAiEditsTest.kt` (a photo project with base photo `p`, layer `l` showing asset `a`, and an IMAGE asset `b`):
  - `aValidCutoutIsSet`.
  - `aMaskThatIsNotACutoutPngIsRefused`: `ff-project:rec-1.m4a`, `content://x/1.png` and `ff-project:cutout-1.jpg` are each refused.
  - `outOfRangeFeatherOrEdgeIsRefused`.
  - `aPhotoBackgroundMustBeAProjectImage`.
  - `settingTheBackgroundPhotoAddsOrReusesTheAsset`.
  - `aCutoutBackgroundPhotoIsNotDroppedWithALayer`: the cut-out background is `Photo("a")`; removing layer `l` keeps asset `a`.
  - `removingTheCutoutDropsItsUnusedBackgroundPhoto`.
  - `retouchKeepsAtMostTenValidFaces`: 11 faces are refused, and so is a 2-point oval.
  - `swapLayerPictureKeepsThePlacement`.
  - `swapOverlayPictureOnlyForPhotoOverlays`: a main clip is refused, and so is a video overlay.
  - `videoProjectsRefuseCutouts`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:model:test --tests '*PhotoAiEditsTest' --tests '*ClipTransformMathTest'`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement** the model and edits as in Interfaces. Each edit returns `this` when refused or unchanged, as in `PhotoEdits.kt`.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Write the failing codec tests** in `ProjectFileCodecTest.kt`:
  - `cutoutAndRetouchRoundTrip`: each of the four backgrounds survives encode and decode.
  - `olderPhotoProjectsOpenWithoutCutoutOrRetouch`: JSON without the fields decodes with both null.
  - `badCutoutsOrRetouchAreRefused`: a non-cutout mask URI, feather 1.5, a Photo background naming a missing asset, a 65-point polygon and a strength of −0.1 are each refused.
- [ ] **Step 6: Run** `./gradlew --offline -q :core:data:testDebugUnitTest --tests '*ProjectFileCodecTest'`. Expected: FAIL on the refused cases.
- [ ] **Step 7: Implement** in `photoCanBeOpened()`: the cut-out is valid with its Photo asset among the images, and the retouch is valid. Run the Step 6 command again. Expected: PASS.
- [ ] **Step 8: Commit:** `git add core/model core/data && git commit -m "feat(model): photo cut-out and retouch, picture swaps, file rules"`.

### Task 3: The `core:ai` module, its engine interfaces and fakes

**Files:**
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/AiEdits.kt` (the `ClipFraming` value only; Task 5 adds its edit); `core/ai/build.gradle.kts`; `core/ai/src/main/AndroidManifest.xml` (empty manifest); `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/engine/` (`AiProgress.kt`, `EngineInstaller.kt`, `SubjectCutter.kt`, `FaceFinder.kt`, `SpeechListener.kt`, `VoiceMaker.kt`, `AiEngines.kt`); `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/di/AiModule.kt` (empty `@Module` for later bindings); `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/` (`FakeSubjectCutter.kt`, `FakeFaceFinder.kt`, `FakeSpeechListener.kt`, `FakeVoiceMaker.kt`, `FakeEngineInstaller.kt`, `FakeAiEngines.kt`)
- Modify: `settings.gradle.kts` (`include(":core:ai")`); `core/data/build.gradle.kts` (`api(project(":core:ai"))`)
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/engine/AiProgressTest.kt`

**Interfaces:**
- Produces (package `com.frameflow.studio.core.ai.engine`):
  - `sealed interface AiProgress`, with two members:
    - `data class Downloading(val fraction: Float) : AiProgress`;
    - `data class Working(val fraction: Float, val part: Int = 1, val of: Int = 1) : AiProgress`.

    Shared extension: `fun AiProgress.overall(): Float`. Downloading counts as 0, so "n%" belongs to the download. Working gives `((part - 1) + fraction) / of`, clamped to 0..1.
  - `enum class AiFailure { ENGINE_UNAVAILABLE, DOWNLOAD_FAILED, UNREADABLE, NO_SPACE, ENGINE_FAILED }`
  - `enum class UnavailableReason { PLAY_SERVICES_MISSING, ANDROID_TOO_OLD, NO_OFFLINE_VOICE, NOT_SUPPORTED }`
  - `data class EngineStatus(val state: EngineState, val reason: UnavailableReason? = null)`
  - `interface EngineInstaller { suspend fun status(engine: AiEngine): EngineStatus; suspend fun install(engine: AiEngine, onProgress: (Float) -> Unit): EngineStatus }`. It covers SUBJECTS and FACES only. `install` returns at once when the module is there, and throws `CancellationException` when cancelled.
  - `interface AiEngines { suspend fun states(): Map<AiEngine, EngineStatus> }` has an entry for every `AiEngine`; ANALYSIS is always READY.
  - `interface SubjectCutter`:
    - `suspend fun findSubject(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): CutoutResult` gives `Mask`, `NoSubject` or `Failed`.
    - `suspend fun cutOut(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): CutoutResult` gives `Picture`, `NoSubject` or `Failed`.
  - `sealed interface CutoutResult { data class Mask(val maskUri: String); data class Picture(val asset: MediaAsset); data object NoSubject; data class Failed(val failure: AiFailure) }`
  - `interface FaceFinder`:
    - `suspend fun findFaces(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): FacesResult`;
    - `suspend fun followFaces(projectId: String, document: ProjectDocument, onProgress: (AiProgress) -> Unit): FramingResult`.
  - `sealed interface FacesResult { data class Found(val faces: List<FaceShape>); data object NoFace; data class Failed(val failure: AiFailure) }`
  - `sealed interface FramingResult { data class Framed(val framings: List<ClipFraming>); data class Failed(val failure: AiFailure) }`
  - core:model: `data class ClipFraming(val clipId: String, val placement: LayerPlacement, val keyframes: List<Keyframe>, val followedFaces: Boolean)`, in `AiEdits.kt`.
  - `interface SpeechListener`:
    - `suspend fun languages(): List<SpeechLanguage>`;
    - `suspend fun download(languageTag: String, onProgress: (Float) -> Unit): EngineState`;
    - `suspend fun captions(projectId: String, document: ProjectDocument, languageTag: String, onProgress: (AiProgress) -> Unit): HeardResult`;
    - `suspend fun transcribe(uri: String, languageTag: String, onProgress: (AiProgress) -> Unit): HeardResult`.
  - `data class SpeechLanguage(val tag: String, val state: EngineState)`
  - `data class HeardWord(val text: String, val startUs: Long, val endUs: Long)`
  - `sealed interface HeardResult { data class Heard(val words: List<HeardWord>, val lengthUs: Long); data object NoSpeech; data object TooLong; data class Failed(val failure: AiFailure) }`
  - `interface VoiceMaker`:
    - `suspend fun voices(): VoiceList`;
    - `suspend fun speak(request: VoiceRequest)`, which returns when the speech ends or is stopped;
    - `fun stop()`;
    - `suspend fun voiceover(projectId: String, request: VoiceRequest): VoiceResult`;
    - `suspend fun toFile(request: VoiceRequest, target: File): Boolean`;
    - `fun release()`.
  - `data class VoiceRequest(val text: String, val voiceId: String, val speed: Float = 1f, val pitch: Float = 1f)`, with companion constants `MAX_TEXT = 2000`, `MIN_RATE = 0.5f` and `MAX_RATE = 2f`.
  - `data class OfflineVoice(val id: String, val languageTag: String, val displayName: String)`
  - `data class VoiceList(val engineName: String?, val voices: List<OfflineVoice>)`
  - `sealed interface VoiceResult { data class Made(val asset: MediaAsset); data class Failed(val failure: AiFailure) }`
- Fakes (core:testing): each has settable results, a `requests` list and an optional `gate: CompletableDeferred<Unit>?` that pauses half way and reports progress 0.5, like `FakeSceneFinder`.
  - `FakeEngineInstaller` also has a mutable `statuses: MutableMap<AiEngine, EngineStatus>`.
  - `FakeAiEngines.states` defaults every engine to READY.

- [ ] **Step 1: Write the failing test** `AiProgressTest.kt`:
  - `workingPartsShareTheBar`: `Working(0.5f, part = 2, of = 4).overall() == 0.375f`.
  - `downloadingIsItsOwnBar`: `Downloading(0.4f).overall() == 0f`.
  - `overallIsClamped`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:ai:testDebugUnitTest`. Expected: FAIL, as the project `:core:ai` is not found.
- [ ] **Step 3: Implement** the module:
  - Plugins: `frameflow.android.library` and `frameflow.hilt`. Namespace `com.frameflow.studio.core.ai`.
  - Dependencies: `api(project(":core:media"))`, `implementation(project(":core:common"))`, `implementation(libs.kotlinx.coroutines.android)`.
  - Test dependencies: robolectric, androidx test core and ext junit, coroutines test, `testImplementation(project(":core:testing"))`. Leave the last one out if it makes a cycle, and say so in a ruling.
  - The interfaces and the fakes.
- [ ] **Step 4: Run** `./gradlew --offline -q :core:model:test :core:ai:testDebugUnitTest :core:testing:compileDebugKotlin :core:data:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Run** the parity script. Expected: "problems: 0" (a module with no strings is skipped).
- [ ] **Step 6: Commit:** `git add settings.gradle.kts core/model core/ai core/data/build.gradle.kts core/testing && git commit -m "feat(ai): core:ai module, engine interfaces and fakes"`.

### Task 4: Words into cues; speech items; the 16 kHz resampler

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/speech/CaptionCues.kt`, `Transcript.kt`, `WordTiming.kt`, `SpeechItems.kt`, `MonoResampler.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/speech/CaptionCuesTest.kt`, `TranscriptTest.kt`, `WordTimingTest.kt`, `SpeechItemsTest.kt`, `MonoResamplerTest.kt`

**Interfaces:**
- Produces:
  - `data class TimedText(val text: String, val startMs: Long)`. This is one recognised word, relative to the WAV window's start.
  - `object WordTiming` with constants `JOIN_MS = 1000`, `MS_PER_LETTER = 60` and `MIN_WORD_MS = 200` / `MAX_WORD_MS = 800`. Its function `fun timeline(words: List<TimedText>, windowStartUs: Long, item: SpeechItem): List<HeardWord>`:
    - a word ends at the next start when that is within `JOIN_MS`, otherwise after `clamp(60 × letters, 200, 800)` ms;
    - an item time `t` (µs from the item's `sourceStartUs`) lands at `item.timelineStartUs + t / item.speed`;
    - words past the item's end on the timeline are dropped.
  - `data class SpeechItem(val clipId: String, val assetId: String, val sourceStartUs: Long, val sourceEndUs: Long, val timelineStartUs: Long, val speed: Float)` with `val timelineEndUs` and `val sourceLengthUs`.
  - `object SpeechItems` with `const val MAX_TOTAL_US = 3_600_000_000L` and `fun of(document: ProjectDocument): List<SpeechItem>`, ordered by timeline start. It keeps:
    - MAIN and OVERLAY video clips whose asset `hasAudio`, whose `volume > 0` and whose `reversedFrom == null`;
    - AUDIO-track clips whose asset URI is a project file whose name starts with `rec-` or `voiceover-`.

    It also has `fun totalUs(items: List<SpeechItem>): Long`, the sum of source lengths.
  - `object CaptionCues` with constants `GAP_US = 600_000`, `MAX_WORDS = 7`, `MAX_CHARS = 42`, `MAX_CUE_US = 3_500_000` and `MIN_CUE_US = 600_000`. Its function `fun group(words: List<HeardWord>): List<Cue>` takes the words in time order. A new cue starts when:
    - the gap is at least `GAP_US`;
    - the cue has `MAX_WORDS` words or would pass `MAX_CHARS` characters (joined with spaces);
    - it would last more than `MAX_CUE_US`;
    - or the previous word ends in `.`, `!` or `?`.

    A cue lasts at least `MIN_CUE_US`. It is stretched into the gap before the next cue, never overlapping it. The output holds at most `Srt.MAX_CUES` cues.
  - `data class Paragraph(val startUs: Long, val text: String)`
  - `object Transcript` with `const val PAUSE_US = 1_500_000`, `fun paragraphs(words: List<HeardWord>): List<Paragraph>` and `fun text(paragraphs: List<Paragraph>): String`. Paragraphs are separated by a blank line, and each starts with `m:ss` (or `h:mm:ss`), two spaces, then the words.
  - `class MonoResampler(inputRate: Int, channels: Int)` with `fun push(samples: ShortArray, count: Int): ShortArray` and `fun finish(): ShortArray`:
    - interleaved input is mixed to mono and resampled to 16 000 Hz;
    - the filter is a windowed sinc (Blackman window, 32 zero crossings a side), with a cutoff of 7 600 Hz scaled down when the input rate is lower;
    - 16 kHz input passes through unchanged.
    - Constant: `MonoResampler.OUTPUT_RATE = 16_000`.

- [ ] **Step 1: Write the failing tests:**
  - `WordTimingTest`:
    - `aWordEndsAtTheNextStartWithinASecond` (0 ms and 400 ms → the first ends at 400 ms);
    - `aLoneWordLastsBySize` ("hi" → 200 ms; "extraordinarily" → 800 ms; "hello" → 300 ms);
    - `itemTimeIsMappedBySpeed` (item at timeline 10 s, speed 2: a word at 4 s → 12 s);
    - `wordsPastTheItemAreDropped`.
  - `SpeechItemsTest`:
    - `videoSoundIsListenedTo`;
    - `silencedOrReversedClipsAreSkipped`;
    - `recordingsAndVoiceoversAreListenedTo`;
    - `musicAndSoundsAreNotListenedTo` (`ff-music:…`, `ff-sound:…` and a device `content://` song on an audio lane);
    - `totalCountsSourceLengths`.
  - `CaptionCuesTest`:
    - `aPauseStartsANewCue` (gap 600 ms);
    - `sevenWordsFillACue`;
    - `fortyTwoCharactersFillACue`;
    - `aSentenceEndStartsANewCue`;
    - `aLongCueIsSplitAtThreeAndAHalfSeconds`;
    - `shortCuesStretchIntoTheGapButNeverOverlap` (a 200 ms word followed 300 ms later by the next cue → the first lasts 500 ms; with a 2 s gap → 600 ms);
    - `noWordsNoCues`.
  - `TranscriptTest`:
    - `pausesOfASecondAndAHalfBreakParagraphs`;
    - `paragraphsStartWithTheirTime` ("0:12  hello there" and "1:02:03  …").
  - `MonoResamplerTest`:
    - `aOneKilohertzToneKeepsItsFrequencyAndLevel` (44.1 kHz stereo, 2 s at −6 dBFS → zero crossings give 1000 ± 5 Hz, RMS within 0.5 dB);
    - `contentAboveEightKilohertzIsRemoved` (a 10 kHz tone comes out at least 40 dB lower);
    - `chunkedInputMatchesWholeInput` (pushing in 1 000-sample pieces gives the same samples ±1);
    - `sixteenKilohertzPassesThrough`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:ai:testDebugUnitTest`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement** the five files as in Interfaces.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit:** `git add core/ai && git commit -m "feat(ai): words into cues, speech items, transcript paragraphs, 16 kHz resampler"`.

### Task 5: The smart-crop path and framing edits

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/framing/FramingPath.kt`, `FacePick.kt`
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/AiEdits.kt`
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/AiEditsTest.kt`; `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/framing/FramingPathTest.kt`, `FacePickTest.kt`

**Interfaces:**
- Consumes: `ClipFraming` (Task 3).
- Produces (core:model):
  - `fun ProjectDocument.applyFramings(framings: List<ClipFraming>, nowMillis: Long): ProjectDocument`. It is one edit:
    - each named main-track clip's `placement` and `keyframes` are replaced;
    - opacity stays 1;
    - keyframes outside the clip's content window are dropped;
    - an unknown id or an invalid placement is skipped;
    - nothing to apply → `this`.
- Produces (core:ai, `framing`):
  - `data class FaceBox(val left: Float, val top: Float, val right: Float, val bottom: Float)` (fractions of the shown picture), with `area` and `center`.
  - `object FacePick` with `const val GROUP_SHARE = 0.6f` and `fun followPoint(faces: List<FaceBox>): FacePoint?`. It gives the centre of the largest face, or of the box around all faces whose area is at least 60% of the largest; null for none.
  - `data class FollowInput(val clipId: String, val pictureAspect: Float, val frameAspect: Float, val timesUs: List<Long>, val points: List<FacePoint?>)`. `timesUs` are content times, and `points` are in shown-picture fractions.
  - `object FramingPath` with constants `FACE_LINE = 0.4f`, `SIGMA_US = 400_000L`, `MAX_KEYFRAMES = 30` and `START_TOLERANCE = 0.01f`. Its function `fun follow(input: FollowInput): ClipFraming`:
    - scale is the cover scale, `max(p/f, f/p)` for picture aspect p and frame aspect f, clamped to `LayerPlacement.MAX_SCALE`;
    - the centre is `cx = 0.5 − (px − 0.5)·Dw` and `cy = 0.4 − (py − 0.5)·Dh`, where Dw and Dh are the shown picture's size in frame fractions, clamped to `[1 − D/2, D/2]` on each axis;
    - frames with no point take the neighbours' interpolation in between and hold the nearest one at the ends;
    - the path is a Gaussian (σ 0.4 s) over time;
    - Ramer–Douglas–Peucker runs on (cx, cy) against time, using the larger of the two axis errors. The tolerance starts at 0.01 and doubles until there are at most 30 keyframes; the first and last samples are always kept;
    - keyframes are LINEAR;
    - a single sample gives the placement with no keyframes;
    - no point anywhere gives the cover scale centred, no keyframes and `followedFaces = false`.

- [ ] **Step 1: Write the failing tests:**
  - `FacePickTest`: `theLargestFaceIsFollowed`, `facesAlmostAsLargeAreFollowedTogether` (60%), `smallerFacesAreIgnored` (59%), `noFacesNoPoint`.
  - `FramingPathTest` (16:9 picture into a 9:16 frame unless stated otherwise):
    - `coverScaleFillsTheFrame` (scale = (16/9)/(9/16) = 3.1605);
    - `aFaceOnTheRightMovesThePictureLeft` (point x = 0.8 → `cx < 0.5`);
    - `theWindowNeverLeavesThePicture` (point x = 1.0 → `cx == 1 − Dw/2`);
    - `facesSitFortyPercentDown` (a 9:16 picture into a 16:9 frame, point y = 0.5 → `cy` is clamped or 0.4 as computed);
    - `framesWithoutFacesTakeTheirNeighbours`;
    - `noFacesAnywhereIsCentred`;
    - `aPhotoGetsOneStillPlacement`;
    - `aJitteryPathIsSmoothedAndSimplified` (240 samples with noise → at most 30 keyframes, all LINEAR, times ascending, first and last at the ends);
    - `keyframeTimesAreContentTime` (`timesUs` 2 s…6 s → keyframes in 2 s…6 s).
  - `AiEditsTest`: `framingsReplacePlacementAndKeyframesInOneEdit`, `unknownClipsAreSkipped`, `mainClipsKeepFullOpacity`, `keyframesOutsideTheClipAreDropped`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:model:test --tests '*AiEditsTest' :core:ai:testDebugUnitTest --tests '*Framing*' --tests '*FacePick*'`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement** as in Interfaces.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit:** `git add core/model core/ai && git commit -m "feat(ai): smart-crop path, face pick and framing edits"`.

### Task 6: ML Kit set-up, the module installer and the subject cutter

**Files:**
- Modify: `gradle/libs.versions.toml`, `core/ai/build.gradle.kts`, `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/di/AiModule.kt`; `.github/scripts/media-tests.sh` (loop over `core/media` and `core/ai`, running `:core:<module>:connectedDebugAndroidTest` per class and copying each module's results)
- Create:
  - In `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/mlkit/`: `TaskAwait.kt`, `PlayModules.kt` (implements `EngineInstaller`), `SubjectModel.kt` (the internal seam plus `MlKitSubjectModel`).
  - In `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cutout/`: `GreyPng.kt`, `MaskStats.kt`, `Coverage.kt`, `MlKitSubjectCutter.kt`.
  - `core/media/src/main/kotlin/com/frameflow/studio/core/media/photo/UprightPictures.kt`.
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cutout/GreyPngTest.kt`, `MaskStatsTest.kt`, `CoverageTest.kt`, `SubjectCutterTest.kt` (Robolectric, with a fake `SubjectModel`); `core/ai/src/androidTest/kotlin/com/frameflow/studio/core/ai/device/SubjectCutterDeviceTest.kt`

**Interfaces:**
- Consumes: `SubjectCutter`, `CutoutResult`, `AiProgress`, `EngineInstaller` (Task 3); `OwnedMedia.isCutoutFile` and `CUTOUT_PREFIX` (Task 2); `MediaLocator.newProjectFile` and `uriOf`; `MediaProbe`; `IdGenerator`.
- Produces:
  - `suspend fun <T> Task<T>.awaitResult(): T`. This is the `suspendCancellableCoroutine` adapter. Cancelling the coroutine does not cancel the Task.
  - `class UprightPictures @Inject constructor(@ApplicationContext context: Context) { fun decode(uri: String, rotationDegrees: Int, maxLongSide: Int): Bitmap? }`. The result is an ARGB_8888 bitmap with the turn applied and the long side at most `maxLongSide`; null when the picture cannot be read.
  - `object GreyPng { fun encode(width: Int, height: Int, grey: ByteArray): ByteArray }`. This writes an 8-bit greyscale PNG: IHDR colour type 0, filter 0, one IDAT compressed with `java.util.zip.Deflater`, and IEND, with CRCs.
  - `object MaskStats { const val THRESHOLD = 0.5f; const val MIN_SHARE = 0.005f; fun subjectFound(confidence: FloatArray): Boolean }`
  - `object Coverage { fun alpha(confidence: Float, feather: Float, edge: Float): Float }` is the smoothstep with centre `0.5 − 0.4 × edge` and half-width `0.05 + 0.25 × feather`. `const val DEFAULT_FEATHER = 0.3f` and `DEFAULT_EDGE = 0f` come from `PhotoCutout`'s defaults.
  - `internal interface SubjectModel { suspend fun confidences(bitmap: Bitmap): FloatArray }`. The ML Kit implementation enables only `enableForegroundConfidenceMask()` and closes its client after each call.
  - `MlKitSubjectCutter @Inject` implements `SubjectCutter`:
    1. Install SUBJECTS first if needed, reporting `Downloading`.
    2. Decode upright at 2048.
    3. Report `Working`.
    4. On success, `findSubject` writes `cutout-<id>.png` (GreyPng of `round(conf × 255)`) and returns `Mask("ff-project:cutout-<id>.png")`.
    5. On success, `cutOut` writes `cutout-<id>.png` as RGBA (the photo's pixels with alpha `Coverage.alpha(conf, 0.3, 0)`), probes it and returns `Picture(asset)`. The asset has kind IMAGE, `rotationDegrees` 0, the same `displayName`, and mime `image/png`.

    Results and failures:
    - `MaskStats` failing → `NoSubject`, and no file is written;
    - an unreadable picture → `Failed(UNREADABLE)`;
    - an engine that cannot run → `Failed(ENGINE_UNAVAILABLE)`;
    - a failed download → `Failed(DOWNLOAD_FAILED)`;
    - an IOException while writing → `Failed(NO_SPACE)`;
    - bitmaps are recycled in `finally`;
    - on cancel, a partly written file is deleted.
  - `PlayModules @Singleton @Inject` implements `EngineInstaller`:
    - Play services missing or out of date (`GoogleApiAvailability`) → `UNAVAILABLE(PLAY_SERVICES_MISSING)`;
    - `areModulesAvailable` → READY or DOWNLOADABLE;
    - while its own `installModules` runs → DOWNLOADING;
    - progress is `bytesDownloaded / totalBytesToDownload`.
  - `AiModule` binds `SubjectCutter` and `EngineInstaller`.

- [ ] **Step 1: Resolve the new artifacts online once.** Add to the catalogue:
  - `mlkitSubjects = "16.0.0-beta1"`, `mlkitFaces = "17.1.0"`, `mlkitSpeech = "1.0.0-beta1"`, `playServicesBase = "18.11.1"`;
  - libraries `mlkit-subject-segmentation`, `mlkit-face-detection`, `mlkit-genai-speech` and `play-services-base`.

  Add them to `core/ai` as `implementation`, then run `./gradlew -q :core:ai:dependencies --configuration debugRuntimeClasspath | tail -5`. Expected: the tree lists the four artifacts with no FAILED.
- [ ] **Step 2: Write the failing tests:**
  - `GreyPngTest`:
    - `writesAGreyPngThatDecodes` (javax.imageio reads 3×2 pixels back, type grey, values equal);
    - `rejectsWrongSizes`.
  - `MaskStatsTest`:
    - `halfAPercentFindsASubject` (5 of 1000 at 0.5 → true; 4 → false).
  - `CoverageTest`:
    - `defaultsMakeASoftEdgeAroundHalf` (0.5 → 0.5; 0.3 → 0; 0.7 → 1 with feather 0.3);
    - `edgeMovesTheCentre` (edge 1 → centre 0.1);
    - `featherWidensTheRamp`.
  - `SubjectCutterTest` (Robolectric; a fake model; fake installer READY; a 64×48 PNG in a temp project):
    - `aSubjectWritesAGreyMaskInTheProject` (the file exists, the URI passes `isCutoutFile`, its size is 64×48);
    - `noSubjectWritesNothing`;
    - `aCutOutPictureKeepsTheSizeAndHasAlpha`;
    - `aMissingModuleIsDownloadedFirst` (installer DOWNLOADABLE → progress starts with `Downloading`);
    - `unavailablePlayServicesFails`;
    - `aCancelledFindWritesNoMask` (the model suspends; cancel → no `cutout-*.png` left in the media folder);
    - `findingAgainNeverOverwrites` (two finds → two different files, both there).
- [ ] **Step 3: Run** `./gradlew --offline -q :core:ai:testDebugUnitTest`. Expected: FAIL, unresolved references.
- [ ] **Step 4: Implement** the files as in Interfaces.
- [ ] **Step 5: Run** the Step 3 command. Expected: PASS.
- [ ] **Step 6: Write the device test.** `SubjectCutterDeviceTest.findsTheSubjectOfAGeneratedPicture`:
  1. Draw a 640×480 picture with a dark-red disc of radius 150 px on a light grey background, and write it to a temp project.
  2. Ask the installer for SUBJECTS, waiting up to 120 s. If the module is not READY, log `FfDiag subject module <state> <reason>` and `assumeTrue(false)`.
  3. Run `findSubject`. Assert the result is `Mask` or `NoSubject`.
  4. If `Mask`: the PNG decodes at 640×480, the disc's centre is above 128, and a corner is below 128.
  5. Log the result with FfDiag.
- [ ] **Step 7: Run** `./gradlew --offline -q :core:ai:compileDebugAndroidTestKotlin :app:compilePreviewJavaWithJavac`. Expected: PASS. CI runs the device test.
- [ ] **Step 8: Commit:** `git add gradle/libs.versions.toml core/ai core/media .github/scripts/media-tests.sh && git commit -m "feat(ai): ML Kit set-up, Play services modules and the subject cutter"`.

### Task 7: The face finder: faces with contours, and faces to follow

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/framing/FaceModel.kt` (internal seam + `MlKitFaceModel`), `FaceShapes.kt`, `FrameSource.kt`, `MlKitFaceFinder.kt`
- Modify: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/di/AiModule.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/framing/FaceShapesTest.kt`, `FaceFinderTest.kt` (Robolectric); `core/ai/src/androidTest/kotlin/com/frameflow/studio/core/ai/device/FaceFinderDeviceTest.kt`

**Interfaces:**
- Consumes:
  - `FaceFinder`, `FacesResult`, `FramingResult` (Task 3);
  - `FacePick`, `FaceBox`, `FollowInput`, `FramingPath`, `ClipFraming` (Task 5);
  - `ClipTransform.shownPoint` and `shownAspect` (Task 2);
  - `UprightPictures`, `PlayModules` and `awaitResult` (Task 6);
  - `FrameReader` (core:media).
- Produces:
  - `internal data class PixelBox(val left: Float, val top: Float, val right: Float, val bottom: Float)`
  - `internal data class FaceContours(val points: Map<Int, List<PointF>>)`, keyed by `FaceContour` type.
  - `internal interface FaceModel { suspend fun boxes(bitmap: Bitmap, accurate: Boolean, minFaceSize: Float): List<PixelBox>; suspend fun contours(bitmap: Bitmap): FaceContours? }`
  - `internal fun interface FrameSource { fun open(uri: String): FrameReader }`. The default is `FrameSampler::open`.
  - `object FaceShapes` with `const val MARGIN = 0.4f`, `MIN_WIDTH_SHARE = 0.05f` and `fun toPhoto(contours: FaceContours, cropLeft: Int, cropTop: Int, photoWidth: Int, photoHeight: Int): FaceShape?`. Each polygon is built from ML Kit contours:

    | Polygon | Contours |
    |---|---|
    | oval | FACE |
    | eyes | LEFT_EYE, RIGHT_EYE |
    | each brow | EYEBROW_TOP, then the reversed EYEBROW_BOTTOM |
    | outerLips | UPPER_LIP_TOP, then the reversed LOWER_LIP_BOTTOM |
    | innerMouth | UPPER_LIP_BOTTOM, then the reversed LOWER_LIP_TOP |

    Points become `(x + cropLeft) / photoWidth` and `(y + cropTop) / photoHeight`. A missing contour gives null.
  - `MlKitFaceFinder @Inject` implements `FaceFinder`:
    - **findFaces:**
      1. Install FACES if needed.
      2. Decode upright at 2048.
      3. Pass 1: accurate boxes with no contours. Keep faces at least 5% of the width, at most 10, largest first.
      4. Pass 2: for each face, crop the box grown by 40% each side (clamped), search with contours, and map back.
      5. Shapes that come back null are left out. None left → `NoFace`.
    - **followFaces:** each main-track VIDEO or IMAGE clip that is at least 0.5 s long and readable gets a `ClipFraming`.
      - A video is sampled `n = min(240, max(2, ceil(sourceLengthS × 2)))` times, at the centres of n equal parts of its source range, with `exactFrame(t, 480)`.
      - Faces are found in fast mode with a minimum face size of 0.1. Boxes are mapped to shown fractions through the clip's transform.
      - A photo is one accurate search at 1024.
      - Progress is `Working(fraction, part = i + 1, of = count)`.
      - Clips are closed and bitmaps recycled as they go.
  - `AiModule` binds `FaceFinder`.

- [ ] **Step 1: Write the failing tests:**
  - `FaceShapesTest`:
    - `contoursMapBackFromTheCrop`;
    - `browsAndLipsAreClosedPolygons` (point counts: brows 10, outer lips 20, inner mouth 18);
    - `aMissingContourDropsTheFace`.
  - `FaceFinderTest` (fake model, fake frame source of solid frames):
    - `upToTenFacesLargestFirst` (12 boxes in → 10 out, in order);
    - `facesUnderFivePercentWideAreIgnored`;
    - `contoursAreSearchedInACropWithAFortyPercentMargin` (the model records a 140×140 crop for a 100 px face in its middle);
    - `noFaceFound`;
    - `followFacesFramesEachVisualClip` (a video with faces gives `followedFaces`; a photo with none gives `followedFaces == false`);
    - `shortClipsAreLeftAlone` (0.4 s);
    - `samplesAreTwoASecondAndAtMost240` (10 s → 20 frames; 10 min → 240);
    - `progressNamesTheClip`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*Face*'`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement** as in Interfaces.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Write the device test.** `FaceFinderDeviceTest.searchesAGeneratedFace`:
  1. Draw a 480×480 picture: a skin-tone ellipse, two dark eyes, brows and a mouth on grey.
  2. Install FACES with up to 120 s. Not READY → FfDiag plus skip.
  3. Run `findFaces` and assert `Found` or `NoFace`.
  4. If `Found`: every shape `isValid` and its oval lies in the picture.
  5. Log the result with FfDiag.
- [ ] **Step 6: Run** `./gradlew --offline -q :core:ai:compileDebugAndroidTestKotlin`. Expected: PASS.
- [ ] **Step 7: Commit:** `git add core/ai && git commit -m "feat(ai): face finder with contours, and faces to follow for smart crop"`.

### Task 8: Listening: sound into 16 kHz windows, and the speech listener

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/speech/PcmSource.kt`, `SpeechAudio.kt`, `SpeechModel.kt` (internal seam + `MlKitSpeechModel`), `MlKitSpeechListener.kt`, `SpeechLanguages.kt`
- Modify: `AiModule.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/speech/SpeechAudioTest.kt`, `SpeechListenerTest.kt`, `SpeechLanguagesTest.kt`; `core/ai/src/androidTest/kotlin/com/frameflow/studio/core/ai/device/SpeechDeviceTest.kt`

**Interfaces:**
- Consumes:
  - `SpeechListener`, `HeardResult` and `SpeechLanguage` (Task 3);
  - `SpeechItems`, `WordTiming`, `MonoResampler` and `TimedText` (Task 4);
  - `PcmDecoder`, `WavWriter`, `MediaLocator` and `MediaProbe` (core:media).
- Produces:
  - `internal fun interface PcmSource { fun decode(uri: String, fromUs: Long, toUs: Long, sink: PcmDecoder.Sink): Boolean }`. The default wraps `PcmDecoder`.
  - `data class WavWindow(val file: File, val startUs: Long)`. `startUs` is from the start of the range.
  - `class SpeechAudio(…, windowUs: Long = WINDOW_US)` with `const val WINDOW_US = 600_000_000L` and `suspend fun windows(uri: String, fromUs: Long, toUs: Long, dir: File, onProgress: (Float) -> Unit): List<WavWindow>?`. It returns 16 kHz mono 16-bit WAVs written with `WavWriter`, or null when the sound cannot be read.
  - `object SpeechLanguages { val BUILT_IN = listOf("en-US", "ms-MY", "id-ID"); fun offered(phone: Locale): List<String>; fun forAppLanguage(appTag: String?): String? }`:
    - `offered` adds the phone's tag when its language is not en, ms or in/id;
    - `forAppLanguage` maps en→en-US, ms→ms-MY, in or id→id-ID.
  - `internal interface SpeechModel { suspend fun state(tag: String): EngineState; fun download(tag: String): Flow<Float>; suspend fun hear(wav: File, tag: String): List<TimedText> }`. The ML Kit implementation:
    - basic mode, the tag's `Locale`, word timing on;
    - `AudioSource.fromFile`;
    - collects `FinalTextResponse` word timings;
    - throws `IOException` on `ErrorResponse`;
    - closes the recognizer in `finally`.
  - `MlKitSpeechListener @Inject` implements `SpeechListener`:
    - API below 31 → every language `UNAVAILABLE`.
    - `captions`:
      - no items → `NoSpeech`;
      - more than 60 minutes → `TooLong`, before any decoding;
      - a DOWNLOADABLE language is downloaded first (`Downloading`);
      - each item's windows are heard in turn (`Working(f, i + 1, items)`);
      - each WAV is deleted right after it is heard, and the `cacheDir/speech` folder is emptied in `finally`;
      - no words → `NoSpeech`;
      - otherwise `Heard(words sorted, document.durationUs)`.
    - `transcribe`: the same for one file, with duration from `MediaProbe`. It is treated as one `SpeechItem` at 0 with speed 1.
    - Failures:
      - unreadable sound → `Failed(UNREADABLE)`;
      - engine errors → `Failed(ENGINE_FAILED)`;
      - a failed download → `Failed(DOWNLOAD_FAILED)`.
  - `AiModule` binds `SpeechListener`.

- [ ] **Step 1: Write the failing tests:**
  - `SpeechLanguagesTest`: `threeBuiltInPlusThePhonesLanguage` (fr-FR → 4; ms-MY → 3; in-ID → 3); `appLanguagesMapToTags`.
  - `SpeechAudioTest` (a fake PCM source of a 1 kHz 48 kHz stereo tone, `windowUs` = 1 s):
    - `aLongRangeIsCutIntoWindows` (2.5 s → windows at 0, 1 s and 2 s; the last holds 8 000 samples);
    - `windowsAre16kMonoWavs` (header fields);
    - `unreadableSoundGivesNull`.
  - `SpeechListenerTest` (fake model and fake PCM):
    - `wordsLandOnTheTimeline` (an item at 5 s; the model hears "hello" at 1 000 ms → 6.0 s);
    - `moreThanAnHourIsRefusedBeforeListening` (61 minutes of recordings → `TooLong`; the PCM source was never called);
    - `noItemsIsNoSpeech`;
    - `silenceIsNoSpeech`;
    - `wavsAreDeletedAfterHearing`;
    - `aDownloadableLanguageIsDownloadedFirst`;
    - `anEngineErrorFails`;
    - `oldAndroidOffersNothing` (`@Config(sdk = [30])`).
- [ ] **Step 2: Run** `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*Speech*'`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement** as in Interfaces. Read the ML Kit class names with `javap` from the resolved AAR before writing `MlKitSpeechModel`. A name that differs from §16 is a ruling.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Write the device test.** `SpeechDeviceTest.hearsWhatTheVoiceSaid`:
  1. Skip (FfDiag) when the API is below 31, when there is no offline English voice, or when en-US is not READY after a download of up to 180 s.
  2. Text-to-speech writes "hello world this is a test" to a cache WAV.
  3. Run `transcribe` on its `file://` URI.
  4. Assert the result is `Heard` or `NoSpeech`, never `Failed`.
  5. If `Heard`: some word contains "hello", ignoring case, and the words are in time order.
  6. Log the words with FfDiag.
- [ ] **Step 6: Run** `./gradlew --offline -q :core:ai:compileDebugAndroidTestKotlin`. Expected: PASS.
- [ ] **Step 7: Commit:** `git add core/ai && git commit -m "feat(ai): speech listener, 16 kHz sound windows and offered languages"`.

### Task 9: Voices: text to speech, voiceover files and audio in the Music folder

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/voice/Synthesizer.kt` (internal seam + `AndroidSynthesizer`), `AndroidVoiceMaker.kt`, `VoiceChoice.kt`
- Modify: `AiModule.kt`; `core/media/src/main/kotlin/com/frameflow/studio/core/media/export/GallerySaver.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/voice/VoiceMakerTest.kt`, `VoiceChoiceTest.kt`; `core/media/src/test/kotlin/com/frameflow/studio/core/media/export/GallerySaverKindTest.kt`; `core/ai/src/androidTest/kotlin/com/frameflow/studio/core/ai/device/VoiceDeviceTest.kt`

**Interfaces:**
- Consumes: `VoiceMaker`, `VoiceRequest`, `VoiceList`, `OfflineVoice` and `VoiceResult` (Task 3); `MediaLocator.newProjectFile`; `MediaProbe`; `IdGenerator`.
- Produces:
  - `internal interface Synthesizer`:
    - `suspend fun open(): Boolean`;
    - `val engineName: String?`;
    - `fun voices(): List<Voice>`;
    - `suspend fun speak(text: String, voice: Voice, rate: Float, pitch: Float)`;
    - `suspend fun toFile(text: String, voice: Voice, rate: Float, pitch: Float, file: File): Boolean`;
    - `fun stop()`;
    - `fun shutdown()`.

    The Android one wraps `TextToSpeech`, completing through `UtteranceProgressListener`.
  - `object VoiceChoice`:
    - `fun offline(voices: List<Voice>): List<OfflineVoice>` keeps a voice only when it is not `isNetworkConnectionRequired` and does not list `TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED`. The list is sorted by language display name, then quality descending, then name. Display names are "<language (country)> <n>", numbered per language.
    - `fun default(voices: List<OfflineVoice>, appLanguage: String?, phone: Locale): OfflineVoice?` picks the app's language, else the phone's, else English, else the first.
    - `fun title(text: String): String` takes the first 4 words, up to 32 characters, with an ellipsis when cut.
  - `AndroidVoiceMaker @Singleton @Inject` implements `VoiceMaker`:
    - `voiceover` requires `request.isValid`: text 1..2000 after trim, rates 0.5–2.0.
    - It writes `voiceover-<id>.wav` with `newProjectFile`, probes it and returns `Made(asset)`. The asset has kind AUDIO and `displayName = VoiceChoice.title(text)`.
    - A failed write deletes the file and returns `Failed(ENGINE_FAILED)`.
    - `release()` shuts the engine down; the next call opens it again.
  - `SavedKind.AUDIO(Environment.DIRECTORY_MUSIC)` uses the `MediaStore.Audio.Media` collections, in `Music/FRAMEFLOW` on Android 10+, and the existing folder path on 8–9.
  - `internal fun collectionOf(kind: SavedKind): Uri` is visible for the test.
  - `AiModule` binds `VoiceMaker`.

- [ ] **Step 1: Write the failing tests:**
  - `VoiceChoiceTest`:
    - `onlyOfflineInstalledVoicesAreOffered`;
    - `defaultFollowsAppThenPhoneThenEnglish`;
    - `titlesAreTheFirstWords` ("Welcome to our summer trip video" → "Welcome to our summer…").
  - `VoiceMakerTest` (Robolectric, fake synthesizer):
    - `aVoiceoverIsAProjectWav` (the file name starts with `voiceover-`, it is in the project media folder, and the asset is AUDIO named by its first words);
    - `aFailedWriteLeavesNoFile`;
    - `invalidRequestsAreRejected` (2001 characters, rate 2.5 → `IllegalArgumentException`);
    - `releaseClosesTheEngine`.
  - `GallerySaverKindTest`: `audioGoesToTheMusicCollection`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*Voice*' :core:media:testDebugUnitTest --tests '*GallerySaverKindTest'`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement** as in Interfaces.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Write the device test.** `VoiceDeviceTest.writesASpokenWav`:
  1. Skip (FfDiag) when there is no offline voice.
  2. Call `toFile("Testing one two three")` into the cache.
  3. Assert the WAV header parses, the duration is over 0.3 s, and some sample's level is over −40 dBFS.
- [ ] **Step 6: Run** `./gradlew --offline -q :core:ai:compileDebugAndroidTestKotlin`. Expected: PASS.
- [ ] **Step 7: Commit:** `git add core/ai core/media && git commit -m "feat(ai): offline voices, voiceover files, audio saved to Music"`.

### Task 10: Live statuses from the phone's engines

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/engine/DefaultAiEngines.kt`
- Modify: `core/data/src/main/kotlin/com/frameflow/studio/core/data/ai/AiCatalogRepository.kt`; `AiModule.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/engine/DefaultAiEnginesTest.kt`; `core/data/src/test/kotlin/com/frameflow/studio/core/data/ai/AiCatalogRepositoryTest.kt`

**Interfaces:**
- Consumes: `AiEngines`, `EngineInstaller`, `SpeechListener`, `VoiceMaker` (Tasks 3, 6, 8, 9); `resolveAiStatus` and `placeWith` (Task 1).
- Produces:
  - `DefaultAiEngines @Inject` implements `AiEngines`:
    - ANALYSIS is READY;
    - SUBJECTS and FACES come from `installer.status`;
    - SPEECH is the best state among `listener.languages()`, in the order READY > DOWNLOADING > DOWNLOADABLE > UNAVAILABLE. On API below 31 it is `UNAVAILABLE(ANDROID_TOO_OLD)`;
    - VOICES is READY when `voices.voices().voices` is not empty, else `UNAVAILABLE(NO_OFFLINE_VOICE)`. `voices.release()` follows the check.
  - `AiCatalogRepository internal constructor(engines: AiEngines, builtOnDevice: Set<AiFeatureId>)`, with `@Inject constructor(engines: AiEngines) : this(engines, BUILT_ON_DEVICE)`:
    - `val features: Flow<List<AiFeatureState>>` is a cold `flow { emit(…) }` that checks the engines on each collection;
    - `BUILT_ON_DEVICE` (a companion constant) starts as `setOf(AUTO_EDIT, SCENE_DETECTION)`. Tasks 13–19 each add their features when their tool exists;
    - `builtCloud = emptySet()`;
    - `keySaved` is always false in Part A.

- [ ] **Step 1: Write the failing tests:**
  - `DefaultAiEnginesTest`: `everyEngineHasAState`, `speechTakesTheBestLanguage`, `noOfflineVoiceMeansNoVoices`, `missingPlayServicesMakesSubjectsAndFacesUnavailable`.
  - `AiCatalogRepositoryTest`: `analysisFeaturesAreAvailable`, `builtFeaturesFollowTheirEngines` (with `builtOnDevice` widened in the test through a constructor parameter, FACES unavailable → SMART_CROP is `NOT_ON_THIS_PHONE`), `unbuiltCloudFeaturesAreInDevelopment`, `eachCollectionChecksAgain`.
  - `AiStudioViewModelTest`: `nothingIsClaimedUntilTheEnginesAreChecked` (a gated `FakeAiEngines` keeps `loaded == false`).
- [ ] **Step 2: Run** `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*DefaultAiEngines*' :core:data:testDebugUnitTest --tests '*AiCatalog*' :feature:aistudio:testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** as in Interfaces. The test widens `builtOnDevice` through the internal constructor.
- [ ] **Step 4: Run** the Step 2 command, then `./gradlew --offline -q :feature:aistudio:testDebugUnitTest :app:compilePreviewJavaWithJavac`. Expected: PASS.
- [ ] **Step 5: Commit:** `git add core/ai core/data && git commit -m "feat(ai): AI Studio statuses from the phone's engines"`.

### Task 11: The photo renderer draws cut-outs, and keeps transparency

**Files:**
- Create:
  - `core/media/src/main/kotlin/com/frameflow/studio/core/media/photo/CutoutPass.kt`, `Checkerboard.kt`;
  - shaders `core/media/src/main/assets/shaders/frameflow_cutout.frag`, `frameflow_blur.frag`, `frameflow_alpha.frag`.
- Modify: `PhotoSpec.kt`, `PhotoRenderer.kt`, `PhotoExporter.kt`; every `PhotoSpec.of` caller (`feature/editor` `EditorViewModel`, `PhotoCoverRenderer`, and the photo export path in `feature/export`)
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/photo/PhotoSpecTest.kt`; `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/CutoutRenderDeviceTest.kt`

**Interfaces:**
- Consumes: `PhotoCutout`, `CutoutBackground` (Task 2); `Coverage` formula (Task 6, mirrored in GLSL).
- Produces:
  - `data class CutoutSpec(val maskUri: String, val background: CutoutBackground, val backgroundImage: PhotoImage?, val feather: Float, val edge: Float)`
  - `PhotoSpec` gains `cutout: CutoutSpec? = null` and `retouch: PhotoRetouch? = null`.
    - `val isTransparent` is true when the cut-out's background is None.
    - `needsPasses` is also true with a cut-out, or with a retouch whose `isActive` is true (Task 12 adds `isActive`; until then any retouch counts).
  - `PhotoSpec.of(document: ProjectDocument, uriOf: (String) -> String = { it })` resolves the base, the layers, the mask and the background photo through `uriOf`. Every caller passes `{ locator.uriOf(it, projectId) }`.
  - The order of the passes:
    - **With a background:** base, retouch (Task 12), cut-out composite (opaque), perspective, effects.
    - **With None:** base, retouch, perspective, effects, then the alpha pass. The alpha pass multiplies the result by the mask's coverage. The mask is drawn through the same framing and the same perspective, so effects never meet a transparent picture.
  - The mask is drawn through the photo's framing as an upright picture: `PhotoImage(maskUri, rotationDegrees = 0, bounds)` with the photo's `transform`.
  - Coverage in GLSL is `smoothstep(c − h, c + h, mask.r)`, with `c = 0.5 − 0.4·edge` and `h = 0.05 + 0.25·feather`.
  - Backgrounds:
    - **Colour:** a uniform colour.
    - **Photo:** the background picture drawn to cover the frame, upright and centred.
    - **Blur:** the framed photo blurred with radius `amount × 0.04 × min(frame.width, frame.height)`. It is computed at a reduced size, so the radius is at most 16 px there, with two separable passes, then drawn back up.
  - Pass textures are cleared to transparent black (0, 0, 0, 0) when `isTransparent`.
  - The last draw from the passes blends with ONE, ONE_MINUS_SRC_ALPHA.
  - The preview draws a grey checkerboard behind the frame first (16 dp squares, `#2A2A2A`/`#3A3A3A`). Files get none.
  - `PhotoExporter`:
    - clears to (0, 0, 0, 0) when `isTransparent`;
    - for JPEG, draws the read-back bitmap over white before compressing;
    - PNG and WebP keep alpha.

- [ ] **Step 1: Write the failing JVM test** `PhotoSpecTest`:
  - `projectFilesAreResolved`: the base, a layer and the mask with `ff-project:` URIs come back as what `uriOf` gives.
  - `aCutoutNeedsPasses`.
  - `noneBackgroundIsTransparent`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*PhotoSpecTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** `PhotoSpec` and change every caller.
- [ ] **Step 4: Run** the Step 2 command and `./gradlew --offline -q :feature:editor:compileDebugKotlin :feature:export:compileDebugKotlin`. Expected: PASS.
- [ ] **Step 5: Write the device tests.** Use a synthetic 200×100 photo (left half red, right half a blue-and-white checker) and a mask PNG (left half 255, right half 0) written into a temp project's media folder as `cutout-test.png`. Export through `PhotoExporter` at 200×100:
  - `aTransparentPngKeepsItsAlpha`: (50, 50) is red with alpha 255; (150, 50) has alpha 0.
  - `aColourBackgroundFillsOnlyOutsideTheSubject`: Colour(white) → (150, 50) is white, (50, 50) is red.
  - `blurChangesOnlyTheBackground`: Blur(1). Left-half pixels 10 px from the edge equal the plain render within 2/255. The right half's checker variance falls by at least half.
  - `aPhotoBackgroundShowsBehindTheSubject`.
  - `aJpegOfATransparentCutoutIsWhiteOutside`.
  - `effectsKeepTransparency`: each `EffectKind` at 0.5 → (150, 50) alpha stays at most 1/255.
  - `maskLinesUpWithATurnedCroppedPhoto`: a photo stored sideways (`rotationDegrees = 90`), a transform with a 90° turn, flipH and a crop of the left 75%, and a mask made upright. The subject's red pixels and the opaque pixels are the same set within 1 px of the edge.
- [ ] **Step 6: Implement** `CutoutPass`, the shaders, `Checkerboard`, the renderer order and the exporter as in Interfaces.
- [ ] **Step 7: Run** `./gradlew --offline -q :core:media:compileDebugAndroidTestKotlin :core:media:testDebugUnitTest`. Expected: PASS. CI runs the device tests.
- [ ] **Step 8: Commit:** `git add core/media feature/editor feature/export && git commit -m "feat(media): cut-outs in the photo renderer, transparent PNG and WebP"`.

### Task 12: The photo renderer retouches faces

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/photo/RetouchMasks.kt`, `RetouchPass.kt`; shaders `frameflow_retouch_blur.frag`, `frameflow_retouch.frag`
- Modify: `core/model/.../PhotoRetouch.kt` (`isActive`), `PhotoSpec.kt`, `PhotoRenderer.kt`
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/photo/RetouchMasksTest.kt` (Robolectric, `@GraphicsMode(NATIVE)`); `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/RetouchRenderDeviceTest.kt`

**Interfaces:**
- Consumes: `PhotoRetouch`, `FaceShape`, `ClipTransform.shownPoint` (Task 2).
- Produces:
  - `val PhotoRetouch.isActive: Boolean` is true when any strength is above 0. `needsPasses` uses it.
  - `object RetouchMasks { const val MAX_SIDE = 1024; fun draw(retouch: PhotoRetouch, transform: ClipTransform, frame: PixelSize): Bitmap }`. It returns an ARGB_8888 bitmap at the frame's aspect, with its long side at most 1024, and three channels:
    - R is skin: each oval filled, minus the eyes, brows and outer lips, feathered by a blur of 3% of the face's width;
    - G is the eyes, feathered by 1%;
    - B is the inner mouth, feathered by 1%.

    Points go through `transform.shownPoint`. The renderer caches the texture by `(retouch.faces, transform, frame aspect)`.
  - `RetouchPass` runs after the base draw in `drawThroughPasses`, before the cut-out, perspective and effects:
    - **Smooth:** an edge-preserving blur (range σ 0.08) at the masks' size, mixed by `skin × smooth`.
    - **Even:** pulls the chroma (YCbCr Cb and Cr) towards a wide Gaussian average (radius 4% of the face). Lightness is kept, and the mix is `skin × even`.
    - **Eyes:** lightness × `(1 + 0.25 × eyes)`, plus local contrast against the blurred version, by `eyes × eyeMask`.
    - **Teeth:** saturation × `(1 − 0.6 × teeth)` for hues 20°–70°, plus lightness `+ 0.08 × teeth`, by `teeth × mouthMask`.

- [ ] **Step 1: Write the failing test** `RetouchMasksTest`:
  - `skinExcludesEyesAndMouth`;
  - `masksFollowTheCrop`: a crop of the right half moves the oval's centroid from x 0.75 to 0.5;
  - `longSideIsCapped`.
- [ ] **Step 2: Run** `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*RetouchMasksTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** `isActive`, `RetouchMasks` and `RetouchPass` with its shaders, and wire them into the renderer.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Write the device tests.** Use a 400×400 skin-tone photo with ±12 levels of noise and one synthetic `FaceShape`: the oval centred, with eyes, brows, lips and an inner mouth drawn white:
  - `strengthZeroChangesNothing`: every strength at 0 gives exactly the same pixels as no retouch.
  - `retouchChangesOnlyInsideTheFace`: smooth 1. Outside the oval, grown by 5%, the pixels equal the plain render within 1/255. Inside the skin, the noise variance falls by at least 30%.
  - `teethWhitenOnlyInTheMouth`.
  - `eyesBrighten`.
- [ ] **Step 6: Run** `./gradlew --offline -q :core:media:compileDebugAndroidTestKotlin`. Expected: PASS.
- [ ] **Step 7: Commit:** `git add core/model core/media && git commit -m "feat(media): retouch pass for smooth skin, even tone, eyes and teeth"`.

### Task 13: The Cut out tool in the photo editor, a layer's Cut out, and export

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/photo/CutoutPanel.kt`
- Modify:
  - `feature/editor`: `EditorTool.kt`, `photo/PhotoEditor.kt`, `photo/LayersPanel.kt`, `EditorViewModel.kt`, `EditorScreen.kt` (`EditorActions`), `work/EditorWork.kt`, `work/WorkDialogs.kt`, the editor's message type, `navigation/EditorNavigation.kt` (`EditorStartTool.CUT_OUT`);
  - `feature/gallery`: `GalleryMode.kt` (`QUICK_CUTOUT`, `CUTOUT_BACKGROUND`), `GalleryViewModel.kt`, `GalleryScreen.kt` (titles);
  - `core/data/.../importing/ImportMediaUseCase.kt` (`setCutoutBackground`), `core/data/.../ai/AiCatalogRepository.kt` (`builtOnDevice += BACKGROUND_REMOVER, BACKGROUND_REPLACEMENT`);
  - `feature/export`: `ExportViewModel.kt`, `ExportScreen.kt`;
  - `app/.../navigation/FrameflowNavHost.kt`;
  - the strings of those modules.
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/photo/CutoutViewModelTest.kt`, `CutoutPanelTest.kt`; `feature/gallery/src/test/.../GalleryViewModelTest.kt`; `feature/export/src/test/.../ExportViewModelTest.kt`; `app/src/test/.../navigation/AiFeatureOpeningTest.kt`

**Interfaces:**
- Consumes:
  - `SubjectCutter`, `CutoutResult`, `AiProgress` (Task 3), with `FakeSubjectCutter` in tests;
  - `setPhotoCutout`, `setCutoutBackgroundPhoto`, `swapLayerPicture` (Task 2);
  - `PhotoSpec.isTransparent` (Task 11).
- Produces:
  - `EditorTool.CUT_OUT`
  - `EditorWork.FindingSubject(override val progress: Float, val downloading: Boolean) : Measured`. It reads "Downloading the cut-out model… n%" or "Finding the subject…".
  - `data class CutoutUi(val cutout: PhotoCutout, val backgroundName: String?)` in `EditorUiState.cutout`.
  - `CUTOUT_SWATCHES`: `0xFFFFFFFF`, `0xFF000000`, `0xFF808080`, `0xFFF3EBDD`, `0xFFBFD9F2`, `0xFFCDEBD9`, `0xFFF2CBD0`, `0xFFE3C99F`.
  - `EditorActions` / view model methods:
    - `findSubject()`;
    - `setCutoutBackground(background: CutoutBackground)`;
    - `previewCutout(feather: Float, edge: Float)`, a draft that is not saved;
    - `commitCutout(feather: Float, edge: Float)`;
    - `pickCutoutPhoto()`, which opens the gallery in `CUTOUT_BACKGROUND`;
    - `removeCutout()`;
    - `cutOutLayer(layerId: String)`.
  - Messages: `EditorMessage.NoSubject` ("No subject found") and `EditorMessage.AiFailed(failure: AiFailure)`, one sentence per failure.
  - `GalleryMode.QUICK_CUTOUT(IMAGE, 1)` creates a photo project. `GalleryMode.CUTOUT_BACKGROUND(IMAGE, 1)` calls `ImportMediaUseCase.setCutoutBackground(session, item): Boolean` and finishes.
  - `EditorStartTool.CUT_OUT` opens the tool, which finds the subject. The start-tool code no longer needs a clip for photo tools.
  - App: `galleryModeFor(BACKGROUND_REMOVER | BACKGROUND_REPLACEMENT) = QUICK_CUTOUT` and `startToolFor(QUICK_CUTOUT) = CUT_OUT`.
  - Export: a transparent spec starts as PNG. With JPEG chosen, the note `export_jpeg_no_transparency` reads "JPEG has no transparency: the background will be white".

- [ ] **Step 1: Write the failing view-model tests** `CutoutViewModelTest` (a photo project, `FakeSubjectCutter`):
  - `openingCutOutFindsTheSubject`: opening with no cut-out runs the find, and the result sets `PhotoCutout(mask1)` with None, 0.3 and 0.
  - `aDownloadShowsItsPercent`: the work shows `FindingSubject(0.4, downloading = true)` while the fake reports `Downloading(0.4)`.
  - `noSubjectSaysSoAndChangesNothing`.
  - `aFailureSaysWhyAndChangesNothing`.
  - `aCancelledFindChangesNothing`.
  - `findAgainKeepsTheEarlierMask`: find gives mask1, find again gives mask2, undo restores mask1, and mask1 ≠ mask2.
  - `backgroundChoicesAreOneUndoStepEach`.
  - `featherAndEdgeDraftsAreNotSaved`: previews change the spec on show; only the commit is saved, as one step.
  - `removeCutoutIsUndoable`.
  - `aLayerCutOutSwapsItsPicture`.

  `CutoutPanelTest`:
  - `fourBackgroundsAndTheSwatches`;
  - `blurShowsItsAmount`;
  - `photoOpensTheGallery`;
  - `findAgainAndRemoveAreThere`.

  Gallery: `cutoutBackgroundSetsThePhotoAndFinishes`, `quickCutoutMakesAPhotoProject`.

  Export: `aTransparentCutoutExportsAsPngByDefault`, `jpegOfATransparentCutoutShowsTheNote`.

  App: `backgroundToolsOpenTheGalleryForOnePhoto`, `quickCutoutOpensCutOut`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*Cutout*' :feature:gallery:testDebugUnitTest :feature:export:testDebugUnitTest :app:testDebugUnitTest --tests '*AiFeatureOpening*'`. Expected: FAIL.
- [ ] **Step 3: Implement** as in Interfaces:
  - **Toolbar:** Cut out sits between Filters and Layers in the photo toolbar, with the AI Studio icon for background removal.
  - **Layers panel:** the selected-layer row gains "Cut out", between Backward and Delete.
  - **Panel:** chips None / Colour / Blur / Photo. Colour shows the swatches; Blur shows an Amount slider. Below them, Feather and Edge sliders, then "Find again" and "Remove cut-out".
  - **Strings:** ms and in translations for every new string.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit:** `git add feature core/data app && git commit -m "feat(editor): Cut out for photos and layers, background photo, PNG export"`.

### Task 14: The Retouch tool in the photo editor

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/photo/RetouchPanel.kt`
- Modify: `EditorTool.kt` (`RETOUCH`), `photo/PhotoEditor.kt`, `EditorViewModel.kt`, `EditorScreen.kt`, `work/EditorWork.kt`, `work/WorkDialogs.kt`, `navigation/EditorNavigation.kt` (`EditorStartTool.RETOUCH`); `feature/gallery` (`QUICK_RETOUCH`); `AiCatalogRepository` (`builtOnDevice += PORTRAIT_ENHANCEMENT`); `app/.../FrameflowNavHost.kt`; strings
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/photo/RetouchViewModelTest.kt`, `RetouchPanelTest.kt`; `AiFeatureOpeningTest.kt`

**Interfaces:**
- Consumes: `FaceFinder` and `FacesResult` (Task 3), with `FakeFaceFinder` in tests; `setPhotoRetouch` (Task 2).
- Produces:
  - `EditorTool.RETOUCH`
  - `EditorWork.FindingFaces(override val progress: Float, val downloading: Boolean) : Measured`. It reads "Downloading the face model… n%" or "Finding faces…".
  - `data class RetouchUi(val retouch: PhotoRetouch)` in `EditorUiState.retouch`.
  - Methods:
    - `findFaces()`;
    - `previewRetouch(smooth: Float, even: Float, eyes: Float, teeth: Float)`, a draft;
    - `commitRetouch(smooth: Float, even: Float, eyes: Float, teeth: Float)`;
    - `removeRetouch()`.
  - `EditorMessage.NoFace` reads "No face found".
  - `GalleryMode.QUICK_RETOUCH(IMAGE, 1)`; `EditorStartTool.RETOUCH`.
  - App: `galleryModeFor(PORTRAIT_ENHANCEMENT) = QUICK_RETOUCH`.
- The panel has four sliders (Smooth skin, Even tone, Brighten eyes, Whiten teeth), a "<n> faces found" line (plural strings), "Find faces again" and "Remove retouch".
- Find again keeps the strengths and replaces only the faces.

- [ ] **Step 1: Write the failing tests:**
  - `RetouchViewModelTest`:
    - `openingRetouchFindsFaces` (defaults 0.5, 0.3, 0.3, 0);
    - `noFaceSaysSoAndChangesNothing`;
    - `findAgainKeepsTheStrengths`;
    - `slidersDraftThenCommitOnce`;
    - `removeRetouchIsUndoable`;
    - `aCancelledFindChangesNothing`.
  - `RetouchPanelTest`: `fourSlidersAndTheFaceCount`.
  - App: `portraitEnhancementOpensRetouch`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*Retouch*' :app:testDebugUnitTest --tests '*AiFeatureOpening*'`. Expected: FAIL.
- [ ] **Step 3: Implement.** Retouch follows Cut out in the photo toolbar.
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit:** `git add feature core/data app && git commit -m "feat(editor): Retouch for portraits"`.

### Task 15: Cut out for a photo overlay in the video editor

**Files:**
- Modify: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/EditorToolbar.kt` (`Tool.CUT_OUT`), `EditorViewModel.kt`, `EditorScreen.kt`; strings
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/EditorToolbarTest.kt` (or the existing toolbar test file), `OverlayCutoutViewModelTest.kt`

**Interfaces:**
- Consumes: `SubjectCutter.cutOut` (Task 3); `swapOverlayPicture` (Task 2); `EditorWork.FindingSubject` (Task 13).
- Produces:
  - `Tool.CUT_OUT("cut_out", <the cut-out icon>, R.string.editor_tool_cut_out)`. It comes after Mask for photo overlays, unless the overlay's asset URI `OwnedMedia.isArt` or `isCutoutFile`.
  - `fun cutOutOverlay(clipId: String)` runs `cutOut` and applies `swapOverlayPicture` as one undo step.

- [ ] **Step 1: Write the failing tests:**
  - Toolbar: `photoOverlaysOfferCutOut`, `artAndCutOutsDoNotOfferCutOut`, `videoOverlaysDoNotOfferCutOut`.
  - View model:
    - `cutOutSwapsTheOverlaysPicture` (one undo step, placement kept);
    - `noSubjectChangesNothing`;
    - `aCancelledCutOutChangesNothing`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*Toolbar*' --tests '*OverlayCutout*'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit:** `git add feature/editor && git commit -m "feat(editor): Cut out for photo overlays"`.

### Task 16: Smart crop in the editor, and from AI Studio

**Files:**
- Modify: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/ToolPanels.kt` (`RatioPanel`), `EditorTools` in `EditorToolbar.kt`, `EditorViewModel.kt`, `EditorScreen.kt`, `work/EditorWork.kt`, `work/WorkDialogs.kt`, the messages, `navigation/EditorNavigation.kt` (`EditorStartTool.SMART_CROP`); `feature/gallery` (`QUICK_REFRAME`); `AiCatalogRepository` (`+= SMART_CROP`); `app/.../FrameflowNavHost.kt`; strings
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/SmartCropViewModelTest.kt`, `RatioPanelTest.kt`; `AiFeatureOpeningTest.kt`

**Interfaces:**
- Consumes: `FaceFinder.followFaces` and `FramingResult` (Task 3); `applyFramings` (Task 5).
- Produces:
  - `RatioPanel(…, onSmartCrop: () -> Unit)`, with a "Smart crop" button under the ratio chips.
  - `fun smartCrop()`. It runs `followFaces` as `EditorWork.SmartCropping(override val progress: Float, val part: Int, val of: Int) : Measured`, which reads "Following faces… clip 2 of 5" and has a bar and Cancel. It applies the framings in one undo step.
  - Messages:
    - `EditorMessage.SmartCropDone(followed: Int, centred: Int)`. It uses plurals for each count and drops the second sentence when `centred == 0`: "Smart crop followed faces in 4 clips. 1 clip had no faces, so it is centred."
    - `EditorMessage.NothingToFrame`.
  - `GalleryMode.QUICK_REFRAME(VIDEO, 1)` and `EditorStartTool.SMART_CROP`. The start tool sets the ratio to the opposite of the first clip's shown orientation, then runs `smartCrop()`:
    - landscape → 9:16;
    - portrait → 16:9;
    - square → 9:16.
  - App: `galleryModeFor(SMART_CROP) = QUICK_REFRAME`.

- [ ] **Step 1: Write the failing tests:**
  - `SmartCropViewModelTest`:
    - `smartCropIsOneUndoStep`;
    - `cancelledSmartCropChangesNothing`;
    - `theSummarySaysHowManyWereCentred`;
    - `progressNamesTheClip`;
    - `aFailureChangesNothing`;
    - `quickReframeTurnsTheRatioThenFollows` (a 1920×1080 clip → 9:16, then framed; a 1080×1920 clip → 16:9).
  - `RatioPanelTest`: `smartCropButtonRuns`.
  - App: `smartCropOpensTheGalleryForOneVideo`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*SmartCrop*' --tests '*RatioPanel*' :app:testDebugUnitTest --tests '*AiFeatureOpening*'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit:** `git add feature core/data app && git commit -m "feat(editor): Smart crop that follows faces"`.

### Task 17: Auto captions in the editor, and from AI Studio

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/captions/AutoCaptionsSheet.kt`
- Modify: `captions/CaptionsPanel.kt` ("Auto captions" button), `EditorViewModel.kt`, `EditorScreen.kt`, `work/EditorWork.kt`, `work/WorkDialogs.kt`, the messages, `navigation/EditorNavigation.kt` (`EditorStartTool.CAPTIONS`); `feature/gallery` (`QUICK_CAPTIONS`); `AiCatalogRepository` (`+= CAPTIONS`); `app/.../FrameflowNavHost.kt`; strings
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/captions/AutoCaptionsViewModelTest.kt`, `AutoCaptionsSheetTest.kt`; `AiFeatureOpeningTest.kt`

**Interfaces:**
- Consumes:
  - `SpeechListener` (Task 3), with `FakeSpeechListener` in tests;
  - `SpeechLanguages.forAppLanguage` (Task 8);
  - `CaptionCues.group` (Task 4);
  - `importCaptions` (Phase 4A).
- Produces:
  - `data class AutoCaptionsUi(val languages: List<SpeechLanguage>, val selected: String?, val replace: Boolean, val hasCaptions: Boolean, val downloading: Map<String, Float>)` in `EditorUiState.autoCaptions`. It is null when the sheet is closed.
  - Methods:
    - `openAutoCaptions()`;
    - `chooseCaptionLanguage(tag: String)`;
    - `downloadCaptionLanguage(tag: String)`;
    - `setReplaceCaptions(replace: Boolean)`;
    - `startAutoCaptions()`;
    - `closeAutoCaptions()`.
  - The default language is the app language's tag when it is offered and not UNAVAILABLE, else the phone's, else the first not UNAVAILABLE.
  - Each language row shows "Ready", "Download" (then "n%") or "Not on this phone".
  - "Replace the captions already there" is shown only with captions, and is on by default.
  - `EditorWork.Listening(override val progress: Float, val part: Int, val of: Int, val downloading: Boolean) : Measured` reads "Listening… 2 of 4", or "Downloading the speech model… n%".
  - Messages: `EditorMessage.CaptionsAdded(count: Int)` (plurals), `EditorMessage.NoSpeech` ("No speech found") and `EditorMessage.SpeechTooLong` ("Captions can listen to up to 60 minutes at a time").
  - `GalleryMode.QUICK_CAPTIONS(VIDEO, 1)`; `EditorStartTool.CAPTIONS` opens the Captions panel with the sheet open.
  - App: `galleryModeFor(CAPTIONS) = QUICK_CAPTIONS`.

- [ ] **Step 1: Write the failing tests:**
  - `AutoCaptionsViewModelTest`:
    - `heardWordsBecomeOneUndoableImport` (the cues follow `CaptionCues`);
    - `replaceIsOnWhenCaptionsExist`;
    - `noSpeechChangesNothing`;
    - `tooLongSaysTheLimit`;
    - `aCancelledRunChangesNothing`;
    - `theAppLanguageIsChosenFirst`;
    - `downloadingShowsPercentThenReady`;
    - `quickCaptionsOpensTheSheet`.
  - `AutoCaptionsSheetTest`: `languagesShowTheirState`, `replaceToggleOnlyWithCaptions`, `startIsDisabledWithoutAUsableLanguage`.
  - App: `captionsOpensTheGalleryForOneVideo`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*AutoCaptions*' :app:testDebugUnitTest --tests '*AiFeatureOpening*'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit:** `git add feature core/data app && git commit -m "feat(editor): Auto captions that listen on the phone"`.

### Task 18: Speech to text in AI Studio

**Files:**
- Create: `feature/aistudio/src/main/kotlin/com/frameflow/studio/feature/aistudio/speech/SpeechToTextScreen.kt`, `SpeechToTextViewModel.kt`; `feature/aistudio/src/main/kotlin/com/frameflow/studio/feature/aistudio/navigation/SpeechToTextNavigation.kt`
- Modify: `AiCatalogRepository` (`+= SPEECH_TO_TEXT`); `app/.../FrameflowNavHost.kt` (`openAiFeature`, `aiFeaturesThatOpen`); `feature/aistudio` strings
- Test: `feature/aistudio/src/test/kotlin/com/frameflow/studio/feature/aistudio/speech/SpeechToTextViewModelTest.kt`, `SpeechToTextScreenTest.kt`; `AiFeatureOpeningTest.kt`

**Interfaces:**
- Consumes: `SpeechListener.transcribe` and `languages` (Task 3); `Transcript` and `CaptionCues` (Task 4); `Srt.write`.
- Produces:
  - `data object SpeechToTextRoute`; `fun NavController.navigateToSpeechToText()`; `fun NavGraphBuilder.speechToTextScreen(onBack: () -> Unit)`.
  - `SpeechToTextViewModel`. Its state is `SpeechToTextUiState(languages, selected, phase)`, where `phase` is one of `Choosing`, `Listening(progress, downloading)`, `Done(paragraphs: List<Paragraph>)`, `NoSpeech`, `TooLong` or `Failed(failure)`. Its methods are `chooseFile(uri: String)`, `chooseLanguage(tag: String)` and `cancel()`, plus `textFile(): String` (`Transcript.text`) and `subtitleFile(): String` (`Srt.write(CaptionCues.group(words))`).
  - The screen:
    - opens Android's picker once, on its first appearance (`OpenDocument`, `audio/*` and `video/*`), and shows "Choose a file" if that is cancelled;
    - shows the transcript;
    - offers Copy (clipboard), Share (`ACTION_SEND` text/plain), "Save as text" (`CreateDocument("text/plain")`, `.txt`) and "Save as subtitles" (`CreateDocument("application/x-subrip")`, `.srt`), written through `contentResolver.openOutputStream`;
    - says "Saved" or "Couldn't save the file".

- [ ] **Step 1: Write the failing tests:**
  - `SpeechToTextViewModelTest`:
    - `aFileIsHeardIntoParagraphs`;
    - `noSpeechSaysSo`;
    - `tooLongSaysTheLimit`;
    - `cancelGoesBackToChoosing`;
    - `subtitlesFollowTheCueRules`;
    - `theLanguageCanBeChanged`.
  - `SpeechToTextScreenTest`: `paragraphsShowTheirTimes`, `copyShareAndSaveAreOffered`.
  - App: `speechToTextOpensItsScreen`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:aistudio:testDebugUnitTest :app:testDebugUnitTest --tests '*AiFeatureOpening*'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit:** `git add feature/aistudio core/data app && git commit -m "feat(aistudio): Speech to text on the phone"`.

### Task 19: Voiceover in the editor and in AI Studio

**Files:**
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/audio/VoiceoverPanel.kt`; `feature/aistudio/src/main/kotlin/com/frameflow/studio/feature/aistudio/voice/VoiceoverScreen.kt`, `VoiceoverViewModel.kt`; `feature/aistudio/src/main/kotlin/com/frameflow/studio/feature/aistudio/navigation/VoiceoverNavigation.kt`
- Modify: `EditorTool.kt` (`VOICEOVER`, `isForProject`), `audio/AudioPanels.kt` (`AudioMenuPanel(onVoiceover)`), `EditorToolbar.kt` (`EditorTools`), `EditorViewModel.kt`, `EditorScreen.kt`; `AiCatalogRepository` (`+= VOICEOVER`); `app/.../FrameflowNavHost.kt`; the strings of both features
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/audio/VoiceoverViewModelTest.kt`, `VoiceoverPanelTest.kt`; `feature/aistudio/src/test/kotlin/com/frameflow/studio/feature/aistudio/voice/VoiceoverViewModelTest.kt`; `AiFeatureOpeningTest.kt`

**Interfaces:**
- Consumes:
  - `VoiceMaker` (Task 3), with `FakeVoiceMaker` in tests;
  - `VoiceChoice.default` (Task 9);
  - `addAudio(asset, atUs, newId, newTrackId, nowMillis, fitToProject = false)`;
  - `GallerySaver.save(file, displayName, "audio/wav", SavedKind.AUDIO)` (Task 9).
- Produces (editor):
  - `EditorTool.VOICEOVER`, a project tool opened from the Audio menu, next to Record.
  - `data class VoiceoverUi(val voices: VoiceList?, val voiceId: String?, val speaking: Boolean)` in `EditorUiState.voiceover`.
  - Methods: `previewVoiceover(text, voiceId, speed, pitch)`, `stopVoiceover()` and `addVoiceover(text, voiceId, speed, pitch)`. Adding runs as unmeasured `EditorWork.MakingVoiceover` ("Making the voiceover…"), then adds the clip at the playhead.
  - `EditorMessage.NoVoice` comes with a "Voice settings" action that opens `Intent("com.android.settings.TTS_SETTINGS")`.
  - The panel has:
    - a text field capped at 2000, with a counter;
    - voice chips grouped by language;
    - Speed and Pitch sliders, 0.5–2.0, 1.0 by default;
    - Preview / Stop, and Add.
  - The engine is released when the tool closes.
- Produces (AI Studio):
  - `data object VoiceoverRoute`; `navigateToVoiceover()`; `voiceoverScreen(onBack)`.
  - `VoiceoverViewModel` has the same controls, plus "Save to Music", which writes a cache WAV and calls `GallerySaver.save(…, SavedKind.AUDIO)`. On Android 8–9 it asks for the storage permission first, as export does. Its messages are "Saved to Music" and "Couldn't save".
  - With no voice, the screen shows `FfEmptyState` with "Voice settings".

- [ ] **Step 1: Write the failing tests:**
  - Editor `VoiceoverViewModelTest`:
    - `addPutsAVoiceoverAtThePlayhead` (one undo step, on an audio lane with room, named by its first words);
    - `previewSpeaksAndStops`;
    - `noVoiceOffersVoiceSettings`;
    - `textOverTheLimitCannotBeAdded`;
    - `theEngineIsReleasedWhenTheToolCloses`.
  - `VoiceoverPanelTest`: `controlsAreThere`, `addIsDisabledWithoutText`.
  - AI Studio `VoiceoverViewModelTest`: `saveToMusicWritesTheFile`, `aFailedSaveSaysSo`.
  - App: `voiceoverOpensItsScreen`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*Voiceover*' :feature:aistudio:testDebugUnitTest :app:testDebugUnitTest --tests '*AiFeatureOpening*'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** the Step 2 command. Expected: PASS.
- [ ] **Step 5: Commit:** `git add feature core/data app && git commit -m "feat: Voiceover in the editor and in AI Studio"`.

### Task 20: "AI on this phone" in Settings, and the privacy text

**Files:**
- Create: `feature/settings/src/main/kotlin/com/frameflow/studio/feature/settings/ai/AiOnPhoneScreen.kt`, `AiOnPhoneViewModel.kt`
- Modify: `feature/settings/src/main/kotlin/com/frameflow/studio/feature/settings/navigation/SettingsNavigation.kt` (`AiOnPhoneRoute`), `SettingsScreen.kt` (a row "AI on this phone" above Storage), `PrivacyScreen.kt`; `app/.../FrameflowNavHost.kt`; the settings strings
- Test: `feature/settings/src/test/kotlin/com/frameflow/studio/feature/settings/ai/AiOnPhoneViewModelTest.kt`, `AiOnPhoneScreenTest.kt`; the existing `PrivacyScreen`/settings tests

**Interfaces:**
- Consumes: `EngineInstaller`, `SpeechListener`, `VoiceMaker` and their fakes (Task 3).
- Produces:
  - `data object AiOnPhoneRoute`; `navigateToAiOnPhone()`; `aiOnPhoneScreen(onBack)`. Settings gets `onOpenAiOnPhone`.
  - `AiOnPhoneViewModel` has `state: StateFlow<AiOnPhoneUiState(subjects: EngineRow, faces: EngineRow, speech: List<LanguageRow>, voices: VoicesRow, loaded: Boolean)>` and the methods `download(engine: AiEngine)`, `downloadLanguage(tag: String)` and `refresh()`.
  - Rows show "Ready", "Downloads when first used", "Downloading n%" or "Not available: <reason>". The reasons are:
    - "Google Play services is missing or out of date";
    - "Needs Android 12 or later";
    - "No voice that works offline";
    - "Not offered on this phone".
  - The button reads "Download now". The Voices row shows the engine's name and "<n> offline voices" (plurals), with "Voice settings".
  - The note `ai_on_phone_note`: "These run on your phone. Your photos, videos and sound don't leave it."
  - Privacy, in all three languages, keeping the keys:
    - `privacy_tracking_body` now says: FRAMEFLOW doesn't track you or show ads. The app itself doesn't connect to the internet; Google Play services downloads the on-device AI models when they are first needed.
    - `privacy_media_body` now says: photos, videos and sound stay on the phone and are never uploaded; the AI tools in this version run on the phone.
    - `privacy_ai_body` now says: AI runs on this phone, with Google's ML Kit and the phone's text-to-speech. ML Kit may send Google anonymous usage and performance data under Google's terms, never your photos, videos or sound. Cloud features will ask before anything is sent, and only to the provider you allow.

- [ ] **Step 1: Write the failing tests:**
  - `AiOnPhoneViewModelTest`:
    - `rowsShowEachEngine`;
    - `downloadShowsProgressThenReady`;
    - `unavailableRowsSayWhy`;
    - `languagesDownloadOneByOne`.
  - `AiOnPhoneScreenTest`: `theNoteAndRowsAreShown`, `voiceSettingsIsOffered`.
  - Settings: `aiOnPhoneRowOpensThePage`.
  - Privacy: `privacyMentionsPlayServicesAndMlKit`.
- [ ] **Step 2: Run** `./gradlew --offline -q :feature:settings:testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** the Step 2 command, then `./gradlew --offline -q :app:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit:** `git add feature/settings app && git commit -m "feat(settings): AI on this phone, and the privacy text"`.

### Task 21: Translations, docs, 0.6.0, verification and release

**Files:**
- Modify: `app/build.gradle.kts` (`versionName = "0.6.0"`); `README.md` (Phase 6 Part A features and the AI statuses); `docs/superpowers/specs/2026-12-24-frameflow-phase6-design.md` (a "§19 As built, Part A" section with the rulings that changed what the person sees); any `values-ms` / `values-in` gaps found below
- Create: `docs/superpowers/plans/2026-12-24-frameflow-phase6a-decisions.md`, generated from the ledger like `$SP/decisions5b.py`

**Interfaces:**
- Consumes: everything above.

- [ ] **Step 1: Check parity.** Run `timeout 100 python3 -I $SP/parity.py /home/user/Aplikasi-Editor | grep -v "^  " | tail -3`. Expected: "modules checked, problems: 0".
- [ ] **Step 2: Set the version.** Set `versionName = "0.6.0"`, and update the README and the design's §19.
- [ ] **Step 3: Run the full suite.** Delete the old XML (`find . -path '*/build/test-results/*' -name '*.xml' -delete`). Then, in the background, run `./gradlew --offline -q :core:model:test :core:common:test :core:autoedit:test testDebugUnitTest :app:assemblePreview --continue > $SP/p6a-suite.log 2>&1` and parse the XML. Expected: 0 failures and 0 errors.
- [ ] **Step 4: Run lint.** Run `./gradlew --offline -q lintDebug --continue` and parse the reports. Expected, compared with the baseline:
  - app: 8 (GradleDependency 5, UnusedTranslation 1, ObsoleteSdkInt 1, UnusedResources 1);
  - designsystem: 2 (VectorPath);
  - core:ai and every other module: 0.

  A new GradleDependency warning about a newer ML Kit beta is accepted as a ruling only if the newer version needs a different API.
- [ ] **Step 5: Check the APK.** Run `aapt2 dump badging app/build/outputs/apk/preview/app-preview.apk | head -1` and `stat -c %s app/build/outputs/apk/preview/app-preview.apk`. Expected: `versionName='0.6.0'`, and at most 7,755,593 bytes.
- [ ] **Step 6: Compile the Hilt graph and the device tests.** Run `./gradlew --offline -q :app:compilePreviewJavaWithJavac :core:media:compileDebugAndroidTestKotlin :core:ai:compileDebugAndroidTestKotlin`. Expected: PASS.
- [ ] **Step 7: Commit and push.** Commit (`chore: 0.6.0 — AI on this phone`), then `git push -u origin claude/blissful-franklin-lljftr`, retrying up to 4 times with backoff.
- [ ] **Step 8: Watch CI.** Expected:
  - the build job is green, and `preview-latest` is "FRAMEFLOW Studio 0.6.0 · build N" with only `FRAMEFLOW-Studio-0.6.0-buildN.apk`;
  - media-tests is green, with any engine skips named by FfDiag lines.

  A failing device test is debugged with superpowers:systematic-debugging and fixed before the final review. If every ML Kit device test skips because the `google_apis` image cannot download the modules, one run on `google_apis_playstore` is tried, as a ruling (§16).

## Final checks

These run after Task 21's ledger line and before the review package:
- The full suite, lint, parity, `aapt2` and the APK size, as in Task 21. The suite also runs once more after any fix pass.
- Check navigation by hand through the Robolectric tests:
  - every AI Studio feature that is Available opens its tool (`AiFeatureOpeningTest` covers all nine on-device features);
  - every feature that is not Available cannot be tapped.
- Check real media processing:
  - the CI media-tests run includes `CutoutRenderDeviceTest` and `RetouchRenderDeviceTest`, which use no model;
  - it also includes the `core:ai` device tests, whose skips are named.
- Check that existing features still work: the Phase 1–5 suites pass unchanged, apart from the tests replaced in Task 1.
- Check memory and performance:
  - the device tests' FfDiag lines report the photo export time with a cut-out and a retouch at 4096 px;
  - every `Bitmap` that the ML Kit paths make is recycled in `finally`. Check this with `grep -n "recycle()" core/ai/src/main -r`; each decode site needs one.
