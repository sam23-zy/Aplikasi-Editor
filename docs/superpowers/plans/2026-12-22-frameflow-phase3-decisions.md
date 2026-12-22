# FRAMEFLOW Studio — Phase 3 decisions

Decisions taken while building Phase 3 where the plan was silent, unclear or wrong, each with what it
costs if it proves wrong; then the final review, its one fix, and the minor issues left for later.
The [design](../specs/2026-12-22-frameflow-phase3-design.md) and the [plan](2026-12-22-frameflow-phase3.md)
remain the authority; this file records how they were applied. Later phases should read it before
changing the code these decisions touch. Earlier phases' decisions are in
[2026-12-21-frameflow-phase1-decisions.md](2026-12-21-frameflow-phase1-decisions.md) and
[2026-12-22-frameflow-phase2-decisions.md](2026-12-22-frameflow-phase2-decisions.md).

## Before Task 1

- Design §5 says "holding the picture shows the original"; the plan's T6 uses a press-and-hold Compare button — a hold on the picture conflicts with pinch-zoom and layer gestures, and a button is findable and works with TalkBack — cost if wrong: one more button in the top bar; the design doc is updated in T15.

## Rulings, task by task

### Task 1 — Colour and photo model

- The brief lists "an HSL value NaN" among the damaged documents, but ProjectJson cannot encode NaN (no special floats) — tested as a hand-edited file in decode_rejectsAnHslValueThatIsNotANumber instead, and an out-of-range HSL hue (2) in the damaged list — cost if wrong: none; both paths are refused.
- Note: editsSetUpdatedAt was added after the edits existed; proved by a temporary mutation (moveImageLayer without updatedAt → FAILED at PhotoEditsTest.kt:135), then restored.

### Task 2 — Colour maths, curves, LUTs and looks

- lutMatchesTheFunction's 2e-3 bound cannot hold where a look reaches 0 or 1 inside a 33-point cell (measured worst: vivid 0.0085, teal_orange 0.0085, warm 0.0080, cool 0.0078, dusk 0.0070; means ≤ 2.2e-4) — the test holds grid points to 1e-6, the mean to 1e-3 and the worst to 0.015 — cost if wrong: a look can differ from its formula by ~2/255 right next to pure white or black, invisible, and CPU and GPU share the same table so they still agree.
- Look tables (built-in and imported) keep outputs in 0..1 — so a look at 50% is halfway to the look as shown, not to an unclipped value, and the GPU can hold the table in 8 bits — cost if wrong: an imported LUT that deliberately outputs above 1 is clipped (none in SDR use).
- CubeLutParser also refuses data with no LUT_3D_SIZE (NOT_3D), a garbage line (BAD_NUMBER), LUT_1D_INPUT_RANGE (NOT_3D), and accepts LUT_3D_INPUT_RANGE as a domain — the brief names only the listed reasons; these map each other case to the nearest one — cost if wrong: a rare file is refused with a slightly different message.

### Task 3 — GPU colour shader and graded video clips

- ColorGradeEffect.isNoOp uses PreparedGrade.isIdentity rather than grade.isIdentity — a grade whose only content is a look that is missing on this device draws nothing new, so the pass is skipped; same output — cost if wrong: none visible.
- Media3's GlProgram binds one value per uniform (and rebinds "uHsl[0]"), so the 24-float HSL array is set with glUniform1fv after bindAttributesAndUniforms; float uniforms use setFloatsUniformIfPresent so a driver that drops an unused one cannot crash the draw — cost if wrong: none.
- The grade shader writes alpha 1 (pictures are treated as opaque); a transparent PNG photo shows black where it was clear — cost if wrong: a transparent base photo exports with a black background.
- The grade shader's HSL band lookup is written out band by band with constant indices (BAND(i) macro, if-chain over the band centres) instead of a loop over the bands — SwiftShader crashes on loop-indexed uniform arrays, and weaker mobile compilers may too; the result is the same as ColorMath's loop (SwiftShader and Mesa outputs within 1 level of each other on a 4x4 graded test) — cost if wrong: none. Fix commit c33cd63; RED: CI emulator crash + local SwiftShader segfault; GREEN: local SwiftShader draw ok (ES 2 and ES 3); CI to confirm.
- CI runs device test classes one at a time (.github/scripts/media-tests.sh), streams logcat to a file per class, and stops with "the emulator stopped answering during <class>" instead of hanging — cost if wrong: about 30 s more per class for Gradle start-up.

### Task 4 — Photo renderer and photo files

