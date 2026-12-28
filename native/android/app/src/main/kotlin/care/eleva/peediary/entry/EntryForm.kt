package care.eleva.peediary.entry

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.app.Alert
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.app.TextScale
import care.eleva.peediary.core.files.DayRange
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.model.LeakSeverity
import care.eleva.peediary.core.model.VolumeSize
import care.eleva.peediary.design.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

/** Closes the form, or asks first when something would be lost. */
fun AppModel.cancel(form: FormState) {
    if (form.hasChanges) form.question = FormState.Question.Discard else router.close()
}

/** One form to log an entry and to edit it. */
@Composable
fun EntryForm(form: FormState) {
    val app = LocalApp.current
    val t = app.texts
    val haptics = rememberHaptics()
    val focus = LocalFocusManager.current
    val original = form.original
    BackHandler { app.cancel(form) }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .heightIn(min = 64.dp).padding(start = Space.xs, top = Space.xs, end = Space.lg, bottom = Space.xs),
            Arrangement.spacedBy(Space.sm), Alignment.CenterVertically,
        ) {
            IconButton({ focus.clearFocus(); app.cancel(form) }, Modifier.testTag("form-cancel")) {
                Icon(painterResource(R.drawable.ic_close), t["common.cancel"])
            }
            Text(
                t[form.titleKey], Modifier.weight(1f).semantics { heading() }, overflow = TextOverflow.Ellipsis, maxLines = 2,
                style = if (TextScale.isHuge) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
            )
            Button(
                {
                    focus.clearFocus()
                    if (form.save(app.store)) {
                        haptics.success()
                        app.router.close()
                    }
                },
                Modifier.testTag("form-save").heightIn(min = Space.touch),
            ) { Text(t[if (original == null) "common.save" else "detail.update"]) }
        }
        val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
        Column(
            Modifier.weight(1f, fill = false).windowInsetsPadding(bottom).verticalScroll(rememberScrollState())
                .column(ContentWidth.reading).padding(Space.lg),
            Arrangement.spacedBy(Space.xl),
        ) {
            When(form)
            when (form.draft.type) {
                EntryType.Urination -> Visit(form)
                EntryType.Fluid -> Drink(form)
                EntryType.Leak -> Leak(form)
            }
            FormSection(t["urination.notes"]) {
                OutlinedTextField(
                    form.draft.notes, { form.draft = form.draft.copy(notes = it) },
                    Modifier.fillMaxWidth().testTag("form-notes").tabMovesOn(),
                    label = { Text(t["common.notesPlaceholder"]) },
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences), minLines = 3, maxLines = 8,
                    shape = CardShape, colors = fieldColors(),
                )
            }
            if (original != null) Editing(form)
        }
    }
    Question(form) {
        form.delete(app.store)
        haptics.warning()
        app.router.close()
    }
}

@Composable
private fun Question(form: FormState, delete: () -> Unit) {
    val app = LocalApp.current
    val t = app.texts
    val close = { form.question = null }
    when (form.question) {
        null -> Unit
        FormState.Question.Discard -> Alert(
            t["common.discardChangesTitle"], null, t["common.discard"], { close(); app.router.close() }, close,
            dismiss = t["common.keepEditing"], isDestructive = true, tag = "form-discard",
        )
        FormState.Question.Delete -> Alert(
            t["detail.deleteEntry"], t["detail.deleteConfirm"], t["common.delete"], { close(); delete() }, close,
            dismiss = t["common.cancel"], isDestructive = true, tag = "form-delete-confirm",
        )
        FormState.Question.AmountMissing -> Alert(t["fluid.amount"], t["fluid.amountRequired"], close)
        FormState.Question.Refused -> Alert(t["common.error"], t["error.saveRefused"], close)
    }
}

/** With a keyboard, Tab goes to the next control and is not typed in the text. */
@Composable
private fun Modifier.tabMovesOn(): Modifier {
    val focus = LocalFocusManager.current
    return onPreviewKeyEvent {
        if (it.key != Key.Tab) return@onPreviewKeyEvent false
        if (it.type == KeyEventType.KeyDown) focus.moveFocus(if (it.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
        true
    }
}

/** A title and what it is about. */
@Composable
fun FormSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        SectionTitle(title)
        content()
    }
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline, unfocusedPlaceholderColor = Color(0xFF6B7280), focusedPlaceholderColor = Color(0xFF6B7280),
)

