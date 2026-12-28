import CoreGraphics
import CoreText
import Foundation

/// Draws the report: A4 landscape, a new page for each day.
///
/// A day that does not fit continues on the next page with the title and the
/// table header repeated. A note longer than a page carries on over the next
/// one. The totals come once, after the day's last row.
public struct ReportPDF {
    public static let pageSize = CGSize(width: 842, height: 595)

    public static func data(for report: Report) -> Data {
        let layout = ReportLayout(report: report)
        return draw(layout.pages(), report: report)
    }
}

// MARK: - Layout

/// Decides what goes on each page. Heights are in points, from the top.
struct ReportLayout {
    enum Style {
        static let teal = color(0x006D77)
        static let white = color(0xFFFFFF)
        static let black = color(0x000000)
        static let date = color(0x374151)
        static let muted = color(0x4B5563)
        static let line = color(0x9CA3AF)
        static let oddRow = color(0xF9FAFB)
        static let totals = color(0xF0FDFA)
        // One neutral style for every mark: the report records, it does not rate
        static let mark = color(0xE0F2FE)
        static let markText = color(0x0369A1)

        static func color(_ hex: Int) -> CGColor {
            CGColor(
                srgbRed: CGFloat(hex >> 16 & 0xFF) / 255, green: CGFloat(hex >> 8 & 0xFF) / 255,
                blue: CGFloat(hex & 0xFF) / 255, alpha: 1
            )
        }

        static func font(_ size: CGFloat, weight: CGFloat = 0) -> CTFont {
            let base = CTFontCreateUIFontForLanguage(.system, size, nil)!
            let descriptor = CTFontDescriptorCreateCopyWithAttributes(CTFontCopyFontDescriptor(base), [
                kCTFontTraitsAttribute: [kCTFontWeightTrait: weight],
                // Digits of equal width, so amounts line up
                kCTFontFeatureSettingsAttribute: [[
                    kCTFontFeatureTypeIdentifierKey: kNumberSpacingType,
                    kCTFontFeatureSelectorIdentifierKey: kMonospacedNumbersSelector,
                ]],
            ] as CFDictionary)
            return CTFontCreateWithFontDescriptor(descriptor, size, nil)
        }
        static let medium: CGFloat = 0.23
        static let semibold: CGFloat = 0.3
        static let bold: CGFloat = 0.4
    }

    struct Cell {
        var text: TextBlock
        var alignment = TextBlock.Alignment.center
        var background: CGColor?
    }

    /// A drawn row: its cells, the columns each one covers, and its height.
    struct Row {
        enum Kind { case entry, continued, totals }
        var kind: Kind
        var cells: [(cell: Cell, columns: Range<Int>)]
        var height: CGFloat
        var background: CGColor
        /// A note shared out over pages reads from the top, not the middle.
        var isSplit = false
    }

    struct Page {
        var day: Int
        var rows: [Row] = []
    }

    static let margin: CGFloat = 28
    static let padding = CGSize(width: 5, height: 4.5)
    /// Room for one line of any size used, so rows are equally high.
    static let minimumRowHeight: CGFloat = 26
    /// Time, drink, ml, void volume, drops, medium, full, urgency, pain, notes
    static let columnWidths: [CGFloat] = {
        // Wide enough for "12:00 a. m." and "20 micciones" on one line
        let fixed: [CGFloat] = [72, 74, 50, 86, 46, 46, 46, 52, 46]
        return fixed + [ReportPDF.pageSize.width - 2 * margin - fixed.reduce(0, +)]
    }()
    /// Lines of a note that stay together at a page break.
    static let keptLines = 3
    static let titleHeight: CGFloat = 54
    static let headerRowHeight: CGFloat = 22
    static let headerHeight = 2 * headerRowHeight

    let report: Report
    let footer: TextBlock
    /// Room for rows on every page, between the table header and the footer.
    let bodyHeight: CGFloat

    init(report: Report) {
        self.report = report
        let width = ReportPDF.pageSize.width - 2 * Self.margin
        footer = TextBlock(report.texts("disclaimer.text"), font: Style.font(8.5), color: Style.muted, width: width)
        bodyHeight = ReportPDF.pageSize.height - 2 * Self.margin - Self.titleHeight - Self.headerHeight - footerHeight(footer)
    }

    func pages() -> [Page] {
        report.days.enumerated().flatMap { index, day in pages(of: day, at: index) }
    }

