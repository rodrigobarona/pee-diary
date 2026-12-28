/** The inputs of the shared test files. Made-up diaries only. */
import type { DiaryEntry } from "@/lib/store/types";

import type { DeviceSettings } from "./build-contract";

const id = (n: number) => `00000000-0000-4000-8000-${String(n).padStart(12, "0")}`;

const urination = (n: number, timestamp: string, extra: object = {}) =>
  ({
    id: id(n), timestamp, createdAt: timestamp, type: "urination",
    volume: "medium", urgency: 2, hadLeak: false, hadPain: false, ...extra,
  }) as DiaryEntry;
const fluid = (n: number, timestamp: string, extra: object = {}) =>
  ({
    id: id(n), timestamp, createdAt: timestamp, type: "fluid",
    drinkType: "water", amount: 250, ...extra,
  }) as DiaryEntry;
const leak = (n: number, timestamp: string, extra: object = {}) =>
  ({
    id: id(n), timestamp, createdAt: timestamp, type: "leak",
    severity: "drops", urgency: 3, ...extra,
  }) as DiaryEntry;

/** Every kind of entry and every awkward note, around several midnights. */
export const DAY_ENTRIES: DiaryEntry[] = [
  urination(1, "2026-12-28T07:10:00.000Z", { volume: "large", volumeMl: 420, notes: "Measured with the jug" }),
  fluid(2, "2026-12-28T08:15:00.000Z", { drinkType: "coffee", amount: 150 }),
  leak(3, "2026-12-27T23:30:00.000Z", { severity: "moderate", activity: "coughing", notes: "Constipação, à noite" }),
  urination(4, "2026-12-28T00:20:00.000Z", { volume: "small", urgency: 5, hadLeak: true, hadPain: true }),
  fluid(5, "2026-12-01T00:15:00.000Z", { drinkType: "alcohol", amount: 330.5, notes: "=SUM(A1:A2)" }),
  fluid(6, "2026-11-30T12:00:00.000Z", { drinkType: "other", notes: 'Said "less than <200 ml", & went on\nsecond line' }),
  leak(7, "2026-10-25T00:30:00.000Z", { severity: "full", urgency: 4 }),
  leak(8, "2026-03-29T01:30:00.000Z", { activity: "exercise", notes: "-5 today" }),
  urination(9, "2026-03-29T00:59:59.999Z", { volumeMl: 90.25, urgency: 1 }),
];

export const STREAKS = [
  { name: "empty diary", now: "2026-12-28T12:00:00.000Z", timestamps: [] },
  { name: "today only", now: "2026-12-28T12:00:00.000Z", timestamps: ["2026-12-28T10:00:00.000Z"] },
  { name: "yesterday still counts", now: "2026-12-28T12:00:00.000Z", timestamps: ["2026-12-27T10:00:00.000Z", "2026-12-26T10:00:00.000Z"] },
  { name: "broken two days ago", now: "2026-12-28T12:00:00.000Z", timestamps: ["2026-12-26T10:00:00.000Z", "2026-12-25T10:00:00.000Z"] },
  { name: "a gap ends it", now: "2026-12-28T12:00:00.000Z", timestamps: ["2026-12-28T10:00:00.000Z", "2026-12-27T10:00:00.000Z", "2026-12-25T10:00:00.000Z"] },
  { name: "several entries a day, out of order", now: "2026-12-28T12:00:00.000Z", timestamps: ["2026-12-27T09:00:00.000Z", "2026-12-28T10:00:00.000Z", "2026-12-27T20:00:00.000Z", "2026-12-26T10:00:00.000Z"] },
  { name: "around midnight", now: "2026-12-28T00:30:00.000Z", timestamps: ["2026-12-28T00:10:00.000Z", "2026-12-26T23:50:00.000Z", "2026-12-26T00:30:00.000Z"] },
  { name: "across the spring clock change", now: "2026-03-30T12:00:00.000Z", timestamps: ["2026-03-30T00:30:00.000Z", "2026-03-29T00:30:00.000Z", "2026-03-28T00:30:00.000Z", "2026-03-27T12:00:00.000Z"] },
  { name: "across the autumn clock change", now: "2026-10-26T12:00:00.000Z", timestamps: ["2026-10-26T00:30:00.000Z", "2026-10-25T00:30:00.000Z", "2026-10-24T12:00:00.000Z"] },
  { name: "across new year", now: "2027-01-01T12:00:00.000Z", timestamps: ["2027-01-01T08:00:00.000Z", "2026-12-31T08:00:00.000Z"] },
  { name: "an entry in the future", now: "2026-12-28T12:00:00.000Z", timestamps: ["2026-12-30T10:00:00.000Z", "2026-12-28T10:00:00.000Z"] },
];

