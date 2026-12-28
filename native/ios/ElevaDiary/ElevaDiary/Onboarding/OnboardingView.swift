import ElevaCore
import SwiftUI

/// Three pages at the first launch. Only the last one, with the medical notice
/// and the terms, opens the diary.
struct OnboardingView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.window) private var window
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var page: Page? = .welcome
    /// Get Started is on the screen. With very large text it is under the
    /// notice, and the button of the footer goes there.
    @State private var showsStart = false
    @State private var scrollsToStart = 0
    /// VoiceOver moves to the title of the new page.
    @AccessibilityFocusState private var focusedTitle: Page?

    enum Page: String, CaseIterable, Identifiable {
        case welcome, track, share
        var id: Self { self }
        var index: Int { Self.allCases.firstIndex(of: self)! }

        var symbols: (main: String, left: String, right: String) {
            switch self {
            case .welcome: ("drop.fill", "chart.bar.fill", "calendar")
            case .track: ("square.and.pencil", "clock.fill", "waterbottle.fill")
            case .share: ("chart.bar.xaxis", "square.and.arrow.up", "doc.text.fill")
            }
        }
        var accent: Accent { self == .track ? .coral : .teal }
    }

    private var current: Page { page ?? .welcome }

    var body: some View {
        VStack(spacing: 0) {
            header
            ScrollView(.horizontal) {
                HStack(spacing: 0) {
                    ForEach(Page.allCases) { page in
                        content(page)
                            .containerRelativeFrame(.horizontal)
                            .scrollTransition(axis: .horizontal) { [reduceMotion] view, phase in
                                view.opacity(phase.isIdentity || reduceMotion ? 1 : 0.2)
                                    .scaleEffect(phase.isIdentity || reduceMotion ? 1 : 0.94)
                            }
                            .accessibilityHidden(page != current)
                    }
                }
                .scrollTargetLayout()
            }
            .scrollTargetBehavior(.paging)
            .scrollPosition(id: $page)
            .scrollIndicators(.hidden)
            footer
        }
        .background(Color.screen)
        .onChange(of: current) { _, page in
            Task {
                try? await Task.sleep(for: .milliseconds(400))
                focusedTitle = page
            }
        }
    }

    private func go(to page: Page) { withAnimation(reduceMotion ? nil : .snappy) { self.page = page } }

    private var header: some View {
        HStack {
            if current != .welcome {
                Button { go(to: Page.allCases[current.index - 1]) } label: {
                    Image(systemName: "chevron.left")
                        .font(.headline)
                        .frame(width: Space.touch, height: Space.touch)
                        .background(Color.surface, in: .circle)
                        .contentShape(.circle)
                }
                .accessibilityLabel(app.texts("common.back"))
                .accessibilityIdentifier("onboarding-back")
            }
            Spacer()
            if current != .share {
                // To the last page: everyone sees the notice and the terms
                Button { go(to: .share) } label: {
                    Text(app.texts("onboarding.skip"))
                        .font(.body.weight(.medium)).foregroundStyle(Color.teal)
                        .padding(.horizontal, Space.md)
                        .frame(minHeight: Space.touch)
                        .contentShape(.rect)
                }
                .accessibilityIdentifier("onboarding-skip")
            }
        }
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        .buttonStyle(.dim)
        .padding(.horizontal, Space.lg)
        .frame(minHeight: 52)
    }

    private func content(_ page: Page) -> some View {
        let t = app.texts
        return ScrollViewReader { proxy in ScrollView {
            VStack(spacing: Space.md) {
                if !window.isShort { Illustration(page: page, isSmall: window.height < 740 || typeSize.isAccessibilitySize) }
                Text(t("onboarding.\(page.rawValue).title"))
                    .font(.title.bold())
                    .accessibilityAddTraits(.isHeader)
                    .accessibilityFocused($focusedTitle, equals: page)
                    .accessibilityIdentifier("onboarding-title-\(page.index)")
                Text(t("onboarding.\(page.rawValue).subtitle")).font(.headline).foregroundStyle(page.accent.color)
                Text(t("onboarding.\(page.rawValue).description")).foregroundStyle(Color.inkSecondary)
                if page == .share {
                    HStack(alignment: .firstTextBaseline, spacing: Space.sm) {
                        Image(systemName: "info.circle").accessibilityHidden(true)
                        Text(t("disclaimer.text")).multilineTextAlignment(.leading)
                    }
                    .font(.subheadline)
                    .foregroundStyle(Color.inkSecondary)
                    .padding(Space.lg)
                    .card()
                    .padding(.top, Space.sm)
                    // With large text the button comes after the notice, not over it
                    if typeSize.isAccessibilitySize {
                        start.padding(.top, Space.sm).id("start")
                            .onScrollVisibilityChange(threshold: 0.1) { showsStart = $0 }
                    }
                }
            }
            .multilineTextAlignment(.center)
            .padding(.horizontal, Space.xl)
            .padding(.vertical, Space.lg)
            .column(480)
        }
        .defaultScrollAnchor(.center, for: .alignment)
        .scrollBounceBehavior(.basedOnSize)
        .onChange(of: scrollsToStart) { withMotion { proxy.scrollTo("start", anchor: .bottom) } }
        }
    }

    private var footer: some View {
        let t = app.texts
        return VStack(spacing: Space.lg) {
            HStack(spacing: Space.sm) {
                ForEach(Page.allCases) { page in
                    Capsule()
                        .fill(Color.teal.opacity(page == current ? 1 : 0.3))
                        .frame(width: page == current ? 24 : 8, height: 8)
                }
            }
            .animation(reduceMotion ? nil : .snappy, value: current)
            .accessibilityElement()
            .accessibilityLabel(t("a11y.settings.pageOf", ["page": "\(current.index + 1)", "total": "\(Page.allCases.count)"]))
            if current == .share {
                if !typeSize.isAccessibilitySize {
                    start
                } else if !showsStart {
                    // Says that there is more
                    Button { scrollsToStart += 1 } label: {
                        HStack(spacing: Space.sm) {
                            Text(t("onboarding.next"))
                            Image(systemName: "arrow.down").accessibilityHidden(true)
                        }
                    }
                    .buttonStyle(.filled)
                    .accessibilityIdentifier("onboarding-more")
                }
            } else {
                Button { go(to: Page.allCases[current.index + 1]) } label: {
                    HStack(spacing: Space.sm) {
                        Text(t("onboarding.next"))
                        Image(systemName: "arrow.right").accessibilityHidden(true)
                    }
                }
                .buttonStyle(.filled)
                .accessibilityIdentifier("onboarding-next")
            }
        }
        .padding(.horizontal, Space.xl)
        .padding(.top, Space.md)
        .padding(.bottom, Space.lg)
        .frame(maxWidth: 440)
    }

    private var start: some View {
        VStack(spacing: Space.lg) {
            Button(app.texts("onboarding.getStarted"), action: app.finishOnboarding)
                .buttonStyle(.filled)
                .accessibilityIdentifier("onboarding-get-started")
            Text(terms).font(.subheadline).multilineTextAlignment(.center).tint(.teal)
                .accessibilityIdentifier("onboarding-terms")
        }
    }

    /// "By continuing, you accept the Terms of Use…", with the documents as
    /// links.
    private var terms: AttributedString {
        let t = app.texts
        let names = ["terms": t("settings.terms"), "privacy": t("settings.privacyPolicy")]
        var text = AttributedString(t("onboarding.acceptance", ["terms": "{terms}", "privacy": "{privacy}"]))
        for (page, name) in [(Legal.Page.terms, "terms"), (.privacy, "privacy")] {
            guard let range = text.range(of: "{\(name)}") else { continue }
            var link = AttributedString(names[name]!)
            link.link = Legal.url(page, language: app.language)
            link.underlineStyle = .single
            text.replaceSubrange(range, with: link)
        }
        return text
    }
}

private struct Illustration: View {
    let page: OnboardingView.Page
    let isSmall: Bool

    var body: some View {
        let size: CGFloat = isSmall ? 116 : 168
        ZStack {
            Circle().fill(page.accent.container)
            Image(systemName: page.symbols.main)
                .font(.system(size: size * 0.36, weight: .medium))
                .foregroundStyle(page.accent.color)
            badge(page.symbols.left).offset(x: -size * 0.46, y: size * 0.24)
            badge(page.symbols.right).offset(x: size * 0.46, y: -size * 0.24)
        }
        .frame(width: size, height: size)
        .padding(.vertical, isSmall ? Space.sm : Space.xl)
        .accessibilityHidden(true)
    }

    private func badge(_ symbol: String) -> some View {
        Image(systemName: symbol)
            .font(.system(size: isSmall ? 17 : 21, weight: .medium))
            .foregroundStyle(page.accent.color)
            .frame(width: isSmall ? 40 : 52, height: isSmall ? 40 : 52)
            .background(Color.surface, in: .circle)
    }
}
