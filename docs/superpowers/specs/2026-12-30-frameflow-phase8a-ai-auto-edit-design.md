# FRAMEFLOW Studio — Phase 8 Part A design: AI Auto Edit (1.1.0)

Date: 2026-12-30. Builds on Phases 1–7 as built (1.0.0, merged into `main`). Product brief:
`docs/superpowers/specs/2026-12-21-frameflow-product-brief.md`. Auto Edit as built:
`docs/superpowers/specs/2026-12-24-frameflow-phase5-design.md`. Cloud AI as built:
`docs/superpowers/specs/2026-12-24-frameflow-phase6-design.md`.

The owner's request of 2026-12-30 has three parts, designed one at a time in this order:

- **Part A (this document): Auto Edit made by AI.** "Bahagian auto edit semua menggunakan ai, jangan
  auto Dari manual sekarang nih" — all of Auto Edit uses AI, not the rule-based way it works now.
- Part B: in Settings, a choice of which AI each feature uses. Designed after Part A.
- Part C: when importing video, setting resolution, frame rate and more before editing. Designed
  after Part B.

## 1. Intent

Auto Edit today measures brightness, sharpness, colour, motion, sound and the music's beat, and cuts
the footage by one of eleven fixed styles. It recognises nothing in the clips. Its own screen says
so ("It doesn't recognise people…"), yet AI Studio lists it as an AI feature. The owner wants an
Auto Edit that understands what is in the footage and edits it the way a person would: the best
moments, in a sensible story order, at a pace that fits the music, with a title, short texts and a
look. The owner also wants the result to be a finished video that does not look like a mechanical
template.

The owner chose option (a), "AI only", and approved this design in the conversation (translated):

- **The Auto Edit screen:** after the clips are picked, a box asks the person to describe the video
  they want, for example "holiday vlog, cheerful, 30 seconds". The box may be left empty. Style,
  aspect, length and music stay, but each starts at "AI chooses".
- **Make:** once the person allows it, the app sends small pictures and what is said in the clips
  to Gemini with the person's own key, never the whole videos. The AI chooses the best moments, the
  story order, each shot's length, the transitions, the title, the on-screen text, the colour look
  and the mood of the music. Cost follows Google's prices for the key, and the monthly limit in
  Settings applies.
- **The result:** the app checks the AI's answer (for example, every time must fall inside its
  clip) and builds a normal project that can still be edited. The screen shows what the AI decided,
  and **Try again** asks the AI for another version.
- **On phones with Gemini Nano:** the AI runs without the internet, in a simpler version.
- **With no AI:** the screen says "Auto Edit needs AI" with a **Connect Gemini** button. No made-up
  edit.
- **The old way goes.** Templates still work without AI for anyone without a key.

### Goals

- **G1** An AI model makes every Auto Edit: Gemini through the person's key, or Gemini Nano where
  the phone has it.
- **G2** The person can describe the video in their own words. Style, aspect, length and music start
  at "AI chooses" and can be set.
- **G3** Only small pictures from the clips and their sound are sent to Gemini, after the person
  allows it. The whole videos are never sent.
- **G4** Every answer is checked before it is used. The result is a normal project that can be
  edited, exported and played like any other.
- **G5** With no AI available, Auto Edit says so plainly and offers to connect Gemini. Nothing else is
  made.
- **G6** The screen shows what the AI decided. **Try again** asks for a different version.

### Non-goals

- Parts B and C (above).
- **Templates, Scenes and the editor's own tools:** they stay as built. Scene detection is not
  machine learning either (it measures differences between frames). The owner was told, and the
  scope stands.
- **Captions inside Auto Edit:** Auto captions in the editor already do that.
- **Uploading videos** through Gemini's Files API.
- **Another cloud provider for Auto Edit:** Part B decides whether a feature offers more AIs.

### Anti-goals

- An edit made without AI and shown as the AI's. There is never a fallback to the old planner.
- Invented progress, such as a percentage for the AI's thinking.
- Sending more than the consent says: file names, dates, places, other metadata, or whole videos.
- A second charge nobody asked for, such as an automatic resend after an interruption.
- An answer used without checking: times outside a clip, unknown ids, or broken text.

## 2. Constraints