// Parts

private enum class Picks { Day, Time }

@Composable
private fun When(form: FormState) {
    val app = LocalApp.current
    val t = app.texts
    val at = form.draft.at.atZone(app.formats.zone)
    var picks by rememberSaveable { mutableStateOf<Picks?>(null) }
    fun set(new: ZonedDateTime) {
        // Never in the future, except an entry that already is
        val latest = maxOf(Instant.now(), form.initial.at)
        form.draft = form.draft.copy(at = minOf(new.toInstant(), latest))
        picks = null
    }
    FormSection(t["time.when"]) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            MomentButton(R.drawable.ic_calendar_today_outline, t["time.date"], app.formats.mediumDate(at.toLocalDate()), "form-date") { picks = Picks.Day }
            MomentButton(R.drawable.ic_clock_outline, t["time.time"], app.formats.time(form.draft.at), "form-time") { picks = Picks.Time }
        }
    }
    when (picks) {
        null -> Unit
        Picks.Day -> {
            val latest = maxOf(app.diary.today, form.initial.at.atZone(app.formats.zone).toLocalDate())
            val earliest = minOf(LocalDate.of(2000, 1, 1), at.toLocalDate())
            DayPicker(at.toLocalDate(), DayRange(earliest, latest), { set(at.with(it)) }) { picks = null }
        }
        Picks.Time -> ClockPicker(t["time.time"], at.toLocalTime(), { set(at.with(it)) }) { picks = null }
    }
}

