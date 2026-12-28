import Foundation

public enum EntryType: String, CaseIterable, Sendable { case urination, fluid, leak }
public enum VolumeSize: String, CaseIterable, Sendable { case small, medium, large }
public enum DrinkType: String, CaseIterable, Sendable { case water, coffee, tea, juice, alcohol, other }
public enum LeakSeverity: String, CaseIterable, Sendable { case drops, moderate, full }
public enum LeakActivity: String, CaseIterable, Sendable {
    case coughing, sneezing, laughing, exercise, lifting, standing, walking, sleeping, other
}

/// From 1 (none) to 5 (urgent).
public struct Urgency: Hashable, Sendable, CaseIterable, Identifiable {
    public let level: Int
    public var id: Int { level }
    public init?(_ level: Int) {
        guard (1...5).contains(level) else { return nil }
        self.level = level
    }
    public static let allCases = (1...5).map { Urgency($0)! }
}

public struct Urination: Hashable, Sendable {
    public var volume: VolumeSize
    /// The exact amount, when the user measured it.
    public var volumeMl: Double?
    public var urgency: Urgency
    public var hadLeak: Bool
    public var hadPain: Bool

    public init(volume: VolumeSize, volumeMl: Double? = nil, urgency: Urgency, hadLeak: Bool, hadPain: Bool) {
        self.volume = volume
        self.volumeMl = volumeMl
        self.urgency = urgency
        self.hadLeak = hadLeak
        self.hadPain = hadPain
    }
}

public struct Fluid: Hashable, Sendable {
    public var drinkType: DrinkType
    public var amount: Double

    public init(drinkType: DrinkType, amount: Double) {
        self.drinkType = drinkType
        self.amount = amount
    }
}

public struct Leak: Hashable, Sendable {
    public var severity: LeakSeverity
    public var urgency: Urgency
    public var activity: LeakActivity?

    public init(severity: LeakSeverity, urgency: Urgency, activity: LeakActivity? = nil) {
        self.severity = severity
        self.urgency = urgency
        self.activity = activity
    }
}

/// One edit: when it was made, and each changed field before and after.
/// A side is missing when the field was empty.
public struct EditRecord: Hashable, Sendable {
    public struct Change: Hashable, Sendable {
        public var from: JSONValue?
        public var to: JSONValue?
        public init(from: JSONValue?, to: JSONValue?) {
            self.from = from
            self.to = to
        }
    }
    public var editedAt: Timestamp
    public var changes: [String: Change]

    public init(editedAt: Timestamp, changes: [String: Change]) {
        self.editedAt = editedAt
        self.changes = changes
    }
}

/// One line of the diary.
public struct DiaryEntry: Hashable, Identifiable, Sendable {
    public enum Details: Hashable, Sendable {
        case urination(Urination)
        case fluid(Fluid)
        case leak(Leak)
    }

    public let id: String
    public var timestamp: Timestamp
    public let createdAt: Timestamp?
    public var notes: String?
    public var editHistory: [EditRecord]?
    public var details: Details

    public init(
        id: String, timestamp: Timestamp, createdAt: Timestamp?, notes: String? = nil,
        editHistory: [EditRecord]? = nil, details: Details
    ) {
        self.id = id
        self.timestamp = timestamp
        self.createdAt = createdAt
        self.notes = notes
        self.editHistory = editHistory
        self.details = details
    }

    public var type: EntryType {
        switch details {
        case .urination: .urination
        case .fluid: .fluid
        case .leak: .leak
        }
    }
    public var date: Date { timestamp.date }
}

// MARK: - The shape in files

extension DiaryEntry {
    /// Reads an entry from a file. Nil when a field is missing or not
    /// allowed; unknown extra fields are ignored.
    public init?(json: JSONValue) {
        guard let object = json.objectValue,
              let id = object["id"]?.stringValue,
              let timestamp = object["timestamp"]?.stringValue.flatMap(Timestamp.init),
              let details = Details(object)
        else { return nil }

        var createdAt: Timestamp?
        if let value = object["createdAt"] {
            guard let text = value.stringValue, let moment = Timestamp(text) else { return nil }
            createdAt = moment
        }
        var notes: String?
        if let value = object["notes"] {
            guard let text = value.stringValue else { return nil }
            notes = text
        }
        var editHistory: [EditRecord]?
        if let value = object["editHistory"] {
            guard let list = value.arrayValue else { return nil }
            let records = list.compactMap(EditRecord.init(json:))
            guard records.count == list.count else { return nil }
            editHistory = records
        }
        self.init(id: id, timestamp: timestamp, createdAt: createdAt, notes: notes, editHistory: editHistory, details: details)
    }

