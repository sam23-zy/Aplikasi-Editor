# FRAMEFLOW Studio — Phase 4 Part B decisions

Decisions taken while building Part B of Phase 4 where the plan was silent, unclear or wrong, each
with what it costs if it proves wrong; then the final review and the minor issues left for later.
The [design](../specs/2026-12-22-frameflow-phase4-design.md) and the
[plan](2026-12-22-frameflow-phase4b.md) remain the authority; this file records how they were
applied. Later phases should read it before changing the code these decisions touch. Part A's
decisions are in [2026-12-22-frameflow-phase4a-decisions.md](2026-12-22-frameflow-phase4a-decisions.md).

## Before Task 1

- Tasks 3 and 14: canReverse(clipId) stays a document rule (video, ≤ 60 s source, not offline); the editor ANDs it with the same playhead-outside-overlap check canSplit uses, and EditorUiState gains canReverse — spec §16 is binding — cost if wrong: one extra UI flag.

## Rulings, task by task

### Task 1 — Model additions and file validation

- refusesANaNMask passed before the codec rule because the JSON decoder already refuses NaN floats — kept it as the plan names it and added refusesAMaskOutOfRange so the mask rule itself is pinned — cost if wrong: none.
- Part A's ProjectDocumentJsonTest.phase3DocumentsDecodeWithoutTheNewFields asserted the word "texts" absent from the whole file; PhotoEdit.texts puts it back, so the test now also strips Part B's clip and photo keys a Phase 3 file lacks — its claim (old files open with defaults) is unchanged — cost if wrong: none.

### Task 2 — Keyframe maths and placement edits

- titles' keyframes and placement are written by a private lane replacement (withMotion) rather than updateText, which copies only words, style, placement and animation — same one-step edit — cost if wrong: none.
- a cut through a SMOOTH move re-eases each side (the values at every keyframe and at the cut are kept, so nothing jumps; the curve between differs slightly from the uncut one); LINEAR stays exact — a cubic split would need tangents the two-easing model does not hold — cost if wrong: a slightly different ease on a cut SMOOTH move.
- trimming a photo's or title's start past keyframes keeps the motion with a keyframe at the new start (the split's second part) instead of shifting keyframes to negative times, which the file check refuses — cost if wrong: none.
- an item's inside for toggling and for keyframeTimes is start..end inclusive (in content time for keyframeTimes, so a keyframe on a video's last source microsecond still lists) — cost if wrong: a diamond at the very edge.

### Task 3 — Overlay, effect, keying, freeze, reverse and photo edits

- Freeze within MIN_CLIP_US of a clip's own start puts the still before it and moves the clip's transition onto the still (the still never copies a transition; the boundary keeps its transition) — keeps the dissolve into that picture — cost if wrong: a near-start freeze dissolves into the still rather than the clip.
- Reverse sets the copy's end to min(trimmed length, copy's duration), and Restore maps a trim that reaches the copy's end to the original's start — a copy a frame short keeps the document matching the file and the round trip exact — cost if wrong: a one-frame length difference on such a copy.
- Reverse cuts motion at the trimmed source's edges (a keyframe at each edge keeps the placement there) and mirrors easings onto the keyframe that now starts each move, so Reverse twice gives the same keyframes back — keyframes outside the trim cannot be placed on the copy — cost if wrong: keyframes beyond a reversed video's trim are lost.
- canReverse is true for a reversed clip only while its original asset is in the project (video projects never drop assets, so always in practice) — cost if wrong: none.
- setPhotoBorder refuses a NaN width; setPhotoPerspective counts NaN as 0 (as LayerPlacement.clamped does for NaN) — sliders never send NaN — cost if wrong: none.

### Task 4 — Overlay layers, placement and opacity in the composition

- overlay tracks ignore `muted` (spec §3: muted is for MAIN and AUDIO; hiding an overlay track removes its sound too); an overlay's sound is silenced by its volume — cost if wrong: none.
- PlacementTransformation is added when a clip has keyframes or a placement that moves, scales or turns its picture; opacity alone needs no matrix (the compositor draws it) — cost if wrong: none.
- an overlay cut at the project end fades out before the cut, as sound lanes do (spec §16) — cost if wrong: none.
- OverlayDeviceTest's opacity mix allows 40 per channel, as Part A's dissolve test does, not the plan's 24 — video colour conversion shifts mixes; 40 still tells a mix from either colour (127 away) — cost if wrong: a slightly wrong mix could pass.
- letterboxShowsTheMainLayer zooms the 4:3 main clip (scale 3) to fill the 9:16 frame — an unzoomed 4:3 main clip is letterboxed too, so its bars would hide what the test looks for; it also exercises the main-clip transform — cost if wrong: none.

