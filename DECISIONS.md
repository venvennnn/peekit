# DECISIONS.md — Peekit

## Architecture & Build Plan

Peekit is an offline-first, single-activity Android app (Kotlin, Jetpack Compose, Material 3, MVVM with unidirectional state, Hilt, Room FTS4, DataStore, WorkManager, Media3, whisper.cpp via NDK, ML Kit Text Recognition v2 bundled, Coil 3, Google Play Billing).

App name is defined in two places only:
1. `gradle.properties`: `peekitAppName=Peekit`
2. `core-ui/src/main/res/values/strings.xml`: `<string name="app_name">Peekit</string>`

Application ID is `com.example.peekit` because the prompt left `[YOUR APP ID]` unfilled. Choose the real ID before the first Play upload; it cannot change after that.

### Module Layout
- `:app` — MainActivity, navigation host, Hilt application, ShareActivity, AndroidManifest
- `:core-ui` — Design tokens, Figtree typography, Material 3 theme (dynamic color disabled), character, springs, reusable components
- `:core-data` — Room database + FTS4, DataStore, MediaStore scanner, free-tier window, search engine
- `:core-media` — Audio extraction/resampling, frame sampling, image hash, thermal/battery/storage guards, clip export
- `:engine-speech` — `SpeechEngine` + whisper.cpp 1.9.6 NDK/JNI (`arm64-v8a` & `x86_64`, 16 KB pages) + tiny/base q5_1 models
- `:engine-ocr` — `TextEngine` + bundled ML Kit Latin + Devanagari + `VisualEngine` placeholder
- `:feature-onboarding` — Welcome and folder/permission flow
- `:feature-search` — Search home and results
- `:feature-player` — Player, waveform, transcripts
- `:feature-processing` — WorkManager pipeline, Library, debug Speed check
- `:feature-settings` — Settings, unlock, share sheet

### Library & Model Decisions (checked 2026-12-25)
Exact versions live in `gradle/libs.versions.toml`:
- AGP 9.5.3, Gradle 9.9.3, Kotlin 2.5.0, KSP 2.3.16
- compileSdk 37 (latest libraries require API 37+; Coil 3.7.0 requires 37.1, so the installed platform is android-37.2), targetSdk 36 (Play requirement since 31 Aug 2026), minSdk 29
- Compose BOM 2026.12.00, Room 2.8.5 with FTS4, Media3 1.11.2, Coil 3.7.0, Play Billing 9.2.1
- ML Kit bundled `text-recognition:16.0.1` and `text-recognition-devanagari:16.0.1`
- whisper.cpp v1.9.6 (MIT), models `ggml-tiny-q5_1.bin` and `ggml-base-q5_1.bin` (OpenAI Whisper weights, MIT)
- Figtree variable font (SIL OFL 1.1)
- Default speech model is base; tiny is used on low-RAM devices (`isLowRamDevice` or ≤ 4 GB)
- AGP 9 built-in Kotlin is used. The old `org.jetbrains.kotlin.android` plugin is not applied.
- Hilt 2.61 is the latest stable release and does not yet read Kotlin 2.5 class metadata. The build forces `org.jetbrains.kotlin:kotlin-metadata-jvm` to the same version as Kotlin (workaround from google/dagger#5415) until Hilt ships a matching reader.

### Spec vs prototype
1. Prototype desktop chrome (Desktop / Phone / Welcome bar, Ctrl+K quick search) is a preview tool and is not shipped.
2. Prototype sample videos, counts, and formula waveforms are never shown as if they were the user's files.
3. Google Drive, visual search UI, accounts, ads, and URL downloading are out of scope.
4. Share-to-app saves a link only. Copy: "Only the link is saved. To search inside the video, download it and share the file."
5. Tamil speech is labelled experimental. On-screen Tamil is not claimed because ML Kit does not read Tamil script.
6. Tablet-specific layouts and dark theme are out of v1. Phone layout is the product.
7. Welcome and unlock drawings (`call`, `paint`, `pasta`, `router`) may ship. They must never appear as the user's videos.

### Permissions & privacy
- Declared by the app: `READ_MEDIA_VIDEO`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VISUAL_USER_SELECTED`, `READ_EXTERNAL_STORAGE` (maxSdk 32), `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROCESSING`, `RECEIVE_BOOT_COMPLETED`.
- `INTERNET` is not declared by Peekit. The debug merged manifest adds it from ML Kit's DataTransport CCT backend (`transport-backend-cct:3.1.8`). Play Billing also needs Play services. Details are in `LICENSES.md`.
- Search index, transcripts, OCR text, and thumbnails are excluded from backup.
- Release logs never include transcripts, on-screen text, queries, or file names.

### Free tier & billing
- `FreeTierPolicy.FREE_VIDEO_LIMIT = 20`
- Product ID `unlock_unlimited`. Price always comes from Play Billing.

### What looks wrong in the prompt, and how it is handled
- Application ID was left as `[YOUR APP ID]`. Using `com.example.peekit` until you replace it.
- The prototype still shows sample videos and a desktop layout. The spec wins: real MediaStore files only.
- "Latest stable" libraries in December 2026 require AGP 9 and Hilt 2.61. The project uses those versions.
- There is no physical phone or Play Console in this environment, so device timings, billing sandbox, and overnight 100-video runs cannot be measured here.
- The release AAB is minified and built, but it is unsigned because no upload keystore was provided. Add a Play upload key before the first Console upload.
- Shared-element player open from a result thumbnail is not fully wired. The player still opens at the matching second, with a still frame until the first video frame is ready.

### Starting point
The repository already contained an unfinished Momentiko tree. It was renamed to Peekit, whisper.cpp and the quantized models were actually bundled, and the UI is being rebuilt to the Peekit prototype. Stub transcription is not used.
