package app.tidemark.widget

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import kotlinx.coroutines.CancellationException

data class WidgetConfig(val typeId: String? = null, val weeks: Int = 3)

/** Per-widget-instance configuration, stored in Glance's own per-widget preferences. */
object WidgetConfigStore {
    private val typeKey = stringPreferencesKey("typeId")
    private val weeksKey = intPreferencesKey("weeks")

    suspend fun read(context: Context, id: GlanceId): WidgetConfig {
        val prefs: Preferences? = try {
            getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        return WidgetConfig(typeId = prefs?.get(typeKey), weeks = prefs?.get(weeksKey) ?: 3)
    }

    suspend fun write(context: Context, id: GlanceId, config: WidgetConfig) {
        updateAppWidgetState(context, id) { prefs ->
            config.typeId?.let { prefs[typeKey] = it } ?: prefs.remove(typeKey)
            prefs[weeksKey] = config.weeks
        }
    }
}
