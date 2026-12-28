import CoreGraphics
import Foundation
import PDFKit
import Testing
@testable import ElevaCore

private enum Samples {
    static let zone = Contract.zones[0]
    static let all = zone["reports"].list.map { Report(contract: $0, calendar: zone.calendar) }

    static func named(_ name: String) -> Report {
        all[zone["reports"].list.firstIndex { $0["name"]!.text == name }!]
    }
    static func note(_ text: String) -> Report { day([text]) }

    /// A day with a drink for each note, a minute apart.
    static func day(_ notes: [String]) -> Report {
        let start = Timestamp("2026-12-28T10:00:00Z")!.date
        let entries = notes.enumerated().map { index, note in
            DiaryEntry(
                id: "\(index)", timestamp: Timestamp(start.addingTimeInterval(Double(index) * 60)), createdAt: nil, notes: note,
                details: .fluid(Fluid(drinkType: .water, amount: 250))
            )
        }
        let formats = Formats(language: .pt, region: "PT", uses24HourClock: true, calendar: zone.calendar)
        return Report(entries, texts: Texts(.pt), formats: formats)
    }
}

@Suite("PDF report")
struct ReportPDFTests {
    @Test(arguments: Samples.all.indices)
    func everyWordIsInTheFile(index: Int) throws {
        let report = Samples.all[index]
        let pdf = try #require(PDFDocument(data: ReportPDF.data(for: report)))
        // Lines wrap and long words break, so compare without any space
        let text = squeezed((0..<pdf.pageCount).compactMap { pdf.page(at: $0)?.string }.joined())
        for day in report.days {
            #expect(text.contains(squeezed(day.date)))
            for row in day.rows {
                // A note that runs over pages has its own test
                for cell in row.cells where !cell.isEmpty && cell.count < 1_000 {
                    #expect(text.contains(squeezed(cell)))
                }
            }
            for total in [day.totals.label, day.totals.fluids, day.totals.visits, day.totals.leaks, day.totals.pain] {
                #expect(text.contains(squeezed(total)))
            }
        }
    }

    @Test func pagesAreA4LandscapeWithNumberAndDisclaimer() throws {
        let report = Samples.named("a day longer than a page")
        let pdf = try #require(PDFDocument(data: ReportPDF.data(for: report)))
        #expect(pdf.pageCount > 1)
        for index in 0..<pdf.pageCount {
            let page = try #require(pdf.page(at: index))
            #expect(page.bounds(for: .mediaBox) == CGRect(x: 0, y: 0, width: 842, height: 595))
            let text = squeezed(page.string ?? "")
            #expect(text.contains(squeezed("Página \(index + 1) de \(pdf.pageCount) •")))
            #expect(text.contains(squeezed(report.texts("disclaimer.text"))))
            #expect(text.contains(squeezed(report.days[0].date)))
            #expect(text.contains("LÍQUIDOSINGERIDOS"))
        }
    }

    @Test func eachDayStartsAPage() {
        let report = Samples.named("every kind of entry")
        #expect(ReportLayout(report: report).pages().map(\.day) == Array(report.days.indices))
    }

    @Test(arguments: Samples.all.indices)
    func nothingLeavesThePageAndNothingIsLost(index: Int) {
        let report = Samples.all[index]
        let layout = ReportLayout(report: report)
        let pages = layout.pages()
        for page in pages {
            #expect(!page.rows.isEmpty)
            #expect(page.rows.map(\.height).reduce(0, +) <= layout.bodyHeight)
        }
        for (dayIndex, day) in report.days.enumerated() {
            let rows = pages.filter { $0.day == dayIndex }.flatMap(\.rows)
            #expect(rows.filter { $0.kind == .entry }.count == day.rows.count)
            // The totals come once, last, and never alone on a page
            #expect(rows.filter { $0.kind == .totals }.count == 1)
            #expect(rows.last?.kind == .totals)
            #expect(pages.last { $0.day == dayIndex }!.rows.count > 1)
        }
    }

    @Test func aNoteLongerThanAPageCarriesOnWhole() throws {
        let note = (1...900).map { "palavra\($0)" }.joined(separator: " ")
        let report = Samples.note(note)
        let pages = ReportLayout(report: report).pages()
        #expect(pages.count >= 2)
        #expect(pages.dropFirst().allSatisfy { $0.rows.first?.kind == .continued })
        let pdf = try #require(PDFDocument(data: ReportPDF.data(for: report)))
        let words = (0..<pdf.pageCount).compactMap { pdf.page(at: $0)?.string }.joined(separator: "\n")
            .split(whereSeparator: \.isWhitespace).filter { $0.hasPrefix("palavra") }
        #expect(words.map(String.init) == note.split(separator: " ").map(String.init))
    }

