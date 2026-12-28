package care.eleva.peediary.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.app.LocalWindowSize
import care.eleva.peediary.app.TabPage
import care.eleva.peediary.app.TextScale
import care.eleva.peediary.app.WindowSize
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.model.dayIn
import care.eleva.peediary.core.rules.DayTotals
import care.eleva.peediary.core.rules.TimePeriod
import care.eleva.peediary.design.*

/** Whether the chosen entry shows beside the list. */
@Composable
fun historyFitsTwoPanes(): Boolean {
    val window = LocalWindowSize.current
    // Cards wrap their text, so panes grow less than the text does
    return window.isExpanded && WindowSize.fitsTwoPanes(window.width - WindowSize.RAIL_WIDTH, 1 + (TextScale.current - 1) * 0.5f, 320f)
}

/** The chosen entry, while it is in the diary and in the list. */
private fun AppModel.chosenEntry(): DiaryEntry? = history.entry?.let(diary::entry)
    ?.takeIf { it.instant.dayIn(diary.zone) == history.day && (history.filter == null || history.filter == it.type) }

/**
 * One day at a time: the calendar, the filters and the day's entries by the
 * parts of the day. On a wide window, the chosen entry beside them.
 */
@Composable
fun HistoryScreen() {
    val app = LocalApp.current
    val history = app.history
    val hasTwoPanes = historyFitsTwoPanes()
    val chosen = app.chosenEntry()
    LaunchedEffect(hasTwoPanes) {
        val folded = history.showedDetails && !hasTwoPanes
        history.showedDetails = hasTwoPanes
        when {
            hasTwoPanes -> Unit
            // Folding keeps the open entry in view
            folded && chosen != null && app.router.sheet == null -> app.router.edit(chosen)
            // Back from the form nothing stays chosen
            app.router.sheet == null -> history.entry = null
        }
    }
    fun choose(entry: DiaryEntry) {
        history.entry = entry.id
        if (!hasTwoPanes) app.router.edit(entry)
    }
    TabPage(app.texts["tabs.history"]) { padding ->
        Row(
            Modifier.fillMaxSize().padding(padding).wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = if (hasTwoPanes) ContentWidth.twoPanes else ContentWidth.page),
        ) {
            val list = if (hasTwoPanes) Modifier.weight(1f).widthIn(max = 520.dp) else Modifier.weight(1f)
            // Each side is read to its end before the other
            DayPane(list.semantics { isTraversalGroup = true }, chosen?.id.takeIf { hasTwoPanes }, ::choose)
            if (hasTwoPanes) {
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                EntryDetail(chosen, Modifier.weight(1f).fillMaxHeight().semantics { isTraversalGroup = true })
            }
        }
    }
}

@Composable
private fun DayPane(modifier: Modifier, chosen: String?, choose: (DiaryEntry) -> Unit) {
    val app = LocalApp.current
    val history = app.history
    val window = LocalWindowSize.current
    val scroll = rememberScrollState()
    val taps = app.router.scrollsToTop
    val firstTaps = remember { taps }
    LaunchedEffect(taps) { if (taps != firstTaps) scroll.animateScrollTo(0) }

    val entries = remember(app.diary, history.day, history.filter) {
        app.diary.entriesByDay[history.day].orEmpty()
            .filter { history.filter == null || it.type == history.filter }.sortedBy { it.instant }
    }
    val header = @Composable {
        CalendarHeader()
        FilterChips()
        DayHeader()
    }
    // On its side, or with very large text, there is no room to keep the calendar in place
    val headerScrolls = window.isShort || TextScale.isHuge
    Column(modifier.fillMaxHeight()) {
        if (!headerScrolls) header()
        BoxWithConstraints(Modifier.weight(1f)) {
            val height = maxHeight
            Column(Modifier.fillMaxSize().testTag("history-scroll").verticalScroll(scroll)) {
                if (headerScrolls) header()
                if (entries.isEmpty()) {
                    // The hint needs the room between the text in the middle and the "+"
                    val hasHint = window.isCompact && !headerScrolls && height > 360.dp * maxOf(1f, TextScale.current)
                    Column(Modifier.fillMaxWidth().heightIn(min = if (headerScrolls) 0.dp else height), Arrangement.SpaceBetween) {
                        Spacer(Modifier)
                        EmptyDay()
                        if (hasHint) AddHint(Modifier.align(Alignment.End)) else Spacer(Modifier)
                    }
                } else {
                    val byPeriod = entries.groupBy { TimePeriod.of(it.instant.atZone(app.diary.zone).hour) }
                    Column(
                        // Nothing stays under the "+"
                        Modifier.padding(bottom = if (window.isCompact) 88.dp else Space.xl), Arrangement.spacedBy(Space.sm),
                    ) {
                        for ((period, inPeriod) in byPeriod) key(period) { Period(period, inPeriod, chosen, choose) }
                    }
                }
            }
        }
    }
}

