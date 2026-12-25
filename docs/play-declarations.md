# Google Play Console Declarations (Draft)

> **Draft for review before submission.**

## 1. Photo and Video Permissions Declaration (`READ_MEDIA_VIDEO`, `READ_MEDIA_IMAGES`)
**Why the system photo picker is not enough:**
Momentiko's core purpose is whole-library local search inside a user's videos, screen recordings, and images — including discovering new files automatically in chosen folders and letting users jump to any spoken word or on-screen text moment. The system Photo Picker only supports one-off manual selection of individual items and cannot provide background folder scanning, change detection, or ongoing library indexing. On Android 14+, Momentiko fully supports partial/selected-photos access (`READ_MEDIA_VISUAL_USER_SELECTED`) and clearly displays when access is partial.

## 2. Foreground Service Declaration (`mediaProcessing`)
**Type:** `mediaProcessing` (Android 15+) / `dataSync` (fallback on older versions).
**User-visible task:** When the user taps "Process now", Momentiko extracts audio locally (`MediaExtractor`/`MediaCodec`), runs on-device speech-to-text (`whisper.cpp`), and runs on-device OCR (`ML Kit`) on queued videos. A persistent notification displays the current file name, real progress bar, and a Pause button. Android 15's 6-hour limit is handled by saving checkpoint progress and stopping cleanly.

## 3. Data Safety Answers (Draft)
- Does your app collect or share any required user data types? **No** (verify merged manifest for Play Billing / ML Kit SDK diagnostics before final submission — see `LICENSES.md`).
- Is all user data encrypted in transit? **N/A for user media/index** (nothing is uploaded from Momentiko).
- Do you provide a way for users to request data deletion? Users can tap **Settings → Clear search index** or uninstall the app to delete all local index data immediately.
- In-app purchases: **Google Play Billing** handles payment processing for `unlock_unlimited`.

## 4. In-App Product
- Product ID: `unlock_unlimited`
- Type: One-time non-consumable product
- Pricing: Set in Play Console (app always reads live localized price from Play Billing).
