import Foundation

/// Where the diary is kept. The app uses `DiskStorage`; tests can use others.
@MainActor
public protocol DiaryStorage: AnyObject {
    /// Reads the diary; nil when nothing has been saved yet. Throws when it
    /// cannot be read, and then nothing may be written.
    func load() throws -> SavedDiary?
    func save(_ changes: [DiaryChange]) throws
    /// Puts whatever is saved, readable or not, in a recovery copy, so the
    /// next `load` finds nothing. Throws and changes nothing if it cannot.
    func moveToRecovery() throws
    /// Erases the diary and its recovery copies, the text in the files too,
    /// and keeps only these settings.
    func erase(keeping settings: DiarySettings) throws
}

/// What was read from the phone.
public struct SavedDiary: Hashable, Sendable {
    public var data: DiaryData
    /// Entries that could not be read. They are kept in a recovery copy, or
    /// where they were if none can be made.
    public var damagedEntries = 0
    public init(_ data: DiaryData, damagedEntries: Int = 0) {
        self.data = data
        self.damagedEntries = damagedEntries
    }
}

public enum DiaryChange: Sendable {
    /// Adds an entry or replaces the one with the same id.
    case save(DiaryEntry)
    case delete(id: String)
    case settings(DiarySettings)
    /// Replaces everything.
    case replace(DiaryData)
}
