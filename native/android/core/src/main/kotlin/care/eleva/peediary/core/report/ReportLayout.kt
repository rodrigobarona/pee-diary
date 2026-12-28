package care.eleva.peediary.core.report

import java.util.Locale
import kotlin.math.max

/** A font of the report: the system font at a size and weight. */
data class ReportFont(val size: Float, val weight: Int = 400, val letterSpacing: Float = 0f)

/** Measures text. The app asks Android; the tests use letters of a fixed width. */
interface TextMeasurer {
    /** Splits a paragraph without line breaks in lines no wider than `width`. Nothing may be left out. */
    fun lines(paragraph: String, font: ReportFont, width: Float): List<String>
    fun width(text: String, font: ReportFont): Float
    /** Above and below the baseline, both positive. */
    fun ascent(font: ReportFont): Float
    fun descent(font: ReportFont): Float
}

/** Something to draw. Points from the top left corner of an A4 page. */
sealed interface Mark {
    data class Fill(val box: Box, val color: Int) : Mark
    data class Outline(val box: Box, val color: Int, val width: Float) : Mark
    data class Text(val text: String, val x: Float, val baseline: Float, val font: ReportFont, val color: Int) : Mark
}

data class Box(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right get() = left + width
    val bottom get() = top + height
    fun inset(x: Float, y: Float = 0f) = Box(left + x, top + y, width - 2 * x, height - 2 * y)
}

/**
 * Lays out the report: A4 landscape, a new page for each day. It must look
 * like the iPhone app's (native/ios, ReportPDF.swift).
 *
 * A day that does not fit continues on the next page with the title and the
 * table header repeated. A note longer than a page carries on over the next
 * one. The totals come once, after the day's last row, never on a page of
 * their own.
 */
class ReportLayout(private val report: Report, private val measurer: TextMeasurer) {
    /** Lines of text in one font and colour. */
    inner class TextBlock(val lines: List<String>, val font: ReportFont, val color: Int) {
        val lineHeight = kotlin.math.ceil(measurer.ascent(font) + measurer.descent(font) + 1)
        val height get() = lines.size * lineHeight
    }

    enum class Alignment { Left, Center, Right }

    class Cell(val columns: IntRange, val text: TextBlock, val alignment: Alignment = Alignment.Center, val background: Int? = null)

    /** A drawn row. A note shared out over pages reads from the top, not the middle. */
    class Row(val kind: Kind, val cells: List<Cell>, val height: Float, val background: Int, val isSplit: Boolean = false) {
        enum class Kind { Entry, Continued, Totals }
    }

    class Page(val day: Int, val rows: MutableList<Row> = mutableListOf())

    private val texts = report.texts
    private val locale = Locale.forLanguageTag(texts.language.code)
    private val contentWidth = PAGE_WIDTH - 2 * MARGIN
    private val disclaimer = block(texts["disclaimer.text"], ReportFont(8.5f), MUTED, contentWidth)
    /** Room for rows on every page, between the table header and the footer. */
    val bodyHeight = PAGE_HEIGHT - 2 * MARGIN - TITLE_HEIGHT - 2 * HEADER_ROW - (23 + disclaimer.height)

    val pages: List<Page> = report.days.flatMapIndexed(::pagesOf)

    // Pages

    private fun pagesOf(index: Int, day: Report.Day): List<Page> {
        val pages = mutableListOf(Page(index))
        var free = bodyHeight
        fun newPage() {
            pages += Page(index)
            free = bodyHeight
        }
        fun place(row: Row) {
            pages.last().rows += row
            free -= row.height
        }

        val totals = totalsRow(day.totals)
        day.rows.forEachIndexed { position, entry ->
            val background = if (position % 2 == 0) WHITE else ODD_ROW
            // Room kept so that the totals stay with the end of the last entry
            val reserve = if (position == day.rows.lastIndex) totals.height else 0f
            val row = entryRow(entry, background)
            if (row.height + reserve > free && row.height + reserve <= bodyHeight) newPage()
            if (row.height + reserve <= free) return@forEachIndexed place(row)

            // Longer than a page: share the note out over the pages
            var note = row.cells[NOTES].text
            var part = row
            while (note.lines.isNotEmpty()) {
                val fitting = ((free - 2 * PADDING_Y) / note.lineHeight).toInt()
                val isEnd = fitting >= note.lines.size && rowHeight(note.height) + reserve <= free
                val count = if (isEnd) note.lines.size else minOf(fitting, note.lines.size - KEPT_LINES)
                if (count < minOf(KEPT_LINES, note.lines.size)) {
                    newPage()
                    continue
                }
                val now = TextBlock(note.lines.take(count), note.font, note.color)
                val cells = part.cells.dropLast(1) + Cell(NOTES..NOTES, now, Alignment.Left)
                place(Row(part.kind, cells, rowHeight(cells.maxOf { it.text.height }), background, isSplit = true))
                note = TextBlock(note.lines.drop(count), note.font, note.color)
                part = continuedRow(entry, background)
            }
        }
        place(totals)
        return pages
    }

