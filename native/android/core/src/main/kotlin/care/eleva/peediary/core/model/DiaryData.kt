package care.eleva.peediary.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

enum class AppLanguage(override val code: String) : Code {
    English("en"), Spanish("es"), Portuguese("pt");

    companion object {
        /**
         * The phone's language if the app has it, English otherwise. Every
         * kind of Portuguese and Spanish counts.
         */
        fun preferred(locale: Locale): AppLanguage = codeOf<AppLanguage>(locale.language) ?: English
    }
}

/** Everything the diary keeps on the phone. */
data class DiaryData(val entries: List<DiaryEntry> = emptyList(), val settings: DiarySettings = DiarySettings())

/**
 * Everything but the entries. `fluidTarget` is the user's own daily target in
 * ml, null until they set one: a suggested amount would read as advice.
 */
data class DiarySettings(
    val language: AppLanguage = AppLanguage.English,
    val fluidTarget: Double? = null,
    /** Oldest first. */
    val goalHistory: List<GoalChange> = emptyList(),
    val opensAddMenuOnLaunch: Boolean = true,
    val hasCompletedOnboarding: Boolean = false,
    val termsAcceptedVersion: String? = null,
    val termsAcceptedAt: Timestamp? = null,
    val reminders: ReminderSettings = ReminderSettings(),
) {
    /**
     * The target that applied on a day, changes made that day included.
     * Before the first change it is that change's starting value; with no
     * changes at all it is the current one.
     */
    fun fluidTargetOn(day: LocalDate, zone: ZoneId): Double? {
        val first = goalHistory.firstOrNull() ?: return fluidTarget
        val nextDay = day.plusDays(1).atStartOfDay(zone).toInstant()
        // Up to the first later change, as the other apps do: the phone's
        // clock may have been set back between two changes
        val change = goalHistory.takeWhile { it.changedAt.instant < nextDay }.lastOrNull()
        return if (change == null) first.from else change.to
    }

    /** Sets or, with null, removes the target, and records the change. */
    fun withFluidTarget(target: Double?, at: Instant): DiarySettings {
        val new = target?.takeIf { it > 0 && it.isFinite() }
        if (new == fluidTarget) return this
        return copy(fluidTarget = new, goalHistory = goalHistory + GoalChange(Timestamp(at), fluidTarget, new))
    }

    fun toJson(): JsonObject = jsonObject(
        "language" to json(language.code),
        "goals" to goalsJson(fluidTarget),
        "goalHistory" to JsonArray(goalHistory.map(GoalChange::toJson)),
        "openAddMenuOnLaunch" to json(opensAddMenuOnLaunch),
        "hasCompletedOnboarding" to json(hasCompletedOnboarding),
        "termsAcceptedVersion" to (termsAcceptedVersion?.let(::json) ?: JsonNull),
        "termsAcceptedAt" to (termsAcceptedAt?.let { json(it.text) } ?: JsonNull),
        "reminderSettings" to reminders.toJson(),
    )

    companion object {
        /** Reads stored settings, with the default for anything missing or wrong. */
        fun fromJson(value: JsonElement?, defaults: DiarySettings = DiarySettings()): DiarySettings {
            val fields = value.fields ?: return defaults
            return DiarySettings(
                language = codeOf<AppLanguage>(fields["language"].text) ?: defaults.language,
                fluidTarget = if ("goals" in fields) readFluidTarget(fields["goals"]) else defaults.fluidTarget,
                goalHistory = fields["goalHistory"]?.let { it.items.orEmpty().mapNotNull(GoalChange::fromJson) }
                    ?: defaults.goalHistory,
                opensAddMenuOnLaunch = fields["openAddMenuOnLaunch"].boolean ?: defaults.opensAddMenuOnLaunch,
                hasCompletedOnboarding = fields["hasCompletedOnboarding"].boolean ?: defaults.hasCompletedOnboarding,
                termsAcceptedVersion = fields["termsAcceptedVersion"].text ?: defaults.termsAcceptedVersion,
                termsAcceptedAt = fields["termsAcceptedAt"].text?.let(Timestamp::parse) ?: defaults.termsAcceptedAt,
                reminders = fields["reminderSettings"]?.let(ReminderSettings::fromJson) ?: defaults.reminders,
            )
        }
    }
}

