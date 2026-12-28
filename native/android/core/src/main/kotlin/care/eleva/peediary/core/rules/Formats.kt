package care.eleva.peediary.core.rules

import care.eleva.peediary.core.model.AppLanguage
import care.eleva.peediary.core.model.clockText
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoField
import java.util.Locale
import kotlin.math.abs

/**
 * Dates, times and numbers in words. The language is the app's; the clock,
 * the time zone and the first day of the week are the phone's.
 *
 * `patterns` gives a language's order for the parts of a date, for example
 * "EEEE, d MMMM y" for "yMMMMEEEEd". On the phone that is
 * android.text.format.DateFormat.getBestDateTimePattern.
 */
class Formats(
    val language: AppLanguage,
    region: String?,
    val uses24HourClock: Boolean,
    val zone: ZoneId,
    val firstDayOfWeek: DayOfWeek,
    private val patterns: (Locale, String) -> String,
) {
    /**
     * Portuguese and Spanish as written in Europe; English as written in the
     * phone's region (29 March or March 29).
     */
    val locale: Locale = when (language) {
        AppLanguage.Spanish -> Locale.forLanguageTag("es-ES")
        AppLanguage.Portuguese -> Locale.forLanguageTag("pt-PT")
        AppLanguage.English -> Locale.forLanguageTag(if (region.isNullOrEmpty()) "en" else "en-$region")
    }

    private val formatters = HashMap<String, DateTimeFormatter>()
    private fun formatter(skeleton: String) =
        synchronized(formatters) { formatters.getOrPut(skeleton) { build(patterns(locale, skeleton), isTime = skeleton.startsWith("h")) } }

    private fun build(pattern: String, isTime: Boolean): DateTimeFormatter {
        if (language != AppLanguage.Portuguese || !isTime) return DateTimeFormatter.ofPattern(pattern, locale)
        // Some versions of the language data write "12 da manhã" for midnight
        val builder = DateTimeFormatterBuilder()
        for (part in pattern.split(Regex("(?=a)|(?<=a)")).filter { it.isNotEmpty() }) {
            if (part == "a") builder.appendText(ChronoField.AMPM_OF_DAY, mapOf(0L to "a.m.", 1L to "p.m.")) else builder.appendPattern(part)
        }
        return builder.toFormatter(locale)
    }

    /**
     * 1504 is "1,504" in English and "1504" in Portuguese and Spanish, which
     * group only from five digits.
     */
    fun number(value: Double): String = NumberFormat.getInstance(locale).apply {
        isGroupingUsed = language == AppLanguage.English || abs(value) >= 10_000
        maximumFractionDigits = 3
    }.format(value)

    fun number(value: Int): String = number(value.toDouble())

    /** "14:05" or "2:05 PM". */
    fun time(instant: Instant): String = time(instant.atZone(zone).toLocalTime())
    fun time(time: LocalTime): String =
        if (uses24HourClock) clockText(time.hour, time.minute) else formatter("hm").format(time)

    /** "14:00–17:00" or "2 PM–5 PM". 24 is midnight at the end of the day. */
    fun hours(start: Int, end: Int): String = "${hour(start)}–${hour(end)}"
    fun hour(hour: Int): String =
        if (uses24HourClock) clockText(hour % 24, 0) else formatter("h").format(LocalTime.of(hour % 24, 0))

    /** "Monday, 28 December 2026" */
    fun fullDate(day: LocalDate): String = formatter("yMMMMEEEEd").format(day)
    /** "Monday, 28 December" */
    fun weekdayAndDay(day: LocalDate): String = formatter("MMMMEEEEd").format(day)
    /** "28 Dec" */
    fun shortDay(day: LocalDate): String = formatter("MMMd").format(day)
    /** "28 Dec 2026" */
    fun mediumDate(day: LocalDate): String = formatter("yMMMd").format(day)
    /** "December 2026" */
    fun monthAndYear(day: LocalDate): String = formatter("yMMMM").format(day)
    /** "Dec" */
    fun month(day: LocalDate): String = DateTimeFormatter.ofPattern("LLL", locale).format(day)
    /** "Monday" */
    fun weekday(day: DayOfWeek): String = day.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, locale)
    /** "M" */
    fun weekdayLetter(day: DayOfWeek): String = day.getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, locale)

    /**
     * The label under a chart bar. One letter, but three in Portuguese, where
     * S is Monday, Friday and Saturday.
     */
    fun chartWeekday(day: DayOfWeek): String {
        if (language != AppLanguage.Portuguese) return weekdayLetter(day)
        return day.getDisplayName(java.time.format.TextStyle.SHORT, locale).take(3).replaceFirstChar { it.uppercase(locale) }
    }

    /** The days of the week, starting on the phone's first day. */
    val weekdays: List<DayOfWeek> get() = (0L until 7).map(firstDayOfWeek::plus)
}
