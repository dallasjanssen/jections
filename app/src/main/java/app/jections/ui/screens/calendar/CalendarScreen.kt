package app.jections.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.R
import app.jections.core.LevelCharts
import app.jections.core.TrackerData
import app.jections.ui.MainViewModel
import app.jections.ui.components.ChartView
import app.jections.ui.components.LevelCaveat
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionCard
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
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
    // The predicted next shot, which is not a stored shot and so was in no group above. The
    // summary announced "Next shot, Dec 28" and the calendar's own key offered a Planned mark,
    // but the day itself carried nothing: three reviewers went looking for it and found the
    // legend describing a mark that appeared nowhere in the month.
    val predictedDate = remember(d) {
        d.nextShot(System.currentTimeMillis())?.dueAtEpochMs
            ?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            ?.takeIf { pd -> shotsByDate[pd].orEmpty().none { !it.wasTaken } }
    }
    // Which marks this month actually shows. The key used to be a fixed list of three, so it
    // explained a "Planned" mark in months that had none -- the complaint that put the predicted
    // mark on the grid in the first place. A key is only useful for what is in front of the
    // reader, and listing a fourth mark unconditionally would make that worse, not better.
    val inMonth = { date: LocalDate -> YearMonth.from(date) == month }
    val monthShots = remember(d, month) { shotsByDate.filterKeys(inMonth).values.flatten() }
    val keyTaken = monthShots.any { it.wasTaken }
    val keyPlanned = monthShots.any { !it.wasTaken }
    val keyPredicted = predictedDate?.let(inMonth) == true
    val keyEntry = remember(d, month) {
        d.recordsByDate.keys.any { runCatching { inMonth(LocalDate.parse(it)) }.getOrDefault(false) }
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
                        val isPredicted = date == predictedDate
                        val hasRecord = d.recordsByDate[date.toString()] != null
                        val desc = buildString {
                            append(fmt.date(date))
                            if (shots.isNotEmpty()) append(", ").append(stringResource(R.string.calendar_has_shot))
                            if (isPredicted) append(", ").append(stringResource(R.string.calendar_key_predicted))
                            if (hasRecord) append(", ").append(stringResource(R.string.calendar_has_record))
                        }
                        Column(
                            Modifier.padding(2.dp).fillMaxWidth().aspectRatio(1f)
                                .background(if (isSel) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                                // Selected and today both carry a ring. The selected disc was a
                                // pale fill at about 1.15:1 against the page, which is a third of
                                // what a state indicator needs; the ring is the primary colour at
                                // roughly 5:1 and is what makes the state perceivable.
                                .then(when {
                                    isSel -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                    isToday -> Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    else -> Modifier
                                })
                                .clickable { onSelect(date) }
                                .semantics { contentDescription = desc; this.selected = isSel },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(dayNum.toString(), style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal)
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.height(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                shots.take(2).forEach { s ->
                                    ShotTick(if (s.wasTaken) ShotMark.TAKEN else ShotMark.PLANNED)
                                }
                                if (isPredicted) ShotTick(ShotMark.PREDICTED)
                                if (hasRecord) EntryDot()
                            }
                        }
                    }
                }
            }
        }
    }
    CalendarKey(keyTaken, keyPlanned, keyPredicted, keyEntry)
}

/**
 * A shot: an upright bar in the colour the charts reserve for shot markers, so that the mark for
 * "a shot happened" is the same mark everywhere in the app. A bar rather than a dot because the
 * grid's other mark is a dot, and the two were previously told apart by hue alone -- grey against
 * purple, with nothing to read them by (WCAG 1.4.1). The dose is not in the colour here; it is in
 * the day panel below, which names the medication and the strength.
 */
/**
 * What a mark on a day actually is. A shot the user entered as planned and a date the app merely
 * worked out from the schedule are not the same claim, and drawing both as "Planned" made the app
 * contradict itself: the calendar ringed a day as planned while the level chart's own caption said
 * a predicted next shot is never assumed, and the dashed line duly ran straight through that day
 * with no dose in it. A reader comparing the two screens can only conclude the forecast is broken.
 */
private enum class ShotMark { TAKEN, PLANNED, PREDICTED }

@Composable
private fun ShotTick(mark: ShotMark) {
    // Taken is a solid bar; planned is the same bar broken in two. The two used to be one bar in
    // two tints, which is colour alone again (WCAG 1.4.1) with the added problem that the faded
    // one measured about 1.5:1 against the light theme's surface -- under the 3:1 a non-text mark
    // needs, so on a bright phone outdoors "planned" was not reliably there at all. Both are now
    // drawn at full strength and told apart by whether the bar is whole, which survives being
    // small, being greyscale, and being looked at by someone who cannot separate the two hues.
    val colour = MaterialTheme.colorScheme.tertiary
    when (mark) {
        // A ring, not a bar with a gap in it. The broken bar was 3dp wide with a 1dp gap, which
        // an accessibility specialist measured and called not a reliable distinction -- at that
        // size the gap is a pixel or two and disappears into antialiasing. Filled against hollow
        // survives any size, greyscale, and a screen in sunlight.
        ShotMark.TAKEN -> Box(Modifier.width(4.dp).height(8.dp).background(colour, RoundedCornerShape(2.dp)))
        ShotMark.PLANNED -> Box(Modifier.size(8.dp).border(1.5.dp, colour, CircleShape))
        // Predicted is the faintest of the three and the only one in the muted outline colour:
        // it is the app's guess, not the user's entry, and it should not compete with either.
        ShotMark.PREDICTED -> Box(
            Modifier.size(7.dp).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
        )
    }
}

