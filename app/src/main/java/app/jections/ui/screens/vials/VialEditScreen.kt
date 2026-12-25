package app.jections.ui.screens.vials

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.R
import app.jections.data.db.VialEntity
import app.jections.domain.Reconstitution
import app.jections.domain.Validators
import app.jections.ui.MainViewModel
import app.jections.ui.components.ConfirmDialog
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.NumberField
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.SegmentedSelector
import app.jections.ui.components.SelectableChip
import app.jections.ui.components.WarnNote
import app.jections.ui.nav.Nav
import app.jections.ui.rememberFmt
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** How the vial's strength is being supplied, mirroring the syringe calculator's two routes. */
private enum class StrengthMode { LABEL, RECONSTITUTE }

/**
 * Beyond-use intervals offered, counted from the first puncture. 28 days is the common figure for
 * a preserved multi-dose vial; 14 and 30 bracket it.
 *
 * 56 and 90 were offered here and have been removed. Neither is an in-use interval: 90 days is the
 * sort of figure a compounder prints as the *unopened, refrigerated* beyond-use date, and someone
 * reading it off their label and selecting it here would be told by the app that a punctured vial
 * is good for three months. An option that converts a storage date into an in-use date is worse
 * than no option, because the app's agreement is what makes it credible.
 */
private val DISCARD_OPTIONS = listOf(null, 14, 28, 30)

/**
 * Adds or edits a vial.
 *
 * There is no "remaining" field to fill in, by design: remaining volume is derived from the shots
 * drawn against the vial, so the only quantity recorded here is what the vial held when it was new.
 */
