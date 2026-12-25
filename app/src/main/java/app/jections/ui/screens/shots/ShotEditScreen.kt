package app.jections.ui.screens.shots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.jections.ui.components.SelectableChip
import app.jections.R
import app.jections.data.db.InjectionSiteEntity
import app.jections.ui.components.ColorDot
import app.jections.ui.components.ConfirmDialog
import app.jections.ui.components.ContentColumn
import app.jections.domain.Reconstitution
import app.jections.domain.ShotSchedule
import app.jections.domain.Vials
import app.jections.domain.Validators
import app.jections.ui.components.InfoNote
import app.jections.ui.components.NumberField
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.WarnNote
import app.jections.ui.components.deviationText
import app.jections.ui.components.SegmentedSelector
import app.jections.ui.components.errorText
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
import app.jections.ui.rememberFmt
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

@Composable
fun ShotEditScreen(shotId: Long?, planned: Boolean, copyFrom: Long?, initialDate: LocalDate? = null, nav: Nav) {
    val vm: ShotEditViewModel = viewModel(factory = ShotEditViewModel.Factory)
    LaunchedEffect(Unit) { vm.init(shotId, planned, copyFrom, initialDate) }
    val f by vm.form.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    LaunchedEffect(f.saved) { if (f.saved) nav.back() }
    var confirmDelete by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var disabledSite by remember { mutableStateOf<InjectionSiteEntity?>(null) }
    // Listed in the order the sections appear, so the first match is the topmost error.
    val anchors = remember { listOf("time", "medication", "dose", "vial", "site", "pain", "notes").associateWith { BringIntoViewRequester() } }
    val focus = LocalFocusManager.current
    // Save sits at the bottom of a long form, so bring the first offending field back on screen.
    LaunchedEffect(f.failedSaves) {
        if (f.failedSaves == 0) return@LaunchedEffect
        focus.clearFocus()
        withFrameNanos { } // let the error text lay out first
        anchors.entries.firstOrNull { it.key in f.errors }?.value?.bringIntoView()
    }
    fun anchor(key: String) = Modifier.bringIntoViewRequester(anchors.getValue(key))

    ScreenScaffold(
        title = stringResource(if (f.id == 0L) (if (f.wasTaken) R.string.shot_new_title else R.string.shot_plan_title) else R.string.shot_edit_title),
        onBack = nav::back,
        actions = {
            if (f.id != 0L) {
                IconButton(onClick = { nav.back(); nav.go(Routes.copyShot(f.id)) }) {
                    Icon(Icons.Outlined.ContentCopy, stringResource(R.string.action_take_again))
                }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) }
            }
        },
    ) { padding ->
        val d = vm.data
        if (!f.loaded || d == null) return@ScreenScaffold
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
                SegmentedSelector(
                    listOf(true, false), f.wasTaken,
                    label = { stringResource(if (it) R.string.shot_taken else R.string.shot_planned) },
                    onSelect = { taken -> vm.setTaken(taken) },
                )
                Spacer(Modifier.height(16.dp))
                Column(anchor("time")) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = { showDate = true }, label = { Text(fmt.date(f.date)) },
                            leadingIcon = { Icon(Icons.Outlined.CalendarToday, null) })
                        AssistChip(onClick = { showTime = true },
                            label = { Text(fmt.time(f.date.atTime(f.time).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())) },
                            leadingIcon = { Icon(Icons.Outlined.Schedule, null) })
                    }
                    errorText(f.errors["time"])?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    // Beside the date it is about, not at the foot of the form.
                    //
                    // It sat below the site picker, the pain slider and the notes box, which is
                    // past where a thumb reaches for Save -- a first-time reader called it the
                    // best sentence in the app and said they would never have seen it. A guard
                    // that fires after the decision it guards is decoration. It is also the
                    // control it asks you to change, so this is where it belongs.
                    // A dose already on this day comes first, and outranks the schedule note.
                    //
                    // A carer reading this screen put it exactly: the app had the morning's shot on
                    // record, and on the form five hours later it chose to talk about the calendar.
                    // Giving a second dose because nobody could tell whether the first had been
                    // given is the commonest way a weekly injection goes wrong in a house where
                    // more than one person helps, and it is the one error the app can answer from
                    // what it already holds.
                    //
                    // Stated, not refused. Two doses in a day are sometimes right, and the app is
                    // in no position to know which day this is.
                    val sameDay = remember(d, f.date, f.time, f.medicationId, f.id, f.wasTaken) {
                        if (!f.wasTaken) null else ShotSchedule.sameDayDose(
                            shots = d.shots,
                            occurredAtMs = f.date.atTime(f.time).atZone(ZoneId.systemDefault())
                                .toInstant().toEpochMilli(),
                            zone = ZoneId.systemDefault(),
                            medicationId = f.medicationId,
                            excludingShotId = f.id.takeIf { it != 0L },
                        )
                    }
                    if (sameDay != null) {
                        Spacer(Modifier.height(8.dp))
                        WarnNote(stringResource(
                            R.string.shot_same_day,
                            fmt.dose(sameDay.dosageStrengthMg),
                            sameDay.medicationName,
                            fmt.time(sameDay.occurredAtEpochMs),
                        ))
                    }
                    if (f.wasTaken && f.id == 0L && sameDay == null) {
                        val dueDate = remember(d) {
                            d.nextShot(System.currentTimeMillis())?.dueAtEpochMs
                                ?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
                        }
                        if (dueDate != null && dueDate != f.date) {
                            Spacer(Modifier.height(8.dp))
                            InfoNote(stringResource(R.string.shot_date_vs_schedule, fmt.date(dueDate), fmt.date(f.date)))
                        }
                    }
                }

                Column(anchor("medication")) {
                    SectionHeader(stringResource(R.string.field_medication), horizontalPadding = 0.dp)
                    val meds = d.medications.filter { it.visible || it.id == f.medicationId }
                    var expanded by remember { mutableStateOf(false) }
                    val selectedMed = f.medicationId?.let { d.medicationsById[it] }
                    ExposedDropdownMenuBox(expanded, { expanded = it }) {
                        OutlinedTextField(
                            value = selectedMed?.name ?: f.originalMedicationName?.let { stringResource(R.string.shot_med_deleted, it) } ?: "",
                            onValueChange = {}, readOnly = true,
                            label = { Text(stringResource(R.string.field_medication)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                            isError = f.errors["medication"] != null,
                            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded, { expanded = false }) {
                            meds.forEach { m ->
                                DropdownMenuItem(text = { Text(m.name) }, onClick = { vm.selectMedication(m.id); expanded = false })
                            }
                        }
                    }

                    errorText(f.errors["medication"])?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }

                Column(anchor("dose")) {
                    SectionHeader(stringResource(R.string.field_dose), horizontalPadding = 0.dp)
                    val doses = f.medicationId?.let { d.dosesFor(it) }.orEmpty()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        doses.forEach { dose ->
                            SelectableChip(
                                selected = f.presetMg == dose.strengthMg,
                                onClick = { vm.update { it.copy(presetMg = dose.strengthMg, customMg = "") } },
                                label = { Text(fmt.dose(dose.strengthMg)) },
                                leadingIcon = { ColorDot(dose.colorHex) },
                            )
                        }
                        SelectableChip(
                            selected = f.presetMg == null,
                            onClick = { vm.update { it.copy(presetMg = null) } },
                            label = { Text(stringResource(R.string.shot_custom_dose)) },
                        )
                    }
                    if (f.presetMg == null) {
                        NumberField(f.customMg, { v -> vm.update { it.copy(customMg = v) } }, stringResource(R.string.field_dose_mg),
                            Modifier.fillMaxWidth(), suffix = stringResource(R.string.unit_mg), error = errorText(f.errors["dose"]))
                    } else errorText(f.errors["dose"])?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                    // "Never change a dose based on this app" already exists, three screens away,
                    // under the level explainer -- which is not where the dose is chosen. A
                    // clinician reading the app put it plainly: a patient who has read online that
                    // they can go straight to the top of the ladder taps once, and the app then
                    // draws them a confident curve at the new dose.
                    //
                    // Shown only on a step up from the last dose actually recorded, so it marks the
                    // decision rather than greeting every routine log. Said once, it is a caution;
                    // said every week, it is wallpaper and nobody reads it on the week it counts.
                    val lastMg = remember(d, f.medicationId) {
                        d.taken.lastOrNull { f.medicationId == null || it.medicationId == f.medicationId }?.dosageStrengthMg
                    }
                    val chosenMg = f.presetMg ?: Validators.parseDecimal(f.customMg)
                    // One notice, two weights. An ordinary titration step stays the calm blue it
                    // always was; a step wider than any published ladder takes -- a misplaced
                    // decimal point, or a schedule read off the wrong row -- is raised instead.
                    // A second box saying the same thing in red was tried here and removed: two
                    // notices for one fact is how a screen teaches people to skip both.
                    val change = Vials.doseChange(lastMg, chosenMg)
                    if (change != null && change.isUnusual) {
                        Spacer(Modifier.height(8.dp))
                        WarnNote(stringResource(
                            R.string.shot_dose_change,
                            fmt.dose(change.lastDoseMg), fmt.dose(change.newDoseMg),
                        ))
                    } else if (lastMg != null && chosenMg != null && chosenMg > lastMg + 1e-9) {
                        Spacer(Modifier.height(8.dp))
                        InfoNote(stringResource(R.string.shot_dose_increase, fmt.dose(lastMg), fmt.dose(chosenMg)))
                    }

                    // Beside the dose, because that is the moment the question is asked: the dose
                    // is in milligrams and the syringe is marked in units, and for a compounded
                    // vial nothing on screen bridges the two. The calculator is a separate screen
                    // rather than an inline figure because the concentration changes from vial to
                    // vial, so there is no per-medication number to hold -- and a stale one here
                    // would be a dosing error rather than a stale label.
                    //
                    // Safe to leave the form for: ShotEditViewModel.init guards on `initialized`,
                    // so coming back does not re-seed a half-entered shot.
                    TextButton(onClick = { nav.go(Routes.SYRINGE) }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Icon(Icons.Outlined.Calculate, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.shot_syringe_link))
                    }
                }

                // Which vial this came out of, and what to draw from it. Shown only once a vial
                // exists: on a device where vials are not used this section would be an empty
                // question, and the shot form is already long.
                if (d.vials.isNotEmpty()) {
                    Column(anchor("vial")) {
                        SectionHeader(stringResource(R.string.shot_vial_section), horizontalPadding = 0.dp)
                        val offered = remember(d, f.medicationId, f.vialId) {
                            d.vialStatuses.filter {
                                !it.vial.archived &&
                                    (it.vial.id == f.vialId || (!it.isEmpty && !it.isPastDiscardDate)) &&
                                    (f.medicationId == null || it.vial.medicationId == null || it.vial.medicationId == f.medicationId)
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SelectableChip(
                                selected = f.vialId == null,
                                onClick = { vm.setVial(null) },
                                label = { Text(stringResource(R.string.shot_vial_none)) },
                            )
                            offered.forEach { status ->
                                SelectableChip(
                                    selected = f.vialId == status.vial.id,
                                    onClick = { vm.setVial(status.vial.id) },
                                    label = { Text(status.vial.label) },
                                )
                            }
                        }

                        // Recomputed here rather than taken from d.vialStatuses, which counts every
                        // shot including this one. Using it meant the shot being edited was
                        // subtracted from the vial before asking whether the vial could supply it,
                        // so correcting a dose downward reported the vial as empty -- and the first
                        // warning a person checks against the vial in their hand and finds false is
                        // the last one they read.
                        val chosenVial = f.vialId?.let { id ->
                            d.vials.firstOrNull { it.id == id }?.let { v ->
                                Vials.status(v, d.shots, System.currentTimeMillis(), excludingShotId = f.id)
                            }
                        }
                        if (chosenVial != null) {
                            val draw = Reconstitution.draw(f.doseMg, chosenVial.vial.concentrationMgPerMl)
                            if (draw != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    stringResource(
                                        R.string.shot_vial_draw,
                                        fmt.number(draw.units, 2), fmt.number(draw.volumeMl, 3),
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    stringResource(R.string.syringe_result_caption),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                draw.rounding?.takeIf { !it.isWide }?.let { r ->
                                    Text(
                                        stringResource(
                                            R.string.syringe_round_advice,
                                            r.units.toString(),
                                            fmt.dose(r.deliveredMg),
                                            deviationText(r.deviationFraction, fmt),
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                // The advisories that bear on drawing this dose from this vial.
                                // CONCENTRATION_IMPLAUSIBLE is left to the vial editor, where the
                                // figure is entered and can be corrected; the rest are about the
                                // draw itself and belong next to it.
                                //
                                // EXCEEDS_SYRINGE was briefly omitted here as clutter, which left
                                // the form stating "Draw 200 units" with nothing saying that no
                                // insulin syringe holds that. A figure that cannot be carried out
                                // is worth more interruption than a tidy screen.
                                if (Reconstitution.Advisory.EXCEEDS_SYRINGE in draw.advisories) {
                                    Spacer(Modifier.height(8.dp))
                                    WarnNote(stringResource(R.string.syringe_adv_exceeds))
                                }
                                if (Reconstitution.Advisory.ROUNDING_IS_WIDE in draw.advisories) {
                                    Spacer(Modifier.height(8.dp))
                                    WarnNote(stringResource(
                                        R.string.syringe_adv_rounding_wide,
                                        deviationText(draw.rounding?.deviationFraction ?: 0.0, fmt),
                                    ))
                                }
                                if (draw.volumeMl > chosenVial.remainingMl + 1e-9) {
                                    Spacer(Modifier.height(8.dp))
                                    WarnNote(stringResource(
                                        R.string.shot_vial_not_enough,
                                        fmt.number(chosenVial.remainingMl.coerceAtLeast(0.0), 2),
                                    ))
                                }
                            }
                            if (chosenVial.isPastDiscardDate) {
                                Spacer(Modifier.height(8.dp))
                                WarnNote(stringResource(R.string.shot_vial_expired))
                            }
                            // The same counsel the calculator closes with. This is the screen a
                            // draw is actually read off week to week, so leaving it only on the
                            // calculator put it where it would be seen least.
                            Spacer(Modifier.height(10.dp))
                            Text(
                                stringResource(R.string.syringe_check_label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Column(anchor("site")) {
                    SectionHeader(stringResource(R.string.field_site), horizontalPadding = 0.dp)
                    if (f.recommendedSiteId != null) {
                        Text(stringResource(R.string.shot_site_recommended, d.sitesById[f.recommendedSiteId]?.name.orEmpty()),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        d.sites.sortedBy { it.sortOrder }.forEach { site ->
                            SelectableChip(
                                selected = f.siteId == site.id,
                                onClick = {
                                    if (!site.visible) disabledSite = site
                                    else vm.update { it.copy(siteId = if (it.siteId == site.id) null else site.id) }
                                },
                                label = { Text(site.name) },
                                leadingIcon = site.colorHex?.let { { ColorDot(it) } },
                                enabled = true,
                                colors = if (!site.visible) androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                    labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)) else androidx.compose.material3.FilterChipDefaults.filterChipColors(),
                            )
                        }
                    }
                    if (f.siteId == null && f.originalSiteName != null) {
                        Text(stringResource(R.string.shot_site_deleted, f.originalSiteName!!), style = MaterialTheme.typography.bodySmall)
                    }

                    errorText(f.errors["site"])?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }

                if (f.wasTaken) {
                    Column(anchor("pain")) {
                        SectionHeader(stringResource(R.string.field_pain), horizontalPadding = 0.dp)
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(
                                f.painLevel?.let { stringResource(R.string.shot_pain_value, it) } ?: stringResource(R.string.shot_pain_none),
                                Modifier.weight(1f),
                            )
                            if (f.painLevel != null) TextButton(onClick = { vm.update { it.copy(painLevel = null) } }) { Text(stringResource(R.string.action_clear)) }
                        }
                        // Nothing recorded and a recorded nought are different facts, and the
                        // slider drew them identically: the handle sits at the left end either
                        // way, so a painless shot and an unanswered question looked the same.
                        // The label said which, but the control is what is looked at. Muted
                        // until a value exists, it reads as not yet answered.
                        val unset = f.painLevel == null
                        // The same distinction, for a screen reader. The visual fix above stops at
                        // the pixel layer: the slider's value is 0 whether or not a nought was
                        // recorded, so TalkBack announced the two states identically and the one
                        // ambiguity the muted colours exist to resolve stayed unresolved for
                        // anyone not looking at them.
                        val painName = stringResource(R.string.field_pain)
                        val painState = if (unset) stringResource(R.string.shot_pain_unset)
                        else stringResource(R.string.shot_pain_state, f.painLevel ?: 0)
                        Slider(
                            modifier = Modifier.semantics {
                                contentDescription = painName
                                stateDescription = painState
                            },
                            value = (f.painLevel ?: 0).toFloat(),
                            onValueChange = { v -> vm.update { it.copy(painLevel = v.toInt()) } },
                            valueRange = 0f..10f, steps = 9,
                            // The inactive track is given outlineVariant rather than Material's
                            // surfaceVariant, which measured about 1.1:1 against this scheme's
                            // page and left the track's extent -- where the scale starts and ends
                            // -- effectively invisible. The thumb and ticks were findable, so the
                            // control was usable; the range it covers was not readable.
                            colors = if (unset) SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.outline,
                                activeTrackColor = MaterialTheme.colorScheme.outlineVariant,
                                inactiveTrackColor = MaterialTheme.colorScheme.outline,
                                activeTickColor = MaterialTheme.colorScheme.outline,
                                inactiveTickColor = MaterialTheme.colorScheme.outline,
                            ) else SliderDefaults.colors(
                                inactiveTrackColor = MaterialTheme.colorScheme.outline,
                            ),
                        )
                        errorText(f.errors["pain"])?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                }

                Column(anchor("notes")) {
                    SectionHeader(stringResource(R.string.field_notes), horizontalPadding = 0.dp)
                    OutlinedTextField(
                        value = f.notes,
                        onValueChange = { v -> if (v.length <= 300) vm.update { it.copy(notes = v) } },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        supportingText = { Text(stringResource(R.string.notes_counter, f.notes.length, 300)) },
                        isError = f.errors["notes"] != null,
                    )
                }
                if (!f.wasTaken) {
                    Spacer(Modifier.height(8.dp))
                    InfoNote(stringResource(R.string.shot_planned_hint))
                }
                // A taken shot is dated now, which is right when the shot is being logged as it
                // is taken and wrong when it is being caught up days later. The date is not
                // changed for the user -- a shot cannot have been taken on a date still in the
                // future, and guessing would put a wrong date in the record silently. Instead the
                // schedule is stated next to the date that was chosen, so a catch-up entry is
                // visibly a catch-up. Mis-dated shots move the level curve, the rotation pointer
                // and every figure computed from them.
                // ShotForm.id is a non-nullable Long that is 0 until the row is saved, so the
                // "is this new?" test is == 0L. Comparing it against null compiles, is always
                // false, and silently made this whole note dead code once already.
                Spacer(Modifier.height(16.dp))
                Button(onClick = vm::save, enabled = !f.saving, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_save)) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (confirmDelete) ConfirmDialog(
        stringResource(R.string.shot_delete_title), stringResource(R.string.shot_delete_body),
        stringResource(R.string.action_delete), onConfirm = vm::delete, onDismiss = { confirmDelete = false },
    )
    disabledSite?.let { s ->
        AlertDialog(
            onDismissRequest = { disabledSite = null },
            title = { Text(stringResource(R.string.site_disabled_title)) },
            text = { Text(stringResource(R.string.site_disabled_body, s.name)) },
            confirmButton = { TextButton(onClick = { disabledSite = null }) { Text(stringResource(R.string.action_ok)) } },
            dismissButton = { TextButton(onClick = { disabledSite = null; nav.go(Routes.SITES) }) { Text(stringResource(R.string.site_manage)) } },
        )
    }
    if (showDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = f.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        vm.update { it.copy(date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()) }
                    }
                    showDate = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) { DatePicker(state) }
    }
    if (showTime) {
        val context = LocalContext.current
        val state = rememberTimePickerState(f.time.hour, f.time.minute, android.text.format.DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { showTime = false },
            confirmButton = {
                TextButton(onClick = { vm.update { it.copy(time = LocalTime.of(state.hour, state.minute)) }; showTime = false }) {
                    Text(stringResource(R.string.action_ok))
                }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text(stringResource(R.string.action_cancel)) } },
            text = { TimePicker(state) },
        )
    }
    Spacer(Modifier.width(0.dp))
}
