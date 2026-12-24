# FRAMEFLOW Studio — Phase 4 design: audio, text, captions, transitions and advanced editing

Status: design for Phase 4 of the [product brief](2026-12-21-frameflow-product-brief.md) ("Add audio,
text, subtitles, transitions, and advanced editing tools"). The owner asked for every phase to be
built without stopping for review, so the calls below are mine (section 18) and the owner may
overturn any of them. Builds on the [Phase 1](2026-12-21-frameflow-phase1-design.md),
[Phase 2](2026-12-22-frameflow-phase2-design.md) and [Phase 3](2026-12-22-frameflow-phase3-design.md)
designs and their decision records. Phase 4 is delivered in two parts (section 17).

## 1. Intent

After Phase 3 a video project is one track of clips with colour, and a photo project has colour and
image layers. Phase 4 makes the video editor multitrack: music, voice-overs and sound effects under
the picture; text and captions over it; photo and video overlays (picture-in-picture) with
keyframed motion, chroma key and masks; transitions between clips; video effects; freeze frame and
reverse. The photo editor gains text, borders, effects and perspective, which Phase 3 promised for
this phase.

Success: a person makes a 30-second video from three shots. A dissolve and a slide join them. Music
fades out at the end, a voice-over recorded on the phone runs over the second shot, and a whoosh
marks the slide. A title pops in and fades out. Captions are imported from an SRT file and
restyled. A logo sits in a corner at 80% opacity, and a green-screen clip of the person is keyed
over the third shot. The preview plays all of it as it will be exported, the 1080p export matches,
and the captions also leave as an SRT file.

### Goals
- A multitrack timeline: the main track plus up to 3 overlay, 6 text, 1 caption and 6 audio tracks.
  Items move, trim, split, duplicate and delete, snap to each other, and tracks mute or hide.
- Every layer renders through one composition that preview and export share (Phase 2's rule).
- Audio: music from the device or from files, the sound of a video extracted, voice recording (with
  the device's noise suppressor where it has one), volume, fades, speed, waveforms, and a library of
  original sound effects.
- Text with system and imported fonts, colour, outline, shadow, background, alignment, spacing and
  in, out and loop animations. Captions with an editor, SRT import and SRT export.
- Transitions: 21 kinds, 0.1–2 s, set per boundary or applied to all.
- Overlays, keyframes for position, scale, rotation and opacity, a transform for main clips, chroma
  key, masks, video effects, freeze frame and reverse.
- Photo editor: text, a border, effects and perspective.
- Real processing verified on the CI emulator: pixels and decoded sound of exported files.

### Non-goals
- Automatic captions from speech, noise reduction and voice enhancement of existing clips, and
  automatic audio sync: these need AI models (Phase 6). Recording uses the device's own noise
  suppressor where there is one.
- Blend modes other than normal. Media3's compositor blends by opacity only, so other modes need
  a compositor of our own. They come with templates in Phase 5, whose light leaks and textures
  need them.
- Stabilization and motion blur need motion analysis that Media3 does not have; they are not shown.
- Stickers beyond emoji typed as text, and collage (Phase 5).
- Proxy media for heavy projects (Phase 7, performance).

### Anti-goals
- A layer, caption or sound that plays in the preview but not in the export, or the other way round.
- A track, button or effect that does nothing. A sound effect taken from elsewhere (licences).
- A recording or freeze frame lost or left behind: media the app makes for a project is copied
  with the project and deleted with it.
- A silent failure: a missing font, offline audio, an unreadable SRT file or a refused microphone
  each says so.

## 2. Approaches considered

**Layers.**
1. *One composition with several Media3 sequences* (chosen). Each overlay track, the transition
   layer and the main track are video sequences that Media3's `DefaultVideoCompositor` stacks.
   Audio tracks are audio-only sequences that Media3 mixes. Text and captions are bitmap overlays
   on the stacked picture. Preview uses `CompositionPlayer` with Media3's multiple-input video
   graph; export uses Transformer, which picks that graph itself when there are several video
   sequences (checked in 1.11.1's source).
2. *Render layers into a new file* (burn a picture-in-picture into the main track). Slow, no live
   preview, and every edit renders again.
3. *Draw layers in Compose over the preview and render them separately for export.* Two
   renderers, so the preview would differ from the export.

**Transitions.**
1. *Overlap, with the incoming clip's first part on its own layer* (chosen). The two clips overlap
   by the transition's length. The incoming clip's first part plays on a transition layer above
   the main track, so the incoming picture is always on top (slides and wipes need that) and
   transitions can follow each other. Each transition makes the project shorter by its length, as
   in common editors.
2. *Alternate clips between two layers.* Every second transition has the incoming picture
   underneath, which breaks the directional ones.
3. *Handles (media beyond the trims).* Keeps the length but fails on clips that are not trimmed.

**Text.**
1. *Android's text layout drawn into bitmaps, placed by Media3's overlay effect* (chosen).
   `StaticLayout` handles every script, emoji and imported font. Each text is drawn once into a
   cached bitmap and placed again on every frame, so animation needs no new bitmap (typewriter
   excepted).
2. *Glyphs drawn by our own shader.* Months of work for scripts and emoji.

**Editing on the preview.**
1. *While a text or an overlay is being edited or moved, the editor shows it as a still on top
   of the preview and the composition leaves it out* (chosen). It works on every device and costs
   one rebuild when editing starts and one when it ends.
2. *Media3's experimental redraw of the paused frame.* Smoother, but it needs Media3's
   experimental replayable cache and redraws only the first video input.

**Fades.** Media3's `GainProcessor` with equal-power fade shapes (chosen): it follows seeks, because
it takes its position from the stream. An own processor would repeat it.

**Recording.** `AudioRecord` with the platform `NoiseSuppressor`, MediaCodec AAC and `MediaMuxer`
(chosen). `MediaRecorder` gives no control over noise suppression.

**Sound effects.** Synthesized by the app's own code (chosen): original and free of licences.
Bundling a third-party pack brings licence terms and is not original.

**Reverse.** A reversed copy rendered on the device (chosen): MediaCodec decodes one group of
pictures at a time from the end, GL keeps the decoded frames, and the encoder writes them in
reverse. Media3 cannot play backwards.

## 3. Data model (core/model)

**Tracks.**
- `TrackKind` gains `CAPTIONS` (MAIN, OVERLAY, AUDIO, TEXT, CAPTIONS).
- `Track` gains `texts: List<TextClip>` for TEXT and CAPTIONS tracks, and `captionStyle:
  CaptionStyle?` for the CAPTIONS track. MAIN, OVERLAY and AUDIO tracks hold `clips`.
- `muted` applies to MAIN and AUDIO tracks; `hidden` to OVERLAY, TEXT and CAPTIONS tracks (a hidden
  overlay track's sound goes too). `locked` stays unused.
- Order in `Timeline.tracks`: the MAIN track, OVERLAY tracks from the bottom layer up, TEXT tracks
  from the bottom up, the CAPTIONS track, then AUDIO tracks. The picture stacks main, then
  overlays, then text, then captions.
- Within a track items are sorted by start and never overlap.

**Clips** gain these fields, each with a default that changes nothing:
- `fadeInUs`, `fadeOutUs`: for clips with sound; each at most 10 s, together at most the clip's
  length.
- `transitionIn: Transition?`: MAIN clips only, the transition from the clip before.
- `placement: LayerPlacement`: where an OVERLAY clip sits; for a MAIN clip, its zoom, pan and turn
  within the frame (default: as fitted).
- `keyframes: List<Keyframe>`: MAIN and OVERLAY clips, at most 50.
- `effects: List<EffectChoice>`: MAIN and OVERLAY clips, at most 3.
- `chromaKey: ChromaKey?`, `mask: LayerMask?`: OVERLAY clips.

**New types.**
- `TextClip(id, startUs, durationUs, text, style, placement, animation, keyframes)`. On the
  CAPTIONS track only id, times and text count; the style comes from the track.
- `LayerPlacement(centerX, centerY, scale, rotationDegrees, opacity)`. The centre is a fraction of
  the frame (−0.5..1.5), scale is 0.05..10 (1 is the fitted size), rotation is −720..720 degrees
  clockwise, opacity is 0..1.
- `Keyframe(atUs, placement, easing)`, where easing is `SMOOTH` or `LINEAR`. `atUs` is content
  time: for a media clip the position in its source, for a text the time since the text starts. So
  keyframes stay with the picture when a clip is trimmed, split or sped up.
- `Transition(kind, durationUs)`: 100 ms..2 s, with 21 kinds (section 9).
- `TextStyle(fontId, size, colorArgb, bold, italic, align, letterSpacing, lineSpacing,
  outlineArgb, outlineWidth, shadowArgb, shadowBlur, shadowDistance, backgroundArgb,
  backgroundRadius, backgroundPadding)`. `size` is a fraction of the frame's shorter side
  (0.02..0.4). Widths, blur, distance, radius and padding are fractions of the text size. `align`
  is START, CENTER or END. `fontId` is `system:<name>` or `font:<id>` for an imported font.
- `TextAnimation(enter, enterUs, exit, exitUs, loop)`, with lists in section 7.
- `CaptionStyle(style, position, offset)`: position TOP, MIDDLE or BOTTOM; offset −0.3..0.3 of the
  frame height.
- `EffectChoice(kind, intensity 0..1)`; `ChromaKey(colorArgb, strength, softness, spill)`;
  `LayerMask(shape, centerX, centerY, width, height, rotationDegrees, feather, roundness, invert)`
  with shapes LINEAR, MIRROR, CIRCLE and RECTANGLE.
- Photo projects: `PhotoEdit` gains `texts: List<PhotoText>` (text layers above the image layers;
  a `PhotoText` is a `TextClip` without times or animation), `border: PhotoBorder?` (width 0..0.2
  of the shorter side, colour), `effects: List<EffectChoice>` and `perspective` (vertical and
  horizontal, −1..1).

**Media.**
- Media the app makes for a project (recordings, freeze frames, reversed copies) uses the URI
  `ff-project:<file name>`. It resolves to the project's own `media/` folder.
- Built-in sounds use `ff-sound:<id>`.
- Everything else links to the person's files as before.

**Rules.**
- *Project length* is the end of the main track. Items on other tracks past it stay in the
  document. They are shown dimmed and are neither played nor exported.
- *Main track packing*: a clip starts where the one before ends, minus its own transition's length.
  Every main-track edit normalizes the track. The first clip has no transition. A transition is at
  most half of each neighbour, so two transitions never overlap. Then the track is packed again.
- *Edits* are pure functions returning a new document, or the same document when nothing changes
  (Phase 2's rule). Each committed gesture is one undo step.
- *Validation*: limits in section 14. Ids are unique across the document. Each kind of track holds
  only its own kinds of media. Every new field is in range.
- `.ffproj` import checks all of it; the format stays at schema 1.

## 4. Rendering (core/media)

**Render plan.** A pure Kotlin `RenderPlan` is built from the document. It holds:
- the length;
- the video layers, top to bottom, each a run of clips and gaps covering the whole length;
- the audio lanes;
- the text lanes.

Media3 objects are built from the plan, never straight from the document. Offline media becomes a
gap of its length (black and silent), so every layer stays in time. Items are cut at the project
end, and hidden and muted tracks are applied. Items being edited on the preview are left out
(section 7). When the new plan equals the old one, the preview keeps its composition, so selection,
playhead and live edits rebuild nothing.

**One video layer** (no overlays, no transitions): as in Phase 3. One sequence carries audio and
video, audio tracks are extra audio-only sequences, and Media3's single-input graph renders it.

**Several video layers.** The sequences are in this order:
- (0) A clock: a transparent 16×16 image lasting the whole length at the frame rate (preview: the
  project's; export: the chosen one). (As built: 16×16, the size of Media3's own blank frames; the
  design had 1×1, an edge case for decoders and samplers.) Media3 draws sequence 0 on top and takes the output's frame
  times from it (both checked in 1.11.1's source), so the output keeps a steady frame rate,
  whatever the layers are.
- Overlay tracks, top to bottom.
- The transition layer.
- The main track.
- The audio-only sequences.

**Gaps.** Gaps are Media3 gaps, whose placeholder frame is a 16×16 black square. The compositor
settings hide them: a layer's opacity is 0 for frames whose time falls in one of its gaps. The
output is always the project frame.

**Each clip's picture effects** come in this order:
1. Rotate, flip and crop (Phase 2).
2. Colour (Phase 3).
3. Effects.
4. Chroma key and mask.
5. Fit into the frame.
6. Placement: keyframes and transition motion, as one time-dependent matrix merged with the fit.
7. Finish: clips on the main and transition layers get an opaque black background, so letterbox
   bars stay black during a transition. Every clip gets its time-dependent opacity.

**Time.** Media3 gives every effect the frame's time on the composition's timeline, in preview and
in export. In 1.11.1's source, `CompositionPlayer` shifts each item's frames to composition time,
and Transformer adds the length of the items before. Time-dependent effects compute their state
from that time, and a device test pins it.

**Preview graph.** The preview uses Media3's multiple-input graph when the plan has several video
layers and the single-input graph otherwise. Switching replaces the player, and the editor shows the
new one. If a device cannot play the layers together, the preview says so. Export still renders
them. (As built, for the layered preview only: each layer plays its videos and its photos as two
inputs, the videos with a never-shown black filler video where the layer has none, the player does
not pre-warm video, and a trimmed video starts at the key frame before its cut with the frames
before the cut dropped. Media3 1.11.1's layered preview stalled or ended early without these; the
export keeps one input per layer with gaps.)

**Text and captions.** One `OverlayEffect` on the whole composition holds one bitmap overlay per
text track, bottom to top, then one for the captions. On each frame, a track's overlay shows the
item active at that time. Each item's bitmap is drawn once per text and style and cached (the
typewriter animation caches one per visible length). The bitmap is drawn at the largest size its
animation and keyframes reach, so it is never enlarged. A single composition-level fit to the frame
keeps gap frames in the one-layer case at the frame size.

**Audio.**
- Main and overlay clips keep their sound in their own sequences. Audio tracks are audio-only
  sequences with gaps. A video placed on an audio track plays its sound only.
- Volume is Phase 2's. Fades use equal-power shapes. (As built: one gain processor of FRAMEFLOW's
  own, on every piece with sound, carries its volume and fades, in place of Media3's
  `GainProcessor`.)
- A transition crossfades the two clips' sound over the overlap.
- Media3 mixes every sequence, with no limiter: many loud sources together can clip, and the volume
  controls balance them.

**Media location.** `MediaLocator` turns an asset into a playable URI for its project. It maps
`ff-project:` to `filesDir/projects/<id>/media/<file>` and `ff-sound:` to the generated sound,
which is made again if missing. Every place that plays, decodes or thumbnails media goes through it.

## 5. Timeline (feature/editor)

```
 0:00      0:05      |0:10      0:15
 CC  [cue ][cue]     |   [cue]
 T   [  Title  ]     |
 ▣   [ logo.png ~~~~~|~~~~~~~~~~~ ]
 ▶   [clip 1  ]◇[clip 2 ]◆[clip 3 ]   (+)
 ♪   [~~~~~~~~~~ music ~~~~~~~~~~~~~~~~]
 ♪               [~voice~]  [whoosh]
```

- **Lanes**, top to bottom: captions, text (top layer first), overlays (top layer first), main,
  audio. The picture stacks in the same order, so a higher lane is a higher layer.
  - Main is 56 dp with its filmstrip, as before. Other lanes are 36 dp.
  - Texts and captions show their words. Overlays show a filmstrip or the photo. Audio shows its
    waveform and name.
- **Size.** The lanes scroll up and down when they do not fit, while the ruler and the playhead
  stay. The timeline grows with its lanes, up to 40% of the editor's height.
- **Lane controls.** A narrow strip at the start of each lane shows its kind. Tapping it mutes the
  main or an audio lane, or hides an overlay, text or captions lane. Muted and hidden lanes are
  dimmed. (As built: a muted main lane is not dimmed, since its pictures still play; its clips show
  the muted mark.)
- **Selection.** Tapping an item selects it, and the tool row follows (sections 6–11). Tapping
  empty space deselects.
- **Moving.** A long press then drag moves an item in time and to another lane of its kind. Edges
  trim it. Items never overlap: a drop goes to the first lane of its kind where it fits, else to a
  new lane, else back where it was. The main track keeps Phase 2's reordering and trims. (As built:
  an offline item can be moved but not trimmed, since a trim's limits come from its media.)
- **Snapping.** Moves and trims snap to the playhead, the project's start and end, main-clip
  boundaries and every item edge on every lane. The threshold is 10 dp, with a light haptic tick
  when an edge snaps. (As built: a main-clip trim snaps to the playhead, the start and lane items'
  edges, not to main boundaries or the project end, which move with the trim.)
- **New items** go at the playhead on the first lane of their kind with room, else on a new lane.
  At the lane limit a message says so.
- **Past the end.** Items past the project end show a dimmed tail.
- **Transitions.** Boundaries on the main track show a marker: ◇ for none, ◆ for a transition
  (section 9). (As built: no marker at the selected clip's edges, where its trim handles are, none
  while a clip is lifted, and none where a neighbour is narrower on screen than the 20 dp marker —
  zooming in shows them.)
- **Editing.** Split, Duplicate and Delete act on the selected item. With nothing selected, Split
  cuts the main clip at the playhead (Phase 2). A duplicate goes right after the original, or at
  the same time on another lane.

## 6. Audio

- **Tool row.** With nothing selected it shows Split, Audio, Text, Captions, Overlay and Ratio.
  Audio opens Music, Sounds and Record. (As built in Part A: Split, Add, Audio, Text, Captions and
  Ratio; Overlay comes with Part B.)
- **Music.** A picker screen lists the device's audio (MediaStore). It needs access to music; if
  refused, it explains, and Files still works. It has search, a play/pause preview, and Files (the
  system picker, any audio file). The audio goes in at the playhead, as long as itself or the rest
  of the project, whichever is shorter. (As built: every sound file with a length is listed, not
  only what MediaStore calls music, so recordings and downloaded sounds can be added.)
- **Sounds.** A panel lists 12 original sounds: Whoosh, Swish, Pop, Click, Tap, Ding, Chime, Rise,
  Drop, Boom, Shutter and Sparkle. ▶ plays one, + adds it at the playhead. (As built: each lasts
  at least 0.1 s, the shortest a clip can be, so Click and Tap last 100 ms.)
- **Record.** A panel with a record button, a timer and a level meter.
  - "Reduce background noise" appears only where the device has a noise suppressor, and is on by
    default.
  - While recording, the video plays muted from the playhead, so the voice can follow it.
  - Stop places the recording where it started. Cancel discards it. Leaving the app or an
    interruption stops and keeps what was recorded. (As built: Back also stops and keeps it; a
    recording ends, kept, when another app takes the microphone or no sound arrives for 3 s; while
    recording, nothing else can be changed; a take longer than the room on the sound lanes is
    shortened to it, keeping the whole file to drag its end back out; Record is refused up front
    when no lane has room at the playhead.)
  - The microphone permission is asked on first use. If refused, the panel explains and links to
    Settings.
- **Audio clip tools.** Split, Volume, Speed, Duplicate and Delete. (As built: an offline sound has
  Relink, which opens the Music picker, and Delete.)
  - Volume is 0–200% with Fade in and Fade out, each 0–10 s.
  - Speed is 0.25–4×, with pitch kept.
- **Extract audio** (video clips with sound) adds the clip's sound to an audio track at the same
  time, with the same media, trims, speed and volume. It sets the video clip's volume to 0, and
  writes no file. Undo restores both. (As built: offered only while the video's volume is above 0.)
- **Video clips' sound.** The Volume panel of video clips gains Fade in and Fade out.
- **Waveforms.** Peaks are decoded in the background, once per media file, and cached. A flat line
  shows until they are ready.

## 7. Text

- **Adding.** Text in the tool row adds "Text" at the playhead (3 s) and opens the text panel with
  the keyboard.
- **Text panel tabs.**
  - *Edit*: the words, up to 500 characters. Typing becomes one undo step when typing pauses for
    a second or the tab changes.
  - *Font*: nine system styles (Sans, Medium, Black, Condensed, Light, Serif, Mono, Casual, Script),
    imported fonts, Bold, Italic, and Import font.
  - *Style*: colour (20 swatches and opacity), outline (colour, width), shadow (colour, blur,
    distance), background (colour, opacity, roundness), alignment (start, centre, end), and letter
    and line spacing. (As built: one section at a time — Colour, Outline, Shadow, Background,
    Layout — picked by chips, and Animation likewise shows In, Out or Loop, so the panel stays
    short on small phones.)
  - *Animation*:
    - In: None, Fade, Slide up, down, left or right, Pop, Zoom or Typewriter.
    - Out: None, Fade, Slide up, down, left or right, Pop or Zoom.
    - Each of In and Out is 0.1–2 s long.
    - Loop: None, Pulse, Wiggle, Float or Blink.
- **Preview gestures.** On the preview a selected text moves by dragging, scales by pinching and
  turns with two fingers (Phase 3's layer gestures), inside a frame. (As built: anywhere on the
  paused preview, as photo layers move; a tap still plays and pauses; TalkBack has move, size and
  turn actions.)
- **Live editing.** While the text panel is open or the text is moving, the editor draws it on the
  preview from the same bitmap and placement, without animation, and the composition leaves it out.
  Closing the panel puts it back in. (As built: on the Animation tab the composition keeps the
  text, so its animation can be played. Opening the panel pauses and, when the playhead is outside
  the text, moves it in. A text added and closed blank leaves nothing behind, not even an undo
  step. A text on a hidden lane is not drawn while it is edited.)
- **Layout.** Lines wrap at 90% of the frame width at the text's own size. Typed line breaks stay.
  The typewriter counts characters as the reader sees them (graphemes), so emoji appear whole.
- **Selected text tools.** Edit, Font, Style, Animation, Split, Duplicate and Delete.
- **Imported fonts.**
  - TTF, OTF or TTC files up to 30 MB, accepted only if Android's font loader reads them.
  - Copied into the app's font library (at most 50) and named after the file.
  - A project whose font is missing shows its text in Sans, and the Font tab says so.

## 8. Captions

- **The panel.** Captions in the tool row opens the captions panel. It lists the cues with their
  times and text; the cue at the playhead is highlighted and scrolled into view. Tapping a cue
  moves the playhead to it and edits its text in place.
- **Buttons.**
  - *Add*: 2 s at the playhead, in the free space. (As built: the cue holds the word "Caption",
    selected to type over; Add is off where there is no room.)
  - *Delete*.
  - *Set start* and *Set end*: to the playhead.
  - *Shift all*: −0.1 s or +0.1 s, for every cue. (As built: each tap is one undo step.)
  - *Style*: font, size, colours, outline, background, position (top, middle or bottom) and offset.
    (As built: size is 2–15% of the frame's shorter side and the offset ±30%; there is no shadow;
    a change of position resets the offset.)
  - *Import SRT* and *Export SRT*.
- **Rendering.** Captions are always in the composition, since they are edited in the list rather
  than on the preview. They are burned into the exported video, and the cues show in their
  timeline lane.
- **Import.**
  - Reads UTF-8 (with or without a BOM), else Windows-1252, with CRLF or LF line endings.
  - Index lines are optional, and times are `HH:MM:SS,mmm --> HH:MM:SS,mmm` with `,` or `.`.
  - Tags (`<i>`, `<b>`, `<u>`, `<font>`, `{\an8}`) are removed.
  - Unreadable cues are skipped and counted.
  - When cues overlap, the earlier one ends where the next starts. They are joined into one if
    that would leave less than 100 ms.
  - Limits: 2 MB, 5,000 cues, 300 characters each.
  - With captions already there, it asks: Replace or Add.
  - (As built: UTF-16 with a byte-order mark is read too; the file picker offers any file and the
    contents decide; each cue is made at least 0.1 s and at most 10 minutes long; cues past 5,000
    are counted as not read.)
- **Export.** The cues in project time, cut at the project end, written as UTF-8 with CRLF line
  endings through the system's Save dialog, named after the project. (As built: characters file
  names cannot hold become "_", and a name with nothing left is "captions". Deleting the last cue
  removes the captions lane and its style with it.)

## 9. Transitions

- **Panel.** Each main-track boundary between clips of at least 0.2 s shows a marker. Tapping it
  opens the transitions panel:
  - None and the 21 kinds, as a grid with icons and names.
  - Duration, 0.1–2.0 s, limited to half of the shorter neighbour, which the panel shows.
  - Apply to all.
  - Choosing a kind plays the preview from 0.5 s before the transition to 0.5 s after it.
  - (As built: the kinds are a grid of two rows that scrolls sideways, each drawn as a small
    picture of its motion. "Up to" and the limit show beside Apply to all; the duration slider is
    off for None, and a new kind keeps the duration chosen. Apply to all is off when it would change nothing. The preview
    starts once the preview has the new transition loaded, and pauses at the end. Opening a
    transition lets go of the selection; selecting anything closes it. There is no Transition
    button in the tool row: the markers are the way in.)
- **Kinds.**
  - Dissolve; Dip to black; Dip to white.
  - Slide left, right, up or down: the incoming clip slides over.
  - Push left, right, up or down: both move.
  - Zoom in; Zoom out; Spin.
  - Wipe left, right, up or down: a soft edge sweeps across.
  - Circle: a reveal from the centre.
  - Blur; Glitch.
- **How.** During the overlap, the outgoing clip plays on the main layer and the incoming clip's
  first part on the transition layer above. Each kind is a function of eased progress (0..1). It
  gives each side's opacity, offset, scale, rotation, wipe edge, blur and glitch amounts. The
  sound crossfades at equal power.
- **Length.** The project gets shorter by each transition; clips keep their own lengths.
  Deleting, trimming or reordering keeps each clip's incoming transition, limited to fit. A split
  keeps it on the first part.

## 10. Overlays, keyframes, chroma key and masks

- **Adding an overlay.** Overlay in the tool row picks one photo or video in the gallery, imported
  as Add media imports. It goes in at the playhead on an overlay track, centred at half size:
  photos for 3 s, videos for their length up to the project end.
- **Moving an overlay.** A selected overlay moves, scales and turns on the preview with the same
  gestures as text. While it moves, a still of it follows the finger and the composition leaves
  it out until release. (As built: as with titles, the gestures act anywhere on the paused
  preview. The still is coloured, keyed and masked on the CPU as the composition does, at most
  720 px a side, but without effects. An overlay on a hidden lane has no still, so it cannot be
  moved until its lane is shown.)
- **Overlay tools.** Split, Speed, Volume, Opacity, Chroma key, Mask, Crop, Adjust, Filters,
  Effects, Extract audio, Duplicate and Delete. (As built: a video overlay also has Reverse, and a
  photo overlay has no Speed, Volume or Extract audio.)
- **Keyframes** (overlays, text and main clips).
  - A ◆ button by the preview's transport, shown when the selected item is under the playhead,
    adds a keyframe with the current placement, or removes the one at the playhead.
  - Once an item has keyframes, changing its placement at the playhead updates the keyframe there
    or adds one.
  - Between keyframes the values ease, Smooth by default or Linear per keyframe. Before the first
    and after the last they hold.
  - Keyframes show as diamonds on the selected item; tapping one moves the playhead to it.
  - (As built: a chip before the ◆ button shows the easing of the keyframe at the playhead, and a
    tap switches it. The ◆ button pauses playback first, so the keyframe holds the picture shown.
    It is hidden for offline items and while recording.)
- **Transform** (new tool for main clips): zoom, pan and turn the clip within the frame by pinching
  and dragging the preview, with keyframes. Two keyframes make a Ken Burns move. (As built: the
  preview's picture is drawn into a SurfaceView, which cannot be moved with the fingers, so during
  the gesture the stage draws a still of the clip, framed and coloured as the preview, over black
  where the fingers put it; titles and overlays are hidden under it until release. Opening
  Transform pauses playback, as Crop and Text do.)
- **Chroma key.** A colour (green by default, or picked by tapping the preview with the eyedropper),
  Strength, Softness and Spill. A GPU shader keys on chroma distance in YCbCr and writes opacity.
  (As built: the eyedropper reads the overlay's own picture, coloured as the preview shows it but
  before its key and mask, and averages the 5×5 pixels about the tap by their opacity; a clear spot
  picks nothing. The switch reads "Remove a colour". TalkBack has no eyedropper, so its users keep
  green and the sliders.)
- **Mask.** Linear, Mirror, Circle or Rectangle, with a centre (dragged on the preview), size,
  rotation, feather, roundness (rectangle) and Invert. A GPU shader writes opacity. (As built: the
  centre follows the finger from wherever the drag starts; the mask's outline moves live and the
  masked picture changes on release. TalkBack moves the centre in 5% steps.)

## 11. Effects, freeze frame and reverse

- **Effects** (main and overlay clips; photos in section 12).
  - Up to 3 per clip, each with an intensity.
  - The kinds are Blur, Glow, Glitch, VHS, Film, Retro, Light leak, Shake, Wave and Noise
    reduction.
  - The shaders are GLSL ES 1.00 written for FRAMEFLOW. Animated ones use the frame's time.
  - The panel shows tiles. Tapping one adds or removes it, and the selected effect shows its
    intensity slider. (As built: tapping a tile that is off adds and selects it, tapping one that
    is on selects it, and tapping the selected one removes it. The tiles, each with a small drawn
    picture, are two rows that scroll sideways; with none on, the slider's place says how many may
    be on. Reset takes them all off.)
- **Freeze** (main video clips) takes the frame at the playhead at full resolution and saves it as
  a PNG in the project's media. It splits the clip at the playhead and puts a 3-second photo clip
  between the two parts. The still keeps the clip's crop, turns, colour, effects and transform.
  (As built: Freeze acts on the selected clip with the playhead inside it, and selects the new
  still. Within the shortest clip length of the clip's start or end, the still goes before or after
  the clip instead of splitting it.)
- **Reverse** (main and overlay video clips, up to 60 s of trimmed source).
  - It renders a reversed copy, picture and sound, into the project's media, with progress and
    Cancel.
  - The clip then uses the copy, with the same length and speed. Reverse again goes back to the
    original. (As built: Reverse shows as on for a reversed clip. An HDR clip is not reversed yet,
    and the editor says so. The copy holds the frames shown in the trimmed part, and the sound is
    reversed over the same span.)
  - The copy keeps the source's size, up to what the device's encoder can make (at most 4K). It is
    H.264 at a bitrate at least the source's, with AAC sound at 192 kb/s.

## 12. Photo editor additions

- **Text**: the photo tools gain Text, using the text panel without Animation or Split. Text layers
  sit above image layers and move like them, and the Layers panel lists them in their own group.
  (As built: Text in the tool row always adds a new text at the centre and opens its panel; a text
  already there is taken up by tapping it on the photo, or with Edit in the Layers panel. Blank
  words are not kept: a text left blank goes when its panel closes. A text appears once its font
  has loaded. Up to 20 texts.)
- **Border**: a width (0–20% of the shorter side) and a colour, drawn inside the frame. (As built:
  a switch shows it, the width is kept in whole percent, the colours are the text panel's swatches,
  and the border is opaque.)
- **Effects**: the same shaders as video, without time: Blur, Glow, VHS, Film, Retro, Light leak
  and Noise reduction. (As built: up to 3, in the clips' panel.)
- **Perspective**: Vertical and Horizontal sliders in Crop. The picture is warped by a projective
  transform and scaled so the crop stays filled, with no empty corners. (As built: under a
  Perspective heading, each shown as −100 to 100. The crop stage warps as they slide, so the crop
  box shows what the photo will; release commits, and Reset straightens it too. Compare keeps the
  framing, perspective included.)

## 13. Live editing and selection details

- **Edit state.** `EditorState.selectedClipId` keeps its name and now holds any item's id. A
  selected transition boundary is not saved.
- **Text undo.** The text panel applies changes to the document straight away, so they are
  autosaved. Each style choice is one undo step; typing is one step per pause (section 7).
- **Rebuilds.** Live editing leaves the item out by id. Because the render plan is compared, edits
  to that item rebuild nothing until it goes back in.

## 14. Storage, permissions and limits

- **Project media.** Media made for a project lives in `filesDir/projects/<id>/media/`. It is
  copied when the project is duplicated and deleted with it, and never deleted while the project
  exists, since undo and version history may still use it. An `.ffproj` file carries no media, so
  on another device those items are offline and can be relinked.
- **Sounds**: `filesDir/sounds/<id>-v<generator version>.wav`, made on first use.
- **Fonts**: `filesDir/fonts/`, with an index written like the looks library's.
- **Waveforms**: `cacheDir/waveforms/`, rebuilt if cleared.
- **Permissions.**
  - `RECORD_AUDIO`, asked in Record.
  - `READ_MEDIA_AUDIO` on Android 13 and later, asked in Music. Older versions already have
    storage read access.
  - Files (the system picker) needs none.
- **Limits.**
  - Tracks: 3 overlay, 6 text, 1 caption, 6 audio.
  - Text: 500 characters. Captions: 300 characters each, 5,000 cues.
  - Per clip: 3 effects. Per item: 50 keyframes.
  - Transitions: 0.1–2 s.
  - Recording: 30 minutes. Reverse: 60 s of source.
  - Fonts: 50, of up to 30 MB each.
- **Memory.** Text bitmaps are cached up to 24 MB, and waveforms in memory up to 4 MB. (As built:
  each text bitmap is also held to 4 megapixels and 4096 px a side, so one drawing always fits the
  cache; a very large title in a 4K export can be drawn slightly below its size.)

## 15. Testing

- **JVM:**
  - Model edits: lanes, fitting, snapping, packing with transitions, normalization, keyframe
    interpolation and caption operations.
  - Validation and file import.
  - The render plan: sequences, gaps, transition parts, cuts at the end, offline gaps and items
    left out.
  - Transition and animation maths, and text layout parameters.
  - SRT reading and writing.
  - The sound generator, waveform peaks and the reverse plan (order of groups of pictures).
- **Robolectric:**
  - Timeline lanes: drawing, selecting, moving, trimming and snapping.
  - Panels: audio, record (with a fake recorder), sounds, text, captions, transitions, overlays,
    keyframes, chroma key, mask and effects.
  - View-model flows and permissions.
- **Emulator** (CI `media-tests`):
  - Exported pixels: gap hiding, overlay position and opacity, transitions (dissolve midpoint,
    slide position, wipe), text timing and position, chroma key, masks and effects.
  - Exported sound: mixed music, fades, the crossfade and extracted audio.
  - The preview plays a multi-layer composition to the end without error.
  - The recording encoder and muxer, fed synthetic sound.
  - Reverse (its first frame is the source's last), freeze frame and waveform decoding.

## 16. Builder notes (settled after reading this design as the person who will build it)

These answer what a builder would otherwise have to ask. Each one is my decision.

- **Other tracks keep their times.** Moving, trimming or deleting main clips moves nothing on other
  tracks. Items are placed in project time, not attached to a clip.
- **Inside a transition.** Split, Freeze and Reverse are not offered while the playhead is inside a
  transition's overlap. With nothing selected, Split acts on the clip whose own part, outside any
  overlap, holds the playhead.
- **Content time for photos.** A photo clip has no source position, so its keyframes count from
  the clip's start, as a text's do.
- **Text placement over time.** A text's placement at a moment is its keyframed placement, or its
  placement if it has no keyframes. The animation goes on top of that: slides offset it, Pop and
  Zoom scale it, and fades and Blink multiply its opacity.
- **Fades on the part that plays.** A clip cut at the project end fades out before the cut. A clip
  split into its transition part and the rest gets its fade-in on the first piece and its fade-out
  on the last, both in timeline time. The transition's crossfade multiplies them.
- **Transition parts.** The incoming clip's first part covers `durationUs × speed` of its source.
  The rest starts where that part ends, so keyframes and effects continue without a jump. A layer
  that would be empty, such as the transition layer of a project without transitions, is left out.
  A hidden overlay track does not count as a layer.
- **Defaults.**
  - Text: Sans, bold, white, 7% of the shorter side, centred, with a soft black shadow.
  - Captions: Sans, bold, white, 5.5%, with a black outline, at the bottom with an offset of 0.08.
  - Overlay: centred at scale 0.5.
  - Lengths: text and photo overlays 3 s, caption cues 2 s.
  - Any item lasts from `MIN_CLIP_US` to 10 minutes, as photos do.
- **Adding a caption.** Add puts a 2-second cue at the playhead, shortened to fit before the next
  cue but never under 0.5 s. With the playhead inside a cue, Add is unavailable.
- **While recording**, the timeline, tools and transport are locked; only Stop and Cancel work.
- **Pickers.** The Music picker is a new screen in `feature/gallery`. It returns the chosen audio,
  probed, to the editor, the way the Compress pick mode returns a video. Overlay uses the gallery's
  single-pick mode in the same way.
- **Accessibility and languages.** Every new control is labelled for TalkBack, and timeline items
  read out their kind, name and times. Every new string is in English, Malay and Indonesian.

## 17. Delivery

Two plans, each executed, reviewed and released on its own:
- **Part A (0.4.0)**:
  - the model and the render plan;
  - the multi-layer composition, including placement and transition motion;
  - audio: music, sounds, record, extract, fades and waveforms;
  - timeline lanes;
  - text, captions and transitions.
- **Part B (0.4.1)**:
  - overlays, keyframes and the main-clip transform;
  - chroma key, masks and effects;
  - freeze frame and reverse;
  - photo text, border, effects and perspective.

## 18. Calls (my decisions; the owner may overturn any)

1. Layers are Media3 sequences stacked by Media3's compositor. A transparent clock sequence on top
   keeps the frame rate steady.
2. Transitions overlap the clips and play the incoming part on its own layer. The project gets
   shorter by each transition.
3. The project's length is the main track's. Other tracks are cut at its end, never lost.
4. Text and captions sit above every video and photo layer: main, then overlays, then text, then
   captions.
5. Android lays out text into cached bitmaps.
6. On the preview, an item being edited is shown as a still and left out of the composition.
7. Keyframes are kept in content time.
8. Fades and crossfades are equal-power.
9. Recording uses `AudioRecord` with the device's noise suppressor where it has one.
10. Sound effects are synthesized originals.
11. Extract audio links to the video; it writes no file.
12. Media made for a project lives in the project's folder, under a project-relative URI.
13. Offline clips now play as black, silent gaps of their length (Phase 3 left them out), so every
    layer stays in time. The export sheet warns how many there are.
14. Blend modes wait for Phase 5. Stabilization and motion blur are not offered.
15. Reverse renders a copy, for up to 60 s of source.
16. Captions are one track, burned in, and also exported as SRT.