    private func pages(of day: Report.DayPage, at index: Int) -> [Page] {
        var pages = [Page(day: index)]
        var free = bodyHeight
        func newPage() {
            pages.append(Page(day: index))
            free = bodyHeight
        }
        func place(_ row: Row) {
            pages[pages.count - 1].rows.append(row)
            free -= row.height
        }

        let totals = totalsRow(day.totals)
        for (position, entry) in day.rows.enumerated() {
            let background = position.isMultiple(of: 2) ? Style.white : Style.oddRow
            let row = entryRow(entry, background: background)
            // Room kept so that the totals stay with the end of the last entry
            let reserve = position == day.rows.count - 1 ? totals.height : 0
            if row.height + reserve > free, row.height + reserve <= bodyHeight { newPage() }
            if row.height + reserve <= free {
                place(row)
                continue
            }
            // Longer than a page: share the note out over the pages
            var note = noteText(entry.notes)
            var part = row
            part.isSplit = true
            while !note.lines.isEmpty {
                let fitting = Int((free - 2 * Self.padding.height) / note.lineHeight)
                let isEnd = fitting >= note.lines.count && rowHeight(note.height) + reserve <= free
                let count = isEnd ? note.lines.count : min(fitting, note.lines.count - Self.keptLines)
                if count < min(Self.keptLines, note.lines.count) {
                    newPage()
                    continue
                }
                let (now, later) = note.split(after: count)
                part.cells[9].cell.text = now
                part.height = height(of: part.cells)
                place(part)
                note = later
                part = continuedRow(of: entry, background: background)
            }
        }
        place(totals)
        return pages
    }

    // MARK: Rows

    private func entryRow(_ row: Report.Row, background: CGColor) -> Row {
        let cells = row.cells.enumerated().map { column, text -> (cell: Cell, columns: Range<Int>) in
            let width = Self.columnWidths[column] - 2 * Self.padding.width
            let cell = switch column {
            case 0:
                Cell(text: TextBlock(text, font: Style.font(10, weight: Style.medium), color: Style.black, width: width), alignment: .left)
            case 4, 5, 6, 8:
                Cell(
                    text: TextBlock(text, font: Style.font(12, weight: Style.bold), color: Style.markText, width: width),
                    background: text.isEmpty ? nil : Style.mark
                )
            case 9: Cell(text: noteText(text), alignment: .left)
            default: Cell(text: TextBlock(text, font: Style.font(10), color: Style.black, width: width))
            }
            return (cell, column..<(column + 1))
        }
        return Row(kind: .entry, cells: cells, height: height(of: cells), background: background)
    }

    private func noteText(_ text: String) -> TextBlock {
        TextBlock(text, font: Style.font(9), color: Style.muted, width: Self.columnWidths[9] - 2 * Self.padding.width)
    }

    /// The rest of a note, on the next page. "…" after the time says it is
    /// not a new entry.
    private func continuedRow(of entry: Report.Row, background: CGColor) -> Row {
        var row = entryRow(Report.Row(time: "\(entry.time) …", notes: ""), background: background)
        row.kind = .continued
        row.isSplit = true
        return row
    }

    private func totalsRow(_ totals: Report.Totals) -> Row {
        func cell(_ text: String, _ columns: Range<Int>, label: Bool = false) -> (cell: Cell, columns: Range<Int>) {
            let width = Self.columnWidths[columns].reduce(0, +) - 2 * Self.padding.width
            let font = Style.font(10, weight: label ? Style.bold : Style.semibold)
            let text = TextBlock(text, font: font, color: label ? Style.teal : Style.black, width: width)
            return (Cell(text: text, alignment: label ? .right : .center), columns)
        }
        let cells = [
            cell(totals.label, 0..<2, label: true), cell(totals.fluids, 2..<3), cell(totals.visits, 3..<4),
            cell(totals.leaks, 4..<7), cell(totals.pain, 7..<9), cell("", 9..<10),
        ]
        return Row(kind: .totals, cells: cells, height: height(of: cells), background: Style.totals)
    }

    private func height(of cells: [(cell: Cell, columns: Range<Int>)]) -> CGFloat {
        rowHeight(cells.map(\.cell.text.height).max() ?? 0)
    }
    private func rowHeight(_ textHeight: CGFloat) -> CGFloat {
        max(Self.minimumRowHeight, textHeight + 2 * Self.padding.height)
    }
}

private func footerHeight(_ disclaimer: TextBlock) -> CGFloat { 10 + 13 + disclaimer.height }

// MARK: - Drawing

extension ReportPDF {
    private typealias Style = ReportLayout.Style

