# Eleva Diary for Android

- **`core/`**: everything that needs no Android: the diary's rules, its files, the store the screens use, and the layout of the PDF. Plain Kotlin, so its tests run on the computer.
- **`app/`**: the Android app: the screens, in Jetpack Compose and Material 3, and what is under them (the database, the PDF drawing, the phone's date formats, reminders).

Android 9 (API 28) or later. Needs a JDK 17 and the Android SDK. Open this folder in Android Studio, or `./gradlew :app:installDebug`.

The debug build has its own app id (`care.eleva.peediary.debug`), so it installs beside the real app and cannot touch its diary.

## Tests

```sh
cd native/android
./gradlew :core:check                 # on the computer, a few seconds; also that Android 9 has every Java call
./gradlew :app:testDebugUnitTest      # on the computer: the form, launch, files, and that every text exists
./gradlew :app:connectedDebugAndroidTest   # on an emulator or a phone: the screens, the database, the PDF
./gradlew :app:lintDebug
```

`:core` and the tests on the phone both run the shared files in [`native/contract`](../contract/README.md) (`core/src/contract`): Android has its own language data and Java library, so passing on the computer is not enough. One PDF test needs Android 15, the first that can read text out of a PDF.

The tests of the screens open the app with a made-up diary (`TestDiary.kt`, only in debug builds). It also works by hand; `new`, `empty`, `demo`, `failed` or `damaged` chooses which:

```sh
adb shell am start -S -n care.eleva.peediary.debug/care.eleva.peediary.MainActivity --es DIARY demo --es DIARY_LANGUAGE pt
```

For pictures of every screen, in any language and text size, for reviews and for the store:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=care.eleva.peediary.Tour \
  -Pandroid.testInstrumentationRunnerArguments.tour=en,es:1.5,pt:2.0
```

They and the sample reports are in `app/build/outputs/connected_android_test_additional_output`.

## What is where

| Folder | |
|---|---|
| `core/…/model` | Entries, settings, and how they are written in files |
| `core/…/rules` | Streak, launch, the Summary's numbers, texts, dates and numbers in words |
| `core/…/files` | Backup, CSV and JSON files, and the folder they are shared from |
| `core/…/report` | The PDF: `Report` is what it says, `ReportLayout` is where it goes |
| `core/…/storage` | `DiaryStore`, which the screens use |
| `app/…/app` | `AppModel` is what all screens share, `Router` is where the user is, `WindowSize` decides the layout |
| `app/…/design` | Colours, spaces, icons and shared controls |
| `app/…/today`, `history`, `entry`, `settings`, `onboarding`, `sheets` | The screens |
| `app/…/reminders` | The notifications the phone makes itself |
| `app/…/data` | `SqliteStorage` saves the diary, `ReportPdf` draws the report, `deviceFormats` reads the phone's settings |

- Layouts follow the size of the window (`WindowSize`), never the device: a phone that unfolds gets the side rail and two panes, and keeps the open entry and what was typed. History keeps its day, filter and entry too. All of it also survives when Android closes the app in the background (`AppModel.place`). Phones stay upright; tablets and foldables turn freely (`MainActivity.followScreenSize`).
- The app has its own few pages (`Pages` in `RootScreen`) and no navigation library.
- `EntryDraft` is what the form edits. It becomes an entry only when it is saved.

The texts are not copied: the build puts `native/contract/strings` in the app.

## Decisions

- **SQLite without Room.** The plan said Room. Room deletes a damaged database and starts an empty one, and a health diary must not disappear like that. With Android's own SQLite the file stays, the user can try again, and Start a New Diary keeps it as a recovery copy. There are two small tables, so Room would save little.
- **Deleted text is overwritten** (`secure_delete`), and Clear All Data deletes the files.
- **Cloud backup only when it is end-to-end encrypted**, as in the Expo app. Moving to a new phone copies the diary.
- **Two permissions, both for reminders**: to show notifications, which the app asks for when the user turns reminders on, and to set them again after the phone restarts. No internet. A test checks the list. The merged manifest has one more entry, of AndroidX itself, which only lets the app send messages to itself.
- **Reminders may be some minutes late**, and up to an hour when the phone sleeps. Exact alarms need a permission that Google keeps for alarm clocks and calendars.
- **The language is chosen in the app**, as in version 1, so Google Play must not leave languages out of the download (`bundle.language.enableSplit`).
- **On Android 9 to 12 TalkBack may read with the phone's voice** when the app is set to another language: the app can tell the system its own language only from Android 13. The names Android itself gives, as of the handle of a sheet, follow the phone there too.

## Different from the iPhone app

The screens have the same content and texts, with Android's own controls: a Material navigation bar and a floating "+", Android's date and time pickers, Back everywhere, and its share sheet.

In the report, the words and the layout are the same. The letters are the phone's own font. Android's PDF writer cannot add the title, the language or the table structure that screen readers use: the text of the page can be read, searched and copied, but not cell by cell. The CSV file has the same entries as a table that a screen reader can follow.
