package app.jections.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.jections.R
import app.jections.data.Catalog
import app.jections.data.db.DosageEntity
import app.jections.domain.ValidationError
import app.jections.domain.Validators
import app.jections.ui.components.ColorDot
import app.jections.ui.components.ColorSwatches
import app.jections.ui.components.ConfirmDialog
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.NumberField
import app.jections.ui.components.PkSummaryText
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.errorText
import app.jections.ui.nav.Nav
import app.jections.ui.rememberFmt
import kotlinx.coroutines.launch

/** Add or edit a medication and its dose list. Built-in products can be renamed but keep their type. */
@Composable
fun MedicationEditScreen(medicationId: Long?, nav: Nav) {
    val vm: MedicationEditViewModel = viewModel(factory = MedicationEditViewModel.Factory)
    LaunchedEffect(Unit) { vm.init(medicationId) }
    val f by vm.form.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    val scope = rememberCoroutineScope()
    var addingDose by remember { mutableStateOf(false) }
    var pendingDoseDelete by remember { mutableStateOf<DosageEntity?>(null) }
    var doseShotCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(f.saved) { if (f.saved) nav.back() }
    val nameAnchor = remember { BringIntoViewRequester() }
    val focus = LocalFocusManager.current
    // The only field that can be refused is at the top; Save is at the bottom.
    LaunchedEffect(f.failedSaves) {
        if (f.failedSaves == 0) return@LaunchedEffect
        focus.clearFocus()
        withFrameNanos { }
        nameAnchor.bringIntoView()
    }

    ScreenScaffold(
        title = stringResource(if (medicationId == null) R.string.medication_new else R.string.medication_edit),
        onBack = nav::back,
    ) { padding ->
        if (!f.loaded) return@ScreenScaffold
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
                OutlinedTextField(
                    f.name, { v -> vm.update { it.copy(name = v.take(50)) } },
                    label = { Text(stringResource(R.string.field_name)) },
                    isError = f.errors["name"] != null,
                    supportingText = errorText(f.errors["name"])?.let { { Text(it) } },
                    singleLine = true, modifier = Modifier.fillMaxWidth().bringIntoViewRequester(nameAnchor),
                )
                Spacer(Modifier.height(12.dp))
                var expanded by remember { mutableStateOf(false) }
                var pendingInvestigational by remember { mutableStateOf<Pair<String, String>?>(null) }
                pendingInvestigational?.let { (id, name) ->
                    AlertDialog(
                        onDismissRequest = { pendingInvestigational = null },
                        title = { Text(stringResource(R.string.investigational_title, name)) },
                        text = { Text(stringResource(R.string.investigational_body, name)) },
                        confirmButton = {
                            TextButton(onClick = {
                                vm.update { it.copy(typeId = id) }
                                pendingInvestigational = null
                            }) { Text(stringResource(R.string.investigational_confirm)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingInvestigational = null }) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        },
                    )
                }
                ExposedDropdownMenuBox(expanded, { if (f.canChangeType) expanded = it }) {
                    OutlinedTextField(
                        value = f.types.firstOrNull { it.id == f.typeId }?.name.orEmpty(),
                        onValueChange = {}, readOnly = true, enabled = f.canChangeType,
                        label = { Text(stringResource(R.string.field_type)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded, { expanded = false }) {
                        f.types.forEach { t ->
                            DropdownMenuItem(text = { Text(t.name) }, onClick = {
                                // An investigational type is confirmed before it is applied, not
                                // warned about afterwards: by then it is already the medication.
                                if (t.id in Catalog.investigationalTypeIds && t.id != f.typeId) {
                                    pendingInvestigational = t.id to t.name
                                } else {
                                    vm.update { it.copy(typeId = t.id) }
                                }
                                expanded = false
                            })
                        }
                    }
                }
                f.types.firstOrNull { it.id == f.typeId }?.let { t ->
                    Spacer(Modifier.height(8.dp))
                    // The same sentence the levels explainer shows, from the same curve. This used
                    // to quote the label's tmax and half-life, which the engine does not use.
                    PkSummaryText(
                        t, f.latestWeightKg, fmt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    f.note, { v -> vm.update { it.copy(note = v.take(300)) } },
                    label = { Text(stringResource(R.string.field_note_optional)) },
                    modifier = Modifier.fillMaxWidth(), minLines = 2,
                )

                SectionHeader(stringResource(R.string.medication_doses), horizontalPadding = 0.dp)
                if (f.doses.isEmpty()) {
                    Text(stringResource(R.string.medication_no_doses), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                f.doses.sortedBy { it.strengthMg }.forEach { dose ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(dose.colorHex, size = 16.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(fmt.dose(dose.strengthMg), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            IconButton(onClick = {
                                scope.launch {
                                    doseShotCount = vm.shotCountForDose(dose.strengthMg)
                                    pendingDoseDelete = dose
                                }
                            }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) }
                        }
                        ColorSwatches(
                            Catalog.dosePalette,
                            dose.colorHex,
                            onSelect = { hex -> vm.setDoseColor(dose, hex) },
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                        )
                        HorizontalDivider()
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { addingDose = true }) { Text(stringResource(R.string.medication_add_dose)) }

                Spacer(Modifier.height(16.dp))
                InfoNote(stringResource(R.string.medication_history_note))
                Spacer(Modifier.height(16.dp))
                Button(onClick = vm::save, enabled = !f.saving, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_save)) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (addingDose) {
        var text by remember { mutableStateOf("") }
        var color by remember { mutableStateOf(Catalog.colorForIndex(f.doses.size)) }
        val error: ValidationError? = Validators.newDose(Validators.parseDecimal(text), f.doses.map { it.strengthMg }).takeIf { text.isNotBlank() }
        AlertDialog(
            onDismissRequest = { addingDose = false },
            title = { Text(stringResource(R.string.medication_add_dose)) },
            text = {
                Column {
                    NumberField(text, { text = it }, stringResource(R.string.field_dose_mg), Modifier.fillMaxWidth(),
                        suffix = stringResource(R.string.unit_mg), error = errorText(error))
                    Spacer(Modifier.height(12.dp))
                    ColorSwatches(Catalog.dosePalette, color, onSelect = { color = it })
                }
            },
            confirmButton = {
                TextButton(
                    enabled = text.isNotBlank() && error == null,
                    onClick = {
                        Validators.parseDecimal(text)?.let { vm.addDose(it, color) }
                        addingDose = false
                    },
                ) { Text(stringResource(R.string.action_add)) }
            },
            dismissButton = { TextButton(onClick = { addingDose = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    pendingDoseDelete?.let { dose ->
        ConfirmDialog(
            stringResource(R.string.medication_delete_dose_title, fmt.dose(dose.strengthMg)),
            if (doseShotCount > 0) pluralStringResource(R.plurals.medication_delete_dose_used, doseShotCount, doseShotCount)
            else stringResource(R.string.medication_delete_dose_body),
            stringResource(R.string.action_delete),
            onConfirm = { vm.removeDose(dose) },
            onDismiss = { pendingDoseDelete = null },
        )
    }
    Spacer(Modifier.height(0.dp))
}
