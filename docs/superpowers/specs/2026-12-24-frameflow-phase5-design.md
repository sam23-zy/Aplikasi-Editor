# FRAMEFLOW Studio — Phase 5 design: Auto Edit, templates and creative assets

Status: design for Phase 5 of the [product brief](2026-12-21-frameflow-product-brief.md)
("Implement Auto Edit and the template system"; brief sections 4 and 7). The owner asked for every
phase to be built without stopping for review, so the calls below are mine (section 15) and the
owner may overturn any of them. It builds on the Phase 1 to 4 designs and their decision records.
Phase 5 is delivered in two parts (section 14).

## 1. Intent

After Phase 4 the person can make any edit by hand. Phase 5 makes the app build the video for them:
- **Auto Edit** takes the photos and videos they pick and looks at them on the phone. It then
  builds an edited project in the style they choose, timed to music.
- **Templates** are ready-made, original designs that the person fills with their own media.
- **Creative assets** are the app's own material, available to Auto Edit, templates and the
  editor: music, stickers, shapes, backgrounds, fonts and frames.

Whatever Auto Edit or a template builds is an ordinary project, so every part of it can be edited.

**Success:**
1. A person picks nine clips and six photos from a weekend trip, taps Auto Edit and chooses Travel.
2. After about twenty seconds of the phone looking through them, a 30-second video plays.
   - It uses the best part of each clip, cut on the beat of a built-in track.
   - Slides and pushes join the shots, and the photos zoom slowly.
   - Dark shots are brightened, and the title they typed slides up.
3. They switch to Cinematic. The same media plays again, slower, with dissolves and a film look.
4. They tap Edit, change one shot and export.
5. Later they open Templates, choose a Travel template and fill its eight slots.
6. They change its music, shorten it to 15 seconds and save their version as a template of their own.

### Goals
- **Auto Edit** works on 1 to 50 photos and videos.
  - It looks at the media on the phone: picture quality, motion, scene changes, loudness and date.
  - It offers the brief's eleven styles: Cinematic, Travel, Gaming, Lifestyle, Birthday, Memories,
    Social Media, Professional, Fast Montage, Minimal and Music Sync.
  - The person can adjust duration, music, aspect ratio, transition style, intensity, the clips'
    own sound, order and title.
  - It builds a real project: clips, transitions, colour, effects, photo motion, music and title.
    The project plays on the Auto Edit screen, where changing the style rebuilds it in place.
    "Edit" opens it in the editor and "Export" exports it.
- **Music**:
  - A library of twelve original tracks, synthesized on the phone and free of licences. Their
    beats are known exactly.
  - Beat detection for music from the phone, so any song can drive the cuts.
  - The library also appears in the editor's music picker.
- **Scene detection** (an AI Studio feature planned for this phase, done on the phone):
  - It finds the cuts in a video and splits the clip at them, as an editor tool.
  - It is also a one-step flow from AI Studio.
- **Templates (Part B)**:
  - A library of 30 original templates, three in each of the brief's ten categories.
  - Each one can be previewed and then applied to the person's media.
  - After applying, the person can:
    - replace media, edit the texts, change the music and adjust the duration;
    - save the result as their own template, which shows under "My templates".
  - Any project can be saved as a template.
- **Creative assets (Part B)**:
  - 30 stickers, 8 shapes in any colour, colour and gradient backgrounds, and 6 frames;
  - 10 bundled open-licence fonts;
  - the music library and 6 more sound effects.

### Non-goals
- **Face detection, smart crop, speech and any learned model:** these are Phase 6 (AI). Phase 5's
  analysis is measured from pixels and samples. It never claims to understand what is in the
  picture.
- **Blend modes:** Media3's compositor blends by opacity only. Templates get their light leaks,
  grain and glow from Phase 4's effects, which blend inside their own shaders (call 13).
- **Collage:** it is not in the brief. Phase 3 said it might come here, but it needs photo layers
  that crop to a cell, which is photo-editor work of its own (call 14).
- **Downloading templates, music or stickers:** there is no server. Everything ships in the app or
  is made on the phone.
- **Speed ramps and stabilization.**

### Anti-goals
- Auto Edit or a template producing something the editor cannot open, change or export the same way.
- A progress bar that moves on a timer, or a "Done" before the work is finished.
- Music, stickers or templates copied from other apps or services, or with unclear rights.
- An AI label on anything that is not a learned model. Scene detection says plainly that it
  compares frames.

## 2. Approaches considered

**Looking at media.**
1. *Sampled frames through `MediaMetadataRetriever` (chosen).* For each key frame the app reads
   the key frame itself, then the exact frame 120 ms later. Only the few frames after the key frame
   are decoded, so it is fast. The pair still gives a true short-term motion measure.
2. *Decode every frame with `MediaCodec`.* Accurate motion, but at best about four times real time
   per video: a minute of footage costs 15 seconds.
3. *A learned model.* Phase 6.

**Music.**
1. *Original tracks synthesized on the phone (chosen).* No licences, no download and no APK weight
   (about 30 KB of code). The beat grid is exact. A track is made the first time it is needed, in
   about two seconds, then kept, as Phase 4's sound effects are.
2. *Bundled recordings.* We have no rights to any, and twelve tracks would add 20 MB.
3. *A downloaded library.* There is no server.

**Beats of the person's music.**
1. *Spectral-flux onsets, tempo from their autocorrelation, and beats from dynamic programming
   (chosen).* This is the standard method in music information retrieval, and it is testable on
   synthetic audio.
2. *An energy threshold.* Fails on anything but four-on-the-floor music.
3. *A model.* Phase 6.

**What Auto Edit produces.**
1. *An ordinary project, built by a pure planner (chosen).* One renderer, everything editable,
   undo works from the first edit.
2. *A special "auto" project played by its own renderer.* Not editable, and a second renderer.

**Templates.**
1. *Recipes in musical time, filled by the same planner (chosen).* A slot is so many beats long, so
   new music or a new duration re-times the template.
2. *Projects with placeholder media, copied.* No re-timing, and the lengths are fixed.

**Previewing Auto Edit.**
1. *The shared composition and preview player on the Auto Edit screen, rebuilt in place (chosen).*
   Styles can be compared in seconds.
2. *Open the editor straight away.* Comparing styles means going back and forth.
3. *Render a preview file.* Slow.