/** A day with weight, food, notes or side effects recorded against it. */
@Composable
private fun EntryDot() {
    // onSurfaceVariant rather than outline: this is the most frequent mark on the grid and the
    // only one of the three carrying information with no shape to fall back on, and at outline it
    // measured under the 3:1 a non-text mark needs against the light theme's page.
    Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
}

/**
 * A key for the marks in the grid. Without one they were simply unexplained: the shapes now carry
 * the distinction, but a shape still has to be told what it means once. It wraps, so it survives a
 * large system font setting.
 */
@Composable
private fun CalendarKey(taken: Boolean, planned: Boolean, predicted: Boolean, entry: Boolean) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (taken) KeyItem(stringResource(R.string.calendar_key_shot)) { ShotTick(ShotMark.TAKEN) }
        if (planned) KeyItem(stringResource(R.string.calendar_key_planned)) { ShotTick(ShotMark.PLANNED) }
        if (predicted) KeyItem(stringResource(R.string.calendar_key_predicted)) { ShotTick(ShotMark.PREDICTED) }
        if (entry) KeyItem(stringResource(R.string.calendar_key_entry)) { EntryDot() }
    }
}

@Composable
private fun KeyItem(label: String, mark: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // The swatch grows with the system font setting. A 3dp bar beside 24sp text is a
        // key only in name for the reader who raised the font size to see it at all.
        val scale = LocalDensity.current.fontScale.coerceIn(1f, 2f)
        Box(Modifier.width(8.dp * scale), contentAlignment = Alignment.Center) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides Density(
                    density = LocalDensity.current.density * scale,
                    fontScale = LocalDensity.current.fontScale,
                ),
            ) { mark() }
        }
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DayPanel(date: LocalDate, d: TrackerData, nav: Nav) {
    val fmt = rememberFmt()
    val zone = ZoneId.systemDefault()
    val rec = d.recordsByDate[date.toString()]
    val effects = d.effectsByDate[date.toString()].orEmpty()
    val shots = d.shots.filter { java.time.Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(zone).toLocalDate() == date }
    val openDay = { nav.go(Routes.day(date)) }
    SectionCard(
        fmt.dayHeader(date),
        onClick = openDay,
        trailing = { TextButton(onClick = openDay) { Text(stringResource(R.string.calendar_edit_day)) } },
    ) {
        val u = d.settings
        val lines = listOfNotNull(
            rec?.weightKg?.let { stringResource(R.string.field_weight) + ": " + fmt.weight(it, u.weightUnit) },
            rec?.caloriesKcal?.let { stringResource(R.string.field_calories) + ": " + fmt.kcal(it) },
            rec?.proteinG?.let { stringResource(R.string.field_protein) + ": " + fmt.grams(it) },
            rec?.carbsG?.let { stringResource(R.string.field_carbs) + ": " + fmt.grams(it) },
            rec?.fatG?.let { stringResource(R.string.field_fat) + ": " + fmt.grams(it) },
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
                val mgUnit = stringResource(R.string.unit_mg)
                val spec = remember(d, date, color) {
                    LevelCharts.spec(d, typeId, start, end, now, color, formatX = { fmt.time(it) }, formatY = { fmt.number(it, 1) }, maxPoints = 96,
                        yUnit = mgUnit)
                }
                val noon = d.engine.levelAt(d.events(typeId), minOf(now, start + 12 * 3_600_000L))
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.calendar_level,
                    fmt.levelShare(noon, d.steadyStateMgFor(typeId)) ?: fmt.levelApprox(noon)),
                    style = MaterialTheme.typography.bodyMedium)
                ChartView(spec, stringResource(R.string.levels_chart_description, fmt.levelApprox(noon)), height = 110.dp,
                    describe = { x, y -> fmt.time(x) + " · " + fmt.levelApprox(y) })
                // The milligram amount is already in the line above and on the axis, so only the
                // meaning is repeated here, not the figure.
                LevelCaveat(noon, d.steadyStateMgFor(typeId), fmt, showAmount = false, full = false)
            }
        }
        if (!date.isAfter(LocalDate.now())) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { nav.go(Routes.newShot(date = date)) }) { Text(stringResource(R.string.action_log_shot)) }
        }
    }
    Spacer(Modifier.width(0.dp))
}
