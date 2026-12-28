package care.eleva.peediary

import care.eleva.peediary.core.model.*
import care.eleva.peediary.entry.EntryDraft
import java.time.Instant
import kotlin.test.*

class EntryDraftTest {
    private val morning = Instant.parse("2026-12-28T08:00:00Z")

    @Test fun startsWithTheSameValuesAsVersion1() {
        fun details(type: EntryType) = EntryDraft(type, morning).details
        assertEquals(Details.Urination(VolumeSize.Medium, 3, hadLeak = false, hadPain = false), details(EntryType.Urination))
        assertEquals(Details.Fluid(DrinkType.Water, 250.0), details(EntryType.Fluid))
        assertEquals(Details.Leak(LeakSeverity.Drops, 3), details(EntryType.Leak))
    }

    @Test fun aDrinkNeedsAnAmount() {
        for (text in listOf("", "0", "000")) assertNull(EntryDraft(EntryType.Fluid, morning, amount = text).details, text)
    }

    @Test fun anExactAmountOfZeroIsNoExactAmount() {
        assertNull(assertIs<Details.Urination>(EntryDraft(EntryType.Urination, morning, exactVolume = "0").details).volumeMl)
    }

    @Test fun keepsTheDigits() {
        for ((typed, kept) in listOf(
            "250" to "250", "250 ml" to "250", " 330" to "330", "abc" to "", "250.5" to "250", "1,200" to "1200", "1.200 ml" to "1200",
            "1\u00A0200" to "1200", "1 200" to "1200", "1,20" to "1", "1234567" to "12345", "٢٥٠" to "250",
        )) assertEquals(kept, EntryDraft.digits(typed), typed)
    }

    @Test fun theAmountNeverGoesUnderOneStep() {
        fun change(amount: String, step: Int) = EntryDraft(EntryType.Fluid, morning, amount = amount).changingAmount(step).amount
        assertEquals("50", change("80", -50))
        // Less than one step never goes up
        assertEquals("30", change("30", -50))
        assertEquals("100", change("50", 50))
        assertEquals("50", change("", 50))
    }

    @Test fun spacesAroundNotesAreNotAChange() {
        val initial = EntryDraft(EntryType.Leak, morning)
        val blank = initial.copy(notes = "  \n")
        assertFalse(blank.hasChanges(initial))
        assertNull(blank.savedNotes)
        val written = initial.copy(notes = " At work ")
        assertTrue(written.hasChanges(initial))
        assertEquals("At work", written.savedNotes)
    }

    /** Changing one thing must not round a date, an amount or a note that came from a backup file. */
    @Test fun keepsTheExactValuesThatWereNotEdited() {
        val visit = Details.Urination(VolumeSize.Small, 2, hadLeak = false, hadPain = false, volumeMl = 120.5)
        val entry = DiaryEntry("a", assertNotNull(Timestamp.parse("2026-11-11T08:30:15.123Z")), null, visit, " spaced ")
        val initial = EntryDraft.of(entry)
        assertEquals(entry.copy(details = visit.copy(hadPain = true)), initial.copy(hadPain = true).applyTo(entry, initial))
    }

    @Test fun showsAndSavesEachKindOfEntry() {
        for (details in listOf(
            Details.Urination(VolumeSize.Large, 5, hadLeak = true, hadPain = true, volumeMl = 420.0),
            Details.Fluid(DrinkType.Tea, 175.0),
            Details.Leak(LeakSeverity.Full, 1, LeakActivity.Laughing),
        )) assertEquals(details, EntryDraft.of(DiaryEntry("a", Timestamp(morning), null, details)).details)
    }

    @Test fun comesBackAfterTheSystemClosedTheApp() {
        val draft = EntryDraft(
            EntryType.Leak, morning, "Two\nlines", 5, VolumeSize.Small, "90", hadLeak = true, hadPain = true,
            drink = DrinkType.Tea, amount = "", severity = LeakSeverity.Full, activity = LeakActivity.Lifting,
        )
        assertEquals(draft, EntryDraft.restore(draft.save()))
        assertNull(EntryDraft.restore(listOf("fluid")))
        assertNull(EntryDraft.restore(draft.save().toMutableList().also { it[1] = "yesterday" }))
    }
}
