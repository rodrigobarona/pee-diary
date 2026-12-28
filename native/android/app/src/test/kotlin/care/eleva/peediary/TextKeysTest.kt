package care.eleva.peediary

import care.eleva.peediary.core.files.DayRange
import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.rules.Greeting
import care.eleva.peediary.core.rules.Texts
import care.eleva.peediary.core.rules.TimePeriod
import care.eleva.peediary.design.textKey
import care.eleva.peediary.sheets.key
import care.eleva.peediary.sheets.textKey
import java.io.File
import kotlin.test.*

/** What the compiler cannot see: the names of the texts. */
class TextKeysTest {
    @Test fun everyTextExistsInEveryLanguage() {
        val sources = File("src/main/kotlin").walk().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        val groups = Texts.of(AppLanguage.English).keys.map { it.substringBefore(".") }.toSet()
        // Whole keys only: "history.today", not "fluid.$type"
        val used = Regex(""""((?:[a-z0-9]+[A-Za-z0-9]*\.)+[A-Za-z0-9]+)"""").findAll(sources).map { it.groupValues[1] }
            .filter { it.substringBefore(".") in groups }.toSet()
        assertTrue(used.size > 150, "${used.size}")
        for (language in AppLanguage.entries) {
            val known = Texts.of(language).keys
            assertEquals(emptyList(), used.filter { it !in known && "$it.other" !in known }, "$language")
        }
    }

    @Test fun everyTextWithAValueInItsNameExists() {
        val names = EntryType.entries.flatMap { listOf("entry.${it.code}", "add.${it.code}", "add.${it.code}Desc") } +
            DrinkType.entries.map { "fluid.${it.code}" } + LeakActivity.entries.map { "leak.activities.${it.code}" } +
            LeakSeverity.entries.flatMap { listOf("leak.${it.code}", "leak.${it.code}Desc") } + VolumeSize.entries.map { it.textKey } +
            TimePeriod.entries.map { "timePeriod.${it.key}" } + Greeting.entries.map { "greeting.${it.key}" } + (1..5).map { "urgency.$it" } +
            AppLanguage.entries.map { "settings.${it.key}" } + DayRange.Preset.entries.map { "export.${it.textKey}" } +
            listOf("pdf", "csv", "json").flatMap { listOf("export.$it", "export.${it}Desc") } +
            listOf("week", "month").map { "insights.$it" } +
            listOf("welcome", "track", "share").flatMap { page -> listOf("title", "subtitle", "description").map { "onboarding.$page.$it" } }
        assertEquals(emptyList(), names - Texts.of(AppLanguage.English).keys)
    }
}
