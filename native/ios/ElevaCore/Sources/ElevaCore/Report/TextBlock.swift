import CoreText
import Foundation

/// Text set in lines no wider than a column. Nothing is ever cut: a word
/// wider than the column is broken, and the lines can be shared out over
/// several pages.
struct TextBlock {
    enum Alignment { case left, center, right }

    let lines: [CTLine]
    let lineHeight: CGFloat
    let ascent: CGFloat

    var height: CGFloat { CGFloat(lines.count) * lineHeight }

    init(_ text: String, font: CTFont, color: CGColor, width: CGFloat, spacing: CGFloat = 0) {
        ascent = CTFontGetAscent(font)
        lineHeight = (ascent + CTFontGetDescent(font) + CTFontGetLeading(font) + 1).rounded(.up)
        var attributes: [CFString: Any] = [kCTFontAttributeName: font, kCTForegroundColorAttributeName: color]
        if spacing > 0 { attributes[kCTKernAttributeName] = spacing }

        // Line breaks typed by the user are kept. CR LF is one Character.
        let paragraphs = text.isEmpty ? [] : text.split(omittingEmptySubsequences: false, whereSeparator: \.isNewline)
        lines = paragraphs.flatMap { paragraph -> [CTLine] in
            let string = CFAttributedStringCreate(
                nil, String(paragraph).replacingOccurrences(of: "\t", with: "    ") as CFString, attributes as CFDictionary
            )!
            let length = CFAttributedStringGetLength(string)
            guard length > 0 else { return [CTLineCreateWithAttributedString(string)] }
            let typesetter = CTTypesetterCreateWithAttributedString(string)
            var lines: [CTLine] = []
            var start = 0
            while start < length {
                let count = max(1, CTTypesetterSuggestLineBreak(typesetter, start, Double(width)))
                lines.append(CTTypesetterCreateLine(typesetter, CFRange(location: start, length: count)))
                start += count
            }
            return lines
        }
    }

    private init(lines: [CTLine], lineHeight: CGFloat, ascent: CGFloat) {
        self.lines = lines
        self.lineHeight = lineHeight
        self.ascent = ascent
    }

    /// The first `count` lines and the rest.
    func split(after count: Int) -> (TextBlock, TextBlock) {
        (
            TextBlock(lines: Array(lines.prefix(count)), lineHeight: lineHeight, ascent: ascent),
            TextBlock(lines: Array(lines.dropFirst(count)), lineHeight: lineHeight, ascent: ascent)
        )
    }

    /// The width of the widest word, which a narrow heading must fit.
    static func widestWord(_ text: String, font: CTFont) -> CGFloat {
        text.split(whereSeparator: \.isWhitespace).map { word in
            let attributes = [kCTFontAttributeName: font] as CFDictionary
            let string = CFAttributedStringCreate(nil, String(word) as CFString, attributes)!
            return CGFloat(CTLineGetTypographicBounds(CTLineCreateWithAttributedString(string), nil, nil, nil))
        }.max() ?? 0
    }
}
