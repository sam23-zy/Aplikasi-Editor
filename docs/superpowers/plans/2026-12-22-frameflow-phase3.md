# FRAMEFLOW Studio Phase 3 — Photo Editing, Colour and Export Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make photo projects a real editor (crop, adjustments, HSL, curves, filters and LUTs,
presets, image layers, compare), give video clips the same colour tools, and add the Export Center
(video, photo, Compress) with honest options, real progress, cancel, background export, save to the
gallery and share — all verified on real media in the CI emulator.

**Architecture:** Colour is defined once in Kotlin (`ColorMath`). One GLSL shader mirrors it step
by step. The shader runs in two hosts: a small OpenGL ES renderer for photos (TextureView preview,
offscreen export), and a Media3 `GlEffect` for clips. Device tests keep the GPU within 3/255 of the
Kotlin reference. Content changes stay pure edit functions on `ProjectDocument`, applied through
`ProjectSession`. A new `feature:export` module holds the export screens, a singleton
`ExportManager` and a foreground service. The engines (`VideoExporter`, `PhotoExporter`,
`GallerySaver`) live in `core:media`.

**Tech Stack:** Kotlin 2.4.21, Compose (BOM 2026.12.00), Media3 1.11.1 (transformer, effect,
`GlProgram`/`GlUtil`), OpenGL ES 2/3 with GLSL ES 1.00, Hilt 2.61, Robolectric 4.18.1, AndroidX Test
on the API 34 emulator in GitHub Actions, `glslangValidator` locally.

**Spec:** `docs/superpowers/specs/2026-12-22-frameflow-phase3-design.md` (brief:
`docs/superpowers/specs/2026-12-21-frameflow-product-brief.md`).

## Global Constraints

- Package `com.frameflow.studio`; minSdk 26, targetSdk 36, compileSdk 37.2.
- Originals are never modified: projects keep links, exports are new files, and every content
  change goes through `ProjectSession.edit`.
- No control that does nothing. A tool is offered only where it applies. An option is offered only
  when the device can make it.
- Every new user-visible string exists in `values`, `values-ms` and `values-in`.
- Colour amounts are stored as −1..1 (sharpness 0..1), where 0 changes nothing. The UI shows them as
  −100..+100 (sharpness 0..100).
- Render order for a photo or clip: rotate → flip → crop → grade (sharpen … vignette, design §4).
  Then a clip is fitted into the canvas, and a photo gets its layers drawn on top.
- `ColorMath` is the reference. The GLSL mirrors it function by function, and device tests hold
  the GPU to within 3/255 of it.
- LUTs render at 33³ (`Lut3d.RENDER_SIZE`). Imported `.cube` files may be size 2..64 and up to
  16 MB; they are resampled to 33.
- Export never offers MOV. A frame rate only ever lowers the output rate. Compress never goes above
  the source's own resolution. Photo export never enlarges.
- Shaders live in `core/media/src/main/assets/shaders/` as GLSL ES 1.00 and must pass
  `glslangValidator <file>` before commit.
- UI uses the design system (`FrameflowTheme`, `Ff*`, `FfIcons`); no new colours.
- Local build: `export ANDROID_HOME=/opt/android-sdk` and `./gradlew --offline -q …`. A step that
  adds a dependency or a module runs once without `--offline`. Device tests run in CI
  (`media-tests`): push after Tasks 3, 4 and 10 and read their results before going on.
- Commits end with the session's Co-Authored-By and Claude-Session trailers.

## Review Focus

1. A huge photo (50 MP, or a 12000×12000 PNG). The preview decodes within the texture and memory
   limits, and export offers the largest size that fits, labelled as such (Task 4
   `previewSampleSize_staysWithinTheTextureLimit`, `exportSizes_capByTextureAndMemory`).
2. A hostile `.cube` file (1D, NaN, wrong count, size 65, 20 MB). It is refused with a reason and
   nothing is stored (Task 2 parser tests; Task 5 `importLut_refusedFileLeavesNothing`).
3. A project whose LUT is not on this device (deleted, or imported from another phone). It renders
   without the look, and the Filters panel says so (Task 5 `lut_missingImportedLutIsNull`; Task 8
   `missingLookIsNamedAndCanBeRemoved`).
4. The source vanishes or space runs out mid-export. The export fails with a reason and no partial
   file is left (Task 10 device `export_missingSourceFailsAndLeavesNoFile`; Task 12
   `failureDeletesTheTemporaryFile`).
5. Leaving the app during an export, then tapping Export again. The export keeps running, and Export
   opens the running job instead of starting a second one (Task 12
   `startWhileRunningIsRefused`; Task 13 `exportScreenShowsTheRunningJob`).

---

### Task 1: Colour and photo model

**Files:**
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/ColorGrade.kt`,
  `core/model/.../PhotoEdit.kt`, `core/model/.../PhotoEdits.kt`
- Modify: `core/model/.../Timeline.kt` (`Clip.grade`), `core/model/.../ProjectDocument.kt` (`photo`),
  `core/model/.../ClipEdits.kt` (`setClipGrade`),
  `core/data/src/main/kotlin/com/frameflow/studio/core/data/project/ProjectFileCodec.kt`
- Test: `core/model/src/test/.../ColorGradeTest.kt`, `core/model/src/test/.../PhotoEditsTest.kt`,
  `ClipEditsTest.kt`, `ProjectDocumentJsonTest.kt`, `core/data/src/test/.../project/ProjectFileCodecTest.kt`

**Interfaces:**
- Produces (all `@Serializable` data types, defaults = no change):
  - `data class Adjustments(exposure, brightness, contrast, highlights, shadows, whites, blacks, saturation, temperature, tint, sharpness, vignette: Float = 0f)`.
    `enum class Adjustment(val min: Float, val max: Float)` in UI order: EXPOSURE, BRIGHTNESS, CONTRAST, HIGHLIGHTS,
    SHADOWS, WHITES, BLACKS, SATURATION, TEMPERATURE, TINT (all −1..1), SHARPNESS (0..1), VIGNETTE (−1..1).
    `operator fun Adjustments.get(a: Adjustment): Float`; `fun Adjustments.with(a: Adjustment, value: Float): Adjustments`
    (clamped; a non-finite value returns `this`); `val Adjustments.isIdentity`; `val Adjustments.isValid`.
  - `enum class HslBand(val centerDegrees: Float)`: RED 0, ORANGE 30, YELLOW 60, GREEN 120, AQUA 180,
    BLUE 240, PURPLE 270, MAGENTA 300. `data class HslShift(hue, saturation, luminance: Float = 0f)`, each −1..1.
  - `data class CurvePoint(x: Float, y: Float)`; `enum class CurveChannel { MASTER, RED, GREEN, BLUE }`.
    `data class ToneCurves(master, red, green, blue: List<CurvePoint> = ToneCurves.Straight)` with
    `fun points(channel)`, `fun with(channel, points)`, `isIdentity` (every point has y == x), `isValid`
    (2..`MAX_POINTS` = 16 points, x strictly increasing, first x = 0, last x = 1, y in 0..1, finite),
    and `companion { val Straight = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f)) }`.
  - `data class FilterChoice(id: String, intensity: Float = 1f)`. `isValid` means the id matches
    `^(builtin|lut):[A-Za-z0-9_-]{1,64}$` and the intensity is in 0..1. Companion:
    `fun builtin(name)`, `fun lut(id)`, `const val BUILTIN_PREFIX = "builtin:"`, `const val LUT_PREFIX = "lut:"`.
  - `data class ColorGrade(adjustments = Adjustments(), hsl: Map<HslBand, HslShift> = emptyMap(), curves = ToneCurves(), filter: FilterChoice? = null)`.
    `isIdentity` (a filter at intensity 0 counts as none), `isValid`, `fun withHsl(band, shift)` (an
    identity shift removes the band).
  - `data class ImageLayer(id, assetId, centerX = 0.5f, centerY = 0.5f, width = DEFAULT_WIDTH, rotationDegrees = 0f, opacity = 1f)`.
    Positions and width are fractions of the output frame. `fun normalized()` wraps the rotation
    into (−180, 180] and clamps the rest. `isValid` requires finite values, centers in −0.5..1.5,
    width in `MIN_WIDTH`..`MAX_WIDTH` and opacity in 0..1. Companion: `DEFAULT_WIDTH = 0.4f`,
    `MIN_WIDTH = 0.02f`, `MAX_WIDTH = 4f`, `MAX_LAYERS = 20`.
  - `data class PhotoEdit(transform = ClipTransform(), grade = ColorGrade(), layers: List<ImageLayer> = emptyList())`,
    with layers listed bottom to top. Also `ProjectDocument.photo: PhotoEdit = PhotoEdit()`,
    `val ProjectDocument.basePhoto: MediaAsset?` (the first IMAGE asset) and
    `Clip.grade: ColorGrade = ColorGrade()`.
  - Edits return `ProjectDocument`, or `this` when they do not apply (a video project, an invalid
    value, an unknown id, an unchanged value), and set `updatedAtMillis` otherwise:
    `setPhotoTransform(transform, nowMillis)`, `setPhotoGrade(grade, nowMillis)`,
    `addImageLayers(assets: List<MediaAsset>, newId: () -> String, nowMillis)` (images only, total
    capped at `MAX_LAYERS`, each with default placement on top, assets appended),
    `updateImageLayer(layer, nowMillis)` (by id; stores `layer.normalized()`; the asset cannot
    change), `moveImageLayer(layerId, toIndex, nowMillis)` (clamped),
    `removeImageLayer(layerId, nowMillis)` (also removes its asset if no layer uses it and it is
    not `basePhoto`), and `setClipGrade(clipId, grade, nowMillis)` (visual clips).

- [ ] **Step 1: Write the failing tests**
  - `ColorGradeTest`: `defaultsAreIdentity`; `with_clampsToTheAdjustmentsRange` (exposure 3 → 1,
    sharpness −1 → 0, NaN → unchanged); `filterAtZeroIntensityIsIdentity`;
    `curvesOnTheDiagonalAreIdentity` ((0,0),(0.5,0.5),(1,1)); `invalidCurves` (unsorted x,
    first x 0.1, 17 points, y 1.2); `invalidFilterIds` ("x:y", "lut:", "lut:a/b", 65 chars);
    `withHsl_identityRemovesTheBand`.
  - `PhotoEditsTest`: `setPhotoGrade_onAVideoProjectChangesNothing` (`assertSame`);
    `addImageLayers_addsOneCentredLayerPerPhotoOnTop` (2 photos plus a video → 2 layers, ids from
    `newId`, assets appended); `addImageLayers_stopsAtTwentyLayers`;
    `updateImageLayer_wrapsRotationAndRefusesAnotherAsset` (370° → 10°; changing assetId → same doc);
    `moveImageLayer_reorders` ([a,b,c], a → 2 gives [b,c,a]);
    `removeImageLayer_removesItsAssetButNeverTheBasePhoto`; `editsSetUpdatedAt`.
  - `ClipEditsTest.setClipGrade_appliesToVisualClipsOnly` (an audio-only asset changes nothing).
  - `ProjectDocumentJsonTest.phase2DocumentsDecodeWithIdentityColour`: JSON without `grade`/`photo`
    decodes to `ColorGrade()`/`PhotoEdit()`; `gradedDocumentRoundTrips`.
  - `ProjectFileCodecTest.decode_rejectsDamagedProjectsTheEditorCannotOpen` gains: exposure 2;
    an HSL value NaN; unsorted curve; filter "evil:x"; a layer whose asset is missing; a layer on a
    video asset; duplicate layer ids; 21 layers; a layer with opacity 1.5. New
    `decode_acceptsGradedClipsAndEditedPhotos`.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew --offline -q :core:model:test :core:data:testDebugUnitTest`
