import Foundation
import SwiftData

/// The diary in a SwiftData store on the phone.
///
/// The privacy policy promises that the diary is not in iCloud or computer
/// backups. iOS backs up app files unless told otherwise, so everything here
/// lives in one folder that is excluded.
@MainActor
public final class DiskStorage: DiaryStorage {
    public let folder: URL
    private var context: ModelContext?
    private var nextPosition = 0

    private var storeFolder: URL { folder.appending(path: "Store", directoryHint: .isDirectory) }
    private var recoveryFolder: URL { folder.appending(path: "Recovery", directoryHint: .isDirectory) }
    /// Older recovery copies are deleted, so they cannot fill the phone.
    static let recoveryCopies = 3

    public init(folder: URL = .applicationSupportDirectory.appending(path: "Diary", directoryHint: .isDirectory)) {
        self.folder = folder
    }

    // MARK: DiaryStorage

    public func load() throws -> SavedDiary? {
        let context = try openContext()
        let rows = try context.fetch(FetchDescriptor<EntryRow>(sortBy: [SortDescriptor(\.position)]))
        let settings = try context.fetch(FetchDescriptor<SettingsRow>()).first
        nextPosition = (rows.last?.position ?? -1) + 1
        if settings == nil, rows.isEmpty { return nil }
        let entries = readable(rows, in: context)
        return SavedDiary(
            DiaryData(entries: entries, settings: settings.map { readable($0, in: context) } ?? DiarySettings()),
            damagedEntries: rows.count - entries.count
        )
    }

    public func save(_ changes: [DiaryChange]) throws {
        let context = try openContext()
        let position = nextPosition
        do {
            for change in changes { try apply(change, in: context) }
            try context.save()
        } catch {
            context.rollback()
            nextPosition = position
            throw error
        }
    }

    public func moveToRecovery() throws {
        context = nil
        guard FileManager.default.fileExists(atPath: storeFolder.path) else { return }
        try createFolders()
        // One move, so there is never a moment without either copy
        try FileManager.default.moveItem(at: storeFolder, to: recoveryFolder.appending(path: copyName("diary")))
        try deleteOldRecoveryCopies()
    }

    public func erase(keeping settings: DiarySettings) throws {
        // The files, not the rows: a database keeps the text of a deleted row
        // until it needs the space
        context = nil
        for folder in [storeFolder, recoveryFolder] where FileManager.default.fileExists(atPath: folder.path) {
            try FileManager.default.removeItem(at: folder)
        }
        nextPosition = 0
        try save([.settings(settings)])
    }

    // MARK: Rows

