# FRAMEFLOW Studio — Phase 6 design: real AI

Status: design for Phase 6 of the [product brief](2026-12-21-frameflow-product-brief.md)
("Integrate real AI services and advanced AI editing features"; brief section 6, and the photo
editor's "background removal", "background replacement" and "healing and object removal where AI
support is available" in section 5). The owner asked for every phase to be built without stopping
for review, so the calls below are mine (section 18) and the owner may overturn any of them. It
builds on the Phase 1 to 5 designs and their decision records. Phase 6 is delivered in two parts
(section 17).

## 1. Intent

After Phase 5, AI Studio lists sixteen features and two of them work: Auto Edit and Scene
detection. Phase 6 makes the other fourteen real, each with a real model or a real service behind
it, and each honest about where it runs:
- **On this phone (Part A).** Google's ML Kit models, delivered by Google Play services, cut out
  subjects and find faces; ML Kit's speech recognition listens; Android's own text-to-speech
  speaks. No account and no key are needed, and nothing the person makes leaves the phone.
- **In the cloud, with the person's own key (Part B).** Groq, Stability AI and Google's Gemini API
  do what no phone can: transcription where the phone cannot listen, image generation, object
  removal, upscaling, enhancement, music, and video from a photo or a sentence. FRAMEFLOW has no
  server: the app talks to the provider directly, only after the person has allowed it.

**Success:**
1. A person opens a photo of their cat and taps Cut out. A second later the background is gone.
   They try Blur, then a white background, then save a PNG with a transparent background.
2. They open a portrait and tap Retouch: skin is smoother, eyes a little brighter, and the slider
   at 0 shows the photo exactly as it was.
3. They filmed a talk in 16:9. They set the project to 9:16 and tap Smart crop: the picture now
   pans to keep the speaker in frame.
4. They tap Auto captions. The words they said appear as captions, timed to their speech, ready to
   edit and style.
5. They type a sentence into Voiceover, pick a voice, and it lands on the timeline at the playhead.
6. Later (Part B) they paste a Groq key: captions now work on an older phone that cannot listen.
   With a Stability AI key they brush over a stranger in a photo and the stranger is gone, while
   every pixel they did not brush stays the same. With a Gemini key they turn a photo into an
   eight-second video.

### Goals
- Every AI Studio feature is backed by a real model or service, or says plainly why it cannot run
  here (section 4).
- **Part A, on this phone:** cut-out with background removal and replacement (photos, photo layers
  and photo overlays), retouch, smart crop, captions, speech to text and voiceover.
- **Part B, cloud:** provider keys kept encrypted, consent before anything is sent, usage counted
  against a limit the person sets, and clear errors. Groq adds a cloud engine to captions and
  speech to text. Stability AI powers image generation, object removal, upscaling, enhancement and
  music. The Gemini API powers photo to video and video generation.
- Every AI result is an ordinary, editable part of a project, a photo or a file. The person's
  original files are never changed (the Phase 1 rule).
- Loading states with real progress, cancel everywhere, and the work kept if something fails.

### Non-goals
- Removing the background of moving video (a cut-out of every frame). It needs a matte for every
  frame and a second decoder in the composition. Photos, photo layers and photo overlays get
  cut-outs; video is left for later (section 18).
- Live AI in the preview, such as a live cut-out while playing.
- Generative models on the phone (image, video or music generation). They are gigabytes.
- An account, a FRAMEFLOW server, billing, or a key that FRAMEFLOW supplies.
- Custom provider addresses. Only the three providers' own hosts are ever contacted.
- Reshaping faces or bodies (slimming, enlarging eyes).

### Anti-goals
These would make the phase a failure even if everything technically worked:
- Anything that looks like AI ran when it did not, for example a "cut-out" that is a centred
  ellipse, or a smart crop that only centres the picture without saying so.
- Sending any photo, sound, video or prompt to a provider the person has not allowed, or to any
  host other than that provider's.
- An API key that can be read in plain text: in a file, a log, a backup, a project or a crash
  report.
- Spending the person's credits silently: every cloud request is one they asked for, counted, and
  stopped at their limit.
- Freezing the screen while a model works, or losing an edit because a request failed.

## 2. Approaches considered

| | Approach | Trade-off |
|---|---|---|
| **A** | **ML Kit through Google Play services, Android's text-to-speech, and direct HTTPS to the providers with the person's keys** | Adds about 1 MB to the app; the models come from Play services the first time they are used. Phones without Play services (for example recent Huawei phones) cannot run the on-device features, and the app says so. Chosen. |
| B | Bundle TensorFlow Lite models (LiteRT) in the APK | Works without Play services, but adds 15 to 40 MB, and the app would own the pre- and post-processing of every model. No open model of that size cuts out any subject (not only people) as well as ML Kit's. |
| C | A FRAMEFLOW server that holds provider keys | Needs a server, accounts and money, puts secrets on a server the app must trust, and sends everyone's media through it. Against the brief's privacy and "no secrets" rules. |
| D | MediaPipe Tasks | Its native libraries add about 10 MB for each processor type, and its segmenters cut out people only. |

With A, the on-device features need Google Play services, which almost every Android phone sold
with Google apps has. The cloud features need nothing from Google except, for video, the Gemini
API key.

## 3. What runs where

| Feature | Category | On this phone (Part A) | Cloud, with a key (Part B) |
|---|---|---|---|
| Auto Edit | Video | FRAMEFLOW's own analysis (Phase 5) | — |
| Scene detection | Video | FRAMEFLOW's own analysis (Phase 5) | — |
| Smart crop | Video | ML Kit face detection | — |
| Captions | Video | ML Kit speech recognition | Groq (Whisper) |
| Background remover | Photo | ML Kit subject segmentation | — |
| Background replacement | Photo | ML Kit subject segmentation | — |
| Portrait enhancement | Photo | ML Kit face detection (contours) | — |
| Image enhancement | Photo | — | Stability AI, Conservative Upscaler |
| Upscaling | Photo | — | Stability AI, Fast Upscaler |
| Object removal | Photo | — | Stability AI, Erase |
| Speech to text | Audio | ML Kit speech recognition | Groq (Whisper) |
| Voiceover | Audio | Android text-to-speech | — |
| Music generation | Audio | — | Stability AI, Stable Audio 2.5 |
| Image generation | Generative | — | Stability AI, Stable Image Core |
| Photo to video | Generative | — | Gemini API, Veo |
| Video generation | Generative | — | Gemini API, Veo |

**Engines on this phone:**

| Engine | Library | Needs |
|---|---|---|
| Subjects | `com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1` | Play services; its model is downloaded once, through Play services |
| Faces | `com.google.android.gms:play-services-mlkit-face-detection:17.1.0` | Play services; same download path |
| Speech | `com.google.mlkit:genai-speech-recognition:1.0.0-beta1` | Android 12 (API 31) or later; a language model downloaded once |
| Voices | `android.speech.tts.TextToSpeech` | A text-to-speech engine with at least one voice that works offline |

The two Play services clients are optional modules (`OptionalModuleApi`). The app asks
`ModuleInstallClient` whether a module is on the phone, and installs it with progress when the
person first uses the feature or taps Download in Settings (section 11). Speech recognition has
its own `checkStatus()` and `download()`, per language.

## 4. Statuses in AI Studio

The owner asked for AI Studio to tell apart what is available, what is in development and what
needs an API. Phase 6 adds a fourth status, because an on-device feature can be built and still
not run on a given phone:

| Status | Meaning | Shown as |
|---|---|---|
| Available | It works here now: its on-device engine is ready or can be downloaded, or a provider with a saved key can do it. | "Available" |
| In development | Not built yet. After Part B, no feature has this status. | "In development" |
| Requires API | Only a cloud provider can do it, and no key is saved for one. | "Requires API" |
| Not on this phone | Only an on-device engine can do it, and this phone cannot run it (no Play services, Android older than 12 for speech, or no offline voice). | "Not on this phone" |

Each feature records which on-device engine (if any) and which cloud capability (if any) can do
it. Its status follows this rule, in order:
1. Not built → In development.
2. Its on-device engine is ready, downloadable or downloading → Available.
3. A provider with a saved key has its capability → Available.
4. It has a cloud capability → Requires API.
5. Otherwise → Not on this phone.

Each row also says where the feature runs: "On this phone", "Cloud · your key", or "On this phone
or cloud". The engines are checked when AI Studio opens. Until the check is done (normally well
under a second), the list does not claim anything, as with the Phase 5 catalogue.

