package care.eleva.peediary.core

import care.eleva.peediary.core.files.*
import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.report.Report
import care.eleva.peediary.core.rules.*
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The files of native/contract, which the Expo and iPhone apps also pass.
 * Run twice: on the computer, and on Android, whose language data and Java
 * library are its own.
 */
class ContractChecks(private val read: (String) -> String, private val patterns: (Locale, String) -> String) {
    private val shared = file("cases/shared.json")
    val zones = listOf("lisbon", "azores", "new-york").map { file("cases/$it.json") }

    private fun file(path: String) = Json.parseToJsonElement(read(path))

    fun all() {
        entries(); readingBackups(); writingBackups(); edits(); reminders(); goalValues(); greetings(); launch(); formats(); texts()
        for (zone in zones) {
            days(zone); streaks(zone); goals(zone); insights(zone); exportRanges(zone); csv(zone); json(zone); reports(zone)
        }
    }

    fun entries() = shared["entries"].list.forEach {
        assertEquals(it["valid"].boolean, DiaryEntry.fromJson(it["value"]) != null, it["name"].text)
    }

    fun readingBackups() = shared["backups"].list.forEach { item ->
        val name = item["name"].text
        val expected = item["expected"]
        try {
            val backup = Backup.read(item["text"].text!!)
            assertEquals(true, expected["ok"].boolean, name)
            assertEquals(expected["skippedEntries"].whole, backup.skippedEntries, name)
            val imported = backup.replacing(DiaryData(settings = DiarySettings.fromJson(item["current"])))
            assertEquals(expected["imported"]["entries"], JsonArray(imported.entries.map { it.toJson() }), name)
            val settings = imported.settings.toJson()
            for (key in listOf("goals", "goalHistory", "language")) assertEquals(expected["imported"][key], settings[key], "$name: $key")
        } catch (error: Backup.ReadException) {
            assertEquals(expected["error"].text, error.error.name.replaceFirstChar { it.lowercase() }, name)
        }
    }

    fun writingBackups() = shared["backupsToWrite"].list.forEach { item ->
        val state = item["state"]
        val diary = DiaryData(state["entries"].list.mapNotNull(DiaryEntry::fromJson), DiarySettings.fromJson(state))
        assertEquals(item["expected"], Json.parseToJsonElement(Backup.write(diary, item["now"].instant, zones[0].zone)), item["name"].text)
    }

    fun edits() = shared["edits"].list.forEach { item ->
        val entry = DiaryEntry.fromJson(item["entry"])!!
        // Build the edited entry from its fields, as a form would
        val fields = entry.toJson() + item["set"].fields!! - item["clear"].list.map { it.text!! }.toSet()
        val edited = DiaryEntry.fromJson(JsonObject(fields))?.let { target -> entry.edited(item["now"].instant) { target } }
        val expected = item["expected"]
        assertEquals(expected["saved"].boolean, edited != null, item["name"].text)
        assertEquals(expected["entry"], (edited ?: entry).toJson(), item["name"].text)
    }

    fun reminders() = shared["reminders"].list.forEach { item ->
        val settings = ReminderSettings.fromJson(item["stored"])
        assertEquals(item["settings"], settings.toJson())
        assertEquals(item["expected"].list.map { it["hour"].whole }, settings.hours)
    }

    fun goalValues() = shared["goalValues"].list.forEach {
        assertEquals(it["expected"], goalsJson(readFluidTarget(it["stored"])))
    }

    fun greetings() = shared["greetings"].list.forEach { item ->
        val language = codeOf<AppLanguage>(item["language"].text)!!
        assertEquals(item["byHour"].list.map { it.text }, (0..23).map { Greeting.at(it, language).key })
    }

    fun launch() = shared["launch"]["cases"].list.forEach { item ->
        val state = item["state"]
        val action = LaunchAction.of(
            state["hasCompletedOnboarding"].boolean!!, state["termsAcceptedVersion"].text,
            state["openAddMenuOnLaunch"].boolean!!, shared["launch"]["currentTerms"].text!!,
        )
        assertEquals(item["expected"].text, action.name.replaceFirstChar { it.lowercase() })
    }

    fun formats() = shared["formats"].list.forEach { item ->
        val formats = formats(item["language"].text!!, Locale.forLanguageTag(item["locale"].text!!).country, item["uses24hourClock"].boolean!!, zones[0].zone)
        for (number in item["numbers"].list) assertEquals(number["text"].plain, formats.number(number["value"].number!!).plain)
        for (range in item["hourRanges"].list) {
            assertEquals(range["text"].plain.plainHours, formats.hours(range["start"].whole!!, range["end"].whole!!).plain.plainHours)
        }
    }

