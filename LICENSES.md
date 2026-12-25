# LICENSES.md — Momentiko

All third-party libraries, fonts, and models used in Momentiko are checked for compatibility with a **paid commercial Android app**.

| Component | License | Commercial / Paid App OK? | Notes |
|---|---|---|---|
| Kotlin & kotlinx.coroutines | Apache 2.0 | Yes | Standard JetBrains libraries |
| AndroidX (Core, Activity, Lifecycle, Navigation, Room, DataStore, WorkManager, Security/Backup) | Apache 2.0 | Yes | Google AndroidX |
| Jetpack Compose & Material 3 | Apache 2.0 | Yes | Google AndroidX |
| Hilt / Dagger | Apache 2.0 | Yes | Google |
| Media3 (ExoPlayer, Transformer, Common) | Apache 2.0 | Yes | Google |
| Coil 3 (`coil-compose`, `coil-video`) | Apache 2.0 | Yes | Thumbnail & video frame loading |
| Google Play Billing Library | Android SDK / Google Play Billing Terms | Yes | Required for Play Store in-app purchases |
| ML Kit Text Recognition v2 (bundled Latin & Devanagari) | Google ML Kit Terms of Service (bundled SDK) | Yes | Offline on-device OCR; check merged manifest for telemetry/transport notices |
| whisper.cpp | MIT | Yes | Copyright Georgi Gerganov and contributors |
| OpenAI Whisper models (`tiny`, `base`, multilingual GGML quantized) | MIT | Yes | OpenAI released Whisper weights under MIT license |
| Figtree font | SIL Open Font License 1.1 | Yes | Bundled in app; may not be sold standalone |
| Material Icons Extended | Apache 2.0 | Yes | Google |
| JUnit / Turbine / Coroutines Test / Truth | Apache 2.0 / EPL 1.0 | Test only | Not shipped in release APK/AAB |

### Merged Manifest / Telemetry Check
Verified from `app/build/outputs/logs/manifest-merger-debug-report.txt`:
- `android.permission.INTERNET` — merged transitively by `com.google.android.datatransport:transport-backend-cct:3.1.8` (bundled ML Kit / Google Play Billing transitive dependency).
- `com.android.vending.BILLING` — merged by Google Play Billing (`billing-ktx:7.1.1`).
- `android.permission.WAKE_LOCK`, `android.permission.ACCESS_NETWORK_STATE`, `android.permission.RECEIVE_BOOT_COMPLETED` — merged by WorkManager / DataTransport.
- Momentiko's own code declares zero network permissions and performs zero network calls or analytics.
- **16 KB page alignment verified** on `libmomentiko_whisper.so` (`arm64-v8a`) via `llvm-readelf -l`: both `LOAD` segments have alignment `0x4000` (16384 bytes).
