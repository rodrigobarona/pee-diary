package care.eleva.peediary.data

import android.content.Context
import android.content.res.Resources
import android.text.format.DateFormat
import androidx.core.text.util.LocalePreferences
import care.eleva.peediary.core.model.AppLanguage
import care.eleva.peediary.core.rules.Formats
import java.time.DayOfWeek
import java.time.ZoneId

/** Dates and numbers with the phone's settings now. They can change while the app runs. */
fun deviceFormats(context: Context, language: AppLanguage): Formats = Formats(
    language = language,
    // The phone's region, not the one of a language chosen for this app
    region = Resources.getSystem().configuration.locales[0].country,
    uses24HourClock = DateFormat.is24HourFormat(context),
    zone = ZoneId.systemDefault(),
    firstDayOfWeek = when (LocalePreferences.getFirstDayOfWeek(Resources.getSystem().configuration.locales[0])) {
        LocalePreferences.FirstDayOfWeek.SUNDAY -> DayOfWeek.SUNDAY
        LocalePreferences.FirstDayOfWeek.SATURDAY -> DayOfWeek.SATURDAY
        LocalePreferences.FirstDayOfWeek.FRIDAY -> DayOfWeek.FRIDAY
        else -> DayOfWeek.MONDAY
    },
    patterns = DateFormat::getBestDateTimePattern,
)
