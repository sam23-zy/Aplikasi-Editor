# FRAMEFLOW Studio — Phase 2 decisions

Decisions taken while building Phase 2 where the plan was silent, unclear or wrong, each with what it
costs if it proves wrong; then the final review and the minor issues left for later. The
[design](../specs/2026-12-22-frameflow-phase2-design.md) and the [plan](2026-12-22-frameflow-phase2.md)
remain the authority; this file records how they were applied. Later phases should read it before
changing the code these decisions touch. Phase 1's decisions are in
[2026-12-21-frameflow-phase1-decisions.md](2026-12-21-frameflow-phase1-decisions.md).

## Rulings, task by task

### Task 1 — clip transform and edits

- `Clip.durationUs` divides in double precision (it was float) — split and trim maths on hours-long media must agree to the microsecond; float lost up to ~0.5 ms at 2 h — cost if wrong: none found; Phase 1 tests unchanged and green.
- An edit that changes nothing (same order, trim at the limit, same aspect) returns the same document — the editor skips recording empty undo steps — cost if wrong: callers comparing by equality still work.
- Speed does not stop 4× from making a clip shorter than 0.1 s — Media3 plays it and the codec allows 1 ms — cost if wrong: a very short clip after speeding up; trimming it restores the minimum.
- The video test fixture gained `hasAudio` (default false, as before) — volume tests need sound — cost if wrong: none.

### Task 2 — the composition renders the edits

- `CompositionFactory` opts in to Media3's `ExperimentalApi` for `SpeedParameters` — the only way to keep pitch at a constant speed in Media3 1.11 — cost if wrong: an API change on a Media3 upgrade; the emulator export tests catch a behaviour change.
- Steps that change nothing are left out (no rotate at 0°, no flip, no full crop, no gain at 100%) — unedited clips render exactly as in Phase 1 — cost if wrong: none.

### Task 3 — real media tests on an emulator

- Added a preview check that a 2× clip lasts half as long in the preview player — the brief checked speed only in export, but the editor shows the preview — cost if wrong: one more emulator test to keep green.
- A test file's length is its picture track's length, not the container's — AAC frame rounding makes the sound track up to ~46 ms longer and would eat the ±50 ms trim tolerance — cost if wrong: a sound-length bug would not be caught by the length tests.
- `media-tests` is a separate CI job and does not gate the APK publish — the owner downloads an APK per push and an emulator flake should not hold it back — cost if wrong: an APK can be published while device tests are red (the run still shows red).
- On failure the device log and the failed checks are printed into the job log, not uploaded — the owner asked for no zip downloads in Actions — cost if wrong: very long logs are cut to the last 400 warning lines.

### Task 4 — filmstrip frames

- Frames are sized to cover their tile, not to fit inside it — the filmstrip crops each frame to fill its tile, and a fitted frame would be enlarged and blurry — cost if wrong: slightly larger bitmaps (96×72 instead of 72×54 for 4:3 in a 16:9 tile).

### Task 5 — timeline geometry

- Filmstrip tiles are measured from the clip's left edge — tiles are drawn inside each clip's box — cost if wrong: callers convert with `toPx(clip.startUs)`.
- A 2-hour clip at the closest zoom is 14.4 million pixels wide, beyond what a Compose layout can measure, so the timeline draws clips relative to the viewport and composes only what is in view.

### Task 6 — editor view model

