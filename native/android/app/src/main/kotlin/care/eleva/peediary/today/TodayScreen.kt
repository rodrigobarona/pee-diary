package care.eleva.peediary.today

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.app.LocalWindowSize
import care.eleva.peediary.app.Sheet
import care.eleva.peediary.app.TabPage
import care.eleva.peediary.app.TextScale
import care.eleva.peediary.app.WindowSize
import care.eleva.peediary.core.model.Details
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.rules.DayTotals
import care.eleva.peediary.core.rules.Greeting
import care.eleva.peediary.core.rules.TimePeriod
import care.eleva.peediary.design.*
import java.time.LocalTime
import kotlinx.coroutines.launch

/** Today's totals, the day by its parts, and the summary of the last week or month. */
@Composable
fun TodayScreen() {
    val app = LocalApp.current
    val window = LocalWindowSize.current
    val scale = TextScale.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var period by rememberSaveable { mutableStateOf(SummaryPeriod.Week) }
    val entries = app.diary.entriesByDay[app.diary.today].orEmpty()
    val hasTwoPanes = window.isExpanded && WindowSize.fitsTwoPanes(window.width - WindowSize.RAIL_WIDTH - 32, scale, SIDE_PANE)

    // Where the summary starts, inside the content
    var panesTop by remember { mutableFloatStateOf(0f) }
    var summaryTop by remember { mutableFloatStateOf(0f) }
    val taps = app.router.scrollsToTop
    val firstTaps = remember { taps }
    LaunchedEffect(taps) { if (taps != firstTaps) scroll.animateScrollTo(0) }

    TabPage(app.texts["tabs.home"]) { padding ->
        Column(
            Modifier.fillMaxSize().testTag("today-scroll").scrollingPage(scroll, padding)
                .column(if (hasTwoPanes) ContentWidth.twoPanes else ContentWidth.page)
                .padding(horizontal = Space.lg).padding(top = Space.sm)
                // Nothing stays under the "+"
                .padding(bottom = if (window.isCompact) 88.dp else Space.xl),
        ) {
            Header { scope.launch { scroll.animateScrollTo((panesTop + summaryTop).toInt()) } }
            if (entries.isEmpty()) EmptyHint(window.isCompact)
            val summary = Modifier.onPlaced { summaryTop = it.positionInParent().y }
            if (hasTwoPanes) {
                Row(Modifier.onPlaced { panesTop = it.positionInParent().y }, Arrangement.spacedBy(Space.xl)) {
                    // Each side is read to its end before the other
                    Column(Modifier.weight(1f).semantics { isTraversalGroup = true }, Arrangement.spacedBy(Space.xl)) {
                        TodayTotals(entries)
                        Box(summary) { SummarySection(period) { period = it } }
                    }
                    val share = (window.width - WindowSize.RAIL_WIDTH) * 0.38f
                    Box(Modifier.width(share.coerceIn(SIDE_PANE * maxOf(1f, scale), maxOf(400f, SIDE_PANE * scale)).dp).semantics { isTraversalGroup = true }) {
                        TodayActivity(entries)
                    }
                }
            } else {
                Column(Modifier.onPlaced { panesTop = it.positionInParent().y }, Arrangement.spacedBy(Space.xl)) {
                    TodayTotals(entries)
                    TodayActivity(entries)
                    Box(summary) { SummarySection(period) { period = it } }
                }
            }
        }
    }
}

private const val SIDE_PANE = 300f

@Composable
private fun Header(showSummary: () -> Unit) {
    val app = LocalApp.current
    val greeting = Greeting.at(LocalTime.now(app.formats.zone).hour, app.language)
    AdaptiveRow(
        Modifier.padding(bottom = Space.lg),
        start = {
            Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.xxs)) {
                Text(app.texts["greeting.${greeting.key}"], color = Palette.inkSecondary, style = MaterialTheme.typography.bodyMedium)
                Text(app.formats.weekdayAndDay(app.diary.today).capitalized, style = MaterialTheme.typography.titleMedium)
            }
        },
        end = { StreakBadge(app.diary.streak.count, showSummary) },
    )
}