**Taps.** Every Available feature opens its tool:

| Feature | Opens |
|---|---|
| Auto Edit, Scene detection | As in Phase 5 |
| Smart crop | Gallery (one video) → new project, opened with Smart crop running (section 8) |
| Captions | Gallery (one video) → new project, opened with Auto captions (section 9) |
| Background remover, Background replacement | Gallery (one photo) → new photo project, opened in Cut out |
| Portrait enhancement | Gallery (one photo) → new photo project, opened in Retouch |
| Speech to text | Android's file picker (an audio or video file) → the transcript screen |
| Voiceover | The voiceover screen |
| Image enhancement, Upscaling, Object removal (Part B) | Gallery (one photo) → new photo project, opened in that tool |
| Image generation, Music generation, Photo to video, Video generation (Part B) | Their screens |

A feature that is not Available cannot be tapped, as today. Requires API rows say which provider
would do it.

## 5. Modules, model and files

**New module `core:ai`** (Android library). It holds the engines and, in Part B, the cloud
providers. Dependencies run core:data → core:ai → core:media → core:autoedit → core:model, so
nothing loops.
- `engine`: the interfaces the rest of the app sees (`SubjectCutter`, `FaceFinder`,
  `SpeechListener`, `VoiceMaker`, `EngineInstaller`) and their value types. Fakes for each live in
  core:testing.
- `mlkit`: the ML Kit implementations, the module installer, and a small adapter that awaits a
  Play services `Task` in a coroutine (no extra library).
- `voice`: the text-to-speech implementation.
- `speech`: turning a clip's sound into a 16 kHz mono WAV (decode, mix to mono, resample).
- `cloud` (Part B): providers, the HTTP client, key vault, consent and usage.

Pure logic that needs no Android (caption grouping, the smart-crop path, the resampler, status
rules) is plain Kotlin with plain JUnit tests.

**Project model (core:model).** Two new optional fields on `PhotoEdit`, so older projects open
unchanged:
```kotlin
val cutout: PhotoCutout? = null
val retouch: PhotoRetouch? = null
```
- `PhotoCutout(maskUri, background, feather, edge)`.
  - `maskUri` is a project-owned PNG (`ff-project:cutout-<id>.png`).
  - `background` is one of: None (transparent), Colour(argb), Blur(amount), or Photo(assetId), where
    the photo is another asset of the project.
  - `feather` runs 0–1 (default 0.3) and `edge` runs −1 to 1 (default 0).
- `PhotoRetouch(faces, smooth, even, eyes, teeth)`.
  - `faces` is up to 10 `FaceShape`s: polygons for the face oval, eyes, brows, outer lips and inner
    mouth. Points are fractions of the upright photo.
  - The four strengths run 0–1, with defaults smooth 0.5, even 0.3, eyes 0.3 and teeth 0.
