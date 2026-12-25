package app.jections.ui.screens.levels

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.ui.components.SelectableChip
import app.jections.R
import app.jections.core.LevelCharts
import app.jections.ui.MainViewModel
import app.jections.ui.components.ChartView
import app.jections.ui.components.LevelCaveat
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.EmptyState
import app.jections.ui.components.InfoNote
import app.jections.ui.components.PkSummaryText
import app.jections.ui.components.ScreenScaffold
import app.jections.domain.pk.TwoCompartmentCurve
import app.jections.ui.components.SectionCard
import app.jections.ui.components.SegmentedSelector
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
import app.jections.ui.rememberFmt
import app.jections.ui.screens.results.Period

@Composable
fun LevelsScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    val context = LocalContext.current
    var periodName by rememberSaveable { mutableStateOf(Period.M1.name) }
    var typeId by rememberSaveable { mutableStateOf<String?>(null) }
    val period = Period.valueOf(periodName)

    ScreenScaffold(stringResource(R.string.levels_title), onBack = nav::back) { padding ->
        val d = data ?: return@ScreenScaffold
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (d.taken.isEmpty()) {
                    EmptyState(Icons.Outlined.Timeline, stringResource(R.string.levels_empty_title), stringResource(R.string.levels_empty_body),
                        actionLabel = stringResource(R.string.action_log_shot), onAction = { nav.go(Routes.newShot()) })
                    return@Column
                }
                val selectedType = typeId?.takeIf { it in d.chartableTypeIds } ?: d.defaultTypeId
                val type = d.typesById[selectedType]
                val now = System.currentTimeMillis()
                val startMs = period.startMs(d, now)
                val endMs = now + 7 * 86_400_000L
                val summary = remember(d, selectedType) { d.engine.summary(d.events(selectedType), now) }
                val color = MaterialTheme.colorScheme.primary.toArgb()
                val mgUnit = stringResource(R.string.unit_mg)
                val spec = remember(d, selectedType, period, color) {
                    LevelCharts.spec(d, selectedType, startMs, endMs, now, color,
                        formatX = { fmt.shortDate(fmt.localDate(it)) }, formatY = { fmt.number(it, 1) }, yUnit = mgUnit)
                }

                SegmentedSelector(Period.entries, period, { stringResource(it.labelRes) }, { periodName = it.name })
                if (d.chartableTypeIds.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        d.chartableTypeIds.forEach { id ->
                            SelectableChip(selected = id == selectedType, onClick = { typeId = id },
                                label = { Text(d.typesById[id]?.name.orEmpty()) })
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))

                SectionCard(null) {
                    // Stacked, not two half-width columns. The columns were sized for "≈11 mg";
                    // "≈107% of usual" does not fit half of a 384dp screen at this type size and
                    // was not clipped, so the two figures ran straight into each other and the
                    // card read "≈107% of usual≈116% of usual". This screen sits behind a
                    // Details button, so no review screenshot had ever covered it.
                    Column {
                        // A share of where this regimen settles, not milligrams. See
                        // Fmt.levelShare for why the unit was changed.
                        Text(fmt.levelShare(summary.currentMg, d.steadyStateMgFor(selectedType)) ?: fmt.levelApprox(summary.currentMg),
                            style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                        Text(stringResource(R.string.levels_current), style = MaterialTheme.typography.bodySmall)
                        summary.peakMg?.let { peak ->
                            Spacer(Modifier.height(12.dp))
                            Text(fmt.levelShare(peak, d.steadyStateMgFor(selectedType)) ?: fmt.levelApprox(peak),
                                style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                            Text(
                                summary.peakAtEpochMs?.let {
                                    stringResource(if (it > now) R.string.levels_peak_future else R.string.levels_peak_past, fmt.dateTimeKeepingTime(it))
                                } ?: stringResource(R.string.levels_peak),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (d.levelIsOrdinary(selectedType, summary.currentMg) == true) {
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.levels_ordinary), style = MaterialTheme.typography.titleSmall)
                    }
                    // Next to the figures, where the number is read. The fuller explanation is
                    // still below, but a reviewer found a user could take the headline and leave
                    // before reaching it.
                    Spacer(Modifier.height(6.dp))
                    LevelCaveat(summary.currentMg, d.steadyStateMgFor(selectedType), fmt)
                    Spacer(Modifier.height(12.dp))
                    ChartView(spec, stringResource(R.string.levels_chart_description, fmt.levelApprox(summary.currentMg)), height = 230.dp,
                        describe = { x, y -> fmt.dateTime(x) + " · " + fmt.levelApprox(y) })
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.levels_dashed_note), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Spacer(Modifier.height(12.dp))
                SectionCard(stringResource(R.string.levels_how_title)) {
                    Text(stringResource(R.string.levels_how_body), style = MaterialTheme.typography.bodyMedium)
                    type?.let { t ->
                        val curve = d.engine.curveFor(t.id)
                        Spacer(Modifier.height(12.dp))
                        // Which model backs this type, and what it implies, stated plainly.
                        Text(
                            stringResource(
                                if (curve is TwoCompartmentCurve) R.string.levels_model_poppk
                                else R.string.levels_model_label,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(
                                if (curve is TwoCompartmentCurve) R.string.levels_model_poppk_body
                                else R.string.levels_model_label_body,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        // Shared with the medication editor, so the two screens cannot drift apart.
                        PkSummaryText(t, d.latestWeightKg, fmt)
                        if (curve is TwoCompartmentCurve) {
                            Spacer(Modifier.height(8.dp))
                            val wu = d.settings.weightUnit
                            val reference = fmt.weight(curve.profile.popPk!!.referenceWeightKg, wu)
                            Text(
                                d.latestWeightKg?.let {
                                    stringResource(R.string.levels_scaled_to_weight, fmt.weight(it, wu), reference)
                                } ?: stringResource(R.string.levels_scaled_reference, reference),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (t.note.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(t.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.levels_source, t.publicationTitle), style = MaterialTheme.typography.bodySmall)
                        if (t.publicationUrl.isNotBlank()) {
                            TextButton(onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, t.publicationUrl.toUri())) }
                            }) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, null)
                                Spacer(Modifier.height(0.dp))
                                Text(" " + stringResource(R.string.action_open_source))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                InfoNote(stringResource(R.string.disclaimer_long))
                Spacer(Modifier.height(8.dp))
                SectionCard(stringResource(R.string.levels_trouble_title)) {
                    Text(stringResource(R.string.levels_trouble_body), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { nav.go(Routes.RECORDS) }) { Text(stringResource(R.string.levels_trouble_action)) }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    Spacer(Modifier.height(0.dp))
}
