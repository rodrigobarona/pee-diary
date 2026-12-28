import ElevaCore
import SwiftUI

enum ExportFormat: String, CaseIterable {
    case pdf, csv, json

    var symbol: String {
        switch self {
        case .pdf: "doc.text"
        case .csv: "tablecells"
        case .json: "curlybraces"
        }
    }
    var accent: Accent {
        switch self {
        case .pdf: .orange
        case .csv: .green
        case .json: .violet
        }
    }

    /// Away from the main thread: a year of entries makes hundreds of pages.
    @concurrent nonisolated func file(
        of entries: [DiaryEntry], range: DayRange, texts: Texts, formats: Formats, in folder: ExportFolder
    ) async throws -> URL {
        let data = switch self {
        case .pdf: ReportPDF.data(for: Report(entries, texts: texts, formats: formats))
        case .csv: Data(CSVFile.text(of: entries, texts: texts, calendar: formats.calendar).utf8)
        case .json: try JSONFile.data(of: entries, now: .now, calendar: formats.calendar)
        }
        return try folder.write(data, name: ExportFolder.name(range, format: rawValue))
    }
}

struct ExportSheet: View {
    @Environment(AppModel.self) private var app
    @State private var preset: DayRange.Preset? = .last30days
    @State private var custom: DayRange?
    @State private var format = ExportFormat.pdf
    @State private var isExporting = false
    @State private var failed = false
    @State private var file: SharedFile?

    private var range: DayRange {
        if preset == nil, let custom { return custom }
        return DayRange(preset ?? .last30days, entries: app.store.entries, now: .now, calendar: app.store.calendar)
    }

    var body: some View {
        let t = app.texts
        let range = range
        let entries = range.filter(app.store.entries, calendar: app.store.calendar)
        ScrollView {
            SheetColumn(title: t("export.title"), subtitle: t("settings.exportDescription")) {
                FormSection(t("export.dateRange")) {
                    VStack(spacing: 0) {
                        ForEach(DayRange.Preset.allCases, id: \.self) { option in
                            OptionRow(symbol: option.symbol, title: t(option.textKey), isSelected: preset == option) {
                                preset = option
                            }
                            .accessibilityIdentifier("export-range-\(option.rawValue)")
                            RowSeparator(inset: 54)
                        }
                        OptionRow(symbol: "calendar.badge.plus", title: t("export.customRange"), isSelected: preset == nil) {
                            // Starts from the days that were chosen
                            custom = range
                            withAnimation(.easeInOut(duration: 0.2)) { preset = nil }
                        }
                        .accessibilityIdentifier("export-range-custom")
                        if preset == nil { customRange(range) }
                    }
                    .card()
                    .accessibilityElement(children: .contain)
                    .accessibilityLabel(t("export.dateRange"))
                }
                summary(range, count: entries.count)
                FormSection(t("export.format")) {
                    VStack(spacing: 0) {
                        ForEach(ExportFormat.allCases, id: \.self) { option in
                            if option != .pdf { RowSeparator(inset: 54) }
                            OptionRow(
                                symbol: option.symbol, accent: option.accent,
                                title: "\(t("export.\(option.rawValue)")) · \(t("export.\(option.rawValue)Desc"))",
                                isSelected: format == option
                            ) { format = option }
                            .accessibilityIdentifier("export-format-\(option.rawValue)")
                        }
                    }
                    .card()
                    .accessibilityElement(children: .contain)
                    .accessibilityLabel(t("export.format"))
                }
                Button { export(entries, range) } label: {
                    HStack(spacing: Space.sm) {
                        if isExporting { ProgressView().tint(.white) } else { Image(systemName: "square.and.arrow.up") }
                        Text(t(isExporting ? "export.exporting" : "export.exportAndShare"))
                    }
                }
                .buttonStyle(.filled)
                .disabled(entries.isEmpty || isExporting)
                .accessibilityIdentifier("export-button")
            }
        }
        .alert(t("common.error"), isPresented: $failed) {
            Button(t("common.ok")) {}
        } message: {
            Text(t("export.error"))
        }
        .shareSheet($file)
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground(Color.screen)
        .accessibilityIdentifier("export-scroll")
    }

    private func summary(_ range: DayRange, count: Int) -> some View {
        let formats = app.formats
        let days = "\(formats.mediumDate(app.date(range.first))) – \(formats.mediumDate(app.date(range.last)))"
        let entries = app.texts("export.entryCount", count: count, shown: formats.number(count))
        return VStack(spacing: Space.xxs) {
            Text(days).font(.subheadline.weight(.semibold)).foregroundStyle(Color.tealDark)
            Text(entries).font(.footnote).foregroundStyle(Color.inkSecondary)
        }
        .multilineTextAlignment(.center)
        .padding(Space.md)
        .frame(maxWidth: .infinity)
        .background(Color.tealSubtle, in: .rect(cornerRadius: Radius.card))
        .accessibilityElement(children: .combine)
        .onChange(of: spoken(days, entries)) { _, new in AccessibilityNotification.Announcement(new).post() }
        .accessibilityIdentifier("export-summary")
    }

    private func customRange(_ range: DayRange) -> some View {
        let t = app.texts
        let calendar = app.formats.calendar
        let first = min(app.store.entriesByDay.keys.min() ?? app.store.today, range.first)
        let limits = app.date(first)...app.date(max(app.store.today, range.last))
        return VStack(spacing: 0) {
            RowSeparator()
            DatePicker(t("export.startDate"), selection: Binding { app.date(range.first) } set: { date in
                let day = Day(date, in: calendar)
                custom = DayRange(first: day, last: max(day, range.last))
            }, in: limits, displayedComponents: .date)
            .padding(.vertical, Space.sm)
            DatePicker(t("export.endDate"), selection: Binding { app.date(range.last) } set: { date in
                let day = Day(date, in: calendar)
                custom = DayRange(first: min(day, range.first), last: day)
            }, in: limits, displayedComponents: .date)
            .padding(.bottom, Space.sm)
        }
        .padding(.horizontal, Space.lg)
    }

    private func export(_ entries: [DiaryEntry], _ range: DayRange) {
        isExporting = true
        Task {
            do {
                let url = try await format.file(
                    of: entries, range: range, texts: app.texts, formats: app.formats, in: app.exports
                )
                Haptics.success()
                file = SharedFile(url: url)
            } catch {
                failed = true
            }
            isExporting = false
        }
    }
}

private extension DayRange.Preset {
    var textKey: String {
        switch self {
        case .last7days: "export.last7Days"
        case .last30days: "export.last30Days"
        case .thisMonth: "export.thisMonth"
        case .allTime: "export.allTime"
        }
    }
    var symbol: String {
        switch self {
        case .last7days: "7.square"
        case .last30days: "30.square"
        case .thisMonth: "calendar"
        case .allTime: "calendar.badge.clock"
        }
    }
}
