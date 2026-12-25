package app.jections.ui.screens.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.jections.R
import app.jections.data.UserSettings
import app.jections.data.backup.BackupException
import app.jections.data.backup.BackupProblem
import app.jections.data.backup.ImportMode
import app.jections.util.ImportResult
import app.jections.ui.MainViewModel
import app.jections.ui.components.ConfirmDialog
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.SettingsRow
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
import app.jections.ui.rememberFmt
import app.jections.util.FileExports
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Export, import, report and destructive data actions. All file access goes through SAF. */
@Composable
fun DataScreen(vm: MainViewModel, nav: Nav) {
    val context = LocalContext.current
    val data by vm.data.collectAsStateWithLifecycle()
    val scope = vm.viewModelScope
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var summary by remember { mutableStateOf<ImportResult?>(null) }
    var pendingImportUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var pendingReplaceUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var confirmWipe1 by remember { mutableStateOf(false) }
    var confirmWipe2 by remember { mutableStateOf(false) }
    val exports = remember { FileExports(context) }
    val appSettings by vm.container.settings.settings.collectAsStateWithLifecycle(UserSettings())
    // Shows the dialog and keeps the result so it can be read again later ("Last import").
    val onImported: (ImportResult) -> Unit = { r ->
        summary = r
        val text = importResultText(context, r)
        scope.launch {
            vm.container.settings.update { it.copy(lastImportAtMs = System.currentTimeMillis(), lastImportText = text) }
        }
    }
    // Resource lookups are hoisted out of the callbacks: a lambda runs outside composition.
    val savedMessage = stringResource(R.string.data_export_done)
    val saveFailedFormat = stringResource(R.string.data_export_failed_format)
    val deletedMessage = stringResource(R.string.data_deleted)
    val importProblemText = mapOf(
        BackupProblem.EMPTY to stringResource(R.string.data_import_empty),
        BackupProblem.TOO_LARGE to stringResource(R.string.data_import_too_large),
        BackupProblem.NOT_JSON to stringResource(R.string.data_import_not_json),
        BackupProblem.WRONG_FORMAT to stringResource(R.string.data_import_wrong_format),
        BackupProblem.NEWER_VERSION to stringResource(R.string.data_import_newer),
        BackupProblem.INVALID_CONTENT to stringResource(R.string.data_import_invalid),
    )
    val importFailedFormat = stringResource(R.string.data_import_failed_format)

    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            message = try {
                exports.writeBackup(vm.container, uri)
                vm.container.settings.update { it.copy(lastExportAtMs = System.currentTimeMillis()) }
                savedMessage
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saveFailedFormat.format(e.message.orEmpty())
            } finally {
                busy = false
            }
        }
    }
    val saveShotsCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            message = try {
                exports.writeShotsCsv(vm.container, uri)
                savedMessage
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saveFailedFormat.format(e.message.orEmpty())
            } finally {
                busy = false
            }
        }
    }
    val saveDaysCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            message = try {
                exports.writeDaysCsv(vm.container, uri)
                savedMessage
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saveFailedFormat.format(e.message.orEmpty())
            } finally {
                busy = false
            }
        }
    }
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingImportUri = uri
    }

    ScreenScaffold(stringResource(R.string.settings_data), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.padding(16.dp)) { InfoNote(stringResource(R.string.data_intro)) }
                SectionHeader(stringResource(R.string.data_backup))
                SettingsRow(stringResource(R.string.data_export_json), stringResource(R.string.data_export_json_help),
                    Icons.Outlined.FileDownload, onClick = { saveBackup.launch(exports.backupFileName()) })
                // How long since the last export, stated plainly. The banner above asks for a
                // habit the app cannot perform on anyone's behalf -- there is no cloud to put a
                // copy in -- so the least it can do is keep the count rather than leave the
                // question to memory.
                Text(
                    appSettings.lastExportAtMs?.let { at ->
                        val days = java.time.temporal.ChronoUnit.DAYS.between(
                            java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate(),
                            java.time.LocalDate.now(),
                        ).toInt()
                        if (days <= 0) stringResource(R.string.data_last_export_today)
                        else pluralStringResource(R.plurals.data_last_export, days, days)
                    } ?: stringResource(R.string.data_last_export_never),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                InfoNote(stringResource(R.string.data_import_other_apps), Modifier.padding(horizontal = 16.dp))
                Spacer(Modifier.height(8.dp))
                SettingsRow(stringResource(R.string.data_import_json), stringResource(R.string.data_import_json_help),
                    Icons.Outlined.FileUpload, onClick = { pickBackup.launch(arrayOf("application/json", "application/octet-stream", "*/*")) })

                SectionHeader(stringResource(R.string.data_exports))
                SettingsRow(stringResource(R.string.data_export_shots_csv), null, Icons.Outlined.Description,
                    onClick = { saveShotsCsv.launch(exports.csvFileName("shots")) })
                SettingsRow(stringResource(R.string.data_export_days_csv), null, Icons.Outlined.Description,
                    onClick = { saveDaysCsv.launch(exports.csvFileName("daily")) })
                SettingsRow(stringResource(R.string.data_report), stringResource(R.string.data_report_help),
                    Icons.Outlined.PictureAsPdf, onClick = { nav.go(Routes.REPORT) })

                SectionHeader(stringResource(R.string.data_manage))
                SettingsRow(stringResource(R.string.data_all_records), stringResource(R.string.data_all_records_help),
                    Icons.Outlined.Storage, onClick = { nav.go(Routes.RECORDS) })
                SettingsRow(stringResource(R.string.data_delete_all), stringResource(R.string.data_delete_all_help),
                    Icons.Outlined.Warning, onClick = { confirmWipe1 = true })

                appSettings.lastImportAtMs?.let { at ->
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.data_last_import, java.text.DateFormat.getDateTimeInstance().format(java.util.Date(at))),
                        style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp))
                    Text(appSettings.lastImportText, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }

                if (busy) {
                    Spacer(Modifier.height(16.dp))
                    CircularProgressIndicator(Modifier.padding(horizontal = 16.dp))
                }
                message?.let {
                    Spacer(Modifier.height(16.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp))
                }
                data?.let { d ->
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider()
                    Text(stringResource(R.string.data_counts, d.shots.size, d.records.size, d.daySideEffects.size),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp))
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    pendingImportUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            title = { Text(stringResource(R.string.data_import_mode_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.data_import_mode_body))
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            pendingImportUri = null
                            scope.launch {
                                busy = true
                                try {
                                    runImport(vm, exports, uri, ImportMode.MERGE, onImported, { message = it }, importProblemText, importFailedFormat)
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.data_import_merge)) }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            pendingImportUri = null
                            pendingReplaceUri = uri
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.data_import_replace), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingImportUri = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    pendingReplaceUri?.let { uri ->
        ConfirmDialog(
            stringResource(R.string.data_import_replace_confirm_title),
            stringResource(R.string.data_import_replace_confirm_body),
            stringResource(R.string.data_import_replace),
            onConfirm = {
                scope.launch {
                    busy = true
                    try {
                        runImport(vm, exports, uri, ImportMode.REPLACE, onImported, { message = it }, importProblemText, importFailedFormat)
                    } finally {
                        busy = false
                    }
                }
            },
            onDismiss = { pendingReplaceUri = null },
        )
    }

    summary?.let { result ->
        val s = result.summary
        AlertDialog(
            onDismissRequest = { summary = null },
            title = { Text(stringResource(R.string.data_import_summary_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    listOf(
                        stringResource(R.string.settings_medications) to s.medications,
                        stringResource(R.string.medication_doses) to s.dosages,
                        stringResource(R.string.settings_sites) to s.sites,
                        stringResource(R.string.settings_side_effects) to s.sideEffects,
                        // Vials were counted by the importer from the day they were added and
                        // never listed here, so a restore reported every record type but that one.
                        // A line saying nothing is indistinguishable from a line saying zero.
                        stringResource(R.string.settings_vials) to s.vials,
                        stringResource(R.string.nav_shots) to s.shots,
                        stringResource(R.string.data_days) to s.days,
                    ).forEach { (label, c) ->
                        Text(stringResource(R.string.data_import_counts, label, c.imported, c.skipped, c.failed),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    // The span the restored records cover, which is what tells someone their own
                    // history came back rather than some other file's.
                    val rangeFmt = rememberFmt()
                    val from = s.earliestDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
                    val to = s.latestDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
                    if (from != null && to != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(
                                R.string.data_import_range,
                                rangeFmt.date(from),
                                rangeFmt.date(to),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // A file from another app needed names mapped onto this app's catalog; say what
                    // was created and what had nowhere to go, rather than leaving it to be noticed.
                    (result as? ImportResult.Legacy)?.report?.let { r ->
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(R.string.data_import_legacy_note),
                            style = MaterialTheme.typography.bodySmall)
                        val details = buildList {
                            if (r.createdMedications.isNotEmpty())
                                add(stringResource(R.string.data_import_added_medications, r.createdMedications.joinToString(", ")))
                            if (r.createdSites.isNotEmpty())
                                add(stringResource(R.string.data_import_added_sites, r.createdSites.joinToString(", ")))
                            if (r.createdSideEffects.isNotEmpty())
                                add(stringResource(R.string.data_import_added_side_effects, r.createdSideEffects.joinToString(", ")))
                            if (r.addedDoses.isNotEmpty())
                                add(stringResource(R.string.data_import_added_doses, r.addedDoses.joinToString(", ")))
                            if (r.unmappedFields.isNotEmpty())
                                add(stringResource(R.string.data_import_unmapped,
                                    r.unmappedFields.entries.joinToString(", ") { "${it.key} (${it.value})" }))
                        }
                        details.forEach {
                            Spacer(Modifier.height(6.dp))
                            Text(it, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { summary = null }) { Text(stringResource(R.string.action_done)) } },
        )
    }

    if (confirmWipe1) ConfirmDialog(
        stringResource(R.string.data_delete_all_title), stringResource(R.string.data_delete_all_body),
        stringResource(R.string.action_continue),
        onConfirm = { confirmWipe2 = true },
        onDismiss = { confirmWipe1 = false },
    )

    if (confirmWipe2) ConfirmDialog(
        stringResource(R.string.data_delete_all_confirm_title_2), stringResource(R.string.data_delete_all_confirm_body_2),
        stringResource(R.string.data_delete_all_confirm),
        onConfirm = { vm.resetAllData(context) { message = deletedMessage } },
        onDismiss = { confirmWipe2 = false },
    )
}

/**
 * Runs a restore and reports either a summary or a message. Messages are passed in already resolved
 * from resources, so this stays free of Android context.
 */
private suspend fun runImport(
    vm: MainViewModel,
    exports: FileExports,
    uri: android.net.Uri,
    mode: ImportMode,
    onSummary: (ImportResult) -> Unit,
    onMessage: (String) -> Unit,
    problemText: Map<BackupProblem, String>,
    failedFormat: String,
) {
    try {
        onSummary(exports.importBackup(vm.container, uri, mode))
    } catch (e: CancellationException) {
        throw e
    } catch (e: BackupException) {
        onMessage(problemText[e.problem] ?: failedFormat.format(e.message.orEmpty()))
    } catch (e: Exception) {
        onMessage(failedFormat.format(e.message.orEmpty()))
    }
}

/** Plain-text form of an import result, stored so the last import can be read again. */
internal fun importResultText(context: android.content.Context, result: ImportResult): String {
    val s = result.summary
    val lines = listOf(
        R.string.settings_medications to s.medications,
        R.string.medication_doses to s.dosages,
        R.string.settings_sites to s.sites,
        R.string.settings_side_effects to s.sideEffects,
        R.string.settings_vials to s.vials,
        R.string.nav_shots to s.shots,
        R.string.data_days to s.days,
    ).map { (label, c) -> context.getString(R.string.data_import_counts, context.getString(label), c.imported, c.skipped, c.failed) }
    val from = s.earliestDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
    val to = s.latestDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
    val range = if (from != null && to != null) {
        val fmt = app.jections.ui.Fmt(context)
        context.getString(R.string.data_import_range, fmt.date(from), fmt.date(to))
    } else null
    val warnings = (result as? ImportResult.Legacy)?.report?.unmappedFields.orEmpty()
        .takeIf { it.isNotEmpty() }
        ?.let { context.getString(R.string.data_import_unmapped, it.entries.joinToString(", ") { e -> "${e.key} (${e.value})" }) }
    return (lines + listOfNotNull(range, warnings)).joinToString("\n")
}
