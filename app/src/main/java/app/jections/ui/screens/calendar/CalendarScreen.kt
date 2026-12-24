package app.jections.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.R
import app.jections.core.LevelCharts
import app.jections.core.TrackerData
import app.jections.ui.MainViewModel
import app.jections.ui.components.ChartView
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionCard
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
import app.jections.ui.parseColor
import app.jections.ui.rememberFmt
import app.jections.ui.screens.shots.ShotRow
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

@Composable
fun CalendarScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var selectedText by rememberSaveable { mutableStateOf(today.toString()) }
    val month = YearMonth.parse(monthText)
    val selected = LocalDate.parse(selectedText)
    val fmt = rememberFmt()

    ScreenScaffold(
        title = stringResource(R.string.nav_calendar),
        onBack = null,
        actions = {
            IconButton(onClick = { monthText = YearMonth.from(today).toString(); selectedText = today.toString() }) {
                Icon(Icons.Outlined.Today, stringResource(R.string.calendar_today))
            }
        },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { monthText = month.minusMonths(1).toString() }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.calendar_prev))
                    }
                    Text(fmt.monthYear(month.atDay(1)), style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = { monthText = month.plusMonths(1).toString() }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.calendar_next))
                    }
                }
                MonthGrid(month, selected, today, d) { selectedText = it.toString() }
                Spacer(Modifier.height(16.dp))
                DayPanel(selected, d, nav)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, selected: LocalDate, today: LocalDate, d: TrackerData, onSelect: (LocalDate) -> Unit) {
    val firstDow = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val zone = ZoneId.systemDefault()
    val shotsByDate = remember(d) {
        d.shots.groupBy { java.time.Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(zone).toLocalDate() }
    }
    val fmt = rememberFmt()
    Row(Modifier.fillMaxWidth()) {
        (0 until 7).forEach { i ->
            Text(firstDow.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val lead = (month.atDay(1).dayOfWeek.value - firstDow.value + 7) % 7
    val cells = lead + month.lengthOfMonth()
    val rows = (cells + 6) / 7
    for (r in 0 until rows) {
        Row(Modifier.fillMaxWidth()) {
            for (c in 0 until 7) {
                val dayNum = r * 7 + c - lead + 1
                Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                    if (dayNum in 1..month.lengthOfMonth()) {
                        val date = month.atDay(dayNum)
                        val isSel = date == selected
                        val isToday = date == today
                        val shots = shotsByDate[date].orEmpty()
                        val hasRecord = d.recordsByDate[date.toString()] != null
                        val desc = buildString {
                            append(fmt.date(date))
                            if (shots.isNotEmpty()) append(", ").append(stringResource(R.string.calendar_has_shot))
                            if (hasRecord) append(", ").append(stringResource(R.string.calendar_has_record))
                        }
                        Column(
                            Modifier.padding(2.dp).fillMaxWidth().aspectRatio(1f)
                                .background(if (isSel) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                                .then(if (isToday && !isSel) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                                .clickable { onSelect(date) }
                                .semantics { contentDescription = desc; this.selected = isSel },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(dayNum.toString(), style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal)
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(6.dp)) {
                                shots.take(2).forEach { s ->
                                    Box(Modifier.size(6.dp).background(parseColor(s.dosageColorHex).copy(alpha = if (s.wasTaken) 1f else 0.4f), CircleShape))
                                }
                                if (hasRecord) Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.outline, CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayPanel(date: LocalDate, d: TrackerData, nav: Nav) {
    val fmt = rememberFmt()
    val zone = ZoneId.systemDefault()
    val rec = d.recordsByDate[date.toString()]
    val effects = d.effectsByDate[date.toString()].orEmpty()
    val shots = d.shots.filter { java.time.Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(zone).toLocalDate() == date }
    SectionCard(fmt.dayHeader(date)) {
        val u = d.settings
        val lines = listOfNotNull(
            rec?.weightKg?.let { stringResource(R.string.field_weight) + ": " + fmt.weight(it, u.weightUnit) },
            rec?.caloriesKcal?.let { stringResource(R.string.field_calories) + ": " + fmt.kcal(it) },
            rec?.proteinG?.let { stringResource(R.string.field_protein) + ": " + fmt.grams(it) },
            rec?.carbsG?.let { stringResource(R.string.field_carbs) + ": " + fmt.grams(it) },
            rec?.fiberG?.let { stringResource(R.string.field_fiber) + ": " + fmt.grams(it) },
            rec?.waterMl?.let { stringResource(R.string.field_water) + ": " + fmt.fluid(it, u.fluidUnit) },
        )
        if (lines.isEmpty() && effects.isEmpty() && rec?.notes.isNullOrBlank() && shots.isEmpty()) {
            Text(stringResource(R.string.calendar_empty_day), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
        if (effects.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(effects.joinToString(" · ") { "${it.name} ${it.severity}/10" }, style = MaterialTheme.typography.bodyMedium)
        }
        rec?.notes?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(4.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        shots.forEach { s -> ShotRow(s, d, onClick = { nav.go(Routes.editShot(s.id)) }) }

        if (d.taken.isNotEmpty()) {
            val typeId = d.defaultTypeId
            val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val now = System.currentTimeMillis()
            if (start <= now && d.taken.first().occurredAtEpochMs < end) {
                val color = MaterialTheme.colorScheme.primary.toArgb()
                val spec = remember(d, date, color) {
                    LevelCharts.spec(d, typeId, start, end, now, color, formatX = { fmt.time(it) }, formatY = { fmt.number(it, 1) }, maxPoints = 96)
                }
                val noon = d.engine.levelAt(d.events(typeId), minOf(now, start + 12 * 3_600_000L))
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.calendar_level, fmt.level(noon)), style = MaterialTheme.typography.bodyMedium)
                ChartView(spec, stringResource(R.string.levels_chart_description, fmt.level(noon)), height = 110.dp,
                    describe = { x, y -> fmt.time(x) + " · " + fmt.level(y) })
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { nav.go(Routes.day(date)) }) {
                Text(stringResource(if (rec == null) R.string.calendar_add_entry else R.string.calendar_edit_entry))
            }
            if (!date.isAfter(LocalDate.now())) OutlinedButton(onClick = { nav.go(Routes.newShot(date = date)) }) { Text(stringResource(R.string.action_log_shot)) }
        }
    }
    Spacer(Modifier.width(0.dp))
}