### Task 5 — Effect shaders

- Task 5 work started while Task 4's CI ran, uncommitted until that result was read; Task 4's task-done ran with Task 5's files stashed — the per-task record stays honest — costs nothing if wrong but a re-run.
- EffectProgram also sets uSeed, uPhase and uMotion, worked out per frame on the CPU (EffectUniforms) — the same motion on every device whatever its shader precision, and in long clips — costs three more uniform names if wrong.
- GlitchPattern.unit is internal, the one hash for glitch steps, grain seeds and drift — costs nothing.
- Shake's shift is capped at what its zoom leaves (0.0192 at full, not 0.02), as "so no edge shows" demands; the table's two numbers disagree by 4% — costs a slightly smaller shake.
- Blur and Glow turn their spiral per pixel, so sparse taps at 1080p and above leave fine grain rather than copies of the picture — costs grain near strong edges at full blur.
- Blur averages colour weighted by alpha, Glow and Noise reduction ignore clear pixels — a transparent overlay gets no dark fringe — costs nothing on opaque clips.
- look details the table leaves open — Glow's threshold eased over 0.6–0.7; VHS scanlines every max(3 px, S/270), band +0.06·i, rows jittered ±1% of the width; Film grain strongest in mid-tones (half at black and white), warm curve 60% smoothstep tinted (1.06, 1, 0.9); Retro cast (+0.06, +0.04, −0.03)·i; Light leak amber at the left (0.45 S) and rose at the right (0.4 S) — costs a retune if the owner wants another look.
- effects run at the clip's own size, as the spec's order puts them before the fit — a 4K clip with Blur, Glow or Noise reduction may preview below its frame rate on slower phones; Phase 7's performance pass measures it.
- device tests read frames at 0.3 s and 1.3 s (whole frames at 30 fps, no tie) rather than 0.25/1.25; the still picture is the texture as a photo (new TestMedia.texturePicture), since a two-colour still barely changes under Shake or Wave; exports at 8 Mbit/s so grain and noise survive; effectTimeCountsFromTheClipStart also checks another time differs (> 6) so the test can fail; blurSoftensTheEdge also checks the far sides keep their colours; noiseVideo is mid grey ±24 per channel — costs nothing.
- pushed after Task 5 too (the plan pushes after 4, 6 and 8), so the effect shaders meet a real GL driver in CI while Task 6 is written — costs one more CI run, which the workflow cleans up.

### Task 6 — Chroma key and mask shader

- KeyMaths also gives the shader's uniforms (keyUniforms, maskUniforms), so the shader and the JVM reference share every constant; the shader takes flags and the shape as floats (GlProgram only skips absent float uniforms) — costs nothing.
- despill's grey is BT.601 luma, matching the key's BT.601 chroma — costs a slightly different grey if another luma was meant.
- the key and mask effect is added for any clip holding a key or a mask; the model allows them on overlays only (codec and edits refuse them elsewhere) — costs nothing while that holds.
- extra JVM tests strengthWidensWhatIsCleared, spillLeavesFarColoursAlone, circleIsRoundOnAWidePicture, maskCentreMovesTheShape, uniformsCarryTheSameMaths; extra device checks of all four corners and the far side of a placed overlay — costs nothing.

### Task 7 — Freeze stills