- `ProjectFileCodec` refuses a project whose mask is not a project-owned PNG URI, whose polygons
  have too few or too many points (3–64 each), or whose values are out of range, like every other
  field since Phase 2.

**Files.**
- Masks, cut-outs and voiceovers are project-owned media in the project's `media` folder, made with
  `MediaLocator.newProjectFile` and backed up with the project.
- Temporary sound for speech recognition goes in the cache and is deleted as soon as it has been
  heard.

## 6. Cut-out: background remover and replacement (Part A)

**Finding the subject.**
1. The upright photo (EXIF applied) is decoded with its long side at most 2048 px.
2. ML Kit subject segmentation runs on it with only the foreground confidence mask turned on.
3. The mask (one confidence per pixel, 0–1) is written as an 8-bit grey PNG of the same size.
4. If fewer than 0.5% of its pixels reach 0.5, the app says "No subject found" and changes nothing.

Finding a subject takes about a second on a mid-range phone. The tool shows "Finding the subject…"
and can be cancelled. If the model is not on the phone yet, the tool shows "Downloading the
cut-out model… n%" first.

**Drawing** (`PhotoRenderer`, preview and file alike):
1. The mask is drawn through the same framing as the photo (crop, turns, flips), so it lines up
   whatever the person did before or does after.
2. The subject's coverage is the confidence passed through a smoothstep:
   - its centre is `0.5 − 0.4 × edge`;
   - its half-width is `0.05 + 0.25 × feather`.
3. The background is drawn first:
   - **None** leaves the pixels transparent.
   - **Colour** fills with one colour; white is the first swatch.
   - **Blur** draws the photo itself, blurred with a radius of `amount × 4%` of the frame's short
     side.
   - **Photo** draws another photo to cover the frame.
4. The subject is drawn over the background.

Perspective, effects, layers, texts and the border then work on the result as on any photo, and
the passes keep transparency.

**Saving.** PNG and WebP keep a transparent background. A JPEG cannot hold transparency, so the
export screen notes "JPEG has no transparency: the background will be white", and the default
format for a cut-out with no background is PNG.

**The tool.** In the photo editor, Cut out:
- runs the finder the first time it is opened;
- then shows the background choices (None, Colour, Blur, Photo), the Feather and Edge sliders,
  "Find again" and "Remove cut-out";
- Photo opens the gallery for one photo, which becomes a project asset;
- undoes and redoes like every other edit.

"Find again" writes a new mask file and never overwrites the old one, so undo always has the mask
it needs.

**Cutting out a layer or an overlay.**
- In the photo editor, a selected photo layer gets "Cut out". In the video editor, a selected photo
  overlay gets the same tool.
- It writes a full-size RGBA PNG: the photo's pixels with the mask as alpha. The PNG is the same
  size as the analysed photo, so the subject stays exactly where it was.
- The layer or overlay is switched to that PNG. Undo switches it back. The existing layer and
  overlay drawing already handles transparency (it draws stickers).

## 7. Retouch: portrait enhancement (Part A)

**Finding faces.** ML Kit draws contours for only the most prominent face, so it runs twice:
1. Accurate mode without contours finds every face. The app keeps up to 10 faces, largest first,
   each at least 5% of the photo's width.
2. Each face is cropped with a 40% margin and searched again with all contours. Its points are
   mapped back to the whole photo.

If no face is found, the tool says "No face found" and changes nothing.

**Drawing.** Retouch is a frame-sized pass after the photo is framed and graded, and before
perspective and effects:
- **Smooth skin:** an edge-preserving blur, blended in by skin mask × strength. The skin mask is
  the face oval minus the eyes, brows and mouth, feathered.
- **Even tone:** pulls the skin's colour towards its blurred average in colour only, not lightness.
  This evens out redness and blotches.
- **Brighten eyes:** more light and local contrast inside the eye shapes.
- **Whiten teeth:** inside the inner-mouth shape, less yellow saturation and a little more light.

At 0, a strength leaves every pixel as it was. The preview and the saved file match.

**The tool.** Retouch in the photo editor has:
- four sliders: Smooth skin, Even tone, Brighten eyes, Whiten teeth;
- the number of faces found;
- "Find faces again" and "Remove retouch".

## 8. Smart crop (Part A)

Smart crop makes each video clip and photo on the main track fill the project's frame, keeping
the faces in it.

**Where it starts.**
- In the Ratio panel, the Smart crop button works with whatever ratio the person chose.
- From AI Studio, a new project from one video gets the opposite orientation: 9:16 for a landscape
  video, 16:9 for a portrait one. Smart crop then runs at once.

**Finding faces in a clip.**
1. Frames are read twice a second across the part of the clip that is used, at most 240 frames
   per clip, spread evenly.
2. Each frame is fitted into 480 px. ML Kit face detection runs in fast mode with a minimum face
   size of 10%.
3. The point to follow in each frame is the centre of the largest face. When there are other faces
   at least 60% of its area, it is the centre of the box around them all.
4. Frames without a face take the point from their neighbours (in between) or hold the nearest one
   (at the ends).

**From points to motion** (pure function, `core:ai`):
1. The scale is the cover scale: the clip fills the frame with nothing left empty.
2. The window's centre follows the point. Vertically, the faces sit 40% of the way down the window.
   The centre is clamped so the window never leaves the picture.
3. The path is smoothed with a Gaussian (σ = 0.4 s) and simplified (Ramer–Douglas–Peucker) to at
   most 30 keyframes. The tolerance starts at 1% of the window and doubles until it fits.
4. The keyframes use LINEAR easing. Their times are content time, as the Phase 4B model requires.

