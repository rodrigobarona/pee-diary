package care.eleva.peediary.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.app.CardDialog
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.app.LocalCloseCard
import care.eleva.peediary.app.LocalWindowSize
import care.eleva.peediary.app.Sheet
import care.eleva.peediary.app.SheetWindow
import care.eleva.peediary.app.rememberOpenLink
import care.eleva.peediary.core.model.AppLanguage
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.model.ReminderSettings
import care.eleva.peediary.core.rules.Legal
import care.eleva.peediary.core.rules.Texts
import care.eleva.peediary.design.*
import care.eleva.peediary.entry.EntryForm
import care.eleva.peediary.entry.cancel

/** The sheet the router asks for. One that is open slides away before the next one opens. */
@Composable
fun Sheets() {
    val app = LocalApp.current
    val isCompact = LocalWindowSize.current.isCompact
    // On a phone the form is a page: see RootScreen
    val wanted = app.router.sheet.takeUnless { it is Sheet.Form && isCompact }
    var shown by remember { mutableStateOf(wanted) }
    LaunchedEffect(wanted, shown) { if (shown == null || shown is Sheet.Form) shown = wanted }
    val sheet = shown ?: return
    key(sheet) {
        if (sheet is Sheet.Form) {
            CardDialog(app.texts[sheet.form.draft.type.addTitleKey], { app.cancel(sheet.form) }) { EntryForm(sheet.form) }
        } else {
            SheetWindow(sheet.title(app.texts), sheet == wanted, app.router::close, { shown = null }) { Content(sheet) }
        }
    }
}

private fun Sheet.title(t: Texts) = when (this) {
    Sheet.AddMenu -> t["add.title"]
    Sheet.Goals -> t["goals.title"]
    Sheet.Export -> t["export.title"]
    Sheet.Terms -> t["settings.terms"]
    Sheet.Language -> t["settings.language"]
    Sheet.ReminderInterval -> t["settings.reminderInterval"]
    is Sheet.Form -> t[form.draft.type.addTitleKey]
}

@Composable
private fun Content(sheet: Sheet) = when (sheet) {
    Sheet.AddMenu -> AddMenu()
    Sheet.Goals -> GoalsSheet()
    Sheet.Export -> ExportSheet()
    Sheet.Terms -> TermsSheet()
    Sheet.Language -> LanguageSheet()
    Sheet.ReminderInterval -> ReminderIntervalSheet()
    is Sheet.Form -> Unit
}

