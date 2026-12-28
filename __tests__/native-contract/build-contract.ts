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
import { buildImportedState, parseBackupFile } from "@/lib/utils/backup-file";
import { addDaysToKey, isDayKey, parseDayKey, toDayKey } from "@/lib/utils/day";
import {
  filterEntriesByDateRange,
  formatToCSV,
  formatToJSON,
  generatePDFHTML,
  getDateRangePreset,
  type CSVLabels,
  type PDFTranslations,
} from "@/lib/utils/export";
import { getLaunchAction } from "@/lib/utils/launch";
import { getReminderTimes, reminderIdentifier } from "@/lib/utils/reminder-schedule";

import {
  BACKUP_FILES,
  DAY_ENTRIES,
  EDITS,
  ENTRY_SAMPLES,
  GOAL_STEPS,
  LAUNCH_STATES,
  REMINDER_SETTINGS,
  REPORTS,
  STREAKS,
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

// The labels the export screen passes (app/(formSheets)/export.tsx)
const FLUIDS = ["water", "coffee", "tea", "juice", "alcohol", "other"];
const record = (t: (key: string) => string, prefix: string, codes: string[]) =>
  Object.fromEntries(codes.map((code) => [code, t(`${prefix}.${code}`)]));

export const pdfLabels = (language: Language): PDFTranslations => {
  const t = translator(language);
  const plain = [
    "title", "generatedBy", "generatedOn", "page", "of", "time",
    "fluidIntake", "type", "ml", "voidVolume", "urineLeaks", "drops",
    "moderate", "full", "urgency", "pain", "notes", "dailyTotal", "withPain",
  ];
  return {
    ...record(t, "pdf", plain),
    voids: record(t, "pdf.voids", ["one", "other"]),
    leaks: record(t, "pdf.leaks", ["one", "other"]),
    disclaimer: t("disclaimer.text"),
    fluidTypes: record(t, "pdf.fluidTypes", FLUIDS),
    volumes: record(t, "pdf.volumes", ["small", "medium", "large"]),
  } as unknown as PDFTranslations;
};

const csvLabels = (language: Language): CSVLabels => {
  const t = translator(language);
  return {
    headers: [
      "id", "type", "timestamp", "date", "time", "volume", "volumeMl",
      "urgency", "hadLeak", "hadPain", "drinkType", "amountMl", "severity",
      "activity", "notes",
    ].map((key) => t(`csv.headers.${key}`)) as CSVLabels["headers"],
    yes: t("common.yes"),
    no: t("common.no"),
    values: {
      type: record(t, "csv.types", ["urination", "fluid", "leak"]),
      volume: record(t, "pdf.volumes", ["small", "medium", "large"]),
      drinkType: record(t, "fluid", FLUIDS),
      severity: record(t, "leak", ["drops", "moderate", "full"]),
      activity: record(t, "leak.activities", [
        "coughing", "sneezing", "laughing", "exercise", "lifting",
        "standing", "walking", "sleeping", "other",
      ]),
    },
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
  [...html.matchAll(new RegExp(`<${tag}([^>]*)>([\\s\\S]*?)</${tag}>`, "g"))].map(
    ([, attributes, text]) => ({
      text: unescapeHTML(text),
      marked: attributes.includes("has-mark"),
    })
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
        headers: cells(/<thead>([\s\S]*?)<\/thead>/.exec(page)![1], "th").map(
          (cell) => cell.text
        ),
        // Time, drink, ml, void volume, drops, medium, full, urgency, pain, notes
        rows: [...body.matchAll(/<tr[^>]*>([\s\S]*?)<\/tr>/g)].map(([, row]) =>
          cells(row, "td").map((cell) => cell.text)
        ),
        totals: {
          label: totals[0].text,
          fluids: totals[1].text,
          voids: totals[2].text,
          leaks: totals[3].text,
          pain: totals[4].text,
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

  const now = "2026-12-28T09:41:00.000Z";
  const csv = LANGUAGES.map((language) => ({
    language, labels: csvLabels(language), entries: DAY_ENTRIES,
    expected: formatToCSV(DAY_ENTRIES, csvLabels(language)),
  }));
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
          generatePDFHTML(entries, range, pdfLabels(language), language)
        ),
      };
    })
  );

  return { timeZone, days, streaks, presets, goals, csv, json, reports };
}

export function buildSharedContract(
  setDevice: (settings: DeviceSettings) => void
): Record<string, unknown> {
  const entries = ENTRY_SAMPLES.map(({ name, value }) => ({
    name, value, valid: isValidEntry(value),
  }));

  const backups = BACKUP_FILES.map(({ name, text }) => {
    const parsed = parseBackupFile(text);
    if (!parsed.ok) return { name, text, expected: { ok: false, error: parsed.error } };
    const current = {
      goals: { fluidTarget: 1234 }, goalHistory: [], language: "pt" as const,
    };
    const { streak: _streak, ...imported } = buildImportedState(parsed.backup, current);
    return {
      name, text, current,
      expected: { ok: true, skippedEntries: parsed.skippedEntries, imported },
    };
  });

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

  const goalValues = [1500, 0, -5, null, "1500", 250.5, undefined].map((fluidTarget) => ({
    stored: { fluidTarget: fluidTarget ?? null, voidTarget: 7 },
    expected: sanitizeGoals({ fluidTarget, voidTarget: 7 }),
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

  return { entries, backups, edits, reminders, goalValues, launch, formats };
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