**Edge cases.**
- A photo on the main track gets one still placement on its faces.
- A clip or photo with no faces anywhere gets the cover scale, centred.
- The result replaces the clip's own placement and keyframes, in one undoable edit.
- A clip whose audio is all there is, or which is too short (under 0.5 s), is left alone.

**What the person sees.**
- While it runs: "Following faces… clip 2 of 5", with a bar and Cancel.
- Afterwards, a summary such as "Smart crop followed faces in 4 clips. 1 clip had no faces, so it
  is centred."

## 9. Captions and speech to text (Part A; Groq in Part B)

**What is listened to.** Captions listen to every item whose sound is likely speech:
- video clips' own sound, on the main and overlay tracks, when the asset has sound, its volume is
  above 0 and it is not reversed;
- voice recordings and voiceovers on audio tracks. They are told apart by their project-owned
  file names: `rec-` for recordings (Phase 4A) and `voiceover-` (section 10).

Music, including device music added through the music picker, and sound effects are skipped.

**Preparing the sound.** Each item's used source range is decoded with the existing `PcmDecoder`,
mixed to mono and resampled to 16 kHz (windowed-sinc, so speech does not alias). It is written as
a 16-bit WAV in windows of at most 10 minutes. A run takes at most 60 minutes of sound.

**Listening on the phone.**
1. ML Kit speech recognition runs in basic mode on each WAV, in the chosen language, with word
   timing on.
2. Its final results give words and their start times. A word ends at the next word's start when
   that is within 1 s. Otherwise it lasts `clamp(60 ms × letters, 200 ms, 800 ms)`.
3. A word at time t in an item that starts at `startUs` on the timeline, played at `speed`, lands
   at `startUs + t / speed`.

**Words into cues** (pure function). A new cue starts when:
- the gap to the previous word is at least 600 ms;
- the cue already has 7 words or 42 characters;
- the cue would last more than 3.5 s;
- or the previous word ends a sentence (`.`, `!` or `?`).

A cue lasts at least 0.6 s, stretched into the gap before the next cue where there is one. The
cues go in through the existing `importCaptions`, so the Phase 4A rules (order, no overlaps, at
most `Srt.MAX_CUES`) apply. They are drawn in the track's caption style.

**The Auto captions sheet** (in the Captions panel, and opened directly from AI Studio):
- **Language:** English, Malay, Indonesian, and the phone's language if it is another. Each shows
  its state on this phone: Ready, Download (with progress), or Not on this phone.
- **Engine** (Part B): On this phone, or Groq when its key is saved.
- **Replace the captions already there:** shown only when there are captions; on by default.
- Start, then "Listening… 2 of 4", with a bar and Cancel.
- The result is one undoable edit. If no words were heard: "No speech found", and nothing changes.

**Speech to text** (AI Studio) uses the same listening on one audio or video file of up to 60
minutes, chosen with Android's file picker. The transcript screen shows:
- paragraphs, broken at pauses of 1.5 s or more, each starting with its time;
- Copy, Share, Save as text (.txt) and Save as subtitles (.srt, cues grouped as above), saved where
  the person chooses with the system's Save dialog.

## 10. Voiceover (Part A)

**The engine** is Android's text-to-speech. Only voices that work offline are offered: not
`isNetworkConnectionRequired`, and not marked as not installed. That way the text never leaves the
phone.

**In the editor**, Voiceover is a project tool next to Record. It has:
- text (up to 2000 characters);
- a voice, grouped by language. The default is a voice in the app's language, else the phone's,
  else English;
- speed and pitch, each 0.5–2.0 (default 1.0);
- Preview, which speaks aloud;
- Add, which writes a WAV (`voiceover-<id>.wav`) and adds it at the playhead on an audio lane with
  room, the way voice recordings are added. It is named after the text's first words.

**In AI Studio**, the voiceover screen has the same controls and "Save to Music". This writes the
WAV into `Music/FRAMEFLOW` through MediaStore, so any project can use it from the music picker's
device tab. The Phase 3 `GallerySaver` gains an `AUDIO` kind for the Music folder, and Android 8
and 9 use the storage permission it already declares.

**No voice.** If the phone has no offline voice, the tool says so and offers Android's voice
settings, where voices can be installed.

## 11. AI on this phone: settings, downloads and privacy (Part A)

