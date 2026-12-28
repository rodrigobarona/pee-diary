package care.eleva.peediary.core

import care.eleva.peediary.core.model.Details
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.model.DrinkType
import care.eleva.peediary.core.model.Timestamp
import care.eleva.peediary.core.report.Mark
import care.eleva.peediary.core.report.Report
import care.eleva.peediary.core.report.ReportFont
import care.eleva.peediary.core.report.ReportLayout
import care.eleva.peediary.core.report.ReportLayout.Row.Kind
import care.eleva.peediary.core.report.TextMeasurer
import care.eleva.peediary.core.rules.Texts
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every letter is half as wide as the font is high. */
private object FixedWidth : TextMeasurer {
    override fun lines(paragraph: String, font: ReportFont, width: Float): List<String> {
        val room = (width / (font.size / 2)).toInt().coerceAtLeast(1)
        val lines = mutableListOf<String>()
        var rest = paragraph
        while (rest.length > room) {
            val space = rest.lastIndexOf(' ', room)
            val end = if (space > 0) space + 1 else room
            lines += rest.take(end)
            rest = rest.drop(end)
        }
        return if (rest.isEmpty()) lines else lines + rest
    }
    override fun width(text: String, font: ReportFont) = text.length * font.size / 2
    override fun ascent(font: ReportFont) = font.size * 0.93f
    override fun descent(font: ReportFont) = font.size * 0.24f
}

class ReportLayoutTest {
    private val samples = contract.reports
    private fun layout(report: Report) = ReportLayout(report, FixedWidth)

    private fun day(vararg notes: String): Report {
        val entries = notes.mapIndexed { index, note ->
            val time = Timestamp(Instant.parse("2026-12-28T08:00:00Z").plusSeconds(index * 60L))
            DiaryEntry("$index", time, null, Details.Fluid(DrinkType.Water, 250.0), note)
        }
        val formats = contract.formats("pt", "PT", true, ZoneId.of("Europe/Lisbon"))
        return Report(entries, Texts.of(formats.language), formats)
    }

    private fun check(report: Report) {
        val layout = layout(report)
        for (page in layout.pages) {
            assertTrue(page.rows.isNotEmpty())
            assertTrue(page.rows.map { it.height }.sum() <= layout.bodyHeight + 0.01f)
        }
        report.days.forEachIndexed { index, day ->
            val pages = layout.pages.filter { it.day == index }
            val rows = pages.flatMap { it.rows }
            assertEquals(day.rows.size, rows.count { it.kind == Kind.Entry })
            // The totals come once, last, and never alone on a page
            assertEquals(1, rows.count { it.kind == Kind.Totals })
            assertEquals(Kind.Totals, rows.last().kind)
            assertTrue(pages.last().rows.size > 1)
            // Nothing of the notes is lost
            val drawn = rows.flatMap { it.cells.last().text.lines }.joinToString("")
            assertEquals(day.rows.joinToString("") { it.notes }.filterNot { it.isWhitespace() }, drawn.filterNot { it.isWhitespace() })
        }
        // Nothing is drawn outside the page
        layout.pages.indices.flatMap(layout::marks).forEach { mark ->
            when (mark) {
                is Mark.Text -> assertTrue(
                    mark.x >= 28 && mark.x + FixedWidth.width(mark.text, mark.font) <= 814.1f && mark.baseline in 28f..567f, "$mark",
                )
                is Mark.Fill -> assertTrue(mark.box.left >= 28 && mark.box.right <= 814.1f && mark.box.bottom <= 567)
                is Mark.Outline -> assertTrue(mark.box.left >= 28 && mark.box.right <= 814.1f && mark.box.bottom <= 567)
            }
        }
    }

    @Test fun samples() = samples.values.forEach(::check)

    @Test fun eachDayStartsAPage() {
        val report = samples.entries.first { "every kind of entry" in it.key }.value
        assertEquals(report.days.indices.toList(), layout(report).pages.map { it.day })
    }

    @Test fun notesOfEveryLength() {
        // Around the end of a page the totals must take part of the note along
        for (lines in 0..120) {
            val note = List(lines) { "linha $it" }.joinToString("\n")
            check(day(note))
            check(day(*Array(13) { "" }, note))
            check(day(note, "", note))
        }
    }

    @Test fun linesOfANoteStayTogetherAtAPageBreak() {
        for (lines in 30..120) {
            val rows = layout(day(List(lines) { "linha $it" }.joinToString("\n"), "", "")).pages.flatMap { it.rows }
            val parts = rows.filter { it.isSplit }.map { it.cells.last().text.lines.size }
            assertTrue(parts.isEmpty() || parts.all { it >= 3 } && parts.sum() == lines, "$lines: $parts")
        }
    }

    @Test fun awkwardNotes() = listOf("", "\n", "a\r\nb\n\nc", "x".repeat(5_000), "\n".repeat(300), "a\tb").forEach { check(day(it)) }

    @Test fun aContinuedRowRepeatsItsTime() {
        val pages = layout(day(List(100) { "linha $it" }.joinToString("\n"))).pages
        assertTrue(pages.size > 2)
        val continued = pages[1].rows.first()
        assertEquals(Kind.Continued, continued.kind)
        assertEquals("08:00 …", continued.cells.first().text.lines.joinToString(""))
    }

    @Test fun everyPageHasTitleHeaderNumberAndDisclaimer() {
        val report = samples.entries.first { "longer than a page" in it.key }.value
        val layout = layout(report)
        assertTrue(layout.pages.size > 1)
        layout.pages.indices.forEach { page ->
            val texts = layout.marks(page).filterIsInstance<Mark.Text>().map { it.text }
            assertTrue(texts.any { it.startsWith("Página ${page + 1} de ${layout.pages.size} •") })
            assertTrue(report.days[0].date in texts)
            assertTrue(report.texts["disclaimer.text"].startsWith(texts.last { "Página" !in it }.take(10)) || texts.joinToString(" ").contains(report.texts["disclaimer.text"]))
        }
    }
}
