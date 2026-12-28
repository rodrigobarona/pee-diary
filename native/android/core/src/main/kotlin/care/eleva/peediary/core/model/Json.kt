package care.eleva.peediary.core.model

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/*
 * Diary files are read as plain JSON and then checked field by field, so a
 * damaged entry can be left out without rejecting the whole file.
 *
 * The library's own doubleOrNull also reads the text "250" as a number; the
 * diary's schema does not, so these check the kind first.
 */

val JsonElement?.text: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
val JsonElement?.number: Double?
    get() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
val JsonElement?.boolean: Boolean? get() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
val JsonElement?.fields: JsonObject? get() = this as? JsonObject
val JsonElement?.items: JsonArray? get() = this as? JsonArray

/** The number as an Int, null when it has decimals or does not fit. */
val JsonElement?.whole: Int? get() = number?.let { value -> value.toInt().takeIf { it.toDouble() == value } }

fun json(value: String): JsonElement = JsonPrimitive(value)
fun json(value: Boolean): JsonElement = JsonPrimitive(value)

/** A null target is written as null, never left out: the other apps refuse a file without it. */
fun json(value: Double?): JsonElement = when {
    value == null -> JsonNull
    value.isWhole -> JsonPrimitive(value.toLong())
    else -> JsonPrimitive(value)
}

/** An object of the fields that have a value. */
fun jsonObject(vararg fields: Pair<String, JsonElement?>): JsonObject =
    JsonObject(fields.mapNotNull { (key, value) -> value?.let { key to it } }.toMap())

/**
 * Reads JSON text; null when it is not JSON. The library also takes words
 * such as `250f`, `.5` or `yes` as values, which the other apps refuse.
 */
fun parseJson(text: String): JsonElement? {
    val root = try { Json.parseToJsonElement(text) } catch (_: SerializationException) { return null }
    val rest = ArrayDeque(listOf<JsonElement>(root))
    while (rest.isNotEmpty()) {
        when (val value = rest.removeLast()) {
            is JsonObject -> rest.addAll(value.values)
            is JsonArray -> rest.addAll(value)
            JsonNull -> Unit
            is JsonPrimitive -> if (!value.isString && !WORD.matches(value.content)) return null
        }
    }
    return root
}
private val WORD = Regex("""true|false|-?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?""")

val PrettyJson = Json { prettyPrint = true; prettyPrintIndent = "  " }

private val Double.isWhole get() = this == Math.rint(this) && Math.abs(this) < 1e15

/** The shortest way to write the number, as the diary files do: "250", "330.5". */
val Double.plainText: String
    get() = when {
        !isFinite() -> toString()
        isWhole -> toLong().toString()
        else -> toBigDecimal().stripTrailingZeros().toPlainString()
    }
