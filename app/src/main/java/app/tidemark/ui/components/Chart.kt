package app.tidemark.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tidemark.ui.chart.ChartRenderer
import app.tidemark.ui.chart.ChartSpec
import app.tidemark.ui.chart.ChartStyle

/**
 * Compose host for [ChartRenderer]. Drag or tap to inspect a value; [describe] supplies the label
 * for the inspected point and the overall screen-reader summary.
 */
@Composable
fun ChartView(
    spec: ChartSpec,
    summary: String,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    describe: ((x: Long, y: Double) -> String)? = null,
) {
    val density = LocalDensity.current.density
    val fontScale = LocalDensity.current.fontScale
    val style = ChartStyle(
        axisText = MaterialTheme.colorScheme.onSurfaceVariant.toArgb(),
        grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f).toArgb(),
        highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f).toArgb(),
        density = density,
        textSizeSp = 11f * fontScale.coerceAtMost(1.4f),
    )
    val currentStyle by rememberUpdatedState(style)
    var highlight by remember(spec) { mutableStateOf<Long?>(null) }
    var width by remember { mutableFloatStateOf(0f) }
    var heightPx by remember { mutableFloatStateOf(0f) }
    Column(modifier) {
        val label = highlight?.let { hx ->
            spec.series.flatMap { it.points }.minByOrNull { kotlin.math.abs(it.x - hx) }?.let { p -> describe?.invoke(p.x, p.y) }
        }
        Text(
            label ?: " ",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Canvas(
            Modifier.fillMaxWidth().height(height)
                .semantics { contentDescription = summary }
                .pointerInput(spec) {
                    detectTapGestures { o ->
                        val l = ChartRenderer.layout(spec, width, heightPx, currentStyle)
                        highlight = if (highlight != null) null else l.xAt(o.x)
                    }
                }
                .pointerInput(spec) {
                    detectHorizontalDragGestures(onDragEnd = { }) { change, _ ->
                        val l = ChartRenderer.layout(spec, width, heightPx, currentStyle)
                        if (l.plot.width() > 0f) {
                            highlight = l.xAt(change.position.x.coerceIn(l.plot.left, l.plot.right))
                        }
                    }
                },
        ) {
            width = size.width; heightPx = size.height
            drawIntoCanvas { c -> ChartRenderer.draw(c.nativeCanvas, spec, size.width, size.height, style, highlight) }
        }
    }
}