export const GOAL_STEPS = [
  { name: "never set", steps: [], days: ["2026-12-28"] },
  {
    name: "set, changed, set to the same, removed",
    steps: [
      { now: "2026-12-01T10:00:00.000Z", fluidTarget: 1500 },
      { now: "2026-12-10T23:30:00.000Z", fluidTarget: 1750 },
      { now: "2026-12-11T10:00:00.000Z", fluidTarget: 1750 },
      { now: "2026-12-20T10:00:00.000Z", fluidTarget: null },
    ],
    days: ["2026-11-30", "2026-12-01", "2026-12-10", "2026-12-11", "2026-12-19", "2026-12-20", "2026-12-28"],
  },
];

const valid = {
  urination: urination(20, "2026-12-28T07:10:00.000Z"),
  fluid: fluid(21, "2026-12-28T07:10:00.000Z"),
  leak: leak(22, "2026-12-28T07:10:00.000Z"),
};
const without = (entry: object, key: string) =>
  Object.fromEntries(Object.entries(entry).filter(([name]) => name !== key));

export const ENTRY_SAMPLES: { name: string; value: unknown }[] = [
  { name: "bathroom visit", value: valid.urination },
  { name: "drink", value: valid.fluid },
  { name: "leak", value: valid.leak },
  { name: "no createdAt", value: without(valid.leak, "createdAt") },
  { name: "empty id", value: { ...valid.fluid, id: "" } },
  { name: "unknown extra field", value: { ...valid.fluid, colour: "blue" } },
  ...["id", "timestamp", "type", "volume", "urgency", "hadLeak", "hadPain"].map((key) => ({
    name: `bathroom visit without ${key}`, value: without(valid.urination, key),
  })),
  ...["drinkType", "amount"].map((key) => ({ name: `drink without ${key}`, value: without(valid.fluid, key) })),
  ...["severity", "urgency"].map((key) => ({ name: `leak without ${key}`, value: without(valid.leak, key) })),
  ...[0, -1, 0.5, "250", null].map((amount) => ({ name: `amount ${JSON.stringify(amount)}`, value: { ...valid.fluid, amount } })),
  ...[0, 250.5, null].map((volumeMl) => ({ name: `volumeMl ${volumeMl}`, value: { ...valid.urination, volumeMl } })),
  ...[0, 1, 5, 6, 2.5, "3"].map((urgency) => ({ name: `urgency ${JSON.stringify(urgency)}`, value: { ...valid.leak, urgency } })),
  ...["huge", ""].map((volume) => ({ name: `volume "${volume}"`, value: { ...valid.urination, volume } })),
  { name: "unknown drink", value: { ...valid.fluid, drinkType: "soup" } },
  { name: "unknown leak amount", value: { ...valid.leak, severity: "flood" } },
  { name: "unknown activity", value: { ...valid.leak, activity: "dancing" } },
  { name: "null activity", value: { ...valid.leak, activity: null } },
  { name: "unknown type", value: { ...valid.leak, type: "sleep" } },
  { name: "null notes", value: { ...valid.fluid, notes: null } },
  { name: "text instead of yes or no", value: { ...valid.urination, hadLeak: "no" } },
  ...[
    "2026-12-28T07:10:00Z", "2026-12-28T07:10Z", "2026-12-28T07:10:00.123456Z",
    "2026-12-28T07:10:00+01:00", "2026-12-28T07:10:00", "2026-12-28", "2026-02-29T07:10:00Z",
    "2028-02-29T07:10:00Z", "2026-12-28T24:00:00Z", "2026-12-28 07:10:00Z", "yesterday", "",
  ].map((timestamp) => ({ name: `time "${timestamp}"`, value: { ...valid.fluid, timestamp } })),
  { name: "edit history", value: { ...valid.fluid, editHistory: [{ editedAt: "2026-12-28T08:00:00.000Z", changes: { amount: { from: 200, to: 250 }, notes: { to: "added" } } }] } },
  { name: "edit history with a bad date", value: { ...valid.fluid, editHistory: [{ editedAt: "today", changes: {} }] } },
  { name: "edit history without changes", value: { ...valid.fluid, editHistory: [{ editedAt: "2026-12-28T08:00:00.000Z" }] } },
  { name: "edit history that is not a list", value: { ...valid.fluid, editHistory: {} } },
  { name: "null", value: null },
  { name: "a list", value: [] },
  { name: "a number", value: 7 },
];

