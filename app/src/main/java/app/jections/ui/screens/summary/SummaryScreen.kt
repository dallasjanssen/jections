package app.jections.ui.screens.summary

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vaccines
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.R
import app.jections.core.LevelCharts
import app.jections.core.TrackerData
import app.jections.data.SummarySection
import app.jections.domain.DueState
import app.jections.domain.Results
import app.jections.ui.MainViewModel
import app.jections.ui.components.ChartView
import app.jections.ui.components.LevelCaveat
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.EmptyState
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionCard
import app.jections.ui.components.WeightInput
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
import app.jections.ui.rememberFmt
import app.jections.ui.screens.shots.ShotRow
import java.time.LocalDate

@Composable
fun SummaryScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    ScreenScaffold(
        title = stringResource(R.string.app_name),
        onBack = null,
        actions = {
            IconButton(onClick = { nav.go(Routes.SUMMARY_SETTINGS) }) {
                Icon(Icons.Outlined.Tune, stringResource(R.string.summary_customize))
            }
        },
        floatingActionButton = {
            // Only when no card already offers "Log shot", so there is one primary action.
            if (data?.let { !hasLogShotCard(it) } == true) {
                ExtendedFloatingActionButton(
                    onClick = { nav.go(Routes.newShot()) },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text(stringResource(R.string.action_log_shot)) },
                )
            }
        },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        ContentColumn(padding) {
            LazyColumn(
                Modifier.fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp, 4.dp, 12.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (d.shots.isEmpty()) item {
                    SectionCard(null) {
                        EmptyState(
                            Icons.Outlined.Vaccines,
                            stringResource(R.string.summary_welcome_title),
                            stringResource(R.string.summary_welcome_body),
                            actionLabel = stringResource(R.string.action_log_shot),
                            onAction = { nav.go(Routes.newShot()) },
                        )
                        TextButton(onClick = { nav.go(Routes.newShot(planned = true)) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text(stringResource(R.string.summary_plan_first))
                        }
                    }
                }
                val visible = d.settings.orderedSummary().filter { it !in d.settings.summaryHidden }
                items(visible, key = { it.name }) { section ->
                    when (section) {
                        SummarySection.TODAY -> TodayCard(d, vm, nav)
                        SummarySection.NEXT_SHOT -> NextShotCard(d, vm, nav)
                        SummarySection.LEVELS -> LevelsCard(d, nav)
                        SummarySection.RESULTS -> ResultsCard(d, nav)
                        SummarySection.HISTORY -> HistoryCard(d, nav)
                    }
                }
                item {
                    Text(stringResource(R.string.disclaimer_short), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp))
                }
            }
        }
    }
}

/** The welcome card, or the next shot card when nothing is planned, has its own "Log shot". */
private fun hasLogShotCard(d: TrackerData): Boolean {
    if (d.shots.isEmpty()) return true
    if (SummarySection.NEXT_SHOT in d.settings.summaryHidden) return false
    val next = d.nextShot(System.currentTimeMillis()) ?: return false
    return d.shots.none { it.id == next.plannedShotId }
}

@Composable
private fun TodayCard(d: TrackerData, vm: MainViewModel, nav: Nav) {
    val fmt = rememberFmt()
    val today = LocalDate.now()
    val rec = d.recordsByDate[today.toString()]
    val effects = d.effectsByDate[today.toString()].orEmpty()
    SectionCard(stringResource(R.string.summary_today), onClick = { nav.go(Routes.day(today)) }) {
        if (rec?.weightKg != null) {
            Text(stringResource(R.string.summary_today_weight, fmt.weight(rec.weightKg, d.settings.weightUnit)),
                style = MaterialTheme.typography.bodyLarge)
        } else {
            var kg by remember { mutableStateOf<Double?>(null) }
            var invalid by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeightInput(kg, d.settings.weightUnit, { kg = it }, Modifier.weight(1f), label = stringResource(R.string.field_weight_today),
                    onInvalidChange = { invalid = it })
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = { kg?.let { vm.saveWeight(today, it) } }, enabled = kg != null && !invalid) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (effects.isEmpty()) stringResource(R.string.summary_today_no_effects)
            else effects.joinToString(" · ") { "${it.name} ${it.severity}/10" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { nav.go(Routes.day(today)) }) { Text(stringResource(R.string.summary_open_today)) }
    }
}