- **The brief's non-negotiables still hold:** a real working app; no buttons that do nothing; no
  fake progress or results; "Never pretend an AI feature works when its model or API is not
  connected"; AI Studio keeps Available, In development and Requires API apart; nothing promises
  hardware the phone lacks.
- **Keys are handled as in Phase 6 Part B:** each key is encrypted with the Android Keystore, kept
  out of backups, sent only in the provider's header, and never shown in logs, errors, projects or
  the UI.
- **Phase 6 Part B's consent, monthly limits and error mapping apply** to every request.
- **minSdk is 26.** The Gemini Nano library `com.google.mlkit:genai-prompt:1.0.0` declares minSdk 26
  and depends on `genai-common:1.0.0` and `com.google.mlkit:common:18.11.1`, the same versions as the
  speech library already used (`genai-speech-recognition:1.0.0-beta1`). No version conflict.
- **CI has no Gemini key and its emulators have no Gemini Nano.** Those paths are tested with fakes
  (unit tests with a fake engine, and an HTTP test server), and with the emulator's real "not on this
  phone" status. Nothing is reported as tested on a phone that wasn't.
- **Emulator timings are reported as emulator timings.**
- **Phase 7's quality bars hold:**
  - lint at or under the baseline (app 6, designsystem 2, others 0);
  - translation parity with 0 problems;
  - every device-test skip explained in the log;
  - no test skipped, disabled or quarantined to get green.

## 3. Approaches considered

### 3.1 When no AI is connected