**Settings → "AI on this phone"** is a new page:
- Rows for **Subject cut-out** and **Face finding**: Ready, Downloads when first used, Downloading
  n%, or Not available with the reason (for example "Google Play services is missing or out of
  date"). Each has a Download now button.
- A row for **Speech recognition**, one line per offered language, with Download.
- A row for **Voices**: the speech engine's name and how many offline voices it has, with "Voice
  settings".
- The note: "These run on your phone. Your photos, videos and sound don't leave it."

**Privacy page.** Its promises change:
- Today's "never connects to the internet" and "Nothing is sent anywhere" become true statements
  about what does connect: Google Play services downloads the on-device models.
- Google's ML Kit may send Google anonymous usage and performance data under its terms, never the
  person's photos, videos or sound.
- From Part B, a cloud feature sends only what the person chose, and only to a provider they
  allowed.

## 12. Cloud providers (Part B)

| Provider | Host | Powers | Check for "Test key" |
|---|---|---|---|
| Groq | `api.groq.com` | Transcription: `whisper-large-v3-turbo` (default) or `whisper-large-v3` | `GET /openai/v1/models` |
| Stability AI | `api.stability.ai` | Image generation, erase, upscaling, enhancement, music | `GET /v1/user/balance` (shows credits) |
| Google Gemini API | `generativelanguage.googleapis.com` | Veo video, from a photo or from words | `GET /v1beta/models?pageSize=1` |

**Keys.**
- A key is entered by pasting it into a hidden field. It must be 8–256 printable characters with no
  spaces.
- It is encrypted with an AES-256-GCM key that lives in the Android Keystore and cannot be
  exported. The ciphertext and its IV are kept in a DataStore file of their own, which is not in
  the app's backup rules.
- The key is decrypted only to build a request's auth header. It never appears in logs, errors,
  projects or the UI.
- If it cannot be decrypted (for example after a restore to a new phone), the provider shows
  "Enter your key again".

**Consent.** Before the first request to a provider, a dialog says what will be sent, to which
host, that the provider's terms and privacy policy apply, and that it uses the person's credits.
It offers "Allow and continue" or Cancel. The choice is remembered per provider and can be taken
back in Settings.

**Usage and limits.**
- Each provider counts the requests it accepted this calendar month.
- The person can set a monthly limit: Off, 10, 25, 50, 100 or 250. At the limit, a request is
  refused before anything is sent, with a message that names the limit and where to change it.
- The provider's own limits are respected. HTTP 429 shows "Too many requests — try again in N s",
  using `Retry-After`.

**Errors.** Every failure maps to one message the person can act on:
- no internet;
- timed out;
- key not accepted (401/403);
- out of credits (402);
- too many requests (429);
- refused by the provider's safety rules (a content filter);
- file too large (413);
- the provider's own message (400/422);
- the provider is having trouble (5xx);
- unexpected answer.

**HTTP.**
- The client is OkHttp 5: connect timeout 15 s, read 120 s, no cache.
- The user agent is `FRAMEFLOW-Studio/<version>`, with nothing personal in it.
- Only the three hosts above are ever called.
- The app gains `INTERNET` and `ACCESS_NETWORK_STATE`. ML Kit's speech library already brings both
  in Part A, but FRAMEFLOW's own code first connects in Part B.

**Settings → "AI providers"** has one row per provider, with:
- what it powers;
- the key state (Not set, Saved, or Enter again);
- requests this month and the limit;
- "Get a key", which opens the provider's key page in the browser;
- Test, and Remove key.

## 13. Cloud features (Part B)

- **Captions and speech to text with Groq.** The same WAVs (at most 10 minutes, under Groq's
  25 MB) go to `POST /openai/v1/audio/transcriptions` with `response_format=verbose_json` and word
  and segment timestamps. The words then follow section 9.
- **Object removal (Stability Erase).**
  1. In the photo editor, the person brushes over what to remove. The brush has a size and an
     eraser.
  2. The upright photo (at most 9.4 MP, aspect between 1:2.5 and 2.5:1) and a white-on-black mask
     go to `POST /v2beta/stable-image/edit/erase`.
  3. The answer is blended into the full-size original only inside the feathered mask. Every pixel
     outside the brush stays exactly as it was.
  4. The result is a new project-owned photo, swapped in as the photo project's base. Undo swaps
     back. The original file is untouched.
- **Upscaling (Fast Upscaler).**
  - For photos up to 1 MP (each side 32–1536 px), `POST /v2beta/stable-image/upscale/fast` returns
    4× the size. 2× is that result scaled down.
  - Larger photos are refused with an explanation, because they are already large.
- **Image enhancement (Conservative Upscaler).**
  - For low-quality or small photos up to 1 MP, `POST /v2beta/stable-image/upscale/conservative`
    restores detail with minimal changes and returns about 4 MP. The person can describe the photo;
    otherwise a neutral description is sent.
  - Larger photos are refused like Upscale.
- **Image generation (Stable Image Core).**
  - The request is `POST /v2beta/stable-image/generate/core` with a prompt, aspect ratio, optional
    negative prompt and style.
  - The result can be saved to `Pictures/FRAMEFLOW` or opened as a new photo project.
- **Music generation (Stable Audio 2.5).**
  - The request is `POST /v2beta/audio/stable-audio-2/text-to-audio` with a prompt and a duration of
    5–180 s.
  - The result can be previewed, saved to `Music/FRAMEFLOW` and used from the music picker. When
    the service answers with a job id instead of audio, the app asks
    `GET /v2beta/audio/results/{id}` every 5 s.
- **Photo to video and video generation (Veo).**
  1. The models list is read once a day, and the newest Veo model that offers
     `predictLongRunning` is chosen. The person can pick another one from the list.
  2. `POST /v1beta/{model}:predictLongRunning` sends the prompt and, for photo to video, the photo
     (long side at most 2048 px, JPEG). The person chooses 16:9 or 9:16 and 4, 6 or 8 s.
  3. The operation is checked every 10 s for up to 15 minutes. The video is downloaded from
     `response.generateVideoResponse.generatedSamples[0].video.uri`, following redirects.
  4. The operation's name is saved, so a job survives leaving the screen and the app being closed.
  5. The person can save the result to `Movies/FRAMEFLOW` or open it as a new project.

**Jobs.**
- Cloud requests run in an app-wide job runner, not in the screen. Leaving a screen does not
  cancel a paid request, and returning shows its progress.
- Cancel stops waiting, and says the provider may still count it.
- Finished results wait in `files/ai-results/`, which is not backed up, until they are saved or
  used. Anything left there after 7 days is removed. Storage shows the folder's size with a Clear
  button.

## 14. Permissions, storage, limits and performance

- **Permissions:** Part B adds `INTERNET` and `ACCESS_NETWORK_STATE` (section 12). No new runtime
  permission.
- **Memory:**
  - The models see at most 2048 px photos and 480 px video frames.
  - Bitmaps are recycled as soon as they have been used.
  - Masks are 8-bit.
  - ML Kit clients are closed when their tool closes.
- **Threads:** all model work runs off the main thread, with progress and Cancel. A model that
  fails leaves the project as it was.
- **Size:** the APK may grow by at most 2 MB in Part A and 1.5 MB in Part B. It was 5.66 MB at
  0.5.1.
- **Limits:**

  | Limit | Value |
  |---|---|
  | Faces per photo | 10 |
  | Smart-crop frames per clip | 240 |
  | Keyframes per clip | 30 |
  | Sound per caption run or transcript | 60 minutes |
  | Voiceover text | 2000 characters |
  | Prompt | 1000 characters |

## 15. Testing

- **Pure logic (JUnit):**
  - statuses;
  - grouping words into cues;
  - the smart-crop path (follow, clamp, smooth, simplify, no faces);
  - the resampler (a 1 kHz tone keeps its frequency and level; content above 8 kHz is removed);
  - mask statistics;
  - mapping face shapes through crops;
  - the erase blend, tile and size rules;
  - usage months;
  - error mapping.
- **Model and file rules (JUnit):** the new `PhotoEdit` fields round-trip, older projects open, and
  bad masks or polygons are refused.
- **Robolectric:** view models and screens with the fake engines (ready, downloading, unavailable,
  failing, cancelled), and AI Studio's four statuses.
- **Cloud (Part B):**
  - The Keystore cipher sits behind an interface, faked under Robolectric and tested for real on
    the emulator.
  - Each provider is tested against OkHttp's MockWebServer: the exact request (path, headers,
    multipart fields, JSON), success parsing, and every error class. Veo and Stable Audio polling
    are tested too.
