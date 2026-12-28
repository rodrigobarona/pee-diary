package care.eleva.peediary.entry

import care.eleva.peediary.core.model.Details
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.model.DrinkType
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.model.LeakActivity
import care.eleva.peediary.core.model.LeakSeverity
import care.eleva.peediary.core.model.Timestamp
import care.eleva.peediary.core.model.VolumeSize
import care.eleva.peediary.core.model.codeOf
import care.eleva.peediary.core.model.plainText
import java.time.Instant

/** What the entry form holds while the user fills it in, for a new entry and for one that is being edited. */
data class EntryDraft(
    val type: EntryType,
    val at: Instant,
    val notes: String = "",
    /** From 1 to 5. */
    val urgency: Int = 3,

    val volume: VolumeSize = VolumeSize.Medium,
    /** Digits, or empty. */
    val exactVolume: String = "",
    val hadLeak: Boolean = false,
    val hadPain: Boolean = false,

    val drink: DrinkType = DrinkType.Water,
    /** Digits, or empty. */
    val amount: String = "250",

    val severity: LeakSeverity = LeakSeverity.Drops,
    val activity: LeakActivity? = null,
) {
    /** Null when a drink has no amount: the only thing that can be missing. */
    val details: Details?
        get() = when (type) {
            EntryType.Urination -> Details.Urination(volume, urgency, hadLeak, hadPain, positive(exactVolume))
            EntryType.Fluid -> positive(amount)?.let { Details.Fluid(drink, it) }
            EntryType.Leak -> Details.Leak(severity, urgency, activity)
        }

    /** Without the spaces around, and null when nothing is left. */
    val savedNotes: String? get() = notes.trim().ifEmpty { null }

    fun hasChanges(from: EntryDraft): Boolean =
        copy(notes = savedNotes.orEmpty()) != from.copy(notes = from.savedNotes.orEmpty())

    /**
     * Writes what changed into the entry. The rest keeps its exact value: a
     * date keeps the milliseconds and the text it was saved with.
     */
    fun applyTo(entry: DiaryEntry, initial: EntryDraft): DiaryEntry = entry.copy(
        details = details?.takeIf { it != initial.details } ?: entry.details,
        timestamp = if (at != initial.at) Timestamp(at) else entry.timestamp,
        notes = if (savedNotes != initial.savedNotes) savedNotes else entry.notes,
    )

    fun changingAmount(step: Int): EntryDraft {
        val current = amount.toDoubleOrNull()?.toInt() ?: 0
        // Less than one step does not go up
        if (step < 0 && current <= AMOUNT_STEP) return this
        return copy(amount = maxOf(AMOUNT_STEP, current + step).toString())
    }

    /** What was typed, in words the system can keep while the app is closed. */
    fun save(): List<String> = listOf(
        type.code, at.toString(), notes, urgency.toString(), volume.code, exactVolume, hadLeak.toString(), hadPain.toString(),
        drink.code, amount, severity.code, activity?.code.orEmpty(),
    )

    companion object {
        const val AMOUNT_STEP = 50
        val COMMON_AMOUNTS = listOf(100, 200, 250, 330, 500)

        fun of(entry: DiaryEntry): EntryDraft {
            val draft = EntryDraft(entry.type, entry.instant, entry.notes.orEmpty())
            return when (val details = entry.details) {
                is Details.Urination -> draft.copy(
                    volume = details.volume, exactVolume = details.volumeMl?.plainText.orEmpty(), urgency = details.urgency,
                    hadLeak = details.hadLeak, hadPain = details.hadPain,
                )
                is Details.Fluid -> draft.copy(drink = details.drinkType, amount = details.amount.plainText)
                is Details.Leak -> draft.copy(severity = details.severity, urgency = details.urgency, activity = details.activity)
            }
        }

        /** Null when these are not the words of `save`. */
        fun restore(saved: List<String>): EntryDraft? {
            if (saved.size != 12) return null
            return EntryDraft(
                type = codeOf<EntryType>(saved[0]) ?: return null,
                at = runCatching { Instant.parse(saved[1]) }.getOrNull() ?: return null,
                notes = saved[2],
                urgency = saved[3].toIntOrNull() ?: return null,
                volume = codeOf<VolumeSize>(saved[4]) ?: return null,
                exactVolume = saved[5],
                hadLeak = saved[6].toBoolean(),
                hadPain = saved[7].toBoolean(),
                drink = codeOf<DrinkType>(saved[8]) ?: return null,
                amount = saved[9],
                severity = codeOf<LeakSeverity>(saved[10]) ?: return null,
                activity = codeOf<LeakActivity>(saved[11]),
            )
        }

        private fun positive(digits: String) = digits.toDoubleOrNull()?.takeIf { it > 0 }

        /**
         * The whole number at the start of what was typed or pasted: "250 ml"
         * is 250, and "1,200", "1.200" and "1 200" are 1200. Up to 99 999,
         * which no diary needs.
         */
        fun digits(text: String): String = text
            .replace(Regex("""(\d)[.,'’\s\u00A0\u202F](?=\d{3}(?!\d))"""), "$1")
            .dropWhile { !it.isDigit() }.takeWhile { it.isDigit() }.take(5)
            // Also those of other scripts
            .map { it.digitToInt().digitToChar() }.joinToString("")
    }
}
