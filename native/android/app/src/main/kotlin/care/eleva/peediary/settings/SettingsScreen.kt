package care.eleva.peediary.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import care.eleva.peediary.R
import care.eleva.peediary.app.Alert
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.app.Message
import care.eleva.peediary.app.Sheet
import care.eleva.peediary.app.TextScale
import care.eleva.peediary.app.rememberOpenLink
import care.eleva.peediary.core.rules.Legal
import care.eleva.peediary.design.*
import care.eleva.peediary.entry.fieldColors
import care.eleva.peediary.sheets.nativeName

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val app = LocalApp.current
    val t = app.texts
    val settings = app.diary.settings
    val behavior = TopAppBarDefaults.pinnedScrollBehavior()
    var confirms by rememberSaveable { mutableStateOf<Confirm?>(null) }
    Scaffold(
        Modifier.nestedScroll(behavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text(t["settings.title"], Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton({ app.router.showsSettings = false }, Modifier.testTag("settings-back")) {
                        Icon(painterResource(R.drawable.ic_arrow_left), t["common.back"])
                    }
                },
                scrollBehavior = behavior,
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().testTag("settings-scroll").verticalScroll(rememberScrollState()).padding(padding)
                .column(ContentWidth.reading).padding(bottom = Space.xl),
        ) {
            Section(t["goals.title"])
            Row(
                "goals", R.drawable.ic_target, t["settings.editGoals"],
                settings.fluidTarget?.let { "${app.formats.number(it)} ml" } ?: t["goals.noTarget"],
            ) { app.router.sheet = Sheet.Goals }

            Section(t["settings.general"])
            Row("language", R.drawable.ic_translate, t["settings.language"], app.language.nativeName) { app.router.sheet = Sheet.Language }
            SwitchRow(
                "open-add-menu", R.drawable.ic_plus_circle, t["settings.openAddMenuOnLaunch"], t["settings.openAddMenuOnLaunchDescription"],
                settings.opensAddMenuOnLaunch,
            ) { value -> app.store.updateSettings { it.copy(opensAddMenuOnLaunch = value) } }
            Row("tutorial", R.drawable.ic_school, t["settings.viewTutorial"], t["settings.viewTutorialDescription"], onClick = app::viewTutorial)

            Section(t["settings.reminders"])
            Reminders()

            Section(t["settings.data"])
            Row("export", R.drawable.ic_download, t["settings.export"], t["settings.exportDescription"]) {
                if (app.diary.entries.isEmpty()) app.message = Message(t["settings.export"], t["settings.noDataToExport"])
                else app.router.sheet = Sheet.Export
            }

            Section(t["settings.localBackup"])
            val isFree = app.work == null
            Row(
                "export-backup", R.drawable.ic_file_export, t["settings.exportBackup"], t["settings.exportBackupDescription"], isEnabled = isFree,
                end = { if (app.work == AppModel.Work.Backup) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) },
            ) { app.exportBackup() }
            Row("import-backup", R.drawable.ic_file_import, t["settings.importBackup"], t["settings.importBackupDescription"], isEnabled = isFree) {
                confirms = Confirm.Import
            }
            RowSeparator()
            // On its own, after everything else that is about data
            Row(
                "clear-data", R.drawable.ic_delete, t["settings.clearData"], t["settings.clearDataDescription"], isEnabled = isFree,
                isDestructive = true,
            ) { confirms = Confirm.Clear }

            Section(t["settings.about"])
            Row("version", R.drawable.ic_information, t["settings.version"], version(LocalContext.current))
            Row("medical-info", R.drawable.ic_information_outline, t["settings.medicalInfo"]) {
                app.message = Message(t["settings.medicalInfo"], t["disclaimer.text"])
            }
            Row("made-with-care", R.drawable.ic_heart, t["settings.madeWithCare"], t["settings.byElevaCare"])

            Section(t["settings.legal"])
            Link("privacy-policy", R.drawable.ic_shield_lock, t["settings.privacyPolicy"], Legal.Page.Privacy)
            Link("terms", R.drawable.ic_file_document, t["settings.terms"], Legal.Page.Terms)
            Link(
                "privacy-choices", R.drawable.ic_delete_circle, t["settings.privacyChoices"], Legal.Page.PrivacyChoices,
                t["settings.privacyChoicesDescription"],
            )
            val count = app.diary.entries.size
            Text(
                t.count("settings.entriesRecorded", count, shown = app.formats.number(count)), Modifier.fillMaxWidth().padding(Space.lg),
                Palette.inkSecondary, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    Confirmations(confirms) { confirms = null }
}

private fun version(context: Context): String {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return "${info.versionName} (${PackageInfoCompat.getLongVersionCode(info)})"
}

private enum class Confirm { Import, Clear }

@Composable
private fun Confirmations(confirm: Confirm?, close: () -> Unit) {
    val app = LocalApp.current
    val t = app.texts
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val chooseFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) app.importBackup { context.contentResolver.openInputStream(uri) }
    }
    when (confirm) {
        null -> Unit
        Confirm.Import -> Alert(
            t["settings.importBackup"], t["settings.importBackupConfirm"], t["settings.restore"],
            onConfirm = {
                close()
                try {
                    // Some apps do not know what a .json file is
                    chooseFile.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
                } catch (_: ActivityNotFoundException) {
                    app.message = Message(t["common.error"], t["settings.importBackupError"])
                }
            },
            onDismiss = close, dismiss = t["common.cancel"], isDestructive = true,
        )
        Confirm.Clear -> {
            var typed by rememberSaveable { mutableStateOf("") }
            val word = t["settings.clearDataConfirmWord"]
            Alert(
                t["settings.clearData"], t["settings.clearDataConfirm"], t["common.delete"],
                onConfirm = {
                    close()
                    haptics.warning()
                    app.clearAll()
                },
                onDismiss = close, dismiss = t["common.cancel"], isDestructive = true, isConfirmEnabled = typed.trim().equals(word, ignoreCase = true),
            ) {
                OutlinedTextField(
                    typed, { typed = it }, Modifier.fillMaxWidth().testTag("clear-data-word"), label = { Text(t["settings.clearDataTypeConfirm"]) },
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false), singleLine = true,
                    colors = fieldColors(),
                )
            }
        }
    }
}

