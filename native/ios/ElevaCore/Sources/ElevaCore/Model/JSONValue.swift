import Foundation

/// Any JSON value. Diary files are read into this first and then checked
/// field by field, so a damaged entry can be left out without rejecting the
/// whole file.
public enum JSONValue: Hashable, Sendable {
    case null
    case bool(Bool)
    case number(Double)
    case string(String)
    case array([JSONValue])
    case object([String: JSONValue])

    public init(parsing data: Data) throws {
        do {
            self = try JSONDecoder().decode(JSONValue.self, from: data)
        } catch {
            guard let repaired = Self.replacingHalfEmoji(in: data) else { throw error }
            self = try JSONDecoder().decode(JSONValue.self, from: repaired)
        }
    }

    /// JavaScript can cut an emoji in half and writes the half as "\\ud83d".
    /// Swift reads no file with one, so it becomes the replacement character:
    /// one broken emoji must not make a whole backup unusable. Nil when there
    /// is none.
    private static func replacingHalfEmoji(in data: Data) -> Data? {
        let bytes = [UInt8](data)
        /// The value of the \\uXXXX at an index.
        func code(at index: Int) -> UInt32? {
            guard index + 6 <= bytes.count, bytes[index] == UInt8(ascii: "\\"), bytes[index + 1] == UInt8(ascii: "u") else { return nil }
            return UInt32(String(decoding: bytes[(index + 2)..<(index + 6)], as: UTF8.self), radix: 16)
        }
        var result = Data(capacity: bytes.count)
        var found = false
        var index = 0
        while index < bytes.count {
            var length = bytes[index] == UInt8(ascii: "\\") ? 2 : 1
            if let first = code(at: index) {
                length = 6
                if (0xD800...0xDBFF).contains(first), let second = code(at: index + 6), (0xDC00...0xDFFF).contains(second) {
                    length = 12
                } else if (0xD800...0xDFFF).contains(first) {
                    found = true
                    result.append(contentsOf: Array(#"\ufffd"#.utf8))
                    index += length
                    continue
                }
            }
            result.append(contentsOf: bytes[index..<min(index + length, bytes.count)])
            index += length
        }
        return found ? result : nil
    }

    public func data(pretty: Bool = false) throws -> Data {
        let encoder = JSONEncoder()
        encoder.outputFormatting = pretty
            ? [.prettyPrinted, .sortedKeys, .withoutEscapingSlashes]
            : [.sortedKeys, .withoutEscapingSlashes]
        return try encoder.encode(self)
    }

    public var stringValue: String? { if case .string(let value) = self { value } else { nil } }
    public var numberValue: Double? { if case .number(let value) = self { value } else { nil } }
    public var boolValue: Bool? { if case .bool(let value) = self { value } else { nil } }
    public var arrayValue: [JSONValue]? { if case .array(let value) = self { value } else { nil } }
    public var objectValue: [String: JSONValue]? { if case .object(let value) = self { value } else { nil } }

    /// The field of an object, nil when it is missing or this is not an object.
    public subscript(key: String) -> JSONValue? { objectValue?[key] }
}

extension JSONValue: Codable {
    public init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() {
            self = .null
        } else if let value = try? container.decode(Bool.self) {
            self = .bool(value)
        } else if let value = try? container.decode(Double.self) {
            self = .number(value)
        } else if let value = try? container.decode(String.self) {
            self = .string(value)
        } else if let value = try? container.decode([JSONValue].self) {
            self = .array(value)
        } else {
            self = .object(try container.decode([String: JSONValue].self))
        }
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .null: try container.encodeNil()
        case .bool(let value): try container.encode(value)
        case .number(let value): try container.encode(value)
        case .string(let value): try container.encode(value)
        case .array(let value): try container.encode(value)
        case .object(let value): try container.encode(value)
        }
    }
}
