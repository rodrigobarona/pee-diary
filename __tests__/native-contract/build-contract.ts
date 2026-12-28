/**
 * Records what this app answers for a fixed set of inputs, as JSON files in
 * native/contract. The Swift and Kotlin apps are tested against the same
 * files, so the three apps cannot disagree without a test failing.
 *
 * Every answer comes from the app's own code (lib/), never from a value
 * typed here. Run `pnpm contract:update` after a deliberate change of
 * behaviour; without it the tests only compare.
 */
import { refreshDeviceFormat, intlLocale, numberFormatters, formatHourRange, updateLocale } from "@/lib/i18n";
import {
  calculateStreak,
  sanitizeGoals,
  useDiaryStore,
} from "@/lib/store/diary-store";
import { isValidEntry, sanitizeReminderSettings } from "@/lib/store/persistence";
import type { DiaryEntry } from "@/lib/store/types";
import { resolveWeekStartsOn } from "@/lib/i18n/device-format";
import { exportBackupFile } from "@/lib/utils/backup";
import { buildImportedState, parseBackupFile } from "@/lib/utils/backup-file";
import { addDaysToKey, groupByDay, isDayKey, parseDayKey, toDayKey } from "@/lib/utils/day";
import {
  filterEntriesByDateRange,
  formatToCSV,
  formatToJSON,
  generatePDFHTML,
  getDateRangePreset,
} from "@/lib/utils/export";
import { csvLabels, pdfLabels } from "@/lib/utils/export-labels";
import { greetingAt, periodStats, totalsOfDays, weeklyAverages } from "@/lib/utils/insights";
import { getLaunchAction } from "@/lib/utils/launch";
import { getReminderTimes, reminderIdentifier } from "@/lib/utils/reminder-schedule";

import {
  BACKUP_FILES,
  BACKUPS_TO_WRITE,
  CSV_NOTES,
  CUSTOM_RANGES,
  DAY_ENTRIES,
  EDITS,
  ENTRY_SAMPLES,
  GOAL_STEPS,
  INSIGHTS,
  INSIGHT_ENTRIES,
  INSIGHT_GOALS,
  LAUNCH_STATES,
  RANGE_ENTRIES,
  REMINDER_SETTINGS,
  REPORTS,
  STREAKS,
  WEEK_STARTS,
} from "./inputs";

// The app has no Node types: name the little this file needs
declare const __dirname: string;
// eslint-disable-next-line @typescript-eslint/no-require-imports
const fs = require("node:fs") as {
  readFileSync(file: string, encoding: "utf8"): string;
  writeFileSync(file: string, text: string): void;
  mkdirSync(directory: string, options: { recursive: boolean }): void;
};
// eslint-disable-next-line @typescript-eslint/no-require-imports
const path = require("node:path") as {
  join(...parts: string[]): string;
  dirname(file: string): string;
};

export const CONTRACT_DIR = path.join(__dirname, "../../native/contract");
const LOCALES_DIR = path.join(__dirname, "../../lib/i18n/locales");
const LANGUAGES = ["en", "es", "pt"] as const;
type Language = (typeof LANGUAGES)[number];

type Strings = { [key: string]: string | Strings };

const readStrings = (language: string): Strings =>
  JSON.parse(fs.readFileSync(path.join(LOCALES_DIR, `${language}.json`), "utf8"));

const translator = (language: Language) => {
  const strings = readStrings(language);
  return (key: string): string => {
    const value = key
      .split(".")
      .reduce<string | Strings | undefined>(
        (node, part) => (typeof node === "object" ? node[part] : undefined),
        strings
      );
    if (typeof value !== "string") throw new Error(`No text ${language}:${key}`);
    return value;
  };
};

const unescapeHTML = (value: string) =>
  value
    .replace(/<br\/>/g, " ")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&amp;/g, "&");

const cells = (html: string, tag: "td" | "th") =>
  [...html.matchAll(new RegExp(`<${tag}[^>]*>([\\s\\S]*?)</${tag}>`, "g"))].map(
    ([, text]) => unescapeHTML(text)
  );

