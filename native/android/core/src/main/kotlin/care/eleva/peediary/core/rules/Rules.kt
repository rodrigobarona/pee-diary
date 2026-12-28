package care.eleva.peediary.core.rules

import care.eleva.peediary.core.model.AppLanguage
import care.eleva.peediary.core.model.dayIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** How many days in a row have entries, ending today or yesterday. */
data class Streak(val count: Int = 0, val lastDay: LocalDate? = null) {
    companion object {
        fun of(moments: Iterable<Instant>, now: Instant, zone: ZoneId): Streak {
            val days = moments.mapTo(HashSet()) { it.dayIn(zone) }
            val today = now.dayIn(zone)
            val last = listOf(today, today.minusDays(1)).firstOrNull { it in days }
                ?: return Streak(0, days.maxOrNull())
            return Streak(generateSequence(last) { it.minusDays(1) }.takeWhile { it in days }.count(), last)
        }
    }
}

/** What the app shows first, once the diary has loaded. Only ever one thing. */
enum class LaunchAction {
    Onboarding, TermsUpdate, AddMenu, None;

    companion object {
        fun of(
            hasCompletedOnboarding: Boolean, termsAcceptedVersion: String?, opensAddMenu: Boolean,
            currentTerms: String = Legal.TERMS_VERSION,
        ): LaunchAction = when {
            !hasCompletedOnboarding -> Onboarding
            termsAcceptedVersion != currentTerms -> TermsUpdate
            opensAddMenu -> AddMenu
            else -> None
        }
    }
}

object Legal {
    /**
     * Publication date of the Terms of Use the app asks people to accept.
     * Change it whenever the published terms change.
     */
    const val TERMS_VERSION = "2026-11-11"

    enum class Page(val path: String) { Privacy("privacy"), Terms("terms"), PrivacyChoices("privacy-choices") }

    fun url(page: Page, language: AppLanguage): String = "https://diary.eleva.care/${language.code}/${page.path}"
}

/** The parts of the day that group entries on Today and in History. */
enum class TimePeriod(val key: String, val hours: IntRange) {
    EarlyMorning("earlyMorning", 0..4), Morning("morning", 5..11), Afternoon("afternoon", 12..16),
    Evening("evening", 17..20), Night("night", 21..23);

    /** The hour it ends, 24 for midnight. */
    val end: Int get() = hours.last + 1

    companion object {
        fun of(hour: Int): TimePeriod = entries.first { hour in it.hours }
    }
}

enum class Greeting(val key: String) {
    Morning("morning"), Afternoon("afternoon"), Evening("evening");

    companion object {
        /** "Boa tarde" and "buenas tardes" last until 20:00. */
        fun at(hour: Int, language: AppLanguage): Greeting = when (hour) {
            in 5..11 -> Morning
            in 12 until (if (language == AppLanguage.English) 18 else 20) -> Afternoon
            else -> Evening
        }
    }
}
