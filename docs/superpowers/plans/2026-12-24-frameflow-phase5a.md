# FRAMEFLOW Studio Phase 5 Part A (Auto Edit, 0.5.0) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Auto Edit turns 1–50 picked videos and photos into a finished, editable project cut to built-in or phone music, previewed in place. The editor gains frame-accurate scene splitting.

**Architecture:**
- A new pure-Kotlin module `core:autoedit` holds the maths: frame metrics, shot boundaries, scene-cut bisection, beat tracking, the music synthesizer and composer, the styles and the deterministic planner that writes an ordinary `ProjectDocument`.
- `core:media` adds the Android side: frame sampling, the analyzer and its cache, the scene finder, the music library (AAC renders of the synthesized tracks) and music beats.
- A new `feature:autoedit` shows the plan through the existing `CompositionFactory` and `PreviewPlayer`, and saves it through the repository only when the person taps Edit or Export.

**Tech Stack:** Kotlin 2.4 (JVM module plus Android), Hilt, Compose, Media3 1.11 (`MediaMetadataRetriever`, `MediaExtractor`, the existing `PcmDecoder` and `AacFileWriter`), kotlinx.serialization, JUnit, Robolectric, Turbine, and device tests on the CI emulator.

**Spec:** `docs/superpowers/specs/2026-12-24-frameflow-phase5-design.md` (sections 1–8 and 11–15; sections 9–10 are Part B). Product brief: `docs/superpowers/specs/2026-12-21-frameflow-product-brief.md`.

## Global Constraints

- minSdk 26, targetSdk 36. `getScaledFrameAtTime` exists from API 27, so API 26 uses `getFrameAtTime` and scales the frame itself.
- No new permission. Nothing is downloaded: music is synthesized on the phone.
- Progress is honest: it counts items, frames or samples really done. Every button works; no fake AI. Auto Edit and Scene detection are labelled as measuring pixels and sound, never as recognising people.
- `core:autoedit` is pure Kotlin. It never imports `android.*`. Every random choice comes from a seeded generator built from the request; never `Math.random`, an unseeded `Random()` or the clock.
- Auto Edit writes an ordinary project with schema version 1, using only fields that already exist, so everything stays editable.
- Originals are never modified.
  - Media analyses and beat grids go in `cacheDir/analysis`.
  - Rendered music goes in `filesDir/music/<id>-v<version>.m4a`.
  - Each file is written to a `.part` (or temporary) file and then renamed.
- Limits:
  - Auto Edit takes 1–50 items and makes at most 60 s.
  - Analysis reads at most 48 key frames plus 24 extra samples per video.
  - Loudness covers the first 10 minutes; music beats cover the first 4 minutes.
- Copy is in English in `values/strings.xml`. Malay (`values-ms`) and Indonesian (`values-in`) come in Task 18. The parity script must report 0 problems at the end.
- Local build: `cd /home/user/Aplikasi-Editor && export ANDROID_HOME=/opt/android-sdk && ./gradlew --offline -q …`. CI's unit-test step must list `:core:autoedit:test`, which Task 1 adds.
- Commits end with the session's two attribution lines. No model identifiers in commits, code or docs.
- Device tests live in `core/media/src/androidTest` (the CI script runs every `*Test.kt` there, one class at a time) and are verified by the CI `media-tests` job after each push.

## Review Focus

1. **Very long videos** (a 2-hour file). Sampling must stay within 48 + 24 frames, and loudness must stop at 10 minutes. *Task 8 pins this:* `SampleTimesTest.twoHourVideoStaysWithinTheBudget`.
2. **Rotated videos** (stored 1920×1080, rotation 90). Fill or fit must use the displayed size. *Task 7 pins this:* `PlannerLookTest.rotatedPortraitVideoFillsAPortraitCanvas`.
3. **Clips barely longer than the 0.4 s floor.** A run must never fall below 0.4 s, and never run past the footage. *Task 6 pins this:* `PlannerRunsTest.halfSecondVideoGetsOneShortRun`.
4. **The process dying while a cache file or a music render is written.** A leftover `.part` file or a truncated cache file must read as missing and be made again. *Task 8 pins this with* `AnalysisCacheTest.truncatedFileReadsAsMissing`; *Task 10 with* `MusicFilesTest.leftoverPartFileIsReplaced`.
5. **Rapid option changes while music is preparing or a preview is building.** Only the latest choice may reach the player. *Task 12 pins this:* `AutoEditViewModelTest.onlyTheLatestChoiceReachesThePlayer`.

---

### Task 1: `core:autoedit` module, frame metrics and shot boundaries

**Files:**
- Create: `core/autoedit/build.gradle.kts`. It uses the plugins `frameflow.jvm.library` and `kotlin.serialization`, `api(project(":core:model"))`, and the same serialization dependency as `core/model/build.gradle.kts`.
- Modify: `settings.gradle.kts` (`include(":core:autoedit")`). Modify `.github/workflows/*.yml` so the unit-test step reads `./gradlew :core:model:test :core:common:test :core:autoedit:test testDebugUnitTest`.
- Create, under `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/analysis/`:
  - `FrameMetrics.kt`
  - `FrameMeasure.kt`
  - `MediaAnalysis.kt`
  - `ShotBoundaries.kt`
- Test, under `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/analysis/`: `FrameMeasureTest.kt` and `ShotBoundariesTest.kt`.

**Interfaces:**
- Produces:
  - `@Serializable data class FrameMetrics(meanLuma: Float, contrast: Float, sharpness: Float, colourfulness: Float, clipped: Float, lumaHistogram: List<Float> /*16*/, hueHistogram: List<Float> /*12*/)`
  - `object FrameMeasure`:
    - `measure(argb: IntArray, width: Int, height: Int): FrameMetrics`
    - `luma(argb: IntArray, width: Int, height: Int, outWidth: Int, outHeight: Int): FloatArray` (area average)
    - `motion(a: FloatArray, b: FloatArray): Float`
    - `distance(a: FrameMetrics, b: FrameMetrics): Float`
  - `data class TimedFrame(atUs: Long, metrics: FrameMetrics)`
  - `object ShotBoundaries`:
    - `find(frames: List<TimedFrame>): List<Long>`
    - `threshold(distances: List<Float>): Float`, which returns max(0.30, 3 × median)
    - `const val MIN_DISTANCE = 0.30f`
  - `@Serializable data class AnalysisSample(atUs: Long, metrics: FrameMetrics, motion: Float)`
  - `@Serializable data class MediaAnalysis(version: Int = VERSION, durationUs: Long, frameRate: Float? = null, samples: List<AnalysisSample>, boundariesUs: List<Long> = emptyList(), loudnessDb: List<Float> = emptyList())`, with:
    - `fun loudnessAt(atUs: Long): Float?`, which uses the 250 ms window nearest `atUs`
    - `companion object { const val VERSION = 1; const val LOUDNESS_WINDOW_US = 250_000L }`
- Definitions:
  - Luma is BT.601 on 0..1 sRGB values.
  - Contrast is the standard deviation of luma.
  - Sharpness is the variance of the 4-neighbour Laplacian of luma over interior pixels, divided by (mean luma + 0.05).
  - Colourfulness follows Hasler–Süsstrunk: σ(rg, yb) + 0.3·μ(rg, yb), with rg = R − G and yb = (R + G)/2 − B.
  - Clipped is the fraction of pixels with luma below 0.02 or above 0.98.
  - The luma histogram has 16 bins and sums to 1.
  - The hue histogram has 12 bins of 30°, each pixel weighted by its HSV saturation. It sums to 1, or is all zeros when the total weight is under 1e-6.
  - Distance = 0.6 × (half the L1 distance of the luma histograms) + 0.4 × (half the L1 distance of the hue histograms).
- **Ruling carried from planning.** The boundary series is every key frame *and* its partner frame, in time order. The median is taken over all consecutive distances. Without the partner frames, a short video whose every interval is a cut would have a median as high as its cuts and would show none. A boundary sits midway between its two frames.