- **On the CI emulator (`media-tests`):**
  - The photo renderer with a made-up mask and made-up face shapes, so no model is needed:
    - a transparent PNG keeps its alpha;
    - a colour background fills only outside the subject;
    - Blur changes only the background;
    - a strength of 0 changes nothing;
    - retouch changes only inside the faces.
  - Real ML Kit cut-out and face finding on generated pictures, after asking Play services for the
    modules.
  - Text-to-speech written to a file and, where the emulator can listen, heard back by speech
    recognition.
  - Keystore encryption round trip.

  Where the emulator cannot provide an engine, its test says so in the log (`FfDiag`) and is
  skipped, not passed. The engines are then left to the person's phone, and the decisions record
  says so.

## 16. Builder notes (settled before planning)

- **Awaiting Play services tasks.** A ten-line `suspendCancellableCoroutine` adapter is used rather
  than `kotlinx-coroutines-play-services`.
- **Speech audio.** ML Kit's `AudioSource.fromFile(File)` is given a 16 kHz mono 16-bit WAV. If the
  device test shows it wants raw PCM, `fromPfd(pfd, mode, AudioFormat)` is used instead. That would
  be a ruling, not a stop.
- **The CI emulator.** If its Google APIs image cannot download the ML Kit modules, the media-tests
  job may move to the `google_apis_playstore` image, whose Play services can update. That would
  also be a ruling.
- **Face contours.** ML Kit gives contours for one face per search, so faces are cropped and
  searched one at a time (section 7). Landmarks alone are not enough for the shapes.
- **The photo renderer.**
  - Cut-out and retouch join the existing frame-sized passes, so they work in the preview, in
    tiles for files, and under perspective and effects.
  - `PhotoSpec.needsPasses` becomes true when either is present.
- **Veo request fields.** These are not typed in the Gemini API's discovery document: `instances` is
  `any`. They are therefore taken from Google's REST guide:
  - `instances[0].prompt`;
  - `instances[0].image.bytesBase64Encoded` and `.mimeType`;
  - `parameters.aspectRatio` and `.durationSeconds`.

  A wrong field shows as the provider's error message, never as a fake success.
- **Translations.** Every new string has English, Malay and Indonesian, as in every phase.

## 17. Delivery

**Part A, 0.6.0 (on this phone):**
- `core:ai`, the engines and their fakes, and the status model with "Not on this phone";
- cut-out (photos, photo layers and photo overlays), retouch, smart crop, captions, speech to text
  and voiceover;
- "AI on this phone" in Settings, and the new privacy text;
- device tests, translations, docs and the release.

**Part B, 0.6.1 (cloud):**
- the key vault, consent, usage and limits, the HTTP client and "AI providers" in Settings;
- Groq transcription in captions and speech to text;
- Stability AI erase (with the brush), upscale, enhance, image generation and music;
- Gemini API Veo photo to video and video generation;
- the jobs runner, the AI results storage row, translations, docs and the release.

Each part follows the usual close-out before release:
- compile;
- the full unit suite;
- lint at baseline;
- module parity;
- the APK checked with `aapt2`;
- CI build and device tests green;
- one `preview-latest` release with the APK only.

## 18. Calls (my decisions; the owner may overturn any)

1. **ML Kit through Play services**, not bundled models (section 2). It costs the features on
   phones without Play services, and the app says so.
2. **A fourth status, "Not on this phone"**, next to the owner's three. Without it, a built
   feature that cannot run on a given phone would have to wear a label that is not true.
3. **No video background removal in Phase 6.** It needs a matte for every frame and a second
   decoder in the composition. Photos, layers and overlays get cut-outs now.
4. **Smart crop follows faces only.** A clip with no face is centred, and the app says so; there is
   no hidden guess. Following pets or objects can come later with the subject model.
5. **Captions skip music**, including device music added through the music picker, because it
   cannot be told apart from songs.
