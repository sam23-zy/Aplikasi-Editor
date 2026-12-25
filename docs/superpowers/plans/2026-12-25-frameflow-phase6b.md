# FRAMEFLOW Studio — Phase 6 Part B (cloud AI with the person's own keys, 0.6.1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Real cloud AI with the person's own keys. It covers:
- Groq transcription for captions and speech to text.
- Stability AI object removal (with a brush), upscaling, enhancement, image generation and music.
- Gemini API Veo photo to video and video generation.

It sits behind a Keystore key vault, a consent dialog, monthly limits, one HTTP client that calls only three hosts, an app-wide job runner and "AI providers" in Settings. Released as 0.6.1.

**Architecture:**
- The pure cloud types live in `core:model` (`ai/Cloud.kt`): errors, key states, accounts, rules, aspects and styles. Everything that talks to the network lives in `core:ai`'s new `cloud` package.
- Every request goes through `CloudHttp`. It runs these checks before sending: the network, the key, consent, the monthly limit and the host. It then adds the key header, maps every failure to one `CloudError`, and counts a request when the provider accepts it.
- Provider clients (Groq, Stability AI, Gemini) sit on `CloudHttp`. Feature services sit on the clients, behind small interfaces that have fakes in `core:testing`.
- Every cloud job runs in `CloudJobs`, which lives for the app's lifetime. Results wait in `files/ai-results/`. Veo operations and finished files are written to disk, so they survive the app being closed.
- Screens and the editor watch jobs by key, and apply or show what finishes.

**Tech Stack:**
- Kotlin 2.4.21, AGP 9.5.3, Hilt 2.61, Compose BOM 2026.12.00, Media3 1.11.1, DataStore 1.3.0, kotlinx.serialization 1.13.0.
- New: OkHttp `com.squareup.okhttp3:okhttp:5.5.1`; for tests, `com.squareup.okhttp3:mockwebserver3:5.5.1`.
- Android Keystore AES-256-GCM.
- JUnit, Robolectric 4.18.1, Turbine. Device tests run on the CI emulator.

**Spec:** `docs/superpowers/specs/2026-12-24-frameflow-phase6-design.md`, Part B. The relevant sections:
- §4 (taps and statuses);
- §12 (providers);
- §13 (features and jobs);
- §14 (limits, permissions, size);
- §15 (testing);
- §16 (builder notes, Veo fields);
- §17 (delivery);
- §18 (calls 7–11);
- §19 (Part A as built).

The brief is `docs/superpowers/specs/2026-12-21-frameflow-product-brief.md`. Part A's decisions are in `docs/superpowers/plans/2026-12-24-frameflow-phase6a-decisions.md`.

Every command runs from `/home/user/Aplikasi-Editor` after `export ANDROID_HOME=/opt/android-sdk`. `./gradlew --offline -q` prints nothing when it passes, so "PASS" below means exit 0 with no failure printed. OkHttp and MockWebServer need one online resolve in Task 4 (run without `--offline` once). After that, everything runs `--offline`.

## Global Constraints

**Providers and hosts (§12)**

| Provider | Host | Powers | "Test key" |
|---|---|---|---|
| Groq | `api.groq.com` | `whisper-large-v3-turbo` (default) or `whisper-large-v3` | `GET /openai/v1/models` |
| Stability AI | `api.stability.ai` | image generation, erase, upscaling, enhancement, music | `GET /v1/user/balance` (shows credits) |
| Google Gemini API | `generativelanguage.googleapis.com` | Veo video, from a photo or from words | `GET /v1beta/models?pageSize=1` |

- "Only the three hosts above are ever called." The design also says the Veo video "is downloaded … following redirects". Both rules are settled here (plan decision; §12 and §13 read together):
  - A key is only ever sent to its own provider's host.
  - The one keyless exception is a redirect from the Veo download. It is followed for at most 5 hops, over HTTPS only, and only to a host that ends in `.googleapis.com` or `.googleusercontent.com`.
  - Any other host is refused before connecting.
- Auth headers:
  - Groq and Stability: `Authorization: Bearer <key>`.
  - Gemini: `x-goog-api-key: <key>`, never in the URL.
- "Get a key" pages, opened in the browser:
  - `https://console.groq.com/keys`
  - `https://platform.stability.ai/account/keys`
  - `https://aistudio.google.com/apikey`

**Keys (§12)**
- A key must be "8–256 printable characters with no spaces". Printable here means ASCII `0x21`–`0x7E`. Surrounding whitespace in a paste is trimmed first (plan decision).
- Keys are encrypted "with an AES-256-GCM key that lives in the Android Keystore and cannot be exported". The ciphertext and its IV are kept in the DataStore file `ai_keys`, which "is not in the app's backup rules".
- A key "never appears in logs, errors, projects or the UI". If it cannot be decrypted, the provider shows "Enter your key again".

**Consent, usage and limits (§12)**
- Before the first request to a provider, a dialog says:
  - what will be sent;
  - to which host;
  - that the provider's terms and privacy policy apply;
  - that it uses the person's credits.
- The dialog offers "Allow and continue" or Cancel. The choice is kept per provider and can be taken back in Settings. Every request, Test included, needs it.
- Requests are "counted when the provider accepts them" (2xx on a request that does paid work). Test, polling and downloads are not counted (plan decision).
- Monthly limit: Off, 10, 25, 50, 100 or 250 for the calendar month in the phone's time zone. "At the limit, a request is refused before anything is sent, with a message that names the limit and where to change it."
- HTTP 429 shows "Too many requests — try again in N s", using `Retry-After`.
- Consent, limits, usage and the job records live in the DataStore file `ai_cloud`. It is not backed up either, so a restored phone asks again together with the key (plan decision).

**Errors (§12).** Every failure maps to exactly one of these:
- `NoInternet`, `TimedOut`;
- `KeyRejected` (401/403), `NoCredits` (402), `TooManyRequests(retryAfterSeconds)` (429);
- `ContentFiltered` (a safety filter), `TooLarge` (413);
- `ProviderMessage(text)` (400/422), `ProviderTrouble` (5xx), `UnexpectedAnswer`.

These are refused before sending:
- `NoKey`, `EnterKeyAgain`, `NeedsConsent`;
- `LimitReached(limit)`.

