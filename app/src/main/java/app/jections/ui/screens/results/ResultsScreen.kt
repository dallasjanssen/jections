package app.jections.ui.screens.results

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.R
import app.jections.core.LevelCharts
import app.jections.core.TrackerData
import app.jections.data.ResultsChart
import app.jections.data.ResultsMetric
import app.jections.domain.GroupStats
import app.jections.domain.MaintenanceMode
import app.jections.domain.Results
import app.jections.domain.Units
import app.jections.domain.WeightPoint
import app.jections.ui.Fmt
import app.jections.ui.MainViewModel
import app.jections.ui.chart.ChartBand
import app.jections.ui.chart.ChartPoint
import app.jections.ui.chart.ChartSeries
import app.jections.ui.chart.ChartSpec
import app.jections.ui.components.ChartView
import app.jections.ui.components.LevelCaveat
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.EmptyState
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.InfoNote
import app.jections.ui.components.SectionCard
import app.jections.ui.components.SegmentedSelector
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
import app.jections.ui.parseColor
import app.jections.ui.rememberFmt
import java.time.LocalDate
import java.time.ZoneId

enum class Period(@param:StringRes val labelRes: Int, val months: Long?) {
    M1(R.string.period_1m, 1), M3(R.string.period_3m, 3), M6(R.string.period_6m, 6), ALL(R.string.period_all, null);

    /** Window start; ALL starts at the first record (or a month ago when there is none). */
    fun startMs(d: TrackerData, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long = when (months) {
        null -> minOf(
            d.shots.minOfOrNull { it.occurredAtEpochMs } ?: nowMs,
            d.weights.minOfOrNull { Results.noonMs(it.date, zone) } ?: nowMs,
        ).let { minOf(it, nowMs - 7 * 86_400_000L) }
        else -> java.time.Instant.ofEpochMilli(nowMs).atZone(zone).minusMonths(months).toInstant().toEpochMilli()
    }

    fun startDate(d: TrackerData, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        java.time.Instant.ofEpochMilli(startMs(d, nowMs, zone)).atZone(zone).toLocalDate()
}

/**
 * X position for a day-dated value: local noon, held inside the window. Today's noon is after "now"
 * all morning (and the first day's noon can precede the window), and a point outside the window is
 * left out of the Y axis range, which drew a lone weigh-in against a meaningless 0 to 1 axis.
 */
internal fun dayX(date: LocalDate, zone: ZoneId, startMs: Long, endMs: Long): Long =
    Results.noonMs(date, zone).coerceIn(startMs, maxOf(startMs, endMs))

@Composable
fun ResultsScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var periodName by rememberSaveable { mutableStateOf(Period.M3.name) }
    val period = Period.valueOf(periodName)

    ScreenScaffold(
        title = stringResource(R.string.nav_results),
        onBack = null,
        actions = {
            IconButton(onClick = { nav.go(Routes.RESULTS_SETTINGS) }) { Icon(Icons.Outlined.Tune, stringResource(R.string.results_settings)) }
        },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        ContentColumn(padding) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text(stringResource(R.string.results_tab_charts)) })
                Tab(tab == 1, { tab = 1 }, text = { Text(stringResource(R.string.results_tab_data)) })
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                SegmentedSelector(Period.entries, period, { stringResource(it.labelRes) }, { periodName = it.name })
                Spacer(Modifier.height(16.dp))
                if (d.weights.isEmpty() && d.taken.isEmpty()) {
                    EmptyState(Icons.Outlined.Insights, stringResource(R.string.results_empty_title), stringResource(R.string.results_empty_body))
                    return@Column
                }
                if (tab == 0) ChartsTab(d, period, nav) else DataTab(d, period)
                Spacer(Modifier.height(80.dp))
            }
        }
    }
}

