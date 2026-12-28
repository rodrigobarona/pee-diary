import ElevaCore
import Foundation
import Testing
@testable import ElevaDiary

@Suite struct EntryDraftTests {
    private let morning = Date(timeIntervalSince1970: 1_798_444_800)

    @Test func startsWithTheSameValuesAsVersion1() {
        let visit = EntryDraft(.urination, at: morning)
        #expect(visit.details == .urination(Urination(volume: .medium, urgency: Urgency(3)!, hadLeak: false, hadPain: false)))
        #expect(EntryDraft(.fluid, at: morning).details == .fluid(Fluid(drinkType: .water, amount: 250)))
        #expect(EntryDraft(.leak, at: morning).details == .leak(Leak(severity: .drops, urgency: Urgency(3)!)))
    }

    @Test(arguments: ["", "0", "000"]) func aDrinkNeedsAnAmount(text: String) {
        var draft = EntryDraft(.fluid, at: morning)
        draft.amount = text
        #expect(draft.details == nil)
    }

    @Test func anExactAmountOfZeroIsNoExactAmount() throws {
        var draft = EntryDraft(.urination, at: morning)
        draft.exactVolume = "0"
        guard case .urination(let visit) = try #require(draft.details) else { return #expect(Bool(false)) }
        #expect(visit.volumeMl == nil)
    }

    @Test(arguments: [("250", "250"), ("250 ml", "250"), (" 330", "330"), ("abc", ""), ("250.5", "250"), ("1,200", "1200"), ("1.200 ml", "1200"), ("1\u{00A0}200", "1200"), ("1,20", "1"), ("1234567", "12345"), ("٢٥٠", "250")])
    func keepsTheDigits(typed: String, kept: String) {
        #expect(EntryDraft.digits(typed) == kept)
    }

    @Test func theAmountNeverGoesUnderOneStep() {
        var draft = EntryDraft(.fluid, at: morning)
        draft.amount = "80"
        draft.changeAmount(by: -50)
        #expect(draft.amount == "50")
        // Less than one step never goes up
        draft.amount = "30"
        draft.changeAmount(by: -50)
        #expect(draft.amount == "30")
        draft.amount = "1e19"
        draft.changeAmount(by: 50)
        #expect(draft.amount == "1000000050")
        draft.amount = "50"
        draft.changeAmount(by: 50)
        #expect(draft.amount == "100")
        draft.amount = ""
        draft.changeAmount(by: 50)
        #expect(draft.amount == "50")
    }

    @Test func spacesAroundNotesAreNotAChange() {
        let initial = EntryDraft(.leak, at: morning)
        var draft = initial
        draft.notes = "  \n"
        #expect(!draft.hasChanges(from: initial))
        #expect(draft.savedNotes == nil)
        draft.notes = " At work "
        #expect(draft.hasChanges(from: initial))
        #expect(draft.savedNotes == "At work")
    }

    /// Changing one thing must not round a date, an amount or a note that came
    /// from a backup file.
    @Test func keepsTheExactValuesThatWereNotEdited() throws {
        let timestamp = try #require(Timestamp("2026-11-11T08:30:15.123Z"))
        let entry = DiaryEntry(
            id: "a", timestamp: timestamp, createdAt: nil, notes: " spaced ",
            details: .urination(Urination(volume: .small, volumeMl: 120.5, urgency: Urgency(2)!, hadLeak: false, hadPain: false))
        )
        let initial = EntryDraft(entry)
        var draft = initial
        draft.hadPain = true
        var edited = entry
        draft.apply(to: &edited, initial: initial)
        #expect(edited.timestamp == timestamp)
        #expect(edited.notes == " spaced ")
        #expect(edited.details == .urination(Urination(
            volume: .small, volumeMl: 120.5, urgency: Urgency(2)!, hadLeak: false, hadPain: true
        )))
    }

    @Test func showsAndSavesEachKindOfEntry() {
        for details: DiaryEntry.Details in [
            .urination(Urination(volume: .large, volumeMl: 420, urgency: Urgency(5)!, hadLeak: true, hadPain: true)),
            .fluid(Fluid(drinkType: .tea, amount: 175)),
            .leak(Leak(severity: .full, urgency: Urgency(1)!, activity: .laughing)),
        ] {
            let entry = DiaryEntry(id: "a", timestamp: Timestamp(morning), createdAt: nil, notes: nil, details: details)
            #expect(EntryDraft(entry).details == details)
        }
    }
}
