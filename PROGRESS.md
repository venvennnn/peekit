# PROGRESS.md — Peekit

Build order from section 13. Updated after each verified step.

- [x] **0. Design review** — Read `peekit-android-prompt.md`, `design/source/src.html`, `design/source/app.js`, and `design/preview`. Spec wins over prototype stand-ins.
- [x] **1. Foundation** — Peekit modules, theme, SVG character, navigation, Room, permissions, MediaStore folders.
- [x] **2. Engines** — whisper.cpp v1.9.6 + bundled tiny/base q5_1 models, ML Kit Latin + Devanagari. Host `whisper-cli` transcribed licensed `testdata/jfk.wav`. Android JNI path is not yet run on a phone.
- [x] **3. Processing** — Resumable pipeline, queue, charging rule, notification, Library with real counts, folder switches, debug Speed check.
- [x] **4. Search** — Index, ranking, filters, Search screen, peek, sticky bar, card appear motion, highlighter swipe.
- [x] **5. Player** — Drag-to-close, seek, word times when Whisper saved them, waveform from real levels, clip share, Show file.
- [x] **6. Sharing & settings** — Share sheet with Now / While charging, saved links, settings, empty/error states.
- [x] **7. Unlock** — Built, then removed on 28 December 2026: Peekit is free.
- [x] **8. Motion pass** — Springs, peek, card appear, highlighter swipe, player drag-to-close, unlock sheet drag. Side-by-side prototype comparison and real-phone frame timing are not confirmed. Shared-element open from a result card is still incomplete.
- [x] **9. Release** — Unit tests passed. Debug APK and release AAB built. Store drafts written. Device, overnight 100-video run, Compose/Macrobenchmark, and Play upload signing still need a phone and Play Console.
- [x] **10. Free, latest first, year in photos** — No paywall, latest 250 photos and 50 videos by default, time estimates, year in photos, and fixes for the search box, Library, pause and background work. `WholeAppTest` runs the app on emulated phones on every push.

Current status: debug assemble and unit tests succeeded. Release AAB built. Remaining work needs a physical phone, a Play signing key, and Play Console.
