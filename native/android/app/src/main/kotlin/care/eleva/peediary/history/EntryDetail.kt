package care.eleva.peediary.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.core.model.Details
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.model.dayIn
import care.eleva.peediary.design.*

/**
 * Everything that was logged in the chosen entry, beside the list of a wide
 * window. On a phone a tap opens the entry's form instead.
 */
@Composable
fun EntryDetail(entry: DiaryEntry?, modifier: Modifier) {
    if (entry == null) NothingChosen(modifier) else key(entry.id) { Entry(entry, modifier) }
}

@Composable
private fun NothingChosen(modifier: Modifier) {
    val t = LocalApp.current.texts
    Box(modifier.testTag("history-detail-empty"), Alignment.Center) {
        Column(
            Modifier.widthIn(max = 360.dp).padding(Space.xl).semantics(mergeDescendants = true) {},
            Arrangement.spacedBy(Space.sm), Alignment.CenterHorizontally,
        ) {
            Glyph(R.drawable.ic_gesture_tap, 40.dp, Palette.inkTertiary)
            Text(t["history.noEntrySelected"], textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            Text(
                t["history.noEntrySelectedHint"], color = Palette.inkSecondary,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun Entry(entry: DiaryEntry, modifier: Modifier) {
    val app = LocalApp.current
    val t = app.texts
    Column(
        // TalkBack says that it opened: the list keeps the focus
        modifier.testTag("history-detail").semantics { paneTitle = t["entry.${entry.type.code}"] }.verticalScroll(rememberScrollState()).padding(Space.xl), Arrangement.spacedBy(Space.lg),
    ) {
        Row(
            Modifier.semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(Space.md), Alignment.CenterVertically,
        ) {
            IconBadge(entry.type.icon, entry.type.accent, 48.dp, isTile = true)
            Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                Text(t["entry.${entry.type.code}"], style = MaterialTheme.typography.headlineSmall)
                val date = app.formats.weekdayAndDay(entry.instant.dayIn(app.diary.zone)).capitalized
                val edited = if (entry.editHistory.isNullOrEmpty()) "" else " · ${t["common.edited"]}"
                Text("$date, ${app.formats.time(entry.instant)}$edited", color = Palette.inkSecondary, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Column(Modifier.fillMaxWidth().card()) {
            for ((index, row) in app.rows(entry.details).withIndex()) {
                if (index > 0) RowSeparator()
                AdaptiveRow(
                    Modifier.heightIn(min = Space.touch).padding(horizontal = Space.lg, vertical = Space.md).semantics(mergeDescendants = true) {},
                    start = { Text(row.first, color = Palette.inkSecondary) }, end = { Text(row.second, fontWeight = FontWeight.Medium) },
                )
            }
        }
        entry.notes?.let { notes ->
            SectionTitle(t["urination.notes"])
            SelectionContainer(Modifier.fillMaxWidth().card()) { Text(notes, Modifier.padding(Space.lg)) }
        }
        OutlinedButton(
            { app.router.edit(entry) }, Modifier.testTag("history-detail-edit").heightIn(min = Space.touch),
            border = BorderStroke(1.dp, Palette.teal),
        ) {
            Glyph(R.drawable.ic_pencil_outline, 20.dp)
            Spacer(Modifier.width(Space.sm))
            Text(t[entry.type.editTitleKey])
        }
    }
}

/** What was logged, with its labels. */
private fun AppModel.rows(details: Details): List<Pair<String, String>> {
    val t = texts
    fun urgency(level: Int) = "$level · ${t["urgency.$level"]}"
    fun yesNo(value: Boolean) = t[if (value) "common.yes" else "common.no"]
    fun ml(value: Double) = "${formats.number(value)} ml"
    return when (details) {
        is Details.Urination -> listOf(
            t["urination.volume"] to listOfNotNull(t[details.volume.textKey], details.volumeMl?.let(::ml)).joinToString(" · "),
            t["urination.urgency"] to urgency(details.urgency),
            t["detail.leakage"] to yesNo(details.hadLeak),
            t["detail.pain"] to yesNo(details.hadPain),
        )
        is Details.Fluid -> listOf(t["fluid.drinkType"] to t["fluid.${details.drinkType.code}"], t["fluid.amount"] to ml(details.amount))
        is Details.Leak -> listOfNotNull(
            t["leak.severity"] to t["leak.${details.severity.code}"],
            t["leak.urgency"] to urgency(details.urgency),
            details.activity?.let { t["history.activity"] to t["leak.activities.${it.code}"] },
        )
    }
}
