# FRAMEFLOW Studio — Phase 8 Part B design: the AI each feature uses (1.2.0)

**Status:** for the owner's approval · 31 December 2026
**Builds on:** 1.1.1 on main (`ed31335`): Phases 1–7 and Phase 8 Part A (AI Auto Edit).
**Brief:** `docs/superpowers/specs/2026-12-21-frameflow-product-brief.md`
**Part A:** `docs/superpowers/specs/2026-12-30-frameflow-phase8a-ai-auto-edit-design.md`

## 1. Intent

The owner's Phase 8 request has three parts. This is the second:

> "…juga tambahkan pilihan setiap fitur menggunakan ai apa, dalam settings…"
> (…also add, in Settings, a choice of which AI each feature uses…)

Since Phase 6, two services the app relied on have closed:

- **Stability AI's image API** closed on 10 December 2026. Erase, Upscale, Enhance and Image
  generation called it. Its music API (Stable Audio 2.5) still works.
- **Veo is gone from the Gemini API.** Its 3.1 previews closed on 22 October 2026. The remaining
  Veo 3.1 model is offered only on Google Cloud's enterprise platform, which a Gemini API key does
  not reach. Photo to video and Video generation called Veo. Google's replacement in the Gemini API
  is Gemini Omni Flash.

1.1.1 marks those six features *In development* and has taken Erase, Upscale and Enhance out of the
photo editor. Part B brings them back on models that the Gemini key a person already uses for Auto
Edit can reach. It also adds the choice of AI for each feature.

Asked which services to build on, the owner answered "Gunakan apa saja" ("use whatever"). The
services are therefore the builder's call; §3 makes it.

**For the person:** a Gemini key brings back all six features. Settings shows, for each of the 16 AI
features, what runs it, and lets the person change it where there is a real choice.

### Goals

1. **A choice for each feature.** Settings › *AI for each feature* lists the 16 features. Each row
   says what runs that feature now. Where there is more than one engine or model, tapping the row
   offers *Automatic*, *On this phone* and the cloud models the person's keys can use. The app
   stores one choice per feature and uses it everywhere the feature runs.
2. **Pictures back.** Erase, Upscale, Enhance and Image generation run on Google's Gemini image
   models (the Nano Banana family).
3. **Video back.** Photo to video and Video generation run on Gemini Omni Flash.
4. **More real choice.** Gemini voices join the phone's voices for Voiceover. Gemini transcription
   joins the phone and Groq for Auto captions and Speech to text.
5. **Honest model lists.** Cloud models come from the person's own key, filtered for each feature.
   This also fixes a fault in Auto Edit's list: it filters by words such as "image" and "tts", so it
   lets through Google's newer image, video and transcription models (`nano-banana`, `omni`,
   `transcribe`), whose names don't contain those words.
6. **Consent for each kind of data.** Gemini asks separately before it is first sent words, photos
   or sound. The person can take back each one in AI providers.

### Non-goals

- **Google's Lyria music models.** Stable Audio still works. Lyria's request is not described
  anywhere the app can check it: Google ended Lyria RealTime, and the first Lyria 3 previews still
  answer in an older shape. Lyria can come later.
- **Other companies** (OpenAI, Runway, ElevenLabs, or multi-model services such as fal.ai). Each
  would add a key, terms and prices for the person to manage.
- **Cloud copies of what the phone already does well.** Cut-out, retouch, smart crop and scene
  detection keep their one engine, on the phone.
- **Stored or copied voices.** Gemini can keep custom voices and copy a voice from a recording. The
  app offers only Google's prebuilt voices.
- **Project settings at import** (resolution, frame rate and so on). That is Part C.

### Anti-goals

- A feature that looks ready but fails on first use because its model is gone or the key can't
  reach it.
- Sending any kind of data to a service before the person has allowed that kind.
- The app moving a feature to a different service on its own. Automatic keeps 1.1's behaviour
  (§6). Only the person changes a choice.
- A row or button that does nothing. A feature with only one engine shows what runs it and is not
  tappable.

## 2. Constraints

These come from the brief and earlier phases, and all still apply.

- **Honesty:** no fake AI, progress or results. When a service, model or plan is unavailable, the
  app says which one and why.
- **Keys:** the person's own. They are sealed with the Android Keystore and left out of backups.
  They never appear in logs, errors, projects or the UI.