Expected: compilation fails on the new names.

- [ ] **Step 3: Implement** the types and edits above. Validation goes into
  `ProjectFileCodec.canBeOpened`: every clip's `grade.isValid`; the photo's transform, grade and
  layers valid; layer ids distinct; each layer's asset exists and is an IMAGE; at most `MAX_LAYERS`.

- [ ] **Step 4: Run to verify they pass** — same command; Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `feat(model): colour grades, photo edits and image layers`.

### Task 2: Colour maths, curves, LUTs and looks

**Files:**
- Create in `core/media/src/main/kotlin/com/frameflow/studio/core/media/color/`: `ColorMath.kt`,
  `PreparedGrade.kt`, `CurveTable.kt`, `Lut3d.kt`, `CubeLutParser.kt`, `BuiltInLooks.kt`
- Test: `core/media/src/test/.../color/` `ColorMathTest.kt`, `CurveTableTest.kt`, `Lut3dTest.kt`,
  `CubeLutParserTest.kt`, `BuiltInLooksTest.kt` (plain JUnit, no Robolectric)

**Interfaces:**
- Consumes: Task 1 `ColorGrade`, `ToneCurves`, `FilterChoice`, `HslBand`.
- Produces:
  - `class Lut3d(val size: Int, val data: FloatArray)` holds 3 floats per entry, red index fastest,
    then green, then blue. It has `fun sample(r, g, b: Float, out: FloatArray)` (trilinear, inputs
    clamped) and `fun resampled(size: Int = RENDER_SIZE): Lut3d`. Companion: `RENDER_SIZE = 33`,
    `fun bake(size: Int = RENDER_SIZE, look: (FloatArray) -> Unit): Lut3d`, `fun identity(size)`.
  - `object CubeLutParser { const val MAX_BYTES = 16 * 1024 * 1024; fun parse(text: String): CubeLut }`
    returns `data class CubeLut(val title: String?, val lut: Lut3d)`, with the domain normalised to
    0..1 and resampled to 33. It throws `InvalidLutException(val reason: Reason)`, where
    `Reason { NOT_3D, BAD_SIZE, BAD_NUMBER, WRONG_COUNT, BAD_DOMAIN, TOO_LARGE, EMPTY }`.
  - `class CurveTable(val red: FloatArray, val green: FloatArray, val blue: FloatArray)` holds 256
    entries per channel; `red[i] = red(master(i/255))`. It has `fun apply(pixel: FloatArray)`.
    Companion: `fun of(curves: ToneCurves): CurveTable?` (null when identity) and
    `fun curve(points: List<CurvePoint>): FloatArray` (Fritsch–Carlson monotone cubic, clamped 0..1).
  - `object BuiltInLooks` has `val names: List<String>` (UI order) = vivid, warm, cool, film, fade,
    mono, noir, teal_orange, vintage, pastel, dusk, matte. It also has `fun lut(name: String): Lut3d?`
    (baked once, cached; unknown → null) and `fun apply(name: String, pixel: FloatArray)`.
  - `class PreparedGrade private constructor(...)`. Companion `fun of(grade: ColorGrade, lut: Lut3d?)`;
    the LUT is dropped when there is no filter or its intensity is 0. Fields: `grade`, `lut`,
    `curves: CurveTable?`, `whiteBalance: FloatArray(3)`, `hslOn: Boolean`, `hsl: FloatArray(24)`
    (band order, then hue/sat/lum), `isIdentity`. Companion `val Identity`.
  - `object ColorMath` has `fun luma(r, g, b)`, `fun whiteBalanceGains(temperature, tint): FloatArray`,
    `fun apply(pixel: FloatArray, x: Float, y: Float, grade: PreparedGrade)` (every step but
    sharpening, in place; x and y place the pixel in the output frame, 0..1 with y down) and
    `fun sharpen(pixel: FloatArray, neighbourhoodLuma: Float, amount: Float)`.

**The maths** (c is the pixel's RGB, gamma-encoded; L = luma(c) = 0.2126 r + 0.7152 g + 0.0722 b;
`mix`, `smoothstep` and `clamp` as in GLSL). The step order is fixed:
1. sharpen(s): `c += (luma(c) − n) · 2s`, where n is the mean luma of the 3×3 block around the
   pixel, the pixel included.
2. exposure(e): `c *= 2^(2e)`.
3. white balance(t, m): `g = (1 + 0.2t + 0.1m, 1 − 0.2m, 1 − 0.2t + 0.1m) / luma(g-unnormalised)`, then `c *= g`.
4. contrast(k): if k ≥ 0, `c = mix(c, smoothstep(0, 1, c), k)`; otherwise
   `c = mix(c, 0.5 + (c − 0.5)·0.5, −k)`.
5. highlights(h) and shadows(s): with `L = clamp(luma(c), 0, 1)`,
   `c += 0.35·(s·(1 − smoothstep(0, 0.6, L)) + h·smoothstep(0.4, 1, L))`.
6. whites(w) and blacks(b): with `black = −0.1b` and `white = 1 − 0.2w`,
   `c = (c − black)/(white − black)`.
7. brightness(β): `c = pow(max(c, 0), 2^(−β))`.
8. HSL, only when a band is set:
   - Clamp c to 0..1 and convert to (h°, s, l).
   - Take the two band centres around h (wrapping at 360°), with fraction f between them.
   - `(dh, ds, dl) = mix(shiftA, shiftB, f)`.
   - `h += 30·dh`; `s' = clamp(s·(1 + ds), 0, 1)`; `l' = clamp(l + 0.25·dl·s, 0, 1)`.
   - Convert back to RGB.
9. saturation(σ): `c = L + (c − L)·(1 + σ)`.
10. curves, when not identity: for each channel, `x = clamp(c, 0, 1)·255` and the result is a
    linear interpolation of the table at x.
11. filter(i): `c = mix(c, lut(clamp(c, 0, 1)), i)`.
12. vignette(v): with `r = length(((x, y) − 0.5)·2)/√2`, `c *= 1 + 0.8·v·smoothstep(0.35, 1, r)`.
13. `c = clamp(c, 0, 1)`.