@Composable
private fun EmptyHint(isCompact: Boolean) {
    val app = LocalApp.current
    Column(
        Modifier.padding(bottom = Space.lg).fillMaxWidth().card().padding(Space.lg).semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(Space.xs), Alignment.CenterHorizontally,
    ) {
        Text(app.texts["home.noEntries"], textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        // "The + button below": in the rail it is at the top
        if (isCompact) {
            Text(app.texts["home.addFirst"], color = Palette.inkSecondary, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Days in a row with entries. One neutral colour whatever the number: more is not healthier. */
@Composable
private fun StreakBadge(days: Int, onClick: () -> Unit) {
    if (days == 0) return
    val app = LocalApp.current
    val t = app.texts
    val number = app.formats.number(days)
    // The badge is lower than what a finger needs
    Box(Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).heightIn(min = Space.touch), Alignment.Center) {
        Row(
            Modifier.spokenAs(spoken(t.count("a11y.today.streak", days, shown = number), t["a11y.today.streakHint"]))
                .background(Accent.amber.container, CircleShape).heightIn(min = 32.dp).padding(horizontal = Space.md, vertical = Space.xs),
            Arrangement.spacedBy(Space.xs), Alignment.CenterVertically,
        ) {
            Glyph(R.drawable.ic_fire, 18.dp, Accent.amber.color)
            Text(
                "$number ${t[if (days == 1) "streak.day" else "streak.days"]}",
                color = Accent.amber.color, style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

// Totals

@Composable
private fun TodayTotals(entries: List<DiaryEntry>) {
    val app = LocalApp.current
    val t = app.texts
    val formats = app.formats
    val totals = remember(entries, app.diary) { DayTotals.of(app.diary.today, entries, app.diary.zone) }
    val target = app.diary.settings.fluidTarget
    val value = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
    Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
        val fluids = formats.number(totals.fluids)
        val fluidsLabel = t["home.summary.fluids"]
        TotalCard(
            EntryType.Fluid, fluidsLabel,
            if (target == null) t["a11y.today.statFluids", "label" to fluidsLabel, "value" to fluids]
            else t["a11y.today.statWithTarget", "label" to fluidsLabel, "value" to fluids, "target" to formats.number(target)],
            below = target?.let { { TargetBar((totals.fluids / it).toFloat()) } },
        ) {
            Row {
                Text(fluids + if (target == null) " ml" else "", Modifier.alignByBaseline(), EntryType.Fluid.accent.color, style = value)
                if (target != null) {
                    Text("/${formats.number(target)} ml", Modifier.alignByBaseline(), Palette.inkSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        val visits = formats.number(totals.visits)
        TotalCard(EntryType.Urination, t["home.summary.voids"], spoken(t["home.summary.voids"], visits)) {
            Text(visits, color = EntryType.Urination.accent.color, style = value)
        }
        val leaks = if (totals.leaks == 0) t["home.noLeaks"] else formats.number(totals.leaks)
        TotalCard(EntryType.Leak, t["home.summary.leaks"], spoken(t["home.summary.leaks"], leaks)) {
            if (totals.leaks > 0) Text(leaks, style = value) else Text(
                leaks, Modifier.background(Palette.muted, CircleShape).padding(horizontal = Space.md, vertical = Space.xs),
                Palette.inkSecondary, style = MaterialTheme.typography.bodyMedium,
            )
        }
        LinkButton(t[if (target == null) "home.setTarget" else "home.editGoals"], R.drawable.ic_target) { app.router.sheet = Sheet.Goals }
    }
}

/** A total of the day. It opens a menu: the entries in History, or a new one. */
@Composable
private fun TotalCard(type: EntryType, label: String, spokenLabel: String, below: (@Composable () -> Unit)? = null, value: @Composable () -> Unit) {
    val app = LocalApp.current
    val t = app.texts
    var isOpen by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.fillMaxWidth().card().clickable(role = Role.DropdownList) { isOpen = true }.testTag("today-total-${type.code}")
                .padding(Space.lg).spokenAs(spoken(spokenLabel, t["a11y.today.statHint"])),
            Arrangement.spacedBy(Space.md),
        ) {
            AdaptiveRow(
                spacing = Space.md,
                start = {
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.md), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(type.icon, type.accent, 36.dp)
                        Text(label, style = MaterialTheme.typography.titleMedium)
                    }
                },
                end = value,
            )
            below?.invoke()
        }
        DropdownMenu(isOpen, { isOpen = false }, Modifier.semantics { testTagsAsResourceId = true }) {
            DropdownMenuItem(
                { Text(t["home.viewInHistory"]) }, { isOpen = false; app.showHistory(app.diary.today, filter = type) },
                Modifier.testTag("total-history"), leadingIcon = { Glyph(R.drawable.ic_history) },
            )
            DropdownMenuItem(
                { Text(t["home.addNew"]) }, { isOpen = false; app.router.add(type) },
                Modifier.testTag("total-add"), leadingIcon = { Glyph(R.drawable.ic_plus) },
            )
        }
    }
}

/** How far today's drinks are towards the user's own target. */
@Composable
private fun TargetBar(progress: Float) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(600))
    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Palette.line)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(shown).background(Palette.coral, CircleShape))
    }
}

// Activity

/** Today by its parts. Each opens in History. */
@Composable
private fun TodayActivity(entries: List<DiaryEntry>) {
    val app = LocalApp.current
    val byPeriod = remember(entries, app.diary.zone) { entries.groupBy { TimePeriod.of(it.instant.atZone(app.diary.zone).hour) } }
    Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
        Text(app.texts["home.todayActivity"], Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Column(Modifier.fillMaxWidth().card()) {
            for (period in TimePeriod.entries) {
                if (period != TimePeriod.entries.first()) RowSeparator()
                PeriodRow(period, byPeriod[period].orEmpty())
            }
        }
    }
}

@Composable
private fun PeriodRow(period: TimePeriod, entries: List<DiaryEntry>) {
    val app = LocalApp.current
    val t = app.texts
    val formats = app.formats
    val name = t["timePeriod.${period.key}"]
    val visits = entries.count { it.type == EntryType.Urination }
    val drinks = entries.mapNotNull { (it.details as? Details.Fluid)?.amount }
    val amount = formats.number(drinks.sum())
    val leaks = entries.count { it.type == EntryType.Leak }
    val label = spoken(
        name,
        t["a11y.today.timeRange", "start" to formats.hour(period.hours.first), "end" to formats.hour(period.end)],
        t.count("a11y.today.voids", visits).takeIf { visits > 0 },
        t.count("a11y.today.drinks", drinks.size, "amount" to amount).takeIf { drinks.isNotEmpty() },
        t.count("a11y.today.leaks", leaks).takeIf { leaks > 0 },
        t["timePeriod.noEntries"].takeIf { entries.isEmpty() },
    )
    Column(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = t["home.viewInHistory"], role = Role.Button) { app.showHistory(app.diary.today, period = period) }
            .testTag("today-period-${period.key}").padding(horizontal = Space.lg, vertical = Space.md).spokenAs(label),
        Arrangement.spacedBy(Space.sm),
    ) {
        AdaptiveRow(
            start = {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(period.icon, 24.dp, Palette.teal)
                    Text(name, style = MaterialTheme.typography.titleMedium)
                }
            },
            end = { Text(formats.hours(period.hours.first, period.end), color = Palette.inkSecondary, style = MaterialTheme.typography.bodySmall) },
        )
        // To where the name starts; nothing when large text needs the width
        val indent = Modifier.padding(start = if (TextScale.isHuge) 0.dp else 32.dp)
        if (entries.isEmpty()) {
            Text(t["timePeriod.noEntries"], indent, Palette.inkSecondary, style = MaterialTheme.typography.bodyMedium)
        } else {
            FlowRow(indent, Arrangement.spacedBy(Space.lg), Arrangement.spacedBy(Space.xs)) {
                if (visits > 0) Count(EntryType.Urination, visits)
                if (drinks.isNotEmpty()) Count(EntryType.Fluid, drinks.size, "($amount ml)")
                if (leaks > 0) Count(EntryType.Leak, leaks)
            }
        }
    }
}

@Composable
private fun Count(type: EntryType, count: Int, detail: String? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Glyph(type.icon, 18.dp, type.accent.color)
        Text(
            "×${LocalApp.current.formats.number(count)}", color = if (type == EntryType.Leak) type.accent.color else Palette.ink,
            style = MaterialTheme.typography.labelLarge,
        )
        if (detail != null) Text(detail, color = Palette.inkSecondary, style = MaterialTheme.typography.bodySmall)
    }
}
