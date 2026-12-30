# FRAMEFLOW Studio — Phase 8 Part A (AI Auto Edit, release 1.1.0) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the rule-based Auto Edit with one made entirely by AI, and ship it as 1.1.0. The work has five parts:
- The phone prepares small labelled pictures of the clips and their sound, and writes one request.
- Gemini (the person's own key) answers with the whole edit as JSON. On phones that have it, Gemini Nano answers instead, in two steps, without sound.
- The answer is checked, rule by rule, and built into an ordinary editable project.
- Auto Edit's screens become Setup → Working → Result. A "needs AI" sheet comes before the gallery when no AI is available.
- Settings, AI Studio, the docs and the store listing follow. The old planner goes; templates keep working without AI.

**Architecture:**
- `core:model`: the new engine `AiEngine.GEMINI_NANO`, the capability `AiCapability.AUTO_EDIT` and the consent use `CloudUse`.
- `core:autoedit` (pure JVM), new package `ai/`: everything decided without Android. That is the choices, the picture and sound plans, the prompt and schema, reading and checking answers, and building the project. The inputs templates share move to `plan/PlanInputs.kt` and `plan/MusicChoice.kt`.
- `core:media`: writing pictures (JPEG) and sound (AAC in ADTS).
- `core:ai`: the Gemini edit client and model choice, Gemini Nano, the Auto Edit cache, and the runner that ties them together.
- `feature:autoedit`: the new view model and screens; `feature:settings`: the rows; `app`: the gate and the entry points.

**Tech Stack:**
- Unchanged: Kotlin 2.4.21, AGP 9.5.3, Hilt 2.61, Compose BOM 2026.12.00, Media3 1.11.1, OkHttp 5.5.1 (mockwebserver3 in tests), kotlinx.serialization, DataStore 1.3.0, JUnit 4.13.2, Robolectric 4.18.1, Turbine.
- New: `com.google.mlkit:genai-prompt:1.0.0` (the Gemini Nano Prompt API), in `core:ai` only.

**Spec:** `docs/superpowers/specs/2026-12-30-frameflow-phase8a-ai-auto-edit-design.md`, sections 1–17 and rulings R1–R24. The brief is `docs/superpowers/specs/2026-12-21-frameflow-product-brief.md`. Earlier phases' decision records are `docs/superpowers/plans/*-decisions.md`.

Every command runs from `/home/user/Aplikasi-Editor` after `export ANDROID_HOME=/opt/android-sdk`.
- `./gradlew --offline -q` prints nothing when it passes, so "PASS" below means exit 0 with no failure printed.
- New libraries need one online run (drop `--offline`) the first time they are resolved.
- Before a test run, delete stale results: `find . -path '*/build/test-results/*' -name '*.xml' -delete`.
- On "No cached version", run `rm -rf .gradle/configuration-cache` and repeat.
- `$SP` is `/tmp/claude-0/s/682890313454/scratchpad`. Commit messages are written there and committed with `git commit -F $SP/msg-tN.txt`, ending with the two trailer lines below.

**Device tests.** This container has no emulator.
- A device-test step's local check is that it compiles: `:core:media:assembleDebugAndroidTest`, `:core:ai:assembleDebugAndroidTest` or `:app:assembleDebugAndroidTest`.
- Its RED and GREEN are read from the CI job logs after the push in Task 17, with `gh api repos/sam23-zy/Aplikasi-Editor/actions/runs?per_page=5`, `…/runs/<id>/jobs` and `…/actions/jobs/<id>/logs`.
- Read a run's logs before the next push's `build` job finishes, because that job deletes older completed runs.

## Global Constraints

- **The brief:** "a real, working app; no button that does nothing; no fake progress, exports or AI." "Never pretend an AI feature works when its model or API is not connected." "If a feature requires an external API or AI model, implement the integration architecture and clearly handle unavailable services."
- **Option (a), AI only:** no edit is ever made by rules when the AI is missing or fails. "None of these makes an edit by any other means." (§4.6)
- **The owner:**
  - "the preview is published as a plain `.apk` (never a zip)";
  - "one release (`preview-latest`) and one Actions run are kept";
  - "reports are in Malay";
  - "nothing goes to `main` without the owner's explicit yes".
- **Target API:** `targetSdk` 36, `compileSdk` 37, `minSdk` 26.
- **The toolchain stays as it is.** Only `genai-prompt` 1.0.0 is added.
- **Keys:** cloud keys are the person's own, entered in the app and kept in the Keystore vault. They never appear in logs, errors, projects or the UI. No key or secret goes into code, environment variables or the repository.
- **Logs:** "only counts, sizes and timings: never pictures, prompts, answers or texts" (§10). The log tag is `FfAutoEdit`.
- **Never sent:** "file names, dates, places, metadata, whole videos, or the project" (§5.5).
- **Numbers in prompts and labels** use `Locale.ROOT` (P18). Numbers on screen follow the app's language.
- **Strings:**
  - every new string in English, Indonesian (`in`) and Malay (`ms`); old strings removed;
  - ms and in plurals have only `quantity="other"`;
  - Indonesian uses "Anda";
  - apostrophes are escaped as `\'`.
- **Translation parity:** 0 problems, checked with `timeout 100 python3 -I $SP/parity.py /home/user/Aplikasi-Editor | grep -v "^  " | tail -3`.
- **Lint** at or under the baseline: app ≤ 6, designsystem 2, others 0.
- **Skips:** "Device tests skip only where Phase 6 allowed it (a model the phone does not have), and each skip says why in the log."
- **Numbers from CI:** "emulator timings are reported as emulator timings, never as phone timings."
- **Personal details:** the user's personal details never go into the repository, the privacy policy or a report destination.
- **The store listing** promises nothing a phone may not do: AI Auto Edit lines say "with your own Gemini key, or Gemini Nano where your phone supports it". `StoreListingTest` stays green.
- **Git:**
  - work and push only on `claude/blissful-franklin-lljftr`;
  - commits end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` and `Claude-Session: https://claude.ai/code/session_01Q19pqziPdbZtws4U6Zou38`;
  - no assistant model names in code, docs or commits. Gemini model names in test data are product data and are fine.

## Plan rulings

These decide what the spec leaves open or gets wrong. Ledger each one as given when its task runs.

| # | Ruling | Why | Cost if wrong |
|---|---|---|---|
| P1 | A feature's on-phone side counts toward its place only when its engine is not `UNAVAILABLE`. | §12 wants Auto Edit to read CLOUD without Nano, and one rule is simpler than a special case. | Captions and Speech to text read CLOUD instead of BOTH on phones without on-device speech, which is true. |
| P2 | A shot change adds a picture at the change unless one already lies in [change, change + spacing/2). | §5.1's "unless one is within half a spacing" can never add one: every moment is within spacing/2 of a regular picture. | Up to one extra picture per shot change, still thinned to the cap of 240. |
| P3 | `maxOutputTokens` is 32,768, not §6.4's 8,192, or the model's own `outputTokenLimit` from the model list when that is lower. | Gemini counts thinking tokens against the cap; a small cap gives an empty answer with MAX_TOKENS. A model with a lower limit would refuse a larger cap. The schema still bounds the answer. | More tokens are used when the model thinks a lot. |
| P4 | Gemini Nano plans in short lines (`NanoLines`), not JSON: 256 output tokens for the plan, 64 for each picture, at most 12 moments. A plan cut short keeps its complete lines. | The Prompt API advises against output over 256 tokens; JSON would not fit. | Nano edits have at most 12 moments. |
| P5 | Nano sees max(40, item count) pictures. | The gallery allows 50 items, and every item must be seen at least once. | Up to 10 more picture calls on Nano. |
| P6 | §7 rule 6 (length) and rule 11 (never silent) are applied in the builder, after packing and after the music is ready or has failed. | Only then are the real length and the sound known. | None. |
| P7 | A repeat is an overlap with an earlier kept segment of the same clip of more than half of the shorter segment. A photo used twice is dropped the second time. | It also catches a short segment inside a long one. | Some deliberate repeats are dropped. |
| P8 | A video segment without `end` is dropped; one without `start` starts at 0. | An end can't be guessed; a start of 0 is the natural reading. | None. |
| P9 | `Scoring` and `Footage` stay, because `TemplateBuilder` uses them. Only their use by the old planner goes. | §13 lists `Scoring` as going, but templates must keep working. | None. |
| P10 | Reading Gemini's model list asks no consent and is never counted (`CloudUse.MODEL_LIST`). | Only the key is sent; it is what Veo's model list already does. | None. |
| P11 | `cacheDir/auto-edit/inputs/` holds each run's pictures and sound, deleted after every run and swept at start-up. `cacheDir/auto-edit/answers/` holds answers, swept at start-up when older than a day. | `cacheDir/tmp` is cleared at every start-up, which would lose the answer a restart rebuilds from. | None. |
| P12 | The request body is one-shot (`isOneShot = true`). | OkHttp then never resends a request on its own (R6). | None. |
| P13 | A clip's sound that doesn't fit in the 30 minutes is skipped, and later clips that still fit are sent. | More clips are heard. | None. |
| P14 | A segment's text starts 0.2 s into the segment and lasts max(segment − 0.4 s, 0.8 s). | It is §8's rule, stated once. | None. |
| P15 | An unknown frame rate counts as under 50 fps. | Half speed would stutter on low-rate footage. | Slow motion of unknown high-rate footage plays at 0.75×. |
| P16 | An edit longer than 110% of the chosen length is trimmed to the chosen length. | §7 rule 6 says "trimmed from the end" but not to what; the chosen length is what was asked. | None. |
| P17 | The gate is a dialog destination before the gallery (`AutoEditStartRoute`). AI Studio's Auto Edit row goes through it whether it is Available or Requires API. AI Studio's `onOpenAiProviders` gains the feature as a parameter. | One gate for both entry points (R14). | None. |
| P18 | Labels and numbers in prompts use `Locale.ROOT`. | Malay and Indonesian phones would otherwise write "12,0". | None. |

## Review Focus

1. **A phone set to a language that writes decimals with a comma** (Indonesian; also many others). Labels such as "[clip 3 · 12.0 s]" and every number in a prompt must use a dot, and Gemini Nano's "3,5" must still read as 3.5. Task 4 tests this: `labelsUseADotWhateverTheLocale`. Task 5 tests this: `nanoCommaDecimalsAreRead`.
2. **Portrait videos stored on their side** (1920 × 1080 with a rotation of 90). The pictures must be upright and the prompt must say the upright shape. The focus point must be read in the upright frame, or the edit frames the wrong part of every portrait clip. Task 4 tests this: `clipFactsAreUprightAndNeverNameTheFile`. Task 7 tests this: `focusUsesTheUprightFrame`. Task 8 tests this on a device: `portraitVideoPictureIsUpright`.
3. **Loosely written answers:** fenced JSON, numbers and clips written as text ("clip 3", "1.5", "4s"), speeds such as "0.5x", and "true" or "yes" for sound. They must be read, not refused as unusable. Task 5 tests this: `numbersWrittenAsTextAreRead`.
4. **The music the AI chose fails to prepare** (the phone can't make the track, or a file is gone). The edit must still be built, keep the clips' own sound, and say so. It must never come out silent or fail. Task 7 tests this: `musicThatFailedToPrepareLeavesTheClipsSound`. Task 13 tests this: `musicThatFailsBuildsWithoutItAndKeepsSound`.
5. **Footage with an unknown or low frame rate, and photos given a speed.** Half speed is only for footage at 50 fps or more; unknown counts as low. A photo's speed is ignored, never shortening or lengthening it. Task 6 tests this: `halfSpeedNeedsFiftyFrames` and `photosIgnoreSpeed`.

---

### Task 1: Auto Edit in the AI model, the catalogue and AI Studio

**Files:**
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/ai/AiFeature.kt`
- Modify: `core/data/src/main/kotlin/com/frameflow/studio/core/data/ai/AiCatalogRepository.kt`
- Modify: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/engine/DefaultAiEngines.kt`, `EngineInstaller.kt` and every exhaustive `when` over `AiEngine` or `AiCapability` the compiler names
- Modify: `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeAiEngines.kt`, `FakeEngineInstaller.kt`
- Modify: `feature/aistudio/src/main/res/values/strings.xml`, `values-in/strings.xml`, `values-ms/strings.xml` (`ai_feature_auto_edit_description`)
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/AiStatusTest.kt`, `core/data/src/test/kotlin/com/frameflow/studio/core/data/ai/AiCatalogRepositoryTest.kt`, `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/engine/DefaultAiEnginesTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class AiEngine { ANALYSIS, SUBJECTS, FACES, SPEECH, VOICES, GEMINI_NANO }
  enum class AiCapability(val provider: AiProviderId) { /* existing five */ AUTO_EDIT(AiProviderId.GEMINI) }
  // AiFeatureId.AUTO_EDIT(AiCategory.VIDEO, onDevice = AiEngine.GEMINI_NANO, cloud = AiCapability.AUTO_EDIT, targetPhase = 8)
  ```
- `AiCatalogRepository`:
  - the place is `id.placeWith(builtOnDevice = onDevice && engineState != null && engineState != EngineState.UNAVAILABLE, builtCloud = cloud)` (P1);
  - `AUTO_EDIT` joins `BUILT_CLOUD` and stays in `BUILT_ON_DEVICE`.
- `DefaultAiEngines` reports `GEMINI_NANO` as `EngineStatus(UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)`, and the installer's `install(GEMINI_NANO)` returns that status, until Task 11 wires the real model.
- `FakeAiEngines` and `FakeEngineInstaller` have a `GEMINI_NANO` entry, `UNAVAILABLE` by default.
- The description string becomes "Gemini watches your clips and edits them for you, with your key or on this phone where it can." Translate it into `in` and `ms`.

- [ ] **Step 1: Write the failing tests**

`AiStatusTest`:
- `autoEditIsBuiltOnBothSides`: `AiFeatureId.AUTO_EDIT.onDevice == AiEngine.GEMINI_NANO`, `.cloud == AiCapability.AUTO_EDIT`, and `AiCapability.AUTO_EDIT.provider == AiProviderId.GEMINI`.

`AiCatalogRepositoryTest`:
- `autoEditWithoutKeyOrNanoRequiresApi`: no Gemini key, `GEMINI_NANO` UNAVAILABLE. AUTO_EDIT reads `REQUIRES_API`, place `CLOUD`.
- `autoEditWithAGeminiKeyIsAvailableInTheCloud`: Gemini key SAVED, Nano UNAVAILABLE. `AVAILABLE`, `CLOUD`.
- `autoEditWithNanoDownloadableIsAvailableOnBoth`: no key, Nano DOWNLOADABLE. `AVAILABLE`, `BOTH`.
- `captionsWithoutSpeechOnThePhoneRunInTheCloud`: `SPEECH` UNAVAILABLE, no Groq key. CAPTIONS reads `REQUIRES_API`, place `CLOUD`.
- The existing `captionsOnThePhoneStayAvailableWithoutAKey` stays as it is and stays green.

`DefaultAiEnginesTest`:
- `geminiNanoIsNotOnThisPhoneYet`: `states()[GEMINI_NANO]` is UNAVAILABLE.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:model:test --tests '*AiStatusTest' :core:data:testDebugUnitTest --tests '*AiCatalogRepositoryTest' :core:ai:testDebugUnitTest --tests '*DefaultAiEnginesTest'`
Expected: FAIL on the unresolved `GEMINI_NANO` and `AiCapability.AUTO_EDIT`.

- [ ] **Step 3: Add the engine, the capability, the place rule and the description**

Let the compiler list the exhaustive `when`s, and give each new value its branch:
- An engine name or capability text on screen uses "Gemini Nano" / "Auto Edit".
- `AiProvidersScreen`'s `powersOf(GEMINI)` lists Auto Edit after video generation.

- [ ] **Step 4: Run them to verify they pass, and run the modules**

Run: `./gradlew --offline -q :core:model:test :core:data:testDebugUnitTest :core:ai:testDebugUnitTest :feature:aistudio:testDebugUnitTest :feature:settings:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/model core/data core/ai core/testing feature/aistudio feature/settings
git commit -F $SP/msg-t1.txt   # "Make Auto Edit a Gemini and Gemini Nano feature in the AI model and catalogue"
```

---

### Task 2: Auto Edit's own consent, and a longer read timeout for one request

**Files:**
- Modify: `core/model/src/main/kotlin/com/frameflow/studio/core/model/ai/Cloud.kt`
- Modify: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/CloudGate.kt`, `CloudAccounts.kt`, `CloudHttp.kt`
- Modify: `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeCloudGate.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/CloudAccountsTest.kt`, `CloudHttpTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  /** What a request is for: consent is asked per use. */
  enum class CloudUse { GENERAL, AUTO_EDIT, MODEL_LIST }
  data class ProviderAccount(/* existing fields */ val autoEditAllowed: Boolean = false)

  interface CloudGate {
      suspend fun refusal(provider: AiProviderId, counts: Boolean, use: CloudUse = CloudUse.GENERAL): CloudError?
      suspend fun allow(provider: AiProviderId, use: CloudUse = CloudUse.GENERAL)
  }
  // CloudAccounts
  suspend fun takeBack(provider: AiProviderId, use: CloudUse = CloudUse.GENERAL)
  // CloudHttp
  suspend fun send(provider: AiProviderId, counts: Boolean, use: CloudUse = CloudUse.GENERAL, readTimeoutMillis: Long? = null, build: (key: String) -> Request): CloudReply
  ```
- Refusal rules:
  - `GENERAL`: as today.
  - `AUTO_EDIT`: consent is the key `${provider.name}_auto_edit_allowed`.
  - `MODEL_LIST`: only the key is checked (`NoKey`, `EnterKeyAgain`), never consent or the limit (P10).
  - All uses share the provider's one monthly limit and count.
- With `readTimeoutMillis`, `send` calls through `client.newBuilder().readTimeout(readTimeoutMillis, MILLISECONDS).build()`. The shared client is unchanged.
- `FakeCloudGate`:
  - keeps `refusal` for every use;
  - adds `refusals: MutableMap<CloudUse, CloudError?>`, which takes precedence when set;
  - records `uses: MutableList<Pair<AiProviderId, CloudUse>>` for `allow`, and clears `NeedsConsent` for that use;
  - keeps `allowed: MutableList<AiProviderId>` for existing tests.

- [ ] **Step 1: Write the failing tests**

`CloudAccountsTest`:
- `autoEditNeedsItsOwnConsent`: Gemini key saved, `allow(GEMINI)`. `refusal(GEMINI, counts = true, AUTO_EDIT)` is `NeedsConsent`. After `allow(GEMINI, AUTO_EDIT)` it is null.
- `takingBackAutoEditKeepsVideoAllowed`: both allowed; `takeBack(GEMINI, AUTO_EDIT)`. The AUTO_EDIT refusal is `NeedsConsent`; the GENERAL refusal is null.
- `accountsShowBothSwitches`: after `allow(GEMINI)` only, `accounts.first()[GEMINI]` has `allowed == true` and `autoEditAllowed == false`.
- `oneMonthlyLimitCoversBothUses`: limit 2; one GENERAL and one AUTO_EDIT request recorded. Both refusals are `LimitReached(2)`.
- `modelListNeedsOnlyTheKey`: key saved, no consent at all, limit reached. `refusal(GEMINI, counts = false, MODEL_LIST)` is null. With no key it is `NoKey`.

`CloudHttpTest`:
- `autoEditUseAsksTheGateForItsConsent`: a `FakeCloudGate` with `refusals[AUTO_EDIT] = NeedsConsent`. `send(GEMINI, counts = true, use = AUTO_EDIT)` returns `Failed(NeedsConsent)`, and the server received no request. `send(GEMINI, counts = true)` goes through.
- `aLongerReadTimeoutLetsASlowAnswerThrough`: a `CloudHttp` on `CloudHttp.newClient("test", readTimeoutMillis = 1_000)`; the server delays its body by 2 s. With `readTimeoutMillis = 5_000` the reply is `Ok`; without it, `Failed(TimedOut)`.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*CloudAccountsTest' --tests '*CloudHttpTest'`
Expected: FAIL on the unresolved `CloudUse`.

- [ ] **Step 3: Implement the uses, the keys, the shared limit and the per-call timeout**

Every caller that passes no `use` keeps today's behaviour; Veo's calls stay `GENERAL`.

- [ ] **Step 4: Run them to verify they pass, and run everything that uses the gate**

Run: `./gradlew --offline -q :core:ai:testDebugUnitTest :feature:settings:testDebugUnitTest :feature:aistudio:testDebugUnitTest :feature:editor:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/model core/ai core/testing
git commit -F $SP/msg-t2.txt   # "Ask consent per use, so Auto Edit has its own, and allow a longer read timeout per request"
```

---

### Task 3: The choices, the clips, and the picture and sound plans

**Files:**
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/plan/PlanInputs.kt` (moved unchanged: `PlanItem` and `PlanMusic` from `AutoEditPlanner.kt`, `LeftOut` and `LeftOutReason` from `AutoEditPlanner.kt`, `MIN_RUN_US` and `sourceUs` from `RunLayout.kt`)
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/plan/MusicChoice.kt` (moved unchanged from `AutoEditOptions.kt`)
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/ai/EditChoices.kt`, `EditClip.kt`, `PicturePlan.kt`, `SoundPlan.kt`
- Test: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/ai/EditChoicesTest.kt`, `EditClipTest.kt`, `PicturePlanTest.kt`, `SoundPlanTest.kt`

**Interfaces:**
- Consumes: `PlanItem(asset: MediaAsset, analysis: MediaAnalysis?)`; `MediaAsset.dateTakenMillis`, `.durationUs`, `.kind`, `.hasAudio`; `MediaAnalysis.boundariesUs`.
- Produces:
  ```kotlin
  @Serializable enum class EditEngine { GEMINI, NANO }

  /** What the person chose in Setup. Null means the AI chooses (engine: the default, Task 13). */
  @Serializable
  data class EditChoices(
      val description: String = "",
      val style: AutoEditStyle? = null,
      val aspect: AspectChoice? = null,
      val lengthS: Int? = null,
      val music: MusicChoice? = null,
      val engine: EditEngine? = null,
  ) {
      companion object {
          const val DESCRIPTION_MAX = 300
          val LENGTHS = listOf(15, 30, 45, 60, 90, 180)
          const val AI_MIN_S = 5
          const val AI_MAX_S = 180
          val ASPECTS = listOf(AspectChoice.R9_16, AspectChoice.R16_9, AspectChoice.R1_1, AspectChoice.R4_5, AspectChoice.R21_9)
      }
  }
  /** Control characters become spaces, runs of whitespace one space, trimmed, then cut to DESCRIPTION_MAX without splitting a surrogate pair. */
  fun cleanDescription(text: String): String

  /** A readable item as the AI sees it: its number in pick order from 1, and its date rank (1 = oldest) when its date is known. */
  data class EditClip(val number: Int, val item: PlanItem, val dateRank: Int?)
  object EditClips { fun of(items: List<PlanItem>): List<EditClip> }

  /** A picture of a clip at a time (photos: atUs null), or a clip's sound. */
  @Serializable data class MediaKey(val clip: Int, val atUs: Long?, val sound: Boolean = false)

  object PicturePlan {
      const val CAP = 240
      const val NANO_CAP = 40
      /** The pictures Gemini sees, in clip order, then time order. */
      fun forGemini(clips: List<EditClip>): List<MediaKey>
      /** The pictures Gemini Nano sees: max(NANO_CAP, clips.size) (P5). */
      fun forNano(clips: List<EditClip>): List<MediaKey>
  }

  object SoundPlan {
      const val MAX_US = 30 * 60 * 1_000_000L
      /** Numbers of the videos with sound whose sound is sent: in pick order while the total fits MAX_US; one that doesn't fit is skipped and later ones are still tried (P13). */
      fun forGemini(clips: List<EditClip>): Set<Int>
  }
  ```
- Date rank: by `dateTakenMillis` ascending, ties in pick order; an unknown date has no rank.
- `forGemini`:
  - each photo gets one picture (`atUs` null);
  - for videos, spacing = max(1 s, total video length ÷ (CAP − photo count)), and each video gets pictures at spacing/2 + k·spacing while that is before its end;
  - a video shorter than spacing/2 gets one picture at the middle of its length;
  - for each shot change b in `analysis.boundariesUs`, add a picture at b unless one already lies in [b, b + spacing/2) (P2).
- Over the cap, thinning keeps every photo and each video's earliest picture. Then it takes places = CAP − kept from the rest, in clip-then-time order, as `rest[floor(i × rest.size / places)]` for i in 0 until places. The result is sorted back into clip-then-time order.
- `forNano`:
  - every item gets one picture first: photos `atUs` null, videos their middle;
  - the remaining places go to videos in proportion to their length, largest remainder first;
  - a video with n pictures has them at length × (k + 0.5) / n.

- [ ] **Step 1: Write the failing tests**

`EditChoicesTest`:
- `descriptionIsCleanedAndCut`:
  - `cleanDescription("  holiday\u0007vlog\n\ncheerful  ")` is `"holiday vlog cheerful"`;
  - a 400-letter text gives 300 letters;
  - a text whose 300th character is the first half of an emoji gives 299 characters.
- `choicesSurviveSavedState`: `EditChoices(style = TRAVEL, aspect = R9_16, lengthS = 30, music = MusicChoice.None, engine = NANO)` encodes and decodes to an equal value.

`EditClipTest`:
- `clipsAreNumberedInPickOrderWithDateRanks`: dates [300, unknown, 100] give numbers [1, 2, 3] and ranks [2, null, 1].

`PicturePlanTest` (times in µs):
- `spacingFollowsTheTotalLength`: one 60 s video gives 60 pictures at 0.5, 1.5, …, 59.5 s.
- `twoLongVideosShareTheCap`: two 20-minute videos: spacing 10 s, 120 pictures each, the first at 5 s and the last at 1,195 s; 240 in all.
- `photosTakeTheirPlacesFirst`: 40 photos and one 1,000 s video: 40 photo keys and 200 video pictures at 2.5, 7.5, …, 997.5 s.
- `shotChangeAddsAPictureUnlessOneFollowsClosely`: a 100 s video (spacing 1 s) with shot changes at 4.0 s and 6.2 s. A picture at 4.0 s, none at 6.2 s, 101 in all.
- `aShortVideoGetsOnePictureInItsMiddle`: a 2,400 s video and a 3 s video. The 3 s video has exactly one picture, at 1.5 s.
- `overTheCapKeepsPhotosAndFirstPicturesAndThinsEvenly`: one photo and a 240 s video with shot changes at 10.0, 20.0, …, 200.0 s. Exactly 240 keys:
  - the photo and the video's earliest candidate are kept;
  - every key is one of the candidates;
  - no two dropped candidates are next to each other.
- `nanoSharesItsPlacesByVideoLength`: a 10 s video, a 30 s video and a photo give [10, 29, 1] pictures. The 10 s video's are at 0.5, 1.5, …, 9.5 s.
- `nanoSeesEveryItemWhenThereAreMany`: 45 photos give 45 keys.

`SoundPlanTest`:
- `soundFitsThirtyMinutesSkippingWhatDoesNot`: videos with sound of 20, 15 and 5 minutes give {1, 3}.
- `silentVideosAndPhotosSendNoSound`: a video with `hasAudio = false` and a photo give {}.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:autoedit:test --tests '*.ai.*'`
Expected: FAIL on the unresolved `EditChoices`, `EditClips`, `PicturePlan` and `SoundPlan`.

- [ ] **Step 3: Move the shared inputs, then implement the four files**

The moves keep the package `com.frameflow.studio.core.autoedit.plan`, so no import changes. Make `MIN_RUN_US` and `sourceUs` `internal` in their new file, as they were.

- [ ] **Step 4: Run them to verify they pass, and run the module**

Run: `./gradlew --offline -q :core:autoedit:test`
Expected: PASS (templates and the old planner included).

- [ ] **Step 5: Commit**

```bash
git add core/autoedit
git commit -F $SP/msg-t3.txt   # "Add Auto Edit's choices, clip numbering and the picture and sound plans"
```

---

### Task 4: The prompt, the building blocks and the answer schema

**Files:**
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/ai/BuildingBlocks.kt`, `EditPrompt.kt`, `AnswerSchema.kt`
- Test: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/ai/EditPromptTest.kt`, `AnswerSchemaTest.kt`
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/color/AutoEditLooksTest.kt`

**Interfaces:**
- Consumes: `EditClip`, `MediaKey`, `EditChoices` (Task 3); `TransitionKind`, `EffectKind`, `AutoEditStyle`, `MusicTrack`, `AspectChoice`.
- Produces:
  ```kotlin
  /** The ids the AI may use, lowercase, each with the app's own value. */
  object BuildingBlocks {
      val TRANSITIONS: Map<String, TransitionKind>   // the 21 kinds, name.lowercase(): "dissolve", "dip_black", … "glitch"
      val LOOKS: List<String>                         // the 12 BuiltInLooks ids: vivid, warm, cool, film, fade, mono, noir, teal_orange, vintage, pastel, dusk, matte
      val EFFECTS: Map<String, EffectKind>            // 7: film, retro, vhs, glow, light_leak, glitch, shake
      val STYLES: Map<String, AutoEditStyle>          // the 11 styles, name.lowercase()
      val TRACKS: Map<String, MusicTrack>             // the 12 tracks by id: "wide-horizons", "open-road", …
      val ASPECTS: Map<String, AspectChoice>          // "9:16", "16:9", "1:1", "4:5", "21:9"
      val SPEEDS: Map<String, Float>                  // "0.5", "0.75", "1", "1.5", "2"
      fun styleLine(style: AutoEditStyle): String     // one line of mood, naming its usual track (style.defaultTrack.id)
      fun trackLine(track: MusicTrack): String        // its tempo in bpm and its mood
  }

  data class PersonMusic(val lengthUs: Long, val bpm: Float?)
  data class PromptInput(
      val clips: List<EditClip>,
      val pictures: List<MediaKey>,   // the pictures actually written
      val sound: Set<Int>,            // the clips whose sound was written
      val choices: EditChoices,
      val personMusic: PersonMusic?,  // the person's own track (from the library or the phone)
      val appLanguage: String,        // the app's language, named in English ("Malay")
      val previous: String?,          // the summary of the edit being tried again
  )
  sealed interface PromptPart {
      data class Text(val text: String) : PromptPart
      data class Media(val key: MediaKey) : PromptPart
  }
  data class Prompt(val system: String, val parts: List<PromptPart>, val schema: JsonObject)
  object EditPrompt {
      fun build(input: PromptInput): Prompt
      /** "[clip 3 · 12.0 s]", "[clip 5 · photo]", "[clip 3 · sound]", with one decimal in Locale.ROOT. */
      fun label(key: MediaKey): String
  }
  object AnswerSchema { fun schema(): JsonObject }
  ```
- `system` holds the instructions:
  - the role;
  - the building blocks, with a style line and a track line each;
  - the rules for times, speeds, transitions, texts and focus;
  - the language rule (R18).
  The exact wording is the builder's (§16).
- The parts come in this order:
  1. one `Text`: the request. It holds the person's description, the choices, one fact line per clip, the person's music, and on Try again the previous summary with "make a clearly different version".
  2. Then clip by clip: each picture as `Text(label)` followed by `Media(key)`, in time order, then the clip's `Text("[clip N · sound]")` and `Media(MediaKey(N, null, sound = true))` when its sound was written.
- Request lines that tests pin:
  - "Style: travel" / "Style: you choose";
  - "Aspect: 9:16" / "Aspect: you choose";
  - "Length: 30 s" / "Length: you choose, between 5 s and 180 s";
  - "Music: open-road" / "Music: you choose a track or none" / "Music: none" / "Music: the person's own song, 3:12 long, 120 bpm" (the tempo left out when unknown).
- A clip's fact line holds:
  - its label number and kind;
  - its upright width × height with "portrait", "landscape" or "square";
  - its length with one decimal;
  - its frame rate rounded ("frame rate unknown" when not known);
  - "with sound" or "no sound";
  - its pick order;
  - "date rank N" when known.
  It never holds the file name, uri, id, date, place or size.
- The language rule: "Write the title, the texts and the summary in the same language as the person's description." When the description is empty, it says "Write the title, the texts and the summary in {appLanguage}." instead.
- `AnswerSchema` follows §6.2:
  - top level: `summary`, `style`, `aspect`, `look`, `music`, `title` (maxLength 40) and `segments` (array, minItems 1, maxItems 80);
  - each segment: `clip` (integer), `start`, `end`, `seconds` (numbers), `speed`, `transition`, `sound` (boolean), `text` (maxLength 40), `focus_x`, `focus_y` (0–1), `effect` and `motion`;
  - required: `summary` and `segments` at the top, `clip` in each segment.
- Its enumerations:
  - `transition`: "cut" plus the 21 ids;
  - `look`: the 12 ids plus "none";
  - `style`: the 11 ids;
  - `music`: the 12 track ids plus "none";
  - `effect`: the 7 ids plus "none";
  - `aspect`: the 5 ids;
  - `speed`: the 5 ids;
  - `motion`: "none", "zoom_in", "zoom_out".

- [ ] **Step 1: Write the failing tests**

`EditPromptTest`:
- `labelsUseADotWhateverTheLocale`: with `Locale.setDefault(Locale.forLanguageTag("id-ID"))` (restored in `finally`):
  - `label(MediaKey(3, 12_000_000))` is `"[clip 3 · 12.0 s]"`;
  - `label(MediaKey(3, 12_345_678))` is `"[clip 3 · 12.3 s]"`;
  - `label(MediaKey(5, null))` is `"[clip 5 · photo]"`;
  - `label(MediaKey(3, null, sound = true))` is `"[clip 3 · sound]"`;
  - the request text of a 12.5 s clip contains "12.5" and not "12,5".
- `partsComeClipByClipWithTheirLabels`: clip 1 a video with pictures at 0.5 s and 1.5 s and its sound, clip 2 a photo. The parts are: the request `Text`; `Text("[clip 1 · 0.5 s]")`, `Media(1, 500_000)`; `Text("[clip 1 · 1.5 s]")`, `Media(1, 1_500_000)`; `Text("[clip 1 · sound]")`, `Media(1, null, true)`; `Text("[clip 2 · photo]")`, `Media(2, null)`.
- `clipFactsAreUprightAndNeverNameTheFile`: a video stored 1920 × 1080 with rotation 90, `displayName` "VID_20260101_rumah.mp4", a uri, an id and a date in 2026.
  - The request text contains "1080x1920" and "portrait".
  - No part of the prompt (system and texts) contains "VID_", "rumah", ".mp4", the uri, the id or "2026".
- `choicesAreWordedAsInstructionsOrLeftToTheAi`:
  - style TRAVEL, aspect 9:16, 30 s and `Library("open-road")` give the lines "Style: travel", "Aspect: 9:16", "Length: 30 s" and "Music: open-road";
  - `EditChoices()` gives the four "you choose" lines.
- `personSongIsDescribed`: `personMusic = PersonMusic(192_000_000, 120f)` with `music = MusicChoice.Phone(…)` gives "Music: the person's own song, 3:12 long, 120 bpm".
- `languageFollowsTheDescriptionElseTheApp`:
  - with an empty description and appLanguage "Malay", `system` contains "in Malay";
  - with a description, `system` contains "same language as the person's description".
- `tryAgainAsksForADifferentVersion`: `previous = "A cheerful vlog."` gives a request text that contains "A cheerful vlog." and "clearly different version".

`AnswerSchemaTest`:
- `schemaListsEveryBuildingBlock`:
  - enum sizes: `transition` 22, `look` 13, `style` 11, `music` 13, `effect` 8, `aspect` 5, `speed` 5, `motion` 3;
  - `segments` minItems 1 and maxItems 80;
  - `title` and `text` maxLength 40;
  - `required` holds `summary` and `segments`, and the segment's holds `clip`.

`AutoEditLooksTest` (core:media):
- `autoEditLooksAreTheBuiltInLooks`: `BuildingBlocks.LOOKS.toSet()` equals `BuiltInLooks.names.toSet()`.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:autoedit:test --tests '*EditPromptTest' --tests '*AnswerSchemaTest'`
Expected: FAIL on the unresolved `EditPrompt`, `BuildingBlocks` and `AnswerSchema`.

- [ ] **Step 3: Implement the building blocks, the prompt and the schema**

Build the schema with `buildJsonObject`. Format numbers with `String.format(Locale.ROOT, "%.1f", seconds)`.

- [ ] **Step 4: Run them to verify they pass**

Run: `./gradlew --offline -q :core:autoedit:test :core:media:testDebugUnitTest --tests '*AutoEditLooksTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/autoedit core/media/src/test
git commit -F $SP/msg-t4.txt   # "Write the Auto Edit prompt, its building blocks and the answer schema"
```

---
### Task 5: Reading the answers

**Files:**
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/ai/EditAnswer.kt`, `AnswerReader.kt`, `NanoLines.kt`, `PictureNotes.kt`
- Test: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/ai/AnswerReaderTest.kt`, `NanoLinesTest.kt`, `PictureNotesTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  /** The AI's answer as written: every value raw and nullable. AnswerChecker (Task 6) decides what is usable. */
  data class EditAnswer(
      val summary: String?, val style: String?, val aspect: String?, val look: String?,
      val music: String?, val title: String?, val segments: List<AnswerSegment>,
  )
  data class AnswerSegment(
      val clip: Int?, val startS: Double?, val endS: Double?, val seconds: Double?,
      val speed: String?, val transition: String?, val sound: Boolean?, val text: String?,
      val focusX: Double?, val focusY: Double?, val effect: String?, val motion: String?,
  )
  /** An id for matching: lowercased (Locale.ROOT), keeping only letters, digits and ':'. "Dip Black", "dip_black" and "DIP-BLACK" all give "dipblack". */
  fun idKey(text: String): String

  object AnswerReader {
      /** The answer in [text], or null when it holds no JSON object with a segments array. */
      fun read(text: String): EditAnswer?
  }
  object NanoLines {
      /** Gemini Nano's plan in short lines (P4). [photos] are the clip numbers that are photos. */
      fun read(text: String, photos: Set<Int>): EditAnswer?
  }
  data class PictureNote(val description: String, val score: Int)
  object PictureNotes { fun read(text: String): PictureNote? }
  ```
- `AnswerReader` is lenient:
  - it reads from the first `{` to its matching `}`, so fences and words around the JSON are skipped;
  - properties are the schema's (`focus_x`, `focus_y`), also accepted in camelCase;
  - a number may be written as text ("1.5", "4s");
  - a clip may be 3, "3" or "clip 3";
  - a speed may be 0.5, "0.5", "0.5x" or "x0.5" and is kept as the plain number text ("0.5");
  - sound may be true, "true", "yes" or 1;
  - unknown properties are ignored, and a segment that isn't an object is skipped.
- `NanoLines` reads:
  - header lines `TITLE:`, `SUMMARY:`, `STYLE:`, `LOOK:`, `MUSIC:` and `ASPECT:`, in any case;
  - video segment lines `<clip> <start> <end> [x<speed>] [transition] [sound] [zoom_in|zoom_out] [| text]`;
  - photo segment lines, for a clip in [photos], `<clip> <seconds> [transition] [zoom_in|zoom_out] [| text]`.
  Numbers may use a comma ("3,5") or an "s" ("3.5s"), and a range may be written "10.0-14.0". A line that doesn't parse is skipped; no segment line at all gives null.
- `PictureNotes.read` reads `{"d": "<description>", "s": <score>}` with the same leniency. The score may be "7", 7 or "7/10", and is clamped to 0–10. The description is cut to its first 12 words. Anything else gives null.

- [ ] **Step 1: Write the failing tests**

`AnswerReaderTest`:
- `readsAPlainAnswer`: a full answer with two segments gives every field. In particular `focusX == 0.3` and `transition == "dissolve"`.
- `fencedJsonIsRead`: the answer inside a Markdown code fence marked json, and the answer between "Here is your edit:" and "Enjoy!", both read.
- `numbersWrittenAsTextAreRead`: a segment `{"clip": "clip 3", "start": "1.5", "end": "4s", "speed": "0.5x", "sound": "true"}` gives clip 3, start 1.5, end 4.0, speed "0.5" and sound true. `"sound": "yes"` also gives true.
- `missingValuesStayNull`: `{"summary": "x", "segments": [{"clip": 1}]}` gives one segment with every other value null.
- `noSegmentsIsNoAnswer`: `{"summary": "x"}` and "not json" give null.
- `idsMatchWhateverTheirCase`: `idKey("Dip Black") == idKey("dip_black") == idKey("DIP-BLACK")`, and `idKey("9 : 16") == "9:16"`.

`NanoLinesTest`:
- `readsHeadersAndSegments`: TITLE, SUMMARY, STYLE, LOOK, MUSIC and ASPECT, then `1 0.0 3.5 x1 cut sound | Selamat pagi`. The segment has clip 1, start 0.0, end 3.5, speed "1", transition "cut", sound true and text "Selamat pagi".
- `nanoCommaDecimalsAreRead`: `1 0,5 3,5 x0,5` gives start 0.5, end 3.5 and speed "0.5".
- `dashRangesAndSecondsAreRead`: `1 10.0-14.0s dissolve` gives start 10.0, end 14.0 and transition "dissolve".
- `photoLinesTakeSeconds`: with photos {2}, `2 3 dissolve zoom_in | Hi` gives clip 2, seconds 3.0, transition "dissolve", motion "zoom_in" and text "Hi".
- `linesThatDontParseAreSkipped`: "Sure! Here's the plan:" plus one good line gives one segment; text with no segment line gives null.

`PictureNotesTest`:
- `readsDescriptionAndScore`: `{"d": "a beach at sunset", "s": 8}` gives ("a beach at sunset", 8).
- `scoreIsReadFromTextAndClamped`: "7/10" gives 7, and 14 gives 10.
- `longDescriptionsAreCutToTwelveWords`.
- `notJsonIsNoNote`.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:autoedit:test --tests '*AnswerReaderTest' --tests '*NanoLinesTest' --tests '*PictureNotesTest'`
Expected: FAIL on the unresolved readers.

- [ ] **Step 3: Implement the readers**

Parse with `Json { isLenient = true; ignoreUnknownKeys = true }` into `JsonElement`, and read each value by hand so that text and numbers are both accepted.

- [ ] **Step 4: Run them to verify they pass**

Run: `./gradlew --offline -q :core:autoedit:test`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/autoedit
git commit -F $SP/msg-t5.txt   # "Read Gemini's JSON answers, Gemini Nano's plan lines and picture notes leniently"
```

---

### Task 6: Checking the answer

**Files:**
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/ai/CheckedEdit.kt`, `AnswerChecker.kt`
- Test: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/ai/AnswerCheckerTest.kt`

**Interfaces:**
- Consumes: `EditAnswer`, `AnswerSegment`, `idKey` (Task 5); `EditClip`, `EditChoices` (Task 3); `BuildingBlocks` (Task 4).
- Produces:
  ```kotlin
  enum class PhotoMotion { ZOOM_IN, ZOOM_OUT }
  data class CheckedSegment(
      val clip: Int,                    // EditClip.number
      val startUs: Long, val endUs: Long, // the source range; a photo's is 0 until its length
      val speed: Float,                 // 1 for photos
      val transition: TransitionKind?,  // into this segment; null is a cut
      val sound: Boolean,
      val text: String?,
      val focusX: Float, val focusY: Float,
      val effect: EffectKind?,
      val motion: PhotoMotion?,         // photos only
  ) { val playedUs: Long get() = ((endUs - startUs) / speed.toDouble()).roundToLong() }

  data class CheckedEdit(
      val summary: String,
      val style: AutoEditStyle,
      val aspect: AspectChoice?,  // the person's choice, else the AI's valid one, else null
      val look: String?,
      val music: MusicTrack?,     // the AI's track (used only when the person left music to the AI)
      val title: String?,
      val segments: List<CheckedSegment>,
      val unusedClips: Int,       // readable clips in no segment
  )

  object AnswerChecker {
      const val MIN_SEGMENT_US = 400_000L
      const val PHOTO_MIN_US = 800_000L
      const val PHOTO_MAX_US = 6_000_000L
      const val PHOTO_DEFAULT_US = 2_500_000L
      const val HALF_SPEED_FPS = 50f
      const val TEXT_MAX = 40
      const val SUMMARY_MAX = 200
      /** §7's rules 1–5 and 7–10, and 12 (null when nothing valid is left). Rules 6 and 11 are the builder's (P6). */
      fun check(answer: EditAnswer, clips: List<EditClip>, choices: EditChoices): CheckedEdit?
      /** Trimmed, control characters removed, cut at the last word boundary within [max] (a hard cut when one word is longer); null when empty. */
      fun cleanText(text: String?, max: Int): String?
  }
  ```
- The rules, in the order applied to each segment:
  1. `clip` must be a number in 1..clips.size, or the segment is dropped.
  2. Videos (P8):
     - no `end` → dropped; no `start` → 0;
     - both are clamped to [0, the clip's length];
     - the segment is dropped when start ≥ end or less than `MIN_SEGMENT_US` is left;
     - `seconds` is ignored.
  3. Photos: `seconds` is clamped to `PHOTO_MIN_US`..`PHOTO_MAX_US`, and is `PHOTO_DEFAULT_US` when missing. `start`, `end` and `speed` are ignored.
  4. Speed:
     - the nearest of 0.5, 0.75, 1, 1.5 and 2, and 1 when it can't be read;
     - 0.5 only when the frame rate (`analysis.frameRate`, else `asset.frameRate`) is at least 50; otherwise 0.75. Unknown counts as under 50 (P15);
     - when the played length would be under `MIN_SEGMENT_US`, the fastest allowed speed below the asked one that keeps it is used.
  5. Repeats (P7):
     - a video segment overlapping an earlier kept segment of the same clip by more than half of the shorter of the two is dropped;
     - a photo used again is dropped.
  6. Transitions: an unknown id or "cut" gives null, and the first kept segment always has none.
  7. Texts: `text` and `title` go through `cleanText(…, TEXT_MAX)`; the summary through `cleanText(…, SUMMARY_MAX)`, and "" when missing.
  8. The look, effect, style and music:
     - an unknown look, or "none", gives null;
     - an unknown effect, or "none", gives null, and so does an effect a photo can't take (`EffectKind.forPhotos` false: GLITCH, SHAKE);
     - style is the person's, else the AI's when known, else CINEMATIC;
     - an unknown music id gives null.
  9. Focus is clamped to 0..1, and is 0.5 when missing.
  10. Motion applies to photos only: "zoom_in", "zoom_out", else null.

- [ ] **Step 1: Write the failing tests**

`AnswerCheckerTest`, with two to four clips from a small fixture (10 s videos at 30 fps unless a test says otherwise):
- `segmentsNamingNoClipAreDropped`: clips 1–2; segments naming clip 3, clip 0 and no clip are dropped. With nothing else, `check` returns null.
- `videoTimesAreClampedAndTooShortRangesDropped`: on a 10 s video:
  - start −1, end 4 gives 0–4 s;
  - start 8, end 30 gives 8–10 s;
  - start 9.8, end 10.5 leaves 0.2 s and is dropped;
  - start 5, end 5 is dropped.
- `missingEndDropsAVideoSegmentAndMissingStartIsZero`.
- `photosLastBetweenPointEightAndSixSeconds`: seconds 0.2 gives 0.8 s, 9 gives 6 s, and missing gives 2.5 s.
- `speedIsTheNearestAllowed`: "1.2" gives 1.0, "1.8" gives 2.0, and "fast" gives 1.0.
- `halfSpeedNeedsFiftyFrames`: "0.5" gives 0.5 on a 60 fps clip, 0.75 on a 30 fps clip, and 0.75 when neither the analysis nor the asset knows the frame rate.
- `fastSpeedKeepsThePlayedLengthAtLeastPointFourSeconds`: a 0.6 s range at "2" gets speed 1.5.
- `photosIgnoreSpeed`: a photo segment with speed "2" and seconds 3 gets speed 1 and lasts 3 s.
- `aRepeatOfMoreThanHalfIsDropped`: clip 1 at 0–4 s, then 1–3 s (dropped), then 3–8 s (kept). A photo named twice is kept only the first time.
- `unknownTransitionIsACutAndTheFirstHasNone`: transitions "dissolve" (first segment), "swirl" and "Dip Black" give null, null and DIP_BLACK.
- `textsAreCleanedAndCutAtAWord`:
  - "  Hari Raya di kampung bersama keluarga tercinta  " gives "Hari Raya di kampung bersama keluarga";
  - "Hi\u0000 there" gives "Hi there";
  - a 50-letter word gives its first 40 letters;
  - "   " gives null.
- `summaryIsCutAtTwoHundred`.
- `unknownLookEffectAndMusicBecomeNone`:
  - look "sepia" gives null, and "Teal Orange" gives "teal_orange";
  - effect "laser" gives null;
  - music "jazz" gives null, and "Open Road" gives OPEN_ROAD.
- `photosCantTakeMotionOnlyEffects`: a photo with effect "glitch" gets null; with "film", FILM.
- `styleIsThePersonsElseTheAisElseCinematic`.
- `aspectIsThePersonsElseTheAis`: the person's R1_1 with the AI's "9:16" gives R1_1. No choice with "9:16" gives R9_16; no choice with "3:2" gives null.
- `focusIsClampedAndCentredWhenMissing`: 1.4 gives 1, −0.2 gives 0, and missing gives 0.5.
- `motionIsForPhotosOnly`: "zoom_in" on a photo gives ZOOM_IN; on a video, null.
- `unusedClipsAreCounted`: four clips with segments on 1 and 3 give 2.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:autoedit:test --tests '*AnswerCheckerTest'`
Expected: FAIL on the unresolved `AnswerChecker`.

- [ ] **Step 3: Implement `AnswerChecker.check` and `cleanText`**

Match ids through `idKey` against `BuildingBlocks`' maps.

- [ ] **Step 4: Run them to verify they pass**

Run: `./gradlew --offline -q :core:autoedit:test`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/autoedit
git commit -F $SP/msg-t6.txt   # "Check every AI answer against the clips and the building blocks before it is used"
```

---

### Task 7: Building the edit

**Files:**
- Create: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/ai/EditBuilder.kt`, `BeatSnap.kt`, `FocusFraming.kt`
- Test: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/ai/EditBuilderTest.kt`, `BeatSnapTest.kt`, `FocusFramingTest.kt`

**Interfaces:**
- Consumes:
  - `CheckedEdit`, `CheckedSegment` (Task 6); `EditClip`, `EditChoices` (Task 3); `PlanMusic` (Task 3);
  - `PlanStyling.correction(samples)`, `.fillScale(asset, canvasAspect)`, `.photoMotion(lengthUs, fill, zoom, zoomIn, rng)`, `.samplesIn(samples, startUs, endUs)`;
  - `MusicBed.track(music, lengthUs, volume, newId): Track`;
  - `CanvasRules.resolveAspect(choice, assets)`;
  - `Track(…).packed()`, which overlaps each clip with the one before by its transition, fitted to half of the shorter neighbour;
  - `AutoEditStyle.title: TitleLook`; `Rng(seed: Long)`.
- Produces:
  ```kotlin
  data class BuildRequest(
      val edit: CheckedEdit,
      val clips: List<EditClip>,
      val choices: EditChoices,
      val aspect: AspectChoice?,       // the Result's Aspect › choice; null keeps edit.aspect
      val music: PlanMusic?,           // the prepared music (the person's or the AI's), or null
      val musicFailed: Boolean,        // music was wanted but could not be prepared
      val resolution: ResolutionPreset,
      val frameRate: Int,
      val defaultAspect: AspectChoice, // Settings
      val fallbackName: String,
      val nowMillis: Long,
      val newId: () -> String,
  )
  data class BuiltEdit(
      val document: ProjectDocument,
      val durationUs: Long,
      val moments: Int,               // main-track clips
      val clipsUsed: Int,             // distinct EditClips in them
      val askedUs: Long?,             // the chosen length, when the edit came out shorter than it
      val trimmed: Boolean,           // P16 applied
      val forcedSound: Boolean,       // rule 11 turned the clips' sound on
  )
  object EditBuilder {
      const val LOOK_STRENGTH = 0.6f
      const val MUSIC_UNDER_CLIPS = 0.35f
      const val PHOTO_ZOOM = 1.12f
      const val TITLE_START_US = 300_000L
      const val TITLE_MAX_US = 3_000_000L
      const val TEXT_INSET_US = 200_000L
      const val TEXT_MIN_US = 800_000L
      const val TEXT_SIZE = 0.6f       // × the title look's size
      const val TEXT_CENTER_Y = 0.82f
      const val LENGTH_SLACK = 1.1f
      const val AI_CAP_US = 180_000_000L
      fun build(request: BuildRequest): BuiltEdit
  }
  internal object BeatSnap {
      const val CUT_SLACK_US = 250_000L
      const val END_SLACK_US = 500_000L
      /** [main] (packed), with each cut moved to the nearest beat within CUT_SLACK_US and the end to the nearest bar end within END_SLACK_US, where the footage allows; unchanged when [grid] is weak. */
      fun snap(main: Track, assets: Map<String, MediaAsset>, grid: BeatGrid, musicStartUs: Long): Track
  }
  internal object FocusFraming {
      /** A placement at [scale] that moves the focus point (0–1 across the upright frame) as near the centre as the filled frame allows. */
      fun placement(asset: MediaAsset, canvasAspect: Float, scale: Float, focusX: Float, focusY: Float): LayerPlacement
  }
  ```
- The canvas:
  - aspect: `request.aspect ?: edit.aspect`, resolved with `CanvasRules.resolveAspect(… ?: defaultAspect, assets)`;
  - resolution and frame rate: from the request.
- Each segment becomes one main-track clip, in order:
  - source range and speed from the segment;
  - `transitionIn = Transition(kind)`, at its default `Transition.DEFAULT_US` (0.5 s), fitted by `packed()`;
  - `grade = ColorGrade(adjustments = PlanStyling.correction(PlanStyling.samplesIn(samples, start, end)), filter = look?.let { FilterChoice.builtin(it, LOOK_STRENGTH) })`;
  - `effects = listOfNotNull(effect?.let { EffectChoice(it) })`, at the default strength of 0.5;
  - `placement = FocusFraming.placement(asset, canvasAspect, PlanStyling.fillScale(asset, canvasAspect), focusX, focusY)`;
  - for photos with motion: `keyframes = PlanStyling.photoMotion(lengthUs, fill, PHOTO_ZOOM, motion == ZOOM_IN, rng)`, with `rng = Rng(document id's hashCode)`; the placement is then the first keyframe's;
  - `volume` 1 or 0 from `sound`.
- Then, in order:
  1. **Length (rule 6, P16).** The target is `choices.lengthS` in µs, else `AI_CAP_US`.
     - Over target × `LENGTH_SLACK` (or over `AI_CAP_US` when the AI chose), the edit is cut to the target: whole clips past it are dropped, and the last kept clip is shortened from its end (never below `MIN_SEGMENT_US`, else it is dropped too). `trimmed` is true.
     - Under a chosen length, `askedUs` is set.
  2. **Beat.** With music, the main track goes through `BeatSnap.snap` (unless `grid.isWeak`).
  3. **Sound (rule 11, P6).** When no music will play (none chosen, or `musicFailed`) and no clip with sound has volume 1, every clip of a video with sound gets volume 1, and `forcedSound` is true.
  4. **Music.** `MusicBed.track(music, main.endUs, if (any clip has volume 1) MUSIC_UNDER_CLIPS else 1f, newId)`.
  5. **Title.** From `TITLE_START_US` for min(`TITLE_MAX_US`, end − `TITLE_START_US`), in `edit.style.title`.
  6. **Segment texts (P14).** One `TextClip` per text, from clip start + `TEXT_INSET_US`, lasting max(clip length − 2 × `TEXT_INSET_US`, `TEXT_MIN_US`). The style is the title's, with size × `TEXT_SIZE`; the placement is the title's, with centerY `TEXT_CENTER_Y`. Texts go on one TEXT track after the title.
  7. **Name and document.** The name is the title, else `fallbackName`. The document is the same shape the old planner wrote: `ProjectDocument(id = newId(), name, type = VIDEO, canvas, assets, Timeline(tracks), nowMillis, nowMillis)`, with the main track's id `"main"`.
- `BeatSnap`:
  - Beats on the timeline are `grid.beatsUs` minus `musicStartUs`, and bar ends are `grid.downbeatsUs` minus `musicStartUs`.
  - A cut is the middle of the clip's transition: `clip.startUs + (transitionIn?.durationUs ?: 0) / 2`.
  - Cuts are taken one by one from the first. Each is moved by lengthening or shortening the clip before it:
    - a video by `d × speed` of source, within its asset's length;
    - a photo within 0.8–6 s;
    - neither below `MIN_SEGMENT_US` played.
    The track is packed again after each move, and a cut the footage can't reach stays.
  - The end is moved the same way, through the last clip.
- `FocusFraming`. Write it as follows; the signature does not determine it:
  ```
  r = (asset.displayWidth / asset.displayHeight) / canvasAspect
  w = scale * min(1, r);  h = scale * min(1, 1 / r)          // the drawn size in canvas units
  centerX = clamp(0.5 - (focusX - 0.5) * w, 0.5 - max(0, (w - 1) / 2), 0.5 + max(0, (w - 1) / 2))
  centerY = clamp(0.5 - (focusY - 0.5) * h, 0.5 - max(0, (h - 1) / 2), 0.5 + max(0, (h - 1) / 2))
  LayerPlacement(centerX, centerY, scale)
  ```

- [ ] **Step 1: Write the failing tests**

`FocusFramingTest`:
- `focusUsesTheUprightFrame`: a video stored 1920 × 1080 with rotation 90, on a 4:5 canvas (0.8), at `PlanStyling.fillScale(asset, 0.8f)`, with focus (0.9, 0.2). The placement is centerX 0.5, centerY 0.7111 and scale 1.4222 (each ± 1e-3).
- `centreFocusStaysCentred`: focus (0.5, 0.5) gives (0.5, 0.5).
- `aFrameThatDoesntFillStaysCentred`: scale 1 on a canvas it doesn't cover gives (0.5, 0.5) for any focus.

`BeatSnapTest` (beats every 0.5 s from the file's start, downbeats every 2 s, confidence 0.8, music starting at 0):
- `cutsMoveToTheNearestBeat`: photos of 2.1 s, 2.4 s and 3.2 s with no transitions. The cuts land at 2.0 s and 4.5 s, and the end at 8.0 s (it was 7.7 s).
- `theEndOutOfReachStays`: photos of 2.0 s, 2.5 s and 2.5 s end at 7.0 s, 1 s from both bar ends, and stay so.
- `musicStartShiftsTheBeats`: beats and downbeats 0.3 s later in the file, with the music starting at 0.3 s, give the same cuts and end as `cutsMoveToTheNearestBeat`.
- `aCutWithATransitionIsItsMiddle`: photos of 2.1 s and 2.0 s with a 0.5 s dissolve into the second. The second clip ends up starting at 1.75 s, so its cut is at 2.0 s.
- `aCutTheFootageCantReachStays`: a 2.4 s video clip whose source already ends at its asset's end stays 2.4 s long, because the beat at 2.5 s is out of its reach.
- `aWeakBeatIsNotSnapped`: confidence 0.2 leaves the track unchanged.

`EditBuilderTest`, with a fixture of two 10 s videos with sound and one photo:
- `segmentsBecomeMainTrackClipsInOrder`: three segments give three clips with their asset ids, source ranges and speeds, packed one after another.
- `gradeIsTheLookAtPointSixPlusCorrection`:
  - look "warm" gives `FilterChoice.builtin("warm", 0.6f)` and the adjustments from `PlanStyling.correction` over the segment's samples;
  - no look gives filter null with the same adjustments.
- `effectUsesThePanelDefaultStrength`: FILM gives `[EffectChoice(FILM, 0.5f)]`.
- `transitionsAreHalfASecondFittedToNeighbours`: two 2 s segments with DISSOLVE give a 500 ms transition; a 0.6 s segment before it gives 300 ms.
- `clipSoundIsOnOrOffBySegment`: sound false gives volume 0; true gives 1.
- `musicSitsUnderClipsThatKeepTheirSound`: with music, one segment with sound gives music volume 0.35; none gives 1.0.
- `neverSilent`: no music chosen and every segment's sound false give every video clip volume 1, and `forcedSound` true.
- `musicThatFailedToPrepareLeavesTheClipsSound`: `musicFailed = true` with every segment's sound false give no music track, every video clip volume 1, and `forcedSound` true.
- `lengthOverTheAskedIsTrimmedFromTheEnd`:
  - a chosen 30 s and segments making 40 s give `durationUs` 30 s exactly, with `trimmed` true;
  - 32 s is kept, with `trimmed` false.
- `shorterThanAskedIsKeptAndNoted`: a chosen 30 s and 22 s made give `durationUs` 22 s and `askedUs` 30 s.
- `aiChosenLengthIsCappedAtThreeMinutes`: 200 s made with no length chosen give 180 s.
- `titleRunsFromPointThreeForUpToThreeSeconds`: title "Raya" gives a text at 300 ms lasting 3 s, in `edit.style.title`'s style, placement and animation.
- `segmentTextsSitInTheLowerThird`:
  - "Selamat" on a 3 s clip starting at 2 s gives a text from 2.2 s lasting 2.6 s, at centerY 0.82, sized 0.6 × the title look's;
  - on a 1 s clip it lasts 0.8 s.
- `nameIsTheTitleElseTheFallback`.
- `aspectIsTheOverrideElseTheEditsElseTheSettingsRule`.
- `resolutionAndFrameRateComeFromTheRequest`.
- `photoMotionUsesTheTemplateZoom`: a photo with ZOOM_IN has the keyframes of `PlanStyling.photoMotion(length, fill, 1.12f, true, Rng(seed))` for the document's seed.
- `rebuildingForANewAspectKeepsTheMoments`: the same edit built at 9:16 and then with `aspect = R16_9` has the same source ranges, with a 16:9 canvas and new placements.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:autoedit:test --tests '*EditBuilderTest' --tests '*BeatSnapTest' --tests '*FocusFramingTest'`
Expected: FAIL on the unresolved `EditBuilder`, `BeatSnap` and `FocusFraming`.

- [ ] **Step 3: Implement `FocusFraming`, `BeatSnap` and `EditBuilder.build`**

Read `AutoEditPlanner.mainTrack`, `musicTrack`, `titleTrack` and `document` before writing; this task is their replacement, and Task 15 deletes them.

- [ ] **Step 4: Run them to verify they pass**

Run: `./gradlew --offline -q :core:autoedit:test`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/autoedit
git commit -F $SP/msg-t7.txt   # "Build a checked AI edit into a project: grades, framing, beat, sound, music and texts"
```

---

### Task 8: Pictures and sound written on the phone, and the Auto Edit cache

**Files:**
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/autoedit/PictureWriter.kt`
- Create: `core/media/src/main/kotlin/com/frameflow/studio/core/media/audio/AdtsHeader.kt`, `AacEncoder.kt`, `AdtsAacWriter.kt`
- Modify: `core/media/src/main/kotlin/com/frameflow/studio/core/media/audio/AacFileWriter.kt` (encodes through `AacEncoder`; its API is unchanged)
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/autoedit/RunInputWriter.kt`, `ClipSoundWriter.kt`, `AutoEditCache.kt`
- Modify: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/di/AiModule.kt` (bind `InputWriter`)
- Modify: `app/src/main/kotlin/com/frameflow/studio/StartupTasks.kt`
- Test: `core/media/src/test/kotlin/com/frameflow/studio/core/media/audio/AdtsHeaderTest.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/autoedit/AutoEditCacheTest.kt`
- Test: `app/src/test/kotlin/com/frameflow/studio/StartupTasksTest.kt`
- Device test: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/AutoEditInputsDeviceTest.kt`

**Interfaces:**
- Consumes:
  - `FrameSampler` / `FrameReader.exactFrame(atUs, widthPx): IntFrame?`, which gives upright frames;
  - `MediaBitmaps.photo(context, uri, maxSizePx, rotationDegrees)`;
  - `PcmDecoder.decode(uri, fromUs, toUs, sink)`; `MonoResampler(inputRate, channels)`;
  - `MediaKey`, `EditClip`, `EditPrompt.label` (Tasks 3–4).
- Produces:
  ```kotlin
  // core:media
  class PictureWriter @Inject constructor(@ApplicationContext context: Context, sampler: FrameSampler) {
      /** Each of [times] of [asset] (null: the photo itself) fitted in a [side]-pixel square and written as JPEG at [quality], drawn again from decoded pixels so no metadata goes with it. Returns the times written. */
      suspend fun write(asset: MediaAsset, times: List<Long?>, side: Int, quality: Int, target: (Long?) -> File): Set<Long?>
  }
  object AdtsHeader {
      /** The 7-byte ADTS header (MPEG-4, AAC-LC, no CRC) for a frame of [payloadLength] bytes. */
      fun header(payloadLength: Int, sampleRate: Int, channels: Int): ByteArray
  }
  internal class AacEncoder(sampleRate: Int, channels: Int, bitrate: Int) : Closeable  // MediaCodec AAC-LC: queue PCM, drain frames
  class AdtsAacWriter(output: OutputStream, sampleRate: Int = 16_000, channels: Int = 1, bitrate: Int = 24_000) : Closeable {
      fun write(samples: ShortArray, count: Int)
  }

  // core:ai
  data class WrittenInputs(val files: Map<MediaKey, File>, val missing: Set<MediaKey>, val pictureBytes: Long, val soundBytes: Long)
  interface InputWriter {
      suspend fun write(clips: List<EditClip>, pictures: List<MediaKey>, sound: Set<Int>, side: Int, folder: File, onWritten: (done: Int, total: Int) -> Unit): WrittenInputs
  }
  class RunInputWriter @Inject constructor(pictures: PictureWriter, sound: ClipSoundWriter) : InputWriter
  class ClipSoundWriter @Inject constructor(@ApplicationContext context: Context) {
      /** [asset]'s sound as mono 16 kHz AAC-LC at 24 kbit/s in ADTS. */
      suspend fun write(asset: MediaAsset, target: File): Boolean
  }
  @Singleton
  class AutoEditCache @Inject constructor(@ApplicationContext context: Context, clock: Clock) {
      fun newRun(): File                // a new folder in cacheDir/auto-edit/inputs/
      fun deleteRun(folder: File)
      fun saveAnswer(text: String): String
      fun readAnswer(name: String): String?
      fun deleteAnswer(name: String)
      fun sweep()                       // inputs/: everything; answers/: older than a day (P11)
  }
  ```
- `RunInputWriter`:
  - Pictures for Gemini use side 384 and JPEG quality 70; the caller passes the side (256 for Nano).
  - Files are named `c<clip>-<atMs>.jpg`, `c<clip>-photo.jpg` and `c<clip>.aac`.
  - Each video's pictures are written through one `FrameReader`, one decoded frame at a time.
  - A picture or sound that can't be written goes to `missing`; a clip with nothing written is still listed by the prompt.
  - Logs carry counts, bytes and milliseconds only.
- `ClipSoundWriter`: `PcmDecoder` → `MonoResampler` to 16 kHz → `AdtsAacWriter`, streamed.
- `AutoEditCache.readAnswer` and `deleteAnswer` accept only names it made, so a saved-state value can't point outside `answers/`.
- `StartupTasks` gains the step `attempt("sweep Auto Edit files") { autoEditCache.sweep() }` after "clear temporary files".

- [ ] **Step 1: Write the failing tests**

`AdtsHeaderTest`:
- `headerMatchesTheStandard`: `header(200, 16_000, 1)` is `FF F1 60 40 19 FF FC`.
- `stereoFortyEightKilohertz`: `header(371, 48_000, 2)` is `FF F1 4C 80 2F 5F FC` (sampling index 3, two channels, frame length 378).
- `unsupportedRateIsRefused`: `header(10, 12_345, 1)` throws `IllegalArgumentException`.

`AutoEditCacheTest` (Robolectric, a fixed `Clock`):
- `answersAreSavedAndReadBack`.
- `sweepEmptiesInputsAndKeepsAnswersForADay`: an answer saved 23 hours ago stays, one saved 25 hours ago goes, and every run folder goes.
- `namesThatAreNotItsOwnAreRefused`: `readAnswer("../projects/x")` is null, and `deleteAnswer` of it deletes nothing.

`StartupTasksTest`:
- `sweepsAutoEditFilesAfterTheTemporaryFiles`: the steps run in order, with "sweep Auto Edit files" after "clear temporary files".

`AutoEditInputsDeviceTest` (clips from `TestMedia`):
- `picturesAreDecodedAndFitInTheirSquare`: three times of `TestMedia.textureVideo` at side 384 give three JPEGs. Each decodes with its long side 384 and the clip's aspect within 1 px, and `ExifInterface` finds no tags in it.
- `portraitVideoPictureIsUpright`: the picture of `TestMedia.sideways(context, textureVideo)` is the unrotated clip's picture turned: its width is the other's height, and its height the other's width.
- `soundIsEncodedAsAdtsAndDecodesBackToTheRightLength`: the sound of `TestMedia.solidVideo(…)` gives an `.aac` file:
  - its first two bytes are `FF F1`;
  - `MediaExtractor` reads it as `audio/mp4a-latm` at 16,000 Hz, mono;
  - `PcmDecoder` decodes it to the clip's length ± 0.1 s.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest --tests '*AdtsHeaderTest' :core:ai:testDebugUnitTest --tests '*AutoEditCacheTest' :app:testDebugUnitTest --tests '*StartupTasksTest'`
Expected: FAIL on the unresolved `AdtsHeader` and `AutoEditCache`.

- [ ] **Step 3: Implement the writers, the encoder split and the cache**

Move `AacFileWriter`'s codec set-up and its queue and drain loop into `AacEncoder`; `AacFileWriter` then only muxes. Its existing tests and the voiceover device tests are the check that nothing changed.

- [ ] **Step 4: Run them to verify they pass, and compile the device tests**

Run: `./gradlew --offline -q :core:media:testDebugUnitTest :core:ai:testDebugUnitTest :app:testDebugUnitTest :core:media:assembleDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/media core/ai app
git commit -F $SP/msg-t8.txt   # "Write Auto Edit's pictures and ADTS sound on the phone, and keep runs and answers in their own cache"
```

---
### Task 9: The Gemini edit client

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/GeminiModelList.kt` (the model list paging, shared with Veo)
- Modify: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/GeminiVideoClient.kt` (`models()` reads through `GeminiModelList`; its API and tests are unchanged)
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/GeminiEditClient.kt`, `EditRequestBody.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/GeminiEditClientTest.kt`

**Interfaces:**
- Consumes:
  - `CloudHttp.send(provider, counts, use, readTimeoutMillis, build)` and `CloudUse` (Task 2);
  - `Prompt`, `PromptPart` (Task 4); `MediaKey` (Task 3);
  - the test bed `CloudBed` in `CloudFixtures.kt`: a MockWebServer, saved keys for every provider, GENERAL consent for each, and `used(provider)`.
- Produces:
  ```kotlin
  data class ListedModel(val name: String, val displayName: String, val methods: List<String>, val outputTokenLimit: Int?)
  internal object GeminiModelList {
      /** Up to 5 pages of 1,000, by nextPageToken; names that fail isModelName are dropped. */
      suspend fun read(http: CloudHttp, use: CloudUse): CloudOutcome<List<ListedModel>>
  }

  class GeminiEditClient @Inject constructor(private val http: CloudHttp) {
      /** The key's models, never counted and asking no consent (P10). */
      suspend fun models(): CloudOutcome<List<ListedModel>>
      /** One counted generateContent request; the answer's text without its thought parts. */
      suspend fun edit(
          model: String, prompt: Prompt, files: Map<MediaKey, File>,
          temperature: Float, seed: Int, maxOutputTokens: Int = MAX_OUTPUT_TOKENS,
          onSent: (sent: Long, total: Long) -> Unit,
      ): CloudOutcome<String>
      companion object {
          const val MAX_BODY_BYTES = 20_000_000L
          const val READ_TIMEOUT_MS = 180_000L
          const val MAX_OUTPUT_TOKENS = 32_768
      }
  }
  /** The request JSON, written to the sink as it goes, base64 included; its contentLength is exact; one-shot (P12). */
  internal class EditRequestBody(prompt: Prompt, files: Map<MediaKey, File>, temperature: Float, seed: Int, onSent: (Long, Long) -> Unit) : RequestBody
  ```
- Veo keeps `use = GENERAL` through `GeminiModelList.read(http, CloudUse.GENERAL)`.
- `edit` sends `POST v1beta/{model}:generateContent` with `send(GEMINI, counts = true, use = AUTO_EDIT, readTimeoutMillis = READ_TIMEOUT_MS)`.
  - The model name must pass `isModelName`, or the call is `Failed(UnexpectedAnswer)` without sending.
  - The body:
    - `systemInstruction.parts[0].text` = `prompt.system`;
    - `contents[0]` = `{role: "user", parts}`, where each `Text` is `{text}` and each `Media` is `{inlineData: {mimeType, data}}`, with `image/jpeg` for pictures and `audio/aac` for sound;
    - `generationConfig` = `{temperature, seed, maxOutputTokens, responseMimeType: "application/json", responseJsonSchema: prompt.schema}` (P3).
  - No `thinkingConfig` is sent: thinking is left to the model (§6.4).
  - Sending keeps the shared client's 120 s write timeout (§6.4).
  - A `Media` part whose file is missing from `files` is left out, with the label before it.
  - A body over `MAX_BODY_BYTES` is `Failed(TooLarge)` before anything is sent.
- The answer:
  - the text parts of `candidates[0].content.parts` are joined, skipping those with `"thought": true`;
  - `finishReason` SAFETY, BLOCKLIST, PROHIBITED_CONTENT or SPII, or any `promptFeedback.blockReason`, gives `ContentFiltered`;
  - MAX_TOKENS gives `UnexpectedAnswer`; so do no candidate and no text;
  - HTTP errors go through `CloudErrors.fromHttp`, as today.
- Logs carry the body's size, the time to send and the time to answer, never content.

- [ ] **Step 1: Write the failing tests**

`GeminiEditClientTest` (`CloudBed`, with `accounts.allow(GEMINI, AUTO_EDIT)` unless a test says otherwise):
- `postsToTheModelWithTheKeyHeader`: the request is `POST /v1beta/models/gemini-x-flash:generateContent`, with `x-goog-api-key` set to the saved key.
- `partsGoInOrderWithTheirMediaTypes`: a prompt of text, picture and sound gives parts `[{text}, {inlineData: image/jpeg, base64 of the file}, {inlineData: audio/aac, …}]`.
- `bodyIsStreamedWithItsExactLength`: the received body's length equals the request's `Content-Length`, and the last `onSent` call is `(total, total)`.
- `aBodyOverTwentyMegabytesIsRefusedBeforeSending`: files of 15.1 MB in all (over 20 MB as base64) give `Failed(TooLarge)`, and the server received no request.
- `generationConfigAsksForJsonWithTheSchema`: temperature 0.9, seed 42, `maxOutputTokens` 32768, `responseMimeType` "application/json", and `responseJsonSchema` equal to `prompt.schema`.
- `aLowerOutputCapIsSentAsGiven`: `maxOutputTokens = 8_192` gives `maxOutputTokens` 8192 in the body.
- `thoughtPartsAreSkipped`: parts `[{"text": "thinking…", "thought": true}, {"text": "{\"segments\":[]}"}]` give `Ok("{\"segments\":[]}")`.
- `filteredAnswersAreContentFiltered`: finishReason SAFETY, PROHIBITED_CONTENT and BLOCKLIST, and `promptFeedback.blockReason` "OTHER", each give `ContentFiltered`.
- `cutShortAnswerIsUnexpected`: finishReason MAX_TOKENS gives `Failed(UnexpectedAnswer)`.
- `httpErrorsAreMapped`: 429 with Retry-After 30 gives `TooManyRequests(30)`; 400 with API_KEY_INVALID gives `KeyRejected`; 413 gives `TooLarge`.
- `editCountsAndAsksForAutoEditConsent`: a successful edit adds one to `used(GEMINI)`. With CloudBed's GENERAL consent only, it gives `Failed(NeedsConsent)` and nothing is sent.
- `modelsAreListedWithoutConsentOrCounting`: with no consent at all, `models()` returns the list (two pages joined by `nextPageToken`), and nothing is counted.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*GeminiEditClientTest'`
Expected: FAIL on the unresolved `GeminiEditClient`.

- [ ] **Step 3: Implement `GeminiModelList`, `EditRequestBody` and `GeminiEditClient`**

`EditRequestBody.writeTo`:
- writes the JSON with `BufferedSink`;
- encodes each file with `java.util.Base64.getEncoder().wrap(sink.outputStream())`, without closing the sink;
- counts bytes through a forwarding sink for `onSent`.

`contentLength()` adds up the fixed JSON and `4 × ceil(size / 3)` for each file.

- [ ] **Step 4: Run them to verify they pass, with Veo's tests**

Run: `./gradlew --offline -q :core:ai:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/ai
git commit -F $SP/msg-t9.txt   # "Send Auto Edit's pictures and sound to Gemini in one streamed request and read its answer"
```

---

### Task 10: The model for Auto Edit, and Gemini's Settings rows

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/GeminiEditModels.kt`, `GeminiEditModelStore.kt`, `GeminiEditModelChooser.kt`
- Modify: `core/ui/src/main/kotlin/com/frameflow/studio/core/ui/cloud/ConsentDialog.kt`, and `core/ui/src/main/res/values{,-in,-ms}/strings.xml`
- Modify: `feature/settings/src/main/kotlin/com/frameflow/studio/feature/settings/ai/AiProvidersViewModel.kt`, `AiProvidersScreen.kt`, and `feature/settings/src/main/res/values{,-in,-ms}/strings.xml`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/GeminiEditModelsTest.kt`, `GeminiEditModelChooserTest.kt`
- Test: `core/ui/src/test/kotlin/com/frameflow/studio/core/ui/cloud/ConsentDialogTest.kt`
- Test: `feature/settings/src/test/kotlin/com/frameflow/studio/feature/settings/ai/AiProvidersViewModelTest.kt`, `AiProvidersScreenTest.kt`

**Interfaces:**
- Consumes: `GeminiEditClient.models()` and `ListedModel` (Task 9); `CloudUse`, `CloudAccounts.takeBack(provider, use)` (Task 2).
- Produces:
  ```kotlin
  @Serializable data class GeminiModel(val name: String, val displayName: String, val outputTokenLimit: Int? = null)
  object GeminiEditModels {
      /** Models with generateContent named models/gemini-…, without image, tts, audio, live, embedding, aqa, computer-use or robotics in the name. */
      fun eligible(models: List<ListedModel>): List<GeminiModel>
      /** A name ending in -flash-latest; else the highest non-Lite Flash, stable before preview; else the highest version, stable before preview. */
      fun default(models: List<GeminiModel>): GeminiModel?
      /** The saved choice while it is still listed, else the default. */
      fun resolve(models: List<GeminiModel>, saved: String?): GeminiModel?
  }
  @Singleton
  class GeminiEditModelStore @Inject constructor(@AiCloudPreferences store: DataStore<Preferences>, clock: Clock) {
      val choice: Flow<String?>
      val models: Flow<List<GeminiModel>>
      suspend fun fresh(): Boolean        // saved within a day
      suspend fun save(models: List<GeminiModel>)
      suspend fun choose(name: String)
  }
  class GeminiEditModelChooser @Inject constructor(client: GeminiEditClient, store: GeminiEditModelStore) {
      /** The model the next request uses. The list is read first when the saved one is missing or older than a day. */
      suspend fun current(): CloudOutcome<GeminiModel>
      /** The list for Settings, always read fresh and saved. */
      suspend fun list(): CloudOutcome<List<GeminiModel>>
  }
  @Composable fun ConsentDialog(provider: AiProviderId, use: CloudUse = CloudUse.GENERAL, onAllow: () -> Unit, onCancel: () -> Unit)
  ```
- The store's keys are `gemini_edit_models`, `gemini_edit_models_at` and `gemini_edit_choice`, following `VeoModelStore`.
- The version is read with `gemini-(\d+)(?:\.(\d+))?`. "preview" or "exp" in the name marks a preview.
- An empty eligible list gives `Failed(UnexpectedAnswer)` from `current()`.
- `ConsentDialog` with `use = AUTO_EDIT` shows `cloud_consent_gemini_auto_edit`, followed by the existing terms line:
  > Send to Google Gemini? Small pictures from your clips (not the whole videos) and their sound go to generativelanguage.googleapis.com, so Gemini can choose the moments and make the edit. With a key on Google's free tier, Google may use what you send to improve its products, and people may review it.
- `AiProvidersUiState` gains:
  - `askingUse: CloudUse = GENERAL`;
  - `autoEditModel: String?` (the display name);
  - `modelChoice: List<GeminiModel>?` (open while not null);
  - `loadingModels: Boolean`;
  - `modelsError: CloudError?`.
- The view model gains `askToAllow(provider, use = GENERAL)`, `takeBack(provider, use = GENERAL)`, `chooseAutoEditModel()`, `setAutoEditModel(name)` and `closeModelChoice()`.
- The Gemini section, with a key saved, shows:
  - two "Allowed to send" switches: "Video (Veo)" (`allowed_GEMINI`) and "Auto Edit" (`allowed_GEMINI_AUTO_EDIT`). Turning one on asks its own consent; turning one off takes back only that use.
  - "Model for Auto Edit" (`model_auto_edit_GEMINI`), showing the chosen model's name, or "Chosen when you first use Auto Edit". Tapping it reads the list and opens a choice dialog; an error shows `cloudErrorText`.
- New strings:
  - `ai_providers_allowed_video` "Video (Veo)";
  - `ai_providers_allowed_auto_edit` "Auto Edit";
  - `ai_providers_model_auto_edit` "Model for Auto Edit";
  - `ai_providers_model_auto_edit_later` "Chosen when you first use Auto Edit";
  - `cloud_consent_gemini_auto_edit` (above).

- [ ] **Step 1: Write the failing tests**

`GeminiEditModelsTest`:
- `eligibleKeepsGenerateContentGeminiModelsOnly`: from `models/gemini-2.5-flash` (generateContent), `models/gemini-2.5-flash-image`, `models/gemini-2.5-flash-preview-tts`, `models/gemini-embedding-001`, `models/veo-3.0-generate-001`, `models/gemini-live-2.5-flash`, `models/gemma-3-27b-it`, `models/gemini-2.5-pro` (countTokens only), `models/aqa`, `models/gemini-2.5-computer-use-preview` and `models/gemini-robotics-er-1.5-preview`, only `models/gemini-2.5-flash` is kept, with its `outputTokenLimit`.
- `flashLatestAliasIsTheDefault`: [gemini-2.5-pro, gemini-flash-latest, gemini-3.8-flash] gives gemini-flash-latest.
- `highestStableFlashWithoutAnAlias`: [gemini-2.5-flash, gemini-3.8-flash-preview-05-20, gemini-3.0-flash, gemini-3.8-flash-lite] gives gemini-3.0-flash.
- `previewFlashWhenThereIsNoStableOne`: [gemini-3.8-flash-preview, gemini-2.5-pro] gives gemini-3.8-flash-preview.
- `highestVersionWithoutAFlash`: [gemini-2.5-pro, gemini-3.0-pro] gives gemini-3.0-pro.
- `aSavedModelThatLeftTheListGivesWayToTheDefault`: `resolve(list, saved = "models/gemini-old")` is the default, and `resolve(list, saved = <listed>)` is that model.

`GeminiEditModelChooserTest` (`CloudBed`, and a store on `MemoryPreferences` with CloudBed's clock):
- `currentReadsTheListBeforeTheFirstRequest`: with an empty store, `current()` reads the list once, saves it and returns the default.
- `currentUsesTheSavedListWithinADay`: no request is made.
- `listIsAlwaysReadFresh`.
- `aFailedListIsPassedOn`: 401 gives `Failed(KeyRejected)`.

`ConsentDialogTest`:
- `autoEditConsentSaysWhatIsSent`: with `use = AUTO_EDIT`, the dialog shows "Small pictures from your clips (not the whole videos) and their sound" and the terms line.

`AiProvidersViewModelTest`:
- `turningOnAutoEditAsksItsOwnConsent`: `askToAllow(GEMINI, AUTO_EDIT)` then `allow()` records `(GEMINI, AUTO_EDIT)`.
- `takingBackAutoEditKeepsVideo`: `takeBack(GEMINI, AUTO_EDIT)` leaves `allowed` true.
- `choosingTheModelReadsTheListAndSavesTheChoice`: `chooseAutoEditModel()` gives `modelChoice` with the eligible models, and `setAutoEditModel(name)` saves it and closes the dialog.
- `aListThatFailsIsShown`: `modelsError` is the error, and `modelChoice` is null.

`AiProvidersScreenTest`:
- `geminiShowsTwoAllowedSwitchesAndTheModelRow`: with a Gemini key, nodes `allowed_GEMINI`, `allowed_GEMINI_AUTO_EDIT` and `model_auto_edit_GEMINI` exist.
- `theAutoEditSwitchOpensItsConsent`: tapping `allowed_GEMINI_AUTO_EDIT` shows the Auto Edit consent text.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*GeminiEditModel*' :core:ui:testDebugUnitTest --tests '*ConsentDialogTest' :feature:settings:testDebugUnitTest --tests '*AiProviders*'`
Expected: FAIL on the unresolved `GeminiEditModels`, `GeminiEditModelChooser` and the new view-model members.

- [ ] **Step 3: Implement the model choice, the dialog's text and the Settings rows**

Use `VeoModels` and `VeoModelStore` as the patterns, and `ProviderChoice.GroqModelChoice` for the dialog.

- [ ] **Step 4: Run them to verify they pass, and run the modules**

Run: `./gradlew --offline -q :core:ai:testDebugUnitTest :core:ui:testDebugUnitTest :feature:settings:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/ai core/ui feature/settings
git commit -F $SP/msg-t10.txt   # "Choose Auto Edit's Gemini model from the key's list, and give Auto Edit its own consent switch"
```

---

### Task 11: Gemini Nano

**Files:**
- Modify: `gradle/libs.versions.toml` (`mlkitPrompt = "1.0.0"`; `mlkit-genai-prompt = { group = "com.google.mlkit", name = "genai-prompt", version.ref = "mlkitPrompt" }`), `core/ai/build.gradle.kts`
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/nano/NanoModel.kt`, `MlKitNanoModel.kt`, `NanoErrors.kt`, `NanoMemory.kt`, `NanoPrompt.kt`, `NanoEditor.kt`
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/autoedit/EditRunner.kt`, holding only `RunStage` for now (Task 12 adds the rest)
- Modify: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/engine/DefaultAiEngines.kt`, `EngineInstaller.kt`'s implementation, and `di/AiModule.kt`
- Create: `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeNanoModel.kt`
- Modify: `feature/settings/src/main/kotlin/com/frameflow/studio/feature/settings/ai/AiOnPhoneViewModel.kt`, `AiOnPhoneScreen.kt`, and `feature/settings/src/main/res/values{,-in,-ms}/strings.xml`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/nano/NanoErrorsTest.kt`, `NanoPromptTest.kt`, `NanoEditorTest.kt`; `engine/DefaultAiEnginesTest.kt`
- Test: `feature/settings/src/test/kotlin/com/frameflow/studio/feature/settings/ai/AiOnPhoneViewModelTest.kt`, `AiOnPhoneScreenTest.kt`
- Device test: `core/ai/src/androidTest/kotlin/com/frameflow/studio/core/ai/NanoDeviceTest.kt`

**Interfaces:**
- Consumes: `PromptInput`, `MediaKey`, `EditPrompt.label` (Tasks 3–4); `PictureNotes` (Task 5); `EngineState`, `EngineStatus`, `UnavailableReason`.
- Produces:
  ```kotlin
  enum class NanoError { BUSY, FAILED, DOWNLOAD_FAILED, REFUSES_PICTURES, NOT_AVAILABLE }
  sealed interface NanoReply {
      data class Text(val text: String, val cutShort: Boolean) : NanoReply
      data class Failed(val error: NanoError) : NanoReply
  }
  interface NanoModel {
      suspend fun status(): EngineState
      /** Downloads the model with the API's own progress (0–1); null once it is ready. */
      suspend fun download(onProgress: (Float) -> Unit): NanoError?
      suspend fun tokenLimit(): Int?
      suspend fun countTokens(prompt: String): Int?
      /** One picture, described with at most 64 output tokens. */
      suspend fun describe(jpeg: ByteArray, prompt: String): NanoReply
      /** The plan, with at most 256 output tokens (P4). */
      suspend fun plan(prompt: String): NanoReply
  }
  object NanoErrors { fun of(code: Int, describing: Boolean): NanoError }
  @Singleton
  class NanoMemory @Inject constructor(@AiCloudPreferences store: DataStore<Preferences>) {
      val refusesPictures: Flow<Boolean>        // key "nano_refuses_pictures"
      suspend fun rememberRefusesPictures()
  }
  object NanoPrompt {
      const val DESCRIBE_WORDS = 12
      const val MAX_SEGMENTS = 12
      const val DEFAULT_TOKEN_LIMIT = 4_000
      fun describe(): String
      /** The plan request: the clips' facts, each kept picture's label with its note and score, the choices and the line format of NanoLines. */
      fun plan(input: PromptInput, notes: Map<MediaKey, PictureNote>, keep: Set<MediaKey>): String
  }
  sealed interface NanoOutcome {
      data class Plan(val text: String) : NanoOutcome     // for NanoLines.read
      data class Failed(val error: NanoError) : NanoOutcome
  }
  class NanoEditor @Inject constructor(model: NanoModel, memory: NanoMemory, clock: Clock) {
      suspend fun edit(input: PromptInput, files: Map<MediaKey, File>, onStage: (RunStage) -> Unit): NanoOutcome
  }
  ```
- `RunStage` is as Task 12's Interfaces block gives it.
- `FakeNanoModel` (core:testing) holds a scripted `status`, `tokenLimit` and `countTokens`, a queue of `describe` replies and one `plan` reply. It records each call with its prompt and JPEG size.
- `NanoErrors.of`:
  - BUSY (9), PER_APP_BATTERY_USE_QUOTA_EXCEEDED (27) and BACKGROUND_USE_BLOCKED (30) give BUSY;
  - NOT_SUPPORTED (16) and INVALID_INPUT_IMAGE (−102) give REFUSES_PICTURES when describing, else FAILED;
  - NOT_AVAILABLE (8), FEATURE_NOT_FOUND (606), AICORE_INCOMPATIBLE (−101) and NEEDS_SYSTEM_UPDATE (604) give NOT_AVAILABLE;
  - every other code gives FAILED.
- `MlKitNanoModel`:
  - It wraps `Generation.getClient()` and the request builder `generateContentRequest(ImagePart(bytes), TextPart(prompt)) { maxOutputTokens = 64 }` (256 for the plan).
  - `checkStatus()`'s AVAILABLE gives `EngineState.READY`; DOWNLOADABLE, DOWNLOADING and UNAVAILABLE give their namesakes.
  - `download()` collects `DownloadStarted(bytesToDownload)`, `DownloadProgress(totalBytesDownloaded)`, `DownloadCompleted` and `DownloadFailed`.
  - Finish reason MAX_TOKENS (1) sets `cutShort`.
  - Exceptions become `NanoErrors.of(e.errorCode, describing)`. Any other `Throwable` from `checkStatus` reads as UNAVAILABLE.
  - Read the exact class and package names from `javap` on `$SP/genai-prompt-x/classes.jar` before writing it.
- `NanoEditor.edit`:
  1. Each picture is described alone, in order, with `onStage(Looking(done, total))`.
     - REFUSES_PICTURES on any picture: `memory.rememberRefusesPictures()`, then `Failed(REFUSES_PICTURES)`.
     - BUSY stops with `Failed(BUSY)`.
     - FAILED, or a reply `PictureNotes` can't read, leaves that picture without a note (score 0).
  2. `onStage(Thinking(clock.millis()))`. The plan prompt keeps every picture.
  3. While `countTokens(prompt)` is over `tokenLimit() ?: DEFAULT_TOKEN_LIMIT`, the lowest-scored remaining picture is dropped (ties: the later one first) and the prompt is counted again.
  4. `plan(prompt)`: a reply cut short loses its last line (P4); a failure is passed on.
- `DefaultAiEngines`:
  - `GEMINI_NANO` is UNAVAILABLE (NOT_SUPPORTED) when `memory.refusesPictures`, else `nano.status()`;
  - the installer's `install(GEMINI_NANO, onProgress)` calls `nano.download(onProgress)`.
- Settings › AI on this phone gains the row "Gemini Nano (Auto Edit)" (`ai_on_phone_nano`), with its status and Download, through the existing `ModelRow`. `AiOnPhoneUiState` gains `nano: EngineRow`.

- [ ] **Step 1: Write the failing tests**

`NanoErrorsTest`:
- `codesMapToWhatThePersonIsTold`: each code listed above maps as stated, and 15 (RESPONSE_GENERATION_ERROR) gives FAILED.

`NanoPromptTest`:
- `describeAsksForTwelveWordsAndAScore`: the prompt contains "12 words" and the `{"d", "s"}` shape.
- `planListsPicturesWithTheirNotes`: the prompt contains "[clip 1 · 0.5 s] a beach at sunset (8)", the choices' lines from Task 4, and "at most 12". It contains nothing about focus or effects.
- `nanoNumbersUseADot`: under the `id-ID` default locale, the prompt contains "0.5 s" and not "0,5".

`NanoEditorTest` (`FakeNanoModel` with scripted replies):
- `eachPictureIsDescribedAloneThenOnePlanIsAsked`: three pictures give three `describe` calls with one JPEG each, then one `plan`. The stages are Looking(1, 3), Looking(2, 3), Looking(3, 3), then Thinking.
- `aPhoneThatRefusesPicturesIsRemembered`: a first `describe` giving REFUSES_PICTURES gives `Failed(REFUSES_PICTURES)`. `memory.refusesPictures` is then true, and `plan` was never called.
- `busyStopsTheEdit`.
- `promptIsTrimmedToTheTokenLimitDroppingLowScoresFirst`: four pictures scored 9, 2, 7 and 5, with token limit 100 and `countTokens` = prompt length ÷ 10. The picture scored 2 is the first dropped, and the final prompt counts at most 100.
- `aPlanCutShortDropsItsLastLine`: `Text("1 0 3\n2 4 7\n3 1", cutShort = true)` gives `Plan("1 0 3\n2 4 7")`.

`DefaultAiEnginesTest`:
- `geminiNanoFollowsTheModelsStatus`: DOWNLOADABLE from the fake model gives DOWNLOADABLE.
- `aNanoThatRefusesPicturesIsNotOnThisPhone`: with the memory set, UNAVAILABLE.
- The Task 1 test `geminiNanoIsNotOnThisPhoneYet` is renamed `geminiNanoUnavailableFromTheModelIsNotOnThisPhone` and uses an UNAVAILABLE fake.

`AiOnPhoneViewModelTest` / `AiOnPhoneScreenTest`:
- `nanoRowShowsItsStatus`: UNAVAILABLE shows "Not on this phone"; DOWNLOADABLE shows Download.
- `downloadingNanoShowsProgress`: Download calls `install(GEMINI_NANO)`, and the progress is shown.

`NanoDeviceTest`:
- `nanoIsNotOnTheEmulator`: on the CI emulators `DefaultAiEngines.states()[GEMINI_NANO]` is UNAVAILABLE. If a run reports another state, the test logs it and fails: never skip it.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew -q :core:ai:testDebugUnitTest --tests '*.nano.*' --tests '*DefaultAiEnginesTest' :feature:settings:testDebugUnitTest --tests '*AiOnPhone*'` (online once, for the new library)
Expected: FAIL on the unresolved `NanoModel`, `NanoEditor` and `NanoErrors`.

- [ ] **Step 3: Implement Gemini Nano, its status and its row**

- [ ] **Step 4: Run them to verify they pass, and check the manifest and the APK**

Run: `./gradlew --offline -q :core:ai:testDebugUnitTest :feature:settings:testDebugUnitTest :core:ai:assembleDebugAndroidTest :app:assemblePreview`
Expected: PASS. Then check the merged manifest:
- `grep -c "aicore" app/build/intermediates/merged_manifests/preview/processPreviewManifest/AndroidManifest.xml` is at least 1;
- the `com.google.android.apps.aicore.service.BIND_SERVICE` permission is listed;
- `python3 -I .github/scripts/check-16kb.py app/build/outputs/apk/preview/*.apk` passes, as the AAR ships no native code.

Ledger the APK size before and after.

- [ ] **Step 5: Commit**

```bash
git add gradle/libs.versions.toml core/ai core/testing feature/settings
git commit -F $SP/msg-t11.txt   # "Run Auto Edit on Gemini Nano where the phone has it, in two steps without sound"
```

---

### Task 12: The runner, and which AI is available

**Files:**
- Modify: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/autoedit/EditRunner.kt` (begun in Task 11)
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/autoedit/DefaultEditRunner.kt`, `AutoEditAvailability.kt`
- Modify: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/di/AiModule.kt`
- Create: `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeEditRunner.kt`, `FakeAutoEditAvailability.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/autoedit/DefaultEditRunnerTest.kt`, `AutoEditAvailabilityTest.kt`

**Interfaces:**
- Consumes:
  - `PicturePlan`, `SoundPlan`, `EditPrompt`, `PromptInput`, `PersonMusic`, `EditChoices`, `EditEngine` (Tasks 3–4);
  - `InputWriter`, `AutoEditCache` (Task 8); `GeminiEditClient` (Task 9); `GeminiEditModelChooser`, `GeminiEditModelStore` (Task 10);
  - `NanoModel`, `NanoEditor`, `NanoMemory` (Task 11); `CloudGate` (Task 2); `CloudAccounts.accounts`; `AiEngines`;
  - `AppLocales` (`appLanguage: String?`, `phone: Locale`).
- Produces:
  ```kotlin
  sealed interface RunStage {
      data class Preparing(val done: Int, val total: Int) : RunStage
      data class Downloading(val progress: Float) : RunStage
      data class Sending(val sent: Long, val total: Long) : RunStage
      data class Looking(val done: Int, val total: Int) : RunStage
      data class Thinking(val sinceMillis: Long) : RunStage
  }
  @Serializable data class UsedEngine(val engine: EditEngine, val model: String?)  // the Gemini model's display name
  sealed interface RunFailure {
      data class Cloud(val error: CloudError) : RunFailure
      data class Nano(val error: NanoError) : RunFailure
      data object Unusable : RunFailure
  }
  sealed interface RunResult {
      data class Answer(val text: String, val answerFile: String, val engine: UsedEngine) : RunResult
      data class Failed(val failure: RunFailure) : RunResult
  }
  data class RunRequest(
      val clips: List<EditClip>, val choices: EditChoices, val engine: EditEngine,
      val personMusic: PersonMusic?, val previous: String?,
  )
  interface EditRunner { suspend fun run(request: RunRequest, onStage: (RunStage) -> Unit): RunResult }
  class DefaultEditRunner @Inject constructor(/* the consumed parts above, and Clock */) : EditRunner

  enum class NanoAvailability { READY, DOWNLOAD_FIRST, NOT_ON_THIS_PHONE }
  data class AutoEditEngines(val gemini: Boolean, val geminiModel: String?, val nano: NanoAvailability) {
      val any: Boolean get() = gemini || nano != NanoAvailability.NOT_ON_THIS_PHONE
  }
  interface AutoEditAvailability { val engines: Flow<AutoEditEngines> }
  class DefaultAutoEditAvailability @Inject constructor(accounts: CloudAccounts, engines: AiEngines, models: GeminiEditModelStore) : AutoEditAvailability

  // core:testing
  class FakeEditRunner : EditRunner {
      val requests: MutableList<RunRequest>
      var stages: List<RunStage>          // emitted in order
      var result: RunResult               // returned after the stages
      var hold: CompletableDeferred<Unit>? // when set, the run waits on it after its stages, so a test can cancel mid-run
  }
  class FakeAutoEditAvailability(initial: AutoEditEngines = AutoEditEngines(false, null, NanoAvailability.NOT_ON_THIS_PHONE)) : AutoEditAvailability {
      val state: MutableStateFlow<AutoEditEngines>
  }
  ```
- Gemini runs:
  1. `gate.refusal(GEMINI, counts = true, AUTO_EDIT)`: a refusal ends the run as `Failed(Cloud(it))` before anything is prepared.
  2. `chooser.current()`.
  3. `folder = cache.newRun()`; `inputs.write(clips, PicturePlan.forGemini(clips), SoundPlan.forGemini(clips), side = 384, folder) { Preparing }`.
  4. `EditPrompt.build(…)`, with the pictures and sound actually written, and the app language named in English: `Locale.forLanguageTag(appLanguage ?: phone.toLanguageTag()).getDisplayLanguage(Locale.ENGLISH)`.
  5. `client.edit(model.name, prompt, files, temperature = if (previous != null) 1.0f else 0.9f, seed = Random.nextInt(), maxOutputTokens = min(MAX_OUTPUT_TOKENS, model.outputTokenLimit ?: MAX_OUTPUT_TOKENS), onSent)`. `onSent` emits `Sending`, and `Thinking(now)` once every byte is sent.
  6. `Ok(text)` → `Answer(text, cache.saveAnswer(text), UsedEngine(GEMINI, model.displayName))`. `Failed(UnexpectedAnswer)` → `Failed(Unusable)`; any other error → `Failed(Cloud(error))`.
  7. In `finally`: `cache.deleteRun(folder)`.
- Nano runs:
  1. `nano.status()`, together with `memory.refusesPictures`: not on this phone → `Failed(Nano(NOT_AVAILABLE))`.
  2. DOWNLOADABLE → `nano.download { Downloading(it) }`; an error → `Failed(Nano(DOWNLOAD_FAILED))`.
  3. `inputs.write(clips, PicturePlan.forNano(clips), emptySet(), side = 256, folder) { Preparing }`.
  4. `nanoEditor.edit(input, files, onStage)` → `Answer(text, cache.saveAnswer(text), UsedEngine(NANO, null))`, or `Failed(Nano(error))`.
  5. The run folder is deleted in `finally`.
- `DefaultAutoEditAvailability`:
  - `gemini` is the Gemini key's state SAVED;
  - `geminiModel` is the saved choice's display name, resolved against the saved list;
  - `nano` is READY for READY, DOWNLOAD_FIRST for DOWNLOADABLE or DOWNLOADING, else NOT_ON_THIS_PHONE.

- [ ] **Step 1: Write the failing tests**

`DefaultEditRunnerTest`:
- Set-up: `CloudBed` with AUTO_EDIT consent, a fake `InputWriter` that writes small files into the run folder, `FakeNanoModel`, `FakeAppLocales`, and a store holding one Gemini model.
- `geminiRunPreparesSendsAndSavesTheAnswer`:
  - the stages come in the order Preparing…, Sending…, Thinking;
  - the result is `Answer`, with the server's text, a file that `readAnswer` gives back, and `UsedEngine(GEMINI, "Gemini 3.0 Flash")`.
- `inputsAreDeletedWhateverHappens`: after a success, after a 500 and after a cancelled run, the run folder is gone.
- `aRefusalStopsBeforePreparing`: `NeedsConsent` gives `Failed(Cloud(NeedsConsent))`, and the writer was never called.
- `aCutShortAnswerIsUnusable`: finishReason MAX_TOKENS gives `Failed(Unusable)`.
- `outputCapIsTheModelsWhenLower`: a saved model with `outputTokenLimit` 8192 gives a request with `maxOutputTokens` 8192; one with 65536 gives 32768.
- `tryAgainUsesTemperatureOneAndANewSeed`: two runs, the second with `previous`. The request bodies have temperatures 0.9 and 1.0 and different seeds.
- `nanoDownloadsFirstWhenNeeded`: DOWNLOADABLE gives Downloading stages, then Looking, then Thinking, and `Answer` with engine NANO.
- `nanoNotOnThePhoneFailsAtOnce`: `Failed(Nano(NOT_AVAILABLE))`, with nothing prepared.
- `theAppLanguageIsNamedInEnglish`: with `appLanguage = "ms"`, the Gemini request's system text contains "in Malay" for an empty description.

`AutoEditAvailabilityTest`:
- `noKeyAndNoNanoIsNoAi`: `any` is false.
- `aKeyIsGemini`.
- `downloadableNanoCanBeDownloadedFirst`.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*.autoedit.*'`
Expected: FAIL on the unresolved `DefaultEditRunner` and `DefaultAutoEditAvailability`.

- [ ] **Step 3: Implement the runner, the availability and their bindings**

- [ ] **Step 4: Run them to verify they pass**

Run: `./gradlew --offline -q :core:ai:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/ai core/testing
git commit -F $SP/msg-t12.txt   # "Run an AI edit end to end with Gemini or Gemini Nano, and say which AI is available"
```

---

### Task 13: The Auto Edit view model

**Files:**
- Create: `feature/autoedit/src/main/kotlin/com/frameflow/studio/feature/autoedit/AiEditUiState.kt`, `AiEditViewModel.kt`
- Test: `feature/autoedit/src/test/kotlin/com/frameflow/studio/feature/autoedit/AiEditViewModelTest.kt`

**Interfaces:**
- Consumes:
  - `EditRunner`, `RunRequest`, `RunStage`, `RunResult`, `RunFailure`, `UsedEngine`, `AutoEditAvailability`, `AutoEditEngines`, `NanoAvailability`, `AutoEditCache` (Tasks 8, 12);
  - `AnswerReader`, `NanoLines`, `AnswerChecker`, `EditBuilder`, `BuildRequest`, `BuiltEdit` (Tasks 5–7);
  - `EditClips`, `EditChoices`, `PersonMusic` (Tasks 3–4);
  - `CloudGate` (Task 2);
  - existing: `EditMaterials.look(uris, dates, onProgress)` and `.music(choice, startBar, onStatus)`, `MadeMusic`, `MusicStatus`, `PreviewInSight`, `CompositionFactory`, `PreviewPlayerFactory`, `ImportMediaUseCase.saveGenerated(document)`, `SettingsRepository`, `IdGenerator`, `Clock`, `AutoEditRoute`.
- Produces:
  ```kotlin
  sealed interface AiEditStage {
      data class Looking(val done: Int, val total: Int) : AiEditStage
      data object NothingReadable : AiEditStage
      data object Setup : AiEditStage
      data class Working(val step: WorkStep, val sent: Boolean) : AiEditStage
      data object Result : AiEditStage
      data class Failed(val failure: RunFailure) : AiEditStage
      data object Interrupted : AiEditStage
  }
  sealed interface WorkStep {
      data class Run(val stage: RunStage) : WorkStep
      data object Building : WorkStep
  }
  data class ResultSummary(
      val durationUs: Long, val moments: Int, val clipsUsed: Int, val engine: UsedEngine,
      val summary: String, val style: AutoEditStyle, val look: String?, val musicTitle: String?,
      val unusedClips: Int, val askedUs: Long?, val withoutSound: Boolean, val musicFailed: Boolean,
  )
  data class AiEditUiState(
      val stage: AiEditStage,
      val itemCount: Int = 0, val totalUs: Long = 0, val unreadable: Int = 0,
      val choices: EditChoices = EditChoices(),
      val engine: EditEngine? = null,               // the effective engine
      val engines: AutoEditEngines? = null,
      val musicStatus: MusicStatus = MusicStatus.NONE,
      val asking: Boolean = false,                  // the consent dialog
      val confirmingLeave: Boolean = false,         // "Stop the AI edit?"
      val result: ResultSummary? = null,
      val resultAspect: AspectChoice? = null,
      val resultMusic: MusicChoice? = null,
      val positionUs: Long = 0, val durationUs: Long = 0, val playing: Boolean = false, val saving: Boolean = false,
  ) { val needsAi: Boolean get() = engines?.any == false }

  sealed interface AiEditEffect {
      data class OpenEditor(val projectId: String) : AiEditEffect
      data class OpenExport(val projectId: String) : AiEditEffect
      data object PickMusic : AiEditEffect
      data object Leave : AiEditEffect
      data class ShowMessage(val message: AiEditMessage) : AiEditEffect
  }
  enum class AiEditMessage { MUSIC_FAILED, SAVE_FAILED, STOPPED_AFTER_SENDING }

  @HiltViewModel(assistedFactory = AiEditViewModel.Factory::class)
  internal class AiEditViewModel @AssistedInject constructor(@Assisted route: AutoEditRoute, /* … */) : ViewModel() {
      val uiState: StateFlow<AiEditUiState>; val effects: Flow<AiEditEffect>; val player: StateFlow<Player?>
      fun setDescription(text: String); fun setEngine(engine: EditEngine); fun setStyle(style: AutoEditStyle?)
      fun setAspect(aspect: AspectChoice?); fun setLength(seconds: Int?); fun setMusic(music: MusicChoice?)
      fun pickFromPhone(); fun onMusicPicked(uri: String, name: String)
      fun make(); fun allow(); fun refuse(); fun cancel(); fun tryAgain(); fun changeSettings()
      fun setResultAspect(aspect: AspectChoice); fun setResultMusic(music: MusicChoice)
      fun back(); fun confirmLeave(); fun stay()
      fun togglePlay(); fun seekTo(positionUs: Long); fun onStart(); fun onStop()
      /** Saves the edit as a new project, named [fallbackName] when the AI gave no title, and opens it. */
      fun edit(fallbackName: String); fun export(fallbackName: String)
      @AssistedFactory interface Factory { fun create(route: AutoEditRoute): AiEditViewModel }
  }
  ```
- Saved state keys:
  - `choices` (JSON of `EditChoices`), `answer` (the answer file's name), `engine_used` (JSON of `UsedEngine`);
  - `working` (true while a request is on its way), `previous_summary`;
  - `result_aspect`, `result_music` (JSON).
- After Looking:
  - a readable saved `answer` is rebuilt to Result, with no request;
  - otherwise `working == true` shows Interrupted;
  - otherwise Setup.
- The effective engine is `choices.engine` while it is usable, else GEMINI with a key, else NANO when it isn't NOT_ON_THIS_PHONE.
- `make()`:
  1. With GEMINI and the gate answering `NeedsConsent` for AUTO_EDIT, `asking = true`; `allow()` calls `gate.allow(GEMINI, AUTO_EDIT)` and makes again, and `refuse()` stays in Setup.
  2. The person's own music (`Library` or `Phone`) is prepared first through `EditMaterials.music`, with its statuses. If it fails, the view model stays in Setup with `MUSIC_FAILED`, and nothing is sent.
  3. `working = true`. The run's stages show as `Working(Run(stage), sent)`, where `sent` turns true at the first Sending or Looking stage.
  4. On `Answer`:
     - save `answer` and `engine_used`, and set `working = false`;
     - `Working(Building)`: read with `AnswerReader` (GEMINI) or `NanoLines` (NANO), then `AnswerChecker.check`. Null → `Failed(Unusable)`, and the answer is deleted;
     - the music: the person's prepared music, else the AI's track through `EditMaterials.music(Library(track.id))`. A failure sets `musicFailed`;
     - `EditBuilder.build`, with resolution, frame rate and default aspect from `SettingsRepository`;
     - the preview is shown, and the stage is Result.
  5. On `Failed`: `Failed(failure)`, and `working = false`.
- `cancel()` stops the job and returns to Setup, with `STOPPED_AFTER_SENDING` when `sent` was true.
- `tryAgain()` runs with `previous` = the current summary, or `previous_summary` after an Interrupted restart.
- `changeSettings()` deletes the answer, clears the result and returns to Setup with the choices kept.
- `setResultAspect` and `setResultMusic` rebuild from the same checked answer, with no request. A music that fails keeps the previous one and shows `MUSIC_FAILED`.
- `back()`: while Working, `confirmingLeave = true`; `confirmLeave()` cancels and emits `Leave`; otherwise `Leave` at once.
- The edit is built with the placeholder name `PLAN_NAME`, as today. `edit(fallbackName)` and `export(fallbackName)` save `document.copy(name = edit.title ?: fallbackName)` through `importer.saveGenerated`, once, and emit `OpenEditor` or `OpenExport`; a failure shows `SAVE_FAILED`.
- `onCleared()` deletes the answer file.
- Logs carry stage timings and counts only.

- [ ] **Step 1: Write the failing tests**

`AiEditViewModelTest` (`FakeEditRunner`, `FakeAutoEditAvailability`, `FakeCloudGate`, and the fakes the old `AutoEditViewModelTest` used for media, music, settings and preview):
- `setupDefaultsToGeminiWithAKeyElseNano`: with a key, GEMINI; without a key and with Nano READY, NANO.
- `noAiShowsTheNeedsAiState`: `engines.any == false` gives `needsAi`.
- `makeAsksConsentFirst`: with the gate at `NeedsConsent`, `asking` is true and the runner wasn't called. After `allow()`, the gate recorded `(GEMINI, AUTO_EDIT)` and the runner was called once.
- `refusingConsentStaysInSetup`.
- `stagesShowRealCounts`: the runner emits Preparing(37, 120), then Sending(3_100_000, 8_400_000). The stage is `Working(Run(Preparing(37, 120)), sent = false)`, then `Working(Run(Sending(…)), sent = true)`.
- `anAnswerIsBuiltIntoTheResult`: a fixed answer for two clips gives Result, with `moments`, `clipsUsed`, `summary` and `durationUs` from the built edit.
- `anUnusableAnswerFails`: an answer with no valid segment gives `Failed(Unusable)`, and the cache no longer holds the answer.
- `cancelAfterSendingSaysGoogleStillCountsIt`: cancel during Sending gives Setup and `STOPPED_AFTER_SENDING`; cancel during Preparing gives Setup with no message.
- `tryAgainAsksForADifferentVersion`: after a Result, `tryAgain()` sends a `RunRequest` whose `previous` is the summary.
- `resultAspectRebuildsWithoutANewRequest`: `setResultAspect(R16_9)` leaves the runner's call count unchanged, and the document's canvas is 16:9.
- `resultMusicRebuildsWithoutANewRequest`.
- `aSavedAnswerIsRebuiltAfterARestart`: a `SavedStateHandle` holding `answer` and `engine_used` gives Result after Looking, with no runner call.
- `aRestartBeforeTheAnswerShowsInterrupted`: `working = true` and no `answer` give Interrupted. `tryAgain()` then runs.
- `musicThatFailsBuildsWithoutItAndKeepsSound`: the AI chose "open-road" and the music library fails. The result has `musicFailed` true, no music track, and every video clip at volume 1.
- `thePersonsSongThatFailsStaysInSetupWithoutARequest`.
- `leavingWhileWorkingAsksFirst`: `back()` during Working sets `confirmingLeave`. `confirmLeave()` cancels the run and emits `Leave`.
- `nanoResultsSayWithoutSound`: engine NANO gives `withoutSound` true.
- `editSavesAndOpensTheProject`: `edit("Edit 30 Dec")` gives `OpenEditor(id)`, with the document saved once and named by the AI's title, or "Edit 30 Dec" when it gave none.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :feature:autoedit:testDebugUnitTest --tests '*AiEditViewModelTest'`
Expected: FAIL on the unresolved `AiEditViewModel`.

- [ ] **Step 3: Implement the state and the view model**

The old `AutoEditViewModel` stays until Task 14, so the module keeps compiling. Copy its preview, playback and saving code rather than sharing it, since Task 14 deletes it.

- [ ] **Step 4: Run them to verify they pass, and run the module**

Run: `./gradlew --offline -q :feature:autoedit:testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add feature/autoedit
git commit -F $SP/msg-t13.txt   # "Drive Auto Edit through Setup, Working and Result with the AI runner"
```

---
### Task 14: The Auto Edit screens

**Files:**
- Create: `feature/autoedit/src/main/kotlin/com/frameflow/studio/feature/autoedit/GeneratedEditParts.kt`. These move here unchanged, in the same package:
  - `LookingProgress`, `SaveButtons` and `KeepScreenOnWhile`, from `AutoEditScreen.kt`;
  - `OptionRow` and `KeepFirst`, from `AutoEditOptionsList.kt`;
  - `ChoiceSheet` and `Choice`, from `AutoEditSheets.kt`.
- Create: `…/feature/autoedit/GeneratedEditState.kt`. `AutoEditStage` and `MusicStatus` move here unchanged from `AutoEditUiState.kt`; the template screens use them.
- Create: `…/feature/autoedit/AiEditScreen.kt`, `AiEditSetup.kt`, `AiEditWorking.kt`, `AiEditResult.kt`, `AiEditSheets.kt`, `AiEditText.kt` and `NeedsAi.kt`.
  - `AutoEditStyle.label`, `AutoEditStyle.tag`, `aspectLabel` and `fallbackName` move from `AutoEditText.kt` to `AiEditText.kt`.
- Modify: `…/feature/autoedit/navigation/AutoEditNavigation.kt`.
- Delete:
  - `AutoEditScreen.kt`, `AutoEditOptionsList.kt`, `AutoEditSheets.kt`, `AutoEditText.kt`, `AutoEditUiState.kt` and `AutoEditViewModel.kt`;
  - the tests `AutoEditScreenTest.kt` and `AutoEditViewModelTest.kt`.
  - `AutoEditPreview.kt`, `EditMaterials.kt`, `PreviewInSight.kt` and `EditMaterialsTest.kt` stay.
- Modify: `core/ui/src/main/kotlin/com/frameflow/studio/core/ui/report/AiReport.kt`.
- Modify: `feature/autoedit/src/main/res/values{,-in,-ms}/strings.xml`.
- Test: `feature/autoedit/src/test/kotlin/com/frameflow/studio/feature/autoedit/AiEditScreenTest.kt`, `core/ui/src/test/kotlin/com/frameflow/studio/core/ui/report/AiReportTest.kt`.

**Interfaces:**
- Consumes:
  - `AiEditViewModel`, `AiEditUiState`, `AiEditStage`, `WorkStep`, `ResultSummary`, `AiEditEffect` and `AiEditMessage` (Task 13);
  - `RunStage`, `RunFailure`, `UsedEngine`, `NanoError`, `NanoAvailability` and `EditEngine` (Tasks 11–12); `EditChoices` (Task 3);
  - `ConsentDialog(provider, use, …)` (Task 10);
  - existing: `cloudErrorText(error, provider)`, `AddKeyLine`, `ReportSheet(subject, onDismiss)`, `ReportSubject`, `FfBottomSheet`, and `EditPreview` and `PlaybackBar` from `AutoEditPreview.kt`.
- Produces:
  ```kotlin
  internal data class AiEditActions(/* one lambda per AiEditViewModel action, as AutoEditActions was */)
  @Composable internal fun AiEditContent(state: AiEditUiState, player: Player?, actions: AiEditActions)
  @Composable internal fun AiEditScreen(viewModel: AiEditViewModel, onBack: () -> Unit, onOpenEditor: (String) -> Unit, onOpenExport: (String) -> Unit, onPickMusic: () -> Unit, onOpenAiProviders: () -> Unit)
  /** §4.1: "Auto Edit needs AI", with Connect Gemini and Close. */
  @Composable fun NeedsAiContent(onConnectGemini: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier)
  fun NavGraphBuilder.autoEditScreen(onBack: () -> Unit, onOpenEditor: (String) -> Unit, onOpenExport: (String) -> Unit, onPickMusic: () -> Unit, onOpenAiProviders: () -> Unit)
  // ReportFeature
  AUTO_EDIT("Auto Edit")
  ```
- The issue form's Feature field is free text, so it needs no change.
- **The copy is the spec's, word for word:** the needs-AI content (§4.1), the Looking note and count (§4.2), Setup's rows, values, button and its line (§4.3), Working's lines (§4.4), Result's line, rows, notes and buttons (§4.5), and the messages in §4.6.
  - Setup is a column of `OptionRow`s, each opening a `ChoiceSheet`. With `needsAi`, `NeedsAiContent` takes the rows' place.
  - Working's bar is determinate where its stage has counts. Sizes show one decimal in the app's language.
  - Report opens `ReportSheet(ReportSubject(AUTO_EDIT, provider = "Google Gemini" or "Gemini Nano", model = the model's display name or "Gemini Nano", prompt = description or null))`.
- **The copy the spec leaves to the builder (§16), fixed here:**
  - Downloading: "Downloading Gemini Nano · 42%";
  - under Cancel once `sent`: "Already sent: Google counts this request even if you stop.";
  - `STOPPED_AFTER_SENDING`: "Stopped. Google still counts the request.";
  - `Nano(BUSY)`: "Gemini Nano is busy. Try again in a moment.";
  - `Nano(FAILED)`: "Gemini Nano couldn't make this edit.";
  - `Nano(DOWNLOAD_FAILED)`: "Gemini Nano couldn't be downloaded.";
  - `Nano(REFUSES_PICTURES)` and `Nano(NOT_AVAILABLE)`: "Gemini Nano isn't on this phone.", with Change settings to choose Gemini;
  - `MUSIC_FAILED` and `SAVE_FAILED` keep their existing strings.
- **Test tags:**
  - Setup: `auto_edit_description`, `auto_edit_row_{ai,style,aspect,length,music}` and `auto_edit_make`;
  - Working: `auto_edit_progress` and `auto_edit_cancel`;
  - Result: `auto_edit_preview`, `auto_edit_edit`, `auto_edit_export`, `auto_edit_try_again`, `auto_edit_change_settings`, `auto_edit_report`, `auto_edit_result_aspect` and `auto_edit_result_music`;
  - the needs-AI content: `auto_edit_needs_ai` and `auto_edit_connect_gemini`.
  - Plurals: `auto_edit_moments`, `auto_edit_from_clips` and `auto_edit_unused_clips`.
- **Old strings.** Remove the strings only the deleted files used. List them with `grep -o 'R.string.auto_edit_[a-z_]*'` over the remaining sources before deleting any.

- [ ] **Step 1: Write the failing tests**

`AiEditScreenTest` (Robolectric Compose, `AiEditContent` with fixed states):
- `lookingSaysThePhoneReadsTheClips`: the note and "2 of 5".
- `setupShowsTheDescriptionAndFiveRows`: nodes `auto_edit_description` and `auto_edit_row_{ai,style,aspect,length,music}`. Every row reads "AI chooses", except AI, which reads "Gemini · Gemini 3.0 Flash".
- `descriptionStopsAtThreeHundred`: typing 320 letters leaves 300, and the counter reads "300/300".
- `aiRowShowsNanoStates`: DOWNLOAD_FIRST shows "Download first"; NOT_ON_THIS_PHONE shows a disabled "Not on this phone".
- `makeSaysWhatIsSent`: Gemini shows "Small pictures and the sound of your clips go to Google Gemini."; Nano shows "Everything stays on this phone.".
- `noAiShowsTheNeedsAiContent`: `auto_edit_needs_ai` and `auto_edit_connect_gemini` are shown, and `auto_edit_make` is not.
- `workingShowsRealCounts`: `Working(Run(Sending(3_100_000, 8_400_000)), sent = true)` shows "Sending · 3.1 of 8.4 MB" and the already-sent line. With `sent = false` the line is absent.
- `thinkingShowsTheTimeSoFar`.
- `resultShowsTheSummaryAndItsNotes`: the duration line, the summary, the style line, and one note of each kind.
- `resultRowsAndButtonsAreWired`: each of Aspect, Music, Edit, Export, Try again, Change settings and Report calls its action once.
- `eachFailureHasItsMessageAndTryAgain`: one state per failure above.
- `leavingWhileWorkingAsksFirst`.

`AiReportTest`:
- `autoEditIsReportedByName`: `ReportFeature.AUTO_EDIT.english == "Auto Edit"`, and the filled form's feature is "Auto Edit".

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :feature:autoedit:testDebugUnitTest --tests '*AiEditScreenTest' :core:ui:testDebugUnitTest --tests '*AiReportTest'`
Expected: FAIL on the unresolved `AiEditContent` and `ReportFeature.AUTO_EDIT`.

- [ ] **Step 3: Move the shared parts, build the screens, rewire the route, then delete the old files**

Move the shared parts first, and run the template tests (`--tests '*.template.*'`) before anything else changes. They must pass unchanged.

- [ ] **Step 4: Run them to verify they pass, with the templates and the app**

Run: `./gradlew --offline -q :feature:autoedit:testDebugUnitTest :core:ui:testDebugUnitTest :app:testDebugUnitTest`
Expected: PASS. Then run parity: 0 problems.

- [ ] **Step 5: Commit**

```bash
git add feature/autoedit core/ui app
git commit -F $SP/msg-t14.txt   # "Show Auto Edit as Setup, Working and Result made by AI, and keep the parts templates share"
```

---

### Task 15: Remove the old planner

**Files:**
- Delete: `core/autoedit/src/main/kotlin/com/frameflow/studio/core/autoedit/plan/AutoEditPlanner.kt`, `RunLayout.kt`, `CutGrid.kt`, `FootageChooser.kt`, `Intensity.kt`, `PlanTransitions.kt`, `TransitionSet.kt` and `AutoEditOptions.kt`
- Modify: `…/plan/AutoEditStyle.kt` (keeps the 11 names, `defaultTrack` and `title`; `StyleEffect` and the cutting fields go), `…/plan/PlanStyling.kt` (`grade` and `effects` go)
- Delete: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/plan/CutGridTest.kt`, `OptionsTest.kt`, `PlannerFixtures.kt`, `PlannerLookTest.kt` and `PlannerRunsTest.kt`
- Modify: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/plan/StylesTest.kt`
- Create: `core/autoedit/src/test/kotlin/com/frameflow/studio/core/autoedit/plan/PlanStylingTest.kt`
- Modify: `core/media/src/androidTest/kotlin/com/frameflow/studio/core/media/device/AutoEditDeviceTest.kt`

**Interfaces:**
- Consumes: `EditBuilder.build`, `BuildRequest`, `AnswerReader`, `AnswerChecker`, `EditClips` (Tasks 3–7).
- Produces:
  ```kotlin
  @Serializable enum class AutoEditStyle(val defaultTrack: MusicTrack, val title: TitleLook) { /* the 11, unchanged order */ }
  ```
- Templates keep `Scoring`, `Footage`, `MusicBed`, `PlanStyling.fillScale`, `photoMotion`, `correction` and `samplesIn`, `MIN_RUN_US` and `sourceUs` (P9).
- `PlannerLookTest` is the only place some of these were tested. Its four tests of them move to `PlanStylingTest` as direct calls:
  - `fillOrFitByAspect`;
  - `rotatedPortraitVideoFillsAPortraitCanvas`;
  - `photoMotionGivesKenBurnsKeyframes`;
  - `darkClipsAreLiftedAndFlatOnesGetContrast`.

- [ ] **Step 1: Rewrite the tests that stay, so they fail without the change**

`StylesTest`:
- `stylesKeepTheirTracksAndTitleLooks`: `GAMING.defaultTrack == NEON_RUSH`; the 11 default tracks are distinct, and none is `LATE_TAPE`; every style has a title look.
- `stylesCarryNoCuttingRules`: the non-static declared fields of `AutoEditStyle::class.java` are exactly `defaultTrack` and `title`.

`PlanStylingTest`: the four tests above, with the values `PlannerLookTest` asserted.

`AutoEditDeviceTest` (core:media) becomes `anEditBuiltFromAFixedAnswerExportsAndPlays`:
- two `TestMedia` clips and a fixed answer string;
- `AnswerReader` → `AnswerChecker` → `EditBuilder` with a library track;
- the document exports through the export engine with no network, and the file plays to its length ± 0.1 s.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :core:autoedit:test --tests '*StylesTest' --tests '*PlanStylingTest'`
Expected: FAIL on `stylesCarryNoCuttingRules`. `PlanStylingTest` passes already, because it only moves tests to direct calls; ledger that.

- [ ] **Step 3: Delete the planner, trim the style and the styling**

Then run `grep -rn "AutoEditPlanner\|AutoEditOptions\|TransitionSet\|Intensity\|CutGrid\|FootageChooser\|PlanTransitions\|StyleEffect\|ItemOrder" --include=*.kt .`. Expected: no output.

- [ ] **Step 4: Run them to verify they pass, and everything that used the planner**

Run: `./gradlew --offline -q :core:autoedit:test :core:media:testDebugUnitTest :feature:autoedit:testDebugUnitTest :app:testDebugUnitTest :core:media:assembleDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A core/autoedit core/media
git commit -F $SP/msg-t15.txt   # "Remove the rule-based Auto Edit planner; styles keep only their tracks and title looks"
```

---

### Task 16: The gate before the gallery, and the entry points

**Files:**
- Create: `feature/autoedit/src/main/kotlin/com/frameflow/studio/feature/autoedit/navigation/AutoEditStartNavigation.kt`, `…/feature/autoedit/AutoEditStartViewModel.kt`
- Modify: `feature/settings/src/main/kotlin/com/frameflow/studio/feature/settings/navigation/SettingsNavigation.kt`, `…/settings/ai/AiProvidersScreen.kt`
- Modify: `feature/aistudio/src/main/kotlin/com/frameflow/studio/feature/aistudio/AiStudioScreen.kt`, `…/aistudio/navigation/AiStudioNavigation.kt`
- Modify: `app/src/main/kotlin/com/frameflow/studio/navigation/FrameflowNavHost.kt`
- Test: `feature/autoedit/src/test/kotlin/com/frameflow/studio/feature/autoedit/AutoEditStartViewModelTest.kt`, `AutoEditStartTest.kt`
- Test: `app/src/test/kotlin/com/frameflow/studio/navigation/QuickToolsTest.kt`, `AiFeatureOpeningTest.kt`; `feature/aistudio/src/test/kotlin/com/frameflow/studio/feature/aistudio/AiStudioContentTest.kt`; `feature/settings/src/test/kotlin/com/frameflow/studio/feature/settings/ai/AiProvidersScreenTest.kt`
- Device test: `app/src/androidTest/kotlin/com/frameflow/studio/device/AutoEditDeviceTest.kt`, `Flows.kt`

**Interfaces:**
- Consumes: `AutoEditAvailability`, `AutoEditEngines` (Task 12); `NeedsAiContent` (Task 14); `navigateToGallery(GalleryMode.AUTO_EDIT)`.
- Produces:
  ```kotlin
  @Serializable data object AutoEditStartRoute
  fun NavController.navigateToAutoEditStart()
  fun NavGraphBuilder.autoEditStartDialog(onPick: () -> Unit, onConnectGemini: () -> Unit, onClose: () -> Unit)
  /** The gate's content for a given state; the dialog binds it to AutoEditStartViewModel. */
  @Composable internal fun AutoEditStart(engines: AutoEditEngines?, onPick: () -> Unit, onConnectGemini: () -> Unit, onClose: () -> Unit)
  @HiltViewModel internal class AutoEditStartViewModel @Inject constructor(availability: AutoEditAvailability) : ViewModel() {
      val engines: StateFlow<AutoEditEngines?>   // null until known
  }

  @Serializable data class AiProvidersRoute(val focus: String? = null)   // an AiProviderId's name
  fun NavController.navigateToAiProviders(focus: AiProviderId? = null, builder: NavOptionsBuilder.() -> Unit = {})

  // AI Studio
  fun NavGraphBuilder.aiStudioScreen(opens: Set<AiFeatureId>, onOpenFeature: (AiFeatureId) -> Unit, onOpenAiProviders: (AiFeatureId) -> Unit)

  // app, FrameflowNavHost.kt
  internal fun NavController.openQuickTool(tool: HomeQuickTool)     // Auto Edit opens the gate; the others their gallery
  internal fun NavController.openAutoEditGallery()                 // the gate's onPick
  internal fun NavController.openAiProvidersForAutoEdit()          // the gate's onConnectGemini
  ```
- `autoEditStartDialog` is a `dialog<AutoEditStartRoute>` (P17).
  - While `engines` is null, it draws nothing. It is normally known within a frame or two.
  - With `any`, it calls `onPick` once.
  - Otherwise it shows `NeedsAiContent` in an `FfBottomSheet`.
- The nav host:
  - `openAutoEditGallery()` = `navigateToGallery(GalleryMode.AUTO_EDIT) { popUpTo<AutoEditStartRoute> { inclusive = true } }`;
  - `openAiProvidersForAutoEdit()` = `navigateToAiProviders(focus = GEMINI) { popUpTo<AutoEditStartRoute> { inclusive = true } }`;
  - `onClose` = `popBackStack()`.
- Home's quick tools go through `openQuickTool`, and `openAiFeature(AUTO_EDIT)` calls `navigateToAutoEditStart()`. Both are guarded like the other entry points (only from Home, or only from AI Studio), so taps in a row open one gate.
- AI Studio's row tap passes the feature: `RowTap.AddKey { onOpenAiProviders(feature.id) }`. In the nav host:
  - `onOpenAiProviders = { feature -> if (feature == AUTO_EDIT) navController.openAutoEditStartFromAiStudio() else navController.openAiProvidersFromAiStudio() }`;
  - `onOpenFeature(AUTO_EDIT)` also opens the gate.
  So the gate decides both when Auto Edit is Available and when it Requires API.
- `AiProvidersScreen` with `focus = "GEMINI"` scrolls to the Gemini section once, on first composition. An unknown name is ignored.
- The Auto Edit screen's `onOpenAiProviders` opens AI providers with `focus = GEMINI`.
- `galleryModeFor(HomeQuickTool.AUTO_EDIT)` and `galleryModeFor(AiFeatureId.AUTO_EDIT)` stay `GalleryMode.AUTO_EDIT`. The gate opens that mode, and `aiFeaturesThatOpen` still contains AUTO_EDIT.

- [ ] **Step 1: Write the failing tests**

`AutoEditStartViewModelTest`:
- `enginesAreNullUntilKnownThenFollowTheAvailability`: with a `FakeAutoEditAvailability` whose flow has not emitted, `engines` is null; then it follows `state`.

`AutoEditStartTest` (Compose, `AutoEditStart`):
- `drawsNothingUntilKnown`: with `engines = null`, no node is shown and `onPick` isn't called.
- `withAiItPicksOnce`: Gemini, or Nano DOWNLOAD_FIRST, calls `onPick` exactly once, across recompositions.
- `withoutAiItShowsTheNeedsAiContent`: `auto_edit_needs_ai` is shown with §4.1's text.
- `connectGeminiAndCloseAreWired`.

`QuickToolsTest` (a stub nav host, as `AiFeatureOpeningTest` builds one):
- `autoEditFromHomeOpensTheGateFirst`: `openQuickTool(AUTO_EDIT)` from Home leaves `AutoEditStartRoute` on top; `openQuickTool(TRIM)` still opens the gallery in TRIM mode.
- `autoEditTappedTwiceOpensOneGate`.

`AiFeatureOpeningTest` (its stub nav host gains `AutoEditStartRoute`):
- `autoEditOpensItsGallery` becomes `autoEditOpensTheGate`.
- `theGateGoesOnToTheGalleryInItsPlace`: after `openAutoEditGallery()`, the gallery is on top in `GalleryMode.AUTO_EDIT`, the gate is gone from the back stack, and Back goes to AI Studio.
- `connectGeminiOpensAiProvidersAtGemini`: after `openAiProvidersForAutoEdit()`, the route on top is `AiProvidersRoute(focus = "GEMINI")`, and the gate is gone from the back stack.
- `requiresApiOpensSettingsAiProviders` stays as it is, for a feature other than Auto Edit.

`AiStudioContentTest`:
- `requiresApiPassesItsFeature`: tapping the Requires API Auto Edit row calls `onOpenAiProviders(AUTO_EDIT)`.

`AiProvidersScreenTest`:
- `focusOnGeminiScrollsToIt`: with `focus = "GEMINI"` on a small screen, the Gemini section's key row is displayed.

`AutoEditDeviceTest` (app):
- `autoEditOfTwoClipsPlaysAndOpensInTheEditor` is replaced by `withoutAKeyAutoEditAsksForAi`. The app has no key in CI, and the emulators have no Gemini Nano.
  - Home › Auto Edit shows `auto_edit_needs_ai`.
  - `auto_edit_connect_gemini` opens AI providers, with the Gemini section displayed.
  - AI Studio's Auto Edit row reads Requires API.
- `Flows.kt`'s template flow keeps `hasTestTag("auto_edit_edit")`, which `SaveButtons` still sets.

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew --offline -q :feature:autoedit:testDebugUnitTest --tests '*AutoEditStart*' :app:testDebugUnitTest --tests '*QuickToolsTest' --tests '*AiFeatureOpeningTest' :feature:aistudio:testDebugUnitTest --tests '*AiStudioContentTest' :feature:settings:testDebugUnitTest --tests '*AiProvidersScreenTest'`
Expected: FAIL on the unresolved `AutoEditStartRoute` and the new parameters.

- [ ] **Step 3: Add the gate, the focus and the feature parameter, and rewire the nav host**

- [ ] **Step 4: Run them to verify they pass, and compile the device tests**

Run: `./gradlew --offline -q :feature:autoedit:testDebugUnitTest :feature:aistudio:testDebugUnitTest :feature:settings:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add feature app
git commit -F $SP/msg-t16.txt   # "Ask for AI before the Auto Edit gallery, from Home and AI Studio, and open Gemini's key from there"
```

---

### Task 17: Docs, 1.1.0, verification and release

**Files:**
- Modify: `README.md`
- Modify: `fastlane/metadata/android/{en-US,ms,id}/full_description.txt` and `changelogs/default.txt`
- Modify: `docs/privacy-policy.md`, `docs/play-release.md`
- Modify: `feature/settings/src/main/res/values{,-in,-ms}/strings.xml` (`privacy_ai_body`, `privacy_cloud_body`)
- Modify: `app/build.gradle.kts` (`versionName = "1.1.0"`)
- Create: `docs/superpowers/plans/2026-12-30-frameflow-phase8a-decisions.md`
- Test: `app/src/test/kotlin/com/frameflow/studio/StoreListingTest.kt`

**Interfaces:**
- Consumes: everything above.
- Produces: release 1.1.0 and the preview APK.
- **README.** Auto Edit is made by Gemini with the person's own key, or by Gemini Nano on phones that have it. Say:
  - what is sent (small pictures and the clips' sound);
  - what never is (§5.5);
  - the consent;
  - that templates work without AI.
- **Store listing.** In each language, the Auto Edit line becomes an AI line:
  - "Auto Edit made by AI: Gemini with your own key, or Gemini Nano where your phone supports it, watches your clips and edits them to music.";
  - in `ms` and `id`, with their `SUPPORTS` phrase;
  - each file stays within Play's limits.
  - The changelog (`default.txt`) is the 1.1.0 notes, at most 500 characters.
- **Privacy policy:**
  - the Gemini row adds "small pictures from your clips and their sound, for Auto Edit";
  - the on-phone list adds Gemini Nano.
  The in-app `privacy_ai_body` and `privacy_cloud_body` say the same in en, in and ms.
- **`play-release.md`:**
  - Data safety: photos and videos (small pictures) and audio are shared with Google, only with the key and consent, and are not collected by the developer.
  - The AICore permission and the query that come with `genai-prompt`.
- **The decisions file:**
  - P1–P18 and every ledgered ruling, with its Why and Cost;
  - the CI measurements, as emulator figures: the request body size and the time to prepare it in `AutoEditInputsDeviceTest`.

- [ ] **Step 1: Write the failing test**

`StoreListingTest`:
- `autoEditLineNamesTheKeyAndNano`: in each language, the line naming Auto Edit names Gemini and contains that language's `SUPPORTS` phrase.

- [ ] **Step 2: Run it to verify it fails**

Run: `./gradlew --offline -q :app:testDebugUnitTest --tests '*StoreListingTest'`
Expected: FAIL on `autoEditLineNamesTheKeyAndNano`.

- [ ] **Step 3: Write the docs, the listing, the privacy texts and the version**

- [ ] **Step 4: Run the whole check locally**

- Unit suite: `./gradlew --offline -q :core:model:test :core:common:test :core:autoedit:test testDebugUnitTest --continue`, then `python3 -I $SP/all-results.py /home/user/Aplikasi-Editor`. Expected: every test passes, with the count ledgered against 2,981 before Phase 8A.
- `./gradlew --offline -q -p build-logic test`. Expected: 8/8.
- `./gradlew --offline -q lintDebug --continue`, then the lint reports. Expected: app ≤ 6, designsystem 2, others 0.
- Parity. Expected: 0 problems.
- `./gradlew --offline -q :app:assemblePreview :app:assembleDebugAndroidTest :core:media:assembleDebugAndroidTest :core:ai:assembleDebugAndroidTest`. Expected: PASS.
- `"$ANDROID_HOME/build-tools/37.0.0/aapt2" dump badging app/build/outputs/apk/preview/app-preview.apk | grep -E "^package|targetSdkVersion|^locales"`. Expected: versionName `1.1.0-preview`, target 36, locales including in and ms.
- `"$ANDROID_HOME/build-tools/37.0.0/zipalign" -c -P 16 -v 4 app/build/outputs/apk/preview/app-preview.apk | tail -1` and `python3 -I .github/scripts/check-16kb.py app/build/outputs/apk/preview/app-preview.apk`. Expected: both pass.

- [ ] **Step 5: Commit, push and read CI**

```bash
git add README.md fastlane docs app feature/settings
git commit -F $SP/msg-t17.txt   # "Release 1.1.0: AI Auto Edit with Gemini or Gemini Nano; docs, listing and privacy"
for i in 1 2 3 4; do if git push -q -u origin claude/blissful-franklin-lljftr 2>&1 | tail -2; then break; fi; sleep $((i*4)); done
```

Then read the run with `$SP/wait-run.sh`. Before pushing again, save every job's log to `$SP`.
- Expected: `build` green, `device-tests` green on API 26, 34 and 36, and `release-checks` green.
- A device test that fails is debugged from its log to a root cause. It is fixed test-first where a unit test can reproduce it, and committed, then CI is read again. Never skip, disable or quarantine a test to get green.
- Each fix is ledgered. The decisions file records the final figures.

- [ ] **Step 6: The APK and the report**

- `preview-latest` holds one `.apk` and nothing else: `FRAMEFLOW-Studio-1.1.0-build<run number>.apk`, which installs as 1.1.0-preview.
- Exactly one Actions run is kept.
- The Malay report covers:
  - what Auto Edit now does;
  - how to connect Gemini (Settings › AI providers › Gemini), and that Nano works only on phones that have it;
  - what is sent, and the consent;
  - the CI results, as emulator figures;
  - the rulings;
  - Parts B and C as the next work.

---

## Final verification (after Task 17)

Run each of these and compare it with its Expected line before the final review package:
- `./gradlew --offline -q :core:model:test :core:common:test :core:autoedit:test testDebugUnitTest --continue`, then parse the results. Expected: every test passes.
- `./gradlew --offline -q -p build-logic test`. Expected: 8/8.
- Parity and lint, as in Task 17 Step 4. Expected: parity 0; lint app ≤ 6, designsystem 2, others 0.
- The APK checks from Task 17 Step 4. Expected: 1.1.0-preview, target 36, three locales, 16 KB clean.
- `grep -rn "AutoEditPlanner\|AutoEditOptions\|TransitionSet\|CutGrid\|FootageChooser" --include=*.kt .`. Expected: no output.
- `grep -rn "Log\.[dviwe](" core/ai/src/main/kotlin/com/frameflow/studio/core/ai/autoedit core/ai/src/main/kotlin/com/frameflow/studio/core/ai/nano core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/GeminiEdit*.kt core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/EditRequestBody.kt feature/autoedit/src/main`. Expected: read each line; every one logs only counts, sizes and timings, never a picture, prompt, answer, description or text.
- The last CI run. Expected:
  - `build` green, with the preview APK published to `preview-latest`;
  - `device-tests` green on API 26, 34 and 36, including `AutoEditInputsDeviceTest`, `nanoIsNotOnTheEmulator`, `anEditBuiltFromAFixedAnswerExportsAndPlays` and `withoutAKeyAutoEditAsksForAi`;
  - `release-checks` green.
- `git status --short`. Expected: clean, apart from untracked scratch outside the repository.
- `git log --oneline origin/claude/blissful-franklin-lljftr -1`. Expected: the last commit, pushed.
