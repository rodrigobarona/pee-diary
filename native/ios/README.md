# Eleva Diary for iPhone

- **`ElevaCore/`**: a Swift package with everything that is not a screen. No dependencies. It also builds for macOS, so its tests need no simulator.

## Tests

```sh
cd native/ios/ElevaCore
swift test
```

They read the shared files in [`native/contract`](../contract/README.md) and also check what those files cannot: storage, recovery after a failed read or save, that the diary is excluded from iCloud and computer backups, and the PDF.

To look at the sample reports:

```sh
REPORT_OUTPUT=/tmp/reports swift test --filter samples
```

## What is where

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
