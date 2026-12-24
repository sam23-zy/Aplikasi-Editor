# FRAMEFLOW Studio — Phase 5 Part A decisions

Decisions taken while building Part A of Phase 5 (Auto Edit, 0.5.0) where the plan was silent,
unclear or wrong, each with what it costs if it proves wrong; then the final review and the minor
issues left for later. The [design](../specs/2026-12-24-frameflow-phase5-design.md) and the
[plan](2026-12-24-frameflow-phase5a.md) remain the authority; this file records how they were
applied, and the design's section 16 ("As built") summarises what changed. Later phases should read
it before changing the code these decisions touch.

## Delivery

- stop after Part A (0.5.0): finish Tasks 15–18 and the final review, push, confirm the preview-latest APK, then wait for "lanjut"; Part B (templates, 0.5.1) after that — the owner wants to try it soon and Part B is its own plan — if wrong, the templates wait for one more "lanjut".
- 0.5.0 was published as build 71; the owner then said "Lanjut kan sampai selesai", so Part B, Phase 6 and Phase 7 follow without another stop.

## Rulings, task by task

### Task 2 — Beat tracker

- confidence is the design's ratio (mean onset on the beats / mean overall, mapped 1..3 → 0..1) taken on the steady grid fitted to the tracked beats (least squares, on a 3-tap smoothed envelope) between the first and last beat — at the tracked beats themselves the dynamic programme picks local peaks, which stand out even in white noise, so the design's own "noise is weak" test could not pass — cost if wrong: songs with drifting tempo read as weak and Auto Edit falls back to the tempo, which it says on screen.
- the reported tempo is the fitted grid's period (least squares over the tracked beats), not the autocorrelation peak alone — the peak is quantised to 10 ms frames and missed ±1 BPM at 150 BPM in planning arithmetic — cost if wrong: none seen; the autocorrelation still chooses the octave.
- beats laid over silence before the first onset (5% of the loudest) or after the last are trimmed, and a frame's time is its window start + 512 samples (the click test passes within 20 ms with it) — the design asks phone music to start at its first beat, skipping leading silence — cost if wrong: a very quiet intro is skipped.
- OnsetEnvelope gains a fourth constructor value, offsetUs (default 0), so timeUs knows where in its window a frame is heard — the plan's three-value form still compiles.

### Task 3 — Synthesizer

- kickPitchDrops measures the pitch from the spacing of zero crossings in 5–25 ms against 60–100 ms and asks for a ratio above 1.5, not a raw crossing count in 0–10 ms against 40–60 ms — the click's noise in the first 2 ms would pass a raw count with no pitch drop at all, and windows of unequal length compare lengths, not pitch — cost if wrong: none; the check is stricter.
- the last 50 ms fade with the square of the remaining share — a linear fade leaves 4% of full level in the last 2 ms, above the brief's 0.01 of full scale — cost if wrong: none audible.
- the limiter's latency (window − 1 = 239 frames at 48 kHz) is compensated: the renderer runs that many frames past the end and drops the first outputs, so the audible beats sit exactly on the score's grid that Auto Edit cuts to — cost if wrong: none.
- a 5 Hz DC blocker on each master channel before the limiter, so "no DC offset" holds whatever the instruments do; each voice owns a SplitMix64 seeded from the score's seed and the note's index, so noise never depends on the block size or on other voices; swing moves only notes starting exactly on an off-beat eighth, by swing/6 beat; ducking follows the score's kick notes (down to 1 − duck over 4 ms, back with a 100 ms time constant, never jumping) rather than detecting kicks in the audio — cost if wrong: small; all are inside the synth.

### Task 4 — Composer, twelve tracks and their beat grids

- the beat tracker's tempo now peaks on Ellis's TPS2 — the prior-weighted autocorrelation plus half of it at twice the lag and a quarter at each neighbour of that — not on the weighted autocorrelation alone; Feed Loop's claps on 2 and 4 outweigh its kicks in spectral flux, so the plain peak read 62 BPM for 124, as it would for much real pop that Task 10's MusicBeats reads; the Task 2 tests still pass — cost if wrong: music whose doubled lag is strong for another reason could read at double tempo, and its grid still lands on beats.
- each track's bus gains are tuned with its master gain (the drums raised on the four softest tracks) so sustained keys and pads sit at −13..−14.5 dBFS RMS while peaks still reach the −1 dBFS limiter; all twelve track within 0.12% of their tempo at confidence ≥ 0.65 — cost if wrong: none; a later version number re-renders.

### Task 5 — Styles, options and the cut grid

