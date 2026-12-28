/**
 * The numbers of the Today screen's Summary, worked out from the entries.
 * No imports from the app but the day helpers, so the shared contract
 * (native/contract) can record them for the Swift and Kotlin apps.
 */
import type { DiaryEntry } from "@/lib/store/types";
import {
  addDaysToKey,
  parseDayKey,
  toDayKey,
  type DayKey,
} from "@/lib/utils/day";

/** Volumes used to estimate output when no exact amount in ml was entered. */
export const VOLUME_ESTIMATES = {
  small: 100,
  medium: 250,
  large: 400,
} as const;

/** Bathroom visits from this hour to the next one count as night visits. */
export const NIGHT_HOURS = { start: 21, end: 5 } as const;

export interface DayTotals {
  day: DayKey;
  // Local midnight of the day
  date: Date;
  voids: number;
  fluids: number;
  leaks: number;
  // ml, exact where the user measured and estimated elsewhere
  output: number;
  nightVoids: number;
}

/** The totals of one local day. */
export function totalsOfDay(
  day: DayKey,
  entries: readonly DiaryEntry[]
): DayTotals {
  const totals = {
    day,
    date: parseDayKey(day),
    voids: 0,
    fluids: 0,
    leaks: 0,
    output: 0,
    nightVoids: 0,
  };
  for (const entry of entries) {
    if (entry.type === "fluid") {
      totals.fluids += entry.amount;
    } else if (entry.type === "leak") {
      totals.leaks += 1;
    } else {
      const hour = new Date(entry.timestamp).getHours();
      totals.voids += 1;
      totals.output += entry.volumeMl ?? VOLUME_ESTIMATES[entry.volume];
      if (hour >= NIGHT_HOURS.start || hour < NIGHT_HOURS.end) {
        totals.nightVoids += 1;
      }
    }
  }
  return totals;
}

/** The totals of `count` days in a row, the last one being `lastDay`. */
export function totalsOfDays(
  entriesByDay: ReadonlyMap<DayKey, readonly DiaryEntry[]>,
  lastDay: DayKey,
  count: number
): DayTotals[] {
  return Array.from({ length: count }, (_, i) => {
    const day = addDaysToKey(lastDay, i - count + 1);
    return totalsOfDay(day, entriesByDay.get(day) ?? []);
  });
}

// Days with only a leak do not count in the averages
const hasData = (day: DayTotals) => day.voids > 0 || day.fluids > 0;
const sum = (days: readonly DayTotals[], key: "voids" | "fluids" | "leaks" | "nightVoids") =>
  days.reduce((total, day) => total + day[key], 0);
const oneDecimal = (value: number) => Math.round(value * 10) / 10;

export type Trend = "up" | "down" | "stable";

const trendOf = (now: number, before: number): Trend =>
  now > before ? "up" : now < before ? "down" : "stable";

export interface PeriodStats {
  avgVoids: number;
  avgFluids: number;
  // Days that reached the target that applied that day, out of totalDays
  fluidGoalDays: number;
  // Days with a bathroom visit or a drink
  totalDays: number;
  nightVoidsTotal: number;
  avgNightVoids: number;
  // Compared with the period before; undefined when it has no data
  voidTrend?: Trend;
  fluidTrend?: Trend;
  voidDiff?: number;
  fluidDiff?: number;
}

/** The insight cards for a period, compared with the one before it. */
export function periodStats(
  days: readonly DayTotals[],
  previousDays: readonly DayTotals[],
  targetOfDay: (day: DayKey) => number | null
): PeriodStats {
  const totalDays = days.filter(hasData).length;
  const previousTotal = previousDays.filter(hasData).length;
  const average = (total: number, count: number) => (count > 0 ? total / count : 0);

  const avgVoids = average(sum(days, "voids"), totalDays);
  const avgFluids = average(sum(days, "fluids"), totalDays);
  const nightVoidsTotal = sum(days, "nightVoids");
  const stats: PeriodStats = {
    avgVoids: oneDecimal(avgVoids),
    avgFluids: Math.round(avgFluids),
    fluidGoalDays: days.filter((day) => {
      const target = targetOfDay(day.day);
      return target !== null && day.fluids >= target;
    }).length,
    totalDays,
    nightVoidsTotal,
    avgNightVoids: oneDecimal(average(nightVoidsTotal, totalDays)),
  };
  if (previousTotal === 0) return stats;

  const previousVoids = average(sum(previousDays, "voids"), previousTotal);
  const previousFluids = average(sum(previousDays, "fluids"), previousTotal);
  return {
    ...stats,
    voidTrend: trendOf(avgVoids, previousVoids),
    fluidTrend: trendOf(avgFluids, previousFluids),
    voidDiff: Math.abs(oneDecimal(avgVoids - previousVoids)),
    fluidDiff: Math.abs(Math.round(avgFluids - previousFluids)),
  };
}

export interface WeekAverages {
  weekStart: Date;
  weekEnd: Date;
  avgVoids: number;
  avgFluids: number;
  totalLeaks: number;
}

/**
 * Daily averages week by week, oldest first. `weekStartsOn` is 0 for Sunday,
 * 1 for Monday. The first and last week may be cut by the period; their
 * dates are still those of the whole week.
 */
export function weeklyAverages(
  days: readonly Pick<DayTotals, "date" | "voids" | "fluids" | "leaks">[],
  weekStartsOn: number
): WeekAverages[] {
  const weeks = new Map<DayKey, typeof days[number][]>();
  for (const day of days) {
    const offset = (day.date.getDay() - weekStartsOn + 7) % 7;
    const start = addDaysToKey(toDayKey(day.date), -offset);
    weeks.set(start, [...(weeks.get(start) ?? []), day]);
  }
  return [...weeks.entries()]
    .sort(([a], [b]) => (a < b ? -1 : 1))
    .map(([start, weekDays]) => {
      const count = weekDays.filter((day) => day.voids > 0 || day.fluids > 0).length;
      const total = (key: "voids" | "fluids" | "leaks") =>
        weekDays.reduce((all, day) => all + day[key], 0);
      return {
        weekStart: parseDayKey(start),
        weekEnd: parseDayKey(addDaysToKey(start, 6)),
        avgVoids: count > 0 ? total("voids") / count : 0,
        avgFluids: count > 0 ? total("fluids") / count : 0,
        totalLeaks: total("leaks"),
      };
    });
}

/** Which greeting to show. "Boa tarde" and "buenas tardes" last until 20:00. */
export function greetingAt(
  hour: number,
  language: string
): "morning" | "afternoon" | "evening" {
  const eveningStarts = language === "en" ? 18 : 20;
  if (hour >= 5 && hour < 12) return "morning";
  if (hour >= 12 && hour < eveningStarts) return "afternoon";
  return "evening";
}
