import Foundation

/// The app's texts in one language. The user can choose a language in
/// Settings that is not the phone's, so the texts are looked up here and not
/// through the main bundle. They come from native/contract/strings, the same
/// file the other two apps use.
///
///     let texts = Texts(.pt)
///     texts("common.save")
///     texts("a11y.today.timeRange", ["start": "05:00", "end": "12:00"])
///     texts("export.entryCount", count: 3)
public struct Texts: Sendable {
    public let language: AppLanguage
    private let table: [String: String]

    public init(_ language: AppLanguage) {
        self.language = language
        table = Self.tables[language]!
    }

    /// The text of a key, with each `{{name}}` filled in. English when the
    /// language has no text for it, and the key itself as a last resort.
    public func callAsFunction(_ key: String, _ values: [String: String] = [:]) -> String {
        var text = table[key] ?? Self.tables[.en]![key] ?? key
        for (name, value) in values {
            text = text.replacingOccurrences(of: "{{\(name)}}", with: value)
        }
        return text
    }

    /// The singular or plural text for a count. `shown` is the count as
    /// written, when it needs the language's own number format.
    public func callAsFunction(_ key: String, count: Int, shown: String? = nil, _ values: [String: String] = [:]) -> String {
        self(
            "\(key).\(count == 1 ? "one" : "other")",
            values.merging(["count": shown ?? String(count)]) { given, _ in given }
        )
    }

    /// Every key, for tests.
    public var keys: Set<String> { Set(table.keys) }

    private static let tables: [AppLanguage: [String: String]] = Dictionary(
        uniqueKeysWithValues: AppLanguage.allCases.map { ($0, read($0)) }
    )

    private static func read(_ language: AppLanguage) -> [String: String] {
        // A missing or broken file is a mistake in the build, not at run time
        let url = Bundle.module.url(forResource: language.rawValue, withExtension: "json")!
        let json = try! JSONValue(parsing: Data(contentsOf: url))
        var table: [String: String] = [:]
        func add(_ value: JSONValue, at path: String) {
            if let text = value.stringValue { table[path] = text }
            for (key, child) in value.objectValue ?? [:] { add(child, at: path.isEmpty ? key : "\(path).\(key)") }
        }
        add(json, at: "")
        return table
    }
}

public extension Double {
    /// As a count, for the plural of its text. A backup file can have a number
    /// that is too large for an Int.
    var count: Int { Int(min(max(rounded(), 0), 1_000_000_000)) }
}
