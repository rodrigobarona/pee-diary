import Foundation
import SQLite3
import SwiftData
import Testing
@testable import ElevaCore

/// Keeps the diary in memory and can be told to fail.
@MainActor
final class MemoryStorage: DiaryStorage {
    var saved: DiaryData?
    var failsToLoad = false
    var failsToSave = false
    var failsToRecover = false
    var writes = 0
    var erased = 0
    var damagedEntries = 0

    func load() throws -> SavedDiary? {
        if failsToLoad { throw CocoaError(.fileReadCorruptFile) }
        return saved.map { SavedDiary($0, damagedEntries: damagedEntries) }
    }
    func save(_ changes: [DiaryChange]) throws {
        if failsToSave { throw CocoaError(.fileWriteOutOfSpace) }
        writes += 1
        var data = saved ?? DiaryData()
        for change in changes {
            switch change {
            case .save(let entry):
                if let index = data.entries.firstIndex(where: { $0.id == entry.id }) {
                    data.entries[index] = entry
                } else {
                    data.entries.append(entry)
                }
            case .delete(let id): data.entries.removeAll { $0.id == id }
            case .settings(let settings): data.settings = settings
            case .replace(let new): data = new
            }
        }
        saved = data
    }
    func moveToRecovery() throws {
        if failsToRecover { throw CocoaError(.fileWriteOutOfSpace) }
        saved = nil
        failsToLoad = false
    }
    func erase(keeping settings: DiarySettings) throws {
        if failsToSave { throw CocoaError(.fileWriteOutOfSpace) }
        saved = DiaryData(settings: settings)
        erased += 1
    }
}

extension ExportFolder {
    static var temporary: ExportFolder { ExportFolder(.temporaryDirectory.appending(path: UUID().uuidString)) }
}

private let drink = DiaryEntry.Details.fluid(Fluid(drinkType: .water, amount: 250))
private let noon = Timestamp("2026-12-28T12:00:00Z")!.date

@Suite("Diary store")
@MainActor
struct DiaryStoreTests {
    let storage = MemoryStorage()
    let exports = ExportFolder.temporary

    func makeStore(now: Date = noon) -> DiaryStore {
        DiaryStore(storage: storage, exports: exports, environment: .init(now: { now }, calendar: { Contract.zones[0].calendar }))
    }

    @Test func addsEditsAndDeletes() throws {
        let store = makeStore()
        #expect(store.add(drink, at: noon, notes: "a"))
        let entry = try #require(store.entries.first)
        #expect(entry.createdAt == Timestamp(noon))
        #expect(store.streak.currentStreak == 1)
        #expect(store.entriesByDay[store.today] == [entry])
        #expect(store.update(entry.id) { $0.notes = nil })
        #expect(store.entry(entry.id)?.editHistory?.count == 1)
        #expect(storage.saved == store.data)
        store.delete(entry.id)
        #expect(store.entries.isEmpty && storage.saved?.entries.isEmpty == true && store.streak.currentStreak == 0)
    }

    @Test func refusesWhatABackupCouldNotRestore() {
        let store = makeStore()
        #expect(!store.add(.fluid(Fluid(drinkType: .water, amount: 0)), at: noon))
        #expect(store.entries.isEmpty)
        store.add(drink, at: noon)
        #expect(!store.update(store.entries[0].id) { $0.details = .fluid(Fluid(drinkType: .water, amount: -1)) })
        #expect(store.entries[0].details == drink)
    }

    @Test func anEditThatChangesNothingIsNotSaved() {
        let store = makeStore()
        store.add(drink, at: noon)
        let writes = storage.writes
        #expect(store.update(store.entries[0].id) { $0.details = drink })
        #expect(storage.writes == writes && store.entries[0].editHistory == nil)
    }

    @Test func nothingIsWrittenAfterAFailedRead() {
        storage.saved = DiaryData(entries: Contract.zones[0]["csv"].list[0]["entries"]!.entries)
        storage.failsToLoad = true
        let store = makeStore()
        #expect(store.state == .failed)
        #expect(!store.add(drink, at: noon))
        store.updateSettings { $0.language = .pt }
        store.clearAll()
        #expect(throws: (any Error).self) { try store.importBackup(Backup(reading: Data(#"{"version":1,"entries":[]}"#.utf8))) }
        #expect(storage.writes == 0 && storage.saved?.entries.count == 9)
        // Try Again
        storage.failsToLoad = false
        store.load()
        #expect(store.state == .ready && store.entries.count == 9)
    }