## 3. Modules and model

| Module | What it gains |
|---|---|
| `core:autoedit` (new, JVM) | Pure Kotlin, so it is unit-tested on the JVM: frame metrics, scene-cut decisions, beat tracking, the music composer and synthesizer, Auto Edit styles and planner; Part B adds the template builder. |
| `core:media` | `analysis`: frame sampling, the media analyzer, the analysis cache and the scene finder. `audio`: the music library (renders and keeps tracks) and music beats (decodes and analyses the person's music). |
| `core:model` | `OwnedMedia` gains `ff-music:<id>`. Part B adds the template model and `ff-sticker:`, `ff-shape:`, `ff-bg:` and `ff-frame:` media, and built-in font ids (`builtin:<id>`). |
| `core:data` | Saving a whole generated document as a new project. Part B adds the template store. |
| `feature:autoedit` (new) | The Auto Edit screen, its option sheets and its view model. |
| `feature:editor` | The Scenes tool (Part A); Replace, Stickers, Shapes, Backgrounds, Frames and Save as template (Part B). |
| `feature:gallery` | Modes AUTO_EDIT (1–50 items), QUICK_SCENES (1 video); Part B adds TEMPLATE (1–slots) and REPLACE_CLIP (1). The music picker gains the built-in library and a mode that hands the choice back. |
| `feature:templates` | Part B: the library, the template screen and its preview. |
| `feature:home`, `feature:aistudio` | Auto Edit becomes available on Home. In AI Studio, Auto Edit and Scene detection become available and tappable. |

The project document keeps schema version 1 in Part A: Auto Edit uses only fields that exist. Part
B adds media URIs and font ids that older versions of the app never meet, because projects do not
leave the phone.

## 4. Looking at media (analysis)

`MediaAnalyzer.analyze(asset)` returns a `MediaAnalysis`. It is cached in
`cacheDir/analysis/<key>.json`, with a version number. The key hashes the URI, size, duration and
date taken.

**Videos.**
- *Sample times.* The analyzer lists the key-frame times with `MediaExtractor`: it reads sample
  flags only, never sample data. It keeps at most 48 key frames, spread evenly. Where key frames
  are further apart than 4 s, it adds exact-frame samples until there is one every 2 s, at most 24
  more.
- *Frames read at each sample.*
  - `getScaledFrameAtTime(t, OPTION_CLOSEST_SYNC)` at 160 px wide: the key frame. API 26 uses
    `getFrameAtTime` and scales the frame itself.
  - `OPTION_CLOSEST` at t + 120 ms, at 64 px wide: the motion partner.
- *Metrics.* `FrameMetrics`, which is pure, computes these from the ARGB pixels:
  - mean luma and luma spread, the contrast;
  - sharpness, as the variance of the Laplacian of luma, normalised by mean luma;
  - colourfulness (Hasler–Süsstrunk);
  - the clipped fraction: luma below 0.02 or above 0.98;
  - a 16-bin luma histogram and a 12-bin hue histogram weighted by saturation;
  - motion: the mean absolute luma difference between the key frame and its partner.
- *Shot boundaries.* Between consecutive samples, the histogram distance is
  `D = 0.6·Dluma + 0.4·Dhue`, each half the L1 distance. A boundary needs D > 0.30 and D > 3 × the
  video's median D. It is placed midway between the two samples.
- *Loudness.* `PcmDecoder` decodes the video's sound, and the RMS of each 250 ms window is kept in
  dBFS. A video longer than 10 minutes has loudness only for its first 10 minutes.

**Photos.**
- One decode at 160 px gives the same frame metrics. Motion is zero.
- The date taken comes from the asset (MediaStore or EXIF).

**Speed and cost.**
- Two items are analysed at a time, each with its own retriever, and bitmaps are recycled at once.
- Progress counts items honestly, and Cancel stops the work between frames.
- A file that cannot be read is skipped and counted; it never stops the rest.
- The aim is about 1.5 s per minute of video on a mid-range phone; Phase 7 measures it.

## 5. Music

### 5.1 The built-in library

Twelve original tracks. Each is a recipe that the composer turns into a score: chords, drum
patterns, bass, pads, keys and arpeggios, arranged as intro, A, B, A′ and outro, with seeded
variation. A streaming synthesizer then renders the score block by block, so memory stays flat.
The output is 48 kHz stereo, encoded to AAC at 192 kbit/s with the existing `AacFileWriter` and
kept in `filesDir/music/<id>-v<version>.m4a`. The beat grid comes from the score, so it is exact.

| id | Title | BPM | Key | Feel | Default for |
|---|---|---|---|---|---|
| wide-horizons | Wide Horizons | 84 | D minor | pads, piano, low hits | Cinematic |
| open-road | Open Road | 104 | G major | plucked strums, claps | Travel |
| neon-rush | Neon Rush | 128 | A minor | saw arpeggios, punchy drums | Gaming |
| golden-hour | Golden Hour | 112 | F major | keys, soft claps | Lifestyle |
| party-lights | Party Lights | 120 | C major | bright plucks, claps | Birthday |
| paper-memories | Paper Memories | 72 | E♭ major | electric piano, pad | Memories |
| feed-loop | Feed Loop | 124 | B♭ minor | four-on-the-floor, stabs | Social Media |
| clear-path | Clear Path | 100 | C major | piano, light drums | Professional |
| quick-cuts | Quick Cuts | 150 | E minor | driving drums, bass | Fast Montage |
| still-water | Still Water | 90 | A major | soft pulses, pad | Minimal |
| pulse-drive | Pulse Drive | 126 | F♯ minor | strong downbeats | Music Sync |
| late-tape | Late Tape | 82 | D major | swung drums, keys | — |

**Rules for every track.**
- Length: a whole number of 4-bar phrases, about 100 s.
- Peak at −1 dBFS after a soft limiter; RMS between −18 and −12 dBFS.
- No NaN and no DC offset.
- The same version always renders the same samples.

**Instruments.**
- Kick: a sine with a pitch drop, plus a click.
- Snare and clap: noise bursts through a band-pass, over a tonal body.
- Hats and shaker: high-passed noise.
- Bass: sub sine, or saw through a two-pole low-pass.
- Pad: three detuned saws per note through a low-pass.
- Plucks: Karplus–Strong strings.
- Electric piano and bells: two-operator FM.
- Lead and arpeggio: a pulse wave with a filter envelope.

**Processing.** A Schroeder–Moorer stereo reverb, a delay timed to the tempo, ducking of pads and
bass under the kick, and a master limiter.

**Where the library appears.**
- The music picker shows it as a **Library** tab next to the phone's music, with previews.
- Adding a track puts an `ff-music:<id>` asset on an audio lane, like any music.
- `MediaLocator` resolves the asset to its file. The track is rendered when it is chosen or
  previewed. A project that uses it re-renders it if the file is missing; the sound effects
  follow the same rule.

### 5.2 Beats of the person's music

`BeatTracker.analyze(mono, sampleRate)` is pure and returns a `BeatGrid`: tempo, beat times,
downbeat times and confidence. On the phone, `MusicBeats` decodes the first 4 minutes, mixes them
to mono at 22.05 kHz and streams them into the tracker. The result is cached by URI, size and
duration.

How the tracker works:
1. **Onset strength.**
   - STFT with a 1024-point Hann window and a 10 ms hop.
   - Log-compressed magnitude: log(1 + 1000·|X|).
   - Positive spectral flux, summed over bins up to 8 kHz.
   - The local mean over 0.5 s is subtracted, and the result is half-wave rectified.
2. **Tempo.** Autocorrelation of the onset envelope over 40–200 BPM, weighted by a log-normal prior
   centred on 120 BPM with one octave of spread. The peak is refined by parabolic interpolation.
3. **Beats.** Ellis's dynamic programme with tightness 100, then backtracking from the best final
   beat.
4. **Downbeats.** Assuming 4/4, the phase of every fourth beat that carries the most low-band
   (< 150 Hz) onset energy.
5. **Confidence.** The mean onset strength on the beats, divided by its mean overall, mapped to
   0..1. Below 0.3, a grid is "weak": Auto Edit then uses only the tempo, not the beat times, and
   says so.

## 6. The Auto Edit engine

### 6.1 Styles

| Style | Clip s | Beats per cut | Transition chance | Transitions | Length | Look | Effects | Motion target | Sound weight |
|---|---|---|---|---|---|---|---|---|---|
| Cinematic | 3.5 | 4 or 8 | 0.5 | Dissolve, Dip to black, Blur | 0.8 s | teal_orange 60% | Film 25% | 0.35 | 0.05 |
| Travel | 2.5 | 4 | 0.6 | Slide left, Push left, Zoom in, Wipe left | 0.4 s | vivid 50% | — | 0.5 | 0.05 |
| Gaming | 1.2 | 2 | 0.6 | Glitch, Zoom in, Spin, Push up | 0.25 s | vivid 60% | Glitch 35% on accents | 0.8 | 0.3 |
| Lifestyle | 2.0 | 4 | 0.5 | Dissolve, Slide up, Push left | 0.4 s | warm 45% | Glow 20% | 0.45 | 0.05 |
| Birthday | 2.5 | 4 | 0.6 | Zoom in, Circle, Spin, Dip to white | 0.4 s | vivid 40% | Light leak 30% on accents | 0.6 | 0.25 |
| Memories | 3.5 | 8 | 0.8 | Dissolve, Dip to white, Blur | 1.0 s | vintage 55% | Film 30% | 0.35 | 0.05 |
| Social Media | 1.5 | 2 | 0.5 | Push up, Zoom in, Slide left, Spin | 0.3 s | vivid 45% | — | 0.6 | 0.15 |
| Professional | 3.0 | 4 | 0.4 | Dissolve, Wipe left, Push left | 0.5 s | matte 30% | — | 0.3 | 0.05 |
| Fast Montage | 0.8 | 1 | 0.25 | Zoom in, Push left, Glitch, Wipe right | 0.15 s | vivid 50% | Shake 30% on accents | 0.85 | 0.05 |
| Minimal | 3.0 | 4 | 0.2 | Dissolve | 0.5 s | matte 25% | — | 0.2 | 0.05 |
| Music Sync | beat | 1 or 2 | 0.4, on downbeats | Push (all four), Zoom in, Glitch | 0.2 s | vivid 40% | — | 0.7 | 0.05 |

**More about each style.**
- Each style has a title look (font, size, colour, position and animation from Phase 4's text
  engine), a default track (section 5.1) and a default for the clips' own sound: on for Gaming,
  Birthday, Social Media and Professional.
- An *accent* is a cut on a downbeat, or every fourth cut when there is no music.
- Cinematic plays clips from footage at 50 fps or more at half speed, which is real slow motion.
  No other style changes speed.

**Intensity** scales the style:

| Intensity | Clip lengths | Transition chance | Effect strength | Beats per cut |
|---|---|---|---|---|
| Low | ×1.35 | ×0.6 | ×0.6 | — |
| Medium | ×1 | ×1 | ×1 | — |
| High | ×0.7 | ×1.3 (at most 0.9) | ×1.3 (at most 1) | halved (at least 1) |

### 6.2 Options (the Auto Edit screen's rows)

| Option | Choices | Default |
|---|---|---|
| Duration | Auto, 15 s, 30 s, 45 s, 60 s | Auto |
| Music | the style's track, any library track, From your phone…, None | the style's track |
| Aspect | Auto, 9:16, 16:9, 1:1, 4:5, 21:9 | Settings' default; Social Media 9:16 |
| Transitions | Style's own, Cuts only, Smooth, Dynamic, Glitch | Style's own |
| Intensity | Low, Medium, High | Medium |
| Original sound | on or off | the style's |
| Order | As picked, By date | As picked |
| Title | text, at most 60 characters | empty (no title) |

**Option rules.**
- Until the person sets music, aspect or original sound themselves, those options follow the
  chosen style.
- Music Sync always has music, so None is unavailable while it is chosen.
- **Auto duration:** the media's natural length, capped by style: 30 s for Social Media, Fast
  Montage, Gaming and Music Sync; 45 s for Travel, Lifestyle, Birthday and Professional; 60 s for
  the rest.
- **Natural length:** each video counts as up to 3 × its style's clip length; each photo as its
  clip length.
- **Transition choices:** Smooth = Dissolve, Dip to black, Dip to white and Blur. Dynamic = Push and
  Slide (all directions), Zoom in, Zoom out and Spin. Glitch = Glitch, Zoom in and the four Wipes.
- **Shuffle** varies the plan with the next seed. The same seed and options always build the same
  project.

### 6.3 Planning

`AutoEditPlanner.plan(request): AutoEditPlan` is pure and deterministic. The plan holds the
`ProjectDocument`, the number of items left out and the reasons. Its steps:

1. **Items** are readable assets with their analyses, in the chosen order. By date means date
   taken, then picked order.
2. **Target length T** is the chosen duration, or Auto. With music, T is snapped down to a bar line,
   so it ends on a downbeat; it is never shorter than one bar. T also never exceeds the music.
3. **Cut grid.**
   - With a strong beat grid, cuts fall on beats. The run between cuts is k beats, with k from
     {1, 2, 4, 8} closest to the style's clip length (Music Sync: 1 or 2).
   - High intensity, or a Music Sync accent, allows the next smaller k.
   - A weak grid uses the tempo alone.
   - Without music, runs come from the style's clip length, with ±25% seeded variation.
4. **Filling the runs.**
   - Items take runs in order. Each item first gets one run; leftover runs go to the videos with
     the most good unused footage.
   - Runs from the same video stay together and in time order.
   - If there are fewer runs than items, the lowest-scoring items are left out, in their places,
     and counted.
   - A video shorter than its run makes the run shorter, snapped down to the beat grid, but never
     below 0.4 s. A video shorter than 0.4 s is skipped as too short.
   - A photo run lasts at most 5 s and at least 1 s.
5. **Choosing footage.** A run takes the window of its length × speed with the best score.
   - Candidate windows start every 0.25 s.
   - A window must not overlap footage already used from that video, with at least 0.5 s between
     them.
   - Score parts:
     - A sample's quality = 0.35·sharpness + 0.25·exposure + 0.2·colourfulness + 0.2·(1 − clipping),
       each normalised across the selection.
     - Motion fit = 1 − |motion − style's motion target|.
     - The sample score = 0.6·quality + 0.3·motion fit + the style's sound weight × loudness.
   - Penalties: −0.3 for a window that crosses a shot boundary, −0.1 inside the first or last
     0.3 s of a video, and −0.2 for a sample with high motion and low sharpness (shake).
6. **Transitions.**
   - A cut becomes a transition with the style's chance × intensity; Cuts only gives none.
   - The kind is drawn from the palette with the seed. The length is the style's, at most 0.45 × the
     shorter neighbouring run; one shorter than 100 ms is dropped.
   - The transition is centred on its cut, so a cut on a beat stays on the beat. For a cut at c
     with transition length d, the outgoing clip ends at c + d/2 and the incoming one starts at
     c − d/2.
7. **Framing.**
   - A clip whose aspect is within ×1.67 of the canvas fills it: its placement scale is the cover
     scale.
   - Any other clip fits, over the canvas colour: black, or Part B's backgrounds.
8. **Photo motion (Ken Burns).**
   - Two keyframes per photo, at 0 and at its length, with Smooth easing.
   - The scale goes 1.00 → 1.08 on Low intensity, 1.12 on Medium, 1.18 on High, multiplied by its
     fill scale.
   - The direction alternates in and out, with a drift of up to 0.03 of the frame, chosen by seed.
   - Minimal keeps photos still.
9. **Colour.**
   - The style's look is the clip's filter.
   - Each clip also gets a basic correction from its window's samples:
     - mean luma below 0.35: exposure + (0.45 − mean)·1.5, up to 0.6;
     - mean luma above 0.7: exposure − (mean − 0.6)·1.2, down to −0.4;
     - contrast below 0.12: contrast + (0.18 − contrast)·2, up to 0.3;
     - colourfulness below 0.15, except for Minimal and Memories: saturation +0.1.
10. **Effects.** The style's effects at its strength × intensity, on every clip or only on
    accents, at most 3 per clip.
11. **Sound.**
    - **Placing the music:**
      - The music goes on an audio lane, from 0 to T, with a fade-out of one bar or 1.5 s,
        whichever is shorter.
      - Phone music starts at its first beat, skipping leading silence.
      - Phone music shorter than T shortens T to its own length, on a bar line.
    - **Clips' own sound off:** the main track is muted and the music plays at volume 1.
    - **Clips' own sound on:** the clips play at 1 and the music at 0.35.
12. **Title.**
    - When the title is not empty, it goes on a text lane in the style's look, from 0.3 s for
      min(3 s, the first two runs).
    - The project's name is the title, or "<Style> · <date>".
    - The canvas uses Settings' resolution and frame rate.

Each `AutoEditPlan` reports what it did, so the screen can show the length, the number of clips and
how many items were left out, and why.

## 7. The Auto Edit screen

```
←  Auto Edit                               ⟳ (shuffle)
┌────────────────────────────────────────────┐
│             preview, in its aspect         │
└────────────────────────────────────────────┘
 0:12 ───●──────────────── 0:30     28 s · 14 clips · 2 left out
 [Cinematic] [Travel] [Gaming] [Lifestyle] …         (styles, one row)
 Duration        Auto · 0:30      ›
 Music           Open Road        ›
 Aspect          9:16             ›
 Transitions     Style's own      ›
 Intensity       Medium           ›
 Original sound                  [ ]
 Order           As picked        ›
 Title           [ Lisbon         ]
 [ Edit ]                         [ Export ]
```

**Getting there.**
- Home's Auto Edit tool, or AI Studio's Auto Edit row, opens the gallery in AUTO_EDIT mode:
  videos and photos, 1 to 50 items, confirmed with **Next**.
- The screen first shows "Looking through your media · 4 of 12", with a real progress bar and
  Cancel.

**Building and previewing.**
- When analysis ends, the plan is built and plays from the start.
- Any change to a style or an option rebuilds the plan, which takes milliseconds, and plays it from
  the start.
  - A library track that is not yet rendered shows "Preparing music…" until it is.
  - Phone music shows "Finding the beat…" until its beat grid is ready.
- Tapping the preview plays or pauses it, and the bar scrubs.

**Saving.**
- Nothing is saved until **Edit** or **Export**. Then the plan's document is written as a new
  project with its thumbnail.
  - **Edit** opens it in the editor; Auto Edit and the gallery leave the back stack.
  - **Export** opens the editor with the export screen on top, so Back from export lands in the
    editor.
- Leaving any other way saves nothing.
- The picked items and the options survive process death in `SavedStateHandle`. Analyses are
  cached on disk, so restoring is quick.

**Messages and failures.**
- Items that cannot be read are listed as left out.
- If none can be read, the screen says so and offers Back.
- If the music fails to render or decode, the plan uses None and says so.

**From your phone…** opens the music picker in a mode that hands the chosen song back to Auto Edit
instead of adding it to a project.

## 8. Scene detection

`SceneFinder.find(asset, fromUs, toUs, onProgress)` returns the cut times inside the range.

1. **Coarse pass.** The same sampling as section 4, but over the range only, with at least one
   sample every 0.5 s.
2. **Candidates.** Each sample interval whose distance D passes the boundary test is a candidate.
3. **Refining.** Each candidate is bisected with exact frames (`OPTION_CLOSEST`) until the interval
   is shorter than two frames. A real cut is a jump between two neighbouring frames: if the last
   pair's D is at least 0.6 × the candidate's, the cut is the later frame's time. Otherwise the
   change was gradual, such as a pan or a fade, and is dropped.

**In the editor.**
- Main-track video clips get a **Scenes** tool. It runs the finder over the clip's trimmed source
  in the Phase 4 work dialog ("Finding scenes… 40%", with Cancel).
- It then splits the clip at each cut, mapped to timeline time through the clip's speed, as one
  undo step.
- Cuts closer than 0.5 s to the clip's ends or to each other are dropped.
- The result is "Split into 4 scenes" or "No scene changes found in this clip".
- Photos, offline clips and clips shorter than 1 s do not offer the tool.

**From AI Studio.** The Scene detection row opens the gallery in QUICK_SCENES mode (one video).
That makes a project and opens it in the editor with Scenes running, as Phase 2's quick Trim does.
The row's description says that it compares frames on the phone.

## 9. Templates (Part B)

**The model** (`core:model`, serializable, versioned):
- **Template:** id, name, category, aspect, tempo (BPM), slots, texts, stickers, music (a library
  track and its start bar, or none) and sounds (library sounds at beat positions).
- **TemplateSlot:** a length in beats, the incoming transition and its length in beats, speed,
  grade, effects, photo motion, placement and a media hint (any, prefer video, prefer photo).
- **TemplateText:** start and length in beats, placeholder text, style, animation, placement and
  lane.

Slots and texts are in beats, so a template follows any music: the template's tempo, or the beat
grid of the music chosen for it.

**The library.**
- 30 original templates, three in each category: Trending, Cinematic, Gaming, Travel, Social Media,
  Business, Photography, Birthday, Slideshow, and Intro and Outro.
- They are written as Kotlin data in `core:autoedit`, with names of our own. Each uses the app's own
  looks, effects, transitions, fonts, stickers and music.
- Most are 9:16. Cinematic, Business, Slideshow and the intros are 16:9; Photography is 4:5.
- An intro or outro has one or two media slots, a big animated title and a sound.

**Browsing and previewing.**
- The Templates tab shows category chips, with **My templates** first when the person has saved
  any. Below them is a grid of posters.
- A poster is drawn, not filmed: the template's colours, its title in its font, its length and its
  number of slots.
- Opening a template shows its screen. The template plays with placeholder pictures: generated
  gradient stills numbered by slot. Its music, texts, transitions and effects play as they will
  with the person's media.
- **Use template** opens the gallery in TEMPLATE mode: pick 1 to N items.

**Applying.**
- The template builder fills each slot like Auto Edit fills a run. It uses the same analysis and
  window choice, re-timed to the music's beat grid.
- With fewer items than slots, items are reused in order. A reused video gives its next best
  window.
- The result plays on a template result screen built from the same parts as the Auto Edit screen:
  - a strip of slot thumbnails; tapping one replaces its media (gallery REPLACE_CLIP);
  - Texts, where each placeholder is edited in place;
  - Music: the library, the phone's music or none;
  - Duration, as ×0.5, ×0.75, ×1, ×1.5 or ×2 of the beats, shown in seconds;
  - Edit and Export.

**In the editor.**
- **Replace** swaps a main clip's media but keeps its length, transition, colour, effects and
  motion. Video keyframes are moved to the new source window.
- **Save as template** (in the editor's menu) turns the project into a template:
  - Main clips become slots, timed in beats of the project's library music, or of 120 BPM without
    it.
  - Texts become placeholders.
  - Library music, sounds and stickers are kept.
  - The person's own media and phone music are not kept; the dialog says so.
- Saved templates are JSON files in `filesDir/templates`, each with a poster taken from the
  project's thumbnail. Long-pressing one in My templates offers Rename and Delete.

## 10. Creative assets (Part B)

| Asset | What ships | How it is used |
|---|---|---|
| Stickers | 30 original vector illustrations (hearts, stars, sparkles, arrows, speech bubbles, badges, party hat, balloons, crown, flame, music note, camera, plane, map pin, sun, moon, cloud, rainbow, trophy, gift, cake…) | The editor's **Stickers** tool adds one as an overlay at the playhead, for 3 s. It is drawn to a 1024 px PNG (`ff-sticker:<id>`) and is then an ordinary overlay: move, keyframes, opacity, effects. |
| Shapes | rectangle, rounded rectangle, circle, triangle, star, heart, line, arrow; any colour; filled or outlined | The **Shapes** tool; drawn to PNG (`ff-shape:<kind>-<argb>-<style>`); an overlay. |
| Backgrounds | 12 colours, 8 gradients | **Backgrounds** adds a colour or gradient card to the main track as a photo clip (`ff-bg:`). The project's canvas colour, behind fitted clips, is set from the same sheet. |
| Frames | 6 full-frame decorative overlays: instant-photo border, film strip, rounded vignette, dotted border, thirds grid, corner marks | The **Frames** tool; an overlay that covers the frame (`ff-frame:<id>`). |
| Fonts | 10 open-licence (OFL) display fonts, bundled with their licences | Listed in the text font picker before the phone's typefaces (`builtin:<id>`). The licences show in Settings → Licences. |
| Music | the library (section 5.1) | Music picker, Auto Edit, templates. |
| Sounds | 6 more synthesized effects: glitch, heartbeat, typewriter, bass drop, notification, applause | The existing Sounds sheet. |

Generated assets are made on first use, in `filesDir`, and made again when missing, like the sound
effects. They are drawn by the app's own code from fixed parameters, so they are the same on every
phone.

## 11. Where things live, permissions and limits

**Storage.**
- `cacheDir/analysis`: media analyses and music beat grids. They can be cleared and are made again
  when needed.
- `filesDir/music`, `filesDir/assets` (stickers, shapes, backgrounds, frames) and
  `filesDir/templates`.
- The Storage screen lists the analysis cache, the music and the assets, with sizes, and can clear
  the analysis cache.

**Permissions.** No new permission. Auto Edit reads what the gallery already may read; the person's
music needs the audio permission Phase 4 already asks for.

**Limits.**
- Auto Edit: 50 items, 60 s at most. Analysis: 48 key frames per video, plus up to 24 extra
  samples.
- Templates: up to 16 slots, and 6 text lanes as the editor allows.
- My templates: 100 at most.

## 12. Testing

**JVM unit tests** (`core:autoedit`):
- Frame metrics on synthetic pixels: flat grey has zero sharpness; a checkerboard is sharp; noise
  pairs show motion.
- The scene-cut threshold on synthetic distance series.
- The beat tracker on synthetic audio: clicks at 90, 120 and 150 BPM, a drum pattern with
  off-beat hats, and silence. Tempo must be within ±1 BPM, beats within 20 ms, and silence must give
  confidence 0.
- Every music track:
  - renders deterministically (hash), with no NaN;
  - peaks at −1 dBFS ± 0.1, with RMS in −18..−12 dBFS;
  - has the length its bars give;
  - and the beat tracker run on its PCM recovers its tempo within ±1.5%, a cross-check of both.
- The planner's rules, each pinned:
  - cuts on beats within 1 ms;
  - every item used when runs allow, and the left-out count when not;
  - windows that avoid shot boundaries and stay inside their media;
  - transitions within their limits, and none with Cuts only;
  - Ken Burns keyframes on photos;
  - exposure lift on dark clips;
  - length within one beat of the target;
  - the same seed giving the same plan, and the next seed a different one;
  - Music Sync never without music.

**Robolectric and Compose tests.**
- The Auto Edit view model and screen: progress, ready, each option sheet, a style change
  rebuilding the plan, shuffle, Edit and Export saving and navigating, failures.
- The gallery modes; the music picker's Library tab and its hand-back mode.
- The editor's Scenes tool, with a fake finder: splits as one undo step, the messages, Cancel.
- AI Studio statuses and taps; Home's Auto Edit tool.

**Device tests** (the CI emulator):
- The analyzer on generated videos: the red, green, blue and white steps video gives three
  boundaries, and the scene finder places its cuts within one frame of 0.5, 1.0 and 1.5 s; noise
  shows more motion than a solid colour; dark versus bright luma.
- `MusicLibrary` writes a playable AAC file of the track's length.
- `MusicBeats` on that file finds its tempo within ±2%.
- Auto Edit end to end: three generated clips → analysis → plan → a 10 s export with the right
  length, frames and sound.

Part B adds the template builder rules, the template store and the asset renderers (pixel checks).
It also adds device tests that export a filled template and a project with stickers, shapes, a
background and a frame.

## 13. Builder notes (settled before planning)

- **Window positions:** the planner works in microseconds, and window starts are rounded to whole
  milliseconds so the project file stays tidy.
- **Accents without music:** every fourth cut.
- **Ordering:** after shuffling, items still keep the chosen order; only windows, transition kinds
  and photo motion vary.
- **"Left out" means a whole item.** Footage of a used video that no run took is not counted.
- **Saving a plan** uses the repository's new `createProject(document)`, which writes the document,
  its summary row and its thumbnail (the first clip's frame). The project's id is new; the plan's
  ids for clips and tracks are kept.
- **Re-planning is cheap, but the preview is rebuilt:** a new composition goes to the same player.
  The player stays, so the surface does not flash.
- **The Library tab in the music picker** renders a track on its first preview. A track is rendered
  once per app version: a new version number re-renders.
- **Scene finder and Auto Edit analysis** share `FrameSampler`, so one fix serves both.
- **A weak beat grid** is reported in the screen's summary line ("This song has no steady beat, so
  cuts follow the style").
- **"Normalised across the selection"** means min–max to 0..1 over every sample of every item in
  the request; a measure that is the same everywhere counts as 0.5.
  - Exposure = 1 − 2·|mean luma − 0.5|, clamped to 0..1.
  - Loudness is the 250 ms RMS mapped from −50..0 dBFS to 0..1. A sample takes the window nearest
    its time.
  - Sharpness = Laplacian variance / (mean luma + 0.05), before normalising.

## 14. Delivery

Two plans, each executed, reviewed and released on its own:
- **Part A (0.5.0)**:
  - `core:autoedit`: frame metrics, cuts, beats, the music composer and synth, styles, the planner;
  - analysis, scene finder, music library and music beats in `core:media`;
  - the Auto Edit screen and flow;
  - the music picker's Library tab and hand-back mode;
  - the editor's Scenes tool, and quick Scenes from AI Studio;
  - AI Studio statuses; Home's Auto Edit; translations; release 0.5.0.
- **Part B (0.5.1)**:
  - the template model, library, store and builder;
  - the Templates tab, the template screen and preview, and the template result screen;
  - Replace and Save as template in the editor;
  - stickers, shapes, backgrounds, frames, fonts and sounds;
  - translations; release 0.5.1.

## 15. Calls (my decisions; the owner may overturn any)

1. Auto Edit's analysis is measured from pixels and samples: quality, motion, cuts, loudness and
   date. Faces and subjects wait for Phase 6, so nothing claims to recognise people.
2. Frames are sampled at key frames, each paired with the exact frame 120 ms later; there is no
   full decode.
3. Music is the app's own: twelve tracks synthesized on the phone, made on first use and kept.
4. The person's music gets real beat detection: spectral flux, autocorrelation and dynamic
   programming. A weak grid falls back to the tempo, and the screen says so.
5. Auto Edit makes an ordinary project, so everything stays editable, and preview and export are
   one renderer.
6. The Auto Edit screen previews the plan and rebuilds it in place. Nothing is saved until Edit or
   Export.
7. Items keep the order they were picked in, with "By date" as an option. Every item is used at
   least once when the length allows; otherwise the lowest-scoring items are left out and counted.
8. Transitions are centred on their cut, so music-synced cuts stay on the beat.
9. "Basic visual adjustments" are a measured per-clip exposure, contrast and saturation
   correction, under the style's look.
10. Music, aspect and original sound follow the style until the person sets them. Music Sync always
    has music.
11. Scene detection splits at frame-accurate cuts, found by bisection. Gradual changes are not cuts.
    It is labelled as frame comparison, not AI.
12. Templates are recipes in beats, filled by the same planner, so new music or a new duration
    re-times them.
13. Blend modes stay out. Light leaks, grain and glow in templates come from Phase 4's effects.
14. Collage stays out of Phase 5: it is not in the brief, and it needs cropping photo layers.
15. Generated assets (music, stickers, shapes, backgrounds, frames) are made on the phone from fixed
    parameters and made again when missing. Nothing is downloaded.
16. Ten open-licence fonts are bundled with their licences.
17. A saved template keeps only the app's own media and music. The person's media and phone music
    are left out, and the dialog says so.
18. The Auto Edit screen state survives process death but not a force close; a project exists once
    Edit or Export is tapped.

## 16. As built (Part A, 0.5.0)

Where Part A as built differs from or settles what the sections above leave open. Each line was a
decision taken while building; the plan's record of decisions has the reasons and what each costs
if wrong.

**Looking at media (section 4).**
- Key-frame times come from at most 48 seeks to evenly spaced moments (closest sync), not from
  listing every sample: listing makes `MediaExtractor` read the whole file. Extra samples fill gaps
  of more than 4 s, at most 24 per video and spread evenly; a video with no key frame is sampled
  from 0.
- The motion partner is read at 160 px like its key frame, and both are averaged down to 64 px to
  be compared, so a still picture full of detail never reads as moving.
- Loudness is measured by a pure `LoudnessMeter` in `core:autoedit`. The analyzer always tries the
  sound, since gallery items do not say whether they have any.
- Every cache file holds its version, so a file from an older version reads as missing. A file
  that cannot be opened gives no analysis and is counted as left out.

**Music (section 5).**
- The limiter's latency is compensated, so the audible beats sit exactly on the grid Auto Edit
  cuts to. Each master channel has a 5 Hz DC blocker, and each voice its own seeded generator, so
  a render never depends on block size.
- Each track's mix is tuned so sustained parts sit at about −13 to −14.5 dBFS RMS. The beat
  tracker recovers all twelve tempos within 0.12%, at confidence 0.65 or more.
- The tracker's tempo peaks on the autocorrelation plus half of it at twice the lag (Ellis's
  TPS2): a track with claps on 2 and 4 otherwise reads at half its tempo. The reported tempo is a
  least-squares fit to the tracked beats, and confidence is measured on that steady grid. Beats
  over leading or trailing silence are trimmed.
- Beat grids are cached beside the analyses as `beats-<hash>.json`, keyed with the tracker's
  version.
- A track id is lowercase words joined by hyphens. A project naming a track this version does not
  know opens with that sound offline; it is never refused.

**Styles and options (sections 6.1 and 6.2).**
- Each style's title look is drawn with system fonts: Cinematic in a widely spaced serif with slow
  fades, Travel condensed and sliding up, Gaming in the heaviest weight with a violet outline,
  popping in, and so on.
- Where the table gives two beat counts, the first is used; Low takes the second when it is
  longer, High when it is shorter. A single count halves on High.
- Without music (None, or music that failed), the clips' own sound plays unless the person turned
  it off, so no edit is silent by default.

**Planning (section 6.3).**
- A window's score is the time-weighted mean of its footage, each sample standing for the footage
  up to the next one.
- A video's claim on a leftover run is its good unused footage divided by the runs it already has
  plus one, so one long video does not take every leftover run.
- No run is shorter than 0.4 s: a remainder under 0.4 s joins the run before it. A photo that
  cannot get its 1 s before the end does not fit, and the lowest-scoring item is left out.
- On Auto, the edit grows by whole bars (up to the style's cap and the music's length) rather than
  leave items out for want of room. A chosen duration still leaves items out.
- With music, the bar after the last tracked downbeat also counts as an end when the music lasts
  to it.
- Transitions are drawn cut by cut from their own seeded stream, and their lengths are whole
  milliseconds. A video without footage for a transition's halves loses its longest transition.
- Photos alternate zooming in and out in the order they appear. The drift is at most
  min(0.03, (zoom − 1) / 2), so it never shows an edge; photos that fit rather than fill move
  around scale 1.
- The music clip ends at the plan's real end, which can be before T for photos alone. The title
  runs to the third clip's cut, or to the end, and is dropped when that leaves nothing after 0.3 s.
- Colour correction reads the samples inside the clip's window, or the nearest one.

**The Auto Edit screen (section 7).**
- The preview, scrubber, summary and styles stay on top, the option rows scroll beneath them, and
  Edit and Export are pinned at the bottom.
- "Looking through your media · 4 of 12" counts every picked item; an item that cannot be read
  counts as done at once. The Looking stage says what Auto Edit measures and that it does not
  recognise people or faces.
- Nothing readable is decided by planning without music: if no clip comes out, every item was
  unreadable or shorter than 0.4 s.
- Music that fails is remembered for the screen's life and not made again on every change.
- The title re-plans 600 ms after typing pauses; every other option re-plans at once. Edit and
  Export pause the preview and wait for the latest plan, so the saved project has the last change.
- The title field keeps the first 60 characters of a longer paste. Shuffle uses the Refresh icon.
- The gallery stays under Auto Edit, so Back, Cancel and the nothing-readable Back return to the
  picks; Edit and Export remove both from the back stack.
- Every hand-over (gallery to Auto Edit, the music picker, AI Studio's rows) acts only while its
  screen is still the current one, so a fast second tap opens nothing twice.
- A generated project is saved with its editor state, and its picture is the first main clip's
  frame at that clip's start.

**The music picker.**
- In a project it has two tabs, "Your music" first, then "Library". Opened from Auto Edit it shows
  only the phone's music, since Auto Edit's Music sheet already lists the twelve tracks.
- A library preview makes the track's file first ("Preparing…"), and a pick makes the file before
  it is handed on, so whatever takes it can play it at once.
- A pick always carries a name: the song's title, else the file's name without its extension,
  else "Song from your phone".

**Scene detection (section 8).**
- `SceneFinder.find` also takes the project's id, so a clip the project owns (a reversed copy) is
  found through `MediaLocator`. Bisection follows the half with the larger distance; an unknown
  frame rate is taken as 30 fps; the coarse pass is the first 70% of the progress.
- Each cut maps to the first timeline time whose source frame is on or after it, so the part after
  a cut starts on the new shot's first frame.
- A time Split cannot cut at (by an end, a cut or a transition) is skipped. "Split into N scenes"
  counts the parts the clip became.
- Reverse and Scenes share one work dialog, its progress and its Cancel.
- Quick Scenes on a video too short to look through says "No scene changes found in this clip"
  rather than opening silently.

**AI Studio and Storage (section 11).**
- A row is tappable only when its feature is available and has somewhere to open, so a feature
  made available without a screen shows Available with no dead tap.
- Storage lists, in order: Projects, Built-in music, Thumbnail cache, Media analysis and Temporary
  files. Built-in music shows its size with no Clear, because projects use those files; Media
  analysis can be cleared.

## 17. As built (Part B, 0.5.1)

Where Part B as built differs from or settles what the sections above leave open. Each line was a
decision taken while building; the plan's record of decisions has the reasons and what each costs
if wrong.

**The template model (section 9).**
- A template's stickers became **overlays**: any picture of the app's own over the picture (a
  sticker, a shape or a frame), with its placement and effects, so templates use frames and shapes
  as well as stickers.
- A slot can hold a **card**: its `art` names one of the app's background cards (`ff-bg:`), which
  the template fills itself. Only slots without a card take the person's media, and posters, the
  template screen and the gallery's limit count only those.
- A template also carries its poster colours and its canvas colour. Its rules add opaque colours,
  texts of at least a quarter beat, and half-beat positions to within 0.001 of a beat, for files
  written by hand; a saved file that breaks them is skipped.

**Filling a template (section 9).**
- Texts, stickers and sounds are timed through the slots: each keeps its share of its slot after
  the slots are rounded to half beats and scaled, so a title never drifts onto another clip.
- A transition lasts its beats at the music's tempo, centred on the cut, cut to half the shorter
  neighbouring slot, in whole milliseconds. A video too short for its slot plays at the fastest
  speed at which all of it lasts, down to 0.25×.
- On a weak beat grid the cuts keep a steady tempo from the start; past the end of a song shorter
  than the template they keep its tempo, so the edit runs its full length.
- A media slot no pick can fill (every usable item a video too short even at 0.25×) is left out,
  and the slots after it move up. When nothing can fill any slot, the result screen says nothing
  could be used instead of making an empty project.
- A card the phone cannot draw leaves its slot to the person's media, so the edit keeps its length
  and its title. A sticker or sound that cannot be made is left out, and the template plays
  without it.
- Media put in one slot from the strip takes the place of the pick that slot would have had; that
  pick sits the round out, so every other slot keeps its media.
- Placeholders are numbered by clip from 1, as the gallery counts the person's picks; cards play as
  themselves.

**The template screens (section 9).**
- The template screen and the template result screen live in `feature:autoedit`, beside Auto
  Edit, whose preview, option rows, sheets, looking and music they share; the Templates tab is
  `feature:templates`.
- The gallery opens for at most the template's clips: its route carries the limit, and what the
  system photo picker returns is cut to it.
- The result's Music sheet lists a chosen phone song first, then the template's own track, the
  other library tracks, From your phone… and No music. The template's track starts at its bar, any
  other music at 0.
- A poster's name is drawn in dark ink where the middle of its gradient is light (luminance above
  0.179), else light; a saved template's poster is its project's picture.

**In the editor (section 9).**
- Replace keeps the clip's id, place, length, volume, fades, transition, colour, effects and
  placement, but resets its crop and turn, which belonged to the old picture, and a reversed clip
  forgets what it reversed. A video too short at the clip's speed plays slower to fill it, down to
  0.25×; shorter still it is refused, and the gallery stays open for another pick.
- Replace sits after the timing tools, just before Transform; an offline clip keeps Relink and
  Delete instead.
- Save as template shows only for a video project with a main clip that is not a card. Slots are
  capped at 64 beats; with more than sixteen clips the sixteenth slot ends where the seventeenth
  began; a placement that only frames the media as the app would is dropped, so other media fill
  the frame too. Saving a template whose id is already saved replaces it without counting towards
  the hundred.

**Creative assets (section 10).**
- Background cards and frames are drawn at the canvas's shape, so their URIs carry the size:
  `ff-bg:<id>-<w>x<h>` and `ff-frame:<id>-<w>x<h>` (1080 × 1920 at 9:16). A card or frame keeps the
  size it was drawn at when the ratio changes later; the fit letterboxes it.
- A frame runs from the playhead to the project's end, on the first overlay lane with room; with
  less than 0.5 s left, or past the end, it lasts 3 s like other pictures.
- A background card goes on the main track after the clip under the playhead, for the photo length
  set in Settings, and is selected.
- The canvas colour is now drawn: behind the fitted picture and before the titles (one GPU pass,
  skipped for black), and behind the parts of a transition, so letterboxes match the clips around
  them, in the preview and the export. The canvas row offers black first, then the twelve colours.
- Stickers are 1024 px with a white die-cut edge. The art panels stay open for more and select what
  they add. The editor's bar keeps Split, Add, Overlay, Audio, Text and Captions first, then
  Stickers, Shapes, Frames and Backgrounds, then Ratio, so the everyday tools need no scrolling.
- A shape's line is bold when filled and thin when outlined, so Filled and Outline always differ.
- The bundled fonts are drawn unbolded, as a one-weight face would otherwise get a faked bold; each
  titles two or three templates. A `builtin:` id this version does not carry counts as a missing
  font.

**Storage and testing (sections 11 and 12).**
- Storage adds the pictures the app has drawn and the saved templates; both are measured and never
  cleared, since projects use them.
- The emulator also checks the canvas colour around a fitted clip, around layers and through a
  wipe, and that the ten bundled fonts load.
