# FRAMEFLOW Studio privacy policy

Last updated: 30 December 2026. This policy covers FRAMEFLOW Studio for Android, version 1.0.0 and
later (package `com.frameflow.studio`).

FRAMEFLOW Studio is a video and photo editor. It has no account, no server of its own, no ads, no
analytics and no crash reporting. Its developers receive nothing from the app: not your media, not
your projects, not how you use it.

## What the app keeps, on your phone only

- **Projects:** each project's edits and the list of photos, videos and sounds you picked. A project
  points to your files; it never moves, copies or changes them.
- **Files the app makes for a project:** freeze frames, reversed copies, voice recordings,
  voiceovers, cut-outs and the photos AI tools return. They are kept in the app's private storage
  and deleted with the project.
- **Thumbnails, filmstrips, waveforms and media analysis:** caches that make the editor fast.
  Settings › Storage shows them and can clear them.
- **Auto Edit's working files:** the small pictures and sound prepared for one request, deleted
  when the request ends, and the AI's answer, so the edit can be built again if the app closes
  before you see it; start-up removes answers older than a day.
- **Your settings**, your saved templates, colour presets and imported LUTs.
- **Cloud AI keys** you enter, encrypted on the phone with the Android Keystore, and how many
  requests each provider accepted this month.
- **What you save or export** goes where you can find it, like any other file on your phone:
  videos in Movies/FRAMEFLOW, photos in Pictures/FRAMEFLOW, and sound such as voiceovers and
  generated music in Music/FRAMEFLOW.

Uninstalling the app deletes everything in its private storage. If Android backup is on, your
projects and settings can be part of your device backup; caches and your keys are left out.

## Permissions, and why

| Permission | Why |
|---|---|
| Photos and videos (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`; `READ_MEDIA_VISUAL_USER_SELECTED` on Android 14 and later; `READ_EXTERNAL_STORAGE` on Android 12 and earlier) | The app's own gallery, where you pick the media for a project. On Android 14 and later you can allow only the items you choose. |
| Music and audio (`READ_MEDIA_AUDIO`) | The music picker lists the songs and sounds on your phone. |
| Microphone (`RECORD_AUDIO`) | Recording your voice in the editor, only while you record. |
| Notifications (`POST_NOTIFICATIONS`) | An export's progress and result while it runs in the background. |
| Foreground service (`FOREGROUND_SERVICE`, with the `dataSync` and `mediaProcessing` types) | Keeping an export running when you leave the app. |
| Storage on Android 8 and 9 (`WRITE_EXTERNAL_STORAGE`, up to Android 9 only) | Saving exports and voiceovers into Movies, Pictures and Music. |
| Internet and network state (`INTERNET`, `ACCESS_NETWORK_STATE`) | Sending a cloud AI request to the provider you allowed, and saying so when the phone is offline. |
| Gemini Nano (`com.google.android.apps.aicore.service.BIND_SERVICE`) | Reaching Gemini Nano through Android's AICore, on phones that have it, so Auto Edit can run on the phone. It comes with Google's ML Kit GenAI library. |

You can take back any of these in Android's settings at any time; the features that need it then
ask again.

## AI on your phone

Cut-outs, retouching, smart crop and voiceovers run on your phone, and so do auto captions and
speech to text unless you choose Groq for them. They use Google's
[ML Kit](https://developers.google.com/ml-kit/terms) and the phone's own text-to-speech. Google Play
services downloads ML Kit's models the first time a feature needs them. ML Kit does not
send your photos, videos or sound anywhere; it may send Google anonymous performance and usage data
about itself, as described in
[ML Kit's data disclosure](https://developers.google.com/ml-kit/android-data-disclosure).

On phones that have it, Auto Edit can also be made by Gemini Nano, Google's model that runs on the
phone, through Android's AICore and ML Kit's GenAI library. Your pictures and descriptions then stay
on the phone: nothing is sent, and no request is counted.

## Cloud AI

Some features use a cloud provider, and only when you ask for them:

- **With your own key.** You create a key with the provider and enter it in Settings › AI providers.
  Your use of the provider is between you and the provider, under its terms.
- **After you allow it.** Before the first request to each provider, the app says what will be sent
  and where, and sends nothing until you allow it. Auto Edit asks again before its own first
  request to Gemini, because it sends more than Gemini's video features do. You can take either
  back in Settings › AI providers.
- **Only what the feature needs**, sent straight from your phone to the provider's own address:

| Provider | What is sent | For | Its policies |
|---|---|---|---|
| Groq (`api.groq.com`) | The sound of your clips or file, in pieces of up to 10 minutes | Auto captions and speech to text | [Privacy policy](https://groq.com/privacy-policy), [Your data in GroqCloud](https://console.groq.com/docs/your-data) |
| Stability AI (`api.stability.ai`) | Your photo (with the area you brushed, for Erase, and your description if you give one, for Enhance), or your words | Erase, Upscale and Enhance; image and music generation | [Privacy policy](https://stability.ai/2025-privacy-policy), [Privacy center](https://stability.ai/privacy-center) |
| Google Gemini API (`generativelanguage.googleapis.com`) | Your words, and the photo if you add one; for Auto Edit, small pictures from your clips (never the whole videos) and their sound, with your description and choices | Video generation and photo to video, with Veo; Auto Edit | [Gemini API terms](https://ai.google.dev/gemini-api/terms), [Google privacy policy](https://policies.google.com/privacy) |

For Auto Edit, Gemini also gets a few facts about each clip: its kind (video or photo) and its
shape (width and height, upright); for a video, its length, its frame rate and whether it has sound;
and the order you picked it in and its place in date order (never the date itself). For a song from
your phone it gets the song's length and tempo, never its name, and on Try again its own one-line
summary of the edit it made before.

Never sent: file names, dates, places, whole videos, or your projects. Auto Edit's pictures are
drawn again from the video's frames, so no location or other details of the file go with them, and
its working files are deleted when the request ends.

Each provider handles what it receives under its own terms and policy. Under the Gemini API's
terms, what you send with a key on its unpaid tier may be used by Google to improve its products
and read by human reviewers; a key on a paid Cloud project is handled differently. Check your
provider's terms for the tier your key is on.

What comes back waits in the app's storage for 7 days unless you save or use it. You can set a
monthly limit on each provider's requests; the counts stay on your phone.

## Reports

Beside a cloud AI result, **Report** opens a report page in your browser, filled in with the
feature, the provider and model, the app version, the date, and the reason and details you choose,
and your prompt only if you tick it. It never holds the result itself, a key or a file name.
Nothing is sent until you send that page yourself. A report on GitHub is public: anyone can read
it.

## No accounts, ads, analytics or crash reporting

FRAMEFLOW Studio has no sign-in, shows no ads, and includes no analytics or crash-reporting library.
It does not sell or share your information, because it never collects it.

## Children

FRAMEFLOW Studio is meant for people aged 18 and over and is not directed at children. It collects
no personal information from anyone, children included.

## Changes

If this policy changes, the new version is published at this address with a new date. The
repository's history keeps every earlier version.

## Contact

Questions about this policy go to the project's
[issues on GitHub](https://github.com/sam23-zy/Aplikasi-Editor/issues). Issues are public, so
leave out anything private.