- The plan decodes the crop region once at regionSampleSize, which cannot upload when the region is wider than GL_MAX_TEXTURE_SIZE (any photo over 4096 px on a 4096-limit GPU) — files are read in tiles (PhotoGeometry.tiles, at most min(2048, max texture) a side, 8-pixel margins on the sample grid) and each tile is drawn as its own quad; formats with no region decoder are read whole within the texture limit — cost if wrong: more decode passes per export (one per tile).
- The grade vertex shader takes the frame position as its own attribute (aFrameCoord) instead of deriving it from the quad, so zoomed previews and tiles keep the vignette on the photo, not the screen; GradeGlProgram gains a quad draw and keeps the full-viewport one for Media3 — cost if wrong: none.
- Export framebuffers are drawn top row first (y flipped in NDC) so glReadPixels rows go straight into the bitmap with copyPixelsFromBuffer, instead of flipping rows on the CPU — cost if wrong: none.
- Layers decode for screens at a long side of at most 1024 (base photo 4096), keeping 20 layers within ~110 MB of GPU memory; files decode each layer at the detail its shown size needs — cost if wrong: a large layer zoomed in on screen looks softer than it saves.
- A layer whose picture cannot be read is left out of the preview and of the file (as Phase 1's offline media); a base photo that cannot be read fails with MEDIA_MISSING — cost if wrong: a saved photo can lack a layer whose file was deleted.
- Added PhotoSpecTest (of_takesTheBasePhotoItsEditsAndLayers, of_withoutAPhotoIsNull), tiles_coverTheRegionWithinTheTextureLimit, fit_letterboxesTheFrameInTheBox, regionSampleSize_neverDecodesBelowTheTarget, sourceCorners_inARegionAreRelativeToIt and device test tiledExportMatchesOneTile beyond the brief's list — cost: none.
- DeviceMedia.colourAt also names green and white (only red, blue and black before) — cost: none.

### Task 5 — Looks library (imported LUTs and presets)

- The index is read on the IO dispatcher in the application scope when the library is made (lists start empty and fill), and every change waits for that read; the brief's constructor shape gained @LooksDir root and the scope — the brief asks for reading on IO, and the library is built on the main thread by Hilt — cost if wrong: an import in the first instant after launch waits for the index.
- Added LookLibrary.warm(choices) (parses named imported tables on IO into the LRU) — lut() is synchronous (LutSource) and the editor builds compositions on the main thread, where parsing a 64-point cube would take hundreds of ms; Tasks 7/8 call warm before setting a grade with an imported look — cost if wrong: one extra suspend call per look change.
- lut: ids are checked against [A-Za-z0-9_-]{1,64} before a file path is made, and a stored table is resampled to 33 on read (as the brief's size-33 assertion needs) — cost if wrong: none.
- lut_missingImportedLutIsNull checks a fresh library instance after the file is deleted, since the importing instance keeps the parsed table in its LRU (a deleted file does not unload a table already in use) — cost if wrong: none.
- Added tests importLut_unreadableFileSaysSo, renameLut_changesTheName, warm_readsAStoredTableBeforeItIsAskedFor, lut_idsThatAreNotNamesAreRefused beyond the brief — cost: none.

### Task 6 — Photo editor — canvas, tools, crop, compare, cover

- The view model owns the PhotoPreview (made by an injected PhotoPreviewFactory, exposed as photoPreview, released in close()) and PhotoCanvas takes it as a parameter — the decoded texture outlives a turned screen and tests pass a fake — cost if wrong: a preview object per open photo project (its GL thread starts only with the first surface).
- Added the PhotoPreview interface and PhotoPreviewFactory in core:media beside PhotoPreviewRenderer — the brief named only the renderer; the interface lets the screen be tested without GL — cost if wrong: one more type.
- The crop editor's still is still the Coil ThumbnailRequest at 1280 px (ungraded), not the GPU renderer — CropEditor is shared with video clips and is about geometry — cost if wrong: the crop screen shows the photo without its colour.
- The preview is scissored to the photo's frame and drawn on a see-through TextureView (cleared to transparent), so the canvas colour shows around the photo and layers are cut at the frame as in the file — cost if wrong: a little compositing work per frame.
- Compare is left out of the top bar (not disabled) while Crop is open or the photo cannot be drawn; Undo/Redo now show for photo projects too; compare state lives in EditorContent (not saved) — cost if wrong: Compare is released by a turned screen.
- An offline photo keeps Info in the tool row (its details come from the project) but not Crop — cost if wrong: none found.
- Canvas zoom — the frame fits inside spacing.md of the canvas; pinch/drag 1–5×, double tap 2.5× about the tap, the photo always covers its fitted frame; zoom survives a turned screen and resets when the turn or crop changes — cost if wrong: feel only.
- PhotoCoverRenderer is a fun interface in feature:editor bound to PhotoExporter.jpeg (512 px); coverSpec starts at the opened spec so opening and leaving renders nothing; a null JPEG, IOException or vanished project keeps the old cover — cost if wrong: a cover left stale after a crash until the next edit (deferred minor).
- selectLayer is not an edit; a selected layer that disappears (removed, undone) clears the selection in publish() — cost if wrong: none found.
- PhotoPreviewRenderer.release() closes its GL thread from the GL thread after queued work (GlThread.close handles its own looper), and a surface handed over with no GL thread is kept and released at detach — cost if wrong: a SurfaceTexture left to its finaliser on a device without EGL.
- The two Phase 1 photo screen tests moved from EditorContentTest into PhotoEditorTest (infoShowsTheDetails, offlinePhotoOffersRelink); the "tools arrive in Phase 3" line and its string are gone in all three languages; Info/Compare/Original added in English, Malay and Indonesian now — cost if wrong: none.
- Tests not watched failing before their code — PhotoPreviewTest (frameOnSurface was written before compaction) and PhotoLayoutTest (written first, first run after the code); checked instead by breaking PhotoZoom.clamped(): 2 of 8 failed (panningStopsAtThePhotosEdge, atScaleOneNothingPans), then restored — cost if wrong: weaker evidence for those two files.
- Extra tests beyond the brief — aPhotoProject_hasAPhotoPreview_releasedOnClose, selectingALayerThatIsGone_clearsTheSelection, aCoverThatCannotBeRendered_keepsTheOldOne, anOfflinePhoto_hasNoSpec_andCannotBeCropped, photoToolsOpenWithoutAClip, cropOpensOnTheCurrentTransform_andDoneWithoutAChangeAppliesNothing, PhotoLayoutTest (8), PhotoPreviewTest (4); undoRestoresThePhotoEdit flushes with onStop() before reading the saved project (it first read an unsaved document).
- 22 Material Symbols icons added for Phase 3 (tools/icons/icons.txt, FfIcons) in one go, ahead of the panels that use them — cost if wrong: unused drawables until Tasks 7–13.

### Task 7 — Adjust, HSL and Curves panels (photos and clips)

- AdjustPanel keeps its own pending grade, dropped whenever the grade it is given changes (the edit arriving, or an undo) — the slider holds its value between release and the edit — cost if wrong: none found.
- Reset all clears the adjustments, HSL shifts and curves and keeps the look, which belongs to the Filters panel; HSL and Curves each have a Reset for the chosen band or channel — cost if wrong: one more tap to drop a look.
- No double tap to reset a slider (design §5 has it; the plan names Reset buttons) — the slider's own tap-to-position takes taps, and Reset sits beside every slider — cost if wrong: one gesture missing.
- HSL swatches and the red/green/blue curve colours are computed from the band's hue (Color.hsl) — they show the data, so "no new colours" is read as no new theme colours — cost if wrong: a swatch palette to add to the design system.
- A dot under an adjustment, HSL or Curves marks the ones in use; the twelve adjustments are a scrolling row of Tab-role choices — cost if wrong: none.
- CurvesEditor also removes an inner point on double tap (design §5), restores the curve when a drag is cancelled, and adds a point only for a tap at least 24 dp from every point; it is a 180 dp box with a 14 dp edge so the ends can be reached — cost if wrong: feel only.
- The preview composition is built with an injected @DefaultDispatcher (tests pass the main test dispatcher) under collectLatest, and handed over with the playhead as it is then — cost if wrong: none found.
- ToolPanel gained resetLabel for "Reset all"; ToolPanelsTest's pinned tool lists now include adjust after crop (an intended change, not a regression).
- Extra tests — adjustPreviewsLiveOnTheCanvas_andCommitsOnRelease (PhotoEditorTest), aPhotoProjectOpensAdjust_unlessItsPhotoIsOffline (first failed on a test bug: media are checked again only on a start after a stop), clipAdjustCommitsOnRelease (ToolPanelsTest; written after the wiring, so not watched failing); photoToolsAreCropAndInfo became photoToolsAreCropAdjustAndInfo.
- 29 strings added in English, Malay and Indonesian now (adjustment, band and channel names, Reset all, curve hint) — Task 15 reviews the wording.

### Task 8 — Filters panel, LUT import and presets

- Thumbnail pictures come from a new LookPictureSource/MediaLookPictures in core:media (MediaBitmaps and PhotoDecoder are internal there). A photo is decoded with PhotoDecoder at a sample size for its crop, and each thumbnail pixel reads it through PhotoGeometry.storedPoint, the renderers' own mapping, so rotation, flips and crop match; a video frame comes from MediaBitmaps.videoFrame, which VideoFrameFetcher uses underneath, not through Coil — cost if wrong: none found.
- A clip's thumbnails use its frame at the playhead as the panel opens, kept while the panel stays open — cost if wrong: they do not follow scrubbing while open.
- LookShelf draws None, presets, imported looks and the 12 built-ins on @DefaultDispatcher, 4 between updates; a thumbnail is kept while its picture and grade stay the same, a look tap or intensity change draws nothing again, and closing the panel lets them all go — cost if wrong: none found.
- missingLook asks the library for the look's table after warming it (not whether the list names it), so a LUT whose file is gone also counts as missing — cost if wrong: none found.
- FiltersPanel gained onPreview (not in the brief's signature) so a photo's intensity previews live like Adjust; clips commit on release only — cost if wrong: none.
- The selected tile is a preset whose whole grade matches, else the look, else None; tapping the look already on keeps its intensity — cost if wrong: none.
- Delete asks first, for looks (other projects lose them) and presets alike; the long-press menu is also offered to TalkBack as custom actions; Save preset is off for an unchanged grade; names are cut at LookLibrary.MAX_NAME (40) — cost if wrong: one more tap.
- A picked file whose name is known must end in .cube (any case), else "Choose a .cube file." and nothing is read; a provider that names nothing lets the parser decide, named by its TITLE or else "LUT". The picker takes */* since .cube has no agreed type; no file app shows a message — cost if wrong: an unnamed look reads "LUT" until renamed.
- Library writes (import, save, rename, delete) run in the app scope so they finish if the editor closes; an import puts its look on what Filters is open for only while the editor is still open — cost if wrong: none.
- 41 strings (look names, panel, dialogs, the refusal reasons, plurals for full libraries) added in English, Malay and Indonesian now; Task 15 reviews wording.
- ToolPanelsTest's pinned lists now include filters after adjust, and its click-every-tool loop scrolls to each tool first (eight tools overflow the test screen; the row scrolls); photoToolsAreCropAdjustAndInfo became photoToolsAreCropAdjustFiltersAndInfo — intended changes.
- Three older lint warnings in core:media (UseKtx in PhotoDecoder and PhotoExporter) fixed while there; editor and media lint now report nothing.
- Extra tests — LookPicturesTest (5), theSourceIsLeftAsItWas, aLutWithoutAKnownName_isStillTried, aFullPresetLibrarySaysSo, theFiltersPanelShowsEachLookOnThePicture, aClipShowsTheLooksOnItsFrameAtThePlayhead, aLookThatIsNotOnThisDeviceIsReported, clipFiltersCommitToTheClip, importLutAndSavePreset. The first green run caught openTool not telling the shelf (fixed in the code) and an intensity drag that began on the slider's very edge, where the test's press missed the track (the test now starts inside).

### Task 9 — Image layers

- addImageLayers added a picture's asset again when it was already in the project (found by the new model test addImageLayers_reusesAnImageAlreadyInTheProject); it now adds each asset once, and addLayers maps a picked photo to the project's asset with the same URI first, as adding clips does — cost if wrong: none.
- addLayers' imported counts the layers actually added; videos, unreadable photos and photos past 20 layers count as skipped ("N items couldn't be added"). The gallery keeps the brief's 10 per pick; the panel's Add image is off at 20 layers and says "Up to 20 layers" — cost if wrong: with 15 layers, picking 10 adds 5 and reports 5 not added.
- With a layer picked, every canvas gesture moves it, wherever it starts (a small layer can still be pinched); with none picked the canvas zooms as before; in Layers taps pick layers, so double-tap zoom is off there. Past the touch slop the layer catches up with the fingers at once instead of lagging by the slop — cost if wrong: zooming the view in Layers needs a tap on empty space first.
- One draft layer in the photo editor, shared by the canvas gestures and the opacity slider, is drawn live and dropped when the edit arrives; a gesture or slider release is one edit — cost if wrong: none.
- Layers opens only while the photo can be opened, like Crop, Adjust and Filters — cost if wrong: layers of a photo that is gone can be removed only after relinking it.
- Panel rows are top first; the thumbnail and name pick the layer and the opacity slider stands apart, so TalkBack reads them separately. Bring forward, Send backward and Delete act on the picked layer and are off with none picked or at the end of the stack; Delete does not ask (undo is there, as for clips). A layer whose picture is gone says "Not on this device" and offers Relink (the existing photo relink) in place of its slider — cost if wrong: none.
- Layers added from the gallery come back picked (the top new one). The view model notes the layers there are as Add image opens the gallery, so a return from relinking changes no pick; the note is kept in memory only, so after the system ends the app in the gallery nothing is picked — cost if wrong: one tap.
- Not in the brief — TalkBack gets the picked layer as "Layer <name>" with eight actions (move 5% of the photo each way, size ×1.1 or ÷1.1, turn 15° either way), each one edit — cost if wrong: none.
- The frame is a 1.5 dp accent line over a 3 dp dark edge with dots at the corners, hidden while Compare is held. Its shape uses the asset's upright size; the renderer reads the file's own bounds, the same unless the file changed after it was added — cost if wrong: a frame slightly off a picture replaced in place.
- layerMoveIsOneUndoStep and deletingALayerRemovesItsPhoto_unlessAnotherLayerShowsIt passed before any change: the view model already did both (Tasks 1 and 6); kept as the brief names them. The canvas tests are what check that a gesture is one edit.
- lint, now run on every module, found that DefaultLookLibrary (Task 5) used InputStream.readNBytes, which Android has only from 13: with minSdk 26, importing a LUT would crash on Android 8 to 12. Replaced with a bounded read loop and added importLut_aFileOverTheLimitIsRefusedUnread_andOneAtItIsRead (that path had no test). The JVM tests cannot show the crash (the JDK has the method), so the lint error was the failing check — cost if wrong: none.
- Lint on every module now has no errors; warnings left are older and minor: Kotlin 2.5.0 is out, localeConfig says "id" while the folder is values-in (Android treats them as one), a v26 mipmap folder, an unused colour and two long icon paths.
- Extra tests beyond the brief — model reuse, addLayers videos/known/limit, LayerGestures (limits, kept fields, turn and shape, square default), LayersPanel (tap picks, ends of the stack, 20 at most, missing picture), canvas (drag live then one edit on lift, pinch, twist, tap picks or clears, no pick means no move, nothing outside Layers, TalkBack actions, live opacity), view model (Layers needs the photo, gallery layers come back picked, nothing new picks nothing). The pinch, twist and TalkBack tests were written after the code; each was seen to fail with the code broken on purpose, then restored.
- photoToolsAreCropAdjustFiltersAndInfo became photoToolsAreCropAdjustFiltersLayersAndInfo now that Layers is shown — intended. 17 editor strings and the gallery title added in English, Malay and Indonesian; percentLabel added and volumeLabel uses it.

### Task 10 — Export engine

- VideoExporter also takes the EncoderCatalog (the brief lists context and factory only), because the bitrate it asks the encoder for is ExportRules.videoBitrate, which is clamped to the catalog's range — cost if wrong: none.
- Export progress is 0 at once, then each higher percent the 250 ms poll sees (at most 99), then 100 when Transformer completes; values only go up, so the unlimited buffer holds at most 101 and neither 0 nor 100 is ever dropped (conflate could drop them) — cost if wrong: none.
- Failure reasons — a full disk anywhere in the cause chain (ErrnoException ENOSPC, or "ENOSPC"/"No space left" in a message) is NO_SPACE first; then Media3 codes 2xxx (reading the source) MEDIA_MISSING, 3xxx-6xxx (decoding, encoding, frame or audio processing) ENCODER, others UNKNOWN; nothing left to export (every clip offline) MEDIA_MISSING. GallerySaver throws ExportFailure the same way — cost if wrong: an unusual input error reads "media missing".
- On Android 8-9 the copy goes into public Movies|Pictures/FRAMEFLOW as "Name.ext", else "Name (1).ext" and on (claimed with createNewFile), and is scanned; if the scanner gives no uri within 10 s the file is added to MediaStore by its path, so Share and Open still get a content uri. That path runs only on Android 8-9, which CI's API 34 emulator is not: it is covered by Robolectric tests at SDK 28 — cost if wrong: a save on Android 8-9 fails only on a device bug Robolectric cannot show.
- Not in the brief — lint's UsableSpace check: ExportSpace.hasRoomFor(context, dir, bytes) asks StorageManager, when free space is short, whether clearing cached files would give enough, and if so has the system clear them (allocateBytes), as Android asks of apps about to write large files. The rule stays 2x plus 50 MB. A StorageSpace interface lets the tests give the volume's numbers — cost if wrong: an export clears other apps' caches on a nearly full device, which the system would do anyway when space ran out.
- ExportSpace is its own file (ExportSpace.kt), with exportDir as ExportSpace.exportDir(context); hasSound takes an optional offlineAssetIds; ExportRules.target(aspect, settings) gives the export frame (the project's shape at the chosen resolution and rate) for the exporter and the sheet — cost if wrong: none.
- File names — characters file systems refuse (\ / : * ? " < > | and control characters) become "_", runs of white space one space, leading dots and spaces go (no hidden files), the name is cut at 80 characters but never inside an emoji, and an empty name is "FRAMEFLOW"; the time is written with ASCII digits whatever the language — cost if wrong: none.
- The frame-drop effect is each video clip's first effect, as the brief says. Media3 1.11 applies clip speed to sample times before any effect (SpeedChangingMediaSource), so a 2x clip at 30 fps is thinned to the chosen rate too. Photos get the chosen rate; preview neither thins nor changes rates — cost if wrong: none.
- An export keeps the preview's one audio-and-video sequence, so a project without sound gets a silent AAC track from Media3; the sheet hides the audio choice then (Task 13). photoOnlyProjectExportsAtTheChosenFrameRate (not in the brief) checks on the emulator that a photo-only project exports at all — cost if wrong: a silent track a few kB long.
- The encoder-capabilities test became EncoderCatalogTest (its tests carried over; portraitIsAskedTheOtherWayRound... renamed eitherOrientationCounts); VideoEncoderCapabilities stays as the catalog's H.264 view for Settings, bound through the catalog — cost if wrong: none.
- Extra tests beyond the brief — model values (codec types, quality factors, photo formats); catalog per-codec answers, bitrate range across encoders, read once, unreadable list, the H.264 view, reading AVC and HEVC encoders from the device list; every table step, no range, shape-dependent sizes, the export frame, name rules (local time, nameless, hidden, cut); hasSound; composition export size, photo rate, thinning first, preview default; failure reasons; space (usable, clearing cache, not enough, cannot clear, unmade folder, real device, export folder emptied); Android 8-9 saving. Device: photo-only export and progress order in every export. bitrateIsNearTheRequest uses a new test video of turning noise, because flat colours compress far below any requested bitrate. The thinning order and NO_SPACE precedence were each broken on purpose and the tests failed, then restored.
- CI media-tests showed 30 fps footage exported at 24 still at 30 fps — Media3 1.11.1's default frame-drop effect queues the previous frame whenever one input step is nearer the target step than two, so it drops nothing above two thirds of the footage's rate (30→24, 30→25, 60→50); replaced by FrameCapEffect (a PassthroughShaderProgram keeping the first frame of each 1/rate slot, grid from the clip's first frame, slots a quarter early so 2:1 never sits on an edge, reset per clip; frames are never moved or made up) and the design line amended — cost if wrong: thinning by an uneven ratio (30→24) gives uneven frame spacing (a variable-rate file), no frame is retimed.
- bitrateIsNearTheRequest failed on CI (asked 1.5 Mbit/s, the white-noise file came out at 6.36) — Media3 logs that the requested bitrate is used and clamps it to the encoder's range; noise is beyond what the emulator's software encoder can squeeze within its coarsest step (even x264 needs 1.19 Mbit/s at QP 40 for it); the test is now bitrateFollowsTheRequest on a soft moving texture rendered at 8 Mbit/s: Smaller and Higher each within 0.3×–2.5× of their requests, and Higher at least 1.25× Smaller, which also fails if an encoder ignores the request — cost if wrong: an encoder that cannot meet a request on very busy footage still overshoots it.

### Task 11 — Export defaults in Settings

- A saved H.265 on a device with no HEVC encoder shows, and starts exports at, H.264 (settingsState keeps the saved value; exportCodecs is H.264 plus H.265 only when EncoderCatalog.has) — the choice survives moving the settings to a device that has it — cost if wrong: none.
- Photo quality is hidden while the photo format is PNG, which keeps every detail; the saved quality stays for JPEG and WebP — cost if wrong: one fewer row to find.
- setPhotoQuality requires one of PHOTO_QUALITIES, like the other list settings; stored values off the list fall back to 92 — cost if wrong: none.
- The New projects note no longer says export "arrives in Phase 3"; it says a project's export starts at its resolution (all three languages) — cost if wrong: none.
- Added aPhotoQualityNotOnTheListIsRefused, aSavedH265ReadsAsH264OnADeviceWithoutIt, exportChoicesAreShownAndPersist, codecQualityAndPhotoQualityCanBeChosen, withoutH265OnlyH264IsOffered and pngHasNoPhotoQuality_asItKeepsEveryDetail beyond the brief's list; SettingsScreenTest and the import test's settings fake gained the new constructor argument and setters — cost: none.

### Task 12 — Export manager and background service

- ExportManager implements a new ExportController interface (state, start, cancel, dismiss), bound in its own Hilt module (ExportControllerModule); the service, and the screens to come, depend on the interface — so the service test swaps in a fake controller with @UninstallModules + @BindValue instead of driving a real manager with a stored project — cost if wrong: one more type, nothing a person sees.
- The engines sit behind ExportEngine (workDir, hasRoomFor, renderVideo, renderPhoto, save, folderName) and ExportServiceStarter, implemented by MediaExportEngine and AndroidExportServiceStarter over VideoExporter, PhotoExporter, GallerySaver and ExportSpace — those are final classes, and the manager's rules (space, clean-up, reasons, names) had to be tested without a GPU, an encoder or MediaStore — cost if wrong: a thin adapter to keep in step with the engines.
- The free-space check runs before the service starts, as the brief orders, so an export refused for space shows its failure on the Export screen only, with no notification — the person is on that screen when they tap Export — cost if wrong: none expected.
- A photo's size before it is written is bounded at 4 bytes a pixel for PNG and 2 for JPEG and WebP (the design gives no photo estimate) — cost if wrong: on a nearly full phone a huge photo could be refused that would have fitted, or a save fails with "no space" after rendering instead of before.
- A project that is missing or unreadable fails as MEDIA_MISSING ("A file it uses is missing or can't be read") — the project's own file is one the export uses; the editor normally prevents the case — cost if wrong: a general message where a specific one could be.
- Compress renders an in-memory one-clip document that is never stored, on a canvas of the video's own reduced shape (CanvasRules.photoAspect), and saves as ExportRules.compressedName(title) = "<name without its extension> compressed.mp4" (new, with compressedNameKeepsTheVideosNameWithoutItsExtension) — the design's "<name> compressed.mp4" and "No project is created" — cost if wrong: Task 14 must pass the video's name as the job title.
- ExportService calls Service.startForeground(id, notification, type) itself on Android 10 and later instead of ServiceCompat.startForeground — androidx.core 1.20.0's Android 14 branch masks the type with 0x40000FFF, which turns mediaProcessing (0x2000) into 0 (found by runningStateIsForegroundWithProgress: type 0, not 8192); Android 15 would then start the service with no type — cost if wrong: none; it is ServiceCompat's call without the mask.
- ExportManagerTest runs under Robolectric — SavedKind's folders come from Environment.DIRECTORY_MOVIES and DIRECTORY_PICTURES, which are null in plain JVM tests, so SavedKind failed to initialise (ExceptionInInitializerError, swallowed as a suppressed exception) and every job stalled at Running 0 — cost if wrong: a few seconds of test time.
- FakeProjectRepository's helper document(id), the stored document, is renamed stored(id) so the new ProjectRepository.document(id) can be its override; its 25 uses in four feature tests follow — cost if wrong: none, test code only.
- ExportService also handles Android 15's onTimeout (the system's time limit for dataSync and mediaProcessing): it leaves the foreground and stops, as the system requires within seconds, and the export carries on while the app lives — cost if wrong: an export running past that limit (hours) ends without its notification.
- The failure reasons' sentences (no space, a missing file, the encoder, anything else) are strings of feature/export now, used by the "Export failed. …" notification, for Task 13's failure screen to reuse — cost if wrong: none.

### Task 13 — Export screens

- ExportEngine gains photoSizes(spec), delegating to PhotoExporter.sizes, so the sheet's view model is tested without a GPU — cost if wrong: none.
- The video sheet offers only values that make a valid export with the rest of the choice (resolutions at the chosen rate and codec, rates at the chosen resolution and codec, codecs that make both), as the design words it, so no pick ever needs undoing; reaching 2160p where it is made only at 30 fps means lowering the rate first — cost if wrong: one more tap in that case.
- The sheet starts at the project's resolution at its frame rate or the nearest lower rate an encoder makes it at; the codec from Settings gives way to H.264 before the resolution gives way; failing that, the largest size made (VideoChoices.initial) — cost if wrong: a 2160p60 project on a phone that makes 2160p only at 30 starts at 2160p 30, not 1080p 60.
- Audio starts at 192 kb/s; there is no setting for it — cost if wrong: none expected.
- The estimate, and the manager's free-space check (VideoChoices.estimateBytes, shared), count only the clips that can be read, as the export leaves offline ones out; Task 12 used the whole timeline (offlineClipsAreLeftOut now checks it) — cost if wrong: none.
- Quality is three rows, each with its Mbit/s, rather than chips, so every bitrate is in view — cost if wrong: a taller sheet.
- A photo export shows "Saving the photo…" with a moving bar instead of a percent: the photo exporter reports no progress, and 0% would not be true — cost if wrong: none.
- The screen shows a running export whatever it is (one at a time), and a finished or failed one only on its own project's screen; leaving the screen after a result dismisses it, so the next Export opens on the choices; Try again runs the same export again — cost if wrong: the result of an export started elsewhere (Compress, another project) is not shown there; its notification says it.
- Notifications are asked for at each Export while not granted, with no stored flag; Android itself stops showing the request after two refusals — cost if wrong: a person who refused once is asked a second time.
- On Android 8 and 9 a refused storage permission shows "To save into your gallery, allow FRAMEFLOW to use storage." and nothing starts.
- The editor's Export is an accent-tinted icon button before More, not a text button: the top bar already holds Back, the name, Compare (photos), Undo, Redo and More, and a labelled button would squeeze the name to a few letters on a 360 dp phone — cost if wrong: less obvious than a labelled button.
- A project that cannot be exported says why: nothing readable in it (empty or offline), the project or its photo unreadable, or no encoder for any size — cost if wrong: none.
- NavigationTest.exportOpensFromTheEditor opens the real editor on a project made through the injected repository (its clip offline), waiting for Home and for the editor's project to load (waitUntil) — cost if wrong: none, test only.
- Note: KSP deadlocked twice with two KSP tasks in one daemon (a wrong import in ExportViewModel made both stall in KotlinSymbolProcessing.execute); stopped those builds, ran the KSP tasks with --max-workers=1, then the tests as usual.

### Task 14 — Compress

- The gallery hands the picked video back as a uri without probing it (GalleryEffect.Picked), and the Compress screen probes it itself, so a Compress screen restored after the process was killed reads the video again — cost if wrong: an unreadable pick is reported on the Compress screen (with Back to Home) rather than in the gallery.
- Back from Compress goes where the gallery was opened from (Home), as for Trim and Speed: the gallery is popped when Compress opens — cost if wrong: picking another video means tapping Compress again.
- Compress has no frame-rate choice (the design lists resolution, quality and codec): the copy uses the lowest export rate at or above the video's own (29.97 → 30, 15 → 24, faster than 60 → 60), so every frame is kept; a lower rate only when no encoder makes anything at that one — cost if wrong: no way to make a 60 fps video smaller by halving its rate.
- The video bitrate of a compressed copy is capped at the video's average bitrate (size over length) less the new sound, via a new VideoExportSettings.maxVideoBps used by the encoder, the estimate and the free-space check alike, so Compress never makes a file larger than the video; with the cap, qualities above it show the same Mbit/s — cost if wrong: an already-small video shows the same size for two or three qualities.
- Compress starts at the largest size an encoder makes no larger than the video, in the codec from Settings unless H.264 makes a larger size, in the quality from Settings; sound at 128 kb/s (not the export sheet's 192), with no audio choice — cost if wrong: sound a little less clear than an export's.
- A video whose short side is below 480p (the smallest preset) says "This video is already small" with Back, as Compress never enlarges — cost if wrong: a 360p video cannot be made smaller by bitrate alone.
- When the video's size is unknown (0), there is no cap and the estimate reads "About X" alone, and the facts line leaves the size and bitrate out — cost if wrong: none.
- The export screen's progress, result and choice parts became internal (ExportRunning, ExportDone, ExportFailed, ChoiceGroup, QualityRow) and are shared by Compress, so both screens behave alike — cost if wrong: none.
- NavigationTest.compressGoesThroughTheGalleryToItsScreen goes the whole way: a Robolectric content provider serves one video at MediaStore's authority, the media permission is granted, the video is picked and Compress opens; Robolectric cannot decode the file, so the screen shows "This video can't be read" and Back returns to Home — cost if wrong: none, test only.
- Note: ExportManagerTest.compressChecksSpaceForTheCappedCopy was added after the cap was in place (it passed at once): it pins that a Compress job's free-space check uses the capped estimate; the cap's own RED was ExportRulesTest.aCapKeepsTheVideoBitrateAtOrBelowIt.

### Task 15 — Translations, docs, full verification, release

- Key parity across en/ms/in has 0 problems; strings left the same as English are technical terms or units (H.264, H.265, AAC, JPEG, PNG, WebP, LUT, HSL, Mbit/s, 1080p…). Agreed terms checked in use: ms Penapis, Lapisan, Eksport/Mengeksport, Mampatkan; in Filter, Lapisan, Ekspor, Kompres. The Malay Home tool "Mampat" became "Mampatkan" to match the Compress screen's title and button — cost if wrong: none.
- The README's Compress line promises only what the app controls — never above the video's own resolution or bitrate, every frame kept — and design §8 now notes an encoder can overshoot its target a little; Task 14's "never larger" wording assumed exact rate control — cost if wrong: none; the stronger claim could be false on some encoders.
- Design §5–§9 gained as-built notes rather than rewrites: Compare is a hold button in the top bar (order Compare, Undo, Redo, Export, More), double tap zooms to 2.5×, Reset all keeps the look, 20 layers in all, Export is an accent icon, quality as three rows, the sheet's initial choice, offline clips left out of the estimate, the photo's moving bar, results shown on their own project's screen, the permission behaviour, Compress as built (no frame-rate choice, the bitrate cap, 128 kb/s sound, TOO_SMALL/UNREADABLE/NO_ENCODER) and Settings' H.265/PNG rules — cost if wrong: none.
- Lint on every module shows only the older warnings already deferred (app: GradleDependency ×5, UnusedTranslation for values-in vs localeConfig "id", ObsoleteSdkInt, UnusedResources ff_canvas_light; designsystem: VectorPath ×2) — the locales_config recheck: Android treats "in" and "id" as one language and AppLanguageSettingTest passes, so it stays deferred — cost if wrong: none found.

## Final review

A review of the whole branch by its author (no independent reviewer was used), which is weaker than a
fresh review. It read the export manager, service, engine and gallery saver, the video and photo
exporters, the GL thread, photo preview and renderer, the LUT parser and library, the Export and
Compress view models, the encoder catalog and export rules, the project-file checks for colour and
layers, and the editor's open, close and cover paths; it checked that the tests the plan's Review
Focus names exist, and that CI is green.

Fixed:

- CI could hang until its 45-minute limit, publishing no APK, when two modules' KSP tasks ran at once (run 28: :feature:editor:kspDebugKotlin and :feature:export:kspDebugKotlin started 0.1 s apart and never finished; the same stall twice locally in Task 13) — every KSP task now holds one shared build service with maxParallelUsages 1 (build-logic KspOneAtATime.kt, applied where KSP is applied); other tasks still run in parallel — check: KSP task spans recorded by an init script, 20 overlapping pairs before → 0 after (RED→GREEN), suite 843/843, preview APK builds.

Rulings:

- Memory and performance were not profiled on a phone (no device or KVM here); the budgets are in the code and its tests — layers decoded at most 1024 px for the screen, the base photo within the GPU's texture limit, export sizes capped by the texture limit and free memory, 96 px look thumbnails — and CI's emulator runs real colour and export checks — cost if wrong: a low-memory phone could stutter, or fail a very large photo export with the general reason; Phase 7's device testing covers it.
- Turning the phone in the photo editor was not tried on a device; read from the code: the view model keeps the preview, a new TextureView attaches its surface and is drawn at once, and the old one's detach is queued first on the same GL thread, so it cannot drop the new surface — cost if wrong: a blank photo until the next touch; Phase 7's device tests should cover rotation.

## Minor issues left for later

- A Cancel tapped in the instant after the gallery copy finishes leaves the saved file in the gallery while the screen shows the export as cancelled.
- The photo preview makes its GL context on the main thread when its surface appears (normally tens of milliseconds; a driver that never answers would hold the screen up to the 10 s set-up limit).
- An imported LUT that is not among the 8 cached tables is parsed on the main thread when an export builds its composition — a short pause as the export starts.
- A silent video's compressed copy, and the export of a project without sound, carry Media3's silent AAC track; its size was not measured on long videos.
- A photo project's cover can stay stale after the app is killed before the editor stops, until the next edit and stop.
- Lint warnings left from earlier phases: VectorPath (design system), unused `ff_canvas_light`, an obsolete `mipmap-anydpi-v26` folder, newer dependency versions available, and UnusedTranslation for `in` (the language list names Indonesian by its modern code `id`).
