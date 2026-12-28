package care.eleva.peediary.core

import care.eleva.peediary.core.files.Backup
import care.eleva.peediary.core.files.ExportFolder
import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.rules.Legal
import care.eleva.peediary.core.storage.*
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.*
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** Keeps the diary in memory, as a disk would: what was saved, not what the store holds. */
private class MemoryStorage(var saved: DiaryData? = null) : DiaryStorage {
    var fails = false
    var unreadable = false
    var damaged = 0
    var hasRecovery = false
    var erased = 0
    var beforeSave = {}
    val log = mutableListOf<DiaryChange>()

    override fun load(): SavedDiary? {
        if (unreadable) throw IOException("unreadable")
        return saved?.let { SavedDiary(it, damaged) }
    }

    override fun save(changes: List<DiaryChange>) {
        beforeSave()
        if (fails) throw IOException("disk full")
        for (change in changes) {
            log += change
            val data = saved ?: DiaryData()
            saved = when (change) {
                is DiaryChange.Save -> data.copy(
                    entries = if (data.entries.any { it.id == change.entry.id }) data.entries.map { if (it.id == change.entry.id) change.entry else it }
                    else data.entries + change.entry,
                )
                is DiaryChange.Delete -> data.copy(entries = data.entries.filter { it.id != change.id })
                is DiaryChange.Settings -> data.copy(settings = change.settings)
                is DiaryChange.Replace -> change.data
            }
        }
    }

    override fun erase(keeping: DiarySettings) {
        if (fails) throw IOException("disk full")
        saved = DiaryData(settings = keeping)
        hasRecovery = false
        erased += 1
    }

    override fun moveToRecovery() {
        if (fails) throw IOException("disk full")
        saved = null
        unreadable = false
        hasRecovery = true
    }
}

/** A disk that does one thing each time it is told to. */
private class StepByStep : CoroutineDispatcher() {
    private val work = ArrayDeque<Runnable>()
    override fun dispatch(context: CoroutineContext, block: Runnable) { work += block }
    fun step(): Boolean = work.removeFirstOrNull()?.run() != null
}

@OptIn(ExperimentalCoroutinesApi::class)
class DiaryStoreTest {
    @TempDir lateinit var folder: File
    private val storage = MemoryStorage()
    private var now = Instant.parse("2026-12-28T12:00:00Z")
    private var zone = ZoneId.of("Europe/Lisbon")
    private val water = Details.Fluid(DrinkType.Water, 250.0)

    private val exports get() = ExportFolder(File(folder, "exports"))
    private val environment = DiaryStore.Environment({ now }, { zone }, { AppLanguage.Portuguese })

    private fun TestScope.store() =
        DiaryStore(storage, exports, environment, this, StandardTestDispatcher(testScheduler)).also { advanceUntilIdle() }

    private val DiaryStore.entries get() = diary.value.entries

    @Test fun theFirstLaunchStartsADiaryInThePhonesLanguage() = runTest {
        val store = store()
        assertEquals(Diary.Phase.Ready, store.diary.value.phase)
        assertEquals(AppLanguage.Portuguese, store.diary.value.settings.language)
        assertEquals(store.diary.value.data, storage.saved)
    }

    @Test fun changesShowAtOnceAndAreSavedInOrder() = runTest {
        val store = store()
        assertTrue(store.add(water, now))
        assertEquals(Timestamp(now), store.entries.single().createdAt)
        val id = store.entries.single().id
        assertTrue(store.update(id) { it.copy(details = water.copy(amount = 300.0)) })
        assertTrue(store.add(water, now.minusSeconds(60), "second"))
        store.delete(id)
        assertEquals(listOf("second"), store.entries.map { it.notes })
        assertEquals(1, store.diary.value.streak.count)
        advanceUntilIdle()
        assertEquals(store.diary.value.data, storage.saved)
        assertEquals(store.diary.value.data, store().diary.value.data)
    }

    @Test fun aWrongValueIsRefused() = runTest {
        val store = store()
        assertFalse(store.add(water.copy(amount = 0.0), now))
        store.add(water, now)
        val before = store.diary.value.data
        assertFalse(store.update(before.entries[0].id) { it.copy(details = water.copy(amount = Double.NaN)) })
        assertFalse(store.update("unknown") { it })
        assertEquals(before, store.diary.value.data)
    }

    @Test fun anEditWithoutChangesIsNotSaved() = runTest {
        val store = store()
        store.add(water, now)
        advanceUntilIdle()
        val saves = storage.log.size
        assertTrue(store.update(store.entries[0].id) { it.copy() })
        advanceUntilIdle()
        assertEquals(saves, storage.log.size)
        assertNull(store.entries[0].editHistory)
    }

