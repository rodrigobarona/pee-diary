package care.eleva.peediary.core.model

import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A value stored as a short code, such as "small". */
interface Code { val code: String }

inline fun <reified T> codeOf(code: String?): T? where T : Enum<T>, T : Code = enumValues<T>().firstOrNull { it.code == code }

enum class EntryType(override val code: String) : Code { Urination("urination"), Fluid("fluid"), Leak("leak") }
enum class VolumeSize(override val code: String) : Code { Small("small"), Medium("medium"), Large("large") }
enum class DrinkType(override val code: String) : Code {
    Water("water"), Coffee("coffee"), Tea("tea"), Juice("juice"), Alcohol("alcohol"), Other("other")
}
enum class LeakSeverity(override val code: String) : Code { Drops("drops"), Moderate("moderate"), Full("full") }
enum class LeakActivity(override val code: String) : Code {
    Coughing("coughing"), Sneezing("sneezing"), Laughing("laughing"), Exercise("exercise"), Lifting("lifting"),
    Standing("standing"), Walking("walking"), Sleeping("sleeping"), Other("other")
}

/** What was logged. Urgency goes from 1 (none) to 5 (urgent). */
sealed interface Details {
    val type: EntryType

    /** `volumeMl` is the exact amount, when the user measured it. */
    data class Urination(
        val volume: VolumeSize, val urgency: Int, val hadLeak: Boolean, val hadPain: Boolean, val volumeMl: Double? = null,
    ) : Details {
        override val type get() = EntryType.Urination
    }

    data class Fluid(val drinkType: DrinkType, val amount: Double) : Details {
        override val type get() = EntryType.Fluid
    }

    data class Leak(val severity: LeakSeverity, val urgency: Int, val activity: LeakActivity? = null) : Details {
        override val type get() = EntryType.Leak
    }
}

/**
 * One edit: when it was made, and each changed field before and after. A
 * side is null when the field was empty.
 */
data class EditRecord(val editedAt: Timestamp, val changes: Map<String, Change>) {
    data class Change(val from: JsonElement?, val to: JsonElement?)

    fun toJson(): JsonObject = jsonObject(
        "editedAt" to json(editedAt.text),
        "changes" to JsonObject(changes.mapValues { (_, change) -> jsonObject("from" to change.from, "to" to change.to) }),
    )

    companion object {
        fun fromJson(value: JsonElement): EditRecord? {
            val editedAt = value.fields?.get("editedAt").text?.let(Timestamp::parse) ?: return null
            val changes = value.fields?.get("changes").fields ?: return null
            return EditRecord(editedAt, changes.mapValues { (_, change) ->
                val sides = change.fields ?: return null
                Change(sides["from"], sides["to"])
            })
        }
    }
}

/** One line of the diary. */
data class DiaryEntry(
    val id: String,
    val timestamp: Timestamp,
    val createdAt: Timestamp?,
    val details: Details,
    val notes: String? = null,
    val editHistory: List<EditRecord>? = null,
) {
    val type: EntryType get() = details.type
    val instant: Instant get() = timestamp.instant

    /** Every field but the edit history, by name, as files store them. */
    val fields: Map<String, JsonElement> by lazy {
        val common = arrayOf(
            "id" to json(id),
            "timestamp" to json(timestamp.text),
            "createdAt" to createdAt?.let { json(it.text) },
            "type" to json(type.code),
            "notes" to notes?.let(::json),
        )
        jsonObject(*common, *when (details) {
            is Details.Urination -> arrayOf(
                "volume" to json(details.volume.code),
                "volumeMl" to details.volumeMl?.let(::json),
                "urgency" to json(details.urgency.toDouble()),
                "hadLeak" to json(details.hadLeak),
                "hadPain" to json(details.hadPain),
            )
            is Details.Fluid -> arrayOf("drinkType" to json(details.drinkType.code), "amount" to json(details.amount))
            is Details.Leak -> arrayOf(
                "severity" to json(details.severity.code),
                "urgency" to json(details.urgency.toDouble()),
                "activity" to details.activity?.let { json(it.code) },
            )
        })
    }

    fun toJson(): JsonObject =
        JsonObject(fields + listOfNotNull(editHistory?.let { records -> "editHistory" to JsonArray(records.map(EditRecord::toJson)) }))

    /** Whether every value is one a backup could bring back. */
    val isValid: Boolean get() = fromJson(toJson()) != null

    /**
     * The entry with new values and a record of what changed. Null when a
     * new value is not allowed: the entry must then stay as it was.
     */
    fun edited(at: Instant, change: (DiaryEntry) -> DiaryEntry): DiaryEntry? {
        val updated = change(this)
        val changes = (fields.keys + updated.fields.keys)
            .filter { fields[it] != updated.fields[it] }
            .associateWith { EditRecord.Change(fields[it], updated.fields[it]) }
        if (changes.isEmpty()) return this
        return updated.copy(editHistory = editHistory.orEmpty() + EditRecord(Timestamp(at), changes)).takeIf { it.isValid }
    }

    companion object {
        /**
         * Reads an entry from a file. Null when a field is missing or not
         * allowed; unknown extra fields are ignored.
         */
        fun fromJson(value: JsonElement?): DiaryEntry? {
            val fields = value.fields ?: return null
            // A field that is there but wrong makes the entry invalid
            fun <T : Any> optional(key: String, read: (JsonElement) -> T?): Result<T?> {
                val field = fields[key] ?: return Result.success(null)
                return read(field)?.let { Result.success(it) } ?: Result.failure(IllegalArgumentException(key))
            }
            return DiaryEntry(
                id = fields["id"].text ?: return null,
                timestamp = fields["timestamp"].text?.let(Timestamp::parse) ?: return null,
                createdAt = optional("createdAt") { it.text?.let(Timestamp::parse) }.getOrElse { return null },
                details = readDetails(fields, ::optional) ?: return null,
                notes = optional("notes") { it.text }.getOrElse { return null },
                editHistory = optional("editHistory") { list ->
                    list.items?.map { EditRecord.fromJson(it) ?: return@optional null }
                }.getOrElse { return null },
            )
        }

        private fun readDetails(
            fields: JsonObject, optional: (String, (JsonElement) -> Any?) -> Result<Any?>,
        ): Details? {
            fun amount(value: JsonElement?) = value.number?.takeIf { it > 0 }
            fun urgency() = fields["urgency"].whole?.takeIf { it in 1..5 }
            return when (codeOf<EntryType>(fields["type"].text)) {
                EntryType.Urination -> Details.Urination(
                    volume = codeOf<VolumeSize>(fields["volume"].text) ?: return null,
                    urgency = urgency() ?: return null,
                    hadLeak = fields["hadLeak"].boolean ?: return null,
                    hadPain = fields["hadPain"].boolean ?: return null,
                    volumeMl = optional("volumeMl", ::amount).getOrElse { return null } as Double?,
                )
                EntryType.Fluid -> Details.Fluid(
                    drinkType = codeOf<DrinkType>(fields["drinkType"].text) ?: return null,
                    amount = amount(fields["amount"]) ?: return null,
                )
                EntryType.Leak -> Details.Leak(
                    severity = codeOf<LeakSeverity>(fields["severity"].text) ?: return null,
                    urgency = urgency() ?: return null,
                    activity = optional("activity") { codeOf<LeakActivity>(it.text) }.getOrElse { return null } as LeakActivity?,
                )
                null -> null
            }
        }
    }
}
