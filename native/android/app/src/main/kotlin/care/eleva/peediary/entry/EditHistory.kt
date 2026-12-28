package care.eleva.peediary.entry

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.core.model.DrinkType
import care.eleva.peediary.core.model.EditRecord
import care.eleva.peediary.core.model.LeakActivity
import care.eleva.peediary.core.model.LeakSeverity
import care.eleva.peediary.core.model.Timestamp
import care.eleva.peediary.core.model.VolumeSize
import care.eleva.peediary.core.model.boolean
import care.eleva.peediary.core.model.codeOf
import care.eleva.peediary.core.model.dayIn
import care.eleva.peediary.core.model.number
import care.eleva.peediary.core.model.text
import care.eleva.peediary.core.model.whole
import care.eleva.peediary.design.*
import java.time.Instant
import kotlinx.serialization.json.JsonElement

/** What was changed in an entry, and when. Newest first. */
@Composable
fun EditHistory(records: List<EditRecord>) {
    val app = LocalApp.current
    val t = app.texts
    Column(Modifier.fillMaxWidth().card()) {
        for ((index, record) in records.reversed().withIndex()) {
            if (index > 0) RowSeparator()
            Column(
                Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.md).semantics(mergeDescendants = true) {},
                Arrangement.spacedBy(Space.xs),
            ) {
                Text(app.moment(record.editedAt.instant), color = Palette.inkSecondary, style = MaterialTheme.typography.bodySmall)
                for ((field, key) in LABELS) {
                    val change = record.changes[field] ?: continue
                    val from = app.text(change.from, field)
                    val to = app.text(change.to, field)
                    val spoken = "${t[key]}, ${t["detail.changedFrom"]} $from ${t["detail.changedTo"]} $to"
                    Text(
                        "${t[key]}: $from → $to", Modifier.semantics { contentDescription = spoken }, style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

/** "28 Dec 2026, 14:05" */
fun AppModel.moment(instant: Instant): String = "${formats.mediumDate(instant.dayIn(formats.zone))}, ${formats.time(instant)}"

private val LABELS = listOf(
    "timestamp" to "time.when", "volume" to "urination.volume", "volumeMl" to "urination.exactAmount",
    "urgency" to "urination.urgency", "hadLeak" to "detail.leakage", "hadPain" to "detail.pain",
    "drinkType" to "fluid.drinkType", "amount" to "fluid.amount", "severity" to "leak.severity",
    "activity" to "history.activity", "notes" to "urination.notes",
)

private fun AppModel.text(value: JsonElement?, field: String): String {
    val t = texts
    value.boolean?.let { return t[if (it) "common.yes" else "common.no"] }
    value.number?.let { number ->
        if (field != "urgency") return "${formats.number(number)} ml"
        return value.whole?.takeIf { it in 1..5 }?.let { "$it · ${t["urgency.$it"]}" } ?: formats.number(number)
    }
    val text = value.text ?: return "–"
    return when (field) {
        "timestamp" -> Timestamp.parse(text)?.let { moment(it.instant) }
        "volume" -> codeOf<VolumeSize>(text)?.let { t[it.textKey] }
        "drinkType" -> codeOf<DrinkType>(text)?.let { t["fluid.$text"] }
        "severity" -> codeOf<LeakSeverity>(text)?.let { t["leak.$text"] }
        "activity" -> codeOf<LeakActivity>(text)?.let { t["leak.activities.$text"] }
        else -> null
    } ?: text
}
