import Foundation
import Testing
@testable import ElevaCore

/// The files of native/contract, which the Expo and Android apps also pass.
enum Contract {
    static let folder = URL(filePath: #filePath)
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        .deletingLastPathComponent().deletingLastPathComponent().appending(path: "contract")

    static func read(_ path: String) -> JSONValue {
        try! JSONValue(parsing: Data(contentsOf: folder.appending(path: path)))
    }
    static let shared = read("cases/shared.json")
    static let zones = ["lisbon", "azores", "new-york"].map { Zone(read("cases/\($0).json")) }

    struct Zone: Sendable, CustomTestStringConvertible {
        let json: JSONValue
        let calendar: Calendar
        var testDescription: String { json["timeZone"]!.stringValue! }

        init(_ json: JSONValue) {
            self.json = json
            var calendar = Calendar(identifier: .gregorian)
            calendar.timeZone = TimeZone(identifier: json["timeZone"]!.stringValue!)!
            self.calendar = calendar
        }
        subscript(key: String) -> JSONValue { json[key]! }
    }
}

extension JSONValue {
    var text: String { stringValue! }
    var list: [JSONValue] { arrayValue! }
    var instant: Date { Timestamp(text)!.date }
    var entries: [DiaryEntry] { list.map { DiaryEntry(json: $0)! } }

    /// Apple, Google and Node ship different versions of the same language
    /// data, with other kinds of space.
    var plainSpaces: String { text.plainSpaces }
}

extension String {
    var plainSpaces: String {
        replacingOccurrences(of: "\u{00A0}", with: " ").replacingOccurrences(of: "\u{202F}", with: " ")
    }
}