6. **Voiceover uses only offline voices**, so the text never leaves the phone.
7. **Three providers with fixed hosts: Groq, Stability AI and the Gemini API.** OpenAI's
   word-timestamp transcription (`whisper-1`) is being shut down on 26 February 2027 and its Sora
   video API has already closed, so it is left out. There are no custom addresses.
8. **Upscale and Enhance refuse photos over 1 MP**, because that is the providers' input limit.
   Shrinking a large photo first would make it worse.
9. **Object removal keeps every unbrushed pixel identical** by blending the provider's answer back
   only inside the mask.
10. **Requests are counted when the provider accepts them.** The monthly limit is checked before
    sending.
11. **Cloud results expire after 7 days unless saved or used.** They are not backed up.
12. **Retouch has no reshaping** (non-goal): only smoothing, tone, eyes and teeth.

## 19. As built (Part A, 0.6.0)

Where Part A as built differs from or settles what the sections above leave open. Each line was a
decision taken while building; the plan's record of decisions
(`docs/superpowers/plans/2026-12-24-frameflow-phase6a-decisions.md`) has the reasons and what each
costs if wrong.

**AI Studio (section 3).**
- The legend's fourth line reads "Built, but this phone can't run it." Each row has a place line:
  "On this phone", "Cloud · your key" or "On this phone or cloud", with the provider's name, which
  is never translated.
- Rows open what they are built for. Speech to text and Voiceover have their own screens. The
  others open the gallery and start their tool in the new project: Background remover and
  Background replacement start Cut out on a photo, Portrait retouch starts Retouch, and Smart crop
  and Auto captions start on a video.

**Cut-out (section 6).**
- Opening Cut out looks for the subject first; the panel opens on what was found. No subject, a
  failure or Cancel open no panel, and Remove, or an undo back to no cut-out, closes it.
- Find again keeps the background, feather and edge and changes only the mask, written to a new
  file so undo keeps the old one.
- Colour starts at white and Blur at half. The Photo chip always opens the gallery for one photo;
  with a photo behind, its name shows with Change.
- A see-through cut-out always starts its export as PNG, whatever the saved default; the JPEG note
  shows only for such a photo. A cut-out photo is saved at most 4096 px a side.
- The before view (compare) shows the photo as taken, without the cut-out or the retouch.
- A background photo that cannot be read is drawn black, and a mask that cannot be read draws the
  photo whole: a missing file never stops a draw or an export.
- A layer's Cut out is offered only for a photo of the person's (not the app's own pictures) and not
  again for a picture already cut. An overlay's Cut out starts at once, with no panel, as Extract
  audio does.

**Retouch (section 7).**
- Retouch works as Cut out does: it looks for faces first, and the panel opens on what was found.
- The faces kept are the first ten, largest first. Find faces again that finds no face, or fails,
  says so and keeps the retouch as it was.

**Smart crop (section 8).**
- A face that stays still gives one placement and no keyframes. The window never leaves the
  picture, within the limits a placement allows.
- While the face model downloads, the dialog shows "Downloading the face model… N%". With no face
  in any clip, the summary says the clips are centred.
- Smart crop says there is nothing to frame, without starting, when no picture of at least 0.5 s on
  the main track can be read. A framing the clips already have adds no undo step, but still shows
  its summary.
- AI Studio's Smart crop turns the frame (a wide or square first clip upright at 9:16, an upright
  one wide at 16:9), opens the Ratio panel and then runs Smart crop: two undo steps.

**Captions and Speech to text (section 9).**
- Captions also listen to a video's sound on a sound lane, which is what Extract audio leaves. They
  skip muted tracks, hidden lanes and anything after the project's end, as playback does.
- The language first offered is the app's, then the phone's, then the first that can run; a
  language whose model can be downloaded counts as usable, and listening downloads it first with
  its percent. Downloads go on with the sheet closed, and the language chosen last is offered again
  while the editor is open.
- Replace has an effect only when captions are there. Words heard that are only blanks say "No
  speech found" and change nothing. The Auto captions button leads the caption buttons.
- Speech to text offers only the languages this phone can run. Choosing another language after a
  result listens to the same file again. A failure offers Try again, except a file that cannot be
  read, which offers Choose another file.
- Saves finish even if the screen closes. Their suggested names are "Transcript.txt" and
  "Transcript.srt" in the app's language. Copy says "Copied" only below Android 13, where Android
  shows no confirmation of its own.
- Sound is heard in windows of up to ten minutes, one on disk at a time. A last window under 0.1 s
  joins the one before it.

**Voiceover (section 10).**
- The editor panel and the AI Studio screen share one set of controls: the words with a counter, a
  voice picker and Speed and Pitch. Speed and Pitch move in tenths from 0.5× to 2.0×.
- The picker is one scrolling row: each language's name, then its "Voice n" chips, each read out by
  the voice's full name. It starts at the chosen voice's language.
- After Add, the panel closes on the new clip, selected as a recording is. The voice last heard or
  added is offered first next time.
- A voiceover longer than the room on the sound lanes is shortened, with its own message; with no
  room at all, its file is deleted and No room shows.
- With no offline voice, the editor closes the panel and shows a message with "Voice settings".
  AI Studio shows an empty state with the same button, and looks for voices again on return.
  "Voice settings" opens Android's text-to-speech page, or Android's Settings where there is none.
- Save to Music names the file from the first words, "Voiceover.wav" when none are left. The save
  finishes if the screen closes. Android 8 and 9 ask for storage permission first.
- Preview is refused while a voiceover is being made or saved, and leaving the app stops it. Making
  a voiceover is an unmeasured wait, as Android reports no progress for it.

**AI on this phone (section 11).**
- The Settings row is the first of "Storage & privacy". The page has three sections: "Photos and
  video" (Subject cut-out, Face finding), "Speech recognition" (one row per language) and
  "Voices".
