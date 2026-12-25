# FRAMEFLOW Studio — Phase 6 Part A decisions

Decisions taken while building Part A of Phase 6 (AI on this phone, 0.6.0) where the
plan was silent, unclear or wrong, each with what it costs if it proves wrong; then the final review
and the minor issues left for later. The [design](../specs/2026-12-24-frameflow-phase6-design.md)
and the [plan](2026-12-24-frameflow-phase6a.md) remain the authority; this file records how they
were applied, and the design's section 19 ("As built") summarises what changed. Later phases should
read it before changing the code these decisions touch.

## Delivery

- Phase 6 is built in two parts, as the design's section 17 says: Part A (0.6.0) runs every AI tool on the phone, and Part B (0.6.1) adds the cloud providers. The owner said "Phase 6 selesai berikan apk priview terbaru, then nanti I say lanjut baru lanjut", so Part B follows Part A without a stop, and the preview APK is handed over when both parts are done; Phase 7 waits for "lanjut" — if wrong, the owner tries 0.6.0 later than they could have.
- The owner opted out of design questions ("Gabungkan ke main, Dan lanjut kan sampai phase terakhir"), so every open point in the design and plan was settled as a ruling below.
- 0.6.0 was published as the preview-latest release by CI run 76 (FRAMEFLOW-Studio-0.6.0-build76.apk, 6,526,436 bytes, the only asset; one release and one run kept).

## Rulings, task by task

### Task 1 — Four statuses, places and providers in AI Studio

- AiStatusTest stays at its existing path core/model/src/test/.../core/model/AiStatusTest.kt, not the brief's .../model/ai/ — it is the file being replaced; moving it only churns — cost if wrong: none.
- the new legend line ends with a full stop ("Built, but this phone can't run it.") like the other three legend lines — consistent copy — cost if wrong: one string.
- legend tag column widened 124→140 dp so "Not on this phone" lines up; screen tests scroll rows into view first because rows gained a place line — layout only — cost if wrong: none.
- " · <provider>" is joined in code; the provider name is a brand and is not translated — cost if wrong: a format string later.

### Task 2 — Cut-out and retouch in the photo model; picture swaps; file rules

- PhotoEdit lives in PhotoEdit.kt (the brief said Photo.kt); usesAsset/withoutUnused went to DocumentOps.kt and swapOverlayPicture to OverlayEdits.kt, next to the edits they belong with — file placement only — cost if wrong: none.
- swapOverlayPicture also drops the old picture when nothing uses it, like swapLayerPicture — the brief said only "everything is kept except the asset"; dropping unused media is the rule for every swap — cost if wrong: one stale asset entry per swap.
- usesAsset counts the base photo only in a photo project, so replacing a video project's first photo clip still drops that photo as before — keeps ReplaceEdits behaviour — cost if wrong: none.

### Task 3 — The `core:ai` module, its engine interfaces and fakes

- no AndroidManifest.xml for core:ai — no other core library module has one and AGP needs none — cost if wrong: one empty file.
- core:ai's tests do not depend on core:testing (pre-flight ruling held): no test here needs its fakes, and core:testing pulls in core:data's database and settings — cost if wrong: one Gradle line later.
- the Hilt module is named AiBindingsModule (abstract, empty for now), like MediaBindingsModule; VoiceRequest gained isValid (1..2000 chars after trim, rates 0.5–2) so Task 9 and the view models share one rule — cost if wrong: none.
- the new module needed one online Gradle resolve (annotation-jvm 1.7.1 for its KSP classpath); offline builds work after it — environment only — cost if wrong: none.
- an offline build kept failing on a configuration-cache entry stored before the new module's jar was downloaded; deleted .gradle/configuration-cache (a pure cache) — root cause found with --info ("Reusing configuration cache") — cost if wrong: one slower configuration.

### Task 4 — Words into cues; speech items; the 16 kHz resampler

- SpeechItems also listens to a VIDEO asset with sound on an audio lane — that is what Extract audio leaves there (the video clip itself goes to volume 0), so without it extracted speech would get no captions — test extractedVideoSoundIsListenedTo — cost if wrong: captions for a video's extracted sound.
- 'silenced' in SpeechItems follows the render plan: muted main and audio tracks and hidden overlay lanes are skipped, and clips are cut at the project's end (nothing after it is listened to) — tests silencedOrReversedClipsAreSkipped, soundPastTheEndIsNotListenedTo — cost if wrong: none, matches what plays.
- CaptionCues sorts words, trims each to Srt.MAX_CUE_CHARS, never starts two cues at the same instant, and a cue's end is the latest of its words; extra tests aShorterPauseKeepsTheCue, atMostTheCuesAFileHolds; TranscriptTest gained noWordsNoParagraphs; MonoResamplerTest gained lowerRatesAreRaised (8 kHz) and odd 777-sample pieces — cost if wrong: none.
- MonoResampler is polyphase (phases = 16000/gcd(rate,16000), at most 1024, rounded to the nearest phase beyond that), each phase normalised to unit DC gain, rates 4–384 kHz and 1–8 channels; a throwaway timing probe (not committed) gave 120 s of 44.1 kHz stereo in ~0.45 s on the build machine — cost if wrong: slower captions on very odd sample rates only.

### Task 5 — The smart-crop path and framing edits

