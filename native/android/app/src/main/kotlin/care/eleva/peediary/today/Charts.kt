package care.eleva.peediary.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.app.TextScale
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.rules.DayTotals
import care.eleva.peediary.core.rules.WeekAverages
import care.eleva.peediary.design.*
import java.time.LocalDate
import kotlin.math.max

/** Two bars side by side, from 0 to 1, and what they stand for in words. */
private data class Pair(
    val day: LocalDate, val left: Double, val right: Double, val label: String, val spoken: String,
    val isCurrent: Boolean = false, val hasLeak: Boolean = false,
)

/** Pairs of bars, one pair for each day or week. Each opens that day in History and says its numbers. */
@Composable
private fun PairChart(
    label: String, pairs: List<Pair>, left: Color, right: Color,
    height: Dp = 100.dp, widestBar: Dp = 16.dp, gap: Dp = 2.dp, labelLines: Int = 1, fades: Boolean = false,
) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().semantics { isTraversalGroup = true; contentDescription = label }.drawBehind {
            val bottom = height.toPx()
            drawLine(Palette.line, Offset(0f, bottom), Offset(size.width, bottom), 1.dp.toPx())
            if (fades) {
                val dashes = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                drawLine(Palette.line, Offset(0f, bottom / 2), Offset(size.width, bottom / 2), 1.dp.toPx(), pathEffect = dashes)
            }
        },
    ) {
        for (pair in pairs) {
            Column(
                Modifier.weight(1f).padding(horizontal = 2.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (pair.isCurrent) Palette.aqua else Color.Transparent)
                    .clickable(onClickLabel = app.texts["home.viewInHistory"], role = Role.Button) { app.showHistory(pair.day) }
                    .spokenAs(pair.spoken),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(height)) {
                    Row(
                        Modifier.fillMaxSize().padding(horizontal = 2.dp),
                        Arrangement.spacedBy(gap, Alignment.CenterHorizontally), Alignment.Bottom,
                    ) {
                        Bar(pair.left, left, height, widestBar, fades)
                        Bar(pair.right, right, height, widestBar, fades)
                    }
                    if (pair.hasLeak) {
                        Box(Modifier.align(Alignment.TopCenter).padding(top = 2.dp).size(8.dp).background(EntryType.Leak.fill, CircleShape))
                    }
                }
                // Months and "This week" are longer than a weekday
                LimitedTextScale(if (labelLines > 1) 1.15f else 1.3f) {
                    Text(
                        pair.label, Modifier.padding(vertical = Space.xs), if (pair.isCurrent) Palette.teal else Palette.inkSecondary,
                        fontWeight = if (pair.isCurrent) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis, maxLines = labelLines, minLines = labelLines, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.Bar(value: Double, color: Color, height: Dp, widest: Dp, fades: Boolean) {
    val shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
    val fill = if (fades) Brush.verticalGradient(listOf(color, color.copy(alpha = 0.5f))) else Brush.verticalGradient(listOf(color, color))
    Box(
        Modifier.weight(1f, fill = false).widthIn(max = widest).fillMaxWidth()
            .height(if (value > 0) max((height.value - 8) * value, 4.0).dp else 0.dp)
            .background(fill, shape)
            // Coral alone is too light to tell from the white of the card
            .border(if (value > 0) 1.dp else 0.dp, if (color == Palette.coral) Palette.coralOutline else color, shape),
    )
}

@Composable
private fun ChartCard(legend: List<kotlin.Pair<Color, String>>, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().card().padding(Space.md), Arrangement.spacedBy(Space.sm)) {
        content()
        RowSeparator()
        // The columns say what they are: this is for the eyes only
        FlowRow(
            Modifier.fillMaxWidth().clearAndSetSemantics {},
            Arrangement.spacedBy(Space.lg, Alignment.CenterHorizontally), Arrangement.spacedBy(Space.xs),
        ) {
            for ((color, text) in legend) Legend(color, text)
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(text, color = Palette.inkSecondary, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * Bathroom visits and fluids of the last 7 days. The two have scales of their
 * own: the most visits of the days, and the target or the most drunk.
 */
@Composable
fun WeekChart(days: List<DayTotals>, target: Double?) {
    val app = LocalApp.current
    val t = app.texts
    val formats = app.formats
    val mostVisits = max(days.maxOf { it.visits }, 1).toDouble()
    val mostFluids = maxOf(target ?: 0.0, days.maxOf { it.fluids }, 1.0)
    val legend = listOfNotNull(
        EntryType.Urination.fill to t["home.summary.voids"], EntryType.Fluid.fill to t["home.summary.fluids"],
        (EntryType.Leak.fill to t["home.summary.leaks"]).takeIf { days.any { it.leaks > 0 } },
    )
    ChartCard(legend) {
        PairChart(
            t["a11y.today.weeklyChart"],
            days.map { day ->
                val details = spoken(
                    t.count("a11y.today.voids", day.visits),
                    "${t["home.summary.fluids"]} ${t["a11y.today.millilitres", "amount" to formats.number(day.fluids)]}",
                    t.count("a11y.today.leaks", day.leaks).takeIf { day.leaks > 0 },
                )
                Pair(
                    day.day, day.visits / mostVisits, day.fluids / mostFluids, formats.chartWeekday(day.day.dayOfWeek),
                    t["a11y.today.chartDay", "date" to formats.weekdayAndDay(day.day), "details" to details],
                    isCurrent = day.day == days.last().day, hasLeak = day.leaks > 0,
                )
            },
            EntryType.Urination.fill, EntryType.Fluid.fill,
        )
    }
}

/** Daily averages of each week of the last 30 days. */
@Composable
fun MonthChart(days: List<DayTotals>, target: Double?) {
    val app = LocalApp.current
    val t = app.texts
    val formats = app.formats
    val weeks = remember(days, formats.firstDayOfWeek) { WeekAverages.of(days, formats.firstDayOfWeek) }
    val mostVisits = max(weeks.maxOf { it.averageVisits }, 1.0)
    val mostFluids = maxOf(target ?: 0.0, weeks.maxOf { it.averageFluids }, 1.0)
    val legend = listOfNotNull(
        EntryType.Urination.fill to t["insights.avgVoids"], EntryType.Fluid.fill to t["insights.avgFluids"],
        (EntryType.Leak.fill to t["home.summary.leaks"]).takeIf { weeks.any { it.leaks > 0 } },
    )
    val hasRoom = TextScale.current <= 1.05f
    // "22–28" over "Dec", or "26–1" over "Oct–Nov", which is "Nov" when the text is large
    fun label(week: WeekAverages): String {
        val first = formats.month(week.first)
        val last = formats.month(week.last)
        return "${week.first.dayOfMonth}–${week.last.dayOfMonth}\n${if (first == last || !hasRoom) last else "$first–$last"}"
    }
    ChartCard(legend) {
        PairChart(
            t["a11y.today.monthlyChart"],
            weeks.map { week ->
                val isCurrent = week == weeks.last()
                val details = spoken(
                    t["a11y.today.avgVoidsPerDay", "count" to formats.number(Math.round(week.averageVisits * 10) / 10.0)],
                    t["a11y.today.avgFluidsPerDay", "amount" to formats.number(Math.rint(week.averageFluids))],
                    t.count("a11y.today.leaks", week.leaks).takeIf { week.leaks > 0 },
                )
                Pair(
                    week.first, week.averageVisits / mostVisits, week.averageFluids / mostFluids,
                    if (isCurrent) t["insights.thisWeek"] else label(week),
                    t[
                        "a11y.today.chartWeek", "start" to formats.shortDay(week.first), "end" to formats.shortDay(week.last),
                        "details" to details,
                    ],
                    isCurrent, hasLeak = week.leaks > 0,
                )
            },
            EntryType.Urination.fill, EntryType.Fluid.fill, widestBar = 24.dp, gap = 4.dp, labelLines = 2,
        )
    }
}

/** Fluid intake and estimated output of the last 7 days, on one scale. */
@Composable
fun BalanceChart(days: List<DayTotals>) {
    val app = LocalApp.current
    val t = app.texts
    val formats = app.formats
    val most = max(days.maxOf { max(it.fluids, it.output) }, 1.0)
    Column(Modifier.fillMaxWidth().card().padding(Space.md), Arrangement.spacedBy(Space.md)) {
        val totals = @Composable { modifier: Modifier ->
            Total(t["insights.fluidIntake"], days.sumOf { it.fluids }, Palette.coral, modifier)
            Total(t["insights.urinationOutput"], days.sumOf { it.output }, Palette.teal, modifier)
        }
        if (TextScale.isLarge) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.lg)) { totals(Modifier.fillMaxWidth()) }
        } else {
            Row { totals(Modifier.weight(1f)) }
        }
        Text(
            t["insights.outputEstimateNote"], Modifier.fillMaxWidth().padding(horizontal = Space.sm), Palette.inkSecondary,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
        )
        PairChart(
            t["a11y.today.fluidBalanceChart"],
            days.map { day ->
                val details = t["a11y.today.intakeOutput", "intake" to formats.number(day.fluids), "output" to formats.number(day.output)]
                Pair(
                    day.day, day.fluids / most, day.output / most, formats.chartWeekday(day.day.dayOfWeek),
                    t["a11y.today.chartDay", "date" to formats.weekdayAndDay(day.day), "details" to details],
                    isCurrent = day.day == days.last().day,
                )
            },
            Palette.coral, Palette.teal, height = 120.dp, widestBar = 18.dp, gap = 4.dp, fades = true,
        )
    }
}

@Composable
private fun Total(label: String, amount: Double, color: Color, modifier: Modifier) {
    val app = LocalApp.current
    val number = app.formats.number(amount)
    Column(
        modifier.spokenAs(spoken(label, app.texts["a11y.today.millilitres", "amount" to number])),
        Arrangement.spacedBy(Space.xs), Alignment.CenterHorizontally,
    ) {
        Legend(color, label)
        Text("$number ml", style = MaterialTheme.typography.titleMedium)
    }
}
