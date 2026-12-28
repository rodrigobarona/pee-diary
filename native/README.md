# Eleva Diary, native

Two apps that replace the Expo app: Swift and SwiftUI for iPhone (`ios/`), Kotlin and Compose for Android (`android/`). The plan and the reasons are in [`reports/Eleva Diary native plan.html`](../reports/Eleva%20Diary%20native%20plan.html).

Until both are in the stores, the Expo app at the root of this repository stays the reference and the fallback. Do not remove it.

- **Version 1 is an exact copy.** Same screens, texts, rules and app id (`care.eleva.peediary`). New ideas wait for an update.
- **Oldest versions:** iOS 18 and Android 9.
- **No outside libraries on iPhone; only AndroidX and Kotlin's own on Android.** No analytics, crash reporting or network requests, as the privacy policy says.
- **[`contract/`](contract/README.md)** holds the test files that all three apps must agree with.

## Promises the build can break without anyone noticing

The privacy policy and the store answers say these. The Expo app gets some of them from its libraries; the native apps must do them on purpose, with a test.

- **iPhone:** the diary is not in iCloud or computer backups. SwiftData files are included unless they are excluded.
- **Android:** the diary is in Google's cloud backup only when that is end-to-end encrypted, which needs a screen lock.
- **Both:** exported files and backup files are deleted at launch, before each new export and by Clear All Data. The copy of a backup file picked for import is deleted once it has been read.