- every cut grid runs from 0 to the edit's length, the length being its last point, so the last run ends exactly at T; `beats` keeps the beats − offset strictly inside (0, length) between them — the brief named only the inner points — cost if wrong: none; the planner never needs a point past T.
- beatsPerCut reads the table's list generically — the first value, or the second on Low when it is larger (Cinematic 8) or on High when it is smaller (Music Sync 1); single values halve on High — which is the carried ruling (k) written once rather than as two named cases; Cinematic on High stays 4 as that ruling says.
- title looks per style are mine (system fonts only): Cinematic serif with wide spacing and slow fades, Travel condensed sliding up in the lower third, Gaming black with a violet outline popping in, Lifestyle medium fading, Birthday casual yellow popping and pulsing, Memories script fading slowly, Social Media black on a dark pill near the top, Professional medium sliding in low, Fast Montage italic condensed zooming, Minimal light with wide spacing, Music Sync black popping and pulsing — cost if wrong: a look the owner dislikes; each is one line.

### Task 6 — Planner I: items, length, runs and footage

- a window's score is the time-weighted mean of its footage, each sample standing for the footage from its time to the next sample's (the first also from 0) — the brief's plain mean of the samples inside ties windows that differ only between samples and the earliest wins, which starts a quarter second into blurry footage before the first sharp sample — cost if wrong: none seen; "the nearest sample when none is inside" falls out of it.
- a video's claim on a leftover run is its good unused footage divided by the runs it already has plus one — with the brief's footage alone a 60 s video took all ten leftover runs from a 20 s one (11 runs to 1; test leftoverRunsSpreadOverTheVideos) because the longest video always has the most unused seconds; dividing spreads the leftover in proportion to good footage — cost if wrong: a long, good video gets fewer runs than the literal rule gives.
- "the mean score of its unused samples" is estimated as the mean of the samples left after the best ones, in proportion to the footage used — choosing real windows every allocation round costs too much for a two-hour video on every option change — cost if wrong: the claim can differ slightly from the windows finally chosen.
- the document's name and canvas are made in Task 6, since every plan needs a whole document; nameIsTheTitleOrTheFallback and canvasFollowsSettingsAndAspect move into PlannerRunsTest (Task 7 keeps its other tests).
- no run is under 0.4 s anywhere — at a fast tempo a run takes the next beat, a remainder under 0.4 s joins the run before it — and a photo that cannot get its 1 s before the end does not fit, so the lowest-scoring item is left out; a photo's natural length for Auto is its clip length held to 1–5 s — cost if wrong: none; Review Focus 3 asks exactly this.
- with music, the bar after the last tracked downbeat also counts as an end when the music lasts to it (20 s of phone music gives 20 s, not 18 s); music with under 0.4 s after its start is ignored; unreadable means no analysis or a sound file; left-out items are listed in picked order; footage candidates step 0.25 s from the earliest allowed start (rounded up to a whole ms) and fall back to the latest allowed start; the free grid and the footage draw from separate streams of the options' seed — cost if wrong: none.

### Task 7 — Planner II: transitions, framing, photo motion, colour, effects, sound and title