@Composable
private fun MomentButton(icon: Int, label: String, value: String, tag: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick, Modifier.heightIn(min = Space.touch).testTag(tag).semantics { contentDescription = spoken(label, value) },
        colors = ButtonDefaults.outlinedButtonColors(Color.White, Palette.ink),
    ) {
        Glyph(icon, 20.dp, Palette.teal)
        Spacer(Modifier.width(Space.sm))
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Visit(form: FormState) {
    val t = LocalApp.current.texts
    val draft = form.draft
    FormSection(t["urination.volume"]) {
        ChoiceTiles(t["urination.volume"], VolumeSize.entries, draft.volume, { form.draft = form.draft.copy(volume = it) }) { size ->
            Choice(
                t[size.textKey], size.range, t[size.spokenRangeKey],
                if (size == VolumeSize.Small) R.drawable.ic_water_outline else R.drawable.ic_water, size.iconSize, tag = "volume-${size.code}",
            )
        }
        if (form.original == null) {
            ExactAmount(form, t["urination.volumePrecise"], draft.exactVolume, clearsWhenHidden = true) { form.draft = form.draft.copy(exactVolume = it) }
        } else {
            // Always in sight, so a saved amount cannot be lost unseen
            AmountField(t["urination.exactAmount"], draft.exactVolume, Modifier.padding(top = Space.xs)) { form.draft = form.draft.copy(exactVolume = it) }
        }
    }
    FormSection(t["urination.urgency"]) {
        UrgencyScale(t["urination.urgency"], draft.urgency) { form.draft = form.draft.copy(urgency = it) }
    }
    FormSection(t["common.options"]) {
        Column(Modifier.fillMaxWidth().card()) {
            SwitchRow(t["urination.hadLeak"], draft.hadLeak, "form-had-leak") { form.draft = form.draft.copy(hadLeak = it) }
            RowSeparator()
            SwitchRow(t["urination.hadPain"], draft.hadPain, "form-had-pain") { form.draft = form.draft.copy(hadPain = it) }
        }
    }
}

private val VolumeSize.range get() = when (this) { VolumeSize.Small -> "< 100 ml"; VolumeSize.Medium -> "100–300 ml"; VolumeSize.Large -> "> 300 ml" }
private val VolumeSize.spokenRangeKey
    get() = when (this) {
        VolumeSize.Small -> "a11y.forms.volumeSmallRange"
        VolumeSize.Medium -> "a11y.forms.volumeMediumRange"
        VolumeSize.Large -> "a11y.forms.volumeLargeRange"
    }
private val VolumeSize.iconSize get() = when (this) { VolumeSize.Small -> 20.dp; VolumeSize.Medium -> 26.dp; VolumeSize.Large -> 34.dp }

@Composable
private fun Drink(form: FormState) {
    val t = LocalApp.current.texts
    FormSection(t["fluid.drinkType"]) { DrinkPicker(form.draft.drink) { form.draft = form.draft.copy(drink = it) } }
    FormSection(t["fluid.amount"]) {
        AmountPicker(form.draft) { form.draft = it }
        ExactAmount(form, t["urination.volumePrecise"], form.draft.amount, clearsWhenHidden = false) { form.draft = form.draft.copy(amount = it) }
    }
}

@Composable
private fun Leak(form: FormState) {
    val t = LocalApp.current.texts
    FormSection(t["leak.severity"]) {
        ChoiceTiles(t["leak.severity"], LeakSeverity.entries, form.draft.severity, { form.draft = form.draft.copy(severity = it) }) { severity ->
            val detail = t["leak.${severity.code}Desc"]
            Choice(t["leak.${severity.code}"], detail, detail, severity.icon, color = EntryType.Leak.accent.color, tag = "severity-${severity.code}")
        }
    }
    FormSection(t["leak.urgency"]) { UrgencyScale(t["leak.urgency"], form.draft.urgency) { form.draft = form.draft.copy(urgency = it) } }
    FormSection(t["leak.activity"]) { ActivityPicker(form.draft.activity) { form.draft = form.draft.copy(activity = it) } }
}

@Composable
private fun SwitchRow(label: String, value: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val haptics = rememberHaptics()
    Row(
        Modifier.fillMaxWidth().toggleable(value, role = Role.Switch) { haptics.toggle(it); onChange(it) }.testTag(tag)
            .heightIn(min = 56.dp).padding(horizontal = Space.lg, vertical = Space.xs),
        Arrangement.spacedBy(Space.lg), Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(value, null)
    }
}

/** The link that shows the field, and the field. */
@Composable
private fun ExactAmount(form: FormState, label: String, value: String, clearsWhenHidden: Boolean, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    var wantsFocus by remember { mutableStateOf(false) }
    DisclosureLink(label, form.showsExactAmount, "form-exact-amount-toggle") {
        form.showsExactAmount = !form.showsExactAmount
        wantsFocus = form.showsExactAmount
        // What is not seen is not saved
        if (!form.showsExactAmount && clearsWhenHidden) onChange("")
    }
    AnimatedVisibility(form.showsExactAmount) {
        AmountField(label, value, Modifier.focusRequester(focus), onChange)
        LaunchedEffect(Unit) { if (wantsFocus) focus.requestFocus() }
    }
}

@Composable
private fun AmountField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { if (it != value) onChange(EntryDraft.digits(it)) }, modifier.fillMaxWidth().testTag("form-exact-amount"),
        label = { Text(label) }, placeholder = { Text(LocalApp.current.texts["urination.volumePrecisePlaceholder"]) },
        suffix = { Text("ml") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true,
        shape = CardShape, colors = fieldColors(),
    )
}

@Composable
private fun ColumnScope.Editing(form: FormState) {
    val app = LocalApp.current
    val t = app.texts
    val records = form.original?.editHistory.orEmpty()
    if (records.isNotEmpty()) {
        Column {
            DisclosureLink("${t["detail.editHistory"]} (${app.formats.number(records.size)})", form.showsHistory, "form-history") {
                form.showsHistory = !form.showsHistory
            }
            AnimatedVisibility(form.showsHistory) { EditHistory(records) }
        }
    }
    OutlinedButton(
        { form.question = FormState.Question.Delete }, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("form-delete"),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Glyph(R.drawable.ic_trash_can_outline, 20.dp)
        Spacer(Modifier.width(Space.sm))
        Text(t["detail.deleteEntry"])
    }
}
