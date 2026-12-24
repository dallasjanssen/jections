package app.jections.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import app.jections.AppContainer
import app.jections.R
import app.jections.data.backup.BackupCodec
import app.jections.data.legacy.LegacyCodec
import app.jections.data.legacy.LegacyImportReport
import app.jections.data.backup.CsvExporter
import app.jections.data.backup.ImportMode
import app.jections.data.backup.ImportSummary
import app.jections.report.PdfReport
import app.jections.report.ReportOptions
import app.jections.ui.Fmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/** File IO for exports, imports and sharing. Runs off the main thread. */
class FileExports(private val context: Context) {

    fun backupFileName(today: LocalDate = LocalDate.now()) = "jections-backup-$today.json"
    fun csvFileName(kind: String, today: LocalDate = LocalDate.now()) = "jections-$kind-$today.csv"

    suspend fun writeBackup(c: AppContainer, uri: Uri) = withContext(Dispatchers.IO) {
        val json = BackupCodec.encode(c.backup.export())
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) }
            ?: error("Could not open the selected file")
    }

    suspend fun writeShotsCsv(c: AppContainer, uri: Uri) = withContext(Dispatchers.IO) {
        val csv = CsvExporter.shots(c.shots.all())
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(csv.toByteArray()) } ?: error("Could not open the selected file")
    }

    suspend fun writeDaysCsv(c: AppContainer, uri: Uri) = withContext(Dispatchers.IO) {
        val csv = CsvExporter.days(c.days.records(), c.days.sideEffects())
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(csv.toByteArray()) } ?: error("Could not open the selected file")
    }

    /**
     * Restores from either Jections's own backup or another tracker's day-keyed JSON export,
     * deciding by the file's shape rather than its extension — so the user cannot pick the wrong
     * button. A legacy file returns a [LegacyImportReport] with extra detail about what was mapped.
     */
    suspend fun importBackup(c: AppContainer, uri: Uri, mode: ImportMode): ImportResult =
        withContext(Dispatchers.IO) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes(limit = BackupCodec.MAX_BYTES)
            } ?: error("Could not open the selected file")
            if (LegacyCodec.looksLikeLegacy(bytes)) {
                ImportResult.Legacy(c.legacyImport.import(LegacyCodec.decode(bytes), mode))
            } else {
                ImportResult.Native(c.backup.import(BackupCodec.decode(bytes), mode))
            }
        }

    /** Builds the PDF into app cache and returns a share intent backed by FileProvider. */
    suspend fun buildReport(c: AppContainer, options: ReportOptions): Intent = withContext(Dispatchers.IO) {
        val data = c.data.first()
        val dir = File(context.cacheDir, "reports").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val file = File(dir, "jections-report-${options.from}_${options.to}.pdf")
        file.outputStream().use { out -> PdfReport(context, Fmt(context)).write(data, options, out) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.report_title))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

/** Reads at most [limit] bytes, failing fast on oversized files instead of exhausting memory. */
private fun java.io.InputStream.readBytes(limit: Long): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        total += read
        if (total > limit) throw app.jections.data.backup.BackupException(app.jections.data.backup.BackupProblem.TOO_LARGE)
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/** Where a restored file came from, so the UI can report what a legacy import had to map. */
sealed interface ImportResult {
    val summary: ImportSummary

    data class Native(override val summary: ImportSummary) : ImportResult

    data class Legacy(val report: LegacyImportReport) : ImportResult {
        override val summary: ImportSummary get() = report.summary
    }
}
