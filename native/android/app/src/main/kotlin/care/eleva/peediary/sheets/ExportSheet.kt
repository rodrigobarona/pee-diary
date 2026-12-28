package care.eleva.peediary.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.core.files.DayRange
import care.eleva.peediary.core.files.DayRange.Preset
import care.eleva.peediary.design.*
import care.eleva.peediary.entry.FormSection
import java.time.LocalDate

/** The days and the kind of file, and the button that makes it. */
@Composable
fun ExportSheet() {
    val app = LocalApp.current
    val t = app.texts
    val diary = app.diary
    var preset by rememberSaveable { mutableStateOf<Preset?>(Preset.Last30Days) }
    var custom by rememberSaveable(stateSaver = RangeSaver) { mutableStateOf(DayRange(diary.today, diary.today)) }
    var format by rememberSaveable { mutableStateOf(ExportFormat.Pdf) }
    val range = preset?.let { DayRange.of(it, diary.entries, diary.today, diary.zone) } ?: custom
    val count = remember(range, diary) { range.filter(diary.entries, diary.zone).size }

    SheetColumn(t["export.title"], t["settings.exportDescription"], "export-scroll") {
        FormSection(t["export.dateRange"]) {
            Column(Modifier.fillMaxWidth().card()) {
                Column(Modifier.selectableGroup()) {
                    for (option in Preset.entries) {
                        OptionRow(t["export.${option.textKey}"], preset == option, "export-range-${option.key}", option.icon) { preset = option }
                        RowSeparator(56.dp)
                    }
                    OptionRow(t["export.customRange"], preset == null, "export-range-custom", R.drawable.ic_calendar_edit) {
                        // Starts from the days that were chosen
                        custom = range
                        preset = null
                    }
                }
                if (preset == null) CustomRange(custom) { custom = it }
            }
        }
        Summary(app, range, count)
        FormSection(t["export.format"]) {
            Column(Modifier.fillMaxWidth().card().selectableGroup()) {
                for (option in ExportFormat.entries) {
                    if (option != ExportFormat.entries.first()) RowSeparator(56.dp)
                    OptionRow(
                        t["export.${option.code}"], format == option, "export-format-${option.code}", option.icon, option.accent,
                        t["export.${option.code}Desc"],
                    ) { format = option }
                }
            }
        }
        val isExporting = app.work == AppModel.Work.Export
        FilledButton({ app.export(format, range) }, Modifier.testTag("export-button"), count > 0 && app.work == null) {
            if (isExporting) CircularProgressIndicator(Modifier.size(20.dp), LocalContentColor.current, 2.dp)
            else Glyph(R.drawable.ic_share_variant, 20.dp)
            Spacer(Modifier.width(Space.sm))
            Text(t[if (isExporting) "export.exporting" else "export.exportAndShare"])
        }
    }
}

private val RangeSaver = listSaver<DayRange, String>(
    { listOf(it.first.toString(), it.last.toString()) }, { DayRange(LocalDate.parse(it[0]), LocalDate.parse(it[1])) },
)

@Composable
private fun Summary(app: AppModel, range: DayRange, count: Int) {
    Column(
        Modifier.fillMaxWidth().background(Palette.tealSubtle, CardShape).padding(Space.md).testTag("export-summary")
            // Says how many entries each choice has
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(Space.xxs), Alignment.CenterHorizontally,
    ) {
        Text(
            "${app.formats.mediumDate(range.first)} – ${app.formats.mediumDate(range.last)}", color = Palette.tealDark,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall,
        )
        Text(
            app.texts.count("export.entryCount", count, shown = app.formats.number(count)), color = Palette.inkSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private enum class Side { Start, End }

@Composable
private fun CustomRange(range: DayRange, onChange: (DayRange) -> Unit) {
    val app = LocalApp.current
    val t = app.texts
    var picks by rememberSaveable { mutableStateOf<Side?>(null) }
    for (side in Side.entries) {
        val label = t[if (side == Side.Start) "export.startDate" else "export.endDate"]
        val day = app.formats.mediumDate(if (side == Side.Start) range.first else range.last)
        RowSeparator()
        AdaptiveRow(
            Modifier.clickable(role = Role.Button) { picks = side }.testTag("export-${side.name.lowercase()}").heightIn(min = 56.dp)
                .padding(horizontal = Space.lg, vertical = Space.sm).semantics(mergeDescendants = true) { contentDescription = spoken(label, day) },
            start = { Text(label) },
            end = { Text(day, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium) },
        )
    }
    val side = picks ?: return
    val first = minOf(app.diary.entriesByDay.keys.minOrNull() ?: app.diary.today, range.first)
    DayPicker(
        if (side == Side.Start) range.first else range.last, DayRange(first, maxOf(app.diary.today, range.last)),
        onPick = { day ->
            picks = null
            // The other side moves along when they cross
            onChange(if (side == Side.Start) DayRange(day, maxOf(day, range.last)) else DayRange(minOf(day, range.first), day))
        },
        onDismiss = { picks = null },
    )
}

val Preset.textKey
    get() = when (this) {
        Preset.Last7Days -> "last7Days"
        Preset.Last30Days -> "last30Days"
        Preset.ThisMonth -> "thisMonth"
        Preset.AllTime -> "allTime"
    }
private val Preset.icon
    get() = when (this) {
        Preset.Last7Days -> R.drawable.ic_calendar_week
        Preset.Last30Days -> R.drawable.ic_calendar_month
        Preset.ThisMonth -> R.drawable.ic_calendar_today
        Preset.AllTime -> R.drawable.ic_calendar_star
    }
private val ExportFormat.accent
    get() = when (this) {
        ExportFormat.Pdf -> Accent.orange
        ExportFormat.Csv -> Accent.green
        ExportFormat.Json -> Accent.violet
    }