**Looks** (in place, clamped at the end; `sat(k)` means `c = L + (c − L)·k`; `lift(a, b)` means
`c = a + c·b`):
- vivid: `sat(1.35)`, then contrast mix 0.15.
- warm: gains (1.06, 1, 0.92), then +0.02.
- cool: gains (0.94, 1, 1.08).
- film: `lift(0.04, 0.92)`; contrast mix 0.2; add (−0.02, 0.01, 0.03)·(1−L) + (0.03, 0.01, −0.02)·L.
- fade: `lift(0.08, 0.84)`; `sat(0.75)`.
- mono: (L, L, L).
- noir: L′ = mix(L, smoothstep(0, 1, L), 0.6); the result is (L′, L′, L′).
- teal_orange: r += 0.08(L − 0.5), b −= 0.08(L − 0.5); `sat(1.1)`.
- vintage: `lift(0.05, 0.9)`; gains (1.05, 1, 0.85); `sat(0.85)`.
- pastel: `lift(0.1, 0.85)`; `sat(0.7)`; gains (1.03, 0.99, 1.02).
- dusk: += (0.04, −0.02, 0.06)(1 − L) + (0.04, 0.01, −0.03)L; contrast mix 0.1.
- matte: `lift(0.06, 0.86)`; `sat(0.9)`.

- [ ] **Step 1: Write the failing tests**
  - `ColorMathTest`:
    - `identityChangesNothing`: 64 seeded random colours at 3 positions, within 1e-6.
    - `exposureHalfDoubles`: 0.25 → 0.5.
    - `temperatureWarmsAndKeepsGreyLuma`: grey 0.5 gives r > b, and luma stays 0.5 ± 1e-6.
    - `contrastSpreadsAroundMidGrey`: 0.25 goes down, 0.75 goes up, 0, 0.5 and 1 are kept.
    - `highlightsAndShadowsActOnTheirTones`: shadows +1 lifts 0.1 by more than 0.9;
      highlights −1 lowers 0.9 by more than 0.1.
    - `whitesAndBlacksMoveTheEnds`: whites +1 maps 0.8 → 1.0; blacks −1 maps 0.1 → 0.
    - `brightnessLiftsMidsKeepsEnds`.
    - `hsl_redHueShiftsPureRedTowardOrange`: red hue +1 turns (1, 0, 0) into hue 30°.
    - `hsl_blueSaturationMinusOneGreysBlue` and `hsl_neverTintsGreys`.
    - `saturationMinusOneIsLuma`.
    - `curves_masterPointLiftsMidGrey`: (0.5, 0.75) gives 0.75 ± 1/255.
    - `curves_redOnlyTouchesRed`.
    - `filter_halfIntensityIsHalfway`: mono at 0.5.
    - `vignette_darkensCornersOnly`: −1 gives the corner ×0.2 and the centre unchanged.
    - `extremeGradesStayInRange`: all ±1, with random colours, stay in 0..1 and are never NaN.
    - `sharpen_zeroIsNoChange_andBrightensAPeak`.
  - `CurveTableTest`:
    - `straightLineIsIdentity`: table[i] = i/255 ± 1e-6.
    - `passesThroughItsPoints`: ±1e-4.
    - `steepPointsDoNotOvershoot`: [(0,0),(0.1,0.9),(1,1)] gives a table that never decreases and
      stays in 0..1.
    - `channelsComposeWithMaster`.
  - `Lut3dTest`:
    - `identitySamplesItsInput`: ±1e-5 at 50 random points.
    - `bakeIsRedFastest`: the entry for (r=1, g=0, b=0) of a size-2 bake is at index 1.
    - `resampleKeepsIdentity`: 17 → 33.
    - `trilinearBetweenEntries`.
  - `CubeLutParserTest`:
    - `parsesTitleCommentsBlankLinesAndDomain`: a size-2 LUT whose output is input/2 over
      `DOMAIN_MAX 2 2 2` samples (1, 1, 1) → 0.5.
    - `refuses1D` → NOT_3D.
    - `refusesSizes1And65` → BAD_SIZE.
    - `refusesWrongCount`, `refusesBadNumbersAndNaN`, `refusesEmptyDomain`, `refusesEmpty`.
    - `refusesOversizeText` → TOO_LARGE, for a string over MAX_BYTES.
    - `resultIsResampledTo33`.
  - `BuiltInLooksTest`:
    - `twelveDistinctNamesInOrder`.
    - `everyLookStaysInRange`.
    - `monoAndNoirAreGrey`.
    - `warmWarmsCoolCools`.
    - `everyLookChangesAColourRamp`.
    - `lutMatchesTheFunction`: baked-LUT samples equal `apply` within 2e-3 at random points.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest`
Expected: compilation fails on the new names.

- [ ] **Step 3: Implement** the classes above, following the maths and looks exactly.

- [ ] **Step 4: Run to verify they pass** — same command; Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `feat(media): colour maths, curves, LUTs and built-in looks`.

### Task 3: GPU colour shader and graded video clips

**Files:**
- Create: `core/media/src/main/assets/shaders/frameflow_grade.vert`, `frameflow_grade.frag`
- Create in `core/media/.../gl/`: `GlThread.kt` (EGL context on its own thread), `GradeUniforms.kt`
  (pure), `GradeGlProgram.kt`, `ColorGradeEffect.kt`
- Create: `core/media/.../color/LutSource.kt`
- Modify: `core/media/.../preview/CompositionFactory.kt`, `core/media/.../di/MediaModule.kt`
- Test: `core/media/src/test/.../gl/GradeUniformsTest.kt`, `core/media/src/test/.../preview/CompositionFactoryTest.kt`
  (extend), `core/media/src/androidTest/.../device/ColorShaderDeviceTest.kt`, `CompositionDeviceTest.kt` (extend)

**Interfaces:**
- Consumes: Task 2 `PreparedGrade`, `Lut3d`, `BuiltInLooks`.
- Produces:
  - `data class PixelSize(val width: Int, val height: Int)` in `core/media/.../gl/PixelSize.kt`.
  - `fun interface LutSource { fun lut(choice: FilterChoice): Lut3d? }`, plus
    `class BuiltInLutSource @Inject constructor() : LutSource` (only `builtin:` ids). It is bound in
    `MediaModule` until Task 5 replaces the binding. It may block; callers use background threads.
  - `object GradeUniforms` has:
    - `fun lutAtlas(lut: Lut3d): ByteBuffer`: RGBA8, `size²` wide and `size` high, with texel
      (x = b·size + r, y = g).
    - `fun curveTexture(table: CurveTable): ByteBuffer`: 256×1 RGBA8, rounded from table·255.
    - `fun sourceStep(cropped: PixelSize, source: PixelSize, output: PixelSize): FloatArray`:
      the size of one output pixel, in source texture units.
  - `class GradeGlProgram(context: Context)`. It must be created on a thread with a current GL
    context. It compiles the assets above with `GlProgram(context, vertPath, fragPath)` and has
    `fun setGrade(grade: PreparedGrade)` (uploads the LUT and curve textures only when they change),
    `fun draw(sourceTexId: Int, sourceCorners: FloatArray, sourceStep: FloatArray)` and `fun release()`.
    `sourceCorners` holds the u,v of the output frame's top-left, top-right, bottom-left and
    bottom-right corners. Drawing covers the current viewport. `vFrame` runs 0..1 with y down for
    the vignette.
  - `class ColorGradeEffect(val grade: ColorGrade, val lut: Lut3d?) : GlEffect`. Its
    `toGlShaderProgram` returns a `BaseGlShaderProgram(useHdr, 1)` subclass whose `configure(w, h)`
    keeps the size and whose `drawFrame` draws through `GradeGlProgram` with identity corners and
    step (1/w, 1/h). `isNoOp` is `grade.isIdentity`.
  - `class GlThread(name: String) : AutoCloseable` holds one EGL context (ES 3 when available,
    else 2, from `GlUtil.createEglContext(EGL_NO_CONTEXT, display, version, EGL_CONFIG_ATTRIBUTES_RGBA_8888)`)
    on a `HandlerThread`. It has `val glesVersion: Int`, `val maxTextureSize: Int`,
    `suspend fun <T> run(block: () -> T): T`, `fun post(block: () -> Unit)`,
    `fun focusPlaceholder()` and `fun close()`.
  - `CompositionFactory @Inject constructor(lutSource: LutSource)`. Each visual clip with a
    non-identity grade gets `ColorGradeEffect(clip.grade, clip.grade.filter?.let(lutSource::lut))`
    after its transform effects and before the canvas fit. The composition uses
    `setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)`.

- [ ] **Step 1: Write the failing tests**
  - `GradeUniformsTest`:
    - `atlasPutsEachEntryAtItsTexel`: a size-3 LUT whose entry is (r, g, b)/2 is checked at a few
      texels.
    - `curveTextureRounds`.
    - `sourceStepScalesWithTheExport`: 4000×3000 cropped to 2000×1500 and output 1000×750 gives a
      step of (2/4000, 2/3000).
  - `CompositionFactoryTest`:
    - `gradedClipGetsTheGradeAfterItsTransformAndBeforeTheFit`: inspect the `EditedMediaItem`
      effects list order.
    - `identityGradeAddsNoEffect`.
    - `missingLutStillGrades`: the source returns null, and the effect's lut is null.
    - `compositionToneMapsHdr`.
  - `ColorShaderDeviceTest`:
    - Upload a 16×16 test pattern of colours (a fixed seed) and render it with `GradeGlProgram`
      offscreen at 16×16.
    - `eachStepMatchesColorMath`: one grade per adjustment at −0.7 and +0.7, plus an HSL grade, a
      curves grade, each built-in look at 0.8, and vignette ±1. Every pixel must be within 3/255 of
      `ColorMath.apply` at the pixel centre.
    - `sharpenMatchesColorMath`: compare a pattern with an edge using the same neighbourhood mean.
  - `CompositionDeviceTest.monoLookExportsGrey`: export the two-colour test video with
    `builtin:mono`; each sampled frame pixel has `max(r, g, b) − min(r, g, b) ≤ 12`.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest :core:media:assembleDebugAndroidTest`