- [ ] **Step 1: Write the failing tests.** `FrameMeasureTest`:
  - `flatGreyHasNoSharpnessContrastOrColour`: a 64×36 frame of 0xFF808080 gives sharpness 0, contrast 0, colourfulness < 1e-6 and clipped 0. The hue histogram is all zero; the luma histogram has 1.0 in bin 8.
  - `checkerboardIsSharperThanItsBlur`: a 1-px black and white checkerboard gives more than 10× the sharpness of its 2×2 box blur.
  - `saturatedColoursAreColourful`: half pure red and half pure green gives colourfulness > 0.3, with hue bins 0 and 4 each 0.5 ± 0.01.
  - `blackAndWhiteAreClipped`: all black gives 1, all white gives 1, mid grey gives 0.
  - `identicalFramesShowNoMotionAndNoiseDoes`: `motion(a, a)` is 0; two independent uniform-noise lumas give motion > 0.2.
  - `lumaDownscalesByAreaAverage`: the 4×2 frame [0,0,255,255 / 0,0,255,255] (grey levels) at 2×1 gives [0f, 1f] ± 0.01.
  - `distanceIsZeroForTheSameFrameAndOneForRedAgainstBlue`.

  `ShotBoundariesTest`:
  - `jumpBetweenStillFramesIsABoundaryAtTheMidpoint`: red, red, blue, blue at 0, 120 000, 1 000 000 and 1 120 000 µs gives `[560_000]`.
  - `everyStepCountsWhenPartnersAreStill`: R,R,G,G,B,B,W,W at 0, 0.12, 0.5, 0.62, 1.0, 1.12, 1.5 and 1.62 s gives `[310_000, 810_000, 1_310_000]`.
  - `uniformlyHighChangeIsNoBoundary`: 10 frames whose every distance is about 0.5 (different noise) give `[]`.
  - `jumpBelowTheFloorIsNoBoundary`: a distance of 0.25 with a median of 0 gives `[]`.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:autoedit:test`. Expected: compile failure (unresolved `FrameMeasure`, `ShotBoundaries`).
- [ ] **Step 3: Implement** the four files above, as the definitions say.
- [ ] **Step 4: Run the tests again.** Run: `./gradlew --offline -q :core:autoedit:test`. Expected: PASS.
- [ ] **Step 5: Commit**: `git add settings.gradle.kts .github/workflows core/autoedit && git commit -m "feat(autoedit): frame metrics and shot boundaries in a new pure module"`.

### Task 2: Beat tracker

**Files:**
- Create, under `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/beat/`:
  - `Fft.kt`
  - `OnsetEnvelope.kt`
  - `BeatTracker.kt`
  - `BeatGrid.kt`
- Test: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/beat/BeatTrackerTest.kt`, plus `Signals.kt` (test helpers: clicks, kicks, hats, noise).

**Interfaces:**
- Produces:
  - `@Serializable data class BeatGrid(bpm: Double, beatsUs: List<Long>, downbeatsUs: List<Long>, confidence: Float)`, with:
    - `val isWeak get() = confidence < WEAK`
    - `val beatUs: Long`
    - `companion object { const val WEAK = 0.3f; fun exact(bpm: Double, beats: Int, beatsPerBar: Int = 4): BeatGrid }`
  - `class OnsetEnvelope(val framesPerSecond: Double, val strength: FloatArray, val lowBand: FloatArray)` with `fun timeUs(frame: Int): Long`
  - `class OnsetEnvelopeBuilder(sampleRate: Int)` with `fun accept(mono: FloatArray, count: Int = mono.size)` and `fun finish(): OnsetEnvelope`. It is streaming: it keeps only the envelope.
  - `object BeatTracker`, with:
    - `fun analyze(mono: FloatArray, sampleRate: Int): BeatGrid`
    - `fun track(envelope: OnsetEnvelope): BeatGrid`
    - `const val SAMPLE_RATE = 22_050`
  - `internal object Fft { fun forward(re: FloatArray, im: FloatArray) }`: radix 2, in place.
- The algorithm is design §5.2:
  - **Onset envelope.** A 1024-point Hann window with a hop of round(sr/100). Magnitudes are log(1 + 1000·|X|). Positive flux is summed over bins up to 8 kHz (`strength`) and below 150 Hz (`lowBand`). Subtract the 0.5 s running mean, then half-wave rectify.
  - **Tempo.** Autocorrelation over lags for 40–200 BPM, weighted by exp(−0.5·(log2(lag/lag120))²), with a parabolic peak.
  - **Beats.** The Ellis dynamic programme with tightness 100, backtracking from the best score in the last period.
  - **Downbeats.** Of the four phases, the one whose every fourth beat has the most `lowBand`.
  - **Confidence.** ratio = (mean strength on beats) / (mean strength overall). Confidence = clamp((ratio − 1)/2, 0, 1), and 0 when the overall mean is 0.
  - **Frame times.** The click test pins where a frame sits in time. Use the window position that puts the clicks' beats within 20 ms (start + N/2 unless that test shows a bias), and ledger the choice.

- [ ] **Step 1: Write the failing tests.** All signals are at 22 050 Hz.
  - `fftMatchesAPlainDft`: 64 random values, within 1e-3.
  - `clickTrainsGiveTheirTempoAndBeats`: 20 s of 2 ms 1 kHz clicks, for 90, 120 and 150 BPM. |bpm − target| ≤ 1. Every beat after 2 s is within 20 ms of a click. Confidence ≥ 0.6.
  - `drumPatternWithOffbeatHatsIsNotDoubled`: 120 BPM, a kick on 1 and 3, a snare on 2 and 4, eighth-note hats at −12 dB. bpm is in 119..121.
  - `silenceHasNoConfidence`: 10 s of zeros gives confidence 0, and the grid is weak.
  - `noiseIsWeak`: 10 s of white noise with seed 7 gives a weak grid.
  - `accentedBeatsAreTheDownbeats`: 120 BPM, with a 60 Hz kick burst on every 4th beat and 3 kHz clicks on the rest. Downbeats are within 20 ms of the kicks, 4 beats apart.
  - `exactGridHasItsBeatsAndBars`: `BeatGrid.exact(120.0, 16)` gives 16 beats 500 000 µs apart, downbeats every 2 s and confidence 1.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:autoedit:test`. Expected: compile failure.
- [ ] **Step 3: Implement** the files above.
- [ ] **Step 4: Run the tests again.** Run: the same command. Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(autoedit): beat tracker from spectral flux, tempo prior and dynamic programming"`.

### Task 3: Synthesizer

**Files:**
- Create, under `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/music/`: `Score.kt`.
- Create, under the same folder's `synth/`:
  - `Voice.kt`
  - `Oscillators.kt`
  - `Filters.kt`
  - `Envelopes.kt`
  - `Instruments.kt`
  - `Reverb.kt`
  - `Delay.kt`
  - `Limiter.kt`
  - `ScoreRenderer.kt`
  - `Rng.kt` (a seeded SplitMix64)
- Test: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/music/SynthTest.kt`.

**Interfaces:**
- Produces:
  - `enum class Instrument { KICK, SNARE, CLAP, HAT, SHAKER, SUB_BASS, SAW_BASS, PAD, PLUCK, EPIANO, BELL, LEAD, ARP }`, with `val bus: Bus`
  - `enum class Bus { DRUMS, BASS, PAD, KEYS, LEAD }`
  - `data class NoteEvent(beat: Double, lengthBeats: Double, instrument: Instrument, pitch: Int /*MIDI*/, velocity: Float)`
  - `data class MixSettings(gainDb: Map<Bus, Float>, reverbSend: Map<Bus, Float>, delaySend: Map<Bus, Float>, delayBeats: Double = 0.75, duck: Float = 0.5f, masterGainDb: Float = 0f, swing: Float = 0f)`
  - `data class Score(bpm: Double, bars: Int, beatsPerBar: Int = 4, events: List<NoteEvent>, mix: MixSettings, seed: Long)`, with `val frames(sampleRate): Long = round(bars·beatsPerBar·60/bpm·sampleRate)`
  - `class ScoreRenderer(score: Score, sampleRate: Int = 48_000)`, with:
    - `val totalFrames: Long`
    - `fun render(blockFrames: Int = 4_096, sink: (pcm: ShortArray /*interleaved stereo*/, frames: Int) -> Unit)`
- Design §5.1 sets the instruments:
  - kick: a sine with a pitch drop and a click
  - snare and clap: noise through a band-pass, over a tonal body
  - hat and shaker: high-passed noise
  - sub bass, or a saw through a two-pole low-pass
  - pad: three detuned saws through a low-pass
  - pluck: Karplus–Strong
  - electric piano and bell: two-operator FM
  - lead and arpeggio: a pulse wave with a filter envelope
- Design §5.1 also sets the processing:
  - a Schroeder–Moorer stereo reverb: 4 damped combs and 2 allpasses per side
  - a tempo delay
  - ducking of PAD and BASS under the kick
  - a master look-ahead limiter: ceiling −1 dBFS, 5 ms look-ahead, 150 ms release
- The renderer streams voices block by block, so its memory stays flat whatever the length.
- The last 50 ms fade to silence.
- The output must not depend on the block size.

- [ ] **Step 1: Write the failing tests.**
  - `everyInstrumentSoundsAndFallsSilent`: each instrument renders non-zero samples, no NaN, |sample| ≤ 4, and reports itself finished within its length + 2 s.
  - `kickPitchDrops`: there are more zero crossings in 0–10 ms than in 40–60 ms.
  - `pluckDecays`: the RMS of 0–100 ms is more than 3× the RMS of 900–1000 ms.
  - `limiterHoldsItsCeiling`: a sine at +6 dBFS gives a peak ≤ 10^(−1/20) + 1e-4.
  - `reverbTailRingsAndDies`: an impulse has energy after 200 ms and is below −60 dB by 4 s.
  - `rendererIsDeterministicStreamsAndHasItsLength`: a 2-bar score rendered twice is identical; blocks of 512 and 4096 give the same output; the frame count equals `Score.frames(48_000)`.
  - `renderEndsWithoutAClick`: the last 2 ms stay under 0.01 of full scale.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:autoedit:test`. Expected: compile failure.
- [ ] **Step 3: Implement** the synth files.
- [ ] **Step 4: Run the tests again.** Run: the same command. Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(autoedit): streaming synthesizer with drums, bass, pads, plucks, keys, reverb and limiter"`.

### Task 4: Composer, twelve tracks and their beat grids

**Files:**
- Create, under `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/music/`:
  - `MusicTrack.kt`
  - `MusicComposer.kt`
  - `TrackRecipes.kt`
