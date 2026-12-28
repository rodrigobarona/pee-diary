import Foundation

/// Where the diary is kept. The app uses `DiskStorage`; tests can use others.
@MainActor
public protocol DiaryStorage: AnyObject {
    /// Reads the diary; nil when nothing has been saved yet. Throws when it
    /// cannot be read, and then nothing may be written.
    func load() throws -> DiaryData?
    func save(_ changes: [DiaryChange]) throws
    /// Puts whatever is saved, readable or not, in a recovery copy, so the
    /// next `load` finds nothing. Throws and changes nothing if it cannot.
    func moveToRecovery() throws
    func deleteRecoveryCopies() throws
}

public enum DiaryChange: Sendable {
    /// Adds an entry or replaces the one with the same id.
    case save(DiaryEntry)
    case delete(id: String)
    case settings(DiarySettings)
    /// Replaces everything.
    case replace(DiaryData)
}
