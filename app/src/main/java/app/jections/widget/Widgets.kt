package app.jections.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Composable
import androidx.glance.action.Action
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.width
import app.jections.data.db.ShotEntity
import app.jections.domain.WeightTrend
import app.jections.domain.WidgetTier
import java.time.LocalDate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import android.content.Intent
import app.jections.MainActivity
import app.jections.domain.ShotSchedule
import java.time.ZoneId
import app.jections.R
import app.jections.container
import app.jections.core.LevelCharts
import app.jections.core.TrackerData
import app.jections.domain.DueState
import app.jections.ui.Fmt
import app.jections.ui.chart.ChartRenderer
import app.jections.ui.chart.ChartStyle
import kotlinx.coroutines.flow.first

private suspend fun loadData(context: Context): TrackerData = context.container.data.first()

/**
 * Widget 1: the next shot. It says more as it is made bigger -- see [WidgetTier]. The large layout
 * carries the level chart for the medication and period chosen in [LevelWidgetConfigActivity].
 */
class NextShotWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = loadData(context)
        val config = WidgetConfigStore.read(context, id)
        val now = System.currentTimeMillis()
        provideContent {
            GlanceTheme {
                NextShotContent(context, data, config, now)
            }
        }
    }
}

@Composable
private fun NextShotContent(context: Context, data: TrackerData, config: WidgetConfig, now: Long) {
    val fmt = Fmt(context)
    val next = data.nextShot(now)
    val size = LocalSize.current
    val tier = WidgetTier.forSize(size.width.value, size.height.value)
    val planned = next?.plannedShotId?.let { id -> data.shots.firstOrNull { it.id == id } }
    val logShot = actionStartActivity<MainActivity>(
        if (planned == null) actionParametersOf(destinationKey to MainActivity.DEST_LOG_SHOT)
        else actionParametersOf(destinationKey to MainActivity.DEST_LOG_SHOT, openShotKey to planned.id),
    )
    Column(
        GlanceModifier.fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(16.dp).padding(horizontal = 12.dp, vertical = if (tier == WidgetTier.SMALL) 4.dp else 12.dp)
            .clickable(logShot),
        verticalAlignment = if (tier == WidgetTier.LARGE) Alignment.Vertical.Top else Alignment.Vertical.CenterVertically,
    ) {
        if (next == null) {
            Text(context.getString(R.string.widget_no_shots), style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurface))
            Text(context.getString(R.string.action_log_shot), style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.primary))
            return@Column
        }
        val headlineColor = if (next.state == DueState.PAST_DUE) GlanceTheme.colors.error else GlanceTheme.colors.onSurface
        val countdown = if (next.state == DueState.SHOT_DAY) fmt.time(next.dueAtEpochMs) else fmt.relative(next.dueAtEpochMs, now)
        val date = fmt.dayHeaderShort(fmt.localDate(next.dueAtEpochMs))
        Text(fmt.dueHeadline(next), maxLines = 1,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = headlineColor))
        Text(countdown, maxLines = 1,
            style = TextStyle(fontSize = if (tier == WidgetTier.SMALL) 18.sp else 24.sp,
                fontWeight = FontWeight.Bold, color = GlanceTheme.colors.primary))
        if (tier == WidgetTier.SMALL) {
            if (size.height >= 64.dp) {
                Text(date, maxLines = 1, style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
            }
            return@Column
        }
        Text(if (next.state == DueState.SHOT_DAY) date else date + " · " + fmt.time(next.dueAtEpochMs), maxLines = 1,
            style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurfaceVariant))
        doseAndSite(context, data, planned)?.let {
            Text(it, maxLines = 1, style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurface))
        }
        if (tier == WidgetTier.MEDIUM) {
            if (planned != null) {
                Spacer(GlanceModifier.height(6.dp))
                WidgetButton(context.getString(R.string.action_mark_taken), markTaken(planned.id))
            }
            return@Column
        }
        LargeDetails(context, data, config, now, planned, logShot)
    }
}