- The playhead is in timeline time; the preview leaves out offline clips, so preview and timeline times are mapped both ways, and inside an offline clip the preview waits at the next playable clip — the timecode and the timeline agree, offline clips keep their place — cost if wrong: while the playhead is inside an offline clip the preview shows the next clip's first frame.
- Selecting a clip no longer moves the playhead (Phase 1 jumped to the clip's start) — the design's playhead is fixed and a tap selects or deselects — cost if wrong: a person expecting a jump scrolls instead.
- Player positions within 1 ms of the playhead are ignored, and all of them while scrubbing — the player counts whole milliseconds, so an exact frame time (1 033 333 µs) would be pulled to 1 033 000 — cost if wrong: a sub-millisecond real move is not shown.
- The timecode counts a frame whose start was rounded down to whole microseconds — frame 31 at 30 fps starts at 1 033 333.3 µs and was shown as frame 30 — cost if wrong: a time up to 0.5 µs before a frame start shows that frame.
- Changes made outside the editor (media added from the gallery, relink) become undo steps — undo must not silently lose or skip them — cost if wrong: undo after a relink restores the old (offline) link.
- Undo and redo restore the timeline, media and canvas; the name, playhead and zoom stay, and the selection follows the restored state when its clip exists — renaming is not an edit (Phase 1) — cost if wrong: a rename cannot be undone.
- Edits on offline clips are refused except Delete and moving; a panel belongs to the clip it was opened for and closes when the selection changes or the clip goes; Ratio only in video projects — design call 8 and Review Focus 2 — cost if wrong: an offline clip cannot be trimmed before relinking.

### Task 7 — timeline

- The ＋ sits fixed at the timeline's right edge instead of after the last clip — on a long project it stays reachable without scrolling to the end — cost if wrong: the track's last 48 dp on screen are partly covered.
- Trim handles sit just outside the clip's edges, with 12 dp of extra reach — a tiny clip keeps two usable handles — cost if wrong: a handle covers the neighbour's edge while selected.
- During a start trim the clip's right edge stays put and the gap closes on release; an end trim moves the later clips live — cost if wrong: none found.
- Scrubbing is measured from the touch-down point; a quick release flings and stops at the ends; a touch stops a fling; pinch zoom shows live and is saved once on release — cost if wrong: the content jumps by the 8 dp touch slop as a drag starts.
- A long press on empty track scrubs; reordering keeps the other clips in place with a drop marker until release; no auto-scroll at the screen edge — cost if wrong: a clip cannot be carried past the screen in one drag (zoom out first).
- Clips give TalkBack a description, their selected state and a click action; handles, frames and labels are hidden from it — cost if wrong: trimming and reordering need touch.
- The clip's speed badge follows the person's locale (`editor_speed_value`, "%1$s×") — cost if wrong: none.

### Task 8 — tools, panels, undo and redo, full screen

- The editor screen takes one `EditorActions` interface instead of ~30 callbacks — the screen stays readable and the tests use one recording fake — cost if wrong: none for the person.
- Split is also offered with nothing selected, cutting the clip under the playhead — saves selecting first — cost if wrong: one more tool in that row.
- Phase 1's scrubber under the preview is gone (the timeline scrubs); its adjustable "Playhead" value moved onto the timeline so TalkBack can still set the time; full screen keeps a scrubber — cost if wrong: none.
- Full screen grows the same picture in place (top bar, timeline and tools hidden) instead of a separate overlay — Media3's composition player throws when a stale surface is cleared, and one surface also avoids a black flash — cost if wrong: none.
- An empty project shows only the empty state; undo and redo show only in video projects until photo editing exists (Phase 3) — no permanently disabled buttons — cost if wrong: Ratio cannot be changed before media is added (it is chosen at creation).
- Speed and Duration sliders are logarithmic (1× in the middle; 0.5–30 s), in steps of 0.05× and 0.1 s; Volume is linear, 0–200% in 1% steps; speed presets 0.25×, 0.5×, 1×, 1.5×, 2×, 4× — cost if wrong: taste.
- Ratio's Original is the first clip's own proportions, reduced (1440×1080 → 4:3) — cost if wrong: none.
- Mute switches to Unmute, which returns to 100% rather than the earlier level — cost if wrong: one slider move.
- Go to time keeps Go disabled and explains under the field while the text is not a time, and uses a text keyboard (Compose offers no time keypad) — cost if wrong: ':' may need the keyboard's symbols page.
- Playback keeps the screen awake — a preview that dims mid-play is a defect — cost if wrong: none.
- Frame steps work whenever the project has length, even with every clip offline (the playhead still moves) — cost if wrong: none.
- Nine icons bundled from Material Symbols through `tools/icons`; `FfSlider` added to the design system (Phase 3's adjustments need it too) — cost if wrong: none.

### Task 9 — crop, rotate and flip

- Crop covers the whole workspace (preview, timeline and tools), not the preview alone; the preview stays composed under it, hidden from TalkBack and from touches, so its surface is never handed over — a pending crop cannot be stranded by selecting another clip or scrubbing — cost if wrong: the timeline is out of sight while cropping.
- Done applies the crop as one edit, only when something changed; Back leaves without applying — cost if wrong: someone expecting Back to keep a crop redoes it.
- Opening Crop pauses playback; other panels do not — cost if wrong: none.
- The still frame is the key frame nearest the playhead, not the exact frame — exact frames decode from the previous key frame, and the crop applies to the whole clip — cost if wrong: the still can differ slightly from the paused preview.
- Rotate keeps the same part of the picture, unless a fixed shape is chosen and the turn breaks it; then the crop is centred again in that shape — a person who picked 9:16 keeps 9:16 — cost if wrong: the crop's position under a fixed shape is lost on a turn.
- A shape replaces the crop with the largest centred crop of that shape, Original shows the whole frame, Free keeps the crop; the chips open on Free — cost if wrong: none.
- Reset returns to the untouched picture and is disabled when there is nothing to reset — cost if wrong: none.
- Only corners resize; with a fixed shape a corner follows the larger of the two movements — cost if wrong: taste.
- The crop box tells TalkBack how much it keeps ("Crop area, 56% × 100%"); shapes, Rotate, Flip and Reset work with TalkBack, moving or resizing the box does not — cost if wrong: see the minor issues below.

### Task 10 — Home quick tools

- Trim and Speed pick in their own gallery modes (one video; Video and Albums tabs), titled "Trim a video" and "Change a video's speed", and the tray's button says Open, not Create — the person asked to trim, not to make a project — cost if wrong: wording.
- "Ready to trim" is the first clip selected with its trim handles out (the editor has no separate trim mode); Speed also opens the Speed panel — cost if wrong: none.
- The editor applies the start tool once, so an editor recreated after the system ended the app keeps what the person did since — cost if wrong: none.
- The Home tool → gallery mode → editor start tool mapping lives in the app's navigation; the feature modules do not know each other — cost if wrong: none.

### Task 11 — translations, docs, release

- Version 0.2.0 for Phase 2 — the APK name and Settings › About show which phase a build is — cost if wrong: none.
- Trim is "Potong" and Crop "Pangkas" in both Malay and Indonesian everywhere (Home's Indonesian Trim said Pangkas, the AI Studio's smart crop said Potong pintar) — one word per tool — cost if wrong: wording.
- The Phase 2 design's editor section was updated to describe what was built (Crop over the whole workspace, full screen in place, Split with nothing selected, the ＋ at the timeline's edge, Done and Back in Crop) — cost if wrong: none.

## Final review

A review of the whole branch by its author (no independent reviewer was used), which is weaker than a
fresh review. It read the model, the media engine, the editor view model, the preview surface, the
filmstrip loader, the gallery and navigation changes and the CI job, and looked again at the classes
of failure Phase 1's review found (damaged project files, values a crafted file could carry). No
critical or important issue was found, so there was no fix pass.

Rulings:

- Device rotation while the editor is open was not tested (no device here, and the emulator job runs
  the media engine's tests only). Read from Media3's compose surface (1.11.1): it clears a surface
  only when it is given no player, which the editor never does (it removes the picture instead); a
  view that leaves, as on rotation, clears nothing, and the new view's surface replaces the old one as
  the player's output, so the stale-surface check that made full screen keep one surface is not
  reached. Same path as Phase 1 — cost if wrong: a crash when turning the phone in the editor;
  Phase 7's device tests should cover rotation.
- Imported project files start with a fresh editor state (Phase 1), so a damaged saved zoom never
  reaches the timeline; a zoom that is not a number falls back to fitting the project — cost if
  wrong: none found.

## Minor issues left for later

- The crop box cannot be moved or resized with TalkBack (shapes, Rotate, Flip and Reset can).
- The crop still is the nearest key frame, not the exact frame at the playhead.
- An open panel is not restored after the system ends the app in the background: the editor reopens
  with the tools row, and a crop or slider change not yet applied is lost (applied edits are saved).
- Each filmstrip frame opens the video afresh; on a slow phone a long clip's filmstrip fills more
  slowly at close zoom than it would with one reader per clip.
- For media whose size could not be read at import, the crop frame is square until the still loads.
- Trimming and reordering need touch; a dragged clip does not scroll the timeline at the screen edge;
  full screen does not turn to landscape by itself; Go to time opens a text keyboard.
- Lint warnings left from Phase 1: VectorPath (design system), unused `ff_canvas_light`, an obsolete
  `mipmap-anydpi-v26` folder, newer dependency versions available, and UnusedTranslation for `in`
  (the language list names Indonesian by its modern code `id`).
