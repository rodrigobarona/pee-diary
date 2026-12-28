package care.eleva.peediary

import care.eleva.peediary.app.*
import care.eleva.peediary.core.files.DayRange
import care.eleva.peediary.core.files.ExportFolder
import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.rules.DayTotals
import care.eleva.peediary.core.rules.Formats
import care.eleva.peediary.core.rules.Legal
import care.eleva.peediary.core.rules.TimePeriod
import care.eleva.peediary.core.storage.DiaryStore
import care.eleva.peediary.core.storage.SavedDiary
import care.eleva.peediary.entry.FormState
import care.eleva.peediary.reminders.nextReminder
import care.eleva.peediary.sheets.ExportFormat
import care.eleva.peediary.sheets.startingTarget
import java.io.File
import java.time.*
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import kotlin.coroutines.CoroutineContext
import kotlin.test.*
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.io.TempDir

/** Reads and writes at once. */
private object Now : CoroutineDispatcher() {
    override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
}

@OptIn(ExperimentalCoroutinesApi::class)
class AppModelTest {
    private var now: Instant = Instant.parse("2026-12-28T12:00:00Z")
    // As on the phone: what waits for a change sees it before the next line runs
    private val main: CoroutineDispatcher = Now
    private val scope = CoroutineScope(main)
    @TempDir lateinit var folder: File

    @BeforeTest fun start() = Dispatchers.setMain(main)
    @AfterTest fun stop() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun app(
        entries: List<DiaryEntry> = emptyList(), damaged: Int = 0, disk: CoroutineDispatcher = Now,
        settings: (DiarySettings) -> DiarySettings = { it },
    ): AppModel {
        val finished = DiarySettings(language = AppLanguage.English, hasCompletedOnboarding = true, termsAcceptedVersion = Legal.TERMS_VERSION)
        val exports = ExportFolder(File(folder, "exports"))
        val environment = DiaryStore.Environment({ now }, { ZoneOffset.UTC }, { AppLanguage.English })
        val storage = TestStorage(SavedDiary(DiaryData(entries, settings(finished)), damaged))
        return AppModel(DiaryStore(storage, exports, environment, scope, disk), exports, scope, reminders = null, ::formats)
    }