@Composable
fun VialEditScreen(vialId: Long, vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    val existing = remember(data, vialId) { data?.vialsById?.get(vialId) }

    var loaded by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf("") }
    var medicationId by remember { mutableStateOf<Long?>(null) }
    var mode by remember { mutableStateOf(StrengthMode.LABEL) }
    var concentrationText by remember { mutableStateOf("") }
    var powderText by remember { mutableStateOf("") }
    var diluentText by remember { mutableStateOf("") }
    var volumeText by remember { mutableStateOf("") }
    var openedAt by remember { mutableStateOf<Long?>(null) }
    var discardAfterDays by remember { mutableStateOf<Int?>(28) }
    var archived by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var showErrors by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    // Seeded once. Re-seeding on every emission of `data` would overwrite whatever is being typed
    // the moment any unrelated table changed.
    LaunchedEffect(existing, data) {
        if (loaded || data == null) return@LaunchedEffect
        existing?.let { v ->
            label = v.label
            medicationId = v.medicationId
            concentrationText = Validators.plainNumber(v.concentrationMgPerMl, 3)
            powderText = v.powderMg?.let { Validators.plainNumber(it, 3) }.orEmpty()
            diluentText = v.diluentMl?.let { Validators.plainNumber(it, 3) }.orEmpty()
            mode = if (v.powderMg != null && v.diluentMl != null) StrengthMode.RECONSTITUTE else StrengthMode.LABEL
            volumeText = Validators.plainNumber(v.totalVolumeMl, 3)
            openedAt = v.openedAtEpochMs
            discardAfterDays = v.discardAfterDays
            archived = v.archived
            note = v.note
        } ?: run {
            // A new vial is opened today by default: that is when a vial is normally recorded, and
            // the beyond-use countdown is useless without it.
            openedAt = System.currentTimeMillis()
        }
        loaded = true
    }

    val powder = Validators.parseDecimal(powderText)
    val diluent = Validators.parseDecimal(diluentText)
    val concentration = when (mode) {
        StrengthMode.LABEL -> Validators.parseDecimal(concentrationText)
        StrengthMode.RECONSTITUTE -> Reconstitution.concentrationMgPerMl(powder, diluent)
    }?.takeIf { it.isFinite() && it > 0 }
    val volume = Validators.parseDecimal(volumeText)?.takeIf { it.isFinite() && it > 0 }

    val generatedLabel = stringResource(
        R.string.vial_label_generated,
        fmt.number(concentration ?: 0.0, 3),
        fmt.date(fmt.localDate(openedAt ?: System.currentTimeMillis())),
    )
    val strengthError = if (showErrors && concentration == null) stringResource(R.string.vial_error_strength) else null
    val volumeError = if (showErrors && volume == null) stringResource(R.string.vial_error_volume) else null

    fun save() {
        if (saving) return
        showErrors = true
        if (concentration == null || volume == null) return
        saving = true
        val now = System.currentTimeMillis()
        vm.saveVial(
            VialEntity(
                id = vialId,
                // Named from what it is when nobody typed a name.
                //
                // The field was required and empty, so opening a vial meant inventing a word for
                // an object whose only distinguishing features the form already holds. People
                // type "Vial 4", which says less than the strength and the date, and then cannot
                // tell two of them apart a month later. Anything typed still wins.
                label = label.trim().take(60).ifBlank { generatedLabel },
                medicationId = medicationId,
                medicationName = medicationId?.let { data?.medicationsById?.get(it)?.name }.orEmpty(),
                concentrationMgPerMl = concentration,
                // Provenance is kept only when the strength was actually worked out that way, so
                // that reopening the vial returns to the mode it was entered in.
                powderMg = if (mode == StrengthMode.RECONSTITUTE) powder else null,
                diluentMl = if (mode == StrengthMode.RECONSTITUTE) diluent else null,
                totalVolumeMl = volume,
                openedAtEpochMs = openedAt,
                discardAfterDays = discardAfterDays,
                archived = archived,
                note = note.take(300),
                createdAtEpochMs = existing?.createdAtEpochMs ?: now,
                updatedAtEpochMs = now,
            ),
        ) { nav.back() }
    }

    ScreenScaffold(
        title = stringResource(if (vialId == 0L) R.string.vial_new_title else R.string.vial_edit_title),
        onBack = nav::back,
        actions = {
            if (existing != null) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete))
                }
            }
        },
    ) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { if (it.length <= 60) label = it },
                    label = { Text(stringResource(R.string.vial_label_optional)) },
                    // The hint now shows the name the vial will actually be given, rather than an
                    // example of one. It is the same string that gets saved, so there is nothing
                    // to find out by leaving the field empty and looking afterwards.
                    supportingText = {
                        Text(
                            if (label.isBlank() && concentration != null) {
                                stringResource(R.string.vial_label_will_be, generatedLabel)
                            } else {
                                stringResource(R.string.vial_label_hint)
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                SectionHeader(stringResource(R.string.vial_medication), horizontalPadding = 0.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectableChip(
                        selected = medicationId == null,
                        onClick = { medicationId = null },
                        label = { Text(stringResource(R.string.vial_medication_none)) },
                    )
                    data?.medications?.filter { it.visible || it.id == medicationId }?.forEach { m ->
                        SelectableChip(
                            selected = medicationId == m.id,
                            onClick = { medicationId = m.id },
                            label = { Text(m.name) },
                        )
                    }
                }

                SectionHeader(stringResource(R.string.syringe_strength_section), horizontalPadding = 0.dp)
                SegmentedSelector(
                    listOf(StrengthMode.LABEL, StrengthMode.RECONSTITUTE), mode,
                    label = {
                        stringResource(
                            if (it == StrengthMode.LABEL) R.string.syringe_mode_label
                            else R.string.syringe_mode_reconstitute,
                        )
                    },
                    onSelect = { mode = it },
                )
                Spacer(Modifier.height(12.dp))
                when (mode) {
                    StrengthMode.LABEL -> NumberField(
                        concentrationText, { concentrationText = it },
                        stringResource(R.string.syringe_concentration_label),
                        Modifier.fillMaxWidth(),
                        suffix = stringResource(R.string.syringe_mg_per_ml),
                        error = strengthError,
                    )

                    StrengthMode.RECONSTITUTE -> {
                        NumberField(
                            powderText, { powderText = it },
                            stringResource(R.string.syringe_powder_label),
                            Modifier.fillMaxWidth(), suffix = stringResource(R.string.unit_mg),
                        )
                        Spacer(Modifier.height(8.dp))
                        NumberField(
                            diluentText, {
                                val prev = diluentText
                                diluentText = it
                                // The water added is normally the whole of the liquid in the vial,
                                // so it seeds the volume rather than asking for the same number
                                // twice. Still editable: a vial that was already part-used when it
                                // was recorded holds less than was put into it.
                                if (volumeText.isBlank() || volumeText == prev) volumeText = it
                            },
                            stringResource(R.string.syringe_diluent_label),
                            Modifier.fillMaxWidth(), suffix = stringResource(R.string.unit_ml),
                            error = strengthError,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (concentration != null) {
                            Text(
                                stringResource(R.string.syringe_computed_concentration, fmt.number(concentration, 3)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                stringResource(R.string.syringe_reconstitute_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                SectionHeader(stringResource(R.string.vial_total_volume), horizontalPadding = 0.dp)
                NumberField(
                    volumeText, { volumeText = it },
                    stringResource(R.string.vial_total_volume),
                    Modifier.fillMaxWidth(), suffix = stringResource(R.string.unit_ml),
                    error = volumeError,
                )

                SectionHeader(stringResource(R.string.vial_opened_section), horizontalPadding = 0.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { showDate = true },
                        label = {
                            Text(
                                openedAt?.let { stringResource(R.string.vial_opened_on, fmt.date(fmt.localDate(it))) }
                                    ?: stringResource(R.string.vial_opened_set),
                            )
                        },
                        leadingIcon = { Icon(Icons.Outlined.CalendarToday, null) },
                    )
                    if (openedAt != null) {
                        TextButton(onClick = { openedAt = null }) { Text(stringResource(R.string.vial_opened_clear)) }
                    }
                }

                SectionHeader(stringResource(R.string.vial_discard_section), horizontalPadding = 0.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DISCARD_OPTIONS.forEach { days ->
                        SelectableChip(
                            selected = discardAfterDays == days,
                            onClick = { discardAfterDays = days },
                            label = {
                                Text(
                                    days?.let { stringResource(R.string.vial_discard_days, it) }
                                        ?: stringResource(R.string.vial_discard_none),
                                )
                            },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                // The app does not know anyone's beyond-use date and must not imply that it does.
                InfoNote(stringResource(R.string.vial_discard_hint))
                if (discardAfterDays != null && openedAt == null) {
                    Spacer(Modifier.height(8.dp))
                    WarnNote(stringResource(R.string.vial_opened_unset))
                }

                SectionHeader(stringResource(R.string.vial_note), horizontalPadding = 0.dp)
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 300) note = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    supportingText = { Text(stringResource(R.string.notes_counter, note.length, 300)) },
                )

                Spacer(Modifier.height(16.dp))
                Button(onClick = ::save, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_save)) }
                if (existing != null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { archived = !archived }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (archived) R.string.vial_unarchive else R.string.vial_archive))
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (confirmDelete && existing != null) ConfirmDialog(
        stringResource(R.string.vial_delete_title), stringResource(R.string.vial_delete_body),
        stringResource(R.string.action_delete),
        onConfirm = { vm.deleteVial(existing) { nav.back() } },
        onDismiss = { confirmDelete = false },
    )
    if (showDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (openedAt ?: System.currentTimeMillis())
                .let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        // The picker works in UTC; the vial's open date is a local calendar day, so
                        // it is re-anchored to local midnight rather than stored as the UTC instant.
                        openedAt = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }
                    showDate = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) { DatePicker(state) }
    }
}