Expected: compilation fails on the new names.

- [ ] **Step 3: Implement.**
  - The fragment shader writes one GLSL function per step of Task 2, with the same names.
  - It uses `highp` when `GL_FRAGMENT_PRECISION_HIGH` is defined, else `mediump`.
  - Uniforms:
    - `uSource`, `uSourceStep`
    - `uExposureGain`, `uWhiteBalance`, `uContrast`, `uHighlights`, `uShadows`, `uBlack`,
      `uWhite`, `uBrightnessExp`, `uSaturation`, `uSharpen`, `uVignette`
    - `uHslOn`, `uHsl[24]`
    - `uCurvesOn`, `uCurves`
    - `uLutOn`, `uLut`, `uLutSize`, `uLutIntensity`
  - The LUT and curve textures use `GL_LINEAR` and `CLAMP_TO_EDGE`.
  - Trilinear LUT sampling:
    - Find the blue slice index b0 and set `b1 = min(b0 + 1, N − 1)`.
    - Sample each slice at `((b·N + r·(N−1) + 0.5)/N², (g·(N−1) + 0.5)/N)`.
    - Mix the two samples by the fraction of b.
  - Run `glslangValidator` on both files.

- [ ] **Step 4: Run to verify they pass** — same command; Expected: BUILD SUCCESSFUL.
  `glslangValidator core/media/src/main/assets/shaders/*` → no errors.

- [ ] **Step 5: Commit** — `feat(media): GPU colour grade for photos and clips`. Push. CI
  `media-tests` must be green, with `ColorShaderDeviceTest` and `monoLookExportsGrey` passing,
  before Task 4 is marked complete.

### Task 4: Photo renderer and photo files

**Files:**
- Create: `core/media/src/main/assets/shaders/frameflow_layer.vert`, `frameflow_layer.frag`
- Create in `core/media/.../photo/`: `PhotoGeometry.kt` (pure), `PhotoSpec.kt`, `PhotoDecoder.kt`,
  `PhotoRenderer.kt`, `PhotoExporter.kt`
- Test: `core/media/src/test/.../photo/PhotoGeometryTest.kt`, `core/media/src/androidTest/.../device/PhotoRendererDeviceTest.kt`

**Interfaces:**
- Consumes: Task 3 `GlThread`, `GradeGlProgram`, `LutSource`, `GradeUniforms.sourceStep`.
- Produces:
  - `data class PhotoSpec(val base: PhotoImage, val transform: ClipTransform, val grade: ColorGrade, val layers: List<LayerImage>)`,
    with `data class PhotoImage(uri: String, rotationDegrees: Int, storedSize: PixelSize)` and
    `data class LayerImage(layer: ImageLayer, image: PhotoImage)`.
  - `fun PhotoSpec.Companion.of(document: ProjectDocument): PhotoSpec?` returns null without a base
    photo. Layers whose asset is missing are left out.
  - `object PhotoGeometry`:
    - `croppedSize(image: PhotoImage, transform): PixelSize`: the upright cropped size in source
      pixels.
    - `sourceCorners(rotationDegrees: Int, transform, region: RectF? = null): FloatArray`: the uv
      of the output frame's corners in a texture holding the image as stored, or only `region` of
      it. This composes EXIF rotation, then turns, flips and crop.
    - `cropRegion(image, transform): Rect`: the stored-pixel rectangle the crop needs.
    - `layerCorners(layer, frame: PixelSize, layerAspect: Float): FloatArray`: the layer quad's
      corners in NDC.
    - `layerContains(layer, frame, layerAspect, x: Float, y: Float): Boolean`.
    - `fit(frame: PixelSize, box: PixelSize): RectF`.
    - `previewSampleSize(stored: PixelSize, maxSide: Int): Int`.
    - `regionSampleSize(region: Rect, target: PixelSize): Int`.
    - `exportSizes(cropped: PixelSize, maxTexture: Int, maxPixels: Long): List<PhotoSizeOption>`.
  - `data class PhotoSizeOption(val size: PixelSize, val kind: Kind)` with
    `Kind { ORIGINAL, LARGEST, LONG_SIDE }`. The first option is ORIGINAL, or LARGEST when capped.
    Long sides 4096, 2048 and 1080 follow, each only when smaller than the first.
  - `class PhotoRenderer(context: Context, lutSource: LutSource)` must be used on its `GlThread`.
    - `fun draw(spec, output: PixelSize, view: RectF = full, before: Boolean = false)`: the base
      through `GradeGlProgram`, then layers (premultiplied alpha, opacity) in order. `view` is the
      visible part of the frame for zoom.
    - It caches textures by (uri, sample size) and mipmaps them on ES 3.
    - `fun release()`.
  - `class PhotoExporter @Inject constructor(@ApplicationContext context, lutSource: LutSource)`:
    - `suspend fun sizes(spec): List<PhotoSizeOption>`.
    - `suspend fun export(spec, size: PixelSize, format: PhotoFormat, quality: Int, output: File)`.
    - `suspend fun jpeg(spec, maxSide: Int = 512): ByteArray?`.
    - It throws `PhotoExportException(reason: Reason { MEDIA_MISSING, TOO_LARGE, ENCODE })`, and
      deletes `output` on failure.
  - `enum class PhotoFormat(val extension: String, val mimeType: String) { JPEG("jpg", "image/jpeg"), PNG("png", "image/png"), WEBP("webp", "image/webp") }`
    goes in core:model `ExportOptions.kt`, created here. WEBP uses `WEBP_LOSSY` on API 30+ and
    `WEBP` below.
- Decoding:
  - The base is decoded as stored (never rotated on the CPU). Preview decodes the whole image with
    its long side at most `min(4096, maxTextureSize)`.
  - Export decodes `cropRegion` with `BitmapRegionDecoder` at `regionSampleSize`.
  - `maxPixels = freeHeap / 16`, where freeHeap = `maxMemory − (totalMemory − freeMemory)`.

- [ ] **Step 1: Write the failing tests**
  - `PhotoGeometryTest`:
    - `croppedSizeSwapsForQuarterTurns`.
    - `sourceCorners_identityTurnFlipAndCrop`: exact uv for 0°, 90°, flip H, crop to the right
      half, and EXIF 90° plus a 90° turn equals a 180° turn.
    - `cropRegionMapsBackToStoredPixels`.
    - `layerCorners_centredHalfWidthSquareLayerInA2to1Frame`: NDC x ±0.5, y ±1.0.
    - `layerContains_followsRotation`.
    - `previewSampleSize_staysWithinTheTextureLimit`: 12000×12000 with max side 4096 gives 4.
    - `exportSizes_capByTextureAndMemory`: 8000×6000 with maxTexture 4096 gives LARGEST 4096×3072;
      with maxPixels 12M it gives 4000×3000; then 2048 and 1080 only.
    - `exportSizes_smallPhotoOffersOnlyOriginal`: 900×600.
  - `PhotoRendererDeviceTest`. The test photo is a 64×48 PNG with quadrants red (top-left), green
    (top-right), blue (bottom-left) and white (bottom-right), written to the cache.
    - `identityExportKeepsTheQuadrants` (PNG, 64×48).
    - `quarterTurnMovesThemClockwise`.
    - `flipMirrors`.
    - `cropKeepsTheRightHalf`.
    - `exifRotationIsHonoured`: spec rotation 90 on the same file.
    - `smallerSizeScales`: 32×24.
    - `monoGradeIsGrey`.
    - `halfOpaqueYellowLayerBlends`: an 8×8 yellow PNG layer, centred at width 0.5 and opacity 0.5
      over the white quadrant region, gives (255, 255, 128) ± 4.
    - `jpegAndWebpDecodeAtTheirSize`.
    - `missingBaseFailsAndLeavesNoFile`.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest :core:media:assembleDebugAndroidTest`
Expected: compilation fails.

- [ ] **Step 3: Implement** the classes above. Read pixels with `glReadPixels` from an FBO the
  output's size, flipping rows into an ARGB_8888 bitmap, then compress. Run `glslangValidator`.

- [ ] **Step 4: Run to verify they pass** — same command; Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `feat(media): photo renderer and photo export`. Push. CI `media-tests`
  must be green with `PhotoRendererDeviceTest` before the task is marked complete.

### Task 5: Looks library (imported LUTs and presets)

**Files:**
- Create: `core/model/.../ColorPreset.kt`, `core/data/src/main/kotlin/com/frameflow/studio/core/data/looks/LookLibrary.kt`,
  `core/data/.../looks/DefaultLookLibrary.kt`, `core/data/.../di/` binding
- Modify: `core/media/.../di/MediaModule.kt` (drop the `BuiltInLutSource` binding),
  `core/testing/.../FakeLookLibrary.kt` (new fake)
- Test: `core/data/src/test/.../looks/DefaultLookLibraryTest.kt` (Robolectric)

**Interfaces:**
- Consumes: Task 2 `CubeLutParser`, `BuiltInLooks`, `Lut3d`; Task 3 `LutSource`.
- Produces:
  - `@Serializable data class ColorPreset(id: String, name: String, grade: ColorGrade, savedAtMillis: Long)`.
  - `data class SavedLut(id: String, name: String, addedAtMillis: Long)`.
  - `interface LookLibrary : LutSource` has `val luts: StateFlow<List<SavedLut>>` and
    `val presets: StateFlow<List<ColorPreset>>`, both newest first. It has:
    - `suspend fun importLut(uri: String, fallbackName: String): LutImport`, where
      `sealed interface LutImport { Imported(lut: SavedLut); Refused(reason: InvalidLutException.Reason); Full; Unreadable }`.
    - `suspend fun renameLut(id, name)` and `suspend fun deleteLut(id)`.
    - `suspend fun savePreset(name, grade): ColorPreset?` (null when full),
      `suspend fun renamePreset(id, name)` and `suspend fun deletePreset(id)`.
    - Limits: `MAX_LUTS = 50`, `MAX_PRESETS = 100`, `MAX_NAME = 40` characters.
  - Storage is `filesDir/looks/library.json` (`LookIndex(luts, presets)`) plus
    `filesDir/looks/luts/<id>.cube`. Each write goes to a temporary file and is then renamed.
  - The name is the cube TITLE, else `fallbackName` without its extension.
  - `lut(choice)`:
    - `builtin:` ids go to `BuiltInLooks.lut`.
    - `lut:` ids are parsed from the stored file and kept in an LRU of 6.
    - A missing or unparsable file gives null.

- [ ] **Step 1: Write the failing tests** (`DefaultLookLibraryTest`):
  - `importLut_storesACopyAndListsIt`: from a file `Uri`, the copy exists and
    `lut(FilterChoice.lut(id))` has size 33.
  - `importLut_refusedFileLeavesNothing`: a 1D cube gives `Refused(NOT_3D)`, and both the directory
    and the list stay empty.
  - `importLut_stopsAtFifty`.
  - `importLut_namesFromTitleThenFile`.
  - `deleteLut_removesTheFile_andLutBecomesNull`.
  - `lut_missingImportedLutIsNull`.
  - `presets_saveRenameDeleteAndCap`.
  - `libraryOutlivesTheInstance`: a new instance reads the same lists.
  - `damagedIndexStartsEmpty`: garbage `library.json` gives empty lists and no crash.
  - `builtinLooksResolve`.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew --offline -q :core:data:testDebugUnitTest`