- transitions are drawn cut by cut from their own seed stream (salt 3) and photo drift from another (salt 4); on a weak grid an accent is a whole tempo bar from the start — keeps each choice independent of the others — cost if wrong: none beyond different random picks.
- transition lengths are whole milliseconds so their halves are exact; a video lacking footage for the halves loses its longest transition first until its windows fit, rather than shrinking it — simpler and the brief says "loses" — cost if wrong: slightly fewer transitions on short videos.
- photos alternate push-in/push-out in the order they appear; the drift is a random angle with length min(0.03, (zoom-1)/2); photos too different in shape to fill (fit) still move around scale 1 — cost if wrong: pillarboxed photos drift a little.
- without music (None, or music that failed) the clips' own sound plays unless the person turned it off — design §6.3 step 11 is silent and the style default would give a silent edit (e.g. Cinematic + None); AutoEditOptions.effectiveOriginalSound(hasMusic) holds the rule for the screen too — cost if wrong: a style's "off" default is heard without music, and the person can turn it off.
- on Auto the edit grows (whole bars with music, up to the style's cap and the music) when items would be left out for no room — a probe showed 4 photos in Travel losing 2 to grid rounding; set durations still leave items out — cost if wrong: Auto edits a little longer than the natural length.
- the music clip runs from 0 to the plan's real end (at most T, never past the file), not always to T — a photos-only plan can end before T — cost if wrong: none.
- the title runs to the third clip's cut (the end of run 2), else to the edit's end, and is skipped when that leaves nothing after 0.3 s; colour correction reads the samples inside the clip's window (the nearest one when none) — cost if wrong: titles slightly shorter/longer.
- test fixture music(startUs) now shifts the grid by its start like phone music; two Task 6 tests use Cuts only because transitions lengthen clips past their runs, and the weak-beat test measures cut points — the tests measure the same rules — cost if wrong: none.

### Task 8 — Frame sampler, media analyzer and analysis cache

- FrameSampler.keyFrameTimes seeks to 48 evenly spaced moments (closest sync) instead of walking every sample — MediaExtractor.advance() makes the extractor read every sample, i.e. the whole file (gigabytes for a two-hour video, Review Focus 1); the seeks read at most 48 key frames and already give the evenly spread key frames choose() keeps — cost if wrong: a video whose key frames cluster gets fewer distinct key frames, and the 2 s fills cover the gaps.
- the motion partner is read at 160 px like its key frame, and both are area-averaged to 64 px to compare — read at different sizes they pass through different scalers, and a still picture full of detail would read as moving — cost if wrong: slightly more pixels copied per sample.
- SampleTimes drops key frames outside the video, samples a video with no key frame from 0, fills the gap before a first key frame more than 4 s in from 0, and spreads the at-most-24 extras evenly over every wanted fill — cost if wrong: none beyond sample placement.
- loudness is a pure LoudnessMeter in core:autoedit (JVM-tested), and the analyzer always tries the sound since gallery assets do not know hasAudio (the decoder answers NO_SOUND quickly) — cost if wrong: one failed decoder open per silent video.
- AnalysisCache writes JSON with defaults encoded, so the version is always in the file (otherwise a file from an older version would read as the current one); temporary files come from createTempFile so two writes of one key cannot collide; its size and clearing cover the whole folder, beat grids included; AnalysisCacheTest is plain JUnit, since the cache uses no Android API — cost if wrong: none.
- the device test checks every loudness window but the last, which may hold only the AAC encoder's padding, and its boundary assertion reports the key frames found — cost if wrong: a quiet last window goes unchecked.

### Task 9 — Scene cuts and the scene finder

- SceneFinder.find takes the projectId after the asset, as WaveformSource does, and resolves the URI through MediaLocator — media the project owns (a reversed clip) has a project URI — cost if wrong: Task 16 passes one more argument.
- FrameSampler.open throws IOException for a file it cannot open; the analyzer turns that into "no analysis" and the scene finder lets it through, as the brief's IOException; a range where no frame at all could be read is an IOException too — cost if wrong: none.
- bisection follows the half whose distance is larger; a frame the probe cannot read drops that candidate; when no longer active the search returns the cuts found so far; an unknown frame rate is taken as 30 fps; a cut at the range's start is dropped; the coarse pass is the first 70% of the progress — cost if wrong: a clip with an unknown frame rate may cut up to a frame late.

### Task 10 — Music library, `ff-music:` media and music beats

- MusicFiles gains write(dir, track, render) beside prepare, so the .part-then-rename rule is tested without an encoder; MusicFilesTest is plain JUnit (it touches no Android API), not Robolectric — cost if wrong: none.
- a music id is lowercase letters and digits in hyphen-joined words, at most 40 long; the codec accepts any well-formed id, and the locator resolves only tracks this version knows (another reads offline in the editor, never rendered) — a project from a later version opens instead of being refused — cost if wrong: an unknown track shows as offline media.
- MusicLibrary.asset is a default method of the interface, so the fake gives the same asset; its size is 0, as the file may not be rendered yet — cost if wrong: storage figures for a project leave its music out.
- beat grids are kept by AnalysisCache.getBeats/putBeats as beats-<sha>.json; the tracker's version is part of the hashed key, so a grid an older tracker found is never reused (its file stays until the cache is cleared) — cost if wrong: a few orphaned small files after an update.
- MusicBeats decodes the asset's URI as given (phone music; library tracks use their exact grid in Task 12); above 66.15 kHz the decimation averages every factor frames, not pairs; a change of format mid-file is not followed — cost if wrong: such a rare file gives a beat from its first format only.
- an encoder failure (a runtime exception) during a render is reported as IOException, so callers that catch IOException never crash — cost if wrong: none.

### Task 11 — Saving a generated project

- createProject(document) keeps the document's editor state and checks nothing beyond what the store writes (the planner's tests make every style a valid project); both ways of creating share one save under the id's lock — cost if wrong: a broken generated document would be saved and then refused by the editor as unreadable.
- saveGenerated takes the picture from the first main clip's asset at that clip's sourceStartUs; with no main clip there is no picture, as for any project whose picture fails — cost if wrong: none.

