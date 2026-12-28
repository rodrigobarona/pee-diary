import ElevaCore
import Foundation

/// What the entry form holds while the user fills it in, for a new entry and
/// for one that is being edited.
struct EntryDraft: Equatable {
    static let amountStep = 50
    static let commonAmounts = [100, 200, 250, 330, 500]

    let type: EntryType
    var date: Date
    var notes = ""
    var urgency = Urgency(3)!

    var volume = VolumeSize.medium
    /// Digits, or empty.
    var exactVolume = ""
    var hadLeak = false
    var hadPain = false

    var drink = DrinkType.water
    /// Digits, or empty.
    var amount = "250"

    var severity = LeakSeverity.drops
    var activity: LeakActivity?

    init(_ type: EntryType, at date: Date) {
        self.type = type
        self.date = date
    }

    init(_ entry: DiaryEntry) {
        self.init(entry.type, at: entry.date)
        notes = entry.notes ?? ""
        switch entry.details {
        case .urination(let visit):
            volume = visit.volume
            exactVolume = visit.volumeMl?.plainText ?? ""
            urgency = visit.urgency
            hadLeak = visit.hadLeak
            hadPain = visit.hadPain
        case .fluid(let fluid):
            drink = fluid.drinkType
            amount = fluid.amount.plainText
        case .leak(let leak):
            severity = leak.severity
            urgency = leak.urgency
            activity = leak.activity
        }
    }

    /// Nil when a drink has no amount: the only thing that can be missing.
    var details: DiaryEntry.Details? {
        switch type {
        case .urination:
            let exact = Double(exactVolume).flatMap { $0 > 0 ? $0 : nil }
            return .urination(Urination(
                volume: volume, volumeMl: exact, urgency: urgency, hadLeak: hadLeak, hadPain: hadPain
            ))
        case .fluid:
            guard let amount = Double(amount), amount > 0 else { return nil }
            return .fluid(Fluid(drinkType: drink, amount: amount))
        case .leak:
            return .leak(Leak(severity: severity, urgency: urgency, activity: activity))
        }
    }

    /// Without the spaces around, and nil when nothing is left.
    var savedNotes: String? {
        let text = notes.trimmingCharacters(in: .whitespacesAndNewlines)
        return text.isEmpty ? nil : text
    }

    func hasChanges(from initial: EntryDraft) -> Bool {
        var left = self
        var right = initial
        left.notes = savedNotes ?? ""
        right.notes = initial.savedNotes ?? ""
        return left != right
    }

    /// Writes what changed into the entry. The rest keeps its exact value: a
    /// date keeps the milliseconds and the zone it was saved with.
    func apply(to entry: inout DiaryEntry, initial: EntryDraft) {
        if let details, details != initial.details { entry.details = details }
        if date != initial.date { entry.timestamp = Timestamp(date) }
        if savedNotes != initial.savedNotes { entry.notes = savedNotes }
    }

    mutating func changeAmount(by step: Int) {
        let current = (Double(amount) ?? 0).count
        // Less than one step does not go up
        if step < 0, current <= Self.amountStep { return }
        amount = String(max(Self.amountStep, current + step))
    }

    /// The whole number at the start of what was typed or pasted: "250 ml" is
    /// 250, and "1,200", "1.200" and "1 200" are 1200. Up to 99 999, which no
    /// diary needs.
    static func digits(_ text: String) -> String {
        let text = text.replacing(/(\d)[.,'’\s](?=\d{3}(?!\d))/) { $0.output.1 }
        let number = text.drop { $0.wholeNumberValue == nil }.prefix { $0.wholeNumberValue != nil }
        return String(number.compactMap { $0.wholeNumberValue.map(String.init) }.joined().prefix(5))
    }
}