- **Logs** hold only counts, sizes and timings: never pictures, prompts, answers or texts.
- **Never sent:** file names, dates, places, whole videos or the project. Prompts are built with
  `Locale.ROOT`.
- **Originals stay unchanged.** Picture tools add a new version of the photo, with Undo. Made media
  go to the AI results folder (kept 7 days unless used), as in Phase 6.
- **One monthly request limit per provider** (Phase 6). Every request to Google counts, whichever
  feature sent it.
- **Gemini API version stays `v1beta`.** The `-latest` model aliases that Auto Edit uses exist only
  there. Google's SDK moved its default to `v1` on 6 November 2026 and lists those aliases as
  `v1beta`-only.
- **Minimal, premium UI:** one new Settings screen and one sheet, in the row and sheet styles that
  Settings already uses.
- **minSdk 26.** Pictures are decoded with the existing pre-fit rules. Nothing larger than the
  request limits in §7 is built in memory.

## 3. Approaches considered

### 3.1 Which services replace the closed ones

- **(a) Google only, with the same Gemini key.** Gemini image models for pictures, Omni Flash for
  video, and Gemini voices and transcription as extra choices. One key, one bill and one privacy
  section, and the key is already in the app for Auto Edit. The catch: Google may keep some of
  these models, such as the larger image models and video, for paid plans, and the free tier may
  refuse them.
- **(b) A multi-model service** (fal.ai, Replicate). Many models behind one key, but it brings a
  new company, a new host and new terms. Prices change per model, and the person must trust a
  middleman with their photos.
- **(c) Specialist companies** (OpenAI for pictures, Runway for video, ElevenLabs for voices).
  Strong models, but three more keys, consents and bills.

**Chosen: (a)**, the builder's recommendation, under the owner's "Gunakan apa saja". Groq (captions
and speech to text) and Stability AI (music) stay as they are.

### 3.2 Where the choice lives

- **(i) In Settings for each feature, with the same choice at the point of use. Chosen.** The person
  sees everything in one place. Each AI screen shows "Using … · Change", which opens the same sheet
  and writes the same setting.
- **(ii) One model per provider.** Too coarse: Upscale needs an image model that makes 4K pictures,
  while Erase wants a fast one.
- **(iii) Only at the point of use.** Nothing would appear in Settings, where the owner asked for
  the choice.

### 3.3 Which Google API

- **(i) generateContent for pictures, voices and transcription; the Interactions API for video.
  Chosen.**
  - generateContent is the call Auto Edit already makes.
  - Every field the new requests use is described in Google's live API description, its discovery
    document (revision 2026-12-29). That covers `imageConfig` (`imageSize` 512, 1K, 2K or 4K;
    `aspectRatio`; `task: UPSCALE`; `background`), `speechConfig` with prebuilt voices, and
    `audioTranscriptionConfig` with `wordTimestamp`. It also describes the answer's
    `audioTranscription.words`, with start and end offsets.
  - generateContent can't return video. Video output exists only in the Interactions API
    (`response_format` of type `video`), checked against the types in Google's official SDK
    (`@google/genai` 3.12.0, 18 December 2026).
- **(ii) Interactions for everything.** Google's SDK recommends it for new code. But its request
  shapes are not in the discovery document, so less of it can be checked here, and Auto Edit would
  then use two styles of request.

## 4. What the person sees

### 4.1 Settings

The two AI rows now under Storage & privacy move into a new **AI** section, which gains a third row:

```
AI
  AI for each feature        Which AI runs each tool
  AI on this phone           Models, speech languages and voices
  AI providers               Keys, consent and monthly limits
```

### 4.2 AI for each feature

```
←  AI for each feature

VIDEO
  Auto Edit               Automatic · Gemini Flash Latest          ›
  Scene detection         On this phone
  Smart crop              On this phone
  Auto captions           Automatic · Groq · Whisper large v3 turbo ›
PHOTO
  Background remover      On this phone
  Background replacement  On this phone
  Photo enhance           Automatic · Nano Banana 2                ›
  Upscale                 Gemini · Nano Banana Pro                 ›
  Object removal          Automatic · Nano Banana 2                ›
  Portrait retouch        On this phone
AUDIO & SPEECH
  Speech to text          Automatic · Groq · Whisper large v3 turbo ›
  Voiceover               Automatic · On this phone                ›
  Music generation        Stability AI · Stable Audio 2.5
GENERATIVE
  Image generation        Gemini · Nano Banana 3                   ›
  Photo to video          Automatic · Omni 1.2 Flash               ›
  Video generation        Automatic · Omni 1.2 Flash               ›
```

