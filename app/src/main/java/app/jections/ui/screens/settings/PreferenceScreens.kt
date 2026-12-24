package app.jections.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import app.jections.ui.components.StateSwitch
import app.jections.ui.components.SelectableChip
import app.jections.R
import app.jections.data.Accent
import app.jections.data.AppIcon
import app.jections.data.Catalog
import app.jections.data.ResultsChart
import app.jections.data.ResultsMetric
import app.jections.data.SummarySection
import app.jections.data.ThemeMode
import app.jections.domain.FluidUnit
import app.jections.domain.HeightUnit
import app.jections.domain.MaintenanceMode
import app.jections.domain.Units
import app.jections.domain.WeightUnit
import app.jections.ui.MainViewModel
import app.jections.ui.components.ColorDot
import app.jections.ui.components.ColorSwatches
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.HeightInput
import app.jections.ui.components.InfoNote
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.SegmentedSelector
import app.jections.ui.components.SettingsRow
import app.jections.ui.components.SwitchRow
import app.jections.ui.components.WeightInput
import app.jections.ui.nav.Nav
import app.jections.ui.rememberFmt
import app.jections.ui.theme.seed
import app.jections.ui.toHex
import app.jections.util.AppIconSwitcher
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Days between shots: the interval used to predict the next shot when none is planned. */
@Composable
fun ScheduleScreen(vm: MainViewModel, nav: Nav) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    ScreenScaffold(stringResource(R.string.settings_schedule), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.padding(16.dp)) {
                Text(pluralStringResource(R.plurals.schedule_every_days, settings.daysBetweenShots, settings.daysBetweenShots),
                    style = MaterialTheme.typography.headlineSmall)
                Slider(
                    value = settings.daysBetweenShots.toFloat(),
                    onValueChange = { v -> vm.updateSettings { it.copy(daysBetweenShots = v.toInt().coerceIn(1, 30)) } },
                    valueRange = 1f..30f, steps = 28,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    listOf(1, 7, 14, 28).forEach { days ->
                        SelectableChip(settings.daysBetweenShots == days, { vm.updateSettings { it.copy(daysBetweenShots = days) } },
                            label = { Text(pluralStringResource(R.plurals.schedule_preset_days, days, days)) })
                    }
                }
                Spacer(Modifier.height(16.dp))
                InfoNote(stringResource(R.string.schedule_hint))
            }
        }
    }
}

@Composable
fun UnitsScreen(vm: MainViewModel, nav: Nav) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    ScreenScaffold(stringResource(R.string.settings_units), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(stringResource(R.string.units_weight), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SegmentedSelector(WeightUnit.entries, settings.weightUnit, { fmt.weightUnitLabel(it) },
                    { u -> vm.updateSettings { it.copy(weightUnit = u) } })
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.units_height), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SegmentedSelector(HeightUnit.entries, settings.heightUnit,
                    { stringResource(when (it) { HeightUnit.CM -> R.string.unit_cm; HeightUnit.IN -> R.string.unit_in; HeightUnit.FT -> R.string.unit_ft }) },
                    { u -> vm.updateSettings { it.copy(heightUnit = u) } })
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.units_fluid), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SegmentedSelector(FluidUnit.entries, settings.fluidUnit, { fmt.fluidUnitLabel(it) },
                    { u -> vm.updateSettings { it.copy(fluidUnit = u) } })
                Spacer(Modifier.height(20.dp))
                InfoNote(stringResource(R.string.units_hint))
            }
        }
    }
}

