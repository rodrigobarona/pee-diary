package care.eleva.peediary.design

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.app.LocalWindowSize
import care.eleva.peediary.app.WindowRoot
import care.eleva.peediary.core.files.DayRange
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Material's calendar, in the app's language and on the phone's first day of the week. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPicker(day: LocalDate, range: DayRange, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val t = LocalApp.current.texts
    // Material counts days in UTC, whatever the phone's zone
    fun LocalDate.millis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun dayOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    val state = rememberDatePickerState(
        day.millis(), yearRange = range.first.year..range.last.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = dayOf(utcTimeMillis) in range.first..range.last
            override fun isSelectableYear(year: Int) = year in range.first.year..range.last.year
        },
    )
    val formatter = remember { DatePickerDefaults.dateFormatter() }
    DatePickerDialog(
        onDismiss,
        confirmButton = {
            TextButton({ state.selectedDateMillis?.let { onPick(dayOf(it)) } }, Modifier.testTag("picker-ok"), state.selectedDateMillis != null) {
                Text(t["common.ok"])
            }
        },
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        dismissButton = { TextButton(onDismiss) { Text(t["common.cancel"]) } },
    ) {
        // Material's own calendar and clock have no room for larger numbers
        WindowRoot {
            LimitedTextScale(1.4f) {
                DatePicker(
                    state, Modifier.verticalScroll(rememberScrollState()), formatter,
                    headline = {
                        // One line for the whole date. Material's own size loses the year in Portuguese
                        LimitedTextScale(1.1f) {
                            ProvideTextStyle(MaterialTheme.typography.headlineSmall) {
                                DatePickerDefaults.DatePickerHeadline(
                                    state.selectedDateMillis, state.displayMode, formatter,
                                    Modifier.padding(start = Space.xl, end = Space.md, bottom = Space.md),
                                )
                            }
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClockPicker(title: String, time: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val state = rememberTimePickerState(time.hour, time.minute, app.formats.uses24HourClock)
    val layout = if (LocalWindowSize.current.isShort) TimePickerLayoutType.Horizontal else TimePickerLayoutType.Vertical
    TimePickerDialog(
        onDismiss,
        confirmButton = {
            TextButton({ onPick(LocalTime.of(state.hour, state.minute)) }, Modifier.testTag("picker-ok")) { Text(app.texts["common.ok"]) }
        },
        title = { Text(title, Modifier.padding(bottom = Space.lg), style = MaterialTheme.typography.labelLarge) },
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        dismissButton = { TextButton(onDismiss) { Text(app.texts["common.cancel"]) } },
    ) {
        WindowRoot { LimitedTextScale(1.4f) { TimePicker(state, layoutType = layout) } }
    }
}
