package app.jections.core

import androidx.core.graphics.toColorInt
import app.jections.domain.pk.LevelPoint
import app.jections.ui.chart.ChartMarker
import app.jections.ui.chart.ChartPoint
import app.jections.ui.chart.ChartSeries
import app.jections.ui.chart.ChartSpec

data class LevelSeries(
    val actual: List<LevelPoint>,
    /** From now to the window end, including planned shots; empty when the window ends before now. */
    val projected: List<LevelPoint>,
)

object LevelCharts {
    /** Picks a step giving at most ~[maxPoints] samples, never finer than 15 minutes. */
    fun step(startMs: Long, endMs: Long, maxPoints: Int = 480): Long =
        maxOf(15 * 60_000L, (endMs - startMs) / maxPoints)

    fun series(data: TrackerData, typeId: String, startMs: Long, endMs: Long, nowMs: Long, maxPoints: Int = 480): LevelSeries {
        val step = step(startMs, endMs, maxPoints)
        val actualEnd = minOf(endMs, nowMs)
        val actual = if (actualEnd >= startMs) data.engine.sample(data.events(typeId), startMs, actualEnd, step) else emptyList()
        val projected = if (endMs > nowMs) {
            data.engine.sample(data.events(typeId, includePlanned = true), maxOf(startMs, nowMs), endMs, step)
        } else emptyList()
        return LevelSeries(actual, projected)
    }

    fun spec(
        data: TrackerData,
        typeId: String,
        startMs: Long,
        endMs: Long,
        nowMs: Long,
        color: Int,
        formatX: (Long) -> String,
        formatY: (Double) -> String,
        showAxes: Boolean = true,
        yUnit: String? = null,
        maxPoints: Int = 480,
    ): ChartSpec {
        val s = series(data, typeId, startMs, endMs, nowMs, maxPoints)
        val markers = if (data.settings.showShotAnnotations) data.shots.filter { it.typeId == typeId }.map {
            ChartMarker(it.occurredAtEpochMs, (runCatching { it.dosageColorHex.toColorInt() }.getOrDefault(color)).let { c ->
                if (it.wasTaken) c else (c and 0x00FFFFFF) or (0x66 shl 24)
            })
        } else emptyList()
        return ChartSpec(
            series = listOf(
                ChartSeries(s.actual.map { ChartPoint(it.atEpochMs, it.mg) }, color, fill = true),
                ChartSeries(s.projected.map { ChartPoint(it.atEpochMs, it.mg) }, color, dashed = true, strokeWidth = 2f),
            ),
            xStart = startMs, xEnd = endMs, markers = markers,
            formatX = formatX, formatY = formatY, showAxes = showAxes, yUnit = yUnit,
            nowX = nowMs.takeIf { endMs > nowMs },
        )
    }
}