- The groups, names and order are AI Studio's. In this example a Groq key and a Gemini key are
  saved, and the person chose models for Upscale and Image generation.
- The second line says what runs the feature now. Under Automatic it starts "Automatic ·".
- A feature with one engine and nothing to choose shows that engine, with no chevron and no tap:
  Scene detection, Smart crop, Background remover, Background replacement, Portrait retouch and
  Music generation.
- If the stored choice can't run now, the line says why: "Needs a Gemini key" or "Not on this
  phone". The choice is kept, so it works again once the key is back. A model that is no longer
  offered reads "Model no longer offered · using Automatic" (§6).

### 4.3 The choice sheet

```
Object removal
(•) Automatic                    Nano Banana 2
( ) Nano Banana 2                gemini-3.1-flash-image
( ) Nano Banana Pro              gemini-3-pro-image
( ) Nano Banana 3                gemini-nano-banana-3
      Google said this model needs a paid plan
Models from your Gemini key · Refresh
```

- **The options, in order:**
  - *Automatic*, showing what it picks now.
  - *On this phone*, when the feature has a phone engine, with that engine's state: ready, needs a
    download, or not on this phone.
  - The cloud models, grouped by provider.
- **Names:** Google's display names from the model list. The model id is shown small beside each
  one.
- **Options that can't be chosen** are dimmed, with the reason ("Add a Groq key", "Not on this
  phone"). A dimmed option that needs a key leads to AI providers.
- **Paid-plan refusals:** once Google has refused a model with a plan message, the sheet marks it
  "Google said this model needs a paid plan" until the key changes. It can still be chosen.
- **Refresh** reads the model list again. As in Part A, reading the list needs only the key.
- **Choosing** an option saves it at once and closes the sheet. Nothing is sent.

### 4.4 At the point of use

Each AI screen and editor tool that runs a feature with a choice shows one line above its main
button: "Using Gemini · Nano Banana 2 · Change". Change opens the same sheet and writes the same
stored choice. This line replaces the phone/Groq chips on Auto captions and Speech to text. Auto
Edit's own engine row (Gemini or Gemini Nano) opens this sheet too, instead of its own.

### 4.5 AI providers

- **Groq:** unchanged, except that its model choice moves to the per-feature page (Auto captions, Speech
  to text).
- **Stability AI:** powers "Music". One switch, which keeps its meaning: words, for music.
- **Gemini:** powers "Auto Edit, pictures, video, voices and captions". It has four switches:
  Words, Photos, Sound and Auto Edit (§8). Test reads one model, as reading the model list
  already does in 1.1, so it needs only the key and no switch: 1.1.1's "Testing the key" switch
  goes. The Auto Edit model row moves to the per-feature page.

### 4.6 AI Studio

The six features come back. Each is Available when a Gemini key is saved and Requires API without
one. Voiceover joins Auto captions and Speech to text as *On this phone or cloud*. A status says
whether the feature can run with any of its engines (the phone's engine, or a provider whose key is
saved), whatever the stored choice. The "Using … · Change" line on the feature's screen covers a
choice that can't run. Taps follow Phase 6's rules. Erase, Upscale and Enhance return to the photo
editor's tool row.

### 4.7 When something goes wrong

| What happened | What the person reads | What they can do |
|---|---|---|
| No key for the chosen provider | "Erase uses Gemini. Add a Gemini key in AI providers." | Add a key, or choose another option |
| That kind of data isn't allowed yet | The consent dialog (§8) | Allow, or Not now |
| The model is gone from the key's list | Once: "Nano Banana Pro is no longer offered to your key. Erase now uses Automatic." | — |
| Google says the plan doesn't include the model | Google's own message, then: "This model needs a paid Gemini plan. Turn on billing in Google AI Studio, or choose another model." | Choose another model |
| Google declines the content | "Google declined this request.", with Google's reason when it gives one | Change the request and try again |
| The answer has no picture, sound or video | "Gemini answered without a picture.", with up to 200 characters of its text | Try again |
| Monthly limit reached, no internet, timeout | As today | As today |

## 5. The engines for each feature