/** Height, goal weight, starting weight and maintenance configuration. */
@Composable
fun BodyScreen(vm: MainViewModel, nav: Nav) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    var pickingStart by remember { mutableStateOf(false) }
    var pickingMaintenance by remember { mutableStateOf(false) }

    ScreenScaffold(stringResource(R.string.settings_body), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
                HeightInput(settings.heightInches, settings.heightUnit, { v -> vm.updateSettings { it.copy(heightInches = v) } }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                WeightInput(settings.goalWeightKg, settings.weightUnit, { v -> vm.updateSettings { it.copy(goalWeightKg = v) } },
                    Modifier.fillMaxWidth(), label = stringResource(R.string.field_goal_weight))
                settings.heightInches?.let { h ->
                    settings.goalWeightKg?.let { g ->
                        Units.bmi(g, h)?.let { bmi ->
                            Text(stringResource(R.string.body_goal_bmi, fmt.number(bmi, 1)), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }

                SectionHeader(stringResource(R.string.body_start), horizontalPadding = 0.dp)
                Text(stringResource(R.string.body_start_help), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                WeightInput(settings.weightStartKg, settings.weightUnit, { v -> vm.updateSettings { it.copy(weightStartKg = v) } },
                    Modifier.fillMaxWidth(), label = stringResource(R.string.field_start_weight))
                SettingsRow(stringResource(R.string.field_start_date),
                    settings.weightStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { fmt.date(it) }
                        ?: data?.weights?.firstOrNull()?.date?.let { fmt.date(it) }
                        ?: stringResource(R.string.not_set),
                    onClick = { pickingStart = true })
                if (settings.weightStartDate != null || settings.weightStartKg != null) {
                    TextButton(onClick = { vm.updateSettings { it.copy(weightStartDate = null, weightStartKg = null) } }) {
                        Text(stringResource(R.string.body_start_clear))
                    }
                }

                SectionHeader(stringResource(R.string.body_maintenance), horizontalPadding = 0.dp)
                Text(stringResource(R.string.body_maintenance_help), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                SettingsRow(stringResource(R.string.body_maintenance_start),
                    settings.maintenanceStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { fmt.date(it) }
                        ?: stringResource(R.string.not_set),
                    onClick = { pickingMaintenance = true })
                if (settings.maintenanceStartDate != null) {
                    Spacer(Modifier.height(8.dp))
                    SegmentedSelector(MaintenanceMode.entries, settings.maintenanceMode,
                        { stringResource(if (it == MaintenanceMode.PLUS_MINUS) R.string.maintenance_mode_range else R.string.maintenance_mode_below) },
                        { m -> vm.updateSettings { it.copy(maintenanceMode = m) } })
                    if (settings.maintenanceMode == MaintenanceMode.PLUS_MINUS) {
                        Spacer(Modifier.height(12.dp))
                        WeightInput(settings.maintenanceDeltaKg, settings.weightUnit, { v -> vm.updateSettings { it.copy(maintenanceDeltaKg = v ?: 1.0) } },
                            Modifier.fillMaxWidth(), label = stringResource(R.string.body_maintenance_delta), minKg = 0.1, maxKg = 50.0)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.body_maintenance_color), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    ColorSwatches(Catalog.dosePalette, settings.maintenanceColorHex, { hex -> vm.updateSettings { it.copy(maintenanceColorHex = hex) } })
                    TextButton(onClick = { vm.updateSettings { it.copy(maintenanceStartDate = null) } }) {
                        Text(stringResource(R.string.body_maintenance_clear))
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (pickingStart || pickingMaintenance) {
        val isStart = pickingStart
        val initial = (if (isStart) settings.weightStartDate else settings.maintenanceStartDate)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickingStart = false; pickingMaintenance = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        vm.updateSettings { if (isStart) it.copy(weightStartDate = date) else it.copy(maintenanceStartDate = date) }
                    }
                    pickingStart = false; pickingMaintenance = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { pickingStart = false; pickingMaintenance = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) { DatePicker(state) }
    }
}

@Composable
fun AppearanceScreen(vm: MainViewModel, nav: Nav) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    ScreenScaffold(stringResource(R.string.settings_appearance), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.appearance_theme), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    SegmentedSelector(ThemeMode.entries, settings.themeMode,
                        { stringResource(when (it) { ThemeMode.SYSTEM -> R.string.theme_system; ThemeMode.LIGHT -> R.string.theme_light; ThemeMode.DARK -> R.string.theme_dark }) },
                        { m -> vm.updateSettings { it.copy(themeMode = m) } })
                    Spacer(Modifier.height(20.dp))
                    Text(stringResource(R.string.appearance_accent), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        Accent.entries.forEach { a ->
                            val supportsDynamic = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                            if (a != Accent.SYSTEM || supportsDynamic) {
                                val dotHex = if (a == Accent.SYSTEM) MaterialTheme.colorScheme.primary.toHex() else a.seed().toHex()
                                SelectableChip(settings.accent == a, { vm.updateSettings { it.copy(accent = a) } },
                                    label = { Text(stringResource(accentLabel(a))) },
                                    leadingIcon = { ColorDot(hex = dotHex, size = 12.dp) })
                            }
                        }
                    }
                }
                HorizontalDivider()
                SectionHeader(stringResource(R.string.appearance_icon))
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SegmentedSelector(AppIcon.entries, settings.appIcon,
                        { stringResource(if (it == AppIcon.DEFAULT) R.string.appearance_icon_default else R.string.appearance_icon_night) },
                        { icon ->
                            vm.updateSettings { it.copy(appIcon = icon) }
                            AppIconSwitcher.apply(context, icon)
                        })
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.appearance_icon_help), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                SwitchRow(stringResource(R.string.appearance_confetti), settings.confetti,
                    { v -> vm.updateSettings { it.copy(confetti = v) } }, stringResource(R.string.appearance_confetti_help))
                SwitchRow(stringResource(R.string.appearance_haptics), settings.haptics, { v -> vm.updateSettings { it.copy(haptics = v) } })
                SwitchRow(stringResource(R.string.appearance_annotations), settings.showShotAnnotations,
                    { v -> vm.updateSettings { it.copy(showShotAnnotations = v) } }, stringResource(R.string.appearance_annotations_help))
            }
        }
    }
}

private fun accentLabel(a: Accent) = when (a) {
    Accent.TIDE -> R.string.accent_tide
    Accent.OCEAN -> R.string.accent_ocean
    Accent.VIOLET -> R.string.accent_violet
    Accent.ROSE -> R.string.accent_rose
    Accent.EMBER -> R.string.accent_ember
    Accent.MOSS -> R.string.accent_moss
    Accent.SYSTEM -> R.string.accent_system
}

@Composable
fun SummarySettingsScreen(vm: MainViewModel, nav: Nav) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val order = settings.orderedSummary()
    ScreenScaffold(stringResource(R.string.settings_summary), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            LazyColumn {
                item { InfoNote(stringResource(R.string.summary_settings_hint), Modifier.padding(16.dp)) }
                items(order, key = { it.name }) { section ->
                    val index = order.indexOf(section)
                    Column {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(summaryLabel(section)), Modifier.weight(1f))
                            IconButton(enabled = index > 0, onClick = {
                                vm.updateSettings { s -> s.copy(summaryOrder = order.toMutableList().also { it.add(index - 1, it.removeAt(index)) }) }
                            }) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.action_move_up)) }
                            IconButton(enabled = index < order.lastIndex, onClick = {
                                vm.updateSettings { s -> s.copy(summaryOrder = order.toMutableList().also { it.add(index + 1, it.removeAt(index)) }) }
                            }) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.action_move_down)) }
                            StateSwitch(checked = section !in settings.summaryHidden, onCheckedChange = { want ->
                                vm.updateSettings { s -> s.copy(summaryHidden = if (want) s.summaryHidden - section else s.summaryHidden + section) }
                            })
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

