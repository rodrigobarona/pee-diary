package care.eleva.peediary

import android.database.sqlite.SQLiteDatabase
import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.storage.DiaryChange
import care.eleva.peediary.data.SqliteStorage
import java.io.File
import java.time.Instant
import java.time.LocalTime
import kotlin.test.*
import kotlin.time.measureTime
import org.junit.After
import org.junit.Test

class SqliteStorageTest {
    private val folder = newFolder()
    private val database = File(folder, "store/diary.db")
    private val noon = Instant.parse("2026-12-28T12:00:00Z")
    private val sample = DiaryData(
        List(9) { entry("$it", "note $it") },
        DiarySettings(
            AppLanguage.Portuguese, opensAddMenuOnLaunch = false, hasCompletedOnboarding = true, termsAcceptedVersion = "2026-11-11",
            termsAcceptedAt = Timestamp(noon), reminders = ReminderSettings(quietHoursEnd = LocalTime.of(6, 30)),
        ).withFluidTarget(1750.0, noon),
    )

    @After fun deleteFolder() { folder.deleteRecursively() }

    private fun entry(id: String, notes: String? = null) =
        DiaryEntry(id, Timestamp(noon), Timestamp(noon), Details.Fluid(DrinkType.Water, 250.0), notes)

    private fun <T> open(work: SqliteStorage.() -> T): T {
        val storage = SqliteStorage(folder)
        try { return storage.work() } finally { storage.close() }
    }
    private fun saved() = open { load() }?.data
    private fun recoveryCopies() = File(folder, "recovery").listFiles().orEmpty().toList()

    /** Changes the database behind the app's back. */
    private fun tamper(sql: String) = SQLiteDatabase.openDatabase(database.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.execSQL(sql) }

    @Test fun startsEmptyAndKeepsEverything() {
        assertNull(saved())
        open { save(listOf(DiaryChange.Replace(sample))) }
        assertEquals(sample, saved())
        val edited = sample.entries[2].copy(notes = "changed")
        open { save(listOf(DiaryChange.Save(edited), DiaryChange.Delete("4"), DiaryChange.Save(entry("new")))) }
        assertEquals(sample.entries.map { if (it.id == "2") edited else it }.filter { it.id != "4" } + entry("new"), saved()!!.entries)
    }

    @Test fun replacingKeepsTheNewOrder() {
        open { save(listOf(DiaryChange.Replace(sample))) }
        val reversed = sample.copy(entries = sample.entries.reversed())
        open { save(listOf(DiaryChange.Replace(reversed))) }
        assertEquals(reversed, saved())
    }

    @Test fun aFailedSaveChangesNothing() {
        open { save(listOf(DiaryChange.Replace(sample))) }
        tamper("CREATE TRIGGER full BEFORE INSERT ON entries WHEN NEW.id = 'second' BEGIN SELECT RAISE(ABORT, 'full'); END")
        open {
            assertFails { save(listOf(DiaryChange.Replace(DiaryData(listOf(entry("first"), entry("second")))))) }
            save(listOf(DiaryChange.Save(entry("added"))))
        }
        assertEquals(sample.entries + entry("added"), saved()!!.entries)
    }

    @Test fun aDamagedEntryGoesToARecoveryCopy() {
        open { save(listOf(DiaryChange.Replace(sample))) }
        tamper("""INSERT INTO entries VALUES (99, 'damaged', '{"id":"damaged","type":"sleep"}')""")
        tamper("INSERT INTO entries VALUES (100, 'broken', '{')")
        val loaded = open { load() }!!
        assertEquals(sample, loaded.data)
        assertEquals(2, loaded.damagedEntries)
        assertEquals("""{"id":"damaged","type":"sleep"}""" + "\n{", recoveryCopies().single().readText())
        // Told once, not at every launch
        assertEquals(0, open { load() }!!.damagedEntries)
        assertEquals(1, recoveryCopies().size)
    }

    @Test fun aDamagedEntryIsNeverReplacedWithoutACopy() {
        open { save(listOf(DiaryChange.Replace(sample))) }
        tamper("INSERT INTO entries VALUES (100, 'broken', '{')")
        // A file where the recovery folder must come: no copy can be made
        val recovery = File(folder, "recovery").apply { writeText("") }
        open {
            assertEquals(1, load()!!.damagedEntries)
            assertFails { save(listOf(DiaryChange.Replace(DiaryData()))) }
            save(listOf(DiaryChange.Save(entry("added"))))
            recovery.delete()
            save(listOf(DiaryChange.Replace(DiaryData())))
        }
        assertEquals("{", recoveryCopies().single().readText())
    }

    @Test fun damagedSettingsAreKeptAndDoNotHideTheEntries() {
        open { save(listOf(DiaryChange.Replace(sample))) }
        tamper("UPDATE settings SET json = 'damaged'")
        assertEquals(sample.entries, saved()!!.entries)
        assertEquals("damaged", recoveryCopies().single().readText())
        saved()
        assertEquals(1, recoveryCopies().size)
        tamper("DELETE FROM settings")
        assertEquals(sample.entries, saved()!!.entries)
        // In the phone's language, not in English
        tamper("INSERT INTO settings VALUES (1, 'damaged')")
        val storage = SqliteStorage(folder) { DiarySettings(AppLanguage.Spanish) }
        assertEquals(AppLanguage.Spanish, storage.load()!!.data.settings.language)
        storage.close()
    }

