package care.eleva.peediary.data

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import care.eleva.peediary.core.report.Mark
import care.eleva.peediary.core.report.Report
import care.eleva.peediary.core.report.ReportFont
import care.eleva.peediary.core.report.ReportLayout
import care.eleva.peediary.core.report.TextMeasurer
import java.io.OutputStream

/** Draws the report as a PDF file. `ReportLayout` decides what goes where. */
object ReportPdf {
    /** Takes a while for a long diary: call it off the main thread. */
    fun write(report: Report, output: OutputStream) {
        val layout = ReportLayout(report, AndroidText)
        val document = PdfDocument()
        try {
            for (index in layout.pages.indices) {
                val info = PdfDocument.PageInfo.Builder(ReportLayout.PAGE_WIDTH, ReportLayout.PAGE_HEIGHT, index + 1).create()
                val page = document.startPage(info)
                layout.marks(index).forEach { page.canvas.draw(it) }
                document.finishPage(page)
            }
            document.writeTo(output)
        } finally {
            document.close()
        }
    }

    private fun android.graphics.Canvas.draw(mark: Mark) {
        when (mark) {
            is Mark.Fill -> drawRect(mark.box.left, mark.box.top, mark.box.right, mark.box.bottom, Paint().apply { color = mark.color })
            is Mark.Outline -> drawRect(
                mark.box.left, mark.box.top, mark.box.right, mark.box.bottom,
                Paint().apply {
                    style = Paint.Style.STROKE
                    color = mark.color
                    strokeWidth = mark.width
                },
            )
            is Mark.Text -> drawText(mark.text, mark.x, mark.baseline, AndroidText.paint(mark.font).apply { color = mark.color })
        }
    }
}

/** Measures with the phone's font. */
object AndroidText : TextMeasurer {
    // Building a paint for each word would be slow. One set per thread.
    private val paints = ThreadLocal.withInitial { HashMap<ReportFont, TextPaint>() }

    fun paint(font: ReportFont): TextPaint = paints.get()!!.getOrPut(font) {
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            textSize = font.size
            typeface = Typeface.create(Typeface.SANS_SERIF, font.weight, false)
            letterSpacing = font.letterSpacing / font.size
            // No joined letters: the file keeps them as one character, and a
            // search for "profissional" would not find it. Nothing for the
            // digits: Roboto's have equal widths, and with "tnum" the text of
            // the file lost every 6 and 8.
            fontFeatureSettings = "'liga' 0"
        }
    }

    override fun lines(paragraph: String, font: ReportFont, width: Float): List<String> {
        val layout = StaticLayout.Builder.obtain(paragraph, 0, paragraph.length, paint(font), width.toInt()).build()
        return List(layout.lineCount) { paragraph.substring(layout.getLineStart(it), layout.getLineEnd(it)) }
    }

    override fun width(text: String, font: ReportFont) = paint(font).measureText(text)
    override fun ascent(font: ReportFont) = -paint(font).fontMetrics.ascent
    override fun descent(font: ReportFont) = paint(font).fontMetrics.descent
}