    @Test fun afterAFailedSaveTheNextOneWritesEverything() = runTest {
        val store = store()
        storage.fails = true
        store.add(water, now, "lost at first")
        advanceUntilIdle()
        assertTrue(store.notice.value.saveFailed)
        store.noticeShown()
        storage.fails = false
        store.add(water, now, "next")
        advanceUntilIdle()
        assertFalse(store.notice.value.saveFailed)
        assertEquals(listOf("lost at first", "next"), storage.saved!!.entries.map { it.notes })
    }

    @Test fun anUnreadableDiaryIsNeverOverwritten() = runTest {
        storage.saved = DiaryData(listOf(DiaryEntry("1", Timestamp(now), null, water)))
        storage.unreadable = true
        val store = store()
        assertEquals(Diary.Phase.Failed, store.diary.value.phase)
        assertFalse(store.add(water, now))
        store.setFluidTarget(1500.0)
        store.clearAll()
        assertFails { store.importBackup(Backup.write(DiaryData(), now, zone)) }
        advanceUntilIdle()
        assertTrue(storage.log.isEmpty())
        assertEquals(1, storage.saved!!.entries.size)

        // Try Again, once it can be read
        storage.unreadable = false
        store.load()
        advanceUntilIdle()
        assertEquals(1, store.entries.size)
    }

    @Test fun startingANewDiaryKeepsARecoveryCopy() = runTest {
        storage.unreadable = true
        val store = store()
        storage.fails = true
        assertFalse(store.startNewDiary())
        assertEquals(Diary.Phase.Failed, store.diary.value.phase)
        storage.fails = false
        assertTrue(store.startNewDiary())
        assertTrue(storage.hasRecovery)
        assertEquals(Diary.Phase.Ready, store.diary.value.phase)
        assertFalse(store.startNewDiary())
    }

    @Test fun damagedEntriesAreReported() = runTest {
        storage.saved = DiaryData()
        storage.damaged = 2
        assertEquals(2, store().notice.value.damagedEntries)
    }

    @Test fun clearAllKeepsOnlyLanguageWelcomeAndTerms() = runTest {
        val store = store()
        store.completeOnboarding()
        store.setFluidTarget(1500.0)
        store.updateSettings { it.copy(opensAddMenuOnLaunch = false, reminders = ReminderSettings(enabled = true)) }
        store.add(water, now)
        advanceUntilIdle()
        storage.hasRecovery = true
        val export = ExportFolder(File(folder, "exports")).write("eleva-diary-x.csv") { it.writeText("x") }
        store.clearAll()
        advanceUntilIdle()
        val expected = DiarySettings(
            language = AppLanguage.Portuguese, hasCompletedOnboarding = true,
            termsAcceptedVersion = Legal.TERMS_VERSION, termsAcceptedAt = Timestamp(now),
        )
        assertEquals(DiaryData(settings = expected), store.diary.value.data)
        assertEquals(DiaryData(settings = expected), storage.saved)
        assertFalse(storage.hasRecovery)
        assertFalse(export.exists())
    }

    @Test fun aFailedClearIsReportedAndTriedAgain() = runTest {
        val store = store()
        store.add(water, now, "secret")
        advanceUntilIdle()
        storage.fails = true
        store.clearAll()
        advanceUntilIdle()
        assertTrue(store.notice.value.saveFailed)
        storage.fails = false
        store.setFluidTarget(1000.0)
        advanceUntilIdle()
        assertEquals(store.diary.value.data, storage.saved)
        // Erased, not only saved over: that could leave text in the files
        assertEquals(1, storage.erased)
    }

    @Test fun importReplacesAllOrNothing() = runTest {
        val store = store()
        store.add(water, now, "old")
        advanceUntilIdle()
        val file = Backup.write(
            DiaryData(listOf(DiaryEntry("new", Timestamp(now), null, water)), DiarySettings(AppLanguage.Spanish, 1800.0)), now, zone,
        )
        assertFailsWith<Backup.ReadException> { store.importBackup("not a backup") }
        storage.fails = true
        assertFailsWith<IOException> { store.importBackup(file) }
        assertEquals("old", store.entries.single().notes)
        assertEquals("old", storage.saved!!.entries.single().notes)
        storage.fails = false
        store.importBackup(file)
        assertEquals("new", store.entries.single().id)
        assertEquals(1800.0, store.diary.value.settings.fluidTarget)
        assertEquals(store.diary.value.data, storage.saved)
    }

