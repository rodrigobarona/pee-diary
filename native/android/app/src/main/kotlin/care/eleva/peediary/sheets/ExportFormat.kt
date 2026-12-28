package care.eleva.peediary.sheets

import care.eleva.peediary.R
import care.eleva.peediary.core.files.CsvFile
import care.eleva.peediary.core.files.JsonFile
import care.eleva.peediary.core.model.Code
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.report.Report
import care.eleva.peediary.core.rules.Formats
import care.eleva.peediary.core.rules.Texts
import care.eleva.peediary.data.ReportPdf
import java.io.File
import java.time.Instant

enum class ExportFormat(override val code: String, val icon: Int) : Code {
    Pdf("pdf", R.drawable.ic_file_pdf_box),
    Csv("csv", R.drawable.ic_file_delimited),
    Json("json", R.drawable.ic_code_json);

    fun write(entries: List<DiaryEntry>, texts: Texts, formats: Formats, file: File) = when (this) {
        Pdf -> file.outputStream().use { ReportPdf.write(Report(entries, texts, formats), it) }
        Csv -> file.writeText(CsvFile.text(entries, texts, formats.zone))
        Json -> file.writeText(JsonFile.text(entries, Instant.now(), formats.zone))
    }
}