    fun texts() {
        for (language in AppLanguage.entries) {
            val texts = Texts.of(language)
            val overrides = if (language == AppLanguage.English) flat(file("strings/en.android.json")) else emptyMap()
            val expected = flat(file("strings/${language.code}.json"))
            assertTrue(expected.keys.containsAll(overrides.keys))
            assertEquals((expected + overrides), texts.keys.associateWith { texts[it] })
            assertEquals(Texts.of(AppLanguage.English).keys, texts.keys)
        }
    }

    private fun flat(value: JsonElement, path: String = ""): Map<String, String> = value.text?.let { mapOf(path to it) }
        ?: value.fields!!.entries.fold(emptyMap()) { all, (key, child) -> all + flat(child, if (path.isEmpty()) key else "$path.$key") }

    fun days(zone: JsonElement) {
        val days = zone["days"]
        for (item in days["dayOf"].list) assertEquals(item["day"].text, item["instant"].instant.dayIn(zone.zone).toString())
        for (item in days["startOf"].list) assertEquals(item["instant"].instant, item["day"].day.atStartOfDay(zone.zone).toInstant())
        for (item in days["add"].list) assertEquals(item["result"].day, item["day"].day.plusDays(item["amount"].whole!!.toLong()))
        for (item in days["valid"].list) {
            val day = try { LocalDate.parse(item["text"].text) } catch (_: DateTimeException) { null }
            assertEquals(item["valid"].boolean, day != null, item["text"].text)
        }
    }

    fun streaks(zone: JsonElement) = zone["streaks"].list.forEach { item ->
        val streak = Streak.of(item["timestamps"].list.map { it.instant }, item["now"].instant, zone.zone)
        assertEquals(item["expected"]["currentStreak"].whole, streak.count, item["name"].text)
        assertEquals(item["expected"]["lastActiveDate"].text, streak.lastDay?.toString(), item["name"].text)
    }

    fun goals(zone: JsonElement) = zone["goals"].list.forEach { item ->
        val name = item["name"].text
        val settings = item["steps"].list.fold(DiarySettings()) { settings, step ->
            settings.withFluidTarget(step["fluidTarget"].number, step["now"].instant)
        }
        assertEquals(item["expected"]["goals"], settings.toJson()["goals"], name)
        assertEquals(item["expected"]["goalHistory"], settings.toJson()["goalHistory"], name)
        for (day in item["onDay"].list) assertEquals(day["fluidTarget"].number, settings.fluidTargetOn(day["day"].day, zone.zone), name)
    }

    fun insights(zone: JsonElement) {
        val all = zone["insights"]["entries"].entries
        val settings = DiarySettings.fromJson(zone["insights"])
        for (item in zone["insights"]["cases"].list) {
            val name = item["name"].text
            val entries = all.filter { it.timestamp.text >= item["from"].text!! }.byDay(zone.zone)
            fun totals(count: Int, before: Int = 0) = DayTotals.days(count, item["today"].day.minusDays(before.toLong()), entries, zone.zone)
            fun stats(count: Int) = PeriodStats.of(totals(count), totals(count, before = count)) { settings.fluidTargetOn(it, zone.zone) }

            val days = item["week"]["days"].list
            assertEquals(7, days.size)
            for ((day, expected) in totals(7).zip(days)) {
                assertEquals(expected["day"].day, day.day)
                assertEquals(
                    listOf("voids", "fluids", "leaks", "output", "nightVoids").map { expected[it].number!! },
                    listOf(day.visits.toDouble(), day.fluids, day.leaks.toDouble(), day.output, day.nightVisits.toDouble()), name,
                )
            }
            assertEquals(item["week"]["stats"], stats(7).contract, name)
            assertEquals(item["month"]["stats"], stats(30).contract, name)
            for (variant in item["month"]["weeks"].list) {
                // 0 is Sunday in the files, 7 in Java
                val first = DayOfWeek.of(variant["weekStartsOn"].whole!!.let { if (it == 0) 7 else it })
                assertEquals(
                    variant["weeks"].list.map {
                        WeekAverages(it["first"].day, it["last"].day, it["avgVoids"].number!!, it["avgFluids"].number!!, it["totalLeaks"].whole!!)
                    },
                    WeekAverages.of(totals(30), first), name,
                )
            }
        }
    }