These two happen on the phone, before or after the request (plan decision: without them a photo the phone cannot read would show as the provider's fault):
- `Unreadable` (the photo or sound could not be read);
- `NotEnoughMemory` (the photo is too large to work on with the memory free now).

**HTTP (§12)**
- OkHttp 5: connect timeout 15 s, read 120 s (write 120 s, plan decision), no cache.
- User agent `FRAMEFLOW-Studio/<versionName>`, with nothing personal in it.
- Redirects are never followed automatically.
- The app declares `INTERNET` and `ACCESS_NETWORK_STATE` itself, in `core/ai/src/main/AndroidManifest.xml`. It also sets `android:usesCleartextTraffic="false"`.

**Features (§13), with their exact values**
- **Groq:** `POST /openai/v1/audio/transcriptions`, multipart, with these fields:
  - `file` (the 16 kHz mono WAV, at most 10 minutes, so under 25 MB);
  - `model`;
  - `response_format=verbose_json`;
  - `timestamp_granularities[]=word` and `timestamp_granularities[]=segment`;
  - `temperature=0`;
  - `language` (ISO-639-1) when one is chosen.
- **Erase:** `POST /v2beta/stable-image/edit/erase`.
  - What is sent: `image` (the upright tile, at most 9,437,184 pixels, each side at least 64, aspect 1:2.5–2.5:1, JPEG), `mask` (white on black PNG) and `output_format=png`.
  - How it comes back: the answer is blended into the full-size original only inside the feathered mask. The result is a new project-owned PNG, swapped in as the base. Undo swaps back.
- **Fast upscale:** `POST /v2beta/stable-image/upscale/fast`. The input must be at most 1,048,576 pixels, each side 32–1536. It returns 4×; 2× is that result scaled down.
- **Conservative upscale:** `POST /v2beta/stable-image/upscale/conservative`. The input must be at most 1,048,576 pixels, each side at least 64, aspect at most 2.5:1. The fields are `prompt` and `output_format=png`. Without the person's words the prompt is "A high-quality photo" (plan decision).
- **Image generation:** `POST /v2beta/stable-image/generate/core`. The fields are `prompt`, `aspect_ratio` and `output_format=png`, plus optional `negative_prompt` and `style_preset`. The result is saved to `Pictures/FRAMEFLOW` or opened as a new photo project.
- **Music:** `POST /v2beta/audio/stable-audio-2/text-to-audio`.
  - The fields are `prompt`, `duration` (5–180) and `output_format=mp3`.
  - A JSON `id` answer is polled with `GET /v2beta/audio/results/{id}` every 5 s.
  - The result is saved to `Music/FRAMEFLOW`. From there the music picker lists it.
- **Veo:**
  - Models: `GET /v1beta/models` is read at most once a day. The newest Veo model with `predictLongRunning` is used, unless the person picked another.
  - Request: `POST /v1beta/{model}:predictLongRunning` with `instances[0].prompt`, `instances[0].image.bytesBase64Encoded` and `.mimeType` (JPEG, long side at most 2048), `parameters.aspectRatio` (`16:9`/`9:16`) and `parameters.durationSeconds` (4, 6 or 8).
  - Waiting: the operation is checked every 10 s for up to 15 minutes. Its name is saved.
  - Download: from `response.generateVideoResponse.generatedSamples[0].video.uri`.
  - The result is saved to `Movies/FRAMEFLOW` or opened as a new project.
- **Stability content filter:** a `finish-reason: CONTENT_FILTERED` header, or a 403 whose body names `content_moderation`, is `ContentFiltered`.
- **Prompts:** at most 1000 characters (§14).

**Jobs (§13)**
- "Leaving a screen does not cancel a paid request, and returning shows its progress."
- "Cancel stops waiting, and says the provider may still count it."
- Results wait in `files/ai-results/`, which is not backed up, "until they are saved or used". Anything older than 7 days is removed at start-up.
- Storage shows the folder's size with Clear. Clear never removes a running job's file.
- There is no fake progress. A percentage is shown only where one is measured (caption windows). Otherwise the screen shows an indeterminate spinner and the elapsed time.

**Size and permissions (§14)**
- "1.5 MB in Part B": the 0.6.0 preview APK was 6,526,436 bytes, so the 0.6.1 preview APK must be at most 8,099,300 bytes.
- No new runtime permission.

**Testing (§15)**
- "Each provider is tested against OkHttp's MockWebServer: the exact request (path, headers, multipart fields, JSON), success parsing, and every error class. Veo and Stable Audio polling are tested too."
- The Keystore cipher sits behind `KeyCipher`. It is faked in unit tests and tested for real on the emulator.

**Product rules (brief and owner)**
- "Never pretend an AI feature works when its model or API is not connected."
- "Do not create buttons that do nothing."
- "Do not use fake editing progress or simulated export results."
- Owner: "Jangan terlalu banyak warna atau kad". Build from the design system (`FfButton`, `FfChip`, `FfSlider`, `FfSwitch`, `FfSpinner`, `FfListRow`, sheets, dialogs) and the `FrameflowTheme` tokens.
- Every new user-facing string gets its `values-ms` and `values-in` translation in the same task. Provider names, hosts and model ids are `translatable="false"` data.

**Housekeeping**
- Work stays on `claude/blissful-franklin-lljftr`. The version becomes 0.6.1. Nothing is pushed to main.
- No model identifiers of the assistant in code, docs or commit messages.

## Review Focus

1. **A paid request while the person leaves.**
   - Expected: leaving the screen, or closing the app during Veo, neither cancels the job nor loses its result. Returning shows its progress or its result.
   - Tests:
     - Task 8, `aJobOutlivesTheScreenThatStartedIt` and `aSavedVideoOperationIsResumedAfterARestart`;
     - Task 17, `returningShowsTheRunningJob`.
2. **A key that cannot be decrypted** (a restore to a new phone).
   - Expected: the provider reads "Enter your key again", and no request is sent.
   - Tests:
     - Task 2, `anUnreadableKeyReadsAsEnterAgain`;
     - Task 4, `anUnreadableKeySendsNothing`.
3. **The monthly limit reached in the middle of a multi-window caption run.**
   - Expected: the next window is refused before sending, nothing is applied, and the message names the limit.
   - Test: Task 5, `theLimitMidRunStopsBeforeTheNextWindow`.
4. **Erase on a turned photo with a crop.**
   - Expected: the brush lines up with the upright picture. Every unbrushed pixel of the result equals the original.
   - Tests:
     - Task 12, `outsideTheBrushEveryPixelStays` and `aTurnedPhotoIsErasedWhereBrushed`;
     - Task 18, the device test `everyUnbrushedPixelIsUnchanged`.
5. **A result for a photo that has changed since.** For example, an undo or a second erase finished first.
   - Expected: the result is not applied over the newer base, and the person is told.
   - Test: Task 13, `aResultForAnEarlierPhotoIsNotApplied`.

## File structure

| Module | New or changed | Responsibility |
|---|---|---|
| `core:model` | `ai/Cloud.kt`, `PhotoEdits.kt` (`swapBasePhoto`) | Cloud errors, key states, accounts, rules, aspects and styles; the base photo swap |
| `core:common` | `AppVersion.kt` | `@AppVersionName` qualifier |
| `core:ai` | `cloud/` (`CloudErrors`, `KeyCipher`, `KeystoreKeyCipher`, `KeyVault`, `CloudAccounts`, `CloudGate`, `CloudHttp`, `CloudHosts`, `NetworkCheck`, `GroqTranscriber`, `StabilityClient`, `GeminiVideoClient`, `VeoModels`, `VeoModelStore`, `CloudJobs`, `CloudJobStore`, `ProviderTester`) | Keys, consent, usage, HTTP, providers, jobs |
| `core:ai` | `cloud/photo/` (`BrushMask`, `EraseTile`, `EraseBlend`, `EraseMemory`, `UpscaleRules`, `PhotoCloud`, `StabilityPhotoCloud`, `ResultPictures`) | Erase, upscale and enhance |
| `core:ai` | `cloud/generate/` (`ImageMaker`, `MusicMaker`, `VideoMaker` and their implementations) | Image, music and video generation |
| `core:ai` | `speech/` (`WindowedHearing`, `WordTiming`, `MlKitSpeechListener`), `cloud/CloudListener.kt`, `di/CloudModule.kt`, `src/main/AndroidManifest.xml` | Shared listening loop; Hilt; permissions |
| `core:media` | `files/MediaDirectories.kt` (`aiResults`) | The results folder |
| `core:data` | `ai/AiCatalogRepository.kt`, `storage/StorageRepository.kt` | Keys in statuses; the AI results row |
| `core:testing` | Fakes for the cipher, gate, job store, listener, tester, photo cloud and makers; `TestPng` | Test doubles |
| `core:ui` | `cloud/` (`CloudErrorText`, `ConsentDialog`, `KeyEntryDialog`, `AddKeyLine`) | Shared cloud UI |
| `feature:settings` | `ai/AiProvidersScreen`, `ai/AiProvidersViewModel`, `StorageScreen`, `StorageViewModel`, `PrivacyScreen`, navigation | AI providers; the results row; privacy |
| `feature:editor` | `photo/ErasePanel`, `photo/BrushCanvas`, `photo/UpscalePanel`, `photo/EnhancePanel`, `captions/AutoCaptionsSheet`, `EditorViewModel`, `EditorTool`, toolbar, work | Cloud tools in the editor |
| `feature:aistudio` | `speech/` (Groq choice), `generate/` (`GenerateMessage`, `GenerateParts`, the image, music and video screens), navigation | Generative screens |
| `feature:gallery` | `GalleryMode` | `QUICK_ERASE`, `QUICK_UPSCALE`, `QUICK_ENHANCE` |
| `app` | `FrameflowNavHost.kt`, `StartupTasks.kt`, `di/AppModule.kt`, backup rules test | Taps, routes, start-up restore and sweep, version |
| CI | `.github/scripts/media-tests.sh` (unchanged; it finds new classes) | — |

---

### Task 1: Cloud model, error mapping and rules

**Files:**
- Create: `core/model/src/main/kotlin/com/frameflow/studio/core/model/ai/Cloud.kt`; `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/CloudErrors.kt`
- Test: `core/model/src/test/kotlin/com/frameflow/studio/core/model/ai/CloudRulesTest.kt`; `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/CloudErrorsTest.kt`

**Interfaces:**
- Produces (core:model, package `…core.model.ai`):
  - The error type:
    ```kotlin
    sealed interface CloudError {
        data object NoInternet; data object TimedOut; data object KeyRejected; data object NoCredits
        data class TooManyRequests(val retryAfterSeconds: Int?); data object ContentFiltered; data object TooLarge
        data class ProviderMessage(val text: String); data object ProviderTrouble; data object UnexpectedAnswer
        data object NoKey; data object EnterKeyAgain; data object NeedsConsent; data class LimitReached(val limit: Int)
        data object Unreadable; data object NotEnoughMemory
    }
    ```
    Each member implements `CloudError`.
  - Keys and accounts:
    - `enum class KeyState { NOT_SET, SAVED, ENTER_AGAIN }`
    - `data class ProviderAccount(val key: KeyState = KeyState.NOT_SET, val allowed: Boolean = false, val limit: Int? = null, val usedThisMonth: Int = 0)`
  - Choice enums:
    - `enum class GroqModel(val id: String) { TURBO("whisper-large-v3-turbo"), LARGE("whisper-large-v3") }`
    - `enum class ImageAspect(val ratio: String) { SQUARE("1:1"), WIDE("16:9"), TALL("9:16"), PORTRAIT("4:5"), LANDSCAPE("3:2"), UPRIGHT("2:3") }`
    - `enum class ImageStyle(val preset: String)` with PHOTOGRAPHIC, CINEMATIC, DIGITAL_ART, ANIME, COMIC_BOOK, FANTASY_ART, ANALOG_FILM, NEON_PUNK, THREE_D_MODEL ("3d-model"), PIXEL_ART, LINE_ART. Presets are lowercase and hyphenated, as Stability names them.
    - `enum class VideoAspect(val ratio: String) { WIDE("16:9"), TALL("9:16") }`
  - The rules:
    ```kotlin
    object CloudRules {
        const val KEY_MIN_LENGTH = 8; const val KEY_MAX_LENGTH = 256
        fun isValidKey(key: String): Boolean
        val MONTHLY_LIMITS: List<Int?>
        const val PROMPT_MAX_LENGTH = 1000
        val MUSIC_SECONDS: IntRange; val VIDEO_SECONDS: List<Int>
        const val RESULT_DAYS = 7
        fun usageMonth(millis: Long, zone: ZoneId): String
    }
    ```
    - `MONTHLY_LIMITS` is `listOf(null, 10, 25, 50, 100, 250)`, where null is Off.
    - `MUSIC_SECONDS` is 5..180 and `VIDEO_SECONDS` is 4, 6, 8.
    - `usageMonth` gives `"yyyy-MM"`.
  - Provider details:
    - `val AiProviderId.host: String`
    - `val AiProviderId.keyPageUrl: String`
    - `val AiProviderId.capabilities: List<AiCapability>`
- Produces (core:ai, package `…core.ai.cloud`):
  ```kotlin
  object CloudErrors {
      fun fromHttp(provider: AiProviderId, code: Int, retryAfter: String?, body: String?, nowMillis: Long): CloudError
      fun fromException(e: IOException): CloudError
      fun retryAfterSeconds(header: String?, nowMillis: Long): Int?
      fun providerText(body: String?): String?
  }
  ```
  - `fromException`: a `SocketTimeoutException` or an `InterruptedIOException` whose message is "timeout" gives `TimedOut`. Any other `IOException` gives `NoInternet`.
  - `providerText` reads the first of these from the body, trims it and keeps at most 300 characters with control characters removed: `error.message` (Groq, Gemini), `errors[0]`, `message` (Stability).

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // CloudRulesTest
  @Test fun aKeyIsEightToTwoHundredFiftySixPrintableCharacters() {
      assertTrue(CloudRules.isValidKey("gsk_1234"))
      assertFalse(CloudRules.isValidKey("gsk_123"))
      assertFalse(CloudRules.isValidKey("a".repeat(257)))
      assertTrue(CloudRules.isValidKey("a".repeat(256)))
      assertFalse(CloudRules.isValidKey("gsk_12 34"))
      assertFalse(CloudRules.isValidKey("gsk_1234\u00e9"))
  }
  @Test fun theUsageMonthFollowsThePhonesZone() {
      val newYearUtc = Instant.parse("2026-12-31T23:30:00Z").toEpochMilli()
      assertEquals("2026-12", CloudRules.usageMonth(newYearUtc, ZoneOffset.UTC))
      assertEquals("2027-01", CloudRules.usageMonth(newYearUtc, ZoneId.of("Asia/Kuala_Lumpur")))
  }
  @Test fun limitsAreOffAndFiveSteps() = assertEquals(listOf(null, 10, 25, 50, 100, 250), CloudRules.MONTHLY_LIMITS)
  @Test fun eachProviderHasItsOneHost() {
      assertEquals("api.groq.com", AiProviderId.GROQ.host)
      assertEquals("api.stability.ai", AiProviderId.STABILITY.host)
      assertEquals("generativelanguage.googleapis.com", AiProviderId.GEMINI.host)
  }
  // CloudErrorsTest
  @Test fun statusCodesMapToOneMessageEach() {
      val p = AiProviderId.GROQ
      assertEquals(CloudError.KeyRejected, CloudErrors.fromHttp(p, 401, null, null, 0))
      assertEquals(CloudError.KeyRejected, CloudErrors.fromHttp(p, 403, null, "{}", 0))
      assertEquals(CloudError.NoCredits, CloudErrors.fromHttp(p, 402, null, null, 0))
      assertEquals(CloudError.TooLarge, CloudErrors.fromHttp(p, 413, null, null, 0))
      assertEquals(CloudError.TooManyRequests(7), CloudErrors.fromHttp(p, 429, "7", null, 0))
      assertEquals(CloudError.ProviderTrouble, CloudErrors.fromHttp(p, 503, null, null, 0))
      assertEquals(CloudError.UnexpectedAnswer, CloudErrors.fromHttp(p, 302, null, null, 0))
      assertEquals(CloudError.ProviderMessage("file is empty"),
          CloudErrors.fromHttp(p, 400, null, """{"error":{"message":"file is empty","type":"invalid_request_error"}}""", 0))
  }
  @Test fun stabilityModerationIsAContentFilterNotABadKey() = assertEquals(CloudError.ContentFiltered,
      CloudErrors.fromHttp(AiProviderId.STABILITY, 403, null, """{"name":"content_moderation","errors":["flagged"]}""", 0))
  @Test fun geminiInvalidKeyComesAsFourHundred() = assertEquals(CloudError.KeyRejected,
      CloudErrors.fromHttp(AiProviderId.GEMINI, 400, null, """{"error":{"code":400,"message":"API key not valid.","status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}""", 0))
  @Test fun retryAfterReadsSecondsOrADate() {
      assertEquals(30, CloudErrors.retryAfterSeconds("30", 0))
      val now = Instant.parse("2026-12-25T10:00:00Z").toEpochMilli()
      assertEquals(90, CloudErrors.retryAfterSeconds("Fri, 25 Dec 2026 10:01:30 GMT", now))
      assertNull(CloudErrors.retryAfterSeconds("soon", now))
  }
  @Test fun aMissingMessageIsUnexpected() = assertEquals(CloudError.UnexpectedAnswer, CloudErrors.fromHttp(AiProviderId.GROQ, 422, null, "<html>", 0))
  @Test fun exceptionsMapToTimeoutOrNoInternet() {
      assertEquals(CloudError.TimedOut, CloudErrors.fromException(SocketTimeoutException()))
      assertEquals(CloudError.NoInternet, CloudErrors.fromException(UnknownHostException("api.groq.com")))
  }
  @Test fun providerTextIsShortAndPlain() = assertEquals(300, CloudErrors.providerText("""{"message":"${"x".repeat(400)}"}""")!!.length)
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:model:test --tests '*CloudRulesTest' :core:ai:testDebugUnitTest --tests '*CloudErrorsTest'`
  - Expected: FAIL (compilation: unresolved `CloudRules`, `CloudErrors`).
- [ ] **Step 3: Implement `Cloud.kt` and `CloudErrors`.**
  - `isValidKey` checks the length and that every character is in `'\u0021'..'\u007e'`.
  - The JSON is read with kotlinx.serialization's `Json.parseToJsonElement`, inside a try. core:ai gets `implementation(libs.kotlinx.serialization.json)` and the `kotlin-serialization` plugin.
  - The 400 key check for Gemini looks for `API_KEY_INVALID` anywhere in the body.
  - A date `Retry-After` is parsed with `DateTimeFormatter.RFC_1123_DATE_TIME`, rounded up to whole seconds and never negative.
- [ ] **Step 4: Run them and see them pass.** The same command. Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(ai): cloud errors, key rule, usage months and limits"`

### Task 2: Key vault with the Android Keystore

**Files:**
- Create in `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/`:
  - `KeyCipher.kt` (with `SealedKey`);
  - `KeystoreKeyCipher.kt`;
  - `KeyVault.kt`;
  - `CloudQualifiers.kt`.
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/di/CloudModule.kt`; `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeKeyCipher.kt`; `core/ai/src/androidTest/kotlin/com/frameflow/studio/core/ai/device/KeystoreDeviceTest.kt`; `app/src/test/kotlin/com/frameflow/studio/BackupRulesTest.kt`
- Modify: `core/ai/build.gradle.kts` (`implementation(libs.androidx.datastore.preferences)`)
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/KeyVaultTest.kt`

**Interfaces:**
- Produces:
  - The cipher:
    ```kotlin
    class SealedKey(val iv: ByteArray, val data: ByteArray)
    interface KeyCipher { fun seal(plain: ByteArray): SealedKey; fun open(sealed: SealedKey): ByteArray? }
    ```
    `open` gives null when the data cannot be opened. It never throws.
  - `KeystoreKeyCipher @Inject constructor() : KeyCipher` uses:
    - `AndroidKeyStore` alias `frameflow.ai.keys`;
    - `KeyGenParameterSpec` with `PURPOSE_ENCRYPT or PURPOSE_DECRYPT`, `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE` and key size 256;
    - `AES/GCM/NoPadding` with a 128-bit tag and the IV the cipher chooses.
  - Qualifiers: `@AiKeysPreferences` and `@AiCloudPreferences`, both `DataStore<Preferences>`. `CloudModule` provides them for the files `ai_keys` and `ai_cloud`, and binds `KeyCipher`.
  - The vault:
    ```kotlin
    sealed interface KeyRead { data class Key(val value: String); data object Missing; data object Unreadable }
    @Singleton class KeyVault @Inject constructor(@AiKeysPreferences store: DataStore<Preferences>, cipher: KeyCipher) {
        val states: Flow<Map<AiProviderId, KeyState>>
        suspend fun save(provider: AiProviderId, key: String): Boolean
        suspend fun remove(provider: AiProviderId)
        suspend fun read(provider: AiProviderId): KeyRead
    }
    ```
    - Each provider's key is kept as two base64 preferences, `<PROVIDER>_iv` and `<PROVIDER>_data`.
    - `save` trims the key, checks `CloudRules.isValidKey` and gives false without writing when the key fails.
    - `states` opens each saved key to tell `SAVED` from `ENTER_AGAIN`.
  - `FakeKeyCipher(var failOpen: Boolean = false)` seals by reversing the bytes and uses a fixed 12-byte IV.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // KeyVaultTest (JUnit; the DataStore is a temp file made with PreferenceDataStoreFactory.create)
  @Test fun aSavedKeyReadsBack() = runTest {
      assertTrue(vault.save(AiProviderId.GROQ, "  gsk_abcdefgh  "))
      assertEquals(KeyRead.Key("gsk_abcdefgh"), vault.read(AiProviderId.GROQ))
      assertEquals(KeyState.SAVED, vault.states.first()[AiProviderId.GROQ])
      assertEquals(KeyState.NOT_SET, vault.states.first()[AiProviderId.STABILITY])
  }
  @Test fun aKeyThatBreaksTheRuleIsNotSaved() = runTest {
      assertFalse(vault.save(AiProviderId.GROQ, "short"))
      assertEquals(KeyRead.Missing, vault.read(AiProviderId.GROQ))
  }
  @Test fun theKeyIsNotStoredInPlainText() = runTest {
      vault.save(AiProviderId.GROQ, "gsk_abcdefgh")
      assertFalse(storeFile.readBytes().decodeToString().contains("gsk_abcdefgh"))
  }
  @Test fun anUnreadableKeyReadsAsEnterAgain() = runTest {
      vault.save(AiProviderId.STABILITY, "sk-abcdefgh")
      cipher.failOpen = true
      assertEquals(KeyRead.Unreadable, vault.read(AiProviderId.STABILITY))
      assertEquals(KeyState.ENTER_AGAIN, vault.states.first()[AiProviderId.STABILITY])
  }
  @Test fun removeForgetsTheKey() = runTest {
      vault.save(AiProviderId.GEMINI, "AIzaabcdefgh"); vault.remove(AiProviderId.GEMINI)
      assertEquals(KeyRead.Missing, vault.read(AiProviderId.GEMINI))
  }
  // BackupRulesTest (app, JUnit): reads src/main/res/xml/data_extraction_rules.xml and backup_rules.xml as text
  @Test fun cloudFilesAreNeverBackedUp() = listOf("data_extraction_rules.xml", "backup_rules.xml").forEach { name ->
      val xml = File("src/main/res/xml/$name").readText()
      listOf("ai_keys", "ai_cloud", "ai-results").forEach { assertFalse("$name names $it", xml.contains(it)) }
      assertFalse("$name must not include the whole datastore folder", Regex("""path="datastore/?"""").containsMatchIn(xml))
  }
  ```
  `KeystoreDeviceTest` (device): `aSealedKeyOpensAndATamperedOneDoesNot`.
  - It checks that `seal` then `open` gives the bytes back.
  - It flips one byte of `data` and checks that `open` gives null.
  - It logs `Log.i("FfDiag", "keystore round trip ok")`.
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*KeyVaultTest' :app:testPreviewUnitTest --tests '*BackupRulesTest'`
  - Expected: FAIL (compilation). BackupRulesTest passes on its own once it compiles: it pins rules that already hold.
- [ ] **Step 3: Implement the cipher, the vault, the qualifiers and `CloudModule`.** Then compile the device test: `./gradlew --offline -q :core:ai:compileDebugAndroidTestKotlin`.
- [ ] **Step 4: Run the tests and see them pass.** The same command, plus the compile. Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(ai): keys encrypted with the Android Keystore, kept out of backups"`

### Task 3: Consent, monthly limits and usage

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/CloudGate.kt`; `CloudAccounts.kt`; `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeCloudGate.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/CloudAccountsTest.kt`

**Interfaces:**
- Consumes: `KeyVault`, `KeyRead` (Task 2); `CloudRules`, `ProviderAccount`, `CloudError` (Task 1); `Clock` (core:common).
- Produces:
  ```kotlin
  interface CloudGate {
      /** Why a request to [provider] must not be sent now; null when it may. [counts]: whether it would count toward the limit. */
      suspend fun refusal(provider: AiProviderId, counts: Boolean): CloudError?
      suspend fun allow(provider: AiProviderId)
  }
  @Singleton class CloudAccounts @Inject constructor(@AiCloudPreferences store: DataStore<Preferences>, keys: KeyVault, clock: Clock) : CloudGate {
      internal constructor(store, keys, clock, zone: () -> ZoneId)
      val accounts: Flow<Map<AiProviderId, ProviderAccount>>
      val groqModel: Flow<GroqModel>
      suspend fun takeBack(provider: AiProviderId)
      suspend fun setLimit(provider: AiProviderId, limit: Int?)
      suspend fun setGroqModel(model: GroqModel)
      suspend fun recordRequest(provider: AiProviderId)
  }
  ```
  - `refusal` checks in this order:
    1. The key: `Missing` gives `NoKey`, `Unreadable` gives `EnterKeyAgain`.
    2. Consent: missing gives `NeedsConsent`.
    3. When `counts`, the limit: `usedThisMonth >= limit` gives `LimitReached(limit)`.
  - `recordRequest` stores the month (`<P>_month`) with the count (`<P>_count`). A new month starts again at 1.
  - `FakeCloudGate(var refusal: CloudError? = null)` records the providers passed to `allow`.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  @Test fun nothingIsSentWithoutAKey() = runTest { assertEquals(CloudError.NoKey, accounts.refusal(AiProviderId.GROQ, counts = true)) }
  @Test fun aKeyWithoutConsentAsksFirst() = runTest {
      keys.save(AiProviderId.GROQ, "gsk_abcdefgh")
      assertEquals(CloudError.NeedsConsent, accounts.refusal(AiProviderId.GROQ, counts = false))
      accounts.allow(AiProviderId.GROQ)
      assertNull(accounts.refusal(AiProviderId.GROQ, counts = true))
  }
  @Test fun theLimitRefusesBeforeSending() = runTest {
      ready(AiProviderId.STABILITY); accounts.setLimit(AiProviderId.STABILITY, 10)
      repeat(10) { accounts.recordRequest(AiProviderId.STABILITY) }
      assertEquals(CloudError.LimitReached(10), accounts.refusal(AiProviderId.STABILITY, counts = true))
      assertNull(accounts.refusal(AiProviderId.STABILITY, counts = false))
  }
  @Test fun aNewMonthStartsAtZero() = runTest {
      ready(AiProviderId.GROQ); now = dec31; repeat(3) { accounts.recordRequest(AiProviderId.GROQ) }
      now = jan1
      assertEquals(0, accounts.accounts.first().getValue(AiProviderId.GROQ).usedThisMonth)
      accounts.recordRequest(AiProviderId.GROQ)
      assertEquals(1, accounts.accounts.first().getValue(AiProviderId.GROQ).usedThisMonth)
  }
  @Test fun consentCanBeTakenBack() = runTest {
      ready(AiProviderId.GEMINI); accounts.takeBack(AiProviderId.GEMINI)
      assertEquals(CloudError.NeedsConsent, accounts.refusal(AiProviderId.GEMINI, counts = false))
      assertFalse(accounts.accounts.first().getValue(AiProviderId.GEMINI).allowed)
  }
  @Test fun anUnreadableKeyAsksForItAgain() = runTest {
      ready(AiProviderId.GROQ); cipher.failOpen = true
      assertEquals(CloudError.EnterKeyAgain, accounts.refusal(AiProviderId.GROQ, counts = true))
  }
  @Test fun groqUsesTurboUntilChanged() = runTest {
      assertEquals(GroqModel.TURBO, accounts.groqModel.first())
      accounts.setGroqModel(GroqModel.LARGE); assertEquals(GroqModel.LARGE, accounts.groqModel.first())
  }
  ```
  `ready(p)` saves a valid key and allows `p`. The clock reads a `var now`, and the zone is UTC.
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*CloudAccountsTest'`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement `CloudGate`, `CloudAccounts` and `FakeCloudGate`.** Bind `CloudGate` to `CloudAccounts` in `CloudModule`.
- [ ] **Step 4: Run them and see them pass.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(ai): consent, monthly limits and requests counted per provider"`

### Task 4: One HTTP client for the three hosts

**Files:**
- Modify:
  - `gradle/libs.versions.toml`: `okhttp = "5.5.1"`, `okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }` and `okhttp-mockwebserver = { group = "com.squareup.okhttp3", name = "mockwebserver3", version.ref = "okhttp" }`;
  - `core/ai/build.gradle.kts`: `implementation(libs.okhttp)`, `testImplementation(libs.okhttp.mockwebserver)`, `androidTestImplementation(libs.okhttp.mockwebserver)`;
  - `app/src/main/kotlin/com/frameflow/studio/di/AppModule.kt`: provides `@AppVersionName` from `BuildConfig.VERSION_NAME`;
  - `app/src/main/AndroidManifest.xml`: `android:usesCleartextTraffic="false"`.
- Create:
  - `core/common/src/main/kotlin/com/frameflow/studio/core/common/AppVersion.kt`;
  - `core/ai/src/main/AndroidManifest.xml`;
  - in `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/`: `CloudHttp.kt`, `CloudHosts.kt`, `NetworkCheck.kt` (with `AndroidNetworkCheck`), `CallAwait.kt`.
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/CloudHttpTest.kt`; `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/Multipart.kt` (test helper: `fun formField(body: String, name: String): String?` and `fun formFields(body: String, name: String): List<String>`, which read a part's text value from a recorded multipart body)

**Interfaces:**
- Consumes: `CloudGate`/`CloudAccounts` (Task 3); `KeyVault`/`KeyRead` (Task 2); `CloudErrors` (Task 1).
- Produces:
  - Results:
    ```kotlin
    sealed interface CloudOutcome<out T> { data class Ok<T>(val value: T) : CloudOutcome<T>; data class Failed(val error: CloudError) : CloudOutcome<Nothing> }
    sealed interface CloudReply {
        data class Ok(val code: Int, val headers: Headers, val contentType: String?, val body: ByteArray, val file: File?) : CloudReply
        data class Failed(val error: CloudError) : CloudReply
    }
    ```
  - Hosts:
    ```kotlin
    class CloudHosts(val base: Map<AiProviderId, HttpUrl>, val downloadSuffixes: List<String>, val requireHttps: Boolean) {
        companion object { val PRODUCTION: CloudHosts }
    }
    ```
    `PRODUCTION` uses `https://<host>/` for each provider, with download suffixes `.googleapis.com` and `.googleusercontent.com`.
  - `fun interface NetworkCheck { fun isOnline(): Boolean }`. `AndroidNetworkCheck` checks `ConnectivityManager.activeNetwork` and `NET_CAPABILITY_INTERNET`.
  - The client:
    ```kotlin
    @Singleton class CloudHttp internal constructor(client: OkHttpClient, gate: CloudGate, keys: KeyVault, accounts: CloudAccounts?, network: NetworkCheck, val hosts: CloudHosts, clock: Clock) {
        @Inject constructor(@AppVersionName version: String, gate: CloudGate, keys: KeyVault, accounts: CloudAccounts, network: NetworkCheck, clock: Clock)
        fun url(provider: AiProviderId, path: String): HttpUrl
        suspend fun send(provider: AiProviderId, counts: Boolean, build: (key: String) -> Request): CloudReply
        suspend fun sendToFile(provider: AiProviderId, counts: Boolean, target: File, build: (key: String) -> Request): CloudReply
        suspend fun download(provider: AiProviderId, url: String, target: File): CloudOutcome<File>
    }
    ```
    - `send` runs these steps in order:
      1. Not online → `NoInternet`.
      2. `gate.refusal(provider, counts)`.
      3. Read the key.
      4. Build the request with it.
      5. Refuse a host that is not the provider's own (`UnexpectedAnswer`), and plain http when `requireHttps`. Nothing connects in either case.
      6. Await it with cancellation, which cancels the call.
      7. A 2xx gives `Ok`, with the body capped at 8 MiB (`UnexpectedAnswer` past it), and calls `accounts.recordRequest` when `counts`.
      8. Anything else goes through `CloudErrors.fromHttp`.
    - `sendToFile` streams a 2xx body whose type is not JSON into `target` (`.part`, then rename; the part is deleted on any failure or cancel) and gives `Ok(file = target)`. A 2xx JSON body is read into `body` instead, with `file = null`.
    - `download` sends the key header (the provider's) only when the URL's host is the provider's own. It follows up to 5 redirects by hand, without any key, only to HTTPS hosts that end in a download suffix (`UnexpectedAnswer` otherwise). It streams the body like `sendToFile` and never counts.
    - The `@Inject` constructor builds the `OkHttpClient`:
      - connect 15 s, read 120 s, write 120 s;
      - `cache(null)`, `followRedirects(false)`, `followSslRedirects(false)`;
      - an interceptor that sets `User-Agent: FRAMEFLOW-Studio/$version`.
- Produces (core:common): `@Qualifier annotation class AppVersionName`.

- [ ] **Step 1: Resolve the new libraries once, online.**
  - Run: `./gradlew -q :core:ai:dependencies --configuration debugUnitTestRuntimeClasspath | grep -E "okhttp|mockwebserver3" | head -3`
  - Expected: lines for `okhttp:5.5.1` and `mockwebserver3:5.5.1`.
  - Read the API of MockWebServer3 and `RecordedRequest` with `javap`, from the jar in the Gradle cache, in a new empty directory. The tests below use `MockResponse.Builder().code(..).body(..).addHeader(..).build()`, `server.url(path)`, `takeRequest()`, `recorded.url`, `recorded.headers` and `recorded.body?.utf8()`. Adjust only the test syntax to the real API, and keep each assertion.
- [ ] **Step 2: Write the failing tests** (`CloudHttpTest`, JUnit with a real MockWebServer; `CloudHosts(base = all three → server.url("/"), downloadSuffixes = listOf("localhost"), requireHttps = false)`).
  ```kotlin
  @Test fun theUserAgentNamesOnlyTheApp() = runBlocking {
      server.enqueue(ok("{}")); http.send(GROQ, counts = false) { key -> get("openai/v1/models", key) }
      assertEquals("FRAMEFLOW-Studio/0.6.1-test", server.takeRequest().headers["User-Agent"])
  }
  @Test fun theKeyGoesInTheProvidersHeader() = runBlocking {
      server.enqueue(ok("{}")); server.enqueue(ok("{}"))
      http.send(GROQ, false) { key -> get("x", key) }
      assertEquals("Bearer gsk_abcdefgh", server.takeRequest().headers["Authorization"])
      http.send(GEMINI, false) { key -> Request.Builder().url(http.url(GEMINI, "v1beta/models")).header("x-goog-api-key", key).build() }
      val gemini = server.takeRequest()
      assertEquals("AIzaabcdefgh", gemini.headers["x-goog-api-key"]); assertNull(gemini.url.queryParameter("key"))
  }
  @Test fun anotherHostIsNeverCalled() = runBlocking {
      val reply = http.send(GROQ, false) { Request.Builder().url("http://example.invalid/x").build() }
      assertEquals(CloudReply.Failed(CloudError.UnexpectedAnswer), reply); assertEquals(0, server.requestCount)
  }
  @Test fun offlineSendsNothing() = runBlocking { online = false
      assertEquals(CloudReply.Failed(CloudError.NoInternet), http.send(GROQ, true) { get("x", it) }); assertEquals(0, server.requestCount) }
  @Test fun anUnreadableKeySendsNothing() = runBlocking { cipher.failOpen = true
      assertEquals(CloudReply.Failed(CloudError.EnterKeyAgain), http.send(GROQ, true) { get("x", it) }); assertEquals(0, server.requestCount) }
  @Test fun theLimitRefusesBeforeSending() = runBlocking {
      accounts.setLimit(GROQ, 10); repeat(10) { accounts.recordRequest(GROQ) }
      assertEquals(CloudReply.Failed(CloudError.LimitReached(10)), http.send(GROQ, true) { get("x", it) }); assertEquals(0, server.requestCount)
  }
  @Test fun onlyAcceptedRequestsAreCounted() = runBlocking {
      server.enqueue(ok("{}")); server.enqueue(MockResponse.Builder().code(500).build()); server.enqueue(ok("{}"))
      http.send(GROQ, true) { get("a", it) }; http.send(GROQ, true) { get("b", it) }; http.send(GROQ, false) { get("c", it) }
      assertEquals(1, accounts.accounts.first().getValue(GROQ).usedThisMonth)
  }
  @Test fun tooManyRequestsCarriesRetryAfter() = runBlocking {
      server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After", "12").build())
      assertEquals(CloudReply.Failed(CloudError.TooManyRequests(12)), http.send(GROQ, true) { get("x", it) })
  }
  @Test fun aSlowAnswerTimesOut() = runBlocking { // client built with a 200 ms read timeout for this test
      server.enqueue(ok("{}").newBuilder().headersDelay(2, TimeUnit.SECONDS).build())
      assertEquals(CloudReply.Failed(CloudError.TimedOut), quickHttp.send(GROQ, false) { get("x", it) })
  }
  @Test fun aDownloadFollowsARedirectWithoutTheKey() = runBlocking {
      server.enqueue(MockResponse.Builder().code(302).addHeader("Location", server.url("/signed/video.mp4")).build())
      server.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "video/mp4").body("MP4DATA").build())
      val target = File(tmp, "v.mp4")
      assertEquals(CloudOutcome.Ok(target), http.download(GEMINI, server.url("/v1beta/files/abc:download?alt=media").toString(), target))
      assertEquals("AIzaabcdefgh", server.takeRequest().headers["x-goog-api-key"])
      assertNull(server.takeRequest().headers["x-goog-api-key"]); assertEquals("MP4DATA", target.readText())
  }
  @Test fun aRedirectToAnyOtherHostIsRefused() = runBlocking {
      server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "http://example.invalid/v.mp4").build())
      assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), http.download(GEMINI, server.url("/f").toString(), File(tmp, "v.mp4")))
      assertEquals(1, server.requestCount); assertFalse(File(tmp, "v.mp4").exists())
  }
  @Test fun cancellingStopsTheCallAndLeavesNoFile() = runBlocking {
      server.enqueue(ok("x").newBuilder().bodyDelay(5, TimeUnit.SECONDS).addHeader("Content-Type", "image/png").build())
      val target = File(tmp, "out.png")
      val job = launch(Dispatchers.IO) { http.sendToFile(STABILITY, true, target) { get("y", it) } }
      delay(300); job.cancelAndJoin()
      assertFalse(target.exists()); assertTrue(tmp.listFiles()!!.none { it.name.endsWith(".part") })
  }
  ```
  `ok(body)` is a 200 JSON response. `get(path, key)` builds a GET of `http.url(GROQ, path)` with `Authorization: Bearer $key`. Every provider has a saved key and consent before each test, except where the test changes that.
- [ ] **Step 3: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*CloudHttpTest'`
  - Expected: FAIL (compilation).
- [ ] **Step 4: Implement the client.**
  - `Call.await(read: (Response) -> T): T` is a `suspendCancellableCoroutine` around `enqueue`. The body is read on OkHttp's thread inside the callback, and `invokeOnCancellation` calls `call.cancel()`.
  - Add the permissions manifest. Provide `NetworkCheck` and `@AppVersionName` through Hilt.
- [ ] **Step 5: Run them and see them pass, and compile the Hilt graph.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*CloudHttpTest' :app:compilePreviewJavaWithJavac`
  - Expected: PASS.
- [ ] **Step 6: Commit.** `git commit -m "feat(ai): one HTTP client for the three provider hosts"`

### Task 5: Groq transcription, through the same 16 kHz windows

**Files:**
- Create in `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/`:
  - `speech/WindowedHearing.kt`;
  - `cloud/CloudListener.kt`;
  - `cloud/GroqTranscriber.kt`.
- Create: `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeCloudListener.kt`
- Modify: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/speech/MlKitSpeechListener.kt`; `speech/WordTiming.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/GroqTranscriberTest.kt`; add to `speech/MlKitSpeechListenerTest.kt` and `speech/WordTimingTest.kt`

**Interfaces:**
- Consumes:
  - `CloudHttp`, `CloudOutcome`, `CloudReply` (Task 4);
  - `CloudAccounts.groqModel` and `CloudGate` (Task 3);
  - Part A's `SpeechItems`, `SpeechAudio`, `WordTiming`, `HeardResult`, `AiProgress`.
- Produces:
  - `TimedText(text: String, startMs: Long, endMs: Long? = null)`. `WordTiming.timeline` uses a given `endMs` as the word's end; it is still clamped to the item's end, and to no earlier than the start.
  - The shared listening loop:
    ```kotlin
    internal class WindowedHearing(audio: SpeechAudio, cacheDir: File, io: CoroutineDispatcher) {
        suspend fun hear(items: List<Pair<String, SpeechItem>>, lengthUs: Long, onProgress: (AiProgress) -> Unit,
                         hearWindow: suspend (File) -> List<TimedText>): HeardResult
    }
    ```
    - This is Part A's window loop moved out of `MlKitSpeechListener`.
    - `CloudRefusedException(val error: CloudError)` thrown by `hearWindow` passes through. Any other exception gives `Failed(ENGINE_FAILED)`.
    - The run folder is deleted in `withContext(NonCancellable + io)`. This fixes Part A's deferred minor, where a cancelled run left its folder.
  - The cloud listener:
    ```kotlin
    interface CloudListener {
        suspend fun captions(projectId: String, document: ProjectDocument, language: String?, onProgress: (AiProgress) -> Unit): CloudOutcome<HeardResult>
        suspend fun transcribe(uri: String, language: String?, onProgress: (AiProgress) -> Unit): CloudOutcome<HeardResult>
    }
    class GroqTranscriber : CloudListener   // @Inject constructor(context, http, gate, accounts, locator, probe, @IoDispatcher io)
    ```
    `language` is a BCP-47 tag. Its language subtag (`"ms-MY"` → `"ms"`) is sent; nothing is sent for null.
  - `FakeCloudListener(var outcome: CloudOutcome<HeardResult>)` records its calls. `gate` (a `CompletableDeferred<Unit>?`) holds it until completed.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // GroqTranscriberTest (MockWebServer; the fake PcmSource of Part A's speech tests; Groq key saved and allowed)
  @Test fun theRequestCarriesTheWavAndWordTimestamps() = runBlocking {
      server.enqueue(json("""{"text":"hi","words":[{"word":"hi","start":0.1,"end":0.4}]}"""))
      groq.transcribe(SPEECH_URI, "ms-MY") {}
      val r = server.takeRequest(); val body = r.body!!.utf8()
      assertEquals("/openai/v1/audio/transcriptions", r.url.encodedPath)
      assertEquals("Bearer gsk_abcdefgh", r.headers["Authorization"])
      assertEquals("whisper-large-v3-turbo", formField(body, "model"))
      assertEquals("verbose_json", formField(body, "response_format"))
      assertEquals(listOf("word", "segment"), formFields(body, "timestamp_granularities[]"))
      assertEquals("0", formField(body, "temperature")); assertEquals("ms", formField(body, "language"))
      assertTrue(body.contains("""filename="audio.wav"""")); assertTrue(body.contains("Content-Type: audio/wav"))
      assertTrue(body.contains("RIFF"))
  }
  @Test fun wordsLandOnTheTimeline() = runBlocking {   // one clip of speech at 2 s on the timeline, speed 1
      server.enqueue(json("""{"words":[{"word":"hello","start":0.5,"end":0.9},{"word":"world","start":1.0,"end":1.4}]}"""))
      val heard = (groq.captions("p", speechAt2s, null) {} as CloudOutcome.Ok).value as HeardResult.Heard
      assertEquals(listOf(HeardWord("hello", 2_500_000, 2_900_000), HeardWord("world", 3_000_000, 3_400_000)), heard.words)
  }
  @Test fun segmentsAloneAreSpreadOverTheirTime() = runBlocking {
      server.enqueue(json("""{"segments":[{"start":0.0,"end":2.0,"text":" one two "}]}"""))
      val heard = (groq.transcribe(SPEECH_URI, null) {} as CloudOutcome.Ok).value as HeardResult.Heard
      assertEquals(listOf(HeardWord("one", 0, 1_000_000), HeardWord("two", 1_000_000, 2_000_000)), heard.words)
  }
  @Test fun eachWindowIsOneCountedRequest() = runBlocking {   // 25 minutes of speech: windows of 10, 10 and 5 minutes
      repeat(3) { server.enqueue(json("""{"words":[]}""")) }
      groq.transcribe(LONG_URI, null) {}
      assertEquals(3, server.requestCount); assertEquals(3, accounts.accounts.first().getValue(AiProviderId.GROQ).usedThisMonth)
  }
  @Test fun theLimitMidRunStopsBeforeTheNextWindow() = runBlocking {
      accounts.setLimit(AiProviderId.GROQ, 10); repeat(9) { accounts.recordRequest(AiProviderId.GROQ) }
      server.enqueue(json("""{"words":[{"word":"a","start":0,"end":0.2}]}"""))
      assertEquals(CloudOutcome.Failed(CloudError.LimitReached(10)), groq.transcribe(LONG_URI, null) {})
      assertEquals(1, server.requestCount)
  }
  @Test fun aFileGroqRefusesAsLargeSaysSo() = runBlocking {
      server.enqueue(MockResponse.Builder().code(413).build())
      assertEquals(CloudOutcome.Failed(CloudError.TooLarge), groq.transcribe(SPEECH_URI, null) {})
  }
  @Test fun musicOnlyIsNoSpeechWithoutARequest() = runBlocking {
      assertEquals(CloudOutcome.Ok(HeardResult.NoSpeech), groq.captions("p", musicOnly, null) {}); assertEquals(0, server.requestCount)
  }
  @Test fun moreThanAnHourIsTooLongWithoutARequest() = runBlocking {
      assertEquals(CloudOutcome.Ok(HeardResult.TooLong), groq.captions("p", seventyMinutesOfSpeech, null) {}); assertEquals(0, server.requestCount)
  }
  @Test fun noKeyIsRefusedBeforeAnythingIsRead() = runBlocking {
      vault.remove(AiProviderId.GROQ)
      assertEquals(CloudOutcome.Failed(CloudError.NoKey), groq.transcribe(SPEECH_URI, null) {}); assertEquals(0, pcm.decodes)
  }
  @Test fun windowFilesAreDeletedAsTheyGo() = runBlocking {
      repeat(3) { server.enqueue(json("""{"words":[]}""")) }; groq.transcribe(LONG_URI, null) {}
      assertTrue(cacheDir.walkTopDown().none { it.isFile })
  }
  // MlKitSpeechListenerTest
  @Test fun aCancelledRunLeavesNoFolder() = runTest {   // the fake model suspends forever on its first window
      val job = launch { listener.transcribe(SPEECH_URI, "en-US") {} }; model.firstHeard.await(); job.cancelAndJoin()
      assertTrue(cacheDir.listFiles().orEmpty().isEmpty())
  }
  // WordTimingTest
  @Test fun aGivenEndIsKept() = assertEquals(listOf(HeardWord("hi", 100_000, 400_000)),
      WordTiming.timeline(listOf(TimedText("hi", 100, endMs = 400)), windowStartUs = 0, item = wholeItem(10_000_000)))
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*GroqTranscriberTest' --tests '*MlKitSpeechListenerTest' --tests '*WordTimingTest'`
  - Expected: FAIL. The Groq and word tests fail on compilation; `aCancelledRunLeavesNoFolder` fails on its assertion.
- [ ] **Step 3: Implement.**
  - Move the loop into `WindowedHearing` and make `MlKitSpeechListener` use it.
  - `GroqTranscriber` then works in this order:
    1. It checks `gate.refusal(GROQ, counts = true)` before reading any sound.
    2. It checks the items and the length exactly as Part A does.
    3. It sends each window as a multipart `POST` through `http.send(GROQ, counts = true)`, with the model from `accounts.groqModel.first()`.
    4. It parses `words`; when there are none, it splits each `segments[i].text` on whitespace and spreads it evenly over that segment's time.
  - A failed reply throws `CloudRefusedException(error)` out of `hearWindow`. It is caught at the top and turned into `CloudOutcome.Failed`.
  - Bind `CloudListener` to `GroqTranscriber`.
- [ ] **Step 4: Run them and see them pass, with all of `:core:ai`.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest`
  - Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(ai): Groq transcription through the same 16 kHz windows"`

### Task 6: Stability AI client

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/StabilityClient.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/StabilityClientTest.kt`

**Interfaces:**
- Consumes: `CloudHttp.send`/`sendToFile`, `CloudOutcome` (Task 4); `ImageAspect`, `ImageStyle` (Task 1).
- Produces:
  ```kotlin
  @Singleton class StabilityClient internal constructor(http: CloudHttp, pollMillis: Long, maxWaitMillis: Long) {
      @Inject constructor(http: CloudHttp) : this(http, 5_000, 600_000)
      suspend fun erase(image: ByteArray, imageType: String, mask: ByteArray, target: File): CloudOutcome<File>
      suspend fun upscaleFast(image: ByteArray, imageType: String, target: File): CloudOutcome<File>
      suspend fun upscaleConservative(image: ByteArray, imageType: String, prompt: String, target: File): CloudOutcome<File>
      suspend fun generate(prompt: String, aspect: ImageAspect, negative: String?, style: ImageStyle?, target: File): CloudOutcome<File>
      suspend fun music(prompt: String, seconds: Int, target: File): CloudOutcome<File>
      suspend fun credits(): CloudOutcome<Double>
  }
  ```
  - Every `POST` is `multipart/form-data`, even without a file. It carries `Authorization: Bearer`, `Accept: image/*` (music: `audio/*`), `output_format`, and `counts = true`.
  - The image parts are named `tile.jpg`/`image.png` with their type. The mask part is `mask.png`.
  - A 2xx with `finish-reason: CONTENT_FILTERED` deletes `target` and gives `ContentFiltered`.
  - When `music` gets a JSON `{"id": …}`, it asks `GET /v2beta/audio/results/{id}` (`Accept: audio/*`, not counted) every `pollMillis`:
    - a 202 means it is still working;
    - a 200 with audio is the result;
    - past `maxWaitMillis` gives `TimedOut`.
  - `credits` reads `GET /v1/user/balance` and the `credits` number, not counted.

- [ ] **Step 1: Write the failing tests** (MockWebServer; `pollMillis = 10`, `maxWaitMillis = 2_000`).
  ```kotlin
  @Test fun eraseSendsTheTileAndTheMask() = runBlocking {
      server.enqueue(png("ERASED")); val out = File(tmp, "e.png")
      assertEquals(CloudOutcome.Ok(out), stability.erase(JPEG, "image/jpeg", MASK, out))
      val r = server.takeRequest(); val body = r.body!!.utf8()
      assertEquals("/v2beta/stable-image/edit/erase", r.url.encodedPath); assertEquals("image/*", r.headers["Accept"])
      assertTrue(r.headers["Content-Type"]!!.startsWith("multipart/form-data"))
      assertTrue(body.contains("""name="image"; filename="tile.jpg"""")); assertTrue(body.contains("""name="mask"; filename="mask.png""""))
      assertEquals("png", formField(body, "output_format")); assertEquals("ERASED", out.readText())
  }
  @Test fun upscaleFastSendsTheImage() = runBlocking {
      server.enqueue(png("BIG")); stability.upscaleFast(PNG, "image/png", File(tmp, "u.png"))
      assertEquals("/v2beta/stable-image/upscale/fast", server.takeRequest().url.encodedPath)
  }
  @Test fun enhanceSendsTheDescription() = runBlocking {
      server.enqueue(png("SHARP")); stability.upscaleConservative(PNG, "image/png", "a cat on a sofa", File(tmp, "c.png"))
      val r = server.takeRequest()
      assertEquals("/v2beta/stable-image/upscale/conservative", r.url.encodedPath); assertEquals("a cat on a sofa", formField(r.body!!.utf8(), "prompt"))
  }
  @Test fun generateSendsAFormEvenWithoutFiles() = runBlocking {
      server.enqueue(png("ART")); server.enqueue(png("ART"))
      stability.generate("a lighthouse", ImageAspect.WIDE, "fog", ImageStyle.CINEMATIC, File(tmp, "g.png"))
      val body = server.takeRequest().body!!.utf8()
      assertEquals("a lighthouse", formField(body, "prompt")); assertEquals("16:9", formField(body, "aspect_ratio"))
      assertEquals("fog", formField(body, "negative_prompt")); assertEquals("cinematic", formField(body, "style_preset"))
      stability.generate("a lighthouse", ImageAspect.SQUARE, null, null, File(tmp, "h.png"))
      val plain = server.takeRequest().body!!.utf8()
      assertNull(formField(plain, "negative_prompt")); assertNull(formField(plain, "style_preset"))
  }
  @Test fun aFilteredImageIsNotKept() = runBlocking {
      server.enqueue(png("BLURRED").newBuilder().addHeader("finish-reason", "CONTENT_FILTERED").build()); val out = File(tmp, "f.png")
      assertEquals(CloudOutcome.Failed(CloudError.ContentFiltered), stability.generate("x", ImageAspect.SQUARE, null, null, out)); assertFalse(out.exists())
  }
  @Test fun outOfCreditsIsNamed() = runBlocking {
      server.enqueue(MockResponse.Builder().code(402).body("""{"name":"payment_required","errors":["no credits"]}""").build())
      assertEquals(CloudOutcome.Failed(CloudError.NoCredits), stability.upscaleFast(PNG, "image/png", File(tmp, "u.png")))
  }
  @Test fun musicThatComesAtOnceIsSaved() = runBlocking {
      server.enqueue(audio("MP3")); val out = File(tmp, "m.mp3")
      assertEquals(CloudOutcome.Ok(out), stability.music("calm piano", 30, out))
      val r = server.takeRequest(); val body = r.body!!.utf8()
      assertEquals("/v2beta/audio/stable-audio-2/text-to-audio", r.url.encodedPath); assertEquals("audio/*", r.headers["Accept"])
      assertEquals("30", formField(body, "duration")); assertEquals("mp3", formField(body, "output_format"))
  }
  @Test fun musicThatComesLaterIsAskedForUntilReady() = runBlocking {
      server.enqueue(json("""{"id":"job1"}""")); server.enqueue(MockResponse.Builder().code(202).body("""{"id":"job1","status":"in-progress"}""").build())
      server.enqueue(audio("MP3")); val out = File(tmp, "m.mp3")
      assertEquals(CloudOutcome.Ok(out), stability.music("calm piano", 30, out))
      server.takeRequest(); assertEquals("/v2beta/audio/results/job1", server.takeRequest().url.encodedPath)
      assertEquals(1, used(AiProviderId.STABILITY))
  }
  @Test fun musicThatNeverComesTimesOut() = runBlocking {
      server.enqueue(json("""{"id":"job1"}""")); repeat(400) { server.enqueue(MockResponse.Builder().code(202).body("{}").build()) }
      assertEquals(CloudOutcome.Failed(CloudError.TimedOut), stability.music("x", 5, File(tmp, "m.mp3")))
  }
  @Test fun creditsAreReadAndNotCounted() = runBlocking {
      server.enqueue(json("""{"credits":12.5}"""))
      assertEquals(CloudOutcome.Ok(12.5), stability.credits()); assertEquals("/v1/user/balance", server.takeRequest().url.encodedPath)
      assertEquals(0, used(AiProviderId.STABILITY))
  }
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*StabilityClientTest'`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement `StabilityClient`.**
- [ ] **Step 4: Run them and see them pass.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(ai): Stability AI client for erase, upscale, enhance, images and music"`

### Task 7: Gemini API Veo client

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/GeminiVideoClient.kt`; `VeoModels.kt`; `VeoModelStore.kt`
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/GeminiVideoClientTest.kt`; `VeoModelsTest.kt`

**Interfaces:**
- Consumes: `CloudHttp` (Task 4); `VideoAspect` (Task 1); `@AiCloudPreferences` (Task 2).
- Produces:
  ```kotlin
  data class VeoModel(val name: String, val displayName: String)          // name like "models/veo-3.1-generate-preview"
  sealed interface VeoCheck { data object Running; data class Done(val videoUri: String); data object Filtered; data class Failed(val message: String) }
  @Singleton class GeminiVideoClient @Inject constructor(http: CloudHttp) {
      suspend fun models(): CloudOutcome<List<VeoModel>>
      suspend fun start(model: String, prompt: String, image: ByteArray?, aspect: VideoAspect, seconds: Int): CloudOutcome<String>
      suspend fun check(operation: String): CloudOutcome<VeoCheck>
      suspend fun download(videoUri: String, target: File): CloudOutcome<File>
  }
  object VeoModels { fun newest(models: List<VeoModel>): VeoModel? }
  @Singleton class VeoModelStore @Inject constructor(@AiCloudPreferences store: DataStore<Preferences>, clock: Clock) {
      suspend fun fresh(): List<VeoModel>?          // null when never read or read more than 24 h ago
      suspend fun save(models: List<VeoModel>)
      val choice: Flow<String?>; suspend fun choose(name: String?)
  }
  ```
  - `models` reads `GET /v1beta/models?pageSize=1000`, following `nextPageToken` for at most 5 pages, not counted. It keeps names containing `veo` whose `supportedGenerationMethods` has `predictLongRunning`.
  - `start` sends `POST /v1beta/{model}:predictLongRunning` with this exact JSON, counted, and gives back `name`:
    ```json
    {"instances":[{"prompt":"…","image":{"bytesBase64Encoded":"…","mimeType":"image/jpeg"}}],"parameters":{"aspectRatio":"16:9","durationSeconds":8}}
    ```
    `image` is left out when there is no photo.
  - `check` reads `GET /v1beta/{operation}`, not counted:
    - `done` false or missing → `Running`;
    - `error.message` → `Failed`;
    - `response.generateVideoResponse.generatedSamples[0].video.uri` → `Done`;
    - a non-zero `raiMediaFilteredCount` with no sample → `Filtered`;
    - anything else → `Failed("")`. The caller shows that as `UnexpectedAnswer`.
  - `newest` picks the highest version from `veo-(\d+)(?:\.(\d+))?`. On a tie it prefers a name without `fast`, then one without `preview`, then the first by name.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  @Test fun theRequestCarriesTheDocumentedFields() = runBlocking {
      server.enqueue(json("""{"name":"models/veo-3.1-generate-preview/operations/op1"}"""))
      val op = gemini.start("models/veo-3.1-generate-preview", "a red kite", JPEG, VideoAspect.TALL, 6)
      assertEquals(CloudOutcome.Ok("models/veo-3.1-generate-preview/operations/op1"), op)
      val r = server.takeRequest(); val sent = Json.parseToJsonElement(r.body!!.utf8()).jsonObject
      assertEquals("/v1beta/models/veo-3.1-generate-preview:predictLongRunning", r.url.encodedPath)
      assertEquals("AIzaabcdefgh", r.headers["x-goog-api-key"])
      val instance = sent["instances"]!!.jsonArray[0].jsonObject
      assertEquals("a red kite", instance["prompt"]!!.jsonPrimitive.content)
      assertEquals(Base64.getEncoder().encodeToString(JPEG), instance["image"]!!.jsonObject["bytesBase64Encoded"]!!.jsonPrimitive.content)
      assertEquals("image/jpeg", instance["image"]!!.jsonObject["mimeType"]!!.jsonPrimitive.content)
      assertEquals("9:16", sent["parameters"]!!.jsonObject["aspectRatio"]!!.jsonPrimitive.content)
      assertEquals(6, sent["parameters"]!!.jsonObject["durationSeconds"]!!.jsonPrimitive.int)
  }
  @Test fun withoutAPhotoNoImageIsSent() = runBlocking {
      server.enqueue(json("""{"name":"op"}""")); gemini.start("models/veo-x", "waves", null, VideoAspect.WIDE, 8)
      assertFalse(server.takeRequest().body!!.utf8().contains("image"))
  }
  @Test fun checksReadRunningDoneFilteredAndErrors() = runBlocking {
      server.enqueue(json("""{"name":"op","done":false}"""))
      server.enqueue(json("""{"done":true,"response":{"generateVideoResponse":{"generatedSamples":[{"video":{"uri":"https://generativelanguage.googleapis.com/v1beta/files/f1:download?alt=media"}}]}}}"""))
      server.enqueue(json("""{"done":true,"response":{"generateVideoResponse":{"raiMediaFilteredCount":1,"raiMediaFilteredReasons":["x"]}}}"""))
      server.enqueue(json("""{"done":true,"error":{"code":3,"message":"Unsupported aspect"}}"""))
      assertEquals(CloudOutcome.Ok(VeoCheck.Running), gemini.check("op"))
      assertEquals(CloudOutcome.Ok(VeoCheck.Done("https://generativelanguage.googleapis.com/v1beta/files/f1:download?alt=media")), gemini.check("op"))
      assertEquals(CloudOutcome.Ok(VeoCheck.Filtered), gemini.check("op"))
      assertEquals(CloudOutcome.Ok(VeoCheck.Failed("Unsupported aspect")), gemini.check("op"))
  }
  @Test fun startIsCountedAndChecksAreNot() = runBlocking {
      server.enqueue(json("""{"name":"op"}""")); repeat(2) { server.enqueue(json("""{"done":false}""")) }
      gemini.start("models/veo-x", "a", null, VideoAspect.WIDE, 4); gemini.check("op"); gemini.check("op")
      assertEquals(1, used(AiProviderId.GEMINI))
  }
  @Test fun theModelsListKeepsVeoModelsThatRunLong() = runBlocking {
      server.enqueue(json("""{"models":[
        {"name":"models/gemini-2.5-flash","displayName":"Gemini","supportedGenerationMethods":["generateContent"]},
        {"name":"models/veo-2.0-generate-001","displayName":"Veo 2","supportedGenerationMethods":["predictLongRunning"]},
        {"name":"models/veo-3.1-fast-generate-preview","displayName":"Veo 3.1 Fast","supportedGenerationMethods":["predictLongRunning"]},
        {"name":"models/veo-3.1-generate-preview","displayName":"Veo 3.1","supportedGenerationMethods":["predictLongRunning"]}]}"""))
      val models = (gemini.models() as CloudOutcome.Ok).value
      assertEquals(3, models.size); assertEquals("models/veo-3.1-generate-preview", VeoModels.newest(models)!!.name)
  }
  // VeoModelsTest
  @Test fun theListIsReadAgainAfterADay() = runTest {
      store.save(listOf(VeoModel("models/veo-3.1-generate-preview", "Veo 3.1"))); assertNotNull(store.fresh())
      now += 25 * 3_600_000L; assertNull(store.fresh())
  }
  @Test fun noVeoMeansNone() = assertNull(VeoModels.newest(emptyList()))
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*GeminiVideoClientTest' --tests '*VeoModelsTest'`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement the client, `VeoModels` and `VeoModelStore`.**
- [ ] **Step 4: Run them and see them pass.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(ai): Gemini API Veo client with the documented request fields"`

### Task 8: App-wide cloud jobs and the AI results folder

**Files:**
- Create in `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/`:
  - `CloudJob.kt` (the types);
  - `CloudJobs.kt`;
  - `CloudJobStore.kt` (with `DataStoreCloudJobStore`);
  - `CloudResults.kt`.
- Create: `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeCloudJobStore.kt`
- Modify:
  - `core/media/src/main/kotlin/com/frameflow/studio/core/media/files/MediaDirectories.kt` (adds `aiResults`);
  - `core/media/.../di/MediaModule.kt` (`File(context.filesDir, "ai-results")`);
  - `core/testing/.../FakeMedia.kt` (`testMediaLocator`);
  - `core/data/.../storage/StorageRepository.kt` (`StorageUsage.aiResultsBytes`, `clearAiResults()`);
  - `feature/settings/.../StorageViewModel.kt` and `StorageScreen.kt` (`StorageBucket.AI_RESULTS`, the row and Clear);
  - `app/src/main/kotlin/com/frameflow/studio/StartupTasks.kt`;
  - settings strings (en/ms/in).
- Test: `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/CloudJobsTest.kt`; add to `StorageRepositoryTest`, `StorageViewModelTest` and `StartupTasksTest` (or create it)

**Interfaces:**
- Consumes: `CloudGate` (Task 3); `CloudOutcome` (Task 4); `HeardResult`; `IdGenerator`, `Clock` and `@ApplicationScope` (core:common).
- Produces:
  - The job types:
    ```kotlin
    enum class CloudJobKind { CAPTIONS, TRANSCRIPT, ERASE, UPSCALE, ENHANCE, IMAGE, MUSIC, VIDEO }
    sealed interface CloudOutput { data class FileResult(val file: File, val mimeType: String); data class Heard(val result: HeardResult) }
    sealed interface CloudJobState { data class Running(val progress: Float?); data class Done(val output: CloudOutput); data class Failed(val error: CloudError); data object Cancelled }
    data class CloudJob(val id: String, val key: String, val kind: CloudJobKind, val provider: AiProviderId, val projectId: String?, val baseAssetId: String?, val title: String, val note: String?, val startedAtMillis: Long, val state: CloudJobState)
    sealed interface CloudStart { data class Started(val id: String); data class Blocked(val error: CloudError); data object Busy }
    interface CloudWork { val jobId: String; fun progress(fraction: Float?); fun newFile(extension: String): File; suspend fun remember(operation: String, model: String) }
    @Serializable data class CloudJobRecord(val id: String, val key: String, val kind: CloudJobKind, val provider: AiProviderId, val projectId: String? = null,
        val baseAssetId: String? = null, val title: String = "", val note: String? = null, val startedAtMillis: Long, val fileName: String? = null, val mimeType: String? = null,
        val operation: String? = null, val model: String? = null)
    interface CloudJobStore { suspend fun load(): List<CloudJobRecord>; suspend fun save(records: List<CloudJobRecord>) }
    fun interface CloudResumer { suspend fun resume(work: CloudWork, record: CloudJobRecord): CloudOutcome<CloudOutput> }
    ```
  - The runner:
    ```kotlin
    @Singleton class CloudJobs @Inject constructor(@ApplicationScope scope: CoroutineScope, results: CloudResults, store: CloudJobStore, gate: CloudGate, ids: IdGenerator, clock: Clock) {
        val jobs: StateFlow<List<CloudJob>>
        fun job(key: String): Flow<CloudJob?>
        suspend fun start(key: String, kind: CloudJobKind, provider: AiProviderId, projectId: String? = null, baseAssetId: String? = null,
                          title: String = "", note: String? = null, work: suspend CloudWork.() -> CloudOutcome<CloudOutput>): CloudStart
        fun cancel(id: String)
        suspend fun dismiss(id: String, keepFile: Boolean = false)
        suspend fun restore(resumers: Map<CloudJobKind, CloudResumer>)
        suspend fun sweep()
        suspend fun clearResults()
        fun resultsBytes(): Long
    }
    class CloudResults(val dir: File) { fun newFile(jobId: String, extension: String): File; fun sizeBytes(): Long }
    ```
  - How `start` behaves:
    - A running job with the same key gives `Busy`.
    - `gate.refusal(provider, counts = true)` gives `Blocked`.
    - Otherwise it replaces any finished job with that key, deleting its file, and launches `work` in the app scope. The state then becomes one of these:
      - `Done` (a file result is written to the store);
      - `Failed`;
      - `Cancelled` (from `cancel`; the files from `newFile` are deleted and the record dropped);
      - `Failed(UnexpectedAnswer)` for any other exception.
  - `note` is what the screen that started a job needs to use its result later: Auto captions keeps `"replace"` or `"add"` there; `baseAssetId` is the photo a photo job was made from.
  - A heard result (`CloudOutput.Heard`) is kept in memory only; after the app is closed it is gone, and the person runs it again (plan decision: words are not written to disk outside a project).
  - `remember` writes the record with its operation, so it can be resumed.
  - `restore` turns records with a file that still exists into `Done` jobs. It hands records with an operation and no file to the resumer for their kind. It drops the rest.
  - `sweep` deletes files in `dir` last modified more than `CloudRules.RESULT_DAYS` days ago, with their records. It also deletes operation records older than that.
  - `clearResults` deletes every file that no `Running` job owns, and dismisses the finished jobs.
  - `DataStoreCloudJobStore` keeps the list as JSON under the key `jobs` in `ai_cloud`.
  - `StartupTasks.run` gets two more `attempt`s: `jobs.sweep()`, then `jobs.restore(mapOf(CloudJobKind.VIDEO to videoResumer))`. The resumer arrives in Task 17; until then the map is empty.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // CloudJobsTest: jobs run in `appScope` (a TestScope's backgroundScope); a fresh CloudJobs over the same store and dir is "after a restart"
  @Test fun aJobOutlivesTheScreenThatStartedIt() = runTest {
      val screen = CoroutineScope(coroutineContext + Job()); val release = CompletableDeferred<Unit>()
      screen.launch { jobs.start("image", IMAGE, STABILITY) { release.await(); CloudOutcome.Ok(CloudOutput.FileResult(newFile("png").apply { writeText("x") }, "image/png")) } }
      runCurrent(); screen.cancel(); release.complete(Unit); runCurrent()
      assertTrue(jobs.jobs.value.single().state is CloudJobState.Done)
  }
  @Test fun aBlockedJobNeverRuns() = runTest {
      gate.refusal = CloudError.NeedsConsent; var ran = false
      assertEquals(CloudStart.Blocked(CloudError.NeedsConsent), jobs.start("image", IMAGE, STABILITY) { ran = true; CloudOutcome.Failed(CloudError.NoKey) })
      runCurrent(); assertFalse(ran)
  }
  @Test fun oneJobPerKeyAtATime() = runTest {
      jobs.start("music", MUSIC, STABILITY) { awaitCancellation() }
      assertEquals(CloudStart.Busy, jobs.start("music", MUSIC, STABILITY) { CloudOutcome.Failed(CloudError.NoKey) })
  }
  @Test fun cancelStopsWaitingAndRemovesItsFiles() = runTest {
      lateinit var file: File
      val id = (jobs.start("video", VIDEO, GEMINI) { file = newFile("mp4").apply { writeText("part") }; awaitCancellation() } as CloudStart.Started).id
      runCurrent(); jobs.cancel(id); runCurrent()
      assertEquals(CloudJobState.Cancelled, jobs.jobs.value.single().state); assertFalse(file.exists()); assertTrue(store.load().isEmpty())
  }
  @Test fun aFinishedFileIsRememberedAcrossARestart() = runTest {
      jobs.start("image", IMAGE, STABILITY, title = "a lighthouse") { CloudOutcome.Ok(CloudOutput.FileResult(newFile("png").apply { writeText("x") }, "image/png")) }; runCurrent()
      val again = newJobs(); again.restore(emptyMap())
      val done = again.jobs.value.single(); assertEquals("a lighthouse", done.title)
      assertEquals("x", ((done.state as CloudJobState.Done).output as CloudOutput.FileResult).file.readText())
  }
  @Test fun aSavedVideoOperationIsResumedAfterARestart() = runTest {
      jobs.start("video", VIDEO, GEMINI) { remember("models/veo-x/operations/1", "models/veo-x"); awaitCancellation() }; runCurrent()
      val again = newJobs(); var resumed: CloudJobRecord? = null
      again.restore(mapOf(VIDEO to CloudResumer { work, record -> resumed = record
          CloudOutcome.Ok(CloudOutput.FileResult(work.newFile("mp4").apply { writeText("v") }, "video/mp4")) }))
      runCurrent()
      assertEquals("models/veo-x/operations/1", resumed!!.operation); assertTrue(again.jobs.value.single().state is CloudJobState.Done)
  }
  @Test fun resultsOlderThanSevenDaysAreRemoved() = runTest {
      val old = File(results.dir, "old.png").apply { writeText("o"); setLastModified(now - 8 * DAY) }
      val recent = File(results.dir, "new.png").apply { writeText("n"); setLastModified(now - 6 * DAY) }
      jobs.sweep(); assertFalse(old.exists()); assertTrue(recent.exists())
  }
  @Test fun clearKeepsARunningJobsFile() = runTest {
      lateinit var running: File; jobs.start("video", VIDEO, GEMINI) { running = newFile("mp4").apply { writeText("r") }; awaitCancellation() }
      jobs.start("image", IMAGE, STABILITY) { CloudOutcome.Ok(CloudOutput.FileResult(newFile("png").apply { writeText("i") }, "image/png")) }; runCurrent()
      jobs.clearResults(); assertTrue(running.exists()); assertEquals(listOf(VIDEO), jobs.jobs.value.map { it.kind })
  }
  @Test fun startingAgainReplacesTheOldResult() = runTest {
      lateinit var first: File
      jobs.start("image", IMAGE, STABILITY) { first = newFile("png").apply { writeText("1") }; CloudOutcome.Ok(CloudOutput.FileResult(first, "image/png")) }; runCurrent()
      jobs.start("image", IMAGE, STABILITY) { awaitCancellation() }; runCurrent()
      assertFalse(first.exists()); assertEquals(1, jobs.jobs.value.size)
  }
  @Test fun dismissDeletesTheFileUnlessKept() = runTest { /* Done job → dismiss(id) → file gone; with keepFile = true → file stays, job gone */ }
  // StorageRepositoryTest
  @Test fun aiResultsAreMeasuredAndCleared() = runTest { /* a 3-byte file in ai-results → usage().aiResultsBytes == 3; clearAiResults() → 0 */ }
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*CloudJobsTest' :core:data:testDebugUnitTest --tests '*StorageRepositoryTest'`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement the runner, the store, the results folder and the Storage row.**
  - The Storage row reads "AI results". It has the description "Cloud results you have not saved yet. Removed after 7 days." and Clear.
  - Add the `StartupTasks` attempts.
  - Bind `CloudJobStore` to `DataStoreCloudJobStore`, and provide `CloudResults(media.aiResults)`.
- [ ] **Step 4: Run them and see them pass, with the settings and app tests.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest :core:data:testDebugUnitTest :feature:settings:testDebugUnitTest :app:testPreviewUnitTest`
  - Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(ai): app-wide cloud jobs, saved results and their storage row"`

### Task 9: Settings › AI providers, with the shared consent, key and error UI

**Files:**
- Create:
  - `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/ProviderTester.kt`;
  - `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakeProviderTester.kt`;
  - in `core/ui/src/main/kotlin/com/frameflow/studio/core/ui/cloud/`: `CloudErrorText.kt`, `ConsentDialog.kt`, `KeyEntryDialog.kt`;
  - in `feature/settings/src/main/kotlin/com/frameflow/studio/feature/settings/ai/`: `AiProvidersScreen.kt`, `AiProvidersViewModel.kt`.
- Modify:
  - `feature/settings/.../navigation/SettingsNavigation.kt` (`AiProvidersRoute`, `navigateToAiProviders`, `aiProvidersScreen`; `settingsScreen` gains `onOpenAiProviders`);
  - `SettingsScreen.kt` (the row);
  - `PrivacyScreen.kt` (a cloud section);
  - `app/src/main/kotlin/com/frameflow/studio/navigation/FrameflowNavHost.kt`;
  - strings in `core/ui` and `feature/settings` (en/ms/in).
- Test:
  - `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/ProviderTesterTest.kt`;
  - `core/ui/src/test/kotlin/com/frameflow/studio/core/ui/cloud/CloudErrorTextTest.kt`, `ConsentDialogTest.kt`;
  - `feature/settings/src/test/kotlin/com/frameflow/studio/feature/settings/ai/AiProvidersViewModelTest.kt`, `AiProvidersScreenTest.kt`;
  - add `settingsOpensAiProviders` to `app/src/test/kotlin/com/frameflow/studio/NavigationTest.kt`.

**Interfaces:**
- Consumes: `KeyVault`, `KeyRead` (Task 2); `CloudAccounts`, `CloudGate` (Task 3); `CloudHttp` (Task 4); `StabilityClient.credits` (Task 6).
- Produces:
  ```kotlin
  interface ProviderTester { suspend fun test(provider: AiProviderId): CloudOutcome<Double?> }   // Stability: its credits; others: null
  class HttpProviderTester @Inject constructor(http: CloudHttp, stability: StabilityClient) : ProviderTester
  class FakeProviderTester(var outcome: CloudOutcome<Double?> = CloudOutcome.Ok(null)) : ProviderTester { val calls: List<AiProviderId> }

  @Composable fun cloudErrorText(error: CloudError, provider: AiProviderId): String
  @Composable fun ConsentDialog(provider: AiProviderId, onAllow: () -> Unit, onCancel: () -> Unit)
  @Composable fun KeyEntryDialog(provider: AiProviderId, refused: Boolean, onSave: (String) -> Unit, onCancel: () -> Unit)
  @Composable fun AddKeyLine(provider: AiProviderId, onOpenAiProviders: () -> Unit)   // "Add your <provider> key in Settings › AI providers." and a button

  data class ProviderRow(val provider: AiProviderId, val account: ProviderAccount)
  data class AiProvidersUiState(val rows: List<ProviderRow> = emptyList(), val groqModel: GroqModel = GroqModel.TURBO,
      val entering: AiProviderId? = null, val keyRefused: Boolean = false, val asking: AiProviderId? = null, val testing: AiProviderId? = null)
  sealed interface AiProvidersMessage {
      data class KeySaved(val provider: AiProviderId); data class KeyRemoved(val provider: AiProviderId)
      data class TestPassed(val provider: AiProviderId, val credits: Double?); data class TestFailed(val provider: AiProviderId, val error: CloudError)
  }
  @HiltViewModel class AiProvidersViewModel @Inject constructor(accounts: CloudAccounts, keys: KeyVault, tester: ProviderTester) : ViewModel() {
      val uiState: StateFlow<AiProvidersUiState>; val messages: Flow<AiProvidersMessage>
      fun enterKey(provider: AiProviderId); fun saveKey(text: String); fun cancelKey(); fun removeKey(provider: AiProviderId)
      fun test(provider: AiProviderId); fun askToAllow(provider: AiProviderId); fun allow(); fun refuse(); fun takeBack(provider: AiProviderId)
      fun setLimit(provider: AiProviderId, limit: Int?); fun setGroqModel(model: GroqModel)
  }
  ```
  - The tester sends through `CloudHttp` with `counts = false`, so it is refused without consent and never counted. It calls:
    - Groq: `GET /openai/v1/models`;
    - Gemini: `GET /v1beta/models?pageSize=1`;
    - Stability: `credits()`.

  - `test(provider)` without consent (`accounts.accounts`' `allowed`) sets `asking`, and sends nothing. `allow()` calls `accounts.allow`, then runs the waiting test, if any. `askToAllow` (the "Allowed to send" switch turned on) asks with no test waiting.
  - The screen has one section per provider, in the order Groq, Stability AI, Google Gemini API:
    - what it powers:
      - Groq: "Captions and speech to text";
      - Stability AI: "Image generation, erase, upscale, enhance and music";
      - Google Gemini API: "Video from words or a photo (Veo)";
    - the key state: "Not set", "Saved" or "Enter your key again";
    - requests this month: "3 of 25 requests this month", or the plural "%d requests this month" with no limit;
    - "Monthly limit" (a `ChoiceDialog` of `CloudRules.MONTHLY_LIMITS`, null shown as "Off");
    - for Groq only, "Model": "Whisper large v3 turbo (faster)" or "Whisper large v3 (more accurate)";
    - "Allowed to send" (a switch);
    - the buttons:
      - "Enter key" ("Change key" once saved);
      - Test and "Remove key" (only with a saved key; removing asks first);
      - "Get a key", which opens `provider.keyPageUrl` through `LocalUriHandler`.
  - The consent dialog:
    - title "Send to %1$s?";
    - then what is sent, per provider:
      - Groq: "The sound of your clips or file goes to api.groq.com, in pieces of up to 10 minutes, to be turned into words."
      - Stability: "Your photo, or your words, go to api.stability.ai, and the picture or music it makes comes back."
      - Gemini: "Your words, and the photo if you add one, go to generativelanguage.googleapis.com to make a video."
    - then: "%1$s\'s terms and privacy policy apply, and each request uses your credits with %1$s. You can take this back in Settings › AI providers.";
    - the buttons "Allow and continue" and "Cancel".
  - The key dialog:
    - title "%1$s key", and a hidden field labelled "Paste your key" (`PasswordVisualTransformation`, no autocorrect);
    - "Keys are encrypted on this phone and never backed up.";
    - when refused: "That doesn\'t look like a key: 8–256 characters, no spaces.";
    - the buttons Save and Cancel.
  - The error texts, one each:
    - NoInternet: "No internet connection.";
    - TimedOut: "%1$s didn\'t answer in time. Try again.";
    - KeyRejected: "%1$s didn\'t accept your key. Check it in Settings › AI providers.";
    - NoCredits: "Your %1$s account is out of credits.";
    - TooManyRequests: "Too many requests — try again in %1$d s", or "Too many requests — try again shortly" without a time;
    - ContentFiltered: "%1$s refused this under its safety rules.";
    - TooLarge: "The file is too large for %1$s.";
    - ProviderMessage: "%1$s said: %2$s";
    - ProviderTrouble: "%1$s is having trouble. Try again later.";
    - UnexpectedAnswer: "%1$s gave an answer FRAMEFLOW couldn\'t read.";
    - NoKey: "Add your %1$s key in Settings › AI providers.";
    - EnterKeyAgain: "Enter your %1$s key again in Settings › AI providers.";
    - NeedsConsent: "Allow FRAMEFLOW to send to %1$s first.";
    - LimitReached: "You\'ve reached this month\'s limit of %2$d requests to %1$s. Change it in Settings › AI providers.";
    - Unreadable: "FRAMEFLOW couldn\'t read this file.";
    - NotEnoughMemory: "There isn\'t enough free memory for this photo right now. Close other apps and try again."
  - Settings gets the row "AI providers", "Keys, consent and monthly limits", after "AI on this phone".
  - Privacy:
    - `privacy_tracking_body` becomes: "FRAMEFLOW doesn\'t track you or show ads. It connects to the internet only for the cloud AI features you turn on, and only to the provider you allow; Google Play services downloads the on-device AI models when they are first needed."
    - The new section "Cloud AI" says: "Cloud AI features use your own key for Groq, Stability AI or the Google Gemini API. Before the first request to each, FRAMEFLOW asks; then it sends only what the feature needs — the sound of your clips, a photo, or your words — to that provider\'s own address. Your keys are encrypted on this phone with the Android Keystore and are never backed up. Results wait in FRAMEFLOW\'s storage for 7 days unless you save or use them."

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // ProviderTesterTest (MockWebServer for all three hosts; keys saved and allowed)
  @Test fun groqIsTestedWithTheModelsList() = runBlocking {
      server.enqueue(json("""{"data":[]}""")); assertEquals(CloudOutcome.Ok(null), tester.test(AiProviderId.GROQ))
      assertEquals("/openai/v1/models", server.takeRequest().url.encodedPath)
  }
  @Test fun stabilityIsTestedWithItsCredits() = runBlocking {
      server.enqueue(json("""{"credits":42.0}""")); assertEquals(CloudOutcome.Ok(42.0), tester.test(AiProviderId.STABILITY))
  }
  @Test fun geminiIsTestedWithOneModel() = runBlocking {
      server.enqueue(json("""{"models":[]}""")); tester.test(AiProviderId.GEMINI)
      val r = server.takeRequest(); assertEquals("/v1beta/models", r.url.encodedPath); assertEquals("1", r.url.queryParameter("pageSize"))
  }
  @Test fun aTestNeedsConsentAndIsNeverCounted() = runBlocking {
      accounts.takeBack(AiProviderId.GROQ); assertEquals(CloudOutcome.Failed(CloudError.NeedsConsent), tester.test(AiProviderId.GROQ))
      assertEquals(0, server.requestCount)
      accounts.allow(AiProviderId.GROQ); server.enqueue(json("{}")); tester.test(AiProviderId.GROQ); assertEquals(0, used(AiProviderId.GROQ))
  }
  @Test fun aRejectedKeyFailsTheTest() = runBlocking {
      server.enqueue(MockResponse.Builder().code(401).build()); assertEquals(CloudOutcome.Failed(CloudError.KeyRejected), tester.test(AiProviderId.GROQ))
  }
  // CloudErrorTextTest (Robolectric, compose rule)
  @Test fun everyErrorHasItsOwnMessage() {   // every CloudError member, with TooManyRequests(30), ProviderMessage("Bad prompt"), LimitReached(25)
      val texts = errors.map { render { cloudErrorText(it, AiProviderId.STABILITY) } }
      assertEquals(texts.size, texts.toSet().size); assertTrue(texts.none { it.isBlank() })
      assertTrue("30" in texts[errors.indexOf(CloudError.TooManyRequests(30))]); assertTrue("Bad prompt" in texts[errors.indexOf(CloudError.ProviderMessage("Bad prompt"))])
      assertTrue("25" in texts[errors.indexOf(CloudError.LimitReached(25))]); assertTrue("Stability AI" in texts[errors.indexOf(CloudError.NoCredits)])
  }
  // ConsentDialogTest
  @Test fun theDialogNamesTheHostAndTheCredits() {
      setContent { ConsentDialog(AiProviderId.GEMINI, onAllow = { allowed = true }, onCancel = {}) }
      onNodeWithText("generativelanguage.googleapis.com", substring = true).assertExists(); onNodeWithText("credits", substring = true).assertExists()
      onNodeWithText("Allow and continue").performClick(); assertTrue(allowed)
  }
  // AiProvidersViewModelTest (Robolectric; real KeyVault and CloudAccounts over test DataStores, FakeKeyCipher, FakeProviderTester)
  @Test fun eachProviderShowsItsKeyStateUseAndLimit() = runTest {
      vault.save(GROQ, "gsk_abcdefgh"); accounts.allow(GROQ); accounts.setLimit(GROQ, 25); repeat(3) { accounts.recordRequest(GROQ) }
      val rows = vm.uiState.first { it.rows.isNotEmpty() }.rows
      assertEquals(listOf(GROQ, STABILITY, GEMINI), rows.map { it.provider })
      assertEquals(ProviderAccount(KeyState.SAVED, allowed = true, limit = 25, usedThisMonth = 3), rows[0].account)
  }
  @Test fun aKeyThatBreaksTheRuleIsRefused() = runTest {
      vm.enterKey(STABILITY); vm.saveKey("short")
      assertTrue(vm.uiState.value.keyRefused); assertEquals(STABILITY, vm.uiState.value.entering); assertEquals(KeyRead.Missing, vault.read(STABILITY))
  }
  @Test fun aGoodKeyIsSavedTrimmed() = runTest {
      vm.enterKey(STABILITY); vm.saveKey("  sk-abcdefgh  ")
      assertEquals(KeyRead.Key("sk-abcdefgh"), vault.read(STABILITY)); assertNull(vm.uiState.value.entering)
      assertEquals(AiProvidersMessage.KeySaved(STABILITY), vm.messages.first())
  }
  @Test fun testAsksBeforeSendingAnything() = runTest {
      vault.save(GEMINI, "AIzaabcdefgh"); vm.test(GEMINI)
      assertEquals(GEMINI, vm.uiState.value.asking); assertTrue(tester.calls.isEmpty())
      vm.allow(); advanceUntilIdle(); assertEquals(listOf(GEMINI), tester.calls)
  }
  @Test fun refusingSendsNothing() = runTest { vault.save(GEMINI, "AIzaabcdefgh"); vm.test(GEMINI); vm.refuse(); advanceUntilIdle(); assertTrue(tester.calls.isEmpty()) }
  @Test fun stabilitysTestShowsItsCredits() = runTest {
      vault.save(STABILITY, "sk-abcdefgh"); accounts.allow(STABILITY); tester.outcome = CloudOutcome.Ok(12.5)
      vm.test(STABILITY); assertEquals(AiProvidersMessage.TestPassed(STABILITY, 12.5), vm.messages.first())
  }
  @Test fun aFailedTestSaysWhy() = runTest {
      vault.save(GROQ, "gsk_abcdefgh"); accounts.allow(GROQ); tester.outcome = CloudOutcome.Failed(CloudError.KeyRejected)
      vm.test(GROQ); assertEquals(AiProvidersMessage.TestFailed(GROQ, CloudError.KeyRejected), vm.messages.first())
  }
  @Test fun takingBackAsksAgainNextTime() = runTest {
      vault.save(GROQ, "gsk_abcdefgh"); accounts.allow(GROQ); vm.takeBack(GROQ); vm.test(GROQ); assertEquals(GROQ, vm.uiState.value.asking)
  }
  @Test fun removingAKeyForgetsIt() = runTest { vault.save(GROQ, "gsk_abcdefgh"); vm.removeKey(GROQ); advanceUntilIdle(); assertEquals(KeyRead.Missing, vault.read(GROQ)) }
  @Test fun theLimitAndTheGroqModelAreKept() = runTest {
      vm.setLimit(STABILITY, 50); vm.setGroqModel(GroqModel.LARGE); advanceUntilIdle()
      assertEquals(50, accounts.accounts.first().getValue(STABILITY).limit); assertEquals(GroqModel.LARGE, accounts.groqModel.first())
  }
  // AiProvidersScreenTest
  @Test fun aSavedKeyShowsTestAndRemoveAndAnUnreadableOneAsksAgain() {
      // Groq SAVED (allowed, limit 25, used 3), Stability NOT_SET, Gemini ENTER_AGAIN
      onNodeWithText("Captions and speech to text").assertExists(); onNodeWithText("3 of 25 requests this month").assertExists()
      onNodeWithTag("test_GROQ").assertExists(); onNodeWithTag("remove_GROQ").assertExists(); onNodeWithTag("test_STABILITY").assertDoesNotExist()
      onNodeWithText("Enter your key again").assertExists()
  }
  @Test fun getAKeyOpensTheProvidersPage() { /* a recording LocalUriHandler; tap "get_key_STABILITY" → "https://platform.stability.ai/account/keys" */ }
  // NavigationTest
  @Test fun settingsOpensAiProviders() { /* Settings → "AI providers" → "Groq" shown → Back → Settings */ }
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*ProviderTesterTest' :core:ui:testDebugUnitTest :feature:settings:testDebugUnitTest :app:testPreviewUnitTest --tests '*NavigationTest'`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement.**
  - Build the tester, the three dialogs and texts, the view model and the screen, the route, the row and the privacy text.
  - Bind `ProviderTester` to `HttpProviderTester`.
- [ ] **Step 4: Run them and see them pass.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(settings): AI providers with keys, consent, limits and a test"`

### Task 10: AI Studio statuses follow the saved keys

**Files:**
- Modify:
  - `core/data/src/main/kotlin/com/frameflow/studio/core/data/ai/AiCatalogRepository.kt`;
  - `feature/aistudio/src/main/kotlin/com/frameflow/studio/feature/aistudio/AiStudioScreen.kt`;
  - `feature/aistudio/.../navigation/AiStudioNavigation.kt` (`aiStudioScreen` gains `onOpenAiProviders`);
  - `app/.../navigation/FrameflowNavHost.kt`;
  - aistudio strings.
- Test: add to `core/data/src/test/kotlin/com/frameflow/studio/core/data/ai/AiCatalogRepositoryTest.kt`, `feature/aistudio/src/test/.../AiStudioScreenTest.kt` and `app/src/test/kotlin/com/frameflow/studio/navigation/AiFeatureOpeningTest.kt`

**Interfaces:**
- Consumes: `KeyVault.states: Flow<Map<AiProviderId, KeyState>>` (Task 2); `resolveAiStatus` (Part A).
- Produces:
  ```kotlin
  class AiCatalogRepository internal constructor(engines: AiEngines, keys: Flow<Map<AiProviderId, KeyState>>, builtOnDevice: Set<AiFeatureId>, builtCloud: Set<AiFeatureId>) {
      @Inject constructor(engines: AiEngines, vault: KeyVault) : this(engines, vault.states, BUILT_ON_DEVICE, BUILT_CLOUD)
      val features: Flow<List<AiFeatureState>>     // again whenever the keys change
      companion object { val BUILT_ON_DEVICE: Set<AiFeatureId>; val BUILT_CLOUD: Set<AiFeatureId> = emptySet() }
  }
  ```
  - A feature's `keySaved` is `keys[id.cloud.provider] == KeyState.SAVED`. A key to enter again counts as not saved.
  - Each cloud feature task below adds its ids to `BUILT_CLOUD`.
  - In AI Studio a "Requires API" row is tapped to open Settings › AI providers. Its click label is "Add a key".

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // AiCatalogRepositoryTest (keys: a MutableStateFlow; builtCloud = setOf(IMAGE_GENERATION, CAPTIONS))
  @Test fun aCloudFeatureWithASavedKeyIsAvailable() = runTest {
      keys.value = mapOf(STABILITY to KeyState.SAVED)
      assertEquals(AiFeatureStatus.AVAILABLE, repo.features.first().status(IMAGE_GENERATION))
  }
  @Test fun withoutAKeyItRequiresTheApi() = runTest { keys.value = emptyMap(); assertEquals(AiFeatureStatus.REQUIRES_API, repo.features.first().status(IMAGE_GENERATION)) }
  @Test fun aKeyToEnterAgainStillRequiresTheApi() = runTest {
      keys.value = mapOf(STABILITY to KeyState.ENTER_AGAIN); assertEquals(AiFeatureStatus.REQUIRES_API, repo.features.first().status(IMAGE_GENERATION))
  }
  @Test fun statusesFollowTheKeys() = runTest {
      repo.features.test {
          assertEquals(AiFeatureStatus.REQUIRES_API, awaitItem().status(IMAGE_GENERATION))
          keys.value = mapOf(STABILITY to KeyState.SAVED); assertEquals(AiFeatureStatus.AVAILABLE, awaitItem().status(IMAGE_GENERATION))
      }
  }
  @Test fun captionsOnThePhoneStayAvailableWithoutAKey() = runTest { keys.value = emptyMap(); assertEquals(AiFeatureStatus.AVAILABLE, repo.features.first().status(CAPTIONS)) }
  // AiStudioScreenTest
  @Test fun aFeatureThatRequiresAnApiOpensAiProviders() {
      // IMAGE_GENERATION with REQUIRES_API
      onNodeWithText("Image generation").performClick(); assertTrue(openedProviders)
  }
  // AiFeatureOpeningTest
  @Test fun requiresApiOpensSettingsAiProviders() { /* AI Studio → a Requires API row → the AI providers screen */ }
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:data:testDebugUnitTest --tests '*AiCatalogRepositoryTest' :feature:aistudio:testDebugUnitTest :app:testPreviewUnitTest --tests '*AiFeatureOpeningTest'`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement.**
  - The catalogue maps the key flow, reading the engines' states on each change.
  - The screen and the route carry `onOpenAiProviders`, which the app wires to `navigateToAiProviders`.
- [ ] **Step 4: Run them and see them pass.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(aistudio): cloud statuses follow the saved keys"`

### Task 11: Groq in Auto captions and Speech to text

**Files:**
- Modify:
  - `core/model/src/main/kotlin/com/frameflow/studio/core/model/ai/Cloud.kt` (`enum class HearWith { PHONE, GROQ }`);
  - in `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/`:
    - `EditorViewModel.kt`;
    - `captions/AutoCaptionsSheet.kt`;
    - `work/EditorWork.kt`, `work/WorkDialogs.kt`;
    - `EditorScreen.kt` (the consent dialog);
    - `navigation/EditorNavigation.kt` (`onOpenAiProviders`);
  - in `feature/aistudio/.../speech/`: `SpeechToTextViewModel.kt`, `SpeechToTextScreen.kt`;
  - `core/data/.../ai/AiCatalogRepository.kt` (`BUILT_CLOUD`);
  - `app/.../navigation/FrameflowNavHost.kt`;
  - strings.
- Test: `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/EditorCloudCaptionsTest.kt`; add to `feature/aistudio/src/test/.../speech/SpeechToTextViewModelTest.kt` and `AiCatalogRepositoryTest`

**Interfaces:**
- Consumes: `CloudListener` (Task 5); `CloudJobs`, `CloudJob`, `CloudOutput.Heard` (Task 8); `KeyVault.states`, `CloudAccounts.allow` (Tasks 2–3); `ConsentDialog`, `AddKeyLine`, `cloudErrorText` (Task 9).
- Produces:
  - Editor state and work:
    - `AutoCaptionsUi` gains `hearWith: HearWith` and `groqKey: KeyState`.
      - With `GROQ`, `selected == null` means "Detect language", a chip shown for Groq only.
      - `canStart` with `GROQ` is `groqKey == KeyState.SAVED`.
    - `EditorWork.Cloud(val jobId: String, val kind: CloudJobKind, val provider: AiProviderId, val progress: Float?, val startedAtMillis: Long)` — not `Measured`.
    - `EditorUiState.consent: AiProviderId?`.
    - `EditorMessage.CloudFailed(val error: CloudError, val provider: AiProviderId)` and `EditorMessage.CloudStopped(val provider: AiProviderId)`.
  - Editor functions:
    - `fun chooseHearWith(choice: HearWith)`, `fun allowCloud()`, `fun refuseCloud()`;
    - `private fun startCloud(key: String, kind: CloudJobKind, provider: AiProviderId, baseAssetId: String? = null, note: String? = null, work: suspend CloudWork.() -> CloudOutcome<CloudOutput>)`. It starts the job with the editor's project id, and handles the start result:
      - `Blocked(NeedsConsent)` sets `consent`, and `allowCloud` starts it again;
      - any other `Blocked` shows `CloudFailed`;
      - `Busy` does nothing.
  - The editor and its cloud jobs:
    - The editor watches `CloudJobs.jobs` for its project's jobs (`captions:<projectId>`; `photo:<projectId>` from Task 13), from when its session opens.
    - A running job shows `EditorWork.Cloud` and makes the editor `busy`.
    - A `Done` job is used once, then dismissed:
      - a `CAPTIONS` result is grouped into cues and placed as one step, replacing or adding by its `note`;
      - `NoSpeech`, `TooLong` and `Failed` show their Part A messages.
    - `Failed` shows `CloudFailed`. `Cancelled` shows `CloudStopped`.
    - `cancelWork()` with `EditorWork.Cloud` calls `jobs.cancel(jobId)`.
  - The work dialog:
    - With a measured `progress`, it shows the percentage.
    - Otherwise it shows a spinner and the time since `startedAtMillis` as `m:ss`, ticking each second.
    - Its titles: "Making captions with %1$s", "Erasing with %1$s", "Upscaling with %1$s", "Enhancing with %1$s".
    - Below Cancel: "Cancel stops waiting. %1$s may still count this request."
  - The sheet:
    - The chips "On this phone" and "Groq".
    - Groq without a saved key shows `AddKeyLine`.
    - The default is `PHONE` when the chosen language can be heard on the phone; otherwise `GROQ` when its key is saved; otherwise `PHONE`.
  - Speech to text:
    - `SpeechToTextUiState` gains `hearWith`, `groqKey` and `consent: Boolean`, and a phase `CloudFailed(val error: CloudError)`.
    - `SpeechToTextMessage.Stopped(val provider: AiProviderId)`.
    - `fun chooseHearWith(choice: HearWith)`, `fun allow()`, `fun refuse()`.
    - The job key is `"transcript"`.
    - A transcript that arrives while the screen is closed is shown when it is opened again, and then dismissed.
  - `BUILT_CLOUD += CAPTIONS, SPEECH_TO_TEXT`.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // EditorCloudCaptionsTest (Robolectric; FakeCloudListener; a real CloudJobs on backgroundScope over FakeCloudJobStore; Groq key saved)
  @Test fun groqCaptionsArePlacedAsOneStep() = runTest {
      accounts.allow(GROQ); listener.outcome = CloudOutcome.Ok(HeardResult.Heard(words("hello", "world"), 2_000_000))
      vm.openAutoCaptions(); vm.chooseHearWith(HearWith.GROQ); vm.startAutoCaptions(); advanceUntilIdle()
      assertEquals(listOf("hello world"), document().captions.map { it.text }); vm.undo(); assertTrue(document().captions.isEmpty())
  }
  @Test fun groqAsksBeforeSending() = runTest {
      vm.openAutoCaptions(); vm.chooseHearWith(HearWith.GROQ); vm.startAutoCaptions(); advanceUntilIdle()
      assertEquals(GROQ, vm.uiState.value.consent); assertTrue(listener.calls.isEmpty())
      vm.allowCloud(); advanceUntilIdle(); assertEquals(1, listener.calls.size)
  }
  @Test fun captionsArriveAfterTheEditorIsOpenedAgain() = runTest {
      accounts.allow(GROQ); listener.gate = CompletableDeferred(); listener.outcome = CloudOutcome.Ok(HeardResult.Heard(words("again"), 1_000_000))
      vm.openAutoCaptions(); vm.chooseHearWith(HearWith.GROQ); vm.setReplaceCaptions(false); vm.startAutoCaptions(); runCurrent()
      clear(vm); listener.gate!!.complete(Unit); runCurrent()
      val reopened = newEditor(); advanceUntilIdle(); assertEquals(listOf("again"), document().captions.map { it.text })
  }
  @Test fun aRunningJobKeepsTheEditorWaiting() = runTest {
      accounts.allow(GROQ); listener.gate = CompletableDeferred(); startGroqCaptions(); runCurrent()
      assertTrue(vm.uiState.value.work is EditorWork.Cloud); assertFalse(vm.findScenes())
  }
  @Test fun cancelStopsWaitingAndSaysItMayStillCount() = runTest {
      accounts.allow(GROQ); listener.gate = CompletableDeferred(); startGroqCaptions(); runCurrent()
      vm.cancelWork(); advanceUntilIdle()
      assertEquals(EditorMessage.CloudStopped(GROQ), vm.messages.first()); assertTrue(document().captions.isEmpty())
  }
  @Test fun aRefusalSaysWhy() = runTest {
      accounts.allow(GROQ); listener.outcome = CloudOutcome.Failed(CloudError.TooManyRequests(30)); startGroqCaptions(); advanceUntilIdle()
      assertEquals(EditorMessage.CloudFailed(CloudError.TooManyRequests(30), GROQ), vm.messages.first())
  }
  @Test fun thePhoneIsTheDefaultWhenItCanListen() = runTest { vm.openAutoCaptions(); advanceUntilIdle(); assertEquals(HearWith.PHONE, vm.uiState.value.autoCaptions!!.hearWith) }
  @Test fun groqIsTheDefaultWhenThePhoneCannot() = runTest {
      speech.languages = listOf(SpeechLanguage("ms-MY", EngineState.UNAVAILABLE)); vm.openAutoCaptions(); advanceUntilIdle()
      assertEquals(HearWith.GROQ, vm.uiState.value.autoCaptions!!.hearWith)
  }
  // SpeechToTextViewModelTest
  @Test fun aGroqTranscriptIsShown() = runTest { /* GROQ chosen, allowed, Heard → phase Done with the paragraphs */ }
  @Test fun groqAsksBeforeSendingTheFile() = runTest { /* chooseFile → consent true, no call; allow → one call */ }
  @Test fun returningShowsTheRunningTranscript() = runTest { /* a Running "transcript" job before the view model → phase Listening */ }
  @Test fun cancelSaysGroqMayStillCount() = runTest { /* gate; cancel → Stopped(GROQ) */ }
  // AiCatalogRepositoryTest
  @Test fun captionsAndSpeechToTextAreBuiltWithGroq() = assertTrue(setOf(CAPTIONS, SPEECH_TO_TEXT).all { it in AiCatalogRepository.BUILT_CLOUD })
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest --tests '*EditorCloudCaptionsTest' :feature:aistudio:testDebugUnitTest :core:data:testDebugUnitTest`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement.**
  - Wire `CloudListener`, `CloudJobs`, `KeyVault` and `CloudAccounts` into both view models.
  - Add the sheet chips, the work dialog's cloud form, the consent dialog, and the editor's `onOpenAiProviders` route.
- [ ] **Step 4: Run them, and all of the editor's and AI Studio's tests.**
  - Run: `./gradlew --offline -q :feature:editor:testDebugUnitTest :feature:aistudio:testDebugUnitTest :core:data:testDebugUnitTest :app:testPreviewUnitTest`
  - Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(editor): captions and speech to text with Groq, as app-wide jobs"`

### Task 12: Erase — brush, tile, blend and the Stability photo service

**Files:**
- Create:
  - in `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/photo/`:
    - `Brush.kt` (`BrushPoint`, `BrushStroke`, `PixelRect`, `BrushMask`);
    - `EraseTile.kt`, `EraseBlend.kt`, `EraseMemory.kt`;
    - `PhotoCloud.kt`, `StabilityPhotoCloud.kt`, `ResultPictures.kt`;
  - `core/testing/src/main/kotlin/com/frameflow/studio/core/testing/FakePhotoCloud.kt` and `TestPng.kt`.
- Test: in `core/ai/src/test/kotlin/com/frameflow/studio/core/ai/cloud/photo/`: `BrushMaskTest.kt`, `EraseTileTest.kt`, `EraseBlendTest.kt`, `EraseMemoryTest.kt`, `StabilityPhotoCloudTest.kt`, `ResultPicturesTest.kt`

**Interfaces:**
- Consumes: `StabilityClient.erase` (Task 6); `CloudWork`, `CloudOutput` (Task 8); `UprightPictures.decode(uri, rotationDegrees, maxLongSide)`, `MediaLocator`, `OwnedMedia` (Part A).
- Produces:
  ```kotlin
  data class BrushPoint(val x: Float, val y: Float)                    // fractions of the upright photo
  data class BrushStroke(val points: List<BrushPoint>, val radius: Float, val erase: Boolean)   // radius: a fraction of the long side
  data class PixelRect(val left: Int, val top: Int, val right: Int, val bottom: Int) { val width: Int; val height: Int }   // right and bottom exclusive
  object BrushMask {
      fun render(strokes: List<BrushStroke>, width: Int, height: Int): ByteArray      // 8-bit, 255 brushed; later strokes win
      fun bounds(mask: ByteArray, width: Int, height: Int): PixelRect?               // null when nothing is brushed
      fun boundsOf(strokes: List<BrushStroke>, width: Int, height: Int): PixelRect?  // from the geometry, eraser strokes ignored
  }
  data class TilePlan(val rect: PixelRect, val scale: Float)
  object EraseTile { const val MAX_PIXELS = 9_437_184; const val MIN_SIDE = 64; const val MAX_ASPECT = 2.5f
      fun plan(photoWidth: Int, photoHeight: Int, brushed: PixelRect): TilePlan? }
  object EraseBlend { fun featherOf(tileLongSide: Int): Int    // max(2, round(0.01 × long side))
      fun blend(original: IntArray, answer: IntArray, mask: ByteArray, width: Int, height: Int, feather: Int): IntArray }
  object EraseMemory { fun fits(photoWidth: Int, photoHeight: Int, tileWidth: Int, tileHeight: Int, availableBytes: Long): Boolean }
  interface PhotoCloud {
      suspend fun erase(photo: MediaAsset, strokes: List<BrushStroke>, work: CloudWork): CloudOutcome<CloudOutput>
      suspend fun upscale(photo: MediaAsset, factor: Int, work: CloudWork): CloudOutcome<CloudOutput>          // Task 14
      suspend fun enhance(photo: MediaAsset, description: String?, work: CloudWork): CloudOutcome<CloudOutput> // Task 14
  }
  class ResultPictures @Inject constructor(locator: MediaLocator, clock: Clock, ids: IdGenerator) {
      suspend fun adopt(projectId: String, file: File, prefix: String): MediaAsset?     // prefix "erase", "upscale" or "enhance"
  }
  data class PhotoCall(val kind: CloudJobKind, val photo: MediaAsset, val strokes: List<BrushStroke> = emptyList(), val factor: Int? = null, val description: String? = null)
  class FakePhotoCloud(var resultWidth: Int? = null, var resultHeight: Int? = null) : PhotoCloud {   // null: the photo's upright size
      var outcome: CloudOutcome<CloudOutput>? = null; var gate: CompletableDeferred<Unit>? = null; val calls: List<PhotoCall>
  }
  object TestPng { fun write(file: File, width: Int, height: Int, argb: Int = 0xFF336699.toInt()) }   // a valid one-colour PNG, written without Bitmap
  ```
  - The brush:
    - A stroke paints circles of `r = radius × long side` px along each segment, every `r / 2` px at most (and at least every pixel).
    - Pixel (x, y) is inside a circle at point p when `(x − p.x × width)² + (y − p.y × height)² ≤ r²`: whole pixel positions, no half-pixel offset.
    - An eraser stroke paints 0.
  - `EraseTile.plan`:
    1. It grows `brushed` by `max(64, round(0.25 × the brushed area's longer side))` on each side, within the photo.
    2. It grows the short side to `ceil(long / 2.5)`, centred and shifted to stay within the photo. It gives null when the photo is too narrow for that.
    3. It grows each side to at least 64, and gives null when the photo is smaller.
    4. It sets `scale = min(1, sqrt(9_437_184 / (w × h)))`.
  - The blend:
    - The weight is `min(mask, blur(mask)) / 255`, where blur is two box-blur passes of radius `feather`.
    - Outside the mask the weight is 0, so those pixels are copied unchanged; the edge fades inward.
    - Every channel, alpha included, is mixed by that weight.
  - Memory: `(photo pixels + 3 × tile pixels) × 4 ≤ availableBytes / 2`.
  - `StabilityPhotoCloud.erase`:
    1. It decodes the upright photo at full size, with no limit (`UprightPictures.decode(photo.uri, photo.rotationDegrees, Int.MAX_VALUE)`). If it cannot, it gives `Failed(Unreadable)`; on `OutOfMemoryError`, `Failed(NotEnoughMemory)`.
    2. It renders the mask at full size and plans the tile. With no plan, it gives `Failed(Unreadable)`; the editor checks the plan before starting.
    3. It crops and scales the tile and the tile's mask, then sends them: the tile as a JPEG at quality 90, encoded again at × 0.75 while over 9 MiB, and the mask as an 8-bit PNG.
    4. It decodes the answer and scales it to the tile's pixel size. It blends the answer into the full photo's tile area, using the full-size mask, so every unbrushed pixel keeps its original value.
    5. It writes a PNG to `work.newFile("png")` and gives `FileResult(file, "image/png")`.

    Every bitmap is recycled in a `finally`.
  - `FakePhotoCloud` writes a `TestPng` of its result size through `work.newFile("png")`, unless `outcome` is set. `TestPng` is a small encoder using `Deflater` and `CRC32`, so view model tests need no native graphics.
  - `ResultPictures.adopt`:
    - It reads the width and height from the PNG's header (its IHDR chunk), so no bitmap is decoded, and gives null for a file that is not a PNG.
    - It renames the file into the project's media folder as `<prefix>-<id>.png` (both are in `filesDir`).
    - It builds the `MediaAsset` by hand, as Part A's cut-outs do: kind `IMAGE`, `image/png`, its width and height, rotation 0, its size, and `importedAtMillis = clock.nowMillis()`.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // BrushMaskTest
  @Test fun aDotPaintsACircle() {
      val mask = BrushMask.render(listOf(BrushStroke(listOf(BrushPoint(0.5f, 0.5f)), radius = 0.1f, erase = false)), 100, 100)
      assertEquals(255, mask.at(50, 50)); assertEquals(255, mask.at(59, 50)); assertEquals(0, mask.at(62, 50)); assertEquals(0, mask.at(0, 0))
  }
  @Test fun aLineHasNoGaps() {
      val mask = BrushMask.render(listOf(BrushStroke(listOf(BrushPoint(0.1f, 0.5f), BrushPoint(0.9f, 0.5f)), 0.02f, false)), 100, 100)
      assertTrue((10..90).all { mask.at(it, 50) == 255 })
  }
  @Test fun theEraserTakesTheBrushOff() {
      val dot = listOf(BrushPoint(0.5f, 0.5f))
      assertEquals(0, BrushMask.render(listOf(BrushStroke(dot, 0.1f, false), BrushStroke(dot, 0.1f, true)), 100, 100).at(50, 50))
  }
  @Test fun boundsCoverWhatIsBrushed() {
      val mask = BrushMask.render(listOf(BrushStroke(listOf(BrushPoint(0.5f, 0.5f)), 0.1f, false)), 100, 100)
      assertEquals(PixelRect(40, 40, 61, 61), BrushMask.bounds(mask, 100, 100)); assertNull(BrushMask.bounds(ByteArray(100 * 100), 100, 100))
  }
  // EraseTileTest
  @Test fun aSmallBrushGetsA64PixelMargin() =   // margin max(64, 25) = 64
      assertEquals(TilePlan(PixelRect(936, 536, 1164, 764), 1f), EraseTile.plan(4000, 3000, PixelRect(1000, 600, 1100, 700)))
  @Test fun aLongThinBrushIsWidenedToTwoAndAHalfToOne() =   // margin 750, clamped to (0, 2150, 3750, 3000), then the height grown to 1500 within the photo
      assertEquals(TilePlan(PixelRect(0, 1500, 3750, 3000), 1f), EraseTile.plan(4000, 3000, PixelRect(0, 2900, 3000, 2950)))
  @Test fun aBigTileIsScaledUnderTheLimit() {
      val plan = EraseTile.plan(6000, 4000, PixelRect(0, 0, 6000, 4000))!!
      assertTrue((plan.rect.width * plan.scale).toInt() * (plan.rect.height * plan.scale).toInt() <= EraseTile.MAX_PIXELS)
  }
  @Test fun aPanoramaBrushedEndToEndCannotBeSent() = assertNull(EraseTile.plan(10_000, 1000, PixelRect(0, 400, 10_000, 600)))
  @Test fun aPhotoUnder64IsRefused() = assertNull(EraseTile.plan(50, 50, PixelRect(10, 10, 20, 20)))
  // EraseBlendTest
  @Test fun outsideTheBrushEveryPixelStays() {   // 200 × 200 random original, answer all green, a brushed disc of radius 40 at the centre
      val out = EraseBlend.blend(original, answer, mask, 200, 200, feather = 4)
      (0 until 200 * 200).filter { mask[it] == 0.toByte() }.forEach { assertEquals(original[it], out[it]) }
  }
  @Test fun theMiddleOfTheBrushIsTheAnswer() = assertEquals(GREEN, EraseBlend.blend(original, answer, mask, 200, 200, 4)[100 * 200 + 100])
  @Test fun theEdgeFadesInward() {
      val out = EraseBlend.blend(original, answer, mask, 200, 200, 4); val edge = 100 * 200 + 139   // just inside the disc's edge
      assertNotEquals(original[edge], out[edge]); assertNotEquals(GREEN, out[edge])
  }
  // EraseMemoryTest
  @Test fun halfTheFreeMemoryMustHoldTheBitmaps() {
      val need = (4000L * 3000 + 3L * 2000 * 2000) * 4 * 2
      assertTrue(EraseMemory.fits(4000, 3000, 2000, 2000, need)); assertFalse(EraseMemory.fits(4000, 3000, 2000, 2000, need - 1))
  }
  // StabilityPhotoCloudTest (Robolectric, @GraphicsMode(NATIVE), MockWebServer, Stability key saved and allowed)
  @Test fun aTurnedPhotoIsErasedWhereBrushed() = runBlocking {   // a 400 × 300 PNG stored turned, rotationDegrees = 90: upright 300 × 400
      server.enqueue(pngAnswer(Color.GREEN))           // answers a green PNG the size of the tile it was sent
      val out = (cloud.erase(turned, listOf(BrushStroke(listOf(BrushPoint(0.5f, 0.25f)), 0.05f, false)), work) as CloudOutcome.Ok).value as CloudOutput.FileResult
      val result = decode(out.file); assertEquals(300 to 400, result.width to result.height)
      assertEquals(Color.GREEN, result.getPixel(150, 100)); assertEquals(upright(turned).getPixel(10, 390), result.getPixel(10, 390))
  }
  @Test fun theTileIsAJpegAndTheMaskAnEightBitPngOfTheSameSize() = runBlocking { /* read the recorded parts: image/jpeg and image/png; decoded sizes equal; the mask has one channel of 0 and 255 */ }
  @Test fun anAnswerOfAnotherSizeIsScaledToTheTile() = runBlocking { /* the server answers half the tile's size: the result keeps the photo's size and is green at the brush */ }
  @Test fun theOriginalFileIsUntouched() = runBlocking { /* the original's bytes before == after */ }
  @Test fun anUnreadablePhotoSendsNothing() = runBlocking {
      assertEquals(CloudOutcome.Failed(CloudError.Unreadable), cloud.erase(missing, strokes, work)); assertEquals(0, server.requestCount)
  }
  // ResultPicturesTest (Robolectric)
  @Test fun aResultMovesIntoTheProjectAsAPicture() = runTest {
      val file = File(results, "job1.png").also { TestPng.write(it, 64, 48) }
      val asset = pictures.adopt("p1", file, "erase")!!
      assertEquals("ff-project:erase-id1.png", asset.uri); assertEquals(MediaKind.IMAGE, asset.kind); assertEquals(64 to 48, asset.width to asset.height)
      assertFalse(file.exists()); assertTrue(File(locator.projectMediaDir("p1"), "erase-id1.png").exists())
  }
  @Test fun aFileThatIsNoPngIsNotAdopted() = runTest { assertNull(pictures.adopt("p1", File(results, "x.png").apply { writeText("no") }, "erase")) }
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*cloud.photo*'`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement the pure pieces, then `StabilityPhotoCloud.erase`, `ResultPictures` and the fake.**
  - `upscale` and `enhance` give `Failed(UnexpectedAnswer)` until Task 14.
  - Bind `PhotoCloud` to `StabilityPhotoCloud`.
- [ ] **Step 4: Run them and see them pass, with all of `:core:ai`.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest`
  - Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(ai): erase with a brush — mask, tile, blend and the Stability photo service"`

### Task 13: The Erase tool in the photo editor

**Files:**
- Modify:
  - `core/model/src/main/kotlin/com/frameflow/studio/core/model/PhotoEdits.kt` (`swapBasePhoto`);
  - in `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/`:
    - `EditorTool.kt` (`ERASE`);
    - `EditorViewModel.kt`;
    - `photo/PhotoEditor.kt` (the tool and the stage);
    - `navigation/EditorNavigation.kt` (`EditorStartTool.ERASE`);
  - `feature/gallery/.../GalleryMode.kt` (`QUICK_ERASE(setOf(MediaKind.IMAGE), 1)`);
  - `app/.../navigation/FrameflowNavHost.kt` (`OBJECT_REMOVAL → QUICK_ERASE → ERASE`);
  - `core/data/.../ai/AiCatalogRepository.kt` (`BUILT_CLOUD += OBJECT_REMOVAL`);
  - strings.
- Create: `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/photo/ErasePanel.kt`; `photo/BrushCanvas.kt`
- Test:
  - add to `core/model/src/test/kotlin/com/frameflow/studio/core/model/PhotoEditsTest.kt`;
  - create `feature/editor/src/test/kotlin/com/frameflow/studio/feature/editor/EditorEraseTest.kt` and `feature/editor/src/test/.../photo/ErasePanelTest.kt`;
  - add to `app/src/test/kotlin/com/frameflow/studio/navigation/AiFeatureOpeningTest.kt`.

**Interfaces:**
- Consumes:
  - `PhotoCloud.erase`, `BrushStroke`, `BrushMask.boundsOf`, `EraseTile.plan`, `EraseMemory.fits`, `ResultPictures.adopt` (Task 12);
  - `startCloud`, the editor's job watching, `EditorWork.Cloud`, `CloudFailed` (Task 11);
  - `AddKeyLine` (Task 9).
- Produces:
  - In core:model:
    ```kotlin
    fun ProjectDocument.swapBasePhoto(asset: MediaAsset, nowMillis: Long): ProjectDocument
    ```
    - It is refused (returns `this`) for anything but a photo project and an image, and for an asset whose id another asset already uses.
    - The asset takes the old base's place as the project's first image. An asset of the project with the same uri is used instead of a copy.
    - The photo edit is kept: crops and places are fractions, so they hold for any size.
    - The old base leaves the project unless a layer or the cut-out background uses it. Then it stays, right after the new one.
  - In the editor:
    ```kotlin
    data class EraseUi(val photoWidth: Int, val photoHeight: Int, val strokes: List<BrushStroke> = emptyList(), val eraser: Boolean = false,
                       val radius: Float = 0.04f, val key: KeyState)      // upright size; radius 0.01..0.10 of the long side
    // EditorUiState.erase: EraseUi?   (open while the Erase tool is)
    fun addBrushStroke(points: List<BrushPoint>); fun setEraser(on: Boolean); fun setBrushSize(radius: Float); fun clearBrush(); fun removeBrushed()
    // EditorMessage: PhotoErased, PhotoChangedMeanwhile, EraseAreaTooWide
    ```
  - `removeBrushed`, in this order:
    1. It plans the tile from `BrushMask.boundsOf` on the upright size; with no plan it shows `EraseAreaTooWide`.
    2. It checks `EraseMemory.fits` against `Runtime.maxMemory() − (totalMemory() − freeMemory())`, and shows `CloudFailed(NotEnoughMemory, STABILITY)` when it does not fit.
    3. Then it starts the job: `startCloud("photo:<projectId>", ERASE, STABILITY, baseAssetId = base.id) { photoCloud.erase(base, strokes, this) }`.
  - A photo job's `Done` (ERASE here; UPSCALE and ENHANCE in Task 14):
    - When the base is no longer `baseAssetId`, it shows `PhotoChangedMeanwhile` and dismisses the job, deleting its file.
    - Otherwise:
      1. It adopts the file (prefix `erase`, `upscale` or `enhance`).
      2. It swaps the result in with `swapBasePhoto` as one undo step.
      3. It dismisses the job with `keepFile = true`, closes the tool, and shows the kind's message.
  - The tool:
    - The photo row gains "Erase" (`FfIcons.ObjectRemove`, tag `tool_erase`) after Retouch.
    - While it is open, the stage shows the whole upright photo: its turn applied, and no crop or other edit. It is decoded with `UprightPictures`, at most 2048 px on its long side, so brush fractions are fractions of the upright original.
    - Strokes are drawn in the theme's accent at 45 % alpha; eraser strokes clear.
    - A drag paints one stroke, added when the finger lifts.
  - The panel:
    - the chips "Brush" and "Eraser", "Size", and Clear;
    - "Remove", shown once something is brushed and the key is saved;
    - the line "Uses Stability AI"; without a saved key, `AddKeyLine` in place of Remove.
  - The texts:
    - PhotoErased: "Erased. Undo brings it back.";
    - PhotoChangedMeanwhile: "The photo changed while the result was being made, so it wasn\'t used.";
    - EraseAreaTooWide: "That\'s too wide to erase in one go. Brush a smaller area."

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // PhotoEditsTest
  @Test fun swapBasePhotoPutsTheNewPictureFirstAndKeepsTheEdit() {
      val doc = photoProject(base = image("a"), photo = PhotoEdit(transform = ClipTransform(crop = CropRect(0.1f, 0.1f, 0.9f, 0.9f)), grade = warm))
      val swapped = doc.swapBasePhoto(image("erase-1", uri = "ff-project:erase-1.png"), 5)
      assertEquals("erase-1", swapped.basePhoto!!.id); assertEquals(doc.photo, swapped.photo); assertTrue(swapped.assets.none { it.id == "a" })
      assertEquals(5, swapped.updatedAtMillis)
  }
  @Test fun theOldPhotoStaysWhenALayerUsesIt() {
      val doc = photoProject(base = image("a"), photo = PhotoEdit(layers = listOf(layer("l1", assetId = "a"))))
      assertEquals(listOf("erase-1", "a"), doc.swapBasePhoto(image("erase-1"), 5).assets.map { it.id })
  }
  @Test fun aVideoProjectOrAVideoIsRefused() {
      assertSame(videoProject, videoProject.swapBasePhoto(image("x"), 5)); assertSame(photo, photo.swapBasePhoto(video("v"), 5))
  }
  // EditorEraseTest (Robolectric; FakePhotoCloud; real CloudJobs and ResultPictures over temp folders; Stability key saved and allowed)
  @Test fun removeSwapsInTheErasedPhotoAsOneStep() = runTest {
      vm.openTool(EditorTool.ERASE); vm.addBrushStroke(listOf(BrushPoint(0.5f, 0.5f))); vm.removeBrushed(); advanceUntilIdle()
      assertTrue(document().basePhoto!!.uri.startsWith("ff-project:erase-")); assertEquals(EditorMessage.PhotoErased, vm.messages.first())
      vm.undo(); assertEquals(ORIGINAL_URI, document().basePhoto!!.uri)
  }
  @Test fun theBrushIsMeasuredOnTheWholeUprightPhoto() = runTest {   // a 4000 × 3000 photo turned 90°, cropped
      vm.openTool(EditorTool.ERASE); assertEquals(3000 to 4000, vm.uiState.value.erase!!.let { it.photoWidth to it.photoHeight })
  }
  @Test fun aResultForAnEarlierPhotoIsNotApplied() = runTest {
      jobs.start("photo:$PROJECT", ERASE, STABILITY, projectId = PROJECT, baseAssetId = "an-earlier-photo") { CloudOutcome.Ok(CloudOutput.FileResult(newFile("png").apply { writePng() }, "image/png")) }
      runCurrent(); val before = document(); newEditor(); advanceUntilIdle()
      assertEquals(before, document()); assertEquals(EditorMessage.PhotoChangedMeanwhile, vm.messages.first()); assertTrue(jobs.jobs.value.isEmpty())
  }
  @Test fun aBrushTooWideIsRefusedBeforeSending() = runTest {   // a 10 000 × 1000 panorama brushed end to end
      vm.openTool(EditorTool.ERASE); vm.addBrushStroke(listOf(BrushPoint(0f, 0.5f), BrushPoint(1f, 0.5f))); vm.removeBrushed(); advanceUntilIdle()
      assertEquals(EditorMessage.EraseAreaTooWide, vm.messages.first()); assertTrue(photoCloud.calls.isEmpty())
  }
  @Test fun theEraserAndClearChangeTheStrokes() = runTest {
      vm.openTool(EditorTool.ERASE); vm.addBrushStroke(listOf(BrushPoint(0.2f, 0.2f))); vm.setEraser(true); vm.addBrushStroke(listOf(BrushPoint(0.2f, 0.2f)))
      assertEquals(listOf(false, true), vm.uiState.value.erase!!.strokes.map { it.erase }); vm.clearBrush(); assertTrue(vm.uiState.value.erase!!.strokes.isEmpty())
  }
  @Test fun theQuickToolOpensErase() = runTest { /* a route with EditorStartTool.ERASE → panel ERASE open */ }
  // ErasePanelTest
  @Test fun withoutAKeyRemoveIsNotOfferedAndTheLineSaysWhere() {
      onNodeWithText("Remove").assertDoesNotExist(); onNodeWithText("Add your Stability AI key in Settings › AI providers.").assertExists()
  }
  // AiFeatureOpeningTest
  @Test fun objectRemovalOpensOnePhotoThenErase() {
      assertEquals(GalleryMode.QUICK_ERASE, galleryModeFor(AiFeatureId.OBJECT_REMOVAL)); assertEquals(EditorStartTool.ERASE, startToolFor(GalleryMode.QUICK_ERASE))
  }
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:model:test --tests '*PhotoEditsTest' :feature:editor:testDebugUnitTest --tests '*EditorEraseTest' --tests '*ErasePanelTest' :app:testPreviewUnitTest --tests '*AiFeatureOpeningTest'`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement.**
  - The model swap; the tool, the stage brush and the panel; the shared photo-job result handling; the gallery mode, the start tool and the catalogue entry.
- [ ] **Step 4: Run them, and all of the model's, the editor's, the gallery's and the app's tests.**
  - Run: `./gradlew --offline -q :core:model:test :feature:editor:testDebugUnitTest :feature:gallery:testDebugUnitTest :app:testPreviewUnitTest`
  - Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(editor): erase what is brushed, swapped in as one undo step"`

### Task 14: Upscale and Enhance

**Files:**
- Create:
  - `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/photo/UpscaleRules.kt`;
  - in `feature/editor/src/main/kotlin/com/frameflow/studio/feature/editor/photo/`: `UpscalePanel.kt`, `EnhancePanel.kt`.
- Modify:
  - `StabilityPhotoCloud.kt` (`upscale`, `enhance`);
  - in the editor: `EditorTool.kt` (`UPSCALE`, `ENHANCE`), `EditorViewModel.kt`, `photo/PhotoEditor.kt`, `navigation/EditorNavigation.kt` (`EditorStartTool.UPSCALE`, `ENHANCE`);
  - `GalleryMode.kt` (`QUICK_UPSCALE`, `QUICK_ENHANCE`: one image each);
  - `FrameflowNavHost.kt` (`UPSCALING → QUICK_UPSCALE`, `IMAGE_ENHANCEMENT → QUICK_ENHANCE`);
  - `AiCatalogRepository.kt` (`BUILT_CLOUD += UPSCALING, IMAGE_ENHANCEMENT`);
  - strings.
- Test: `core/ai/src/test/.../cloud/photo/UpscaleRulesTest.kt`; add to `StabilityPhotoCloudTest`; `feature/editor/src/test/.../EditorUpscaleTest.kt`; add to `AiFeatureOpeningTest`

**Interfaces:**
- Consumes: `StabilityClient.upscaleFast`/`upscaleConservative` (Task 6); `PhotoCloud` (Task 12); the photo-job result handling (Task 13).
- Produces:
  ```kotlin
  object UpscaleRules {
      const val MAX_PIXELS = 1_048_576; val FAST_SIDES = 32..1536; const val ENHANCE_MIN_SIDE = 64; const val ENHANCE_MAX_ASPECT = 2.5f
      const val DEFAULT_DESCRIPTION = "A high-quality photo"
      fun canUpscale(width: Int, height: Int): Boolean; fun canEnhance(width: Int, height: Int): Boolean
  }
  data class UpscaleUi(val width: Int, val height: Int, val factor: Int = 2, val allowed: Boolean, val key: KeyState)   // upright size
  data class EnhanceUi(val width: Int, val height: Int, val description: String = "", val allowed: Boolean, val key: KeyState)
  // EditorUiState.upscale: UpscaleUi?; EditorUiState.enhance: EnhanceUi?
  fun setUpscaleFactor(factor: Int); fun upscalePhoto(); fun setEnhanceDescription(text: String); fun enhancePhoto()
  // EditorMessage: PhotoUpscaled(val width: Int, val height: Int), PhotoEnhanced
  ```
  - `upscale(photo, factor, work)`:
    1. It sends the upright photo as a PNG to `upscaleFast`, into `work.newFile("png")`.
    2. For a factor of 4 that answer is the result.
    3. For 2, the answer is decoded with `inSampleSize = 2` and written to a second file, and the first is deleted.
  - `enhance(photo, description, work)` sends the trimmed description, or `DEFAULT_DESCRIPTION` when it is blank, to `upscaleConservative`.
  - Both give `Failed(Unreadable)` for a photo that cannot be decoded. Neither is started for a photo the rules refuse.
  - The panels:
    - Upscale: the chips 2× and 4×, the line "%1$d × %2$d → %3$d × %4$d", and the button Upscale.
    - Enhance: an optional field "Describe the photo (optional)", at most 1000 characters, and the button Enhance.
    - A photo the rules refuse shows, in place of the button:
      - Upscale: "This photo is already large (%1$d × %2$d). Upscale works on photos up to 1 megapixel, at most 1536 px on a side."
      - Enhance: "Enhance works on photos up to 1 megapixel, at least 64 px on each side and no longer than 2.5 to 1."
    - Without a saved key, each shows `AddKeyLine`.
  - The texts: PhotoUpscaled "Upscaled to %1$d × %2$d.", PhotoEnhanced "Enhanced. Undo brings the original back."
  - The tools "Upscale" (`FfIcons.Upscale`, tag `tool_upscale`) and "Enhance" (`FfIcons.Enhance`, tag `tool_enhance`) come after Erase.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // UpscaleRulesTest
  @Test fun upscaleTakesUpTo1MegapixelWithSidesFrom32To1536() {
      assertTrue(UpscaleRules.canUpscale(1024, 1024)); assertFalse(UpscaleRules.canUpscale(1025, 1024))
      assertTrue(UpscaleRules.canUpscale(1536, 600)); assertFalse(UpscaleRules.canUpscale(1600, 500)); assertFalse(UpscaleRules.canUpscale(31, 100))
  }
  @Test fun enhanceTakesUpTo1MegapixelAtLeast64AndAtMostTwoAndAHalfToOne() {
      assertTrue(UpscaleRules.canEnhance(64, 64)); assertFalse(UpscaleRules.canEnhance(63, 100))
      assertFalse(UpscaleRules.canEnhance(1000, 300)); assertFalse(UpscaleRules.canEnhance(1100, 1000))
  }
  // StabilityPhotoCloudTest
  @Test fun twoTimesIsTheFourTimesAnswerHalved() = runBlocking {   // a 100 × 80 photo; the server answers 400 × 320
      server.enqueue(pngAnswerOfSize(400, 320)); val out = (cloud.upscale(small, 2, work) as CloudOutcome.Ok).value as CloudOutput.FileResult
      assertEquals(200 to 160, decode(out.file).let { it.width to it.height }); assertEquals(1, work.files.count { it.exists() })
  }
  @Test fun fourTimesIsTheAnswer() = runBlocking { server.enqueue(pngAnswerOfSize(400, 320)); /* … */ assertEquals(400 to 320, size) }
  @Test fun aBlankDescriptionSendsTheDefault() = runBlocking {
      server.enqueue(pngAnswerOfSize(400, 320)); cloud.enhance(small, "  ", work)
      assertEquals("A high-quality photo", formField(server.takeRequest().body!!.utf8(), "prompt"))
  }
  // EditorUpscaleTest
  @Test fun upscaleSwapsInTheBiggerPhoto() = runTest {   // an 800 × 600 photo; the fake makes 1600 × 1200
      vm.openTool(EditorTool.UPSCALE); vm.upscalePhoto(); advanceUntilIdle()
      assertTrue(document().basePhoto!!.uri.startsWith("ff-project:upscale-")); assertEquals(EditorMessage.PhotoUpscaled(1600, 1200), vm.messages.first())
  }
  @Test fun aLargePhotoIsNotOfferedUpscale() = runTest { /* 4000 × 3000 → upscale.allowed false; upscalePhoto() sends nothing */ }
  @Test fun enhanceSendsTheDescription() = runTest { vm.openTool(EditorTool.ENHANCE); vm.setEnhanceDescription("a cat"); vm.enhancePhoto(); advanceUntilIdle(); assertEquals("a cat", photoCloud.calls.single().description) }
  @Test fun theDescriptionIsCutAt1000() = runTest { vm.openTool(EditorTool.ENHANCE); vm.setEnhanceDescription("a".repeat(1200)); assertEquals(1000, vm.uiState.value.enhance!!.description.length) }
  // AiFeatureOpeningTest
  @Test fun upscalingAndEnhancementOpenOnePhotoThenTheirTool() { /* UPSCALING → QUICK_UPSCALE → UPSCALE; IMAGE_ENHANCEMENT → QUICK_ENHANCE → ENHANCE */ }
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*UpscaleRulesTest' --tests '*StabilityPhotoCloudTest' :feature:editor:testDebugUnitTest --tests '*EditorUpscaleTest' :app:testPreviewUnitTest --tests '*AiFeatureOpeningTest'`
  - Expected: FAIL (compilation for the new names; the `StabilityPhotoCloud` tests on their assertions).
- [ ] **Step 3: Implement the rules, the two calls, the tools and panels, the gallery modes and the catalogue entries.**
- [ ] **Step 4: Run them, with all of `:core:ai`, the editor and the app.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(editor): upscale 2x or 4x and enhance, for photos up to 1 megapixel"`

### Task 15: Image generation

**Files:**
- Create:
  - `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/generate/ImageMaker.kt` (with `StabilityImageMaker`);
  - `core/testing/.../FakeImageMaker.kt`;
  - in `feature/aistudio/src/main/kotlin/com/frameflow/studio/feature/aistudio/generate/`: `GenerateMessage.kt`, `GenerateParts.kt` (the shared running and result rows), `ImageViewModel.kt`, `ImageScreen.kt`;
  - `feature/aistudio/.../navigation/GenerateNavigation.kt`.
- Modify: `FrameflowNavHost.kt` (`IMAGE_GENERATION` opens `ImageRoute`); `AiCatalogRepository.kt` (`BUILT_CLOUD += IMAGE_GENERATION`); strings.
- Test: `core/ai/src/test/.../cloud/generate/StabilityImageMakerTest.kt`; `feature/aistudio/src/test/.../generate/ImageViewModelTest.kt`, `ImageScreenTest.kt`; add to `AiFeatureOpeningTest`

**Interfaces:**
- Consumes:
  - `StabilityClient.generate` (Task 6); `CloudJobs` (Task 8); `KeyVault`, `CloudAccounts` (Tasks 2–3);
  - `ConsentDialog`, `AddKeyLine`, `cloudErrorText` (Task 9);
  - `GallerySaver.save(file, displayName, mimeType, SavedKind)` and `ImportMediaUseCase.createProject(type, items, onProgress)` (earlier phases).
- Produces:
  ```kotlin
  interface ImageMaker { suspend fun make(prompt: String, aspect: ImageAspect, negative: String?, style: ImageStyle?, work: CloudWork): CloudOutcome<CloudOutput> }
  sealed interface GenerateMessage { data object Saved; data object SaveFailed; data class Stopped(val provider: AiProviderId)
      data class Failed(val error: CloudError, val provider: AiProviderId); data class OpenProject(val projectId: String) }
  data class ImageUiState(val prompt: String = "", val aspect: ImageAspect = ImageAspect.SQUARE, val negative: String = "", val style: ImageStyle? = null,
      val key: KeyState = KeyState.NOT_SET, val consent: Boolean = false, val job: CloudJob? = null, val saving: Boolean = false) { val canMake: Boolean }
  @HiltViewModel class ImageViewModel @Inject constructor(jobs: CloudJobs, maker: ImageMaker, keys: KeyVault, accounts: CloudAccounts, saver: GallerySaver,
      importer: ImportMediaUseCase, clock: Clock) : ViewModel() {
      fun setPrompt(text: String); fun setAspect(aspect: ImageAspect); fun setNegative(text: String); fun setStyle(style: ImageStyle?)
      fun make(); fun allow(); fun refuse(); fun cancel(); fun save(); fun openAsProject(); fun discard()
  }
  @Serializable data object ImageRoute; @Serializable data object MusicRoute; @Serializable data class VideoRoute(val fromPhoto: Boolean)
  fun NavGraphBuilder.imageScreen(onBack: () -> Unit, onOpenProject: (String) -> Unit, onOpenAiProviders: () -> Unit)
  ```
  - `canMake` needs all of these: a prompt that is not blank, a saved key, and no running job.
  - The prompt and the negative prompt are cut at `CloudRules.PROMPT_MAX_LENGTH`.
  - The job key is `"image"`, and its title is the prompt's first 40 characters.
  - The screen shows the `"image"` job, whatever started it: one that is running, or a result that was not saved yet.
  - `save()` saves to `Pictures/FRAMEFLOW` as `FRAMEFLOW-image-<yyyyMMdd-HHmmss>.png`, then dismisses the job, deleting the file in `ai-results`.
  - `openAsProject()` saves the same way first, then makes a photo project from the saved picture, `createProject(ProjectType.PHOTO, listOf(ImportItem(savedUri)))`, and sends `OpenProject`.
  - `discard()` dismisses the job, deleting its file.
  - `cancel()` cancels the job and sends `Stopped`.
  - The screen:
    - Inputs:
      - the prompt, with a counter "%1$d / 1000";
      - the aspect chips 1:1, 16:9, 9:16, 4:5, 3:2 and 2:3;
      - "Style", a `ChoiceDialog`: None, Photographic, Cinematic, Digital art, Anime, Comic book, Fantasy art, Analog film, Neon punk, 3D model, Pixel art, Line art;
      - "Leave out (optional)".
    - The button "Make image".
    - While running: a spinner, the elapsed `m:ss`, Cancel and the Cancel note.
    - Done: the picture, then "Save to Pictures", "Open as project" and Discard.
    - Without a saved key: `AddKeyLine`.
  - `GenerateParts.kt` holds `RunningRow(job, onCancel)` and the Cancel note, which the music and video screens use too.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // StabilityImageMakerTest (MockWebServer)
  @Test fun aPictureIsWrittenToTheJobsFile() = runBlocking {
      server.enqueue(png("ART")); val out = (maker.make("a lighthouse", ImageAspect.WIDE, null, null, work) as CloudOutcome.Ok).value as CloudOutput.FileResult
      assertEquals("image/png", out.mimeType); assertEquals("ART", out.file.readText())
  }
  // ImageViewModelTest (Robolectric; real CloudJobs on backgroundScope; FakeImageMaker; Stability key saved)
  @Test fun makingAsksBeforeSending() = runTest {
      vm.setPrompt("a lighthouse"); vm.make(); advanceUntilIdle(); assertTrue(vm.uiState.value.consent); assertTrue(maker.calls.isEmpty())
      vm.allow(); advanceUntilIdle(); assertEquals(listOf("a lighthouse"), maker.calls.map { it.prompt })
  }
  @Test fun theResultIsSavedToPictures() = runTest {
      accounts.allow(STABILITY); vm.setPrompt("a lighthouse"); vm.make(); advanceUntilIdle()
      assertTrue(vm.uiState.value.job!!.state is CloudJobState.Done); vm.save(); advanceUntilIdle()
      assertEquals(GenerateMessage.Saved, vm.messages.first()); assertNull(vm.uiState.value.job); assertEquals(1, picturesIn("Pictures/FRAMEFLOW/"))
  }
  @Test fun openAsProjectSavesThenMakesAPhotoProject() = runTest {
      accounts.allow(STABILITY); vm.setPrompt("a lighthouse"); vm.make(); advanceUntilIdle(); vm.openAsProject(); advanceUntilIdle()
      val open = vm.messages.first() as GenerateMessage.OpenProject; assertEquals(ProjectType.PHOTO, projects.document(open.projectId)!!.type)
  }
  @Test fun discardRemovesTheFile() = runTest { /* Done → discard → the result file is gone and job null */ }
  @Test fun aFilteredPromptSaysSo() = runTest {
      accounts.allow(STABILITY); maker.outcome = CloudOutcome.Failed(CloudError.ContentFiltered); vm.setPrompt("x"); vm.make(); advanceUntilIdle()
      assertEquals(GenerateMessage.Failed(CloudError.ContentFiltered, STABILITY), vm.messages.first())
  }
  @Test fun returningShowsTheLatestResult() = runTest {
      jobs.start("image", IMAGE, STABILITY) { CloudOutcome.Ok(CloudOutput.FileResult(newFile("png").apply { writeText("x") }, "image/png")) }; runCurrent()
      assertTrue(newViewModel().uiState.first { it.job != null }.job!!.state is CloudJobState.Done)
  }
  @Test fun aLongPromptIsCutAt1000() { vm.setPrompt("a".repeat(1200)); assertEquals(1000, vm.uiState.value.prompt.length) }
  @Test fun withoutAKeyNothingCanBeMade() = runTest { vault.remove(STABILITY); vm.setPrompt("x"); advanceUntilIdle(); assertFalse(vm.uiState.value.canMake) }
  // ImageScreenTest
  @Test fun aResultOffersSaveOpenAndDiscard() { /* Done state → the three buttons; Running → "Cancel" and the note */ }
  // AiFeatureOpeningTest
  @Test fun imageGenerationOpensItsScreen() { /* AI Studio (key saved) → Image generation → the image screen */ }
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*StabilityImageMakerTest' :feature:aistudio:testDebugUnitTest :app:testPreviewUnitTest --tests '*AiFeatureOpeningTest'`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement the maker, the view model, the screen, the routes and the app wiring.**
  - The app wiring: AI Studio opens `ImageRoute`, and `onOpenProject` goes to `navigateToEditor`.
- [ ] **Step 4: Run them and see them pass.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(aistudio): image generation with Stable Image Core"`

### Task 16: Music generation

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/generate/MusicMaker.kt` (with `StabilityMusicMaker`); `core/testing/.../FakeMusicMaker.kt`; `feature/aistudio/.../generate/MusicViewModel.kt`, `MusicScreen.kt`
- Modify: `GenerateNavigation.kt` (`musicScreen`); `FrameflowNavHost.kt` (`MUSIC_GENERATION` opens `MusicRoute`); `AiCatalogRepository.kt` (`BUILT_CLOUD += MUSIC_GENERATION`); strings
- Test: `core/ai/src/test/.../cloud/generate/StabilityMusicMakerTest.kt`; `feature/aistudio/src/test/.../generate/MusicViewModelTest.kt`; add to `AiFeatureOpeningTest`

**Interfaces:**
- Consumes: `StabilityClient.music` (Task 6); `AudioPreviewFactory` (core:media); `GenerateMessage`, `RunningRow` (Task 15); the rest as Task 15.
- Produces:
  ```kotlin
  interface MusicMaker { suspend fun make(prompt: String, seconds: Int, work: CloudWork): CloudOutcome<CloudOutput> }   // audio/mpeg
  data class MusicUiState(val prompt: String = "", val seconds: Int = 30, val key: KeyState = KeyState.NOT_SET, val consent: Boolean = false,
      val job: CloudJob? = null, val playing: Boolean = false, val saved: Boolean = false) { val canMake: Boolean }
  @HiltViewModel class MusicViewModel @Inject constructor(jobs: CloudJobs, maker: MusicMaker, keys: KeyVault, accounts: CloudAccounts, saver: GallerySaver,
      previews: AudioPreviewFactory, clock: Clock) : ViewModel() {
      fun setPrompt(text: String); fun setSeconds(seconds: Int); fun make(); fun allow(); fun refuse(); fun cancel()
      fun play(); fun stop(); fun save(); fun discard()
  }
  ```
  - `setSeconds` clamps to `CloudRules.MUSIC_SECONDS`. The slider steps one second and is labelled `m:ss`.
  - The job key is `"music"`.
  - `save()` saves to `Music/FRAMEFLOW` as `FRAMEFLOW-music-<yyyyMMdd-HHmmss>.mp3` (`SavedKind.AUDIO`, `audio/mpeg`). It stops the preview, dismisses the job and sets `saved`.
  - The screen then says "Saved to Music/FRAMEFLOW. It\'s in the music picker under Your music."
  - The preview plays the result file and is released in `onCleared`.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // StabilityMusicMakerTest
  @Test fun theSoundIsWrittenAsMp3() = runBlocking {
      server.enqueue(audio("MP3")); val out = (maker.make("calm piano", 30, work) as CloudOutcome.Ok).value as CloudOutput.FileResult
      assertEquals("audio/mpeg", out.mimeType); assertEquals("mp3", out.file.extension)
  }
  // MusicViewModelTest
  @Test fun theLengthStaysBetween5And180Seconds() { vm.setSeconds(2); assertEquals(5, vm.uiState.value.seconds); vm.setSeconds(400); assertEquals(180, vm.uiState.value.seconds) }
  @Test fun theLengthChosenIsSent() = runTest { allowed(); vm.setPrompt("calm piano"); vm.setSeconds(45); vm.make(); advanceUntilIdle(); assertEquals(45, maker.calls.single().seconds) }
  @Test fun theResultIsPreviewedThenSavedToMusic() = runTest {
      allowed(); vm.setPrompt("calm piano"); vm.make(); advanceUntilIdle(); vm.play(); assertEquals(resultUri(), preview.played.single())
      vm.save(); advanceUntilIdle(); assertTrue(vm.uiState.value.saved); assertEquals(1, audioIn("Music/FRAMEFLOW/")); assertTrue(preview.stopped)
  }
  @Test fun makingAsksBeforeSending() = runTest { /* as for images */ }
  @Test fun cancelSaysStabilityMayStillCount() = runTest { /* gate; cancel → Stopped(STABILITY) */ }
  // AiFeatureOpeningTest
  @Test fun musicGenerationOpensItsScreen() { }
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*StabilityMusicMakerTest' :feature:aistudio:testDebugUnitTest :app:testPreviewUnitTest --tests '*AiFeatureOpeningTest'`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement the maker, the view model, the screen and the wiring.**
- [ ] **Step 4: Run them and see them pass.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(aistudio): music generation with Stable Audio, saved to Music"`

### Task 17: Video generation and Photo to video

**Files:**
- Create: `core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud/generate/VideoMaker.kt` (with `GeminiVideoMaker`); `core/testing/.../FakeVideoMaker.kt`; `feature/aistudio/.../generate/VideoViewModel.kt`, `VideoScreen.kt`
- Modify:
  - `GenerateNavigation.kt` (`videoScreen`);
  - `FrameflowNavHost.kt` (`PHOTO_TO_VIDEO` opens `VideoRoute(true)`, `VIDEO_GENERATION` opens `VideoRoute(false)`);
  - `app/.../StartupTasks.kt` (the `VIDEO` resumer);
  - `AiCatalogRepository.kt` (`BUILT_CLOUD += PHOTO_TO_VIDEO, VIDEO_GENERATION`);
  - strings.
- Test: `core/ai/src/test/.../cloud/generate/GeminiVideoMakerTest.kt`; `feature/aistudio/src/test/.../generate/VideoViewModelTest.kt`; add to `StartupTasksTest` and `AiFeatureOpeningTest`

**Interfaces:**
- Consumes:
  - `GeminiVideoClient`, `VeoModels`, `VeoModelStore`, `VeoCheck` (Task 7); `CloudJobs.restore`, `CloudResumer`, `CloudWork.remember` (Task 8);
  - `UprightPictures`; the rest as Task 15.
- Produces:
  ```kotlin
  interface VideoMaker {
      suspend fun models(): CloudOutcome<List<VeoModel>>                       // the stored list while under a day old
      suspend fun make(model: String, prompt: String, photoUri: String?, aspect: VideoAspect, seconds: Int, work: CloudWork): CloudOutcome<CloudOutput>
      suspend fun resume(work: CloudWork, record: CloudJobRecord): CloudOutcome<CloudOutput>
  }
  class GeminiVideoMaker internal constructor(client: GeminiVideoClient, store: VeoModelStore, pictures: UprightPictures, clock: Clock, pollMillis: Long, maxWaitMillis: Long) : VideoMaker {
      @Inject constructor(client: GeminiVideoClient, store: VeoModelStore, pictures: UprightPictures, clock: Clock) : this(client, store, pictures, clock, 10_000, 900_000)
  }
  data class VideoUiState(val fromPhoto: Boolean, val prompt: String = "", val photoUri: String? = null, val aspect: VideoAspect = VideoAspect.WIDE,
      val seconds: Int = 8, val models: List<VeoModel> = emptyList(), val model: VeoModel? = null, val key: KeyState = KeyState.NOT_SET,
      val consent: Boolean = false, val job: CloudJob? = null) { val canMake: Boolean }
  @HiltViewModel class VideoViewModel @Inject constructor(savedState: SavedStateHandle, jobs: CloudJobs, maker: VideoMaker, store: VeoModelStore, keys: KeyVault,
      accounts: CloudAccounts, saver: GallerySaver, importer: ImportMediaUseCase, clock: Clock) : ViewModel() {
      fun setPrompt(text: String); fun choosePhoto(uri: String?); fun setAspect(aspect: VideoAspect); fun setSeconds(seconds: Int)
      fun loadModels(); fun chooseModel(model: VeoModel?); fun make(); fun allow(); fun refuse(); fun cancel(); fun save(); fun openAsProject(); fun discard()
  }
  ```
  - `make`, in this order:
    1. With a photo, it decodes it upright at most 2048 px on its long side and encodes a JPEG at quality 90; failing that, `Failed(Unreadable)`.
    2. It calls `client.start`, then `work.remember(operation, model)`.
    3. It calls `check` every `pollMillis` until `Done`, `Filtered` or `Failed`, or until `maxWaitMillis` since the job's `startedAtMillis`, which gives `TimedOut`.
       - `Filtered` gives `ContentFiltered`.
       - `Failed(message)` gives `ProviderMessage(message)`, or `UnexpectedAnswer` when the message is blank.
    4. It calls `client.download(uri, work.newFile("mp4"))` and gives `FileResult(file, "video/mp4")`.
  - `resume` goes into step 3 with `record.operation`.
  - `models()` uses the store while fresh; otherwise it reads the client and saves the list.
  - `VideoViewModel`:
    - `canMake` needs all of these: a prompt that is not blank, a photo when `fromPhoto`, a saved key, and no running job.
    - The seconds are one of `CloudRules.VIDEO_SECONDS`.
    - The model sent is the chosen one (`store.choice`), or else `VeoModels.newest(models)`.
    - `make` and `loadModels` both read the models list through the consent check.
      - No model at all gives `Failed(ProviderMessage("No Veo model is available to this key."))`.
    - The job key is `"video"`.
    - `save` goes to `Movies/FRAMEFLOW` as `FRAMEFLOW-video-<yyyyMMdd-HHmmss>.mp4`. `openAsProject` makes a `VIDEO` project from the saved file.
  - The screen:
    - Inputs: the prompt; with `fromPhoto`, a photo picked with the Android photo picker (`PickVisualMedia.ImageOnly`) and shown as a thumbnail; the chips 16:9 and 9:16; the chips 4 s, 6 s and 8 s; "Model", a `ChoiceDialog` of the list, its first entry "Newest (<name>)".
    - The button "Make video".
    - While running: a spinner and the elapsed time only, "Making your video… 1:12", Cancel and the note.
    - Done: the first frame (`MediaThumbnail(uri, MediaKind.VIDEO)`), then "Save to Movies", "Open as project" and Discard.
  - `StartupTasks` gets `jobs.restore(mapOf(CloudJobKind.VIDEO to CloudResumer { work, record -> videoMaker.resume(work, record) }))`.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  // GeminiVideoMakerTest (Robolectric @GraphicsMode(NATIVE) for the photo; MockWebServer; pollMillis 10, maxWaitMillis 2_000)
  @Test fun aPhotoIsSentAsAJpegNoLongerThan2048() = runBlocking {   // a 4000 × 3000 PNG
      server.enqueue(json("""{"name":"op1"}""")); server.enqueue(doneWith(videoUri)); server.enqueue(mp4("VIDEO"))
      maker.make("models/veo-x", "waves", photoUri, VideoAspect.WIDE, 8, work)
      val sent = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject["instances"]!!.jsonArray[0].jsonObject["image"]!!.jsonObject
      assertEquals("image/jpeg", sent["mimeType"]!!.jsonPrimitive.content)
      val bytes = Base64.getDecoder().decode(sent["bytesBase64Encoded"]!!.jsonPrimitive.content); assertEquals(2048, longSideOf(bytes))
  }
  @Test fun theOperationIsRememberedThenCheckedUntilDone() = runBlocking {
      server.enqueue(json("""{"name":"op1"}""")); server.enqueue(json("""{"done":false}""")); server.enqueue(doneWith(videoUri)); server.enqueue(mp4("VIDEO"))
      val out = (maker.make("models/veo-x", "waves", null, VideoAspect.TALL, 4, work) as CloudOutcome.Ok).value as CloudOutput.FileResult
      assertEquals("op1" to "models/veo-x", work.remembered); assertEquals("video/mp4", out.mimeType); assertEquals("VIDEO", out.file.readText())
  }
  @Test fun aFilteredVideoSaysSo() = runBlocking { /* start, then a filtered answer → Failed(ContentFiltered) */ }
  @Test fun noAnswerInTimeTimesOut() = runBlocking { /* start, then done:false answers past maxWaitMillis → Failed(TimedOut) */ }
  @Test fun resumeChecksTheSavedOperation() = runBlocking {
      server.enqueue(doneWith(videoUri)); server.enqueue(mp4("VIDEO"))
      maker.resume(work, CloudJobRecord("j1", "video", VIDEO, GEMINI, startedAtMillis = now, operation = "models/veo-x/operations/7", model = "models/veo-x"))
      assertEquals("/v1beta/models/veo-x/operations/7", server.takeRequest().url.encodedPath)
  }
  @Test fun theModelsListIsReadOnceADay() = runBlocking { /* two models() calls within a day → one request */ }
  // VideoViewModelTest
  @Test fun photoToVideoNeedsAPhoto() = runTest { vm(fromPhoto = true).apply { setPrompt("waves"); advanceUntilIdle(); assertFalse(uiState.value.canMake); choosePhoto(PHOTO); assertTrue(uiState.value.canMake) } }
  @Test fun theNewestModelIsUsedUnlessAnotherIsChosen() = runTest { /* models [veo-2, veo-3.1] → make sends veo-3.1; chooseModel(veo-2) → make sends veo-2 */ }
  @Test fun returningShowsTheRunningJob() = runTest {
      jobs.start("video", VIDEO, GEMINI) { awaitCancellation() }; runCurrent()
      assertTrue(newViewModel(fromPhoto = false).uiState.first { it.job != null }.job!!.state is CloudJobState.Running)
  }
  @Test fun openAsProjectMakesAVideoProject() = runTest { /* Done → openAsProject → OpenProject(id) with a VIDEO project */ }
  @Test fun cancelSaysGeminiMayStillCount() = runTest { /* running → cancel → Stopped(GEMINI) */ }
  @Test fun makingAsksBeforeSending() = runTest { /* consent first; models are not read before allow */ }
  // StartupTasksTest
  @Test fun aSavedVideoJobIsCheckedAgainAtStart() = runTest { /* a record with an operation in the job store → run() → the fake maker's resume is called with it */ }
  // AiFeatureOpeningTest
  @Test fun photoToVideoAndVideoGenerationOpenTheVideoScreen() { }
  ```
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew --offline -q :core:ai:testDebugUnitTest --tests '*GeminiVideoMakerTest' :feature:aistudio:testDebugUnitTest :app:testPreviewUnitTest`
  - Expected: FAIL (compilation).
- [ ] **Step 3: Implement the maker, the view model, the screen, the start-up resumer and the wiring.**
- [ ] **Step 4: Run them, with all of `:core:ai`, AI Studio and the app.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(aistudio): video and photo to video with Veo, resumed after a restart"`

### Task 18: Device tests for erase and upscale

**Files:**
- Create:
  - `core/ai/src/androidTest/kotlin/com/frameflow/studio/core/ai/device/EraseDeviceTest.kt`;
  - `core/ai/src/androidTest/AndroidManifest.xml`. It holds `<application android:usesCleartextTraffic="true" />` with a comment saying it is for the test APK only, to reach MockWebServer on 127.0.0.1. The app's own manifest keeps cleartext off (Task 4).
- Test: the same file. `.github/scripts/media-tests.sh` picks the class up by itself.

**Interfaces:**
- Consumes:
  - `StabilityPhotoCloud`, `BrushMask` (Task 12);
  - `CloudHttp`, `CloudHosts(base, downloadSuffixes, requireHttps = false)` (Task 4);
  - `KeyVault` over `KeystoreKeyCipher` (Task 2), and `CloudAccounts` over test DataStores (Task 3).
- Produces: device evidence for Review Focus 4, and FfDiag timing lines.

- [ ] **Step 1: Write the device tests.**
  ```kotlin
  @RunWith(AndroidJUnit4::class)
  class EraseDeviceTest {
      // A 4000 × 3000 PNG of seeded noise in the test's cache; Stability's key saved through the real Keystore; consent given;
      // MockWebServer answers erase with a 512 × 512 green PNG and upscale with a PNG four times the size it was sent.
      @Test fun everyUnbrushedPixelIsUnchanged() = runBlocking {
          val strokes = listOf(BrushStroke(listOf(BrushPoint(0.4f, 0.5f), BrushPoint(0.6f, 0.5f)), 0.03f, false))
          val started = SystemClock.elapsedRealtime()
          val out = (cloud.erase(photo, strokes, work) as CloudOutcome.Ok).value as CloudOutput.FileResult
          Log.w("FfDiag", "erase 4000 × 3000 in ${SystemClock.elapsedRealtime() - started} ms")
          val result = BitmapFactory.decodeFile(out.file.path); val original = BitmapFactory.decodeFile(source.path)
          val mask = BrushMask.render(strokes, 4000, 3000); var changedOutside = 0
          for (y in 0 until 3000) for (x in 0 until 4000) if (mask[y * 4000 + x] == 0.toByte() && result.getPixel(x, y) != original.getPixel(x, y)) changedOutside++
          assertEquals(0, changedOutside); assertEquals(Color.GREEN, result.getPixel(2000, 1500))
      }
      @Test fun twoTimesUpscaleIsHalfTheAnswer() = runBlocking {   // a 500 × 400 photo; the answer 2000 × 1600
          val out = (cloud.upscale(smallPhoto, 2, work) as CloudOutcome.Ok).value as CloudOutput.FileResult
          val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(out.file.path, it) }
          assertEquals(1000 to 800, size.outWidth to size.outHeight)
      }
  }
  ```
  Compare the pixels row by row with `getPixels`, not pixel by pixel through `getPixel`, so the test stays within the job's time.
- [ ] **Step 2: Compile the device tests.**
  - Run: `./gradlew --offline -q :core:ai:compileDebugAndroidTestKotlin`
  - Expected: PASS.
- [ ] **Step 3: Commit.** `git commit -m "test(ai): erase keeps every unbrushed pixel on a real device"`
- [ ] **Step 4: Read the device results in the next CI run.**
  - Expected: `EraseDeviceTest passed` and `KeystoreDeviceTest passed`, with the FfDiag lines "erase 4000 × 3000 in N ms" and "keystore round trip ok".
  - A failure is debugged with superpowers:systematic-debugging before Task 19 ends.

### Task 19: Translations, docs, 0.6.1, verification and release

**Files:**
- Modify:
  - `app/build.gradle.kts` (`versionName = "0.6.1"`);
  - `README.md`: a "Cloud AI" section with the three providers and what each powers; keys entered in Settings › AI providers, encrypted with the Android Keystore and never backed up; consent per provider; monthly limits; results kept in `files/ai-results` for 7 days;
  - `docs/superpowers/specs/2026-12-24-frameflow-phase6-design.md` (a section "§20 As built, Part B", with the rulings that changed what the person sees);
  - any `values-ms` / `values-in` gaps found below.

- [ ] **Step 1: Check parity.**
  - Run: `timeout 100 python3 -I $SP/parity.py /home/user/Aplikasi-Editor | grep -v "^  " | tail -3`
  - Expected: "modules checked, problems: 0".
- [ ] **Step 2: Set the version.** Set `versionName = "0.6.1"`, and update the README and the design's §20.
- [ ] **Step 3: Run the full suite.**
  - Delete the old XML first (`find . -path '*/build/test-results/*' -name '*.xml' -delete`).
  - Then, in the background, run `./gradlew --offline -q :core:model:test :core:common:test :core:autoedit:test testDebugUnitTest :app:assemblePreview --continue > $SP/p6b-suite.log 2>&1`, and parse the XML.
  - Expected: 0 failures and 0 errors, and more tests than Part A's 2453.
- [ ] **Step 4: Run lint.**
  - Run: `./gradlew --offline -q lintDebug --continue`, and parse the reports.
  - Expected, compared with the baseline:
    - app: 8 (GradleDependency 5, UnusedTranslation 1, ObsoleteSdkInt 1, UnusedResources 1);
    - designsystem: 2 (VectorPath);
    - every other module: 0.

  A GradleDependency warning about a newer OkHttp is accepted as a ruling only if the newer version needs a different API.
- [ ] **Step 5: Check the APK.**
  - Run: `aapt2 dump badging app/build/outputs/apk/preview/app-preview.apk | grep -E "^package|INTERNET|ACCESS_NETWORK_STATE"` and `stat -c %s app/build/outputs/apk/preview/app-preview.apk`.
  - Expected: `versionName='0.6.1-preview'`, both permissions, and at most 8,099,300 bytes.
- [ ] **Step 6: Compile the Hilt graph and the device tests.**
  - Run: `./gradlew --offline -q :app:compilePreviewJavaWithJavac :core:media:compileDebugAndroidTestKotlin :core:ai:compileDebugAndroidTestKotlin`
  - Expected: PASS.
- [ ] **Step 7: Commit and push.** Commit (`chore: 0.6.1 — cloud AI with your own keys`), then run `git push -u origin claude/blissful-franklin-lljftr`, retrying up to 4 times with backoff.
- [ ] **Step 8: Watch CI.** Expected:
  - the build job is green;
  - `preview-latest` is "FRAMEFLOW Studio 0.6.1 · build N", with only `FRAMEFLOW-Studio-0.6.1-buildN.apk`, and one release and one run kept;
  - media-tests is green, including `KeystoreDeviceTest` and `EraseDeviceTest`, with any engine skips named in FfDiag lines.

## Final checks

These run after Task 19's ledger line and before the review package:
- The full suite, lint, parity, `aapt2` and the APK size, as in Task 19. The suite runs once more after any fix pass.
- Check navigation by hand through the Robolectric tests:
  - every AI Studio feature that is Available opens its tool or screen: the nine on-device features and the nine cloud ones;
  - a "Requires API" feature opens Settings › AI providers;
  - an "In development" or "Not on this phone" feature cannot be tapped;
  - Back from each new screen returns where it came from: AI providers, image, music and video.
- Check real processing:
  - CI's media-tests run includes `KeystoreDeviceTest` and `EraseDeviceTest`;
  - the providers themselves are checked by their MockWebServer tests, field by field, because CI holds no keys. The decisions record says so, and the first real request is the owner's.
- Check that nothing is sent without a key, consent and room under the limit:
  - `grep -rn "newCall\|\.execute()" core/ai/src/main` finds calls only in `CloudHttp`;
  - `grep -rn "Log\." core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud` finds no line that logs a key, a header or a request body.
- Check that existing features still work: the Phase 1–6A suites pass unchanged, apart from the tests this plan names as changed (`MlKitSpeechListenerTest`, `WordTimingTest`, `AiCatalogRepositoryTest`, `StorageRepositoryTest`, `StartupTasksTest`, the AI Studio and editor tests it adds to).
- Check memory and performance:
  - the FfDiag erase time on the emulator for a 12 MP photo;
  - every `Bitmap` the cloud photo paths make is recycled in `finally` (`grep -n "recycle()" -r core/ai/src/main/kotlin/com/frameflow/studio/core/ai/cloud`: each decode site has one);
  - `EraseMemory.fits` is checked before any full-size decode.
