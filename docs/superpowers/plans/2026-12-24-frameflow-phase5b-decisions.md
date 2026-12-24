# FRAMEFLOW Studio — Phase 5 Part B decisions

Decisions taken while building Part B of Phase 5 (templates and creative assets, 0.5.1) where the
plan was silent, unclear or wrong, each with what it costs if it proves wrong; then the final review
and the minor issues left for later. The [design](../specs/2026-12-24-frameflow-phase5-design.md)
and the [plan](2026-12-24-frameflow-phase5b.md) remain the authority; this file records how they
were applied, and the design's section 17 ("As built") summarises what changed. Later phases should
read it before changing the code these decisions touch.

## Delivery

- Part B follows Part A without a stop: the owner said "Lanjut kan sampai selesai" after 0.5.0, so Part B (0.5.1), Phase 6 and Phase 7 follow one after another; the 0.5.1 preview APK is published for the owner to try while Phase 6 starts — if wrong, Phase 6 work waits on feedback about 0.5.1.
- The owner opted out of design questions ("Gabungkan ke main, Dan lanjut kan sampai phase terakhir"), so every open point in the design and plan was settled as a ruling below.
- 0.5.1 was published as the preview-latest release by CI run 72 (every device class passed, TemplateDeviceTest and ArtDeviceTest included), and again by run 73, which logged the drawing time.

## Rulings, task by task

### Before Task 1 — conflicts between tasks

- the tab's onOpenTemplate is a no-op in the nav host from T12 until T16 wires it — the route only exists from T13 and nothing is released in between — costs nothing if wrong, T16 replaces it.

### Task 1 — Art URIs, built-in font ids, art edits and Replace

- the plan's sticker test passed its arguments to assertNull in the wrong order — wrote assertNull(stickerId(it), it) — no cost.
- keyframes cut at the old trim's edges take the placement there on the whole motion (not split twice), so the expected scales follow the SMOOTH curve (1.078125, 1.421875) — matches the design's 'kept in order inside the new window' — if wrong, an edge keyframe differs slightly from the split rule.
- a card goes after the last main clip starting at or before the playhead — the same as the span rule except inside a transition, where it goes after the later clip, not between the two — costs a different spot in that one case.
- setCanvasColor with the current colour returns the same document, so the editor sees no change and records no undo step — none.

### Task 2 — The template model and its JSON

- the rules also require poster colours within 0..0xFFFFFFFF and an opaque canvas colour, and a text of at least a quarter beat — a hand-edited file cannot give the builder a colour or length the editor refuses — costs only that such a file is skipped.
- half beats and text ends allow a 0.001-beat tolerance for floats written by hand; the builder rounds to exact half beats — no cost.

### Task 3 — The art library — shapes, backgrounds, frames and placeholders

- drawing code lives in one internal ArtDrawing.kt (ShapeArt, BackdropArt, FrameDrawing, PlaceholderDrawing) beside the public Backdrop/FrameArt enums, PlaceholderArt and ArtPainter — fewer tiny files, same responsibilities — none.
- the line shape is bold (6 %) when filled and thin (2 %) when outlined, so the Filled/Outline choice always changes something — costs nothing if a different look is wanted later.
- ArtPainter.size(uri) is public; ArtLibrary.asset uses it so an unknown card or frame id gives null, and ensure refuses it with IllegalArgumentException — none.
- the instant frame's paper is 0xFFF8F7F3 (near white), the vignette's corners 90 % black, the thirds lines at least 1 px wide — measures as planned otherwise.

### Task 4 — Thirty stickers

- StickerArt.kt holds the enum, palette and StickerPainter; the thirty drawings live in StickerDrawings.kt — one file would pass 700 lines — none.
- the die-cut edge shows 3 % of the side (a stroke of 2 × 3 % centred on each part, under all colours); drawings sit inside an 11 % inset so the edge ends at the 8 % margin — none.
- palette is red, orange, yellow, green, blue, sky, purple, pink plus ink and white; the speech and thought bubbles are white with a 4.5-unit ink outline — none.
- a visual contact sheet (throwaway probe, deleted) showed the Task 3 shape heart drawn at half size, because Path.computeBounds counts control points; fixed in this task with everyFilledShapeSpansItsBox RED (505 x 469) → GREEN — none.

