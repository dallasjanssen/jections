package app.jections.ui.screens.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.R
import app.jections.data.DoseSeverity
import app.jections.data.SideEffectTrend
import app.jections.data.SideEffectTrends
import app.jections.ui.Fmt
import app.jections.ui.rememberFmt
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import app.jections.data.db.SideEffectDefinitionEntity
import app.jections.domain.Validators
import app.jections.ui.MainViewModel
import app.jections.ui.components.StateSwitch
import app.jections.ui.components.ConfirmDialog
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.errorText
import app.jections.ui.nav.Nav
import kotlinx.coroutines.launch

@Composable
fun SideEffectsScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<SideEffectDefinitionEntity?>(null) }
    var usedDays by remember { mutableIntStateOf(0) }

    ScreenScaffold(
        title = stringResource(R.string.settings_side_effects),
        onBack = nav::back,
        // Add sits in the app bar, not on a floating button. These three screens are lists whose
        // rows carry their own controls at the right edge, which is exactly where a floating button
        // lands: on first sight of a full list it covered the bottom row's switch and overflow, and
        // the only way to reach them was to scroll -- a gesture whose whole purpose was to move a
        // button out of the way. Hiding it on scroll helped and did not fix the view the screen
        // opens on. In the bar the action is always reachable and never on top of anything.
        //
        // Summary and Shots keep their floating button: logging a shot is the app's primary action
        // and those rows have nothing at their right edge to cover.
        actions = {
            IconButton(onClick = { adding = true }) {
                Icon(Icons.Default.Add, stringResource(R.string.side_effects_add))
            }
        },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        val ordered = d.sideEffectDefs.sortedBy { it.sortOrder }
        val trends = remember(d) { SideEffectTrends.compute(d.dayEffects, d.takenForStats) }
        val fmt = rememberFmt()
        val monthFmt = remember { java.time.format.DateTimeFormatter.ofPattern("MMM yyyy") }
        ContentColumn(padding) {
            // 16dp, not 96: the 96 was clearance for a floating button that no longer sits
            // here, and it left a screenful of list ending in a band of nothing.
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
                item { InfoNote(stringResource(R.string.side_effects_hint), Modifier.padding(16.dp)) }
                items(ordered, key = { it.id }) { def ->
                    val index = ordered.indexOf(def)
                    Column {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            // The same two markers the day editor uses. Without them this screen
                            // let someone switch off a boxed-warning symptom without ever being
                            // told it was flagged -- the toggle and the flag lived on different
                            // screens, so the decision was made without the information.
                            if (def.isUrgent) {
                                Icon(Icons.Outlined.Warning, contentDescription = stringResource(R.string.day_urgent_label, def.name),
                                    tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                            } else if (def.isRedFlag) {
                                Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.day_red_flag_label, def.name),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(def.name, Modifier.weight(1f))
                            IconButton(enabled = index > 0, onClick = {
                                scope.launch { vm.container.catalog.reorderSideEffects(ordered.toMutableList().also { it.add(index - 1, it.removeAt(index)) }) }
                            }) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.action_move_up)) }
                            IconButton(enabled = index < ordered.lastIndex, onClick = {
                                scope.launch { vm.container.catalog.reorderSideEffects(ordered.toMutableList().also { it.add(index + 1, it.removeAt(index)) }) }
                            }) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.action_move_down)) }
                            StateSwitch(checked = def.visible, onCheckedChange = { want ->
                                scope.launch { vm.container.catalog.updateSideEffects(listOf(def.copy(visible = want))) }
                            })
                            if (!def.isBuiltIn) IconButton(onClick = {
                                scope.launch { usedDays = vm.container.catalog.dayCountForSideEffect(def.id); pendingDelete = def }
                            }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) }
                        }
                        HorizontalDivider()
                    }
                }
                // The report comes after the controls, not before them. This screen is reached by
                // "Manage side effects" and its own banner says to switch on the ones you want,
                // but the trends filled the first screenful and pushed every toggle below the
                // fold, so the page did not do what the two lines at the top of it promised.
                if (trends.isNotEmpty()) {
                    item {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text(stringResource(R.string.side_effects_trends), style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp))
                        Text(stringResource(R.string.side_effects_trends_help), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    }
                    items(trends, key = { "trend-" + it.name }) { t -> TrendCard(t, fmt, monthFmt) }
                }
            }
        }
    }

    if (adding) {
        var name by remember { mutableStateOf("") }
        val others = data?.sideEffectDefs.orEmpty().map { it.name }
        val error = Validators.name(name, others).takeIf { name.isNotBlank() }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.side_effects_add)) },
            text = {
                OutlinedTextField(name, { name = it.take(50) }, label = { Text(stringResource(R.string.field_name)) },
                    isError = error != null, supportingText = errorText(error)?.let { { Text(it) } }, singleLine = true)
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && error == null, onClick = {
                    scope.launch { vm.container.catalog.addSideEffect(name) }
                    adding = false
                }) { Text(stringResource(R.string.action_add)) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    pendingDelete?.let { def ->
        ConfirmDialog(
            stringResource(R.string.side_effects_delete_title, def.name),
            if (usedDays > 0) pluralStringResource(R.plurals.side_effects_delete_used, usedDays, usedDays)
            else stringResource(R.string.side_effects_delete_body),
            stringResource(R.string.action_delete),
            onConfirm = { scope.launch { vm.container.catalog.deleteSideEffect(def) } },
            onDismiss = { pendingDelete = null },
        )
    }
    Spacer(Modifier.height(0.dp))
}

/** One side effect over time: overall figures, each month's average severity, and the split by dose. */
@Composable
private fun TrendCard(t: SideEffectTrend, fmt: Fmt, monthFmt: java.time.format.DateTimeFormatter) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(t.name, style = MaterialTheme.typography.titleSmall)
        Text(
            pluralStringResource(R.plurals.side_effects_trend_summary, t.daysLogged, t.daysLogged, fmt.number(t.avgSeverity, 1)),
            style = MaterialTheme.typography.bodySmall,
        )
        t.change?.let { c ->
            val text = when {
                c < -0.05 -> stringResource(R.string.side_effects_trend_better, fmt.number(-c, 1))
                c > 0.05 -> stringResource(R.string.side_effects_trend_worse, fmt.number(c, 1))
                else -> stringResource(R.string.side_effects_trend_same)
            }
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(6.dp))
        t.months.forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                Text(m.month.format(monthFmt), style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(76.dp))
                LinearProgressIndicator(progress = { (m.avgSeverity / 10.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.weight(1f).height(6.dp))
                Text(stringResource(R.string.side_effects_trend_month, fmt.number(m.avgSeverity, 1), m.days),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (t.byDose.size > 1 || t.byDose.any { it.days > 0 }) {
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.side_effects_by_dose), style = MaterialTheme.typography.labelMedium)
            t.byDose.forEach { d: DoseSeverity ->
                Text(pluralStringResource(R.plurals.side_effects_trend_dose, d.days, d.medicationName,
                    fmt.dose(d.doseMg), fmt.number(d.avgSeverity, 1), d.days), style = MaterialTheme.typography.bodySmall)
            }
        }
        HorizontalDivider(Modifier.padding(top = 8.dp))
    }
}