    // The patterns are Android's; any will do here
    private fun formats(language: AppLanguage) = Formats(language, "GB", true, ZoneOffset.UTC, DayOfWeek.MONDAY) { locale, _ ->
        DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.LONG, null, IsoChronology.INSTANCE, locale)
    }

    // Launch

    @Test fun opensTheAddMenuOnce() {
        val app = app { it.copy(opensAddMenuOnLaunch = true) }
        app.started()
        assertEquals(Sheet.AddMenu, app.router.sheet)
        app.router.close()
        app.refresh()
        assertNull(app.router.sheet)
        // Opened again
        app.started()
        assertEquals(Sheet.AddMenu, app.router.sheet)
    }

    @Test fun newTermsComeBeforeTheAddMenu() {
        val app = app { it.copy(opensAddMenuOnLaunch = true, termsAcceptedVersion = "2020-01-01") }
        assertEquals(Sheet.Terms, app.router.sheet)
    }

    @Test fun aMessageAboutDamagedEntriesComesFirst() {
        val disk = StandardTestDispatcher()
        val app = app(damaged = 1, disk = disk) { it.copy(opensAddMenuOnLaunch = true) }
        disk.scheduler.advanceUntilIdle()
        assertEquals(1, app.notice.damagedEntries)
        assertNull(app.router.sheet)
        app.store.noticeShown()
        assertEquals(Sheet.AddMenu, app.router.sheet)
    }

    @Test fun nothingOpensOverTheWelcomeScreens() {
        val app = app { it.copy(opensAddMenuOnLaunch = true, hasCompletedOnboarding = false, termsAcceptedVersion = null) }
        assertNull(app.router.sheet)
        app.finishOnboarding()
        assertTrue(app.diary.settings.hasCompletedOnboarding)
        assertEquals(Legal.TERMS_VERSION, app.diary.settings.termsAcceptedVersion)
        assertNull(app.router.sheet)
    }

    // Closed by the system, and opened again

    @Test fun comesBackToWhatWasOpen() {
        val entries = demoEntries(now, ZoneOffset.UTC, days = 2)
        val before = app(entries)
        before.router.select(Tab.History)
        before.router.edit(entries.last())
        val form = assertIs<Sheet.Form>(before.router.sheet).form
        form.draft = form.draft.copy(notes = "Not saved yet")

        // The place is known before the diary is read
        val disk = StandardTestDispatcher()
        val app = app(entries, disk = disk) { it.copy(opensAddMenuOnLaunch = true) }
        app.restore(before.place())
        assertNull(app.router.sheet)
        disk.scheduler.advanceUntilIdle()
        assertEquals(Tab.History, app.router.tab)
        val restored = assertIs<Sheet.Form>(app.router.sheet).form
        assertEquals(form.draft, restored.draft)
        assertEquals(form.initial, restored.initial)
        assertEquals(entries.last(), restored.original)
        assertTrue(restored.hasChanges)

        // An entry that is gone has no form
        assertNull(FormState.restore(before.place().drop(5)) { null })
        // Only turned or folded: nothing to bring back
        app.router.close()
        app.restore(before.place())
        assertNull(app.router.sheet)
    }

    @Test fun closedAgainBeforeTheDiaryIsReadKeepsThePlace() {
        val entry = demoEntries(now, ZoneOffset.UTC, days = 2).first()
        val before = app(listOf(entry))
        before.router.add(EntryType.Leak)
        val app = app(listOf(entry), disk = StandardTestDispatcher())
        app.restore(before.place())
        assertEquals(before.place(), app.place())
    }

    @Test fun historyComesBackToTheChosenEntry() {
        val entry = demoEntries(now, ZoneOffset.UTC, days = 2).first()
        val day = LocalDate.ofInstant(entry.instant, ZoneOffset.UTC)
        val before = app(listOf(entry))
        before.showHistory(day, entry.type)
        before.history.entry = entry.id
        val disk = StandardTestDispatcher()
        val app = app(listOf(entry), disk = disk)
        app.restore(before.place())
        disk.scheduler.advanceUntilIdle()
        assertEquals(listOf(day, entry.type, entry.id), listOf(app.history.day, app.history.filter, app.history.entry))

        // Today is the new today
        before.showHistory(before.diary.today)
        assertEquals("", before.place()[2])
    }

    @Test fun aNewEntryComesBackWithWhatWasTyped() {
        val app = app()
        app.router.add(EntryType.Fluid)
        val form = assertIs<Sheet.Form>(app.router.sheet).form
        assertFalse(assertNotNull(FormState.restore(form.save()) { null }).hasChanges)
        form.draft = form.draft.copy(amount = "330")
        val restored = assertNotNull(FormState.restore(form.save()) { null })
        assertTrue(restored.hasChanges)
        assertEquals("330", restored.draft.amount)
    }

    // The form

    @Test fun twoTapsOnSaveAreOneEntry() {
        val app = app()
        val form = FormState.new(EntryType.Leak)
        assertTrue(form.save(app.store))
        assertTrue(form.save(app.store))
        assertEquals(1, app.diary.entries.size)
    }

    @Test fun savingWithoutAChangeIsNotAnEdit() {
        val entry = demoEntries(now, ZoneOffset.UTC, days = 2).first()
        val app = app(listOf(entry))
        assertTrue(FormState.editing(entry).save(app.store))
        assertEquals(entry, app.diary.entry(entry.id))
        val form = FormState.editing(entry)
        form.draft = form.draft.copy(notes = "Late")
        assertTrue(form.save(app.store))
        assertEquals(1, app.diary.entry(entry.id)?.editHistory?.size)
    }

    @Test fun aDrinkWithoutAnAmountStaysInTheForm() {
        val app = app()
        val form = FormState.new(EntryType.Fluid)
        form.draft = form.draft.copy(amount = "")
        assertFalse(form.save(app.store))
        assertEquals(FormState.Question.AmountMissing, form.question)
        assertTrue(app.diary.entries.isEmpty())
    }

    // Moving around

    @Test fun theOpenTabGoesToTheTop() {
        val router = Router()
        router.select(Tab.History)
        assertEquals(0, router.scrollsToTop)
        router.select(Tab.History)
        assertEquals(1, router.scrollsToTop)
    }

    @Test fun historyFollowsTheNewDayOnlyFromTheOldOne() {
        val app = app()
        val today = app.diary.today
        now = now.plus(Duration.ofDays(1))
        app.refresh()
        assertEquals(today.plusDays(1), app.history.day)
        app.history.day = today.minusDays(5)
        now = now.plus(Duration.ofDays(1))
        app.refresh()
        assertEquals(today.minusDays(5), app.history.day)
    }

    @Test fun todayOpensHistoryWhereItWasTapped() {
        val app = app()
        val day = app.diary.today.minusDays(3)
        app.history.entry = "old"
        app.showHistory(day, period = TimePeriod.Evening)
        assertEquals(Tab.History, app.router.tab)
        assertEquals(day, app.history.day)
        assertEquals(setOf(TimePeriod.Evening), app.history.expanded)
        assertNull(app.history.entry)
        app.showHistory(app.diary.today, filter = EntryType.Leak)
        assertEquals(EntryType.Leak, app.history.filter)
        assertEquals(TimePeriod.entries.toSet(), app.history.expanded)
    }

    // Actions

    @Test fun clearAllForgetsWhatHistoryShowed() {
        val app = app(demoEntries(now, ZoneOffset.UTC)) { it.copy(language = AppLanguage.Portuguese, fluidTarget = 2_000.0) }
        app.showHistory(app.diary.today.minusDays(9), EntryType.Leak)
        app.clearAll()
        assertTrue(app.diary.entries.isEmpty())
        assertNull(app.diary.settings.fluidTarget)
        assertEquals(AppLanguage.Portuguese, app.language)
        assertEquals(app.diary.today, app.history.day)
        assertNull(app.history.filter)
    }

    @Test fun aTargetStartsFromWhatTheUserDrinks() {
        fun day(amount: Double) = DayTotals(LocalDate.of(2026, 12, 1), 0, amount, 0, 0.0, 0)
        assertEquals(1_500.0, startingTarget(emptyList()))
        assertEquals(1_750.0, startingTarget(listOf(day(0.0), day(1_900.0), day(1_700.0))))
        assertEquals(500.0, startingTarget(listOf(day(100.0))))
        assertEquals(5_000.0, startingTarget(listOf(day(20_000.0))))
    }

    @Test fun theNextReminderIsTodayOrTomorrow() {
        val lisbon = ZoneId.of("Europe/Lisbon")
        fun next(at: String, vararg hours: Int) = nextReminder(hours.toList(), LocalDateTime.parse(at).atZone(lisbon))?.toLocalDateTime().toString()
        assertEquals("2026-12-28T10:00", next("2026-12-28T07:30", 7, 10, 13))
        // When one shows, the next is not the same one again
        assertEquals("2026-12-28T13:00", next("2026-12-28T10:00", 7, 10, 13))
        assertEquals("2026-12-29T07:00", next("2026-12-28T13:00:01", 7, 10, 13))
        assertNull(nextReminder(emptyList(), ZonedDateTime.now()))
        // The night the clock goes forward has no 01:30: still one a day
        assertEquals("2026-03-29T02:00", next("2026-03-28T23:00", 1))
    }

    // Files

    @Test fun exportsAndSharesAFile() = runBlocking {
        val app = app(demoEntries(now, ZoneOffset.UTC, days = 5))
        for (format in listOf(ExportFormat.Csv, ExportFormat.Json)) {
            app.export(format, DayRange(app.diary.today.minusDays(4), app.diary.today)).join()
            val file = assertNotNull(app.fileToShare)
            assertEquals(format.code, file.extension)
            assertTrue(file.length() > 100)
            assertNull(app.work)
        }
        app.exportBackup().join()
        assertEquals(ExportFolder.BACKUP_NAME, app.fileToShare?.name)
    }

    @Test fun aBackupComesBack() = runBlocking {
        val entries = demoEntries(now, ZoneOffset.UTC, days = 5)
        val old = app(entries) { it.copy(language = AppLanguage.Spanish) }
        old.exportBackup().join()
        val file = assertNotNull(old.fileToShare)
        val text = file.readText()

        val app = app()
        app.importBackup { ("\uFEFF" + text).byteInputStream() }.join()
        assertEquals(entries.map { it.id }.toSet(), app.diary.entries.map { it.id }.toSet())
        assertContains(assertNotNull(app.message).text, "${entries.size}")
        assertEquals(app.texts["settings.importBackup"], app.message?.title)

        app.message = null
        for (open in listOf({ "not a backup".byteInputStream() }, { null })) {
            app.importBackup(open).join()
            assertEquals(app.texts["settings.importBackupError"], app.message?.text)
            assertEquals(entries.size, app.diary.entries.size)
        }
    }
}