@Composable
private fun NextShotCard(d: TrackerData, vm: MainViewModel, nav: Nav) {
    val fmt = rememberFmt()
    val haptics = LocalHapticFeedback.current
    val now = System.currentTimeMillis()
    val next = d.nextShot(now) ?: return
    val planned = next.plannedShotId?.let { id -> d.shots.firstOrNull { it.id == id } }
    val color = when (next.state) {
        DueState.PAST_DUE -> MaterialTheme.colorScheme.error
        DueState.SHOT_DAY -> MaterialTheme.colorScheme.primary
        DueState.UPCOMING -> MaterialTheme.colorScheme.onSurface
    }
    SectionCard(null) {
        Text(fmt.dueHeadline(next), style = MaterialTheme.typography.headlineSmall, color = color)
        Text(fmt.dueDetail(next, now), style = MaterialTheme.typography.bodyLarge)
        if (planned != null) {
            Text(stringResource(R.string.summary_planned_dose, planned.medicationName, fmt.dose(planned.dosageStrengthMg)),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (planned != null) {
                Button(onClick = {
                    if (d.settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    vm.markTaken(planned.id)
                }) { Text(stringResource(R.string.action_mark_taken)) }
                OutlinedButton(onClick = { nav.go(Routes.editShot(planned.id)) }) { Text(stringResource(R.string.action_edit)) }
            } else {
                Button(onClick = { nav.go(Routes.newShot()) }) { Text(stringResource(R.string.action_log_shot)) }
                OutlinedButton(onClick = { nav.go(Routes.newShot(planned = true)) }) { Text(stringResource(R.string.summary_plan_shot)) }
            }
        }
    }
}

@Composable
private fun LevelsCard(d: TrackerData, nav: Nav) {
    if (d.taken.isEmpty()) return
    val fmt = rememberFmt()
    val now = System.currentTimeMillis()
    val typeId = d.defaultTypeId
    val summary = d.engine.summary(d.events(typeId), now)
    val color = MaterialTheme.colorScheme.primary.toArgb()
    val mgUnit = stringResource(R.string.unit_mg)
    val spec = remember(d, typeId, color) {
        LevelCharts.spec(d, typeId, now - 28 * 86_400_000L, now + 7 * 86_400_000L, now, color,
            formatX = { fmt.shortDate(fmt.localDate(it)) }, formatY = { fmt.number(it, 1) }, maxPoints = 240,
            yUnit = mgUnit)
    }
    SectionCard(stringResource(R.string.summary_levels), onClick = { nav.go(Routes.LEVELS) }) {
        // The label sits under the figure rather than beside it. Alongside, a name as long as
        // "Tirzepatide, estimated now" broke across two lines mid-phrase on a 1080px screen and
        // ran under the floating action button; stacked, it reads as one line at any width.
        // Stated as a share of where this regimen settles, not in milligrams. In mg the figure
        // shares a unit with the dose, and a clinician traced the consequence: "11 mg on board,
        // 10 mg dose, so I already have more than a dose in me and I will skip this week." The
        // milligrams stay below, labelled as an amount and marked as not comparable to a dose.
        Text(fmt.levelShare(summary.currentMg, d.steadyStateMgFor(typeId)) ?: fmt.levelApprox(summary.currentMg),
            style = MaterialTheme.typography.displaySmall, maxLines = 1)
        Text(stringResource(R.string.levels_estimated_now, d.typesById[typeId]?.name.orEmpty()),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        // Whether the figure is ordinary, said in words. A percentage carries an implicit
        // threshold at 100%, and on a weekly drug the level is above that for about half of every
        // interval -- so the headline reads as "too high" by construction, on the days the user is
        // deciding about the next dose. A reviewer reading this screen as a patient said 107%
        // would make her delay her shot. The number cannot be made to stop implying a threshold,
        // so the screen states outright that this one is normal.
        if (d.levelIsOrdinary(typeId, summary.currentMg) == true) {
            // Given its own weight and the full text colour. It is the only line on the card a
            // reader can act on, and set in the same muted body style as the caveats beneath it
            // the whole block read as one undifferentiated paragraph -- so the answer to "is this
            // number a problem?" was buried in the explanation of why the number is uncertain.
            Spacer(Modifier.height(2.dp))
            Text(stringResource(R.string.levels_ordinary), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
        }
        // The caveat belongs beside the figure, not under the chart. A clinical reviewer found the
        // number travelled without it: the general disclaimer sat below the fold, so the largest
        // text on the home screen read as a blood measurement.
        LevelCaveat(summary.currentMg, d.steadyStateMgFor(typeId), fmt)
        Spacer(Modifier.height(4.dp))
        ChartView(spec, stringResource(R.string.levels_chart_description, fmt.levelApprox(summary.currentMg)), height = 140.dp,
            describe = { x, y -> fmt.dateTime(x) + " · " + fmt.levelApprox(y) })
        Spacer(Modifier.height(6.dp))
        // What the dashed segment assumes. It only carries shots the user has actually planned,
        // so with a merely predicted next shot the line runs downhill through a date the card
        // above it announces as the next shot -- which reads as the app contradicting itself
        // rather than as the two answering different questions.
        Text(stringResource(R.string.levels_dashed_note), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        // The page prints the general disclaimer once as its footer. Repeating it inside this
        // card put the same sentence on screen twice, about a thousand pixels apart, which makes
        // a line people are meant to read once into something the eye learns to skip.
    }
}

@Composable
private fun ResultsCard(d: TrackerData, nav: Nav) {
    val fmt = rememberFmt()
    val s = d.settings
    val start = s.weightStartKg?.let { kg ->
        s.weightStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { app.jections.domain.WeightPoint(it, kg) }
    }
    val m = Results.weightMetrics(d.weightsUpTo(LocalDate.now()), start, s.goalWeightKg, s.heightInches)
    SectionCard(stringResource(R.string.summary_results), onClick = { nav.tab(Routes.RESULTS) }) {
        if (m == null) {
            Text(stringResource(R.string.summary_results_empty), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SectionCard
        }
        Row {
            Column(Modifier.weight(1f)) {
                Text(fmt.weight(m.currentKg, s.weightUnit), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(stringResource(R.string.results_current), style = MaterialTheme.typography.bodySmall)
            }
            Column(Modifier.weight(1f)) {
                Text(fmt.weightChange(m.changeKg, s.weightUnit), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(stringResource(R.string.results_total_change_all), style = MaterialTheme.typography.bodySmall)
            }
        }
        m.goalProgress?.let { p ->
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(progress = { p.toFloat() }, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.results_goal_progress, fmt.percent(p * 100), fmt.weight(m.goalKg!!, s.weightUnit)),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun HistoryCard(d: TrackerData, nav: Nav) {
    if (d.shots.isEmpty()) return
    SectionCard(stringResource(R.string.summary_history), trailing = {
        TextButton(onClick = { nav.tab(Routes.SHOTS) }) { Text(stringResource(R.string.action_view_all)) }
    }) {
        d.shots.sortedByDescending { it.occurredAtEpochMs }.take(3).forEach { shot ->
            ShotRow(shot, d, onClick = { nav.go(Routes.editShot(shot.id)) })
        }
    }
}
