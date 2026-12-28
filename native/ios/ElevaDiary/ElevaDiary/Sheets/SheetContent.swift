import ElevaCore
import SwiftUI

struct SheetContent: View {
    @Environment(AppModel.self) private var app
    let sheet: Sheet

    var body: some View {
        switch sheet {
        case .addMenu: AddMenu()
        case .add(let type): EntryForm(type)
        case .edit(let id): EditSheet(entry: app.store.entry(id))
        case .goals: GoalsSheet()
        case .export: ExportSheet()
        case .terms: TermsSheet()
        case .language: LanguageSheet()
        case .reminderInterval: ReminderIntervalSheet()
        }
    }
}

/// Looks for the entry once: deleting it must not change the form that slides
/// away.
private struct EditSheet: View {
    @Environment(AppModel.self) private var app
    @State private var entry: DiaryEntry?
    init(entry: DiaryEntry?) { _entry = State(initialValue: entry) }

    var body: some View {
        if let entry {
            EntryForm(editing: entry)
        } else {
            NavigationStack {
                ContentUnavailableView(app.texts("detail.notFound"), systemImage: "calendar.badge.exclamationmark")
                    .background(Color.screen)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button(app.texts("common.close")) { app.router.sheet = nil }
                        }
                    }
            }
        }
    }
}

private struct AddMenu: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        let t = app.texts
        SheetColumn(title: t("add.title"), subtitle: t("add.subtitle")) {
            VStack(spacing: 0) {
                ForEach(EntryType.allCases, id: \.self) { type in
                    if type != .urination { RowSeparator(inset: 72) }
                    Button { app.router.present(.add(type)) } label: {
                        HStack(spacing: Space.md) {
                            IconBadge(symbol: type.symbol, accent: type.accent, size: 44, shape: .tile)
                            VStack(alignment: .leading, spacing: Space.xxs) {
                                Text(t("add.\(type.rawValue)")).font(.headline)
                                Text(t("add.\(type.rawValue)Desc")).font(.subheadline).foregroundStyle(Color.inkSecondary)
                            }
                            .multilineTextAlignment(.leading)
                        }
                        .padding(.horizontal, Space.lg)
                        .padding(.vertical, Space.md)
                    }
                    .buttonStyle(.row)
                    .accessibilityLabel(t("add.\(type.rawValue)"))
                    .accessibilityHint(t("add.\(type.rawValue)Desc"))
                    .accessibilityIdentifier("add-menu-\(type.rawValue)")
                }
            }
            .card()
        }
        .fittedSheet()
    }
}

/// The Terms of Use changed, or were never accepted on this phone. The diary
/// works in both cases.
private struct TermsSheet: View {
    @Environment(AppModel.self) private var app
    @Environment(\.openURL) private var openURL
    // Accepting must not change the title while the sheet slides away
    @State private var isChange: Bool?

    var body: some View {
        let t = app.texts
        let isChange = isChange ?? (app.store.settings.termsAcceptedVersion != nil)
        ScrollView {
            VStack(spacing: Space.lg) {
                IconBadge(symbol: "doc.text", size: 64)
                Text(t(isChange ? "termsUpdate.titleChanged" : "termsUpdate.titleReview"))
                    .font(.title2.bold())
                    .accessibilityAddTraits(.isHeader)
                Text(t("termsUpdate.body"))
                Text(t("termsUpdate.keepUsing")).foregroundStyle(Color.inkSecondary)
                LinkButton(text: t("termsUpdate.read"), symbol: "arrow.up.right.square") {
                    openURL(Legal.url(.terms, language: app.language))
                }
                .accessibilityAddTraits(.isLink)
                VStack(spacing: Space.xs) {
                    Button(t("termsUpdate.accept")) {
                        app.store.acceptTerms()
                        app.router.sheet = nil
                    }
                    .buttonStyle(.filled)
                    .accessibilityIdentifier("terms-accept")
                    Button { app.router.sheet = nil } label: {
                        Text(t("termsUpdate.later"))
                            .font(.headline).foregroundStyle(Color.teal)
                            .frame(maxWidth: .infinity, minHeight: 50)
                            .contentShape(.rect)
                    }
                    .buttonStyle(.dim)
                    .accessibilityIdentifier("terms-later")
                }
            }
            .multilineTextAlignment(.center)
            .padding(.horizontal, Space.xl)
            .padding(.top, 40)
            .padding(.bottom, Space.lg)
            .column(ContentWidth.reading)
        }
        .scrollBounceBehavior(.basedOnSize)
        .onAppear { self.isChange = isChange }
        .presentationDragIndicator(.visible)
        .presentationBackground(Color.screen)
    }
}