// Reminders

@Composable
private fun Reminders() {
    val app = LocalApp.current
    val t = app.texts
    val context = LocalContext.current
    val reminders = app.diary.settings.reminders
    val scheduler = app.reminders
    var isAllowed by remember { mutableStateOf(true) }
    var asks by rememberSaveable { mutableStateOf(false) }
    // The user may come back from the phone's settings
    LifecycleResumeEffect(scheduler) {
        isAllowed = scheduler?.isAllowed() ?: true
        onPauseOrDispose {}
    }
    fun turnOn() {
        isAllowed = scheduler?.isAllowed() ?: true
        if (isAllowed) app.updateReminders { it.copy(enabled = true) } else asks = true
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { turnOn() }

    SwitchRow("reminders", R.drawable.ic_bell, t["settings.remindersEnabled"], t["settings.remindersEnabledDescription"], reminders.enabled) { isOn ->
        when {
            !isOn -> app.updateReminders { it.copy(enabled = false) }
            scheduler == null || scheduler.isAllowed() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> turnOn()
            else -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    AnimatedVisibility(reminders.enabled) {
        Column {
            if (!isAllowed) {
                Row(
                    "notifications-off", R.drawable.ic_bell_off_outline, t["settings.notificationsOff"], t["settings.notificationsOffDescription"],
                    end = { Glyph(R.drawable.ic_open_in_new, 20.dp, Palette.inkSecondary) },
                ) { context.startActivity(notificationSettings(context)) }
            }
            Row(
                "reminder-interval", R.drawable.ic_clock_outline, t["settings.reminderInterval"],
                t["settings.everyXHours", "count" to "${reminders.intervalHours}"],
            ) { app.router.sheet = Sheet.ReminderInterval }
            SwitchRow(
                "quiet-hours", R.drawable.ic_moon_waning_crescent, t["settings.quietHoursEnabled"],
                if (reminders.quietHoursEnabled) "${app.formats.time(reminders.quietHoursStart)}–${app.formats.time(reminders.quietHoursEnd)}"
                else t["settings.quietHoursEnabledDescription"],
                reminders.quietHoursEnabled,
            ) { value -> app.updateReminders { it.copy(quietHoursEnabled = value) } }
        }
    }
    if (asks) {
        Alert(
            t["settings.permissionRequired"], t["settings.permissionRequiredDescription"], t["settings.title"],
            onConfirm = {
                asks = false
                context.startActivity(notificationSettings(context))
            },
            onDismiss = { asks = false }, dismiss = t["common.cancel"],
        )
    }
}

private fun notificationSettings(context: Context) =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

// Rows

@Composable
private fun Section(title: String) = SectionTitle(title, Modifier.padding(horizontal = Space.lg).padding(top = Space.xl, bottom = Space.sm))

/** An icon, a title with a line under it, and what is at the end. Without `onClick` it only tells something. */
@Composable
private fun Row(
    id: String, icon: Int, title: String, detail: String? = null, isEnabled: Boolean = true, isDestructive: Boolean = false,
    end: @Composable () -> Unit = {}, onClick: (() -> Unit)? = null,
) {
    val tap = if (onClick == null) Modifier.semantics(mergeDescendants = true) {} else Modifier.clickable(isEnabled, role = Role.Button, onClick = onClick)
    RowContent(Modifier.then(tap).testTag("settings-row-$id"), icon, title, detail, isEnabled, isDestructive, end)
}

@Composable
private fun SwitchRow(id: String, icon: Int, title: String, detail: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val haptics = rememberHaptics()
    val toggle = Modifier.toggleable(value, role = Role.Switch) { haptics.toggle(it); onChange(it) }
    RowContent(toggle.testTag("settings-row-$id"), icon, title, detail) { Switch(value, null) }
}

@Composable
private fun Link(id: String, icon: Int, title: String, page: Legal.Page, detail: String? = null) {
    val app = LocalApp.current
    val open = rememberOpenLink()
    Row(id, icon, title, detail, end = { Glyph(R.drawable.ic_open_in_new, 20.dp, Palette.inkSecondary) }) { open(Legal.url(page, app.language)) }
}

@Composable
private fun RowContent(
    modifier: Modifier, icon: Int, title: String, detail: String?, isEnabled: Boolean = true, isDestructive: Boolean = false, end: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    fun color(normal: androidx.compose.ui.graphics.Color) = if (isEnabled) normal else normal.copy(alpha = 0.5f)
    Row(
        modifier.fillMaxWidth().heightIn(min = if (detail == null) 56.dp else 72.dp).padding(horizontal = Space.lg, vertical = Space.sm),
        Arrangement.spacedBy(Space.lg), Alignment.CenterVertically,
    ) {
        // Very large text needs the width
        if (!TextScale.isHuge) Glyph(icon, 24.dp, color(if (isDestructive) scheme.error else scheme.onSurfaceVariant))
        Column(Modifier.weight(1f), Arrangement.spacedBy(Space.xxs)) {
            Text(title, color = color(if (isDestructive) scheme.error else scheme.onSurface))
            if (detail != null) Text(detail, color = color(scheme.onSurfaceVariant), style = MaterialTheme.typography.bodyMedium)
        }
        end()
    }
}