const backup = (extra: object = {}) =>
  JSON.stringify({
    version: 1, entries: [valid.urination, valid.fluid, valid.leak],
    goals: { fluidTarget: 1750 }, goalHistory: [], language: "en",
    streak: { currentStreak: 1, lastActiveDate: "2026-12-28" },
    exportedAt: "2026-12-28T09:41:00.000Z", ...extra,
  });

export const BACKUP_FILES: { name: string; text: string }[] = [
  { name: "complete", text: backup() },
  { name: "empty diary", text: backup({ entries: [] }) },
  { name: "entries only", text: JSON.stringify({ version: 1, entries: [valid.fluid] }) },
  { name: "old visit target", text: backup({
    goals: { fluidTarget: 2000, voidTarget: 7 },
    goalHistory: [
      { changedAt: "2026-01-02T10:00:00.000Z", goals: { fluidTarget: 2000, voidTarget: 8 }, changes: { voidTarget: { from: 7, to: 8 } } },
      { changedAt: "2026-01-03T10:00:00.000Z", goals: { fluidTarget: 2000, voidTarget: 7 }, changes: { fluidTarget: { from: null, to: 2000 } } },
    ],
  }) },
  { name: "one damaged entry", text: backup({ entries: [valid.fluid, { ...valid.leak, severity: "flood" }] }) },
  { name: "the same id twice", text: backup({ entries: [valid.fluid, { ...valid.fluid, amount: 1 }] }) },
  { name: "only damaged entries", text: backup({ entries: [{ id: 1 }] }) },
  { name: "unknown fields", text: backup({ mood: "good", entries: [{ ...valid.fluid, colour: "blue" }] }) },
  { name: "edit history kept", text: backup({ entries: [{ ...valid.fluid, editHistory: [{ editedAt: "2026-12-28T08:00:00.000Z", changes: { amount: { from: 200, to: 250 }, notes: { from: "x" } } }] }] }) },
  { name: "newer version", text: backup({ version: 2 }) },
  { name: "version 0", text: backup({ version: 0 }) },
  { name: "version as text", text: backup({ version: "1" }) },
  { name: "version 1.5", text: backup({ version: 1.5 }) },
  { name: "no version", text: JSON.stringify({ entries: [] }) },
  { name: "no entries field", text: JSON.stringify({ version: 1 }) },
  { name: "entries not a list", text: backup({ entries: {} }) },
  { name: "negative target", text: backup({ goals: { fluidTarget: -1 } }) },
  { name: "target removed", text: backup({ goals: { fluidTarget: null } }) },
  { name: "unknown language", text: backup({ language: "fr" }) },
  { name: "negative streak", text: backup({ streak: { currentStreak: -1, lastActiveDate: null } }) },
  { name: "bad goal history", text: backup({ goalHistory: [{ changedAt: "never" }] }) },
  { name: "null goals", text: backup({ goals: null }) },
  { name: "a list", text: "[]" },
  { name: "null", text: "null" },
  { name: "empty file", text: "" },
  { name: "cut short", text: backup().slice(0, 200) },
  { name: "not JSON", text: "id,type\n1,fluid" },
];

export const EDITS: {
  name: string; entry: DiaryEntry; now: string;
  set: Record<string, unknown>; clear: string[];
}[] = [
  { name: "nothing changed", entry: valid.fluid, now: "2026-12-28T10:00:00.000Z", set: { amount: 250, drinkType: "water" }, clear: [] },
  { name: "amount and drink", entry: valid.fluid, now: "2026-12-28T10:00:00.000Z", set: { amount: 300, drinkType: "tea" }, clear: [] },
  { name: "a note added", entry: valid.fluid, now: "2026-12-28T10:00:00.000Z", set: { notes: "with lemon" }, clear: [] },
  { name: "a note removed", entry: { ...valid.fluid, notes: "with lemon" } as DiaryEntry, now: "2026-12-28T10:00:00.000Z", set: {}, clear: ["notes"] },
  { name: "clearing what was empty", entry: valid.fluid, now: "2026-12-28T10:00:00.000Z", set: {}, clear: ["notes"] },
  { name: "a second edit", entry: { ...valid.fluid, editHistory: [{ editedAt: "2026-12-28T08:00:00.000Z", changes: { amount: { from: 200, to: 250 } } }] } as DiaryEntry, now: "2026-12-28T10:00:00.000Z", set: { amount: 100 }, clear: [] },
  { name: "refused: no amount", entry: valid.fluid, now: "2026-12-28T10:00:00.000Z", set: { amount: 0 }, clear: [] },
  { name: "exact volume removed", entry: urination(23, "2026-12-28T07:10:00.000Z", { volumeMl: 300 }), now: "2026-12-28T10:00:00.000Z", set: { volume: "small" }, clear: ["volumeMl"] },
  { name: "another time", entry: valid.leak, now: "2026-12-28T10:00:00.000Z", set: { timestamp: "2026-12-27T07:10:00.000Z", activity: "lifting" }, clear: [] },
];