    @Test func aNewDiaryOnlyStartsOnceTheOldOneIsKept() throws {
        storage.failsToLoad = true
        storage.failsToRecover = true
        let store = makeStore()
        #expect(throws: (any Error).self) { try store.startNewDiary() }
        #expect(store.state == .failed)
        storage.failsToRecover = false
        try store.startNewDiary()
        #expect(store.state == .ready && store.entries.isEmpty)
    }

    @Test func aFailedSaveIsToldAndCaughtUp() {
        let store = makeStore()
        storage.failsToSave = true
        store.add(drink, at: noon)
        #expect(store.saveFailed && store.entries.count == 1 && storage.saved?.entries.isEmpty == true)
        store.saveFailed = false
        storage.failsToSave = false
        store.add(drink, at: noon)
        // The entry that was not saved is saved with the next one
        #expect(storage.saved?.entries.count == 2 && !store.saveFailed)
    }

    @Test func clearAllKeepsTheLanguageAndTheAcceptedTerms() throws {
        let store = makeStore()
        store.completeOnboarding()
        store.updateSettings {
            $0.language = .pt
            $0.opensAddMenuOnLaunch = false
            $0.reminders.enabled = true
        }
        store.setFluidTarget(1500)
        store.add(drink, at: noon)
        let file = try exports.write(Data(), name: ExportFolder.backupName)
        store.clearAll()
        #expect(store.entries.isEmpty && store.settings.goalHistory.isEmpty && store.settings.goals.fluidTarget == nil)
        #expect(store.settings.opensAddMenuOnLaunch && store.settings.reminders == ReminderSettings())
        #expect(store.settings.language == .pt && store.settings.hasCompletedOnboarding)
        #expect(store.settings.termsAcceptedVersion == Legal.termsVersion && store.settings.termsAcceptedAt == Timestamp(noon))
        #expect(!FileManager.default.fileExists(atPath: file.path))
        #expect(storage.saved == store.data)
    }

    @Test func damagedEntriesAreTold() {
        storage.saved = DiaryData()
        storage.damagedEntries = 2
        #expect(makeStore().damagedEntries == 2)
    }

    @Test func theFirstLaunchUsesThePhonesLanguage() {
        #expect(makeStore().settings.language == .preferred())
        #expect(AppLanguage.preferred(from: ["pt-BR", "en-US"]) == .pt)
        #expect(AppLanguage.preferred(from: ["fr-FR", "es-ES"]) == .en)
    }

