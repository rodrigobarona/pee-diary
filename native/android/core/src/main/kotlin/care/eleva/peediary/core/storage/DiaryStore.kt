package care.eleva.peediary.core.storage

import care.eleva.peediary.core.files.Backup
import care.eleva.peediary.core.files.ExportFolder
import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.rules.Legal
import care.eleva.peediary.core.rules.Streak
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The diary at one moment, as the screens show it. */
data class Diary(
    val phase: Phase,
    val data: DiaryData,
    val zone: ZoneId,
    val today: LocalDate,
    val streak: Streak,
    /** The entries of each local day, in the order they were added. */
    val entriesByDay: Map<LocalDate, List<DiaryEntry>>,
) {
    enum class Phase {
        Loading, Ready,
        /**
         * The saved diary could not be read. Nothing is saved until it can,
         * so the diary on the phone is not overwritten by an empty one.
         */
        Failed,
    }

    val entries: List<DiaryEntry> get() = data.entries
    val settings: DiarySettings get() = data.settings
    fun entry(id: String): DiaryEntry? = entries.firstOrNull { it.id == id }
    fun fluidTargetOn(day: LocalDate): Double? = settings.fluidTargetOn(day, zone)
}

/** Something the user must be told once. */
data class StorageNotice(
    /** A save failed. The change is in the app, and the next save tries again. */
    val saveFailed: Boolean = false,
    /** Entries that could not be read at launch and were set aside. */
    val damagedEntries: Int = 0,
)

/**
 * The diary the screens show and change. Its functions are called on the main
 * thread: a change shows at once and is saved in the background, in order.
 */
