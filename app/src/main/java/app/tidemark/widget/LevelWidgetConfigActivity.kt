package app.tidemark.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import app.tidemark.R
import app.tidemark.container
import app.tidemark.data.db.MedicationTypeEntity
import app.tidemark.ui.theme.TidemarkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Configuration for the full Estimated Levels widget: medication type and chart period. */
class LevelWidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        setContent {
            val scope = rememberCoroutineScope()
            var types by remember { mutableStateOf<List<MedicationTypeEntity>>(emptyList()) }
            var selectedType by remember { mutableStateOf<String?>(null) }
            var weeks by remember { mutableIntStateOf(3) }
            val settings by app.tidemark.ui.collectSettings(this)

            LaunchedEffect(Unit) {
                val data = container.data.first()
                types = data.chartableTypeIds.mapNotNull { data.typesById[it] }.ifEmpty { data.types.filter { it.isBuiltIn } }
                val existing = try {
                    val glanceId = GlanceAppWidgetManager(this@LevelWidgetConfigActivity).getGlanceIdBy(appWidgetId)
                    WidgetConfigStore.read(this@LevelWidgetConfigActivity, glanceId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    WidgetConfig()
                }
                selectedType = existing.typeId?.takeIf { id -> types.any { it.id == id } } ?: data.defaultTypeId
                weeks = existing.weeks
            }

            TidemarkTheme(settings.themeMode, settings.accent) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
                        Text(stringResource(R.string.widget_config_title), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(R.string.widget_config_type), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            types.forEach { t ->
                                FilterChip(selectedType == t.id, { selectedType = t.id }, label = { Text(t.name) })
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        Text(stringResource(R.string.widget_config_period), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 3, 6).forEach { w ->
                                FilterChip(weeks == w, { weeks = w }, label = { Text(pluralStringResource(R.plurals.weeks, w, w)) })
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = {
                                scope.launch {
                                    val glanceId = GlanceAppWidgetManager(this@LevelWidgetConfigActivity).getGlanceIdBy(appWidgetId)
                                    WidgetConfigStore.write(this@LevelWidgetConfigActivity, glanceId, WidgetConfig(selectedType, weeks))
                                    LevelFullWidget().updateAll(this@LevelWidgetConfigActivity)
                                    setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                                    finish()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.action_done)) }
                    }
                }
            }
        }
    }
}