/** Reads stored goals; anything that is not a positive amount is no target. */
fun readFluidTarget(goals: JsonElement?): Double? = goals.fields?.get("fluidTarget").number?.takeIf { it > 0 }

fun goalsJson(fluidTarget: Double?): JsonObject = jsonObject("fluidTarget" to json(fluidTarget))

/** A change of the fluid target: when, from what, to what. */
data class GoalChange(val changedAt: Timestamp, val from: Double?, val to: Double?) {
    fun toJson(): JsonObject = jsonObject(
        "changedAt" to json(changedAt.text),
        "goals" to goalsJson(to),
        "changes" to jsonObject("fluidTarget" to jsonObject("from" to json(from), "to" to json(to))),
    )

    companion object {
        /**
         * Reads a stored change. Null for a record that only changed the
         * visit target of earlier versions: that target no longer exists.
         */
        fun fromJson(value: JsonElement): GoalChange? {
            val fields = value.fields ?: return null
            val change = fields["changes"].fields?.get("fluidTarget") ?: return null
            return GoalChange(
                changedAt = fields["changedAt"].text?.let(Timestamp::parse) ?: return null,
                from = change.fields?.get("from").number,
                to = readFluidTarget(fields["goals"]),
            )
        }
    }
}

data class ReminderSettings(
    val enabled: Boolean = false,
    val intervalHours: Int = 3,
    val quietHoursEnabled: Boolean = true,
    val quietHoursStart: LocalTime = LocalTime.of(22, 0),
    val quietHoursEnd: LocalTime = LocalTime.of(7, 0),
) {
    /**
     * The hours of the day reminders appear: every few hours from midnight,
     * without the quiet hours.
     */
    val hours: List<Int>
        get() = if (!enabled) emptyList() else (0 until 24 step intervalHours).filter { !isQuiet(LocalTime.of(it, 0)) }

    // Quiet hours may run over midnight. The start is quiet, the end is not;
    // the same start and end mean no quiet hours.
    private fun isQuiet(time: LocalTime) = quietHoursEnabled &&
        if (quietHoursStart > quietHoursEnd) time >= quietHoursStart || time < quietHoursEnd
        else time >= quietHoursStart && time < quietHoursEnd

    fun toJson(): JsonObject = jsonObject(
        "enabled" to json(enabled),
        "intervalHours" to json(intervalHours.toDouble()),
        "quietHoursEnabled" to json(quietHoursEnabled),
        "quietHoursStart" to json(clockText(quietHoursStart.hour, quietHoursStart.minute)),
        "quietHoursEnd" to json(clockText(quietHoursEnd.hour, quietHoursEnd.minute)),
    )

    companion object {
        /** The intervals Settings offers, in hours. */
        val INTERVALS = listOf(2, 3, 4, 6)

        private val CLOCK = Regex("""([01]\d|2[0-3]):([0-5]\d)""")
        private fun time(value: JsonElement?): LocalTime? =
            value.text?.let(CLOCK::matchEntire)?.destructured?.let { (hour, minute) -> LocalTime.of(hour.toInt(), minute.toInt()) }

        /** Reads stored settings, with the default for anything missing or wrong. */
        fun fromJson(value: JsonElement?): ReminderSettings {
            val fields = value.fields ?: return ReminderSettings()
            val defaults = ReminderSettings()
            return ReminderSettings(
                enabled = fields["enabled"].boolean ?: defaults.enabled,
                intervalHours = fields["intervalHours"].whole?.takeIf { it in 1..24 } ?: defaults.intervalHours,
                quietHoursEnabled = fields["quietHoursEnabled"].boolean ?: defaults.quietHoursEnabled,
                quietHoursStart = time(fields["quietHoursStart"]) ?: defaults.quietHoursStart,
                quietHoursEnd = time(fields["quietHoursEnd"]) ?: defaults.quietHoursEnd,
            )
        }
    }
}

/** "07:05", whatever the language. */
fun clockText(hour: Int, minute: Int): String = "${two(hour)}:${two(minute)}"
internal fun two(value: Int): String = value.toString().padStart(2, '0')

fun Instant.dayIn(zone: ZoneId): LocalDate = atZone(zone).toLocalDate()

/** The entries of each local day, in the order they came. Never the UTC date. */
fun List<DiaryEntry>.byDay(zone: ZoneId): Map<LocalDate, List<DiaryEntry>> = groupBy { it.instant.dayIn(zone) }