- Task 7 was written while Tasks 5 and 6 ran in CI and committed locally, unpushed until Task 6's result is read; a Task 6 failure is fixed before Task 8 goes on — costs a fix commit after Task 7's if CI fails.
- FreezeException.Reason gains WRITE_FAILED beside SOURCE_UNREADABLE and NO_SPACE — a write that fails for another reason than space would otherwise be reported as a full disk; Bitmap.compress hides write errors, so a watching stream keeps the first one and ENOSPC is told apart — costs Task 14 a third message.
- the engine also takes a Clock (importedAtMillis), names the still by its file name (the editor may rename it) and deletes the saved file when the caller was cancelled meanwhile — costs nothing.
- added a Robolectric JVM test, RetrieverFrameStillsTest (the PNG in the project's media; unreadable frame → SOURCE_UNREADABLE with no file; failed write → WRITE_FAILED with no part), as the device tests only run in CI — costs nothing.
- pushed after Task 6's CI came back green, so FreezeDeviceTest runs in CI before Task 8 is done rather than with it — costs nothing.
- before Android 11 the still comes from getFrameAtTime(long, int), whose pixel format the platform picks (16-bit on some versions) — a frame reader of our own through MediaCodec and GL would give full quality there, left for Phase 7's compatibility work — costs some banding in frozen gradients on Android 8–10.

### Task 8 — Reverse engine

- the copy mirrors the frames shown over [fromUs, toUs): those starting in it plus the frame already showing at fromUs; the frame at toUs is left out (the plan said fromUs..toUs inclusive, which would add the next scene's first frame) — costs nothing: reverseClip already takes min(range, copy length).
- the sound is reversed over the picture's own span (first kept frame until the last one ends), with silence at the start where the source's sound ends early, so picture and sound stay aligned — costs nothing.
- the sound is encoded before the picture (the muxer needs both track formats before it starts), so progress gives the sound the first 0.1 and the frames the rest; with no sound the frames take all of it — the plan put the sound last — costs nothing.
- PcmDecoder.decode takes fromUs/toUs before the sink, so WaveformCache's trailing-lambda call is untouched; without a range every sample still goes through as before — costs nothing.
- added pure, JVM-tested PcmRange (which frames of a block fall in a range) and ReverseSound (mixdown to stereo without getting louder, reversal with alignment, AAC bitrate held to 4 bits a sample below 48 kHz stereo), and ReverseSurfaces for the GL side — costs nothing.
- open GOPs — frames after the next sync in decode order but shown before it are still scanned into the range; flush is skipped before the first pass (a decoder flushed before its first output needs its codec data again); a sound the phone cannot decode leaves the copy silent; an AAC rate the encoder refuses fails as ENCODER — costs silent copies of undecodable sound.
- EGL's display is the process's (shared with Media3), so it is never terminated; space is checked up front against bitrate × length with StorageManager.getAllocatableBytes, and a failure with little space left is NO_SPACE — costs nothing.
- texture copies are allocated per frame (no pool); 4K speed is Phase 7's — costs slower reverses of 4K.
- its range is cut from 5e21fbd (Task 7's fix, committed after task-start printed f2395bc) so it holds Task 8's commit only; task-done runs at HEAD, which has Task 9 on top — costs nothing.

### Task 9 — Overlay picker and adding

- auto_awesome and perspective are not in Material Symbols 0.51.0 — Effects uses star_shine (a sparkle) and Perspective view_in_ar (a cube in a frame); opacity, background_replace, colorize and vignette came with Phase 3 and are reused, not listed twice — costs a less familiar Effects icon.
- FfIcons gains every Part B icon now (Overlay, Keyframe, KeyframeSet, Transform, ChromaKey, PickColour, Mask, Effects, Freeze, Reverse, Border, Perspective), so later tasks only use them — costs nothing.
- the Malay and Indonesian strings use the editor's existing overlay words (Tindanan, Lapisan) — costs nothing.
- an overlay added from the gallery comes back selected, as photo layers do (anOverlayAddedFromTheGalleryArrivesSelected, aGalleryThatAddedNoOverlayKeepsTheSelection); addOverlay does nothing in photo projects or while recording — the plan said neither — costs nothing.
- ToolPanelsTest and AudioPanelsTest pinned Part A's row without Overlay; updated, and theToolsDoWhatTheySay taps Overlay — costs nothing.

### Task 10 — Overlays on the stage, and their tools

- Movable drops boxSizePx; gestures act on the selected item anywhere on the stage, like Part A titles — nothing used the box — cost if wrong: a drag that starts beside the overlay moves it too (as titles already do).
- placementGestures is a Modifier.Node with var callbacks — compose ui 1.13.1 keeps a running gesture's first handler when the lambda class is unchanged, so pointerInput(Unit) would call stale callbacks — cost if wrong: a more involved modifier than needed.
- ClipStillSource gives the exact frame (OPTION_CLOSEST, getScaledFrameAtTime on 27+), not the nearest key frame — the still must be what the paused preview shows — cost if wrong: a slower decode per settle.
- photo and frame framing shared with LookPictures (decodeSide/framedPhoto/framedFrame) — one crop/turn/flip path — cost if wrong: none.
- the VM resolves ff-project: URIs through locator.uriOf before asking for a still — owned media (freezes, reversed copies) carry project URIs — cost if wrong: none.
- the still is coloured on the CPU (LookThumbnails.render, new maxPx parameter, at its own size) before key and mask, in the composition's order; effects are not drawn on it — effects are time-based and drawn by the preview — cost if wrong: while an overlay with effects is moved, the still shows it without them.
- extractAudio extends to overlay videos — the overlay toolbar offers Extract audio — cost if wrong: none.
- toolClip covers overlays and the crop editor opens on toolClip — Crop, Adjust and Filters act on overlays — cost if wrong: none.
- OpacityPanel takes clipId (the pending value's key) and a modifier — a dragged value must not carry to another overlay — cost if wrong: none.
- no still for an overlay on a hidden lane — a hidden lane draws nothing — cost if wrong: such an overlay cannot be moved on the stage until its lane is shown.
- setPlacement and setOpacity act at the playhead held to the item's span — the toolbar can act with the playhead on the item's end — cost if wrong: none.
- moveItemStart applies to overlays only; titles keep beginTextMove until Task 11 moves them to setPlacement — cost if wrong: none.
- the overlay layer keeps its released placement until the still it was released on changes — the picture stays where the fingers left it until the VM's still arrives — cost if wrong: none.
- keyedAndMasked runs KeyMaths per pixel on the CPU — the same maths as the shader; about 300k pixels at 720 px — cost if wrong: about 100 ms per still on slow phones; Phase 7 may move it to the GPU.
- thumbnails of ff-project: media are left to Task 14, where such media first appears — cost if wrong: none now.
- each stage layer attaches its gestures only while it has something to move — Compose gives touches to the topmost layer that takes them, so the titles' layer swallowed the overlay's drags (test theTitlesAboveLeaveTheOverlayItsGestures RED→GREEN) — cost if wrong: none.
- a still request carries transform, grade, key and mask, so changing them reloads it, and not the placement, so a move does not; it loads 150 ms after the playhead rests, at most 720 px a side — cost if wrong: a 150 ms wait before the frame appears.
- the brief's VM test stillIsColouredAndKeyedAsTheCompositionShowsIt split into stillIsColouredAsThePreviewShowsIt and stillIsKeyedForTheStageButNotForTheEyedropper — brightening moves the key colour out of the key's range — cost if wrong: none.
- a layered composition has a clock sequence first, so main plus overlay is 3 sequences (the brief's test said 2); EditorContentTest's crop tests now set the selection as the VM does — cost if wrong: none.

### Task 11 — Keyframes in the editor, and the Transform tool

- the plan's graphicsLayer move of the preview box cannot move a SurfaceView's picture (the composition player draws only to a SurfaceView) — under Transform the stage draws the main clip's still (Task 10's still pipeline, framed and coloured as the composition does) over black where the fingers put it, and titles and overlays are hidden under it during the drag instead of moving with it — cost if wrong: a moment without titles and overlays while dragging.
- a main clip's still is loaded only while Transform is open, and opening Transform pauses playback like Crop and Text — the still has to match the paused frame — cost if wrong: playback stops when Transform opens.
- the main clip reuses LiveItems: moveItemStart puts it in excluded, RenderPlanner never leaves main clips out, so the playable is unchanged and nothing is rebuilt as a move starts; the still stays until the rebuilt preview is ready (previewHas) — cost if wrong: none seen; a stuck still would cover the stage until the next edit.
- diamonds show whatever the playhead (EditorUiState.keyframeTimesUs, apart from KeyframesUi, which needs the playhead inside the item) — a tap on one has to be able to go back to it — cost if wrong: none.
- a diamond's tap area is held inside the item's span, so the trim handles just outside keep working; along the item's foot a diamond wins over a handle's inside reach; a long press on a diamond lifts the item as anywhere else on it; diamonds carry TalkBack labels (new string editor_keyframe_at) and the one at the playhead is filled with the accent — cost if wrong: trimming from the bottom corner over a keyframe needs a touch higher up.
- the brief's VM test stillTextUsesThePlacementAtThePlayhead is covered where the placement is read: TextStageOverlayTest.dragStartsFromTheTitlesPlacementAtThePlayhead, plus EditorKeyframesTest.titleStillIsDrawnSharpAtTheLargestSizeItsKeyframesReach (titles are drawn at the largest scale their keyframes reach, as TextLaneOverlay does) — cost if wrong: none.
- beginTextMove/moveText are folded into moveItemStart/setPlacement, so a title's stage move sets or adds its keyframe at the playhead as the brief asks; a main clip moves only while Transform is open for it — cost if wrong: none.
- OverlayStill renamed StageStill (stage package); OverlayStageLayer and TransformStage share stage/StillLayer — cost if wrong: none.
- no editor_transform_reset string: Transform's Reset reuses editor_reset like every other tool panel, and TransformPanel gains canReset so Reset waits for a change — cost if wrong: none.
- keyframe controls are hidden for offline items and while recording; toggleKeyframe pauses first so the key is where the picture is — cost if wrong: a tap while playing stops playback.
- the easing chip sits before the keyframe button so the button stays put as the chip comes and goes; the chip shows selected (it states the easing in effect, a tap switches it); the time readout now ellipsizes the project length when the row is short of room — cost if wrong: on a narrow phone, on a keyframe, the length is cut.
- Transform sits before Crop in the main clip rows (ToolPanelsTest, AudioPanelsTest updated; EditorContentTest's delete test now scrolls to Delete, which no longer fits); TransformStageTest clicks and swipes separately, as a swipe inside a clickable counts as a click in Compose — cost if wrong: none.

### Task 12 — Chroma key and Mask panels

- the brief's `OverlayStill` is Task 11's `StageStill` (stage package), which already carries `picture` (coloured, before key and mask) for the eyedropper — no rename back — cost if wrong: none, naming only.
- EditorActions also gains `pickKeyColourAt(u, v)`. The stage maps the tap with `OverlayGeometry.pictureAt` and the view model reads its own still (`StageStill.colourAt`), commits one undo step and puts the eyedropper away; picking state is `EditorUiState.pickingKeyColour`, kept only while the Chroma key panel it was taken out in stays open on a keyed overlay — keeps the logic in the view model and testable there — cost: one action more than the brief lists.
- the eyedropper averages the 5×5 pixels about the tap, weighted by opacity; a fully clear spot picks nothing and keeps picking — one noisy pixel of compressed video should not set the key, and a clear part has no colour — cost: a 1–2 px detail cannot be picked alone.
- the mask centre follows the drag relatively (moves as far as the finger, from wherever it lands), held to 0..1; the brief's "moves the centre to pictureAt(…)" is read as following the finger through pictureAt (`OverlayGeometry.pictureOf`, unbounded) — the finger needn't find the centre or hide it — cost: someone expecting the centre to jump under the finger must drag from it.
- while the eyedropper is out or the Mask panel is open, the overlay keeps its frame but does not move (`StillLayer(movable = false)`). The eyedropper takes every tap on the paused stage (a tap off the overlay does nothing rather than play); the mask layer leaves taps to the stage; with the Mask panel on None nothing moves — cost: to move the overlay the panel is closed first.
- the outline is drawn at the mask's half-clear edge (KeyMaths' inside = 0), clipped to the picture, with a centre dot, and follows the finger live; the preview's masked picture changes on release — re-masking the still on the CPU every frame is too slow for a live picture — cost: the picture lags the outline during a drag.
- opening Mask and taking the eyedropper out pause playback (the stage needs the still); opening Chroma key does not — cost: none expected.
- the On switch is labelled "Remove a colour" (new string `editor_chroma_on`, beyond the brief's list) — a switch needs its own label and the title already says Chroma key — cost: one more string to translate.
- Reset on Chroma key restores `ChromaKey()` (green and default values); on Mask, the shape's defaults, centre included — cost: none expected.
- slider units — Strength, Softness, Spill, Feather and Roundness in whole percent 0–100; Width, Height and Band in whole percent 2–200 % of the picture's width or height; Rotation in whole degrees. The panels reuse the editor's labelled `TextSlider` through `PercentSlider`/`DegreesSlider` (overlay/PanelSliders.kt) and their controls scroll within 208 dp — cost: none expected.
- `SwitchRow` moved from AudioPanels to ToolPanels (shared) with an optional icon; StillLayer's fit now comes from `OverlayGeometry.boxSize`, one definition for drawing and hit-testing — cost: none.
- test placement — the stage gestures (`pickingTapOutsideTheOverlayPicksNothing`, `maskCentreFollowsTheDrag`, …) are in OverlayStageLayerTest; `eyedropperPicksTheStillsColour`, `tapOutsideTheOverlayPicksNothing` (picture points off it), `keyAndMaskAreOneUndoStepEach` and `overlayRowsOfferChromaKeyAndMaskAfterOpacity_andOnlyForOverlays` are view-model tests in EditorKeyMaskTest; the rows are pinned in EditorToolbarTest and ToolPanelsTest too — cost: none.
- TalkBack — the mask's centre gets Move left/right/up/down (5 % steps), reusing the layer move labels; the eyedropper has no TalkBack action, as a point must be chosen by touch, so TalkBack users keep the default green and the sliders — cost: they cannot pick a custom key colour.

### Task 13 — Effects panel

- the selected effect lives in the panel: the one last tapped while it is on, otherwise the last applied, so the slider always has one while any is on; removing the selected one hands the slider to the last remaining — the panel's interface has no selection to hold — cost if wrong: after a removal the slider shows another effect rather than none.
- tiles carry a small drawn picture per effect (effects/EffectGlyph.kt, a file beyond the brief's list), in the theme's greys like the transition glyphs — a name alone reads as a list, not tiles; no thumbnails rendered through the shaders, which would cost a GL pass per tile — cost if wrong: the pictures suggest, not show, the look.
- the tiles come in two rows that scroll sideways (as Transitions), so ten fit across most phones; while no effect is on, the slider's place shows "Up to 3 effects on a clip" (the EffectsFull message's own plural) at the slider's height — no extra string, and the panel does not jump — cost if wrong: none.
- Reset on Effects takes them all off — none is the default — cost if wrong: none.
- EditorMessage.EffectsFull is a plural ("Up to %1$d effects on a clip", MAX_EFFECTS); EditorActions gains setEffects(id, effects) and effectsFull(); PercentSlider gains an optional key so a drag does not carry between effects — cost if wrong: none.
- TalkBack reads a tile as its order number, name and Selected (the tile is a selectable Button; the badge's number is merged into it) — no extra "on"/"order" strings — cost if wrong: "1, Blur" is terser than "Blur, first of three".

### Task 14 — Freeze and Reverse in the editor

- Freeze acts on the selected main video at the playhead (the playhead must be in the clip's own part), not Split's fallback to the clip under the playhead — the plan puts Freeze in the selected clip's row — costs one tap to select the clip under the playhead first.
- after Freeze the new still clip is selected — the 3 s frame is seen and can be trimmed at once — costs a tap to reselect the original clip.
- EditorMessage.FreezeFailed(reason) and ReverseFailed(reason) carry the engine's reason, with ReverseHdr for HDR; NO_SPACE shares one new text (editor_message_no_space), other reasons a generic text each (Task 7's ruling asked NO_SPACE its own text) — costs: unreadable-source and encoder failures read the same.
- a commit the model refuses after a good render (a copy too short for MIN_CLIP_US) shows FreezeFailed(WRITE_FAILED) / ReverseFailed(ENCODER) rather than silence — costs the generic text in a rare case.
- putting a reversed clip back is allowed even while its copy or original is offline — a pure, undoable edit, and the way back from a lost copy — costs: the restored clip can show offline.
- busy = recording or work replaces every `take != null` entry guard (applyEdit and undo/redo included); the work's own commit runs once busy clears — costs: an entry point without the guard could edit during work.
- Reverse progress is kept in whole percent, set atomically from the render thread (StateFlow.update) — costs nothing visible.
- Cancel keeps the dialog until the render has really stopped (the job's finally), so a new Reverse cannot meet the old one's .part file — costs a short wait after Cancel.
- the work dialog is a modal Dialog that blocks the editor beneath (no extra InputBlocker); back = Cancel while reversing and is ignored while freezing; a tap outside does nothing. Back on the dialog has no automated test (no Espresso here; a Compose test cannot press back on a dialog window) — costs, if wrong: back does nothing during Reverse; Cancel still works.
- the toolbar tests check enabling through a pure Tool.isEnabledIn(state) (freeze_/reverse_isEnabledOnlyWhenItCanAct) instead of the plan's *_isDisabledInsideATransition, as the toolbar knows no transitions; the transition rule is tested in the view model (freezeAndReverseWaitOutsideTransitions) — costs nothing.
- Reverse on a reversed clip is drawn on (accent, TalkBack state "On", new string editor_tool_state_on) and the same button puts it back — costs one string.
- Cancel reuses editor_cancel instead of a new editor_reverse_cancel — costs nothing.
- ff-project media in the UI — ClipUi and LaneItemUi carry a uri the view model resolves with MediaLocator (filmstrip, Crop, the Filters shelf); photo-project layers are unchanged, never project-owned — costs: a future owned photo layer needs the same.
- ms "Songsang" / in "Balikkan" for Reverse, "Bekukan" for Freeze in both — costs a word choice Task 17 can revisit.

### Task 15 — Photo renderer — texts, border, effects and perspective

- Compare ("before") keeps the framing — crop, turns and perspective — and leaves out colour, effects, layers, texts and the border — Perspective lives in Crop with the framing, and Compare has always kept the crop — costs, if wrong: Compare shows the warped picture rather than the unwarped one.
- the border is drawn opaque (its colour's alpha is ignored) — scissored clears replace pixels, they cannot blend — costs: a translucent border colour from a hand-edited file shows opaque.
- PhotoSpec's new fields default to none (no texts, no border, no effects, no perspective) — existing callers and device tests keep compiling — costs nothing.
- besides capping sizes() at 4096 for perspective or effects, the exporter refuses a larger size for such a photo as TOO_LARGE — a size picked before an effect was added must not build two oversized passes — costs: that export fails with the "too large" message instead of shrinking.
- the exporter loads the texts' fonts (TextRenderer.warm) before the GL thread draws — imported fonts are otherwise read on the GL thread or fall back to Sans — costs nothing; the photo editor warms them for the screen in Task 16.
- on screen, texts are drawn for the frame at the detail shown, capped at 2048 a side like the passes, and kept on the GPU by their drawing until a draw no longer shows them; the passes are freed once a photo needs none — keeps zoom sharp without unbounded textures — costs: a text at extreme zoom is upscaled from 2048.
- tests added beyond the brief — theMiddleOfAnEdgeStaysOnIt, textCorners_showTheDrawingAtThePlacementsScale, borderBands_areTheirShareOfTheShorterSide, of_takesTheTextsBorderEffectsAndPerspective, passesAreNeededOnlyForPerspectiveOrAnEffectThatShows, device effectsKeepTheSizesWithinTheirPasses — they pin the size rule, the band widths and the 4096 cap — costs a few seconds of CI.

### Task 16 — Photo editor — Text, Border, Effects and Perspective

- reused names.newText() (editor_text_new), editor_tool_text and editor_tool_effects in place of photo_text_default, photo_tool_text and photo_tool_effects — the same words, already translated — a photo-only wording would need new strings.
- added photo_border_on "Show a border" for the switch and photo_message_effects_full "Up to 3 effects on a photo" (the effects panel's hint and the snackbar said "on a clip" on a photo); the brief listed neither — two more strings each language.
- EditorActions also gains typePhotoText(id, words), the brief's list having no typing action; typing is one undo step per pause, as for titles; updatePhotoText keeps the stored words — none visible.
- blank words are never stored (the model refuses a blank text); the view model remembers them and, as the panel closes or takes up another text, the text goes: forgotten when added in this panel, joined to the typing step when that is the last, otherwise a step of its own; the canvas leaves the text off while its typed words are blank — if wrong, a blank text would have to be kept in the model.
- one shared pick, a layer or a text (the selectedLayer flow); PhotoEditorUi derives selectedLayerId and selectedTextId from it; openTool(TEXT) opens for the picked text only, and does nothing with none — two picks would need two frames on the canvas.
- the tool row's Text always adds a text, as the video Text tool does; a text already there is taken up from the canvas (in Layers, or with the Text panel open) or the Layers panel's Edit button (not in the brief) — if wrong, Text would need to open the picked text instead.
- texts are measured in the view model off the main thread (TextRenderer at a 1080 px frame, the sizes being shares of the frame) after their fonts load; a text is left off the canvas until its font has loaded, so it never shows in Sans meanwhile — a brief gap when a new font is picked.
- in Layers mode texts are hit before layers (they are drawn above all of them); with the Text panel open the canvas picks texts only, and a tap on nothing keeps the text being edited.
- the Layers panel's list is a scrolling column (at most 20 texts and 20 layers) of 208 dp, up from 176 dp; LayersPanelTest scrolls to a picture before tapping it and reads row positions unclipped — a lazy list would need more test plumbing for no gain at this size.
- perspective sliders run −1..1, shown as −100..100 (the brief), and commit whole hundredths on release; the crop stage warps live so that the crop box shows exactly what the photo will (the perspective's quad mapped onto the crop); Reset also straightens the perspective, as an edit of its own, while the crop still waits for Done — Reset doing two kinds of thing.
- releaseCommitsThePerspective expected "25" after a drag of a quarter of the slider, which only fits a slider 100 units across; the brief's is 200 across, so the test now checks that what is committed is what was shown (20..60) — the exact amount of a drag depends on touch slop.
- widthCommitsOnRelease expected the drag to reach 20%; a drag loses the touch slop (it ended at 19%), so the test checks the drag's one commit is in whole percent near the end, and reaches 20% with SetProgress.
- removed PhotoEditorTest.photoToolsAreCropAdjustFiltersLayersAndInfo, superseded by PhotoTextCanvasTest.photoToolRowHasTextEffectsAndBorder, which scrolls to and clicks all eight tools.
- the brief's PhotoTextTest and PhotoEffectsPerspectiveTest are each split into a view-model file and a screen file (PhotoTextTest + PhotoTextCanvasTest, PhotoFinishTest + PhotoEffectsPerspectiveTest): the rig and a compose rule do not share a class here.
- a font imported from the Text panel goes on the open photo text, as on a title.

### Task 17 — Translations, docs, full verification, release 0.4.1

- wording per the plan — ms Transform "Ubah bentuk", Freeze "Beku" (the tool row's labels are bare verbs: Pisah, Padam, Putar), Border "Sempadan" (also "Tunjukkan sempadan"); in Overlay "Overlay" wherever it names an overlay (tool, item, lane, its description, the eyedropper hint, the gallery's title and its no-room message), "Lapisan" kept for photo layers; in Reverse "Putar balik" in the tool and its messages, while the mask's Invert keeps "Balikkan"; in Chroma key "Chroma key" — this supersedes Task 14's ms Songsang/in Balikkan/Bekukan ruling only where the plan's list differs — cost if wrong: words to change back.
- added a "Perspective" heading above the Vertical and Horizontal sliders (photo_crop_perspective: Perspective / Perspektif / Perspektif) — the plan's wording list has Perspective, but no string showed the word, and "Vertical" alone does not say what it changes; RED: perspectiveSlidersShowInPhotoCropOnly failed on the missing text, GREEN with LayersPanelTest (17 tests); GroupHeading moved from LayersPanel to ToolPanels, shared — cost if wrong: one heading line in Crop.
- lint's UseKtx in stage/StageStill.kt (the one issue new against the pre-4B reports) fixed with Bitmap.get (picture[column, row]), the KTX form the module already uses (createBitmap, scale) — cost if wrong: none, same call.
- the design's Transform note says what was built (a still of the clip over black during the gesture, titles and overlays hidden until release — Task 11's ruling), not "moves the whole preview" as the plan's list put it; the other two known notes, and notes for keyframes, overlays, masks, effects, freeze, reverse and the photo additions, are written from the rulings — cost if wrong: a note to correct.
- the release is two commits, 78923b5 `docs: phase 4 part B readme and translations` (README, design notes, strings, version) and c2c399b (the Perspective heading and the KTX read, which use the new string), so each commit builds — cost if wrong: none.

## Final review

A self-review of the whole branch (21 commits, 196 files), read in passes: the model's freeze,
reverse and restore edits; the reverse engine's files (a `.part` file removed on failure and on
Cancel, an unreadable copy made again, a finished one reused); the editor's work (nothing edits
while it runs, Cancel, the edit after the render), the stage's stills (a stale still is dropped by
selection, playhead and request; read errors give none) and the keyframe and placement actions;
the gallery's overlay add; and every call the branch added that can throw, each guarded by the line
before it. Each input the plan's Review Focus names has its tests, and they pass: 1,611 JVM tests,
and the device tests on the emulator in CI. It found nothing Critical or Important, so there was no
fix pass. Two rulings came out of it:

- Freeze, like any insert on the main track, moves the main clips after it, not the overlays,
  titles, captions or sounds — the lanes have been independent since Part A and the design is
  silent — cost if wrong: words timed after a freeze are 3 s early against the picture until moved.
- The lint count used through Parts A and B searched for `<issue ` followed by a space, which lint's
  XML never has, so it read 0 for reports that held issues. The true baseline — app 8 (a newer
  Kotlin available, five times; Indonesian `in` not in `localeConfig`, though `id` is; the
  `mipmap-anydpi-v26` folder; the unused `ff_canvas_light`) and core/designsystem 2 (two long icon
  paths) — is unchanged by Part B, which added none, and is left for Phase 7's compatibility pass —
  cost if wrong: none now; the `localeConfig` one is a false positive, as Android maps `id` to `in`.

## Minor issues left for later

- Task 16: Layers panel text rows have no opacity slider (photo texts have no opacity).
- Task 16: on the crop stage, outside the crop box the warp is an extrapolation; a strong perspective with a small crop can leave part of the stage beyond the warp's horizon black.
- The stage's still of an overlay, or of a main clip under Transform, is drawn without its
  effects, so a clip with Blur looks sharp while it is being moved (Task 10's ruling).
- During a mask drag only the outline moves live; the masked picture changes on release (Task 12).
- Back on the Freeze and Reverse work dialog has no automated test (Task 14).
- Keyframe diamonds of a main clip whose keyframes sit inside a transition overlap can fall outside
  the clip's drawn block.
- Changing a photo text's font hides the text until the new font is measured, a moment on most
  phones (Task 16).