    /** The copy is written but the rows cannot be taken out. */
    @Test fun failedCopiesDoNotPileUp() {
        open { save(listOf(DiaryChange.Replace(sample))) }
        tamper("INSERT INTO entries VALUES (100, 'broken', '{')")
        tamper("CREATE TRIGGER stuck BEFORE DELETE ON entries BEGIN SELECT RAISE(ABORT, 'stuck'); END")
        repeat(3) { assertEquals(1, open { load() }!!.damagedEntries) }
        assertTrue(recoveryCopies().isEmpty())
        tamper("DROP TRIGGER stuck")
        open { load() }
        assertEquals("{", recoveryCopies().single().readText())
    }

    @Test fun halfAnEmojiDoesNotDamageAnEntry() {
        val entries = listOf(entry("1", "dor \uD83D"), entry("half \uDE00 id", "\uDE00\uD83D whole \uD83D\uDE00"), entry("3"))
        open { save(entries.map(DiaryChange::Save)) }
        assertEquals(entries, saved()!!.entries)
        open { save(listOf(DiaryChange.Replace(DiaryData(entries.reversed())))) }
        assertEquals(entries.reversed(), saved()!!.entries)
        open { save(listOf(DiaryChange.Delete(entries[1].id))) }
        assertEquals(listOf(entries[2], entries[0]), saved()!!.entries)
    }

    @Test fun aNewRecoveryCopyStaysWhenTheClockWasAhead() {
        val recovery = File(folder, "recovery").apply { mkdirs() }
        repeat(3) { File(recovery, "${it + 8}-diary-2031-01-0${it + 1}T00-00-00.000Z").mkdir() }
        val before = recoveryCopies().toSet()
        open {
            save(listOf(DiaryChange.Replace(sample)))
            moveToRecovery()
        }
        val new = (recoveryCopies() - before).single()
        assertTrue(new.name.startsWith("11-diary-"), new.name)
        assertTrue(File(new, "diary.db").exists())
        assertEquals(SqliteStorage.RECOVERY_COPIES, recoveryCopies().size)
    }

    @Test fun aDatabaseThatCannotBeOpenedIsKept() {
        database.parentFile!!.mkdirs()
        val garbage = ByteArray(8_192) { 7 }
        database.writeBytes(garbage)
        open {
            repeat(2) { assertFails { load() } }
            assertFails { save(listOf(DiaryChange.Save(entry("1")))) }
            // Android would have deleted it
            assertContentEquals(garbage, database.readBytes())
            moveToRecovery()
            assertNull(load())
            save(listOf(DiaryChange.Save(entry("1")), DiaryChange.Settings(DiarySettings())))
        }
        assertContentEquals(garbage, File(recoveryCopies().single(), "diary.db").readBytes())
        assertEquals(1, saved()!!.entries.size)
    }

    @Test fun aPageDamagedInTheMiddleIsNoticed() {
        open { save(listOf(DiaryChange.Replace(DiaryData(List(2_000) { entry("$it", "note $it") })))) }
        val good = database.readBytes()
        for (page in 1 until good.size / 4_096 step 7) {
            database.writeBytes(good.copyOf().also { it.fill(0, page * 4_096, (page + 1) * 4_096) })
            // Never fewer entries without an error
            val entries = runCatching { saved()!!.entries.size }.getOrNull()
            assertTrue(entries == null || entries == 2_000, "page $page: $entries")
            assertTrue(recoveryCopies().isEmpty())
        }
    }

    @Test fun aDatabaseOfALaterVersionIsNotTouched() {
        open { save(listOf(DiaryChange.Replace(sample))) }
        tamper("PRAGMA user_version = 2")
        assertFails { saved() }
        tamper("PRAGMA user_version = 1")
        assertEquals(sample, saved())
    }

    @Test fun onlyTheLastRecoveryCopiesStay() {
        val made = List(5) {
            open {
                save(listOf(DiaryChange.Replace(sample)))
                val before = recoveryCopies().toSet()
                moveToRecovery()
                (recoveryCopies() - before).single()
            }
        }
        assertEquals(made.takeLast(SqliteStorage.RECOVERY_COPIES).toSet(), recoveryCopies().toSet())
    }

    private fun filesWith(text: String) = folder.walk().filter { it.isFile && text in it.readText(Charsets.ISO_8859_1) }.toList()

    @Test fun deletedTextDoesNotStayInTheFiles() = open {
        save(listOf(DiaryChange.Replace(DiaryData(List(300) { entry("$it", "secret-$it-") }))))
        assertTrue(filesWith("secret-150-").isNotEmpty())
        save(listOf(DiaryChange.Delete("150"), DiaryChange.Save(entry("151", "changed"))))
        assertTrue(filesWith("secret-150-").isEmpty())
        assertTrue(filesWith("secret-151-").isEmpty())
        assertTrue(filesWith("secret-152-").isNotEmpty())
        moveToRecovery()
        save(listOf(DiaryChange.Replace(DiaryData(listOf(entry("1", "secret"))))))
        erase(sample.settings)
        assertTrue(filesWith("secret").isEmpty())
        assertTrue(recoveryCopies().isEmpty())
        assertEquals(DiaryData(settings = sample.settings), load()!!.data)
    }

    @Test fun aVeryLongNote() {
        // Larger than the 2 MB a database cursor holds
        val long = entry("1", "não ".repeat(1_000_000))
        open { save(listOf(DiaryChange.Save(long), DiaryChange.Save(entry("2")))) }
        assertEquals(listOf(long, entry("2")), saved()!!.entries)
    }

    @Test fun aLargeDiaryOpensQuickly() {
        // Five years at ten entries a day
        open { save(listOf(DiaryChange.Replace(DiaryData(List(18_000) { entry("$it", "note") })))) }
        val time = measureTime { saved() }
        println("Loaded 18,000 entries in $time")
        assertTrue(time.inWholeSeconds < 15, "$time")
    }
}
