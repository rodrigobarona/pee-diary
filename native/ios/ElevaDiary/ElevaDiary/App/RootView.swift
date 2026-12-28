import Combine
import ElevaCore
import SwiftUI

/// The welcome screens, the diary, or the message that it cannot be read.
struct RootView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.scenePhase) private var scenePhase
    @State private var window = WindowSize()

    var body: some View {
        @Bindable var router = app.router
        ZStack {
            Color.screen.ignoresSafeArea()
            if app.store.state == .failed {
                LoadFailedView()
            } else if !app.store.settings.hasCompletedOnboarding {
                OnboardingView().transition(.opacity)
            } else {
                MainView().transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.25), value: app.store.settings.hasCompletedOnboarding)
        .onGeometryChange(for: WindowSize.self) { proxy in
            let insets = proxy.safeAreaInsets
            return WindowSize(
                width: proxy.size.width + insets.leading + insets.trailing,
                height: proxy.size.height + insets.top + insets.bottom
            )
        } action: { window = $0 }
        .sheet(item: $router.sheet, onDismiss: router.sheetWasDismissed) { sheet in
            SheetContent(sheet: sheet).modifier(AppEnvironment(window: window)).onAppear(perform: router.sheetAppeared)
        }
        .storageAlerts()
        .modifier(AppEnvironment(window: window))
        .onAppear {
            app.syncReminders()
            app.launchIfNeeded()
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { app.refresh() }
        }
        .onReceive(Self.changes) { _ in app.refresh() }
    }

    private static let changes = NotificationCenter.default.publisher(for: .NSCalendarDayChanged)
        .merge(with: NotificationCenter.default.publisher(for: NSLocale.currentLocaleDidChangeNotification))
        .merge(with: NotificationCenter.default.publisher(for: .NSSystemTimeZoneDidChange))
        .receive(on: RunLoop.main)
}

/// The language, calendar and window for every screen and sheet.
private struct AppEnvironment: ViewModifier {
    @Environment(AppModel.self) private var app
    let window: WindowSize

    func body(content: Content) -> some View {
        content
            .tint(.teal)
            .foregroundStyle(Color.ink)
            .environment(\.window, window)
            // The system's date pickers follow these, not the phone's language
            .environment(\.locale, app.formats.locale)
            .environment(\.calendar, app.formats.calendar)
            // Words break, and VoiceOver speaks, in the app's language
            .typesettingLanguage(app.formats.locale.language)
            .onChange(of: app.formats.locale, initial: true) { _, locale in
                UIApplication.shared.accessibilityLanguage = locale.identifier(.bcp47)
            }
    }
}

/// Tells the user, once, that saving failed or that entries were damaged.
/// Waits until no sheet is open: iOS would drop the alert.
private struct StorageAlerts: ViewModifier {
    @Environment(AppModel.self) private var app

    func body(content: Content) -> some View {
        let t = app.texts
        let store = app.store
        let canShow = !app.router.isSheetVisible
        content
            .alert(t("error.saveFailedTitle"), isPresented: Binding {
                canShow && store.saveFailed
            } set: { if !$0 { store.saveFailed = false } }) {
                Button(t("common.ok")) {}
            } message: {
                Text(t("error.saveFailedDescription"))
            }
            .alert(t("error.damagedEntriesTitle"), isPresented: Binding {
                canShow && !store.saveFailed && store.damagedEntries > 0
            } set: { if !$0 { store.damagedEntries = 0 } }) {
                Button(t("common.ok")) {}
            } message: {
                Text(t("error.damagedEntries", count: store.damagedEntries, shown: app.formats.number(store.damagedEntries)))
            }
            // What comes first at launch waited for these
            .onChange(of: store.saveFailed || store.damagedEntries > 0) { _, isTelling in
                if !isTelling { app.launchIfNeeded() }
            }
    }
}
private extension View {
    func storageAlerts() -> some View { modifier(StorageAlerts()) }
}

/// The saved diary could not be read. Nothing is saved until it can be.
private struct LoadFailedView: View {
    @Environment(AppModel.self) private var app
    @State private var confirmsNewDiary = false
    @State private var newDiaryFailed = false

    var body: some View {
        let t = app.texts
        ScrollView {
            VStack(spacing: Space.lg) {
                Image(systemName: "exclamationmark.triangle")
                    .font(.system(size: 56))
                    .foregroundStyle(Color.inkSecondary)
                    .accessibilityHidden(true)
                Text(t("error.loadFailedTitle")).font(.title2.bold()).accessibilityAddTraits(.isHeader)
                Text(t("error.loadFailedDescription")).foregroundStyle(Color.inkSecondary)
                Button {
                    app.store.load()
                    app.refresh()
                    app.launchIfNeeded()
                } label: {
                    Label(t("error.tryAgain"), systemImage: "arrow.clockwise")
                }
                .buttonStyle(.filled)
                .padding(.top, Space.sm)
                .accessibilityIdentifier("load-failed-retry")
                Button(t("error.startNew")) { confirmsNewDiary = true }
                    .font(.subheadline)
                    .foregroundStyle(Color.inkSecondary)
                    .frame(minHeight: Space.touch)
                    .accessibilityIdentifier("load-failed-start-new")
            }
            .multilineTextAlignment(.center)
            .padding(Space.xl)
            .column(400)
        }
        .defaultScrollAnchor(.center, for: .alignment)
        .alert(t("error.startNew"), isPresented: $confirmsNewDiary) {
            Button(t("common.cancel"), role: .cancel) {}
            Button(t("error.startNew"), role: .destructive) {
                do {
                    try app.store.startNewDiary()
                    app.launchIfNeeded()
                } catch {
                    newDiaryFailed = true
                }
            }
        } message: {
            Text(t("error.startNewConfirm"))
        }
        .alert(t("common.error"), isPresented: $newDiaryFailed) {
            Button(t("common.ok")) {}
        } message: {
            Text(t("error.startNewFailed"))
        }
    }
}
