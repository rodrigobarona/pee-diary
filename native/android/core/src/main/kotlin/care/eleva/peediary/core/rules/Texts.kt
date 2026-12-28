package care.eleva.peediary.core.rules

import care.eleva.peediary.core.model.AppLanguage
import care.eleva.peediary.core.model.fields
import care.eleva.peediary.core.model.text
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * The app's texts in one language. The user can choose a language in Settings
 * that is not the phone's. The texts are the shared ones of
 * native/contract/strings, put in the app by the build.
 *
 *     val texts = Texts.of(AppLanguage.Portuguese)
 *     texts["common.save"]
 *     texts["a11y.today.timeRange", "start" to "05:00", "end" to "12:00"]
 *     texts.count("export.entryCount", 3)
 */
class Texts private constructor(val language: AppLanguage, private val table: Map<String, String>) {
    val keys: Set<String> get() = table.keys

    /** The text of a key, with each `{{name}}` filled in; the key itself if there is none. */
    operator fun get(key: String, vararg values: Pair<String, String>): String =
        values.fold(table[key] ?: key) { text, (name, value) -> text.replace("{{$name}}", value) }

    /**
     * The singular or plural text for a count: singular for exactly 1.
     * `shown` is the count as written, when it needs the language's own
     * number format.
     */
    fun count(key: String, count: Int, vararg values: Pair<String, String>, shown: String = count.toString()): String =
        get("$key.${if (count == 1) "one" else "other"}", "count" to shown, *values)

    companion object {
        private val all = AppLanguage.entries.associateWith { language ->
            // English titles and buttons are in sentence case on Android
            val overrides = if (language == AppLanguage.English) read("en.android") else emptyMap()
            Texts(language, read(language.code) + overrides)
        }

        fun of(language: AppLanguage): Texts = all.getValue(language)

        private fun read(name: String): Map<String, String> {
            val stream = checkNotNull(Texts::class.java.getResourceAsStream("/strings/$name.json")) { "No texts: $name" }
            return buildMap {
                fun add(value: JsonElement, path: String) {
                    value.text?.let { put(path, it) }
                    value.fields?.forEach { (key, child) -> add(child, if (path.isEmpty()) key else "$path.$key") }
                }
                add(Json.parseToJsonElement(stream.bufferedReader().use { it.readText() }), "")
            }
        }
    }
}
