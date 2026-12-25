package app.jections.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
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
import androidx.glance.appwidget.components.Scaffold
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

/** Widget 1: time until the next shot, with a one-tap "mark as taken" when one is planned. */
class NextShotWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = loadData(context)
        val fmt = Fmt(context)
        val now = System.currentTimeMillis()
        val next = data.nextShot(now)
        provideContent {
            GlanceTheme {
                Scaffold(
                    titleBar = null,
                    modifier = GlanceModifier.clickable(
                        actionStartActivity<MainActivity>(
                            actionParametersOf(destinationKey to MainActivity.DEST_LOG_SHOT),
                        ),
                    ),
                ) {
                    Column(GlanceModifier.fillMaxSize().padding(4.dp), verticalAlignment = Alignment.Vertical.CenterVertically) {
                        if (next == null) {
                            Text(context.getString(R.string.widget_no_shots), style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurface))
                            Text(context.getString(R.string.action_log_shot), style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.primary))
                        } else {
                            Text(
                                fmt.dueHeadline(next),
                                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                    color = if (next.state == DueState.PAST_DUE) GlanceTheme.colors.error else GlanceTheme.colors.onSurface),
                            )
                            Spacer(GlanceModifier.height(2.dp))
                            Text(
                                when (next.state) {
                                    DueState.SHOT_DAY -> fmt.time(next.dueAtEpochMs)
                                    else -> fmt.relative(next.dueAtEpochMs, now)
                                },
                                style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.primary),
                            )
                            next.plannedShotId?.let { shotId ->
                                Spacer(GlanceModifier.height(6.dp))
                                Text(
                                    context.getString(R.string.action_mark_taken),
                                    style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onPrimaryContainer),
                                    modifier = GlanceModifier
                                        .background(GlanceTheme.colors.primaryContainer)
                                        .cornerRadius(14.dp)
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                        .clickable(actionRunCallback<MarkTakenAction>(actionParametersOf(shotIdKey to shotId))),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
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

/** Widget 3: full chart plus countdown; period and medication type are configurable. */
class LevelFullWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = loadData(context)
        val fmt = Fmt(context)
        val config = WidgetConfigStore.read(context, id)
        val now = System.currentTimeMillis()
        val typeId = config.typeId?.takeIf { it in data.typesById } ?: data.defaultTypeId
        val level = data.engine.levelAt(data.events(typeId), now)
        val next = data.nextShot(now)
        provideContent {
            GlanceTheme {
                val size = LocalSize.current
                Column(
                    GlanceModifier.fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.widgetBackground)
                        .cornerRadius(16.dp).padding(10.dp)
                        .clickable(actionStartActivity<MainActivity>(actionParametersOf(destinationKey to MainActivity.DEST_LEVELS))),
                ) {
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
                        Column(GlanceModifier.defaultWeight()) {
                            Text(fmt.levelShare(level, data.steadyStateMgFor(typeId)) ?: fmt.levelApprox(level), style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface))
                            Text(data.typesById[typeId]?.name.orEmpty(), style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
                        }
                        if (next != null) {
                            Column(horizontalAlignment = Alignment.Horizontal.End) {
                                Text(fmt.dueHeadline(next), style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
                                Text(
                                    if (next.state == DueState.SHOT_DAY) fmt.time(next.dueAtEpochMs) else fmt.relative(next.dueAtEpochMs, now),
                                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                        color = if (next.state == DueState.PAST_DUE) GlanceTheme.colors.error else GlanceTheme.colors.primary),
                                )
                            }
                        }
                    }
                    Spacer(GlanceModifier.height(6.dp))
                    val chartHeight = (size.height.value - 58).coerceAtLeast(40f)
                    if (data.taken.isNotEmpty()) {
                        val bmp = renderChart(context, data, typeId, now, config.weeks,
                            widthDp = (size.width.value - 20).coerceAtLeast(60f), heightDp = chartHeight, axes = true)
                        Image(ImageProvider(bmp), contentDescription = context.getString(R.string.widget_level_label),
                            contentScale = ContentScale.FillBounds, modifier = GlanceModifier.fillMaxWidth().height(chartHeight.dp))
                    } else {
                        Text(context.getString(R.string.widget_no_shots), style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant))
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
val destinationKey = ActionParameters.Key<String>("destination")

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

class LevelFullWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LevelFullWidget()
}
