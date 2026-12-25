package app.jections.ui.screens.calendar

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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.ui.components.SelectableChip
import app.jections.R
import app.jections.data.DayEntry
import app.jections.data.db.DayRecordEntity
import app.jections.data.db.DaySideEffectEntity
import app.jections.domain.Validators
import app.jections.ui.MainViewModel
import app.jections.ui.components.ConfirmDialog
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.FluidInput
import app.jections.ui.components.NumberField
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.WeightInput
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
import app.jections.ui.rememberFmt
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Editor for one day: weight, nutrition, water, side effects with severity, and notes.
 * Clearing every field deletes the day's record, so empty days leave no trace.
 */
@Composable
fun DayEditScreen(date: LocalDate, vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var weightKg by remember { mutableStateOf<Double?>(null) }
    var calories by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var carbs by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    var fiber by remember { mutableStateOf("") }
    var waterMl by remember { mutableStateOf<Double?>(null) }
    var notes by remember { mutableStateOf("") }
    var effects by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var weightInvalid by remember { mutableStateOf(false) }
    var waterInvalid by remember { mutableStateOf(false) }
    var failedSaves by remember { mutableIntStateOf(0) }
    val weightAnchor = remember { BringIntoViewRequester() }
    val energyAnchor = remember { BringIntoViewRequester() }
    val fiberAnchor = remember { BringIntoViewRequester() }
    val waterAnchor = remember { BringIntoViewRequester() }
    val focus = LocalFocusManager.current
    var confirmDelete by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun isOutOfRange(text: String, max: Double): Boolean =
        text.isNotBlank() && Validators.parseDecimal(text)?.let { it in 0.0..max } != true

    val caloriesInvalid = isOutOfRange(calories, 20_000.0)
    val proteinInvalid = isOutOfRange(protein, 2_000.0)
    val carbsInvalid = isOutOfRange(carbs, 2_000.0)
    val fatInvalid = isOutOfRange(fat, 2_000.0)
    val fiberInvalid = isOutOfRange(fiber, 500.0)

    /** The first invalid field from the top of the form, or null when everything can be saved. */
    fun firstInvalid(): BringIntoViewRequester? = when {
        weightInvalid -> weightAnchor
        isOutOfRange(calories, 20_000.0) || isOutOfRange(protein, 2_000.0) -> energyAnchor
        isOutOfRange(carbs, 2_000.0) || isOutOfRange(fat, 2_000.0) || isOutOfRange(fiber, 500.0) -> fiberAnchor
        waterInvalid -> waterAnchor
        else -> null
    }

    // Save sits at the bottom of a long form, so bring the offending field back on screen.
    LaunchedEffect(failedSaves) {
        if (failedSaves > 0) firstInvalid()?.bringIntoView()
    }

    LaunchedEffect(date) {
        val entry = vm.container.days.day(date)
        weightKg = entry.record.weightKg
        calories = entry.record.caloriesKcal?.let { Validators.plainNumber(it, 0) }.orEmpty()
        protein = entry.record.proteinG?.let { Validators.plainNumber(it, 0) }.orEmpty()
        carbs = entry.record.carbsG?.let { Validators.plainNumber(it, 0) }.orEmpty()
        fat = entry.record.fatG?.let { Validators.plainNumber(it, 0) }.orEmpty()
        fiber = entry.record.fiberG?.let { Validators.plainNumber(it, 0) }.orEmpty()
        waterMl = entry.record.waterMl
        notes = entry.record.notes
        effects = entry.sideEffects.associate { it.name to it.severity }
        loaded = true
    }

    fun save() {
        if (saving) return
        if (firstInvalid() != null) {
            focus.clearFocus()
            failedSaves++
            return
        }
        val d = data ?: return
        saving = true
        scope.launch {
            try {
                val defs = d.sideEffectDefs.associateBy { it.name }
                val entry = DayEntry(
                    record = DayRecordEntity(
                        date = date.toString(), notes = notes.trim(),
                        caloriesKcal = Validators.parseDecimal(calories)?.takeIf { it in 0.0..20_000.0 },
                        proteinG = Validators.parseDecimal(protein)?.takeIf { it in 0.0..2_000.0 },
                        carbsG = Validators.parseDecimal(carbs)?.takeIf { it in 0.0..2_000.0 },
                        fatG = Validators.parseDecimal(fat)?.takeIf { it in 0.0..2_000.0 },
                        fiberG = Validators.parseDecimal(fiber)?.takeIf { it in 0.0..500.0 },
                        waterMl = waterMl, weightKg = weightKg, updatedAtEpochMs = 0,
                    ),
                    sideEffects = effects.map { (name, sev) ->
                        DaySideEffectEntity(date = date.toString(), sideEffectId = defs[name]?.id, name = name, severity = sev)
                    },
                )
                vm.container.days.save(entry)
                vm.checkMilestone()
                nav.back()
            } catch (t: Throwable) {
                saving = false
                throw t
            }
        }
    }

    ScreenScaffold(
        title = fmt.dayHeader(date),
        collapsedTitle = fmt.dayHeaderShort(date),
        onBack = nav::back,
        actions = {
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.day_clear)) }
        },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        if (!loaded) return@ScreenScaffold
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(12.dp)) {
                if (date.isAfter(LocalDate.now())) {
                    Text(stringResource(R.string.day_future_note), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                }
                WeightInput(weightKg, d.settings.weightUnit, { weightKg = it },
                    Modifier.fillMaxWidth().bringIntoViewRequester(weightAnchor),
                    onInvalidChange = { weightInvalid = it })
                Spacer(Modifier.height(8.dp))
                Row(Modifier.bringIntoViewRequester(energyAnchor)) {
                    NumberField(calories, { calories = it }, stringResource(R.string.field_calories), Modifier.weight(1f),
                        suffix = stringResource(R.string.unit_kcal),
                        error = if (caloriesInvalid) stringResource(R.string.error_number_range) else null, decimal = false)
                    Spacer(Modifier.width(8.dp))
                    NumberField(protein, { protein = it }, stringResource(R.string.field_protein), Modifier.weight(1f),
                        suffix = stringResource(R.string.unit_g),
                        error = if (proteinInvalid) stringResource(R.string.error_number_range) else null, decimal = false)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.bringIntoViewRequester(fiberAnchor)) {
                    NumberField(carbs, { carbs = it }, stringResource(R.string.field_carbs), Modifier.weight(1f),
                        suffix = stringResource(R.string.unit_g),
                        error = if (carbsInvalid) stringResource(R.string.error_number_range) else null, decimal = false)
                    Spacer(Modifier.width(8.dp))
                    // Fat, which the editor collected protein, carbs and fibre without. An
                    // analyst totted up the Nutrition card and found 594 of 1,658 kcal with no
                    // field that could hold them, so the calories a user types could never be
                    // checked against the macros printed beside them.
                    NumberField(fat, { fat = it }, stringResource(R.string.field_fat), Modifier.weight(1f),
                        suffix = stringResource(R.string.unit_g),
                        error = if (fatInvalid) stringResource(R.string.error_number_range) else null, decimal = false)
                }
                Spacer(Modifier.height(8.dp))
                Row {
                    NumberField(fiber, { fiber = it }, stringResource(R.string.field_fiber), Modifier.weight(1f),
                        suffix = stringResource(R.string.unit_g),
                        error = if (fiberInvalid) stringResource(R.string.error_number_range) else null, decimal = false)
                    Spacer(Modifier.width(8.dp))
                    Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                FluidInput(waterMl, d.settings.fluidUnit, { waterMl = it },
                    Modifier.fillMaxWidth().bringIntoViewRequester(waterAnchor),
                    onInvalidChange = { waterInvalid = it })

                SectionHeader(stringResource(R.string.day_side_effects), horizontalPadding = 0.dp)
                val defs = d.sideEffectDefs.filter { it.visible || effects.containsKey(it.name) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    defs.forEach { def ->
                        SelectableChip(
                            selected = effects.containsKey(def.name),
                            onClick = {
                                effects = if (effects.containsKey(def.name)) effects - def.name else effects + (def.name to 5)
                            },
                            label = { Text(def.name) },
                            // A leading icon, not a colour, so the distinction survives both themes
                            // and colour blindness. The content description carries it to a screen
                            // reader, which a chip's shape alone would not.
                            // Two tiers, two glyphs. One marker across the whole flagged set gave
                            // an injection-site lump and possible pancreatitis identical
                            // treatment, which a clinical reviewer said teaches the reader that
                            // the marker means nothing. The urgent set gets a warning triangle in
                            // the error colour; the rest keep the quieter info mark.
                            leadingIcon = when {
                                // Three tiers, three glyphs. Emergency and same-day shared one
                                // triangle, under a legend that said "the same day" -- so the two
                                // symptoms in the app that are measured in minutes, anaphylaxis
                                // and self-harm, were labelled as things to deal with today. The
                                // filled triangle differs from the outlined one in shape as well
                                // as weight, so the tier survives greyscale and colour blindness.
                                def.isEmergency -> {
                                    {
                                        Icon(
                                            Icons.Filled.Warning,
                                            contentDescription = stringResource(R.string.day_emergency_label, def.name),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                def.isUrgent -> {
                                    {
                                        Icon(
                                            Icons.Outlined.Warning,
                                            contentDescription = stringResource(R.string.day_urgent_label, def.name),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                def.isRedFlag -> {
                                    {
                                        Icon(
                                            Icons.Outlined.Info,
                                            contentDescription = stringResource(R.string.day_red_flag_label, def.name),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                else -> null
                            },
                        )
                    }
                }
                // What the mark on those chips means, said once, before any of them is chosen.
                // The icon already carried its meaning to a screen reader through the chip's
                // content description, so the only people it was unexplained for were the ones
                // looking straight at it.
                if (defs.any { it.isRedFlag }) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        // Names its own glyph. The triangle line said "a warning triangle" and
                        // this one said only "marked symptoms", so read aloud the two lines were
                        // indistinguishable and neither told a listener which mark was which.
                        Text(stringResource(R.string.day_red_flag_key_named), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (defs.any { it.isUrgent }) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Warning, contentDescription = null, modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.day_urgent_key), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (defs.any { it.isEmergency }) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.day_emergency_key), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // Shown only once, however many are selected: repeating it per symptom would turn a
                // genuine prompt into wallpaper. It names no diagnosis -- the app is a journal, and
                // the judgement belongs to the person who can examine the patient.
                // The urgent wording wins when any urgent symptom is selected, so a same-day
                // symptom is never answered with "mention it at your next appointment" just
                // because a milder flag happens to be ticked alongside it.
                val urgentPicked = defs.any { it.isUrgent && effects.containsKey(it.name) }
                // The strongest wording among what is actually ticked, so the banner never
                // recites throat swelling at someone who logged a vision change, and never
                // answers anaphylaxis with "today".
                val emergencyPicked = defs.any { it.isEmergency && effects.containsKey(it.name) }
                if (defs.any { it.isRedFlag && effects.containsKey(it.name) }) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.medium)
                            .padding(12.dp),
                    ) {
                        Icon(if (urgentPicked) Icons.Outlined.Warning else Icons.Outlined.Info, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(when {
                            emergencyPicked -> R.string.day_emergency_note
                            urgentPicked -> R.string.day_urgent_note
                            else -> R.string.day_red_flag_note
                        }),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
                TextButton(onClick = { nav.go(Routes.SIDE_EFFECTS) }) { Text(stringResource(R.string.day_manage_effects)) }
                effects.toList().sortedBy { it.first }.forEach { (name, sev) ->
                    Column(Modifier.padding(top = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.day_severity_value, sev), style = MaterialTheme.typography.bodyMedium)
                        }
                        Slider(
                            value = sev.toFloat(),
                            onValueChange = { effects = effects + (name to it.toInt().coerceIn(1, 10)) },
                            valueRange = 1f..10f, steps = 8,
                            // Measured at 1.35:1 against the page on Material's default pale
                            // tint -- the unfilled half of the track was invisible, so nothing
                            // showed how much scale was left to the right of the thumb. The
                            // matching fix went to the shot form's pain slider earlier and
                            // stopped there; this one carries the severity a user may show a
                            // prescriber. outline, not outlineVariant: outlineVariant measures
                            // 2.70:1, still under the 3:1 a control needs.
                            colors = SliderDefaults.colors(
                                inactiveTrackColor = MaterialTheme.colorScheme.outline,
                            ),
                        )
                    }
                }

                SectionHeader(stringResource(R.string.field_notes), horizontalPadding = 0.dp)
                OutlinedTextField(notes, { if (it.length <= 1000) notes = it }, Modifier.fillMaxWidth(), minLines = 3,
                    supportingText = { Text(stringResource(R.string.notes_counter, notes.length, 1000)) })
                Spacer(Modifier.height(16.dp))
                Button(onClick = ::save, enabled = !saving, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_save)) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (confirmDelete) ConfirmDialog(
        stringResource(R.string.day_clear_title), stringResource(R.string.day_clear_body), stringResource(R.string.day_clear),
        onConfirm = {
            weightKg = null; calories = ""; protein = ""; carbs = ""; fat = ""; fiber = ""; waterMl = null; notes = ""; effects = emptyMap()
            // Clearing discards whatever is typed, so invalid text must not block it.
            weightInvalid = false; waterInvalid = false
            save()
        },
        onDismiss = { confirmDelete = false },
    )
}
