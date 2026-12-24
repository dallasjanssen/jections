package app.tidemark.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import app.tidemark.data.Catalog
import app.tidemark.ui.parseColor
import kotlin.random.Random

/**
 * Brief, non-interactive celebration for a weight milestone. Skipped entirely when the system
 * "remove animations" setting is on; can be turned off in Appearance.
 */
@Composable
fun Confetti(onFinished: () -> Unit) {
    val context = LocalContext.current
    val animationsOff = remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    if (animationsOff) { LaunchedEffect(Unit) { onFinished() }; return }
    data class Piece(val x: Float, val speed: Float, val drift: Float, val spin: Float, val color: String, val size: Float)
    val pieces = remember {
        val r = Random(System.nanoTime())
        List(90) { Piece(r.nextFloat(), 0.6f + r.nextFloat(), r.nextFloat() - 0.5f, r.nextFloat() * 720, Catalog.dosePalette[r.nextInt(Catalog.dosePalette.size)], 6f + r.nextFloat() * 8) }
    }
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        t.animateTo(1f, tween(2600, easing = LinearEasing))
        onFinished()
    }
    Canvas(Modifier.fillMaxSize()) {
        pieces.forEach { p ->
            val y = -20f + t.value * p.speed * size.height * 1.2f
            val x = p.x * size.width + p.drift * t.value * 200f
            rotate(p.spin * t.value, Offset(x, y)) {
                drawRect(parseColor(p.color), topLeft = Offset(x, y), size = Size(p.size * density / 2, p.size * density))
            }
        }
    }
}