### Task 5 — Six more sounds

- the heartbeat thump sweeps 70 → 45 Hz (centred near 55) and is saturated so its harmonics reach phone speakers; the bass drop is saturated the same way (tanh keeps zero crossings) — none.
- applause is band-limited to 0.5–9 kHz with one-pole filters (crossing rate above 0.2 as the test asks); the typewriter's return zip is fitted into the time left after the tenth key — none.

### Task 6 — Ten built-in fonts, their licences, and the storage rows

- the licences test lives in InfoPagesTest (there is no LicencesScreenTest); the old assertion "Geist and Geist Mono fonts" follows the plan's new copy "Geist and Geist Mono, by Vercel" — none.
- licence_ofl.txt lists each font's own notice block as "<name>: <copyright…>" paragraphs, then "Each Font Software above is licensed…" and the OFL text — none.
- the art and template rows carry summaries ("Drawn on this phone when first used", "Templates you saved from your projects", in en/ms/in) like every other Storage row, and are measured only, never cleared; StorageRepository takes MediaDirectories — none.
- StorageContentTest's row counts go 5 → 7 and lower rows are scrolled to, since two rows were added; the picker-order test compares unclipped positionInRoot because Sans starts out of view — none.
- the editor counts a builtin: id this version lacks as a missing font, and reads the bundled fonts' faces with the phone's — none.

### Task 7 — Thirty templates