- "Download now" and "Download" appear only on a row still to download. A model already downloading
  from another tool reads "Downloading…" without a percent. Languages download one at a time, and
  a queued one reads "Waiting to download".
- A download that ends still to download says "The download didn't finish. Check the connection and
  try again." Leaving the page stops following it; Play services carries on with a module it was
  asked for. The page asks every engine again whenever the person comes back to it.
- When speech recognition cannot run at all, one row, "Auto captions and speech to text", says why.
  The voices row shows the engine's own name and always offers "Voice settings".

**Engines, limits and size (sections 14 and 16).**
- Speech recognition below Android 12 is "Not on this phone", and the reason reads "Needs Android 12
  or later".
- Any write error while saving a mask, a cut-out or sound windows is reported as not enough space.
- ML Kit added 299,969 bytes to the APK, and its speech library brings INTERNET and
  ACCESS_NETWORK_STATE through the manifest merge. FRAMEFLOW's own code makes no network call.

## 20. As built, Part B (0.6.1)

Where Part B as built differs from or settles what sections 12 to 14 leave open, as the person
sees it. The plan's record of decisions
(`docs/superpowers/plans/2026-12-25-frameflow-phase6b-decisions.md`) has every ruling, its reason
and what each costs if wrong.

**AI providers (section 12).**
- The page opens with "Cloud features use your own key with each provider. Nothing is sent until
  you allow it." Each row shows what it powers, the key state, the month's requests with the limit,
  "Allowed to send" (consent, which can be taken back), and for Groq the Whisper model.
- The key field is hidden, refuses copy and cut, and is never kept in saved screen state. Remove key
  shows for a saved key and for one to enter again, and asks first; Test shows only for a saved key.
- A key the phone cannot seal says "Couldn't save that change. Try again." rather than calling the
  key malformed.
- The month's usage and the limit-reached message are written as plurals of the limit. Two jobs for
  the same provider started at the same moment just under the limit can both be sent: at most one
  request over the limit for each job running at once.
- Settings › Privacy now says what cloud AI sends and where; the lines that said nothing is ever
  uploaded were reworded.
- A result streamed to a file is capped at 512 MiB, past which it counts as an unexpected answer.

**Captions and speech to text with Groq (section 13).**
- Both screens show "Listen with": On this phone or Groq. Groq offers the same languages as the
  phone and "Detect language", which it starts on until a language is chosen; the language sent is
  the tag's own (Indonesian goes as "id").
- Back while the editor waits for Groq leaves the editor and the job goes on; Cancel alone stops
  waiting. A transcript shown on return keeps the default language chip.
- Changing the language or the service hears the file again only once there is a result, and only
  when the choice can run: switching to Groq without a key keeps the transcript and shows Add key.

**Erase (section 13).**
- While Erase is open, the stage shows the whole upright photo, without the person's crop or turn,
  and Compare is hidden: what is brushed is exactly what is sent.
- Remove shows only once something is brushed and a key is saved. Strokes are not part of the
  project (no undo step for each), and opening Erase again clears them but keeps the size.
- A brush whose area is too wide for one piece says "That's too wide to erase in one go. Brush a
  smaller area." The piece is sent as a JPEG at quality 90, lower in steps down to 20 while it is
  over 9 MiB; past that nothing is sent.
- A brush that reaches the photo's edge is not faded there. If the photo changes while Stability
  works, the result is not used and the editor says so. A result that cannot be written says
  "There isn't enough free space on this phone to keep the result."

**Upscale and Enhance (section 13).**
- 2× is the 4× answer read at half its size. A photo with a side under 32 px is "too small to
  upscale"; one over 1 MP or 1536 px a side is "already large".
- Enhance has the line "Restores detail with as little change as it can." Its limits are 1 MP, at
  least 64 px a side and at most 2.5 to 1. A blank description sends "A high-quality photo".
- A result closes only the tool that started it and says "Erased. Undo brings it back.",
  "Upscaled to W × H." or "Enhanced. Undo brings the original back."
- AI Studio's Photo enhance now reads "Restores detail in a small or low-quality photo."

**Image, music and video generation (section 13).**
- Each screen says where its result goes and that one not saved is removed after 7 days. Make is
  refused while a result waits to be saved or discarded, so a second tap never throws one away. A
  failure or a stop is told once, even when the screen is opened again.
- A job's title is the first 40 characters of its words.
- Image: six shapes, shown as ratios, a style list and "Leave out (optional)". Open as project that
  saves the picture but cannot make a project of it says Saved.
- Music: the length slider moves in whole seconds from 5 to 180 and reads as minutes and seconds to
  TalkBack. After saving, the screen says "Saved to Music/FRAMEFLOW. It's in the music picker under
  Your music." Play is off while saving, and Save and Discard stop the preview. There is no Open as
  project.
- Video: the Model row reads "Newest (name)", or the model picked, and opens the list, which is read
  when it is first needed. It is off without a key and while the list is read. A pick that a newer
  list no longer has goes back to Newest. A key with no Veo model says "This Gemini API key can't
  use a Veo model". Make video shows "Starting…" while the list is read, and a note says "A video
  can take up to 6 minutes. You can leave this screen while it's made."
- Video: the result shows its first frame, with Save to Movies, Open as project and Discard; it
  plays in the editor once opened. A photo's turn is read from its own tags.
- Video: a moment without internet, a time-out, trouble at Google or too many requests, while
  checking or downloading, keeps the job waiting until 15 minutes from its start. A job picked up
  again after that is checked once, so a video finished while the app was closed is still fetched.
