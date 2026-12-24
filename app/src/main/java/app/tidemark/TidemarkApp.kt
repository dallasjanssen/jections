package app.tidemark

import android.app.Application
import app.tidemark.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class TidemarkApp : Application() {
    lateinit var container: AppContainer
        private set

    /** Lives as long as the process; used for work that must finish even if a screen closes. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch { container.catalog.ensureSeeded(SeedStrings.names(this@TidemarkApp)) }
        // Whenever shots, records or settings change, refresh the reminder alarm and widgets.
        // Debounced so a burst of edits (e.g. an import) causes one refresh.
        appScope.launch {
            combine(
                container.shots.shots, container.days.records, container.settings.settings, container.settings.reminder,
            ) { _, _, _, _ -> Unit }
                .drop(1)
                .debounce(750)
                .collect {
                    container.reminders.reschedule()
                    WidgetUpdater.updateAll(this@TidemarkApp)
                }
        }
        appScope.launch { container.reminders.reschedule() }
    }
}

val android.content.Context.container: AppContainer
    get() = (applicationContext as TidemarkApp).container

/** Function form, for call sites where the extension property reads poorly. */
fun container(context: android.content.Context): AppContainer = context.container