- where the table names no font, titles were chosen so each of the ten bundled fonts titles two or three templates and none more (pinned by a test); Epic Reveal and Memory Lane use the phone's serif, Story Time and Contact Sheet its mono — none.
- templates draw the bundled display fonts unbolded (bold = false), since Typeface.create(face, BOLD) fakes bold on a one-weight face — none.
- extra tests pin the table's slot counts and cards, pictures drawn for each template's shape (frames at scale 1 covering it), transitions at most half the shorter neighbour, overlays inside the template, poster tops and bottoms each unique, the JSON round trip and short trimmed placeholders — none.
- the asset cross-check checks ArtPainter.size then draws each picture once as a 96 px preview (the painter's own path) rather than at 1920 px — none.

### Task 8 — The template builder

- a weak beat grid keeps a steady tempo from the start, as Auto Edit does, and a grid beat less than half a beat after the one before counts as that one (so music starting just before a beat cuts no sliver) — the brief only names grids with no beats — cost if wrong: on a weak grid that was right, cuts sit off the song's beats.
- texts, stickers and sounds are timed through the slots (a beat keeps its share of its slot after rounding) instead of the brief's beat × scale — at ×0.75 and ×1.5 rounding moves slots, and the literal formula would put a slot's title over another slot; both agree whenever slots scale exactly — cost if wrong: none visible.
- a media slot none of the picks can fill (every usable item a video too short even at 0.25×) is left out of the edit and the slots after it move up, with what lay over it collapsing to its cut; fills has no entry for it and the assignment is redone until every slot left takes something; with nothing that fills any slot the plan is empty (T14's NothingReadable) — the brief does not say — cost if wrong: such an edit is shorter than the template; T14/T15 must show the slot as empty and replaceable.
- a card the phone cannot make leaves its slot to the person's media (it is filled like a media slot) rather than leaving the slot out, so the edit keeps its length and its title — Review Focus 5 — cost if wrong: the card's look is replaced by a photo or video.
- a pin that cannot fill its slot is reported in leftOut (TOO_SHORT, or UNREADABLE) and the slot is filled from the picks; T14 reads that to say TOO_SHORT_FOR_SLOT and drop the pin — cost if wrong: none.
- a transition lasts its (unscaled) beats as the clock's time around the cut, cut to half the shorter neighbouring slot and to Transition.MAX_US, in whole ms, and dropped under MIN_US, so packed() never alters it; a slowed video takes the largest float speed at which all of it lasts the slot, so no clip is short of its slot; music with under 0.4 s after its start is ignored, as in Auto Edit — cost if wrong: none.
- internal shapes the brief left open — SlotFilling.Assignment(items, leftOut), PlanItem.isReadable, and plan/MusicBed.track(music, lengthUs, volume, newId) holding the moved music rule; sixteen extra tests beyond the brief pin these rulings, and theEditIsAnOrdinaryProject builds all thirty library templates at every scale with and without music — cost if wrong: none.

### Task 9 — Saving a project as a template

- texts, overlays and sounds are timed through the slots (a time keeps its share of its clip's slot) rather than time ÷ beat — the slots round to half beats, and plain division lets a title drift off its clip; both agree whenever runs are whole half beats (aSavedTemplateRebuildsTheSameCuts) — cost if wrong: none visible.
- a placement just as the app would frame that media (centred, upright, opaque, at its fill scale) becomes null so other media fill the frame; any other placement, a fitted one included, is kept; a moving still gets null, its motion starting from the fill — the brief says placement is kept, but a template saved from an Auto Edit or template edit would otherwise carry one photo's scale to every other — cost if wrong: none.
- slot beats are capped at Template.MAX_SLOT_BEATS (64), so a long clip still makes a valid template; layers are kept inside the template (start rounded, at least a quarter beat, cut at the end, dropped when they cannot start before it), texts on a lane are kept apart; texts past 24, overlays past 20 and sounds past 32 are dropped, as are captions (the person's own words) — the dialog's note is general, so these are not counted — cost if wrong: a rare project loses layers past the limits without a line saying so.
- when the 16th slot is not the last clip, it ends at the 17th clip's cut; clips of the followed music's asset are not counted as left out, any other non-sound audio is (a second library track included); the canvas colour is made opaque; a blank name falls back to the project's; the grade is kept as the person saw it, so a corrected Auto Edit/template edit carries its correction into the template — cost if wrong: dark footage reused in such a template is lifted twice (clamped).
- five tests beyond the brief pin these rulings (slotLooksAreKept, aPlacementThatJustFillsTheFrameFillsItWithAnyMedia, textsRoundedOntoEachOtherStayApart, textsStickersAndSoundsStayWithTheirClips, aLongClipIsCappedAtTheLongestSlot); the round-trip test also checks every main clip's placement and keyframes — cost if wrong: none.

### Task 10 — The template store and catalogue

- TemplateCatalogTest uses FileTemplateStore on a temporary folder instead of FakeTemplateStore — core:testing depends on core:data, so core:data's tests cannot use it without a dependency cycle; the fake is still made for the feature modules — cost if wrong: none.
- saving a template whose id is already saved replaces it (and moves it first) without counting against the hundred; a template that is not valid is refused as Failed; a poster that is missing or unreadable is left out rather than failing the save; a file not named after its template's id is skipped like a broken one; a delete that leaves the file in place keeps the entry — the brief does not say — cost if wrong: none.
- four tests beyond the brief (savingAgainReplacesAndMovesItFirst, aPosterThatIsGoneIsLeftOut, aTemplateThatIsNotValidIsRefused, aWriteThatFailsSaysSo, plus aBuiltInIdIsFoundBeforeASavedOne) pin these and the brief's I/O-error rule — cost if wrong: none.

### Task 11 — Shared parts for generated edits

- AutoEditViewModel is made internal (as ExportViewModel is) — its constructor takes the internal EditMaterials; it is used only inside feature:autoedit; the app's Hilt graph compiles — cost if wrong: none.
- EditMaterials.hasFailed(choice) is added so the view model can still work out the original-sound default from failed music; SaveButtons gains ready: Boolean = true for Auto Edit's 'held until there is a plan'; lookOne also gives null for a video nothing could be measured in (it could not fill a slot); library music made at another start bar is made again (cached per choice and bar) — the brief's signatures leave these open — cost if wrong: none.
- one test beyond the brief, phoneMusicStartsOnItsFirstBeat, pins the moved phone-music rule — cost if wrong: none.

### Task 12 — The Templates tab

- the nav host passes a temporary no-op onOpenTemplate until Task 16 wires the template screen — never a dead button in a release, because Task 16 lands before 0.5.1 — cost if wrong: a poster tap does nothing in builds between these commits only.
- two strings beyond the brief's table — templates_seconds (%d s / %d s / %d dtk, as Auto Edit's) for the poster's '15 s', and templates_cd_options (as projects_cd_options) for the long-press label of a saved poster — cost if wrong: none.
- a poster's clips count is all its slots, cards included (the spec says 'its number of slots'); its length is the template's own lengthUs rounded to the nearest second, at least 1 — cost if wrong: an intro with a title card reads one clip more than the person picks.
- the poster's name takes dark ink (the canvas colour) when the middle of its gradient has luminance above 0.179, else light ink, so light gradients (Island Days, Birthday Burst) stay readable with no other colour; the length and clips sit under the poster; templates_name is the rename field's helper line (FfTextFieldDialog has no label) — cost if wrong: looks only.
- a pick of My templates that is no longer offered shows the first chip (Trending) without rewriting the pick, so My templates comes back selected if a template is saved again; a long press on a built-in poster acts as a tap (no long-click handler) — cost if wrong: none.
- four tests beyond the brief — postersCarryTheirLookLengthAndSlots, theFacesOfThePostersAreLoaded, everyCategoryIsOfferedAndMyTemplatesComesFirst, aSavedTemplateShowsItsPicture — cost if wrong: none.

### Task 13 — The template screen, playing placeholders

- replaces Task 12's clips ruling — a poster counts the media slots (the clips the person adds), as the template screen's line (mediaSlots) and Use template's request do; cards are the template's own — aPosterCountsTheClipsThePersonAdds RED→GREEN — cost if wrong: none.
- placeholders are numbered by media slot from 1 (the first clip the person adds is 1), not by slot index, so Bold Intro's one media slot shows 1 after its card; a placeholder that cannot be drawn is left out and its slot is filled by reuse, as with fewer picks — cost if wrong: looks only.
- two additions to the brief's interfaces — TemplateUiState.building (true until the first composition is made or cannot be, so the preview's spinner never spins for nothing) and TemplateEffect.MusicFailed, shown with Auto Edit's auto_edit_music_failed; the preview then plays without music and musicTitle is null — the spec forbids pretending, and the brief names no failure path — cost if wrong: none.
- lengthUs starts as the template's own length and becomes the plan's durationUs once built (the seek range); the line rounds it to the nearest second with Auto Edit's auto_edit_seconds and auto_edit_clips, and without music uses auto_edit_summary — cost if wrong: none.
- TemplateAssets names pictures and sounds from their ids ('Party hat', 'Ember', 'Bass drop'), since core:media has no localized names; these names show only in places that list assets — cost if wrong: an English-ish name in a photo layer list.
- KeepScreenOnWhile in AutoEditScreen.kt is made internal for the template screen; three tests beyond the brief — theMusicIsMadeReadyFirst, musicThatCannotBeMadeIsSaidAndThePreviewPlaysWithout, playPauseSeekAndStop — and withoutMusicTheLineSaysTheLengthAndClips — cost if wrong: none.

### Task 14 — The template result view model

- a pinned slot takes the place of the item it would have had (that item sits the round out), so Replace changes only its own slot — under Task 8's rule every item after a pin moved along one slot and the last was dropped, which is not what replacing one clip means (design §9: tapping a slot replaces its media) — SlotFillingTest.pinnedSlotsKeepTheirItem and TemplateBuilderTest.aPinnedItemFillsItsSlot now expect [v0, pin, v0] with v1 left out (NO_ROOM); new SlotFillingTest.aPinChangesOnlyItsOwnSlot — cost if wrong: a replaced item counts in "left out", and with fewer items than slots the replaced item is not moved to a later slot.
- SlotPick carries toJson()/fromJson(), and navigateToTemplateResult takes an optional NavOptions builder like navigateToTemplate — Task 16's nav host writes the pick and pops the gallery — cost if wrong: none beyond two unused helpers.
- the state adds replacing: Set<Int> (slots whose new media is being looked at; Edit and Export do nothing meanwhile, so Task 15 disables them) and missing: Boolean (so the empty state can say the template is gone, not that the media cannot fill it) — the brief's state had neither, and a video's analysis takes seconds — cost if wrong: two fields the screen must read.
- SlotThumb.number counts clips from 1 (as the template screen's placeholders do) and cards from 1 separately; SlotThumb.uri is the playable URI via MediaLocator (a card becomes its file:// PNG), so the view model takes MediaLocator; a slot no media can fill shows no picture and stays replaceable — cost if wrong: numbering differs from what Task 15's strings expect.
- texts start as their placeholders and are cut at TextClip.MAX_TEXT; a pick too short for its slot is caught after any rebuild (a scale or music change can make a pinned video too short), said and let go, per the brief; a restored pick that can no longer be read is let go silently and counts in Looking; an edit that a later choice leaves empty pauses the preview and saves nothing — cost if wrong: a TOO_SHORT message after a scale change.
- the template's own track starts at its bar, any other music at 0; a track id this version does not know means no music; music picked before the template loads is kept; the template's art and sounds are made alongside the looking — cost if wrong: none.
- three extra tests (musicThatCannotBeMadeIsSaidAndTheEditPlaysWithout, cardSlotsCannotBeReplaced, playPauseSeekAndStop), 19 in all; anUnreadableReplacementSaysSo first failed because FakeMediaProbe reads any unknown URI as a 3 s video — a test bug, fixed with probe.failing — cost if wrong: none.

### Task 15 — The template result screen

- reused the auto_edit strings that say the same words (Music, Duration, From your phone, the left-out plural, music failed, save failed) and template_missing, instead of seven template_* duplicates; added template_result_fallback_name for Edit/Export's fallback name — one wording per meaning, already translated — cost if wrong: a later wording change reaches both screens.
- the MISSING message has no snackbar: the empty state already says the template is gone — cost if wrong: none, the words are on screen.
- the summary sits under the playback bar, as on the Auto Edit and template screens, not after the rows — one layout for the three screens — cost if wrong: a layout move.
- a video slot shows the frame its footage starts on (VideoFrameRequest at atUs, so feature:autoedit takes coil.compose); photos and cards use MediaThumbnail; an unfilled slot shows a plus. Clips carry a number badge; cards show none ("Card N" is for screen readers); a slot being replaced shows a spinner and cannot be tapped again — cost if wrong: thumbnails decode one frame each.
- Texts row shows the one text's words (None when blank) or "N texts"; fields are 1-3 lines, capped at TextClip.MAX_TEXT by KeepFirst (Auto Edit's TitleLength, generalised); OptionRow became internal and its value is cut at 180 dp — cost if wrong: small.
- Music row says No music when none or failed, with Auto Edit's notes for preparing, finding the beat and failed; the sheet lists a chosen phone song first, then the template's track ("Template's music"), the other tracks, From your phone…, No music. Scale labels use the locale's number format; seconds round to the nearest, 0 only for an edit with no clips — cost if wrong: copy.
- collectSlotPicks clears TEMPLATE_SLOT_RESULT as it reads and drops what is not a pick; tests added beyond the brief: aSlotPickFromTheGalleryReachesItsSlot (VM, mutation-checked), oneTextShowsItsWords, aPhoneSongShowsByName, editWaitsWhileASlotIsReplaced, anEditWithNoClipsCannotBeSaved, aMissingTemplateSaysSo; test fix: waitForIdle before reading typed text — cost if wrong: none.

### Task 16 — Gallery modes for templates, and the template flow

- the route carries the limit (GalleryRoute.maxSelection = limit within 1..mode's limit) and GalleryUiState.maxSelection takes it to the toggle, the system pickers and the tray — a mode's fixed limit cannot know a template's slot count — cost if wrong: none seen; a route with no limit keeps the mode's.
- what the system photo picker returns is cut to maxSelection — older Android's picker back-port can ignore the limit it is given — cost if wrong: picks past the limit are left out silently, as the in-app gallery refuses them.
- TEMPLATE and TEMPLATE_SLOT hand the picks over unread, like Auto Edit; the result screen reads them with its own progress and messages — reading twice doubles the wait — cost if wrong: none.
- REPLACE_CLIP runs ImportMediaUseCase.replaceClip in the open session (one edit, one undo); a clip no longer there reads UNREADABLE → CannotUse, following relink; a refused video → TooShortToReplace; the gallery stays open on a refusal so another can be picked; its progress shows 'Checking' without a count, like relink — cost if wrong: a vanished clip says 'That file cannot be used' rather than that the project changed.
- the flow's steps are NavController extensions in app TemplateFlow.kt (openTemplate, openTemplateGallery, openSlotGallery, deliverGalleryPick, openGeneratedProject), each guarded by the current destination; galleryScreen.onPicked now gets the whole route; Auto Edit's save uses the same openGeneratedProject — testable without Hilt screens — cost if wrong: none.
- pickMusicForAutoEdit also opens from TemplateResultRoute; the song comes back under AUTO_EDIT_MUSIC_RESULT, which the result's view model already collects — one hand-back for both — cost if wrong: none.
- tests beyond the brief — aPosterOpensItsTemplateOnce, useTemplateOpensTheGalleryForItsSlots, theResultsMusicComesBackToIt, aSavedEditOpensOverTheTemplate; a six-mutation run (limit cut, TOO_SHORT branch, three guards, popUpTo) failed eight tests as expected, then the files were restored — cost if wrong: none.

### Task 17 — Replace and Save as template in the editor

- SaveTemplateDialog is (name, tooMany), without keepsAll — every template made leaves its slots' own media out (cards alone make none), so the note always shows and no later task reads the field — cost if wrong: one field added later.
- Replace sits after the timing tools, just before Transform (photo: Split, Duration, Replace; video: ...Speed, Volume?, Extract audio?, Replace); offline clips keep Relink and Delete; overlays get none, as replaceClipMedia is for main clips — the brief's 'after DURATION' read for videos as after the timing tools — cost if wrong: one list order.
- canSaveAsTemplate = ready, a video project, and a main clip that is not one of the app's ff-bg cards; the menu item (icon Templates) shows only then — mirrors TemplateMaker, which makes no template of cards alone — cost if wrong: an item hidden where a template could be made.
- the save runs on the app scope so it finishes if the editor closes; poster = the project's thumbnail file or none; a null template or failed store says TemplateSaveFailed; the dialog closes on Save; the summary read is not caught, as elsewhere in the app — cost if wrong: a message missed after closing.
- names are trimmed and cut to Template.MAX_NAME whole characters (a pair across the cut is dropped) for the dialog's start and again on save, a blank one falling back to the project's, so TemplateMaker's take(60) never splits one (its own take stays, pre-existing) — FfTextFieldDialog's maxLengthReject does not cut a starting value — cost if wrong: a name one character shorter.
- FfTextFieldDialog gained an optional label (above the field, and the field's content description); the full-templates text is a plural of TemplateStore.MAX_TEMPLATES like editor_fonts_full; the swap icon is Material Symbols swap_horiz through the existing converter (other drawables byte-identical) — cost if wrong: none.
- Replace opens the gallery through replaceClipFromEditor, guarded by the editor route (a second tap opens no second gallery); extra tests: EditorToolbarTest photo/offline/overlay, TemplateFlowTest replaceInTheEditorOpensOneGalleryForTheClip, aLongNameIsCutToATemplateNameWithoutSplittingACharacter (RED then GREEN); ToolPanelsTest and AudioPanelsTest exact lists gained replace; 11 mutations, 11 failures, files restored — cost if wrong: none.

### Task 18 — Stickers, Shapes and Frames in the editor

- the Stickers, Shapes and Frames panels are project panels (isForProject, in ART_TOOLS); like Sounds they stay open after an add so more can be added, and the added overlay is selected — matches the Sounds pattern — cost if wrong: one more tap to close.
- a frame starts at the playhead and runs to the project's end (addFrameOverlay), drawn at ArtSizes.forAspect(canvas) — the brief's addFrameOverlay — cost if wrong: a frame added late covers only the rest; it can be trimmed or moved.
- ShapeChoice starts as Snow, filled; setShapeColor ignores a colour that is not opaque (alpha 0xFF), as the twelve swatches are — cost if wrong: none for the panel, which only offers opaque colours.
- all twenty backdrop names (editor_backdrop_<id>) are added now, not only the twelve solids, because Backdrop.label is an exhaustive when; T19 uses the eight gradient names — cost if wrong: none (strings move one task earlier).
- icons add_reaction (Stickers), shapes (Shapes), filter_frames (Frames) and wallpaper (T19 Backgrounds, added now to save a second download); the commit includes core/designsystem and tools — cost if wrong: an icon swap later.
- panels are non-lazy (stickers a two-row sideways grid like Effects; shapes, swatches and frames single sideways rows) so every item is composed; tiles show the art only (no captions), on a neutral grey gradient so light and dark art both show; each tile's label is its content description; previews are drawn on Dispatchers.Default with produceState — cost if wrong: names show only to screen readers.
- an art asset's name comes from new ItemNames.sticker/shape/frame in the app's language; isReadable now remakes any app art (stickers, shapes, frames and backgrounds) with ArtLibrary.ensure — also covers template backgrounds — cost if wrong: a draw on open for a missing file.
- extra tests beyond the brief: aFrameTakesTheCanvasShape and theFramePanelOffersSixAtTheCanvasShape; the old exact tool lists (EditorToolbarTest, ToolPanelsTest, AudioPanelsTest) gain stickers/shapes/frames after overlay. 12 mutations, all caught; files restored and checked.

### Task 19 — Backgrounds and the canvas colour in the editor

- the canvas colour is rendered — CanvasFillEffect (frameflow_canvas.frag, premultiplied over, opaque) after the composition's last fit and before the texts, only when the colour is not black; LayerFinishEffect takes backdropArgb (uBackdrop) so a transition part's letterbox is the canvas too — the spec has clips fit over the canvas colour, and without it the canvas row would change nothing on screen — costs one GL pass a frame when the colour is not black
- the canvas row offers Black first, then the twelve colours (13 swatches, canvas_black) — a project starts black, and once changed it must be choosable again — costs one swatch
- tests split into BackgroundsTest (view model) and BackgroundsPanelTest (Compose); the panel test is thePanelShowsTwentyCardsAndTheCanvasColours, plus everyCardAndColourIsReadOutByName and two CompositionFactoryTest cases (fill before texts, none for black; transition part over the canvas) — the brief's six names stay as the core — costs nothing
- the nothing-selected toolbar is Split, Add, Overlay, Audio, Text, Captions, then Stickers, Shapes, Frames, Backgrounds, then Ratio — with eleven tools T18's order pushed Audio off a 400dp screen (AudioPanelsTest caught it); the everyday tools come first — costs nothing, T18's order was never released
- addArt takes the message for nothing added (NoRoom(OVERLAY) for overlays, none for cards) — addBackgroundCard is unchanged only for a non-image, a length under MIN_CLIP_US or an id collision, none of which the panel can cause — costs a silent no-op in a case that cannot arise
- card tiles are drawn in Compose from Backdrop's top and bottom colours (a vertical gradient, long side 64dp, hairline border), not from the bitmap renderer — BackdropArt draws the same vertical gradient — costs a mismatch only if BackdropArt's drawing changes
- core:media lint shows 4 UseKtx warnings in T3/T4's art files (ArtPainter, PlaceholderArt, StickerArt), which were not linted then; fixed in T21's lint step so this commit stays about backgrounds — costs one more lint run

### Task 20 — Device tests — a filled template, and a project of art, exported

- the two classes live in core/media's androidTest device/ package (com.frameflow.studio.core.media.device), beside every other device test and their helpers — the brief's path is the package root — costs nothing
- the workflow is unchanged — .github/scripts/media-tests.sh finds every class with @Test under androidTest, so the brief's Step 3 does not apply — costs nothing
- ArtDeviceTest adds aCanvasColourShowsAroundAFittedClip, aCanvasColourShowsAroundLayers and aTransitionIsSetOverTheCanvasColour (T19's device check: moss canvas, 4:3 clips letterboxed in 9:16, one-layer, layered and mid-wipe); TemplateDeviceTest adds theTenFontsLoad and draws the template's titles through BuiltinFonts then SystemFonts, as the app's font library does — T19's canvas fill and T6's font files had no device check — costs about a minute of emulator time
- the star is the app's amber (Backdrop.AMBER), the shape palette having no pure yellow; the red clip is zoomed x3 to fill the 9:16 frame and the heart sits up-left (0.3, 0.25, scale 0.4) so its clear corner is over the video and clear of the star — premises checked with a throwaway Robolectric probe (heart corner a=0, centre rgb(255,77,94); star centre rgb(242,169,34); Instant (0.5,0.95) rgb(248,247,243), centre and (0.133,0.344) clear), deleted before commit — costs nothing
- the template's length is checked to one frame as the brief says, tighter than the 50-100 ms other device tests allow; if CI shows the muxer's last frame pushes past it, T21 loosens it with a ruling — costs one CI round
- allArtDrawsWithinTenSeconds times the drawing alone (ArtPainter.draw, recycled in turn), and checks each picture's size and that it is not blank outside the timing — the brief measures drawing; file writing is the art library's — costs nothing

### Task 21 — Translations, docs, 0.5.1, verification and release

- the full suite is 2146 tests, 0 failed (Part A 1815); lint is at baseline (app 8, designsystem 2, all else 0) after core:media's four UseKtx warnings were fixed with createBitmap, withClip and withTranslation (T19's ruling); the preview APK reads versionName='0.5.1-preview' and is 5,658,441 bytes, 0.9 MB over 0.5.0 rather than the brief's 1.2 MB — the ten fonts are 1.55 MB uncompressed and compress in the APK — cost if wrong: none.

## Final review

A self-review (no subagent: none are used unless the owner asks) over a7829c1..aa71de4 — the template store (ids are checked against `[a-z0-9-]{1,64}` before they name files; writes are atomic, behind one `Mutex`), art URIs bounded by `ArtSizes`, the project file check, projects from 0.5.0 (the canvas colour field predates Part B), the builder's handling of blank texts, the seven Review Focus tests (all present and green), and the navigation tests. CI run 72 (build, and every device class including TemplateDeviceTest and ArtDeviceTest) succeeded and published build 72. Nothing Critical or Important, so no fix pass.

The plan's final checks: the preview APK builds; the navigation tests cover poster, gallery, result, slot hand-back, music, the editor's Replace and Back from each new screen; the full suite is 2146 tests with none failing (Part A: 1815); lint is at the baseline (app 8, designsystem 2, every other module 0); the app's pictures are drawn one at a time under `ArtLibrary`'s drawing `Mutex` (both `ensure` and `placeholder`); panel previews are drawn at tile size on `Dispatchers.Default`; placeholders are cached in `cacheDir/placeholders`; poster typefaces load in the view model, off composition. On the CI emulator (API 34, x86_64; run 73) `allArtDrawsWithinTenSeconds` drew all 64 pictures (30 stickers, 8 shapes, 20 cards and 6 frames, at 1080 × 1920 where sized) in **303 ms**, against its 10 s limit. The drawing runs on the CPU, and the emulator borrows the CI machine's, which is faster than a phone's; Phase 7 measures on phones.

Rulings made in the review:

- a project file naming a sticker, shape kind or frame this version does not know is refused by the file check, unlike unknown music, which opens offline — set aside: no older app reads newer projects today, and Phase 7 can relax it — cost if wrong: a project made in a later version would not open in 0.5.1.
- `allArtDrawsWithinTenSeconds` logs its drawing time as a warning (`FfDiag`), and the device-test script prints such lines for every class, passed or not — the plan asks for the measured time here, and a passing run printed nothing — cost if wrong: one more CI run.
- the device-test script clears the device log before each class, not once before all of them — run 73 showed the timing line again under every later class — cost if wrong: none; a failing class's log holds only its own lines.

## Minor issues left for later

- Task 19: a frame or card keeps the size it was drawn at when Ratio changes later; the fit letterboxes it over the canvas colour
- `ArtSizes.MAX_SIDE` is 4096, so a hand-edited project can ask for a 4096 × 4096 card (64 MB while it is drawn); the app itself draws at most the canvas's size. Phase 7's memory pass can lower the cap to the largest export size.
- The ten bundled fonts add about 0.9 MB to the APK (1.55 MB before compression); Phase 7's size pass can subset them to the characters the three languages use.
