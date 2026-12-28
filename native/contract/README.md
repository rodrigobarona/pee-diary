# Shared test files

What the diary must answer, recorded from the Expo app's own code. The Expo, Swift and Kotlin tests all read these files, so a difference in the rules they cover makes a test fail. What they do not cover is [listed below](#not-in-these-files). Nothing runs the tests automatically yet: run them before each merge.

| File | What it covers |
|---|---|
| `cases/shared.json` | Which entries are valid, backup files read and written, edits and their history, reminder times, goals, first day of the week, greetings, launch rules, number and hour formats |
| `cases/lisbon.json`, `azores.json`, `new-york.json` | Everything that depends on the local day: calendar days, streaks, export ranges, targets by day, the Summary's numbers, CSV, JSON and the PDF report's content. Same inputs, three time zones |
| `strings/*.json` | The app's texts. `en.android.json` lists the English texts that differ on Android |

The files are generated. Never edit them by hand. After a deliberate change in the Expo app, run `pnpm contract:update` and review the difference. The inputs are in `__tests__/native-contract/inputs.ts`; all diaries are made up.

## Reading them

- **Time zone:** use the file's `timeZone`, not the computer's. Every `now` is given.
- **Numbers:** `330.5` and `250` print as `330.5` and `250`, never `250.0`.
- **JSON output:** compare the values, not the text. Key order and spacing are free.
- **Dates and times in words:** compare after turning every kind of space (U+00A0, U+202F) into a normal one. Apple, Google and Node ship different versions of the same language data, so the comma in "Sunday, 29 March" and the spelling of a.m. may differ too.
- **`edits`:** `set` holds the new values; `clear` names the fields the user emptied. An edit that changes nothing is saved (`saved: true`) and adds no history record.
- **Backups read:** `imported` is what replaces the diary. `current` is what was there before, and stays where the file says nothing. The streak is worked out again, so it is not listed.
- **Backups written (`backupsToWrite`):** `null` is written, never left out: `goals.fluidTarget`, `streak.lastActiveDate`, and `from` and `to` in `goalHistory`. A file without them is refused on the other phone. The exception is `editHistory`, where a missing `from` or `to` means the field was empty. Swift leaves `null` out by default. An entry that a restore would refuse is left out.
- **CSV:** rows end with CR LF and the file starts with a byte order mark. Text starting with `=`, `+`, `-`, `@`, a tab or a carriage return gets an apostrophe first, so a spreadsheet does not run it. Text with a comma, a quote, CR or LF goes in quotes. Look for these as bytes or code points: in Swift, `"\r\n"` is one character and equals neither.
- **`strings`:** `{{name}}` is a placeholder. A key with both `one` and `other` and nothing else is a plural: `one` is for exactly 1, and 0 uses `other`. The standard rules for `pt` put 0 in `one`. Elsewhere `other` is an ordinary word, as in `fluid.other` and `leak.activities.other`.
- **`insights`:** each case uses the entries whose `timestamp` text is not before `from`. Averages divide by the days with a bathroom visit or a drink, so a day with only a leak does not count. A missing trend means there was nothing to compare with. Halves round up, as in `Math.round`.
- **`customRanges`:** the chosen start and end carry a time of day. Whole local days count, from the first millisecond to the last.
- **`weekStarts`** is only for the Expo app. The native apps take the first day of the week from the system.
- **Reports:** entries are in time order; entries at the same moment keep the order they have in the list.
- **Report `headers`** are in reading order of the two header rows, so the ones under a group (type, ml, drops…) come last. Rows are in column order.

## Not in these files

These rules need storage or a screen, so each native app tests them itself. The Expo code is the reference.

| Rule | Expo code |
|---|---|
| Nothing is written until the diary has been read | `lib/store/diary-storage.ts`, `diary-store.ts` |
| If reading fails, saving is blocked and the user can try again. Starting a new diary keeps the unreadable data as a recovery copy | the same |
| Entries saved by an older or damaged build are checked when the diary is read; the bad ones are set aside | `lib/store/persistence.ts` |
| A new entry that is not valid is refused and the form says so | `lib/store/diary-store.ts` |
| An import replaces everything or nothing | `lib/utils/backup.ts` |
| Clear All Data deletes entries, the target and its history, the streak, reminders and recovery copies, and turns "Open Add Menu on Launch" back on. It keeps the language, the finished welcome screens and the accepted terms | `lib/store/diary-store.ts` |
| Exported files and backup files are deleted at launch, before each new one and by Clear All Data | `lib/utils/export.ts` |
| The app's own copy of a backup file picked for import is deleted as soon as it has been read | `lib/utils/backup.ts` |

## The PDF report

`reports[].days` holds the words on the page, one item per local day. Each row has ten cells: time, drink, ml, void volume, leak drops, leak medium, leak full, urgency, pain, notes. How the native reports lay them out:

- **A4 landscape** (842 × 595 pt), 28 pt margins.
- A new page for each day. A day that does not fit continues on the next page, with the day's title and the table header repeated.
- **Nothing is ever cut.** A note wraps, and a note longer than a page carries on over the next one.
- The totals come once, after the day's last row, never on a page of their own. The page number and the disclaimer are on every page.
- Line breaks the user typed in a note are kept.
- Marks use one neutral colour. The report records; it does not rate.
- The iPhone report is tagged for screen readers: title, language and table. Android's PDF writer cannot do that; its text can still be read, searched and copied, and the CSV file has the same entries as a table.

### Different from the Expo report, on purpose

The words are the same. The layout differs here, so expect these when comparing pages:

| | Expo | Native |
|---|---|---|
| Paper | Landscape, from the print library's default of 612 × 792 pt | A4 landscape |
| "Page 2 of 5" | The second day | The second page |
| Title, page number, disclaimer | Once per day | On every page |
| Totals of a long day | May repeat on every page | Once, after the last row |
| Line breaks in notes | Shown as a space | Kept |
| Lines between the headings | Dark teal | White, so they also show on a grey printer |
| The rest of a note on the next page | – | The entry's time with "…", such as "11:00 …" |

### Known oddities, kept on purpose

Version 1 copies these. Changing them is a decision for the owner, for all apps at once.

1. A bathroom visit with "Any leakage? Yes" is marked in the **Drops** column, although the app never asked how much.
2. That visit is **not counted** in the day's number of leaks, which counts leak entries only. So a page can show a mark under Drops above "0 leaks".
3. **What caused a leak is missing.** The app asks for the activity (coughing, exercise…) and the CSV has it, but the report does not show it.
4. **Days without entries are left out**, and the report does not say which dates were chosen. The reader cannot tell a day with nothing logged from one that was not asked for.