/// Each language by its own name, and by its name in the current one.
private struct LanguageSheet: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        let t = app.texts
        SheetColumn(title: t("settings.language"), subtitle: t("settings.languageSubtitle")) {
            VStack(spacing: 0) {
                ForEach(AppLanguage.allCases) { language in
                    if language != AppLanguage.allCases.first { RowSeparator() }
                    OptionRow(
                        title: language.nativeName, detail: t(language.nameKey), isSelected: language == app.language
                    ) {
                        app.setLanguage(language)
                        app.router.sheet = nil
                    }
                    .accessibilityIdentifier("language-option-\(language.rawValue)")
                }
            }
            .card()
        }
        .fittedSheet()
    }
}

extension AppLanguage {
    var nativeName: String {
        switch self {
        case .en: "English"
        case .es: "Español"
        case .pt: "Português"
        }
    }
    fileprivate var nameKey: String {
        switch self {
        case .en: "settings.english"
        case .es: "settings.spanish"
        case .pt: "settings.portuguese"
        }
    }
}

private struct ReminderIntervalSheet: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        let t = app.texts
        SheetColumn(title: t("settings.reminderInterval")) {
            VStack(spacing: 0) {
                ForEach(ReminderSettings.intervalOptions, id: \.self) { hours in
                    if hours != ReminderSettings.intervalOptions.first { RowSeparator() }
                    OptionRow(
                        title: t("settings.everyXHours", ["count": "\(hours)"]),
                        isSelected: hours == app.store.settings.reminders.intervalHours
                    ) {
                        app.updateReminders { $0.intervalHours = hours }
                        app.router.sheet = nil
                    }
                    .accessibilityIdentifier("reminder-interval-\(hours)")
                }
            }
            .card()
        }
        .fittedSheet()
    }
}

/// A row to choose, with a check mark when it is the one.
struct OptionRow: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    @ScaledMetric private var iconWidth = 26.0
    var symbol: String?
    var accent = Accent.teal
    let title: String
    var detail: String?
    let isSelected: Bool
    let select: () -> Void

    var body: some View {
        Button {
            if !isSelected { Haptics.selection() }
            select()
        } label: {
            HStack(spacing: Space.md) {
                if let symbol, !typeSize.isAccessibilitySize {
                    Image(systemName: symbol).font(.body).foregroundStyle(accent.color).frame(width: iconWidth)
                }
                VStack(alignment: .leading, spacing: Space.xxs) {
                    Text(title).fontWeight(isSelected ? .semibold : .regular)
                    if let detail { Text(detail).font(.footnote).foregroundStyle(Color.inkSecondary) }
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                // Keeps its place, except when large text needs the width
                if isSelected || !typeSize.isAccessibilitySize {
                    Image(systemName: "checkmark")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(Color.teal)
                        .opacity(isSelected ? 1 : 0)
                }
            }
            .padding(.horizontal, Space.lg)
            .padding(.vertical, Space.sm)
            .frame(minHeight: Space.touch)
        }
        .buttonStyle(.row)
        .accessibilityLabel(spoken(title, detail == title ? nil : detail))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}
