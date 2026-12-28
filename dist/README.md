# Peekit debug APK

`peekit-debug.apk` is a sideload debug build of Peekit.

- Application ID: `com.example.peekit.debug`
- Signed with the Android debug key, so it can be installed on a phone for testing
- Not a Play Store release build

Install:

```bash
adb install -r dist/peekit-debug.apk
```

On the phone, allow install from the file manager if you copy the APK over USB or download it from GitHub. This file is stored with Git LFS because it is larger than GitHub's 100 MB file limit.
