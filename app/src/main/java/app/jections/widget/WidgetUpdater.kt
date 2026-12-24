package app.jections.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CancellationException

object WidgetUpdater {
    /** Redraws all widget instances. Cheap when none are placed. */
    suspend fun updateAll(context: Context) {
        try {
            NextShotWidget().updateAll(context)
            LevelCompactWidget().updateAll(context)
            LevelFullWidget().updateAll(context)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Best-effort refresh; widget host may be unavailable.
        }
    }
}
