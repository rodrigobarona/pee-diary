package care.eleva.peediary.design

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.app.TextScale

/** Joins the parts of a spoken label, without the empty ones. */
fun spoken(vararg parts: String?): String = parts.filterNot { it.isNullOrEmpty() }.joinToString(", ")

/** For dates at the start of a line: Spanish and Portuguese write months and days in lower case. */
val String.capitalized: String get() = replaceFirstChar { it.uppercase() }

/** A drawing beside a text that says the same, so screen readers skip it. */
@Suppress("ModifierParameter") // nearly every icon gives a size and a colour, and seldom a modifier
@Composable
fun Glyph(@DrawableRes icon: Int, size: Dp = 24.dp, tint: Color = LocalContentColor.current, modifier: Modifier = Modifier) =
    Icon(painterResource(icon), null, modifier.size(size), tint)

/** An icon on its tint. */
@Composable
fun IconBadge(@DrawableRes icon: Int, accent: Accent, size: Dp = 32.dp, isTile: Boolean = false, iconSize: Dp = size * 0.55f) {
    Box(Modifier.size(size).background(accent.container, if (isTile) TileShape else CircleShape), Alignment.Center) {
        Glyph(icon, iconSize, accent.color)
    }
}

/** The header of a group of rows or of a part of a form. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.fillMaxWidth().semantics { heading() }, MaterialTheme.colorScheme.primary,
    style = MaterialTheme.typography.titleSmall,
)

/** A thin line between the rows of a card. */
@Composable
fun RowSeparator(inset: Dp = 0.dp) = HorizontalDivider(Modifier.padding(start = inset), color = MaterialTheme.colorScheme.outlineVariant)

/** The main button of a screen. */
@Composable
fun FilledButton(text: String, modifier: Modifier = Modifier, isEnabled: Boolean = true, onClick: () -> Unit) =
    FilledButton(onClick, modifier, isEnabled) { Text(text, textAlign = TextAlign.Center) }

@Composable
fun FilledButton(onClick: () -> Unit, modifier: Modifier = Modifier, isEnabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 56.dp), isEnabled) {
        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.titleMedium) { content() }
    }

/** A text button with an icon, in the middle of its line. */
@Composable
fun LinkButton(text: String, @DrawableRes icon: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        TextButton(onClick, modifier.heightIn(min = Space.touch)) {
            Glyph(icon, 20.dp)
            Spacer(Modifier.width(Space.sm))
            Text(text)
        }
    }
}

/** A link that shows or hides what is under it. */
@Composable
fun DisclosureLink(text: String, isOpen: Boolean, tag: String, onToggle: () -> Unit) =
    LinkButton(
        text, if (isOpen) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, Modifier.testTag(tag).disclosure(isOpen, onToggle), onToggle,
    )

/** For a button that shows or hides content: TalkBack says whether it is expanded. */
fun Modifier.disclosure(isOpen: Boolean, onToggle: () -> Unit): Modifier = semantics {
    if (isOpen) collapse { onToggle(); true } else expand { onToggle(); true }
}

/** Two things in a row, or one over the other when the text is large. */
@Composable
fun AdaptiveRow(
    modifier: Modifier = Modifier, spacing: Dp = Space.sm, isStacked: Boolean = TextScale.isLarge,
    start: @Composable () -> Unit, end: @Composable () -> Unit,
) {
    if (isStacked) {
        Column(modifier.fillMaxWidth(), Arrangement.spacedBy(spacing)) { start(); end() }
    } else {
        Row(modifier.fillMaxWidth(), Arrangement.spacedBy(spacing), Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { start() }
            end()
        }
    }
}

/** For controls whose size does not grow with the text. */
@Composable
fun LimitedTextScale(largest: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, largest)), content)
}

/** A column in the middle of a wide window. */
fun Modifier.column(width: Dp): Modifier = fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = width).fillMaxWidth()

/**
 * Scrolls between the bars of a Scaffold. It ends at the top bar, not behind
 * it: TalkBack and a keyboard then never go to something that is covered.
 */
@Composable
fun Modifier.scrollingPage(scroll: ScrollState, bars: PaddingValues): Modifier {
    val direction = LocalLayoutDirection.current
    return padding(top = bars.calculateTopPadding()).verticalScroll(scroll).padding(
        start = bars.calculateStartPadding(direction), end = bars.calculateEndPadding(direction), bottom = bars.calculateBottomPadding(),
    )
}

/** One label for a group whose parts would be read one by one. */
fun Modifier.spokenAs(label: String, isHeading: Boolean = false): Modifier = clearAndSetSemantics {
    contentDescription = label
    if (isHeading) heading()
}

/** Chips are white until they are selected, as cards and tiles are. */
@Composable
fun chipColors() = FilterChipDefaults.filterChipColors(containerColor = Color.White, labelColor = Palette.ink)