class DiaryStore(
    private val storage: DiaryStorage,
    private val exports: ExportFolder,
    private val environment: Environment,
    /** Lives as long as the app, on the main thread. */
    private val scope: CoroutineScope,
    /** Where files are read and written. */
    disk: CoroutineDispatcher,
) {
    /** The clock, time zone and language of the phone, replaced in tests. */
    class Environment(
        val now: () -> Instant = Instant::now,
        val zone: () -> ZoneId = ZoneId::systemDefault,
        val language: () -> AppLanguage = { AppLanguage.preferred(java.util.Locale.getDefault()) },
    )

    // One at a time, so changes are saved in the order they were made
    private val disk = disk.limitedParallelism(1)
    private val _diary = MutableStateFlow(diary(Diary.Phase.Loading, DiaryData()))
    val diary: StateFlow<Diary> = _diary.asStateFlow()
    private val _notice = MutableStateFlow(StorageNotice())
    val notice: StateFlow<StorageNotice> = _notice.asStateFlow()

    // After a failed save the next one writes everything, so a change is not
    // missing from the saved diary for good. Only used on `disk`.
    private var mustSaveAll = false
    // The same for a failed Clear All Data. Saving nothing over it would
    // leave the text of the old entries in the files.
    private var mustErase = false
    // While an import is being saved, nothing else may change the diary
    private var isImporting = false

    private val canChange get() = diary.value.phase == Diary.Phase.Ready && !isImporting

    init {
        // Files of an earlier export may still be there
        scope.launch(this.disk) {
            try { exports.deleteAll() } catch (_: Exception) { /* tried again before the next export */ }
        }
        read()
    }

    // Reading

    /** Try Again, after a failure. */
    fun load() { if (diary.value.phase == Diary.Phase.Failed) read() }

    private fun read(): Job {
        _diary.value = diary(Diary.Phase.Loading, DiaryData())
        return scope.launch {
            val result = onDisk { storage.load() }
            result.onFailure { show(DiaryData(), Diary.Phase.Failed) }
            result.onSuccess { saved ->
                if (saved != null) {
                    // Before the diary: what the app opens first looks at both
                    _notice.update { it.copy(damagedEntries = saved.damagedEntries) }
                    show(saved.data, Diary.Phase.Ready)
                } else {
                    // The first launch: a new diary in the phone's language
                    val new = DiaryData(settings = DiarySettings(language = environment.language()))
                    change(new, DiaryChange.Settings(new.settings))
                }
            }
        }
    }

    /**
     * Start a New Diary, after a failure: what cannot be read is kept in a
     * recovery copy. False, with nothing changed, if it cannot be.
     */
    suspend fun startNewDiary(): Boolean {
        if (diary.value.phase != Diary.Phase.Failed) return false
        return finish { onDisk { storage.moveToRecovery() }.onSuccess { read().join() }.isSuccess }
    }

    /**
     * Works out again what depends on the date and the time zone. Called at
     * midnight and when the app comes back.
     */
    fun refresh() = show(diary.value.data, diary.value.phase)

    fun noticeShown() { _notice.value = StorageNotice() }

    // Entries

    /** False when a value is not allowed: the entry is then not added. */
    fun add(details: Details, at: Instant, notes: String? = null): Boolean {
        val entry = DiaryEntry(UUID.randomUUID().toString(), Timestamp(at), Timestamp(environment.now()), details, notes)
        if (!canChange || !entry.isValid) return false
        val data = diary.value.data
        change(data.copy(entries = data.entries + entry), DiaryChange.Save(entry))
        return true
    }

    /** False when a value is not allowed: the entry then stays as it was. */
    fun update(id: String, change: (DiaryEntry) -> DiaryEntry): Boolean {
        val old = diary.value.entry(id)?.takeIf { canChange } ?: return false
        val new = old.edited(environment.now(), change) ?: return false
        if (new != old) {
            val data = diary.value.data
            change(data.copy(entries = data.entries.map { if (it.id == id) new else it }), DiaryChange.Save(new))
        }
        return true
    }

    fun delete(id: String) {
        if (!canChange) return
        val data = diary.value.data
        change(data.copy(entries = data.entries.filter { it.id != id }), DiaryChange.Delete(id))
    }

    // Settings

    fun updateSettings(change: (DiarySettings) -> DiarySettings) {
        val data = diary.value.data
        val settings = change(data.settings)
        if (canChange && settings != data.settings) change(data.copy(settings = settings), DiaryChange.Settings(settings))
    }

    /** Sets or, with null, removes the target, and records the change. */
    fun setFluidTarget(target: Double?) = updateSettings { it.withFluidTarget(target, environment.now()) }

    /** Records which Terms of Use were accepted, and when. */
    fun acceptTerms() = updateSettings {
        it.copy(termsAcceptedVersion = Legal.TERMS_VERSION, termsAcceptedAt = Timestamp(environment.now()))
    }

    /** Get Started, on the last welcome page, also accepts the Terms. */
    fun completeOnboarding() {
        acceptTerms()
        updateSettings { it.copy(hasCompletedOnboarding = true) }
    }

    // Everything

    /**
     * Clear All Data: entries, target and its history, reminders, recovery
     * copies and exported files. Keeps the language, the finished welcome
     * screens and the accepted terms.
     */
    fun clearAll() {
        if (!canChange) return
        val old = diary.value.settings
        val settings = DiarySettings(
            language = old.language, hasCompletedOnboarding = old.hasCompletedOnboarding,
            termsAcceptedVersion = old.termsAcceptedVersion, termsAcceptedAt = old.termsAcceptedAt,
        )
        show(DiaryData(settings = settings), Diary.Phase.Ready)
        scope.launch(disk) {
            // Each on its own: one failure must not keep the other
            val erased = runCatching { storage.erase(settings) }
            val deleted = runCatching { exports.deleteAll() }
            mustErase = erased.isFailure
            mustSaveAll = false
            if (erased.isFailure || deleted.isFailure) reportFailure()
        }
    }

    /** The text of a backup of the diary as it is now. */
    fun backup(): String = Backup.write(diary.value.data, environment.now(), diary.value.zone)

    /**
     * Replaces the diary with a backup file's: all or nothing. Throws
     * Backup.ReadException for a wrong file, others when it cannot be saved.
     */
    suspend fun importBackup(text: String): Backup {
        check(canChange) { "The diary is not ready" }
        isImporting = true
        return finish {
            // Off the main thread too: a file can have thousands of entries
            val result = onDisk { Backup.read(text) }.mapCatching { backup ->
                val imported = backup.replacing(diary.value.data)
                onDisk {
                    if (mustErase) storage.erase(diary.value.settings)
                    mustErase = false
                    storage.save(listOf(DiaryChange.Replace(imported)))
                    mustSaveAll = false
                }.getOrThrow()
                show(imported, Diary.Phase.Ready)
                backup
            }
            isImporting = false
            result
        }.getOrThrow()
    }

    private fun change(data: DiaryData, change: DiaryChange) {
        show(data, Diary.Phase.Ready)
        scope.launch(disk) {
            try {
                if (mustErase) {
                    storage.erase(data.settings)
                    mustErase = false
                    mustSaveAll = true
                }
                storage.save(listOf(if (mustSaveAll) DiaryChange.Replace(data) else change))
                mustSaveAll = false
            } catch (_: Exception) {
                mustSaveAll = true
                reportFailure()
            }
        }
    }

    private fun reportFailure() = _notice.update { it.copy(saveFailed = true) }

    /**
     * Runs all of the work in the app's own scope. When the user leaves the
     * screen the caller stops, but what is on the phone and what is shown
     * must still change together.
     */
    private suspend fun <T> finish(work: suspend () -> T): T = scope.async { work() }.await()

    private suspend fun <T> onDisk(work: () -> T): Result<T> = withContext(disk) { runCatching(work) }

    private fun show(data: DiaryData, phase: Diary.Phase) { _diary.value = diary(phase, data) }

    private fun diary(phase: Diary.Phase, data: DiaryData): Diary {
        val zone = environment.zone()
        val now = environment.now()
        return Diary(
            phase, data, zone, now.dayIn(zone), Streak.of(data.entries.map { it.instant }, now, zone), data.entries.byDay(zone),
        )
    }
}