    @Test func importIsAllOrNothing() throws {
        let store = makeStore()
        store.add(drink, at: noon)
        let before = store.data
        #expect(throws: Backup.ReadError.incompatibleVersion) {
            try store.importBackup(Backup(reading: Data(#"{"version":2,"entries":[]}"#.utf8)))
        }
        let file = try Backup.file(of: DiaryData(), now: noon, calendar: store.calendar)
        storage.failsToSave = true
        #expect(throws: (any Error).self) { try store.importBackup(Backup(reading: file)) }
        #expect(store.data == before && storage.saved == before)
        storage.failsToSave = false
        try store.importBackup(Backup(reading: file))
        #expect(store.entries.isEmpty)
        // What Today shows must follow
        #expect(store.entriesByDay.isEmpty && store.streak.currentStreak == 0)
    }

    @Test func aFailedClearIsToldAndCaughtUp() throws {
        let store = makeStore()
        store.add(drink, at: noon)
        let file = try exports.write(Data(), name: ExportFolder.backupName)
        storage.failsToSave = true
        store.clearAll()
        #expect(store.saveFailed && store.entries.isEmpty)
        // One failure does not keep the exported files
        #expect(!FileManager.default.fileExists(atPath: file.path))
        storage.failsToSave = false
        store.setFluidTarget(1500)
        #expect(storage.saved == store.data)
        // Erased, not only saved over: that could leave text in the files
        #expect(storage.erased == 1)
    }

    @Test func exportsOfAnEarlierRunAreDeletedAtLaunch() throws {
        let file = try exports.write(Data("x".utf8), name: "eleva-diary-a.csv")
        _ = makeStore()
        #expect(!FileManager.default.fileExists(atPath: file.path))
        // And a new export removes the one before
        let first = try exports.write(Data(), name: "eleva-diary-1.csv")
        let second = try exports.write(Data(), name: "eleva-diary-2.csv")
        #expect(!FileManager.default.fileExists(atPath: first.path) && FileManager.default.fileExists(atPath: second.path))
    }

    @Test func theDayMovesOnAtMidnight() {
        var now = noon
        let store = DiaryStore(storage: storage, exports: exports, environment: .init(now: { now }, calendar: { Contract.zones[0].calendar }))
        store.add(drink, at: noon)
        now = noon.addingTimeInterval(2 * 86_400)
        store.refresh()
        #expect(store.today.key == "2026-12-30" && store.streak.currentStreak == 0)
    }
}

@Suite("Diary on disk")
@MainActor
struct DiskStorageTests {
    let folder = URL.temporaryDirectory.appending(path: "diary-\(UUID().uuidString)")
    let sample = DiaryData(entries: Contract.zones[0]["csv"].list[0]["entries"]!.entries)

    func recoveryCopies() -> [URL] {
        (try? FileManager.default.contentsOfDirectory(at: folder.appending(path: "Recovery"), includingPropertiesForKeys: nil)) ?? []
    }

    @Test func startsEmptyAndKeepsEverything() throws {
        #expect(try DiskStorage(folder: folder).load() == nil)
        var data = sample
        data.settings.language = .pt
        data.settings.goals.fluidTarget = 1750
        data.settings.goalHistory = [GoalChange(changedAt: Timestamp(noon), from: nil, to: 1750)]
        data.settings.reminders.quietHoursEnd = ClockTime(hour: 6, minute: 30)
        try DiskStorage(folder: folder).save([.replace(data)])
        #expect(try DiskStorage(folder: folder).load()?.data == data)
        // One entry changed, one deleted, one added
        var edited = data.entries[2]
        edited.notes = "changed"
        var added = data.entries[0]
        added = DiaryEntry(id: "new", timestamp: added.timestamp, createdAt: nil, details: added.details)
        let storage = DiskStorage(folder: folder)
        _ = try storage.load()
        try storage.save([.save(edited), .delete(id: data.entries[4].id), .save(added)])
        data.entries[2] = edited
        data.entries.remove(at: 4)
        data.entries.append(added)
        #expect(try DiskStorage(folder: folder).load()?.data == data)
    }

    /// The privacy policy promises this. SwiftData files are in iCloud and
    /// computer backups unless they are excluded.
    @Test func theDiaryIsNotInBackups() throws {
        let storage = DiskStorage(folder: folder)
        try storage.save([.replace(sample)])
        func isExcluded() throws -> Bool? {
            // A new URL: values are cached in the old one
            try URL(filePath: folder.path).resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup
        }
        #expect(try isExcluded() == true)
        try storage.moveToRecovery()
        _ = try storage.load()
        #expect(try isExcluded() == true)
        // Nothing outside the folder
        let files = FileManager.default.enumerator(atPath: folder.path)!.allObjects as! [String]
        #expect(files.contains { $0.hasPrefix("Store/diary.store") })
    }

    @Test func aDamagedEntryGoesToARecoveryCopy() throws {
        let storage = DiskStorage(folder: folder)
        try storage.save([.replace(sample)])
        let container = try ModelContainer(
            for: EntryRow.self, SettingsRow.self,
            configurations: ModelConfiguration(url: folder.appending(path: "Store/diary.store"), cloudKitDatabase: .none)
        )
        let context = ModelContext(container)
        context.insert(EntryRow(id: "damaged", position: 99, json: Data(#"{"id":"damaged","type":"sleep"}"#.utf8)))
        try context.save()
        #expect(try DiskStorage(folder: folder).load() == SavedDiary(sample, damagedEntries: 1))
        let copies = recoveryCopies()
        #expect(copies.count == 1)
        #expect(try String(contentsOf: copies[0], encoding: .utf8).contains(#""type":"sleep""#))
        // Told once, not at every launch
        #expect(try DiskStorage(folder: folder).load() == SavedDiary(sample))
        #expect(recoveryCopies().count == 1)
    }

    @Test func aStoreThatCannotBeOpenedIsKept() throws {
        let store = folder.appending(path: "Store")
        try FileManager.default.createDirectory(at: store, withIntermediateDirectories: true)
        let garbage = Data(repeating: 7, count: 8_192)
        try garbage.write(to: store.appending(path: "diary.store"))
        let storage = DiskStorage(folder: folder)
        #expect(throws: (any Error).self) { try storage.load() }
        // Still there after a failed read
        #expect(try Data(contentsOf: store.appending(path: "diary.store")) == garbage)

        let diary = DiaryStore(storage: storage, exports: .temporary)
        #expect(diary.state == .failed)
        try diary.startNewDiary()
        #expect(diary.state == .ready && diary.add(drink, at: noon))
        #expect(try Data(contentsOf: recoveryCopies()[0].appending(path: "diary.store")) == garbage)
        #expect(try DiskStorage(folder: folder).load()?.data.entries.count == 1)
        // Clear All Data deletes the recovery copy too
        diary.clearAll()
        #expect(recoveryCopies().isEmpty)
    }

    @Test func onlyTheLastRecoveryCopiesStay() throws {
        let storage = DiskStorage(folder: folder)
        var made: [String] = []
        for _ in 0..<5 {
            try storage.save([.replace(sample)])
            let before = Set(recoveryCopies().map(\.lastPathComponent))
            try storage.moveToRecovery()
            let new = recoveryCopies().map(\.lastPathComponent).filter { !before.contains($0) }
            #expect(new.count == 1)
            made += new
        }
        #expect(Set(recoveryCopies().map(\.lastPathComponent)) == Set(made.suffix(DiskStorage.recoveryCopies)))
    }

    /// The dates in the names are not used: the clock may have been wrong.
    @Test func theOldestCopyIsDeletedFirstWhateverTheClockSaid() throws {
        let recovery = folder.appending(path: "Recovery")
        try FileManager.default.createDirectory(at: recovery, withIntermediateDirectories: true)
        for name in ["9-entries-2031-01-01T00-00-00.000Z", "10-entries-2031-01-02T00-00-00.000Z", "8-entries-2031-01-03T00-00-00.000Z"] {
            try Data("old".utf8).write(to: recovery.appending(path: name))
        }
        let storage = DiskStorage(folder: folder)
        for _ in 0..<2 {
            try storage.save([.replace(sample)])
            try storage.moveToRecovery()
        }
        let numbers = recoveryCopies().map { $0.lastPathComponent.split(separator: "-")[0] }
        #expect(Set(numbers) == ["10", "11", "12"])
    }

    @Test func aCopyWhoseEntriesCouldNotBeRemovedIsNotKept() throws {
        try DiskStorage(folder: folder).save([.replace(sample)])
        try tamper { $0.insert(EntryRow(id: "broken", position: 99, json: Data("{".utf8))) }
        try whileTheDatabaseRefuses("DELETE") {
            for _ in 0..<5 {
                try #expect(DiskStorage(folder: folder).load() == SavedDiary(sample, damagedEntries: 1))
                #expect(recoveryCopies().isEmpty)
            }
        }
        #expect(try DiskStorage(folder: folder).load() == SavedDiary(sample, damagedEntries: 1))
        #expect(recoveryCopies().count == 1)
    }

    /// The database refuses to add or delete entries, as on a full disk.
    private func whileTheDatabaseRefuses(_ action: String, _ body: () throws -> Void) throws {
        var other: OpaquePointer?
        sqlite3_open(folder.appending(path: "Store/diary.store").path, &other)
        defer { sqlite3_close(other) }
        #expect(sqlite3_exec(
            other, "CREATE TRIGGER full BEFORE \(action) ON ZENTRYROW BEGIN INSERT INTO missing VALUES (1); END", nil, nil, nil
        ) == SQLITE_OK)
        defer { sqlite3_exec(other, "DROP TRIGGER full", nil, nil, nil) }
        try body()
    }

    /// Changes the saved rows behind the app's back.
    private func tamper(_ change: (ModelContext) throws -> Void) throws {
        let container = try ModelContainer(
            for: EntryRow.self, SettingsRow.self,
            configurations: ModelConfiguration(url: folder.appending(path: "Store/diary.store"), cloudKitDatabase: .none)
        )
        let context = ModelContext(container)
        try change(context)
        try context.save()
    }

    @Test func aDamagedEntryIsNeverReplacedWithoutACopy() throws {
        try DiskStorage(folder: folder).save([.replace(sample)])
        try tamper { $0.insert(EntryRow(id: "broken", position: 99, json: Data("{".utf8))) }
        // A folder that cannot be written: no copy can be made
        let recovery = folder.appending(path: "Recovery").path
        try FileManager.default.setAttributes([.posixPermissions: 0o500], ofItemAtPath: recovery)
        let storage = DiskStorage(folder: folder)
        #expect(try storage.load()?.damagedEntries == 1)
        #expect(throws: (any Error).self) { try storage.save([.replace(DiaryData())]) }
        try storage.save([.save(sample.entries[0])])
        try FileManager.default.setAttributes([.posixPermissions: 0o700], ofItemAtPath: recovery)
        try storage.save([.replace(DiaryData())])
        #expect(try recoveryCopies().map { try String(contentsOf: $0, encoding: .utf8) } == ["{"])
    }

    @Test func damagedSettingsAreKeptAndDoNotHideTheEntries() throws {
        try DiskStorage(folder: folder).save([.replace(sample)])
        try tamper { try $0.fetch(FetchDescriptor<SettingsRow>()).first!.json = Data("damaged".utf8) }
        #expect(try DiskStorage(folder: folder).load()?.data.entries == sample.entries)
        #expect(try recoveryCopies().map { try String(contentsOf: $0, encoding: .utf8) } == ["damaged"])
        _ = try DiskStorage(folder: folder).load()
        #expect(recoveryCopies().count == 1)
    }

    @Test func entriesWithoutSettingsAreNotANewDiary() throws {
        try DiskStorage(folder: folder).save([.replace(sample)])
        try tamper { try $0.fetch(FetchDescriptor<SettingsRow>()).forEach($0.delete) }
        #expect(try DiskStorage(folder: folder).load()?.data.entries == sample.entries)
    }

    /// A database keeps the text of deleted rows until it needs the space.
    @Test func clearAllLeavesNoTextInTheFiles() throws {
        let diary = DiaryStore(storage: DiskStorage(folder: folder), exports: .temporary)
        for index in 0..<200 { diary.add(drink, at: noon, notes: "secret \(index)") }
        func filesWithNotes() throws -> [String] {
            let names = FileManager.default.enumerator(atPath: folder.path)!.allObjects as! [String]
            return names.filter { name in
                (try? Data(contentsOf: folder.appending(path: name)))?.range(of: Data("secret".utf8)) != nil
            }
        }
        #expect(try !filesWithNotes().isEmpty)
        diary.clearAll()
        #expect(!diary.saveFailed)
        #expect(try filesWithNotes().isEmpty)
        // And the diary goes on
        #expect(diary.add(drink, at: noon))
        #expect(try DiskStorage(folder: folder).load()?.data == diary.data)
    }

    @Test func aFailedSaveChangesNothing() throws {
        let storage = DiskStorage(folder: folder)
        try storage.save([.replace(sample)])
        let imported = DiaryEntry(id: "imported", timestamp: Timestamp(noon), createdAt: nil, details: drink)
        try whileTheDatabaseRefuses("INSERT") {
            #expect(throws: (any Error).self) { try storage.save([.replace(DiaryData(entries: [imported]))]) }
        }
        // The next entry comes last, and nothing of the import is saved with it
        let added = DiaryEntry(id: "added", timestamp: Timestamp(noon), createdAt: nil, details: drink)
        try storage.save([.save(added)])
        #expect(try DiskStorage(folder: folder).load()?.data.entries == sample.entries + [added])
    }

    @Test func replacingKeepsTheNewOrder() throws {
        let storage = DiskStorage(folder: folder)
        try storage.save([.replace(sample)])
        let reversed = DiaryData(entries: sample.entries.reversed())
        try storage.save([.replace(reversed)])
        #expect(try DiskStorage(folder: folder).load()?.data == reversed)
    }

    @Test func aLargeDiaryOpensQuickly() throws {
        // Five years at ten entries a day
        let entries = (0..<18_000).map { index in
            DiaryEntry(
                id: "\(index)", timestamp: Timestamp(noon.addingTimeInterval(Double(-index) * 8_640)), createdAt: nil,
                details: drink
            )
        }
        try DiskStorage(folder: folder).save([.replace(DiaryData(entries: entries))])
        let time = try ContinuousClock().measure { _ = try DiskStorage(folder: folder).load() }
        print("Loaded 18,000 entries in \(time)")
        #expect(time < .seconds(3))
    }
}
