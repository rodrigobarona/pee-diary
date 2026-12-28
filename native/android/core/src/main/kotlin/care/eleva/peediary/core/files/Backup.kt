package care.eleva.peediary.core.files

import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.rules.Streak
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

/**
 * A backup file that was read, which the iPhone and Android apps can both
 * write. The nullable fields are null when the file does not say: the current
 * value then stays.
 */
class Backup private constructor(
    /** Each entry once, in the file's order. */
    val entries: List<DiaryEntry>,
    /** Damaged or repeated entries that were left out. */
    val skippedEntries: Int,
    private val file: JsonObject,
) {
    enum class Error { IncompatibleVersion, InvalidFormat }
    class ReadException(val error: Error) : Exception(error.name)

    /** The diary after importing this backup over `current`. */
    fun replacing(current: DiaryData): DiaryData {
        // Only these: a backup does not bring back other settings
        val settings = JsonObject(file.filterKeys { it in setOf("goals", "goalHistory", "language") })
        return DiaryData(entries, DiarySettings.fromJson(settings, defaults = current.settings))
    }

    companion object {
        /** The version this app writes and the newest it reads. */
        const val VERSION = 1

        /**
         * Checks the whole file. One damaged entry is skipped and counted, so
         * it cannot make every later backup unusable; any other wrong field
         * rejects the file.
         */
        @Throws(ReadException::class)
        fun read(text: String): Backup {
            val file = try { Json.parseToJsonElement(text).fields } catch (_: SerializationException) { null } ?: refuse()
            val version = file["version"].whole ?: refuse()
            if (version < 1) refuse()
            if (version > VERSION) throw ReadException(Error.IncompatibleVersion)

            val list = file["entries"].items ?: refuse()
            val entries = list.mapNotNull(DiaryEntry::fromJson).distinctBy { it.id }
            val skipped = list.size - entries.size
            if (entries.isEmpty() && skipped > 0) refuse()

            fun check(key: String, isValid: (JsonElement) -> Boolean) { file[key]?.let { if (!isValid(it)) refuse() } }
            check("goals", ::isGoals)
            check("goalHistory") { history -> history.items?.all(::isGoalChange) ?: false }
            check("language") { codeOf<AppLanguage>(it.text) != null }
            // The streak is worked out again, but a wrong one means a wrong file
            check("streak") { streak ->
                val day = streak.fields?.get("lastActiveDate")
                (streak.fields?.get("currentStreak").whole ?: -1) >= 0 && (day is JsonNull || day.text != null)
            }
            check("exportedAt") { it.text != null }
            return Backup(entries, skipped, file)
        }

        /** The text of a backup file of the diary. */
        fun write(diary: DiaryData, now: Instant, zone: ZoneId): String {
            val streak = Streak.of(diary.entries.map { it.instant }, now, zone)
            val settings = diary.settings.toJson()
            return PrettyJson.encodeToString(JsonElement.serializer(), jsonObject(
                "version" to json(VERSION.toDouble()),
                // Only entries a restore can read back
                "entries" to JsonArray(diary.entries.filter { it.isValid }.map { it.toJson() }),
                "goals" to settings["goals"],
                "goalHistory" to settings["goalHistory"],
                "language" to settings["language"],
                "streak" to jsonObject(
                    "currentStreak" to json(streak.count.toDouble()),
                    "lastActiveDate" to (streak.lastDay?.let { json(it.toString()) } ?: JsonNull),
                ),
                "exportedAt" to json(Timestamp(now).text),
            ))
        }

        private fun refuse(): Nothing = throw ReadException(Error.InvalidFormat)

        private fun isGoals(value: JsonElement): Boolean {
            val target = value.fields?.get("fluidTarget") ?: return false
            val visits = value.fields?.get("voidTarget")
            return (visits == null || visits.number != null) && (target is JsonNull || (target.number ?: 0.0) > 0)
        }

        private fun isGoalChange(value: JsonElement): Boolean {
            fun isAmount(side: JsonElement?) = side is JsonNull || side.number != null
            val fields = value.fields ?: return false
            val changes = fields["changes"].fields ?: return false
            return fields["changedAt"].text?.let(Timestamp::parse) != null && fields["goals"]?.let(::isGoals) == true &&
                listOf("fluidTarget", "voidTarget").all { key ->
                    changes[key]?.let { isAmount(it.fields?.get("from")) && isAmount(it.fields?.get("to")) } ?: true
                }
        }
    }
}
