package care.eleva.peediary.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.app.TextScale
import care.eleva.peediary.core.model.Details
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.design.*
import java.time.LocalTime

/** One entry on the day's line: its time, a dot, and a card that opens it. */
@Composable
fun TimelineRow(entry: DiaryEntry, isFirst: Boolean, isLast: Boolean, isChosen: Boolean, open: () -> Unit) {
    val app = LocalApp.current
    val time = app.formats.time(entry.instant)
    val style = MaterialTheme.typography.labelMedium
    if (TextScale.isLarge) {
        Column(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.md), Arrangement.spacedBy(Space.xs)) {
            Text(time, Modifier.clearAndSetSemantics {}, Palette.inkSecondary, style = style)
            EntryCard(entry, time, isChosen, open)
        }
        return
    }
    // Wide enough for "12:30 AM", and for Spanish "12:30 p. m."
    val width = if (app.formats.time(LocalTime.of(0, 30)).length > 8) 80.dp else 60.dp
    Row(Modifier.height(IntrinsicSize.Min).padding(end = Space.lg), Arrangement.spacedBy(Space.sm)) {
        Row(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(Space.sm), Alignment.CenterVertically) {
            Text(time, Modifier.width(width * maxOf(1f, TextScale.current)), Palette.inkSecondary, textAlign = TextAlign.End, maxLines = 1, style = style)
            Column(Modifier.width(10.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(2.dp).weight(1f).background(if (isFirst) Color.Transparent else Palette.line))
                Box(Modifier.size(10.dp).background(entry.type.accent.color, CircleShape))
                Box(Modifier.width(2.dp).weight(1f).background(if (isLast) Color.Transparent else Palette.line))
            }
        }
        Box(Modifier.weight(1f).padding(vertical = Space.xs)) { EntryCard(entry, time, isChosen, open) }
    }
}

@Composable
private fun EntryCard(entry: DiaryEntry, time: String, isChosen: Boolean, open: () -> Unit) {
    val app = LocalApp.current
    val t = app.texts
    val isEdited = !entry.editHistory.isNullOrEmpty()
    val label = spoken(
        t["entry.${entry.type.code}"], time, app.spokenDetails(entry.details),
        entry.notes?.let { t["a11y.history.note", "notes" to it] }, t["common.edited"].takeIf { isEdited },
    )
    val background = if (isChosen) {
        Modifier.clip(CardShape).background(Palette.tealSubtle).border(2.dp, Palette.teal, CardShape)
    } else {
        Modifier.card()
    }
    Column(
        Modifier.fillMaxWidth().then(background).selectable(isChosen, role = Role.Button, onClick = open).testTag("entry-${entry.id}")
            .padding(Space.md).spokenAs(label),
        Arrangement.spacedBy(Space.sm),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.md), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(entry.type.icon, entry.type.accent, 36.dp, isTile = true)
            Column(Modifier.weight(1f), Arrangement.spacedBy(Space.xxs)) {
                Text(t["entry.${entry.type.code}"], style = MaterialTheme.typography.titleSmall)
                Summary(entry.details)
            }
            if (isEdited) Glyph(R.drawable.ic_pencil_outline, 18.dp, Palette.inkTertiary)
        }
        entry.notes?.let { notes ->
            RowSeparator()
            Row(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ic_note_text_outline, 16.dp, Palette.inkSecondary)
                Text(notes, color = Palette.inkSecondary, overflow = TextOverflow.Ellipsis, maxLines = 1, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** "Medium · Urgency 3". */
@Composable
private fun Summary(details: Details) {
    val app = LocalApp.current
    val t = app.texts
    fun urgency(level: Int) = t["a11y.history.urgencyShort", "value" to "$level"]
    val text = buildAnnotatedString {
        when (details) {
            is Details.Urination -> append("${t[details.volume.textKey]} · ${urgency(details.urgency)}")
            is Details.Fluid -> {
                append("${t["fluid.${details.drinkType.code}"]} · ")
                withStyle(SpanStyle(Palette.ink, fontWeight = FontWeight.SemiBold)) { append("${app.formats.number(details.amount)} ml") }
            }
            is Details.Leak -> append("${t["leak.${details.severity.code}"]} · ${urgency(details.urgency)}")
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f, fill = false), Palette.inkSecondary, style = MaterialTheme.typography.bodySmall)
        if ((details as? Details.Urination)?.hadLeak == true) Glyph(EntryType.Leak.icon, 16.dp, EntryType.Leak.accent.color)
    }
}

private fun AppModel.spokenDetails(details: Details): String {
    val t = texts
    fun urgency(level: Int) = t["a11y.history.urgencyOfFive", "value" to "$level", "description" to t["urgency.$level"]]
    return when (details) {
        is Details.Urination ->
            spoken(t[details.volume.textKey], urgency(details.urgency), t["a11y.history.withLeak"].takeIf { details.hadLeak })
        is Details.Fluid -> spoken(
            t["fluid.${details.drinkType.code}"],
            t.count("a11y.history.millilitres", details.amount.toInt(), shown = formats.number(details.amount)),
        )
        is Details.Leak -> spoken(t["leak.${details.severity.code}"], urgency(details.urgency))
    }
}