const reminder = (extra: object = {}) => ({
  enabled: true, intervalHours: 3, quietHoursEnabled: true,
  quietHoursStart: "22:00", quietHoursEnd: "07:00", ...extra,
});
export const REMINDER_SETTINGS: unknown[] = [
  null, {}, reminder(), reminder({ enabled: false }),
  ...[1, 2, 4, 6, 24, 0, 25, 2.5].map((intervalHours) => reminder({ intervalHours })),
  reminder({ quietHoursEnabled: false }),
  reminder({ quietHoursStart: "12:00", quietHoursEnd: "15:00" }),
  reminder({ quietHoursStart: "09:00", quietHoursEnd: "09:00" }),
  reminder({ quietHoursStart: "00:00", quietHoursEnd: "23:59" }),
  reminder({ quietHoursStart: "24:00", quietHoursEnd: "7:00" }),
];

export const LAUNCH_STATES = [true, false].flatMap((hasCompletedOnboarding) =>
  ["2026-11-11", "2026-01-01", null].flatMap((termsAcceptedVersion) =>
    [true, false].map((openAddMenuOnLaunch) => ({
      hasCompletedOnboarding, termsAcceptedVersion, openAddMenuOnLaunch,
    }))
  )
);

// A long day that cannot fit on one page, and a note longer than a page
const pad = (n: number) => String(n).padStart(2, "0");
const BUSY_DAY: DiaryEntry[] = Array.from({ length: 64 }, (_, i) => {
  const time = `2026-12-20T${pad(6 + Math.floor(i / 4))}:${pad((i % 4) * 15)}:00.000Z`;
  if (i % 4 === 0) return urination(100 + i, time, { urgency: 1 + ((i / 4) % 5), hadPain: i % 8 === 0 });
  if (i % 4 === 3) return leak(100 + i, time, { severity: ["drops", "moderate", "full"][i % 3], activity: "walking" });
  return fluid(100 + i, time, { drinkType: ["water", "coffee", "tea", "juice"][i % 4], amount: 50 * (1 + (i % 6)) });
});
const LONG_NOTE = Array.from({ length: 60 }, (_, i) =>
  `${i + 1}. Voltei a acordar durante a noite e registei tudo no diário.`).join(" ");

const device = (regionCode: string, uses24hourClock: boolean): DeviceSettings => ({
  regionCode, uses24hourClock, firstWeekday: 2,
});

export const REPORTS: {
  name: string;
  entries: DiaryEntry[];
  variants: { language: "en" | "es" | "pt"; device: DeviceSettings }[];
}[] = [
  {
    name: "every kind of entry", entries: DAY_ENTRIES,
    variants: [
      { language: "en", device: device("GB", true) },
      { language: "en", device: device("US", false) },
      { language: "pt", device: device("PT", true) },
      { language: "es", device: device("ES", true) },
    ],
  },
  { name: "a day longer than a page", entries: BUSY_DAY, variants: [{ language: "pt", device: device("PT", true) }] },
  {
    name: "a note longer than a page",
    entries: [
      fluid(300, "2026-12-21T10:00:00.000Z"),
      urination(301, "2026-12-21T11:00:00.000Z", { notes: LONG_NOTE }),
      leak(302, "2026-12-21T12:00:00.000Z", { notes: "umapalavramuitolonga".repeat(12) }),
      fluid(303, "2026-12-22T10:00:00.000Z"),
    ],
    variants: [{ language: "pt", device: device("PT", true) }],
  },
];
