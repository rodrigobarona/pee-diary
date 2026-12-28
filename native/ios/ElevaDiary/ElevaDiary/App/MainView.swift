import ElevaCore
import SwiftUI

/// The two tabs. Their bar is the app's own: the system's cannot hold the "+"
/// between two tabs, and beside a wide window it becomes a rail.
struct MainView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.window) private var window

    var body: some View {
        @Bindable var router = app.router
        HStack(spacing: 0) {
            TabView(selection: $router.tab) {
                Tab(value: AppTab.today) {
                    NavigationStack(path: $router.today) {
                        TodayView().tabRoot(title: app.texts("tabs.home"), isLarge: true)
                    }
                    .toolbarVisibility(.hidden, for: .tabBar)
                }
                Tab(value: AppTab.history) {
                    NavigationStack(path: $router.history) {
                        HistoryView().tabRoot(title: app.texts("tabs.history"), isLarge: false)
                    }
                    .toolbarVisibility(.hidden, for: .tabBar)
                }
            }
            if !window.isCompact { SideRail() }
        }
    }
}

private extension View {
    func tabRoot(title: String, isLarge: Bool) -> some View { modifier(TabRoot(title: title, isLarge: isLarge)) }
}

/// What the first screens of both tabs have: the title, the gear and the bar.
/// The bar belongs to the screen, so it slides away with it when Settings
/// opens, as the system's does.
private struct TabRoot: ViewModifier {
    @Environment(AppModel.self) private var app
    @Environment(\.window) private var window
    let title: String
    let isLarge: Bool

    func body(content: Content) -> some View {
        content
            .modifier(BottomBarInset(isShown: window.isCompact))
            .background(Color.screen)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(isLarge ? .large : .inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(app.texts("tabs.settings"), systemImage: "gearshape") { app.router.openSettings() }
                        .accessibilityIdentifier("settings-button")
                }
            }
            .navigationDestination(for: Page.self) { page in
                switch page {
                case .settings: SettingsView()
                }
            }
    }
}

private struct BottomBarInset: ViewModifier {
    let isShown: Bool
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content.safeAreaBar(edge: .bottom, spacing: 0) { if isShown { BottomBar() } }
        } else {
            content.safeAreaInset(edge: .bottom, spacing: 0) { if isShown { BottomBar() } }
        }
    }
}

private struct BottomBar: View {
    var body: some View {
        if #available(iOS 26, *) {
            bar
                .padding(.horizontal, Space.xs)
                .frame(height: 62)
                .glassEffect(.regular, in: .capsule)
                .frame(maxWidth: 420)
                .padding(.horizontal, Space.xl)
                .padding(.top, Space.xs)
        } else {
            bar
                .frame(height: 50)
                .frame(maxWidth: .infinity)
                .background(.bar)
                .overlay(alignment: .top) { RowSeparator(inset: 0) }
        }
    }

    // The "+" is an action, not a tab: VoiceOver counts two tabs
    private var bar: some View {
        HStack(spacing: 72) {
            TabButton(tab: .today)
            TabButton(tab: .history)
        }
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isTabBar)
        .overlay { AddButton(size: 46) }
    }
}

/// Beside the content of a wide window, on the side where the iPhone Duo
/// keeps its controls. The "+" is at the top, near the hand that holds it.
private struct SideRail: View {
    var body: some View {
        VStack(spacing: Space.xxl) {
            AddButton(size: 50)
            VStack(spacing: Space.md) {
                TabButton(tab: .today).frame(height: 56)
                TabButton(tab: .history).frame(height: 56)
            }
            .accessibilityElement(children: .contain)
            .accessibilityAddTraits(.isTabBar)
            Spacer(minLength: 0)
        }
        .padding(.top, Space.xl)
        .frame(width: WindowSize.railWidth)
        .background(Color.muted, ignoresSafeAreaEdges: .all)
        .overlay(alignment: .leading) {
            Rectangle().fill(Color(uiColor: .separator)).frame(width: 0.5).ignoresSafeArea()
        }
    }
}

private struct TabButton: View {
    @Environment(AppModel.self) private var app
    let tab: AppTab

    var body: some View {
        let isSelected = app.router.tab == tab
        let title = app.texts(tab == .today ? "tabs.home" : "tabs.history")
        let symbol = tab == .today ? "sun.horizon" : "calendar"
        Button { app.router.select(tab) } label: {
            VStack(spacing: Space.xxs) {
                Image(systemName: isSelected && tab == .today ? "\(symbol).fill" : symbol)
                    .font(.system(size: 21, weight: isSelected ? .semibold : .regular))
                    .frame(height: 26)
                Text(title).font(.system(size: 11, weight: isSelected ? .semibold : .medium)).lineLimit(1)
            }
            .foregroundStyle(isSelected ? Color.teal : .inkSecondary)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .contentShape(.rect)
        }
        .buttonStyle(.dim)
        .accessibilityLabel(title)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .accessibilityIdentifier(tab == .today ? "tab-today" : "tab-history")
        // The bar does not grow with the text: a long press shows it large
        .accessibilityShowsLargeContentViewer { Label(title, systemImage: symbol) }
    }
}

private struct AddButton: View {
    @Environment(AppModel.self) private var app
    let size: CGFloat

    var body: some View {
        let title = app.texts("add.title")
        Button { app.router.present(.addMenu) } label: {
            Image(systemName: "plus")
                .font(.system(size: 22, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: size, height: size)
                .background(Color.teal, in: .circle)
                .contentShape(.circle)
        }
        .buttonStyle(.dim)
        .accessibilityLabel(title)
        .accessibilityIdentifier("add-entry-button")
        .accessibilityShowsLargeContentViewer { Label(title, systemImage: "plus") }
    }
}
