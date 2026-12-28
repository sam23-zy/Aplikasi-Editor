# FRAMEFLOW Studio — Phase 6 Part B decisions

Decisions taken while building Part B of Phase 6 (cloud AI with the person's own keys, 0.6.1) where
the plan was silent, unclear or wrong, each with what it costs if it proves wrong; then the final
review and the minor issues left for later. The [design](../specs/2026-12-24-frameflow-phase6-design.md)
and the [plan](2026-12-25-frameflow-phase6b.md) remain the authority; this file records how they
were applied, and the design's section 20 ("As built, Part B") summarises what changed for the
person. Later phases should read it before changing the code these decisions touch.

## Delivery

- Part B follows Part A (0.6.0) without a stop, as the owner asked ("Phase 6 selesai berikan apk priview terbaru, then nanti I say lanjut baru lanjut"): the preview APK is handed over once both parts are done, and Phase 7 waits for "lanjut" — if wrong, the owner tries 0.6.0 later than they could have.
- The owner opted out of design questions, so every open point in the design and the plan was settled as a ruling below.
- CI holds no provider keys, so no test talks to Groq, Stability AI or the Gemini API. Each provider's requests and answers are checked against MockWebServer, field by field, from the providers' documentation; the first real request is the owner's own, with their key — if a provider has changed a field since, that first request says so with the provider's own message.
- Published as preview build 78 (`FRAMEFLOW-Studio-0.6.1-build78.apk`, 6,954,626 bytes) on the `preview-latest` release, with one release and one Actions run kept, as the owner asked.

## Rulings, task by task

### Task 1 — Cloud model, error mapping and rules

- none: built as the plan says.

### Task 2 — Key vault with the Android Keystore

- the plan's command names :app:testPreviewUnitTest, which does not exist (app unit tests build only for debug) — every app test command in this plan runs as :app:testDebugUnitTest — costs nothing if wrong: the same tests run.
- core:ai's own tests use a test-source TestKeyCipher (CloudFixtures.kt), and FakeKeyCipher in core:testing serves the modules above — core:testing depends on core:data, which depends on core:ai, and Part A kept core:ai's tests free of core:testing — costs a dozen duplicated lines.
- KeyVault also takes @IoDispatcher io, so Keystore work never runs on the main thread (the plan's constructor had only store and cipher) — tests pass their test dispatcher — costs one constructor parameter.

### Task 3 — Consent, monthly limits and usage

- the limit check and the count are not one atomic step, so two jobs for the same provider running at once at 9 of 10 can both be sent (at most one extra request per job running at the same time; one job per key) — a reservation would need begin/end calls the spec's flow does not have — costs a request or two over a limit in that rare case.

### Task 4 — One HTTP client for the three hosts

- Call.await waits (at most 10 s, NonCancellable) after cancelling the call for its reader to finish, so a cancelled sendToFile/download has deleted its .part file before the caller goes on — without it cancellingStopsTheCallAndLeavesNoFile races the OkHttp thread — costs up to a few hundred ms on cancel.
- streamed files are capped at 512 MiB (UnexpectedAnswer past it) besides the plan's 8 MiB cap on bodies held in memory — the plan set no file cap, and a runaway answer must not fill the phone — costs nothing for real results (Veo clips are tens of MB).
- CloudReply.Ok is a plain class with text() (it holds a ByteArray, which a data class would compare by reference), and Request.Builder.keyed(provider, key) sets each provider's key header in one place — costs nothing.

### Task 5 — Groq transcription, through the same 16 kHz windows

- the Groq tests cut sound into 3-second windows (Part A's speech tests use 1-second ones), so "25 minutes in three windows" is 7.5 s in windows of 3, 3 and 1.5 s — the loop is the same, and decoding 25 real minutes in a unit test would take minutes — costs nothing.
- the language sent to Groq is the tag's own first subtag, not Locale's language — java.util.Locale turns Indonesian "id" into the old "in", which Whisper does not know (test indonesianIsSentAsId) — costs nothing.
- aCancelledRunLeavesNoFolder went into SpeechListenerTest.kt (the plan named MlKitSpeechListenerTest.kt, which does not exist), through transcribe with a held model; GroqTranscriberTest runs on Robolectric because Part A's speech fixtures need it — costs nothing.

### Task 6 — Stability AI client

- music also sends model=stable-audio-2.5 (the design names Stable Audio 2.5; ComfyUI's Stability node sends that value to this endpoint) — costs a 400 with the provider's message if Stability renamed it.
- a picture or music answer counts only when it is a 200 with a file; a JSON 200, any other 2xx, or a 202 at the end is UnexpectedAnswer and nothing is kept; a job id is used in a path only when it is letters, digits, '-' and '_' — costs nothing.
- CloudBed (one MockWebServer, real stores, a saved key and consent for each provider) went into CloudFixtures.kt for Tasks 6–8 — costs nothing.

### Task 7 — Gemini API Veo client

- a model name must be "models/<plain id>" and an operation name plain path segments (no "..", no query) before either goes into a URL; anything else is UnexpectedAnswer without a request — costs nothing.
- a check's error message is the provider's words through CloudErrors.providerText (one line, at most 300 characters) — costs nothing.
- VeoModel is @Serializable (the store keeps the list as JSON in ai_cloud with its read time) — costs nothing.

### Task 8 — App-wide cloud jobs and the AI results folder

- MediaDirectories.aiResults has a default (the folder next to projects, as filesDir/ai-results is in the app) so the 25 places that build MediaDirectories in tests keep compiling; the app passes File(filesDir, "ai-results") — costs nothing.
- CloudJobs reads the store once before its first write, so a job started before restore() never overwrites saved records; a result file is remembered only when it lies in ai-results; a FileResult whose file is missing ends as Failed(UnexpectedAnswer); restore never asks the gate (a resume is no new paid request) — costs nothing.
- core:data's StorageRepositoryTest builds CloudJobs with its own small fakes (core:testing depends on core:data); core:testing gets testCloudJobs(scope, dir, …) for the feature tests — costs nothing.
- :app:testPreviewUnitTest does not exist; the app's tests run as :app:testDebugUnitTest (as in Task 2) — costs nothing.

### Task 9 — Settings › AI providers, with the shared consent, key and error UI

- the key field is BasicSecureTextField (state-based, TextObfuscationMode.Hidden), not a value-based field with PasswordVisualTransformation — the value-based field inside an AlertDialog never let Compose go idle in a 400x860 dp Robolectric window (probed: alone, over a list and FfTextFieldDialog were fine), and the secure field also blocks copy/cut and stays out of saved screen state; the test checks the drawn text is dots and the node is a Password — cost if wrong: none for the person, the field still hides the key.
- cloudErrorText also has a Resources form (cloudErrorText(resources, error, provider)) beside the composable, for snackbars outside composition — cost if wrong: one extra public function.
- AiProvidersMessage gains NotSaved (a storage or keystore write failed) and the view model checks the key rule itself before saving — a good key the phone could not seal must not be called "doesn't look like a key"; every write is guarded against IOException — cost if wrong: one extra snackbar text.
- "Remove key" shows for SAVED and ENTER_AGAIN (an unreadable saved key can still be removed); Test only for SAVED — cost if wrong: one extra button on an unreadable key.
- privacy_media_body and privacy_ai_body reworded (they said media is never uploaded and AI runs only on the phone, false once cloud features exist); InfoPagesTest checks "never moved, copied or changed" instead of "never uploaded", plus privacySaysWhatCloudAiSendsAndWhere — cost if wrong: wording only.
- the monthly-limit usage and the limit-reached error are plurals keyed on the limit (lint PluralsCandidate); the AddKeyLine button reads "Add key" in its own file; the page has an intro line and a remove confirmation; TestCloudAccounts (real vault and accounts over DataStores, FakeKeyCipher) lives in core:testing for feature tests; AiProvidersScreenTest uses the v2 compose rule — cost if wrong: small copy and test-harness choices.

### Task 10 — AI Studio statuses follow the saved keys

- added MemoryPreferences and testKeyVault() to core:testing so AiStudioViewModelTest and QuickToolsTest can build the catalogue through its @Inject constructor (KeyVault is a final class) — keeps the injected path under test — cost if wrong: one more test helper.
- the catalogue maps keys.distinctUntilChanged(), so a write that leaves the key states the same does not check the engines again — cost if wrong: none seen; statuses still follow every real change.
- the app opens AI providers through NavController.openAiProvidersFromAiStudio(), which only navigates from AI Studio, so a double tap opens one page (as openAiFeature does) — cost if wrong: none.
- added tests anotherProvidersKeyDoesNotCount and aKeyChangeChecksTheEnginesAgain beyond the brief — cost if wrong: none.

### Task 11 — Groq in Auto captions and Speech to text

- the editor and Speech to text take CloudGate (bound to CloudAccounts) for allow, not CloudAccounts — the interface is what they need — costs nothing if wrong.
- the brief's vm.messages/clear(vm)/assertFalse(vm.findScenes()) do not exist — the tests use effects, a ViewModelStore cleared to leave, and openAutoCaptions leaving the sheet shut to show the editor waits — costs nothing.
- Back on a cloud wait leaves the editor (onLeave = back) rather than cancelling — the job is app-wide and paid for; Cancel alone stops waiting — if wrong, Back would need to cancel.
- shared strings (On this phone, Listen with, Detect language, the Cancel note, Stopped, Open AI providers) and HearWithChips live in core:ui; AddKeyLine gains a state so an unreadable key says Enter again — both screens use them.
- the job's note carries replace/add for captions and the file's URI for the transcript; the transcript's language is not kept, so a transcript shown on return keeps the default language chip — cheap; costs a re-chosen language only.
- Groq's default language is the one chosen last time, else Detect language (not the app's): the app language says nothing about the speech in a clip — if wrong, the person taps a chip.
- a change of language or service re-hears a file only from a result, and only when the choice can run (a saved Groq key, or a phone language) — so switching to Groq without a key keeps the transcript and shows Add key.
- a generic "Waiting for %1$s" title for job kinds the editor never waits for keeps the when exhaustive — unreachable.
- the Speech to text test's app scope is eager (as the editor rig's) — backgroundScope work is not run by advanceUntilIdle, and the dismissal is fire-and-forget.

### Task 12 — Erase — brush, tile, blend and the Stability photo service

- PhotoCloud's three calls take projectId first (as SubjectCutter does), and PhotoCall records it — a base photo the project owns (ff-project:, as after an earlier erase) can only be found through the project — costs one argument at each call in Tasks 13-14.
- ResultPictures also takes the IO dispatcher, so the rename and the header read stay off the main thread — costs nothing.
- ResultPicturesTest writes its PNG with core:ai's own GreyPng and runs on plain JUnit — core:ai's tests never depend on core:testing (which depends on core:ai); TestPng lives in core:testing for the modules above, as the brief says — costs nothing.
- "encoded again at × 0.75 while over 9 MiB" is read as the JPEG quality × 0.75 (90, 67, 50 … down to 20; past that TooLarge, nothing sent), so the mask keeps the tile's size — if the size was meant, only very noisy 9 MP tiles differ.
- TilePlan also carries sentWidth/sentHeight: the scale is rounded down, and a long side is trimmed by a pixel where flooring would tip the tile past 2.5 : 1 or 9.4 MP (12000 × 4800 gives 4855 × 1942) — Stability refuses such a tile otherwise.
- a scaled tile's mask is shrunk as "brushed if any pixel it covers is", so only 0 and 255 are sent and the answer covers the whole brush; the blend still uses the full-size mask — costs nothing.
- the blend's box blur repeats the picture's edge, so a brush reaching the photo's edge is not faded there — costs nothing.
- a new CloudError.NoSpace ("There isn't enough free space on this phone to keep the result.", en/ms/in) for a result that cannot be written; no existing error said so honestly. Speech to text's remedy for it is Try again — costs one more error to map.
- the service plans from the rendered mask's exact bounds; the editor's check with boundsOf (a superset) passing implies the service's plan passes. A brush wholly taken off by the eraser gives Failed(Unreadable) and sends nothing (the brief's no-plan rule); the editor must not offer Remove then.
- the provider's answer file is deleted once read; the blended PNG is the job's result file.

### Task 13 — The Erase tool in the photo editor

- the brief's test helpers (vm.messages, photoProject(base=…), image(uri=…), writePng) adapted to the rig's fixtures (effects.test, .copy, TestPng.write) — same assertions — none.
- :app:testPreviewUnitTest does not exist; :app:testDebugUnitTest runs the same app tests — none.
- the brush is laid on the whole photo upright with only its stored turn (as PhotoCloud.erase reads and sends it), not the person's crop or turn: fractions are of that picture, so what is brushed is what is sent — the stage looks uncropped while Erase is open; Compare is hidden there.
- the stage reads the photo through a new editor fun interface UprightPhotoSource (UprightPictures + MediaLocator on IO, 2048 px long side, OOM → null) rather than LookPictureSource, which is built for 512 px thumbnails — one more Hilt binding.
- EraseUi gains brushed (the strokes' mask drawn at 1024 px long side has a set pixel) and canRemove (brushed and a saved key); Remove shows only then — edge cases where only full-size pixels survive an eraser are rejected at the stage; at worst one counted Unreadable failure.
- removeBrushed plans from BrushMask.boundsOf (a superset of the drawn area: eraser strokes not subtracted) for the too-wide and memory checks — conservative: may call a brush too wide when an eraser took most of it off.
- a fresh opening of Erase clears the strokes and the eraser but keeps the size; strokes are not part of the project (no undo step), and a busy editor ignores strokes, Clear and Remove — matches the brief's "not part of the project".
- swapBasePhoto is refused for a photo project with no photo, a video project, a non-image, or an id already used by other media; the old photo stays only when a layer or the cut-out background shows it.
- the photo job key is "photo:<projectId>", shared by erase, upscale and enhance (one runs at a time per project); PHOTO_RESULTS maps a kind to its file prefix ("erase").
- a result whose base photo changed is told (PhotoChangedMeanwhile) and its file deleted; the base is checked before and again after the file is moved in, and a moved-in picture that loses the race is deleted.
- cloud_uses ("Uses %1$s") lives in core:ui for the later cloud panels, and AddKeyLine gains inset = true so a panel with its own margins avoids a double indent.
- added tests beyond the brief — theEditorWaitsWhileStabilityErases, anErasedPhotoArrivesAfterTheEditorIsOpenedAgain, withoutAKeyNothingIsSent, eraseIsForPhotoProjects, aPictureAlreadyInTheProjectIsUsedInsteadOfACopy, quickEraseMakesAPhotoProject, objectRemovalIsBuiltWithStability.

### Task 14 — Upscale and Enhance

- 2× is the 4× answer decoded with inSampleSize = 2, as the brief says — memory-safe on every phone (no 64 MB decode of a 16 MP answer); Skia point-samples PNGs, so fine detail may alias slightly against a filtered halving.
- StabilityPhotoCloud also checks UpscaleRules on the decoded upright size and answers TooLarge without sending — defence in depth beside the editor's check — none.
- a photo with a side under 32 px gets "too small to upscale" rather than the brief's "already large" line — the brief's text would be false for it — one more string.
- the factor and the description are kept while the editor is open; the editor sends a blank description as none and the service sends the trimmed text (at most 1000) or "A high-quality photo"; a factor other than 2 is taken as 4 by the service.
- an Enhance hint line ("Restores detail with as little change as it can.") is added, from the spec's wording — none.
- a photo result closes only the tool that started it (PHOTO_TOOLS) and says PhotoErased, PhotoUpscaled(w, h) (the adopted picture's size) or PhotoEnhanced.
- brief helpers adapted (vm.messages → effects.test, pngAnswerOfSize → answerOfSize, formField → parts); UpscalePanelTest (both panels, 7 tests) was added beyond the brief and written after the panels, not RED-first; panel titles read as the buttons do, so the tests pick the clickable node.

### Task 15 — Image generation

- the view model takes gate: CloudGate (CloudAccounts) in place of accounts — as Speech to text does; the gate is all it uses — costs nothing if wrong.
- saving goes through a ResultSaver interface over GallerySaver (like MusicFolder), bound in a GenerateModule — tests need no MediaStore — costs one seam if wrong.
- the view model takes @ApplicationScope appScope — a save, a project made of the picture and a dismiss finish even if the screen closes — if wrong, a closed screen would cut a save short.
- canMake also needs job == null and !saving — starting job "image" again forgets (deletes) a picture not yet saved — if wrong, a second tap would throw away the first picture.
- a Failed or Cancelled job is told once (a told set) and then dismissed; Stopped is sent when Cancelled is seen, not from cancel() — one message per job even with the screen reopened — costs a repeated message if wrong.
- Open as project that saves the picture but cannot make a project of it says Saved — the picture is in Pictures either way — costs a vaguer message if wrong.
- the style list is GenerateChoiceDialog in GenerateParts (Settings' ChoiceDialog is internal to Settings) — costs a second list dialog if wrong.
- the elapsed time ticks with delay(1000) then withInfiniteAnimationFrameMillis (animation-core; the ui one is internal) — compose tests do not wait on it — costs nothing on a phone.
- the six shape chips show the ratios (1:1 … 2:3) untranslated — numbers read the same in all three languages — costs nothing.
- shared parts beyond RunningRow (PromptField, ChoiceRow, GenerateChoiceDialog, rememberStorageAccess for Android 8 and 9) live in GenerateParts.kt for music and video — costs nothing if wrong.
- the 7-day note is a per-screen line image_where ("Saved as a PNG in Pictures/FRAMEFLOW. A picture you don't save is removed after 7 days.") in place of a shared generate_kept — each screen says where its result goes — costs one string per screen.
- SavedKind now reads Environment.DIRECTORY_* when a file is saved, not when the enum is made — those fields are null off Android, so naming SavedKind.PHOTO threw ExceptionInInitializerError in plain JVM tests (SavedKindTest RED→GREEN) — costs nothing.
- AiStudioViewModelTest's counts were stale since T13/T14 put OBJECT_REMOVAL, UPSCALING and IMAGE_ENHANCEMENT in BUILT_CLOUD — those tasks' runs left out feature:aistudio; now 9 available / 3 in development / 4 requires API, and every later cloud task's run includes feature:aistudio — if missed again the full suite in T19 catches it.
- tests beyond the brief (StabilityImageMakerTest, ImageViewModelTest 15, ImageScreenTest 9, SavedKindTest, two navigation tests, catalogue test); :app:testPreviewUnitTest → :app:testDebugUnitTest; the nowhere-to-go navigation test now uses MUSIC_GENERATION — costs nothing.

### Task 16 — Music generation

- the view model takes gate: CloudGate, saver: ResultSaver and @ApplicationScope appScope in place of accounts and GallerySaver — the same calls as Task 15, for the same reasons — costs nothing if wrong.
- the generation routes are ImageGenerationRoute, MusicGenerationRoute and VideoGenerationRoute(fromPhoto), with navigateTo…Generation, …GenerationScreen and openAiProvidersFrom…Generation — the brief's MusicRoute, navigateToMusic and musicScreen are the music picker's names in feature:gallery and would not compile side by side; Task 15's Image names follow for symmetry — costs a rename if wrong.
- a job's title is GeneratedNames.title(prompt): its first 40 characters with no trailing space — a cut that lands on a space left "… crackle " (found by theWordsAndTheLengthChosenAreSent; aTitleIsTheFirst40CharactersWithNoSpaceLeftAtTheEnd RED→GREEN); Image uses it too — costs nothing.
- canMake needs job == null and !saving, as for images; make() clears the saved line — costs a second tap if wrong.
- the length slider is FfSlider over 5–180 with the value rounded to whole seconds (no tick steps: 175 ticks would crowd the track); its state reads m:ss for TalkBack — costs nothing if wrong.
- the saved line "Saved to Music/FRAMEFLOW. It's in the music picker under Your music." is shown under the button as a polite live region rather than a snackbar — the brief's words, kept on screen; true because the picker's Your music lists every MediaStore audio file with a duration — costs nothing.
- the preview plays the result as file.toURI() ("file:/…"), which ExoPlayer opens as a local file, so the view model needs no android.net.Uri and its tests stay plain JVM — costs nothing if wrong.
- Play is disabled while a save runs and save() stops the preview first, as does Discard — the file goes once saved — costs nothing.
- music has no Open as project (the brief gives none); a Saved message, never sent here, maps to the saved line — costs nothing.
- tests beyond the brief (MusicViewModelTest 15, MusicScreenTest 8, two more maker tests, catalogue and navigation tests); the nowhere-to-go navigation test now uses VIDEO_GENERATION; AI Studio counts 9 / 2 / 5 — costs nothing.

### Task 17 — Video generation and Photo to video

- GeminiVideoMaker also takes @IoDispatcher io, for decoding and JPEG-encoding the photo off the caller's thread — the brief's constructor had none — cost if wrong: none (one more injected value).
- a picked photo has no MediaAsset, so UprightPictures gains rotationOf(uri) (its EXIF turn through MediaBitmaps.photoRotation, 0 when unreadable) and the maker decodes with it — cost if wrong: a photo whose turn is not in EXIF is sent sideways.
- checks and the download keep waiting through passing failures (NoInternet, TimedOut, ProviderTrouble, TooManyRequests) until 15 minutes from the job's start; a refusal ends the wait — a failed job forgets its operation, so a moment offline would lose a paid video — cost if wrong: a dead operation is checked until the time runs out.
- resume checks at least once even when the 15 minutes have passed, so a video finished while the app was closed is still fetched; make waits one poll before its first check — cost if wrong: one extra check.
- an empty stored models list counts as not read (read again), so a key that gains Veo is not blocked for a day — cost if wrong: one list read per attempt for a key with no Veo model.
- VideoViewModel takes fromPhoto through an assisted factory (the AutoEdit pattern) in place of SavedStateHandle, and gate: CloudGate, saver: ResultSaver and @ApplicationScope appScope as in Tasks 15-16 — cost if wrong: none.
- the brief's loadModels became openModels()/closeModels() with loadingModels and pickingModel in the state; the Model row is disabled without a key and while the list is read, so it is never a dead button (ChoiceRow gains enabled) — cost if wrong: none.
- a pick that a freshly read list no longer has is forgotten (back to Newest), and a pick skips the list read so its consent check happens at jobs.start — cost if wrong: a pick lost when Google briefly lists fewer models.
- no model gives GenerateMessage.NoModel with a translated video_no_model string, not ProviderMessage("No Veo model is available to this key.") in English only; Image and Music ignore it — cost if wrong: none.
- Make video shows "Starting…" and waits while the models list is read (starting in the state); a note says a video can take up to 6 minutes and the screen can be left — cost if wrong: none.
- the result shows its first frame (MediaThumbnail, 720 px, Fit) with Save to Movies, Open as project and Discard; no playback on this screen, the editor plays it once opened — cost if wrong: the person cannot watch the clip before saving.
- an OutOfMemoryError while decoding the photo is NotEnoughMemory, not a crash; testVeoModelStore in core:testing because feature tests cannot reach DataStore — cost if wrong: none.

### Task 18 — Device tests for erase and upscale

- KeystoreDeviceTest logs its FfDiag line with Log.w, not Log.i — media-tests.sh records logcat at '*:W', so an info line never reaches the CI log and Step 4's "keystore round trip ok" could not appear — cost if wrong: none.
- EraseDeviceTest also checks the result is 4000 × 3000 and that the brush covers some pixels (so zero changed pixels cannot pass on an empty mask), and the upscale test checks the request went to upscale/fast — cost if wrong: none.
- Step 4 (device results) is read from the CI run of Task 19's push — this container has no emulator (no /dev/kvm); a failure there is debugged before Phase 6 closes — cost if wrong: a device failure surfaces one push later.

### Task 19 — Translations, docs, 0.6.1, verification and release

- AI Studio's Photo enhance description changed from "Fixes light, colour and noise in one step." to "Restores detail in a small or low-quality photo." (ms and in too) — the feature is now Stability's Conservative Upscaler, which restores detail and enlarges, and the old line promised fixes it does not make — cost if wrong: wording only.
- the README's Cloud AI section is "What Phase 6 (Part B) contains: Cloud AI", above Part A as each newer part is; the older sections' "Not yet" lines stay as written, as in earlier phases; Groq is described as offering the phone's languages and Detect language (the code offers the same list), not every Whisper language — cost if wrong: wording only.
- §20 lists only the Part B rulings a person can see or would notice; the rest are in the decisions record — cost if wrong: none.

## Final review

A self-review (no subagent: none are used unless the owner asks) over 8979f06..d8602d1 — 20 commits — in passes: the HTTP client and its host rules (no redirects except the hand-followed video download, which drops the key and stays on Google's hosts; the 8 MiB body and 512 MiB file caps; `.part` files deleted on failure and on cancel), the key vault (AES-GCM through the Android Keystore, keys trimmed before the rule, the field that never shows a saved key and cannot be copied), consent, limits and counting, the app-wide jobs and their restore and seven-day sweep, the backup rules (which leave out `ai_keys`, `ai_cloud` and `ai-results`), every bitmap decode in the cloud photo path (each recycled in a `finally`), the editor's cloud flow (consent, waiting, a result for an earlier photo refused, each ended job used once), and the image, music and video screens' save, open-as-project, discard and cancel.

The plan's final checks: `newCall`/`execute` appear only in `CloudHttp`; `core:ai` has no `Log` call in its main code; the memory check runs before the full-size erase decode; every new screen (AI providers, Image, Music, Video) has a Back test; `everyFeatureOpens` covers every AI Studio feature. The full unit suite is 2848 tests with none failing (Part A: 2453); lint is at the baseline (app 8, designsystem 2, every other module 0); module parity has 0 problems; `aapt2` reads `com.frameflow.studio.preview`, `versionName='0.6.1-preview'`, with `INTERNET` and `ACCESS_NETWORK_STATE`; the preview APK is 6,954,626 bytes (Part A: 6,526,436). CI run 78 built and published it, and its media-tests job passed all 34 device-test classes on the API 34 emulator, among them `KeystoreDeviceTest` ("keystore round trip ok") and `EraseDeviceTest`: a 4000 × 3000 photo erased in 1539 ms with every pixel outside the brush unchanged, and a 2× upscale read from the 4× answer at half its size.

No Critical or Important finding. Rulings made in the review:

- the providers' request and answer fields (Veo's image part and `durationSeconds`, Stable Audio's `model`, Groq's verbose JSON) are checked only against MockWebServer, because CI holds no provider keys; they stand as the providers' documentation gives them, and a refused request shows the provider's own words — cost if wrong: that kind of request fails for the owner, with the provider's message, until a fix release.

## Minor issues left for later

- Settings › AI providers reads the month's count when the keys or `ai_cloud` change, so a screen left open across the turn of a month shows last month's count until something changes; the limit check itself reads the current month every time.
- Phase 6 Part A's minors still stand: project files no longer referenced stay until the project is deleted (Phase 7's storage pass), and on-device speech recognition has not yet been heard on an emulator.
