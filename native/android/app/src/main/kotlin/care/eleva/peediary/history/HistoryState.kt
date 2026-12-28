package care.eleva.peediary.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.rules.TimePeriod
import java.time.LocalDate

/**
 * What History shows. It outlives the screen, so Today can open it on a day,
 * and folding the phone keeps the place.
 */
class HistoryState(day: LocalDate) {
    var day by mutableStateOf(day)
    /** The entry chosen in the list. On a wide window its details show beside it. */
    var entry by mutableStateOf<String?>(null)
    /**
     * The details showed beside the list. When folding hides them, the chosen
     * entry opens as its form, once.
     */
    var showedDetails = false
    var filter by mutableStateOf<EntryType?>(null)
    var expanded by mutableStateOf(TimePeriod.entries.toSet())
        private set

    /** Opens a day: with all of it, one kind of entry, or one part of the day. */
    fun show(day: LocalDate, filter: EntryType? = null, period: TimePeriod? = null) {
        this.day = day
        this.filter = filter
        entry = null
        expanded = if (period == null) TimePeriod.entries.toSet() else setOf(period)
    }

    fun toggle(period: TimePeriod) { expanded = if (period in expanded) expanded - period else expanded + period }
}
