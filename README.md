# FRAMEFLOW Studio

An Android video and photo editor, built in phases. This repository holds **Phases 1 to 7 and Part A
of Phase 8**: the
foundation every later phase builds on — projects you can create, keep
and resume, a custom gallery, and an honest view of what is still to come — the core video editor:
a zoomable timeline under a large preview, with trim, split, speed, volume, crop, rotate, flip,
undo and redo — the photo editor, colour for photos and clips, and export: videos and photos saved
to the gallery, shared, and compressed — the multitrack editor: music, sounds and voice-overs under
the picture, titles and captions over it, and transitions between clips — the advanced tools:
overlays, keyframes, a transform for main clips, chroma key, masks, effects, freeze frame and
reverse, with text, a border, effects and perspective for photos — and Auto Edit, which turns
picked videos and photos into a finished, editable edit cut to music made on the phone, with scene
detection in the editor — and templates to browse, preview and fill with your own media, with the
app's own stickers, shapes, frames, backgrounds, display fonts and sounds for any project — and AI
that runs on the phone: cut-outs, retouching, smart crop, auto captions, speech to text and
voiceovers, with Google's ML Kit and the phone's own voices — and cloud AI with your own keys: Groq
for captions and speech to text, and Stability AI for music (its picture tools, and Google's Veo
for video, were built too, but both services have since closed) — and, in Phase 7, version 1.0.0: faster start-up
and previews, tests on Android 8, 14 and 16 on every push, fixes, and what Google Play needs to
publish it — and, in Phase 8 Part A, version 1.1.0: Auto Edit made entirely by AI, with Gemini and
your own key, or Gemini Nano on phones that have it.

## Install the preview APK

