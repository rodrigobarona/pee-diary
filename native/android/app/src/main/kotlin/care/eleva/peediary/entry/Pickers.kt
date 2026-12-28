package care.eleva.peediary.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.app.TextScale
import care.eleva.peediary.core.model.DrinkType
import care.eleva.peediary.core.model.LeakActivity
import care.eleva.peediary.design.*

/** One tile of `ChoiceTiles`. */
class Choice(
    val title: String, val detail: String, val spokenDetail: String, val icon: Int, val iconSize: Dp = 26.dp,
    val color: Color = Palette.teal, val tag: String,
)

/** Options of which one is chosen: TalkBack says how many there are. */
private fun Modifier.options(label: String) = selectableGroup().semantics { contentDescription = label }

/** One of the options. It looks as every other option of the app. */
@Composable
private fun Modifier.option(isSelected: Boolean, tag: String, label: String, select: () -> Unit): Modifier {
    val haptics = rememberHaptics()
    return optionTile(isSelected)
        .selectable(isSelected, role = Role.RadioButton) {
            if (!isSelected) haptics.selection()
            select()
        }
        .testTag(tag).spokenAs(label)
}

/** Three tiles to choose from, or three rows when the text is large. */
@Composable
fun <T> ChoiceTiles(label: String, options: List<T>, selected: T, select: (T) -> Unit, choice: @Composable (T) -> Choice) {
    if (TextScale.isLarge) {
        Column(Modifier.options(label), Arrangement.spacedBy(Space.sm)) {
            for (option in options) {
                val shown = choice(option)
                Row(
                    Modifier.fillMaxWidth().option(option == selected, shown.tag, spoken(shown.title, shown.spokenDetail)) { select(option) }
                        .padding(Space.md),
                    Arrangement.spacedBy(Space.md), Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(36.dp), Alignment.Center) { Glyph(shown.icon, shown.iconSize, shown.color) }
                    ChoiceText(shown, option == selected, TextAlign.Start, Modifier.weight(1f))
                }
            }
        }
    } else {
        Row(Modifier.options(label).height(IntrinsicSize.Max), Arrangement.spacedBy(Space.sm)) {
            for (option in options) {
                val shown = choice(option)
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .option(option == selected, shown.tag, spoken(shown.title, shown.spokenDetail)) { select(option) }
                        .padding(horizontal = Space.sm, vertical = Space.md),
                    Arrangement.spacedBy(Space.xs), Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(36.dp), Alignment.Center) { Glyph(shown.icon, shown.iconSize, shown.color) }
                    ChoiceText(shown, option == selected, TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun ChoiceText(choice: Choice, isSelected: Boolean, align: TextAlign, modifier: Modifier = Modifier) {
    Column(modifier, Arrangement.spacedBy(Space.xxs), if (align == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start) {
        Text(choice.title, color = if (isSelected) Palette.tealDark else Palette.ink, textAlign = align, style = MaterialTheme.typography.titleSmall)
        Text(
            choice.detail, color = if (isSelected) Palette.ink else Palette.inkSecondary, textAlign = align, style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** The drinks in columns that share them evenly. */
@Composable
fun DrinkPicker(selected: DrinkType, select: (DrinkType) -> Unit) {
    val t = LocalApp.current.texts
    val columns = if (TextScale.isHuge) 1 else if (TextScale.isLarge) 2 else 3
    Column(Modifier.options(t["fluid.drinkType"]), Arrangement.spacedBy(Space.sm)) {
        for (drinks in DrinkType.entries.chunked(columns)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                for (drink in drinks) {
                    val name = t["fluid.${drink.code}"]
                    val isSelected = drink == selected
                    val tile = Modifier.weight(1f).option(isSelected, "drink-${drink.code}", name) { select(drink) }.padding(Space.md)
                    val color = if (isSelected) Palette.tealDark else Palette.ink
                    if (columns == 1) {
                        Row(tile, Arrangement.spacedBy(Space.md), Alignment.CenterVertically) {
                            IconBadge(drink.icon, drink.accent, 40.dp)
                            Text(name, color = color, style = MaterialTheme.typography.titleSmall)
                        }
                    } else {
                        Column(tile, Arrangement.spacedBy(Space.sm), Alignment.CenterHorizontally) {
                            IconBadge(drink.icon, drink.accent, 40.dp)
                            Text(name, color = color, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
    }
}

/** − and + around the amount, and the amounts people drink most. */
@Composable
fun AmountPicker(draft: EntryDraft, onChange: (EntryDraft) -> Unit) {
    val app = LocalApp.current
    val t = app.texts
    val formats = app.formats
    val haptics = rememberHaptics()
    val amount = draft.amount.toDoubleOrNull() ?: 0.0
    val step = EntryDraft.AMOUNT_STEP
    fun change(to: EntryDraft) {
        if (to.amount != draft.amount) haptics.selection()
        onChange(to)
    }
    Stepper(
        t["a11y.forms.decreaseAmount", "step" to "$step"], t["a11y.forms.increaseAmount", "step" to "$step"],
        canDecrease = amount > step, canIncrease = true, change = { change(draft.changingAmount(it * step)) }, modifier = Modifier.card().padding(Space.lg),
    ) {
        Column(
            Modifier.testTag("form-amount").clearAndSetSemantics {
                contentDescription = t["fluid.amount"]
                stateDescription = t["a11y.forms.amountValue", "amount" to formats.number(amount)]
                liveRegion = LiveRegionMode.Polite
            },
            Arrangement.spacedBy(Space.xs), Alignment.CenterHorizontally,
        ) {
            IconBadge(draft.drink.icon, draft.drink.accent, 48.dp)
            BigAmount(formats.number(amount))
        }
    }
    // On one line, except when the text is large
    val isWrapped = TextScale.current > 1.05f
    val tiles = @Composable { modifier: Modifier ->
        for (common in EntryDraft.COMMON_AMOUNTS) {
            val isSelected = draft.amount == "$common"
            val number = formats.number(common)
            Box(
                modifier.clip(CircleShape).optionTile(isSelected, CircleShape)
                    .selectable(isSelected, role = Role.RadioButton) { change(draft.copy(amount = "$common")) }
                    .testTag("amount-$common").spokenAs(t["a11y.forms.amountValue", "amount" to number]).heightIn(min = Space.touch),
                Alignment.Center,
            ) {
                Text(
                    "$number ml", Modifier.padding(horizontal = if (isWrapped) Space.md else Space.xs), if (isSelected) Palette.tealDark else Palette.ink,
                    softWrap = false, maxLines = 1, style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
    val group = Modifier.fillMaxWidth().padding(top = Space.xs).options(t["a11y.forms.quickAmounts"])
    if (isWrapped) {
        FlowRow(group, Arrangement.spacedBy(Space.sm, Alignment.CenterHorizontally), Arrangement.spacedBy(Space.sm)) { tiles(Modifier.widthIn(min = 88.dp)) }
    } else {
        Row(group, Arrangement.spacedBy(6.dp)) { tiles(Modifier.weight(1f)) }
    }
}

/** An amount in ml, as large as fits. */
@Composable
fun BigAmount(number: String) {
    LimitedTextScale(1.5f) {
        Row {
            Text(
                number, Modifier.alignByBaseline(), maxLines = 1, softWrap = false,
                style = if (number.length > 6) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displaySmall,
            )
            Text(" ml", Modifier.alignByBaseline(), Palette.inkSecondary, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** A value between a − and a +. */
@Composable
fun Stepper(
    decreaseLabel: String, increaseLabel: String, canDecrease: Boolean, canIncrease: Boolean, change: (Int) -> Unit,
    modifier: Modifier = Modifier, value: @Composable () -> Unit,
) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(Space.sm), Alignment.CenterVertically) {
        StepButton(R.drawable.ic_minus, decreaseLabel, canDecrease) { change(-1) }
        Box(Modifier.weight(1f), Alignment.Center) { value() }
        StepButton(R.drawable.ic_plus, increaseLabel, canIncrease) { change(1) }
    }
}

@Composable
private fun StepButton(icon: Int, label: String, isEnabled: Boolean, onClick: () -> Unit) = FilledTonalIconButton(
    onClick, Modifier.size(Space.touch), isEnabled,
    colors = IconButtonDefaults.filledTonalIconButtonColors(Palette.tealSubtle, Palette.teal),
) { Icon(painterResource(icon), label) }

/** From 1 to 5, all in one colour: a higher number is not worse. */
@Composable
fun UrgencyScale(label: String, selected: Int, select: (Int) -> Unit) {
    val app = LocalApp.current
    val t = app.texts
    val haptics = rememberHaptics()
    Column(
        Modifier.fillMaxWidth().card().padding(Space.md).testTag("form-urgency"), Arrangement.spacedBy(Space.sm), Alignment.CenterHorizontally,
    ) {
        LimitedTextScale(1.6f) {
            Row(Modifier.options(label), Arrangement.spacedBy(Space.sm)) {
                for (level in 1..5) {
                    val isSelected = level == selected
                    Box(
                        Modifier.weight(1f).height(52.dp).clip(CardShape).background(if (isSelected) Palette.teal else Palette.tealSubtle)
                            .selectable(isSelected, role = Role.RadioButton) {
                                if (!isSelected) haptics.selection()
                                select(level)
                            }
                            .testTag("urgency-$level").spokenAs(spoken("$level", t["urgency.$level"])),
                        Alignment.Center,
                    ) {
                        Text(
                            app.formats.number(level), color = if (isSelected) Color.White else Palette.teal,
                            fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge,
                        )
                    }
                }
            }
        }
        Text(
            t["urgency.$selected"], Modifier.clearAndSetSemantics {}, Palette.inkSecondary, style = MaterialTheme.typography.titleSmall,
        )
    }
}

/** What the user was doing. Optional: a second tap takes it back. */
@Composable
fun ActivityPicker(selected: LeakActivity?, select: (LeakActivity?) -> Unit) {
    val t = LocalApp.current.texts
    val haptics = rememberHaptics()
    FlowRow(Modifier.semantics { contentDescription = t["leak.activity"] }, Arrangement.spacedBy(Space.sm)) {
        for (activity in LeakActivity.entries) {
            val isSelected = activity == selected
            FilterChip(
                isSelected,
                {
                    haptics.selection()
                    select(activity.takeUnless { isSelected })
                },
                { Text(t["leak.activities.${activity.code}"]) }, Modifier.testTag("activity-${activity.code}"),
                leadingIcon = { Glyph(if (isSelected) R.drawable.ic_check else activity.icon, 18.dp, Palette.teal) },
                colors = chipColors(),
            )
        }
    }
}