### Task 12 — Auto Edit view model

- the brief's `PreviewPlayer.Factory` is the existing `PreviewPlayerFactory` fun interface — the codebase has no nested Factory — none.
- Looking(done, total) counts every picked item; items that fail probing count as done at once — the progress line reads "4 of 12" of what the person picked — a count that skips unreadable items would end short of the total.
- NothingReadable is decided by a plan without music after analysis (no clip ⇒ nothing usable: unreadable, or every video under the 0.4 s floor) — options cannot make an unusable item usable — if wrong, an all-too-short pick shows "nothing usable" rather than an empty preview.
- music that fails is remembered per choice for the screen's life: not made again, not said again (status FAILED) — retrying a failing render on every style change would cost seconds each time — cost: after freeing space the person must leave and come back to retry.
- the title re-plans 600 ms after typing pauses (other options at once) — re-planning per letter restarts the preview each keystroke — Edit/Export wait for the latest plan, so a saved project always has the typed title.
- Edit/Export pause the preview and wait for the latest plan job (it may still be preparing music); `saving` guards double taps and clears afterwards — saving an older plan would lose the last change — cost: a tap during a long render waits for it.
- added `onStop()` (pauses the preview), as the editor's screen does with LifecycleStartEffect; the tests clear the view model through a ViewModelStore rather than a test-only method — none.
- phone music must probe as AUDIO; its asset takes the picker's name; its start is the grid's first beat — a video file is not offered by the music picker — none.
- the state's originalSound after planning is read from the plan's main track (muted or not), so it matches what the edit really plays — none.

### Task 13 — Auto Edit screen and option sheets

