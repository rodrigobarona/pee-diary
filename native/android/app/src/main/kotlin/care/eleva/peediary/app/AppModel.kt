package care.eleva.peediary.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import care.eleva.peediary.core.files.Backup
import care.eleva.peediary.core.files.DayRange
import care.eleva.peediary.core.files.ExportFolder
import care.eleva.peediary.core.model.AppLanguage
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.model.ReminderSettings
import care.eleva.peediary.core.rules.Formats
import care.eleva.peediary.core.rules.LaunchAction
import care.eleva.peediary.core.rules.Texts
import care.eleva.peediary.core.rules.TimePeriod
import care.eleva.peediary.core.storage.Diary
import care.eleva.peediary.core.storage.DiaryStore
import care.eleva.peediary.core.storage.StorageNotice
import care.eleva.peediary.entry.FormState
import care.eleva.peediary.history.HistoryState
import care.eleva.peediary.reminders.ReminderScheduler
import care.eleva.peediary.sheets.ExportFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Something to tell the user, with only an OK. */
data class Message(val title: String, val text: String)

/**
 * What the whole app shares: the diary, where the user is, and the texts and
 * formats of the chosen language. Called on the main thread.
 */
class AppModel(
    val store: DiaryStore,
    private val exports: ExportFolder,
    private val scope: CoroutineScope,
    /** Null in tests: nothing is asked or scheduled. */
    val reminders: ReminderScheduler?,
    private val deviceFormats: (AppLanguage) -> Formats,
    private val languageChanged: (AppLanguage) -> Unit = {},
) {
    val router = Router()

    /** The diary as the screens show it. */
    var diary by mutableStateOf(store.diary.value)
        private set
    var notice by mutableStateOf(StorageNotice())
        private set
    /** The phone's settings can change while the app runs: see `refresh`. */
    var formats by mutableStateOf(deviceFormats(diary.settings.language))
        private set
    val texts: Texts get() = Texts.of(diary.settings.language)
    val language: AppLanguage get() = diary.settings.language

    val history = HistoryState(diary.today)

    // Work with files, which goes on when the user leaves the screen
    enum class Work { Export, Backup }
    var work by mutableStateOf<Work?>(null)
        private set
    var message by mutableStateOf<Message?>(null)
    /** A file that is ready to be shared, until the system's share sheet opens. */
    var fileToShare by mutableStateOf<File?>(null)

    private var hasLaunched = false
    private var savedPlace: List<String>? = null

    init {
        scope.launch(Dispatchers.Main.immediate) { store.diary.collect(::show) }
        scope.launch(Dispatchers.Main.immediate) {
            store.notice.collect {
                notice = it
                // What comes first at launch waited for these
                launchIfNeeded()
            }
        }
    }

    private fun show(new: Diary) {
        val old = diary
        diary = new
        if (new.settings.language != formats.language) formats = deviceFormats(new.settings.language)
        // History follows to the new day only from the old one
        if (new.today != old.today && history.day == old.today && history.entry == null) history.day = new.today
        if (new.phase != Diary.Phase.Ready) return
        if (old.phase != Diary.Phase.Ready || new.settings != old.settings) {
            languageChanged(new.settings.language)
            // The reminders have their texts in them
            reminders?.sync(new.settings.reminders, texts)
        }
        launchIfNeeded()
    }

    /** When the app comes back, at midnight, and when the phone's clock, region or time zone changes. */
    fun refresh() {
        formats = deviceFormats(language)
        store.refresh()
        if (diary.phase == Diary.Phase.Ready) reminders?.sync(diary.settings.reminders, texts)
    }

    // Launch

    /** The user opened the app, not only came back to it. */
    fun started() {
        hasLaunched = false
        router.reset()
        launchIfNeeded()
    }

    /** Shows the one thing that comes first, once per launch. */
    private fun launchIfNeeded() {
        if (hasLaunched || diary.phase != Diary.Phase.Ready || store.notice.value != StorageNotice()) return
        hasLaunched = true
        savedPlace?.let { return goBackTo(it) }
        val settings = diary.settings
        when (LaunchAction.of(settings.hasCompletedOnboarding, settings.termsAcceptedVersion, settings.opensAddMenuOnLaunch)) {
            LaunchAction.TermsUpdate -> router.sheet = Sheet.Terms
            LaunchAction.AddMenu -> router.sheet = Sheet.AddMenu
            // Not a sheet: RootScreen shows it until it is finished
            LaunchAction.Onboarding, LaunchAction.None -> Unit
        }
    }

    /**
     * Where the user is, in words the system can keep. Android may close an
     * app that is not on the screen, and what was typed must not be lost.
     */
    fun place(): List<String> = savedPlace ?: buildList {
        add(router.tab.name)
        add(router.showsSettings.toString())
        // Today may be another day by then
        add(history.day.takeIf { it != diary.today }?.toString().orEmpty())
        add(history.filter?.code.orEmpty())
        add(history.entry.orEmpty())
        when (val sheet = router.sheet) {
            null -> Unit
            is Sheet.Form -> addAll(sheet.form.save())
            else -> add(Sheet.simple.indexOf(sheet).toString())
        }
    }

    fun restore(place: List<String>?) {
        // Still in memory: everything is where it was
        if (place == null || hasLaunched) return
        savedPlace = place
        launchIfNeeded()
    }

    private fun goBackTo(place: List<String>) {
        savedPlace = null
        router.tab = Tab.entries.firstOrNull { it.name == place[0] } ?: Tab.Today
        router.showsSettings = place[1].toBoolean()
        history.show(
            runCatching { LocalDate.parse(place[2]) }.getOrDefault(diary.today), EntryType.entries.firstOrNull { it.code == place[3] },
        )
        history.entry = place[4].ifEmpty { null }
        val sheet = place.drop(5)
        router.sheet = when (sheet.size) {
            0 -> null
            1 -> Sheet.simple.getOrNull(sheet[0].toInt())
            else -> FormState.restore(sheet, diary::entry)?.let(Sheet::Form)
        }
    }

    // Actions of more than one screen

    fun showHistory(day: LocalDate, filter: EntryType? = null, period: TimePeriod? = null) {
        history.show(day, filter, period)
        router.tab = Tab.History
    }

    fun updateReminders(change: (ReminderSettings) -> ReminderSettings) = store.updateSettings { it.copy(reminders = change(it.reminders)) }

    /** Everything Clear All Data promises. */
    fun clearAll() {
        store.clearAll()
        history.show(diary.today)
        reminders?.cancelAll()
    }

    fun finishOnboarding() {
        router.reset()
        store.completeOnboarding()
    }

    fun viewTutorial() {
        router.reset()
        store.updateSettings { it.copy(hasCompletedOnboarding = false) }
    }

    /** Start a New Diary, after a failure. */
    fun startNewDiary() = scope.launch {
        if (!store.startNewDiary()) message = Message(texts["common.error"], texts["error.startNewFailed"])
    }

    // Files

    fun export(format: ExportFormat, range: DayRange): Job {
        val diary = diary
        val texts = texts
        val formats = formats
        return share(Work.Export, "export.error") {
            val entries = range.filter(diary.entries, diary.zone)
            exports.write(ExportFolder.name(range, format.code)) { file -> format.write(entries, texts, formats, file) }
        }
    }

    fun exportBackup(): Job = share(Work.Backup, "settings.exportBackupError") {
        val text = store.backup()
        exports.write(ExportFolder.BACKUP_NAME) { it.writeText(text) }
    }

    private fun share(kind: Work, error: String, write: () -> File) = whenFree(kind) {
        try {
            fileToShare = withContext(Dispatchers.IO) { write() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            message = Message(texts["common.error"], texts[error])
        }
    }

    /** `open` gives the text of the chosen file. */
    fun importBackup(open: () -> InputStream?): Job = whenFree(Work.Backup) {
        message = try {
            val text = withContext(Dispatchers.IO) { checkNotNull(open()).use(::readBackup) }
            val backup = store.importBackup(text.removePrefix("\uFEFF"))
            history.show(diary.today)
            // In the language of the backup
            val restored = texts.count("settings.importBackupSuccess", backup.entries.size, shown = formats.number(backup.entries.size))
            val skipped = backup.skippedEntries.takeIf { it > 0 }
                ?.let { texts.count("settings.importBackupSkipped", it, shown = formats.number(it)) }
            Message(texts["settings.importBackup"], listOfNotNull(restored, skipped).joinToString("\n\n"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val isNewer = (error as? Backup.ReadException)?.error == Backup.Error.IncompatibleVersion
            Message(texts["common.error"], texts[if (isNewer) "settings.importBackupIncompatible" else "settings.importBackupError"])
        }
    }

    /** One at a time: each deletes the files of the one before. */
    private fun whenFree(kind: Work, action: suspend () -> Unit): Job = scope.launch {
        if (work != null) return@launch
        work = kind
        try { action() } finally { work = null }
    }
}

/** Stops at a size no diary has, some 80,000 entries: the user may have picked a film. */
private fun readBackup(file: InputStream): String {
    val bytes = ByteArrayOutputStream()
    val part = ByteArray(64 * 1024)
    while (true) {
        val count = file.read(part)
        if (count < 0) return bytes.toString(Charsets.UTF_8.name())
        // Before it takes the memory
        if (bytes.size() + count > 20 * 1024 * 1024) throw IOException("Too large for a backup")
        bytes.write(part, 0, count)
    }
}