    // Rows

    private fun entryRow(row: Report.Row, background: Int, kind: Row.Kind = Row.Kind.Entry): Row {
        val cells = row.cells.mapIndexed { column, text ->
            val width = COLUMNS[column] - 2 * PADDING_X
            when (column) {
                0 -> Cell(column..column, block(text, ReportFont(10f, MEDIUM), BLACK, width), Alignment.Left)
                4, 5, 6, 8 -> Cell(
                    column..column, block(text, ReportFont(12f, BOLD), MARK_TEXT, width),
                    background = if (text.isEmpty()) null else MARK_FILL,
                )
                NOTES -> Cell(column..column, block(text, ReportFont(9f), MUTED, width), Alignment.Left)
                else -> Cell(column..column, block(text, ReportFont(10f), BLACK, width))
            }
        }
        return Row(kind, cells, rowHeight(cells.maxOf { it.text.height }), background)
    }

    /** The rest of a note, on the next page. "…" after the time says it is not a new entry. */
    private fun continuedRow(entry: Report.Row, background: Int): Row =
        entryRow(Report.Row(listOf("${entry.cells[0]} …") + List(NOTES) { "" }), background, Row.Kind.Continued)

    private fun totalsRow(totals: Report.Totals): Row {
        fun cell(text: String, columns: IntRange, isLabel: Boolean = false) = Cell(
            columns,
            block(text, ReportFont(10f, if (isLabel) BOLD else SEMIBOLD), if (isLabel) TEAL else BLACK, columnBox(columns).width - 2 * PADDING_X),
            if (isLabel) Alignment.Right else Alignment.Center,
        )
        val cells = listOf(
            cell(totals.label, 0..1, isLabel = true), cell(totals.fluids, 2..2), cell(totals.visits, 3..3),
            cell(totals.leaks, 4..6), cell(totals.pain, 7..8), cell("", 9..9),
        )
        return Row(Row.Kind.Totals, cells, rowHeight(cells.maxOf { it.text.height }), TOTALS_FILL)
    }

    private fun rowHeight(textHeight: Float) = max(MIN_ROW_HEIGHT, textHeight + 2 * PADDING_Y)

    /** Line breaks typed by the user are kept. */
    private fun block(text: String, font: ReportFont, color: Int, width: Float): TextBlock {
        val lines = if (text.isEmpty()) emptyList() else text.split(LINE_BREAK).flatMap {
            if (it.isEmpty()) listOf("") else measurer.lines(it.replace("\t", "    "), font, width)
        }
        return TextBlock(lines, font, color)
    }

    // Drawing

    /** Everything on a page, in drawing order. */
    fun marks(page: Int): List<Mark> = buildList {
        val content = pages[page]
        heading(report.days[content.day])
        tableHeader()
        var y = MARGIN + TITLE_HEIGHT + 2 * HEADER_ROW
        for (row in content.rows) {
            for (cell in row.cells) {
                val box = columnBox(cell.columns, y, row.height)
                add(Mark.Fill(box, cell.background ?: row.background))
                add(Mark.Outline(box, LINE, 0.75f))
                val textBox = box.inset(PADDING_X)
                text(cell.text, if (row.isSplit) textBox.copy(top = y + PADDING_Y, height = cell.text.height) else textBox, cell.alignment)
            }
            if (row.kind == Row.Kind.Totals) add(Mark.Fill(columnBox(0..NOTES, y - 0.75f, 1.5f), TEAL))
            y += row.height
        }
        val top = MARGIN + TITLE_HEIGHT
        add(Mark.Outline(columnBox(0..NOTES, top, y - top), BLACK, 1.5f))
        footer(page + 1)
    }

    private fun MutableList<Mark>.heading(day: Report.Day) {
        val title = block(texts["pdf.title"].uppercase(locale), ReportFont(18f, BOLD, letterSpacing = 1f), TEAL, contentWidth)
        val date = block(day.date, ReportFont(13f, SEMIBOLD), DATE, contentWidth)
        text(title, Box(MARGIN, MARGIN, contentWidth, title.height))
        text(date, Box(MARGIN, MARGIN + 23, contentWidth, date.height))
        add(Mark.Fill(Box(MARGIN, MARGIN + 44, contentWidth, 2f), TEAL))
    }