- PlanSummary gains `frame` (the plan's canvas AspectRatio, default 16:9) so the preview takes the plan's shape — the state's `aspect` can be Auto, which only the planner resolves — none.
- the preview, scrubber, summary and styles stay fixed on top, the option rows scroll beneath, and Edit/Export are pinned at the bottom — every change stays in sight as it plays and the main actions are always reachable; the design's sketch is one column — cost: on very short screens the options get less room.
- the title field keeps the first 60 characters of a longer paste (never splitting a surrogate pair) instead of rejecting it as maxLengthReject would — none.
- the Looking stage adds a note saying what Auto Edit measures and that it does not recognise people — Global Constraints require that label — none.
- Shuffle uses the existing Refresh icon (the design draws ⟳); clip and left-out counts use plurals ("1 clip"); the Music sheet lists a chosen phone song first and each track with "%1$d BPM · length" — none.

### Task 14 — Gallery AUTO_EDIT, navigation and Home's Auto Edit

- the gallery stays under Auto Edit; the brief popped it on hand-over — design §7 has "Auto Edit and the gallery leave the back stack" on saving, and Back, Cancel and Nothing-readable's Back should return to the picks to change them; Edit and Export pop up to the gallery inclusive — cost: one more Back to reach Home.
- a gallery hand-over navigates only while the gallery is the current destination — a second tap on Next or Open before it has gone would open Auto Edit or Compress twice — none.
- Compress hands over through the same Picked(uris, dates) with its one video; hand-over modes still go through startImport, which completes synchronously in the tap, so no progress is drawn — none.
- Home's Auto Edit is HomeQuickTool.AUTO_EDIT beside Trim, Speed and Compress, mapped by galleryModeFor — none.
- gallery strings "Choose for Auto Edit" and "Next" get ms/in now, since MissingTranslation fails lint; the rest of Phase 5's translations stay in Task 18 — none.

### Task 15 — Music picker Library tab and hand-back mode; library tracks in the editor

- hand-back mode (MusicRoute with no project) shows only the phone's music, with no tabs — the Auto Edit sheet already lists the twelve tracks — if wrong, a second list of the same tracks is one flag away.
- in project mode the tabs are "Your music" first, then "Library" — keeps the picker opening where it did, with its permission request — if wrong, people tap once more for the library.
- a library preview makes the file first ("Preparing…" and a spinner on its button), then plays the made file's URI; leaving the picker cancels a preview being made; a pick goes on when the picker is left, and makes the file before handing back — so whatever takes it plays it at once — if wrong, the first pick of a track waits a few seconds in the picker.
- the picker always hands back a non-blank name: the phone track's title; for Browse files the provider's display name without its extension, else "Song from your phone" (looked up off the main thread) — Auto Edit shows the name on its Music row — if wrong, a file's name shows with its extension stripped.
- the editor adds an ff-music pick without probing: MusicTrack.byId, made { music.ensure }, music.asset; an unknown track or a failed render shows AudioUnreadable — the file is ours, so probing it would only repeat what the library knows — if wrong, nothing: the asset has the track's exact length.
- the NavHost's hand-offs moved into pickMusicForAutoEdit() and deliverMusicPick(), each guarded by the current destination (one picker per ask; a second pick as the picker leaves cannot pop the screen below), tested with a real NavHost in MusicPickDeliveryTest; the guard also covers the editor's pick path, which had none — if wrong, nothing: the guard only drops a call made after the picker has gone.
- Auto Edit's result reading moved into SavedStateHandle.collectPickedMusic() so phoneSongPickedForAutoEditBecomesItsMusic tests the real protocol (read once, cleared, a second pick arrives) — it failed first on the missing function, then on a collector the test had not started (runCurrent added) — if wrong, nothing.

### Task 16 — Editor Scenes tool and quick Scenes

- sceneSplitTimes maps each source cut to the first timeline time whose source is on or after it (ceil, then step until Split's truncating map lands on or past the cut) — so the part after a cut starts on the new shot's frame, never the old shot's last — cost if wrong: one frame early or late at a scene's start.
- Scenes is offered for online main-track videos at least 1 s long on the timeline, next to Split; cuts nearer than 0.5 s to the clip's ends or to the cut kept before are left out (design §8) — overlays and photos get no Scenes — cost if wrong: Scenes missing where someone expects it on an overlay video.
- cancelReverse became cancelWork, with EditorWork.Measured (Reversing, FindingScenes: progress and at()) so one dialog, one progress update and one cancel serve both — cost if wrong: none beyond the rename.
- splitClipAtAll skips a time splitClip cannot cut at (near an end, a cut or a transition) without using its id; "Split into %d scenes" counts the parts the clip became (cuts made + 1) — cost if wrong: none; the count is read from the document after the edit.
- quick Scenes on a video too short to look through (under 1 s on the timeline) shows "No scene changes found in this clip" instead of opening silently — the brief did not cover it, and a silent editor reads as a dead tap — cost if wrong: the message says "found" for a clip that was not looked through.

### Task 17 — AI Studio statuses and taps; storage rows

- aiStudioScreen takes opens: Set<AiFeatureId> besides onOpenFeature — the NavHost knows where each feature goes (galleryModeFor), so only an available feature that has a gallery is tappable, and one made available without a destination shows Available with no tap rather than a dead button — cost if wrong: one more parameter than the brief's signature.
- a tap from AI Studio opens the gallery only while AI Studio is the current destination (openAiFeature), so fast taps open one gallery, as for the music picker — cost if wrong: none.
- Storage shows Built-in music with its size but no Clear (projects use the files; deleting them would take their music offline) and Media analysis with Clear; rows run Projects, Built-in music, Thumbnail cache, Media analysis, Temporary files, and the total counts both — cost if wrong: someone who wants the music space back has no button for it.
- the screen tests went into the existing StorageContentTest (the brief named StorageScreenTest), and AiStudioViewModelTest's Phase 1 assumptions became Phase 5 counts (2 available, 14 in development) — cost if wrong: none.
- the new AI Studio descriptions, the Open label and the Storage rows came with ms and in at once (a module's lint fails on new strings without them); Task 18 checks the rest — cost if wrong: none.

### Task 18 — Translations, docs, version 0.5.0, verification and release

- aapt2 reads versionName='0.5.0-preview' for the preview APK, not the brief's bare '0.5.0' — the preview build type has added the -preview suffix since Phase 1 (app/build.gradle.kts versionNameSuffix), and versionName itself is 0.5.0 — cost if wrong: none; the APK's file name in CI is built from versionName.

## Final review

A self-review (no subagent: the owner asked that none be used) over 11cf63d..b9e1756 — the analysis, cache, scene finder, music files, library and beats, the Auto Edit view model and planner edge cases (silent phone music gives 120 BPM at confidence 0, empty downbeats and samples are guarded), the music picker and the navigation hand-overs; the six Review Focus tests ran and passed; CI run 71 (build, and every device class including Analysis, SceneFinder, Music and AutoEdit) succeeded. Nothing Critical or Important, so no fix pass.

## Minor issues left for later

- Task 16: Back on the work dialog (Reverse before, Scenes now) is not covered by a test — the Compose dialog window has its own back dispatcher and Espresso is not on the unit-test classpath.
- Scenes reads two exact frames every 0.5 s of the clip (design §8's coarse pass with its partners), so a ten-minute clip takes minutes on a phone, with honest progress and Cancel — Phase 7's performance pass should measure it and may thin the coarse pass.