| Feature | On this phone | Cloud choices | Automatic |
|---|---|---|---|
| Auto Edit | Gemini Nano, on phones that have it | Gemini text models | Gemini when its key is saved, else Gemini Nano (1.1's rule) |
| Scene detection | Frame analysis | — | Phone |
| Smart crop | ML Kit faces | — | Phone |
| Auto captions | ML Kit speech | Groq Whisper (turbo, large v3); Gemini transcription | Groq when its key is saved, else the phone (as in 1.1) |
| Background remover | ML Kit subjects | — | Phone |
| Background replacement | ML Kit subjects | — | Phone |
| Photo enhance | — | Gemini image models | Gemini, default model (§7.7) |
| Upscale | — | Gemini image models that make 2K to 4K pictures | Gemini, default model |
| Object removal | — | Gemini image models | Gemini, default model |
| Portrait retouch | ML Kit faces | — | Phone |
| Speech to text | ML Kit speech | Groq Whisper; Gemini transcription | Groq when its key is saved, else the phone |
| Voiceover | Phone voices | Gemini voices | Phone; Gemini only when chosen |
| Music generation | — | Stability AI Stable Audio 2.5 | Stability AI |
| Image generation | — | Gemini image models | Gemini, default model |
| Photo to video | — | Gemini Omni | Gemini, default model |
| Video generation | — | Gemini Omni | Gemini, default model |

A capability can now have more than one provider. Transcription has Groq and Gemini, and voices (a
new capability, for Voiceover) have Gemini. Image editing, image generation, video generation and
Auto Edit have Gemini. Music has Stability AI.

## 6. The stored choice and Automatic

**The stored choice.** DataStore keeps one short text per feature: `auto` (the default), `phone`, or
`<PROVIDER>:<model id>`, such as `GEMINI:models/gemini-3.1-flash-image` or
`GROQ:whisper-large-v3`. A value the app doesn't recognise (an unknown provider, or a provider
that can't run that feature) reads as `auto`. A choice whose key is missing is kept and shown as
"Needs a … key" (§4.2).

**Automatic:**

1. Never moves a feature to a service the person didn't pick.
   - Features that had a cloud engine in 1.1 keep 1.1's behaviour (table §5).
   - The six restored features use Gemini, the only engine that can run them.
   - The new Gemini voices and transcription run only when the person chooses them.
2. Picks the feature's default model (§7.7) when it uses the cloud.
3. When its pick needs a key that isn't saved, a cloud-only feature reads Requires API, and a feature
   with a phone engine uses the phone.

**A model that disappears.** The app notices when a chosen model is missing from the key's list. The
list is read at most once a day, on Refresh, or when a request answers that the model wasn't found.
The choice then goes back to `auto`, and the person is told once (§4.7).

**Moving over from 1.1** (on the first start of 1.2.0):

- If the person chose "Whisper large v3" for Groq in AI providers, Auto captions and Speech to text both
  become `GROQ:whisper-large-v3`. Groq's default, turbo, stays `auto`.
- A saved Auto Edit model becomes Auto Edit's choice, `GEMINI:<that model>`.
- A saved Veo model is dropped.
- Consents stay as they are. The three new Gemini uses start as not allowed. Gemini's old general
  switch is no longer read.

## 7. Google services

### 7.1 One media client

A Gemini media client sits beside `GeminiEditClient`. It goes through the same `CloudHttp`: the key
header, per-call read timeouts, counting a request once it is fully sent, error mapping, monthly
limits and the consent use. It makes two kinds of call:

- `POST /v1beta/{model}:generateContent`, for pictures, voices and transcription;
- the Interactions calls, for video: `POST /v1beta/interactions`, `GET /v1beta/interactions/{id}`
  and `POST /v1beta/interactions/{id}/cancel`.

**Reading a generateContent answer.** The client reads the first candidate's parts:

- `inlineData`: a picture or sound, as a `mimeType` and base64 `data`;
- `audioTranscription`: the `text` and its `words`, each with `startOffset` and `endOffset` in
  Google's duration form (for example `"1.250s"`);
- `text`.

A blocked prompt (`promptFeedback.blockReason`), or a candidate that stopped for safety, reads as
"declined".

**Reading an Interactions answer.** The client reads the `status`. The media is in `steps[]`
entries of type `model_output`, inside their `content[]`: an item of type `video` carries base64
`data` or a `uri`. The client also accepts a top-level `outputs[]`, which some older models still
send instead of steps.

Base64 media is decoded as a stream straight to a file, never held whole as a string.

### 7.2 Pictures: Erase, Upscale, Enhance

These are the photo editor's tools for Object removal, Upscale and Photo enhance.

**What all three share:**

- The photo is sent as a JPEG (quality 92) of the pre-fit picture. Masks are sent as PNG. One request
  is at most 15 MB in total; Google's limit for data sent inline is 20 MB.
- Google makes pictures only in fixed shapes: 1:1, 2:3, 3:2, 3:4, 4:3, 4:5, 5:4, 9:16, 16:9 and 21:9.
  The app pads the picture to the nearest of these with a plain edge, asks for that shape, and crops
  the padding off the answer. The result keeps the photo's exact shape and framing.
- The app resizes the answer to the size the tool promises. It becomes a new version of the photo,
  with Undo, as in 1.0.
- `imageSize` is the smallest of 1K, 2K and 4K that covers what the tool needs.

**Erase.** The existing brush, tiles and blend stay (§9). Google's API has a masked edit: a part's
`imageMetadata.referenceType` marks one picture as `BASE_IMAGE` and another as `MASK` ("White
pixels mark the area to edit … must match the base image's size"). Each tile goes as the base
image, its mask (white where brushed, same size, padded the same way) as the mask, and this
instruction:

> "Remove what is under the mask and fill the area so it matches its surroundings. Change nothing
> outside the mask."

The app takes only the brushed pixels from the answer, feathered as today. Every other pixel stays
exactly as it was. Tiles are at most 2048 px on the long side.

**Upscale.**

- Offers 2× and 4×, as today, up to 4096 px on the long side (4K). So 2× takes photos up to 2048 px
  and 4× takes photos up to 1024 px. A bigger photo is turned away before anything is sent.
- The request sets `task: UPSCALE`, with no words beyond "Upscale this photo."
- If the answer's long side is under 90% of the promised size, nothing changes and the app says
  "Gemini sent a smaller picture than asked." It never enlarges a small answer itself and calls
  that an upscale.
- Upscale's model list leaves out `gemini-2.5-flash-image`, the first Nano Banana, which makes only
  1K pictures.

**Enhance.**

- Works on photos up to 2048 px on the long side and at least 64 px on each side; a bigger photo
  is turned away before anything is sent, as today (today's limit is 1 megapixel). A larger photo
  is never shrunk, enhanced and enlarged again, which would lose more detail than it restores.
- The answer is asked at the smallest size that covers the photo and resized to its exact size.
- The instruction is:

  > "Restore this photo: recover detail, and remove noise, blur and compression marks. Balance the
  > exposure gently. Keep people, faces, text, objects, colours and framing exactly as they are, and
  > add or remove nothing."

  The person's optional description follows, as "This photo shows: …".
- The hint says that the AI may change small details, and offers Compare.

### 7.3 Image generation

- The request goes to the chosen image model's generateContent with `imageConfig`:
  - `aspectRatio`: the six shapes from 1.0;
  - `imageSize`: "1K" or "2K", from a new Size choice.
- The Stability style presets become words ("Style: cinematic.").
- "Leave out" becomes "Do not include: …".
- The answer's picture goes to the AI results folder, as PNG or JPEG, whichever Google sends.

### 7.4 Video: Photo to video and Video generation

**The request.** An Interactions create call, sent with `background: true`:

- `model`: by default `gemini-omni-1.2-flash`;
- `input`: the prompt text and, for Photo to video, the photo as a JPEG pre-fit to 1920 px on the
  long side;
- `response_format`: `{ type: video, aspect_ratio: 16:9 | 9:16, duration, resolution: 720p | 1080p }`;
- `generation_config.video_config.task`: `text_to_video` or `image_to_video`.

**Collecting the video.**

- The app asks for the result every 10 s until it is completed or has failed, for up to 10 minutes,
  as it did with Veo.
- The interaction id is kept in the existing cloud-job record. A video started before the app closed
  is collected when it opens again, as with Veo.
- A `uri` answer is downloaded with the key header.
- Cancel calls cancel.

**Choices offered:**

- lengths of 4, 6 or 8 s, as in 1.0;
- 720p (the default) or 1080p. 4K is not offered.

### 7.5 Voices for Voiceover

**The request.** generateContent to the chosen TTS model (by default `gemini-3.8-flash-tts`):

- the script, as a text part. The person can add "How it should sound" (for example, "calm and
  warm"); it goes in that part's `speechMetadata.style`, Google's field for it.
- `responseModalities: [AUDIO]`;
- `speechConfig.voiceConfig.prebuiltVoiceConfig.voiceName`.

**The answer.** The sound becomes the voiceover file, as phone voiceovers do:

- Raw 16-bit PCM is wrapped as WAV, with its rate read from the `mimeType`; when no rate is given,
  it is 24 kHz.
- WAV, MP3 and Ogg are kept as Google sends them.

**Voices and options.**

- Voices come from Google's voice list (`GET /v1beta/voices`), prebuilt voices only. If the list
  can't be read, the app offers Google's 30 prebuilt voice names.
- Speed and pitch apply only to phone voices.
- Each sample play costs one request, and says so.

### 7.6 Hearing: Auto captions and Speech to text

- The phone already cuts the sound into 16 kHz windows (Phase 6). Groq's windows are 10 minutes,
  19.2 MB as WAV, which would pass Google's 20 MB request limit once encoded. Gemini's windows are
  at most 5 minutes (9.6 MB, about 12.8 MB encoded).
- For each window, the app sends it as WAV to the chosen transcription model's generateContent
  (by default `gemini-transcribe-1`),
  with `audioTranscriptionConfig { wordTimestamp: true, mode: VERBATIM, languageCodes: [chosen] }`.
  For automatic language detection, it sends no language.
- Each word's offsets, plus the window's start, go to the existing cue builder, exactly as Groq's
  words do.

### 7.7 Model lists and defaults

Models are read from `GET /v1beta/models`, using each model's `supportedGenerationMethods`.

| Feature group | Models listed | Default under Automatic |
|---|---|---|
| Auto Edit | `gemini-*` models with generateContent, leaving out names that contain image, tts, audio, live, embedding, aqa, computer-use, robotics, transcribe, omni, nano-banana, lyria, veo, imagen or gemma | Part A's rule |
| Erase, Enhance, Image generation | models whose names contain `image` or `nano-banana`, with generateContent | `gemini-3.1-flash-image` (Nano Banana 2) |
| Upscale | the same, without `gemini-2.5-flash-image` | `gemini-3.1-flash-image` |
| Voiceover | names containing `-tts` | `gemini-3.8-flash-tts` |
| Auto captions, Speech to text | names containing `transcribe` | `gemini-transcribe-1` |
| Photo to video, Video generation | names containing `omni` | `gemini-omni-1.2-flash` |

- The list is read once for all groups and kept a day, as Auto Edit's list is today.
- When the named default isn't listed, Automatic takes the newest stable model in its group:
  stable means no `preview` or `exp` in the id; newest means the highest version number in the id,
  then the shortest id. It never picks a preview model.
- When the list names no model at all for a group, the app offers that group's default by name and
  lets Google's first answer decide.

## 8. Consent, cost and privacy

**Gemini's uses.** Each has its own switch in AI providers and its own first-use dialog.

| Use | What is sent | Features |
|---|---|---|
| Words (new) | what the person types: prompts and voiceover scripts | Image generation, Video generation, Voiceover |
| Photos (new) | the photo being edited (or the brushed part), the brush mask, and what the person types | Erase, Upscale, Enhance, Photo to video |
| Sound (new) | the clip's sound, in short pieces | Auto captions, Speech to text |
| Auto Edit (from 1.1) | as in Part A | Auto Edit |

**Dialog texts** (English; Malay and Indonesian are translated):

- **Words:** "What you type goes to generativelanguage.googleapis.com: prompts for pictures and
  video, and scripts for voiceovers. What Gemini makes comes back."
- **Photos:** "The photo you're editing, or the part you brushed, goes to
  generativelanguage.googleapis.com with what you typed. The new picture or video comes back."
- **Sound:** "The sound of your clip goes to generativelanguage.googleapis.com in short pieces, and
  the words Gemini hears come back."
- **Added for video**, in the Words and Photos dialogs: "Google makes a video in the background and
  keeps the request and the video for a time, so the app can collect it later."

**Cost.** The app shows no prices, because they change. Every Gemini request counts against Gemini's
one monthly limit. Paid-plan refusals are explained (§4.7).

**Privacy policy:**

- The Gemini row lists the four uses.
- The Stability row reads "your words · music".
- The Groq row is unchanged.
- The Data safety answers add photos and audio sent to Google when the person uses those features.
- Pictures and videos that Gemini makes carry Google's invisible SynthID mark. The AI results info
  and the privacy policy say so.

## 9. What goes and what stays

**Goes:**

- Stability's image calls: erase, upscale, enhance and image generation (the `stable-image`
  endpoints). With them go `StabilityPhotoCloud`, `StabilityImageMaker`, and Stability's own size
  limits and strings.
- Veo: `GeminiVideoClient`, `VeoModelStore`, `VeoModels`, and the "can't use a Veo model" string.
- The Groq model and Auto Edit model rows in AI providers (they move to the per-feature page).
- Gemini's "Testing the key" switch. Gemini's key test reads one model without consent, as the
  model list does. Groq's and Stability AI's tests keep their single switch.
- `HearWithChips`, replaced by the "Using … · Change" line.

**Stays:**

- Erase's brush, tiles, blend and memory rules, which never depended on the provider.
- The `PhotoCloud`, `ImageMaker`, `VideoMaker` and `MusicMaker` interfaces. Gemini implements the
  first three; Stable Audio keeps `MusicMaker`.
- Cloud jobs, the results folder and reporting.
- `EraseDeviceTest`, rewritten for Gemini's answer shape: MockWebServer answers generateContent with
  a picture.

## 10. Strings, docs and store

- New strings in English, Malay and Indonesian, with parity at 0 problems.
- README: a Part B section.
- Privacy policy.
- Play guide: the Generative AI and Data safety answers.
- Store descriptions, and 1.2.0 notes of at most 500 characters that promise only what works.
- Version 1.2.0.

## 11. Tests and verification

**Unit tests (JVM):**

- **The choice store:** reading and writing; unknown values read as `auto`; moving over from 1.1
  (Groq large v3, the Auto Edit model, a dropped Veo model).
- **Automatic** for each feature (table §5), including that it never moves a feature to a new
  service.
- **Model filters and defaults** for each group, including "newest stable" when the default is
  missing. Auto Edit's list no longer includes nano-banana, omni, transcribe, lyria, veo, imagen or
  gemma models.
- **Request builders:**
  - pictures, the upscale task, TTS and transcription: the JSON matches the discovery document's
    shapes;
  - video: the JSON matches the SDK's Interactions types.
- **Answer readers:**
  - an inline picture;
  - PCM wrapped as WAV, with its rate taken from `mimeType`;
  - words with duration offsets;
  - Interactions answers in steps, in the older `outputs`, and with a `uri`;
  - declined requests;
  - answers with no media.
- **Pad-and-crop maths:** every photo shape comes back to its exact size and framing; the mask is
  padded exactly like its tile.
- **Upscale:** an answer under 90% of the promised size changes nothing and says so.
- **Hearing windows:** Gemini gets windows of at most 5 minutes; Groq keeps 10.
- **Errors:** paid plan needed; declined; model not found, which sends the choice back to `auto`;
  limits.
- **The Settings screen and sheet** (Robolectric):
  - rows, and the untappable rows for features with one engine;
  - dimmed options, with their reasons;
  - Refresh;
  - the Change line.
- **AI Studio statuses** with and without a Gemini key.

**Device tests** (API 26, 34 and 36):

- **Erase**, against MockWebServer: untouched pixels stay identical, and the brushed area is
  replaced.
- **Upscale 2×:** the result is the exact size, with the padding cropped off.
- **Voiceover from PCM:** the WAV plays in Media3, at the right length.
- **Auto captions from Gemini's words:** cues land within 50 ms of the words' times.
- **Video:**
  - background, then two polls, then an inline video, saved and playable;
  - a `uri` download;
  - resuming after a restart.

CI has no real key. The owner's first test with a real key confirms Google's live behaviour.
Anything Google refuses is shown in Google's own words.

## 12. Rulings (the builder's calls)

| # | Call | Why |
|---|---|---|
| R1 | Google only, with the same key, for the six features; Groq and Stability stay. | §3.1; the owner left the choice to the builder. |
| R2 | One stored choice per feature; Settings and the point of use share it. | §3.2 |
| R3 | Automatic never moves a feature to a new service. | Anti-goal: data never goes somewhere new without the person picking it. |
| R4 | generateContent for pictures, voices and hearing; Interactions only for video. | §3.3: each field can be checked against Google's own description. |
| R5 | Pad to Google's shapes, then crop back. | The photo keeps its exact framing. |
| R6 | Erase keeps tiles and blend; only brushed pixels change. | The 1.0 promise, and its device test. |
| R7 | Upscale uses `task: UPSCALE`, up to 4K, and leaves out the 1K-only model. | It asks for an upscale rather than a new picture, and never promises a size it can't make. |
| R8 | Enhance keeps the size, takes photos up to 2048 px, and offers Compare. | Generative repair can change small details; shrinking and enlarging a big photo would lose detail. |
| R9 | Image generation: style and "Leave out" become words; sizes 1K and 2K. | Gemini has no style or negative fields. |
| R10 | Video: background job, polling and resume; 4, 6 or 8 s; 720p or 1080p; no 4K. | The same flow as Veo; costs stay predictable. |
| R11 | Voices: prebuilt only; style in `speechMetadata.style`; no speed or pitch; samples cost a request. | Non-goal on copied voices; Google's TTS has no speed or pitch settings. |
| R12 | Hearing reuses the windows and the cue builder; Groq stays the Automatic default. | R3 |
| R13 | Model lists per feature, from the key; named defaults; never a preview by default; the default is offered by name when none is listed. | Goal 5 |
| R14 | Gemini consent for each kind of data: Words, Photos, Sound; the key test needs only the key. | Goal 6; nothing anyone already allowed is widened, and Gemini shows four switches, not five. |
| R15 | Paid-plan refusals are explained, and remembered per model until the key changes. | §4.7 |
| R16 | No Lyria in this part. | Non-goals |
| R17 | The phone/Groq chips become "Using … · Change". | One way to choose, everywhere. |
| R18 | The model rows move from AI providers to AI for each feature, and the old settings move over. | §6 |
| R19 | The Stability image and Veo code is removed. | Dead services; nothing reaches them. |
| R20 | Version 1.2.0, with a SynthID note. | A new feature release; honesty about marks on made media. |
| R21 | Erase uses Google's masked edit (`BASE_IMAGE` and `MASK`). | It is in Google's API description, and says exactly where to edit. |
| R22 | Gemini hears 5-minute windows. | 10-minute windows pass Google's request limit once encoded. |
| R23 | AI Studio's status is about the feature; the choice line is about the choice. | The status stays a promise about what the person can do. |

## 13. Left to the builder

- Malay and Indonesian wording, following the app's existing terms.
- The order of options inside each provider group in the sheet: newest stable first, then the rest.
- The padding colour (the mean edge colour) and the feather width for Erase (as today).
- How Interactions errors map onto the existing `CloudError` cases. Use the closest existing case,
  plus one new `PaidPlanNeeded`.
- Splitting the work into tasks. A sensible order:
  1. the choice store, migration and the Settings screen with today's engines;
  2. the media client;
  3. pictures, then image generation, then video;
  4. voices, then hearing;
  5. consent and AI providers;
  6. removals;
  7. docs and the release.

## 14. Not verifiable here, and how each is handled

| # | Unknown | Handling |
|---|---|---|
| U1 | The format of Omni's `duration` value | Sent as `"8s"`, Google's duration form elsewhere in the same API. If Google refuses it, its message is shown, and the owner's first real test settles it. |
| U2 | Whether the model list names Omni, TTS and transcription models | When it doesn't, the default is offered by name (§7.7). |
| U3 | Which image models accept which sizes | Upscale's list leaves out the 1K-only model; a smaller answer changes nothing (§7.2); any other refusal shows Google's message. |
| U4 | The exact text of a paid-plan refusal | `PaidPlanNeeded` when a 429 or 403 message names the free tier with a limit of 0, or billing. Otherwise Google's message is shown as it is. |
| U5 | Whether the voice list is served on `v1beta` | The fallback list of 30 prebuilt voice names. |
| U6 | The `mimeType` of the TTS answer | PCM with a rate, WAV, MP3 and Ogg are all handled. |
| U7 | Which image models accept a mask | Google's message is shown if a model refuses it. The owner's first real test uses the default, Nano Banana 2. |

**Sources checked:** Google's Gemini API discovery document (`v1beta`, revision 20261229); the types,
README and changelog of the official SDKs (`@google/genai` 3.12.0, and `google-genai` for Python);
public reporting of the Veo 3.1 preview shutdown on 22 October 2026 and of Stability AI's image API
closing on 10 December 2026.
