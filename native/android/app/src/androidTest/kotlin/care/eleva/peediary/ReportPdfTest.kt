package care.eleva.peediary

import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.text.format.DateFormat
import androidx.annotation.RequiresApi
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.report.Mark
import care.eleva.peediary.core.report.Report
import care.eleva.peediary.core.report.ReportFont
import care.eleva.peediary.core.report.ReportLayout
import care.eleva.peediary.core.report.ReportLayout.Row.Kind
import care.eleva.peediary.core.rules.Formats
import care.eleva.peediary.core.rules.Texts
import care.eleva.peediary.data.AndroidText
import care.eleva.peediary.data.ReportPdf
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.measureTime
import org.junit.Test

class ReportPdfTest {
    private val zone = ZoneId.of("Europe/Lisbon")
    private val start = Instant.parse("2026-12-28T00:59:00Z")

    /**
     * Writes the samples where they can be fetched to look at:
     * app/build/outputs/connected_android_test_additional_output
     */
    @Test fun samplesAreA4Pages() {
        // Gradle brings the files of this folder to the computer
        val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File) ?: newFolder().apply { mkdirs() }
        contract.reports.values.forEachIndexed { index, report ->
            val file = File(folder, "$index-${report.texts.language.code}.pdf")
            file.outputStream().use { ReportPdf.write(report, it) }
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
                assertEquals(ReportLayout(report, AndroidText).pages.size, pdf.pageCount)
                pdf.openPage(0).use { assertEquals(842 to 595, it.width to it.height) }
            }
        }
    }

    /** What a search, a copy or a screen reader finds in the file is what is on the page. */
    @SdkSuppress(minSdkVersion = 35)
    @Test fun theFileHasTheTextOfThePage() {
        fun characters(text: String) = text.filterNot { it.isWhitespace() || it == '\u200B' }.toList().groupingBy { it }.eachCount()
        val digits = DiaryEntry("1", Timestamp(start), null, Details.Fluid(DrinkType.Water, 1234567890.0), "0123456789 profissional, fluido, ffi")
        val formats = contract.formats("pt", "PT", true, zone)
        val reports = contract.reports.values + Report(listOf(digits), Texts.of(AppLanguage.Portuguese), formats)
        for (report in reports) {
            val file = File.createTempFile("report", ".pdf", InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
            file.outputStream().use { ReportPdf.write(report, it) }
            val layout = ReportLayout(report, AndroidText)
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
                for (index in 0 until pdf.pageCount) {
                    val drawn = layout.marks(index).filterIsInstance<Mark.Text>().joinToString("") { it.text }
                    val found = pdf.openPage(index).use(PageText::of)
                    // Letters, digits and signs. Not emoji, which are pictures in the file
                    fun plain(text: String) = characters(text).filterKeys { it.code < 0x2000 }
                    assertEquals(plain(drawn), plain(found), "page ${index + 1}")
                }
            }
            file.delete()
        }
    }

    @Test fun textKeepsEveryLetterAndFitsItsColumn() {
        val font = ReportFont(9f)
        for (text in listOf("a b  c ", "palavra ".repeat(200), "x".repeat(5_000), "👩‍⚕️ ☕️ não ".repeat(50), "שלום ".repeat(80))) {
            val lines = AndroidText.lines(text, font, 280f)
            assertEquals(text, lines.joinToString(""))
            assertTrue(lines.all { AndroidText.width(it.trimEnd(), font) <= 280.5f })
        }
    }

    @Test fun totalsNeverStandAlone() {
        for (lines in 25..80) {
            val note = List(lines) { "linha $it" }.joinToString("\n")
            val entry = DiaryEntry("1", Timestamp(start), null, Details.Fluid(DrinkType.Water, 250.0), note)
            val layout = ReportLayout(Report(listOf(entry), Texts.of(AppLanguage.Portuguese), contract.formats("pt", "PT", true, zone)), AndroidText)
            assertTrue(layout.pages.last().rows.size > 1, "$lines lines")
            assertEquals(Kind.Totals, layout.pages.last().rows.last().kind)
            assertTrue(layout.pages.all { page -> page.rows.map { it.height }.sum() <= layout.bodyHeight })
        }
    }

    /** Times and totals of an ordinary day stay on one line, and headings keep their words whole. */
    @Test fun ordinaryValuesDoNotWrap() {
        val visit = Details.Urination(VolumeSize.Medium, 5, hadLeak = true, hadPain = true, volumeMl = 1250.5)
        val entries = List(20) { DiaryEntry("$it", Timestamp(start.plusSeconds(it * 3_600L)), null, visit) }
        for (language in AppLanguage.entries) for (region in listOf("PT", "ES", "MX", "US", "GB")) for (is24Hour in listOf(true, false)) {
            val formats = Formats(language, region, is24Hour, zone, DayOfWeek.MONDAY, DateFormat::getBestDateTimePattern)
            val layout = ReportLayout(Report(entries, Texts.of(language), formats), AndroidText)
            for (cell in layout.pages.flatMap { it.rows }.flatMap { it.cells }) {
                assertTrue(cell.text.lines.size <= 1, "$language $region ${cell.text.lines}")
            }
        }
        for (language in AppLanguage.entries) {
            val texts = Texts.of(language)
            for ((column, key) in listOf("time", "type", "ml", "voidVolume", "drops", "moderate", "full", "urgency", "pain").withIndex()) {
                val widest = texts["pdf.$key"].uppercase().split(' ').maxOf { AndroidText.width(it, ReportFont(7f, 600)) }
                assertTrue(widest <= ReportLayout.COLUMNS[column] - 6, "$language $key")
            }
        }
    }

    @Test fun aLongDiaryIsQuick() {
        // Three months, twelve entries a day
        val entries = List(1_080) {
            DiaryEntry("$it", Timestamp(start.plusSeconds(it * 7_200L)), null, Details.Fluid(DrinkType.Tea, 200.0), "Nota $it")
        }
        val time = measureTime {
            ReportPdf.write(
                Report(entries, Texts.of(AppLanguage.Portuguese), contract.formats("pt", "PT", true, zone)), java.io.ByteArrayOutputStream(),
            )
        }
        println("Report of 1,080 entries in $time")
        assertTrue(time.inWholeSeconds < 30, "$time")
    }
}

/** On its own: an older Android cannot load a test class that names the types of a newer one. */
@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
private object PageText {
    fun of(page: PdfRenderer.Page) = page.textContents.joinToString("") { it.text }
}
