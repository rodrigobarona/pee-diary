# Shared test files

What the diary must answer, recorded from the Expo app's own code. The Expo, Swift and Kotlin tests all read these files, so the apps cannot drift apart without a test failing.

| File | What it covers |
|---|---|
| `cases/shared.json` | Which entries are valid, backup files, edits and their history, reminder times, goals, launch rules, number and hour formats |
| `cases/lisbon.json`, `azores.json`, `new-york.json` | Everything that depends on the local day: calendar days, streaks, export ranges, targets by day, CSV, JSON and the PDF report's content. Same inputs, three time zones |
| `strings/*.json` | The app's texts. `en.android.json` lists the English texts that differ on Android |

The files are generated. Never edit them by hand. After a deliberate change in the Expo app, run `pnpm contract:update` and review the difference. The inputs are in `__tests__/native-contract/inputs.ts`; all diaries are made up.

## Reading them

- **Time zone:** use the file's `timeZone`, not the computer's. Every `now` is given.
- **Numbers:** `330.5` and `250` print as `330.5` and `250`, never `250.0`.
- **JSON output:** compare the values, not the text. Key order and spacing are free.
- **Dates and times in words:** compare after turning every kind of space (U+00A0, U+202F) into a normal one. Apple, Google and Node ship different versions of the same language data.
- **`edits`:** `set` holds the new values; `clear` names the fields the user emptied. A missing `from` or `to` means the field was empty.
- **Backups:** `imported` is what replaces the diary. `current` is what was there before, and stays where the file says nothing. The streak is worked out again, so it is not listed.

## The PDF report

`reports[].days` holds the words on the page, one item per local day. Each row has ten cells: time, drink, ml, void volume, leak drops, leak medium, leak full, urgency, pain, notes. How the native reports lay them out:

- **A4 landscape** (842 × 595 pt), 28 pt margins. The Expo report asks for landscape, but its paper size depends on the phone.
- A new page for each day. A day that does not fit continues on the next page, with the day's title and the table header repeated.
- **Nothing is ever cut.** A note wraps, and a note longer than a page carries on over the next one.
- The totals come once, after the day's last row. The page number and the disclaimer are on every page.
- Marks use one neutral colour. The report records; it does not rate.

### Known oddities, kept on purpose

Version 1 copies these. Changing them is a decision for the owner, for all apps at once.

1. A bathroom visit with "Any leakage? Yes" is marked in the **Drops** column, although the app never asked how much.
2. That visit is **not counted** in the day's number of leaks, which counts leak entries only.

One difference is deliberate: the Expo report numbers days ("Page 2 of 5" is the second day). The native reports number real pages.