Expected: compilation fails.

- [ ] **Step 3: Implement**. Bind `LookLibrary` and `LutSource` to `DefaultLookLibrary` (`@Singleton`).
  Reading and parsing happen on the IO dispatcher.

- [ ] **Step 4: Run to verify they pass** — same command plus `:core:media:testDebugUnitTest`;
  Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `feat(data): looks library for imported LUTs and presets`.

### Task 6: Photo editor — canvas, tools, crop, compare, cover

**Files:**
- Create: `core/media/.../photo/PhotoPreviewRenderer.kt`; in `feature/editor/.../photo/`:
  `PhotoCanvas.kt`, `PhotoEditor.kt` (replaces `PhotoWorkspace.kt`, whose details move to
  `PhotoInfo.kt`), `PhotoCoverRenderer.kt`
- Modify: `EditorTool.kt` (+ADJUST, FILTERS, LAYERS, INFO), `EditorViewModel.kt`, `EditorScreen.kt`,
  strings
- Test: `feature/editor/src/test/.../EditorViewModelTest.kt`, `.../photo/PhotoEditorTest.kt`

**Interfaces:**
- Consumes: Task 4 `PhotoSpec`, `PhotoRenderer`, `PhotoExporter.jpeg`; Task 1 photo edits.
- Produces:
  - `class PhotoPreviewRenderer(context, lutSource)` has:
    - `attach(surface: SurfaceTexture, width, height)`, `resize(width, height)` and `detach()`.
    - `render(spec: PhotoSpec?, view: RectF, before: Boolean)`: requests are coalesced, and the
      latest one wins.
    - `release()`. It owns a `GlThread`.
  - `@Composable fun PhotoCanvas(spec: PhotoSpec?, before: Boolean, zoom: PhotoZoom, onZoom: (PhotoZoom) -> Unit, overlay: @Composable BoxScope.(frame: Rect) -> Unit, modifier)`.
    - It shows an `AndroidView` TextureView, with pinch, double-tap and pan zoom up to 5×.
    - `data class PhotoZoom(scale: Float = 1f, centerX: Float = 0.5f, centerY: Float = 0.5f)`.
    - Without a surface (as in Robolectric) it shows nothing and never crashes.
  - `EditorViewModel`:
    - `setPhotoTransform(transform)`, `setPhotoGrade(grade)`, `updateLayer(layer)`,
      `moveLayer(layerId, toIndex)`, `removeLayer(layerId)` and `selectLayer(layerId: String?)`.
      Each content change is one undo step.
    - `EditorUiState.photoEditor: PhotoEditorUi?` holds `spec`, `edit`, `selectedLayerId` and `layers`.
    - Undo's `Content` includes `photo`, and `withContentOf` restores it.
  - `fun interface PhotoCoverRenderer { suspend fun jpeg(spec: PhotoSpec): ByteArray? }`, bound to
    `PhotoExporter.jpeg`. `onStop()` renders the cover once when the photo's content changed since
    it was opened, and calls `repository.setThumbnail`.
- Screen:
  - The photo project shows the canvas, with the tool row Crop · Adjust · Filters · Layers · Info
    below. Adjust and Filters arrive in Tasks 7 and 8, Layers in Task 9. Until then their buttons
    are left out, never shown dead.
  - The top bar shows Undo/Redo and a Compare button (`FfIcons.Compare`). Pressing and holding it
    renders `before = true` and shows the label "Original". TalkBack toggles it instead.
  - Crop opens Phase 2's `CropEditor` with the photo as the still (decoded with `MediaBitmaps.photo`
    at the screen's long side). Done calls `setPhotoTransform`.