    private func apply(_ change: DiaryChange, in context: ModelContext) throws {
        switch change {
        case .save(let entry):
            let json = try entry.json.data()
            if let row = try row(entry.id, in: context) {
                row.json = json
            } else {
                context.insert(EntryRow(id: entry.id, position: nextPosition, json: json))
                nextPosition += 1
            }
        case .delete(let id):
            if let row = try row(id, in: context) { context.delete(row) }
        case .settings(let settings):
            let json = try settings.json.data()
            if let row = try context.fetch(FetchDescriptor<SettingsRow>()).first {
                row.json = json
            } else {
                context.insert(SettingsRow(json: json))
            }
        case .replace(let data):
            // Row by row: a batch delete would not be undone by a rollback
            var rows = Dictionary(
                try context.fetch(FetchDescriptor<EntryRow>()).map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first }
            )
            for (position, entry) in data.entries.enumerated() {
                let json = try entry.json.data()
                if let row = rows.removeValue(forKey: entry.id) {
                    row.position = position
                    row.json = json
                } else {
                    context.insert(EntryRow(id: entry.id, position: position, json: json))
                }
            }
            rows.values.forEach(context.delete)
            nextPosition = data.entries.count
            try apply(.settings(data.settings), in: context)
        }
    }

    private func row(_ id: String, in context: ModelContext) throws -> EntryRow? {
        try context.fetch(FetchDescriptor<EntryRow>(predicate: #Predicate { $0.id == id })).first
    }

    /// The settings. Damaged ones go to a recovery copy, and the defaults are
    /// used: they must not keep the user from the entries.
    private func readable(_ row: SettingsRow, in context: ModelContext) -> DiarySettings {
        if let json = try? JSONValue(parsing: row.json), json.objectValue != nil { return DiarySettings(json: json) }
        var settings = DiarySettings()
        settings.language = .preferred()
        // If the copy cannot be made now, the row stays as it is
        try? replace([row], kind: "settings", in: context) { row.json = try settings.json.data() }
        return settings
    }

    /// The entries that can be shown. The others go to a recovery copy, never
    /// silently away.
    private func readable(_ rows: [EntryRow], in context: ModelContext) -> [DiaryEntry] {
        var damaged: [EntryRow] = []
        let entries = rows.compactMap { row -> DiaryEntry? in
            let entry = (try? JSONValue(parsing: row.json)).flatMap(DiaryEntry.init(json:))
            if entry == nil { damaged.append(row) }
            return entry
        }
        // If the copy cannot be made now, the rows stay where they are
        if !damaged.isEmpty { try? replace(damaged, kind: "entries", in: context) { damaged.forEach(context.delete) } }
        return entries
    }

    /// Copies damaged rows to the recovery folder, then changes them.
    private func replace(_ rows: [any StoredRow], kind: String, in context: ModelContext, change: () throws -> Void) throws {
        let lines = Data(rows.map(\.json).joined(separator: Data("\n".utf8)))
        try lines.write(to: recoveryFolder.appending(path: copyName(kind)), options: .atomic)
        do {
            try change()
            try context.save()
        } catch {
            context.rollback()
            throw error
        }
        try deleteOldRecoveryCopies()
    }

    // MARK: Files

    private func openContext() throws -> ModelContext {
        if let context { return context }
        try createFolders()
        let configuration = ModelConfiguration(
            url: storeFolder.appending(path: "diary.store"),
            // Never iCloud: Apple does not allow health information there
            cloudKitDatabase: .none
        )
        let container = try ModelContainer(
            for: Schema(versionedSchema: DiarySchemaV1.self), migrationPlan: DiaryMigrations.self,
            configurations: configuration
        )
        let context = ModelContext(container)
        context.autosaveEnabled = false
        self.context = context
        return context
    }

    private func createFolders() throws {
        for folder in [storeFolder, recoveryFolder] {
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        }
        // Covers everything inside, also files made later
        var folder = folder
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try folder.setResourceValues(values)
    }

    private func copyName(_ kind: String) -> String {
        // Sorts by age; the id keeps two copies of the same moment apart
        "\(Timestamp(.now).text.replacingOccurrences(of: ":", with: "-"))-\(kind)-\(UUID().uuidString.prefix(8))"
    }

    private func deleteOldRecoveryCopies() throws {
        let copies = try FileManager.default.contentsOfDirectory(at: recoveryFolder, includingPropertiesForKeys: nil)
            .sorted { $0.lastPathComponent < $1.lastPathComponent }
        for copy in copies.dropLast(Self.recoveryCopies) { try FileManager.default.removeItem(at: copy) }
    }
}

/// The saved shape. To change it, add a DiarySchemaV2 and a stage in
/// `DiaryMigrations`, with a test that opens a store of the version before.
enum DiarySchemaV1: VersionedSchema {
    static let versionIdentifier = Schema.Version(1, 0, 0)
    static let models: [any PersistentModel.Type] = [EntryRow.self, SettingsRow.self]

    /// An entry, as the JSON the backup file uses. One format to check, and
    /// an entry this version cannot read is still there to recover.
    @Model
    final class EntryRow {
        @Attribute(.unique) var id: String
        /// The order the entries were added in.
        var position: Int
        var json: Data

        init(id: String, position: Int, json: Data) {
            self.id = id
            self.position = position
            self.json = json
        }
    }

    @Model
    final class SettingsRow {
        var json: Data
        init(json: Data) { self.json = json }
    }
}

typealias EntryRow = DiarySchemaV1.EntryRow
typealias SettingsRow = DiarySchemaV1.SettingsRow
private protocol StoredRow { var json: Data { get } }
extension EntryRow: StoredRow {}
extension SettingsRow: StoredRow {}

enum DiaryMigrations: SchemaMigrationPlan {
    static let schemas: [any VersionedSchema.Type] = [DiarySchemaV1.self]
    static let stages: [MigrationStage] = []
}
