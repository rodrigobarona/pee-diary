package care.eleva.peediary.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import care.eleva.peediary.R
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.model.GoalChange
import care.eleva.peediary.core.rules.DayTotals
import care.eleva.peediary.design.*
import care.eleva.peediary.entry.BigAmount
import care.eleva.peediary.entry.Stepper
import care.eleva.peediary.entry.moment

private const val STEP = 250.0
private val RANGE = 500.0..5_000.0

/**
 * Where the stepper starts: the user's own average of the last 7 days with
 * drinks, or 1500 ml. A place to start from, not advice.
 */
fun startingTarget(days: List<DayTotals>): Double {
    val fluids = days.map { it.fluids }.filter { it > 0 }
    if (fluids.isEmpty()) return 1_500.0
    return (Math.round(fluids.average() / STEP) * STEP).coerceIn(RANGE)
}

/** The user's own daily fluid target, if they want one. The app never recommends an amount. */
@Composable
fun GoalsSheet() {
    val app = LocalApp.current
    val t = app.texts
    val haptics = rememberHaptics()
    // Saved once, when the sheet closes or the user leaves: one change in the
    // history, not one for each tap
    var target by rememberSaveable { mutableStateOf(app.diary.settings.fluidTarget) }
    LifecycleStartEffect(Unit) { onStopOrDispose { app.store.setFluidTarget(target) } }

    SheetColumn(t["goals.title"], t["goals.description"], "goals-scroll") {
        Column(Modifier.fillMaxWidth().card().padding(Space.lg), Arrangement.spacedBy(Space.lg), Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.md), Alignment.CenterVertically,
            ) {
                IconBadge(EntryType.Fluid.icon, EntryType.Fluid.accent, 44.dp)
                Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                    Text(t["goals.fluidTarget"], style = MaterialTheme.typography.titleMedium)
                    Text(t["goals.fluidDescription"], color = Palette.inkSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            val now = target
            if (now == null) {
                Text(
                    t["goals.noTargetDescription"], color = Palette.inkSecondary,
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                )
                FilledTonalButton(
                    {
                        haptics.selection()
                        target = startingTarget(DayTotals.days(7, app.diary.today, app.diary.entriesByDay, app.diary.zone))
                    },
                    Modifier.heightIn(min = Space.touch).testTag("goals-set-target"),
                ) { Text(t["goals.setTarget"]) }
            } else {
                val step = app.formats.number(STEP)
                val number = app.formats.number(now)
                Stepper(
                    t["a11y.settings.decreaseBy", "amount" to step], t["a11y.settings.increaseBy", "amount" to step],
                    canDecrease = now > RANGE.start, canIncrease = now < RANGE.endInclusive,
                    change = {
                        haptics.selection()
                        target = (now + it * STEP).coerceIn(RANGE)
                    },
                ) {
                    Box(
                        Modifier.testTag("goals-target").clearAndSetSemantics {
                            contentDescription = t["goals.fluidDescription"]
                            stateDescription = t["a11y.settings.millilitres", "value" to number]
                            liveRegion = LiveRegionMode.Polite
                        },
                    ) { BigAmount(number) }
                }
                TextButton({ haptics.selection(); target = null }, Modifier.heightIn(min = Space.touch).testTag("goals-remove-target")) {
                    Text(t["goals.removeTarget"])
                }
            }
        }
        Note(t["goals.targetsInfo"], Modifier.padding(horizontal = Space.lg))
        History(app.diary.settings.goalHistory.reversed())
    }
}

/** Something to know, with its icon. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    Row(modifier, Arrangement.spacedBy(Space.sm)) {
        Glyph(R.drawable.ic_information_outline, 18.dp, Palette.inkSecondary)
        Text(text, color = Palette.inkSecondary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun History(changes: List<GoalChange>) {
    val t = LocalApp.current.texts
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (isOpen) 180f else 0f)
    Column(Modifier.fillMaxWidth().card()) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { isOpen = !isOpen }.disclosure(isOpen) { isOpen = !isOpen }
                .testTag("goals-history").heightIn(min = 56.dp).padding(horizontal = Space.lg),
            Arrangement.spacedBy(Space.md), Alignment.CenterVertically,
        ) {
            Glyph(R.drawable.ic_history, 24.dp, Palette.inkSecondary)
            Text(t["goals.history"], Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Glyph(R.drawable.ic_chevron_down, 24.dp, Palette.inkSecondary, Modifier.rotate(turn))
        }
        AnimatedVisibility(isOpen) {
            Column {
                RowSeparator()
                if (changes.isEmpty()) {
                    Text(t["goals.historyEmpty"], Modifier.padding(Space.lg), Palette.inkSecondary, style = MaterialTheme.typography.bodyMedium)
                }
                for ((index, change) in changes.withIndex()) {
                    if (index > 0) RowSeparator(Space.lg)
                    ChangeRow(change)
                }
            }
        }
    }
}

@Composable
private fun ChangeRow(change: GoalChange) {
    val app = LocalApp.current
    val date = app.moment(change.changedAt.instant)
    fun text(target: Double?) = target?.let { "${app.formats.number(it)} ml" } ?: app.texts["goals.noTarget"]
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.md)
            .spokenAs(app.texts["a11y.settings.goalChange", "date" to date, "from" to text(change.from), "to" to text(change.to)]),
        Arrangement.spacedBy(Space.xxs),
    ) {
        Text(date, color = Palette.inkSecondary, style = MaterialTheme.typography.bodySmall)
        Text("${text(change.from)} → ${text(change.to)}", style = MaterialTheme.typography.bodyMedium)
    }
}