    @Test func theTotalsAlwaysHaveARowAbove() {
        // Around the end of a page they must take part of the note along
        for lines in 0...120 {
            let note = (0..<lines).map { "linha \($0)" }.joined(separator: "\n")
            for notes in [[note], Array(repeating: "", count: 13) + [note], [note, "", note]] {
                let report = Samples.day(notes)
                let layout = ReportLayout(report: report)
                let pages = layout.pages()
                #expect(pages.last!.rows.count > 1 && pages.last!.rows.last!.kind == .totals, "\(lines) lines")
                for page in pages { #expect(page.rows.map(\.height).reduce(0, +) <= layout.bodyHeight) }
                let drawn = pages.flatMap(\.rows).filter { $0.kind != .totals }.map { $0.cells[9].cell.text.lines.count }.reduce(0, +)
                #expect(drawn == notes.map { $0.isEmpty ? 0 : $0.split(separator: "\n").count }.reduce(0, +))
            }
        }
    }

    @Test func aContinuedRowRepeatsItsTime() throws {
        let report = Samples.day([(0..<100).map { "linha \($0)" }.joined(separator: "\n")])
        let pdf = try #require(PDFDocument(data: ReportPDF.data(for: report)))
        #expect(pdf.pageCount > 2)
        #expect(pdf.page(at: 1)?.string?.contains("10:00 …") == true)
    }

    @Test func linesOfANoteStayTogetherAtAPageBreak() {
        for lines in 30...120 {
            let report = Samples.day([(0..<lines).map { "linha \($0)" }.joined(separator: "\n"), "", ""])
            let parts = ReportLayout(report: report).pages().flatMap(\.rows).filter(\.isSplit).map { $0.cells[9].cell.text.lines.count }
            #expect(parts.allSatisfy { $0 >= 3 }, "\(lines) lines: \(parts)")
        }
    }

    /// Times and totals of an ordinary day stay on one line.
    @Test(arguments: AppLanguage.allCases, [true, false])
    func ordinaryValuesDoNotWrap(language: AppLanguage, uses24HourClock: Bool) {
        let start = Timestamp("2026-12-28T00:59:00Z")!.date
        let visit = DiaryEntry.Details.urination(
            Urination(volume: .medium, volumeMl: 1_250.5, urgency: Urgency(5)!, hadLeak: true, hadPain: true)
        )
        let entries = (0..<20).map { index in
            DiaryEntry(id: "\(index)", timestamp: Timestamp(start.addingTimeInterval(Double(index) * 3_600)), createdAt: nil, details: visit)
        }
        for region in ["PT", "ES", "MX", "US", "GB"] {
            let formats = Formats(language: language, region: region, uses24HourClock: uses24HourClock, calendar: Samples.zone.calendar)
            let layout = ReportLayout(report: Report(entries, texts: Texts(language), formats: formats))
            for row in layout.pages().flatMap(\.rows) {
                for (cell, columns) in row.cells {
                    let lines = cell.text.lines.count
                    #expect(lines <= 1, "\(language) \(region) column \(columns.lowerBound)")
                }
            }
        }
    }

    @Test(arguments: ["", "\n", "a\r\nb\n\nc", "👩‍⚕️ ☕️ não", String(repeating: "x", count: 5_000), String(repeating: "\n", count: 300)])
    func awkwardNotes(note: String) throws {
        let report = Samples.note(note)
        let pdf = try #require(PDFDocument(data: ReportPDF.data(for: report)))
        let text = squeezed((0..<pdf.pageCount).compactMap { pdf.page(at: $0)?.string }.joined())
        if note.hasPrefix("x") { #expect(text.count { $0 == "x" } >= 5_000) }
        #expect(text.contains("Totaldiário:"))
    }

    @Test(arguments: AppLanguage.allCases)
    func headingsFitWithoutBreakingAWord(language: AppLanguage) {
        // The widest word of each narrow heading at the smallest size
        let texts = Texts(language)
        let columns = [("time", 0), ("type", 1), ("ml", 2), ("voidVolume", 3), ("drops", 4), ("moderate", 5), ("full", 6), ("urgency", 7), ("pain", 8)]
        for (key, column) in columns {
            let font = ReportLayout.Style.font(7, weight: ReportLayout.Style.semibold)
            let width = TextBlock.widestWord(texts("pdf.\(key)").uppercased(), font: font)
            #expect(width <= ReportLayout.columnWidths[column] - 6, "\(language) \(key)")
        }
    }

    @Test func aLongDiaryIsQuick() {
        // Three months, twelve entries a day
        let start = Timestamp("2026-10-01T06:00:00Z")!.date
        let entries = (0..<1_080).map { index in
            DiaryEntry(
                id: "\(index)", timestamp: Timestamp(start.addingTimeInterval(Double(index) * 7_200)), createdAt: nil,
                notes: "Nota \(index)", details: .fluid(Fluid(drinkType: .tea, amount: 200))
            )
        }
        let formats = Formats(language: .pt, region: "PT", uses24HourClock: true, calendar: Samples.zone.calendar)
        let time = ContinuousClock().measure {
            _ = ReportPDF.data(for: Report(entries, texts: Texts(.pt), formats: formats))
        }
        print("Report of 1,080 entries in \(time)")
        #expect(time < .seconds(10))
    }

    /// Writes the sample reports as PDF files, to look at them:
    /// REPORT_OUTPUT=/some/folder swift test --filter samples
    @Test(.enabled(if: ProcessInfo.processInfo.environment["REPORT_OUTPUT"] != nil))
    func samples() throws {
        let folder = URL(filePath: ProcessInfo.processInfo.environment["REPORT_OUTPUT"]!)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        for (index, report) in Samples.all.enumerated() {
            try ReportPDF.data(for: report).write(to: folder.appending(path: "\(index)-\(report.texts.language).pdf"))
        }
    }
}

private func squeezed(_ text: String) -> String { text.filter { !$0.isWhitespace } }