    /** The user leaves the screen at every possible moment of an import. */
    @Test fun anImportFinishesWhenTheScreenIsLeft() = runTest {
        val file = Backup.write(DiaryData(listOf(DiaryEntry("new", Timestamp(now), null, water))), now, zone)
        for (stepsBefore in 0..5) {
            storage.saved = DiaryData(listOf(DiaryEntry("old", Timestamp(now), null, water)))
            val disk = StepByStep()
            fun finish() { do advanceUntilIdle() while (disk.step()) }
            val store = DiaryStore(storage, exports, environment, this, disk)
            finish()
            val importing = launch { store.importBackup(file) }
            // Whatever fails, the test must end: it waits for the disk's work
            try {
                advanceUntilIdle()
                // Nothing else may change the diary meanwhile
                assertFalse(store.add(water, now))
                repeat(stepsBefore) { disk.step(); advanceUntilIdle() }
                importing.cancel()
            } finally {
                finish()
            }
            assertEquals(listOf("new"), store.entries.map { it.id }, "left after $stepsBefore steps")
            assertEquals(store.diary.value.data, storage.saved)
            assertTrue(store.add(water, now))
            finish()
            assertEquals(store.diary.value.data, storage.saved)
        }
    }

    @Test fun aNewDiaryIsStartedEvenWhenTheScreenIsLeft() = runTest {
        for (stepsBefore in 0..3) {
            storage.saved = DiaryData(listOf(DiaryEntry("old", Timestamp(now), null, water)))
            storage.unreadable = true
            val disk = StepByStep()
            fun finish() { do advanceUntilIdle() while (disk.step()) }
            val store = DiaryStore(storage, exports, environment, this, disk)
            finish()
            assertEquals(Diary.Phase.Failed, store.diary.value.phase)
            val starting = launch { store.startNewDiary() }
            try {
                advanceUntilIdle()
                repeat(stepsBefore) { disk.step(); advanceUntilIdle() }
                starting.cancel()
            } finally {
                finish()
            }
            assertEquals(Diary.Phase.Ready, store.diary.value.phase, "left after $stepsBefore steps")
            assertEquals(store.diary.value.data, storage.saved)
            assertTrue(storage.hasRecovery)
        }
    }

    @Test fun anImportAfterAFailedClearErasesFirst() = runTest {
        val store = store()
        store.add(water, now, "secret")
        advanceUntilIdle()
        storage.fails = true
        store.clearAll()
        advanceUntilIdle()
        storage.fails = false
        store.importBackup(Backup.write(DiaryData(), now, zone))
        assertEquals(1, storage.erased)
        assertEquals(store.diary.value.data, storage.saved)
    }

    /** With a disk of many threads, as on a phone. */
    @Test fun savesNeverOvertakeEachOther() = runBlocking {
        storage.beforeSave = { Thread.sleep((storage.log.size * 7 % 5).toLong()) }
        // Ends when everything is saved
        coroutineScope {
            val store = DiaryStore(storage, exports, environment, this, Dispatchers.IO)
            store.diary.first { it.phase == Diary.Phase.Ready }
            repeat(40) { store.add(water, now, "$it") }
        }
        assertEquals(List(40) { "$it" }, storage.log.filterIsInstance<DiaryChange.Save>().map { it.entry.notes })
    }

    @Test fun aNewExportDeletesTheOneBefore() {
        val first = exports.write("eleva-diary-1.csv") { it.writeText("1") }
        val second = exports.write("eleva-diary-2.csv") { it.writeText("2") }
        assertFalse(first.exists())
        assertTrue(second.exists())
    }

    @Test fun aFailedDeletionOfExportsIsReported() = runTest {
        val store = store()
        val export = exports.write("eleva-diary-x.csv") { it.writeText("x") }
        assertTrue(export.parentFile!!.setWritable(false))
        store.clearAll()
        advanceUntilIdle()
        assertTrue(store.notice.value.saveFailed)
        assertEquals(1, storage.erased)
        export.parentFile!!.setWritable(true)
    }

    @Test fun tryAgainDoesNothingToAReadableDiary() = runTest {
        val store = store()
        store.add(water, now)
        store.load()
        assertEquals(Diary.Phase.Ready, store.diary.value.phase)
        assertEquals(1, store.entries.size)
    }

    @Test fun refreshFollowsTheDateAndTheTimeZone() = runTest {
        now = Instant.parse("2026-12-28T00:30:00Z")
        val store = store()
        store.add(water, now)
        assertEquals(setOf(LocalDate.of(2026, 12, 28)), store.diary.value.entriesByDay.keys)
        zone = ZoneId.of("Atlantic/Azores")
        store.refresh()
        assertEquals(setOf(LocalDate.of(2026, 12, 27)), store.diary.value.entriesByDay.keys)
        now = now.plusSeconds(3 * 86_400)
        store.refresh()
        assertEquals(LocalDate.of(2026, 12, 30), store.diary.value.today)
        assertEquals(0, store.diary.value.streak.count)
    }

    @Test fun exportsOfAnEarlierRunAreDeletedAtLaunch() = runTest {
        val old = File(folder, "exports/eleva-diary-old.pdf").apply { parentFile!!.mkdirs(); writeText("x") }
        store()
        assertFalse(old.exists())
    }
}