- the smart-crop centre is clamped to [1 − D/2, D/2] AND to LayerPlacement's [−0.5, 1.5] — for 16:9 into 9:16 (D = 3.16) the picture-edge bound −0.58 is not a valid placement, so applyFramings would have skipped it; theWindowNeverLeavesThePicture checks 1 − Dw/2 with a 4:3 picture and the −0.5 bound with 16:9 — cost if wrong: a face at the very edge of a very wide shot sits 8% of the frame off centre.
- a still path (only first and last kept, within START_TOLERANCE of each other) gives one placement at the path's average and no keyframes (test aStillFaceNeedsNoKeyframes), so a still face does not leave two keyframe marks — cost if wrong: none.
- FramingPath guards bad input: non-positive or non-finite aspects give the default placement with followedFaces = false; samples are sorted, negative times dropped, a repeated time keeps its first sample; an axis the picture cannot cover (scale capped at MAX_SCALE) is centred. FacePick allows 1e-4 slack on the 60% share for float rounding. applyFramings skips a framing whose keyframes are invalid as a set, and non-visual clips — cost if wrong: none.

### Task 6 — ML Kit set-up, the module installer and the subject cutter

- cutOut builds the cut-out's MediaAsset directly (like RetrieverFrameStills) instead of probing the file it just wrote — the size, kind and length are known; a probe would re-read the PNG — cost if wrong: a field a probe would fill (none for a PNG) stays default.
- any IOException while writing a mask or cut-out is reported as NO_SPACE, as the brief says — cost if wrong: a rare non-space write error reads as 'not enough space'.
- PlayModules answers SPEECH and VOICES as UNAVAILABLE(NOT_SUPPORTED) (they are not Play services modules; Task 10's DefaultAiEngines asks their own engines), ANALYSIS as READY; a failed areModulesAvailable is UNAVAILABLE(NOT_SUPPORTED); a failed or cancelled install answers DOWNLOADABLE, which the cutter reports as DOWNLOAD_FAILED — cost if wrong: a Play services hiccup shows 'not supported' until the next check.
- the installer and model fakes of SubjectCutterTest are test-local (core:ai tests do not depend on core:testing, per Task 3) — cost if wrong: none; two small classes.
- a new cut-out id is picked again when its file already exists (up to 5 tries, then NO_SPACE), so a mask is never written over — cost if wrong: none in practice; ids are random.
- extra tests anUnreadablePictureFails and aFailedDownloadFails beyond the brief's list — cost if wrong: none.
- core:ai gained androidTest dependencies (runner, core, ext.junit), which the brief's device test needs; media-tests.sh now loops over core:media's classes, then core:ai's, running each module's connectedDebugAndroidTest per class — cost if wrong: the CI device job runs one more class.
- awaitResult stops waiting on cancel but does not cancel the Play services task (Tasks have no cancel); the cutter's .part file is deleted with the final file on cancel or failure, checked after the rename — cost if wrong: a model run finishes in the background after a cancel, its result unused.
- the FACES module is named by a contour-mode FaceDetector client (one module serves every face option) — cost if wrong: none; the module is the same.
- APK 5,958,410 bytes after ML Kit (+299,969; limit 7,755,593); manifest merge adds INTERNET and ACCESS_NETWORK_STATE from genai-speech-recognition (as the plan expected) and a queries block for com.google.android.tts and com.google.android.aicore; WAKE_LOCK was already there from Media3 — cost if wrong: none.

### Task 7 — The face finder: faces with contours, and faces to follow

- the contour crop is the face's box grown by MARGIN 0.4 of its size on every side, as the spec ('a 40% margin') and the plan's Interfaces ('grown by 40% each side') say; the plan's test example '140×140 crop for a 100 px face' contradicts both, so the test checks a 300 px face → 540×540 — cost if wrong: crops a little larger than meant; contours are still found.
- a face narrower than 240 px is enlarged before its contour search (ML Kit asks for faces of at least 200 px for contours) and its points are scaled back — FaceShapes.MIN_CONTOUR_FACE_PX and toPhoto(cropScale) added, tests smallFacesAreEnlargedForContours and anEnlargedCropIsScaledBack — cost if wrong: a little more work per small face.
- the first pass asks ML Kit for faces down to MIN_WIDTH_SHARE (0.05) as its minFaceSize, so its 10% default does not hide faces the 5% rule keeps; a shape that fails FaceShape.isValid is dropped like one with a missing contour — cost if wrong: none.
- one FaceModel per run (a factory), keeping one detector per option set for the run and closing them at its end; FaceModel is Closeable (one ML Kit client per run, from planning) — cost if wrong: none.
- faces are clipped to the part of the picture the clip's crop shows, and faces wholly cropped away are not followed; a clip whose video cannot be opened or whose frames cannot be read at all, or a photo that cannot be decoded, gets no framing (left alone); timeline photos use the video's 10% minimum face size; the picture aspect comes from the asset's size (turned when sideways), else from the frame read — cost if wrong: an unreadable clip keeps its old placement.
- a model failure during a run fails the whole run with ENGINE_FAILED; the download-first engine step is shared with the cutter (engine/EngineReady.kt); test helpers TestInstaller, testLocator and faceContours moved to a shared test file; extra test unavailablePlayServicesFails; FaceShapesTest runs under Robolectric because FaceContours holds android PointF as the plan's interface says — cost if wrong: none.

### Task 8 — Listening: sound into 16 kHz windows, and the speech listener

- PcmSource is a plain internal interface with a suspend decode (the plan wrote a fun interface with a blocking decode; PcmDecoder.decode suspends) — cost if wrong: none.
- WavWriter (core:media) gained a streaming writer, open()/Stream, and SpeechAudio writes its windows with it, so a 10-minute window (19.2 MB) is never held whole in memory — cost if wrong: none; the one-shot write() is unchanged.
- the listener asks SpeechAudio for one window's range at a time and deletes each WAV as soon as it is heard, so at most one window is on disk (a 60-minute project would otherwise put 115 MB in the cache at once); each run keeps its windows in its own folder under cacheDir/speech, deleted when the run ends however it ends, and folders older than an hour (a crashed run) are removed at the next start — two runs never delete each other's files — cost if wrong: a little more decoder start-up per 10-minute window.
- a last window under 0.1 s joins the window before, and ML Kit's REQUEST_TOO_SMALL answer counts as nothing heard rather than an engine failure — cost if wrong: a word in a tiny tail could be missed.
- a failed window write is NO_SPACE (PcmDecoder takes anything thrown in its sink for missing sound, so the write failure is kept and rethrown after decoding); unreadable sound UNREADABLE; recognizer errors ENGINE_FAILED; a failed download DOWNLOAD_FAILED; transcribe gives NoSpeech for a file without sound and UNREADABLE for one the probe cannot read or with no length — cost if wrong: a rare error shows the wrong reason.
- oldAndroidOffersNothing runs at @Config(sdk = [28]) rather than 30 — the same 'below 31' behaviour with an Android image Robolectric has cached (30 would be downloaded at test time) — cost if wrong: none.
- ML Kit names match the spec's §16; options and request use the library's Kotlin builders (speechRecognizerOptions { locale; preferredMode = MODE_BASIC }, speechRecognizerRequest { audioSource = AudioSource.fromFile(wav); recognitionOptions { enableWordTiming = true } }), checkStatus gives the state (FeatureStatus), download() a DownloadStatus flow, and the response flow is read until CompletedResponse or ErrorResponse — cost if wrong: the device test shows it.
- extra tests aFailedDownloadFails, unreadableSoundFails, aFileIsTranscribedOnItsOwnTime and theLanguagesOfferedCarryTheirState; an undetermined phone locale offers only the three built-in languages; forAppLanguage also takes full tags and underscores; reading a window's sound is the first half of its share of the progress — cost if wrong: none.

### Task 9 — Voices: text to speech, voiceover files and audio in the Music folder

- VoiceChoice.offline takes the locale that writes the language names (display = Locale.getDefault()), so the test pins English names; names sort with that locale's Collator, and a phone or app language picks a voice of its country first — cost if wrong: none.
- a voiceover with a voice the engine no longer has, or with no engine that starts, is Failed(ENGINE_UNAVAILABLE) (toFile gives false, speak returns); a file the probe cannot read as sound with a length is ENGINE_FAILED and deleted; a project folder that cannot be made or an IOException is NO_SPACE — cost if wrong: a rare error shows the wrong reason.
- the voiceover asset's id is the id in its file name (as reversed copies do), it is written as .part and renamed when whole, and a taken name is re-picked up to 5 times — cost if wrong: none.
- AndroidSynthesizer speaks or writes one utterance at a time (speed and pitch are the engine's, not an utterance's), gives the engine 15 s to start, and counts a file of 44 bytes or less as failed; AndroidVoiceMaker makes its engine calls on the IO dispatcher (they are binder calls), so its internal constructor gained io with a default — cost if wrong: a second request waits for the first.
- GallerySaver.collectionOf also serves Android 8-9's add-by-path; extra tests olderAndroidCopiesAudioIntoMusicFRAMEFLOW, olderAndroidUsesTheOldCollections, anUnknownVoiceOrNoEngineIsUnavailable and voicesAreTheOfflineOnes; ExportFakes.folderName gained AUDIO; the shared TestProbe records what it probed — cost if wrong: none.
- VoiceDeviceTest reads the WAV chunk by chunk (an engine may not write a 44-byte header), takes a data size left at 0 as the rest of the file, and also asserts 16-bit samples — cost if wrong: none.

### Task 10 — Live statuses from the phone's engines

- DefaultAiEngines asks every engine at once (one async each), and a check that throws gives UNAVAILABLE(NOT_SUPPORTED); speech with no language better than UNAVAILABLE on Android 12+ is UNAVAILABLE(NOT_SUPPORTED), and on older Android the listener is not asked at all — cost if wrong: none.
- the core:data catalogue test uses its own engines fake (core:testing depends on core:data); the app's QuickToolsTest and AiStudioViewModelTest pass FakeAiEngines; extra tests oldAndroidHasNoSpeech and aCheckThatThrowsIsUnavailable — cost if wrong: none.

### Task 11 — The photo renderer draws cut-outs, and keeps transparency

- the before view (compare) leaves out the cut-out and retouching as well as colour and effects — before means the photo as taken, framed — if wrong, one line in PhotoRenderer.draw.
- a background photo that cannot be read is drawn black; a mask that cannot be read draws the photo whole (no cut-out) — a missing file never stops a draw or an export — if wrong, the person sees black or an uncut photo until the file is back.
- the mask and the background photo are read through affine maps worked out on the CPU from PhotoGeometry.storedPoint at three points — ClipTransform has only quarter turns, flips and crop, so the framing is affine — if wrong, a future non-affine framing would need a per-vertex map.
- with nothing behind the subject, the last draw from the passes is the alpha shader itself (the frame times the mask's coverage through the same framing and perspective), not one more pass — one frame-sized draw less — if wrong, effects that move the picture (shake, wave) move it but not its outline at time 0.
- a JPEG (and a cover) of a see-through photo gets its white from a white GPU clear under the blended draw, not from drawing the read-back bitmap over white — the same pixels with one full-size bitmap less — if wrong, nothing visible changes.
- the background blur is made at most 1024 px a side as well as at most 16 texels of radius — at 4096 px this saves about 100 MB of GPU memory — if wrong, a very small blur on a big photo comes out a little softer than asked.
- the alpha shader has no inside-the-picture check — PerspectiveWarp.sourceQuad keeps every frame point inside the picture — if wrong, a future warp reaching outside would need one.
- a cut-out photo is saved at most PhotoRenderer.PASS_MAX_SIDE (4096 px) a side, like one with perspective or effects, since it is drawn through the passes — if wrong, a cut-out of a 50 MP photo saves smaller than its original size.
- textMeasuresOf keeps PhotoSpec.of(document) without uriOf — it only measures texts against the base photo, which is never a project file — if wrong, a project-file base would measure texts at the wrong size.
- added CutoutPassTest (cover crops, mask and background maps, coverage numbers, blur radius; a deliberate break of the cover crop and the mask map made 3 of its 6 tests fail) and PhotoSpecTest aRetouchComesThrough — the GL passes run only on CI, so the maths is pinned on the JVM — if wrong, a few extra tests.
- device-test colours are compared within 3/255 and JPEG checks are loose — the grade pass and the JPEG encoder round — if wrong, a small colour shift would pass.

### Task 12 — The photo renderer retouches faces

- the separable Gaussian moved out of CutoutPass into a shared PassBlur, one instance for the cut-out background and one for the retouch's wide average — neither overwrites the other's result — if wrong, only structure.
- the smoothing's spatial reach (not given) is 2% of the largest face's width in mask pixels, 1..16 texels, with a sigma of half of it; the range sigma is 0.08 as planned — skin smooths without blurring features — if wrong, a slider-strength tweak.
- one wide average (4% of the largest face's width) and one smoothing reach serve every face in the photo — one set of passes per frame — if wrong, a small face beside a big one is smoothed a little more than its own size asks.
- eyes add contrast against the wide average with a gain of 0.5 x eyes (the plan gave no gain); the teeth's hue window is 20-70 degrees with 5-degree soft ends — no hard edges where hues cross the window — if wrong, a tuning change.
- a feather of 'a blur of 3% (1%) of the face's width' is a Gaussian whose sigma is half that reach, made as three box blurs on the CPU; a face's width is the shorter side of its shown oval's box, so it holds under quarter turns — if wrong, feathers a little wider or narrower.
- even tone keeps lightness exactly by moving the colour's difference from its own luma towards the average's (the same as moving Cb and Cr), so strength 0 leaves every pixel exactly as it was — if wrong, none known.
- the masks' cache key holds their size, not only the frame's aspect — frames of one aspect under 1024 px get masks at their own detail — if wrong, a few more mask redraws while zooming small frames.
- the device test paints the face's features in their own colours (grey-brown eyes, red lips, yellowish teeth) rather than white — white teeth and eyes would leave nothing to whiten or brighten — if wrong, the tests measure a stronger case than planned.
- added tests beyond the plan: masksFollowATurn, everyFaceGetsItsMasks, PhotoSpecTest aRetouchAtZeroNeedsNoPasses and PhotoAiEditsTest aRetouchIsActiveWhenAnyStrengthIsAboveZero — if wrong, a few extra tests.

### Task 13 — The Cut out tool in the photo editor, a layer's Cut out, and export

- the Cut out panel is valid only while the photo has a cut-out; opening Cut out without one runs the finder, and the panel opens on what it found (no subject, a failure or Cancel open no panel); undoing to no cut-out, or Remove, closes it — the spec says the finder runs the first time the tool is opened — if wrong, a person wanting an empty panel with a Find button first gets the finder at once.
- Find again keeps the background, feather and edge and swaps only the mask (a new file, so undo keeps the old one) — the spec says only that it writes a new mask — if wrong, someone expecting a fresh start sets None by hand.
- a slider draft (feather, edge, blur amount) lives in the view model keyed on the saved cut-out it was dragged from and is drawn into the canvas spec only while that cut-out is still saved; cleared on commit, on a background choice and on any panel change — the canvas follows the finger without saving, and an undo can never bring a stale draft back — if wrong, a dragged value could show for one frame after release.
- added previewCutoutBlur(amount), beyond the plan's methods — the Amount slider must show the blur as it slides, as every other slider does — cost: one more action.
- a cut-out with nothing behind it always starts export as PNG, whatever the saved default (WebP included); PhotoOptions.transparent is a defaulted last field and the JPEG note shows only for such a photo — the spec names PNG as the default for a see-through cut-out — if wrong, someone whose default is WebP has to pick it again.
- the Photo chip always opens the gallery and changes nothing by itself; with a photo behind, its name shows with Change — the spec says Photo opens the gallery for one photo — if wrong, tapping the chosen Photo chip opens the gallery again instead of nothing.
- Colour starts at white (the first swatch) and Blur at 0.5; tapping the chip already chosen keeps the current colour or amount — spec: white is the first swatch — cost: none.
- the AI failure sentences live in the editor (AiFailure.sentence; NO_SPACE reuses the editor's no-space sentence), not core:ui, which has no strings — later editor tools reuse the mapping — if wrong, AI Studio needs its own copy.
- EditorMessage.text became internal so tests read the sentences — no behaviour change.
- a Picture answer from findSubject, or a Mask answer from cutOut, counts as ENGINE_FAILED — the engine gave the wrong kind of result — cost: none.
- a layer's Cut out is offered only for an online photo of the person's (an image that is not app art); stickers, shapes and cards already have nothing behind them — spec: 'a selected photo layer gets Cut out' — if wrong, art layers could have been cut too.
- in the video editor CUT_OUT is not a clip panel yet (false in isValidIn, the tool row in the toolbar); Task 15 adds overlays — cost: none.
- the gallery's CUTOUT_BACKGROUND mode shows 'Checking the file…' instead of the reading count (as Replace does), uses a new Use action, and answers CannotUse when the photo cannot be read, is not a photo or there is no cut-out; the photo already behind is no change and still Finished — cost: none.
- the CUT_OUT start tool opens Cut out without selecting a clip (a photo has none); QUICK_CUTOUT makes a PHOTO project like NEW_PHOTO_PROJECT — cost: none.
- SwatchDot was taken out of ColorSwatches so the cut-out swatches look the same; Mint, Rose and Sand are new colour names — cost: none.
- extra tests beyond the brief: GalleryViewModelTest.aCutoutBackgroundThatCannotBeReadSaysSo; the canvas gets the mask as the resolved project file, so openingCutOutFindsTheSubject checks the file path (the first draft wrongly expected the project URI) — cost: none.

### Task 14 — The Retouch tool in the photo editor

- Retouch works as Cut out does: the panel is valid only while the photo has a retouch; opening Retouch without one runs the face finder and the panel opens on what was found (no face, a failure or Cancel open no panel); Remove or an undo to none closes it — spec §7: 'If no face is found, the tool says No face found and changes nothing' — if wrong, a person wanting the panel first gets the finder at once.
- Find faces again that finds no face, or fails, says so and keeps the retouch as it was with the panel open; the faces kept are the first 10 the finder gives (largest first), and an empty Found list counts as No face — spec §14 limit of 10 faces — cost: none.
- the cut-out and retouch slider drafts became one PhotoDraft (Cutout or Retouch), keyed on what was saved when the slider moved; only one panel is open at a time, and the draft is cleared on commit, remove and any panel change — the publish combine had no room for a sixth flow, and one draft is simpler — cost: none.
- previewRetouch ignores a value that is not a number, and both preview and commit keep each strength within 0..1 — a slider cannot give more, but the action is public — cost: none.
- the view model's face finder parameter is named faceFinder, as faces is already the Font tab's typefaces — cost: none.
- Retouch uses the Portrait icon AI Studio shows for portrait enhancement; the Malay label is 'Rapi wajah' and the Indonesian 'Retus wajah'; the Malay and Indonesian face counts have one plural form, as the module's other plurals do (Android has only 'other' for both) — cost: none.
- QUICK_RETOUCH makes a PHOTO project like QUICK_CUTOUT, with Open as its action and 'Retouch the faces in a photo' as its title; the RETOUCH start tool opens Retouch without selecting a clip — cost: none.
- AiCatalogRepositoryTest.builtFeaturesFollowTheirEngines used portrait enhancement as its 'same engine, not built yet' example, which this task builds; it now builds just the two features it needs, so it keeps testing an unbuilt feature on an unavailable engine — cost: none.
- extra tests beyond the brief: RetouchViewModelTest.aDownloadShowsItsPercent, aFailureSaysWhyAndChangesNothing, aFindAgainThatFindsNoFaceKeepsTheRetouch, theRetouchStartToolFindsFaces; GalleryViewModelTest.quickRetouchMakesAPhotoProject; AiStudioViewModelTest counts 5 available and 11 in development — cost: none.

### Task 15 — Cut out for a photo overlay in the video editor

- canBeCutOut now also refuses a picture that is already a cut-out file, for layers as well as overlays, so a layer's Cut out button is disabled once it has been cut (test aLayerAlreadyCutOutIsNotCutAgain, seen failing without the rule) — the plan's overlay rule ('unless isArt or isCutoutFile') applied to layers too, so the two tools agree — if wrong, a person who wants a second pass on a cut-out cannot have one (undo and cut again works).
- Cut out on an overlay starts at once with no panel (as Extract audio does), shows FindingSubject with Cancel, and keeps the overlay selected; the layer and overlay cut-outs share one cutOutPicture helper — cost: none.
- no new strings: the tool reuses 'Cut out'; ToolPanelsTest.overlayRowOffersChromaKeyAndMaskAfterOpacity now lists cut_out after mask and taps it — cost: none.
- extra tests beyond the brief: OverlayCutoutViewModelTest.aFailureSaysWhyAndChangesNothing and onlyAPhotoOfThePersonsIsCutOut (a sticker overlay, and a main clip, are refused) — cost: none.

### Task 16 — Smart crop in the editor, and from AI Studio

- EditorWork.SmartCropping gains downloading (default false), so while the face model downloads the dialog shows 'Downloading the face model… N%' instead of 'clip 1 of N' with an unmoving bar — cost: none; the brief's three fields are unchanged.
- when no clip followed faces the summary is a third plural, 'No faces were found, so the clip is centred' / 'so the N clips are centred', not 'Smart crop followed faces in 0 clips. …' — the brief's two sentences read badly at zero — cost: none.
- smartCrop checks first that a main-track video or photo of at least 0.5 s is online (else NothingToFrame, without starting); the engine then gets the whole document and skips what it cannot read, so offline clips are left out of the summary; an empty Framed result after that check says AiFailed(UNREADABLE) — if wrong, a person whose clips all failed to read sees 'The picture could not be read.'
- the 0.5 s minimum moved to FaceFinder.MIN_FOLLOWED_CLIP_US (MlKitFaceFinder.MIN_CLIP_US now aliases it) so the editor's count of clips ('clip 1 of N') matches the engine's — cost: none.
- the SMART_CROP start tool turns the frame (its own undo step; a first clip of unknown size keeps the ratio; within 2% of square counts as square → 9:16), opens the Ratio panel so the ratio and Smart crop stay at hand, then runs smartCrop (a second undo step); it selects no clip — if wrong, Undo after a quick smart crop takes two steps to get back to the original ratio.
- a framing identical to what the clips already have changes nothing (no undo step) but still shows the summary, which is still true — cost: none.
- gallery title for QUICK_REFRAME is 'Reframe a video around its faces' (ms 'Bingkai semula video mengikut wajah', in 'Bingkai ulang video mengikuti wajah'); the editor's button reuses AI Studio's name, 'Smart crop' / 'Pangkas pintar' — cost: wording only.
- FakeFaceFinder now records the documents it followed (followed), so a test can see faces are followed in the turned frame — cost: none.
- extra tests beyond the brief: aDownloadShowsItsPercent, clipsThatCouldNotBeReadSaySo, nothingToFrameSaysSoWithoutStarting, quickReframeTurnsASquareVideoUpright, quickReframeRunsOnceAfterTheScreenComesBack, WorkDialogsTest smartCropNamesTheClipItIsOn and smartCropShowsTheFaceModelDownloading, GalleryViewModelTest quickReframeMakesAVideoProjectFromOneVideo; AiStudioViewModelTest counts are now 6 available and 10 in development (phaseFiveCounts renamed builtCounts) — cost: none.

### Task 17 — Auto captions in the editor, and from AI Studio

- The app's and the phone's languages come from a new core:common AppLocales, bound to the app's SystemAppLocales (FakeAppLocales in core:testing); the phone's is read from Resources.getSystem() because Locale.getDefault() follows the app's language on Android 13 and later, and the speech listener's offered list now uses the same — the brief says "the app language's tag … else the phone's" without saying where either comes from — if wrong: on Android 13+ with an app language set, the phone's own language is now offered as well.
- SpeechLanguages.preferred(languages, appLanguage, phone) in core:ai picks the default (the app's, else the phone's, else the first that can run; never one not on this phone), pure and tested there — the rule is the brief's — if wrong: nothing beyond the rule itself.
- A language that can be downloaded counts as usable: Start is enabled for it and listening downloads it first, showing "Downloading the speech model… n%" — the brief disables Start only without a usable language, and the listener already downloads first — if wrong: Start can begin a model download without a separate Download tap.
- Downloads go on with the sheet closed; each language's share lives in the view model, the languages are read again when one ends, and a failed one says so as the editor's message and in its own row through an extra AutoCaptionsUi.downloadFailed (default null), because the sheet covers the editor's messages — found while checking the sheet — if wrong: one more line of text in the sheet.
- The language chosen last is remembered for the view model's life, not saved — the brief does not ask for it to be kept — if wrong: a project opened again starts from the default language.
- Replace has an effect only when captions are there; words heard that are only blanks say "No speech found" like none, and change nothing; CaptionsAdded counts the captions after the edit minus those kept — if wrong: none seen.
- The Auto captions button leads the caption buttons and is always enabled (SpeechToText icon, tag caption_auto); Auto captions opens only in a video project and not while the editor is busy — if wrong: one more button before Add.
- editor_ai_unreadable now reads "The file could not be read." (ms "Fail itu tidak dapat dibaca.", in "File itu tidak dapat dibaca.") because Auto captions reports sound that cannot be read through it — "The picture could not be read." would be wrong for sound — if wrong: cut-out's message is less specific.
- Language names in the sheet are the platform's names in the screen's language, capitalised, not strings, so the phone's own language is named whatever it is — if wrong: on a phone in a language the app has no strings for, the names are in that language while the rest is English.
- Two older app tests expected Captions to open nothing: AiFeatureOpeningTest.aFeatureWithNowhereToGoStaysInAiStudio and QuickToolsTest now use IMAGE_GENERATION (cloud, Part B) for that; AI Studio counts are 7 available and 9 in development — if wrong: none.
- Gallery title "Caption a video's speech" / "Beri sari kata pada pertuturan video" / "Beri subtitel pada ucapan video" — wording the brief left open — if wrong: wording only.
- Tests beyond the brief: aProjectWithoutCaptionsHasNothingToReplace, aFailureSaysWhy, listeningNamesThePart, theSpeechModelDownloadShowsItsPercent, aLanguageNotOnThisPhoneCannotBeChosen, withNoLanguageThatCanRunNothingStarts, aFailedDownloadSaysSo, closingTheSheetStartsNothing, aFailedDownloadSaysSoInItsRow, two WorkDialogs listening tests, CaptionsPanel autoCaptionsComesFirstAndOpensTheSheet, GalleryViewModel quickCaptionsMakesAVideoProjectFromOneVideo, SpeechLanguages theAppsLanguageComesFirstThenThePhonesThenAnyThatCanRun — if wrong: none.

### Task 18 — Speech to text in AI Studio

- Speech to text has its own five failure sentences (speech_failed_*) rather than the editor's AiFailure.sentence — the editor's strings live in feature:editor and speak of clips and photos; here the input is a sound or video file — if wrong: two sets of wording to keep in step.
- Only usable languages (not UNAVAILABLE) are offered, as chips; the default is SpeechLanguages.preferred (the app's, the phone's, then any) — a language the phone cannot run could do nothing — if wrong: someone looking for a missing language does not learn it exists.
- Choosing another language once a result shows (Done, NoSpeech, TooLong, Failed) listens to the same file again; while listening the chips are hidden — "heard in the wrong language" is the common case and the brief's theLanguageCanBeChanged — if wrong: one extra listen when someone only meant to set the language for the next file.
- A language whose model is not on the phone says "The X speech model is downloaded first." under the chips; transcribe downloads it ("Downloading the speech model… N%"); the languages are read again after every listen so the line goes once the model is there — test aModelDownloadedToListenIsReadyAfterwards — if wrong: none.
- A failure offers "Try again" (the same file), except UNREADABLE, which like NoSpeech and TooLong offers "Choose another file" — a file that cannot be read will not be read on a second try — if wrong: one extra tap.
- Saves go through DocumentStreams.openForWriting on the app scope, so a write finishes if the screen closes, and say "Saved" or "Couldn't save the file" — the same path as the editor's SRT export — if wrong: none.
- Copy says "Copied" only below Android 13, where the system shows no confirmation of its own — Android's clipboard guidance — if wrong: no confirmation on a phone whose skin hides the system one.
- The suggested names are the localized "Transcript" plus .txt or .srt, not the picked file's name — reading the name needs a provider query the brief does not ask for — if wrong: the person renames it in the Save dialog.
- The picker opens once, on first appearance (a saveable flag); after a cancel, or after the process is killed mid-listen, the screen shows "Choose a file" — listening cannot resume — if wrong: one more pick.
- speechLanguageName moved from the editor to core:ai as SpeechLanguages.name, used by the Auto captions sheet and this screen — one definition — if wrong: none.
- aiFeaturesThatOpen (now internal) = features with their own screen (SPEECH_TO_TEXT) plus those with a gallery; QuickToolsTest checks it instead of galleryModeFor; AiStudioViewModelTest counts become 8/8 and the Available filter now shows the Audio and speech group — the brief's interface — if wrong: none.
- Extra tests beyond the brief: aFailureSaysWhyAndCanBeTriedAgain, listeningShowsHowFarItHasCome, aModelDownloadedToListenIsReadyAfterwards, aLanguageNotOnThisPhoneIsNotOffered, theTextAndTheSubtitlesAreSavedWhereChosen, choosingOffersAFileAndTheLanguages, aLanguageNotYetOnThePhoneSaysItIsDownloadedFirst, listeningShowsItsShareAndCancel, whatWentWrongIsSaid, languagesAreNamedInTheScreensLanguage — if wrong: none.

### Task 19 — Voiceover in the editor and in AI Studio

- The shared voice controls (words field with counter, voice picker, Speed and Pitch, a saved draft) live in core:ui's voice package, which now depends on core:ai — the editor panel and the AI Studio screen use the same controls and cannot drift apart — if wrong: core:ui sees core:ai's API (ML Kit stays an implementation detail of core:ai).
- The voice picker is one lazy scrolling row: each language's name, then its "Voice n" chips, each read out by the voice's full name, starting at the chosen voice's language — a phone can hold dozens of offline voices; the plan asked for chips grouped by language — if wrong: a long row to scroll on phones with many languages.
- After Add the editor's Voiceover panel closes on the new clip (selected, as a recording is) and lets the engine go; the voice last heard or added is offered first next time — the plan says the engine is released when the tool closes — if wrong: a second voiceover needs Audio > Voiceover again.
- A voiceover longer than the room on the sound lanes is shortened to the room with its own message, as recordings are; with no room at all its file is deleted and No room shows — spec §10 "the way voice recordings are added" — if wrong: none.
- With no offline voice the editor closes the panel and shows a long message with a "Voice settings" action; AI Studio shows an empty state with "Voice settings" and looks for voices again when the person comes back — if wrong: none.
- "Voice settings" opens com.android.settings.TTS_SETTINGS and falls back to Android's Settings — the TTS page has no public Settings constant — if wrong: some phones open the main Settings page.
- Save to Music speaks into cache/voiceover/, saves through GallerySaver (audio/wav, Music/FRAMEFLOW) behind a MusicFolder seam, and deletes the cache copy; the name is the words' first few with characters folders cannot hold made spaces, "Voiceover" when nothing is left — if wrong: a file name the person did not pick (renameable in any file app).
- The save finishes in the app scope even if the screen closes, and the engine is released only after it — if wrong: none.
- Preview is refused while a voiceover is being made or saved, and leaving the app (editor onStop, AI Studio pause) stops a preview — the phone's engine speaks and writes one thing at a time — if wrong: none.
- Android 8-9 ask for WRITE_EXTERNAL_STORAGE before Save to Music; feature/aistudio declares it with maxSdkVersion 28, as Export does — if wrong: none.
- Speed and Pitch move in tenths over 0.5-2.0 and show "1.0x" in the screen's locale; Making the voiceover is an unmeasured, uncancellable wait — Android's synthesizeToFile reports no progress — if wrong: a long text waits without a percentage.

### Task 20 — "AI on this phone" in Settings, and the privacy text

- AiOnPhoneViewModel also takes AiEngines, beside EngineInstaller, SpeechListener and VoiceMaker — AiEngines is where an engine's state and reason are decided (Play services missing, the Android 12 floor for speech), so the page cannot disagree with AI Studio; the listener gives the per-language rows and the voice maker the engine name and count — if wrong: the text-to-speech engine starts twice per look (once for the check, once to count), a fraction of a second on a settings page.
- "Download now" (models) and "Download" (languages) appear only on a row that is still to download; a model or language already downloading from another tool reads "Downloading…" without a percent and no button; languages download one at a time, and a queued one reads "Waiting to download" — if wrong: a second tap while another tool downloads waits for the next visit to show a percent.
- a download that ends still downloadable shows "The download didn't finish. Check the connection and try again."; one that ends unavailable shows only its row's reason — if wrong: a person whose phone lost Play services mid-download sees no snackbar, only the row.
- leaving the page stops following a download (viewModelScope); Play services carries on with a module it was asked for, and the page asks every engine again on each return (resume, e.g. from Android's voice settings) — if wrong: a speech language download may stop when the page closes and need another tap.
- when speech recognition cannot run at all, one row "Auto captions and speech to text — Not available: <reason>" replaces the language rows; a single language the phone does not offer reads "Not available: Not offered on this phone" — if wrong: a phone with only some languages missing shows them one by one, which is what it should do anyway.
- the voices row shows the engine's own name, or "Text-to-speech" when it gives none, and always offers "Voice settings" (also with no offline voice, as that is where one is added); each row's name and state are read as one item by screen readers, with its button a stop of its own — if wrong: nothing beyond wording.
- the Settings row "AI on this phone" ("Models, speech languages and voices") is the first row of "Storage & privacy", above Storage; the page's sections are "Photos and video" (Subject cut-out, Face finding), "Speech recognition" and "Voices" — if wrong: a row move.
- the media privacy text keeps "the files you pick are never moved, copied or changed" and adds sound and "The AI tools in this version run on the phone"; the old test privacySaysWhatIsKeptAndThatNothingIsSent became privacySaysWhatIsKeptAndThatNothingIsTracked, as "never connects to the internet" is no longer true with Play services downloads — if wrong: wording only.

### Task 21 — Translations, docs, 0.6.0, verification and release

- lint found 4 NonObservableLocale errors (a Locale.getDefault() fallback in the voice controls, Speech to text, Auto captions and AI on this phone) and 6 UseKtx warnings (Bitmap.createScaledBitmap and setPixel in core:ai and core:media) from Tasks 6-20; fixed here with the project's own LocalConfiguration.current.locales[0] and core-ktx's Bitmap.scale and Bitmap.set, and core:ai gained core-ktx (already in the APK through core:media), so lint is back at its baseline — if wrong: none; same behaviour.
- the decisions doc is written after the final review, as for Phase 5 Part B, so it carries the review and the minors; aapt2 reads versionName '0.6.0-preview', the preview flavour's suffix on 0.6.0 as in every phase — if wrong: none.
- the README's device-test lines say what the tests assert: the face finder and speech tests accept "no face" or "no speech" from the emulator's engines, so the README says the finder "ran" and the WAV was "listened to", not that a face or the words were found — if wrong: wording only.

## Final review

A self-review (no subagent: none are used unless the owner asks) over 3c5923f..3b0edfe — 21 commits — and the four test and CI commits after it (333c66c, c62bfaa, 1e67bbf, 84beec4). It covered the engine seams and their fakes, every bitmap decode in `core:ai` (each recycled in a `finally`), the `.part`-then-rename writes of masks, cut-outs and voiceovers, the project file check for cut-outs and retouch (masks must be project-owned PNGs; at most 10 faces, polygons of 3–64 points in −0.5..1.5, strengths 0..1), the backup rules (still only projects, the settings store and the database), the busy gate around every AI job, the Hilt graph, and the eight Review Focus tests (all present and green). Nothing Critical or Important, so the one fix pass held only what the plan's final checks asked for and the CI emulator showed.

The plan's final checks: the full unit suite is 2453 tests with none failing (Part B of Phase 5: 2146); lint is at the baseline (app 8, designsystem 2, every other module 0) after the lint fix in 3b0edfe (four locale reads made observable, six bitmap calls moved to their KTX forms); module parity has 0 problems; `aapt2` reads `com.frameflow.studio.preview`, `versionName='0.6.0-preview'`, with `INTERNET` and `ACCESS_NETWORK_STATE` merged from ML Kit's speech library (FRAMEFLOW's own code makes no network call in Part A); the preview APK is 6,526,436 bytes against the 7,755,593 allowed. On the CI emulator (API 34, x86_64, run 76): a 4096 × 3072 photo with a blurred cut-out background and all four retouch strengths saved as a JPEG in **7,886 ms**; the cut-out blur took the checker's variance from 7225 to 82.7; smoothing took cheek noise from 50.95 to 1.94; the 64 art pictures drew in 652 ms; the text-to-speech engine offered 9 offline en-US voices and wrote a 1.47 s WAV peaking at −5.97 dBFS. On the Play Store image the subject model downloaded and cut out a real mask (centre 255, corner 0); the face model ran and, as expected, found no face in a drawn oval. Speech recognition still skipped on the emulator ("no offline English voice" from the speech test, although the voice test found nine), so it is left to the person's phone, as the design's section 15 allows; the speech test now logs the voice it chose and what it wrote, so the next run shows where it stops.

Rulings made in the review:

- CI run 75's first device-test attempt failed in `TemplateDeviceTest.aFilledTemplateExports` with "Muxer error: no output sample written in the last 25000 milliseconds", after the emulator's codec logged "Failed to receive buffer from bufferpool"; Part A changed nothing in the video composition or export path, the test passed in runs 72–74, and a re-run of the failed job passed all 31 classes — so the emulator's software codec stalled, not the app — cost if wrong: a template export that stalls on some phones, which Phase 7's phone pass would show.
- the plan's final check "the photo export time with a cut-out and a retouch at 4096 px" had no test behind it, so `BigPhotoDeviceTest` was added (a 4096 × 3072 photo, blurred cut-out background, all four retouch strengths, JPEG at quality 95, at most 60 s) — cost if wrong: none; a test only.
- the speech test picked its voice and called text-to-speech itself, differently from the app, and skipped on the emulator; it now speaks through the app's own `AndroidVoiceMaker` and `VoiceChoice.default` — cost if wrong: none; a test only.
- the media-tests job moved from the `google_apis` image to `google_apis_playstore`, as the design's builder notes allow, because the ML Kit modules stayed "downloadable" on the first; on the Play Store image they download, and every other class still passes, so it stays — cost if wrong: a slower emulator start.

## Minor issues left for later

- `MlKitSpeechListener` deletes a run's cache folder in a `finally` with `withContext(io)`, which does not run once the job is cancelled; a cancelled run leaves at most one window (about 1 MB) in `cacheDir/speech`, removed by the next run after an hour or by Android's cache clearing. Part B's Task 5 moves the loop into `WindowedHearing` and deletes the folder under `NonCancellable`, with a test.
- Project files no longer referenced — an earlier cut-out mask after Find again, a cut-out layer picture after undo, a replaced voiceover — stay in the project's media folder until the project is deleted, as earlier phases' recordings do. Phase 7's storage pass can sweep files no document of the project names.
- On-device speech recognition has not yet been heard working on an emulator: the CI test skips (logged), so the first real check is on the person's phone.
