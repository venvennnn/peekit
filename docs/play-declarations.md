# Google Play Console Declarations (Draft)

> **Draft for review before submission.**

## 1. Photo and Video Permissions Declaration (`READ_MEDIA_VIDEO`, `READ_MEDIA_IMAGES`)
**Why the system photo picker is not enough:**
Peekit's core purpose is whole-library local search inside a user's videos, screen recordings, and images — including discovering new files automatically in chosen folders and letting users jump to any spoken word or on-screen text moment. The system Photo Picker only supports one-off manual selection of individual items and cannot provide background folder scanning, change detection, or ongoing library indexing. On Android 14+, Peekit fully supports partial/selected-photos access (`READ_MEDIA_VISUAL_USER_SELECTED`) and clearly displays when access is partial.

## 2. Foreground Service Declaration (`mediaProcessing`)
**Type:** `mediaProcessing` (Android 15+) / `dataSync` (older versions). Both permissions are in the manifest, so Play Console asks about both.
**User-visible task:** When the user taps "Process now", Peekit extracts audio locally (`MediaExtractor`/`MediaCodec`), runs on-device speech-to-text (`whisper.cpp`), and runs on-device OCR (`ML Kit`) on queued videos. A persistent notification displays the current file name, real progress bar, and a Pause button. Android 15's 6-hour limit is handled by saving checkpoint progress and stopping cleanly.

## 3. Data Safety Answers (Draft)
- Does your app collect or share any required user data types? **Yes, collected and not shared**: Diagnostics, and Device or other IDs. This is only the technical information that ML Kit may send to Google (https://developers.google.com/ml-kit/android-data-disclosure). Photos, videos, transcripts and searches never leave the phone.
- Purpose: Analytics. Required, not optional.
- Is all user data encrypted in transit? **Yes** (ML Kit uses HTTPS).
- Do you provide a way for users to request data deletion? Users can tap **Settings → Clear search index** or uninstall the app to delete all local index data immediately.
- In-app purchases: **None.** Peekit is free.

## 4. Price
Free, with no in-app products. In Play Console, choose **Free**. An app that was once offered for free cannot be changed to paid later.

## 5. Closed testing (checked 25 December 2026)
Play Console Help, “App testing requirements for new personal developer accounts”:
- Personal accounts created after 13 November 2023 must run a closed test before production.
- At least 12 testers must be opted in continuously for the preceding 14 days when applying for production access.
- Internal testing does not count.
- Testers who opt out early do not count; opting back in restarts the 14 consecutive days.
- After the closed test, apply for production from the Play Console Dashboard and answer the closed-test, app, and production-readiness questions.

Tester instructions are in `docs/closed-test.md`. Searching the whole library is Peekit’s core purpose, so the system photo picker is not enough.
