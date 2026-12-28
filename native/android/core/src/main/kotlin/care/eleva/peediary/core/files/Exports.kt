package care.eleva.peediary.core.files

import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.rules.Texts
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The dates of an export: whole days, both included. */
data class DayRange(val first: LocalDate, val last: LocalDate) {
    enum class Preset(val key: String) {
        Last7Days("last7days"), Last30Days("last30days"), ThisMonth("thisMonth"), AllTime("allTime")
    }

    /** The entries of these days, in the order they came. */
    fun filter(entries: List<DiaryEntry>, zone: ZoneId): List<DiaryEntry> =
        entries.filter { it.instant.dayIn(zone) in first..last }

    companion object {
        fun of(preset: Preset, entries: List<DiaryEntry>, today: LocalDate, zone: ZoneId): DayRange = DayRange(
            first = when (preset) {
                Preset.Last7Days -> today.minusDays(6)
                Preset.Last30Days -> today.minusDays(29)
                Preset.ThisMonth -> today.withDayOfMonth(1)
                Preset.AllTime -> entries.minOfOrNull { it.instant.dayIn(zone) } ?: today
            },
            last = today,
        )
    }
}

object CsvFile {
    private val COLUMNS = listOf(
        "id", "type", "timestamp", "date", "time", "volume", "volumeMl", "urgency", "hadLeak",
        "hadPain", "drinkType", "amountMl", "severity", "activity", "notes",
    )

    /**
     * A spreadsheet of the entries, in the language of `texts`. Starts with a
     * byte order mark, so spreadsheets show accented letters.
     */
    fun text(entries: List<DiaryEntry>, texts: Texts, zone: ZoneId): String {
        fun yesOrNo(value: Boolean) = texts[if (value) "common.yes" else "common.no"]
        val rows = entries.map { entry ->
            val time = entry.instant.atZone(zone)
            val own = when (val details = entry.details) {
                is Details.Urination -> mapOf(
                    "volume" to texts["pdf.volumes.${details.volume.code}"],
                    "volumeMl" to details.volumeMl?.plainText,
                    "urgency" to details.urgency.toString(),
                    "hadLeak" to yesOrNo(details.hadLeak),
                    "hadPain" to yesOrNo(details.hadPain),
                )
                is Details.Fluid -> mapOf(
                    "drinkType" to texts["fluid.${details.drinkType.code}"],
                    "amountMl" to details.amount.plainText,
                )
                is Details.Leak -> mapOf(
                    "urgency" to details.urgency.toString(),
                    "severity" to texts["leak.${details.severity.code}"],
                    "activity" to details.activity?.let { texts["leak.activities.${it.code}"] },
                )
            }
            val values = own + mapOf(
                "id" to entry.id,
                "type" to texts["csv.types.${entry.type.code}"],
                "timestamp" to entry.timestamp.text,
                "date" to time.toLocalDate().toString(),
                "time" to clockText(time.hour, time.minute),
                "notes" to entry.notes,
            )
            COLUMNS.joinToString(",") { escaped(values[it].orEmpty()) }
        }
        val headers = COLUMNS.joinToString(",") { escaped(texts["csv.headers.$it"]) }
        return "\uFEFF" + (listOf(headers) + rows).joinToString("\r\n")
    }

    /**
     * Text that starts like a formula gets an apostrophe, so a spreadsheet
     * shows a note such as "=HYPERLINK(...)" instead of running it.
     */
    private fun escaped(value: String): String {
        val text = if (value.firstOrNull() in FORMULA_STARTS) "'$value" else value
        return if (text.any { it in "\",\r\n" }) "\"${text.replace("\"", "\"\"")}\"" else text
    }
    private val FORMULA_STARTS = setOf('=', '+', '-', '@', '\t', '\r')
}

object JsonFile {
    /** Every field of the entries, with the local date and time added. */
    fun text(entries: List<DiaryEntry>, now: Instant, zone: ZoneId): String =
        PrettyJson.encodeToString(JsonElement.serializer(), jsonObject(
            "exportDate" to json(Timestamp(now).text),
            "totalEntries" to json(entries.size.toDouble()),
            "entries" to JsonArray(entries.map { entry ->
                val time = entry.instant.atZone(zone)
                JsonObject(entry.toJson() + mapOf(
                    "formattedDate" to json(time.toLocalDate().toString()),
                    "formattedTime" to json("${clockText(time.hour, time.minute)}:${two(time.second)}"),
                ))
            }),
        ))
}

/**
 * The files the app makes to share. They hold the diary, so they are deleted
 * at launch, before a new one is written and by Clear All Data.
 */
class ExportFolder(val folder: File) {
    /** Deletes earlier exports, then writes this one. */
    fun write(name: String, write: (File) -> Unit): File {
        deleteAll()
        check(folder.mkdirs() || folder.isDirectory) { "No export folder" }
        return File(folder, name).also(write)
    }

    fun deleteAll() {
        check(folder.deleteRecursively() || !folder.exists()) { "Exports not deleted" }
    }

    companion object {
        const val PREFIX = "eleva-diary-"
        const val BACKUP_NAME = "${PREFIX}backup.json"
        fun name(range: DayRange, format: String): String = "$PREFIX${range.first}_${range.last}.$format"
    }
}
