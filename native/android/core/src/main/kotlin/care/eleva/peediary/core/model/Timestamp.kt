package care.eleva.peediary.core.model

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * A moment written as the diary files write it: ISO 8601 in UTC, with
 * seconds, such as "2026-12-28T07:10:00.000Z". Keeps the original text, so a
 * diary that is read and saved again does not change.
 */
class Timestamp private constructor(val text: String, val instant: Instant) {
    constructor(instant: Instant) : this(FORMAT.format(instant.truncatedTo(ChronoUnit.MILLIS).atOffset(ZoneOffset.UTC)), instant.truncatedTo(ChronoUnit.MILLIS))

    override fun equals(other: Any?) = other is Timestamp && other.text == text
    override fun hashCode() = text.hashCode()
    override fun toString() = text

    companion object {
        private val FORMAT = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'")
        private val SHAPE = Regex("""(\d{4})-(\d\d)-(\d\d)T(\d\d):(\d\d):(\d\d)(?:\.(\d+))?Z""")

        /**
         * Null unless the text is a real UTC date and time ending in "Z".
         * (Instant.parse also accepts offsets and 24:00.)
         */
        fun parse(text: String): Timestamp? {
            val match = SHAPE.matchEntire(text) ?: return null
            val (year, month, day, hour, minute, second, fraction) = match.destructured
            return try {
                val time = LocalDateTime.of(
                    year.toInt(), month.toInt(), day.toInt(), hour.toInt(), minute.toInt(), second.toInt(),
                    fraction.padEnd(3, '0').take(3).toInt() * 1_000_000,
                )
                Timestamp(text, time.toInstant(ZoneOffset.UTC))
            } catch (_: DateTimeException) {
                null
            }
        }
    }
}
