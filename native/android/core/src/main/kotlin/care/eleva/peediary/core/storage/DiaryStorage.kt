package care.eleva.peediary.core.storage

import care.eleva.peediary.core.model.DiaryData
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.model.DiarySettings

/** What was read from the phone. */
class SavedDiary(
    val data: DiaryData,
    /** Entries that could not be read. They are kept in a recovery copy, or where they were if none can be made. */
    val damagedEntries: Int = 0,
)

/**
 * Where the diary is kept. Every call can take a while and throws an
 * exception when it fails; `DiaryStore` makes them one at a time, off the
 * main thread.
 */
interface DiaryStorage {
    /**
     * Reads the diary; null when nothing has been saved yet. Throws when it
     * cannot be read, and then nothing may be written.
     */
    fun load(): SavedDiary?

    /** Saves all of the changes or none. */
    fun save(changes: List<DiaryChange>)

    /** Erases the diary and its recovery copies, texts included, and keeps only these settings. */
    fun erase(keeping: DiarySettings)

    /**
     * Puts whatever is saved, readable or not, in a recovery copy, so the
     * next `load` finds nothing. Throws and changes nothing if it cannot.
     */
    fun moveToRecovery()
}

sealed interface DiaryChange {
    /** Adds an entry or replaces the one with the same id. */
    data class Save(val entry: DiaryEntry) : DiaryChange
    data class Delete(val id: String) : DiaryChange
    data class Settings(val settings: DiarySettings) : DiaryChange
    /** Replaces everything. */
    data class Replace(val data: DiaryData) : DiaryChange
}
