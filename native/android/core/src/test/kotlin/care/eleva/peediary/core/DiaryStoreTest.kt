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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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
    val log = mutableListOf<DiaryChange>()

    override fun load(): SavedDiary? {
        if (unreadable) throw IOException("unreadable")
        return saved?.let { SavedDiary(it, damaged) }
    }

    override fun save(changes: List<DiaryChange>) {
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

@OptIn(ExperimentalCoroutinesApi::class)
class DiaryStoreTest {
    @TempDir lateinit var folder: File
    private val storage = MemoryStorage()
    private var now = Instant.parse("2026-12-28T12:00:00Z")
    private var zone = ZoneId.of("Europe/Lisbon")
    private val water = Details.Fluid(DrinkType.Water, 250.0)

    private fun TestScope.store() = DiaryStore(
        storage, ExportFolder(File(folder, "exports")),
        DiaryStore.Environment({ now }, { zone }, { AppLanguage.Portuguese }), this, StandardTestDispatcher(testScheduler),
    ).also { advanceUntilIdle() }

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

    @Test fun nothingChangesWhileAnImportIsSaved() = runTest {
        val store = store()
        val importing = launch { store.importBackup(Backup.write(DiaryData(), now, zone)) }
        testScheduler.runCurrent()
        // Whether refused or saved after it, memory and disk must agree
        store.add(water, now)
        importing.join()
        advanceUntilIdle()
        assertEquals(store.diary.value.data, storage.saved)
        assertTrue(store.add(water, now))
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