- **(a) AI only (the owner's choice).** Auto Edit needs Gemini or Gemini Nano, and the old planner
  is removed. Without a key and without Nano it says so. This is the only option that matches "all
  using AI". The cost: a person with neither cannot use Auto Edit. Templates remain for them.
- **(b) Small AI models on every phone.** ML Kit would find faces, smiles and what is in each shot,
  but the app's own rules would still decide the order and the cuts. That makes it half AI, and it
  is the "auto from manual" the owner rejected.
- **(c) Keep the old planner as a fallback labelled "no AI."** Rejected for the same reason.

### 3.2 How the AI sees the footage

- **(1) Upload the videos with Gemini's Files API.** This is the heaviest on data. It needs upload
  sessions, waiting for processing, and deleting files afterwards. The approved design says the
  whole videos are never sent.
- **(2) Small labelled pictures and compressed sound, inside the request (chosen).** The app
  decides exactly what is sent. Each picture is labelled with its clip and time, so the times in
  the AI's answer map back to the footage exactly. Gemini itself reads video as about one frame a
  second, so little is lost.
- **(3) Pictures and a transcript made on the phone.** The phone's speech model is missing on many
  phones and on every CI emulator, so the AI would often get nothing that was said.

### 3.3 The AI on the phone

- **(1) Gemini Nano in two steps (chosen).** First each picture is described and scored on its own,
  then the edit is planned from those short texts. This fits Gemini Nano's small context window.
- **(2) One request with every picture.** This overflows Nano's context window with any real set of
  clips.
- **(3) No AI on the phone.** The approved design includes it.

### 3.4 Where the work runs

- **(1) In the Auto Edit screen, with the AI's answer saved to disk as soon as it arrives
  (chosen).** Auto Edit is done in one sitting, from picking to the result.
- **(2) As an app-wide cloud job, like captions.** Cloud jobs, their records, the AI results folder
  and their notifications are built for a file that comes back and lands in a project. Resuming
  one would need the picks stored in the job record.

## 4. What the person sees

### 4.1 Getting there

Auto Edit opens from Home › Auto Edit and from AI Studio › Auto Edit.

**When no AI is available**, a sheet opens instead of the gallery. No AI means no Gemini key saved,
and Gemini Nano neither ready nor downloadable.

```
 Auto Edit needs AI
 Auto Edit is made by Gemini with your own key, or by Gemini Nano on
 phones that have it. This phone doesn't have Gemini Nano.
 [ Connect Gemini ]                                    Close
```

**Connect Gemini** opens Settings › AI providers on the Gemini row. Otherwise the gallery opens as
today, for 1 to 50 videos and photos.

### 4.2 Preparing

The existing "Looking" stage stays, with the same real count ("Getting your clips ready · 2 of 5"),
and a new note: "The app reads your clips on the phone to choose the pictures the AI will see."

### 4.3 Setup

```
 Auto Edit                                              ✕
 ┌──────────────────────────────────────────────────────┐
 │ ▣ ▣ ▣ ▣ ▣                       5 clips · 2:14        │
 └──────────────────────────────────────────────────────┘
 Describe the video you want
 ┌──────────────────────────────────────────────────────┐
 │ holiday vlog, cheerful, 30 seconds                    │
 └──────────────────────────────────────────────────────┘
 AI         Gemini · gemini-…-flash                      ›
 Style      AI chooses                                   ›
 Aspect     AI chooses                                   ›
 Length     AI chooses                                   ›
 Music      AI chooses                                   ›

 [               Make with AI               ]
 Small pictures and the sound of your clips go to Google Gemini.
```

- **Description:** optional, up to 300 characters.
- **AI:** Gemini (showing the model's name), or "On this phone (Gemini Nano)".
  - When Nano can be downloaded, its line says "Download first", and Make downloads it with the
    API's own progress before running.
  - When the phone has no Nano, the line is shown disabled with "Not on this phone".
  - Default: Gemini when a key is saved, otherwise Gemini Nano.
- **Style:** AI chooses, or one of the eleven styles (the names as today). A chosen style is an
  instruction to the AI, not a set of cutting rules.
- **Aspect:** AI chooses, 9:16, 16:9, 1:1, 4:5 or 21:9.
- **Length:** AI chooses (from 5 seconds to 3 minutes), 15 s, 30 s, 45 s, 1 min, 1 min 30 s, or
  3 min.
- **Music:** AI chooses (one of the twelve tracks, or none), a track, from the phone, or none.
  Preparing a song from the phone keeps today's statuses ("Preparing music…", "Finding the beat…").
- **The line under the button** says what goes where. With Gemini Nano it reads "Everything stays
  on this phone."

### 4.4 Working

Only real progress is shown:

1. **"Preparing pictures and sound · 37 of 120"** counts pictures and sound tracks written.
2. The second step depends on the AI:
   - Gemini: **"Sending · 3.1 of 8.4 MB"** counts bytes written to the connection.
   - Gemini Nano: **"Looking at pictures · 12 of 40"**.
3. **"The AI is editing…"** shows no percentage, only the time so far.
4. **"Building your edit…"**.

**Cancel** stops at once. If the request had already been sent, the screen says Google still counts
it.

Leaving the screen while the AI works asks "Stop the AI edit?" first.

### 4.5 Result

```
 ┌──────────────────────────────────────────────────────┐
 │                       preview                         │
 └──────────────────────────────────────────────────────┘
 0:28 · 9 moments from 4 clips · Gemini
 "A cheerful holiday vlog, from the beach to the night market."
 Style Travel · Look Warm · Music Open Road
 Aspect 9:16 ›                         Music Open Road ›
 [ Edit ]                                   [ Export ]
 Try again · Change settings                    ⋮ Report
```

- **The preview** plays the built project (the existing preview, play and seek).
- **The summary line** shows the length, how many moments from how many clips, and which AI made
  the edit. It is followed by the AI's own one-sentence summary, and by what it chose for style,
  look and music.
- **Notes** appear when they apply:
  - "1 clip wasn't used";
  - "The AI made 0:22 (you asked for 0:30)";
  - "On this phone · without sound" (Gemini Nano).
- **Aspect and Music** can be changed here without asking the AI again. The AI's moments are kept,
  framed again from its focus points, and cut again to the new beat (section 8).
- **Try again** makes a new request, which counts, asking for a clearly different version.
- **Change settings** goes back to Setup with everything kept. Make then sends a new request.
- **Edit** and **Export** save the project and open it, as today.
- **Report** opens Phase 7's report form, since the title, texts and summary are written by AI.

### 4.6 When something goes wrong

The existing cloud messages cover the usual failures:

- no internet, or the request timed out;
- the key was rejected, or must be entered again;
- no credits, or too many requests;
- the content was filtered, or the request was too large;
- the provider's own message, or provider trouble;
- the monthly limit reached, or consent needed.

Three more are new:

- **"The AI's answer couldn't be used"** means nothing valid was left after checking. It offers
  Try again.
- **"Interrupted: the app closed before the AI answered"** offers Try again.
- **Gemini Nano** can be busy, fail to run, or fail to download. Each says so and offers Try again.

None of these makes an edit by any other means.

## 5. What is sent to Gemini

### 5.1 Pictures

- **The cap:** at most 240 pictures in all.
- **Format:** each is fitted in a 384-pixel square (the size Gemini counts as one 258-token tile) and
  written as JPEG at quality 70.
- **Each picture is drawn again from a decoded frame,** so no EXIF, location or other metadata goes
  with it.
- **Where pictures come from:**
  - **Videos:** spacing is the larger of 1 s and (total video seconds ÷ (240 − number of photos)).
    Pictures are taken at spacing/2 + k × spacing, plus the first frame after each shot change found
    by the phone's analysis, unless a picture is already within half a spacing of it. Every video
    gets at least one picture. If the total is over 240, the pictures are thinned evenly.
  - **Photos:** one picture each.
- **Labels:** a short label goes before each picture: "[clip 3 · 12.0 s]" or "[clip 5 · photo]".
  Clips are numbered in pick order.

### 5.2 Sound

- **Format:** each video that has sound is sent whole as mono, 16 kHz AAC-LC at 24 kbit/s in ADTS
  frames (`audio/aac`), about 180 KB a minute. It is labelled "[clip 3 · sound]".
- **The cap:** at most 30 minutes of sound in all, in pick order. A clip beyond that is sent as
  pictures only, and the AI is told.

### 5.3 Words

- the person's description and choices;
- for each clip: its kind, its shape (width × height, upright), length, frame rate, whether it has
  sound, its pick order, and its place in date order (a rank from `dateTakenMillis` when the phone
  knows it, never the date);
- the person's music, when they chose it: its length and tempo;
- the building blocks the AI may use: transitions, looks, effects, styles, and the twelve tracks,
  each with a short mood line;
- the language for texts: the description's language if there is one, otherwise the app's language.

### 5.4 Size and memory

- **On disk:** pictures and sound are written to files in the app's cache, then streamed into the
  request body, base64-encoded as they are written. The request never sits whole in memory, and
  only one decoded frame is held at a time.
- **The ceiling:** at most about 6 MB of pictures and 5 MB of sound, under 20 MB on the wire, which
  is well within Gemini's limit for data sent inside a request.

### 5.5 Never sent

- file names, dates, places or other metadata;
- whole videos, or the project itself;
- anything after the request.

The key travels only in the request header. The cache files are deleted when the request ends,
whether it succeeded, failed or was cancelled, and again by the start-up storage sweep.

## 6. What the AI is asked, and what it answers

### 6.1 Instructions

- **The AI's role:** a video editor making one finished short edit from the person's clips.
- **What comes first:** the person's description, then the person's choices.
- **What to pick:** the best moments (faces, action, emotion, speech worth keeping). Avoid shaky,
  blurred or dark parts. Tell a story, and pace the cuts to the music's tempo and to the length
  asked for.
- **What to use:** only the building blocks listed. Never invent clips or times.
- **Texts:** titles and texts are short, in the language given.

The exact wording is the builder's (section 16).

### 6.2 The answer

The answer comes as JSON, using Gemini's structured output (`responseMimeType: application/json`
with a `responseJsonSchema`):

```
summary     string           one sentence for the person, in their language
style       one of 11        the edit's style (used for the title's look)
aspect      one of 5         only used when the person left it to the AI
look        one of 12, none
music       one of 12, none  only used when the person left it to the AI
title       string           may be empty; 40 characters at most
segments    1 to 80, in play order:
  clip          integer      the picked item's number
  start, end    number       seconds within a video
  seconds       number       a photo's time on screen
  speed         "0.5" "0.75" "1" "1.5" "2"
  transition    "cut" or one of the 21 transitions
  sound         boolean      keep the clip's own sound
  text          string       optional on-screen text, 40 characters at most
  focus_x, focus_y  0–1      what must stay in frame
  effect        none, FILM, RETRO, VHS, GLOW, LIGHT_LEAK, GLITCH or SHAKE
  motion        none, zoom_in or zoom_out   (photos)
```

Reading the answer is lenient:

- unknown fields are ignored, and missing optional fields take their defaults;
- text parts that the API marks as the model's thoughts are skipped.

### 6.3 The model

- **Which models count:** the Auto Edit model is chosen from the Gemini API's model list for the
  person's key. Only models named `models/gemini-…` that support `generateContent` count, and not
  ones whose names mark them as image, speech (TTS), audio, live, embedding or other special models.
- **The default:**
  1. a `…-flash-latest` alias, when the list has one;
  2. otherwise, the highest-version Flash that isn't Lite, with stable before preview;
  3. otherwise, the highest version.
- **Choosing another:** in Settings › AI providers › Gemini › "Model for Auto Edit". The list is read
  when that row opens, and reading it isn't counted. A saved model that leaves the list gives way to
  the default.
- **No model known yet:** the list is read before the first request, also not counted.

### 6.4 The request

- **The call:** `POST v1beta/{model}:generateContent`, with the key in its header as Phase 6 Part B
  does.
- **Settings:**
  - temperature 0.9, and a new random seed for every request;
  - at most 8,192 output tokens;
  - thinking left to the model.
- **Try again** uses temperature 1.0 and adds the previous summary with "make a clearly different
  version".
- **Time limits:** 120 s to send, 180 s for the answer.
- **Counting:** one request is counted for each Make or Try again. Reading the model list never is.
- **Errors:**
  - A finish reason of SAFETY, BLOCKLIST or PROHIBITED_CONTENT, or any prompt block reason, means
    the content was filtered.
  - MAX_TOKENS means the answer can't be used.
  - HTTP errors map as in Phase 6 Part B.

## 7. Checking the answer

Every rule here has a test.

1. **A segment must name a picked item that the phone could read.** Otherwise it is dropped.
2. **Videos:** start and end are clamped into the clip. The segment is dropped when start isn't
   before end, or less than 0.4 s of footage is left.
3. **Photos:** 0.8 to 6 seconds on screen; 2.5 s when missing.
4. **Speed:** the nearest allowed speed is used. 0.5× is kept only for clips at 50 fps or more;
   otherwise it becomes 0.75×. The played length must stay at least 0.4 s.
5. **No repeats:** a segment that repeats more than half of an earlier segment of the same clip is
   dropped.
6. **Length:**
   - When the person chose a length, an edit longer than 110% of it is trimmed from the end: the
     last segment is shortened, then dropped.
   - A shorter edit is kept, and the result says so.
   - When the AI chooses the length, the edit is capped at 3 minutes.
7. **Transitions:** an unknown transition is a cut, and the first segment has none. A transition is
   0.5 s (`Transition.DEFAULT_US`), shortened to fit half of each neighbouring segment, as the old
   planner did.
8. **Title and texts:** trimmed, control characters and line breaks removed, and cut at a word to
   40 characters. Empty ones are dropped, and a segment has at most one text. The summary is treated
   the same way, cut at a word to 200 characters.
9. **Unknown ids:**
   - look or effect → none;
   - style → the person's style, otherwise Cinematic, for the title's look;
   - music the AI chose → none.
10. **Focus:** clamped to 0–1; the centre when missing.
11. **Never silent:** with no music and no segment keeping its sound, every segment whose clip has
    sound keeps it.
12. **Nothing valid left:** "The AI's answer couldn't be used", never a made-up edit.

The checks collect notes (trimmed, a clip unused) for the result line.

## 8. Building the edit

The edit is built in pure Kotlin in `core:autoedit`. The output is a `ProjectDocument`, like the old
planner's.

- **Canvas:**
  - aspect: the person's choice, otherwise the AI's, otherwise the Settings default rule;
  - resolution and frame rate: from Settings, as today (Part C may change this).
- **Main track:** one clip per segment, in order, each with:
  - its source range and speed;
  - its transition in;
  - a grade: the look at strength 0.6, plus exposure correction from the phone's analysis of that
    range (`PlanStyling.correction`);
  - its effect, at the effects panel's default strength;
  - a placement scaled to fill the canvas (`PlanStyling.fillScale`), shifted so the focus point sits
    as near the centre as the filled frame allows;
  - for photos, Ken Burns motion (`PlanStyling.photoMotion`) when `motion` asks for it.
- **Sound:**
  - each clip's volume is 1 or 0, from its segment's `sound`;
  - the music (the person's track or the AI's) goes through `MusicBed`, at 35% under the clips when
    any segment keeps its sound, otherwise at full volume.
- **The beat:** with music that has a steady beat, each cut moves to the nearest beat within
  ±0.25 s where the footage allows, and the end moves to the nearest bar end within ±0.5 s. A song
  without a steady beat is not snapped.
- **Texts:**
  - the title runs from 0.3 s for up to 3 s, in the style's title look (`TitleLook`);
  - a segment's text uses a smaller look of the same style, in the lower third, for the segment's
    length minus 0.2 s at each end (at least 0.8 s).
- **Name:** the title, otherwise today's fallback name.
- **Changing Aspect or Music on the result** rebuilds from the same checked answer, without a new
  request.

## 9. Gemini Nano on this phone

- **Status** comes from the Prompt API's `checkStatus()`:
  - AVAILABLE → ready;
  - DOWNLOADABLE → "Download first" (Make downloads it with the API's own progress events, then
    runs);
  - DOWNLOADING → downloading;
  - UNAVAILABLE → not on this phone.
- **A Nano that refuses pictures** reads as not on this phone for Auto Edit. This is found with the
  first picture and remembered.
- **Step 1:** up to 40 pictures (at least one per item, the rest by video length), each fitted in a
  256-pixel square and sent alone. The model describes each in at most 12 words and scores it
  0–10, as JSON.
- **Step 2:** one text request with the clips, every picture's description and score, the choices
  and the building blocks.
  - The answer has the shape in section 6.2, without focus or effect.
  - The prompt is trimmed to the model's token limit (`countTokens`) by dropping the lowest-scored
    lines first.
- **No sound,** because Gemini Nano here reads text and pictures. The result says "On this phone ·
  without sound".
- **The same checking and building** as for Gemini (sections 7 and 8).
- **Nothing leaves the phone,** so there is no consent dialog and no monthly count.
- **Settings › AI on this phone** gains a Gemini Nano row with its status and Download.

## 10. Consent, cost and privacy

- **Auto Edit asks its own consent before its first Gemini request,** even when Gemini is already
  allowed for video. Gemini's current consent covers only "your words, and the photo if you add one,
  … to make a video". The new text:

  > Send to Google Gemini? Small pictures from your clips (not the whole videos) and their sound go
  > to generativelanguage.googleapis.com, so Gemini can choose the moments and make the edit. With a
  > key on Google's free tier, Google may use what you send to improve its products, and people may
  > review it.

  It is followed by the existing terms line.
- **Settings › AI providers › Gemini** shows two "Allowed to send" switches: Video (Veo), and Auto
  Edit.
- **Monthly limit:** one request is counted for each Make or Try again.
- **The privacy policy:**
  - the Gemini row adds "small pictures from your clips and their sound" for AI Auto Edit;
  - the on-phone list adds Gemini Nano.
- **Logs** hold only counts, sizes and timings: never pictures, prompts, answers or texts.

## 11. Where the work runs, and getting it back

- **The work runs in the Auto Edit screen's view model.** The picks and choices stay in saved state,
  as today.
- **The AI's answer is saved to the cache the moment it arrives,** and its file name is kept in
  saved state:
  - A restart after the answer arrived rebuilds the result without a new request.
  - A restart before it arrived shows "Interrupted" with Try again.
  - Nothing is ever resent on its own.
- **Edit and Export** save the project as today.

## 12. AI Studio, Home and Settings

- **`AiFeatureId.AUTO_EDIT`:**
  - on the phone: a new engine, `AiEngine.GEMINI_NANO`;
  - in the cloud: a new capability, `AiCapability.AUTO_EDIT`, whose provider is Gemini;
  - status: both are built, so `resolveAiStatus` reads Available with a Gemini key, or with Nano
    ready or downloadable, and Requires API otherwise;
  - place: both where the phone has Nano, otherwise cloud.
- **The AI Studio description** becomes "Gemini watches your clips and edits them for you, with your
  key or on this phone where it can."
- **Home and AI Studio** open the "needs AI" sheet when nothing is available (section 4.1).
- **Settings:**
  - the Gemini model row for Auto Edit (section 6.3);
  - the two consent switches (section 10);
  - the Gemini Nano row under AI on this phone (section 9).

## 13. What goes, and what stays

**Goes:**
- `AutoEditPlanner`, `Scoring`, `RunLayout` with its allocator, `CutGrid`, `FootageChooser`,
  `Intensity`, `PlanTransitions` and `TransitionSet`;
- the options Transitions, Intensity, Original sound, Order, Title and Shuffle, with their strings
  and tests;
- the cutting fields of `AutoEditStyle`.

**Stays:**
- `AutoEditStyle`'s names, title looks and default tracks, now used as instructions and as each
  track's mood;
- the analysis and its cache;
- the beat tracker, the composer and the twelve tracks;
- `MusicBed`;
- `PlanStyling`'s fill, correction and photo motion, which templates use;
- templates and Scenes.

## 14. Strings and docs

- **Strings:** every new string in English, Indonesian (`in`) and Malay (`ms`); old strings removed.
  Translation parity stays at 0 problems.
- **Docs:**
  - the README's Auto Edit sections and module table;
  - the store listing (`en-US`, `ms`, `id`): the full description, and the 1.1.0 release notes;
  - the privacy policy (section 10);
  - `docs/play-release.md`'s data safety notes: photos, videos and audio are shared with Google
    when AI Auto Edit uses Gemini with the person's key.
- **Version:** 1.1.0; the version code stays the CI run number.

## 15. Tests and verification

### Unit tests (JVM)

- **The picture plan:** spacing, shot changes, at least one per video, the 240 cap, photos.
- **The prompt:** its contents, labels, building blocks, language rule, and the schema.
- **Reading answers:** fields, defaults, and skipped thoughts.
- **Checking:** every rule in section 7.
- **Building:** beat snapping, focus framing, and building the document (clips, grades, sound,
  music volume, texts, name, aspect).
- **Rebuilding on the result:** for a new aspect or music.
- **Model choice:** filtering the list, the default, and a saved model leaving the list.
- **The Gemini client, against an HTTP test server:** the path and key header, parts in order, the
  streamed body and its size, filtered answers, MAX_TOKENS, and HTTP error mapping.
- **Gemini Nano, with a fake engine:** both steps, and trimming to the token limit.
- **The view model:**
  - the "needs AI" state, consent, and the stages with real counts;
  - Cancel, Try again, and aspect or music changes on the result;
  - a saved answer after a restart, and Interrupted.

### Device tests (API 26, 34 and 36)

- Pictures are decoded and written within their size.
- Sound is encoded to AAC (ADTS) and decodes back to the right length.
- An edit built from a fixed answer exports with the expected length and plays, without the
  network.
- Gemini Nano reads "not on this phone" on the emulator, and its row says so.
- In the app with no key, Home › Auto Edit opens the "needs AI" sheet, Connect Gemini opens AI
  providers, and AI Studio shows Auto Edit as Requires API.

### The brief's per-phase checks

- compile and fix build errors;
- navigation;
- real media processing (the device tests above);
- existing features (the full unit and device suites, monkey, the minified journey, and the
  profile);
- memory (one decoded frame at a time, and a streamed request);
- performance (preparation time logged, as emulator time).

## 16. Left to the builder

- the instructions' exact wording;
- the twelve tracks' mood lines;
- the smaller text looks;
- the exact layout within the design system;
- the Gemini Nano prompts;
- the schema's property names;
- effect strengths;
- error wording within the existing style.

## 17. Rulings

Each ruling gives its reason, then what it costs if it is wrong.

| # | Ruling | Why | Cost if wrong |
|---|---|---|---|
| R1 | Send small labelled pictures and compressed sound inside the request, not videos. | The app controls what is sent, the times map back exactly, and the approved design says no whole videos. | The AI sees no motion between pictures; Gemini reads video at about one frame a second anyway. |
| R2 | At most 240 pictures, in a 384-pixel square, JPEG quality 70. | One token tile each keeps cost and upload small. | Very long footage is seen sparsely, about one picture every 15 s for an hour. |
| R3 | Send sound as mono 16 kHz AAC at 24 kbit/s, at most 30 minutes in all, with no off switch. | Gemini hears speech in any language, plus laughter and cheering, on every phone. | Some people would rather send pictures only; an off switch would be a small addition. |
| R4 | The model comes from the person's model list, defaulting to a Flash, and is changed in Settings. | Model names change too fast to hard-code. | The default picks a weaker model, and the person must change it. |
| R5 | Auto Edit asks its own consent. | Gemini's existing consent covers only video generation. | One more dialog. |
| R6 | The work runs in the screen, with the answer saved, and is never resent on its own. | A single sitting; no surprise charges. | A process killed mid-request loses that request, and Try again costs another. |
| R7 | Lengths from 5 s to 3 min, offered as 15 s, 30 s, 45 s, 1 min, 1 min 30 s and 3 min. | Vlogs run longer than the old 60 s cap. | A long edit needs a longer answer. |
| R8 | The checking rules in section 7. | No answer is used unchecked. | Some of the AI's ideas are trimmed. |
| R9 | Snap cuts to the beat within ±0.25 s. | Cuts land on the beat exactly, as a person would place them. | The AI's chosen times move very slightly. |
| R10 | Music at 35% under the clips whenever any segment keeps its sound. | The project has no per-segment ducking. | Music is lower during parts that are silent anyway. |
| R11 | An edit is never silent when its clips have sound. | An answer with no music and no sound would be broken. | It overrides a silent edit the AI meant to make. |
| R12 | 0.5× only for clips at 50 fps or more. | Slow motion of 30 fps footage stutters. | The AI's slow motion on 30 fps clips plays at 0.75×. |
| R13 | Gemini Nano works in two steps, with at most 40 pictures and no sound. | It fits Nano's context window. | Simpler and slower edits on the phone. |
| R14 | The "needs AI" sheet appears before the gallery. | Nobody picks 50 clips only to learn they can't continue. | None. |
| R15 | Version 1.1.0 for Part A. | A feature release. | None. |
| R16 | Styles become instructions to the AI and keep their title looks. Their cutting rules go. | The owner approved keeping Style, and option (a) removes the rules. | Title looks stay fixed for each style. |
| R17 | Transitions, Intensity, Original sound, Order, Title and Shuffle go. | The AI decides these; the description box can still ask ("no transitions", "title: Raya 2026"). | No dedicated switch for each. |
| R18 | Texts are in the description's language, otherwise the app's. | Someone who writes in Malay gets Malay texts. | A mixed-language description gives mixed texts. |
| R19 | The request is streamed from cache files, base64-encoded as it is written. | Keeps memory small with 240 pictures. | None. |
| R20 | The consent says what Google's free tier allows. | Personal videos deserve a plain word. | None. |
| R21 | Cancel after sending says Google still counts the request. | It is true. | None. |
| R22 | Aspect and music can be changed on the result without a new request. | Saves money; the AI's moments and focus points still apply. | A small amount of extra UI. |
| R23 | Pictures are drawn again from decoded frames. | No EXIF or location leaves the phone. | None. |
| R24 | Report on the result. | Its title, texts and summary are AI-written content (Play's policy, Phase 7). | None. |

## Sources

- Gemini API, video understanding (frame sampling, limits for data inside a request, timestamps):
  https://ai.google.dev/gemini-api/docs/video-understanding
- Gemini API, structured output (`responseJsonSchema`):
  https://ai.google.dev/gemini-api/docs/structured-output
- Gemini API Additional Terms, unpaid and paid services (version of 2025-10-07):
  https://ai.google.dev/gemini-api/terms-archive/terms_10_07_25
- ML Kit Prompt API with Gemini Nano (pictures with text; devices):
  https://android-developers.googleblog.com/2025/10/ml-kit-genai-prompt-api-alpha-release.html and
  https://developers.google.com/ml-kit/genai
- `com.google.mlkit:genai-prompt:1.0.0` on Google's Maven repository (minSdk 26; depends on
  `genai-common:1.0.0`), read on 2026-12-30.