    private static func draw(_ pages: [ReportLayout.Page], report: Report) -> Data {
        let data = NSMutableData()
        var box = CGRect(origin: .zero, size: pageSize)
        let info = [
            kCGPDFContextTitle: report.texts("pdf.title"),
            kCGPDFContextCreator: report.texts("pdf.generatedBy"),
        ] as CFDictionary
        let context = CGContext(consumer: CGDataConsumer(data: data)!, mediaBox: &box, info)!
        for (index, page) in pages.enumerated() {
            context.beginPDFPage(nil)
            // Measure from the top of the page, as the layout does
            var canvas = Canvas(context: context, height: pageSize.height)
            // The language, so that a screen reader uses the right voice
            canvas.tagged(.document, language: report.texts.language) { canvas in
                drawHeading(report.days[page.day], report: report, on: &canvas)
                canvas.tagged(.table) { canvas in
                    drawTableHeader(report.texts, on: &canvas)
                    drawRows(page.rows, on: &canvas)
                }
                let rows = page.rows.map(\.height).reduce(0, +)
                canvas.stroke(CGRect(
                    x: x(of: 0), y: ReportLayout.margin + ReportLayout.titleHeight,
                    width: width(of: 0..<10), height: 2 * ReportLayout.headerRowHeight + rows
                ), Style.black, width: 1.5)
                drawFooter(number: index + 1, of: pages.count, report: report, on: &canvas)
            }
            context.endPDFPage()
        }
        context.closePDF()
        return data as Data
    }

    private static func drawHeading(_ day: Report.DayPage, report: Report, on canvas: inout Canvas) {
        let margin = ReportLayout.margin
        let width = pageSize.width - 2 * margin
        let title = TextBlock(
            report.texts("pdf.title").uppercased(with: Locale(identifier: report.texts.language.rawValue)),
            font: Style.font(18, weight: Style.bold), color: Style.teal, width: width, spacing: 1
        )
        let date = TextBlock(day.date, font: Style.font(13, weight: Style.semibold), color: Style.date, width: width)
        canvas.tagged(.header1) { $0.text(title, in: CGRect(x: margin, y: margin, width: width, height: title.height)) }
        canvas.tagged(.header2) { $0.text(date, in: CGRect(x: margin, y: margin + 23, width: width, height: date.height)) }
        canvas.fill(CGRect(x: margin, y: margin + 44, width: width, height: 2), Style.teal)
    }

    private static func drawTableHeader(_ texts: Texts, on canvas: inout Canvas) {
        let top = ReportLayout.margin + ReportLayout.titleHeight
        let row = ReportLayout.headerRowHeight
        // Text, columns, and the half rows it covers
        let headings: [(String, Range<Int>, Range<Int>)] = [
            (texts("pdf.time"), 0..<1, 0..<2),
            (texts("pdf.fluidIntake"), 1..<3, 0..<1),
            (texts("pdf.type"), 1..<2, 1..<2),
            (texts("pdf.ml"), 2..<3, 1..<2),
            (texts("pdf.voidVolume"), 3..<4, 0..<2),
            (texts("pdf.urineLeaks"), 4..<7, 0..<1),
            (texts("pdf.drops"), 4..<5, 1..<2),
            (texts("pdf.moderate"), 5..<6, 1..<2),
            (texts("pdf.full"), 6..<7, 1..<2),
            ("\(texts("pdf.urgency")) (1-5)", 7..<8, 0..<2),
            (texts("pdf.pain"), 8..<9, 0..<2),
            (texts("pdf.notes"), 9..<10, 0..<2),
        ]
        let locale = Locale(identifier: texts.language.rawValue)
        // On paper two groups have a heading above their columns. A screen
        // reader gets one heading for each of the ten columns instead.
        let groups = headings.filter { $0.1.count > 1 }
        canvas.tagged(.tableRow) { canvas in
            for (text, columns, rows) in headings.filter({ $0.1.count == 1 }) + groups {
                let frame = CGRect(
                    x: x(of: columns.lowerBound), y: top + CGFloat(rows.lowerBound) * row,
                    width: width(of: columns), height: CGFloat(rows.count) * row
                )
                let heading = heading(text.uppercased(with: locale), in: frame.insetBy(dx: 3, dy: 2).size)
                canvas.fill(frame, Style.teal)
                canvas.stroke(frame, Style.white, width: 0.75)
                let box = frame.insetBy(dx: 3, dy: 0)
                if columns.count > 1 {
                    canvas.text(heading, in: box)
                } else {
                    let group = groups.first { $0.1.contains(columns.lowerBound) }
                    let spoken = group.map { "\($0.0), \(text)" } ?? text
                    canvas.tagged(.tableHeaderCell, spoken: spoken) { $0.text(heading, in: box) }
                }
            }
        }
    }

    /// The largest size, up to 9, at which no word is broken and all fits.
    private static func heading(_ text: String, in size: CGSize) -> TextBlock {
        var points: CGFloat = 9
        while true {
            let font = Style.font(points, weight: Style.semibold)
            let block = TextBlock(text, font: font, color: Style.white, width: size.width)
            if points <= 6 || (TextBlock.widestWord(text, font: font) <= size.width && block.height <= size.height) {
                return block
            }
            points -= 0.5
        }
    }