/** What the report says, day by day, read back from the HTML it prints. */
function reportContent(html: string) {
  return html
    .split('<div class="day-page')
    .slice(1)
    .map((page) => {
      const pick = (pattern: RegExp) => {
        const match = pattern.exec(page);
        if (!match) throw new Error(`Report without ${pattern}`);
        return unescapeHTML(match[1].trim());
      };
      const body = /<tbody>([\s\S]*?)<\/tbody>/.exec(page)![1];
      const totals = cells(/<tfoot>([\s\S]*?)<\/tfoot>/.exec(page)![1], "td");
      return {
        title: pick(/<h2>([\s\S]*?)<\/h2>/),
        date: pick(/<div class="day-date">([\s\S]*?)<\/div>/),
        headers: cells(/<thead>([\s\S]*?)<\/thead>/.exec(page)![1], "th"),
        // Time, drink, ml, void volume, drops, medium, full, urgency, pain, notes
        rows: [...body.matchAll(/<tr[^>]*>([\s\S]*?)<\/tr>/g)].map(([, row]) =>
          cells(row, "td")
        ),
        totals: {
          label: totals[0],
          fluids: totals[1],
          voids: totals[2],
          leaks: totals[3],
          pain: totals[4],
        },
        disclaimer: pick(/<div class="page-disclaimer">([\s\S]*?)<\/div>/),
      };
    });
}

// The device settings the app reads, set by the mock in the test files
export interface DeviceSettings {
  regionCode: string | null;
  uses24hourClock: boolean | null;
  firstWeekday: number | null;
}

