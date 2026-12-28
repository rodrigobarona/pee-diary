package care.eleva.peediary.core.report

import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.rules.Formats
import care.eleva.peediary.core.rules.Texts
import java.time.LocalDate

/** What the PDF report says, one item per local day, before any layout. */
class Report(entries: List<DiaryEntry>, val texts: Texts, formats: Formats) {
    /**
     * The ten cells of a row, in column order: time, drink, ml, void volume,
     * leak drops, medium and full, urgency, pain and notes. A mark is "X".
     */
    data class Row(val cells: List<String>) {
        val notes: String get() = cells.last()
    }

    data class Totals(val label: String, val fluids: String, val visits: String, val leaks: String, val pain: String)
    data class Day(val day: LocalDate, val date: String, val rows: List<Row>, val totals: Totals)

    val days: List<Day> = entries.byDay(formats.zone).toSortedMap().map { (day, dayEntries) ->
        // Entries at the same moment keep the diary's order (the sort is stable)
        val sorted = dayEntries.sortedBy { it.instant }
        Day(day, formats.fullDate(day), sorted.map { row(it, formats) }, totals(sorted))
    }

    private fun row(entry: DiaryEntry, formats: Formats): Row {
        fun mark(value: Boolean) = if (value) "X" else ""
        val time = formats.time(entry.instant)
        val notes = entry.notes.orEmpty()
        return Row(when (val details = entry.details) {
            is Details.Urination -> listOf(
                time, "", "",
                details.volumeMl?.let { "${it.plainText} ${texts["pdf.ml"]}" } ?: texts["pdf.volumes.${details.volume.code}"],
                // The app does not ask how much a visit leaked; version 1 marks
                // it as drops (see native/contract/README.md, known oddities)
                mark(details.hadLeak), "", "",
                details.urgency.toString(), mark(details.hadPain), notes,
            )
            is Details.Fluid -> listOf(
                time, texts["pdf.fluidTypes.${details.drinkType.code}"], details.amount.plainText, "", "", "", "", "", "", notes,
            )
            is Details.Leak -> listOf(
                time, "", "", "",
                mark(details.severity == LeakSeverity.Drops), mark(details.severity == LeakSeverity.Moderate),
                mark(details.severity == LeakSeverity.Full), details.urgency.toString(), "", notes,
            )
        })
    }

    private fun totals(entries: List<DiaryEntry>): Totals {
        val visits = entries.mapNotNull { it.details as? Details.Urination }
        val leaks = entries.count { it.details is Details.Leak }
        val pain = visits.count { it.hadPain }
        fun counted(count: Int, key: String) = "$count ${texts["pdf.$key.${if (count == 1) "one" else "other"}"]}"
        return Totals(
            label = texts["pdf.dailyTotal"],
            fluids = entries.sumOf { (it.details as? Details.Fluid)?.amount ?: 0.0 }.plainText,
            visits = counted(visits.size, "voids"),
            leaks = counted(leaks, "leaks"),
            pain = if (pain > 0) "$pain ${texts["pdf.withPain"]}" else "-",
        )
    }
}
