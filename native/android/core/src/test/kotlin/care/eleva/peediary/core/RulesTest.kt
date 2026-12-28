package care.eleva.peediary.core

import care.eleva.peediary.core.files.Backup
import care.eleva.peediary.core.files.CsvFile
import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.rules.Formats
import care.eleva.peediary.core.rules.Texts
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the shared contract does not say. */
class RulesTest {
    private val zone = ZoneId.of("Europe/Lisbon")
    private val entry = DiaryEntry("1", Timestamp.parse("2026-12-28T07:10:00Z")!!, null, Details.Fluid(DrinkType.Tea, 250.0))

    @Test fun aBackupLeavesOutWhatARestoreWouldRefuse() {
        val wrong = entry.copy(id = "2", details = Details.Fluid(DrinkType.Tea, 0.0))
        val backup = Backup.read(Backup.write(DiaryData(listOf(wrong, entry)), Instant.now(), zone))
        assertEquals(listOf(entry), backup.entries)
        assertEquals(0, backup.skippedEntries)
    }

    /** JavaScript writes half of an emoji that was cut as "\ud83d". */
    @Test fun halfAnEmojiDoesNotSpoilABackup() {
        val file = Backup.write(DiaryData(listOf(entry.copy(notes = "NOTE"))), Instant.now(), zone).replace("NOTE", "a\\ud83d b")
        val read = Backup.read(file)
        assertEquals(0, read.skippedEntries)
        // And it can be written to a file again
        val again = Backup.read(String(Backup.write(DiaryData(read.entries), Instant.now(), zone).toByteArray()))
        assertTrue(again.entries.single().notes!!.startsWith("a"))
    }

    @Test fun aTextThatLooksLikeANumberIsNotOne() {
        val file = """{"version":1,"entries":[{"id":"1","timestamp":"2026-12-28T07:10:00Z","type":"fluid","drinkType":"tea","amount":"250"}]}"""
        assertNull(runCatching { Backup.read(file) }.getOrNull())
    }

    @Test fun csvQuotesAndLineBreaks() {
        val row = CsvFile.text(listOf(entry.copy(notes = "say \"hi\",\r\n=1")), Texts.of(AppLanguage.English), zone)
        assertTrue(row.endsWith(",\"say \"\"hi\"\",\r\n=1\""))
    }

    @Test fun plurals() {
        val texts = Texts.of(AppLanguage.Portuguese)
        // The system's rules for Portuguese would use the singular for 0
        assertEquals(texts["export.entryCount.other", "count" to "0"], texts.count("export.entryCount", 0))
        assertEquals(texts["export.entryCount.one", "count" to "1"], texts.count("export.entryCount", 1))
        assertEquals(texts["export.entryCount.other", "count" to "2"], texts.count("export.entryCount", 2))
    }

    @Test fun weekdays() {
        fun labels(language: AppLanguage, first: DayOfWeek): List<String> {
            val formats = Formats(language, "PT", true, zone, first, ::androidPatterns)
            return formats.weekdays.map(formats::chartWeekday)
        }
        assertEquals(listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom"), labels(AppLanguage.Portuguese, DayOfWeek.MONDAY))
        assertEquals(listOf("M", "T", "W", "T", "F", "S", "S"), labels(AppLanguage.English, DayOfWeek.MONDAY))
        assertEquals("Dom", labels(AppLanguage.Portuguese, DayOfWeek.SUNDAY).first())
    }

    @Test fun phoneLanguage() {
        assertEquals(AppLanguage.Portuguese, AppLanguage.preferred(Locale.forLanguageTag("pt-BR")))
        assertEquals(AppLanguage.Spanish, AppLanguage.preferred(Locale.forLanguageTag("es-MX")))
        assertEquals(AppLanguage.English, AppLanguage.preferred(Locale.FRANCE))
    }
}