- Test: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/music/MusicTracksTest.kt`. Each track is rendered once per run in a companion `lazy` map; determinism re-renders.

**Interfaces:**
- Consumes: `Score`, `NoteEvent`, `MixSettings` and `ScoreRenderer` (Task 3); `BeatGrid.exact` and `BeatTracker.analyze` (Task 2).
- Produces:
  - `enum class MusicTrack(val id: String, val title: String, val bpm: Int, val tonic: Int, val minor: Boolean, val version: Int = 1)`, with 12 entries in design §5.1 order: WIDE_HORIZONS, OPEN_ROAD, NEON_RUSH, GOLDEN_HOUR, PARTY_LIGHTS, PAPER_MEMORIES, FEED_LOOP, CLEAR_PATH, QUICK_CUTS, STILL_WATER, PULSE_DRIVE, LATE_TAPE. It has:
    - `val bars: Int = 4 * Math.round(100.0 * bpm / 960.0).toInt()`
    - `val durationUs: Long`
    - `fun beatGrid(): BeatGrid = BeatGrid.exact(bpm.toDouble(), bars * 4)`
    - `fun score(): Score = MusicComposer.compose(this)`
    - `companion object { fun byId(id: String): MusicTrack? }`
  - Its BPM, key and feel come from design §5.1. Tonics:
    - D3 = 50 for D
    - G3 = 55, A3 = 57, F3 = 53, C3 = 48
    - E♭3 = 51, B♭3 = 58, E3 = 52, F♯3 = 54
  - `object MusicComposer { fun compose(track: MusicTrack): Score }`
- Sections:
  - intro 4 bars and outro 4 bars;
  - the middle p = (bars − 8)/4 phrases, as A = (p + 2)/3, B = (p + 1)/3 and A′ = p/3 phrases, with integer division.
- Each recipe chooses chords, drum, bass, pad, keys and arpeggio patterns, and the mix, to match the track's feel, varied by the seed `track.id.hashCode()`.
- Keep slow tracks' pulse on the quarter note, so the beat tracker does not double them.

- [ ] **Step 1: Write the failing tests** (all 12 tracks).
  - `everyTrackHasTheBarsItsTempoGives`: bars % 4 == 0, 90 s ≤ duration ≤ 110 s, and the rendered frames equal `score().frames(48_000)`.
  - `everyTrackRendersTheSameTwice`: equal SHA-256 hashes of two renders.
  - `everyTrackPeaksAtMinusOneDb`: the peak is in [−1.1, −0.9] dBFS.
  - `everyTrackSitsInTheLoudnessRange`: the RMS is in [−18, −12] dBFS.
  - `noTrackHasAnOffset`: |mean| < 0.001 of full scale on each channel.
  - `beatTrackerRecoversEveryTempo`: the mono mix, decimated by 2 to 24 kHz, gives |bpm − track.bpm| ≤ 1.5% of track.bpm, and the grid is not weak.
  - `exactGridsFollowTheScore`: bars × 4 beats, the last beat before the end, a downbeat every 4 beats.
  - `idsAreUniqueAndFound`: `byId(it.id) == it` for every track, and `byId("nope") == null`.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:autoedit:test`. Expected: compile failure.
- [ ] **Step 3: Implement** the recipes and the composer, and tune each track's mix until its tests pass.
- [ ] **Step 4: Run the tests again.** Run: the same command. Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(autoedit): twelve original music tracks composed and synthesized on the phone"`.

### Task 5: Styles, options and the cut grid

**Files:**
- Create, under `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/plan/`:
  - `AutoEditStyle.kt`
  - `Intensity.kt`
  - `TransitionSet.kt`
  - `AutoEditOptions.kt`
  - `CutGrid.kt`
- Test: `StylesTest.kt`, `OptionsTest.kt` and `CutGridTest.kt`, in the same package under `src/test`.

**Interfaces:**
- Consumes: `MusicTrack` (Task 4), `BeatGrid` (Task 2), and `TransitionKind`, `EffectKind`, `TextStyle`, `LayerPlacement`, `TextAnimation` and `AspectChoice` (`core:model`).
- Produces:
  - `enum class AutoEditStyle(clipUs: Long, beatsPerCut: List<Int>, transitionChance: Float, downbeatsOnly: Boolean, palette: List<TransitionKind>, transitionUs: Long, look: String, lookStrength: Float, effect: StyleEffect?, motionTarget: Float, soundWeight: Float, defaultTrack: MusicTrack, originalSound: Boolean, autoCapUs: Long, title: TitleLook, slowMotion: Boolean = false, stillPhotos: Boolean = false)`:
    - Entries, with the values from the design §6.1 table: CINEMATIC, TRAVEL, GAMING, LIFESTYLE, BIRTHDAY, MEMORIES, SOCIAL_MEDIA, PROFESSIONAL, FAST_MONTAGE, MINIMAL, MUSIC_SYNC.
    - Music Sync: `clipUs` = 500 000 and `beatsPerCut` = [2, 1].
    - Cinematic: [4, 8].
    - Caps: 30 s for SOCIAL_MEDIA, FAST_MONTAGE, GAMING and MUSIC_SYNC; 45 s for TRAVEL, LIFESTYLE, BIRTHDAY and PROFESSIONAL; 60 s for the rest.
    - Clip sound on: GAMING, BIRTHDAY, SOCIAL_MEDIA, PROFESSIONAL.
    - Late Tape is no style's track.
  - `data class StyleEffect(kind: EffectKind, strength: Float, accentsOnly: Boolean)`
  - `data class TitleLook(style: TextStyle, placement: LayerPlacement, animation: TextAnimation)`, using system font ids only (Part A).
  - `enum class Intensity(clipScale: Float, transitionScale: Float, effectScale: Float, photoZoom: Float)`: LOW(1.35, 0.6, 0.6, 1.08), MEDIUM(1, 1, 1, 1.12), HIGH(0.7, 1.3, 1.3, 1.18).
  - `fun Intensity.chance(style): Float`, at most 0.9.
  - `fun Intensity.strength(effect): Float`, at most 1.
  - `@Serializable enum class TransitionSet { STYLE, CUTS_ONLY, SMOOTH, DYNAMIC, GLITCH; fun kinds(style: AutoEditStyle): List<TransitionKind> }`
  - `@Serializable sealed interface MusicChoice { Library(trackId: String); Phone(uri: String, name: String); None }`
  - `@Serializable enum class ItemOrder { AS_PICKED, BY_DATE }`
  - `@Serializable data class AutoEditOptions(style = CINEMATIC, durationS: Int? = null, music: MusicChoice? = null, aspect: AspectChoice? = null, transitions = TransitionSet.STYLE, intensity = MEDIUM, originalSound: Boolean? = null, order = AS_PICKED, title: String = "", seed: Int = 0)`, with:
    - `effectiveMusic()`
    - `effectiveAspect(settingsDefault: AspectChoice)`
    - `effectiveOriginalSound()`
    - `withStyle(style)`
    - `companion object { val DURATIONS = listOf(15, 30, 45, 60); const val MAX_TITLE = 60 }`
  - `fun beatsPerCut(style: AutoEditStyle, intensity: Intensity, beatUs: Long): Int`
  - `class CutGrid(val pointsUs: LongArray)`:
    - The points are sorted and include 0.
    - Methods: `next(fromUs: Long, steps: Int): Long?`, `floor(atUs: Long, afterUs: Long): Long?`, `ceil(atUs: Long): Long?`.
    - `companion object`:
      - `beats(grid: BeatGrid, offsetUs: Long, lengthUs: Long)`
      - `tempo(bpm: Double, lengthUs: Long)`
      - `free(clipUs: Long, lengthUs: Long, seed: Long)`