export function buildZoneContract(
  timeZone: string,
  setDevice: (settings: DeviceSettings) => void
): Record<string, unknown> {
  const at = (iso: string) => new Date(iso);
  const iso = (date: Date) => date.toISOString();
  const withNow = <T,>(now: string, run: () => T): T => {
    jest.useFakeTimers({ now: at(now) });
    try {
      return run();
    } finally {
      jest.useRealTimers();
    }
  };

  const instants = [
    "2026-03-28T23:59:59.999Z", "2026-03-29T00:30:00.000Z",
    "2026-03-29T01:30:00.000Z", "2026-10-25T00:30:00.000Z",
    "2026-10-25T01:30:00.000Z", "2026-11-11T00:30:00.000Z",
    "2026-12-31T23:30:00.000Z", "2027-01-01T04:59:59.000Z",
    "2028-02-29T12:00:00.000Z",
  ];
  const days = {
    dayOf: instants.map((instant) => ({ instant, day: toDayKey(instant) })),
    startOf: ["2026-03-29", "2026-10-25", "2026-12-28", "2028-02-29"].map(
      (day) => ({ day, instant: iso(parseDayKey(day)) })
    ),
    add: [
      ["2026-03-28", 1], ["2026-03-29", 1], ["2026-10-25", 1],
      ["2026-10-26", -1], ["2026-12-31", 1], ["2028-02-28", 1],
      ["2026-03-01", -1], ["2026-12-28", -29],
    ].map(([day, amount]) => ({
      day, amount, result: addDaysToKey(day as string, amount as number),
    })),
    valid: ["2026-12-28", "2026-02-29", "2028-02-29", "2026-13-01", "2026-1-1", "26-01-01", ""].map(
      (text) => ({ text, valid: isDayKey(text) })
    ),
  };

  const streaks = STREAKS.map(({ name, now, timestamps }) => ({
    name, now, timestamps,
    expected: calculateStreak(timestamps.map((timestamp) => ({ timestamp })), at(now)),
  }));

  const presets = ["2026-12-28T14:00:00.000Z", "2026-03-31T22:30:00.000Z"].flatMap((now) =>
    (["last7days", "last30days", "thisMonth", "allTime"] as const).map((preset) =>
      withNow(now, () => {
        const range = getDateRangePreset(preset, DAY_ENTRIES);
        return {
          now, preset, start: iso(range.start), end: iso(range.end),
          entryIds: filterEntriesByDateRange(DAY_ENTRIES, range.start, range.end).map((e) => e.id),
        };
      })
    )
  );

  // Dates the user picks in the calendar keep the time of day they had
  const customRanges = CUSTOM_RANGES.map(({ start, end }) => ({
    start, end,
    entryIds: filterEntriesByDateRange(RANGE_ENTRIES, at(start), at(end)).map((e) => e.id),
  }));

  const goals = GOAL_STEPS.map(({ name, steps, days: askedDays }) => {
    useDiaryStore.setState({ goals: { fluidTarget: null }, goalHistory: [] });
    for (const step of steps) {
      withNow(step.now, () =>
        useDiaryStore.getState().updateGoals({ fluidTarget: step.fluidTarget })
      );
    }
    const state = useDiaryStore.getState();
    return {
      name, steps,
      expected: { goals: state.goals, goalHistory: state.goalHistory },
      onDay: askedDays.map((day) => ({
        day, fluidTarget: state.getGoalsForDate(day).fluidTarget,
      })),
    };
  });

  useDiaryStore.setState({ goals: { fluidTarget: 2000 }, goalHistory: INSIGHT_GOALS });
  const targetOfDay = (day: string) => useDiaryStore.getState().getGoalsForDate(day).fluidTarget;
  const insights = {
    entries: INSIGHT_ENTRIES, goals: { fluidTarget: 2000 }, goalHistory: INSIGHT_GOALS,
    cases: INSIGHTS.map(({ name, today, from }) => {
      const byDay = groupByDay(INSIGHT_ENTRIES.filter((entry) => entry.timestamp >= from));
      const stats = (count: number) =>
        periodStats(
          totalsOfDays(byDay, today, count),
          totalsOfDays(byDay, addDaysToKey(today, -count), count),
          targetOfDay
        );
      return {
        name, today, from,
        week: { days: totalsOfDays(byDay, today, 7).map(({ date: _date, ...day }) => day), stats: stats(7) },
        month: {
          stats: stats(30),
          weeks: [0, 1, 6].map((weekStartsOn) => ({
            weekStartsOn,
            weeks: weeklyAverages(totalsOfDays(byDay, today, 30), weekStartsOn).map(
              ({ weekStart, weekEnd, ...week }) => ({
                first: toDayKey(weekStart), last: toDayKey(weekEnd), ...week,
              })
            ),
          })),
        },
      };
    }),
  };

  const now = "2026-12-28T09:41:00.000Z";
  const writeCSV = (language: Language, entries: DiaryEntry[]) => ({
    language, labels: csvLabels(translator(language)), entries,
    expected: formatToCSV(entries, csvLabels(translator(language))),
  });
  const csv = [
    ...LANGUAGES.map((language) => writeCSV(language, DAY_ENTRIES)),
    writeCSV("en", CSV_NOTES),
  ];
  const json = {
    now, entries: DAY_ENTRIES,
    expected: withNow(now, () => JSON.parse(formatToJSON(DAY_ENTRIES))),
  };

  const reports = REPORTS.flatMap(({ name, entries, variants }) =>
    variants.map(({ language, device }) => {
      setDevice(device);
      refreshDeviceFormat();
      const times = entries.map((entry) => at(entry.timestamp).getTime());
      const range = {
        start: new Date(Math.min(...times)), end: new Date(Math.max(...times)),
      };
      return {
        name, language, device, locale: intlLocale(language), entries,
        days: reportContent(
          generatePDFHTML(entries, range, pdfLabels(translator(language)), language)
        ),
      };
    })
  );

  return {
    timeZone, days, streaks, presets,
    customRanges: { entries: RANGE_ENTRIES, cases: customRanges },
    goals, insights, csv, json, reports,
  };
}