    private val PeriodStats.contract get() = jsonObject(
        "avgVoids" to json(averageVisits), "avgFluids" to json(averageFluids),
        "fluidGoalDays" to json(daysOnTarget.toDouble()), "totalDays" to json(days.toDouble()),
        "nightVoidsTotal" to json(nightVisits.toDouble()), "avgNightVoids" to json(averageNightVisits),
        "voidTrend" to comparison?.let { json(it.visits.key) }, "fluidTrend" to comparison?.let { json(it.fluids.key) },
        "voidDiff" to comparison?.let { json(it.visitsDifference) }, "fluidDiff" to comparison?.let { json(it.fluidsDifference) },
    )

    fun exportRanges(zone: JsonElement) {
        val entries = zone["csv"].list[0]["entries"].entries
        fun range(item: JsonElement) = DayRange(item["start"].instant.dayIn(zone.zone), item["end"].instant.dayIn(zone.zone))
        for (item in zone["presets"].list) {
            val preset = DayRange.Preset.entries.first { it.key == item["preset"].text }
            val range = DayRange.of(preset, entries, item["now"].instant.dayIn(zone.zone), zone.zone)
            assertEquals(range(item), range, preset.key)
            assertEquals(item["entryIds"].list.map { it.text }, range.filter(entries, zone.zone).map { it.id })
        }
        for (item in zone["customRanges"]["cases"].list) {
            assertEquals(item["entryIds"].list.map { it.text }, range(item).filter(zone["customRanges"]["entries"].entries, zone.zone).map { it.id })
        }
    }

    fun csv(zone: JsonElement) = zone["csv"].list.forEach { item ->
        val texts = Texts.of(codeOf<AppLanguage>(item["language"].text)!!)
        assertContentEquals(item["expected"].text!!.toByteArray(), CsvFile.text(item["entries"].entries, texts, zone.zone).toByteArray())
    }

    fun json(zone: JsonElement) = assertEquals(
        zone["json"]["expected"],
        Json.parseToJsonElement(JsonFile.text(zone["json"]["entries"].entries, zone["json"]["now"].instant, zone.zone)),
    )

    fun reports(zone: JsonElement) = zone["reports"].list.forEach { item ->
        val report = report(item, zone.zone)
        assertEquals(item["days"].list.size, report.days.size)
        for ((day, expected) in report.days.zip(item["days"].list)) {
            val name = "${item["name"].text}, ${item["locale"].text}, ${day.day}"
            assertEquals(expected["date"].plain.replace(",", ""), day.date.plain.replace(",", ""), name)
            assertEquals(expected["title"].text, report.texts["pdf.title"])
            assertEquals(expected["disclaimer"].text, report.texts["disclaimer.text"])
            assertEquals(expected["rows"].list.map { row -> row.list.map { it.plain } }, day.rows.map { row -> row.cells.map { it.plain } }, name)
            val totals = expected["totals"]
            assertEquals(
                Report.Totals(totals["label"].text!!, totals["fluids"].text!!, totals["voids"].text!!, totals["leaks"].text!!, totals["pain"].text!!),
                day.totals, name,
            )
        }
    }

    /** The sample reports, to lay out and draw. */
    val reports: Map<String, Report> get() = zones[0]["reports"].list.withIndex().associate { (index, item) ->
        "$index-${item["name"].text}-${item["locale"].text}" to report(item, zones[0].zone)
    }

    private fun report(item: JsonElement, zone: ZoneId): Report {
        val device = item["device"]
        val formats = formats(item["language"].text!!, device["regionCode"].text, device["uses24hourClock"].boolean!!, zone)
        return Report(item["entries"].entries, Texts.of(formats.language), formats)
    }

    fun formats(language: String, region: String?, uses24HourClock: Boolean, zone: ZoneId) =
        Formats(codeOf<AppLanguage>(language)!!, region, uses24HourClock, zone, DayOfWeek.MONDAY, patterns)
}

private operator fun JsonElement?.get(key: String): JsonElement? = fields!![key]
private val JsonElement?.list: List<JsonElement> get() = items!!
private val JsonElement?.instant: Instant get() = Timestamp.parse(text!!)!!.instant
private val JsonElement?.day: LocalDate get() = LocalDate.parse(text)
private val JsonElement?.entries: List<DiaryEntry> get() = list.map { DiaryEntry.fromJson(it)!! }
private val JsonElement.zone: ZoneId get() = ZoneId.of(this["timeZone"].text)

// Apple, Google and Node ship different versions of the same language data,
// with other kinds of space and other ways to write a.m.
private val JsonElement?.plain get() = text!!.plain
private val String.plain get() = replace('\u00A0', ' ').replace('\u202F', ' ')
private val String.plainHours get() = replace(".", "").lowercase()
