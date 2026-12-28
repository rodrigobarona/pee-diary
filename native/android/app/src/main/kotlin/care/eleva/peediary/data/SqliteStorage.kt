package care.eleva.peediary.data

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import care.eleva.peediary.core.model.AppLanguage
import care.eleva.peediary.core.model.DiaryData
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.model.DiarySettings
import care.eleva.peediary.core.model.Timestamp
import care.eleva.peediary.core.model.fields
import care.eleva.peediary.core.model.parseJson
import care.eleva.peediary.core.storage.DiaryChange
import care.eleva.peediary.core.storage.DiaryStorage
import care.eleva.peediary.core.storage.SavedDiary
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.Locale

/**
 * The diary in a SQLite database on the phone.
 *
 * Uses Android's own SQLite and not Room, because Room deletes a damaged
 * database and starts an empty one. Here it must stay, to be tried again or
 * recovered.
 *
 * An entry is stored as the JSON the backup file uses: one format to check,
 * and an entry this version cannot read is still there to recover.
 */
class SqliteStorage(
    private val folder: File,
    /** Used when the saved settings are missing or damaged. */
    private val defaults: () -> DiarySettings = { DiarySettings(AppLanguage.preferred(Locale.getDefault())) },
) : DiaryStorage {
    constructor(context: Context) : this(File(context.filesDir, "diary"))

    private val storeFolder = File(folder, "store")
    private val recoveryFolder = File(folder, "recovery")
    private var openDatabase: SQLiteDatabase? = null
    // Rows that could not be read nor copied yet. They are still in the
    // database, so nothing may replace them.
    private var hasDamagedRows = false

    override fun load(): SavedDiary? = read(mustSetAside = false)

    private fun read(mustSetAside: Boolean): SavedDiary? {
        val db = database()
        hasDamagedRows = false
        val stored = db.rawQuery("SELECT json FROM settings", null).use { if (it.moveToFirst()) it.getString(0) else null }
        val rows = storedEntries(db)
        if (stored == null && rows.isEmpty()) return null

        val entries = rows.map { (id, json) -> id to parseJson(json)?.let(DiaryEntry::fromJson) }
        val damaged = entries.filter { it.second == null }.map { it.first }
        if (damaged.isNotEmpty()) {
            val texts = rows.toMap()
            setAside("entries", damaged.joinToString("\n") { texts.getValue(it) }, mustSetAside) {
                damaged.forEach { db.delete("entries", "id = ?", arrayOf(it)) }
            }
        }
        val settings = stored?.let(::parseJson).fields?.let { DiarySettings.fromJson(it) }
        // Damaged settings must not keep the user from the entries
        if (stored != null && settings == null) setAside("settings", stored, mustSetAside) { apply(db, DiaryChange.Settings(defaults())) }
        return SavedDiary(DiaryData(entries.mapNotNull { it.second }, settings ?: defaults()), damaged.size)
    }

    override fun save(changes: List<DiaryChange>) {
        val db = database()
        if (hasDamagedRows && changes.any { it is DiaryChange.Replace }) read(mustSetAside = true)
        db.transaction { changes.forEach { apply(db, it) } }
    }

    override fun erase(keeping: DiarySettings) {
        close()
        // The files, not the rows. The diary last: while it is there, a
        // failure loses nothing, not even the settings to keep.
        for (folder in listOf(recoveryFolder, storeFolder)) {
            if (!folder.deleteRecursively()) throw IOException("The diary could not be deleted")
        }
        hasDamagedRows = false
        save(listOf(DiaryChange.Settings(keeping)))
    }

    override fun moveToRecovery() {
        close()
        if (!storeFolder.exists()) return
        createFolder(recoveryFolder)
        // One move, so there is never a moment without either copy
        if (!storeFolder.renameTo(newRecoveryCopy("diary"))) throw IOException("The diary could not be moved")
        deleteOldRecoveryCopies()
    }

    fun close() {
        openDatabase?.close()
        openDatabase = null
    }

    // Rows

    private fun apply(db: SQLiteDatabase, change: DiaryChange) {
        when (change) {
            is DiaryChange.Save -> {
                val id = storable(change.entry.id)
                val json = storable(change.entry.toJson().toString())
                if (db.update("entries", ContentValues().apply { put("json", json) }, "id = ?", arrayOf(id)) == 0) {
                    db.execSQL(
                        "INSERT INTO entries (position, id, json) SELECT COALESCE(MAX(position), 0) + 1, ?, ? FROM entries",
                        arrayOf(id, json),
                    )
                }
            }
            is DiaryChange.Delete -> db.delete("entries", "id = ?", arrayOf(storable(change.id)))
            is DiaryChange.Settings -> db.execSQL(
                "INSERT OR REPLACE INTO settings (id, json) VALUES (1, ?)", arrayOf(storable(change.settings.toJson().toString())),
            )
            is DiaryChange.Replace -> {
                db.delete("entries", null, null)
                db.compileStatement("INSERT INTO entries (position, id, json) VALUES (?, ?, ?)").use { insert ->
                    change.data.entries.forEachIndexed { index, entry ->
                        insert.bindLong(1, index + 1L)
                        insert.bindString(2, storable(entry.id))
                        insert.bindString(3, storable(entry.toJson().toString()))
                        insert.executeInsert()
                    }
                }
                apply(db, DiaryChange.Settings(change.data.settings))
            }
        }
    }

    /**
     * SQLite keeps text as UTF-8, which has no way to write half an emoji. A
     * note in a backup file can have one (cut by another app), and SQLite
     * would then damage the text after it. JSON can write it as an escape.
     */
    private fun storable(text: String): String {
        if (text.none(Char::isSurrogate)) return text
        return buildString(text.length) {
            text.forEachIndexed { index, char ->
                val isPaired = char.isHighSurrogate() && text.getOrNull(index + 1)?.isLowSurrogate() == true ||
                    char.isLowSurrogate() && text.getOrNull(index - 1)?.isHighSurrogate() == true
                if (char.isSurrogate() && !isPaired) append("\\u%04x".format(char.code)) else append(char)
            }
        }
    }

    /** The id and JSON of each entry, in the order they were added. */
    private fun storedEntries(db: SQLiteDatabase): List<Pair<String, String>> {
        // A row over 2 MB does not fit in a cursor, so a very long note is
        // read on its own
        val query = "SELECT id, CASE WHEN LENGTH(json) < 200000 THEN json END FROM entries ORDER BY position"
        return db.rawQuery(query, null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0)
                    add(id to (cursor.getString(1) ?: DatabaseUtils.stringForQuery(db, "SELECT json FROM entries WHERE id = ?", arrayOf(id))))
                }
            }
        }
    }

    /**
     * Writes what cannot be read to a recovery copy, then takes it out of the
     * diary. If the copy cannot be made now, the rows stay where they are.
     */
    private fun setAside(kind: String, text: String, isRequired: Boolean, remove: () -> Unit) {
        val copy = newRecoveryCopy(kind)
        try {
            createFolder(recoveryFolder)
            copy.outputStream().use {
                it.write(text.toByteArray())
                it.fd.sync()
            }
            database().transaction(remove)
            deleteOldRecoveryCopies()
        } catch (error: Exception) {
            // Or each launch would add a copy, and push out the older ones
            copy.delete()
            hasDamagedRows = true
            if (isRequired) throw error
        }
    }

    // Files

    private fun database(): SQLiteDatabase {
        openDatabase?.let { return it }
        createFolder(storeFolder)
        val parameters = SQLiteDatabase.OpenParams.Builder()
            .addOpenFlags(SQLiteDatabase.CREATE_IF_NECESSARY)
            // Android's own handler deletes a damaged database
            .setErrorHandler { }
            .setJournalMode("TRUNCATE")
            .setSynchronousMode("FULL")
            .build()
        val db = SQLiteDatabase.openDatabase(File(storeFolder, "diary.db"), parameters)
        try {
            // Overwrites what is deleted, so no text of it stays in the file
            db.rawQuery("PRAGMA secure_delete = ON", null).use { it.moveToFirst() }
            when (db.version) {
                0 -> db.transaction {
                    db.execSQL("CREATE TABLE entries (position INTEGER PRIMARY KEY, id TEXT NOT NULL UNIQUE, json TEXT NOT NULL)")
                    db.execSQL("CREATE TABLE settings (id INTEGER PRIMARY KEY, json TEXT NOT NULL)")
                    db.version = VERSION
                }
                VERSION -> Unit
                // Saved by a later version of the app. To change the tables,
                // raise VERSION and add a step here, with a test.
                else -> throw IOException("Database version ${db.version}")
            }
        } catch (error: Exception) {
            db.close()
            throw error
        }
        openDatabase = db
        return db
    }

    private fun createFolder(folder: File) {
        if (!folder.mkdirs() && !folder.isDirectory) throw IOException("No folder $folder")
    }

    /**
     * A name with the number after the last one: the phone's clock may have
     * been wrong, so the date in the name is only for people.
     */
    private fun newRecoveryCopy(kind: String): File {
        val number = (recoveryCopies().lastOrNull()?.let(::number) ?: 0) + 1
        return File(recoveryFolder, "$number-$kind-${Timestamp(Instant.now()).text.replace(':', '-')}")
    }

    /** Oldest first. */
    private fun recoveryCopies() = recoveryFolder.listFiles().orEmpty().sortedBy(::number)
    private fun number(copy: File) = copy.name.substringBefore('-').toIntOrNull() ?: 0

    // One that stays does no harm, and the next copy tries again
    private fun deleteOldRecoveryCopies() = recoveryCopies().dropLast(RECOVERY_COPIES).forEach { it.deleteRecursively() }

    companion object {
        private const val VERSION = 1
        /** Older recovery copies are deleted, so they cannot fill the phone. */
        const val RECOVERY_COPIES = 3
    }
}

private inline fun SQLiteDatabase.transaction(body: () -> Unit) {
    beginTransaction()
    try {
        body()
        setTransactionSuccessful()
    } finally {
        endTransaction()
    }
}