/** A title, what the sheet is about, and its content. In a card the title stays on top, next to the button that closes it. */
@Composable
fun SheetColumn(title: String, subtitle: String? = null, tag: String = "sheet-scroll", content: @Composable ColumnScope.() -> Unit) {
    val closeCard = LocalCloseCard.current
    val heading = @Composable { modifier: Modifier ->
        Text(title, modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    }
    Column {
        if (closeCard != null) {
            Row(
                Modifier.padding(start = Space.lg + Space.xs, top = Space.md, end = Space.sm, bottom = Space.xs),
                Arrangement.spacedBy(Space.sm), Alignment.CenterVertically,
            ) {
                heading(Modifier.weight(1f))
                IconButton(closeCard, Modifier.testTag("sheet-close")) {
                    Icon(painterResource(R.drawable.ic_close), LocalApp.current.texts["common.close"])
                }
            }
        }
        Column(
            Modifier.testTag(tag).verticalScroll(rememberScrollState()).column(ContentWidth.reading)
                .padding(horizontal = Space.lg).padding(top = if (closeCard == null) Space.sm else 0.dp, bottom = Space.xl),
            Arrangement.spacedBy(Space.xl),
        ) {
            if (closeCard == null || subtitle != null) {
                Column(Modifier.padding(horizontal = Space.xs), Arrangement.spacedBy(Space.xs)) {
                    if (closeCard == null) heading(Modifier)
                    if (subtitle != null) Text(subtitle, color = Palette.inkSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            content()
        }
    }
}

@Composable
private fun AddMenu() {
    val app = LocalApp.current
    val t = app.texts
    SheetColumn(t["add.title"], t["add.subtitle"]) {
        Column(Modifier.fillMaxWidth().card()) {
            for (type in EntryType.entries) {
                if (type != EntryType.entries.first()) RowSeparator(76.dp)
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { app.router.add(type) }.testTag("add-menu-${type.code}")
                        .padding(horizontal = Space.lg, vertical = Space.md),
                    Arrangement.spacedBy(Space.lg), Alignment.CenterVertically,
                ) {
                    IconBadge(type.icon, type.accent, 44.dp, isTile = true)
                    Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                        Text(t["add.${type.code}"], style = MaterialTheme.typography.titleMedium)
                        Text(t["add.${type.code}Desc"], color = Palette.inkSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** The Terms of Use changed, or were never accepted on this phone. The diary works in both cases. */
@Composable
private fun TermsSheet() {
    val app = LocalApp.current
    val t = app.texts
    val open = rememberOpenLink()
    // Accepting must not change the title while the sheet slides away
    val isChange = remember { app.diary.settings.termsAcceptedVersion != null }
    Column(
        Modifier.verticalScroll(rememberScrollState()).column(ContentWidth.reading)
            .padding(horizontal = Space.xl).padding(top = if (LocalCloseCard.current == null) Space.lg else Space.xl, bottom = Space.xl),
        Arrangement.spacedBy(Space.lg), Alignment.CenterHorizontally,
    ) {
        IconBadge(R.drawable.ic_file_document_outline, Accent.teal, 64.dp)
        Text(
            t[if (isChange) "termsUpdate.titleChanged" else "termsUpdate.titleReview"], Modifier.semantics { heading() },
            textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall,
        )
        Text(t["termsUpdate.body"], textAlign = TextAlign.Center)
        Text(t["termsUpdate.keepUsing"], color = Palette.inkSecondary, textAlign = TextAlign.Center)
        LinkButton(t["termsUpdate.read"], R.drawable.ic_open_in_new) { open(Legal.url(Legal.Page.Terms, app.language)) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FilledButton(t["termsUpdate.accept"], Modifier.testTag("terms-accept")) {
                app.store.acceptTerms()
                app.router.close()
            }
            TextButton(app.router::close, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("terms-later")) { Text(t["termsUpdate.later"]) }
        }
    }
}

/** Each language by its own name, and by its name in the current one. */
@Composable
private fun LanguageSheet() {
    val app = LocalApp.current
    val t = app.texts
    SheetColumn(t["settings.language"], t["settings.languageSubtitle"]) {
        Column(Modifier.fillMaxWidth().card().selectableGroup()) {
            for (language in AppLanguage.entries) {
                if (language != AppLanguage.entries.first()) RowSeparator()
                OptionRow(language.nativeName, language == app.language, "language-option-${language.code}", detail = t["settings.${language.key}"]) {
                    app.store.updateSettings { it.copy(language = language) }
                    app.router.close()
                }
            }
        }
    }
}

val AppLanguage.nativeName: String
    get() = when (this) {
        AppLanguage.English -> "English"
        AppLanguage.Spanish -> "Español"
        AppLanguage.Portuguese -> "Português"
    }
val AppLanguage.key get() = name.lowercase()

@Composable
private fun ReminderIntervalSheet() {
    val app = LocalApp.current
    val t = app.texts
    SheetColumn(t["settings.reminderInterval"]) {
        Column(Modifier.fillMaxWidth().card().selectableGroup()) {
            for (hours in ReminderSettings.INTERVALS) {
                if (hours != ReminderSettings.INTERVALS.first()) RowSeparator()
                OptionRow(t["settings.everyXHours", "count" to "$hours"], hours == app.diary.settings.reminders.intervalHours, "reminder-interval-$hours") {
                    app.updateReminders { it.copy(intervalHours = hours) }
                    app.router.close()
                }
            }
        }
    }
}

/** A row to choose, with a radio button. */
@Composable
fun OptionRow(
    title: String, isSelected: Boolean, tag: String, icon: Int? = null, accent: Accent = Accent.teal, detail: String? = null, select: () -> Unit,
) {
    val haptics = rememberHaptics()
    Row(
        Modifier.fillMaxWidth().selectable(isSelected, role = Role.RadioButton) {
            if (!isSelected) haptics.selection()
            select()
        }.testTag(tag).heightIn(min = 56.dp).padding(horizontal = Space.lg, vertical = Space.sm)
            .semantics(mergeDescendants = true) { contentDescription = spoken(title, detail.takeIf { it != title }) },
        Arrangement.spacedBy(Space.lg), Alignment.CenterVertically,
    ) {
        if (icon != null) Glyph(icon, 24.dp, accent.color)
        Column(Modifier.weight(1f), Arrangement.spacedBy(Space.xxs)) {
            Text(title, fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal)
            if (detail != null) Text(detail, color = Palette.inkSecondary, style = MaterialTheme.typography.bodyMedium)
        }
        RadioButton(isSelected, null)
    }
}
