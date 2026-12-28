# Peekit debug APK

> **This APK is older than the code.** It still has the 20-video limit. For the newest one, open the latest run under **Actions → Android** on GitHub and download `peekit-debug-apk`, or build it with `./gradlew assembleDebug`.

`peekit-debug.apk` is a sideload debug build of Peekit.

- Application ID: `com.orpheonquests.peekit.debug`
- Signed with the Android debug key, so it can be installed on a phone for testing
- Not a Play Store release build

Install:

```bash
adb install -r dist/peekit-debug.apk
```

On the phone, allow install from the file manager if you copy the APK over USB or download it from GitHub. This file is stored with Git LFS because it is larger than GitHub's 100 MB file limit.