/** Level chart, weight trend and buttons. Fills whatever the header leaves. */
@Composable
private fun ColumnScope.LargeDetails(
    context: Context, data: TrackerData, config: WidgetConfig, now: Long, planned: ShotEntity?, logShot: Action,
) {
    val fmt = Fmt(context)
    val size = LocalSize.current
    val typeId = config.typeId?.takeIf { it in data.typesById } ?: data.defaultTypeId
    val weight = data.weightsUpTo(LocalDate.now()).lastOrNull()?.takeIf { data.settings.widgetShowWeight }
    Column(
        GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 8.dp)
            .clickable(actionStartActivity<MainActivity>(actionParametersOf(destinationKey to MainActivity.DEST_LEVELS))),
    ) {
        if (data.taken.isNotEmpty()) {
            val level = data.engine.levelAt(data.events(typeId), now)
            Text(
                context.getString(R.string.widget_level_value,
                    fmt.levelShare(level, data.steadyStateMgFor(typeId)) ?: fmt.levelApprox(level)),
                maxLines = 1,
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurface),
            )
            // Header, level line, weight line and buttons take about this much between them.
            val chartHeight = (size.height.value - if (weight == null) 190f else 214f).coerceAtLeast(40f)
            val bmp = renderChart(context, data, typeId, now, config.weeks,
                widthDp = (size.width.value - 24).coerceAtLeast(60f), heightDp = chartHeight, axes = true)
            Image(ImageProvider(bmp), contentDescription = context.getString(R.string.widget_level_label),
                contentScale = ContentScale.FillBounds, modifier = GlanceModifier.fillMaxWidth().height(chartHeight.dp))
        }
    }
    if (weight != null) {
        val unit = data.settings.weightUnit
        val change = WeightTrend.weeklyChangeKg(data.weightsUpTo(LocalDate.now()))
        val value = context.getString(R.string.widget_weight_value, fmt.weight(weight.kg, unit))
        Text(
            if (change == null) value
            else value + " · " + context.getString(R.string.widget_weight_week, fmt.weightChange(change, unit)),
            maxLines = 1,
            style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurface),
        )
        Spacer(GlanceModifier.height(8.dp))
    }
    Row(GlanceModifier.fillMaxWidth()) {
        if (planned != null) WidgetButton(context.getString(R.string.action_mark_taken), markTaken(planned.id))
        else WidgetButton(context.getString(R.string.action_log_shot), logShot)
        Spacer(GlanceModifier.width(8.dp))
        WidgetButton(
            context.getString(R.string.action_change_date),
            actionStartActivity<MainActivity>(
                if (planned == null) actionParametersOf(destinationKey to MainActivity.DEST_CHANGE_DATE)
                else actionParametersOf(destinationKey to MainActivity.DEST_CHANGE_DATE, openShotKey to planned.id),
            ),
        )
    }
}

/** The planned shot's dose and site, else the last dose and the next site in the rotation. */
private fun doseAndSite(context: Context, data: TrackerData, planned: ShotEntity?): String? {
    val fmt = Fmt(context)
    val dose = (planned ?: data.taken.lastOrNull())?.dosageStrengthMg
    val site = planned?.siteName
        ?: (planned?.injectionSiteId ?: data.recommendedSiteId())?.let { data.sitesById[it]?.name }
    return listOfNotNull(dose?.let(fmt::dose), site).joinToString(" · ").ifEmpty { null }
}

private fun markTaken(shotId: Long): Action =
    actionRunCallback<MarkTakenAction>(actionParametersOf(shotIdKey to shotId))

@Composable
private fun WidgetButton(label: String, onClick: Action) {
    Text(
        label,
        maxLines = 1,
        style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onPrimaryContainer),
        modifier = GlanceModifier
            .background(GlanceTheme.colors.primaryContainer)
            .cornerRadius(16.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clickable(onClick),
    )
}