    /// Every field but the edit history, by name, as files store them.
    public var fields: [String: JSONValue] {
        var fields: [String: JSONValue] = [
            "id": .string(id),
            "timestamp": .string(timestamp.text),
            "type": .string(type.rawValue),
        ]
        fields["createdAt"] = createdAt.map { .string($0.text) }
        fields["notes"] = notes.map { .string($0) }
        switch details {
        case .urination(let value):
            fields["volume"] = .string(value.volume.rawValue)
            fields["volumeMl"] = value.volumeMl.map { .number($0) }
            fields["urgency"] = .number(Double(value.urgency.level))
            fields["hadLeak"] = .bool(value.hadLeak)
            fields["hadPain"] = .bool(value.hadPain)
        case .fluid(let value):
            fields["drinkType"] = .string(value.drinkType.rawValue)
            fields["amount"] = .number(value.amount)
        case .leak(let value):
            fields["severity"] = .string(value.severity.rawValue)
            fields["urgency"] = .number(Double(value.urgency.level))
            fields["activity"] = value.activity.map { .string($0.rawValue) }
        }
        return fields
    }

    public var json: JSONValue {
        var fields = fields
        fields["editHistory"] = editHistory.map { .array($0.map(\.json)) }
        return .object(fields)
    }

    /// Whether every value is one a backup could bring back.
    public var isValid: Bool { DiaryEntry(json: json) != nil }
}

extension DiaryEntry.Details {
    init?(_ object: [String: JSONValue]) {
        func choice<Value: RawRepresentable>(_ key: String) -> Value? where Value.RawValue == String {
            object[key]?.stringValue.flatMap(Value.init(rawValue:))
        }
        func urgency() -> Urgency? {
            object["urgency"]?.numberValue.flatMap(Int.init(exactly:)).flatMap(Urgency.init)
        }
        func amount(_ key: String) -> Double? {
            object[key]?.numberValue.flatMap { $0 > 0 && $0.isFinite ? $0 : nil }
        }

        switch choice("type") as EntryType? {
        case .urination:
            guard let volume: VolumeSize = choice("volume"), let urgency = urgency(),
                  let hadLeak = object["hadLeak"]?.boolValue, let hadPain = object["hadPain"]?.boolValue
            else { return nil }
            let volumeMl = amount("volumeMl")
            if object["volumeMl"] != nil, volumeMl == nil { return nil }
            self = .urination(Urination(volume: volume, volumeMl: volumeMl, urgency: urgency, hadLeak: hadLeak, hadPain: hadPain))
        case .fluid:
            guard let drinkType: DrinkType = choice("drinkType"), let amount = amount("amount") else { return nil }
            self = .fluid(Fluid(drinkType: drinkType, amount: amount))
        case .leak:
            guard let severity: LeakSeverity = choice("severity"), let urgency = urgency() else { return nil }
            let activity: LeakActivity? = choice("activity")
            if object["activity"] != nil, activity == nil { return nil }
            self = .leak(Leak(severity: severity, urgency: urgency, activity: activity))
        case nil:
            return nil
        }
    }
}

extension EditRecord {
    init?(json: JSONValue) {
        guard let editedAt = json["editedAt"]?.stringValue.flatMap(Timestamp.init),
              let changes = json["changes"]?.objectValue
        else { return nil }
        var parsed: [String: Change] = [:]
        for (field, change) in changes {
            guard let sides = change.objectValue else { return nil }
            parsed[field] = Change(from: sides["from"], to: sides["to"])
        }
        self.init(editedAt: editedAt, changes: parsed)
    }

    var json: JSONValue {
        .object([
            "editedAt": .string(editedAt.text),
            "changes": .object(changes.mapValues { change in
                var sides: [String: JSONValue] = [:]
                sides["from"] = change.from
                sides["to"] = change.to
                return .object(sides)
            }),
        ])
    }
}