    private static func drawRows(_ rows: [ReportLayout.Row], on canvas: inout Canvas) {
        var y = ReportLayout.margin + ReportLayout.titleHeight + ReportLayout.headerHeight
        for row in rows {
            canvas.tagged(.tableRow) { canvas in
                for (cell, columns) in row.cells {
                    let frame = CGRect(x: x(of: columns.lowerBound), y: y, width: width(of: columns), height: row.height)
                    canvas.fill(frame, cell.background ?? row.background)
                    canvas.stroke(frame, Style.line, width: 0.75)
                    var box = frame.insetBy(dx: ReportLayout.padding.width, dy: 0)
                    if row.isSplit {
                        box.origin.y += ReportLayout.padding.height
                        box.size.height = cell.text.height
                    }
                    canvas.tagged(.tableDataCell) { $0.text(cell.text, in: box, alignment: cell.alignment) }
                    // Ten cells in every row, so that a screen reader finds the column
                    for _ in columns.dropFirst() { canvas.tagged(.tableDataCell) { _ in } }
                }
            }
            if row.kind == .totals {
                canvas.fill(CGRect(x: x(of: 0), y: y - 0.75, width: width(of: 0..<10), height: 1.5), Style.teal)
            }
            y += row.height
        }
    }

    private static func drawFooter(number: Int, of total: Int, report: Report, on canvas: inout Canvas) {
        let texts = report.texts
        let margin = ReportLayout.margin
        let width = pageSize.width - 2 * margin
        let disclaimer = TextBlock(texts("disclaimer.text"), font: Style.font(8.5), color: Style.muted, width: width)
        let page = TextBlock(
            "\(texts("pdf.page")) \(number) \(texts("pdf.of")) \(total) • \(texts("pdf.generatedBy"))",
            font: Style.font(9), color: Style.muted, width: width
        )
        let top = pageSize.height - margin - disclaimer.height
        canvas.tagged(.paragraph) { $0.text(page, in: CGRect(x: margin, y: top - 13, width: width, height: page.height)) }
        canvas.tagged(.paragraph) {
            $0.text(disclaimer, in: CGRect(x: margin, y: top, width: width, height: disclaimer.height))
        }
    }

    private static func x(of column: Int) -> CGFloat {
        ReportLayout.margin + ReportLayout.columnWidths.prefix(column).reduce(0, +)
    }
    private static func width(of columns: Range<Int>) -> CGFloat {
        ReportLayout.columnWidths[columns].reduce(0, +)
    }
}

/// Draws on a PDF page with y measured from the top.
private struct Canvas {
    let context: CGContext
    let height: CGFloat

    private func flipped(_ rect: CGRect) -> CGRect {
        CGRect(x: rect.minX, y: height - rect.maxY, width: rect.width, height: rect.height)
    }

    func fill(_ rect: CGRect, _ color: CGColor) {
        context.setFillColor(color)
        context.fill(flipped(rect))
    }

    func stroke(_ rect: CGRect, _ color: CGColor, width: CGFloat) {
        context.setStrokeColor(color)
        context.setLineWidth(width)
        context.stroke(flipped(rect))
    }

    /// Text in the middle of a rectangle, top to bottom.
    func text(_ block: TextBlock, in rect: CGRect, alignment: TextBlock.Alignment = .center) {
        var baseline = rect.midY - block.height / 2 + block.ascent
        for line in block.lines {
            let lineWidth = CGFloat(CTLineGetTypographicBounds(line, nil, nil, nil) - CTLineGetTrailingWhitespaceWidth(line))
            let x = switch alignment {
            case .left: rect.minX
            case .center: rect.midX - lineWidth / 2
            case .right: rect.maxX - lineWidth
            }
            context.textPosition = CGPoint(x: x, y: height - baseline)
            CTLineDraw(line, context)
            baseline += block.lineHeight
        }
    }

    /// Tells screen readers what the text drawn by `body` is.
    /// `spoken` replaces that text.
    mutating func tagged(
        _ tag: CGPDFTagType, spoken: String? = nil, language: AppLanguage? = nil, _ body: (inout Canvas) -> Void
    ) {
        var properties: [CFString: Any] = [:]
        properties[CGPDFTagProperty.actualText.rawValue] = spoken
        properties[CGPDFTagProperty.languageText.rawValue] = language.map { $0 == .pt ? "pt-PT" : $0 == .es ? "es-ES" : "en" }
        CGPDFContextBeginTag(context, tag, properties as CFDictionary)
        body(&self)
        CGPDFContextEndTag(context)
    }
}