- Rules:
  - A null `music`, `aspect` or `originalSound` follows the style.
  - Music Sync turns `None` into its own track.
  - `withStyle` keeps what the person set, except that it clears a `None` when moving to Music Sync.
  - Aspect: SOCIAL_MEDIA follows R9_16, other styles follow Settings, and a value the person set wins.
  - **Ruling carried from planning (k).** k_style is the table's value: Cinematic uses 8 on Low and 4 otherwise; Music Sync uses 1 on High and 2 otherwise. Other styles use their single value, halved on High (at least 1).
    - Except for Music Sync, k is then scaled by 2^round(log2(beatUs(style's track) / beatUs)), clamped to {1, 2, 4, 8}.
    - With its own track, a style cuts exactly as the table says; faster songs cut every more beats.
  - Free runs vary by ±25%, seeded. The final run takes what is left; a remainder under 0.4 s joins the run before it.

- [ ] **Step 1: Write the failing tests.**
  - `everyStyleKeepsItsTable`: GAMING has all its row's values (1.2 s; [2]; 0.6; GLITCH, ZOOM_IN, SPIN, PUSH_UP; 250 ms; vivid 0.6; GLITCH 0.35 on accents; 0.8; 0.3; NEON_RUSH; sound on; 30 s). CINEMATIC is slow motion, MINIMAL keeps photos still, and MUSIC_SYNC cuts on downbeats only.
  - `intensityScales`: MEMORIES on HIGH has chance 0.9 (capped); a 0.35 effect on HIGH has strength 0.455; LOW clips are ×1.35.
  - `optionsFollowTheStyleUntilSet`: defaults plus `withStyle(GAMING)` give music Library("neon-rush") and sound on. After setting None, `withStyle(TRAVEL)` keeps None, and `withStyle(MUSIC_SYNC)` gives Library("pulse-drive").
  - `socialMediaDefaultsToPortrait`: SOCIAL_MEDIA's effective aspect with a Settings default of R16_9 is R9_16; TRAVEL's is R16_9; a set aspect wins.
  - `transitionSetsHoldTheirKinds`: SMOOTH is exactly [DISSOLVE, DIP_BLACK, DIP_WHITE, BLUR]. DYNAMIC has the 8 pushes and slides plus ZOOM_IN, ZOOM_OUT and SPIN. GLITCH is [GLITCH, ZOOM_IN, WIPE_LEFT, WIPE_RIGHT, WIPE_UP, WIPE_DOWN]. CUTS_ONLY is empty, and STYLE is the palette.
  - `beatsPerCutFollowStyleAndTempo`:
    - TRAVEL: 4 at 104 BPM, 8 at 208 BPM, 2 on HIGH at 104.
    - CINEMATIC on LOW at 84 BPM: 8.
    - MUSIC_SYNC: 2, and 1 on HIGH.
    - FAST_MONTAGE at 150 BPM: 1.
  - `strongGridCutsOnBeats`: beats every 500 ms with an offset of 250 ms give points beat − 250 ms inside (0, length).
  - `freeGridVariesWithinAQuarter`: 2.5 s runs over 30 s with seed 1 all lie in [1.875, 3.125] s except the last; seed 2 differs; the same seed gives the same grid.
  - `optionsSurviveJson`: round-trip options with Phone music.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:autoedit:test`. Expected: compile failure.
- [ ] **Step 3: Implement** the five files.
- [ ] **Step 4: Run the tests again.** Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(autoedit): eleven styles, intensity, options and cut grids"`.

### Task 6: Planner I: items, length, runs and footage

**Files:**
- Create, under `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/plan/`:
  - `AutoEditPlanner.kt` (the request, plan and entry point)
  - `Scoring.kt`
  - `RunLayout.kt`
  - `FootageChooser.kt`
- Test: `PlannerRunsTest.kt` and `PlannerFixtures.kt`. The fixture builders: `video(id, durationUs, fps, samples…)`, `photo(id)`, `music(bpm, bars)` and `request(...)`, with ids from a counter.

**Interfaces:**
- Consumes: everything from Tasks 1–5, plus `MediaAsset`, `Clip`, `Track`, `Timeline`, `Canvas`, `ProjectDocument`, `CanvasRules`, `ResolutionPreset` and `AspectChoice`.
- Produces:
  - `data class PlanItem(asset: MediaAsset, analysis: MediaAnalysis?)`
  - `data class PlanMusic(asset: MediaAsset, grid: BeatGrid, startUs: Long)`
  - `data class AutoEditRequest(items: List<PlanItem>, options: AutoEditOptions, music: PlanMusic?, resolution: ResolutionPreset, frameRate: Int, defaultAspect: AspectChoice, fallbackName: String, nowMillis: Long, newId: () -> String)`
  - `enum class LeftOutReason { UNREADABLE, TOO_SHORT, NO_ROOM }`
  - `data class LeftOut(assetId: String, reason: LeftOutReason)`
  - `data class AutoEditPlan(document: ProjectDocument, durationUs: Long, clipCount: Int, leftOut: List<LeftOut>, weakBeat: Boolean)`
  - `object AutoEditPlanner { fun plan(request: AutoEditRequest): AutoEditPlan }`
- Rules, in the order the planner applies them (design §6.3 steps 1–5 and §13):
  - **Items.** Kept in order. BY_DATE sorts by `dateTakenMillis`, with unknown dates last, then by picked order.
  - **Scores.** Every sample is normalised min–max across the request; a measure that is the same everywhere counts as 0.5.
    - exposure = 1 − 2·|luma − 0.5|
    - loudness: −50..0 dBFS maps to 0..1
    - quality = 0.35·sharp + 0.25·exposure + 0.2·colour + 0.2·(1 − clipped)
    - sample score = 0.6·quality + 0.3·(1 − |motion − target|) + soundWeight·loudness
    - A photo's score is its one sample's.
  - **Length T.**
    - The base is the chosen duration, or Auto: min(natural length, the style's cap). Natural length counts a video as min(duration/speed, 3 × clip length) and a photo as its clip length. Clip length = `clipUs` × `clipScale`.
    - With music, T is at most the music left after `startUs`, then snapped down to a downbeat (to a whole tempo bar on a weak grid), and is at least one bar.
    - Without music, T is rounded to whole milliseconds.
  - **Grid.** Strong music uses `CutGrid.beats` with steps k; a weak grid uses `tempo` with steps k; no music uses `free` with step 1.
  - **Layout.** Runs are laid out in sequence from 0, one item's runs together.
    - Each run is the grid's next cut, shortened to the footage left (`floor`) or held to a photo's 1–5 s (`floor` and `ceil`).
    - A shortened run never goes below 0.4 s. When no grid point fits, it ends at the footage's end.
    - Every item gets a first run. Leftover time goes, one run at a time, to the video with the most good unused footage (unused seconds × the mean score of its unused samples).
    - If T runs out before every item has a run, the lowest-scoring items are left out with NO_ROOM. The others keep their places.
    - A video under 0.4 s is TOO_SHORT.
    - The plan's length is where the last run ends.
  - **Footage.** A run's source window = (run + the transition halves from Task 7) × speed.
    - Speed is 0.5 for CINEMATIC footage at 50 fps or more, and 1 otherwise.
    - Candidate starts step by 0.25 s, rounded to whole milliseconds.
    - A window must start at least 0.5 s after the end of the previous window from the same video, and leave room for that video's later runs.
    - Score = the mean score of the samples inside the window (the nearest sample when none is inside), with penalties:
      - −0.3 for crossing a boundary
      - −0.1 when it starts within 0.3 s of the start or ends within 0.3 s of the end
      - −0.2 when a sample inside has motion over 0.7 and sharpness under 0.3, both normalised
    - With seed 0 the best window wins. Otherwise the seed picks among windows within 0.05 of the best.
  - **Clips** go on one MAIN track, `packed()`.

- [ ] **Step 1: Write the failing tests** in `PlannerRunsTest`.
  - `cutsLandOnBeats`: 6 videos of 20 s, TRAVEL, CUTS_ONLY, music at 104 BPM over 44 bars, 30 s. Every clip boundary is within 1 ms of a beat, and the length is a whole number of bars, at most 30 s and more than 30 s minus one bar.
  - `lengthIsWithinOneBeatOfTheTarget`: with enough footage, |plan length − T| is at most one beat.
  - `everyItemIsUsedWhenRunsAllow`: 5 photos and 3 videos on Auto. Each asset is in a clip and `leftOut` is empty.
  - `lowestScoringItemsAreLeftOutWhenRunsRunShort`: 20 videos of 5 s with distinct quality, PROFESSIONAL, 15 s. NO_ROOM for 20 − n; the kept items are the n best and keep their picked order.
  - `videoTooShortIsLeftOut`: a 0.3 s video is TOO_SHORT and not in the document's assets.
  - `halfSecondVideoGetsOneShortRun` (Review Focus 3): a 0.5 s video in FAST_MONTAGE gets one clip of 0.4–0.5 s that ends inside its footage.
  - `runsFromOneVideoStayTogetherInTimeOrder`: one 60 s video and a photo, TRAVEL, 30 s. The video's clips are consecutive with rising `sourceStartUs`, and windows are at least 0.5 s apart.
  - `windowsAvoidBoundariesAndStayInside`: a 20 s video with boundaries at 5 s and 12 s and its best samples at 6–11 s. No window contains 5 s or 12 s, and every `sourceEndUs` is at most the duration.
  - `windowsPreferSharpWellExposedFootage`: blurry 0–10 s, sharp 10–20 s, one 2.5 s run. The window lies in 10–20 s.
  - `byDateOrdersByDateThenPicked`.
  - `photosLastOneToFiveSeconds`: FAST_MONTAGE photos run at least 1 s; MEMORIES at 72 BPM (k = 8, 6.67 s) runs at most 5 s.
  - `shortPhoneMusicShortensTheEdit`: 20 s of phone music at 120 BPM with 30 s chosen gives T ≤ 20 s, on a bar.
  - `freeRunsVaryAroundTheClipLength`.
  - `cinematicSlowsHighFrameRateFootage`: 60 fps gives speed 0.5, 30 fps gives 1.
  - `sameSeedSamePlanNextSeedDifferent`.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:autoedit:test`. Expected: compile failure.
- [ ] **Step 3: Implement** the planner core.
- [ ] **Step 4: Run the tests again.** Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(autoedit): planner lays runs on the beat and chooses the best footage"`.

### Task 7: Planner II: transitions, framing, photo motion, colour, effects, sound and title

**Files:**
- Create, under `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/plan/`: `PlanTransitions.kt` and `PlanStyling.kt`.
- Modify: `AutoEditPlanner.kt`.
- Test: `PlannerLookTest.kt`.

**Interfaces:**
- Consumes: Task 6's planner and fixtures; `Transition`, `Keyframe`, `Easing`, `ColorGrade`, `Adjustments`, `FilterChoice`, `EffectChoice`, `TextClip`, `TrackKind.AUDIO` and `TrackKind.TEXT`.
- Produces: the same `AutoEditPlan` API, with a complete document.
- Rules, from design §6.3 steps 6–12:
  - **Ruling carried from planning.** Transitions are decided right after the layout and before footage, because a clip's footage includes the transition halves.
    - A cut becomes a transition with the style's chance on the seed. MUSIC_SYNC transitions fall only on downbeats; CUTS_ONLY gives none.
    - The kind is the seed's pick from the set.
    - d = min(style length, 0.45 × the shorter neighbouring run). A d under 100 ms is dropped.
    - The outgoing clip ends at c + d/2 and the incoming one starts at c − d/2, as `transitionIn` on the incoming clip.
    - A video without footage for the halves loses that transition.
  - **Framing.** a = displayed aspect / canvas aspect. If max(a, 1/a) ≤ 1.67, placement scale = max(a, 1/a) (fill); otherwise 1 (fit).
  - **Photo motion.**
    - Two keyframes, at 0 and at the clip's length, with SMOOTH easing.
    - The scale goes fill → fill × `photoZoom` (in) or the reverse (out), alternating by photo.
    - Only the zoomed keyframe drifts, by up to min(0.03, (zoom − 1)/2), in the seed's direction.
    - MINIMAL has no keyframes.
  - **Colour.**
    - Filter `builtin:<look>` at `lookStrength`.
    - Over the window's samples:
      - mean luma < 0.35: exposure += (0.45 − m)·1.5, at most 0.6
      - mean luma > 0.7: exposure −= (m − 0.6)·1.2, down to −0.4
      - contrast < 0.12: contrast += (0.18 − c)·2, at most 0.3
      - colourfulness < 0.15: saturation +0.1, except MINIMAL and MEMORIES
  - **Effects.** The style's effect at `intensity.strength`, on every clip or only on clips that start at an accent. An accent is a downbeat cut, or every 4th cut without music. At most 3 effects per clip.
  - **Sound.**
    - With music, an AUDIO track carries one clip: 0..T, `sourceStartUs = startUs`, fade-out = min(bar, 1.5 s). The music asset is added to the assets.
    - Clips' sound off: MAIN `muted = true` and music volume 1. On: music volume 0.35.
  - **Title.**
    - When the title is not blank, a TEXT track gets a `TextClip` from 300 ms, for min(3 s, end of run 2 − 300 ms) (run 1 when only one), in the style's `TitleLook`.
    - Name = title, or `fallbackName`.
    - Canvas = the request's resolution and frame rate, with `CanvasRules.resolveAspect(options.effectiveAspect(defaultAspect), used assets)`.

- [ ] **Step 1: Write the failing tests** in `PlannerLookTest`.
  - `transitionsCentreOnTheirCuts`: MEMORIES with music. For each clip with a `transitionIn`, start + d/2 is within 1 ms of a beat; d ≤ 0.45 × the shorter run; d ≥ 100 ms; the main track equals `packed()`.
  - `cutsOnlyHasNoTransitions`.
  - `musicSyncTransitionsOnlyOnDownbeats`.
  - `fillOrFitByAspect`: 16:9 on 16:9 gives 1; 4:3 on 16:9 gives 4/3; 16:9 on 9:16 gives 1.
  - `rotatedPortraitVideoFillsAPortraitCanvas` (Review Focus 2): 1920×1080 with rotation 90 on 9:16 gives scale 1 and fill.
  - `photosGetKenBurnsKeyframes`: two keyframes at 0 and the length, scales fill×1 and fill×1.12 on MEDIUM, alternating in and out, drift ≤ 0.03; MINIMAL has none.
  - `darkClipsAreLiftedAndFlatOnesGetContrast`: luma 0.2 gives exposure 0.375; 0.8 gives −0.24; contrast 0.05 gives +0.26; colour 0.1 gives saturation +0.1 (but not in MINIMAL); every clip has `builtin:<look>` at its strength.
  - `effectsFollowTheStyle`: GAMING puts GLITCH 0.35 only on accent clips; LIFESTYLE puts GLOW 0.2 on every clip; HIGH gives 0.455.
  - `musicGoesOnASoundLane`.
  - `clipsSoundOffMutesTheMainTrack`.
  - `clipsSoundOnLowersTheMusic`.
  - `titleShowsAtTheStart`.
  - `noTitleNoTextLane`.
  - `nameIsTheTitleOrTheFallback`.
  - `canvasFollowsSettingsAndAspect`.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:autoedit:test`. Expected: FAIL (the new rules are missing).
- [ ] **Step 3: Implement** the transitions and styling.
- [ ] **Step 4: Run the tests again.** Expected: PASS, with Task 6's tests still passing.
- [ ] **Step 5: Commit**: `git commit -m "feat(autoedit): planner adds centred transitions, framing, photo motion, colour, effects, music and title"`.

### Task 8: Frame sampler, media analyzer and analysis cache

**Files:**
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/analysis/SampleTimes.kt` (pure), tested by `SampleTimesTest.kt`.
- Create, under `core/media/src/main/kotlin/com/frameflow/studio/core/media/analysis/`:
  - `FrameSampler.kt`
  - `MediaAnalyzer.kt` (the interface, and `RetrieverMediaAnalyzer`)
  - `AnalysisCache.kt`
- Modify:
  - `core/media/build.gradle.kts`: `api(project(":core:autoedit"))`
  - `MediaDirectories`: add `analysis = cacheDir/analysis`
  - `MediaModule`: bind it
- Create: `core/testing/.../FakeMediaAnalyzer.kt`.
- Test: `core/media/src/test/.../analysis/AnalysisCacheTest.kt` (Robolectric) and `core/media/src/androidTest/.../device/AnalysisDeviceTest.kt`.

**Interfaces:**
- Consumes: `FrameMeasure`, `ShotBoundaries`, `MediaAnalysis` and `AnalysisSample` (Task 1); `PcmDecoder`; `MediaAsset`.
- Produces:
  - `data class SampleTime(atUs: Long, keyFrame: Boolean)`
  - `object SampleTimes`:
    - `fun choose(keyFramesUs: List<Long>, durationUs: Long): List<SampleTime>`, with at most 48 key frames, spread evenly, plus exact fills that keep gaps over 4 s to one every 2 s (at most 24)
    - `const val MAX_KEY_FRAMES = 48`
    - `const val MAX_EXTRA = 24`
    - `const val PARTNER_US = 120_000L`
  - `class FrameSampler @Inject constructor(@ApplicationContext context)`, with:
    - `fun keyFrameTimes(uri: String): List<Long>`, which reads sample flags with `MediaExtractor` and never sample data
    - `fun open(uri: String): FrameReader`
  - `interface FrameReader : Closeable`, with:
    - `fun keyFrame(atUs: Long, widthPx: Int): IntFrame?`
    - `fun exactFrame(atUs: Long, widthPx: Int): IntFrame?`
  - `class IntFrame(argb: IntArray, width: Int, height: Int)`: bitmaps are recycled at once.
  - `interface MediaAnalyzer`, with:
    - `suspend fun analyze(asset: MediaAsset): MediaAnalysis?`
    - `suspend fun analyzeAll(assets: List<MediaAsset>, onProgress: (done: Int, total: Int) -> Unit): Map<String, MediaAnalysis?>`
  - `class RetrieverMediaAnalyzer @Inject constructor(...)`:
    - It runs two items at a time and checks `ensureActive()` between frames.
    - Key frames are read at 160 px and partners at 64 px.
    - Motion compares both frames' luma, area-averaged to the partner's size.
    - The boundary series is key frames and partners.
    - Loudness is 250 ms RMS in dBFS for the first 10 minutes; a file without sound gets an empty list.
    - A photo is one decode at 160 px.
    - An unreadable file gives null.
  - `class AnalysisCache @Inject constructor(dirs: MediaDirectories)`:
    - `fun keyOf(asset: MediaAsset): String`, the SHA-256 of uri|size|duration|date
    - `get(key)` and `put(key, analysis)` (writes to a temporary file, then renames)
    - `sizeBytes()` and `clear()`
    - A version mismatch or a file that does not parse reads as null.

- [ ] **Step 1: Write the failing tests.**
  - `SampleTimesTest`:
    - `keyFramesAreKeptUpToTheBudget`: 100 key frames give 48, evenly spread, including the first.
    - `wideGapsAreFilledEveryTwoSeconds`: key frames at 0 and 10 s in a 10 s video add exact samples at 2, 4, 6 and 8 s.
    - `twoHourVideoStaysWithinTheBudget` (Review Focus 1): 7200 key frames give at most 72 samples.
    - `noKeyFramesStillSamplesTheVideo`: an empty list for 6 s gives exact samples at 0, 2 and 4 s.
  - `AnalysisCacheTest`:
    - `analysisRoundTrips`
    - `otherVersionReadsAsMissing`
    - `truncatedFileReadsAsMissing` (Review Focus 4)
    - `clearEmptiesTheCache`
    - `keyChangesWithSizeOrDate`
  - `AnalysisDeviceTest`:
    - `stepsVideoShowsItsColourChanges`: there are samples; at least 1 boundary; each in (0, 2 s) and within 0.6 s of 0.5, 1.0 or 1.5 s.
    - `turningTextureMovesMoreThanASolidColour`: mean motion is above 5× that of the solid red video's, plus 0.001.
    - `darkAndBrightFootageDifferInLuma`: solids 0xFF202020 and 0xFFE0E0E0 give luma < 0.2 and > 0.8.
    - `loudnessFollowsTheSound`: the steps video's windows are above −40 dBFS; `silent(steps)` has no loudness.
    - `photoHasOneStillSample`
    - `secondAnalysisComesFromTheCache`
    - `missingFileGivesNoAnalysis`
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:autoedit:test :core:media:testDebugUnitTest`. Expected: compile failure.
- [ ] **Step 3: Implement** `SampleTimes`, the sampler, the analyzer, the cache, the directory, the binding and the fake.
- [ ] **Step 4: Run the tests again.** Run: the same command, plus `./gradlew --offline -q :core:media:compileDebugAndroidTestKotlin`. Expected: PASS and compiled. Device tests run in CI after the push.
- [ ] **Step 5: Commit**: `git commit -m "feat(media): analyze videos and photos from sampled frames and sound, with a cache"`.

### Task 9: Scene cuts and the scene finder

**Files:**
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/analysis/SceneCuts.kt`, tested by `SceneCutsTest.kt`.
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/analysis/SceneFinder.kt` (the interface, and `RetrieverSceneFinder`), bound in `MediaModule`.
- Create: `core/testing/.../FakeSceneFinder.kt`.
- Test: `core/media/src/androidTest/.../device/SceneFinderDeviceTest.kt`.

**Interfaces:**
- Consumes: `FrameMeasure`, `ShotBoundaries` and `TimedFrame` (Task 1); `FrameSampler` and `FrameReader` (Task 8).
- Produces:
  - `fun interface FrameProbe { fun at(frameIndex: Long): FrameMetrics? }`
  - `object SceneCuts`:
    - `fun coarseTimes(fromUs: Long, toUs: Long, keyFramesUs: List<Long>): List<Long>`: key frames in the range, plus a point every 0.5 s; each time is paired later with a partner at +120 ms.
    - `fun find(series: List<TimedFrame>, fps: Double, probe: FrameProbe, onProgress: (Float) -> Unit, isActive: () -> Boolean): List<Long>`
      - Candidates use the `ShotBoundaries` threshold.
      - Each candidate is bisected on frame indices until the two frames are neighbours. The cut is the later frame's time, kept when the final distance is at least 0.6 × the candidate's.
      - The result is sorted and has no duplicates.
  - `interface SceneFinder { suspend fun find(asset: MediaAsset, fromUs: Long, toUs: Long, onProgress: (Float) -> Unit): List<Long> }`. It throws `IOException` when the file cannot be read; cancelling stops it.

- [ ] **Step 1: Write the failing tests.**
  - `SceneCutsTest`, with a fake 30 fps video: colour changes at frames 15, 30 and 45, and a gradual fade over frames 60–90.
    - `findsHardCutsToTheFrame`: exactly [500 000, 1 000 000, 1 500 000].
    - `gradualFadeIsNoCut`
    - `progressReachesOne`
    - `stopsWhenNoLongerActive`
    - `coarseTimesCoverTheRangeEveryHalfSecond`
  - `SceneFinderDeviceTest.stepsVideoCutsWithinOneFrame`: exactly 3 cuts, each within 33 334 µs of 0.5, 1.0 and 1.5 s.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:autoedit:test`. Expected: compile failure.
- [ ] **Step 3: Implement** `SceneCuts`, `RetrieverSceneFinder` (frames at 64 px, exact frames for the probe), the binding and the fake.
- [ ] **Step 4: Run the tests again.** Run: `./gradlew --offline -q :core:autoedit:test :core:media:compileDebugAndroidTestKotlin`. Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(media): frame-accurate scene finder by bisection"`.

### Task 10: Music library, `ff-music:` media and music beats

**Files:**
- Modify:
  - `core/model/.../OwnedMedia.kt`: `MUSIC`, `musicUri`, `musicId`
  - `core/data/.../project/ProjectFileCodec.kt`: `ff-music:` must be AUDIO with a valid id
  - `MediaDirectories`: `music = filesDir/music`
  - `MediaLocator`: resolves `ff-music:`
  - The editor's `isReadable` (`EditorViewModel`), and every other `OwnedMedia.soundId(` call that renders a missing sound (grep it): a missing track is rendered again.
- Create, under `core/media/src/main/kotlin/com/frameflow/studio/core/media/audio/`:
  - `MusicFiles.kt`
  - `MusicLibrary.kt` (the interface, and `SynthMusicLibrary`)
  - `MusicBeats.kt` (the interface, and `DecodingMusicBeats`)
- Create: the fakes `FakeMusicLibrary` and `FakeMusicBeats` in `core:testing`.
- Test:
  - `OwnedMediaTest` (core:model): `musicUriRoundTrips` and `musicIdRejectsBadNames`
  - `ProjectFileCodecTest`: `musicMediaMustBeAudio`
  - `MediaLocatorTest`: `musicResolvesToItsFile`
  - `MusicFilesTest` (Robolectric): `leftoverPartFileIsReplaced` (Review Focus 4) and `olderVersionsAreDeleted`
  - device: `MusicDeviceTest` and `AutoEditDeviceTest`

**Interfaces:**
- Consumes: `MusicTrack`, `ScoreRenderer`, `OnsetEnvelopeBuilder` and `BeatTracker` (Tasks 2–4); `AacFileWriter(output, sampleRate, channels, bitrate)`; `PcmDecoder.decode(uri, fromUs, toUs, sink)`.
- Produces:
  - `OwnedMedia.MUSIC = "ff-music:"`, `musicUri(id): String`, `musicId(uri): String?`
  - `object MusicFiles`:
    - `fun file(dir: File, track: MusicTrack): File = File(dir, "${track.id}-v${track.version}.m4a")`
    - `fun prepare(dir: File, track: MusicTrack)`: removes leftover `.part` files and older versions.
  - `interface MusicLibrary`:
    - `val tracks: List<MusicTrack>`
    - `fun isReady(track): Boolean`
    - `suspend fun ensure(track: MusicTrack): File`, with one render per track at a time: 48 kHz stereo at 192 kbit/s, written to `.part` and then renamed
    - `fun asset(track: MusicTrack, id: String, nowMillis: Long): MediaAsset`: AUDIO, `audio/mp4`, `durationUs = track.durationUs`, `hasAudio = true`, display name = title
    - `fun sizeBytes(): Long`
  - `interface MusicBeats { suspend fun grid(asset: MediaAsset): BeatGrid? }`:
    - It reads the first 4 minutes, mixes them to mono and decimates by the whole factor nearest 22 050 Hz from above (pairs averaged).
    - The envelope is streamed.
    - The result is cached at `dirs.analysis/beats-<sha>.json`, keyed by uri, size and duration.
    - It returns null when the file cannot be decoded.

- [ ] **Step 1: Write the failing tests.**
  - The unit tests listed above.
  - `MusicDeviceTest`:
    - `libraryRendersAPlayableTrack`: OPEN_ROAD gives `audio/mp4a-latm`, 48 kHz, 2 channels, a duration within 50 ms of the track's; a second `ensure` leaves `lastModified` alone.
    - `musicBeatsFindTheLibraryTempo`: within ±2% of 104, not weak.
    - `locatorResolvesMusic`
  - `AutoEditDeviceTest.threeClipsBecomeAnEdit`:
    - The steps video, solid red and the turning texture.
    - `RetrieverMediaAnalyzer`, then `AutoEditPlanner` (TRAVEL, Auto, OPEN_ROAD).
    - Export with the same engine `ExportDeviceTest` uses.
    - The output has video and audio, a duration within 100 ms of the plan's, and a decodable first frame.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:model:test :core:data:testDebugUnitTest :core:media:testDebugUnitTest`. Expected: compile failure.
- [ ] **Step 3: Implement** the files and the wiring above.
- [ ] **Step 4: Run the tests again.** Run: the same command, plus `:feature:editor:testDebugUnitTest :core:media:compileDebugAndroidTestKotlin`. Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(media): built-in music library rendered on the phone, and beats of the person's music"`.

### Task 11: Saving a generated project

**Files:**
- Modify:
  - `core/data/.../ProjectRepository.kt` (interface and `DefaultProjectRepository`)
  - `core/data/.../ImportMediaUseCase.kt`
  - `core/testing/.../FakeProjectRepository.kt`
- Test: `DefaultProjectRepositoryTest` and `ImportMediaUseCaseTest`.

**Interfaces:**
- Produces:
  - `ProjectRepository.createProject(document: ProjectDocument): String`:
    - The project gets a new id, with created = updated = now.
    - It writes the store, takes the `"created"` snapshot and upserts the row under the id's lock.
    - Track, clip and text ids are kept.
  - `ImportMediaUseCase.saveGenerated(document: ProjectDocument): String`: creates the project, then a thumbnail of the first main clip's asset at its `sourceStartUs`.

- [ ] **Step 1: Write the failing tests.**
  - `createdDocumentKeepsItsTimelineWithANewId`: a hand-made document with MAIN, AUDIO and TEXT tracks, a transition and keyframes reads back equal, except for its id and times, and is listed.
  - `generatedProjectGetsAThumbnail`.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:data:testDebugUnitTest`. Expected: compile failure.
- [ ] **Step 3: Implement** both methods and the fake.
- [ ] **Step 4: Run the tests again.** Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(data): save a whole generated document as a new project"`.

### Task 12: Auto Edit view model

**Files:**
- Create: `feature/autoedit/build.gradle.kts` (`frameflow.android.feature`, media3-ui-compose, activity-compose); `settings.gradle.kts` includes it; `app/build.gradle.kts` depends on it.
- Create, under `feature/autoedit/src/main/kotlin/com/frameflow/studio/feature/autoedit/`:
  - `AutoEditViewModel.kt`
  - `AutoEditUiState.kt`
  - `navigation/AutoEditNavigation.kt`
- Test: `AutoEditViewModelTest.kt`, plus a rig like `EditorTestRig`'s, for `CompositionFactory(BuiltInLutSource(), locator, texts)`.

**Interfaces:**
- Consumes:
  - `MediaProbe`, `MediaAnalyzer`, `MusicLibrary`, `MusicBeats`
  - `CompositionFactory`, `PreviewPlayer.Factory`
  - `ImportMediaUseCase.saveGenerated`, `SettingsRepository`, `IdGenerator`, `Clock`
  - `AutoEditPlanner` and the options
- Produces:
  - `@Serializable data class AutoEditRoute(val uris: List<String>, val dates: List<Long>)`, where 0 means the date is unknown
  - `fun NavController.navigateToAutoEdit(uris: List<String>, dates: List<Long>, builder: NavOptionsBuilder.() -> Unit = {})`
  - `const val AUTO_EDIT_MUSIC_RESULT = "auto_edit_music_result"`, an `ArrayList<String>` of [uri, name]
  - `fun NavGraphBuilder.autoEditScreen(onBack: () -> Unit, onOpenEditor: (String) -> Unit, onOpenExport: (String) -> Unit, onPickMusic: () -> Unit)`; the screen arrives in Task 13
  - `sealed interface AutoEditStage { data class Looking(done: Int, total: Int); data object Ready; data object NothingReadable }`
  - `enum class MusicStatus { NONE, PREPARING, FINDING_BEAT, READY, FAILED }`
  - `data class PlanSummary(durationUs: Long, clips: Int, leftOut: Int)`
  - `data class AutoEditUiState(stage, options: AutoEditOptions, music: MusicChoice, musicName: String?, aspect: AspectChoice, originalSound: Boolean, musicStatus: MusicStatus, summary: PlanSummary?, weakBeat: Boolean, isPlaying: Boolean, positionUs: Long, durationUs: Long, saving: Boolean)`
  - `sealed interface AutoEditEffect { OpenEditor(projectId); OpenExport(projectId); PickMusic; ShowMessage(AutoEditMessage) }`
  - `enum class AutoEditMessage { MUSIC_FAILED, SAVE_FAILED }`
  - `class AutoEditViewModel`:
    - `val uiState`, `val effects`, `val player: StateFlow<Player?>`
    - `selectStyle(style)`, `setDuration(seconds: Int?)`, `setMusic(choice)`, `pickFromPhone()`, `onMusicPicked(uri: String, name: String)`
    - `setAspect(choice)`, `setTransitions(set)`, `setIntensity(level)`, `setOriginalSound(on)`, `setOrder(order)`, `setTitle(text)` (cut at 60)
    - `shuffle()`, `togglePlay()`, `seekTo(us)`
    - `edit(fallbackName: String)`, `export(fallbackName: String)`
- Behaviour:
  - Probe all items (at most 4 at a time), give them new asset ids, and copy the route's dates.
  - Failures count as unreadable: they are added to the summary's left-out count.
  - Analyse with honest progress.
  - Music:
    - A library track: PREPARING, then `ensure`; its grid is `beatGrid()` and its start is 0.
    - Phone music: probe it, then FINDING_BEAT; its start is the first beat.
    - A failure: FAILED, the plan goes on without music and says so once.
  - Every change re-plans. Previous jobs are cancelled; only the latest result builds a composition and calls `setComposition(c, 0)`, then `play()`.
  - The options are kept in `SavedStateHandle` as JSON.
  - `edit` and `export` write `plan.document.copy(name = title.ifBlank { fallbackName })` through `saveGenerated`.
  - The player is released in `onCleared`.

- [ ] **Step 1: Write the failing tests** in `AutoEditViewModelTest`.
  - `looksThroughTheMediaWithHonestProgress`: Looking(0, 3) → Looking(3, 3) → Ready.
  - `unreadableItemsAreCountedAndTheRestPlanned`.
  - `nothingReadableSaysSo`.
  - `readyPlanPlaysFromTheStart`.
  - `changingTheStyleRebuildsThePlanAndItsMusic`: GAMING gives neon-rush and sound on.
  - `libraryMusicIsPreparedFirst`.
  - `phoneMusicFindsItsBeat`, and a weak grid gives `weakBeat`.
  - `musicThatFailsFallsBackToNone`.
  - `shuffleUsesTheNextSeed`.
  - `editSavesWithTheFallbackNameAndOpensTheEditor`.
  - `exportSavesAndOpensExport`.
  - `optionsSurviveProcessDeath`.
  - `datesFromTheGalleryOrderByDate`.
  - `onlyTheLatestChoiceReachesThePlayer` (Review Focus 5): two style changes while `ensure` is suspended leave the player's last composition built from the second style.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :feature:autoedit:testDebugUnitTest`. Expected: compile failure.
- [ ] **Step 3: Implement** the module, the view model, the state and the navigation, with a placeholder screen: an empty `AutoEditScreen` composable that Task 13 replaces.
- [ ] **Step 4: Run the tests again.** Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(autoedit): view model analyses, plans, previews and saves Auto Edit"`.

### Task 13: Auto Edit screen and option sheets

**Files:**
- Create, under `feature/autoedit/src/main/kotlin/com/frameflow/studio/feature/autoedit/`:
  - `AutoEditScreen.kt`
  - `AutoEditPreview.kt`
  - `AutoEditOptionsList.kt`
  - `AutoEditSheets.kt`
  - `AutoEditText.kt` (style labels, choice labels)
  - `res/values/strings.xml`
- Test: `AutoEditScreenTest.kt` (Robolectric Compose).

**Interfaces:**
- Consumes: Task 12's state, effects and actions.
- Produces:
  - `@Composable internal fun AutoEditContent(state, player: Player?, actions: AutoEditActions)`, where `AutoEditActions` is a data class of lambdas.
  - Test tags:
    - `auto_edit_progress`, `auto_edit_cancel`, `auto_edit_preview`, `auto_edit_seek`, `auto_edit_shuffle`
    - `style_<name>`, and `option_duration|music|aspect|transitions|intensity|sound|order|title`
    - `auto_edit_edit`, `auto_edit_export`
- Layout: design §7. The preview is a `ContentFrame` in the canvas aspect; tapping it plays or pauses.
- Copy:
  - "Looking through your media · %1$d of %2$d"
  - Summary: "%1$s · %2$d clips · %3$d left out"; the left-out part is omitted at 0.
  - "Preparing music…" and "Finding the beat…"
  - "This song has no steady beat, so cuts follow the style"
  - "None of these files can be read" with Back
  - "The music couldn't be prepared, so this edit has none"
  - "From your phone…"
  - Durations: "Auto · %s", "15 s", "30 s", "45 s", "60 s"
  - Rows: Duration, Music, Aspect, Transitions, Intensity, Original sound, Order, Title
  - Buttons: Edit, Export
  - The fallback name is "<style label> · <medium date>".
- Sheets use `FfSheet` with one row per choice. The Music sheet lists the 12 library tracks, "From your phone…" and None (not for Music Sync).

- [ ] **Step 1: Write the failing tests** in `AutoEditScreenTest`.
  - `lookingShowsProgressAndCancel`.
  - `readyShowsTheSummaryAndTheRows`.
  - `tappingAStyleSelectsIt`.
  - `durationSheetOffersAutoAndLengths`.
  - `musicSheetListsTracksPhoneAndNone`, with None missing for Music Sync.
  - `titleStopsAtSixtyCharacters`.
  - `editAndExportWaitForThePlan`.
  - `nothingReadableOffersBack`.
  - `weakBeatIsExplained`.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :feature:autoedit:testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** the screen.
- [ ] **Step 4: Run the tests again.** Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(autoedit): Auto Edit screen with live preview, styles and option sheets"`.

### Task 14: Gallery AUTO_EDIT, navigation and Home's Auto Edit

**Files:**
- Modify:
  - `feature/gallery/.../GalleryMode.kt`: AUTO_EDIT, with videos and photos, max 50, confirm label "Next"
  - `GalleryViewModel` and `GalleryEffect`: `Picked(uris: List<String>, dates: List<Long>)`
  - `navigation/GalleryNavigation.kt`: `onPicked(mode, uris, dates)`
  - `feature/home/.../HomeTool.kt`: AUTO_EDIT available
  - `app/.../FrameflowNavHost.kt`: `galleryModeFor` and the Auto Edit routes
- Test: `GalleryViewModelTest`, `HomeViewModelTest` or `HomeScreenTest`.

**Interfaces:**
- Consumes: `AutoEditRoute`, `navigateToAutoEdit` and `autoEditScreen` (Task 12).
- Produces:
  - `GalleryMode.AUTO_EDIT`
  - `GalleryEffect.Picked(uris, dates)`: COMPRESS passes one; AUTO_EDIT passes the selection in order, with dates (0 when unknown) and no import.
  - NavHost:
    - Picked AUTO_EDIT → `navigateToAutoEdit(uris, dates) { popUpTo<GalleryRoute> { inclusive = true } }`
    - `onOpenEditor` → `navigateToEditor(id) { popUpTo<AutoEditRoute> { inclusive = true } }`
    - `onOpenExport` → the same, then `navigateToExport(id)`
  - `HomeTool.AUTO_EDIT` opens the gallery in AUTO_EDIT mode.

- [ ] **Step 1: Write the failing tests.**
  - `autoEditHandsOverThePickedMediaInOrder`.
  - `autoEditTakesBothKindsUpToFifty`.
  - `compressStillHandsOverOneFile`.
  - `autoEditToolOpensTheGallery`: the tool is available and shows no "coming" message.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :feature:gallery:testDebugUnitTest :feature:home:testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** the mode, the effect, the wiring and the Home tool.
- [ ] **Step 4: Run the tests again.** Run: the same command, plus `:app:testDebugUnitTest :app:assemblePreview`. Expected: PASS and built.
- [ ] **Step 5: Commit**: `git commit -m "feat: Auto Edit from Home through the gallery"`.

### Task 15: Music picker Library tab and hand-back mode; library tracks in the editor

**Files:**
- Modify:
  - `feature/gallery/.../navigation/MusicNavigation.kt`: `MusicRoute(projectId: String? = null, relinkAssetId: String? = null)`, where null means hand back
  - `MusicPickerViewModel`, `MusicPickerScreen`: Phone and Library tabs
  - `FrameflowNavHost`: the result goes to `AUTO_EDIT_MUSIC_RESULT` in hand-back mode, and Auto Edit's `onPickMusic` opens the picker
  - `EditorViewModel.onAudioPicked`: `ff-music:` ensures the track, then adds `music.asset(track, ids.newId(), now)` through the phone-music path
  - `feature/autoedit` screen: reads its result key
- Test: `MusicPickerViewModelTest`, `MusicPickerScreenTest`, `EditorViewModelTest`, `AutoEditViewModelTest`.

**Interfaces:**
- Consumes: `MusicLibrary` (Task 10) and `AUTO_EDIT_MUSIC_RESULT` (Task 12).
- Produces:
  - `musicScreen(onClose, onPicked: (uri: String, name: String, relinkAssetId: String?, handBack: Boolean) -> Unit)`
  - Library rows: title, "%1$d BPM · %2$s", and a preview button with a preparing state while `ensure` runs. A row tap picks `ff-music:<id>`.

- [ ] **Step 1: Write the failing tests.**
  - `libraryListsTwelveTracks`.
  - `previewRendersThenPlays`.
  - `pickingALibraryTrackHandsBackItsUri`.
  - `libraryTabShowsTracks`.
  - `libraryMusicGoesOnASoundLane` (editor).
  - `phoneSongPickedForAutoEditBecomesItsMusic`.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :feature:gallery:testDebugUnitTest :feature:editor:testDebugUnitTest :feature:autoedit:testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** the tab, the hand-back mode and the editor handling.
- [ ] **Step 4: Run the tests again.** Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat: built-in music library in the music picker, handed back to Auto Edit"`.

### Task 16: Editor Scenes tool and quick Scenes

**Files:**
- Modify:
  - `core/model/.../ClipEdits.kt`:
    - `fun ProjectDocument.splitClipAtAll(clipId: String, timesUs: List<Long>, newIds: List<String>, nowMillis: Long): ProjectDocument`
    - `fun Clip.sceneSplitTimes(sourceCutsUs: List<Long>): List<Long>`: maps through the speed, drops cuts within 0.5 s of the ends or of each other, gives timeline times
  - `feature/editor/.../EditorToolbar.kt`: `Tool.SCENES` (icon `FfIcons.SceneDetection`) for online main videos of at least 1 s
  - `work/EditorWork.kt`: `FindingScenes(progress: Float)`
  - `work/WorkDialogs.kt`: "Finding scenes… %d%%" with Cancel
  - `EditorViewModel`: `findScenes()`, `cancelWork()` (or extend cancel to scenes), and the messages `ScenesSplit(count)`, `NoScenes` and `ScenesFailed`
  - `navigation/EditorNavigation.kt`: `EditorStartTool.SCENES`
  - `GalleryMode.QUICK_SCENES`: videos, max 1, creates a project like QUICK_TRIM
  - `FrameflowNavHost.startToolFor`
- Test: `ClipEditsTest`, `EditorViewModelTest`, `WorkDialogsTest` (or the editor screen test), `GalleryViewModelTest`.

**Interfaces:**
- Consumes: `SceneFinder` and `FakeSceneFinder` (Task 9), and the editor's `startWork`.
- Produces: `EditorStartTool.SCENES` and `GalleryMode.QUICK_SCENES`. Copy:
  - "Split into %d scenes"
  - "No scene changes found in this clip"
  - "Couldn't look through this clip"

- [ ] **Step 1: Write the failing tests.**
  - `splittingAtManyTimesIsOneEdit`.
  - `sceneTimesMapThroughSpeedAndDropNearCuts`.
  - `scenesSplitTheClipAsOneUndoStep`: one undo restores the single clip.
  - `noScenesSaysSo`.
  - `cancellingScenesChangesNothing`.
  - `scenesToolOnlyForLongOnlineVideos`.
  - `quickScenesStartsFindingAtOnce`.
  - `findingScenesShowsProgressAndCancel`.
  - `quickScenesTakesOneVideo`.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:model:test :feature:editor:testDebugUnitTest :feature:gallery:testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** the edits, the tool, the work state, the start tool and the mode.
- [ ] **Step 4: Run the tests again.** Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(editor): Scenes splits a clip at its frame-accurate cuts"`.

### Task 17: AI Studio statuses and taps; storage rows

**Files:**
- Modify:
  - `core/data/.../AiCatalogRepository.kt`: `implemented = setOf(AUTO_EDIT, SCENE_DETECTION)`
  - `feature/aistudio/.../AiStudioScreen.kt` and its navigation: `aiStudioScreen(onOpenFeature: (AiFeatureId) -> Unit)`; available rows with a destination are clickable
  - descriptions in `strings.xml`
  - `FrameflowNavHost`: AUTO_EDIT → gallery AUTO_EDIT; SCENE_DETECTION → gallery QUICK_SCENES
  - `feature/settings` storage: rows "Media analysis" (size, with Clear) and "Built-in music" (size)
- Test: `AiCatalogRepositoryTest`, `AiStudioScreenTest`, `StorageViewModelTest`, `StorageScreenTest`.

**Interfaces:**
- Consumes: `AnalysisCache.sizeBytes`/`clear` (Task 8) and `MusicLibrary.sizeBytes` (Task 10).
- Produces:
  - Scene detection description: "Finds the cuts in a video by comparing its frames, on your phone."
  - Auto Edit description: "Picks the best moments and cuts them to music, on your phone."

- [ ] **Step 1: Write the failing tests.**
  - `autoEditAndSceneDetectionAreAvailable`.
  - `availableRowsOpenTheirFeature`.
  - `otherRowsAreNotTappable`.
  - `analysisCacheCanBeCleared`.
  - `musicLibrarySizeIsShown`.
- [ ] **Step 2: Run the tests and watch them fail.** Run: `./gradlew --offline -q :core:data:testDebugUnitTest :feature:aistudio:testDebugUnitTest :feature:settings:testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** the statuses, the taps and the storage rows.
- [ ] **Step 4: Run the tests again.** Expected: PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat: Auto Edit and Scene detection available in AI Studio; analysis and music in Storage"`.

### Task 18: Translations, docs, version 0.5.0, verification and release

**Files:**
- Modify: every new string's `values-ms` and `values-in` files; `README.md` (Phase 5 Part A); the design doc (an "As built" section with this plan's rulings); `app/build.gradle.kts` (`versionName = "0.5.0"`).

- [ ] **Step 1: Translate and check parity.** Run: `python3 -I /tmp/claude-0/s/682890313454/scratchpad/parity.py /home/user/Aplikasi-Editor | grep problems`. Expected: `0 problems`.
- [ ] **Step 2: Run the full suite.** Run: `./gradlew --offline -q :core:model:test :core:common:test :core:autoedit:test testDebugUnitTest :app:assemblePreview --continue`. Expected: exit 0; per-module results with 0 failures.
- [ ] **Step 3: Run lint.** Run: `./gradlew --offline -q lintDebug`. Expected: no issue beyond the baseline (app 8, designsystem 2), with new modules at 0.
- [ ] **Step 4: Check the version.** Run: `aapt2 dump badging app/build/outputs/apk/preview/app-preview.apk | head -1`. Expected: `versionName='0.5.0'`.
- [ ] **Step 5: Commit and push**: `git commit -m "chore: translations, docs and version 0.5.0"` and `git push -u origin claude/blissful-franklin-lljftr`.
- [ ] **Step 6: Check CI.** Expected: the build and media-tests jobs both succeed (all device classes, including Analysis, SceneFinder, Music and AutoEdit). One `preview-latest` release holds `FRAMEFLOW-Studio-0.5.0-build<N>.apk`.
