package care.eleva.peediary.core

import java.io.File
import java.util.Locale
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory

/**
 * The date patterns Android gives for the languages of the contract. On a
 * phone they come from the system; the same checks run there too.
 */
fun androidPatterns(locale: Locale, skeleton: String): String = when (skeleton) {
    "hm" -> "h:mm a"
    "h" -> "h a"
    "yMMMMEEEEd" -> when {
        locale.language != "en" -> "EEEE, d 'de' MMMM 'de' y"
        locale.country == "US" -> "EEEE, MMMM d, y"
        else -> "EEEE, d MMMM y"
    }
    else -> error("No pattern for $skeleton")
}

val contract = ContractChecks({ File(System.getProperty("contract"), it).readText() }, ::androidPatterns)

class ContractTest {
    @TestFactory
    fun shared(): List<DynamicTest> = with(contract) {
        listOf(
            dynamicTest("entries", ::entries), dynamicTest("reading backups", ::readingBackups),
            dynamicTest("writing backups", ::writingBackups), dynamicTest("edits", ::edits),
            dynamicTest("reminders", ::reminders), dynamicTest("goal values", ::goalValues),
            dynamicTest("greetings", ::greetings), dynamicTest("launch", ::launch),
            dynamicTest("formats", ::formats), dynamicTest("texts", ::texts),
        )
    }

    @TestFactory
    fun byTimeZone(): List<DynamicTest> = with(contract) {
        val checks = mapOf(
            "days" to ::days, "streaks" to ::streaks, "goals" to ::goals, "insights" to ::insights,
            "export ranges" to ::exportRanges, "csv" to ::csv, "json" to ::json,
        )
        zones.flatMapIndexed { index, zone ->
            checks.map { (name, check) -> dynamicTest("$name, zone $index") { check(zone) } } +
                dynamicTest("reports, zone $index") { reports(zone) }
        }
    }
}
