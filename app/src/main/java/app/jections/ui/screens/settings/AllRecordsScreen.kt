package app.jections.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.ui.components.SelectableChip
import app.jections.R
import app.jections.ui.MainViewModel
import app.jections.ui.components.ConfirmDialog
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.nav.Nav
import app.jections.ui.rememberFmt
import java.time.LocalDate

private enum class RecordFilter { SHOTS, WEIGHT, NUTRITION, SIDE_EFFECTS, NOTES }

/**
 * Raw list of everything stored, for finding and removing duplicates or bad entries.
 * Multi-select deletion works across record types.
 */
@Composable
fun AllRecordsScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    var filter by remember { mutableStateOf(RecordFilter.SHOTS) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmDelete by remember { mutableStateOf(false) }

    ScreenScaffold(
        title = stringResource(R.string.data_all_records),
        onBack = nav::back,
        actions = {
            if (selected.isNotEmpty()) IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete))
            }
        },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        ContentColumn(padding) {
            LazyColumn {
                item {
                    Column(Modifier.padding(16.dp)) {
                        InfoNote(stringResource(R.string.records_hint))
                        Spacer(Modifier.width(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RecordFilter.entries.forEach { f ->
                                SelectableChip(filter == f, { filter = f; selected = emptySet() }, label = { Text(stringResource(filterLabel(f))) })
                            }
                        }
                    }
                }
                when (filter) {
                    RecordFilter.SHOTS -> items(d.shots.sortedByDescending { it.occurredAtEpochMs }, key = { "s${it.id}" }) { shot ->
                        RecordRow(
                            key = "shot:${shot.id}",
                            title = "${shot.medicationName} · ${fmt.dose(shot.dosageStrengthMg)}",
                            subtitle = fmt.dateTime(shot.occurredAtEpochMs) +
                                (if (!shot.wasTaken) " · " + stringResource(R.string.shot_planned) else "") +
                                (shot.siteName?.let { " · $it" } ?: ""),
                            selected = selected, onToggle = { selected = it },
                        )
                    }
                    RecordFilter.WEIGHT -> items(d.records.filter { it.weightKg != null }.sortedByDescending { it.date }, key = { "w${it.date}" }) { r ->
                        RecordRow("weight:${r.date}", fmt.weight(r.weightKg!!, d.settings.weightUnit), fmt.date(LocalDate.parse(r.date)), selected) { selected = it }
                    }
                    RecordFilter.NUTRITION -> items(
                        d.records.filter { it.caloriesKcal != null || it.proteinG != null || it.carbsG != null || it.fatG != null || it.fiberG != null || it.waterMl != null }.sortedByDescending { it.date },
                        key = { "n${it.date}" },
                    ) { r ->
                        RecordRow(
                            "nutrition:${r.date}",
                            listOfNotNull(r.caloriesKcal?.let { fmt.kcal(it) }, r.proteinG?.let { fmt.grams(it) },
                                r.carbsG?.let { fmt.grams(it) }, r.fatG?.let { fmt.grams(it) }, r.fiberG?.let { fmt.grams(it) },
                                r.waterMl?.let { fmt.fluid(it, d.settings.fluidUnit) }).joinToString(" · "),
                            fmt.date(LocalDate.parse(r.date)), selected,
                        ) { selected = it }
                    }
                    RecordFilter.SIDE_EFFECTS -> items(d.daySideEffects.sortedByDescending { it.date }, key = { "e${it.id}" }) { e ->
                        RecordRow("effect:${e.id}", "${e.name} ${e.severity}/10", fmt.date(LocalDate.parse(e.date)), selected) { selected = it }
                    }
                    RecordFilter.NOTES -> items(d.records.filter { it.notes.isNotBlank() }.sortedByDescending { it.date }, key = { "t${it.date}" }) { r ->
                        RecordRow("notes:${r.date}", r.notes, fmt.date(LocalDate.parse(r.date)), selected) { selected = it }
                    }
                }
                item { Spacer(Modifier.padding(32.dp)) }
            }
        }
    }

    if (confirmDelete) ConfirmDialog(
        pluralStringResource(R.plurals.records_delete_title, selected.size, selected.size),
        stringResource(R.string.records_delete_body),
        stringResource(R.string.action_delete),
        onConfirm = {
            val shotIds = selected.filter { it.startsWith("shot:") }.map { it.removePrefix("shot:").toLong() }
            val effectIds = selected.filter { it.startsWith("effect:") }.map { it.removePrefix("effect:").toLong() }
            val dayKeys = selected.filter { it.startsWith("weight:") || it.startsWith("nutrition:") || it.startsWith("notes:") }
            if (shotIds.isNotEmpty()) vm.deleteShots(shotIds)
            if (effectIds.isNotEmpty()) vm.deleteDaySideEffects(effectIds)
            dayKeys.forEach { key ->
                val (kind, date) = key.split(":", limit = 2)
                vm.clearDayField(LocalDate.parse(date), kind)
            }
            selected = emptySet()
        },
        onDismiss = { confirmDelete = false },
    )
}

private fun filterLabel(f: RecordFilter) = when (f) {
    RecordFilter.SHOTS -> R.string.nav_shots
    RecordFilter.WEIGHT -> R.string.field_weight
    RecordFilter.NUTRITION -> R.string.results_nutrition
    RecordFilter.SIDE_EFFECTS -> R.string.settings_side_effects
    RecordFilter.NOTES -> R.string.field_notes
}

@Composable
private fun RecordRow(key: String, title: String, subtitle: String, selected: Set<String>, onToggle: (Set<String>) -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = key in selected, onCheckedChange = { onToggle(if (key in selected) selected - key else selected + key) })
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider()
    }
}
