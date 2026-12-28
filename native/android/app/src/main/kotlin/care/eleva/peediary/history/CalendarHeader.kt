package care.eleva.peediary.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.core.files.DayRange
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.rules.DayTotals
import care.eleva.peediary.design.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.launch

/** The days History can go to: from a year before the first entry. Always includes the one it shows. */
private fun AppModel.historyRange(): DayRange {
    val days = diary.entriesByDay.keys + diary.today + history.day
    return DayRange(days.min().minusDays(365), days.max())
}

private fun LocalDate.startOfWeek(first: DayOfWeek) = with(TemporalAdjusters.previousOrSame(first))

/** The month, and a week that swipes to the one before and after. */
@Composable
fun CalendarHeader() {
    val app = LocalApp.current
    val range = remember(app.diary, app.history.day) { app.historyRange() }
    val first = range.first.startOfWeek(app.formats.firstDayOfWeek)
    // Another first week moves every page
    key(first) { Weeks(first, range) }
}

@Composable
private fun Weeks(first: LocalDate, range: DayRange) {
    val app = LocalApp.current
    val t = app.texts
    val formats = app.formats
    val history = app.history
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    fun pageOf(day: LocalDate) = (ChronoUnit.DAYS.between(first, day) / 7).toInt()
    val pager = rememberPagerState(pageOf(history.day)) { pageOf(range.last) + 1 }
    var picksDate by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(history.day) { pager.animateScrollToPage(pageOf(history.day)) }
    fun select(day: LocalDate) {
        if (day != history.day) haptics.selection()
        history.day = day
        // The day may be the same and its week swiped away
        scope.launch { pager.animateScrollToPage(pageOf(day)) }
    }
    fun move(weeks: Int): Boolean {
        val page = pager.currentPage + weeks
        if (page !in 0 until pager.pageCount) return false
        scope.launch { pager.animateScrollToPage(page) }
        return true
    }

    LimitedTextScale(1.6f) {
        Column(Modifier.padding(bottom = Space.sm)) {
            Row(Modifier.fillMaxWidth().padding(start = Space.sm, end = Space.xs), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                val shown = first.plusWeeks(pager.targetPage.toLong())
                // The middle of the week says which month it is
                val month = formats.monthAndYear(shown.plusDays(3)).capitalized
                Row(
                    Modifier.clip(CircleShape).clickable(role = Role.Button) { picksDate = true }.testTag("history-month-picker")
                        .heightIn(min = Space.touch).padding(horizontal = Space.sm).clearAndSetSemantics {
                            contentDescription = spoken(month, t["a11y.history.chooseDateHint"])
                            // Says which week shows, also when it changes
                            stateDescription = "${formats.shortDay(shown)} – ${formats.shortDay(shown.plusDays(6))}"
                            liveRegion = LiveRegionMode.Polite
                        },
                    Arrangement.spacedBy(Space.sm), Alignment.CenterVertically,
                ) {
                    Glyph(R.drawable.ic_calendar_month_outline, tint = Palette.teal)
                    Text(month, style = MaterialTheme.typography.titleMedium)
                    Glyph(R.drawable.ic_chevron_down, 20.dp, Palette.inkSecondary)
                }
                if (shown != app.diary.today.startOfWeek(formats.firstDayOfWeek)) {
                    TextButton({ select(app.diary.today) }, Modifier.testTag("history-today")) { Text(t["history.today"]) }
                }
            }
            Row(Modifier.padding(horizontal = Space.sm).clearAndSetSemantics {}) {
                for (day in formats.weekdays) {
                    Text(
                        formats.weekdayLetter(day), Modifier.weight(1f), Palette.inkSecondary,
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            HorizontalPager(pager, Modifier.testTag("history-week-strip")) { page ->
                val start = first.plusWeeks(page.toLong())
                Row(Modifier.padding(horizontal = Space.sm)) {
                    for (index in 0L until 7) {
                        val day = start.plusDays(index)
                        DayCell(day, index == 0L, day.month != start.month, Modifier.weight(1f), { select(day) }, ::move)
                    }
                }
            }
        }
    }
    if (picksDate) {
        DayPicker(
            history.day, range,
            onPick = { picksDate = false; select(it) }, onDismiss = { picksDate = false },
        )
    }
}

@Composable
private fun DayCell(day: LocalDate, isFirstOfWeek: Boolean, isOtherMonth: Boolean, modifier: Modifier, select: () -> Unit, move: (Int) -> Boolean) {
    val app = LocalApp.current
    val t = app.texts
    val isSelected = day == app.history.day
    val isToday = day == app.diary.today
    val entries = app.diary.entriesByDay[day].orEmpty()
    val label = spoken(
        app.formats.weekdayAndDay(day), t["history.today"].takeIf { isToday },
        if (entries.isEmpty()) null else app.spokenTotals(DayTotals.of(day, entries, app.diary.zone)),
    )
    Column(
        modifier.clip(MaterialTheme.shapes.medium).selectable(isSelected, role = Role.Button, onClick = select).testTag("history-day-$day")
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(t["a11y.history.previousWeek"]) { move(-1) },
                    CustomAccessibilityAction(t["a11y.history.nextWeek"]) { move(1) },
                )
            }
            .spokenAs(label),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The month's name on its 1st, when a week has two
        Text(
            if (day.dayOfMonth == 1 && !isFirstOfWeek) app.formats.month(day) else " ", color = Palette.teal,
            maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall,
        )
        Box(
            Modifier.defaultMinSize(40.dp, 40.dp)
                .then(if (isSelected) Modifier.background(Palette.teal, CircleShape) else if (isToday) Modifier.border(1.5.dp, Palette.teal, CircleShape) else Modifier),
            Alignment.Center,
        ) {
            Text(
                app.formats.number(day.dayOfMonth),
                color = if (isSelected) Color.White else if (isToday) Palette.teal else if (isOtherMonth) Palette.inkTertiary else Palette.ink,
                fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.bodyLarge,
            )
        }
        Row(Modifier.height(12.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
            for (type in EntryType.entries) if (entries.any { it.type == type }) Box(Modifier.size(6.dp).drawBehind { mark(type) })
        }
    }
}

/** A shape of its own for each kind of entry: not everyone tells the colours apart. */
private fun DrawScope.mark(type: EntryType) = when (type) {
    EntryType.Urination -> drawCircle(type.fill)
    EntryType.Fluid -> drawRect(type.fill)
    EntryType.Leak -> drawPath(
        Path().apply {
            moveTo(size.width / 2, 0f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        },
        type.fill,
    )
}
