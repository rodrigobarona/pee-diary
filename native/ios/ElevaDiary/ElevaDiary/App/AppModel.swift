import ElevaCore
import SwiftUI

/// What the whole app shares: the diary, where the user is, and the texts and
/// formats of the chosen language.
@Observable
final class AppModel {
    let store: DiaryStore
    let exports: ExportFolder
    let router = Router()
    let history: HistoryState
    let reminders: ReminderScheduler

    @ObservationIgnored private var cachedFormats: Formats?
    /// Changes with the phone's clock, region or time zone, so the screens
    /// write their dates again.
    private var deviceSettings = 0
    @ObservationIgnored private var hasLaunched = false

    init(store: DiaryStore, exports: ExportFolder = ExportFolder(), reminders: ReminderScheduler = ReminderScheduler()) {
        self.store = store
        self.exports = exports
        self.reminders = reminders
        history = HistoryState(day: store.today)
    }

    static func launch() -> AppModel {
        #if DEBUG
        if let test = TestDiary.fromEnvironment { return test }
        #endif
        return AppModel(store: DiaryStore(storage: DiskStorage()))
    }

    var language: AppLanguage { store.settings.language }
    var texts: Texts { Texts(language) }
    var formats: Formats {
        _ = deviceSettings
        if let cachedFormats, cachedFormats.language == language { return cachedFormats }
        let formats = Formats.device(language)
        cachedFormats = formats
        return formats
    }

    /// At launch, when the app comes back, at midnight, and when the phone's
    /// clock, region or time zone changes.
    func refresh() {
        cachedFormats = nil
        deviceSettings += 1
        let yesterday = store.today
        store.refresh()
        // History follows to the new day only from the old one
        if store.today != yesterday, history.day == yesterday, history.entry == nil { history.day = store.today }
        syncReminders()
    }

    func syncReminders() {
        guard store.state == .ready else { return }
        reminders.sync(store.settings.reminders, texts: texts)
    }

    /// Shows the one thing that comes first, once per launch.
    func launchIfNeeded() {
        guard !hasLaunched, store.state == .ready, !store.saveFailed, store.damagedEntries == 0 else { return }
        hasLaunched = true
        let settings = store.settings
        switch LaunchAction(
            hasCompletedOnboarding: settings.hasCompletedOnboarding, termsAcceptedVersion: settings.termsAcceptedVersion,
            opensAddMenu: settings.opensAddMenuOnLaunch
        ) {
        case .termsUpdate: router.present(.terms)
        case .addMenu: router.present(.addMenu)
        // Onboarding is not a sheet: RootView shows it until it is finished
        case .onboarding, .none: break
        }
    }

    // MARK: Actions of more than one screen

    func showHistory(_ day: Day, filter: EntryType? = nil, period: TimePeriod? = nil) {
        history.show(day, filter: filter, period: period)
        // Settings may still be open there
        router.history = []
        router.tab = .history
    }

    func setLanguage(_ language: AppLanguage) {
        store.updateSettings { $0.language = language }
        // Scheduled reminders have their texts in them
        syncReminders()
    }

    func updateReminders(_ change: (inout ReminderSettings) -> Void) {
        store.updateSettings { change(&$0.reminders) }
        syncReminders()
    }

    /// The diary is another one now, perhaps in another language.
    func backupWasImported() {
        history.show(store.today)
        syncReminders()
    }

    /// Everything Clear All Data promises.
    func clearAll() {
        store.clearAll()
        history.show(store.today)
        reminders.cancelAll()
        Haptics.warning()
    }

    func finishOnboarding() {
        router.reset()
        store.completeOnboarding()
    }

    func viewTutorial() { store.updateSettings { $0.hasCompletedOnboarding = false } }
}
