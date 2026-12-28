import ElevaCore
import Foundation

enum AppTab: Hashable { case today, history }

/// Screens pushed on a tab.
enum Page: Hashable { case settings }

/// Everything that slides up. One at a time.
enum Sheet: Hashable, Identifiable {
    case addMenu, add(EntryType), edit(DiaryEntry.ID), goals, export, terms, language, reminderInterval
    var id: Self { self }
}

@Observable
final class Router {
    var tab = AppTab.today
    var today: [Page] = []
    var history: [Page] = []
    var sheet: Sheet? {
        didSet {
            // One that closes before it was ever shown is not dismissed
            if sheet != nil { isSheetVisible = true } else if !hasAppeared { isSheetVisible = false }
        }
    }
    /// Also true while a sheet slides away: an alert would then be lost.
    private(set) var isSheetVisible = false
    /// Counts taps on the tab that is already open: its screen goes to the top.
    private(set) var scrollsToTop = 0

    @ObservationIgnored private var next: Sheet?
    /// SwiftUI shows a new sheet a moment after `sheet` changes. Until then
    /// there is nothing to dismiss, and to wait for.
    @ObservationIgnored private var hasAppeared = false

    func openSettings() {
        switch tab {
        case .today: today = [.settings]
        case .history: history = [.settings]
        }
    }

    func select(_ tab: AppTab) {
        guard self.tab == tab else { return self.tab = tab }
        if tab == .today ? today.isEmpty : history.isEmpty {
            scrollsToTop += 1
        } else {
            today = tab == .today ? [] : today
            history = tab == .history ? [] : history
        }
    }

    /// Opens a sheet. One that is open, or still slides away, closes first:
    /// iOS would lose the new one.
    func present(_ sheet: Sheet) {
        guard hasAppeared else { return self.sheet = sheet }
        next = sheet
        self.sheet = nil
    }

    func sheetAppeared() { hasAppeared = true }

    func sheetWasDismissed() {
        hasAppeared = false
        if let next {
            self.next = nil
            sheet = next
        } else if sheet == nil {
            isSheetVisible = false
        }
    }

    func reset() {
        tab = .today
        today = []
        history = []
        sheet = nil
    }
}
