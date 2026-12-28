package care.eleva.peediary.today

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import care.eleva.peediary.R
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.app.Sheet
import care.eleva.peediary.app.TextScale
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.rules.DayTotals
import care.eleva.peediary.core.rules.PeriodStats
import care.eleva.peediary.core.rules.TimePeriod
import care.eleva.peediary.core.rules.Trend
import care.eleva.peediary.design.*

enum class SummaryPeriod(val key: String, val days: Int) { Week("week", 7), Month("month", 30) }

/** Charts and averages of the last 7 or 30 days: counts of what was logged, without saying whether they are good. */
@Composable
fun SummarySection(period: SummaryPeriod, onPeriodChange: (SummaryPeriod) -> Unit) {
    val app = LocalApp.current
    val t = app.texts
    val diary = app.diary
    val days = remember(diary, period) { DayTotals.days(period.days * 2, diary.today, diary.entriesByDay, diary.zone) }
    val current = days.takeLast(period.days)
    val stats = remember(days) { PeriodStats.of(current, days.take(period.days), diary::fluidTargetOn) }
    val target = diary.settings.fluidTarget
    Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
        AdaptiveRow(
            start = { Title(t["insights.title"]) },
            end = { PeriodPicker(period, onPeriodChange) },
        )
        when (period) {
            SummaryPeriod.Week -> WeekChart(current, target)
            SummaryPeriod.Month -> MonthChart(current, target)
        }
        InsightCards(stats, period, hasTarget = target != null)
        if (period == SummaryPeriod.Week) {
            Title(t["insights.fluidBalance"], Modifier.padding(top = Space.md))
            BalanceChart(current)
        }
        Text(
            t["disclaimer.text"], Modifier.fillMaxWidth().padding(horizontal = Space.sm).padding(top = Space.xs), Palette.inkSecondary,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
        )
        LinkButton(t["home.exportData"], R.drawable.ic_share_variant) { app.router.sheet = Sheet.Export }
    }
}

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
private fun PeriodPicker(period: SummaryPeriod, onChange: (SummaryPeriod) -> Unit) {
    val t = LocalApp.current.texts
    val haptics = rememberHaptics()
    SingleChoiceSegmentedButtonRow(Modifier.testTag("today-period-picker").semantics { contentDescription = t["a11y.today.periodPicker"] }) {
        for ((index, option) in SummaryPeriod.entries.withIndex()) {
            SegmentedButton(
                option == period,
                {
                    if (option != period) haptics.selection()
                    onChange(option)
                },
                SegmentedButtonDefaults.itemShape(index, SummaryPeriod.entries.size), Modifier.testTag("summary-${option.key}"),
            ) { Text(t["insights.${option.key}"]) }
        }
    }
}

@Composable
private fun InsightCards(stats: PeriodStats, period: SummaryPeriod, hasTarget: Boolean) {
    val app = LocalApp.current
    val t = app.texts
    val formats = app.formats
    // Nothing when it is the same
    fun change(trend: Trend?, difference: Double?, unit: String = "") =
        if (trend == null || difference == null || difference <= 0) null else Change(trend, formats.number(difference) + unit, period)

    val cards = listOfNotNull<@Composable (Modifier) -> Unit>(
        {
            InsightCard(
                t["insights.avgFluids"], "${formats.number(stats.averageFluids)} ml", EntryType.Fluid.icon, EntryType.Fluid.accent, it,
                change = change(stats.comparison?.fluids, stats.comparison?.fluidsDifference, " ml"),
            )
        },
        {
            InsightCard(
                t["insights.avgVoids"], formats.number(stats.averageVisits), EntryType.Urination.icon, EntryType.Urination.accent, it,
                change = change(stats.comparison?.visits, stats.comparison?.visitsDifference),
            )
        },
        if (!hasTarget) null else {
            {
                InsightCard(
                    t["insights.fluidGoalReached"], "${stats.daysOnTarget}/${stats.days}", R.drawable.ic_trophy_outline, Accent.amber, it,
                    spokenValue = t["a11y.today.daysOf", "count" to "${stats.daysOnTarget}", "total" to "${stats.days}"],
                )
            }
        },
    )
    Column(Modifier.testTag("today-insight-cards"), Arrangement.spacedBy(Space.sm)) {
        if (TextScale.isLarge) {
            for (card in cards) card(Modifier)
        } else {
            Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(Space.sm)) {
                for (card in cards) card(Modifier.weight(1f).fillMaxHeight())
            }
        }
        InsightCard(
            t["insights.nightVoidsBetween", "range" to formats.hours(DayTotals.NIGHT_START, DayTotals.NIGHT_END)],
            formats.number(stats.nightVisits), TimePeriod.Night.icon, Accent.indigo, Modifier,
            subtitle = t["insights.nightVoidsAvg", "value" to formats.number(stats.averageNightVisits)],
        )
    }
}

private class Change(val trend: Trend, val difference: String, val period: SummaryPeriod)

/** One figure of the summary. */
@Composable
private fun InsightCard(
    title: String, value: String, icon: Int, accent: Accent, modifier: Modifier,
    spokenValue: String = value, change: Change? = null, subtitle: String? = null,
) {
    val t = LocalApp.current.texts
    val spokenChange = change?.let { t[if (it.trend == Trend.Up) "a11y.today.trendUp" else "a11y.today.trendDown", "value" to it.difference] }
    Column(
        modifier.fillMaxWidth().card().padding(horizontal = Space.sm, vertical = Space.md)
            .spokenAs(spoken(title, spokenValue, spokenChange ?: subtitle)),
        Arrangement.spacedBy(Space.xs), Alignment.CenterHorizontally,
    ) {
        IconBadge(icon, accent)
        Text(value, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
        Detail(title)
        if (change != null) {
            // One neutral colour: more or less is neither good nor bad
            val since = t[if (change.period == SummaryPeriod.Week) "insights.vsLastWeek" else "insights.vsLastMonth"]
            Text(
                buildAnnotatedString {
                    appendInlineContent("trend")
                    append(" ${change.difference} $since")
                },
                color = Palette.inkSecondary, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
                inlineContent = mapOf("trend" to InlineTextContent(Placeholder(14.sp, 14.sp, PlaceholderVerticalAlign.TextCenter)) {
                    Glyph(if (change.trend == Trend.Up) R.drawable.ic_trending_up else R.drawable.ic_trending_down, modifier = Modifier.fillMaxSize())
                }),
            )
        } else if (subtitle != null) {
            Detail(subtitle)
        }
    }
}

@Composable
private fun Detail(text: String) =
    Text(text, color = Palette.inkSecondary, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
