# FRAMEFLOW Studio — Phase 8 Part A decisions

Decisions taken while building Phase 8 Part A (AI Auto Edit, 1.1.0) where the plan was silent,
unclear or wrong, each with what it costs if it proves wrong; then the CI figures, the final review
and the minor issues left for later. The [design](../specs/2026-12-30-frameflow-phase8a-ai-auto-edit-design.md)
and the [plan](2026-12-30-frameflow-phase8a.md) remain the authority; this file records how they
were applied. Later work should read it before changing the code these decisions touch.

## Delivery

- The owner asked for Auto Edit to be made entirely by AI, not by rules ("Bahagian auto edit semua
  menggunakan ai"), for a Settings choice of which AI each feature uses, and for project settings
  chosen at import, before editing. This is Part A, the first of the three; Parts B and C follow.
- The owner chose option (a), AI only ("A setuju"): without Gemini or Gemini Nano, Auto Edit says so
  and makes nothing by other means.
- The plan was run inline, every task in this session, as the owner chose ("Lanjut menurut awak
  lebih ok hasil Dan quality nya"), with one fresh review of the whole branch at the end.
- This machine has no KVM, so the device tests ran only in CI, on emulators (API 26, 34 and 36).
  Their timings are emulator timings, not phone timings.
- Not merged into main: that waits for the owner's yes.

## Plan rulings

The plan's own rulings, each applied as given.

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

## Pre-flight: what each task hands the next

- T2 → T9/T10/T12/T13: CloudUse, CloudGate.refusal/allow(use), CloudHttp.send(use, readTimeoutMillis), FakeCloudGate.uses/refusals — consistent.
- T3 → T4/T6/T7/T11/T12/T13: EditChoices, EditClip(s), MediaKey, PicturePlan, SoundPlan, PlanInputs, MusicChoice — consistent.
- T4 → T11/T12/T15: BuildingBlocks.styleLine(style) must read only the style's name and defaultTrack, because T15 trims AutoEditStyle to names, defaultTrack and title. Ruling: styleLine keeps its own mood text per style in BuildingBlocks — the spec makes styles instructions (R16) — costs nothing if wrong.
- T5 → T6/T11/T13: EditAnswer, AnswerSegment, idKey, NanoLines.read(text, photos), PictureNotes — consistent.
- T6 → T7/T13: CheckedEdit.aspect is the person's or the AI's; T7 overrides with BuildRequest.aspect — consistent.
- T7 → T13/T15: BuildRequest/BuiltEdit; fallback name applied at save (T13) — consistent.
- T8 → T12/T13: InputWriter, AutoEditCache — consistent.
- T9 → T10/T12: ListedModel(outputTokenLimit), GeminiEditClient.edit(maxOutputTokens) — consistent.
- T10 → T12/T14/T16: GeminiModel(outputTokenLimit), chooser, store, ConsentDialog(use) — consistent.
- T11 → T12: T11 creates EditRunner.kt with RunStage only; T12 completes it — consistent.
- T12 → T13/T16: EditRunner, RunRequest, RunResult, AutoEditAvailability + fakes — consistent.
- T13 → T14: AiEditViewModel API (player: StateFlow<Player?>, edit/export(fallbackName)) — consistent.
- T14 → T16: NeedsAiContent(onConnectGemini, onClose), autoEditScreen(onOpenAiProviders) — consistent.
- T3 → T15: MIN_RUN_US and sourceUs leave RunLayout.kt in T3; T15 deletes RunLayout.kt — check at T3 that templates use nothing else from it.

## Rulings, task by task

### Task 1 — Auto Edit in the AI model, the catalogue and AI Studio

- P1 as given — a feature's on-phone side counts toward its place only when its engine is not UNAVAILABLE — Captions/Speech to text read CLOUD on phones without on-device speech.
- existing tests that pinned Auto Edit's old shape (on-phone analysis, phase 5, always available) were updated to the spec's new behaviour: AiStatusTest names Scene detection for the analysis engine; analysisFeaturesAreAvailable lists only Scene detection; CloudRulesTest gives Gemini VIDEO_GENERATION + AUTO_EDIT; AI Studio counts become 8 available / 8 requires API with FakeAiEngines (Nano unavailable by default); AI Studio content tests use Scene detection for "On this phone" and Phase 8 for Auto Edit — the spec (§12) changes what they pinned — costs nothing if wrong.

### Task 2 — Auto Edit's own consent, and a longer read timeout for one request

- P10 as given — the model list asks no consent and is never counted (CloudUse.MODEL_LIST checks the key only).
- autoEditUseAsksTheGateForItsConsent drives the real CloudAccounts (Gemini allowed for its features only) instead of a FakeCloudGate, since core:ai's tests cannot depend on core:testing (which depends on core:ai); it proves CloudHttp passes the use to the real gate — costs nothing if wrong.
- FakeCloudGate.allowed records only general allows, `uses` records every allow, and allow clears NeedsConsent for its use (the per-use entry when set, else the shared refusal) — keeps existing tests' meaning — costs nothing.

### Task 3 — The choices, the clips, and the picture and sound plans

- P2, P5 and P13 as given (shot-change picture unless one lies in [b, b + spacing/2); Nano sees max(40, items); sound that doesn't fit is skipped and later clips still tried).
- added `EditClip.isPhoto` and `EditClip.lengthUs` (0 for photos) and an internal `PicturePlan.candidates(clips)` (the pictures before thinning) so the thinning test checks keys against the real candidates instead of re-deriving them; MediaKey lives in EditClip.kt — small additions to the Interfaces block, nothing removed — costs nothing if wrong.

### Task 4 — The prompt, the building blocks and the answer schema

- P18 as given (labels and every number in the prompt use Locale.ROOT).
- EditPrompt also exposes clipLine(clip, soundSent), choiceLines(choices, personMusic) and languageRule(description, appLanguage), and BuildingBlocks styleId/aspectId and an internal minutes(us) — so Task 11's NanoPrompt.plan reuses the same fact and choice lines instead of rewording them — additions to the Interfaces block, nothing removed — costs nothing if wrong.
- a photo's fact line leaves out length, frame rate and sound (it has none); a video whose sound has audio but wasn't written says "with sound (not included here)" (§5.2 "the AI is told") — costs a few words if wrong.
- with a description, the language rule adds "If you can't tell its language, use {appLanguage}." — a short description ("vlog") has no clear language, and R18's fallback is the app's language — costs nothing if wrong.
- each track line also gives the track's length ("1:43 long"), and the schema properties carry short descriptions and minimum/maximum on times and focus — they help the AI hit lengths and stay in range; the tests pin only what the brief pins — costs a few hundred prompt tokens if wrong.

### Task 5 — Reading the answers

- P4 as given (Nano plans in short lines; reading them is NanoLines).
- AnswerReader tries each `{` in turn and returns the first object that parses with a segments array, rather than only the first `{` — a superset of the brief's rule that also finds an answer nested in a wrapper object or after a stray brace — costs nothing if wrong.
- extra leniency beyond the brief: trailing commas and comments in JSON, "m:ss" times ("0:12.5"), "x2"/"2x"/"x0,5" speeds, sound words on/off/keep/mute and non-zero numbers; NanoLines also takes "- clip 3: 2s - 6.5s" (list marks, "clip", "N:", spaced dash or "to"), and strips markdown bold and quotes from header values; PictureNotes also accepts "description"/"score" keys and needs both a description and a score — each reads what a model plausibly writes; nothing that reads today is refused — costs nothing if wrong.
- in a NanoLines segment the first plain word is the transition and a later zoom_in/zoom_out is the motion, by the format's order — "zoom_in" is also a transition id, so position decides — costs a misread motion if Nano leaves the transition out and writes only a zoom.

### Task 6 — Checking the answer

- P7, P8 and P15 as given (repeat = overlap of more than half the shorter; a video segment without end is dropped, without start starts at 0; unknown frame rate counts as under 50 fps).
- EditClip.lengthUs (Task 3) now reads the file's duration, else what analysis measured — the old planner's footageUs rule — so a clip whose MediaStore duration is 0 can still be used — costs nothing if wrong.
- a segment keeps its sound only when the AI says true and the clip is a video with audio; a missing value is false — rule 11 (never silent) is the builder's, and a silent clip marked "sound" would only lower the music for nothing — costs a clip's sound the AI meant to keep but forgot to mark, which rule 11 restores when nothing else plays.
- a clip whose analysis is null (unreadable) is never used and isn't counted in unusedClips — §7 rule 1 says a segment must name an item the phone could read, whether or not the runner numbers unreadable items — costs nothing if wrong.
- cleanText turns line breaks and tabs into spaces, removes other control characters and collapses runs of spaces before cutting — "Hari\nRaya" reads "Hari Raya" rather than "HariRaya"; the brief's "Hi\u0000 there" still gives "Hi there" — costs nothing if wrong.
- a speed that can't be read is 1, and a tie between two allowed speeds goes to the slower — costs nothing if wrong.

### Task 7 — Building the edit

- the music repeats under an edit longer than it — MusicBed.repeated plays it again from its start point, end to end, only the last pass fading out, and a last pass under 1 s is left out; MusicBed.timelineGrid gives BeatSnap the beats of every pass (MusicBed.track, which templates use, is unchanged) — library tracks run about 1:40 and edits up to 3:00, so the alternative was silence after the song (the Task 4 forward note) — costs a song's ending then its intro again mid-edit.
- grades, framing and photo motion are made after the length cut and the beat snap, from each clip's final range and length (the brief lists them at clip creation) — a trimmed clip's correction then measures what it shows and a photo's zoom spans its final length — costs nothing if wrong.
- photo motion zooms toward the focus point — each PlanStyling.photoMotion keyframe is re-centred with FocusFraming at its own scale, the template drift added, still covering the frame; FocusFraming.placement gains optional driftX/driftY (default 0); a centred focus gives photoMotion's keyframes exactly (the brief: placement = first keyframe's, which ignored the focus) — a 4:3 photo filling 4:5 would otherwise show the wrong part — costs a fitted photo's drift along a side it doesn't cover.
- after the beat snap an edit over its limit (110% of the chosen length, or 3 minutes) is cut to the target again — the end may move 0.5 s and cuts drift — costs an edit at the cap ending up to 0.25 s off a bar.
- askedUs is set from the final length and only when it is at least a second short (the brief sets it at step 1 for any shortfall) — the note reads m:ss rounded down, so a 0.4 s shortfall the beat made would read "0:29 (you asked for 0:30)" — costs a 0.9 s shortfall going unmentioned.
- segment texts sit on their own TEXT track after the title's, end where the next text begins and never outlast the picture, use the title's animation, and one starting while a title in the lower part of the frame shows (centerY > 0.6: Travel, Lifestyle, Memories, Professional) sits at centerY 0.18 instead of 0.82 — the project file refuses overlapping texts on a track, P14's 0.8 s minimum overlaps them on short clips, and a text at 0.82 would print over a low title — costs an early text at the top in those four styles.
- music is built only when musicFailed is false, its bpm is positive and at least 0.4 s plays from its start (the old planner's filter); otherwise the edit counts as having no music for rule 11 — costs nothing if wrong.
- the document lists only the assets the final main track uses, plus the music, and Settings' Auto aspect reads the edit's first clip — costs nothing if wrong.
- BeatSnap tries the next nearest mark within the slack when the nearest is out of reach, resizes a video at its end only (the AI's start stays), and never lengthens a file of unknown length; the trim shortens the last clip in up to 24 passes so a transition that shrinks settles at the target; a title with under 0.1 s left after 0.3 s is left out — costs nothing if wrong.

### Task 8 — Pictures and sound written on the phone, and the Auto Edit cache

- the sound cases run in core:ai's device tests, as AutoEditSoundDeviceTest (soundIsEncodedAsAdtsAndDecodesBackToTheRightLength, and aRunsInputsAreNamedCountedAndTheUnreadableListed for RunInputWriter), on a 2 s 1 kHz tone written there as 44.1 kHz stereo AAC with AacFileWriter; the picture cases stay in core:media's AutoEditInputsDeviceTest — ClipSoundWriter is in core:ai (it needs MonoResampler), which core:media's device tests cannot reach, and core:ai's device tests have no TestMedia — costs: the sound comes from an audio file rather than a video's sound track (PcmDecoder reads the first audio track either way).
- the ADTS file may decode up to 192 ms (three 64 ms frames at 16 kHz) longer than the clip, and 50 ms shorter, where the brief says ±0.1 s — ADTS cannot mark the encoder's priming and the last frame's padding, which AAC_PADDING_US (100 ms) already allows at 48 kHz, where a frame is a third as long — costs: a writer adding up to 0.19 s would pass, and Gemini hears each clip's sound about 0.1 s late, under BeatSnap's 0.25 s slack.
- picture files are named c<clip>-<µs>.jpg (the brief: milliseconds) — a shot change within a millisecond of a spaced picture would otherwise write over it — costs nothing (names are never sent).
- PictureWriter.write gains onEach (default none), heard once each time has been tried, so Preparing counts pictures rather than clips; PictureWriter and ClipSoundWriter take the @IoDispatcher as the other media writers do; AdtsAacWriter gains finish(), and close() only lets the encoder go (the stream stays its owner's), so a failed or cancelled write never spends the 5 s drain — costs nothing if wrong.
- AutoEditCache.sweep spares the run folders this start made and has not deleted — StartupTasks runs in the background, and a run started in the first seconds would lose its pictures mid-write; the brief's "every run folder goes" holds for what an earlier start left (the test sweeps with a new cache), and aRunStillGoingIsNotSwept pins the rest — costs nothing if wrong.
- answers are named answer-<savedAtMillis>-<16 hex>.txt and their age read from the name, not the file's time; written as .part and renamed; anything in answers/ the cache did not name is swept; deleteRun deletes only run-* folders directly in inputs/; saveAnswer never throws (a failed save is logged and only costs the rebuild after a restart) — costs: an answer saved while the phone's clock ran far ahead stays until a day past that time.
- StartupTasksTest watches the order by holding the temporary-file step on a dispatcher of its own (kotlinx-coroutines-test refuses a second TestCoroutineScheduler: the step then failed and the sweep ran first) — costs nothing.

### Task 9 — The Gemini edit client

- P3 applied — maxOutputTokens defaults to 32,768 (MAX_OUTPUT_TOKENS), not §6.4's 8,192, and a lower cap is sent as given (the runner passes the model's own outputTokenLimit in Task 12) — Gemini counts thinking against the cap, and a small cap ends in MAX_TOKENS with no answer — costs: more tokens when the model thinks a lot (the schema still bounds the answer).
- P10 and P12 applied — GeminiEditClient.models() reads with CloudUse.MODEL_LIST (key only, never counted), Veo's with GENERAL as before; the edit body is one-shot — costs nothing.
- EditRequestBody also takes maxOutputTokens (the plan's signature leaves it out, but generationConfig carries it) — costs nothing.
- a medium whose file is in the map but is no longer a file counts as missing too, and a missing medium's label is dropped only when the part just before it is exactly EditPrompt.label(key) — an empty inlineData would be refused by Gemini, and a medium right after the request text must never take the request with it — costs nothing.
- the request's one log line (FfAutoEdit) carries the body's size, the times to send and to answer, and also the answer's length in characters or the error's type name — counts and kinds only, never content — costs nothing.
- GeminiModelList keeps outputTokenLimit only when it is a positive number (a string or 0 reads as unknown), and MAX_PAGES moved there from GeminiVideoClient (Veo's API and tests are unchanged) — costs nothing.

### Task 10 — The model for Auto Edit, and Gemini's Settings rows

- the Auto Edit consent string holds only the body; the first sentence is the dialog's existing title "Send to Google Gemini API?" — the dialog is title + body + terms line for every provider — cost if wrong: the title names "Google Gemini API", not "Gemini"
- Settings reaches the chooser through an EditModelChooser interface bound to GeminiEditModelChooser (CloudModule @Binds), with FakeEditModelChooser in core:testing — Settings' tests have no web server, and ProviderTester and VideoMaker are faked the same way — cost if wrong: one more type
- GeminiEditModelChooserTest uses a file DataStore, not MemoryPreferences — core:ai's tests don't depend on core:testing — cost if wrong: none
- current() reads the list again when the saved one is empty, even within the day — a key may gain a model — cost if wrong: one more free, uncounted list request per Auto Edit while the key has no usable model
- an empty usable list in Settings shows modelsError UnexpectedAnswer instead of an empty choice — an empty dialog would be a dead end — cost if wrong: the row says "unexpected answer" rather than "no model"
- autoEditModel shows the resolved default as soon as a list is saved, not only a pick — the row then names the model Auto Edit will really use — cost if wrong: none
- Gemini's two switches are rows titled "Allowed to send" with the subtitles "Video (Veo)" and "Auto Edit" (tags allowed_GEMINI, allowed_GEMINI_AUTO_EDIT); Groq and Stability keep one row without a subtitle — the plan names the subtitles, not the layout — cost if wrong: none
- the model row shows the error text in place of the name after a failed read, a spinner and no tap while reading; a stored list that no longer parses reads as empty and is read again — no dead or double taps — cost if wrong: none
- the screen test's fake records "allowed:<provider>:<use>:<on>" for every use, so the old expectation "allowed:GROQ:false" became "allowed:GROQ:GENERAL:false" — the action now carries the use — cost if wrong: none
- added tests withoutAGeminiKeyThereIsNoModelToChoose, theVideoSwitchTakesBackOnlyVideo, theModelRowReadsTheList, theModelChoiceSavesThePick, aListThatFailedSaysWhy; nine mutations all caught (preview first, audio allowed, stale list used, empty list kept, allow GENERAL, take back GENERAL, empty list offered, switch use swapped, video words); extra check :app:hiltJavaCompileDebug passes with the new binding — cost if wrong: none

### Task 11 — Gemini Nano

- FakeNanoModel lives in core:ai's test sources, not core:testing — its users (NanoEditorTest, DefaultEnginesTest, PlayModulesNanoTest, Task 12's runner test) are all core:ai tests, and core:ai's tests cannot depend on core:testing (core:testing depends on core:ai) — a feature-module test that later needs it moves it to core:testing.
- the Nano row's unavailable text is the shared "Not available: Not offered on this phone" from ModelRow, not a new "Not on this phone" — one wording for every phone model the page lists — none beyond wording.
- the Nano row sits in "Photos and video" after Face finding, titled "Gemini Nano (Auto Edit)" in en, in and ms ("Auto Edit" is the feature's name untranslated everywhere) — the page has no Auto Edit group — a later regrouping moves one row.
- NanoEditor emits Looking(done, total) after each picture (1..n), then Thinking(now) before the plan — real counts of pictures looked at — none.
- NOT_AVAILABLE from a describe stops the edit like BUSY; FAILED and DOWNLOAD_FAILED leave that picture without a note — a Nano that is gone cannot plan either — an edit that might have worked with fewer notes stops.
- a prompt countTokens cannot count is measured as (length + 2) / 3; trimming stops when no picture is left to drop, and that prompt is sent anyway — the token limit is a guess when unknown (default 4,000) and an edit from clip facts alone is still Nano's own — a prompt still over the limit fails as Nano's FAILED.
- the trim test's limit comes from the prompt's own length, not the brief's fixed 100 — the fixed instructions alone are over 1,000 characters, so 100 can never be met; tie and estimate tests were added — none.
- a picture without a note is listed as "[clip N · t s] (not described)"; STYLE, MUSIC and ASPECT headers and the style and track lists appear only for what the person left open; a transition word is asked on every line ("cut" when none) — the brief named the parts, not the words — a weaker plan if Nano reads the wording badly (checked on real phones only).
- NanoEditor takes @IoDispatcher as a fourth constructor parameter to read JPEGs off the caller's thread — the plan's constructor is (model, memory, clock), but a view model calls it and StrictMode flags disk reads on the main thread — one more injected parameter.
- NanoEditorTest, PlayModulesNanoTest and DefaultAiEnginesTest run under Robolectric — the code logs with android.util.Log and core:ai has no isReturnDefaultValues — slower tests.
- MlKitNanoModel describes at temperature 0.2 with 64 output tokens and plans at 0.8 with 256 tokens and a random seed; a download that ends without DownloadCompleted counts as done only if checkStatus() is now AVAILABLE — steady descriptions, varied plans; AICore's download flow can end silently — a Nano build with other sampling needs; checked on real phones only.
- NanoMemory keeps "refuses pictures" as the key nano_refuses_pictures in the ai_cloud preferences (on the phone, never backed up) and reads false when the store fails — the plan named only "memory" — a phone that refuses pictures is asked again after a store failure.
- NanoDeviceTest lives in core/ai/src/androidTest/.../device/ like the other device tests, not at the package root the brief named — CI's media-tests.sh finds classes by grep in any folder — none.
- PlayModules takes the NanoModel and downloads Gemini Nano itself (install(GEMINI_NANO) → nano.download; NOT_AVAILABLE → UNAVAILABLE NOT_SUPPORTED, any other error → DOWNLOADABLE); device tests build PlayModules(context, MlKitNanoModel()) — Settings' Download now goes through the one installer — none.
- a lone zoom_in/zoom_out word stays the transition (NanoLines unchanged; the test I drafted was reverted) — TransitionKind has ZOOM_IN and ZOOM_OUT, so the word is a transition name, and the prompt now asks for a transition word on every line — a Nano that writes only a motion word gets a zoom transition and no motion.
- Step 4's grep -c aicore was already 1 before this task (genai-speech's <queries> entry), so the check that counts is the new <uses-permission com.google.android.apps.aicore.service.BIND_SERVICE>, present after (grep -c aicore 1 → 2); check-16kb passes — none.
- preview APK size 6,506,955 B at BASE (built without genai-prompt) → 6,637,098 B after (+130,143 B, +2.0%) — the Prompt API's client is small; the model itself is AICore's — none.
- tests added beyond the brief: picturesNotKeptAreLeftOut, onlyWhatThePersonLeftOpenIsAsked, aRetryAsksForADifferentVersion, aPictureThatFailsIsLeftWithoutANote, aPictureWithoutAFileIsNotLookedAt, equalScoresDropTheLaterPictureFirst, aPromptThatCantBeCountedIsMeasuredByItsLength, aPlanThatFailsIsPassedOn, PlayModulesNanoTest (5), aNanoDownloadThatFailsSaysSo, aNanoNotOnThisPhoneIsNotDownloaded, aDownloadableNanoOffersTheDownload, geminiNanoFollowsTheModelsStatus, aNanoThatRefusesPicturesIsNotOnThisPhone; 17 mutations, all caught (t11-mut.log) — none.
- the Hilt graph was checked by :app:assemblePreview (hiltJavaCompilePreview, same modules), not a separate :app:hiltJavaCompileDebug — the step's own build compiles the graph — none.

### Task 12 — The runner, and which AI is available

- core:ai's tests use an anonymous AppLocales — FakeAppLocales lives in core:testing, which core:ai's tests do not depend on (core:testing depends on core:ai) — none; the anonymous one has the same two fields.
- a model-choice failure passes through as Cloud(error) (UnexpectedAnswer for "no eligible model" included); only GeminiEditClient's UnexpectedAnswer (cut short, no text) becomes Unusable — a key with no usable model is a provider matter the cloud messages already word; "the AI's answer couldn't be used" would be untrue when nothing was asked — the "no model" case reads as an unexpected answer rather than "unusable".
- an IOException from AutoEditCache.newRun() or InputWriter.write gives Cloud(NoSpace) for both engines — RunInputWriter and newRun only throw when the run's folder or files cannot be made, which on a phone means no room; NoSpace's text ("The phone has no room left to keep the result") is the nearest existing message — a folder refused for another reason reads as no room.
- not one picture written (sound does not count) gives Cloud(Unreadable) with nothing sent, counted or planned, for both engines — design §4.6/§7 rule 12: never a made-up edit, and the AI could only guess without a picture — none.
- a Nano that is DOWNLOADING is treated like DOWNLOADABLE: the runner calls download() and follows its progress to the end — the plan only named DOWNLOADABLE; a download started from Settings must not make Make fail — none; ML Kit's download() joins a download under way.
- a Nano download's NOT_AVAILABLE passes through as Nano(NOT_AVAILABLE); any other download error becomes Nano(DOWNLOAD_FAILED) — the plan said "an error → DOWNLOAD_FAILED", but a phone that turns out not to have Nano would then be told to try the download again; its own message points to Gemini instead — none.
- a blank answer (Gemini) or a blank plan (Nano, e.g. a cut-short plan whose only line was dropped) is Unusable and nothing is saved — §4.6 "the AI's answer couldn't be used"; saving a blank answer would rebuild nothing after a restart — none.
- the app's language is named in English from AppLocales.appLanguage, a blank tag counting as none (the phone's), and a blank display name falls back to "English" — EditPrompt needs a language name; a tag Java cannot name must still give the AI an instruction — an unnamed language is asked for in English.
- temperature 0.9, or 1.0 when `previous` is not blank (Try again), with a new kotlin.random seed for every request — §6.4 asks for a clearly different version on Try again; the same seed would repeat the answer — none.
- RunStage.Thinking is told once (an AtomicBoolean), when the last byte is sent; EditRunner's doc says onStage may be called on OkHttp's thread — §4.4 step 3 starts the AI's time when the request is sent; the view model guards its updates — none.
- availability reads Gemini as available only for a SAVED key (ENTER_AGAIN is not), names the model only with a key (GeminiEditModels.resolve over the saved list and pick, as the request resolves it), and asks AiEngines.states() for Nano once per collection — states() checks every engine on the phone, so asking on every key change would repeat that work; a Nano downloaded while Setup is open shows as ready the next time the screen opens — the Nano line can be one screen-visit stale.
- RunStage's doc points to design §4.4 and Preparing counts "pictures and sound tracks" — the plan's doc text said §9 and "clips"; §4.4 is where the Working steps are defined — none.
- tests beyond the brief — picturesAndSoundThatCouldNotBeWrittenAreNotSent, withoutAnyPictureNothingIsSent, aRunWithNoRoomForItsInputsSaysSo, aCutShortAnswerIsUnusable, outputCapIsTheModelsWhenLower, theAppLanguageIsNamedInEnglish, aReadyNanoIsNotDownloaded, aDownloadingNanoIsFollowedToTheEnd, aNanoDownloadThatFailsSaysSo, nanoWithoutAnyPictureMakesNoPlan, anEmptyNanoPlanIsUnusable, aKeyWhoseModelsAreNotReadYetIsStillGemini, aKeyToEnterAgainIsNotGemini, theEnginesFollowTheKeyAndAskNanoOnce — each pins one of the rulings above — none.
- P3 applied: the output cap is min(32,768, the model's outputTokenLimit), a missing or non-positive limit counting as none — a model with a lower limit would refuse a larger maxOutputTokens — none.
- mutation "all pictures sent" (the full picture plan in PromptInput instead of the pictures written) survives as an equivalent mutant: EditRequestBody (Task 9) already drops a picture whose file is missing together with its label, and NanoEditor (Task 11) filters by the files — the runner's filter is kept so PromptInput.pictures means what its doc says ("the pictures actually written") — a later change to either consumer would lean on a filter no test pins; 27 of 28 mutations caught.
- FakeEditRunner gains `afterEach`, called after each stage it tells the run — Task 13's stagesShowRealCounts must see what every stage showed, and collecting a StateFlow on unconfined dispatchers can skip values — none; the default does nothing.
- DefaultAutoEditAvailability's AiEngines parameter is named `phone`, not `engines` — the plan's name shadows the `engines` property it feeds — none.

### Task 13 — The Auto Edit view model

- `sent` turns true only at the first Sending stage, not at Looking — the plan says "Sending or Looking", but design §4.4 and R21 tie the message to a request that left the phone ("Google still counts it"), and Looking is Gemini Nano on the phone, which sends nothing; Working(Building) after a Gemini answer counts as sent — none. *(Changed by the final review's fix to Important 1: `sent` now turns true only once the whole request has gone, when Sending reaches its total.)*
- consent is checked before anything is prepared with gate.refusal(GEMINI, counts = false, AUTO_EDIT) == NeedsConsent, for Gemini only; any other refusal (no key, monthly limit) is left to the runner, whose Failed stage words it with the cloud messages — §10, and one place words each refusal — none.
- allow() records the consent and runs the request that was waiting (with its `previous`) directly, rather than calling make() again — Try again's request must keep asking for a different version after the dialog — none.
- the person's own music is made ready before the old result is dropped or `working` set; music that cannot be made leaves the stage as it was (Setup, or the Result, Failed or Interrupted that Try again came from) with MUSIC_FAILED, and nothing is sent — the plan says "stays in Setup"; from Try again there is no Setup to stay in — none.
- a new run drops the previous answer, its result and the result overrides when it starts, so a restart during Try again shows Interrupted (keeping previous_summary), never the old result — R6: the saved answer is the one being worked on — the old result is gone once Try again starts, as its replacement would make it anyway. *(Overturned by the final review (Important 2): Try again now sets the edit shown aside until the new one is built.)*
- cancel() and confirmLeave() stop Building too, delete an answer that already came, and invalidate a run token so a stopped run's late stages (OkHttp's thread) are ignored — "Cancel stops at once" (§4.4) — none.
- the AI's track that cannot be made at build time says MUSIC_FAILED (the first time, as EditMaterials reports it), sets musicFailed, and leaves musicTitle null and resultMusic None — Review Focus and §8: the clips keep their sound and the person is told — none. *(Overturned in part by the final review (Important 4): when the music fails, every clip's sound now comes back, so no part the AI muted stays silent.)*
- ResultSummary.musicTitle is the title of the music actually in the built edit (null for none or failed); resultAspect is the AspectChoice of the built canvas (the AI's own choice until overridden); resultMusic is the music in the edit, else None — what the Result's rows show — a canvas ratio outside AspectChoice shows no aspect.
- onMusicPicked while Result shows becomes the result's music (setResultMusic), otherwise Setup's (setMusic) — the picker can be opened from either — none.
- after Looking, a readable answer AND a readable engine_used rebuild the result; else `working` shows Interrupted; else Setup, dropping any stale answer — an answer without its engine cannot be read — a stale answer file waits for the cache sweep in the Interrupted case.
- make() works only from Setup; tryAgain() only from Result (previous = the result's summary), Failed or Interrupted (previous = previous_summary, which a Make clears) — Try again after a failed Make asks for the same edit again, not for a different version of nothing — none.
- changeSettings() works from Result, Failed and Interrupted, and clears `working` and previous_summary — Task 14's Nano failures offer "Change settings to choose Gemini" — none.
- the result and its preview are made in their own job (`rebuild`), not in the run's job; dropping a result clears it before stopping its job, and a new rebuild is assigned before the one it replaces stops — found while writing: an old preview reappeared after Change settings, Try again was ignored while the preview was being made, and a save waiting for the preview saved a dropped result (cancel() resumes the waiting save in place); tests changingSettingsWhileThePreviewIsMadeShowsNoOldEdit, tryAgainWhileThePreviewIsMadeAsksAgain and changingSettingsWhileSavingSavesNothing were each RED first — none.
- music chosen on the result is kept pending until it is made ready, so an aspect chosen meanwhile adds to it instead of dropping it; music that fails rebuilds nothing unless the aspect changed meanwhile, and the music status returns to the result's own — anAspectChosenWhileTheMusicIsMadeKeepsBoth was RED first; musicThatFailsOnTheResultLeavesThePreviewAsItWas pins the rest — none.
- saving waits for the latest rebuild (the old view model's latestPlan loop) and saves nothing when the result was dropped meanwhile; `saving` guards a second tap — none.
- the description is cut at 300 characters without splitting a surrogate pair, and not trimmed while typed — EditChoices.cleanDescription is for the prompt; trimming each keystroke would eat the space being typed — none.
- PersonMusic.lengthUs counts from where the song starts (its first beat), and bpm is told only for a steady grid (not weak, above 0) — the AI cuts to the music that will play — none.
- tests beyond the brief — looksThroughTheClipsThenShowsSetup, nothingReadableSaysSo, choicesSurviveARestart, choicesStayWithinWhatSetupOffers, makeSendsTheClipsAndChoices, aChosenTrackIsMadeReadyFirstAndToldToTheAi, nanoAsksNoConsent, theResultSaysWhatWasLeftOutAndHowLongItCameOut, aFailedRunSaysWhyAndCanBeTriedAgain, cancellingNanoSaysNothingWasSent, aPhoneSongPickedOnTheResultBecomesItsMusic, aRestartDuringTryAgainKeepsWhatItWasTrying, leavingSetupOrTheResultIsAtOnce, changeSettingsGoesBackWithEverythingKept, exportSavesAndOpensExport, leavingTheScreenPausesAndClearingDeletesTheAnswer, the four race tests above, anAspectChosenWhileTheMusicIsMadeKeepsBoth, musicThatFailsOnTheResultLeavesThePreviewAsItWas, aStoppedRunsLateStagesAreNotShown, aPhoneSongIsToldFromItsFirstBeatAndOnlyASteadyTempo, theEditFollowsTheSettingsForWhatTheAiLeavesOpen — each pins a ruling or a brief line; 42 tests in all — none.
- test-side fixes on the way to GREEN: `listOf<AiEditStage>(…)` for kotlin.test's exact-type assertEquals, and library music checked as OwnedMedia.musicUri(id) (a project refers to `ff-music:<id>`, not to the rendered file) — none.
- mutation "musicFailed = false" at the build call survives as an equivalent mutant: EditBuilder uses musicFailed only to ignore `music`, which the view model passes as null whenever the music failed; kept so the request says what happened — 38 of 39 mutations caught, 0 compile errors, all restored.
- logs say only "answer after N ms", "no answer after N ms", "the answer had nothing that could be used" and "built N moments from M clips in T ms" (tag FfAutoEdit) — §10 — none.

### Task 14 — The Auto Edit screens

- LookingProgress gained optional title and note parameters after its unchanged move, so Auto Edit's first stage says "Getting your clips ready" and why — the templates keep their words and the move stays a move — cost if wrong: one more parameter on a shared part.
- Setup shows the first five readable clips as small pictures — the spec's Setup lists the picked clips; the state gained ClipThumbnail and thumbnails (VM tests RED→GREEN) — cost if wrong: a strip that could have been a count only.
- forgetResult resets the music status to NONE — Setup otherwise kept "Preparing music…" from a dropped result (VM test RED→GREEN) — cost if wrong: none seen.
- the MUSIC_FAILED snackbar says "That music couldn't be prepared. Choose other music." (new auto_edit_music_unusable); the old auto_edit_music_failed stays as the Result note — the old words claimed an edit that was not made — cost if wrong: one more string.
- Failed shows Try again only when an AI can make it (an engine exists); Gemini Nano refusing pictures or missing shows only Change settings; key, credit, limit and consent errors also show "Open AI providers"; Interrupted shows Try again and Change settings — no button that cannot work — cost if wrong: a person must go through Settings once more.
- the report names the provider as AiProviderId.GEMINI.displayName ("Google Gemini API") like the other AI reports, Nano as "Gemini Nano", the model as used.model or "Gemini", and the prompt as the cleaned description or none — consistency with Phase 7's reports — cost if wrong: a report wording differs from the spec's example.
- Make and Try again are disabled while no AI is usable; while saving, Try again and Change settings are disabled too — no do-nothing buttons and no race with the save — cost if wrong: none seen.
- leaving while Working asks first, by the top bar and the system Back (BackHandler only while Working), and the dialog adds "Already sent…" once sent — the spec asks before stopping a paid request — cost if wrong: none seen.
- the AI sheet shows Gemini as a choice only with a key, else an "Add key" line that closes the sheet and opens AI providers; Gemini Nano not on this phone is a dimmed, disabled row; Download first shows a detail and the row note — every row does what it says — cost if wrong: one extra tap to add a key.
- the twelve look names are copied into auto_edit_look_* with the editor's words — feature:autoedit cannot read the editor's resources — cost if wrong: two copies to keep in step.
- Thinking shows the time so far through a Clock parameter and a one-second ticker — the spec shows the time; the clock keeps it testable — cost if wrong: none seen.
- the nav host opens AI providers from Auto Edit only while Auto Edit is on top (openAiProvidersFromAutoEdit), as the editor does; Task 16 adds the Gemini focus — two taps open one page (app test RED→GREEN) — cost if wrong: none seen.
- the AI row appears only once the engines are known — a row before that would open an empty sheet — cost if wrong: the row appears a moment after the others.
- the screen stays awake while Looking or Working as well as while playing — the work runs while the person watches and a sleeping phone would stop it — cost if wrong: a little battery.
- Result's Try again, Change settings and Report sit below Edit and Export in one column, and Ratio and Music are stacked rows rather than side by side — narrow phones and long translations — cost if wrong: a layout that differs from the spec's sketch.
- Music None stays offered for Music Sync — the style is only an instruction to the AI and the person may still want silence — cost if wrong: a style without music.
- the Result's chosen line joins its parts with auto_edit_summary ("%1$s · %2$s"), and Setup's summary is "clips · length" in the spec's order, reusing auto_edit_summary and auto_edit_summary_left_out — no new joiner strings — cost if wrong: none seen.
- tests beyond the brief — ten more screen tests (clip pictures, system Back, consent text, the report's subject, a result without an AI, and others), two VM tests and the app navigation test — each pins a behaviour the screen has — cost if wrong: longer test runs.
- the 25 strings only the old rule-based screens used were removed in all three languages after a grep showed no other use — cost if wrong: none, they had no reader.
- a mutation run over the screens (30 mutants: Back, consent, failures, Make, the sheets, the Result's notes and buttons, the report) caught 28; the two it missed (the music sheet's check mark and a phone song kept at its top) got theMusicSheetMarksWhatIsChosenAndKeepsAPhoneSong, watched failing against both mutants, then passing — cost if wrong: none.

### Task 15 — Remove the old planner

- P9 as given — Scoring and Footage stay for TemplateBuilder; only their use by the old planner goes.
- PlannerFixtures.kt is kept as PlanFixtures.kt without the planner's request and plan helpers, not deleted — EditBuilderTest, TemplateBuilderTest and WindowPickerTest use its clips, photos, samples and music — cost if wrong: one test file under a new name.
- Scoring's style-based constructor goes with the planner, its only user; templates use the explicit motion target and sound weight — cost if wrong: none.
- Step 3's grep cannot print nothing: `Intensity` still matches the editor's Effects and Filters sliders, labelled "Intensity", in their UI tests; every planner name is gone — cost if wrong: none.
- StylesTest pins all eleven tracks in order (not only Gaming's) and keeps the title looks' validity and fonts in stylesKeepTheirTracksAndTitleLooks — a trim must not change them — cost if wrong: none.
- PlanStylingTest passed before the change, as the plan expects (it moves tests to direct calls); the old tests' planner-only checks (Minimal photos without motion, Minimal and Memories keeping colours, each style's filter, the intensity zooms by name) went with grade(), effects() and the planner — cost if wrong: none, the AI edit's builder has its own tests.
- the core:media device test reads its fixed answer against really analysed clips (the checker drops clips without analysis) and checks two moments, Open Road, both clips used and a sound lane before it exports — cost if wrong: none.
- two KDoc lines that described the AI path by "the old planner" now stand on their own — cost if wrong: none.

### Task 16 — The gate before the gallery, and the entry points

- FakeAutoEditAvailability's state may start null, not yet known, so its engines give nothing until a test sets them — the brief's view model test needs an availability that has not answered; every other use is unchanged — cost if wrong: none.
- AutoEditStartViewModel shares the availability eagerly (null first) — the gate lives a moment, and each gate asks once — cost if wrong: none.
- the gate sets its dialog window's dim to 0 (AutoEditStart, tested inside a Dialog: theDialogThatHoldsTheGateAddsNoDimOfItsOwn) — a navigation dialog dims behind it by default, so Home or AI Studio would dim while the AIs are found, and the sheet's scrim would stack on that dim, darker than every other sheet — cost if wrong: one line, and a darker gate.
- onPick runs once through a saved flag and rememberUpdatedState — once across later answers and configuration changes (withAiItPicksOnce) — cost if wrong: none.
- the gate's onClose is closeAutoEditStart (popBackStack<AutoEditStartRoute>(inclusive = true)), not a bare popBackStack — Close then a tap outside, or two Closes, would pop the screen under the gate too (AI Studio to Home, or Home itself); test closingTheGateTwiceLeavesOnlyIt — cost if wrong: none.
- openAutoEditGallery and openAiProvidersForAutoEdit act only while the gate is on top — a second call would push a second gallery; their popUpTo of the gate is kept as the brief has it, though Navigation pops a dialog itself when a screen opens over it (the two mutants that drop it are equivalent) — cost if wrong: none.
- navigateToGallery gains a trailing NavOptionsBuilder (feature/gallery), default empty — the brief's navigateToGallery(AUTO_EDIT) { popUpTo … } needs one; other callers are unchanged — cost if wrong: none.
- every Home quick tool goes through openQuickTool, guarded to Home, so Trim, Speed and Compress also open one gallery however fast the taps (aQuickToolTappedTwiceOpensOneGallery, beyond the brief) — the brief guards both entry points — cost if wrong: none.
- QuickToolsTest runs under Robolectric for its stub nav host; its three earlier tests run there too — cost if wrong: slower tests.
- AiProvidersContent takes focus as the provider's name and finds it among its rows; it scrolls once, from an effect that starts only when the list is first drawn (the real page starts with no rows), guarded by a saved flag; tests at w360dp-h640dp: focusOnGeminiScrollsToIt (rows arriving after the first draw), theFocusScrollsOnlyOnce and anUnknownFocusIsIgnored — cost if wrong: none.
- the nav host's AI Studio key lambda (Auto Edit to the gate, others to AI providers) is not unit tested, needing the real nav host; openAutoEditStartFromAiStudio and openAiProvidersFromAiStudio are, and requiresApiPassesItsFeature pins the feature it gets — cost if wrong: an untested one-line if.
- tests beyond the brief: geminiNanoStillToDownloadIsAiToo, theDialogThatHoldsTheGateAddsNoDimOfItsOwn, autoEditWaitingForAKeyOpensTheGateToo, closingTheGateTwiceLeavesOnlyIt, aQuickToolTappedTwiceOpensOneGallery, theFocusScrollsOnlyOnce, anUnknownFocusIsIgnored; connectGeminiInAutoEditOpensOneAiProvidersPage now checks the Gemini focus; requiresApiPassesItsFeature also taps Auto captions — cost if wrong: none.
- the app's device test withoutAKeyAutoEditAsksForAi goes Home › Auto Edit › Connect Gemini (Gemini's Enter key shown), Back to Home, then finds AI Studio's Auto Edit row reading Requires API by scrolling the list; Flows.kt is unchanged (the template flow's auto_edit_edit stays); it is compiled here and runs in CI at Task 17 — cost if wrong: a CI fix.
- mutation run, 21 mutants of the gate, the focus, the nav host and AI Studio: 19 caught; the 2 missed drop the popUpTo of the gate when the gallery or AI providers opens, equivalent because Navigation pops a dialog itself when a screen opens over it — cost if wrong: none.
- the brief missed NavigationTest, which runs the real app graph under Robolectric: Home's Auto Edit there now meets the gate, and with no key and no Gemini Nano it asks for AI. The AutoEditAvailability binding moves into its own Hilt module, AutoEditAvailabilityModule (as ExportControllerModule is kept apart for ExportServiceTest), so NavigationTest uninstalls it and binds FakeAutoEditAvailability: autoEditGoesThroughTheGalleryAndBackReturnsToThePicks runs with Gemini, and the new autoEditWithoutAiAsksForItAndConnectGeminiOpensGeminisKey without AI (RED: unresolved module; GREEN 16/0 twice) — cost if wrong: none; production behaviour is unchanged.
- AI Studio's rows never load under Robolectric (the engines' states wait on Play services), so its gate path is checked on the device instead: withoutAKeyAutoEditAsksForAi now also taps AI Studio's Auto Edit row (the gate, then Close back to AI Studio) and Image generation (AI providers). This replaces the earlier "nav host's AI Studio key lambda is not unit tested" line: both branches are now checked on the device in CI. Two Robolectric drafts of these, written first, timed out waiting for the list and were removed; while they hung, settingsOpensAiProviders failed in the same run and passed in both runs without them — cost if wrong: a CI fix.
- mutation run on the real nav host's gate wiring (Connect Gemini closing the gate, Home's Auto Edit straight to the gallery, a pick going nowhere): 3 of 3 caught by NavigationTest — cost if wrong: none.

### Task 17 — Docs, 1.1.0, verification and release

- the listing's Auto Edit bullet became two lines: the AI line the test reads ("• Auto Edit made by AI: Gemini with your own key, or Gemini Nano where your phone supports it, …"), then "• Describe the video you want …" for the choices, that the result is an ordinary editable project and that templates work without AI; the on-phone and cloud bullets each gained a clause for Gemini Nano and Gemini — the brief's one line can't also say what the person chooses and what is sent, and the test counts only lines that start "• Auto Edit" — cost if wrong: a longer listing (2,777, 3,204 and 3,145 of Play's 4,000 characters in en-US, ms and id).
- the 1.1.0 notes say that only small pictures and the clips' sound go to Gemini after the person allows it, that Gemini Nano sends nothing, and that without AI Auto Edit offers Connect Gemini (426, 482 and 488 of 500 characters), using the app's own Connect Gemini labels in ms and id — people updating from 1.0.0 lose the rule-based Auto Edit, so the notes must say what replaces it and what it sends — cost if wrong: none.
- the privacy policy keeps "version 1.0.0 and later" and gains Auto Edit's working files (pictures and sound deleted when the request ends; answers swept at start-up after a day), a permissions row for AICore's BIND_SERVICE, a paragraph on Gemini Nano, Auto Edit's own consent, the Gemini row's Auto Edit inputs and a never-sent paragraph — one policy covers every version, and §5.5's never-sent list belongs where people read what is sent — cost if wrong: none.
- the AICore permission and query are described by their purpose and origin (ML Kit's GenAI Prompt API, genai-prompt 1.0.0; checked in the preview APK's manifest), never by a protection level — nothing we read states its level, and the Console asks only what a permission is for — cost if wrong: none.
- Data safety's cloud bullet adds Auto Edit with Gemini and declares "photos and videos" — Auto Edit's pictures are taken from videos, and Play's category is "Photos and videos" — cost if wrong: a declaration broader than needed for people who never use Auto Edit with Gemini, which Play allows.
- README's "What Gemini gets" names the numbers in the code (240 pictures in 384 pixels, JPEG 70; mono 16 kHz AAC at 24 kbit/s, 30 minutes in all; Nano 40 pictures in 256 pixels), checked in PicturePlan, DefaultEditRunner, RunInputWriter, ClipSoundWriter and SoundPlan — a document that promises a limit the code doesn't keep is a false promise — cost if wrong: none.
- the decisions file is generated from the plan's P-table, the ledger's pre-flight rows and every Task N Ruling line, then the CI figures, the final review and the deferred minors are added after CI and the review — the ledger is git-ignored and deleted at the end, so the decisions file is where these calls survive — cost if wrong: none.
- the CI figures come from two FfDiag lines added to device tests: AutoEditInputsDeviceTest's three 384-pixel pictures of the 640×480 texture video (bytes and milliseconds), and AutoEditSoundDeviceTest's run, whose request body EditRequestBody sizes exactly (with the real prompt from EditPrompt.build) beside the time to prepare its inputs — the plan names AutoEditInputsDeviceTest alone, but core:media can't see core:ai's request body (Task 8 put the run's inputs in core:ai), and CI keeps only warnings from logcat, so the runner's own Info lines never reach the job log; the lines carry counts, bytes and milliseconds only — cost if wrong: none.
- AutoEditInputsDeviceTest reads the pictures' orientation as ExifInterface reports a missing tag (ORIENTATION_UNDEFINED, 0) instead of expecting null — ExifInterface 1.4.2 adds Orientation, ImageWidth and ImageLength of 0 to every file it reads that lacks them (addDefaultValuesForCompatibility, read in the cached library's bytecode), so null could never pass on any phone; the APP1 count still proves the pictures carry no EXIF or XMP — cost if wrong: none.
- portraitVideoPictureIsUpright checks the two-colour picture's upright shape (3:4 within a pixel, 320 to 384 pixels tall) instead of exactly 240×320, and the code stays — API 27 and later's getScaledFrameAtTime fills the 384 square with a small frame (288×384 on API 34), while API 26 takes the frame as it is and fitAndRotate never enlarges; only videos under 384 pixels are affected, whose pictures grow by a few KB on API 27 and later with nothing new for the AI to see, and FrameSampler is shared with analysis and the face finder, so changing it at the end of the phase costs more than it saves — cost if wrong: small videos' pictures are a few KB larger than needed.
- the sound test's bound is both AAC files' priming and last-frame padding (under three 1,024-sample frames at 44.1 kHz plus under three 64 ms frames at 16 kHz: 261,659 µs) instead of the 16 kHz file's alone, and ClipSoundWriter stays — 240 ms is 35 whole 16 kHz frames, which is what 2,048-sample priming in both files gives (arithmetic, not measured), so API 36's decoder hands over the tone's own priming that API 34's did not; the prompt only labels the file "[clip N · sound]" for the keep-or-mute choice, and a start some 0.1 to 0.2 s late is finer than the AI's sense of time — cost if wrong: on API 36 phones the AI hears each clip's sound up to about 0.2 s late, so a segment it starts at a word could begin a moment into it.
- media-tests.sh also prints a failed class's TestRunner and ActivityManager lines, and ReverseDeviceTest gets no retry and no change — Phase 8A touched nothing on the reverse path (MediaCodecReverser has its own AAC encoder and idle guards; TestMedia uses none of the AAC writers), so the next run shows whether the hang comes back, now with the test that was running named; a retry on a timeout would hide a real hang — cost if wrong: one more CI run if it hangs again.

## CI on emulators

The device tests ran in GitHub Actions on emulators at API 26, 34 and 36. Their timings are
emulator timings, not phone timings.

### Run 101 (03bb224, the release commit)

- build and release-checks passed. The device tests failed on all three emulators, each time in
  tests this phase added, and each time on a wrong expectation in the test, not in the app:
  - `AutoEditInputsDeviceTest` (API 26, 34 and 36): ExifInterface reports a missing Orientation
    tag as 0, never as null. The test now reads it as undefined, and the count of APP1 segments
    still proves the pictures carry no EXIF or XMP.
  - `portraitVideoPictureIsUpright` (API 34 and 36): from API 27 the phone's frame reader fills
    the 384-pixel square with a small frame (a 240×320 frame came back as 288×384), while API 26
    keeps its size. The test now checks the upright 3:4 shape inside the square.
  - `soundIsEncodedAsAdtsAndDecodesBackToTheRightLength` (API 36): the 2 s tone came back 240 ms
    long against a 192 ms bound, because API 36's decoder also hands over the tone's own encoder
    priming. The bound now covers both files' priming and padding (261,659 µs).
- On API 34, Play services' module loader ended the first run of `withoutAKeyAutoEditAsksForAi`
  inside the app's process ("Module config changed, forcing restart due to module
  mlkit_subject_segmentation"). It passed when run once more, as Phase 7's rule allows.
- On API 26, `ReverseDeviceTest`, which this phase did not touch, reached the script's 20-minute
  limit with no result, and its last 300 log lines were all the Google app's speech errors. The
  script now also prints a failed class's test and process lines.

### Run 102 (c239bed)

- build, the device tests on API 26, 34 and 36, and release-checks all passed, with no class run
  again. `AutoEditDeviceTest`, `AutoEditInputsDeviceTest`, `AutoEditSoundDeviceTest` and
  `NanoDeviceTest` passed on all three, as did `withoutAKeyAutoEditAsksForAi` (6.5, 11.9 and
  11.8 s) and `ReverseDeviceTest`.
- `preview-latest` held only `FRAMEFLOW-Studio-1.1.0-build102.apk` (6,809,014 bytes), and run 102
  was the only run kept.

### Run 103 (648fe94, after the final review's fixes)

- build, the device tests on API 26, 34 and 36, and release-checks all passed, with no class run
  again. `AutoEditDeviceTest`, `AutoEditInputsDeviceTest`, `AutoEditSoundDeviceTest`,
  `NanoDeviceTest` and `ReverseDeviceTest` passed on all three, as did
  `withoutAKeyAutoEditAsksForAi` (10.3, 8.7 and 9.5 s).
- `preview-latest` held only `FRAMEFLOW-Studio-1.1.0-build103.apk` (6,826,142 bytes), and run 103
  was the only run kept.

### Measurements (emulator figures)

| | API 26 | API 34 | API 36 |
|---|---|---|---|
| Three 384-pixel pictures of the 640×480 noise texture | 86,091 B (largest 30,006 B) in 535 ms | 88,201 B (30,714 B) in 320 ms | 86,855 B (30,280 B) in 313 ms |
| A request with one 64×48 photo and 2 s of sound | 17,293 B (picture 305 B, sound 6,369 B), prepared in 128 ms | 17,661 B (779 B, 6,170 B) in 325 ms | 18,721 B (779 B, 6,966 B) in 302 ms |
| Phase 5A's analysis of 10 s of footage | 6,539 ms | 5,478 ms | 9,552 ms |

Without the pictures and the sound, the prompt, the answer's schema and the JSON around them come
to 8,393 bytes on all three.

What the figures mean, by arithmetic rather than measurement:
- Noise is JPEG's worst case. At about 30 KB a picture, 240 pictures are about 7.2 MB, or about
  9.6 MB if every picture were square.
- The sound came to 2.8 to 3.1 KB a second, so 30 minutes is 5.0 to 5.6 MB.
- Base64 adds a third. The worst case is therefore about 17 MB on the wire, and about 20 MB if
  every picture were square noise. At that size the client's 20,000,000-byte cap refuses the
  request before anything is sent, and the person sees "The file is too large for Google Gemini".
  Phone footage at 16:9 with ordinary detail stays far below that.

## Final review

One fresh review of the whole branch (ec7cc06..0feb544), read-only, in five passes. The most
capable reviewer model was unavailable (it was refused for want of usage credits before it read
anything), so the review ran on the next most capable one. Its verdict was "with fixes": nothing
Critical, 4 Important issues and 12 Minor ones, 4 rulings it would overturn, and 6 questions it
declined to judge.

Every Important issue was fixed in one pass, and so were two Minor ones re-graded Important by
their effect on the person. Each fix has a test that failed first, and the whole suite passed
after each fix.

### Fixed

- **A request Google got could go uncounted** (Important 1). When Cancel, a timeout or a dropped
  connection came before the answer, the request didn't count against the monthly limit, and
  "Already sent" showed from the first byte. An Auto Edit request now counts once its last byte
  has gone to the connection. A refusal takes it back, a request cut off on the way never counts,
  and "Already sent" shows only once all of it has gone. Tests that failed first:
  `CloudHttpTest.aRequestCountedWhenSentIsCountedWhenItsAnswerTimesOut` and
  `aRequestCountedWhenSentIsCountedWhenCancelledAfterSending`,
  `GeminiEditClientTest.anEditIsCountedOnceSentEvenIfItIsCancelledBeforeTheAnswer`, and
  `AiEditViewModelTest.stagesShowRealCounts` and
  `cancelWhileTheRequestIsStillGoingSaysNothingAboutCounting`.
- **Try again deleted the edit shown before the new one existed** (Important 2). A Try again that
  was stopped, failed or gave nothing usable lost an edit the person had paid for. Try again now
  sets the edit aside until the new one is built. A stopped Try again goes back to it, and one
  that fails offers **Back to your edit**, even after the app was closed. Tests that failed first:
  six `AiEditViewModelTest` tests (`aTryAgainThatFailsCanGoBackToTheEditItWouldHaveReplaced` and
  the five beside it) and `AiEditScreenTest.anEditTryAgainSetAsideCanBeShownAgain`.
- **One picture's refusal locked Gemini Nano out for good** (Important 3). A refusal now counts as
  the phone's only when no picture has been read yet, as spec §9 says ("found with the first
  picture"). After that, it is that picture's failure. Test that failed first:
  `NanoEditorTest.aRefusalAfterAPictureWasReadIsThatPicturesFailureNotThePhones`.
- **Music that couldn't be made left the parts the AI muted silent** (Important 4). When the music
  fails, every clip's sound now comes back. Test that failed first:
  `EditBuilderTest.musicThatFailedToPrepareGivesBackTheSoundTheAiMutedUnderIt`.
- **A negative seed** (one of the questions the review declined to judge). The Gemini API types
  the seed as int32 and states no range, so a negative seed is very likely accepted. If it were
  refused, though, about half of all Gemini Auto Edits would fail, so it is now ruled a finding.
  The seed is never negative now. Test that failed first:
  `DefaultEditRunnerTest.theSeedIsNeverNegative`.
- **Back on an edit not yet saved discarded it without asking** (Minor 7, re-graded Important).
  The effect is the same as Important 2: a paid edit is lost, here from one edge swipe. Back now
  asks **Discard this edit?** first. Tests that failed first:
  `AiEditViewModelTest.leavingAnUnsavedEditAsksFirst` and
  `leavingWithAnEditTryAgainSetAsideAsksFirst`, and
  `AiEditScreenTest.leavingAnUnsavedEditAsksFirst` and `systemBackOnAnUnsavedEditAsksFirst`.
- **The privacy policy said no metadata is ever sent** (the first half of Minor 12, re-graded
  Important). A policy that misstates what is sent misinforms the person, and Play requires it to
  be accurate. It now lists what Auto Edit sends about each clip and about the person's music.
  Tests that failed first: `PrivacyPolicyTest.whatAutoEditSendsAboutEachClipIsListed` and
  `nothingAutoEditSendsIsCalledNeverSent`.

The whole suite passed after the last fix: 3,226 unit tests in 353 files with none failing, and build-logic's 8. The suite run after the fifth fix had failed
once, in `NavigationTest.settingsOpensAiProviders`. That was a race in the test, not a fault in the
app (see the rulings below).

### Rulings on the review

Each ruling comes with what it costs if it proves wrong.

- **The reviewer model.** The review ran on the next most capable model, because the most capable
  one was unavailable. Cost if wrong: a finding the other model would have caught is missed.
- **`maxLength` in the answer's schema stays.** The Gemini API's own discovery document says not
  every JSON Schema feature is supported, and its list of supported keywords leaves out
  `maxLength`, so the keyword is accepted but not enforced. The checker cuts texts to 40
  characters and the summary to 200 itself (rule 8). Cost if wrong: every Gemini Make is refused
  with 400 until the keyword is removed. One real request will show which it is.
- **`maxOutputTokens` of 32,768 stays.** The runner already sends the smaller of 32,768 and the
  model's own output limit. Cost if wrong: an answer cut off at the cap reads as unusable.
- **`responseJsonSchema` stays,** although the discovery document now marks it deprecated in
  favour of `responseFormat`. Deprecated is not removed, and neither field can be tried here
  without a key. Temperature is ignored on Gemini 3.6 Flash and newer, so a Try again differs
  through its new seed and the previous summary in the prompt. Cost if wrong: a later removal of
  the field breaks Make. Move to `responseFormat` once it can be tried with a real key.
- **The quality of the AI's edits, and the prompt's wording, stay unjudged.** Only real models on
  real phones can judge them. Before Play, try a few real edits with a key, and one with Gemini
  Nano. Cost if wrong: edits that are poor although every check passes.
- **A request whose connection dropped after the upload is taken as billed,** as the app already
  tells the person. Cost if wrong: the person's own limit is reached one request early after a
  Cancel or a timeout, and "Google still counts the request" overstates it.
- **AICore's download policy stays.** The app shows AICore's own progress, and Cancel works
  throughout. When the system holds the download back (for Wi-Fi or charging), the step can sit
  at 0%. Cost if wrong: a person waits on a download they can't speed up.
- **The 180-second read timeout stays,** as the spec fixes it. With Important 1 fixed, a request
  that times out is counted. Once a real request has been timed, streaming or a thinking budget
  is recommended. Cost if wrong: the largest requests time out after Google has billed them.
- **The reviewer read test code, the fakes, the README and this file only where a finding needed
  them.** They were written against each task's interfaces, and the whole suite is green. The AI
  paths are exercised only by fakes and a mock server, which is why one real request is
  recommended. Cost if wrong: a fake that differs from the real engine hides a bug that only a
  phone shows.
- **Task 12's "Nano is asked once each time availability is collected" stays,** although the
  review would overturn it. Its two effects (the gate waits for every engine check, and Setup
  keeps offering a Nano that just failed) are deferred minors below, and the fix to Important 3
  keeps a single odd picture from removing Nano. Cost if wrong: a slower gate, and a Make that
  fails again at once.
- **An Auto Edit request counts once its last byte has gone to the connection and been flushed,**
  not when the answer is read. A connection that drops in that very instant, or a Cancel within
  microseconds of the last byte, can count a request Google never got. That errs toward the
  person's monthly limit, which protects their money. Cost if wrong: one request too many in a
  month's count, in a rare case.
- **A Try again stopped from Back's "Stop the AI edit?" goes back to the edit it would have
  replaced,** instead of leaving the screen, and Change settings drops the edit set aside, as it
  drops a result that is shown. Nothing paid for is lost without a second Back that asks "Discard
  this edit?". Cost if wrong: leaving after a stopped Try again takes one more Back.
- **Spec §5.5's "never sent: … metadata" means the file's own details** (location, device, dates
  and the other tags in the file), not the facts §5.3 sends. The privacy policy now lists those
  facts. Cost if wrong: none to the person, since the spec's sentence stays as written.
- **`NavigationTest.settingsOpensAiProviders` raced the screen.** Settings › AI providers draws its
  rows only after the providers' settings are read from storage, off the main thread, and the
  test's wait for idle doesn't cover that. Delaying that read by 1.5 s made the test fail the same
  way. It now waits up to 5 s for the rows, as the same file already does for other data read off
  the main thread, and it passes with the delay in place. Cost if wrong: none for the app; a read
  that never comes still fails the test after 5 s.

- **A failed local build was a stale compiler cache, not the code.** The final check's first build
  failed inside Kotlin's incremental compilation of the Auto Edit module's release build (the
  compiler's classpath diff named `core.common.Clock`, which hasn't changed since run 102), while
  the debug build of the same sources compiled and passed every test. Run alone, the compile
  passed, and the whole build passed when run again. No code changed, and CI builds from clean.
  Cost if wrong: CI's build fails the same way and shows it.

The review would also have overturned three rulings, and the fixes did so. These rulings no
longer hold:
- Task 13's "a new run drops the previous answer" (fixed by Important 2).
- Task 13's "the clips keep their sound and the person is told", which was true only when every
  segment was muted (fixed by Important 4).
- The plan's "REFUSES_PICTURES on any picture: remember" in Task 11 (fixed by Important 3).

The fix to Important 1 also changed Task 13's ruling that `sent` turns true at the first Sending
stage: it now turns true once the whole request has gone.

### Deferred minors

These are left for later, each as the review found it:
1. **TooLarge offers a Try again that fails the same way.** After the whole preparing step, it
   says "The file is too large for Google Gemini API" and offers a Try again that prepares the
   same inputs. The §5.4 picture budget isn't enforced while preparing. Nothing is sent or
   counted, and reaching it needs pictures that are all square and noise-like, plus 30 minutes of
   sound.
2. **The gate waits for every on-phone engine check,** though only Nano matters, and draws nothing
   meanwhile. The checks are speech languages, a text-to-speech engine (opened with a 15 s
   timeout, on every visit) and Play services modules.
3. **Change settings still offers Nano after a Nano failure** in the same visit, so Make fails
   again at once.
4. **Gemini prepares every picture and the sound before it finds out the phone is offline.**
5. **The "N clips weren't used" note ignores clips the length trim dropped.**
6. **`cut()` can end an edit on a photo shown for 0.4–0.8 s,** while spec rule 3 says 0.8–6 s.
7. **Some file work runs on the main thread.** The runner creates and deletes run folders (240 or
   more files, also on Cancel) and saves the answer there, and the view model reads and deletes
   answers there.
8. **The template screen's Looking note still describes the old planner.**
9. **Two Gemini Nano messages are wrong.** The battery-quota error reads as "busy, try again in a
   moment", though the quota can last hours, and the picture refusal says "Gemini Nano isn't on
   this phone".
10. **A key with no Gemini model that can make edits gets the wrong message.** The person sees "an
    answer FRAMEFLOW couldn't read" and a Try again.
11. **The Generative AI item in `docs/play-release.md` leaves out Auto Edit.** It doesn't name Auto
    Edit's AI-written title, texts and summary, or its Report button.

## After the merge: layered previews

### What went wrong

In CI run 104, on main after the merge, a template's layered preview ended the test process with
a native crash on API 34. The same code had passed in runs 102 and 103. Media3 1.11.1's source
shows why, and two new device tests showed it on the emulators (run 105):

- A layered preview has no video pre-warming: Phase 4A turned it off, as a layer otherwise stopped
  at its first change of clip. Without it, Media3 lets the shared picture graph go with the first
  sequence's video renderer whenever a composition player lets its sequences go: when the player
  is released, and when it is given another composition.
- When the player was released, later sequences' decoders were still writing into the graph's
  surfaces. A decoder then failed ("BufferQueue has been abandoned", then "Codec reported err
  0xe/14 … while in state 6/STARTED"). In run 104, the player's own thread then crashed while it
  copied into one of that decoder's input buffers, which ended the process.
- Media3 never makes the picture graph again, so a layered preview given a second composition
  failed. In the editor, the first edit of a project with a transition put "This phone can't
  preview these layers together" on the stage, though the phone could. This was so from Phase 4A
  to 1.1.0.

Media3's source on its main branch (31 December 2026) lets the graph go the same way, so a newer
Media3 would not fix it.

### Rulings

Each ruling comes with what it costs if it proves wrong.

- **A preview player is stopped before it is released.** Stopping releases every decoder while
  the picture graph is still there, so none is left writing into it. Cost if wrong: the crash of
  run 104 can still come when a layered preview goes; the device test of a release while playing
  is there to show it.
- **Each layered composition gets a new player,** as a change of shape already did. A one-layer
  preview keeps its player. Cost if wrong: each edit of a project with layers builds a new player
  and picture graph, so the edited preview shows a moment later, and two players exist for a
  moment.
- **A new player keeps the play intent of the one it replaces.** An edit that comes while a layered
  preview plays gives it a new player, which plays on from the playhead, as a kept player does.
  Cost if wrong: none beyond a kept player's: where a kept one-layer player plays on after an
  edit, a new one does too.
- **`ReverseDeviceTest` fails a test that runs over 90 s, after logging where each thread is.** On
  API 26, a test of the class ran into the script's 20-minute limit in runs 101 and 106, and its
  process logged nothing meanwhile. Why is not known yet; the next hang will show where it waits.
  A reverse there takes 1 to 6 s. Cost if wrong: a reverse slower than 90 s on a slow emulator
  fails a test that would have passed.
- **The fix goes into main after run 107, whose two failures on API 36 came from the emulator.**
  The owner asked for everything in main and the newest release. Every test of the preview passed
  on the three emulators, API 26 and 34 passed whole, and the editor's memory measured as before.
  Cost if wrong: if the memory the rotation test takes comes from the app, a phone short of memory
  closes other apps when the editor turns, as it did before this fix; main's own run tests it
  again.

### CI

#### Run 104 (main 4e0bdc5, the merge)

- build, the device tests on API 26 and 36, and release-checks passed. On API 34,
  `TemplateDeviceTest#firstVideoTemplateFilledWithTheClipsOpensInTheEditor` ended with "Fatal
  signal 11 (SIGSEGV)" in the composition player's thread, while it copied into a decoder's input
  buffer. Within 0.1 s before it, the template's layered preview was released, a
  SurfaceTexture's queue reported "BufferQueue has been abandoned", and a decoder reported "Codec
  reported err 0xe/14 … while in state 6/STARTED".
- `preview-latest` held only `FRAMEFLOW-Studio-1.1.0-build104.apk` (6,826,142 bytes).

#### Run 105 (dd1078c, two preview tests before the fix)

- `aLayeredPreviewReleasedWhilePlayingLeavesNoDecoderOnAGoneSurface` failed on API 34 and 36,
  with the lines that came before run 104's crash ("dequeueBuffer: BufferQueue has been
  abandoned", "Codec reported err 0xe/14 … while in state 6/STARTED", then "cancelBuffer:
  BufferQueue has been abandoned" six times). It passed on API 26.
- `aLayeredPreviewPlaysAnEditOfItsComposition` failed on API 26, 34 and 36: "The preview failed
  while waiting for ready after the edit".
- The other 41 core:media and core:ai classes and the app tests passed on all three, with no
  class run again.

#### Run 106 (96a9087, the fix, and a third test)

- `aLayeredPreviewReleasedWhilePlayingLeavesNoDecoderOnAGoneSurface` and
  `aLayeredPreviewPlaysAnEditOfItsComposition` passed on API 26, 34 and 36.
- `aLayeredPreviewEditedWhilePlayingPlaysOn` failed on all three, as it should before its fix:
  "The preview was not playing after the edit within 10 s: PreviewState(isPlaying=false,
  positionUs=320000, durationUs=3700000, ready=true, failed=false, layered=true)" on API 26, with
  positionUs 354000 on API 34 and 334000 on API 36. The new player was ready at the playhead, and
  paused.
- Two classes failed for reasons outside the preview. On API 26,
  `ReverseDeviceTest#sidewaysSourceKeepsItsOrientation` started at 10:21:38 and was still running
  when the script's 20-minute limit ended the class, as a test of the class did in run 101. On
  API 36, Google Play services ended `NanoDeviceTest`'s process both times it ran ("Module config
  changed, forcing restart").
- The other 40 classes on API 26 and 36, and 41 on API 34, passed, and so did the 18 app tests on
  each. On API 36, Play services also ended the process of
  `AiStudioDeviceTest#everyFeatureShowsAStatusAndAnAvailableOneOpens`, which passed when run once
  more.

#### Run 107 (7a39b09, play intent and the reverse test's limit)

- The three tests of a layered preview passed on API 26, 34 and 36, and so did
  `ReverseDeviceTest`, none of whose tests came near its 90 s limit.
- API 26 and 34 passed whole: 42 classes and 18 app tests each.
- On API 36, Google Play services again ended `NanoDeviceTest`'s process both times it ran
  ("Module config changed, forcing restart due to module vision.face", then
  "mlkit_subject_segmentation"), as in run 106. It passed in runs 101 to 105.
- On API 36, the app tests stopped after 13 of 18. At 11:28:36, during
  `VideoProjectDeviceTest#aRealRotationKeepsTheProject`, the low-memory killer ended
  `androidx.test.services` ("min watermark is breached even after kill"), and the test
  orchestrator, which starts each test through it, crashed. The five tests after it did not run.
  Play services had already ended `AiStudioDeviceTest`'s process; the script runs such a test
  once more only when Play services explains every failure, and the crash it did not explain.
- That rotation test has made the low-memory killer end other processes on API 36 since run 100:
  4, 6, 6, 9 and 7 of them in runs 100, 102, 105, 106 and 107, before the fix as after it. Run 107
  is the first in which it reached processes as important as the keyboard and the test services
  (oom_score_adj 200). The editor's memory test measured as before: 211,603 to 212,311 kB over its
  five opens on API 36, against 211,921 to 212,399 kB in run 106.

#### Run 108 (main 61d8739, the fix merged)

- Every job passed. On API 26, 34 and 36, the 42 classes and the 18 app tests passed, and none ran
  a second time. `TemplateDeviceTest#firstVideoTemplateFilledWithTheClipsOpensInTheEditor`, whose
  process crashed on API 34 in run 104, passed on all three.
- `preview-latest` holds only `FRAMEFLOW-Studio-1.1.0-build108.apk` (6,809,758 bytes), built from
  61d8739 and signed with the same key as build 104.
- On API 36, the low-memory killer ended other processes 39 times during the app tests, this time
  during other tests (17 times during `AiStudioDeviceTest`, none during the rotation test), and
  never the test services. The editor's memory test measured 206,004 to 206,905 kB over its five
  opens there.