@Composable
private fun ChartsTab(d: TrackerData, period: Period, nav: Nav) {
    val fmt = rememberFmt()
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    val startMs = period.startMs(d, now)
    val startDate = period.startDate(d, now)
    val s = d.settings
    val hidden = s.hiddenCharts
    val today = LocalDate.now()
    val pastWeights = d.weightsUpTo(today)
    val weightsInPeriod = pastWeights.filter { !it.date.isBefore(startDate) }

    if (ResultsChart.WEIGHT !in hidden) {
        val configuredStart = s.weightStartKg?.let { kg ->
            s.weightStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { WeightPoint(it, kg) }
        }
        // Honour the period selector: measure from the first weigh-in inside the window. The configured
        // start weight only applies when it falls inside the window (e.g. the "All" period).
        val m = Results.weightMetrics(weightsInPeriod, configuredStart?.takeIf { !it.date.isBefore(startDate) }, s.goalWeightKg, s.heightInches)
        SectionCard(stringResource(R.string.results_weight)) {
            if (m == null || weightsInPeriod.isEmpty()) {
                NotEnoughData()
            } else {
                val color = MaterialTheme.colorScheme.primary.toArgb()
                val spec = remember(d, period, color) {
                    ChartSpec(
                        series = listOf(ChartSeries(weightsInPeriod.map { ChartPoint(dayX(it.date, zone, startMs, now), Units.kgTo(s.weightUnit, it.kg)) },
                            color, dots = weightsInPeriod.size < 40)),
                        xStart = startMs, xEnd = now, yMinFloor = null, yUnit = fmt.weightUnitLabel(s.weightUnit),
                        formatX = { fmt.shortDate(fmt.localDate(it)) }, formatY = { fmt.number(it, 1) },
                        markers = if (s.showShotAnnotations) d.taken.filter { it.occurredAtEpochMs >= startMs }
                            .map { app.jections.ui.chart.ChartMarker(it.occurredAtEpochMs, parseColor(it.dosageColorHex).toArgb()) } else emptyList(),
                    )
                }
                // The shape of the line, not just its last value.
                //
                // "Weight over time. Currently 222.6 lb." is what the chart's own neighbours
                // already say; a sighted reader gets the direction, the spread and how much data
                // there is from the picture, and that was the whole of what the description
                // omitted. Where it rose from, where it sits now, and how many weigh-ins drew it.
                ChartView(
                    spec,
                    stringResource(
                        R.string.results_weight_description_full,
                        fmt.weight(m.startKg, s.weightUnit),
                        fmt.weight(m.currentKg, s.weightUnit),
                        fmt.weight(kotlin.math.abs(m.changeKg), s.weightUnit),
                        stringResource(
                            if (m.changeKg <= 0) R.string.results_trend_down else R.string.results_trend_up,
                        ),
                        weightsInPeriod.size,
                    ),
                    describe = { x, y -> fmt.date(fmt.localDate(x)) + " · " + fmt.number(y, 1) + " " + fmt.weightUnitLabel(s.weightUnit) },
                )
                Spacer(Modifier.height(12.dp))
                WeightMetricsGrid(m, d, fmt, period, nav)
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (ResultsChart.LEVELS !in hidden && d.taken.isNotEmpty()) {
        val typeId = d.defaultTypeId
        val color = MaterialTheme.colorScheme.primary.toArgb()
        val summary = remember(d) { d.engine.summary(d.events(typeId), now) }
        val mgUnit = stringResource(R.string.unit_mg)
        val spec = remember(d, period, color, mgUnit) {
            LevelCharts.spec(d, typeId, startMs, now + 7 * 86_400_000L, now, color,
                formatX = { fmt.shortDate(fmt.localDate(it)) }, formatY = { fmt.number(it, 1) }, yUnit = mgUnit)
        }
        SectionCard(stringResource(R.string.summary_levels), trailing = {
            androidx.compose.material3.TextButton(onClick = { nav.go(Routes.LEVELS) }) { Text(stringResource(R.string.results_details)) }
        }) {
            // The share, then the chart, then what the number means. This card used to show the
            // milligram curve alone under a generic disclaimer, so the unit change that was made
            // to stop a level being compared with a dose had simply not reached it.
            val levelType = d.defaultTypeId
            val levelRef = d.steadyStateMgFor(levelType)
            fmt.levelShare(summary.currentMg, levelRef)?.let {
                Text(it, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            }
            ChartView(spec, stringResource(R.string.levels_chart_description, fmt.levelApprox(summary.currentMg)),
                describe = { x, y -> fmt.dateTime(x) + " · " + fmt.levelApprox(y) })
            LevelCaveat(summary.currentMg, levelRef, fmt, full = false)
        }
        Spacer(Modifier.height(12.dp))
    }

    if (ResultsChart.CALORIES !in hidden) {
        val cals = d.records.filter { it.caloriesKcal != null && !LocalDate.parse(it.date).isBefore(startDate) }
        SectionCard(stringResource(R.string.results_calories)) {
            if (cals.size < 2) NotEnoughData() else {
                // Not tertiary: that is the app's reserved "a shot happened" colour, used for the
                // shot ticks on the chart directly above this one and for every shot mark on the
                // calendar. Drawing the whole calories series in it put two meanings on one hue,
                // on one screen, with the legend for the other meaning a card away.
                val color = MaterialTheme.colorScheme.secondary.toArgb()
                val kcalUnit = stringResource(R.string.unit_kcal)
                val spec = remember(d, period, color, kcalUnit) {
                    ChartSpec(
                        series = listOf(ChartSeries(cals.map { ChartPoint(dayX(LocalDate.parse(it.date), zone, startMs, now), it.caloriesKcal!!) }, color, dots = cals.size < 40)),
                        // Not zero-based. Intake sits in a narrow band well above zero, so a
                        // 0-based axis spent most of its height on empty space and drew real
                        // day-to-day variation as a flat line.
                        xStart = startMs, xEnd = now, yMinFloor = null, yUnit = kcalUnit,
                        formatX = { fmt.shortDate(fmt.localDate(it)) }, formatY = { fmt.number(it, 0) },
                    )
                }
                val avg = cals.mapNotNull { it.caloriesKcal }.average()
                Text(stringResource(R.string.results_calories_avg, fmt.kcal(avg)), style = MaterialTheme.typography.bodyLarge)
                ChartView(spec, stringResource(R.string.results_calories_avg, fmt.kcal(avg)),
                    describe = { x, y -> fmt.date(fmt.localDate(x)) + " · " + fmt.kcal(y) })
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (ResultsChart.SIDE_EFFECTS !in hidden) {
        val days = d.dayEffects.filter { !it.date.isBefore(startDate) }
        SectionCard(stringResource(R.string.results_side_effects)) {
            val avgs = Results.sideEffectAverages(days)
            if (avgs.isEmpty()) NotEnoughData() else {
                // What the number is and what it is averaged over. The same statistic carries
                // this sentence on the side-effects settings screen and was bare here, so the
                // one place it is ranked and compared was the one place its denominator was not
                // given. "3.5/10" off two logged days reads as a measurement without it.
                Text(stringResource(R.string.side_effects_results_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                avgs.forEach { a ->
                    val sev = a.mean
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.bodyMedium)
                            // The denominator, per row. The sentence above gives what the mean is
                            // taken over; only this gives how much is behind each one, and without
                            // it a one-day 5/10 outranks a forty-day 4/10 in a sorted list.
                            Text(
                                pluralStringResource(R.plurals.side_effects_days_logged, a.days, a.days),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (sev / 10).toFloat() },
                            modifier = Modifier.width(120.dp),
                            // Material 1.3 draws a filled dot at the end of the track by default.
                            // On a static bar three screens from two real sliders it reads as a
                            // draggable thumb on a control that does nothing.
                            drawStopIndicator = {},
                        )
                        Spacer(Modifier.width(8.dp))
                        // With its scale. A bare "5" beside a bar was read as a count of days by
                        // two reviewers, which is the other thing a number on this card could be.
                        // Fixed width, end-aligned: the value column used to size to its content,
                        // so a "3.5/10" row pushed its bar left of a "5/10" row and the bars were
                        // drawn from different origins -- the one thing a comparison list cannot do.
                        Text(fmt.outOfTen(sev), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.width(56.dp), textAlign = TextAlign.End)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (ResultsChart.MAINTENANCE !in hidden) {
        val mStart = s.maintenanceStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val goal = s.goalWeightKg
        if (mStart != null && goal != null) {
            val stats = Results.maintenance(pastWeights, mStart, goal, s.maintenanceMode, s.maintenanceDeltaKg, today)
            SectionCard(stringResource(R.string.results_maintenance)) {
                if (stats == null) NotEnoughData() else {
                    // This chart does not share the period picker's window: it runs from the
                    // maintenance start date, which is the only span its figures mean anything
                    // over. Stacked under a chart that does follow the picker, with both axes
                    // showing bare dates, two different spans looked like one. Said in words
                    // above the plot, the difference is a fact rather than a trap.
                    Text(stringResource(R.string.results_maintenance_since, fmt.date(mStart)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    val pts = pastWeights.filter { !it.date.isBefore(mStart) }
                    val color = MaterialTheme.colorScheme.primary.toArgb()
                    val spec = remember(d, mStart, color, s.maintenanceColorHex, s.maintenanceMode, s.maintenanceDeltaKg, s.weightUnit) {
                        val xStart = Results.noonMs(mStart, zone)
                        val xEnd = maxOf(now, xStart + 86_400_000L)
                        ChartSpec(
                            series = listOf(ChartSeries(pts.map { ChartPoint(dayX(it.date, zone, xStart, xEnd), Units.kgTo(s.weightUnit, it.kg)) }, color, dots = true)),
                            xStart = xStart, xEnd = xEnd, yMinFloor = null,
                            band = ChartBand(
                                if (stats.lowKg.isFinite()) Units.kgTo(s.weightUnit, stats.lowKg) else Double.NEGATIVE_INFINITY,
                                Units.kgTo(s.weightUnit, stats.highKg),
                                parseColor(s.maintenanceColorHex).copy(alpha = 0.22f).toArgb(),
                            ),
                            formatX = { fmt.shortDate(fmt.localDate(it)) }, formatY = { fmt.number(it, 1) },
                            yUnit = fmt.weightUnitLabel(s.weightUnit),
                        )
                    }
                    ChartView(spec, stringResource(R.string.results_maintenance), describe = { x, y -> fmt.date(fmt.localDate(x)) + " · " + fmt.number(y, 1) })
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.results_maintenance_range,
                        if (s.maintenanceMode == MaintenanceMode.AT_OR_BELOW) stringResource(R.string.maintenance_at_or_below, fmt.weight(stats.highKg, s.weightUnit))
                        else stringResource(R.string.maintenance_plus_minus, fmt.weight(stats.lowKg, s.weightUnit), fmt.weight(stats.highKg, s.weightUnit))))
                    Text(stringResource(R.string.results_maintenance_days, stats.daysInRange, stats.weighInDays, fmt.percent(stats.percentInRange)))
                    Text(pluralStringResource(R.plurals.results_maintenance_duration, stats.durationDays.toInt(), stats.durationDays) +
                        " \u00b7 " + pluralStringResource(R.plurals.results_maintenance_at_goal, stats.daysAtOrBelowGoal, stats.daysAtOrBelowGoal))
                }
            }
            Spacer(Modifier.height(12.dp))
        }

    // The prescriber summary, at the end of the screen that holds the numbers it is made of.
    //
    // It already existed and was reachable only through Settings -> Manage my data -> a PDF
    // icon, three levels down. A clinician and a product reviewer independently said it is the
    // artifact that justifies all the logging, and independently failed to find it. The
    // appointment is the recurring moment this app is for; the export belongs where someone
    // has just finished looking at what they would take to one.
    Spacer(Modifier.height(4.dp))
    OutlinedButton(onClick = { nav.go(Routes.REPORT) }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.results_report_cta))
    }
    Spacer(Modifier.height(12.dp))
    }
}

/** One cell of the weight grid. [onClick] makes the cell a way to supply what the figure needs. */
private data class Metric(val label: String, val value: String, val onClick: (() -> Unit)? = null)

@Composable
private fun WeightMetricsGrid(m: app.jections.domain.WeightMetrics, d: TrackerData, fmt: Fmt, period: Period, nav: Nav) {
    val s = d.settings
    val hidden = s.hiddenMetrics
    val items = buildList {
        add(Metric(stringResource(R.string.results_current), fmt.weight(m.currentKg, s.weightUnit)))
        // Scoped to the selected window, which is not the same figure the summary shows over all
        // time. Both were labelled "Total change", so two screens two taps apart disagreed.
        val changeLabel = if (period == Period.ALL) stringResource(R.string.results_total_change_all)
            else stringResource(R.string.results_total_change_scoped, stringResource(period.labelRes))
        add(Metric(changeLabel, fmt.weightChange(m.changeKg, s.weightUnit)))
        if (ResultsMetric.PERCENT !in hidden) {
            // Scoped the same way as the change above it, and now says so. "Percent of start"
            // over a 3M window meant percent of the window's first weigh-in, not of the weight
            // the user actually started at -- a third of the real figure, under a label that
            // claimed otherwise. The sibling metric was reworded for this and this one was missed.
            val percentLabel = if (period == Period.ALL) stringResource(R.string.results_percent_change)
                else stringResource(R.string.results_percent_change_scoped, stringResource(period.labelRes))
            add(Metric(percentLabel, fmt.percent(m.percentChange)))
        }
        if (ResultsMetric.AVG_PER_WEEK !in hidden) {
            // The last dash on this screen. A rate needs two weights at different times; with
            // fewer, say so.
            add(Metric(stringResource(R.string.results_avg_week),
                m.avgChangePerWeekKg?.let { fmt.weightChange(it, s.weightUnit) }
                    ?: stringResource(R.string.results_none_weights)))
        }
        if (ResultsMetric.BMI !in hidden) {
            // BMI needs a height, and the app cannot infer one. A bare dash said only that
            // something was missing, not what, and gave no way to supply it; the cell now names
            // the gap and opens the screen that fills it.
            if (m.bmi != null) add(Metric(stringResource(R.string.results_bmi), fmt.number(m.bmi, 1)))
            else add(Metric(stringResource(R.string.results_bmi), stringResource(R.string.results_bmi_no_height),
                onClick = { nav.go(Routes.BODY) }))
        }
        if (ResultsMetric.REMAINING !in hidden && m.goalKg != null) {
            // Unsigned. weightChange prints a sign, which is right for a change and wrong for a
            // distance still to cover: "+41.8 lb / To goal" reads as having gained 41.8, the
            // opposite of what it means, on a screen where every other signed figure is a loss.
            add(Metric(
                stringResource(R.string.results_remaining),
                fmt.weight(kotlin.math.abs(m.remainingKg ?: 0.0), s.weightUnit),
            ))
        }
    }
    // The cell width follows the font setting. Fixed at 140dp, a 200% setting left "Total
    // change / 3M" no room and it was cut to "Total change / 3..." -- the window the figure
    // belongs to, gone from the label that exists to name it. Capped so it still tiles in two
    // columns at ordinary sizes.
    // The cap was 1.8 while the largest Android setting is 2.0, so the cell under-provisioned by
    // a tenth at exactly the size it was written for, against maxLines = 1 values.
    val cellWidth = 140.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { metric ->
            Column(
                Modifier.width(cellWidth)
                    .then(if (metric.onClick != null) Modifier.clickable(onClick = metric.onClick) else Modifier)
                    // Read as "222.6 lb, Current" rather than as two stops a swipe apart. A
                    // clickable cell merged already and the rest did not, so one cell in six
                    // behaved unlike its neighbours -- worse than either choice on its own.
                    .semantics(mergeDescendants = true) {},
            ) {
                Text(metric.value, style = MaterialTheme.typography.titleLarge, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    color = if (metric.onClick != null) MaterialTheme.colorScheme.primary else Color.Unspecified)
                Text(metric.label, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    m.goalProgress?.let { p ->
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(progress = { p.toFloat() }, modifier = Modifier.fillMaxWidth())
        // The period is named, because this figure is measured from the window's first weigh-in
        // and not from the user's own starting weight. The same goal read 8% on 1M and 36.7% on
        // All, both of them worded "of the way to 101 kg", with nothing on the line to say which
        // question was being answered -- and the smaller number is the one shown by default.
        Text(
            if (period == Period.ALL) {
                stringResource(R.string.results_goal_progress, fmt.percent(p * 100), fmt.weight(m.goalKg!!, s.weightUnit))
            } else {
                stringResource(
                    R.string.results_goal_progress_period, fmt.percent(p * 100),
                    fmt.weight(m.goalKg!!, s.weightUnit), stringResource(period.labelRes),
                )
            },
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp),
        )
    }
    // Named for what it is. Over a window this is the first weigh-in inside the window, which
    // is only the user's actual start when the window is All.
    Text(stringResource(if (period == Period.ALL) R.string.results_start else R.string.results_start_scoped,
        fmt.weight(m.startKg, s.weightUnit), fmt.date(m.startDate)),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun DataTab(d: TrackerData, period: Period) {
    val fmt = rememberFmt()
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    val startDate = period.startDate(d, now)
    val startMs = period.startMs(d, now)
    val shots = d.takenForStats.filter { it.atEpochMs >= startMs }
    val weights = d.weightsUpTo(LocalDate.now()).filter { !it.date.isBefore(startDate) }
    val effects = d.dayEffects.filter { !it.date.isBefore(startDate) }
    val s = d.settings
    val hidden = s.hiddenCharts

    // These figures are not the Charts tab's figures, and they are not meant to be. A dose's
    // "change while in use" covers only the stretches when that dose was the one being taken;
    // the Charts tab's "total change" covers the whole window, including days before the first
    // shot in it. Over a 3M window the two read 22.6 lb and 24.2 lb -- both right, two
    // different questions -- and under a pill both labelled "3M" that looked like a bug. The
    // columns now say "while in use" and the note says why, rather than quietly presenting one
    // of them as the other.
    InfoNote(stringResource(R.string.results_data_scope))
    Spacer(Modifier.height(12.dp))
    if (ResultsChart.DOSAGE !in hidden) {
        SectionCard(stringResource(R.string.results_dosages)) {
            val stats = remember(d, period) {
                Results.groupStats(shots, weights, effects, now, zone, Results::doseKey,
                    labelOf = { "${it.medicationName} ${fmtMg(it.doseMg)}" })
            }
            if (stats.isEmpty()) NotEnoughData() else StatsTable(stats, d, showSeverity = false, showWeight = true)
        }
        Spacer(Modifier.height(12.dp))
    }
    if (ResultsChart.SITES !in hidden) {
        SectionCard(stringResource(R.string.results_sites)) {
            val noSite = stringResource(R.string.results_no_site)
            val stats = remember(d, period, noSite) {
                Results.groupStats(shots, weights, effects, now, zone,
                    // Keyed on the name once there is one, so shots whose site cannot be named at
                    // all fall into a single group. Keyed on the id, three such shots became three
                    // identical "No site recorded" rows.
                    keyOf = { it.siteName?.let { n -> it.siteId?.toString() ?: n } ?: "unknown" },
                    // Shots logged without a site. Shown as a bare dash, this read as a
                    // broken row rather than as a real group of records.
                    labelOf = { it.siteName ?: noSite },
                    colorOf = { it.siteColorHex })
            }
            val doseByKey = shots.groupBy { it.siteId?.toString() ?: it.siteName ?: "unknown" }
                .mapValues { (_, l) -> l.map { it.doseMg }.average() }
            // Pain, not side-effect severity. Grouping systemic side effects by injection site
            // asserted that the quadrant changes how nauseated you are, which is not a mechanism
            // that exists; a specialist nurse's objection was that a reader acting on it drops
            // sites one at a time until the rotation collapses. Pain at the needle really is a
            // property of where the needle went, so that is what this card compares.
            if (stats.isEmpty()) NotEnoughData() else {
                // Three reviewers independently read "Days in use: 7" against "Shots: 1" as a
                // contradiction, because the phrase sounds like a count of days injected there.
                // It is a span, and a span is worth one sentence rather than an argument.
                Text(stringResource(R.string.results_days_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                StatsTable(stats, d, showSeverity = false, showPain = true, showWeight = false, avgDose = doseByKey)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    SectionCard(stringResource(R.string.results_nutrition)) {
        val recs = d.records.filter { !LocalDate.parse(it.date).isBefore(startDate) }
        val cal = recs.mapNotNull { it.caloriesKcal }
        val pro = recs.mapNotNull { it.proteinG }
        val carb = recs.mapNotNull { it.carbsG }
        val fatG = recs.mapNotNull { it.fatG }
        val fib = recs.mapNotNull { it.fiberG }
        val wat = recs.mapNotNull { it.waterMl }
        if (cal.isEmpty() && pro.isEmpty() && carb.isEmpty() && fatG.isEmpty() && fib.isEmpty() && wat.isEmpty()) NotEnoughData() else {
            if (cal.isNotEmpty()) Text(stringResource(R.string.results_calories_avg, fmt.kcal(cal.average())))
            if (pro.isNotEmpty()) Text(stringResource(R.string.results_protein_avg, fmt.grams(pro.average())))
            if (carb.isNotEmpty()) Text(stringResource(R.string.results_carbs_avg, fmt.grams(carb.average())))
            if (fatG.isNotEmpty()) Text(stringResource(R.string.results_fat_avg, fmt.grams(fatG.average())))
            if (fib.isNotEmpty()) Text(stringResource(R.string.results_fiber_avg, fmt.grams(fib.average())))
            if (wat.isNotEmpty()) Text(stringResource(R.string.results_water_avg, fmt.fluid(wat.average(), s.fluidUnit)))
        }
    }
}

private fun fmtMg(v: Double) = String.format(java.util.Locale.ROOT, "%.3f", v).trimEnd('0').trimEnd('.') + " mg"

@Composable
private fun StatsTable(stats: List<GroupStats>, d: TrackerData, showSeverity: Boolean, showWeight: Boolean,
                       showPain: Boolean = false, avgDose: Map<String, Double>? = null) {
    val fmt = rememberFmt()
    val unit = d.settings.weightUnit
    // One block per group rather than a table. The table was 810dp wide on a 384dp screen, so it
    // scrolled sideways: the header row disappeared and the last column was cut mid-value ("10 m"),
    // leaving columns of unlabelled numbers. Stacked, every value keeps its own label at any width
    // and at any font scale.
    Column {
        stats.forEach { g ->
            // Every absent figure says what is absent. A bare em-dash was used for all of them,
            // and reviewers read it three ways -- a broken row, a zero, and a value of "minus" --
            // which is three more than it was meant to say. "No weights" and "None logged" are
            // facts about the record; a dash is a fact about the renderer.
            val noWeights = stringResource(R.string.results_none_weights)
            val cells = buildList {
                add(Cell(stringResource(R.string.results_col_shots), g.shots.toString()))
                add(Cell(stringResource(R.string.results_col_days), fmt.number(g.daysActive, 1)))
                if (avgDose != null) {
                    add(cellOrNote(stringResource(R.string.results_col_avg_dose),
                        avgDose[g.key]?.let { fmt.dose(it) }, stringResource(R.string.results_none_doses)))
                }
                if (showWeight) {
                    add(cellOrNote(stringResource(R.string.results_col_per_week),
                        g.avgChangePerWeekKg?.let { fmt.weightChange(it, unit) }, noWeights))
                    add(cellOrNote(stringResource(R.string.results_col_total),
                        g.totalChangeKg?.let { fmt.weightChange(it, unit) }, noWeights))
                    add(cellOrNote(stringResource(R.string.results_col_percent),
                        g.percentChange?.let { fmt.percent(it) }, noWeights))
                }
                if (showSeverity) {
                    // Scored out of ten, and said so. A bare "5" was read as a count of days by
                    // two reviewers, which is the other thing a number on this card could mean.
                    add(cellOrNote(stringResource(R.string.results_col_severity),
                        g.avgSideEffectSeverity?.let { fmt.outOfTen(it) },
                        stringResource(R.string.results_none_logged)))
                }
                if (showPain) {
                    add(cellOrNote(stringResource(R.string.results_col_pain),
                        g.avgPain?.let { fmt.outOfTen(it) },
                        stringResource(R.string.results_none_logged)))
                }
            }
            Row(Modifier.padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                app.jections.ui.components.ColorDot(g.colorHex)
                Spacer(Modifier.width(8.dp))
                Text(g.label, style = MaterialTheme.typography.titleMedium)
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cells.forEach { cell ->
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Text(cell.label, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        // A note is set in the label's weight and colour, so a row of figures is
                        // still scannable as figures and the gaps do not pose as data.
                        if (cell.isNote) {
                            Text(cell.value, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text(cell.value, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            if (showSeverity && g.sideEffectCounts.isNotEmpty()) {
                Text(g.sideEffectCounts.entries.sortedByDescending { it.value }.joinToString(" · ") { "${it.key} ×${it.value}" },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
            }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider()
        }
    }
}

/**
 * One figure of a group's block. [isNote] marks a gap named in words rather than a value, so the
 * two can be told apart by eye without reading them.
 */
private data class Cell(val label: String, val value: String, val isNote: Boolean = false)

private fun cellOrNote(label: String, value: String?, note: String) =
    if (value != null) Cell(label, value) else Cell(label, note, isNote = true)

@Composable
private fun NotEnoughData() {
    Text(stringResource(R.string.results_not_enough), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
