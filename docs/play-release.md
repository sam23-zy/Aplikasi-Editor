# Releasing FRAMEFLOW Studio on Google Play

The owner's checklist for publishing 1.0.0 and later versions. Nothing here needs a computer of
your own beyond making the upload key once; the bundle is built by GitHub Actions.

## One-time setup

1. **Make an upload key** with Java's `keytool`, and keep the file and its passwords somewhere
   safe outside this repository (a password manager). Play uses it to check that uploads are
   yours; with Play App Signing, Google keeps the key that signs what people install.

   ```bash
   keytool -genkeypair -v -keystore upload.jks -alias upload \
     -keyalg RSA -keysize 4096 -validity 10000
   ```

2. **Add four repository secrets** in GitHub › Settings › Secrets and variables › Actions ›
   Secrets:

   | Secret | Value |
   |---|---|
   | `FRAMEFLOW_UPLOAD_KEYSTORE_BASE64` | the keystore as one line of base64: `base64 -w 0 upload.jks` (on macOS, `base64 -i upload.jks`) |
   | `FRAMEFLOW_UPLOAD_STORE_PASSWORD` | the keystore's password |
   | `FRAMEFLOW_UPLOAD_KEY_ALIAS` | `upload`, or the alias you chose |
   | `FRAMEFLOW_UPLOAD_KEY_PASSWORD` | the key's password |

   The workflow writes the key to the runner's temporary folder for one step and deletes it after;
   no secret is ever printed.

3. **Optionally, set where AI reports go.** By default, **Report** on an AI result opens this
   repository's "Report AI content" issue form, which is public. To use your own form instead, add
   a repository *variable* (not a secret) named `FRAMEFLOW_REPORT_URL` holding its address, with
   `{reason}`, `{details}`, `{prompt}`, `{feature}`, `{provider}`, `{app}` and `{title}` where each
   value should go, for example
   `https://docs.google.com/forms/d/e/<form id>/viewform?entry.1={reason}&entry.2={details}`.
   Never put a personal email address in it.

4. **Create the `content-report` label** in GitHub › Issues › Labels. The report form adds it to
   each report; GitHub skips a label the repository does not have, so until then reports arrive
   unlabelled.

To build a signed bundle on your own computer instead, put a `keystore.properties` file at the
repository's root (it is ignored by git) with `storeFile`, `storePassword`, `keyAlias` and
`keyPassword`, and run `./gradlew :app:bundleRelease`.

## Building the bundle

1. In GitHub › Actions › **Android build**, choose **Run workflow** on the branch to release
   (normally `main`) and tick **Build the signed Play bundle**.
2. When it finishes, the `preview-latest` release holds the preview APK and
   `FRAMEFLOW-Studio-<version>-build<N>.aab`, signed with your upload key. Upload that `.aab` to
   Play.

The version code is the workflow's run number, which only ever rises, as Play requires.
**Renaming or recreating `.github/workflows/android.yml` restarts that count at 1**, and Play then
refuses every upload until the code is higher than the last one it accepted. If that happens, add
an offset where the workflow passes `-Pframeflow.versionCode=${{ github.run_number }}` (for
example `$((1000 + ${{ github.run_number }}))`, in all three places).

Play may say that the bundle has native code without debug symbols. That notice does not apply:
the only native libraries are AndroidX's, which ship already stripped, and FRAMEFLOW has no native
code of its own.

## Play Console

1. **Create the app.** The package is `com.frameflow.studio`. Check that it is free first: it can
   never change after the first upload. Check that the name "FRAMEFLOW Studio" is free to use too.
2. **Store listing.** The texts are in `fastlane/metadata/android/` in English (`en-US`), Malay
   (`ms`) and Indonesian (`id`): title, short description, full description and release notes.
   The icon, feature graphic and phone screenshots are in `fastlane/metadata/android/en-US/images/`.
3. **Privacy policy URL:**
   `https://github.com/sam23-zy/Aplikasi-Editor/blob/main/docs/privacy-policy.md`.
4. **App access:** no sign-in is needed. Cloud AI features need the tester's own Groq,
   Stability AI or Gemini API key; everything else can be tested without one. Auto Edit needs a
   Gemini API key, or a phone with Gemini Nano; without either it says so and offers Connect
   Gemini, and templates work without AI.
5. **Ads:** the app has no ads.
6. **Content rating:** answer the questionnaire for the app's own content, which has none of the
   listed themes, no way for people to talk to or share with each other in the app, and no
   purchases. Mention that it can make pictures, music and video with AI through the person's own
   key.
7. **Target audience:** 18 and over is recommended, because the cloud providers' terms are written
   for adults.
8. **Data safety:** see below.
9. **Permission declarations:**
   - photos and videos: the editor's own gallery, where people pick the media to edit (a core
     feature of a video and photo editor);
   - foreground service types `dataSync` and `mediaProcessing`: exports that keep running when the
     person leaves the app, with a notification and Cancel;
   - microphone: recording a voice-over in the editor.

   The manifest also has `com.google.android.apps.aicore.service.BIND_SERVICE` and a `<queries>`
   entry for `com.google.android.aicore`. Both come with ML Kit's GenAI Prompt API
   (`com.google.mlkit:genai-prompt`), which reaches Gemini Nano through Android's AICore: they let
   the app find and bind to AICore on phones that have it, for Auto Edit on the phone. If the
   Console asks about them, that is their purpose.
10. **Generative AI:** the app makes music with Stability AI, and edits with Auto Edit. Its in-app
    report action is **Report**, beside each cloud AI result (music generation and Auto Edit), which
    opens a filled-in report. Its picture tools (Erase, Upscale, Enhance, image generation) and
    its video generation are not offered while the services they used are closed.
11. **Testing:** publish to internal testing first, read the pre-launch report, then move on to
    closed or open testing and production.

## Data safety (recommended answers; confirm them yourself)

- **Collected by the developer: nothing.** There is no account, server, analytics or crash
  reporting.
- **Cloud AI with the person's own key:** what the person chooses to send goes from the phone to
  that provider — audio for transcription (Groq) and the words of a music prompt (Stability AI).
  Auto Edit with Gemini sends Google small pictures taken from the person's videos and photos
  (never the whole videos), their sound, and the person's description and choices, only with the person's own key
  and after Auto Edit's own consent; Auto Edit with Gemini Nano sends nothing. Declare these as
  *collected*: photos and videos, audio (voice or sound recordings), and other user-generated
  content; processed ephemerally; for app functionality; optional; encrypted in transit; not
  shared. The developer receives none of it.
- **ML Kit (Google):** the on-device AI library sends Google diagnostics about its own use, such
  as the device model, Android version, app version, performance and error codes — never the
  person's photos, videos or sound. Play counts data an SDK collects as the app's, so declare what
  [ML Kit's data disclosure](https://developers.google.com/ml-kit/android-data-disclosure) lists
  (typically *App info and performance › Diagnostics*), checking that page when you fill in the
  form.
- **Deletion:** nothing is held by the developer to delete. Everything the app keeps is on the
  phone and goes when the app is uninstalled.
