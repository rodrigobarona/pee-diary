import Foundation

/// What the PDF report says, one item per local day, before any layout.
public struct Report: Sendable {
    public struct Row: Hashable, Sendable {
        public var time: String
        public var drink = ""
        public var amount = ""
        public var volume = ""
        public var leakDrops = false
        public var leakMedium = false
        public var leakFull = false
        public var urgency = ""
        public var pain = false
        public var notes: String

        /// The ten cells, in column order. A mark is "X".
        public var cells: [String] {
            func mark(_ value: Bool) -> String { value ? "X" : "" }
            return [
                time, drink, amount, volume, mark(leakDrops), mark(leakMedium), mark(leakFull),
                urgency, mark(pain), notes,
            ]
        }
    }

    public struct Totals: Hashable, Sendable {
        public var label: String
        public var fluids: String
        public var visits: String
        public var leaks: String
        public var pain: String
    }

    public struct DayPage: Sendable {
        public var day: Day
        public var date: String
        public var rows: [Row]
        public var totals: Totals
    }

    public let texts: Texts
    public let days: [DayPage]

    public init(_ entries: [DiaryEntry], texts: Texts, formats: Formats) {
        self.texts = texts
        let calendar = formats.calendar
        days = entries.grouped(in: calendar).sorted { $0.key < $1.key }.map { day, entries in
            // Entries at the same moment keep the diary's order
            let sorted = entries.enumerated().sorted {
                ($0.element.date, $0.offset) < ($1.element.date, $1.offset)
            }.map(\.element)
            return DayPage(
                day: day,
                date: formats.fullDate(day.start(in: calendar)),
                rows: sorted.map { Row($0, texts: texts, formats: formats) },
                totals: Totals(sorted, texts: texts)
            )
        }
    }
}

extension Report.Row {
    init(_ entry: DiaryEntry, texts: Texts, formats: Formats) {
        time = formats.time(entry.date)
        notes = entry.notes ?? ""
        switch entry.details {
        case .urination(let visit):
            volume = visit.volumeMl.map { "\($0.plainText) \(texts("pdf.ml"))" }
                ?? texts("pdf.volumes.\(visit.volume.rawValue)")
            urgency = String(visit.urgency.level)
            pain = visit.hadPain
            // The app does not ask how much a visit leaked; version 1 marks
            // it as drops (see native/contract/README.md, known oddities)
            leakDrops = visit.hadLeak
        case .fluid(let fluid):
            drink = texts("pdf.fluidTypes.\(fluid.drinkType.rawValue)")
            amount = fluid.amount.plainText
        case .leak(let leak):
            urgency = String(leak.urgency.level)
            leakDrops = leak.severity == .drops
            leakMedium = leak.severity == .moderate
            leakFull = leak.severity == .full
        }
    }
}

extension Report.Totals {
    init(_ entries: [DiaryEntry], texts: Texts) {
        var fluids = 0.0, visits = 0, leaks = 0, pain = 0
        for entry in entries {
            switch entry.details {
            case .urination(let visit):
                visits += 1
                if visit.hadPain { pain += 1 }
            case .fluid(let fluid): fluids += fluid.amount
            case .leak: leaks += 1
            }
        }
        label = texts("pdf.dailyTotal")
        self.fluids = fluids.plainText
        self.visits = "\(visits) \(texts(visits == 1 ? "pdf.voids.one" : "pdf.voids.other"))"
        self.leaks = "\(leaks) \(texts(leaks == 1 ? "pdf.leaks.one" : "pdf.leaks.other"))"
        self.pain = pain > 0 ? "\(pain) \(texts("pdf.withPain"))" : "-"
    }
}
