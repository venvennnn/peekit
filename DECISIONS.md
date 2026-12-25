# DECISIONS.md — Momentiko

## Architecture & Build Plan

Momentiko is an offline-first, single-activity Android app (Kotlin, Jetpack Compose, Material 3, MVVM with unidirectional state, Hilt, Room FTS4, DataStore, WorkManager, Media3, whisper.cpp via NDK, ML Kit Text Recognition v2 bundled, Coil 3, Google Play Billing).

App name is defined in two places only:
1. `gradle.properties`: `momentikoAppName=Momentiko`
2. `core-ui/src/main/res/values/strings.xml`: `<string name="app_name">Momentiko</string>` (generated/referenced everywhere else)

### Module Layout
We use a clean 11-module architecture matching section 4:
- `:app` — MainActivity, navigation host, Hilt application, ShareActivity/ShareSheet entry point, AndroidManifest
- `:core-ui` — Design tokens, Figtree typography, Material 3 theme (dynamic color disabled), reusable chips/cards/waveform/empty states, `app_name` string
- `:core-data` — Room database + FTS4 virtual tables + migrations, DataStore preferences, MediaStore repository, free-tier window policy, billing state model, search engine
- `:core-media` — Audio extraction/resampling (`MediaExtractor` + `MediaCodec` -> 16 kHz mono PCM), frame sampling + cheap image hash (dHash), thermal/battery/storage guards, Media3 Transformer clip exporter
- `:engine-speech` — `SpeechEngine` interface + whisper.cpp NDK/JNI bridge (`arm64-v8a` & `x86_64`, 16 KB page aligned) + model manager (tiny & base multilingual) + VAD/hallucination filtering + chunk overlap deduplicator
- `:engine-ocr` — `TextEngine` interface + bundled ML Kit Text Recognition v2 (Latin + Devanagari) + `VisualEngine` placeholder interface (not wired to UI)
- `:feature-onboarding` — Welcome (`Welcome`) & Choose Folders (`Folders`) screens
- `:feature-search` — Home (`Main`, `HomeQueue`) & Search Results (`Results`) screens
- `:feature-player` — Video Player (`Player`, `PlayerText`), waveform scrubber with match markers, transcript/OCR tabs, copy/share clip/open original
- `:feature-processing` — WorkManager pipeline workers, foreground `mediaProcessing` service notification, Processing screen (`Processing`), debug-only Speed check screen
- `:feature-settings` — Settings (`Settings`), Unlock screen, Share-to-app sheet (`ShareSheet`)

### Library & Model Decisions (Latest Stable Checked 2026-12-24)
Exact versions live in `gradle/libs.versions.toml`:
- **AGP / Gradle / Kotlin**: We target `minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`. Using a mutually compatible stable toolchain (AGP 8.13.x or 9.x verified against Hilt/KSP resolution during build).
- **Room**: Using stable `androidx.room` 2.x (2.7+/2.8+) with SQLite FTS4 (`@Fts4`) and `unicode61` tokenizer rather than the brand-new `androidx.room3` namespace, because Room 2.x has proven KSP + Hilt + `MigrationTestHelper` + AndroidX FTS4 support.
- **ML Kit Text Recognition v2 (bundled)**: `com.google.mlkit:text-recognition:16.0.1` and `com.google.mlkit:text-recognition-devanagari:16.0.1`. Bundled so it works completely offline in airplane mode without Play Services model download.
  - **Important**: Bundled ML Kit does not support Tamil script; UI explicitly avoids claiming on-screen Tamil OCR support.
- **whisper.cpp**: Built via NDK/CMake (`arm64-v8a` and `x86_64`) with `-Wl,-z,max-page-size=16384` for 16 KB page alignment.
  - Models: `ggml-tiny.bin` (multilingual, quantized Q5_1/Q8_0) and `ggml-base.bin` (multilingual, quantized Q5_1/Q8_0). Default is `base`, automatically defaulting to `tiny` on low-memory devices (`ActivityManager.isLowRamDevice` or total RAM <= 4 GB).
  - Note: Because large `.bin` model binaries shouldn't be committed to git, `engine-speech` compiles the native JNI bridge cleanly and provides model presence verification + honest "Model not installed / won't load" UI state when the binary isn't placed on device yet. Never fakes transcripts!
- **Figtree Font**: SIL Open Font License 1.1. Bundled in `:core-ui/src/main/res/font/` as TTF/OTF (weights 400, 500, 600, 700, 800).
- **Dynamic Color**: Explicitly disabled (`dynamicColor = false`) because brand colors carry semantic meaning (Cobalt = spoken, Coral = on-screen, Mint = image, Yellow = found / primary action on dark/blue).

### Differences Between `/design` Prototypes and Spec (Spec Wins)
1. **App name**: Prototypes say "Playhead". Replaced everywhere with **Momentiko**.
2. **Google Drive**: Prototypes include a "Connect Google Drive" card on `Folders`. Excluded completely from v1.
3. **Visual search**: Prototypes include a "Visual search" row in `Settings`. Excluded from UI; `VisualEngine` interface and `IndexStage.VISUAL` are kept cleanly in code for future use.
4. **Share sheet links**: Prototype text claims "If the app shares only a link, the video downloads first." Per section 11, Momentiko does **not** fetch, scrape, or download URLs. Copy updated to: `"Only the link is saved. To search inside the video, download it and share the file."`
5. **No fake data**: Prototype sample names, counts, quotes, and waveforms are never used in production code. Empty/unindexed states are rendered honestly.

### Permissions & Privacy Audit Notes
- Declared by app: `READ_MEDIA_VIDEO`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VISUAL_USER_SELECTED` (Android 14+ partial access), `READ_EXTERNAL_STORAGE` (maxSdkVersion 32), `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROCESSING`, `RECEIVE_BOOT_COMPLETED` (WorkManager reschedule).
- `INTERNET`: Not declared by our app. **Verified from merged manifest report** (`app/build/outputs/logs/manifest-merger-debug-report.txt`): `android.permission.INTERNET` is merged transitively by `com.google.android.datatransport:transport-backend-cct:3.1.8` (pulled in by bundled ML Kit Text Recognition v2 / Google Play Billing). Additional merged permissions: `com.android.vending.BILLING` (Google Play Billing), `WAKE_LOCK` and `ACCESS_NETWORK_STATE` (WorkManager / DataTransport). `TransportBackendDiscovery` is also merged by DataTransport. Momentiko itself makes zero network calls.
- Backup: Search index DB, transcripts, OCR text, and thumbnails are excluded via `android:dataExtractionRules` and `android:fullBackupContent`.
- Logging: Release builds strip all logs that could contain transcripts, OCR text, queries, or file names.
- Zero network calls: No analytics, crash reporting, ads, accounts, or URL fetching.

### Free Tier & Billing
- Constant: `FreeTierPolicy.FREE_VIDEO_LIMIT = 20` (single place).
- Window: 20 latest available videos ordered by `dateAdded` descending (falling back to `dateModified`). Failed or deleted videos do not occupy a slot. Images never count against the limit and never lock.
- One-time non-consumable product ID: `unlock_unlimited`. Price always queried from Google Play Billing.
- On-device verification only (no server), accepted risk per section 12.

### Environment & Verification Notes
- Build machine initially had no JDK or Android SDK installed. Portable OpenJDK 17 and Android command-line tools are installed under `%LOCALAPPDATA%\Android\` without modifying global system settings.
- Physical device tests (60-min video, HEVC/VFR, thermal throttling, Play Billing sandbox, real-device speed benchmarks) cannot be completed without a physical phone and Play Console setup and will be explicitly listed as unverified.
