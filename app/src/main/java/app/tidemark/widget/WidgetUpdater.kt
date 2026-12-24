package app.tidemark.widget

import android.content.Context
import androidx.glance.appwidget.updateAll

object WidgetUpdater {
    /** Redraws all widget instances. Cheap when none are placed. */
    suspend fun updateAll(context: Context) {
        runCatching {
            NextShotWidget().updateAll(context)
            LevelCompactWidget().updateAll(context)
            LevelFullWidget().updateAll(context)
        }
    }
}