private fun summaryLabel(s: SummarySection) = when (s) {
    SummarySection.TODAY -> R.string.summary_today
    SummarySection.NEXT_SHOT -> R.string.summary_next_shot
    SummarySection.LEVELS -> R.string.summary_levels
    SummarySection.RESULTS -> R.string.summary_results
    SummarySection.HISTORY -> R.string.summary_history
}

@Composable
fun ResultsSettingsScreen(vm: MainViewModel, nav: Nav) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    ScreenScaffold(stringResource(R.string.settings_results), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SectionHeader(stringResource(R.string.results_settings_charts))
                ResultsChart.entries.forEach { chart ->
                    SwitchRow(stringResource(chartLabel(chart)), chart !in settings.hiddenCharts, { want ->
                        vm.updateSettings { s -> s.copy(hiddenCharts = if (want) s.hiddenCharts - chart else s.hiddenCharts + chart) }
                    })
                }
                SectionHeader(stringResource(R.string.results_settings_metrics))
                ResultsMetric.entries.forEach { metric ->
                    SwitchRow(stringResource(metricLabel(metric)), metric !in settings.hiddenMetrics, { want ->
                        vm.updateSettings { s -> s.copy(hiddenMetrics = if (want) s.hiddenMetrics - metric else s.hiddenMetrics + metric) }
                    })
                }
                SectionHeader(stringResource(R.string.results_settings_more))
                SettingsRow(stringResource(R.string.settings_body), stringResource(R.string.results_settings_body_help), onClick = { nav.go(app.jections.ui.nav.Routes.BODY) })
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

private fun chartLabel(c: ResultsChart) = when (c) {
    ResultsChart.WEIGHT -> R.string.results_weight
    ResultsChart.LEVELS -> R.string.summary_levels
    ResultsChart.DOSAGE -> R.string.results_dosages
    ResultsChart.SITES -> R.string.results_sites
    ResultsChart.SIDE_EFFECTS -> R.string.results_side_effects
    ResultsChart.CALORIES -> R.string.results_calories
    ResultsChart.MAINTENANCE -> R.string.results_maintenance
}

private fun metricLabel(m: ResultsMetric) = when (m) {
    ResultsMetric.AVG_PER_WEEK -> R.string.results_avg_week
    ResultsMetric.BMI -> R.string.results_bmi
    ResultsMetric.PERCENT -> R.string.results_percent_change
    ResultsMetric.REMAINING -> R.string.results_remaining
}
