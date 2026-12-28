import Foundation

/// The dates of an export: whole days, both included.
public struct DayRange: Hashable, Sendable {
    public var first: Day
    public var last: Day
    public init(first: Day, last: Day) {
        self.first = first
        self.last = last
    }

    public enum Preset: String, CaseIterable, Sendable {
        case last7days, last30days, thisMonth, allTime
    }

    public init(_ preset: Preset, entries: [DiaryEntry], now: Date, calendar: Calendar) {
        let today = Day(now, in: calendar)
        last = today
        switch preset {
        case .last7days: first = today.adding(days: -6)
        case .last30days: first = today.adding(days: -29)
        case .thisMonth: first = today.adding(days: 1 - today.day)
        case .allTime: first = entries.map { Day($0.date, in: calendar) }.min() ?? today
        }
    }

    public func contains(_ day: Day) -> Bool { first <= day && day <= last }

    /// The entries of these days, in the order they came.
    public func filter(_ entries: [DiaryEntry], calendar: Calendar) -> [DiaryEntry] {
        entries.filter { contains(Day($0.date, in: calendar)) }
    }
}

public enum CSVFile {
    private static let columns = [
        "id", "type", "timestamp", "date", "time", "volume", "volumeMl", "urgency", "hadLeak",
        "hadPain", "drinkType", "amountMl", "severity", "activity", "notes",
    ]

    /// A spreadsheet of the entries, in the language of `texts`. Starts with a
    /// byte order mark, so spreadsheets show accented letters.
    public static func text(of entries: [DiaryEntry], texts: Texts, calendar: Calendar) -> String {
        let rows = entries.map { entry in
            var row: [String: String] = [
                "id": escaped(entry.id),
                "type": escaped(texts("csv.types.\(entry.type.rawValue)")),
                "timestamp": entry.timestamp.text,
                "date": Day(entry.date, in: calendar).key,
                "time": ClockTime(entry.date, in: calendar).text,
                "notes": escaped(entry.notes ?? ""),
            ]
            func yesOrNo(_ value: Bool) -> String { escaped(texts(value ? "common.yes" : "common.no")) }
            switch entry.details {
            case .urination(let visit):
                row["volume"] = escaped(texts("pdf.volumes.\(visit.volume.rawValue)"))
                row["volumeMl"] = visit.volumeMl?.plainText
                row["urgency"] = String(visit.urgency.level)
                row["hadLeak"] = yesOrNo(visit.hadLeak)
                row["hadPain"] = yesOrNo(visit.hadPain)
            case .fluid(let drink):
                row["drinkType"] = escaped(texts("fluid.\(drink.drinkType.rawValue)"))
                row["amountMl"] = drink.amount.plainText
            case .leak(let leak):
                row["urgency"] = String(leak.urgency.level)
                row["severity"] = escaped(texts("leak.\(leak.severity.rawValue)"))
                row["activity"] = leak.activity.map { escaped(texts("leak.activities.\($0.rawValue)")) }
            }
            return columns.map { row[$0] ?? "" }.joined(separator: ",")
        }
        let headers = columns.map { escaped(texts("csv.headers.\($0)")) }.joined(separator: ",")
        return "\u{FEFF}" + ([headers] + rows).joined(separator: "\r\n")
    }

    /// Text that starts like a formula gets an apostrophe, so a spreadsheet
    /// shows a note such as "=HYPERLINK(...)" instead of running it. Works on
    /// Unicode scalars: CR LF is a single Swift character.
    static func escaped(_ text: String) -> String {
        var text = text
        if let first = text.unicodeScalars.first, "=+-@\t\r".unicodeScalars.contains(first) {
            text = "'" + text
        }
        guard text.unicodeScalars.contains(where: { "\",\r\n".unicodeScalars.contains($0) }) else { return text }
        var quoted = String.UnicodeScalarView("\"".unicodeScalars)
        for scalar in text.unicodeScalars {
            if scalar == "\"" { quoted.append(scalar) }
            quoted.append(scalar)
        }
        quoted.append("\"")
        return String(quoted)
    }
}

public enum JSONFile {
    /// Every field of the entries, with the local date and time added.
    public static func data(of entries: [DiaryEntry], now: Date, calendar: Calendar) throws -> Data {
        try JSONValue.object([
            "exportDate": .string(Timestamp(now).text),
            "totalEntries": .number(Double(entries.count)),
            "entries": .array(entries.map { entry in
                var fields = entry.json.objectValue!
                let second = calendar.gregorian.component(.second, from: entry.date)
                fields["formattedDate"] = .string(Day(entry.date, in: calendar).key)
                fields["formattedTime"] = .string(
                    "\(ClockTime(entry.date, in: calendar).text):\(second < 10 ? "0" : "")\(second)"
                )
                return .object(fields)
            }),
        ]).data(pretty: true)
    }
}

extension ClockTime {
    public init(_ date: Date, in calendar: Calendar) {
        let parts = calendar.gregorian.dateComponents([.hour, .minute], from: date)
        self.init(hour: parts.hour!, minute: parts.minute!)
    }
}

/// The files the app makes to share. They hold the diary, so they are deleted
/// at launch, before a new one is written and by Clear All Data.
public struct ExportFolder: Sendable {
    public static let prefix = "eleva-diary-"
    public let url: URL

    public init(_ url: URL = .cachesDirectory.appending(path: "Exports", directoryHint: .isDirectory)) {
        self.url = url
    }

    public static func name(_ range: DayRange, format: String) -> String {
        "\(prefix)\(range.first.key)_\(range.last.key).\(format)"
    }
    public static let backupName = "\(prefix)backup.json"

    /// Deletes earlier exports, then writes this one.
    public func write(_ data: Data, name: String) throws -> URL {
        try deleteAll()
        try FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        let file = url.appending(path: name)
        try data.write(to: file, options: [.atomic, .completeFileProtectionUnlessOpen])
        return file
    }

    public func deleteAll() throws {
        guard FileManager.default.fileExists(atPath: url.path) else { return }
        try FileManager.default.removeItem(at: url)
    }
}