/** Widget 2: current estimated level with a small sparkline. */
class LevelCompactWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = loadData(context)
        val fmt = Fmt(context)
        val now = System.currentTimeMillis()
        val typeId = data.defaultTypeId
        val level = data.engine.levelAt(data.events(typeId), now)
        provideContent {
            GlanceTheme {
                val size = LocalSize.current
                Column(
                    GlanceModifier.fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.widgetBackground)
                        .cornerRadius(16.dp).padding(10.dp)
                        .clickable(actionStartActivity<MainActivity>(actionParametersOf(destinationKey to MainActivity.DEST_LEVELS))),
                    verticalAlignment = Alignment.Vertical.CenterVertically,
                ) {
                    Text(context.getString(R.string.widget_level_label), style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
                    Text(fmt.levelShare(level, data.steadyStateMgFor(typeId)) ?: fmt.levelApprox(level), style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface))
                    if (data.taken.isNotEmpty() && size.height > 70.dp) {
                        val bmp = renderSparkline(context, data, typeId, now,
                            widthDp = (size.width.value - 20).coerceAtLeast(40f),
                            heightDp = (size.height.value - 58).coerceAtLeast(20f))
                        Image(ImageProvider(bmp), contentDescription = null, contentScale = ContentScale.FillBounds,
                            modifier = GlanceModifier.fillMaxWidth().height((size.height.value - 58).coerceAtLeast(20f).dp))
                    }
                }
            }
        }
    }
}

private fun renderSparkline(context: Context, data: TrackerData, typeId: String, nowMs: Long, widthDp: Float, heightDp: Float): Bitmap =
    renderChart(context, data, typeId, nowMs, weeks = 3, widthDp = widthDp, heightDp = heightDp, axes = false)

/**
 * Renders a level chart to a bitmap with [ChartRenderer], the same code the screens use.
 * Bitmaps are kept small because RemoteViews has a hard size limit.
 */
private fun renderChart(
    context: Context, data: TrackerData, typeId: String, nowMs: Long, weeks: Int,
    widthDp: Float, heightDp: Float, axes: Boolean,
): Bitmap {
    val density = context.resources.displayMetrics.density.coerceAtMost(2.5f)
    val w = (widthDp * density).toInt().coerceIn(40, 1200)
    val h = (heightDp * density).toInt().coerceIn(20, 600)
    val bitmap = createBitmap(w, h)
    val canvas = Canvas(bitmap)
    val fmt = Fmt(context)
    val onSurface = context.getColor(R.color.widget_chart_axis)
    val line = context.getColor(R.color.widget_chart_line)
    val spec = LevelCharts.spec(
        data, typeId,
        startMs = nowMs - weeks * 7L * 86_400_000L,
        endMs = nowMs + 7L * 86_400_000L,
        nowMs = nowMs,
        color = line,
        formatX = { fmt.shortDate(fmt.localDate(it)) },
        formatY = { fmt.number(it, 1) },
        showAxes = axes,
        maxPoints = 120,
    )
    ChartRenderer.draw(canvas, spec, w.toFloat(), h.toFloat(),
        ChartStyle(axisText = onSurface, grid = context.getColor(R.color.widget_chart_grid), highlight = onSurface, density = density, textSizeSp = 9f))
    return bitmap
}

val shotIdKey = ActionParameters.Key<Long>("shotId")
val destinationKey = ActionParameters.Key<String>(MainActivity.EXTRA_DESTINATION)
/** Arrives in [MainActivity] as the shot to open. */
private val openShotKey = ActionParameters.Key<Long>(MainActivity.EXTRA_SHOT_ID)

/**
 * Marks the planned shot taken straight from the widget -- unless a dose is already recorded for
 * today, in which case it opens the shot instead of writing one.
 *
 * A widget button is the only logging path with no screen in front of it: a tap through a pocket
 * writes a dose with nothing shown and nothing to confirm. Everywhere else the app can state what
 * is already on the record and let the person decide; here it cannot, so when there is something
 * worth saying it declines to act silently and hands over to the screen that can say it.
 */
class MarkTakenAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val shotId = parameters[shotIdKey] ?: return
        val container = context.container
        val shot = container.shots.byId(shotId)
        val clash = shot?.let {
            ShotSchedule.sameDayDose(
                shots = container.shots.all(),
                occurredAtMs = System.currentTimeMillis(),
                zone = ZoneId.systemDefault(),
                medicationId = it.medicationId,
                excludingShotId = shotId,
            )
        }
        if (clash != null) {
            context.startActivity(
                Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_LOG_SHOT)
                    putExtra(MainActivity.EXTRA_SHOT_ID, shotId)
                },
            )
            return
        }
        container.shots.markTaken(shotId)
        container.reminders.reschedule()
        WidgetUpdater.updateAll(context)
    }
}

class NextShotWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextShotWidget()
}

class LevelCompactWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LevelCompactWidget()
}
