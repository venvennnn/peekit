# Peekit — Privacy Policy (Draft)

> **Draft for review and hosting prior to Play Console submission.**

**Peekit** is built so your videos, screen recordings, screenshots, transcripts, and searches stay on your device.

## What we do NOT collect
- No account registration, name, email, or phone number.
- No video, audio, image, transcript, on-screen text, or search term uploads.
- No advertising identifiers, analytics SDKs, or behavioral tracking.
- No fetching or scraping of links you share into Peekit.

## How processing works
All speech-to-text (whisper.cpp) and text recognition (bundled ML Kit Text Recognition v2) run locally on your Android device. Your original media files are never modified, moved, or deleted.

## Permissions used
- **Media access (`READ_MEDIA_VIDEO`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VISUAL_USER_SELECTED`, or `READ_EXTERNAL_STORAGE` on Android 10–12):** Used solely to read and index the folders or selected items you choose.
- **Notifications (`POST_NOTIFICATIONS`):** Requested only when you start foreground processing, to display real progress and a Pause button. Processing still works if refused.
- **Foreground service (`FOREGROUND_SERVICE_MEDIA_PROCESSING`):** Used when you tap "Process now" so on-device indexing can continue reliably in the background with a visible notification.

## Backups
The local search index, transcripts, extracted on-screen text, and temporary thumbnails are excluded from Android cloud backup and device transfer.

## Price
Peekit is free. It has no purchases, ads or account.

## Your year in photos
The year in photos is made on your phone from the dates and pictures in your gallery. The page that draws it is inside the app and cannot reach the internet. A picture leaves your phone only if you choose to share it.

## Libraries that can use the network
Peekit itself does not declare the Internet permission and does not upload your media, transcripts, or searches. The merged app can still receive `INTERNET` from Google libraries:
- Bundled ML Kit Text Recognition pulls in Google DataTransport (`transport-backend-cct`). That component can send ML Kit / Play services diagnostics to Google. Peekit does not send transcripts, file names, or search terms through it.

## Contact
Add your support email address before publishing.