Every push builds the app and publishes the APK, as a plain `.apk` file, in a single release:
**[preview-latest](https://github.com/sam23-zy/Aplikasi-Editor/releases/tag/preview-latest)**,
which always holds the newest build at a link that never changes. Each push replaces it, older
builds are not kept, and each successful build removes the older runs from the Actions list.

1. On an Android phone (Android 8.0 or newer), open
   [preview-latest](https://github.com/sam23-zy/Aplikasi-Editor/releases/tag/preview-latest) and
   download its `.apk` (named like `FRAMEFLOW-Studio-1.1.1-build<number>.apk`).
2. Open the file. If Android asks, allow your browser or file manager to install unknown apps.
3. Open **FRAMEFLOW Preview**.

Each preview build installs over the previous one. Preview builds use the package
`com.frameflow.studio.preview`, so they sit beside a future Play Store version, and are signed
with a public test key kept in this repository: they are for testing, not for distribution.

### Cara memasang (Bahasa Melayu)

Di telefon Android (8.0 ke atas), buka keluaran
[preview-latest](https://github.com/sam23-zy/Aplikasi-Editor/releases/tag/preview-latest), yang
sentiasa memegang build terbaru, dan muat turun fail `.apk`nya. Buka fail itu, benarkan pemasangan
apl tidak dikenali jika diminta, kemudian buka **FRAMEFLOW Preview**. Setiap build baharu dipasang
menggantikan build sebelumnya. Hanya satu keluaran disimpan: setiap push menggantikan APK di
`preview-latest`, dan setiap build yang berjaya memadam run lama daripada senarai Actions.

## What Phase 8 (Part A) contains: AI Auto Edit, 1.1.0

Auto Edit is now made entirely by AI: Gemini, with your own Gemini API key, or Gemini Nano on phones
that have it. No edit is ever made by rules instead: without either, Auto Edit says so.

- **Getting there** — Home's Auto Edit tool and AI Studio's Auto Edit row first look at which AI is
  there. With one, the gallery opens for 1 to 50 videos and photos; without, a sheet says "Auto Edit
  needs AI", and **Connect Gemini** opens Settings › AI providers at Gemini's key.
- **Setup** — describe the video you want (up to 300 characters, or nothing), then the **AI**
  (Gemini, with its model's name, or On this phone (Gemini Nano)), the **Style** (AI chooses, or one
  of the eleven styles, as an instruction to the AI), the **Aspect**, the **Length** (AI chooses,
  from 5 seconds to 3 minutes, or 15 s, 30 s, 45 s, 1 min, 1 min 30 s or 3 min) and the **Music**
  (AI chooses one of the twelve tracks or none, or your own pick: a track, a song from the phone, or
  none). The line under **Make with AI** says what goes where.
- **Working** — only real progress: the pictures and sound prepared ("37 of 120"), then the bytes
  sent to Gemini, or the pictures Gemini Nano has looked at; then "The AI is editing…" with the time
  so far, and "Building your edit…". **Cancel** stops at once.
- **Result** — the edit plays in place, with its length, how many moments from how many clips,
  which AI made it, the AI's own one-line summary and what it chose. **Aspect** and **Music** change
  without asking the AI again. **Try again** asks for a clearly different version and keeps the
  edit shown until the new one is built: a Try again that is stopped, fails or gives nothing usable
  offers **Back to your edit**, even after the app closed. **Change settings** goes back to Setup,
  **Edit** and **Export** save it as an ordinary project where everything stays editable, and
  **Report** reports what the AI wrote. Back on an edit not yet saved asks **Discard this edit?**
  first.
- **What Gemini gets** — small pictures from your clips (at most 240, each fitted in 384 pixels and
  drawn again from the video's frames, so no location or other metadata goes with them), each
  clip's sound as mono 16 kHz AAC (at most 30 minutes in all), your description and choices, each
  clip's kind and upright shape (and a video's length, frame rate and whether it has sound), its
  pick order and place in date order (never the date), and a phone song's length and tempo (never
  its name). Never file names, dates, places, whole videos or the project. The pictures and sound are written to the app's cache and deleted
  when the request ends, and the key goes only in the request's header.
- **Consent** — Auto Edit asks its own consent before its first request to Gemini, even when Gemini
  is already allowed for video: Settings › AI providers › Gemini has a switch for each. Each Make or
  Try again counts as one request towards the monthly limit.
- **Gemini Nano** — on phones that have it, Auto Edit runs on the phone: it describes the pictures
  one at a time (up to 40, or one for each item when there are more), then plans the edit from those
  descriptions. It hears no sound, says so on the result, and sends nothing. Settings › AI on this
  phone has a Gemini Nano row with its status and Download.
- **The model** — Settings › AI providers › Gemini › **Model for Auto Edit** lists the models your
  key can use, and starts with the newest Flash model. Reading the list is never counted.
- **Checked, then built on the phone** — the AI's answer is checked rule by rule (clips, times,
  speeds, repeats, length, never silent) and built into an ordinary project, cut to the music's
  beat. An answer with nothing usable left says so and offers Try again. If the app closes after
  the answer arrived, the edit is built again from it without a new request; before, Auto Edit says
  it was interrupted. Nothing is ever sent again on its own.
- **Templates** work without AI, as before. The rule-based planner and its options (Transitions,
  Intensity, Original sound, Order, Title and Shuffle) are gone.
- **Checked on real media** — on the emulator in CI: the pictures and sound written for a request,
  with the request's size and the time to prepare it (as emulator figures); a portrait video stored
  on its side giving upright pictures; an edit built from a fixed answer, exported and played;
  Gemini Nano reported as not on the emulator; and, with no key, Auto Edit asking for AI from Home
  and from AI Studio.

**Two services have closed.** Stability AI closed its image API on 10 December 2026, and the
Gemini API no longer has Veo (Veo 3.1 was shut down there on 22 October 2026). So Erase, Upscale
and Enhance are gone from the photo editor, and AI Studio shows them, image generation, photo to
video and video generation as **In development**, whatever keys are saved, until Phase 8 Part B
builds them again on Google's current models with the same Gemini key. Music generation with
Stability AI still works.

Not yet: choosing in Settings which AI each feature uses (Phase 8 Part B), and choosing a project's
aspect, resolution, frame rate and more before editing (Phase 8 Part C).

## What Phase 7 contains: 1.0.0

The performance, compatibility and release pass. Every number below was measured on an Android 14
emulator in CI, not on a phone.

- **Faster** — the app ships a Baseline Profile and a start-up profile, compiled on its first runs
  (the median cold start to Home over eight starts was 942 ms with them and 1,048 ms without in
  the last measured run, and from 843 to 1,015 ms with them and from 904 to 1,154 ms without in
  the four runs before it: emulator start-up times vary widely from run to run).
  A picture larger than the frame is shrunk to the size it is drawn at before any effect runs: the
  2× Blur measurement went from 115 s to 19 s. The filmstrip keeps one frame reader per clip,
  an export reads its LUTs before it starts, and an export with no sound carries a 32 kbps
  silent track instead of a full one.
- **Tested on three Android versions** — on every push, the app's own device tests (every tab and
  Settings page, a video project from the gallery to export, a photo project, Auto Edit, a
  template, AI Studio, and the editor's memory over five opens) run with the media and AI tests on
  Android 8, Android 14 and Android 16 with 16 KB memory pages. A release check makes the profile,
  measures start-up, plays a project in the minified build and runs a monkey.
- **Fixes** — start-up rebuilds the project list from the project folders, empties the bin of
  expired projects and removes media no project names any more; Cancel after the gallery copy
  keeps the copy as Saved; a sound the phone can't decode is refused by name; removing a title,
  sound or overlay says what was removed; a damaged project says it is damaged; the previews show
  their first frame as soon as it is drawn, and one made while its screen is out of sight waits for
  the person to come back instead of playing behind another screen; Home's AI video and AI photo
  open AI Studio.
- **Settings** — **Hardware encoding** in Settings › Export (on phones with both kinds of H.264
  encoder), and **Notifications** opens Android's notification settings for the app.
- **Report** — an AI result (a picture, music, a video, an erase, upscale or enhance) can be
  reported from the screen that shows it, through this repository's report form.
- **Ready for Google Play** — version 1.0.0, a release App Bundle signed with your own upload key,
  the store listing in English, Bahasa Melayu and Bahasa Indonesia with its graphics and
  screenshots, and a [privacy policy](docs/privacy-policy.md).

Not yet: the app on Google Play, which its owner publishes from their own Play Console
([docs/play-release.md](docs/play-release.md)).

## What Phase 6 (Part B) contains: Cloud AI

Stability AI's image API and the Gemini API's Veo have since closed: Erase, Upscale, Enhance, image
generation, photo to video and video generation below no longer work, and the app no longer offers
them (see Phase 8 Part A).

AI services in the cloud, each used with a key of your own. Nothing is sent until you allow it, and
the app talks only to these three hosts:

| Provider | Host | Powers |
|---|---|---|
| Groq | `api.groq.com` | Auto captions and speech to text (Whisper large v3 turbo, or large v3) |
| Stability AI | `api.stability.ai` | Erase, Upscale and Enhance in the photo editor; image generation; music generation |
| Google Gemini API | `generativelanguage.googleapis.com` | Photo to video and video generation (Veo); Auto Edit (from Phase 8 Part A) |

- **Your keys** — enter each key in **Settings › AI providers**. It is encrypted with a key that
  lives in the Android Keystore and cannot leave it, kept in a file that is never backed up, and
  opened only to sign that provider's requests: it never shows in the app, its logs, its errors or
  your projects. **Test** asks the provider whether it accepts the key (Stability AI also says how
  many credits are left), **Get a key** opens the provider's key page, and **Remove key** forgets
  it. A key that cannot be opened again, as after moving to a new phone, reads "Enter your key
  again".
- **Consent per provider** — before the first request to a provider, the app says what will be sent,
  to which host, that the provider's terms apply and that it uses your credits, and asks you to
  **Allow and continue**. The choice is kept per provider, and **Allowed to send** in AI providers
  takes it back.
- **Monthly limits** — each provider counts the requests it accepted this month; an Auto Edit
  request counts as soon as all of it has gone to Google, which counts it from then even if you
  stop or its answer never arrives. Set a limit (Off, 10, 25, 50, 100 or 250 a month): at the limit
  a request is refused before anything is sent, with a message that says where to change it.
- **Captions and speech to text with Groq** — the editor's **Auto captions** and AI Studio's
  **Speech to text** can **Listen with** Groq instead of the phone, in the same languages or with
  **Detect language**.
- **Erase** — in the photo editor, brush over what to remove (with a size and an eraser) and tap
  **Remove**: Stability AI erases it, and only the brushed part changes; every other pixel stays
  exactly as it was. Undo brings the photo back, and the original file is never changed.
- **Upscale and Enhance** — **Upscale** makes a photo of up to 1 megapixel 2× or 4× larger, and
  **Enhance** restores detail in a small or low-quality photo with as little change as it can, from
  an optional description. A photo outside their limits is refused with the reason.
- **Image generation** — AI Studio turns a description of up to 1,000 characters into a picture, in
  one of six shapes and an optional style, with words to leave out; save it to Pictures/FRAMEFLOW
  or open it as a photo project.
- **Music generation** — AI Studio makes 5 seconds to 3 minutes of music from a description: play
  it, save it to Music/FRAMEFLOW and find it in the music picker under Your music.
- **Photo to video and video generation** — AI Studio makes a 4, 6 or 8 second clip at 16:9 or 9:16
  with Veo, from words or from a photo and words. The newest Veo model your key can use is chosen,
  or pick another. A video can take minutes: leave the screen, or close the app, and the job is
  picked up again when you come back. Save it to Movies/FRAMEFLOW or open it as a project.
- **Jobs and results** — cloud requests run app-wide, so leaving a screen never cancels a paid
  request, and coming back shows its progress. **Cancel** stops waiting and says the provider may
  still count the request. Results wait in the app's `files/ai-results` folder, which is not backed
  up, until they are saved or used; anything left there is removed after 7 days, and Settings ›
  Storage shows the folder's size with **Clear**.
- **AI Studio** — every feature is now built: nine run on the phone (Auto captions and Speech to
  text can also use Groq) and seven in the cloud. A cloud feature reads **Requires API** until its
  provider's key is saved, then **Available**.
- **Checked on real media** — on the emulator in CI, through the real Android Keystore: an erase of
  a 4000 × 3000 photo leaves every pixel outside the brush unchanged, and 2× is the 4× answer read
  at half its size.

Not yet: the performance and compatibility pass and the Play Store release (Phase 7).

## What Phase 6 (Part A) contains

AI that runs on the phone, with Google's ML Kit (its models come through Google Play services) and
the phone's own text-to-speech. Photos, videos and sound stay on the phone; nothing is uploaded.

- **Cut out** — the photo editor's **Cut out** finds the subject of a photo and lifts it off its
  background. Behind it goes nothing (see-through, saved as PNG; a JPEG is white there and says so),
  a colour, a blurred copy of the photo, or another photo from the gallery. **Feather** and **Edge**
  soften or tighten the outline, and **Find again** looks again with a new mask, so undo keeps the
  old one. A photo layer in the photo editor and a photo overlay in a video can be cut out too.
- **Retouch** — finds up to ten faces in a photo and, each with its own slider, smooths skin, evens
  the tone, brightens the eyes and whitens the teeth, only inside each face.
- **Smart crop** — in the video editor's **Ratio** panel, keeps faces in the frame when the aspect
  ratio changes: a clip with a face follows it with keyframes (at most 30 per clip), one without is
  centred, and a summary says which. AI Studio's **Smart crop** opens a video turned the other way
  (a wide or square one upright at 9:16, an upright one wide at 16:9) and reframed around its faces.
- **Auto captions** — in a video project's **Captions**, listens to the speech in the clips, the
  voice recordings and the voiceovers (not music or sounds; up to 60 minutes) in English, Malay,
  Indonesian or the phone's language, and writes captions timed to the words; **Replace** swaps the
  captions already there.
- **Speech to text** — in AI Studio, a sound or video file becomes text, shown in paragraphs, or
  subtitles: copy the text, or save it as TXT or SRT.
- **Voiceover** — type up to 2,000 characters, pick one of the phone's offline voices and set its
  speed and pitch. **Preview** speaks it; in the editor **Add** puts it on a sound lane at the
  playhead, and AI Studio's **Voiceover** saves it to Music/FRAMEFLOW as a WAV.
- **AI Studio** — four statuses: **Available** (works now), **Not on this phone** (built, but this
  phone can't run it), **In development** (with the phase that brings it) and **Requires API**
  (needs an AI service that isn't connected). Each row says where it runs: on this phone, or in the
  cloud with your own key. Nine features run on the phone; the cloud features come in Part B.
- **AI on this phone** — Settings › AI on this phone shows each model as Ready, Downloads when first
  used, Downloading n%, or Not available with the reason (Google Play services missing or out of
  date, Android 12 needed for speech, no offline voice). The models and the speech languages can be
  downloaded ahead of use, and the voices row opens Android's voice settings.
- **Privacy** — Settings › Privacy now says what runs where: AI runs on the phone, Google Play
  services downloads the models when they are first needed, and ML Kit may send Google anonymous
  usage and performance data, never photos, videos or sound.
- **Checked on real media** — on the emulator in CI: cut-outs drawn with each background, through a
  turn and a crop, and saved as PNG and JPEG; retouching that changes only the faces; and, where the
  emulator has the engine, the subject cutter and the face finder run on drawn pictures, a voice
  written to a WAV and that WAV listened to. A test whose engine the emulator lacks says so in the
  log and is skipped, not passed.

Not yet: the cloud AI features with your own key (Phase 6 Part B); the performance and
compatibility pass and the Play Store release (Phase 7).

## What Phase 5 (Part B) contains

- **Templates** — the Templates tab holds thirty templates of our own, three in each of ten
  categories: Trending, Cinematic, Gaming, Travel, Social Media, Business, Photography, Birthday,
  Slideshow, and Intro and Outro. Each poster is drawn in the template's colours with its title in
  its font, its length and the number of clips it takes. Opening one plays it with numbered
  placeholder pictures and its own music, titles, transitions and effects; **Use template** opens
  the gallery for up to as many photos and videos as it has clips.
- **Filling a template** — the picks are looked through as Auto Edit does, their best moments go
  into the slots on the music's beats, and with fewer picks than slots they are used again in order.
  The result screen has a strip of the slots (tap one to put other media in it), **Texts** to change
  each title, **Music** (the template's own, another library track, a song from the phone, or none)
  and **Duration** (×0.5 to ×2, shown in seconds). Nothing is saved until **Edit**, which opens it in
  the editor as an ordinary project, or **Export**.
- **In the editor** — **Replace** puts another photo or video in a main clip and keeps its place,
  length, transition, colour, effects and motion. **Save as template**, in the menu, turns a video
  project into a template: the app's music, sounds and pictures are kept, the person's own media
  and phone music are not, and the dialog says so. Saved templates appear under **My templates**
  (up to 100), where a long press renames or deletes one.
- **Stickers, shapes, frames and backgrounds** — four new editor tools: 30 original stickers;
  8 shapes in 12 colours, filled or outlined; 6 frames over the whole picture; and 20 background
  cards (12 colours and 8 gradients) put on the main track for as long as a photo lasts. Stickers,
  shapes and frames are ordinary overlays: move them, keyframe them, change their opacity or
  effects. The **canvas colour**, black or one of the twelve, shows behind clips that do not fill
  the frame, in the preview and the export. Every picture is drawn on the phone from fixed
  parameters, the same on every phone, and drawn again if its file goes; nothing is downloaded.
- **Fonts** — ten open-licence (SIL Open Font License) display fonts are bundled, listed first in
  the text font picker; their licences are in Settings › Licences.
- **Sounds** — six more synthesized sounds: glitch, heartbeat, typewriter, bass drop, notification
  and applause, eighteen in all.
- **Storage** — Settings › Storage shows the pictures the app has drawn and the saved templates.
- **Checked on real media** — on the emulator in CI: a template filled from generated clips and
  exported with its music, sticker and sounds; a project of a sticker, a shape, a frame and a card
  exported over video, the sticker's see-through corner showing the video beneath; the canvas
  colour around a fitted clip, around layers and through a wipe; all sixty-four pictures drawn one
  after another within ten seconds; and the ten fonts loaded.

Not yet: AI processing (Phase 6); the performance and compatibility pass and the Play Store release
(Phase 7).

## What Phase 5 (Part A) contains

Phase 8 Part A replaced this Auto Edit with one made by AI. Its styles, music, analysis and Scenes
stay; the planner and the options below that only it used are gone.

- **Auto Edit** — Home's Auto Edit tool, or AI Studio's Auto Edit row, opens the gallery for 1 to 50
  videos and photos. **Next** looks through them ("Looking through your media · 4 of 12", with real
  progress and Cancel), then builds an edit of up to 60 s and plays it in place. Nothing is saved
  until **Edit**, which opens it in the editor as an ordinary project where everything stays
  editable, or **Export**.
- **Eleven styles** — Cinematic, Travel, Gaming, Lifestyle, Birthday, Memories, Social Media,
  Professional, Fast Montage, Minimal and Music Sync, each with its own clip lengths, cuts,
  transitions, look, effects, title and music. **Shuffle** (⟳) makes another version; the same
  choices always make the same edit.
- **Options** — Duration (Auto, 15, 30, 45 or 60 s), Music, Aspect, Transitions (Style's own, Cuts
  only, Smooth, Dynamic or Glitch), Intensity, Original sound, Order (As picked or By date) and a
  Title. Each change rebuilds the edit at once and plays it from the start.
- **How it chooses** — it measures each video's brightness, sharpness, colour, motion, shot changes
  and loudness, sampling it at no more than 72 points, and keeps the measurements so a second look
  is quick. It takes the best-scoring moments, avoiding shot changes and shaky footage, and cuts
  them on the music's beats; photos get a slow zoom, and every clip a basic colour correction. It
  measures pixels and sound: it does not recognise people or faces.
- **Built-in music** — twelve original tracks, composed and synthesized on the phone (nothing is
  downloaded), each rendered to a file the first time it is used. The music picker has them too,
  in a new **Library** tab with previews, for any project. **From your phone…** uses a song from
  the phone, and Auto Edit finds its beat; a song with no steady beat is cut to the style instead,
  and says so.
- **Scenes** — a new editor tool, by Split, for main videos of at least a second: it compares the
  clip's frames and splits it at each scene change, to the frame, as one undo step, with progress
  and Cancel. AI Studio's Scene detection opens a new video with Scenes already looking.
- **AI Studio** — Auto Edit and Scene detection are now Available and open from their rows. Both run
  on the phone; nothing is sent anywhere.
- **Storage** — Settings › Storage shows the media analysis, which can be cleared, and the built-in
  music, which projects use.
- **Checked on real media** — on the emulator in CI: the measurements of generated footage
  (brightness, motion, colour changes and loudness), the cache, a library track that renders and
  plays at the tempo it was written at, scene cuts found within one frame, and three clips that
  become a saved, editable edit.

## What Phase 4 (Part B) contains

- **Overlays** — Overlay in the tool row adds a photo or video from the gallery at the playhead,
  centred at half size, on an overlay lane above the main clips (up to 3 lanes): a photo for 3 s,
  a video for its length up to the end of the project. Select one and drag, pinch and twist it on
  the paused preview. Its tools are Split, Speed, Volume, Opacity, Chroma key, Mask, Crop, Adjust,
  Filters, Effects, Reverse, Extract audio, Duplicate and Delete.
- **Keyframes** — the ◆ button by the transport adds a keyframe at the playhead for the selected
  overlay, title or main clip, holding where it is now, or removes the one there; once an item has
  keyframes, moving it at the playhead sets one there. Between keyframes it eases, Smooth or Linear
  (the chip beside ◆ switches it), and it holds before the first and after the last. Up to 50 per
  item; the diamonds on the selected item take the playhead to them.
- **Transform** — a new tool for main clips: pinch, drag and twist the clip within the frame. Two
  keyframes make a slow zoom and pan.
- **Chroma key** — removes a colour from an overlay: green by default, or tap the preview with the
  eyedropper to pick one, with Strength, Softness and Spill.
- **Mask** — Linear, Mirror, Circle or Rectangle on an overlay, its centre dragged on the preview,
  with size, rotation, feather, roundness (Rectangle) and Invert.
- **Effects** — up to 3 on a main clip or an overlay, each with its intensity: Blur, Glow, Glitch,
  VHS, Film, Retro, Light leak, Shake, Wave and Noise reduction, drawn by GPU shaders written for
  FRAMEFLOW. Tapping a tile adds it; the selected one shows its intensity, and tapping it again
  takes it off.
- **Freeze** — on a main video, takes the frame at the playhead at full resolution and puts it in
  as a 3 s still between the two parts of the clip, with the clip's crop, turns, colour, effects and
  transform.
- **Reverse** — on a main or overlay video of up to 60 s, makes a reversed copy, picture and sound,
  with progress and Cancel. The clip keeps its length and speed, and Reverse again puts the original
  back.
- **Photo editor** — **Text** adds text with the fonts and styles of titles, moved, sized and turned
  on the photo and listed above the pictures in Layers (up to 20); **Border** draws a border inside
  the frame, 0–20% of the shorter side, in a colour; **Effects** offers the seven that do not move
  (Blur, Glow, VHS, Film, Retro, Light leak and Noise reduction), up to 3; and Crop gains
  **Perspective**, Vertical and Horizontal, which keeps the crop filled.
- **What plays is what is exported** — overlays, keyframes, effects, keys and masks come from the
  same plan in the preview and the export, and a photo is exported with its texts, border, effects
  and perspective as the editor shows them.
- **Your files stay as they are** — freeze frames and reversed copies are new files in the project's
  own folder, copied with the project and deleted with it; the videos they come from are never
  changed.
- **Checked on real media** — on the emulator in CI: overlays at their place and opacity, keyframed
  moves, a main clip zoomed, every effect (no change at 0, a change at full, the animated ones over
  time), green keyed out and the masks' shapes, freeze stills at full size and upright, reversed
  copies (the first frame is the source's last, the sound reversed, the length kept, Cancel leaving
  no file), and photos exported with a border, text above layers, blur, and perspective without
  empty corners.


## What Phase 4 (Part A) contains

- **Lanes** — the timeline shows lanes, top to bottom: captions, text, the main clips and sound,
  and the picture stacks in the same order. The strip at the start of a lane mutes the main clips
  or a sound lane, or hides a text or captions lane. The lanes scroll when they do not fit, and
  the timeline grows with them up to 40% of the editor. Whatever lies past the end of the main
  clips is dimmed: it is neither played nor exported.
- **Moving and trimming** — long-press an item and drag it in time or to another lane of its kind,
  and drag its edges to trim it. Items never overlap: a drop goes to the first lane with room, else
  to a new one. Moves and trims snap, with a light tick, to the playhead, the start and end, clip
  boundaries and the edges of every item.
- **Audio** — Audio in the tool row offers **Music** (the songs and sounds on the phone, with search
  and a preview, or any sound file through Browse files), **Sounds** (12 sounds made for
  FRAMEFLOW) and **Record**: a voice-over recorded from the playhead while the video plays muted,
  with background noise reduced where the phone can, for up to 30 minutes; Back, leaving the app or
  a microphone taken by another app keeps what was recorded. A sound on a lane shows its waveform
  and has Split, Volume (0–200%), Speed (0.25–4×, pitch kept), Duplicate and Delete. Volume has
  Fade in and Fade out of up to 10 s each, for video clips too, and Extract audio moves a video's
  sound onto a lane of its own.
- **Text** — Text adds a title at the playhead and opens its panel: Edit (up to 500 characters),
  Font (nine of the phone's styles, Bold, Italic, and your own `.ttf` or `.otf` fonts, up to 50 of
  30 MB each), Style (colour, outline, shadow, background, alignment and spacing) and Animation (a
  way in, a way out and a loop). Drag, pinch and twist a title on the paused preview; TalkBack can
  move, size and turn it too. A project opened on a phone without its font shows the text in Sans
  and says so.
- **Captions** — Captions opens the list of cues with their times: Add at the playhead, type the
  words in place, Set start and Set end to the playhead, move every cue by 0.1 s, and give them a
  style (font, size, colours, outline, background, top, middle or bottom). **Import SRT** reads
  UTF-8, UTF-16 and Windows-1252 files, counts the cues it could not read, and asks whether to
  replace or add to the captions already there; **Export SRT** saves them. Captions are burned into
  the exported video.
- **Transitions** — a marker on each boundary between clips where a transition fits opens None and
  21 transitions (dissolve, dip to black or white, slides, pushes, zoom in and out, spin, wipes,
  circle, blur and glitch), each with a drawn picture of what it does. A transition lasts 0.1–2 s
  and at most half of the shorter clip; Apply to all sets every boundary at once. Choosing one
  plays it in the preview.
- **What plays is what is exported** — the preview and the export are made from one plan: the
  clips, the incoming side of each transition on a layer above them, the titles and captions over
  everything, and every sound lane mixed with equal-power fades and crossfades. Missing media keeps
  its place as black and silence, and Export says so.
- **Your files stay as they are** — songs and sounds are used where they are; recordings are kept
  in the project's own folder, copied with the project and deleted with it.
- **Checked on real media** — on the emulator in CI: transitions at their midpoints, the
  equal-power crossfade, music mixed under video and fades at double speed, titles placed and
  timed and captions at the bottom, the layered preview playing to its end, waveforms, the 12
  sounds, and microphone recordings that play back.

## What Phase 3 contains

- **Photo editor** — a photo project opens on the photo, drawn by the GPU at screen resolution:
  pinch or double-tap to zoom up to 5×, and hold **Compare** to see it without colour and layers.
  Crop (free or a shape, rotate, flip), Adjust, Filters, Layers and Info, with undo and redo for
  every edit.
- **Adjust** — exposure, brightness, contrast, highlights, shadows, whites, blacks, saturation,
  temperature, tint, sharpness and vignette, each from −100 to +100 (sharpness 0–100) with a live
  preview; **HSL** for eight colours (hue, saturation, luminance) and **Curves** for RGB, red, green
  and blue.
- **Filters** — twelve looks made for FRAMEFLOW, each shown on your own picture, with an intensity
  slider. Import your own `.cube` LUTs, save the whole colour as a preset, and rename or delete
  them; a project whose LUT is not on this phone opens without it and says so.
- **Layers** — put up to 20 photos over a photo: drag, pinch and twist them, set their opacity, and
  bring them forward or send them back. TalkBack can move, size and turn them too.
- **Colour on clips** — a selected clip in a video project gets the same Adjust and Filters, and
  the preview shows them.
- **Export** — the editor's Export button opens choices that are only what this phone can make.
  Videos: resolution (480p to 2160p), frame rate (never above the footage's), H.264 or H.265,
  quality with each bitrate, and AAC sound when there is some, with the estimated size. Photos:
  JPEG, PNG or WebP, quality, and the original size or smaller ones, never enlarged. Exports show
  their real progress, keep going in the background with a notification and Cancel, are saved in
  Movies/FRAMEFLOW or Pictures/FRAMEFLOW, and can be shared or opened. A failure says why, leaves no
  partial file, and offers Try again.
- **Compress** — Home's Compress picks one video and makes a smaller copy, "<name>
  compressed.mp4": never above the video's own resolution or bitrate, with every frame kept, and
  the video itself left as it was.
- **Settings** — the export defaults: video codec and quality, photo format and quality.
- **Checked on real media** — on the emulator in CI, the GPU's colour is held within 3/255 of the
  reference maths for every step, and photos and videos are exported and read back: size, format,
  codec, frame rate, bitrate and pixels.


## What Phase 2 contains

- **Timeline** — the project's clips as filmstrips under a large preview, with a time ruler. The
  playhead stays in the middle: drag to scrub, fling, and pinch to zoom from the whole project down
  to single frames. Tap a clip to select it, drag its edges to trim (they snap to the playhead), and
  long-press a clip to lift it and drop it somewhere else.
- **Playback** — tap the picture to play or pause, step one frame back or forward, tap the time to
  go to an exact time (`mm:ss:ff`, `m:ss` or seconds such as `12.5`), and watch full screen.
- **Clip tools** — Split at the playhead, Speed (0.25×–4×, pitch kept), Volume (0–200%, mute),
  Crop (free or 9:16, 16:9, 1:1, 4:5, with Rotate 90° and Flip), Duplicate and Delete; Duration for
  photos (0.5–30 s). Ratio sets the project's shape (9:16, 16:9, 1:1, 4:5, 21:9, or the first
  clip's own). A tool is only offered where it applies: no Speed on a photo, no Volume on a clip
  without sound.
- **Undo and redo** — up to 100 steps while the project is open. Every edit is still saved as you
  go, and your original files are never changed.
- **Home quick tools** — Trim and Speed pick one video and open it in the editor, ready for that
  tool.
- **Checked on real media** — every push also runs the editing engine on an Android emulator in
  CI: trimmed, split, sped-up, cropped, flipped, rotated and muted videos are made, exported and
  measured, and the preview player is played.

The editor shows what it will export: preview and export share one composition.

## What Phase 1 contains

- **Home** — new video or photo project, import media, and continue recent projects and drafts.
  Tools that later phases bring (Compress, Auto Edit, AI tools) are shown dimmed and say which
  phase brings them.
- **Gallery** — Video · Photo · Album tabs with thumbnails and durations, ordered multi-select of
  up to 100 items, Android 14 partial photo access, and the system Photo Picker as a fallback.
- **Projects from your media** — each item is probed for duration, resolution, rotation, frame
  rate and audio, and the project gets a thumbnail. Your original files are never changed, moved or
  copied: projects store links and metadata only.
- **Project workspace** — real playback of the project's clips, add media, remove a clip, relink
  media that went missing, rename. Phase 2 turned it into the editor above.
- **Projects** — search, sort, filter (all, video, photo, drafts), rename, duplicate, delete to
  Recently deleted (restorable for 30 days), and export or import a `.ffproj` project file.
- **Autosave and resume** — every change is saved automatically, including where you were in a
  project. After a force-close or crash, the next launch offers to resume.
- **AI Studio and Templates** — every planned feature is listed and marked *Available*, *In
  development* or *Requires API*. Nothing pretends to work.
- **Settings** — theme, app language (English, Bahasa Melayu, Bahasa Indonesia), defaults for new
  projects (only the resolutions and frame rates the device can encode are offered), storage usage
  and cleanup, privacy, help, and about with the open-source licences.

## Build it yourself

You need JDK 21 (what CI uses) and the Android SDK with `platforms;android-37.2` and
`build-tools;37.0.0`. Point `ANDROID_HOME`, or `sdk.dir` in `local.properties`, at the SDK.

```bash
./gradlew :core:model:test :core:common:test :core:autoedit:test testDebugUnitTest   # unit tests, as CI runs them
./gradlew :app:assemblePreview    # optimised preview APK in app/build/outputs/apk/preview/
./gradlew :app:bundleRelease      # release App Bundle; signed when keystore.properties is there
./gradlew :core:media:connectedDebugAndroidTest   # real media tests; needs a device or emulator
./gradlew :core:ai:connectedDebugAndroidTest      # on-phone AI tests; engines the device lacks are skipped
./gradlew :app:connectedDebugAndroidTest          # the app's own device tests; needs a device or emulator
./gradlew :app:generateBaselineProfile            # makes the Baseline Profile on a connected device
./gradlew :app:assembleDebug      # debug APK
./gradlew lintDebug               # Android lint
```

`-Pframeflow.versionCode=<n>` and `-Pframeflow.commit=<sha>` stamp a build; CI passes its run
number and commit, which Settings › About shows.

## Release

FRAMEFLOW Studio 1.1.1 is a video and photo editor with a multitrack timeline, colour, text,
transitions, overlays, keyframes, effects, Auto Edit made by AI, templates, AI on the phone and
cloud AI with your own keys. Everything Google Play needs is in this repository, except the upload
key and its passwords, which only the owner holds.

- **The signed bundle** — in Actions, run the workflow by hand with **Build the signed Play
  bundle** ticked. It needs four repository secrets (the upload keystore in base64, its password,
  the key alias and the key's password; see [docs/play-release.md](docs/play-release.md)) and
  attaches `FRAMEFLOW-Studio-<version>-build<number>.aab`, signed with the upload key, to
  `preview-latest` beside that run's APK. Without them, the bundle still builds, unsigned, on every
  push. To sign on your own computer, put `storeFile`, `storePassword`, `keyAlias` and
  `keyPassword` in a `keystore.properties` at the repository's root (git ignores it) and run
  `./gradlew :app:bundleRelease`.
- **The version** — `versionName` is 1.1.1; `versionCode` is the CI run number, so each upload
  is higher than the last.
- **The store listing** — `fastlane/metadata/android/` holds the title, short and full
  description and the change notes in `en-US`, `ms` and `id`; `en-US/images` holds the icon, the
  feature graphic and the four phone screenshots. `tools/store_graphics.py` draws the icon and the
  feature graphic again; the screenshots come from the store screenshots device test.
- **Privacy** — [docs/privacy-policy.md](docs/privacy-policy.md) is the policy the listing links
  to, and [docs/play-release.md](docs/play-release.md) has the Play Console steps, the Data safety
  answers and the content rating notes.
- **How it is checked** — every push runs the unit tests, the 16 KB page check and the build; the
  device tests on Android 8, 14 and 16 (`.github/scripts/media-tests.sh` and `app-tests.sh`); and
  the release checks on Android 14 (`.github/scripts/release-checks.sh`: the profile, the start-up
  benchmark, the minified journey and the monkey). The run is green only when all of them pass. A
  test whose process Google Play services ended (its own update stops the apps that use it, and its
  module loader can restart them) runs once more, with a warning in the run, and must then pass;
  the release checks turn the emulator's Play Store off so that Play services is not updated
  meanwhile.

## Project layout

| Module | Holds |
| --- | --- |
| `app` | The application: navigation, dependency injection, startup |
| `core:model` | The project document and its rules (pure Kotlin) |
| `core:common` | Shared utilities (pure Kotlin) |
| `core:autoedit` | Auto Edit's maths (pure Kotlin): frame measurements, shot changes and scene cuts, the beat tracker, the music composer and synthesizer, and the styles; AI Auto Edit's choices, picture and sound plans, prompt and schema, the reading and checking of answers and the building of the project; the thirty templates, the template builder and the turning of a project into a template |
| `core:designsystem` | Theme, type, icons and components |
| `core:ui` | Shared media and project thumbnails, the voice controls the editor and AI Studio share, the cloud controls the screens share, and the Report sheet for AI results |
| `core:database` | The Room index of projects |
| `core:datastore` | Saved settings |
| `core:data` | Project storage, autosave, recovery, storage usage, the font library, saved templates and the template catalogue, and AI Studio's catalogue |
| `core:media` | MediaStore, media probing, thumbnails and filmstrip frames, the render plan and the editing composition (layers, transitions, the sound mix, titles and captions), colour (GPU shader, LUTs, looks), the photo renderer, text drawing, waveforms, built-in sounds, voice recording, the media a project owns, overlays with keyframed placement, effect shaders, chroma key and masks, freeze stills and reversed copies, media analysis and its cache, the scene finder, the built-in music library and music beats, the app's own pictures (stickers, shapes, backgrounds, frames and template placeholders) and the canvas colour, the bundled fonts, cut-outs and retouching in the photo renderer, video and photo export, saving to the gallery and to Music, encoder capabilities |
| `core:ai` | The AI that runs on the phone: ML Kit's subject segmentation, face detection and speech recognition (through Google Play services), the phone's text-to-speech, the engines' states, and their pure logic: caption cues and transcripts, 16 kHz sound windows, the smart-crop path, cut-out masks and face shapes; and the cloud AI used with the person's own keys: the Groq, Stability AI and Gemini API clients, the key vault, consent, monthly limits and the app-wide cloud jobs; and AI Auto Edit: Gemini's edit client and model choice, Gemini Nano, the answers' cache and the runner |
| `core:testing` | Fakes and rules for tests |
| `feature:*` | Screens: `home`, `gallery` (with the Music picker), `projects`, `editor` (timeline lanes, photo editor, tools, crop, colour, layers, audio, text, captions, transitions, overlays, keyframes, transform, effects, freeze and reverse, Replace, Save as template, stickers, shapes, frames and backgrounds, Cut out, Retouch, Smart crop, Auto captions and Voiceover), `export` (export choices, progress, Compress, the background export), `autoedit` (the Auto Edit screen and its option sheets; the template and template result screens), `aistudio` (the four statuses, Speech to text, Voiceover, and image, music and video generation), `templates` (the Templates tab: categories, posters and My templates), `settings` (with AI on this phone and AI providers) |
| `baselineprofile` | The Baseline Profile generator, the start-up benchmark and the minified journey, through UI Automator |

Packages added in Phase 8 Part A:

| Package | Holds |
| --- | --- |
| `core.autoedit.ai` | AI Auto Edit without Android: the choices and clips, the picture and sound plans, the prompt, building blocks and answer schema, reading Gemini's JSON and Gemini Nano's lines, checking the answer, and building the project from it |
| `core.ai.autoedit` | Which AIs Auto Edit can use, writing a request's pictures and sound, the cache of answers, and the runner that ties Gemini or Gemini Nano to the screen |
| `core.ai.nano` | Gemini Nano through ML Kit's GenAI Prompt API: its state, download, picture notes, plan and errors |
| `core.media.autoedit` | Small JPEG pictures drawn again from a clip's frames, upright |

Also new: in `core.ai.cloud`, Gemini's Auto Edit client, its streamed request body and its model
list and choice; in `core.media.audio`, AAC in ADTS frames for a clip's sound; in
`feature.autoedit`, the gate before the gallery, the "needs AI" sheet and the Setup, Working and
Result screens.

Packages added in Phase 7:

| Package | Holds |
| --- | --- |
| `core.ui.report` | Reporting an AI result: the Report sheet, what a report holds and the page it opens |

Packages added in Phase 6 Part B:

| Package | Holds |
| --- | --- |
| `core.ai.cloud` | The Groq, Stability AI and Gemini API (Veo) clients, the key vault with the Android Keystore, consent and monthly limits, one HTTP client for the three hosts, and the app-wide cloud jobs and their results |
| `core.ai.cloud.photo` | Erase (brush, tiles and blending), Upscale's rules and the Stability photo service |
| `core.ai.cloud.generate` | Image, music and video generation |
| `core.ui.cloud` | The cloud controls the screens share: adding a key, consent, error messages and where speech is heard |
| `feature.aistudio.generate` | The Image, Music and Video screens, and saving their results |

Packages added in Phase 6 Part A:

| Package | Holds |
| --- | --- |
| `core.ai.engine` | The engines as the features see them (`SubjectCutter`, `FaceFinder`, `SpeechListener`, `VoiceMaker`, `EngineInstaller`, `AiEngines`) and their value types |
| `core.ai.cutout` | The subject cutter, its masks, coverage and grey PNGs |
| `core.ai.framing` | The face finder, the faces to follow and the smart-crop path |
| `core.ai.speech` | The speech listener, the sound it hears in 16 kHz windows, caption cues and transcripts, and the languages offered |
| `core.ai.voice` | The phone's offline voices, voiceover files and the voice chosen first |
| `core.ai.mlkit` | Play services modules and the ML Kit clients behind thin seams |
| `core.ui.voice` | The words field, voice picker and Speed and Pitch sliders |
| `feature.aistudio.speech`, `feature.aistudio.voice` | The Speech to text and Voiceover screens |
| `feature.settings.ai` | The AI on this phone page |

Packages added in Phase 5 Part B:

| Package | Holds |
| --- | --- |
| `core.autoedit.template` | The thirty templates, the beat clock, slot filling and window choice, the template builder, and the maker that turns a project into a template |
| `core.media.art` | Drawing and keeping the app's pictures: stickers, shapes, background cards, frames and placeholders; making a template's pictures and sounds ready |
| `core.data.templates` | The saved templates' store and the catalogue of built-in and saved ones |
| `feature.autoedit.template` | The template screen and the template result screen, with its sheets |
| `feature.editor.art` | The Stickers, Shapes, Frames and Backgrounds panels |

Packages added in Phase 5 Part A:

| Package | Holds |
| --- | --- |
| `core.autoedit.analysis` | Sample times, frame measurements, loudness, shot boundaries and frame-accurate scene cuts |
| `core.autoedit.beat` | The beat tracker: onset strength, tempo, beats, downbeats and confidence |
| `core.autoedit.music` | The twelve tracks, their recipes and the composer that writes their scores |
| `core.autoedit.music.synth` | The streaming synthesizer: oscillators, filters, instruments, reverb, delay and the limiter |
| `core.autoedit.plan` | The styles, options and intensity, and the planner that writes a project |
| `core.media.analysis` | Frame sampling, the analyzer and its cache, and the scene finder |
| `feature.autoedit` | The Auto Edit screen, its preview and its option sheets (replaced in Phase 8 Part A) |

Packages added in Phase 4 Part B:

| Package | Holds |
| --- | --- |
| `core.media.edit` | Freeze stills and the reverse engine: a reversed copy, picture and sound |
| `core.media.effects` | The effect shaders, and the chroma key and mask shader with its reference maths |
| `feature.editor.overlay` | Overlays on the stage, and the Opacity, Chroma key and Mask panels |
| `feature.editor.keyframes` | The keyframe button, the easing chip and the diamonds |
| `feature.editor.transform` | The Transform tool for main clips |
| `feature.editor.effects` | The Effects panel and its tiles |
| `feature.editor.stage` | Stills on the stage, and the drag, pinch and twist gestures |
| `feature.editor.work` | Freeze and Reverse while they run: progress and Cancel |

Each phase has a design, an implementation plan and a record of the decisions taken while building
it, in [`docs/superpowers/specs`](docs/superpowers/specs) and
[`docs/superpowers/plans`](docs/superpowers/plans): Phase 1 in the `2026-12-21-frameflow-phase1*`
files, Phase 2 in the `2026-12-22-frameflow-phase2*` files, Phase 3 in the
`2026-12-22-frameflow-phase3*` files, Phase 4 in the `2026-12-22-frameflow-phase4*` files (Part
A's plan and decisions are the `phase4a` ones, Part B's the `phase4b` ones), Phase 5 in the
`2026-12-24-frameflow-phase5*` files (Part A's plan and decisions are the `phase5a` ones, Part B's the
`phase5b` ones), Phase 6 in the `2026-12-24-frameflow-phase6*` and `2026-12-25-frameflow-phase6b*`
files (one design; Part A's plan and decisions are the `phase6a` ones, Part B's the `phase6b` ones),
Phase 7 in the `2026-12-28-frameflow-phase7*` files, and Phase 8 Part A in the
`2026-12-30-frameflow-phase8a*` files. The owner's product brief is
[`2026-12-21-frameflow-product-brief.md`](docs/superpowers/specs/2026-12-21-frameflow-product-brief.md).