- [ ] **Step 1: Write the failing tests**
  - `EditorViewModelTest`:
    - `photoTransformIsOneUndoStep`.
    - `photoGradeIsOneUndoStep_andRedoes`.
    - `undoRestoresThePhotoEdit`.
    - `coverIsRenderedOnStopOnlyAfterAnEdit`: the fake renderer is called once after an edit, and
      zero times when nothing changed.
    - `photoSpecFollowsTheDocument`.
  - `PhotoEditorTest`:
    - `photoToolsAreCropAndInfo`: in this task's state.
    - `cropDoneAppliesTheTransform`.
    - `compareHoldShowsOriginalLabel`.
    - `undoRedoShownForPhotoProjects`.
    - `infoShowsTheDetails`.
    - `offlinePhotoOffersRelink`: kept from Phase 1.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest`
Expected: compilation fails.

- [ ] **Step 3: Implement** as above. `ZoomablePhoto` and its Coil request are removed.

- [ ] **Step 4: Run to verify they pass** — same command; Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `feat(editor): GPU photo editor with crop, compare and cover`.

### Task 7: Adjust, HSL and Curves panels (photos and clips)

**Files:**
- Create in `feature/editor/.../color/`: `AdjustPanel.kt`, `HslPanel.kt`, `CurvesEditor.kt`,
  `CurveGeometry.kt` (pure)
- Modify: `EditorViewModel.kt` (`setClipGrade`; the composition is built off the main thread),
  `EditorScreen.kt`/`ToolPanels.kt` (Adjust for the selected visual clip and in the photo tools),
  `photo/PhotoEditor.kt`, strings
- Test: `.../color/CurveGeometryTest.kt`, `.../color/AdjustPanelTest.kt`, `EditorViewModelTest.kt`

**Interfaces:**
- Consumes: Task 1 grade types; Task 6 photo editor.
- Produces:
  - `@Composable fun AdjustPanel(grade: ColorGrade, onPreview: (ColorGrade) -> Unit, onCommit: (ColorGrade) -> Unit, onClose: () -> Unit)`.
    - The panel has a row of the 12 adjustments plus HSL and Curves. The chosen adjustment gets an
      `FfSlider` from −100 to +100 (sharpness 0 to 100) with its value shown.
    - Dragging calls `onPreview`; releasing calls `onCommit` once.
    - There are Reset (this adjustment) and Reset all buttons.
    - HSL shows the eight band swatches with Hue, Saturation and Luminance sliders.
    - Curves shows channel chips (RGB, Red, Green, Blue) above `CurvesEditor`.
  - `object CurveGeometry`:
    - `add(points, x, y)`: refused within 0.02 of an existing x, and at 16 points.
    - `move(points, index, x, y)`: x stays strictly between its neighbours, the end points move only
      vertically, and y is clamped.
    - `shouldRemove(dragY)`: beyond 0.15 outside 0..1 removes an inner point.
    - `remove(points, index)`.
  - `EditorViewModel.setClipGrade(clipId, grade)` is one undo step. Video clips commit on release,
    while the panel shows the value. A photo previews live: `onPreview` feeds a draft grade to
    `PhotoCanvas`, and `onCommit` calls `setPhotoGrade`.
  - `load()` builds the composition on `Dispatchers.Default`, because the LUT source may read files,
    and hands it to the player on the main thread. A newer load supersedes an older one.

- [ ] **Step 1: Write the failing tests**
  - `CurveGeometryTest`: `addKeepsOrder`, `addRefusesNearAnotherPoint`, `addStopsAtSixteen`,
    `moveStaysBetweenNeighbours`, `endsMoveOnlyVertically`, `dragFarOutsideRemovesInnerPointsOnly`.
  - `AdjustPanelTest`:
    - `choosingExposureShowsItsSliderAtZero`.
    - `draggingPreviewsThenCommitsOnce`.
    - `resetAndResetAll`.
    - `hslBlueSaturationLandsOnTheBlueBand`.
    - `curvesChannelChipsSwitchTheCurve`.
    - `sharpnessRunsFromZero`.
  - `EditorViewModelTest`:
    - `setClipGrade_isOneUndoStepAndRebuildsThePreview`: the fake player receives a new
      composition.
    - `adjustIsOfferedForVisualClipsOnly`.

- [ ] **Step 2: Run to verify they fail** — `./gradlew --offline -q :feature:editor:testDebugUnitTest`;
  Expected: compilation fails.

- [ ] **Step 3: Implement**. The Adjust button appears in the photo tool row and for a selected
  visual clip.

- [ ] **Step 4: Run to verify they pass** — same command; Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `feat(editor): adjust, HSL and curves for photos and clips`.

### Task 8: Filters panel, LUT import and presets

**Files:**
- Create in `feature/editor/.../color/`: `FiltersPanel.kt`, `LookThumbnails.kt`, `NameDialog.kt` (rename/save)
- Modify: `EditorViewModel.kt` (looks library actions, thumbnails source), `EditorScreen.kt`,
  `photo/PhotoEditor.kt`, strings
- Test: `.../color/LookThumbnailsTest.kt` (Robolectric), `.../color/FiltersPanelTest.kt`, `EditorViewModelTest.kt`

**Interfaces:**
- Consumes: Task 5 `LookLibrary`; Task 2 `ColorMath`, `PreparedGrade`, `BuiltInLooks`.
- Produces:
  - `object LookThumbnails { fun render(source: Bitmap, grade: ColorGrade, lut: Lut3d?): Bitmap }`
    works on a copy of at most 96 px through `ColorMath.apply` (no sharpening).
  - The editor's thumbnail source is the cropped photo (`MediaBitmaps.photo` at 96 px plus the crop)
    or, for a clip, the frame at the playhead (`VideoFrameFetcher`). It is computed on
    `Dispatchers.Default`.
  - `@Composable fun FiltersPanel(state: FiltersUi, onCommit: (ColorGrade) -> Unit, onImport: () -> Unit, onSavePreset: (String) -> Unit, onRenameLut/onDeleteLut/onRenamePreset/onDeletePreset, onClose)`,
    where `FiltersUi(grade, thumbnails: Map<String, ImageBitmap>, luts: List<SavedLut>, presets: List<ColorPreset>, missingLook: Boolean)`.
    - Order: None, saved presets, imported LUTs, then the 12 built-in looks.
    - Tapping a look applies it at 100% and shows an Intensity slider (0–100) that commits on
      release.
    - Tapping a preset applies its whole grade.
    - A long press on an imported LUT or a preset offers Rename and Delete.
    - "Save preset" asks for a name.
    - "Import LUT" opens the system picker (`OpenDocument`, `*/*`; the name must end in `.cube`).
  - `EditorViewModel`:
    - `importLut(uri, displayName)`: on `Imported`, it applies the look at 100%. On `Refused`, it
      shows a message naming the reason. `Full` and `Unreadable` show their messages.
    - Also `savePreset(name)`, `renameLut`, `deleteLut`, `renamePreset` and `deletePreset`.
    - `missingLook` is true when the grade's filter id has no LUT; Remove clears the filter.

- [ ] **Step 1: Write the failing tests**
  - `LookThumbnailsTest`: `monoThumbnailIsGrey`, `currentAdjustmentsAreIncluded`,
    `neverLargerThan96`.
  - `FiltersPanelTest`:
    - `noneComesFirstThenPresetsLutsAndLooks`.
    - `tappingALookAppliesItAtFull_andShowsIntensity`.
    - `intensityCommitsOnRelease`.
    - `presetAppliesItsWholeGrade`.
    - `longPressOffersRenameAndDelete`.
    - `missingLookIsNamedAndCanBeRemoved`.
  - `EditorViewModelTest`:
    - `importedLutIsApplied`.
    - `refusedLutSaysWhy`.
    - `savePresetUsesTheCurrentGrade`.
    - `filtersForAClipCommitToThatClip`.

- [ ] **Step 2: Run to verify they fail** — `./gradlew --offline -q :feature:editor:testDebugUnitTest`.

- [ ] **Step 3: Implement**. The Filters button appears in the photo tool row and for a selected
  visual clip.

- [ ] **Step 4: Run to verify they pass** — same command; Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `feat(editor): filters, LUT import and colour presets`.

### Task 9: Image layers

**Files:**
- Modify: `feature/gallery/.../GalleryMode.kt` (+`ADD_LAYERS(setOf(IMAGE), 10)`), `GalleryViewModel.kt`,
  `GalleryScreen.kt` (title "Add images as layers", action "Add"),
  `core/data/.../importing/ImportMediaUseCase.kt` (+`addLayers`), `feature/editor` navigation and
  `photo/PhotoEditor.kt`, strings
- Create: `feature/editor/.../photo/LayersPanel.kt`, `.../photo/LayerGestures.kt` (pure),
  `.../photo/LayerOverlay.kt`
- Test: `ImportMediaUseCaseTest.kt`, `GalleryViewModelTest.kt`, `.../photo/LayerGesturesTest.kt`,
  `.../photo/LayersPanelTest.kt`, `EditorViewModelTest.kt`

**Interfaces:**
- Consumes: Task 1 layer edits; Task 4 `PhotoGeometry.layerCorners/layerContains`; Task 6 canvas overlay.
- Produces:
  - `ImportMediaUseCase.addLayers(session, items, onProgress): ImportResult` probes the items and
    then edits once with `addImageLayers`.
  - `object LayerGestures`:
    - `fun transform(layer, frame: PixelSize, panPx: Offset, zoom: Float, rotationDegrees: Float): ImageLayer`
      returns the result `normalized()`.
    - `fun hit(layers, frame, aspects: Map<String, Float>, x: Float, y: Float): String?` returns the
      topmost layer under the point.
  - In Layers mode, the canvas gestures move the selected layer (drag, pinch, twist). The change
    commits once when all fingers lift. A tap selects a layer, or clears the selection. Otherwise
    the gestures zoom the view.
  - `LayersPanel` lists the layers top first, each with its thumbnail and opacity slider (committed
    on release). It has Bring forward, Send backward and Delete, plus "Add image" (opens the gallery
    in ADD_LAYERS mode).

- [ ] **Step 1: Write the failing tests**
  - `ImportMediaUseCaseTest.addLayers_addsOneLayerPerReadablePhoto`: one item unreadable gives
    skipped 1.
  - `GalleryViewModelTest.addLayersPicksPhotosOnly_andFinishes`.
  - `LayerGesturesTest`:
    - `panMovesByFrameFraction`: 10 px in a 100 px frame gives +0.1.
    - `zoomScalesWidthAndClamps`.
    - `twistRotatesAndWraps`.
    - `hitPicksTheTopmost`.
    - `tapOnNothingIsNull`.
  - `LayersPanelTest`: `listsTopFirst`, `opacityCommitsOnRelease`,
    `forwardBackwardDeleteCallTheirActions`, `addImageOpensTheGallery`.
  - `EditorViewModelTest`: `layerMoveIsOneUndoStep`, `deletingALayerRemovesItsPhoto`.

- [ ] **Step 2: Run to verify they fail** — `./gradlew --offline -q :core:data:testDebugUnitTest :feature:gallery:testDebugUnitTest :feature:editor:testDebugUnitTest`.

- [ ] **Step 3: Implement** as above. The selected layer shows a frame drawn with
  `PhotoGeometry.layerCorners`.

- [ ] **Step 4: Run to verify they pass** — same command; Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `feat(editor): image layers on photos`.

### Task 10: Export engine

**Files:**
- Modify: `core/model/.../ExportOptions.kt` (+`VideoCodec`, `ExportQuality`),
  `core/media/.../preview/CompositionFactory.kt` (`RenderTarget`),
  `core/media/.../capabilities/VideoEncoderCapabilities.kt` (becomes `EncoderCatalog`; Settings keeps working)
- Create in `core/media/.../export/`: `ExportRules.kt` (pure), `VideoExporter.kt`, `GallerySaver.kt`,
  `ExportFailure.kt`
- Test: `core/model/src/test/.../ExportOptionsTest.kt`, `core/media/src/test/.../export/ExportRulesTest.kt`,
  `.../capabilities/EncoderCatalogTest.kt`, `core/media/src/androidTest/.../device/ExportDeviceTest.kt`

**Interfaces:**
- Consumes: Task 3 `CompositionFactory`; Task 4 `PhotoFormat`.
- Produces:
  - `enum class VideoCodec(val mimeType: String) { H264("video/avc"), H265("video/hevc") }` and
    `enum class ExportQuality(val factor: Float) { SMALLER(0.6f), RECOMMENDED(1f), HIGHER(1.5f) }`.
  - `interface EncoderCatalog`:
    - `fun has(codec): Boolean`.
    - `fun supports(codec, width, height, frameRate): Boolean`: either orientation, as before.
    - `fun bitrateRange(codec): IntRange?`.
    - `AndroidEncoderCatalog` reads `MediaCodecList` once. `VideoEncoderCapabilities` stays as an
      H.264 view over it, so Settings is unchanged.
  - `data class VideoExportSettings(resolution: ResolutionPreset, frameRate: Int, codec: VideoCodec, quality: ExportQuality, audioKbps: Int)`.
  - `object ExportRules`:
    - `FRAME_RATES = listOf(24, 25, 30, 50, 60)` and `AUDIO_KBPS = listOf(128, 192, 256, 320)`.
    - `videoBitrate(resolution, frameRate, codec, quality, catalog): Int`. The base Mbit/s are
      480p 2.5, 720p 5, 1080p 10, 1440p 16 and 2160p 35. Multiply by 1.5 when the rate is above 30,
      by 0.6 for H.265, and by the quality factor; then clamp to `bitrateRange`.
    - `resolutions(aspect, frameRate, codec, catalog, maxShortSide: Int? = null)` and
      `frameRates(aspect, resolution, codec, catalog)`.
    - `estimateBytes(durationUs, videoBps, audioBps)` = `(videoBps + audioBps)·durationUs/8e6`.
    - `fileName(name, nowMillis, zone, extension)` gives "<sanitised name> 2026-12-22 14.05.09.<ext>".
    - `hasSound(document)`.
  - `sealed interface RenderTarget { data object Preview; data class Export(width, height, frameRate) }`
    is added as `CompositionFactory.build(document, offline, target = RenderTarget.Preview)`.
    - An Export target fits clips into width×height.
    - Photo clips are given its frame rate.
    - Video clips get `FrameDropEffect.createDefaultFrameDropEffect(frameRate)` as their first
      effect, so the rate is only ever lowered.
  - `class VideoExporter @Inject constructor(@ApplicationContext context, factory: CompositionFactory)`
    has `fun export(document, offline, settings, output: File): Flow<Int>` (progress 0..100).
    - It runs Transformer on the main looper with `setVideoMimeType`, AAC audio, and a
      `DefaultEncoderFactory` given the requested video and audio bitrates.
    - It polls `getProgress` every 250 ms.
    - Cancelling the collector cancels the Transformer and deletes `output`.
    - Errors are thrown as `ExportFailure(reason: Reason { NO_SPACE, MEDIA_MISSING, ENCODER, UNKNOWN })`
      after deleting `output`.
  - `class GallerySaver @Inject constructor(@ApplicationContext context)` has
    `suspend fun save(file: File, displayName: String, mimeType: String, kind: SavedKind): Uri`
    and `fun folderName(kind): String`, where `SavedKind { VIDEO, PHOTO }`.
    - API 29+ inserts into MediaStore under `Movies/FRAMEFLOW` or `Pictures/FRAMEFLOW` with
      `IS_PENDING` set, copies, then clears it.
    - API 26–28 copies into the public directory under a unique name and scans it.
    - On failure the item is deleted.
  - `object ExportSpace { fun hasRoomFor(dir: File, bytes: Long): Boolean }` (2× plus 50 MB) and
    `fun exportDir(context): File` (`noBackupFilesDir/export`, emptied when an export starts).

- [ ] **Step 1: Write the failing tests**
  - `ExportRulesTest`:
    - `bitrateTable`: 1080p30 H.264 RECOMMENDED gives 10_000_000; 2160p60 H.265 HIGHER gives
      47_250_000; 480p24 SMALLER gives 1_500_000.
    - `bitrateClampsToTheEncoderRange`.
    - `resolutionsOnlyWhatTheEncoderMakes`: with a fake catalog up to 1080p, the list ends at P1080.
    - `frameRatesFollowTheResolution`.
    - `maxShortSideCapsCompress`.
    - `estimate`: 10 s at 10 Mbit/s plus 192 kbit/s gives 12_740_000 bytes.
    - `fileNameIsSafe`: "a/b:c" becomes "a_b_c 2026-12-22 14.05.09.mp4" in UTC.
  - `EncoderCatalogTest`: `hevcAbsentMeansNoH265`; `eitherOrientationCounts`.
  - `ExportDeviceTest`. Each test uses `assumeTrue` where the codec is missing.
    - `h264At480pHasTheRightSizeAndCodec`.
    - `h265WhenAvailable`.
    - `bitrateIsNearTheRequest`: within 0.3×–2.5× over the file.
    - `frameRateIsCappedNeverRaised`: 30 fps to 24 gives frames/second ≤ 25; to 60 gives ≤ 31.
    - `gradedClipExports`: mono gives greys.
    - `cancelLeavesNoFile`.
    - `export_missingSourceFailsAndLeavesNoFile`.
    - `galleryReceivesVideoAndPhoto`: after the test the MediaStore rows are found under
      FRAMEFLOW with the right mime types, then deleted.

- [ ] **Step 2: Run to verify they fail** — `./gradlew --offline -q :core:model:test :core:media:testDebugUnitTest :core:media:assembleDebugAndroidTest`.

- [ ] **Step 3: Implement** as above.

- [ ] **Step 4: Run to verify they pass** — same command plus `:feature:settings:testDebugUnitTest`;
  Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `feat(media): video export, encoder catalog and gallery saving`. Push. CI
  `media-tests` must be green with `ExportDeviceTest`.

### Task 11: Export defaults in Settings

**Files:**
- Modify: `core/model/.../AppSettings.kt`, `core/datastore/.../SettingsDataSource.kt`,
  `core/data/.../settings/SettingsRepository.kt`, `core/testing/.../FakeSettingsRepository.kt`,
  `feature/settings/.../SettingsScreen.kt`, `SettingsViewModel.kt`, strings
- Test: `SettingsDataSourceTest.kt`, `SettingsViewModelTest.kt`, `SettingsContentTest.kt`

**Interfaces:**
- Produces:
  - `AppSettings` gains `exportCodec: VideoCodec = H264`, `exportQuality: ExportQuality = RECOMMENDED`,
    `photoFormat: PhotoFormat = JPEG` and `photoQuality: Int = 92`, with
    `PHOTO_QUALITIES = listOf(70, 80, 92, 100)`.
  - It has the setters `setExportCodec`, `setExportQuality`, `setPhotoFormat` and `setPhotoQuality`.
    Unknown stored values fall back to the defaults. H.265 is offered only when
    `EncoderCatalog.has(H265)`.
  - The Settings section "Export" holds Video format, Video quality, Photo format and Photo quality,
    using the existing choice dialog.

- [ ] **Step 1: Write the failing tests**
  - `SettingsDataSourceTest`: `exportDefaults`, `exportChoicesPersist`, `badStoredValuesFallBack`.
  - `SettingsViewModelTest`: `h265OfferedOnlyWhenTheDeviceHasIt`.
  - `SettingsContentTest`: `exportSectionShowsTheFourChoices`, `choosingPhotoFormatSavesIt`.

- [ ] **Step 2–4: Fail, implement, pass** — `./gradlew --offline -q :core:datastore:testDebugUnitTest :core:data:testDebugUnitTest :feature:settings:testDebugUnitTest`.

- [ ] **Step 5: Commit** — `feat(settings): export defaults`.

### Task 12: Export manager and background service

**Files:**
- Create: `feature/export/build.gradle.kts` (`frameflow.android.feature`), `feature/export/src/main/AndroidManifest.xml`,
  `feature/export/.../ExportJob.kt`, `ExportManager.kt`, `ExportService.kt`, `ExportNotifications.kt`
- Modify: `settings.gradle.kts`, `app/build.gradle.kts`, `core/data/.../project/ProjectRepository.kt`
  (+`suspend fun document(id: String): ProjectDocument`, the open session's document or else the
  stored one), `DefaultProjectRepository.kt`, `core/testing/.../FakeProjectRepository.kt`
- Test: `feature/export/src/test/.../ExportManagerTest.kt`, `ExportServiceTest.kt` (Robolectric),
  `DefaultProjectRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 10 `VideoExporter`, `GallerySaver`, `ExportRules`, `ExportSpace`; Task 4 `PhotoExporter`, `PhotoSpec`.
- Produces:
  - `sealed interface ExportJob { val title: String }` with three kinds:
    - `Video(projectId, title, settings: VideoExportSettings)`.
    - `Photo(projectId, title, size: PixelSize, format: PhotoFormat, quality: Int)`.
    - `Compress(uri: String, title, settings: VideoExportSettings)`.
  - `sealed interface ExportState` with four states:
    - `Idle`.
    - `Running(job, percent: Int)`.
    - `Done(job, uri: String, folder: String, mimeType: String)`.
    - `Failed(job, reason: ExportFailure.Reason)`, where `PhotoExportException` reasons map
      MEDIA_MISSING, TOO_LARGE→UNKNOWN and ENCODE→ENCODER.
  - `@Singleton class ExportManager @Inject constructor(...)`:
    - `val state: StateFlow<ExportState>`.
    - `fun start(job): Boolean` returns false while a job is Running. It checks the space, starts
      `ExportService`, renders into `exportDir`, saves with `GallerySaver`, then deletes the
      temporary file.
    - `fun cancel()` and `fun dismiss()` (Done or Failed → Idle).
    - Its scope is `SupervisorJob + Dispatchers.Main.immediate`.
  - `ExportService` (`@AndroidEntryPoint`, not exported):
    - It calls `ServiceCompat.startForeground` with type `dataSync` on API 34 and
      `mediaProcessing` on API 35+.
    - Tapping the notification opens the app (its launcher activity).
    - The notification (channel "export") shows the title, the percent and a Cancel action, and is
      updated at most once a second.
    - The service stops when the state leaves Running. It then posts a "Saved" or "Export failed"
      notification.
  - Manifest:
    - Permissions: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`,
      `FOREGROUND_SERVICE_MEDIA_PROCESSING`, `POST_NOTIFICATIONS`, and `WRITE_EXTERNAL_STORAGE`
      (maxSdkVersion 28).
    - `<service android:foregroundServiceType="dataSync|mediaProcessing">`.

- [ ] **Step 1: Write the failing tests** (fakes for the exporters, saver and service starter)
  - `ExportManagerTest`:
    - `videoJobRunsSavesAndCleansUp`: Running 0 → 50 → 100, then Done with the saver's uri; the
      temporary file is gone.
    - `startWhileRunningIsRefused`.
    - `cancelReturnsToIdleAndDeletesTheTemporaryFile`.
    - `failureDeletesTheTemporaryFile`: Failed(MEDIA_MISSING).
    - `noSpaceFailsBeforeRendering`.
    - `photoJobUsesThePhotoExporter`.
    - `serviceStartsOncePerJob`.
  - `ExportServiceTest`: `runningStateIsForegroundWithProgress`, `doneStopsAndPostsSaved`,
    `cancelActionCancels`.
  - `DefaultProjectRepositoryTest.documentPrefersTheOpenSession`.

- [ ] **Step 2: Run to verify they fail** — `./gradlew -q :feature:export:testDebugUnitTest :core:data:testDebugUnitTest`
  (online once for the new module). Expected: compilation fails.

- [ ] **Step 3: Implement** as above.

- [ ] **Step 4: Run to verify they pass** — same command with `--offline`, plus `:app:testDebugUnitTest`;
  Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `feat(export): export manager and background service`.

### Task 13: Export screens

**Files:**
- Create in `feature/export/`: `ExportViewModel.kt`, `ExportScreen.kt` (video and photo options,
  progress, done, failure), `navigation/ExportNavigation.kt` (`@Serializable data class ExportRoute(projectId: String)`),
  strings
- Modify: `feature/editor/.../EditorScreen.kt` (an Export button in the top bar for video projects
  with clips and for photo projects with a photo; it navigates with `onExport(projectId)`),
  `EditorNavigation.kt`, `app/.../FrameflowNavHost.kt`
- Test: `ExportViewModelTest.kt`, `ExportScreenTest.kt`, `EditorContentTest.kt`, `NavigationTest.kt`

**Interfaces:**
- Consumes: Task 12 `ExportManager`; Task 10 `ExportRules`, `EncoderCatalog`; Task 11 settings defaults;
  Task 4 `PhotoExporter.sizes`.
- Produces:
  - Video options:
    - Resolution chips are limited to `ExportRules.resolutions` and start at the project's own
      resolution, or the largest offered.
    - Frame-rate chips carry the note "Never higher than your footage".
    - Codec chips: H.264, plus H.265 when available.
    - Quality: Smaller, Recommended or Higher, with the Mbit/s shown.
    - Audio kbps is hidden when there is no sound.
    - "Estimated size" is shown.
  - Photo options: Format (JPEG, PNG, WebP), Quality 50–100 (hidden for PNG), and the size options
    from `PhotoExporter.sizes` labelled "Original · 6000 × 4000", "Largest possible · 4096 × 3072"
    or "4096 px · 4096 × 2731".
  - Start:
    - On API 26–28, ask for `WRITE_EXTERNAL_STORAGE` first. If it is refused, explain and do not
      start.
    - On API 33+, ask for `POST_NOTIFICATIONS` the first time. The export runs either way.
  - A running job shows the percent, the title and Cancel. Done shows "Saved to Movies/FRAMEFLOW"
    or "Saved to Pictures/FRAMEFLOW", with Share (`ACTION_SEND`) and Open (`ACTION_VIEW`, read
    grant). Failure shows the reason's text with Try again.
  - When the manager is busy with any job, the screen shows that job.

- [ ] **Step 1: Write the failing tests**
  - `ExportViewModelTest`:
    - `videoOptionsComeFromTheCatalogAndSettings`.
    - `estimateFollowsTheChoices`.
    - `photoProjectOffersPhotoOptions`.
    - `silentProjectHidesAudio`.
    - `startHandsTheJobToTheManager`.
  - `ExportScreenTest`:
    - `exportScreenShowsTheRunningJob`.
    - `doneShowsTheFolderShareAndOpen`.
    - `failureShowsTheReasonAndTryAgain`.
    - `cancelCancels`.
    - `pngHidesQuality`.
  - `EditorContentTest`: `exportButtonOnlyWithSomethingToExport`.
  - `NavigationTest`: `exportOpensFromTheEditor`.

- [ ] **Step 2–4: Fail, implement, pass** — `./gradlew --offline -q :feature:export:testDebugUnitTest :feature:editor:testDebugUnitTest :app:testDebugUnitTest`.

- [ ] **Step 5: Commit** — `feat(export): export screens for videos and photos`.

### Task 14: Compress

**Files:**
- Modify: `feature/home/.../HomeTools.kt` (COMPRESS available), `HomeScreen.kt`/`HomeQuickTool` (+COMPRESS),
  `feature/gallery/.../GalleryMode.kt` (+`COMPRESS(setOf(VIDEO), 1)`, which returns the pick with no
  import), `GalleryViewModel.kt` (+`GalleryEffect.Picked(uri)`), `GalleryNavigation.kt`,
  `app/.../FrameflowNavHost.kt`
- Create: `feature/export/.../CompressViewModel.kt`, `CompressScreen.kt`, `navigation/CompressRoute`
  (`@Serializable data class CompressRoute(uri: String)`), strings
- Test: `CompressViewModelTest.kt`, `CompressScreenTest.kt`, `GalleryViewModelTest.kt`,
  `HomeContentTest.kt`, `NavigationTest.kt`

**Interfaces:**
- Consumes: Task 12 `ExportJob.Compress`; Task 10 `ExportRules` (with `maxShortSide` = the source's short side).
- Produces:
  - The Compress screen probes the video and shows its name, resolution, length, size and average
    bitrate.
  - The choices are resolution (never above the source), quality and codec. "About 45 MB (now
    120 MB)" is shown.
  - The Compress button starts `ExportJob.Compress`, saved as "<name> compressed.mp4".
  - An unreadable video shows "This video can't be read" with Back.

- [ ] **Step 1: Write the failing tests**
  - `CompressViewModelTest`:
    - `optionsNeverExceedTheSource`: a 720p source offers up to P720.
    - `estimateComparesWithTheOriginal`.
    - `startSavesAsCompressed`.
    - `unreadableVideoSaysSo`.
  - `CompressScreenTest`: `showsTheVideoAndTheEstimate`.
  - `GalleryViewModelTest`: `compressReturnsThePickWithoutAProject` (the repository is unchanged).
  - `HomeContentTest`: `compressOpensItsQuickTool` (no "coming" message).
  - `NavigationTest`: `compressGoesThroughTheGalleryToItsScreen`.

- [ ] **Step 2–4: Fail, implement, pass** — `./gradlew --offline -q :feature:export:testDebugUnitTest :feature:gallery:testDebugUnitTest :feature:home:testDebugUnitTest :app:testDebugUnitTest`.

- [ ] **Step 5: Commit** — `feat(export): compress a video from Home`.

### Task 15: Translations, docs, full verification, release

**Files:** every `values-ms`/`values-in` strings file touched, `README.md`, `app/build.gradle.kts`
(`versionName = "0.3.0"`), the Phase 3 design doc (made to match what was built)

- [ ] **Step 1:** Key parity: run `python3 -I /tmp/claude-0/s/682890313454/scratchpad/parity.py`
  (recreate it if it is gone: it compares the keys in each module's `values`, `values-ms` and
  `values-in`). Expected: 0 problems. Wording: Filter = Penapis (ms) / Filter (in), Layer = Lapisan
  (ms, in), Export = Eksport (ms) / Ekspor (in), Compress = Mampatkan (ms) / Kompres (in).
- [ ] **Step 2:** README gains a section "What Phase 3 contains" with the layout rows for
  `feature:export`. The design doc's §5–§9 are updated where the build differs.
- [ ] **Step 3:** Full suite: `./gradlew --offline -q :core:model:test :core:common:test testDebugUnitTest`
  → 0 failures; `./gradlew --offline -q lint` → no new issues; `./gradlew --offline -q :app:assemblePreview`
  → `app-preview.apk` with versionName `0.3.0-preview`.
- [ ] **Step 4:** Commit `docs: phase 3 readme and translations`, push, and confirm CI is green on
  both jobs and `preview-latest` is build N of 0.3.0.