    private fun MutableList<Mark>.tableHeader() {
        // Text, columns, and the half rows it covers
        val headings = listOf(
            Triple(texts["pdf.time"], 0..0, 0..1),
            Triple(texts["pdf.fluidIntake"], 1..2, 0..0),
            Triple(texts["pdf.type"], 1..1, 1..1),
            Triple(texts["pdf.ml"], 2..2, 1..1),
            Triple(texts["pdf.voidVolume"], 3..3, 0..1),
            Triple(texts["pdf.urineLeaks"], 4..6, 0..0),
            Triple(texts["pdf.drops"], 4..4, 1..1),
            Triple(texts["pdf.moderate"], 5..5, 1..1),
            Triple(texts["pdf.full"], 6..6, 1..1),
            Triple("${texts["pdf.urgency"]} (1-5)", 7..7, 0..1),
            Triple(texts["pdf.pain"], 8..8, 0..1),
            Triple(texts["pdf.notes"], 9..9, 0..1),
        )
        for ((label, columns, rows) in headings) {
            val box = columnBox(columns, MARGIN + TITLE_HEIGHT + rows.first * HEADER_ROW, rows.count() * HEADER_ROW)
            add(Mark.Fill(box, TEAL))
            add(Mark.Outline(box, WHITE, 0.75f))
            text(headingText(label.uppercase(locale), box.inset(3f, 2f)), box.inset(3f))
        }
    }

    /** The largest size, up to 9, at which no word is broken and all fits. */
    private fun headingText(text: String, room: Box): TextBlock {
        val sizes = generateSequence(9f) { it - 0.5f }.takeWhile { it >= 6f }
        val blocks = sizes.map { block(text, ReportFont(it, SEMIBOLD), WHITE, room.width) }
        return blocks.firstOrNull { block ->
            block.height <= room.height && text.split(' ').all { measurer.width(it, block.font) <= room.width }
        } ?: block(text, ReportFont(6f, SEMIBOLD), WHITE, room.width)
    }

    private fun MutableList<Mark>.footer(number: Int) {
        val page = block(
            "${texts["pdf.page"]} $number ${texts["pdf.of"]} ${pages.size} • ${texts["pdf.generatedBy"]}", ReportFont(9f), MUTED, contentWidth,
        )
        val top = PAGE_HEIGHT - MARGIN - disclaimer.height
        text(page, Box(MARGIN, top - 13, contentWidth, page.height))
        text(disclaimer, Box(MARGIN, top, contentWidth, disclaimer.height))
    }

    /** Text in the middle of a box, top to bottom. */
    private fun MutableList<Mark>.text(block: TextBlock, box: Box, alignment: Alignment = Alignment.Center) {
        var baseline = box.top + (box.height - block.height) / 2 + measurer.ascent(block.font)
        for (line in block.lines) {
            val shown = line.trimEnd()
            val x = when (alignment) {
                Alignment.Left -> box.left
                Alignment.Center -> box.left + (box.width - measurer.width(shown, block.font)) / 2
                Alignment.Right -> box.right - measurer.width(shown, block.font)
            }
            if (shown.isNotEmpty()) add(Mark.Text(shown, x, baseline, block.font, block.color))
            baseline += block.lineHeight
        }
    }

    private fun columnBox(columns: IntRange, top: Float = 0f, height: Float = 0f) =
        Box(MARGIN + COLUMNS.take(columns.first).sum(), top, COLUMNS.slice(columns).sum(), height)

    companion object {
        const val PAGE_WIDTH = 842
        const val PAGE_HEIGHT = 595
        private const val MARGIN = 28f
        private const val PADDING_X = 5f
        private const val PADDING_Y = 4.5f
        private const val MIN_ROW_HEIGHT = 26f
        private const val TITLE_HEIGHT = 54f
        private const val HEADER_ROW = 22f
        private const val NOTES = 9
        /** Lines of a note that stay together at a page break. */
        private const val KEPT_LINES = 3

        /** Time, drink, ml, void volume, drops, medium, full, urgency, pain, notes */
        val COLUMNS: List<Float> = listOf(72f, 74f, 50f, 86f, 46f, 46f, 46f, 52f, 46f).let { it + (PAGE_WIDTH - 2 * MARGIN - it.sum()) }

        private val LINE_BREAK = Regex("\r\n|[\n\r\u000B\u000C\u0085\u2028\u2029]")

        private const val MEDIUM = 500
        private const val SEMIBOLD = 600
        private const val BOLD = 700

        private const val TEAL = 0xFF006D77.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val BLACK = 0xFF000000.toInt()
        private const val DATE = 0xFF374151.toInt()
        private const val MUTED = 0xFF4B5563.toInt()
        private const val LINE = 0xFF9CA3AF.toInt()
        private const val ODD_ROW = 0xFFF9FAFB.toInt()
        private const val TOTALS_FILL = 0xFFF0FDFA.toInt()
        // One neutral style for every mark: the report records, it does not rate
        private const val MARK_FILL = 0xFFE0F2FE.toInt()
        private const val MARK_TEXT = 0xFF0369A1.toInt()
    }
}
