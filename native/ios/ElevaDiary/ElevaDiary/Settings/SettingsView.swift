import ElevaCore
import SwiftUI
import UniformTypeIdentifiers

struct SettingsView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    @State private var notificationsAllowed = true
    @State private var message: Message?
    @State private var asksPermission = false
    @State private var confirmsImport = false
    @State private var choosesFile = false
    @State private var confirmsClear = false
    @State private var typedWord = ""
    @State private var work: Work?
    private enum Work { case exporting, importing }
    private var isWorking: Bool { work != nil }
    @State private var file: SharedFile?

    /// An alert that only tells something.
    private struct Message: Equatable {
        let title: String
        let text: String
    }

    var body: some View {
        withAlerts(rows)
            .fileImporter(isPresented: $choosesFile, allowedContentTypes: [.json], onCompletion: importBackup)
            .shareSheet($file)
    }

    private var rows: some View {
        let t = app.texts
        let settings = app.store.settings
        return ScrollView {
            VStack(spacing: Space.xl) {
                section(t("goals.title")) {
                    row(
                        "goals", "target", t("settings.editGoals"),
                        detail: settings.goals.fluidTarget.map { "\(app.formats.number($0)) ml" } ?? t("goals.noTarget")
                    ) { app.router.present(.goals) }
                }
                section(t("settings.general")) {
                    row("language", "globe", t("settings.language"), value: app.language.nativeName) { app.router.present(.language) }
                    separator
                    toggle(
                        "open-add-menu", "plus.circle.fill", t("settings.openAddMenuOnLaunch"),
                        detail: t("settings.openAddMenuOnLaunchDescription"),
                        isOn: Binding { settings.opensAddMenuOnLaunch } set: { value in
                            app.store.updateSettings { $0.opensAddMenuOnLaunch = value }
                        }
                    )
                    separator
                    row(
                        "tutorial", "graduationcap.fill", t("settings.viewTutorial"),
                        detail: t("settings.viewTutorialDescription"), action: app.viewTutorial
                    )
                }
                section(t("settings.reminders")) { reminders(settings.reminders) }
                section(t("settings.data")) {
                    row("export", "square.and.arrow.up", t("settings.export"), detail: t("settings.exportDescription")) {
                        if app.store.entries.isEmpty {
                            message = Message(title: t("settings.export"), text: t("settings.noDataToExport"))
                        } else {
                            app.router.present(.export)
                        }
                    }
                }
                section(t("settings.localBackup")) {
                    row(
                        "export-backup", "arrow.up.doc.fill", t("settings.exportBackup"),
                        detail: t("settings.exportBackupDescription"), accessory: work == .exporting ? .progress : .none, action: exportBackup
                    )
                    separator
                    row(
                        "import-backup", "arrow.down.doc.fill", t("settings.importBackup"),
                        detail: t("settings.importBackupDescription"), accessory: work == .importing ? .progress : .none
                    ) { confirmsImport = true }
                }
                .disabled(isWorking)
                // On its own, after everything else that is about data
                section(nil) {
                    row(
                        "clear-data", "trash.fill", t("settings.clearData"), detail: t("settings.clearDataDescription"),
                        accessory: .none, isDestructive: true
                    ) {
                        typedWord = ""
                        confirmsClear = true
                    }
                }
                section(t("settings.about")) {
                    SettingsRow(symbol: "info.circle.fill", title: t("settings.version"), value: Self.version)
                        .accessibilityElement(children: .combine)
                        .accessibilityIdentifier("settings-row-version")
                    separator
                    row("medical-info", "cross.case.fill", t("settings.medicalInfo"), accessory: .none) {
                        message = Message(title: t("settings.medicalInfo"), text: t("disclaimer.text"))
                    }
                    separator
                    SettingsRow(symbol: "heart.fill", title: t("settings.madeWithCare"), detail: t("settings.byElevaCare"))
                        .accessibilityElement(children: .combine)
                }
                section(t("settings.legal")) {
                    link("privacy-policy", "lock.shield.fill", t("settings.privacyPolicy"), .privacy)
                    separator
                    link("terms", "doc.text.fill", t("settings.terms"), .terms)
                    separator
                    link(
                        "privacy-choices", "hand.raised.fill", t("settings.privacyChoices"), .privacyChoices,
                        detail: t("settings.privacyChoicesDescription")
                    )
                }
                Text(t(
                    "settings.entriesRecorded", count: app.store.entries.count, shown: app.formats.number(app.store.entries.count)
                ))
                .font(.footnote)
                .foregroundStyle(Color.inkSecondary)
            }
            .padding(Space.lg)
            .column(ContentWidth.reading)
        }
        .accessibilityIdentifier("settings-scroll")
        .background(Color.screen)
        .navigationTitle(t("settings.title"))
        .navigationBarTitleDisplayMode(.inline)
        .task(id: CheckPermission(isOn: settings.reminders.enabled, isActive: scenePhase == .active)) {
            if settings.reminders.enabled { notificationsAllowed = await app.reminders.isAllowed() }
        }
    }

    private struct CheckPermission: Equatable {
        let isOn: Bool
        let isActive: Bool
    }

    static let version: String = {
        let info = Bundle.main.infoDictionary
        return "\(info?["CFBundleShortVersionString"] as? String ?? "") (\(info?["CFBundleVersion"] as? String ?? ""))"
    }()

    // MARK: Rows

    private var separator: some View { RowSeparator(inset: 58) }

    @ViewBuilder private func reminders(_ reminders: ReminderSettings) -> some View {
        let t = app.texts
        toggle(
            "reminders", "bell.fill", t("settings.remindersEnabled"), detail: t("settings.remindersEnabledDescription"),
            isOn: Binding(get: { reminders.enabled }, set: setReminders)
        )
        if reminders.enabled {
            separator
            if !notificationsAllowed {
                row(
                    "notifications-off", "bell.slash.fill", t("settings.notificationsOff"),
                    detail: t("settings.notificationsOffDescription"), accessory: .external, action: openPhoneSettings
                )
                separator
            }
            row(
                "reminder-interval", "clock.fill", t("settings.reminderInterval"),
                value: t("settings.everyXHours", ["count": "\(reminders.intervalHours)"])
            ) { app.router.present(.reminderInterval) }
            separator
            toggle(
                "quiet-hours", "moon.fill", t("settings.quietHoursEnabled"),
                detail: reminders.quietHoursEnabled
                    ? "\(time(reminders.quietHoursStart))–\(time(reminders.quietHoursEnd))"
                    : t("settings.quietHoursEnabledDescription"),
                isOn: Binding { reminders.quietHoursEnabled } set: { value in
                    app.updateReminders { $0.quietHoursEnabled = value }
                }
            )
        }
    }

    private func time(_ clock: ClockTime) -> String {
        let calendar = app.formats.calendar
        let date = calendar.date(bySettingHour: clock.hour, minute: clock.minute, second: 0, of: .now)
        return date.map(app.formats.time) ?? clock.text
    }

    private func section(_ title: String?, @ViewBuilder rows: () -> some View) -> some View {
        VStack(spacing: Space.sm) {
            if let title { SectionTitle(title) }
            VStack(spacing: 0, content: rows).card()
        }
    }

    private func row(
        _ id: String, _ symbol: String, _ title: String, detail: String? = nil, value: String? = nil,
        accessory: SettingsRow.Accessory = .disclosure, isDestructive: Bool = false, action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            SettingsRow(
                symbol: symbol, title: title, detail: detail, value: value, accessory: accessory, isDestructive: isDestructive
            )
        }
        .buttonStyle(.row)
        .accessibilityLabel(spoken(title, value))
        .accessibilityHint(detail ?? "")
        .accessibilityIdentifier("settings-row-\(id)")
    }

    private func toggle(_ id: String, _ symbol: String, _ title: String, detail: String, isOn: Binding<Bool>) -> some View {
        Toggle(isOn: isOn) {
            SettingsRow(symbol: symbol, title: title, detail: detail, isPadded: false)
        }
        .tint(.teal)
        .padding(.horizontal, Space.lg)
        .padding(.vertical, Space.sm)
        .frame(minHeight: Space.touch)
        .accessibilityIdentifier("settings-row-\(id)")
    }

    private func link(_ id: String, _ symbol: String, _ title: String, _ page: Legal.Page, detail: String? = nil) -> some View {
        row(id, symbol, title, detail: detail, accessory: .external) { openURL(Legal.url(page, language: app.language)) }
            .accessibilityAddTraits(.isLink)
    }

    // MARK: Actions

    private func openPhoneSettings() {
        if let url = URL(string: UIApplication.openNotificationSettingsURLString) { openURL(url) }
    }

    private func setReminders(_ isOn: Bool) {
        guard isOn else { return app.updateReminders { $0.enabled = false } }
        Task {
            if await app.reminders.requestPermission() {
                notificationsAllowed = true
                app.updateReminders { $0.enabled = true }
            } else {
                asksPermission = true
            }
        }
    }

    private func exportBackup() {
        work = .exporting
        let data = app.store.data
        let calendar = app.formats.calendar
        let folder = app.exports
        Task {
            do {
                file = SharedFile(url: try await Self.backupFile(of: data, calendar: calendar, in: folder))
            } catch {
                message = Message(title: app.texts("common.error"), text: app.texts("settings.exportBackupError"))
            }
            work = nil
        }
    }

    @concurrent nonisolated private static func backupFile(
        of data: DiaryData, calendar: Calendar, in folder: ExportFolder
    ) async throws -> URL {
        try folder.write(Backup.file(of: data, now: .now, calendar: calendar), name: ExportFolder.backupName)
    }

    private func importBackup(_ result: Result<URL, any Error>) {
        work = .importing
        Task {
            await importBackup(from: result)
            work = nil
        }
    }

    /// Away from the main thread: the file can be large, or still in iCloud.
    @concurrent nonisolated private static func read(_ url: URL) async throws -> Backup {
        let hasAccess = url.startAccessingSecurityScopedResource()
        defer { if hasAccess { url.stopAccessingSecurityScopedResource() } }
        return try Backup(reading: Data(contentsOf: url))
    }

    private func importBackup(from result: Result<URL, any Error>) async {
        do {
            let backup = try await Self.read(result.get())
            try app.store.importBackup(backup)
            app.backupWasImported()
            Haptics.success()
            // In the language of the backup
            let t = app.texts
            var text = t(
                "settings.importBackupSuccess", count: backup.entries.count, shown: app.formats.number(backup.entries.count)
            )
            if backup.skippedEntries > 0 {
                text += "\n\n" + t(
                    "settings.importBackupSkipped", count: backup.skippedEntries, shown: app.formats.number(backup.skippedEntries)
                )
            }
            message = Message(title: t("settings.importBackup"), text: text)
        } catch {
            let isNewer = error as? Backup.ReadError == .incompatibleVersion
            message = Message(
                title: app.texts("common.error"),
                text: app.texts(isNewer ? "settings.importBackupIncompatible" : "settings.importBackupError")
            )
        }
    }

    private func clear() {
        let word = app.texts("settings.clearDataConfirmWord")
        if typedWord.trimmingCharacters(in: .whitespacesAndNewlines).caseInsensitiveCompare(word) == .orderedSame {
            app.clearAll()
        } else {
            message = Message(title: app.texts("common.error"), text: app.texts("settings.clearDataTypeConfirm"))
        }
    }

    // MARK: Alerts

    private func withAlerts(_ content: some View) -> some View {
        let t = app.texts
        return content
            .alert(
                message?.title ?? "", isPresented: Binding { message != nil } set: { if !$0 { message = nil } },
                presenting: message
            ) { _ in
                Button(t("common.ok")) {}
            } message: { Text($0.text) }
            .alert(t("settings.permissionRequired"), isPresented: $asksPermission) {
                Button(t("common.cancel"), role: .cancel) {}
                Button(t("settings.title"), action: openPhoneSettings)
            } message: {
                Text(t("settings.permissionRequiredDescription"))
            }
            .alert(t("settings.importBackup"), isPresented: $confirmsImport) {
                Button(t("common.cancel"), role: .cancel) {}
                Button(t("settings.restore"), role: .destructive) { choosesFile = true }
            } message: {
                Text(t("settings.importBackupConfirm"))
            }
            .alert(t("settings.clearData"), isPresented: $confirmsClear) {
                TextField(t("settings.clearDataConfirmWord"), text: $typedWord)
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()
                Button(t("common.cancel"), role: .cancel) {}
                Button(t("common.delete"), role: .destructive, action: clear)
            } message: {
                Text("\(t("settings.clearDataConfirm"))\n\n\(t("settings.clearDataTypeConfirm"))")
            }
    }
}

