# Eleva Diary for Android

- **`core/`**: everything that needs no Android: the diary's rules, its files, the store the screens use, and the layout of the PDF. Plain Kotlin, so its tests run on the computer.
- **`app/`**: the Android app. For now what is under the screens: the database, the PDF drawing, the phone's date formats and the backup rules. The screens come next.

Android 9 (API 28) or later. Needs a JDK 17 and the Android SDK.

## Tests

```sh
cd native/android
./gradlew :core:check                 # on the computer, a few seconds; also that Android 9 has every Java call
./gradlew :app:connectedDebugAndroidTest   # on an emulator or a phone
./gradlew :app:lintDebug
```

Both run the shared files in [`native/contract`](../contract/README.md) (`core/src/contract`): Android has its own language data and Java library, so passing on the computer is not enough. The debug build has its own app id (`care.eleva.peediary.debug`) and cannot touch the diary of the real app on the same phone.

To look at the sample reports, run the tests with `./gradlew :app:installDebug :app:installDebugAndroidTest` and `adb shell am instrument -w care.eleva.peediary.debug.test/androidx.test.runner.AndroidJUnitRunner`, then:

```sh
adb pull /sdcard/Android/data/care.eleva.peediary.debug/files/reports
```

## What is where

| Folder | |
|---|---|
| `core/…/model` | Entries, settings, and how they are written in files |
| `core/…/rules` | Streak, launch, the Summary's numbers, texts, dates and numbers in words |
| `core/…/files` | Backup, CSV and JSON files, and the folder they are shared from |
| `core/…/report` | The PDF: `Report` is what it says, `ReportLayout` is where it goes |
| `core/…/storage` | `DiaryStore`, which the screens use |
| `app/…/data` | `SqliteStorage` saves the diary, `ReportPdf` draws the report, `deviceFormats` reads the phone's settings |

The texts are not copied: the build puts `native/contract/strings` in the app.

## Decisions

- **SQLite without Room.** The plan said Room. Room deletes a damaged database and starts an empty one, and a health diary must not disappear like that. With Android's own SQLite the file stays, the user can try again, and Start a New Diary keeps it as a recovery copy. There are two small tables, so Room would save little.
- **Deleted text is overwritten** (`secure_delete`), and Clear All Data deletes the files.
- **Cloud backup only when it is end-to-end encrypted**, as in the Expo app. Moving to a new phone copies the diary.
- **No permissions**, not even the internet; a test checks it. The merged manifest has one entry of AndroidX itself, which only lets the app send messages to itself.

## Different from the iPhone report

The words and the layout are the same. The letters are the phone's own font. Android's PDF writer cannot add the title, the language or the table structure that screen readers use: the text of the page can be read, searched and copied, but not cell by cell. The CSV file has the same entries as a table that a screen reader can follow.