export async function buildSharedContract(
  setDevice: (settings: DeviceSettings) => void,
  // The text of the file the app last wrote, from the mock in the test file
  lastWrittenFile: () => string
): Promise<Record<string, unknown>> {
  const entries = ENTRY_SAMPLES.map(({ name, value }) => ({
    name, value, valid: isValidEntry(value),
  }));

  const backups = BACKUP_FILES.map(({ name, text }) => {
    const parsed = parseBackupFile(text);
    if (!parsed.ok) return { name, text, expected: { ok: false, error: parsed.error } };
    const current = {
      goals: { fluidTarget: 1234 },
      goalHistory: [
        {
          changedAt: "2026-01-01T10:00:00.000Z", goals: { fluidTarget: 1234 },
          changes: { fluidTarget: { from: null, to: 1234 } },
        },
      ],
      language: "pt" as const,
    };
    const { streak: _streak, ...imported } = buildImportedState(parsed.backup, current);
    return {
      name, text, current,
      expected: { ok: true, skippedEntries: parsed.skippedEntries, imported },
    };
  });

  const backupsToWrite = [];
  for (const { name, state } of BACKUPS_TO_WRITE) {
    const now = "2026-12-28T09:41:00.000Z";
    useDiaryStore.setState(state);
    jest.useFakeTimers({ now: new Date(now) });
    const { success } = await exportBackupFile();
    jest.useRealTimers();
    if (!success) throw new Error(`Backup not written: ${name}`);
    backupsToWrite.push({ name, now, state, expected: JSON.parse(lastWrittenFile()) });
  }

  const edits = EDITS.map(({ name, entry, now, set, clear }) => {
    useDiaryStore.setState({ entries: [entry as DiaryEntry] });
    jest.useFakeTimers({ now: new Date(now) });
    const saved = useDiaryStore.getState().updateEntry(entry.id, {
      ...set,
      ...Object.fromEntries(clear.map((key) => [key, undefined])),
    });
    jest.useRealTimers();
    return {
      name, entry, now, set, clear,
      expected: { saved, entry: useDiaryStore.getState().entries[0] },
    };
  });

  const reminders = REMINDER_SETTINGS.map((stored) => {
    const settings = sanitizeReminderSettings(stored);
    const times = getReminderTimes(settings);
    return {
      stored, settings,
      expected: times.map((time) => ({ ...time, id: reminderIdentifier(time) })),
    };
  });

  const goalValues = [
    ...[1500, 0, -5, null, "1500", 250.5].map((fluidTarget) => ({ fluidTarget, voidTarget: 7 })),
    { voidTarget: 7 },
    {},
    null,
  ].map((stored) => ({ stored, expected: sanitizeGoals(stored) }));

  // 0 = Sunday, 1 = Monday, 6 = Saturday
  const weekStarts = WEEK_STARTS.map(({ firstWeekday, regionCode }) => ({
    firstWeekday, regionCode, expected: resolveWeekStartsOn(firstWeekday, regionCode),
  }));

  const greetings = LANGUAGES.map((language) => ({
    language,
    byHour: Array.from({ length: 24 }, (_, hour) => greetingAt(hour, language)),
  }));

  const currentTerms = "2026-11-11";
  const launch = {
    currentTerms,
    cases: LAUNCH_STATES.map((state) => ({
      state, expected: getLaunchAction(state, currentTerms),
    })),
  };

  const formats = LANGUAGES.flatMap((language) =>
    [true, false].map((uses24hourClock) => {
      setDevice({ regionCode: "GB", uses24hourClock, firstWeekday: 2 });
      refreshDeviceFormat();
      updateLocale(language);
      return {
        language, locale: intlLocale(language), uses24hourClock,
        numbers: [0, 250, 250.5, 1504, 9999, 10000, 1234567].map((value) => ({
          value, text: numberFormatters.decimal.format(value),
        })),
        hourRanges: [[0, 5], [5, 12], [12, 17], [17, 21], [21, 24]].map(([start, end]) => ({
          start, end, text: formatHourRange(start, end),
        })),
      };
    })
  );

  return {
    entries, backups, backupsToWrite, edits, reminders, goalValues, weekStarts, greetings, launch, formats,
  };
}

/** The app's texts, for the native apps' own string files. */
export function buildStrings(): Record<string, unknown> {
  return Object.fromEntries(
    ["en", "en.android", "es", "pt"].map((name) => [name, readStrings(name)])
  );
}

const UPDATE = process.env.UPDATE_CONTRACT === "1";

/** Compares with the recorded file, or records it again when updating. */
export function expectContractFile(file: string, value: unknown) {
  const target = path.join(CONTRACT_DIR, file);
  const text = `${JSON.stringify(value, null, 2)}\n`;
  if (UPDATE) {
    fs.mkdirSync(path.dirname(target), { recursive: true });
    fs.writeFileSync(target, text);
    return;
  }
  // Values, not text: readable differences when something changed
  expect(JSON.parse(text)).toEqual(JSON.parse(fs.readFileSync(target, "utf8")));
}
