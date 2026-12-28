# LICENSES.md — Peekit

All third-party libraries, fonts, and models used in Peekit are checked for compatibility with a **paid commercial Android app**.

| Component | License | Commercial / Paid App OK? | Notes |
|---|---|---|---|
| Kotlin & kotlinx.coroutines | Apache 2.0 | Yes | Standard JetBrains libraries |
| AndroidX (Core, Activity, Lifecycle, Navigation, Room, DataStore, WorkManager, Security/Backup) | Apache 2.0 | Yes | Google AndroidX |
| Jetpack Compose & Material 3 | Apache 2.0 | Yes | Google AndroidX |
| Hilt / Dagger | Apache 2.0 | Yes | Google |
| Media3 (ExoPlayer, Transformer, Common) | Apache 2.0 | Yes | Google |
| Coil 3 (`coil-compose`, `coil-video`, `coil-svg`) | Apache 2.0 | Yes | Thumbnails, video frames, and the welcome/unlock SVG drawings |
| Google Play Billing Library | Android SDK / Google Play Billing Terms | Yes | Required for Play Store in-app purchases |
| ML Kit Text Recognition v2 (bundled Latin & Devanagari) | Google ML Kit Terms of Service (bundled SDK) | Yes | Offline on-device OCR; check merged manifest for telemetry/transport notices |
| whisper.cpp | MIT | Yes | Copyright Georgi Gerganov and contributors |
| OpenAI Whisper models (`tiny`, `base`, multilingual GGML quantized) | MIT | Yes | OpenAI released Whisper weights under MIT license |
| Figtree font | SIL Open Font License 1.1 | Yes | Bundled in app; may not be sold standalone |
| Material Icons Extended | Apache 2.0 | Yes | Google |
| JUnit / Turbine / Coroutines Test / Truth | Apache 2.0 / EPL 1.0 | Test only | Not shipped in release APK/AAB |

### Merged Manifest / Telemetry Check
Verified from the Peekit debug and release merges (`manifest-merger-debug-report.txt` and `manifest-merger-release-report.txt`):
- Peekit itself does not declare `INTERNET`.
- `android.permission.INTERNET` is merged from `com.google.android.datatransport:transport-backend-cct:3.1.8`. That library is pulled in by bundled ML Kit Text Recognition. DataTransport's CCT backend can upload ML Kit / Play services diagnostics to Google. Peekit does not call those APIs and does not send transcripts, file names, or search terms.
- `com.android.vending.BILLING` is merged by Google Play Billing (`billing-ktx:9.2.1`). Play Billing needs network access to talk to Google Play.
- `android.permission.WAKE_LOCK` and `android.permission.ACCESS_NETWORK_STATE` are merged by WorkManager and DataTransport.
- **16 KB page alignment verified** on every packaged `.so` in the debug APK (`arm64-v8a` and `x86_64`), including `libpeekit_whisper.so` and ML Kit’s OCR pipeline: every `LOAD` segment has alignment `0x4000` (16384 bytes).
