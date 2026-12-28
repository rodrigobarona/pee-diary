# Eleva Diary for iPhone

- **`ElevaDiary/`**: the app, in SwiftUI. Open `ElevaDiary.xcodeproj` in Xcode 27 and press Run. It needs iOS 18 and has no dependencies.
- **`ElevaCore/`**: a Swift package with everything that is not a screen. No dependencies. It also builds for macOS, so its tests need no simulator.

## Tests

```sh
cd native/ios/ElevaCore
swift test
```

These read the shared files in [`native/contract`](../contract/README.md) and also check what those files cannot: storage, recovery after a failed read or save, that the diary is excluded from iCloud and computer backups, and the PDF.

To look at the sample reports:

```sh
REPORT_OUTPUT=/tmp/reports swift test --filter samples
```

The app has its own tests, on a simulator:

```sh
cd native/ios/ElevaDiary
xcodebuild test -project ElevaDiary.xcodeproj -scheme ElevaDiary \
  -destination 'platform=iOS Simulator,name=iPhone 18 Pro'
```

`ElevaDiaryUITests` opens the app with a made-up diary (`TestDiary.swift`, only in debug builds), so it never touches a real one. `DIARY=demo`, `empty`, `new` or `failed` chooses which.

For pictures of every screen, in any language and text size, for reviews and for the store:

```sh
TEST_RUNNER_TOUR=en,pt,es:AccessibilityXL xcodebuild test … -only-testing:ElevaDiaryUITests/Tour
```

They are attachments of the test result.

## The app

| Folder | |
|---|---|
| `App` | Start, the tabs or side rail, which sheet is open (`Router`), reminders |
| `Design` | Colours, spaces, icons and shared controls |
| `Today`, `History`, `Entry`, `Settings`, `Onboarding`, `Sheets` | The screens |

- Layouts follow the size of the window (`WindowSize`), never the device: an iPhone Duo that unfolds gets the side rail and two panes, and keeps the open entry and what was typed.
- All sheets open through `Router.present(_:)`, one at a time.
- `EntryDraft` is what the form edits. It becomes an entry only when it is saved.

## ElevaCore

| Folder | |
|---|---|
| `Model` | Entries, settings, and how they are written in files |
| `Rules` | Days, streak, targets, reminders, the Summary's numbers, texts, dates and numbers in words |
| `Files` | Backup, CSV and JSON files, and the folder they are shared from |
| `Report` | The PDF: `Report` is what it says, `ReportPDF` is how it looks |
| `Storage` | `DiaryStore`, which the screens use, and `DiskStorage`, which saves it with SwiftData |
| `Resources` | The texts. Copies of `native/contract/strings`; a test fails if they differ |

After a change of the shared texts, copy them:

```sh
cp ../contract/strings/{en,es,pt}.json ElevaCore/Sources/ElevaCore/Resources/
```

## Known limit

Clear All Data deletes the database files. Deleting a single entry deletes its row, but SQLite may keep the text in an unused part of the file until it needs the space, and SwiftData has no setting to change that. The file is private to the app, encrypted by iOS with the phone's passcode, and never in a backup.
