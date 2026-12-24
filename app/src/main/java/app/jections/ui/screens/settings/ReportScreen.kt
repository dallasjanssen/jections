package app.jections.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.report.ReportSelection
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.jections.R
import app.jections.report.ReportOptions
import app.jections.ui.MainViewModel
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.SettingsRow
import app.jections.ui.components.SwitchRow
import app.jections.ui.nav.Nav
import app.jections.ui.rememberFmt
import app.jections.util.FileExports
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Builds a shareable PDF for a date range. Personal fields are used in the file only, never stored. */
@Composable
fun ReportScreen(vm: MainViewModel, nav: Nav) {
    val context = LocalContext.current
    val fmt = rememberFmt()
    val scope = rememberCoroutineScope()
    var options by remember { mutableStateOf(ReportOptions(from = LocalDate.now().minusMonths(3), to = LocalDate.now())) }
    var picking by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val exports = remember { FileExports(context) }
    val data by vm.data.collectAsStateWithLifecycle()
    val shareTitle = stringResource(R.string.report_share)
    val failedFormat = stringResource(R.string.report_failed_format)

    ScreenScaffold(stringResource(R.string.data_report), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) {
                Column(Modifier.padding(16.dp)) { InfoNote(stringResource(R.string.report_intro)) }
                SectionHeader(stringResource(R.string.report_range_header))
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedButton(onClick = {
                        options = options.copy(from = LocalDate.now().minusMonths(3), to = LocalDate.now())
                    }) { Text(stringResource(R.string.report_preset_3m)) }
                    androidx.compose.material3.OutlinedButton(onClick = {
                        val first = data?.let { ReportSelection.firstRecordedDate(it) } ?: LocalDate.now()
                        options = options.copy(from = minOf(first, LocalDate.now()), to = LocalDate.now())
                    }) { Text(stringResource(R.string.report_preset_all)) }
                }
                SettingsRow(stringResource(R.string.report_from), fmt.date(options.from), onClick = { picking = "from" })
                SettingsRow(stringResource(R.string.report_to), fmt.date(options.to), onClick = { picking = "to" })

                SectionHeader(stringResource(R.string.report_personal))
                Column(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedTextField(options.personName, { options = options.copy(personName = it.take(80)) },
                        label = { Text(stringResource(R.string.report_name_field)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(options.dateOfBirth, { options = options.copy(dateOfBirth = it.take(40)) },
                        label = { Text(stringResource(R.string.report_dob_field)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.report_personal_note), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(options.notes, { options = options.copy(notes = it.take(2000)) },
                        label = { Text(stringResource(R.string.report_notes_field)) }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }

                SectionHeader(stringResource(R.string.report_sections))
                SwitchRow(stringResource(R.string.report_weight), options.includeWeight, { options = options.copy(includeWeight = it) })
                SwitchRow(stringResource(R.string.report_levels), options.includeLevels, { options = options.copy(includeLevels = it) })
                SwitchRow(stringResource(R.string.report_nutrition), options.includeNutrition, { options = options.copy(includeNutrition = it) })
                SwitchRow(stringResource(R.string.report_side_effects), options.includeSideEffects, { options = options.copy(includeSideEffects = it) })
                SwitchRow(stringResource(R.string.report_shots), options.includeShots, { options = options.copy(includeShots = it) })
                SwitchRow(stringResource(R.string.report_notes), options.includeNotes, { options = options.copy(includeNotes = it) })

                Spacer(Modifier.height(16.dp))
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Button(
                        enabled = !busy && !options.to.isBefore(options.from),
                        onClick = {
                            scope.launch {
                                busy = true; error = null
                                try {
                                    val intent = exports.buildReport(vm.container, options)
                                    context.startActivity(android.content.Intent.createChooser(intent, shareTitle))
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    error = failedFormat.format(e.message.orEmpty())
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(stringResource(R.string.report_create))
                    }
                    error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    picking?.let { which ->
        val initial = if (which == "from") options.from else options.to
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = null },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        options = if (which == "from") options.copy(from = date, to = maxOf(options.to, date))
                        else options.copy(to = date, from = minOf(options.from, date))
                    }
                    picking = null
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.action_cancel)) } },
        ) { DatePicker(state) }
    }
}
