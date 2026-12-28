package care.eleva.peediary.core.rules

import care.eleva.peediary.core.model.Details
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.model.VolumeSize
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.floor

/**
 * The totals of one day, for Today and the Summary charts. `output` is in ml,
 * exact where the user measured and estimated elsewhere.
 */
data class DayTotals(
    val day: LocalDate, val visits: Int, val fluids: Double, val leaks: Int, val output: Double, val nightVisits: Int,
) {
    // Days with only a leak do not count in the averages
    internal val countsInAverages get() = visits > 0 || fluids > 0

    companion object {
        /** Bathroom visits from this hour to the next one count as night visits. */
        const val NIGHT_START = 21
        const val NIGHT_END = 5

        /** Volumes used to estimate output when no exact amount was entered. */
        fun estimatedVolume(size: VolumeSize): Double = when (size) {
            VolumeSize.Small -> 100.0
            VolumeSize.Medium -> 250.0
            VolumeSize.Large -> 400.0
        }

        fun of(day: LocalDate, entries: List<DiaryEntry>, zone: ZoneId): DayTotals {
            val visits = entries.filter { it.details is Details.Urination }
            return DayTotals(
                day = day,
                visits = visits.size,
                fluids = entries.sumOf { (it.details as? Details.Fluid)?.amount ?: 0.0 },
                leaks = entries.count { it.details is Details.Leak },
                output = visits.sumOf { visit ->
                    val details = visit.details as Details.Urination
                    details.volumeMl ?: estimatedVolume(details.volume)
                },
                nightVisits = visits.count { visit ->
                    val hour = visit.instant.atZone(zone).hour
                    hour >= NIGHT_START || hour < NIGHT_END
                },
            )
        }

        /** Some days in a row, ending with `last`. */
        fun days(count: Int, last: LocalDate, entries: Map<LocalDate, List<DiaryEntry>>, zone: ZoneId): List<DayTotals> =
            (count - 1 downTo 0).map { offset ->
                val day = last.minusDays(offset.toLong())
                of(day, entries[day].orEmpty(), zone)
            }
    }
}

enum class Trend(val key: String) { Up("up"), Down("down"), Stable("stable") }

/** The Summary's cards for a period, compared with the one before it. */
data class PeriodStats(
    val averageVisits: Double,
    val averageFluids: Double,
    /** Days that reached the target that applied that day, out of `days`. */
    val daysOnTarget: Int,
    /** Days with a bathroom visit or a drink. */
    val days: Int,
    val nightVisits: Int,
    val averageNightVisits: Double,
    /** Null when the period before has no data to compare with. */
    val comparison: Comparison?,
) {
    data class Comparison(val visits: Trend, val fluids: Trend, val visitsDifference: Double, val fluidsDifference: Double)

    companion object {
        fun of(current: List<DayTotals>, previous: List<DayTotals>, target: (LocalDate) -> Double?): PeriodStats {
            val visits = current.average { it.visits.toDouble() }
            val fluids = current.average { it.fluids }
            return PeriodStats(
                averageVisits = oneDecimal(visits),
                averageFluids = rounded(fluids),
                daysOnTarget = current.count { day -> target(day.day)?.let { day.fluids >= it } ?: false },
                days = current.count { it.countsInAverages },
                nightVisits = current.sumOf { it.nightVisits },
                averageNightVisits = oneDecimal(current.average { it.nightVisits.toDouble() }),
                comparison = if (previous.none { it.countsInAverages }) null else {
                    val previousVisits = previous.average { it.visits.toDouble() }
                    val previousFluids = previous.average { it.fluids }
                    Comparison(
                        visits = trend(visits, previousVisits),
                        fluids = trend(fluids, previousFluids),
                        visitsDifference = abs(oneDecimal(visits - previousVisits)),
                        fluidsDifference = abs(rounded(fluids - previousFluids)),
                    )
                },
            )
        }

        // Halves round up, also below zero, as in the other apps
        private fun rounded(value: Double) = floor(value + 0.5)
        private fun oneDecimal(value: Double) = rounded(value * 10) / 10
        private fun trend(now: Double, before: Double) = if (now > before) Trend.Up else if (now < before) Trend.Down else Trend.Stable
    }
}

/** Daily averages of one week, for the month chart. The dates are the whole week's, even when the period cuts it. */
data class WeekAverages(
    val first: LocalDate, val last: LocalDate, val averageVisits: Double, val averageFluids: Double, val leaks: Int,
) {
    companion object {
        fun of(days: List<DayTotals>, firstDayOfWeek: DayOfWeek): List<WeekAverages> =
            days.groupBy { it.day.with(TemporalAdjusters.previousOrSame(firstDayOfWeek)) }.toSortedMap().map { (first, week) ->
                WeekAverages(
                    first, first.plusDays(6), week.average { it.visits.toDouble() }, week.average { it.fluids }, week.sumOf { it.leaks },
                )
            }
    }
}

private fun List<DayTotals>.average(value: (DayTotals) -> Double): Double {
    val count = count { it.countsInAverages }
    return if (count > 0) sumOf(value) / count else 0.0
}