/** Points at the "+". In the rail of a wide window it is at the top. */
@Composable
private fun AddHint(modifier: Modifier) {
    Column(modifier.clearAndSetSemantics {}.padding(end = Space.lg, bottom = 80.dp), horizontalAlignment = Alignment.End) {
        Text(LocalApp.current.texts["history.tapToAdd"], color = Palette.inkSecondary, style = MaterialTheme.typography.bodyMedium)
        Glyph(R.drawable.ic_chevron_double_down, 24.dp, Palette.inkSecondary, Modifier.padding(top = Space.xs, end = Space.lg))
    }
}

@Composable
private fun EmptyDay() {
    val app = LocalApp.current
    val t = app.texts
    Column(
        Modifier.fillMaxWidth().padding(Space.xl), Arrangement.spacedBy(Space.sm), Alignment.CenterHorizontally,
    ) {
        Glyph(R.drawable.ic_calendar_blank_outline, 56.dp, Palette.inkTertiary)
        Text(
            t["history.noDataForDay"], Modifier.semantics { heading() }, Palette.inkSecondary,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge,
        )
        Text(
            t[if (app.history.day == app.diary.today) "history.startTracking" else "history.noEntriesForDate"], color = Palette.inkSecondary,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** "Today", "Yesterday" or the date, with the day's totals: one heading. */
@Composable
private fun DayHeader() {
    val app = LocalApp.current
    val t = app.texts
    val formats = app.formats
    val day = app.history.day
    val date = formats.weekdayAndDay(day)
    val title = when (day) {
        app.diary.today -> t["history.today"]
        app.diary.today.minusDays(1) -> t["history.yesterday"]
        else -> date.capitalized
    }
    val entries = app.diary.entriesByDay[day].orEmpty()
    val totals = DayTotals.of(day, entries, app.diary.zone)
    val label = spoken(title, date.takeIf { title != it.capitalized }, app.spokenTotals(totals).takeIf { entries.isNotEmpty() })
    AdaptiveRow(
        Modifier.testTag("history-day-title").padding(horizontal = Space.lg).padding(top = Space.xs, bottom = Space.sm).spokenAs(label, isHeading = true),
        start = { Text(title, style = MaterialTheme.typography.titleMedium) },
        end = {
            if (entries.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                    Stat(EntryType.Urination, formats.number(totals.visits))
                    Stat(EntryType.Fluid, "${formats.number(totals.fluids)} ml")
                    if (totals.leaks > 0) Stat(EntryType.Leak, formats.number(totals.leaks))
                }
            }
        },
    )
}

@Composable
private fun Stat(type: EntryType, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Glyph(type.icon, 16.dp, type.accent.color)
        Text(value, color = if (type == EntryType.Leak) type.accent.color else Palette.ink, style = MaterialTheme.typography.labelLarge)
    }
}

/** "8 bathroom visits, 1780 millilitres, 1 leak". */
fun AppModel.spokenTotals(totals: DayTotals): String = spoken(
    texts.count("a11y.history.voidCount", totals.visits),
    texts.count("a11y.history.millilitres", totals.fluids.toInt(), shown = formats.number(totals.fluids)),
    texts.count("a11y.history.leakCount", totals.leaks).takeIf { totals.leaks > 0 },
)

/** A part of the day, which opens and closes. */
@Composable
private fun Period(period: TimePeriod, entries: List<DiaryEntry>, chosen: String?, choose: (DiaryEntry) -> Unit) {
    val app = LocalApp.current
    val history = app.history
    val name = app.texts["timePeriod.${period.key}"]
    val isOpen = period in history.expanded
    val turn by animateFloatAsState(if (isOpen) 180f else 0f)
    Column {
        Box {
            Row(
                Modifier.fillMaxWidth().clickable { history.toggle(period) }.disclosure(isOpen) { history.toggle(period) }
                    .testTag("history-period-${period.key}").heightIn(min = Space.touch).padding(horizontal = Space.lg)
                    .spokenAs(spoken(name, app.texts.count("a11y.history.entryCount", entries.size)), isHeading = true),
                Arrangement.spacedBy(Space.sm), Alignment.CenterVertically,
            ) {
                Glyph(period.icon, 18.dp, period.color)
                Row(
                    if (TextScale.isHuge) Modifier.weight(1f) else Modifier, Arrangement.spacedBy(Space.sm), Alignment.CenterVertically,
                ) {
                    Text(name, Modifier.weight(1f, fill = false), Palette.inkSecondary, style = MaterialTheme.typography.titleSmall)
                    Text(
                        app.formats.number(entries.size),
                        Modifier.background(Palette.line, CircleShape).padding(horizontal = Space.sm, vertical = Space.xxs),
                        Palette.inkSecondary, style = MaterialTheme.typography.labelMedium,
                    )
                }
                if (!TextScale.isHuge) Box(Modifier.weight(1f)) { RowSeparator() }
                Glyph(R.drawable.ic_chevron_down, 20.dp, Palette.inkSecondary, Modifier.rotate(turn))
            }
        }
        AnimatedVisibility(isOpen) {
            Column {
                for (entry in entries) key(entry.id) {
                    TimelineRow(entry, entry == entries.first(), entry == entries.last(), entry.id == chosen) { choose(entry) }
                }
            }
        }
    }
}

// Filters

@Composable
private fun FilterChips() {
    val scroll = rememberScrollState()
    Row(
        Modifier.fillMaxWidth().fadedEdges(scroll).horizontalScroll(scroll).padding(horizontal = Space.lg).selectableGroup(),
        Arrangement.spacedBy(Space.sm),
    ) {
        for (type in listOf(null) + EntryType.entries) Chip(type)
    }
}

@Composable
private fun Chip(type: EntryType?) {
    val app = LocalApp.current
    val haptics = rememberHaptics()
    val isSelected = app.history.filter == type
    val label = app.texts[if (type == null) "history.all" else "entry.${type.code}"]
    val count = remember(app.diary) { app.diary.entries.count { type == null || it.type == type } }
    val intoView = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val fade = with(LocalDensity.current) { FADE.toPx() }
    LaunchedEffect(isSelected, size) {
        // Clear of the faded edges
        if (isSelected) intoView.bringIntoView(Rect(-fade, 0f, size.width + fade, size.height.toFloat()))
    }
    val icon = if (isSelected) R.drawable.ic_check else type?.icon ?: R.drawable.ic_format_list_bulleted
    FilterChip(
        isSelected,
        {
            if (!isSelected) haptics.selection()
            app.history.filter = type
        },
        { Text(if (count > 0) "$label  ${app.formats.number(count)}" else label) },
        Modifier.bringIntoViewRequester(intoView).onSizeChanged { size = it }.testTag("filter-${type?.code ?: "all"}")
            .semantics { role = Role.RadioButton; contentDescription = spoken(label, app.texts.count("a11y.history.entryCount", count)) },
        leadingIcon = { Glyph(icon, 18.dp, if (isSelected) Palette.tealDark else type?.accent?.color ?: Palette.inkSecondary) },
        colors = chipColors(),
    )
}

private val FADE = 28.dp

/** Shows that there is more on that side. */
private fun Modifier.fadedEdges(scroll: ScrollState) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val width = FADE.toPx()
    val clear = listOf(Color.Transparent, Color.Black)
    if (scroll.value > 5) drawRect(Brush.horizontalGradient(clear, 0f, width), size = Size(width, size.height), blendMode = BlendMode.DstIn)
    if (scroll.value < scroll.maxValue - 5) {
        val start = size.width - width
        drawRect(
            Brush.horizontalGradient(clear.reversed(), start, size.width), Offset(start, 0f), Size(width, size.height), blendMode = BlendMode.DstIn,
        )
    }
}