/// An icon, a title with a line under it, and what is at the end.
struct SettingsRow: View {
    enum Accessory { case disclosure, external, progress, none }
    let symbol: String
    let title: String
    var detail: String?
    var value: String?
    var accessory = Accessory.none
    var isDestructive = false
    var isPadded = true

    var body: some View {
        HStack(spacing: Space.md) {
            IconBadge(
                symbol: symbol, accent: isDestructive ? Accent(color: .destructive, container: Accent.red.container) : .teal,
                size: 30, shape: .tile
            )
            AdaptiveRow(spacing: Space.xxs) {
                VStack(alignment: .leading, spacing: Space.xxs) {
                    Text(title).foregroundStyle(isDestructive ? Color.destructive : .ink)
                    if let detail { Text(detail).font(.footnote).foregroundStyle(Color.inkSecondary) }
                }
                Spacer(minLength: 0)
                if let value { Text(value).foregroundStyle(Color.inkSecondary) }
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            switch accessory {
            case .disclosure:
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Color.chevron)
            case .external:
                Image(systemName: "arrow.up.right").font(.footnote.weight(.semibold)).foregroundStyle(Color.chevron)
            case .progress: ProgressView()
            case .none: EmptyView()
            }
        }
        .padding(.horizontal, isPadded ? Space.lg : 0)
        .padding(.vertical, isPadded ? Space.sm : 0)
        .frame(minHeight: isPadded ? Space.touch : 0)
    }
}
